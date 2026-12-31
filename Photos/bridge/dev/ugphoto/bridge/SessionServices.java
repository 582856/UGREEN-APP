package dev.ugphoto.bridge;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import java.lang.reflect.Constructor;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

/** The small part of the 1.22.0 native home runtime needed by the standalone album. */
public final class SessionServices implements Application.ActivityLifecycleCallbacks {
    private static final String TAG = "UgPhotoSession";
    private static SessionServices instance;
    private final Application app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Activity foreground;
    private Object listener;
    private Object lastTransferStatus;
    private boolean transferPrepared;
    private String sessionToken = "", sessionBase = "";
    private long openingAt;
    private Boolean lastReady;

    private SessionServices(Application app) {
        this.app = app;
        app.registerActivityLifecycleCallbacks(this);
    }

    static void prepare(Activity activity) throws Exception {
        if (instance == null) instance = new SessionServices(activity.getApplication());
        restoreClientId(activity);
        if (NativeSession.hasSession()) {
            NativeSession.call(NativeSession.singleton("oxc"), "z", true);
        }
        instance.ensureConnected();
    }

    static void restoreClientId(Context context) throws Exception {
        String current = (String) NativeSession.staticField("n5u", "h");
        if (current == null || current.isEmpty()) {
            String id = context.getSharedPreferences("ugphoto-login", Context.MODE_PRIVATE)
                    .getString("clientId", "");
            if (!id.isEmpty()) NativeSession.setStaticField("n5u", "h", id);
        }
    }

    static void disconnect() {
        if (instance == null) return;
        instance.main.removeCallbacks(instance.poll);
        instance.foreground = null;
        try {
            Object transfers = NativeSession.staticField("sl70", "d");
            Object queue = RotationReflection.field(transfers, "a").get(transfers);
            if (queue != null) {
                Object handler = RotationReflection.field(queue, "b").get(queue);
                Object stopTask = Class.forName("bw90").getConstructor(queue.getClass(), int.class).newInstance(queue, 0);
                NativeSession.call(handler, "post", stopTask);
            }
            Object config = NativeSession.staticField("ul70", "c");
            RotationReflection.field(config, "a").set(config, "");
        } catch (Exception ignored) { Log.w(TAG, "native upload cleanup unavailable"); }
        instance.lastTransferStatus = null;
        instance.transferPrepared = false;
        try { NativeSession.call(socket(), "d"); }
        catch (Exception ignored) { Log.w(TAG, "socket close unavailable"); }
        try { NativeSession.call(NativeSession.singleton("oxc"), "z", false); }
        catch (Exception ignored) { Log.w(TAG, "native route cleanup unavailable"); }
        try {
            Object svc = NativeSession.callStatic("pr60", "a", Class.forName("zwk"), new Object[0]);
            if (svc != null) NativeSession.call(svc, "h", new Object[]{null});
        } catch (Exception ignored) { }
        instance.sessionToken = "";
        instance.sessionBase = "";
        instance.lastReady = null;
    }

    private static final AtomicBoolean modulesQuerying = new AtomicBoolean(false);

