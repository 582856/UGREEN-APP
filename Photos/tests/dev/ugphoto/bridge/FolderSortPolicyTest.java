package dev.ugphoto.bridge;

import java.util.HashMap;
import java.util.Map;

/** Host JVM tests only: no Android, phone, account credentials or NAS connections. */
public final class FolderSortPolicyTest {
    private static int cases;
    private static final String NAME_ASC = "FOLDER_NAME_ASC", TIME_DESC = "FOLDER_CREATE_TIME_DESC";
    private static final String SIZE_ASC = "FOLDER_SIZE_ASC", TYPE_DESC = "FOLDER_TYPE_DESC";
    private static final class Memory implements FolderSortPolicy.Store {
        final Map<String, String> values = new HashMap<>();
        boolean fail;
        public String get(String key) { return values.get(key); }
        public boolean put(String key, String value) {
            if (fail) return false;
            values.put(key, value); return true;
        }
    }
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        cases++;
    }
    private static String resolve(FolderSortPolicy policy, String path, String parent) {
        return policy.resolve("fixture-nas-user", path, parent, TIME_DESC);
    }
    public static void main(String[] args) {
        Memory store = new Memory(); FolderSortPolicy policy = new FolderSortPolicy(store);
        check(policy.global(), "Global must be enabled on upgrade");
        check(policy.inherit(), "New-directory inheritance default");
        check(policy.defaultSort().equals(FolderSortPolicy.DEFAULT), "Original default preserved");
        for (String option : FolderSortPolicy.VALUES)
            check(resolve(policy, "/a", "").equals(TIME_DESC), "Global returns native preference");
        check(store.values.isEmpty(), "Global reads must not create per-directory settings");
        check(!policy.select("fixture-nas-user", "/a", NAME_ASC), "Global writes must stay in native MMKV");
        check(policy.setGlobal(false), "Disable global");
        check(policy.setDefault(NAME_ASC), "Set default");
        check(resolve(policy, "", null).equals(NAME_ASC), "Root uses default");
        check(resolve(policy, "/a", "").equals(NAME_ASC), "First directory uses default");
        check(policy.select("fixture-nas-user", "/a", TIME_DESC), "Select parent sort");
        check(resolve(policy, "/a/child", "/a").equals(TIME_DESC), "First child inherits field and direction");
        check(policy.select("fixture-nas-user", "/a", SIZE_ASC), "Change parent");
        check(resolve(policy, "/a/child", "/a").equals(TIME_DESC), "Parent changes must not overwrite child");
        check(resolve(policy, "/a/new", "/a").equals(SIZE_ASC), "New sibling inherits current parent");
        check(policy.select("fixture-nas-user", "/a/child", TYPE_DESC), "Change child only");
        check(resolve(policy, "/a", "").equals(SIZE_ASC), "Child changes must not overwrite parent");
        check(policy.setInherit(false), "Disable inheritance");
        check(resolve(policy, "/a/other", "/a").equals(NAME_ASC), "No inheritance uses default");
        check(resolve(policy, "/a/child", "/a").equals(TYPE_DESC), "Existing child ignores inheritance toggle");
        check(policy.setDefault(SIZE_ASC), "Change default");
        check(resolve(policy, "/a/other", "/a").equals(NAME_ASC), "Default changes must not overwrite visited directories");
        check(resolve(policy, "/unvisited", "").equals(SIZE_ASC), "New directory uses new default");
        check(resolve(policy, "", null).equals(SIZE_ASC), "Root follows default changes");
        FolderSortPolicy cold = new FolderSortPolicy(store);
        check(!cold.global() && !cold.inherit(), "Cold-start mode restored");
        check(resolve(cold, "/a/child", "/a").equals(TYPE_DESC), "Cold-start directory sort restored");
        check(cold.resolve("different-user", "/a/child", "/a", TIME_DESC).equals(SIZE_ASC), "Account isolation");
        check(cold.resolve("different-nas", "/a/child", "/a", TIME_DESC).equals(SIZE_ASC), "NAS isolation");
        check(cold.setGlobal(true), "Enable global again");
        check(resolve(cold, "/a/child", "/a").equals(TIME_DESC), "Global ignores local overrides");
        check(cold.setGlobal(false), "Disable global again");
        check(resolve(cold, "/a/child", "/a").equals(TYPE_DESC), "Toggling mode preserves local overrides");
        check(FolderSortPolicy.key("a", "/path/").equals(FolderSortPolicy.key("a", "/path")), "Trailing separator stable");
        check(!FolderSortPolicy.key("a", "/Photo").equals(FolderSortPolicy.key("a", "/photo")), "Case-sensitive paths distinct");
        check(!FolderSortPolicy.key("a", "/").equals(FolderSortPolicy.key("a", "")), "NAS slash is not gallery virtual root");
        check(!FolderSortPolicy.key("private-user", "/private-photo").contains("private"), "Keys reveal no identity/path");
        store.values.put("default", "unsupported");
        check(cold.defaultSort().equals(FolderSortPolicy.DEFAULT), "Invalid default falls back safely");
        store.values.put(FolderSortPolicy.key("fixture-nas-user", "/corrupt"), "unsupported");
        check(resolve(cold, "/corrupt", "").equals(FolderSortPolicy.DEFAULT), "Invalid directory preference repaired");
        check(cold.setInherit(true), "Enable inheritance again");
        check(resolve(cold, "/virtual-alias", "/a").equals(SIZE_ASC), "Inheritance uses actual navigation parent, not path prefix");
        store.fail = true;
        check(!cold.setGlobal(true) && !cold.global(), "Failed settings writes preserve previous value");
        boolean failed = false;
        try { resolve(cold, "/disk-full", ""); } catch (IllegalStateException expected) { failed = true; }
        check(failed, "Failed first-visit save must not look successful");
        System.out.println("PASS: " + cases + " folder sort policy checks (host only)");
    }
}
