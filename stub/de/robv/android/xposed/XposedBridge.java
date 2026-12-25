package de.robv.android.xposed;

import java.lang.reflect.Member;

/** 编译期 stub：运行时由 LSPosed 提供真实实现。 */
public final class XposedBridge {
    private XposedBridge() {}
    public static void log(String text) { throw new RuntimeException("stub"); }
    public static void log(Throwable t) { throw new RuntimeException("stub"); }
    public static XC_MethodHook.Unhook hookMethod(Member hookMethod, XC_MethodHook callback) { throw new RuntimeException("stub"); }
    public static java.util.Set<XC_MethodHook.Unhook> hookAllMethods(Class<?> hookClass, String methodName, XC_MethodHook callback) { throw new RuntimeException("stub"); }
    public static java.util.Set<XC_MethodHook.Unhook> hookAllConstructors(Class<?> hookClass, XC_MethodHook callback) { throw new RuntimeException("stub"); }
}
