# 千夏比例助手 (DF43 Ratio Assistant) 构建脚本
# 用法: powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
#
# 前置:
#   - JDK 17 (可用 JAVA_HOME 指定, 默认搜索 Zulu 17 / PATH 里的 javac)
#   - Android SDK (可用 ANDROID_HOME 或 ANDROID_SDK_ROOT 指定, 默认工程根下 .\sdk)
#     SDK 需要: build-tools\<ver>\{aapt2.exe, d8.bat, zipalign.exe, apksigner.bat}
#               platforms\android-36\android.jar

$ErrorActionPreference = "Continue"

$proj = $PSScriptRoot

# ---- JDK ----
if ($env:JAVA_HOME) {
    $javaBin = Join-Path $env:JAVA_HOME "bin"
} else {
    $javaBin = "C:\Program Files\Zulu\zulu-17\bin"
    if (-not (Test-Path (Join-Path $javaBin "javac.exe"))) { $javaBin = "" }
}
if (-not $javaBin) {
    $javacOnPath = (Get-Command javac -ErrorAction SilentlyContinue)
    if ($javacOnPath) { $javaBin = Split-Path $javacOnPath.Source }
}
if (-not $javaBin -or -not (Test-Path (Join-Path $javaBin "javac.exe"))) {
    Write-Error "找不到 javac.exe，请设置 JAVA_HOME 指向 JDK 17"
    exit 1
}
$java  = Join-Path $javaBin "javac.exe"
$jarEx = Join-Path $javaBin "jar.exe"
$jkey  = Join-Path $javaBin "keytool.exe"

# ---- Android SDK ----
$sdk = $env:ANDROID_HOME
if (-not $sdk) { $sdk = $env:ANDROID_SDK_ROOT }
if (-not $sdk) { $sdk = Join-Path $proj "sdk" }
if (-not (Test-Path $sdk)) {
    Write-Error "找不到 Android SDK：请设置 ANDROID_HOME，或把 SDK 放到工程根目录 .\sdk"
    exit 1
}

$jar = Join-Path $sdk "platforms\android-36\android.jar"
if (-not (Test-Path $jar)) {
    Write-Error "找不到 $jar"
    exit 1
}

$bt = $null
foreach ($cand in @(
    (Join-Path $sdk "build-tools\36.0.0"),
    (Join-Path $sdk "build-tools\35.0.0"),
    (Join-Path $sdk "build-tools\34.0.0"),
    (Get-ChildItem (Join-Path $sdk "build-tools") -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1).FullName
)) {
    if ($cand -and (Test-Path (Join-Path $cand "aapt2.exe"))) { $bt = $cand; break }
}
if (-not $bt) {
    Write-Error "找不到 build-tools（需要 aapt2.exe）"
    exit 1
}
Write-Host "SDK=$sdk build-tools=$bt"

$out = Join-Path $proj "build"
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Force -Path $out | Out-Null
$clsStub = Join-Path $out "stub_classes"
$clsMain = Join-Path $out "classes"
$dexOut  = Join-Path $out "dex"
New-Item -ItemType Directory -Force -Path $clsStub,$clsMain,$dexOut | Out-Null

Write-Host "== 1. compile xposed stub =="
$stubSrc = Get-ChildItem (Join-Path $proj "stub") -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& $java -nowarn -encoding UTF-8 -source 8 -target 8 -bootclasspath $jar -d $clsStub $stubSrc 2>&1 | Out-String | Write-Host
& $jarEx cf (Join-Path $out "xposed-stub.jar") -C $clsStub .

Write-Host "== 2. compile module =="
$src = Get-ChildItem (Join-Path $proj "src") -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& $java -nowarn -encoding UTF-8 -source 8 -target 8 -bootclasspath $jar -cp (Join-Path $out "xposed-stub.jar") -d $clsMain $src 2>&1 | Out-String | Write-Host

Write-Host "== 3. aapt2 link =="
$resDir = Join-Path $proj "res"
$linkArgs = @("link", "-o", (Join-Path $out "base.apk"), "-I", $jar, "--manifest", (Join-Path $proj "AndroidManifest.xml"), "--min-sdk-version", "24", "--target-sdk-version", "34")
if (Test-Path $resDir) {
    & (Join-Path $bt "aapt2.exe") compile --dir $resDir -o (Join-Path $out "res.zip") 2>&1 | Write-Host
    $linkArgs += @("-R", (Join-Path $out "res.zip"))
}
& (Join-Path $bt "aapt2.exe") @linkArgs 2>&1 | Write-Host

Write-Host "== 4. d8 =="
$clsJar = Join-Path $out "classes.jar"
& $jarEx cf $clsJar -C $clsMain . 2>&1 | Out-String | Write-Host
& cmd /c "`"$(Join-Path $bt 'd8.bat')`" --lib `"$jar`" --lib `"$($out)\xposed-stub.jar`" --min-api 24 --output `"$dexOut`" `"$clsJar`" 2>&1"
Get-ChildItem $dexOut | Select-Object Name, Length | Format-Table | Out-String | Write-Host

Write-Host "== 5. package =="
Copy-Item (Join-Path $out "base.apk") (Join-Path $out "unsigned.apk") -Force
Add-Type -AssemblyName System.IO.Compression.FileSystem
Add-Type -AssemblyName System.IO.Compression
$zip = [System.IO.Compression.ZipFile]::Open((Join-Path $out "unsigned.apk"), [System.IO.Compression.ZipArchiveMode]::Update)
$dexPath = Join-Path $dexOut "classes.dex"
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $dexPath, "classes.dex", [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
$dex2Path = Join-Path $proj "shizuku_api.dex"
if (Test-Path $dex2Path) {
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $dex2Path, "classes2.dex", [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
}
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, (Join-Path $proj "assets\xposed_init"), "assets/xposed_init", [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
$zip.Dispose()

Write-Host "== 6. zipalign + sign =="
$ks = Join-Path $proj "keystore.jks"
if (-not (Test-Path $ks)) {
    cmd /c "`"$jkey`" -genkeypair -v -keystore `"$ks`" -storepass android -keypass android -alias df43 -keyalg RSA -keysize 2048 -validity 10000 -dname `"CN=DF43, OU=Dev, O=DF43, L=CN, S=CN, C=CN`" 2>&1" | Write-Host
}
& (Join-Path $bt "zipalign.exe") -f 4 (Join-Path $out "unsigned.apk") (Join-Path $out "aligned.apk") 2>&1 | Out-String | Write-Host
& cmd /c "`"$(Join-Path $bt 'apksigner.bat')`" sign --ks `"$ks`" --ks-pass pass:android --key-pass pass:android --out `"$(Join-Path $proj 'ratio43.apk')`" `"$(Join-Path $out 'aligned.apk')`" 2>&1" | Write-Host
Get-Item (Join-Path $proj "ratio43.apk") | Select-Object FullName, Length | Format-List | Out-String | Write-Host
