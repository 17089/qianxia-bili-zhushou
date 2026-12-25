package com.qxblzs.qianxia7;

import android.graphics.Matrix;
import android.graphics.Rect;
import android.view.InputEvent;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * 4:3 无黑边 + 触摸精确（Xposed / LSPosed）。
 *
 * 画面：hook SurfaceView#updateSurface()，临时把 mRequestedWidth/Height 换成 4:3 尺寸，
 *      SurfaceView 会把这个 buffer 拉伸铺满整个 View，所以没有 letterbox 黑边。
 *
 * 触摸：画面被拉伸多少，事件坐标就反向缩放多少：
 *          bufX = (winX - left) * (targetW / viewW) + dx
 *          bufY = (winY - top ) * (targetH / viewH) + dy
 *
 * 性能（v1.3 重点）：输入路径上不做文件 IO、不做反射扫描、不遍历 View 树、不写日志：
 *   - 配置由一个后台线程每 2 秒重读，输入路径只读 volatile 字段；
 *   - ViewRootImpl / 根 View / SurfaceView / 缩放系数全部按线程缓存，只在失效时重算；
 *   - Matrix 复用，不再每个事件 new；
 *   - 去重用 identityHashCode + 坐标，无锁无 Map；
 *   - 日志只在加载和缓冲区变化时打，且总量封顶。
 *
 * 紧急开关：/data/local/tmp/df43.disable 存在时，模块对所有进程完全不生效。
 * 按包关闭：/data/local/tmp/df43.conf 里写 com.xxx=off
 */
public class Hook implements IXposedHookLoadPackage {

    private static final String TAG = "[DF43] ";
    private static final String DISABLE_FILE = "/data/local/tmp/df43.disable";

    private static String pkg = "";
    private static volatile RatioConfig.Spec spec = new RatioConfig.Spec(1440, 1080, true, 0, 0);
    private static volatile boolean active = false;

    /** SurfaceView -> 已确认的目标缓冲区尺寸 {w,h}。 */
    private static final Map<SurfaceView, int[]> SURFACE_TARGET =
            Collections.synchronizedMap(new WeakHashMap<SurfaceView, int[]>());

    /** SurfaceView -> 上次看到的 View 尺寸（用于等尺寸稳定一次再改，避免布局抖动）。 */
    private static final Map<SurfaceView, int[]> PATCH_STATE =
            Collections.synchronizedMap(new WeakHashMap<SurfaceView, int[]>());

    private static Field fReqW, fReqH;
    private static Field fStageViewRoot, fViewRootView, fQueuedEvent;
    private static boolean fieldResolved = false;
    private static int logBudget = 12;

    /** 输入线程的快速缓存：避免每个 MotionEvent 都做反射/遍历/分配。 */
    private static final class Fast {
        Object stage;
        View root;
        SurfaceView sv;
        int vw, vh;
        int tw, th;
        float sx, sy;
        int offX, offY;
        int specW, specH;
        int lastEventId;
        float lastX, lastY;
        final Matrix matrix = new Matrix();
    }

    private static final ThreadLocal<Fast> FAST = new ThreadLocal<Fast>() {
        @Override
        protected Fast initialValue() {
            return new Fast();
        }
    };

    private static final String[] GAME_PACKAGES = {
            "com.tencent.tmgp.dfm", "com.tencent.tmgp.pubgmhd",
            "com.tencent.tmgp.codev", "com.tencent.tmgp.cod"};

