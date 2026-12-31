import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import java.util.*;
import java.util.zip.ZipFile;

/** Validate the final DEX boundaries. An R8 success alone does not check the original APK's call sites. */
public final class AuditMiuixDex {
    private static final String BRIDGE = "Ldev/ugphoto/bridge/";
    private static final String UI = "Ldev/ugphoto/miuix/";

    private static void require(boolean ok, String why) {
        if (!ok) throw new IllegalStateException(why);
    }

    private static String descriptor(String name) {
        return "L" + name.replace('.', '/') + ";";
    }

    public static void main(String[] args) throws Exception {
        var classes = new HashSet<String>();
        var publicMembers = new HashSet<String>();
        var calls = new HashSet<String>();
        var serviceTypes = new HashSet<String>();
        var required = new HashSet<>(Set.of(
                "Ljr3;->c()F", "Lu0m;-><init>(J)V", "Lqgn;->a()V", "Ltq4;->t(Lyar;Lfvi;)Lyar;",
                "Lpq30;->E(Lyar;Lfvi;)Lyar;", "Lb8a0;->L(Lyar;FFFF)Lyar;",
                "Lb8a0;->J(Lyar;FF)Lyar;", "Lmoc0;->T(Lyar;JLeq20;)Lyar;",
                "Landroidx/compose/runtime/e;->f(Ljava/lang/Object;)Le0u;",
                "Luq40;->getValue()Ljava/lang/Object;", "Le0u;->setValue(Ljava/lang/Object;)V",
                "Lzbj;->Y(Lyar;)Lyar;", "Llvk;->P0()Z", "Llvk;->h()Ljava/util/ArrayList;",
                BRIDGE + "FolderSortSettingsActivity;->p1(Lsow;Lc7a;I)V",
                BRIDGE + "ToolbarEditorActivity;-><init>()V", UI + "MiuixSortActivity;-><init>()V"));
        var hooks = new HashSet<>(Set.of("Lyv80;:frame", "Lx3y;:contentPadding", "Lc01;:actionBar",
                "Lb91;:categoryBar", "Lc01;:filter", "Ldo20;:settingsHeader", "Ldo20;:page", "Lso20;:card",
                "Lcom/ugreen/modulescore/album/ui/home/AlbumHomeActivity;:homeBar"));
        int dexCount = 0;
        try (ZipFile apk = new ZipFile(args[0])) {
            for (var entry : Collections.list(apk.entries())) {
                String file = entry.getName();
                if (file.startsWith("META-INF/services/dev.ugphoto.miuix.")) {
                    serviceTypes.add(descriptor(file.substring("META-INF/services/".length())));
                    new String(apk.getInputStream(entry).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                            .lines().filter(t -> !t.isBlank() && !t.startsWith("#"))
                            .forEach(t -> serviceTypes.add(descriptor(t.strip())));
                }
                if (!file.matches("classes[0-9]*\\.dex")) continue;
                dexCount++;
                var dex = new DexBackedDexFile(null, apk.getInputStream(entry).readAllBytes());
                boolean bridge = file.equals("classes9.dex");
                boolean module = file.equals("classes13.dex");
                if (bridge) {
                    require(dex.getStringSection().contains("dev.ugphoto.miuix.MiuixSortActivity"), "Missing MIUIX settings route");
                    require(dex.getMethodSection().stream().anyMatch(m -> m.toString().equals(
                            "Landroid/view/View;->getWindowInsetsController()Landroid/view/WindowInsetsController;")),
                            "Missing decor-based inset handling for the editor and favorites");
                    for (String type : dex.getTypeSection())
                        require(!type.contains(BRIDGE + "Stub"), "Unresolved placeholder " + type);
                }
                if (module) {
                    require(!dex.getStringSection().contains("androidx.lifecycle.LifecycleDispatcher.report_fragment_tag"),
                            "Shared lifecycle fragment tag");
                    for (String type : dex.getTypeSection())
                        require(!type.contains("Landroidx/compose/"), "Shared Compose ABI " + type);
                }
                for (var cls : dex.getClasses()) {
                    String type = cls.getType();
                    require(classes.add(type), "Duplicate class " + type);
                    if (module) require(type.startsWith(UI), "Non-isolated module class " + type);
                    if (bridge) require(type.startsWith(BRIDGE), "Non-bridge class " + type);
                    boolean inspect = Set.of("Lyv80;", "Lx3y;", "Lc01;", "Lb91;", "Ldo20;", "Lso20;",
                            "Lcom/ugreen/modulescore/album/ui/home/AlbumHomeActivity;").contains(type);
                    if (!bridge && !inspect && !Set.of("Ljr3;", "Lu0m;", "Lqgn;", "Ltq4;", "Lpq30;", "Lb8a0;",
                            "Lmoc0;", "Landroidx/compose/runtime/e;", "Luq40;", "Le0u;",
                            "Lzbj;", "Llvk;", UI + "MiuixSortActivity;").contains(type)) continue;
                    for (var field : cls.getFields()) if ((field.getAccessFlags() & 1) != 0) publicMembers.add(field.toString());
                    for (var method : cls.getMethods()) {
                        if ((method.getAccessFlags() & 1) != 0) {
                            publicMembers.add(method.toString());
                            required.remove(method.toString());
                        }
                        if (inspect && method.getImplementation() != null)
                            for (var ins : method.getImplementation().getInstructions())
                                if (ins instanceof ReferenceInstruction r && r.getReference() instanceof MethodReference target
                                        && target.getDefiningClass().startsWith(BRIDGE)) hooks.remove(type + ":" + target.getName());
                    }
                }
                if (!bridge && dex.getTypeSection().stream().anyMatch(n -> n.startsWith(BRIDGE))) {
                    for (var m : dex.getMethodSection()) if (m.getDefiningClass().startsWith(BRIDGE)) calls.add(m.toString());
                    for (var f : dex.getFieldSection()) if (f.getDefiningClass().startsWith(BRIDGE)) calls.add(f.toString());
                }
            }
        }
        int total = calls.size();
        require(dexCount == 13 && total > 20, "Incomplete APK");
        require(!serviceTypes.isEmpty() && classes.containsAll(serviceTypes), "Unresolved service classes");
        calls.removeAll(publicMembers);
        require(calls.isEmpty(), "Missing public bridge members: " + calls);
        require(hooks.isEmpty(), "Missing UI hooks: " + hooks);
        require(required.isEmpty(), "Missing reflection targets: " + required);
        System.out.printf("%d DEX, %d unique classes, %d app-to-bridge members, all UI hooks resolved%n",
                dexCount, classes.size(), total);
    }
}
