package dev.ugphoto.bridge;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Pure local policy: the native MMKV setting remains authoritative in global mode. */
public final class FolderSortPolicy {
    public interface Store {
        String get(String key);
        boolean put(String key, String value);
    }

    public static final String DEFAULT = "FOLDER_NAME_DESC";
    public static final String[] VALUES = {
        "FOLDER_NAME_ASC", "FOLDER_NAME_DESC", "FOLDER_CREATE_TIME_ASC", "FOLDER_CREATE_TIME_DESC",
        "FOLDER_SIZE_ASC", "FOLDER_SIZE_DESC", "FOLDER_TYPE_ASC", "FOLDER_TYPE_DESC"
    };
    public static final String[] LABELS = {
        "名称 · 升序", "名称 · 降序", "拍摄时间 · 升序", "拍摄时间 · 降序",
        "大小 · 升序", "大小 · 降序", "文件类型 · 升序", "文件类型 · 降序"
    };
    private final Store store;

    public FolderSortPolicy(Store store) { this.store = store; }
    public boolean global() { return !"false".equals(store.get("global")); }
    public boolean inherit() { return !"false".equals(store.get("inherit")); }
    public String defaultSort() {
        String value = store.get("default");
        return valid(value) ? value : DEFAULT;
    }
    public boolean setGlobal(boolean value) { return store.put("global", String.valueOf(value)); }
    public boolean setInherit(boolean value) { return store.put("inherit", String.valueOf(value)); }
    public boolean setDefault(String value) {
        if (!valid(value)) throw new IllegalArgumentException("Unknown folder sort");
        return store.put("default", value);
    }
    public static boolean valid(String value) {
        for (String option : VALUES) if (option.equals(value)) return true;
        return false;
    }
    public static String label(String value) {
        for (int i = 0; i < VALUES.length; i++) if (VALUES[i].equals(value)) return LABELS[i];
        return LABELS[1];
    }
    private static String canonical(String path) {
        if (path == null) throw new IllegalArgumentException("Missing folder path");
        int end = path.length();
        while (end > 1 && path.charAt(end - 1) == '/') end--;
        return path.substring(0, end);
    }
    static String key(String account, String path) {
        if (account == null || account.isEmpty()) throw new IllegalArgumentException("Missing account");
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(
                    (account + "\n" + canonical(path)).getBytes(StandardCharsets.UTF_8));
            StringBuilder key = new StringBuilder("folder_v1_");
            for (byte b : hash) key.append(String.format(Locale.ROOT, "%02x", b & 255));
            return key.toString();
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    public synchronized String resolve(String account, String path, String parent, String nativeGlobal) {
        if (global()) return valid(nativeGlobal) ? nativeGlobal : DEFAULT;
        if (canonical(path).isEmpty()) return defaultSort();
        String key = key(account, path), saved = store.get(key);
        if (valid(saved)) return saved;
        String selected = defaultSort();
        if (inherit() && parent != null && !canonical(path).equals(canonical(parent))) {
            String inherited = store.get(key(account, parent));
            if (valid(inherited)) selected = inherited;
        }
        // Freeze the first choice. Later parent/default changes must not overwrite this directory.
        if (!store.put(key, selected)) throw new IllegalStateException("Folder sort save failed");
        return selected;
    }

    public synchronized boolean select(String account, String path, String value) {
        if (!valid(value)) throw new IllegalArgumentException("Unknown folder sort");
        return !global() && (canonical(path).isEmpty() ? setDefault(value) : store.put(key(account, path), value));
    }
}
