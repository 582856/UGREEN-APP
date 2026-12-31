# The original DEX patchers call these entries by their published descriptors.
-keep,allowoptimization public class dev.ugphoto.bridge.** {
    public static *;
}
-keep,allowoptimization public class dev.ugphoto.bridge.*Activity { public <init>(); }
-keepclassmembers,allowoptimization class dev.ugphoto.bridge.FolderSortSettingsActivity {
    public void p1(...);
}
-keep,allowoptimization class dev.ugphoto.bridge.FolderSortPolicy { public *; }
-repackageclasses 'dev.ugphoto.bridge.internal'