    /** 只对已知游戏或配置里显式写了的包生效，避免注入 LSPosed 管理器、系统应用等造成异常。 */
    private static boolean isTargetPackage(String p) {
        if (p == null) return false;
        for (String g : GAME_PACKAGES) {
            if (g.equals(p)) return true;
        }
        return RatioConfig.hasExplicitLine(p);
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        pkg = lpparam.packageName;
        if (!isTargetPackage(pkg)) return;
        if (new java.io.File(DISABLE_FILE).exists()) {
            log("disabled by " + DISABLE_FILE + " for " + pkg);
            return;
        }
        // Shizuku（adb）模式：游戏已被虚拟屏接管（1440x1080 本身就是 4:3），
        // 不能再套 LSP 的 SurfaceView 4:3 钩子（会把 buffer 改成 1920x1440 → 三角洲黑屏）。
        if (RatioConfig.isShizukuMode()) {
            hookCodevRotation(lpparam.classLoader);
            log("shizuku mode: skip ratio hooks for " + pkg);
            return;
        }
        // 无畏契约：回退到虚拟屏方案的配套 hook（Display.getRotation() 返回 1 对齐触控方向）。
        // 之前试过照 ValorantFullscreen 的「假 DisplayMetrics 4:3 + 全屏 flag」方案（v2.32）：
        // 我们的游戏不吃这套（画面比例没变，触摸反倒全乱），已回退。
        if ("com.tencent.tmgp.codev".equals(pkg)) {
            hookCodevRotation(lpparam.classLoader);
        }
        spec = RatioConfig.read(pkg);
        if (spec == null || spec.isOff()) {
            log("off for " + pkg);
            return;
        }
        active = true;
        log("load " + pkg + " spec=" + spec);

        resolveFields(lpparam.classLoader);
        hookSurfaceView();
        if (spec.mapTouch) hookTouchStage(lpparam.classLoader);
        startWatcher();
    }

    // ---------------------------------------------- 无畏契约：假 DisplayMetrics 4:3（ValorantFullscreen 方案）

