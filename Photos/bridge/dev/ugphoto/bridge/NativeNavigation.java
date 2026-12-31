package dev.ugphoto.bridge;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * 1.22.0 navigation bridge:
 * - Preserves official SplashActivity -> LocalDeviceConnectingActivity cold-start flow.
 * - Redirects HomeActivity / DesktopMainActivity straight into AlbumHomeActivity.
 * - Redirects album close button to official 1.22.0 LoginActivity with manual-login guard.
 */
public final class NativeNavigation {
    private static final String TAG = "UgPhotoNav";
    public static final String MANUAL_LOGIN = "manual_login";
    private static final String OFFICIAL_LOGIN = "com.ugreen.modulescore.login.ui.activity.LoginActivity";

    public static boolean shouldRedirectMain(Activity activity) {
        return NativeSession.hasSession();
    }

    public static void redirectMain(Activity activity) {
        try {
            activity.getSharedPreferences("ugphoto-login", Context.MODE_PRIVATE).edit()
                    .putBoolean(MANUAL_LOGIN, false).commit();
        } catch (Exception ignored) { }
        NativeSession.openAlbum(activity);
        activity.finish();
        activity.overridePendingTransition(0, 0);
    }

    /** If the user explicitly exited to login, do not auto-connect on next cold start. */
    public static boolean interceptColdStart(Activity activity, Object decision) {
        try {
            if (activity == null || decision == null) return false;
            if (!decision.getClass().getName().equals("oq9")) return false;
            boolean manual = activity.getSharedPreferences("ugphoto-login", Context.MODE_PRIVATE)
                    .getBoolean(MANUAL_LOGIN, false);
            if (!manual) return false;
            openOfficialLogin(activity);
            activity.finish();
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Cold-start guard skipped: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private static void openOfficialLogin(Context context) {
        try {
            Intent intent = new Intent()
                    .setClassName(context.getPackageName(), OFFICIAL_LOGIN)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            context.startActivity(intent);
            if (context instanceof Activity) ((Activity) context).overridePendingTransition(0, 0);
        } catch (Exception e) {
            try {
                Class<?> q7p = Class.forName("q7p");
                q7p.getMethod("k", Activity.class, Class.forName("com.ugreen.modulescore.login.ui.activity.forceotp.j"), int.class)
                        .invoke(null, context, null, 6);
            } catch (Exception fallback) {
                Log.w(TAG, "Official login launch failed: " + fallback.getClass().getSimpleName());
            }
        }
    }

    public static void closeModule(Object manager, Context context) {
        if (context instanceof Activity
                && context.getClass().getName().startsWith("com.ugreen.modulescore.album.")) {
            SessionServices.disconnect();
            context.getSharedPreferences("ugphoto-login", Context.MODE_PRIVATE).edit()
                    .putBoolean(MANUAL_LOGIN, true).commit();
            openOfficialLogin(context);
            return;
        }
        try {
            NativeSession.call(manager, "ugphoto$original$d", context);
        } catch (Exception e) {
            if (context instanceof Activity) ((Activity) context).finish();
        }
    }
}
