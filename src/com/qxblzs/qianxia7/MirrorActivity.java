package com.qxblzs.qianxia7;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;

import java.lang.reflect.Method;

/**
 * 无畏契约 4:3「专用屏」：
 *
 *  1. 本 Activity 在物理屏全屏显示 TextureView；
 *  2. 通过 root 服务（ShellInj，app_process 起，Binder 服务 qxblzs.vd）创建受信任虚拟屏（4:3，1440x1080），
 *     输出 Surface 来自 TextureView 的 SurfaceTexture（镜像画面铺满 → 无黑边）；
 *  3. root 服务用 am start --display <虚拟屏id> 把游戏拉进虚拟屏（游戏按 4:3 渲染）；
 *  4. 物理屏上的触摸由 TextureView 收到，坐标按 虚拟屏宽高/View 宽高 缩放成游戏坐标，
 *     通过 Binder 发给 root 服务，反射 InputManager.injectInputEvent 注入虚拟屏（触摸正确）。
 */
public class MirrorActivity extends Activity {

    private static final int VW = 1440;
    private static final int VH = 1080;
    private static final int VDENSITY = 320;
    // 虚拟屏 1440x1080，rotation=0（v2.28 的 setRotation 方案会造成花屏/放大，已回退）。
    // 触控方向问题改在 Hook.java 里把游戏进程的 Display.getRotation() 返回 1（和真机横屏一致）来修
    private static final int VD_W = 1440;
    private static final int VD_H = 1080;
    private static final int VD_ROT = -1;
    // 虚拟屏刷新率：默认只有 60Hz（游戏里「高帧率」打不开）。用隐藏 API VirtualDisplay.setLimitedFrameRate(120)
    // 把虚拟屏 mode 改成 120fps（K50U 屏支持 120）
    private static final int VD_FPS = 120;
    // 虚拟屏 flags：PUBLIC(1) | TRUSTED(1024) —— 受信任的公共虚拟屏，别的 App 的 Activity 才允许被拉上去
    private static final int VD_FLAGS = 1 | 1024;
    private static final String SERVICE = "qxblzs.vd";
    private static final String DESCRIPTOR = "com.qxblzs.qianxia7.VD";
    private static final int TX_SETUP = 1;
    private static final int TX_TOUCH = 2;
    private static final int TX_RELEASE = 3;
    private static final int TX_PING = 4;

    private SurfaceView surfaceView;
    private int vdId = -1;
    private String pkg;
    private IBinder service;
    private Surface vdSurface;
    private volatile boolean setupStarted;
    private boolean szMode = false;
    private final Matrix fillMatrix = new Matrix();
    private final Matrix touchMatrix = new Matrix();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        // 允许画面铺进刘海/挖孔区：否则窗口左边被切出 88px 的黑边（mAppBounds 从 x=88 开始）
        try {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            getWindow().setAttributes(lp);
        } catch (Throwable ignored) {
        }
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        if (getActionBar() != null) getActionBar().hide();

        pkg = getIntent() != null ? getIntent().getStringExtra("pkg") : null;
        if (pkg == null || pkg.length() == 0) pkg = "com.tencent.tmgp.codev";
        szMode = "shizuku".equals(getSharedPreferences("config", MODE_PRIVATE).getString("runMode", "root_lsp"));
        android.util.Log.i("DF43MIRROR", "runMode=" + (szMode ? "shizuku" : "root_lsp"));

