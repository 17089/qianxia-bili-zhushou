package com.qxblzs.qianxia7;

import android.content.Context;
import android.content.ContextWrapper;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.view.InputEvent;
import android.view.MotionEvent;
import android.view.Surface;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * Root 端服务（su + app_process 启动）：
 *   app_process -Djava.class.path=<apk> /system/bin com.qxblzs.qianxia7.ShellInj
 *
 * 1) 拿 Context → DisplayManager（ActivityThread 的 systemMain 在 MIUI 上会因主题文件抛异常，
 *    所以先用 currentActivityThread 的 systemContext；拿不到就构造一个最小 ContextWrapper 反射 new DisplayManager(ctx)）
 * 2) 用 ServiceManager.addService("qxblzs.vd", binder) 注册 Binder 服务
 * 3) App（MirrorActivity）通过 Binder 调：
 *    TX_SETUP  : 传 Surface + 宽高 + density + flags → 创建虚拟屏（4:3），返回 displayId
 *    TX_TOUCH  : 传 MotionEvent → 反射 InputManager.injectInputEvent 注入虚拟屏
 *    TX_RELEASE: 释放虚拟屏
 */
public final class ShellInj {

    public static final String SERVICE = "qxblzs.vd";
    public static final String DESCRIPTOR = "com.qxblzs.qianxia7.VD";
    public static final int TX_SETUP = 1;
    public static final int TX_TOUCH = 2;
    public static final int TX_RELEASE = 3;
    public static final int TX_PING = 4;

    private static DisplayManager dm;
    private static VirtualDisplay vd;
    private static volatile long lastCall = System.currentTimeMillis();

    private static void plog(String s) {
        try {
            java.io.FileWriter fw = new java.io.FileWriter("/data/local/tmp/df43shell.log", true);
            fw.write(System.currentTimeMillis() + " " + s + "\n");
            fw.close();
        } catch (Throwable ignored) {
        }
        try {
            android.util.Log.i("DF43SHELL", s);
        } catch (Throwable ignored) {
        }
    }

    public static void main(String[] args) {
        dm = getDisplayManager();
        if (dm == null) {
            plog("DF43SHELL: no DisplayManager");
            return;
        }
        plog("DF43SHELL: dm ok " + dm);
        initInject();

        Binder binder = new Binder() {
            @Override
            protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
                lastCall = System.currentTimeMillis();
                try {
                    if (code == TX_SETUP) {
                        data.enforceInterface(DESCRIPTOR);
                        Surface surface = null;
                        if (data.readInt() != 0) {
                            surface = Surface.CREATOR.createFromParcel(data);
                        }
                        int w = data.readInt();
                        int h = data.readInt();
                        int density = data.readInt();
                        int flg = data.readInt();
                        int rot = data.readInt();
                        int frameRate = data.readInt();
                        String name = data.readString();
                        synchronized (ShellInj.class) {
                            releaseLocked();
                            vd = dm.createVirtualDisplay(name != null ? name : "df43_vd",
                                    w, h, density, surface, flg);
                            if (rot >= 0) {
                                try {
                                    java.lang.reflect.Method sr = VirtualDisplay.class
                                            .getMethod("setRotation", int.class);
                                    sr.invoke(vd, rot);
                                    plog("DF43SHELL: setRotation " + rot);
                                } catch (Throwable tt) {
                                    plog("DF43SHELL: setRotation err " + tt);
                                }
                            }
                            if (frameRate > 0) {
                                try {
                                    java.lang.reflect.Method sf = VirtualDisplay.class
                                            .getMethod("setLimitedFrameRate", int.class);
                                    sf.invoke(vd, frameRate);
                                    plog("DF43SHELL: setLimitedFrameRate " + frameRate);
                                    // setLimitedFrameRate 只改 mMode，不清 DisplayDeviceInfo 缓存（mInfo），
                                    // 用 resize 抖动一下：resizeLocked 会 mInfo=null 并保留当前 refresh 重建 mMode
                                    try {
                                        vd.resize(w + 1, h, density);
                                        vd.resize(w, h, density);
                                        plog("DF43SHELL: resize bounce ok");
                                    } catch (Throwable t2) {
                                        plog("DF43SHELL: resize bounce err " + t2);
                                    }
                                } catch (Throwable tt) {
                                    plog("DF43SHELL: setLimitedFrameRate err " + tt);
                                }
                            }
                        }
                        int id = vd.getDisplay().getDisplayId();
                        reply.writeNoException();
                        reply.writeInt(id);
                        plog("DF43SHELL: vd created id=" + id + " " + w + "x" + h + " flags=" + flg + " rot=" + rot);
                        return true;
                    }
                    if (code == TX_TOUCH) {
                        data.enforceInterface(DESCRIPTOR);
                        int displayId = data.readInt();
                        MotionEvent ev = MotionEvent.CREATOR.createFromParcel(data);
                        inject(displayId, ev);
                        ev.recycle();
                        return true;
                    }
                    if (code == TX_RELEASE) {
                        data.enforceInterface(DESCRIPTOR);
                        synchronized (ShellInj.class) {
                            releaseLocked();
                        }
                        reply.writeNoException();
                        return true;
                    }
                    if (code == TX_PING) {
                        data.enforceInterface(DESCRIPTOR);
                        reply.writeInt(1);
                        return true;
                    }
                } catch (Throwable t) {
                    plog("DF43SHELL: tx " + code + " err " + t);
                    t.printStackTrace();
                    try {
                        reply.writeNoException();
                        reply.writeInt(-1);
                    } catch (Throwable ignored) {
                    }
                }
                return true;
            }
        };

