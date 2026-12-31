package dev.ugphoto.bridge;

import java.util.Arrays;

// No session is required for the offline renderer contract.
final class NativeSession {
    static Object staticField(String type, String field) { throw new AssertionError("Unexpected session access"); }
}

public final class FolderTimelineTest {
    private static void check(boolean condition) { if (!condition) throw new AssertionError(); }
    public static void main(String[] args) {
        String folder = FolderSortPolicy.key("account-A/nas-A", "/photos/travel/");
        check(folder.equals(FolderSortPolicy.key("account-A/nas-A", "/photos/travel")));
        check(!folder.equals(FolderSortPolicy.key("account-A/nas-A", "/photos/family")));
        check(!folder.equals(FolderSortPolicy.key("account-B/nas-A", "/photos/travel")));
        check(!folder.equals(FolderSortPolicy.key("account-A/nas-B", "/photos/travel")));
        check(!folder.contains("photos") && !folder.contains("account-A"));
        int level = 0;
        for (int expected : new int[]{1, 2, 3, 3}) {
            level = FolderTimeline.nextLevel(level, -200); check(level == expected);
        }
        for (int expected : new int[]{2, 1, 0, 0}) {
            level = FolderTimeline.nextLevel(level, 200); check(level == expected);
        }
        // Masks below come from the shipped renderer's bytecode, including the 31-bit boundary.
        // 1.22.0 has 65 parameters after R8. The last two masks retain original slot numbers.
        for (int[] contract : new int[][]{{14,14},{16,16},{20,20},{21,21},{31,31},
                {35,35},{39,42},{40,43},{47,51},{48,52},{54,58}}) {
            Object[] call = new Object[65];
            Arrays.fill(call, -1);
            Object value = new Object();
            FolderTimeline.argument(call, contract[0], value);
            check(call[contract[0]] == value);
            int slot = contract[1];
            check(((Integer) call[63 + slot / 31]) == ~(1 << (slot % 31)));
            check(((Integer) call[64 - slot / 31]) == -1);
            int flags = 57 + slot / 10;
            check(((Integer) call[flags]) == ~(7 << (1 + slot % 10 * 3)));
        }
        System.out.println("PASS: gesture direction, four-level bounds and native Compose mask contracts");
    }
}