    /** getMetrics/getRealMetrics 的 DisplayMetrics.widthPixels 直接改成 height * 4/3 → 游戏以为是 4:3 屏 */
    private static void hookCodevMetrics(ClassLoader cl) {
        try {
            Class<?> dc = XposedHelpers.findClass("android.view.Display", cl);
            XC_MethodHook dmHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        android.util.DisplayMetrics dm = (android.util.DisplayMetrics) param.args[0];
                        if (dm != null && dm.heightPixels > 0) {
                            dm.widthPixels = Math.round(dm.heightPixels * 4f / 3f);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            };
            XposedHelpers.findAndHookMethod(dc, "getMetrics", android.util.DisplayMetrics.class, dmHook);
            XposedHelpers.findAndHookMethod(dc, "getRealMetrics", android.util.DisplayMetrics.class, dmHook);
            log("codev metrics hook installed");
        } catch (Throwable t) {
            log("codev metrics hook fail " + t);
        }

        // 调试：看是否仍能收到 dispatchTouchEvent 以及坐标
        try {
            XposedHelpers.findAndHookMethod(android.app.Activity.class, "dispatchTouchEvent",
                    android.view.MotionEvent.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            try {
                                if (codevTouchLogs < 30) {
                                    codevTouchLogs++;
                                    android.view.MotionEvent ev = (android.view.MotionEvent) param.args[0];
                                    log("codev touch act=" + ev.getActionMasked()
                                            + " x=" + ev.getX() + " y=" + ev.getY());
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                    });
        } catch (Throwable t) {
            log("codev touch log hook fail " + t);
        }

        // 全屏/挖孔：Activity.onResume 后 apply + 500/1500ms 再来两次；Window.setAttributes / addFlags 兜底
        try {
            XposedHelpers.findAndHookMethod(android.app.Activity.class, "onResume", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    final android.app.Activity a = (android.app.Activity) param.thisObject;
                    applyCodevFullscreen(a);
                    try {
                        final android.view.View dv = a.getWindow().getDecorView();
                        dv.postDelayed(new Runnable() {
                            @Override public void run() { applyCodevFullscreen(a); }
                        }, 500);
                        dv.postDelayed(new Runnable() {
                            @Override public void run() { applyCodevFullscreen(a); }
                        }, 1500);
                    } catch (Throwable ignored) {
                    }
                }
            });
            XposedHelpers.findAndHookMethod(android.view.Window.class, "setAttributes",
                    android.view.WindowManager.LayoutParams.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            try {
                                ((android.view.WindowManager.LayoutParams) param.args[0]).layoutInDisplayCutoutMode = 3;
                            } catch (Throwable ignored) {
                            }
                        }
                    });
            XposedHelpers.findAndHookMethod(android.view.Window.class, "addFlags", int.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        param.args[0] = ((Integer) param.args[0]) | 0x700;
                    } catch (Throwable ignored) {
                    }
                }
            });
            log("codev fullscreen hooks installed");
        } catch (Throwable t) {
            log("codev fullscreen hook fail " + t);
        }
    }

    private static int codevTouchLogs = 0;

    private static void applyCodevFullscreen(android.app.Activity a) {
        if (a == null) return;
        try {
            android.view.Window w = a.getWindow();
            if (w == null) return;
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = 3;
            lp.flags |= 0x700;
            w.setAttributes(lp);
            android.view.View dv = w.getDecorView();
            dv.setSystemUiVisibility(5894);
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false);
                w.setStatusBarColor(0);
                w.setNavigationBarColor(0);
                android.view.WindowInsetsController c = w.getInsetsController();
                if (c != null) {
                    c.hide(android.view.WindowInsets.Type.statusBars()
                            | android.view.WindowInsets.Type.navigationBars());
                    c.setSystemBarsBehavior(2);
                }
            }
        } catch (Throwable t) {
            log("codev fullscreen fail " + t);
        }
    }

    private static void hookCodevRotation(ClassLoader cl) {
        try {
            Class<?> dc = XposedHelpers.findClass("android.view.Display", cl);
            XposedHelpers.findAndHookMethod(dc, "getRotation", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    param.setResult(1);
                }
            });
            log("codev rotation hook -> 1");
        } catch (Throwable t) {
            log("codev rotation hook fail " + t);
        }
    }

    /** 后台线程每 2 秒重读配置；输入路径不做任何 IO。 */
    private static void startWatcher() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                while (true) {
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException e) {
                        return;
                    }
                    try {
                        if (new java.io.File(DISABLE_FILE).exists()) {
                            active = false;
                            continue;
                        }
                        RatioConfig.Spec s = RatioConfig.read(pkg);
                        if (s != null) {
                            spec = s;
                            if (s.isOff()) active = false;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }, "df43-cfg");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------ 反射字段（只解析一次）

    private void resolveFields(ClassLoader cl) {
        if (fieldResolved) return;
        try {
            fReqW = SurfaceView.class.getDeclaredField("mRequestedWidth");
            fReqW.setAccessible(true);
            fReqH = SurfaceView.class.getDeclaredField("mRequestedHeight");
            fReqH.setAccessible(true);
        } catch (Throwable t) {
            try {
                fReqW = SurfaceView.class.getDeclaredField("mSurfaceWidth");
                fReqW.setAccessible(true);
                fReqH = SurfaceView.class.getDeclaredField("mSurfaceHeight");
                fReqH.setAccessible(true);
            } catch (Throwable t2) {
                log("no SurfaceView size field: " + t2);
            }
        }
        try {
            Class<?> stageCls = Class.forName("android.view.ViewRootImpl$EarlyPostImeInputStage");
            for (Field f : stageCls.getDeclaredFields()) {
                if (f.getType().getName().equals("android.view.ViewRootImpl")) {
                    f.setAccessible(true);
                    fStageViewRoot = f;
                    break;
                }
            }
            Class<?> vrCls = Class.forName("android.view.ViewRootImpl");
            for (Field f : vrCls.getDeclaredFields()) {
                if (f.getName().equals("mView") && View.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    fViewRootView = f;
                    break;
                }
            }
            if (fViewRootView == null) {
                for (Field f : vrCls.getDeclaredFields()) {
                    if (View.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        fViewRootView = f;
                        break;
                    }
                }
            }
            Class<?> qCls = Class.forName("android.view.ViewRootImpl$QueuedInputEvent");
            for (Field f : qCls.getDeclaredFields()) {
                if (InputEvent.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    fQueuedEvent = f;
                    break;
                }
            }
        } catch (Throwable t) {
            log("field resolve failed: " + t);
        }
        fieldResolved = true;
    }

    private static int[] targetFor(int viewW, int viewH) {
        RatioConfig.Spec sp = spec;
        int w = sp.w, h = sp.h;
        if (viewW > 0 && viewH > 0) {
            boolean viewPortrait = viewH > viewW;
            boolean targetPortrait = h > w;
            if (viewPortrait != targetPortrait) return new int[]{h, w};
        }
        return new int[]{w, h};
    }

    // ------------------------------------------------------------ 一、缓冲区（无黑边）

    private void hookSurfaceView() {
        if (fReqW == null || fReqH == null) return;
        try {
            XposedHelpers.findAndHookMethod(SurfaceView.class, "updateSurface", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    SurfaceView sv = (SurfaceView) param.thisObject;
                    try {
                        if (!active) return;
                        RatioConfig.Spec sp = spec;
                        if (sp == null || sp.isOff()) return;
                        if (!onMainDisplay(sv)) return;

                        int vw = sv.getWidth();
                        int vh = sv.getHeight();
                        // 只处理横屏大画面，避免误伤小 SurfaceView / 竖屏界面
                        if (vw < 800 || vh < 500 || vw <= vh) return;

                        // 第一次就改：等稳定一次再改会让游戏先用原生尺寸创建渲染表面（Vulkan 交换链），
                        // 之后再改尺寸可能变黑屏（无畏契约）。这里尺寸已经过横屏大画面检查，直接改。
                        PATCH_STATE.put(sv, new int[]{vw, vh});

                        int[] tgt = targetFor(vw, vh);
                        int curW = fReqW.getInt(sv);
                        int curH = fReqH.getInt(sv);
                        if (curW == tgt[0] && curH == tgt[1]) return;

                        param.setObjectExtra("ow", curW);
                        param.setObjectExtra("oh", curH);
                        param.setObjectExtra("tw", tgt[0]);
                        param.setObjectExtra("th", tgt[1]);
                        param.setObjectExtra("patched", Boolean.TRUE);
                        fReqW.setInt(sv, tgt[0]);
                        fReqH.setInt(sv, tgt[1]);
                    } catch (Throwable ignored) {
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.getObjectExtra("patched") == null) return;
                    SurfaceView sv = (SurfaceView) param.thisObject;
                    try {
                        fReqW.setInt(sv, (Integer) param.getObjectExtra("ow"));
                        fReqH.setInt(sv, (Integer) param.getObjectExtra("oh"));

                        int tw = (Integer) param.getObjectExtra("tw");
                        int th = (Integer) param.getObjectExtra("th");
                        SurfaceHolder h = sv.getHolder();
                        Rect r = h == null ? null : h.getSurfaceFrame();
                        if (r != null && r.width() == tw && r.height() == th) {
                            SURFACE_TARGET.put(sv, new int[]{tw, th});
                            log("buffer " + r.width() + "x" + r.height()
                                    + " view " + sv.getWidth() + "x" + sv.getHeight());
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable t) {
            log("updateSurface hook failed: " + t);
        }
    }

    private static boolean onMainDisplay(SurfaceView sv) {
        try {
            android.view.Display d = sv.getDisplay();
            return d != null && d.getDisplayId() == 0;
        } catch (Throwable t) {
            return true;
        }
    }

    // ------------------------------------------------------------ 二、触摸映射

    private void hookTouchStage(ClassLoader cl) {
        Class<?> stage;
        try {
            stage = XposedHelpers.findClass("android.view.ViewRootImpl$EarlyPostImeInputStage", cl);
        } catch (Throwable t) {
            log("no EarlyPostImeInputStage: " + t);
            return;
        }
        int hooked = 0;
        for (final Method m : stage.getDeclaredMethods()) {
            if (!"processPointerEvent".equals(m.getName())) continue;
            try {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        RatioConfig.Spec sp = spec;
                        if (!active || sp == null || sp.isOff() || !sp.mapTouch) return;
                        if (SURFACE_TARGET.isEmpty()) return;
                        try {
                            Fast f = FAST.get();
                            Object stageObj = param.thisObject;
                            if (stageObj != f.stage) {
                                f.stage = stageObj;
                                f.root = null;
                                f.sv = null;
                            }
                            if (sp.w != f.specW || sp.h != f.specH) {
                                f.specW = sp.w;
                                f.specH = sp.h;
                                f.sv = null;
                            }
                            if (f.root == null) {
                                f.root = extractRootView(stageObj);
                                if (f.root == null) return;
                            }
                            MotionEvent ev = extractEvent(param);
                            if (ev == null) return;

                            int eid = System.identityHashCode(ev);
                            float ex = ev.getX(), ey = ev.getY();
                            if (eid == f.lastEventId && ex == f.lastX && ey == f.lastY) return;

                            SurfaceView sv = f.sv;
                            if (sv == null || !sv.isShown()
                                    || sv.getWidth() != f.vw || sv.getHeight() != f.vh) {
                                sv = pickSurfaceView(f.root);
                                f.sv = sv;
                                if (sv == null) return;
                                int[] tgt = SURFACE_TARGET.get(sv);
                                if (tgt == null) return;
                                int vw = sv.getWidth(), vh = sv.getHeight();
                                if (vw <= 0 || vh <= 0) return;
                                int[] loc = new int[2];
                                sv.getLocationInWindow(loc);
                                f.vw = vw;
                                f.vh = vh;
                                f.tw = tgt[0];
                                f.th = tgt[1];
                                f.sx = tgt[0] / (float) vw;
                                f.sy = tgt[1] / (float) vh;
                                f.offX = loc[0];
                                f.offY = loc[1];
                            }

                            float sx = f.sx, sy = f.sy;
                            Matrix mx = f.matrix;
                            mx.reset();
                            mx.setScale(sx, sy);
                            mx.postTranslate(-f.offX * sx + sp.dx, -f.offY * sy + sp.dy);
                            ev.transform(mx);

                            f.lastEventId = eid;
                            f.lastX = ev.getX();
                            f.lastY = ev.getY();
                        } catch (Throwable ignored) {
                        }
                    }
                });
                hooked++;
            } catch (Throwable t) {
                log("processPointerEvent hook failed: " + t);
            }
        }
        log("touch stage hooked=" + hooked);
    }

    private static MotionEvent extractEvent(XC_MethodHook.MethodHookParam param) {
        Object[] args = param.args;
        if (args == null) return null;
        for (int i = 0; i < args.length; i++) {
            Object o = args[i];
            if (o instanceof MotionEvent) return (MotionEvent) o;
        }
        if (fQueuedEvent != null) {
            for (int i = 0; i < args.length; i++) {
                Object o = args[i];
                if (o == null) continue;
                try {
                    Object e = fQueuedEvent.get(o);
                    if (e instanceof MotionEvent) return (MotionEvent) e;
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private static View extractRootView(Object stageObj) {
        if (stageObj == null) return null;
        try {
            if (fStageViewRoot != null && fViewRootView != null) {
                Object vr = fStageViewRoot.get(stageObj);
                if (vr == null) return null;
                Object v = fViewRootView.get(vr);
                if (v instanceof View) return (View) v;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static SurfaceView pickSurfaceView(View v) {
        SurfaceView[] best = new SurfaceView[1];
        long[] bestArea = new long[]{-1};
        collect(v, best, bestArea);
        return best[0];
    }

    private static void collect(View v, SurfaceView[] best, long[] bestArea) {
        if (v == null) return;
        if (v instanceof SurfaceView) {
            SurfaceView sv = (SurfaceView) v;
            if (SURFACE_TARGET.containsKey(sv) && sv.isShown()) {
                long area = (long) sv.getWidth() * sv.getHeight();
                if (area > bestArea[0]) {
                    bestArea[0] = area;
                    best[0] = sv;
                }
            }
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                collect(g.getChildAt(i), best, bestArea);
            }
        }
    }

    private static void log(String msg) {
        if (logBudget-- <= 0) return;
        try {
            XposedBridge.log(TAG + msg);
        } catch (Throwable ignored) {
        }
    }
}
