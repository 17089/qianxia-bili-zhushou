package com.qxblzs.qianxia7;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;

/**
 * 目标分辨率 + 触摸策略。
 *
 * 配置文件 /data/local/tmp/df43.conf（root 写入，任何进程可读），行格式：
 *
 *     default=1440x1080:map
 *     com.tencent.tmgp.dfm=1920x1440:map
 *     com.tencent.tmgp.pubgmhd=1440x1080:map:+0,+0
 *     com.tencent.tmgp.codev=off          # 对该包完全不生效
 *
 * map   : 画面拉伸后，把事件坐标按同一比例反向缩放（点哪打哪）
 * nomap : 不改坐标
 * off   : 对该包彻底关闭模块（画面、触摸都不碰）
 * :+X,+Y: 可选，在缩放后的缓冲区坐标上再加像素偏移
 */
public final class RatioConfig {

    public static final String CONF = "/data/local/tmp/df43.conf";
    public static final int[] DEFAULT = {1440, 1080};

    private RatioConfig() {}

    public static final class Spec {
        public final int w;
        public final int h;
        public final boolean mapTouch;
        public final int dx;
        public final int dy;

        Spec(int w, int h, boolean mapTouch, int dx, int dy) {
            this.w = w;
            this.h = h;
            this.mapTouch = mapTouch;
            this.dx = dx;
            this.dy = dy;
        }

        public boolean isOff() {
            return w <= 0 || h <= 0;
        }

        @Override
        public String toString() {
            if (isOff()) return "off";
            return w + "x" + h + (mapTouch ? ":map" : ":nomap")
                    + (dx != 0 || dy != 0 ? ":" + (dx > 0 ? "+" : "") + dx + "," + (dy > 0 ? "+" : "") + dy : "");
        }
    }

    public static Spec read(String pkg) {
        Spec s = readFromFile(pkg);
        if (s != null) return s;
        Spec p = readFromPrefs();
        if (p != null) return p;
        return new Spec(DEFAULT[0], DEFAULT[1], true, 0, 0);
    }