    /** Query official /ugreen/v1/app/supportModules so tg2/izi exposes all 1.22.0 album features & settings. */
    static void ensureGalleryModules(Runnable onReady) {
        Runnable finish = onReady == null ? () -> { } : onReady;
        try {
            Object existing = NativeSession.callStatic("izi", "a");
            if (existing != null) { finish.run(); return; }
            if (!NativeSession.hasSession()) { finish.run(); return; }
            if (!modulesQuerying.compareAndSet(false, true)) { finish.run(); return; }
            Handler handler = new Handler(Looper.getMainLooper());
            AtomicBoolean fired = new AtomicBoolean(false);
            Runnable complete = () -> {
                if (fired.compareAndSet(false, true)) {
                    modulesQuerying.set(false);
                    try {
                        Object list = NativeSession.callStatic("izi", "a");
                        int count = list instanceof List ? ((List<?>) list).size() : -1;
                        Log.i(TAG, "galleryModules=" + count);
                    } catch (Exception ignored) { }
                    finish.run();
                }
            };
            handler.postDelayed(complete, 2500);
            Object unit = NativeSession.staticField("hl90", "a");
            Class<?> cvi = Class.forName("cvi");
            Object done = Proxy.newProxyInstance(cvi.getClassLoader(), new Class<?>[]{cvi}, (p, m, a) -> {
                if (m.getName().equals("invoke")) { handler.post(complete); return unit; }
                if (m.getName().equals("hashCode")) return System.identityHashCode(p);
                if (m.getName().equals("equals")) return p == a[0];
                return "UgPhotoModulesDone";
            });
            Class<?> fvi = Class.forName("fvi");
            Object request = Proxy.newProxyInstance(fvi.getClassLoader(), new Class<?>[]{fvi}, (p, m, a) -> {
                if (m.getName().equals("invoke")) {
                    Object api = NativeSession.callStatic("jlx", "a");
                    String token = (String) NativeSession.callStatic("n5u", "b");
                    Object req = Class.forName("ij4").getConstructor(List.class)
                            .newInstance(Collections.singletonList("com.ugreen.photo"));
                    return NativeSession.call(api, "i", token, req, a[0]);
                }
                if (m.getName().equals("hashCode")) return System.identityHashCode(p);
                if (m.getName().equals("equals")) return p == a[0];
                return "UgPhotoModulesReq";
            });
            Class<?> tra = Class.forName("tra");
            Constructor<?> errCtor = Class.forName("e9u").getDeclaredConstructor(cvi, tra);
            errCtor.setAccessible(true);
            Constructor<?> okCtor = Class.forName("g9u").getDeclaredConstructor(cvi, tra);
            okCtor.setAccessible(true);
            Object vm = Class.forName("b9u").getConstructor().newInstance();
            NativeSession.call(vm, "x0", errCtor.newInstance(done, null), request, null, okCtor.newInstance(done, null));
        } catch (Exception e) {
            Log.w(TAG, "galleryModules query skipped: " + e.getClass().getSimpleName());
            finish.run();
        }
    }

    private static Object socket() throws Exception {
        return NativeSession.singleton("pzb0");
    }

    private void ensureTransfers(Object state, Object connector) throws Exception {
        Object transfers = NativeSession.staticField("sl70", "d");
        Object config = NativeSession.staticField("ul70", "c");
        Object queue = RotationReflection.field(transfers, "a").get(transfers);
        boolean missing = queue == null;
        String account = (String) NativeSession.callStatic("klm", "p");
        String base = (String) NativeSession.callStatic("n5u", "c");
        String cfgAccount = (String) RotationReflection.field(config, "a").get(config);
        String cfgBase = (String) RotationReflection.field(config, "b").get(config);
        if (missing || !transferPrepared || !account.equals(cfgAccount)) {
            transferPrepared = false;
            if (missing) {
                Object vv = Class.forName("vv90").getConstructor().newInstance();
                queue = RotationReflection.field(vv, "d").get(vv);
                RotationReflection.field(transfers, "a").set(transfers, queue);
            }
            RotationReflection.field(transfers, "c").setBoolean(transfers, true);
            RotationReflection.field(config, "a").set(config, account);
            RotationReflection.field(config, "b").set(config, base);
            if (queue != null) {
                Object handler = RotationReflection.field(queue, "b").get(queue);
                Object initTask = Class.forName("bw90").getConstructor(queue.getClass(), int.class).newInstance(queue, 1);
                NativeSession.call(handler, "post", initTask);
            }
            transferPrepared = true;
            lastTransferStatus = null;
            Log.i(TAG, "uploadQueueReady=" + (RotationReflection.field(transfers, "a").get(transfers) != null));
        } else if (base != null && !base.equals(cfgBase)) {
            RotationReflection.field(config, "b").set(config, base);
        }
        Object statusFlow = NativeSession.staticField("oxc", "s");
        Object status = statusFlow == null ? null : NativeSession.call(statusFlow, "getValue");
        if (status != null && !status.equals(lastTransferStatus)) {
            NativeSession.call(transfers, "a", status);
            lastTransferStatus = status;
        }
    }