        // 「原画图层直显」：不用 TextureView 中转重绘，SurfaceView 的 Surface 本身就是 SurfaceFlinger 里的一层，
        // 虚拟屏画面直接进那一层（SurfaceFlinger 直接合成，不经 App 的 View 画笔）→ 少 1~2 帧延迟
        surfaceView = new SurfaceView(this);
        surfaceView.setKeepScreenOn(true);
        surfaceView.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                android.util.Log.i("DF43MIRROR", "surface created");
                try {
                    setup(holder.getSurface());
                } catch (Throwable t) {
                    android.util.Log.i("DF43MIRROR", "setup failed", t);
                }
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
                android.util.Log.i("DF43MIRROR", "surface changed " + width + "x" + height);
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                teardown();
            }
        });
        surfaceView.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    // 不批处理：来一个点送一个点（降低触控延迟、提高有效采样率）
                    v.requestUnbufferedDispatch(event);
                }
                forwardTouch(event);
                return true;
            }
        });
        // SurfaceView 按 1440x1080 布局（=虚拟屏坐标），再用 View scale 拉伸铺满整个 2712x1220 窗口
        final android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.addView(surfaceView, new android.widget.FrameLayout.LayoutParams(VW, VH));
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b,
                                       int ol, int ot, int or, int ob) {
                if (r - l <= 0 || b - t <= 0) return;
                surfaceView.setPivotX(0);
                surfaceView.setPivotY(0);
                surfaceView.setScaleX((r - l) / (float) VW);
                surfaceView.setScaleY((b - t) / (float) VH);
            }
        });
        setContentView(root);
        startGameWatchdog();
    }

    /** 游戏进程没了（用户退出游戏）→ 自动关掉镜像界面，回到助手。 */
    private void startGameWatchdog() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    // 用一条常驻 su shell 循环查 pidof；以前每 2 秒新起一个 su 进程（每 2 秒 CPU 尖峰）会周期性掉帧
                    Process p = shExec("while true; do pidof " + pkg + " >/dev/null 2>&1 || echo DF43GONE; sleep 3; done # DF43WATCHDOG");
                    java.io.BufferedReader r = new java.io.BufferedReader(
                            new java.io.InputStreamReader(p.getInputStream()));
                    int gone = 0;
                    String line;
                    while ((line = r.readLine()) != null) {
                        if (line.contains("DF43GONE")) gone++;
                        else gone = 0;
                        if (gone >= 3) {
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    finish();
                                }
                            });
                            return;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private synchronized void setup(Surface st) {
        if (setupStarted) return;
        setupStarted = true;
        android.util.Log.i("DF43MIRROR", "setup vd " + VW + "x" + VH + " pkg=" + pkg);

        // 清掉旧版 wm size 覆盖（若有）
        try {
            Process p = shExec("wm size reset");
            p.waitFor();
        } catch (Throwable ignored) {
        }

        startHelper();

        // 等 root 服务注册好（Binder 服务 qxblzs.vd）
        IBinder b = null;
        for (int i = 0; i < 150 && b == null; i++) {
            b = getService();
            if (b == null) {
                try { Thread.sleep(100); } catch (InterruptedException ignored) {}
            }
        }
        service = b;
        android.util.Log.i("DF43MIRROR", "service=" + (service != null));
        if (service == null) return;

        // 创建虚拟屏（Surface 来自 SurfaceView 的 SurfaceHolder）
        vdSurface = st;
        try {
            Parcel data = Parcel.obtain();
            Parcel reply = Parcel.obtain();
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(1);
            vdSurface.writeToParcel(data, 0);
            data.writeInt(VD_W);
            data.writeInt(VD_H);
            data.writeInt(VDENSITY);
            data.writeInt(VD_FLAGS);
            data.writeInt(VD_ROT);
            data.writeInt(VD_FPS);
            data.writeString("df43_codev");
            service.transact(TX_SETUP, data, reply, 0);
            reply.readException();
            vdId = reply.readInt();
            reply.recycle();
            data.recycle();
        } catch (Throwable t) {
            android.util.Log.i("DF43MIRROR", "TX_SETUP failed", t);
            return;
        }
        android.util.Log.i("DF43MIRROR", "vdId=" + vdId);

        // QQ登录 等页面会请求竖屏 → 系统把虚拟屏旋转成 1080x1440（画面变窄、两边大黑边）。
        // 给这个虚拟屏设 ignore-orientation-request → 忽略 App 的竖屏请求，虚拟屏保持 1440x1080。
        try {
            Process op = shExec("wm set-ignore-orientation-request -d " + vdId + " true");
            op.waitFor();
            android.util.Log.i("DF43MIRROR", "ignore-orientation-request set for " + vdId);
        } catch (Throwable t) {
            android.util.Log.i("DF43MIRROR", "ignore-orientation-request failed", t);
        }

        // 在虚拟屏上启动游戏
        try {
            Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
            ComponentName cn = li != null ? li.getComponent() : null;
            if (cn == null) {
                android.util.Log.i("DF43MIRROR", "no launcher for " + pkg);
                return;
            }
            String cmd = "am start --display " + vdId + " -n " + cn.flattenToString();
            Process p = shExec("am start --display " + vdId + " -n " + cn.flattenToString());
            p.waitFor();
            android.util.Log.i("DF43MIRROR", "launched " + cn.flattenToString());
        } catch (Throwable t) {
            android.util.Log.i("DF43MIRROR", "launch failed", t);
        }
    }

    private void startHelper() {
        try {
            // 先清掉上一次遗留的 ShellInj（多次启动会累积多个 app_process，占内存还可能拖慢帧率）
            // 注意不要在这里杀 DF43WATCHDOG：本轮的 watchdog 刚在 onCreate 里起好了
            try {
                shExec("pkill -f '[c]om.df43.ratio.ShellInj'").waitFor();
            } catch (Throwable ignored) {
            }
            // 允许 untrusted_app 查 qxblzs.vd 这个自定义服务（SELinux 默认拒绝 find）
            // 每次启动都先补一下策略，重启后也有效
            try {
                String patch = "/data/adb/ksud sepolicy patch 'allow untrusted_app default_android_service service_manager find'";
                shExec(patch).waitFor();
            } catch (Throwable ignored) {
            }
            String apk = getPackageCodePath();
            // 以 uid 1000(system) 运行：DisplayManagerService 的 validatePackageName(callingUid, packageName)
            // 只认 uid 自己的包名；uid 1000 的包名是 android，并且系统 uid 持有 ADD_TRUSTED_DISPLAY 等权限
            String cmd = "app_process -Djava.class.path=" + apk
                    + " /system/bin com.qxblzs.qianxia7.ShellInj >/dev/null 2>&1 &";
            if (szMode) {
                shExec("su 1000 -c '" + cmd + "'");
            } else {
                Runtime.getRuntime().exec(new String[]{"su", "1000", "-c", cmd});
            }
        } catch (Throwable t) {
            android.util.Log.i("DF43MIRROR", "helper start failed", t);
        }
    }

    /** 执行一条 shell 命令：ROOT+LSP 模式走 su，Shizuku（adb）模式走 Shizuku.newProcess（shell 权限）。 */
    private Process shExec(String cmd) throws Exception {
        if (szMode) {
            Class<?> sz = Class.forName("rikka.shizuku.Shizuku");
            Method m = sz.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
            m.setAccessible(true);
            return (Process) m.invoke(null, new String[]{"/system/bin/sh", "-c", cmd}, null, null);
        }
        return Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
    }

    private static boolean loggedSvcErr;

    private IBinder getService() {
        try {
            Class<?> smc = Class.forName("android.os.ServiceManager");
            Method get = smc.getDeclaredMethod("getService", String.class);
            get.setAccessible(true);
            return (IBinder) get.invoke(null, SERVICE);
        } catch (Throwable t) {
            if (!loggedSvcErr) {
                loggedSvcErr = true;
                android.util.Log.i("DF43MIRROR", "getService err", t);
            }
            return null;
        }
    }

    private int touchLogs = 0;

    private void forwardTouch(MotionEvent ev) {
        if (service == null || vdId < 0) return;
        try {
            if (touchLogs < 20) {
                touchLogs++;
                android.util.Log.i("DF43MIRROR", "touch act=" + ev.getActionMasked()
                        + " x=" + ev.getX() + " y=" + ev.getY()
                        + " vw=" + surfaceView.getWidth() + " vh=" + surfaceView.getHeight()
                        + " vd=" + vdId);
            }
            MotionEvent e = MotionEvent.obtain(ev);
            int w = surfaceView.getWidth();
            int h = surfaceView.getHeight();
            if (w > 0 && h > 0) {
                touchMatrix.setScale(VW / (float) w, VH / (float) h);
                e.transform(touchMatrix);
            }
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            Parcel data = Parcel.obtain();
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(vdId);
            e.writeToParcel(data, 0);
            e.recycle();
            service.transact(TX_TOUCH, data, null, IBinder.FLAG_ONEWAY);
            data.recycle();
        } catch (Throwable t) {
            android.util.Log.i("DF43MIRROR", "forward failed", t);
        }
    }

    private void teardown() {
        try {
            if (service != null) {
                Parcel data = Parcel.obtain();
                data.writeInterfaceToken(DESCRIPTOR);
                service.transact(TX_RELEASE, data, null, IBinder.FLAG_ONEWAY);
                data.recycle();
            }
        } catch (Throwable ignored) {
        }
        service = null;
        // SurfaceView 的 Surface 由 SurfaceHolder 管，不要主动 release
        vdSurface = null;
        vdId = -1;
        // 收尾：把 watchdog 的常驻 su shell 和 ShellInj 都杀掉，别留一堆进程拖慢手机
        try {
            Process kp = shExec("pkill -f '[D]F43WATCHDOG'; pkill -f '[c]om.df43.ratio.ShellInj'");
            int krc = kp.waitFor();
            android.util.Log.i("DF43MIRROR", "teardown pkill rc=" + krc);
        } catch (Throwable t) {
            android.util.Log.i("DF43MIRROR", "teardown pkill err " + t);
        }
    }

    @Override
    protected void onDestroy() {
        teardown();
        super.onDestroy();
    }
}
