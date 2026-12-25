package de.robv.android.xposed;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** 编译期 stub：运行时由 LSPosed 提供真实实现。 */
public final class XposedHelpers {
    private XposedHelpers() {}

    public static Class<?> findClass(String className, ClassLoader classLoader) { throw new RuntimeException("stub"); }
    public static Class<?> findClassIfExists(String className, ClassLoader classLoader) { throw new RuntimeException("stub"); }

    public static Field findField(Class<?> clazz, String fieldName) { throw new RuntimeException("stub"); }
    public static Field findFieldIfExists(Class<?> clazz, String fieldName) { throw new RuntimeException("stub"); }
    public static Field findFirstFieldByExactType(Class<?> clazz, Class<?> type) { throw new RuntimeException("stub"); }

    public static Object getObjectField(Object obj, String fieldName) { throw new RuntimeException("stub"); }
    public static void setObjectField(Object obj, String fieldName, Object value) { throw new RuntimeException("stub"); }
    public static int getIntField(Object obj, String fieldName) { throw new RuntimeException("stub"); }
    public static void setIntField(Object obj, String fieldName, int value) { throw new RuntimeException("stub"); }
    public static boolean getBooleanField(Object obj, String fieldName) { throw new RuntimeException("stub"); }
    public static void setBooleanField(Object obj, String fieldName, boolean value) { throw new RuntimeException("stub"); }

    public static Object getObjectField(Object obj, Class<?> clazz, String fieldName) { throw new RuntimeException("stub"); }
    public static Object getAdditionalInstanceField(Object obj, String key) { throw new RuntimeException("stub"); }
    public static Object setAdditionalInstanceField(Object obj, String key, Object value) { throw new RuntimeException("stub"); }

    public static Object callMethod(Object obj, String methodName, Object... args) { throw new RuntimeException("stub"); }
    public static Object callStaticMethod(Class<?> clazz, String methodName, Object... args) { throw new RuntimeException("stub"); }
    public static Object newInstance(Class<?> clazz, Object... args) { throw new RuntimeException("stub"); }

    public static XC_MethodHook.Unhook findAndHookMethod(Class<?> clazz, String methodName, Object... parameterTypesAndCallback) { throw new RuntimeException("stub"); }
    public static XC_MethodHook.Unhook findAndHookMethod(String className, ClassLoader classLoader, String methodName, Object... parameterTypesAndCallback) { throw new RuntimeException("stub"); }
    public static XC_MethodHook.Unhook findAndHookConstructor(Class<?> clazz, Object... parameterTypesAndCallback) { throw new RuntimeException("stub"); }
    public static XC_MethodHook.Unhook hookAllMethods(Class<?> clazz, String methodName, XC_MethodHook callback) { throw new RuntimeException("stub"); }
    public static XC_MethodHook.Unhook hookAllConstructors(Class<?> clazz, XC_MethodHook callback) { throw new RuntimeException("stub"); }
    public static Method findMethodExact(Class<?> clazz, String methodName, Object... parameterTypes) { throw new RuntimeException("stub"); }
    public static Constructor<?> findConstructorExact(Class<?> clazz, Object... parameterTypes) { throw new RuntimeException("stub"); }
}
