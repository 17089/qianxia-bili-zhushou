# 千夏比例助手 (DF43 Ratio Assistant)

![icon](res/drawable-nodpi/chinatsu_avatar.jpg)

把手机游戏以 **4:3 比例、无黑边、触摸准确** 的方式运行的 Android 工具。
同时是 **LSPosed 模块** 与 **虚拟屏（Virtual Display）** 工具的完整开源实现。

> ⚠️ 免责声明：本项目**仅供学习交流**，请在下载后 **24 小时内删除**。
> 使用本工具修改游戏客户端属于非官方修改，可能违反游戏协议，导致封号等后果，由使用者自行承担。
> 请勿用于商业、代练、外挂或倒卖。

---

## 效果图

| 无畏契约（ROOT 模式虚拟屏） | 三角洲（ROOT 模式虚拟屏） | 设置页 |
|---|---|---|
| ![valorant](doc/screenshot_valorant.jpg) | ![delta](doc/screenshot_delta.jpg) | ![settings](doc/screenshot_settings.jpg) |

---

## 支持的游戏

| 游戏 | 包名 |
|---|---|
| 三角洲行动 | `com.tencent.tmgp.dfm` |
| 无畏契约：源能行动 | `com.tencent.tmgp.codev` |
| 和平精英 | `com.tencent.tmgp.pubgmhd` |
| 使命召唤手游 | `com.tencent.tmgp.cod` |

---

## 三种运行模式（设置 → 运行模式）

1. **ROOT + LSP 模式**
   - 需要 Root + LSPosed。
   - 三角洲/和平/使命：LSPosed 在游戏进程内 hook `SurfaceView.updateSurface`，
     把画面 buffer 改成 4:3 再拉伸铺满，并把触摸事件坐标反向缩放（点哪打哪）。
   - 无畏契约：虚拟屏方案（UE4/Vulkan 游戏改 Surface buffer 会黑屏）。

2. **ROOT 模式（单 root，不用 LSPosed）**
   - 4 款游戏全部走「虚拟屏」：
     创建 `1440x1080` 的受信任虚拟屏 → `am start --display <id>` 把游戏拉进去 →
     游戏真实按 4:3 渲染 → SurfaceView 直显（不中转，少 1~2 帧延迟）→
     触摸坐标换算后经 `InputManager.injectInputEvent` 注入虚拟屏。
   - 触摸方向修正：hook `Display.getRotation()` 返回 1。

3. **Shizuku（adb）模式**
   - 与 ROOT 模式同一套虚拟屏，只是把 shell 命令改走 `Shizuku.newProcess(...)`。
   - 需要安装并授权 Shizuku。

---

## 4:3 实现原理

### 方案 A：LSPosed 注入（Surface buffer 拉伸）

- hook `SurfaceView.updateSurface`，在 `before` 阶段把 `mRequestedWidth/mRequestedHeight`
  改成目标 4:3 尺寸（如 `1920x1440`），`after` 阶段还原；
- hook 输入管道（`EarlyPostImeInputStage.processPointerEvent`），把物理屏坐标按
  `屏幕宽/缓冲宽` 反向缩放，保证触摸命中准确；
- 分辨率档位配置写在 `/data/local/tmp/df43.conf`，如：

  ```
  default=1920x1440:map
  com.tencent.tmgp.dfm=1920x1440:map
  com.tencent.tmgp.codev=off
  shizuku=1
  ```

### 方案 B：虚拟屏（Virtual Display）

- root 助手（`ShellInj.java`，`app_process` 以 `su 1000` 运行）通过 Binder 服务
  `qxblzs.vd` 创建 `VirtualDisplay`：
  - `1440x1080`、density `320`、flags `PUBLIC|TRUSTED`、`setLimitedFrameRate(120)`；
  - 用 `resize(w+1,h)` 再 `resize(w,h)` 抖一下清除 `mInfo` 缓存，让 120fps 模式生效；
- `MirrorActivity` 在物理屏全屏放一个 1440x1080 布局的 `SurfaceView`（直显，不经 App 重绘），
  `setScaleX/Y` 铺满 `2712x1220`（K50U 等屏幕）；
- 启动游戏：`am start --display <vdId> -n <pkg>/<activity>`；
- 触摸：`SurfaceView` 收到的触摸 → 换算成 1440x1080 坐标 → Binder 发给助手 →
  `MotionEvent.setDisplayId(vdId)` + `InputManager.injectInputEvent`；
- 竖屏页面（如 QQ 登录）会被转成竖屏：执行 `wm set-ignore-orientation-request -d <vdId> true`
  让虚拟屏忽略 App 的屏幕方向请求，保持 1440x1080；
- 无畏契约方向修正：LSPosed hook `Display.getRotation()` 返回 1。

---

## 目录结构

```
.
├── AndroidManifest.xml
├── build.ps1                  # Windows 命令行构建脚本
├── assets/xposed_init         # LSPosed 模块入口
├── src/com/df43/ratio/        # 主要源码
│   ├── MainActivity.java      # 主界面 / 设置 / 启动逻辑 / 免责声明
│   ├── MirrorActivity.java    # 虚拟屏镜像 Activity（SurfaceView 直显 + 触摸注入）
│   ├── ShellInj.java          # root/Shizuku 助手（Binder 服务 qxblzs.vd）
│   ├── Hook.java              # LSPosed 注入逻辑
│   ├── RatioConfig.java       # df43.conf 读写
│   ├── CaptchaView.java       # 验证码控件
│   ├── LiquidGlassView.java   # 液态玻璃效果
│   └── ProbeActivity.java     # 调试探针
├── stub/                      # Xposed API 编译桩（compileOnly）
└── res/                       # 资源（图标 / 图片 / 音频）
```

---

## 构建

### 前置条件

- Windows + PowerShell
- JDK 17（例如 [Zulu 17](https://www.azul.com/downloads/)）
- Android SDK：
  - `build-tools`（需要 `aapt2`、`d8.bat`、`zipalign`、`apksigner.bat`）
  - `platforms/android-36/android.jar`
- LSPosed API 编译桩（本仓库 `stub/` 已内置，无需额外依赖）

### 步骤

1. 打开 `build.ps1`，确认顶部 SDK / JDK 路径（或设置环境变量
   `ANDROID_HOME` / `JAVA_HOME`）。
2. 运行：

   ```powershell
   powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
   ```

3. 产出 `ratio43.apk`。

### Shizuku 支持（可选）

`build.ps1` 检测到工程根目录下的 `shizuku_api.dex` 时会打包为 `classes2.dex`。
该文件来自 [RikkaApps/Shizuku](https://github.com/RikkaApps/Shizuku) 的
`rikka.shizuku` API（Maven: `dev.rikka.shizuku:api` / `dev.rikka.shizuku:provider`）。
本仓库**不含**该二进制；按 Shizuku 的许可证自行获取后放到工程根目录即可，
不放置也能构建（只是 Shizuku 模式不可用）。

---

## 免责声明

- 本项目**仅供学习交流**，请在下载后 **24 小时内删除**。
- 请先在小号上测试；封号、冻结、掉帧、闪退等后果由使用者自行承担。
- 单 Root / adb 权限使用者：请在启用比例前先登录好你要玩的游戏账号（LSP 不需要）。

## License

[MIT](LICENSE)
