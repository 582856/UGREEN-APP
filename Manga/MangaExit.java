package zephyr.ugmanga;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

public final class MangaExit {
    private static final String MANUAL = "manual_login";
    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("manga-navigation", Context.MODE_PRIVATE);
    }

    public static boolean close(Context context) {
        if (!(context instanceof Activity)) return false;
        Activity activity = (Activity) context;
        if (!"ug_comic".equals(activity.getIntent().getStringExtra("path"))) return false;
        prefs(activity).edit().putBoolean(MANUAL, true).commit();
        Intent login = new Intent().setClassName(activity.getPackageName(),
                "com.ugreen.modulescore.login.ui.activity.LoginActivity");
        login.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        activity.startActivity(login);
        activity.overridePendingTransition(0, 0);
        return true;
    }

    public static boolean manual(Context context) {
        return context != null && prefs(context).getBoolean(MANUAL, false);
    }

    public static void connected(Context context) {
        MangaSplit.register(((Activity) context).getApplication());
        if (manual(context)) prefs(context).edit().remove(MANUAL).commit();
    }
}