    private void ensureConnected() throws Exception {
        if (!NativeSession.hasSession()) return;
        Object state = NativeSession.singleton("n5u");
        Object socket = socket();
        String token = (String) NativeSession.callStatic("n5u", "b");
        String base = (String) NativeSession.callStatic("n5u", "c");
        Object connector = NativeSession.singleton("oxc");
        try { ensureTransfers(state, connector); }
        catch (Exception ignored) { Log.w(TAG, "native upload initialization will retry"); }
        ensureGalleryModules(null);
        Object scope = NativeSession.callStatic("oxc", "j");
        if (!token.equals(sessionToken) || !base.equals(sessionBase)) {
            NativeSession.call(socket, "d");
            restoreClientId(app);
            sessionToken = token;
            sessionBase = base;
            openingAt = 0;
            Object device = NativeSession.staticField("n5u", "k");
            if (device != null) NativeSession.callStatic("oxc", "g", device);
            NativeSession.callStatic("pzb0", "o", scope, "ugphoto-session",
                    Arrays.asList("app-event", "photo", "filemgr-delete-task"));
            registerTaskListener(socket);
        }
        boolean ready = Boolean.TRUE.equals(NativeSession.staticField("pzb0", "e"));
        boolean exists = Boolean.TRUE.equals(NativeSession.call(socket, "g"));
        if (!ready) NativeSession.call(connector, "c", true);
        long now = SystemClock.elapsedRealtime();
        if (!ready && exists && openingAt != 0 && now - openingAt > 30000) {
            NativeSession.call(socket, "d");
            exists = false;
        }
        if (!exists) {
            restoreClientId(app);
            openingAt = now;
            NativeSession.call(socket, "i", scope);
        }
        if (lastReady == null || lastReady.booleanValue() != ready) {
            String cid = (String) NativeSession.staticField("n5u", "h");
            Log.i(TAG, "ready=" + ready + " clientIdPresent=" + (cid != null && !cid.isEmpty()));
            lastReady = ready;
        }
    }

    private void registerTaskListener(Object socket) throws Exception {
        if (listener == null) {
            Class<?> contract = Class.forName("jdc0");
            listener = Proxy.newProxyInstance(contract.getClassLoader(), new Class<?>[]{contract}, (proxy, method, args) -> {
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                if (method.getName().equals("equals")) return proxy == args[0];
                if (method.getName().equals("toString")) return "UgPhotoSessionListener";
                if (method.getName().equals("i0") && args != null && args.length >= 2 && "filemgr-delete-task".equals(args[0])) {
                    try {
                        String payload = args[1] instanceof String ? (String) args[1] : String.valueOf(args[1]);
                        JSONObject data = new JSONObject(payload).getJSONObject("data");
                        HashMap<String, String> event = new HashMap<>();
                        event.put("msg", data.getString("msg"));
                        event.put("success", String.valueOf(data.getBoolean("success")));
                        event.put("uuid", data.getString("uuid"));
                        Object bus = Class.forName("com.jeremyliao.liveeventbus.LiveEventBus")
                                .getMethod("get", String.class).invoke(null, "event_filemgr_delete_task");
                        NativeSession.call(bus, "post", event);
                    } catch (Exception ignored) { Log.w(TAG, "task notification could not be dispatched"); }
                }
                return null;
            });
        }
        NativeSession.call(socket, "a", listener, Arrays.asList("filemgr-delete-task"));
    }

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (foreground == null) return;
            try { ensureConnected(); }
            catch (Exception ignored) { Log.w(TAG, "native connection will retry"); }
            main.postDelayed(this, 5000);
        }
    };

    @Override public void onActivityResumed(Activity activity) {
        if (!activity.getClass().getName().startsWith("com.ugreen.modulescore.album.")) return;
        foreground = activity;
        main.removeCallbacks(poll);
        main.post(poll);
    }
    @Override public void onActivityPaused(Activity activity) {
        if (foreground == activity) { foreground = null; main.removeCallbacks(poll); }
    }
    @Override public void onActivityCreated(Activity a, Bundle b) { }
    @Override public void onActivityStarted(Activity a) { }
    @Override public void onActivityStopped(Activity a) { }
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
    @Override public void onActivityDestroyed(Activity a) {
        if (foreground == a) { foreground = null; main.removeCallbacks(poll); }
    }
}