    /** 解析 "1440x1080[:map|:nomap][:+X,+Y]" 或 "off"。 */
    static Spec parseSpec(String v) {
        if (v == null) return null;
        v = v.trim();
        if ("off".equalsIgnoreCase(v) || "disabled".equalsIgnoreCase(v)) {
            return new Spec(0, 0, false, 0, 0);
        }
        boolean map = true;
        int dx = 0, dy = 0;

        String[] parts = v.split(":");
        String size = parts[0].trim();
        for (int i = 1; i < parts.length; i++) {
            String p = parts[i].trim();
            if ("nomap".equalsIgnoreCase(p)) {
                map = false;
            } else if ("map".equalsIgnoreCase(p)) {
                map = true;
            } else if (p.startsWith("+") || p.startsWith("-")) {
                String[] xy = p.split(",");
                try {
                    dx = Integer.parseInt(xy[0].trim());
                    if (xy.length > 1) dy = Integer.parseInt(xy[1].trim());
                } catch (Throwable ignored) {
                }
            }
        }
        int x = size.indexOf('x');
        if (x <= 0) return null;
        try {
            int w = Integer.parseInt(size.substring(0, x).trim());
            int h = Integer.parseInt(size.substring(x + 1).trim());
            if (w < 200 || h < 200 || w > 10000 || h > 10000) return null;
            return new Spec(w, h, map, dx, dy);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Shizuku（adb）模式标记：df43.conf 里有 shizuku=1 时，Hook 不做 surface 4:3 hook（改走虚拟屏）。 */
    public static boolean isShizukuMode() {
        try {
            File f = new File(CONF);
            if (!f.canRead()) return false;
            BufferedReader r = new BufferedReader(new FileReader(f));
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                int eq = line.indexOf('=');
                if (eq > 0 && "shizuku".equals(line.substring(0, eq).trim())) {
                    String v = line.substring(eq + 1).trim();
                    r.close();
                    return "1".equals(v);
                }
            }
            r.close();
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** 写 shizuku 模式标记（用 root sh）。 */
    public static void setShizukuMode(boolean on) {
        boolean ok = writeLineByRoot("shizuku", on ? "1" : "0");
        android.util.Log.i("DF43APP", "setShizukuMode " + on + " ok=" + ok);
    }

    /** 配置里是否有该包的专属行（模块只处理已知游戏或显式配置的包，避免误伤 LSPosed 管理器/系统应用）。 */
    public static boolean hasExplicitLine(String pkg) {
        if (pkg == null) return false;
        try {
            File f = new File(CONF);
            if (!f.canRead()) return false;
            BufferedReader r = new BufferedReader(new FileReader(f));
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.length() == 0 || line.startsWith("#")) continue;
                int eq = line.indexOf('=');
                if (eq < 0) continue;
                if (line.substring(0, eq).trim().equals(pkg)) {
                    r.close();
                    return true;
                }
            }
            r.close();
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static Spec readFromFile(String pkg) {
        try {
            File f = new File(CONF);
            if (!f.canRead()) return null;
            BufferedReader r = new BufferedReader(new FileReader(f));
            String line;
            Spec def = null, mine = null;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.length() == 0 || line.startsWith("#")) continue;
                int eq = line.indexOf('=');
                if (eq < 0) {
                    if (def == null) def = parseSpec(line);
                    continue;
                }
                String key = line.substring(0, eq).trim();
                Spec s = parseSpec(line.substring(eq + 1));
                if (s == null) continue;
                if ("default".equals(key)) def = s;
                else if (pkg != null && key.equals(pkg)) mine = s;
            }
            r.close();
            return mine != null ? mine : def;
        } catch (Throwable t) {
            return null;
        }
    }

    public static Spec readFromPrefs() {
        try {
            File f = new File("/data/user/0/com.qxblzs.qianxia7/shared_prefs/config.xml");
            if (!f.canRead()) return null;
            BufferedReader r = new BufferedReader(new FileReader(f));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            r.close();
            int w = extractInt(sb.toString(), "w");
            int h = extractInt(sb.toString(), "h");
            if (w > 0 && h > 0) return new Spec(w, h, true, 0, 0);
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static int extractInt(String xml, String key) {
        String tag = "name=\"" + key + "\"";
        int i = xml.indexOf(tag);
        if (i < 0) return -1;
        int v = xml.indexOf("value=\"", i);
        if (v < 0) return -1;
        v += 7;
        int e = xml.indexOf('"', v);
        if (e < 0) return -1;
        try {
            return Integer.parseInt(xml.substring(v, e).trim());
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 兼容旧调用。 */
    public static int[] read() {
        Spec s = readFromFile(null);
        if (s != null) return new int[]{s.w, s.h};
        Spec p = readFromPrefs();
        if (p != null) return new int[]{p.w, p.h};
        return DEFAULT.clone();
    }

    public static boolean writeByRoot(int w, int h) {
        return writeLineByRoot("default", w + "x" + h + ":map");
    }

    public static boolean writePackageByRoot(String pkg, String value) {
        return writeLineByRoot(pkg, value);
    }

    /**
     * 写入某个 key（default 或包名）对应的档位。
     * 先试 su；失败则直接改配置文件（保留其它行，不会把按包名的覆盖行冲掉）。
     */
    public static boolean writeConfig(int w, int h, String key) {
        String value = w + "x" + h + ":map";
        if (writeLineByRoot(key, value)) return true;
        return writeLineDirect(key, value);
    }

    /** 不经 root 直接改文件：读入所有行、替换同名 key、保留其它行。 */
    private static boolean writeLineDirect(String key, String value) {
        try {
            File f = new File(CONF);
            StringBuilder sb = new StringBuilder();
            if (f.canRead()) {
                BufferedReader r = new BufferedReader(new FileReader(f));
                String l;
                while ((l = r.readLine()) != null) {
                    String t = l.trim();
                    if (t.length() == 0) continue;
                    int eq = t.indexOf('=');
                    String k = eq > 0 ? t.substring(0, eq).trim() : "";
                    if (k.equals(key)) continue;
                    sb.append(t).append('\n');
                }
                r.close();
            }
            sb.append(key).append('=').append(value).append('\n');
            // 先试临时文件 + rename；sticky 目录下 rename 失败时退回直接覆盖写。
            try {
                File tmp = new File(CONF + ".tmp");
                FileWriter fw = new FileWriter(tmp);
                fw.write(sb.toString());
                fw.close();
                if (tmp.renameTo(f)) {
                    try { f.setReadable(true, false); } catch (Throwable ignored) {}
                    return true;
                }
                tmp.delete();
            } catch (Throwable ignored) {}
            FileWriter fw2 = new FileWriter(f);
            fw2.write(sb.toString());
            fw2.close();
            try { f.setReadable(true, false); } catch (Throwable ignored) {}
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean writeLineByRoot(String key, String value) {
        try {
            // key 只会是包名或 "default"（字母数字点），不需要正则转义；
            // 之前用 Pattern.quote() 生成 \Q...\E，Android 的 grep 不认，导致去重失效、配置越写越多。
            String cmd = "grep -v '^" + key + "=' " + CONF + " > " + CONF + ".tmp 2>/dev/null; "
                    + "printf '%s\\n' '" + key + "=" + value + "' >> " + CONF + ".tmp; "
                    + "mv " + CONF + ".tmp " + CONF + "; chmod 644 " + CONF;
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
            return p.waitFor() == 0;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void writeFile(int w, int h) {
        try {
            File dir = new File("/data/user/0/com.qxblzs.qianxia7/shared_prefs");
            dir.setExecutable(true, false);
            dir.setReadable(true, false);
            File prefs = new File(dir, "config.xml");
            prefs.setReadable(true, false);
            new File("/data/user/0/com.qxblzs.qianxia7").setExecutable(true, false);
        } catch (Throwable ignored) {
        }
    }
}
