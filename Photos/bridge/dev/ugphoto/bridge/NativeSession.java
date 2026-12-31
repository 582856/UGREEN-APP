package dev.ugphoto.bridge;

import android.app.Activity;
import android.content.Intent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Bridge helpers for the 1.22.0 native runtime. */
final class NativeSession {
    static Class<?> type(String name) throws Exception { return Class.forName(name); }

    static Object singleton(String name) throws Exception {
        Class<?> cls = type(name);
        for (Field field : cls.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == cls) {
                field.setAccessible(true);
                return field.get(null);
            }
        }
        throw new NoSuchFieldException(name + " singleton");
    }

    static Object staticField(String className, String fieldName) throws Exception {
        Field f = type(className).getDeclaredField(fieldName);
        f.setAccessible(true);
        return f.get(null);
    }

    static void setStaticField(String className, String fieldName, Object value) throws Exception {
        Field f = type(className).getDeclaredField(fieldName);
        f.setAccessible(true);
        f.set(null, value);
    }

    static Object call(Object target, String name, Object... args) throws Exception {
        for (Method method : target.getClass().getMethods()) {
            if (!method.getName().equals(name) || method.getParameterTypes().length != args.length) continue;
            try { return method.invoke(target, args); }
            catch (IllegalArgumentException ignored) { }
        }
        throw new NoSuchMethodException(target.getClass().getName() + "." + name);
    }

    static Object callStatic(String className, String name, Object... args) throws Exception {
        for (Method method : type(className).getMethods()) {
            if (!Modifier.isStatic(method.getModifiers()) || !method.getName().equals(name)
                    || method.getParameterTypes().length != args.length) continue;
            try { return method.invoke(null, args); }
            catch (IllegalArgumentException ignored) { }
        }
        throw new NoSuchMethodException(className + "." + name);
    }

    static boolean hasSession() {
        try {
            Object state = singleton("n5u");
            Object has = call(state, "s");
            Object device = staticField("n5u", "k");
            Object login = call(state, "p");
            return Boolean.TRUE.equals(has) && device != null && login != null;
        } catch (Exception e) {
            return false;
        }
    }

    static void openAlbum(Activity activity) {
        try { SessionServices.prepare(activity); }
        catch (Exception e) {
            android.util.Log.w("UgPhotoSession", "native services will retry on album resume");
        }
        Intent intent = new Intent().setClassName(activity.getPackageName(),
                "com.ugreen.modulescore.album.ui.home.AlbumHomeActivity");
        FolderMemory.prepareLaunch(activity, intent);
        activity.startActivity(intent);
    }
}