        try {
            Class<?> smc = Class.forName("android.os.ServiceManager");
            Method add = smc.getDeclaredMethod("addService", String.class, IBinder.class);
            add.setAccessible(true);
            add.invoke(null, SERVICE, binder);
            plog("DF43SHELL: registered " + SERVICE);
        } catch (Throwable t) {
            plog("DF43SHELL: addService fail " + t);
            t.printStackTrace(System.out);
            return;
        }

        while (true) {
            try {
                Thread.sleep(1000);
            } catch (InterruptedException ignored) {
            }
            if (System.currentTimeMillis() - lastCall > 24 * 60 * 60 * 1000) {
                plog("DF43SHELL: idle timeout, exit");
                synchronized (ShellInj.class) {
                    releaseLocked();
                }
                return;
            }
        }
    }

    private static DisplayManager getDisplayManager() {
        // 1) 先试系统 Context
        Context ctx = null;
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method cur = at.getDeclaredMethod("currentActivityThread");
            cur.setAccessible(true);
            Object thread = cur.invoke(null);
            if (thread != null) {
                Method gsc = at.getDeclaredMethod("getSystemContext");
                gsc.setAccessible(true);
                ctx = (Context) gsc.invoke(thread);
            }
        } catch (Throwable t) {
            plog("DF43SHELL: sysctx fail " + t);
        }
        if (ctx != null) {
            try {
                DisplayManager d = (DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
                if (d != null) {
                    plog("DF43SHELL: dm from system ctx");
                    return d;
                }
            } catch (Throwable t) {
                plog("DF43SHELL: dm sysctx fail " + t);
            }
        }
        // 2) 最小假 Context（只给 DisplayManager(Context) 用）
        //    注意：DisplayManagerService 会 validatePackageName(callingUid, packageName)，
        //    ShellInj 以 uid 1000 (system) 运行，uid 1000 的包名是 "android"，所以这里要用 android。
        try {
            Context fake = new ContextWrapper(null) {
                @Override
                public String getPackageName() {
                    return "android";
                }

                @Override
                public String getOpPackageName() {
                    return "android";
                }

                @Override
                public Context getApplicationContext() {
                    return this;
                }
            };
            Class<?> dmc = Class.forName("android.hardware.display.DisplayManager");
            Constructor<?> c = dmc.getDeclaredConstructor(Context.class);
            c.setAccessible(true);
            DisplayManager d = (DisplayManager) c.newInstance(fake);
            plog("DF43SHELL: dm from fake ctx");
            return d;
        } catch (Throwable t) {
            plog("DF43SHELL: fake ctx fail " + t);
            t.printStackTrace(System.out);
            return null;
        }
    }

    private static void releaseLocked() {
        if (vd != null) {
            try {
                vd.release();
            } catch (Throwable ignored) {
            }
            vd = null;
        }
    }

    // 触摸注入用的反射对象全部缓存（原来每个 touch 事件都要 findMethod/Class.forName，几十次反射很费时）
    private static volatile boolean injectReady = false;
    private static Method mSetDisplayId;
    private static Method mInjectInputEvent;
    private static Object inputManagerInst;

    private static void initInject() {
        try {
            Class<?> im = Class.forName("android.hardware.input.InputManager");
            Method gi = im.getMethod("getInstance");
            inputManagerInst = gi.invoke(null);
            mInjectInputEvent = im.getMethod("injectInputEvent", InputEvent.class, int.class);
            mSetDisplayId = MotionEvent.class.getDeclaredMethod("setDisplayId", int.class);
            mSetDisplayId.setAccessible(true);
            injectReady = true;
            plog("DF43SHELL: inject refs cached");
        } catch (Throwable t) {
            plog("DF43SHELL: initInject err " + t);
        }
    }

    private static void inject(int displayId, MotionEvent ev) {
        if (!injectReady) return;
        try {
            mSetDisplayId.invoke(ev, displayId);
            Object r = mInjectInputEvent.invoke(inputManagerInst, ev, 0);
            plog("DF43SHELL: inject ret=" + r + " disp=" + displayId + " act=" + ev.getActionMasked());
        } catch (Throwable t) {
            plog("DF43SHELL: inject err " + t);
        }
    }
}
