import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.util.*;

/**
 * 1.22.0 navigation, login/cold-start redirect, and navigation-bar hooks:
 * - classes4.dex: Ldv;->d(Context), Losl;->c(osl, Activity, boolean, int, int), DesktopMainActivity.onCreate
 * - classes5.dex: HomeActivity.onCreate, Lhl4;->b(FragmentActivity, rq9, wra)
 * Args: <dex4_in> <dex5_in> <dex4_out> <dex5_out>
 */
public final class PatchNavigation {
    private static final String DESKTOP = "Lcom/ugreen/modulescore/desktop/DesktopMainActivity;";
    private static final String HOME = "Lcom/ugreen/modulescore/main/ui/home/HomeActivity;";
    private static final String NAV_BRIDGE = "Ldev/ugphoto/bridge/NativeNavigation;";
    private static final String BAR_BRIDGE = "Ldev/ugphoto/bridge/NavigationBarStyle;";

    private static Method alias(Method method) {
        return new ImmutableMethod(method.getDefiningClass(), "ugphoto$original$" + method.getName(),
                method.getParameters(), method.getReturnType(), method.getAccessFlags(),
                method.getAnnotations(), method.getHiddenApiRestrictions(), method.getImplementation());
    }

    private static Method wrapMainOnCreate(ClassDef cls, Method method) {
        // Registers: v0=tmp, v1=this, v2=bundle
        var shouldRedirect = new ImmutableMethodReference(NAV_BRIDGE, "shouldRedirectMain",
                List.of("Landroid/app/Activity;"), "Z");
        var redirectMain = new ImmutableMethodReference(NAV_BRIDGE, "redirectMain",
                List.of("Landroid/app/Activity;"), "V");
        var superOnCreate = new ImmutableMethodReference(cls.getSuperclass(), "onCreate",
                List.of("Landroid/os/Bundle;"), "V");
        var original = new ImmutableMethodReference(cls.getType(), "ugphoto$original$onCreate",
                method.getParameterTypes(), "V");
        // Code unit offsets:
        // 0..2: invoke-static {v1}, shouldRedirectMain (3 units)
        // 3: move-result v0 (1 unit)
        // 4..5: if-eqz v0, +9 (2 units -> target=13)
        // 6..8: invoke-super {v1, v2}, super.onCreate (3 units)
        // 9..11: invoke-static {v1}, redirectMain (3 units)
        // 12: return-void (1 unit)
        // 13..15: invoke-virtual {v1, v2}, ugphoto$original$onCreate (3 units)
        // 16: return-void (1 unit)
        List<Instruction> code = List.of(
                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 1, 0, 0, 0, 0, shouldRedirect),
                new ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
                new ImmutableInstruction21t(Opcode.IF_EQZ, 0, 9),
                new ImmutableInstruction35c(Opcode.INVOKE_SUPER, 2, 1, 2, 0, 0, 0, superOnCreate),
                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 1, 0, 0, 0, 0, redirectMain),
                new ImmutableInstruction10x(Opcode.RETURN_VOID),
                new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 1, 2, 0, 0, 0, original),
                new ImmutableInstruction10x(Opcode.RETURN_VOID)
        );
        return new ImmutableMethod(cls.getType(), method.getName(), method.getParameters(),
                method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                method.getHiddenApiRestrictions(),
                new ImmutableMethodImplementation(3, code, List.of(), List.of()));
    }

    public static void main(String[] args) throws Exception {
        var dex4 = DexFileFactory.loadDexFile(args[0], null);
        var dex5 = DexFileFactory.loadDexFile(args[1], null);
        List<ClassDef> out4 = new ArrayList<>();
        List<ClassDef> out5 = new ArrayList<>();
        int closeCount = 0, barCount = 0, mainCount = 0, coldStartCount = 0;

        for (ClassDef cls : dex4.getClasses()) {
            String type = cls.getType();
            if (type.equals("Losl;")) {
                List<Method> methods = new ArrayList<>();
                for (Method method : cls.getMethods()) {
                    if (!method.getName().equals("c") || !method.getReturnType().equals("V")
                            || !method.getParameterTypes().equals(List.of("Losl;", "Landroid/app/Activity;", "Z", "I", "I"))) {
                        methods.add(method);
                        continue;
                    }
                    methods.add(alias(method));
                    // Static method: registers v0=tmp, v1=osl, v2=activity, v3=z, v4=colorRes, v5=mask
                    var color = new ImmutableMethodReference(BAR_BRIDGE, "colorResource",
                            List.of("Landroid/app/Activity;", "I"), "I");
                    var original = new ImmutableMethodReference(type, "ugphoto$original$c",
                            method.getParameterTypes(), "V");
                    var edge = new ImmutableMethodReference(BAR_BRIDGE, "edgeToEdge",
                            List.of("Landroid/app/Activity;"), "V");
                    // Offsets:
                    // 0..2: invoke-static {v2, v4}, colorResource (3)
                    // 3: move-result v0 (1)
                    // 4..5: if-eq v0, v4, +5 (2 -> target=11)
                    // 6: move v4, v0 (1)
                    // 7..8: and-int/lit8 v5, v5, -5 (2) // clear default-color bit 4
                    // 9..11: wait: 6(1) + 7..8(2) = 3 units -> target = 4 + 5 = 9!
                    // Let's verify:
                    // 4..5 (2 units): if-eq v0, v4, +5 -> target = 4 + 5 = 9
                    // 6 (1 unit): move v4, v0
                    // 7..8 (2 units): and-int/lit8 v5, v5, -5
                    // 9..11 (3 units): invoke-static/range {v1..v5}, ugphoto$original$c
                    // 12..14 (3 units): invoke-static {v2}, edgeToEdge
                    // 15 (1 unit): return-void
                    var body = new ImmutableMethodImplementation(6, List.of(
                            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 2, 4, 0, 0, 0, color),
                            new ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
                            new ImmutableInstruction22t(Opcode.IF_EQ, 0, 4, 5),
                            new ImmutableInstruction12x(Opcode.MOVE, 4, 0),
                            new ImmutableInstruction22b(Opcode.AND_INT_LIT8, 5, 5, -5),
                            new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, 1, 5, original),
                            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 2, 0, 0, 0, 0, edge),
                            new ImmutableInstruction10x(Opcode.RETURN_VOID)
                    ), List.of(), List.of());
                    methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(),
                            method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                            method.getHiddenApiRestrictions(), body));
                    barCount++;
                }
                out4.add(new ImmutableClassDef(type, cls.getAccessFlags(), cls.getSuperclass(),
                        cls.getInterfaces(), cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
                continue;
            }
            if (type.equals("Ldv;")) {
                List<Method> methods = new ArrayList<>();
                for (Method method : cls.getMethods()) {
                    if (method.getName().equals("d") && method.getReturnType().equals("V")
                            && method.getParameterTypes().equals(List.of("Landroid/content/Context;"))) {
                        methods.add(alias(method));
                        var target = new ImmutableMethodReference(NAV_BRIDGE, "closeModule",
                                List.of("Ljava/lang/Object;", "Landroid/content/Context;"), "V");
                        var body = new ImmutableMethodImplementation(2, List.of(
                                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 0, 1, 0, 0, 0, target),
                                new ImmutableInstruction10x(Opcode.RETURN_VOID)
                        ), List.of(), List.of());
                        methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(),
                                method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                                method.getHiddenApiRestrictions(), body));
                        closeCount++;
                    } else {
                        methods.add(method);
                    }
                }
                out4.add(new ImmutableClassDef(type, cls.getAccessFlags(), cls.getSuperclass(),
                        cls.getInterfaces(), cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
                continue;
            }
            if (type.equals(DESKTOP)) {
                List<Method> methods = new ArrayList<>();
                for (Method method : cls.getMethods()) {
                    if (method.getName().equals("onCreate")
                            && method.getParameterTypes().equals(List.of("Landroid/os/Bundle;"))
                            && method.getReturnType().equals("V")) {
                        methods.add(alias(method));
                        methods.add(wrapMainOnCreate(cls, method));
                        mainCount++;
                    } else {
                        methods.add(method);
                    }
                }
                out4.add(new ImmutableClassDef(type, cls.getAccessFlags(), cls.getSuperclass(),
                        cls.getInterfaces(), cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
                continue;
            }
            out4.add(cls);
        }

        for (ClassDef cls : dex5.getClasses()) {
            String type = cls.getType();
            if (type.equals(HOME)) {
                List<Method> methods = new ArrayList<>();
                for (Method method : cls.getMethods()) {
                    if (method.getName().equals("onCreate")
                            && method.getParameterTypes().equals(List.of("Landroid/os/Bundle;"))
                            && method.getReturnType().equals("V")) {
                        methods.add(alias(method));
                        methods.add(wrapMainOnCreate(cls, method));
                        mainCount++;
                    } else {
                        methods.add(method);
                    }
                }
                out5.add(new ImmutableClassDef(type, cls.getAccessFlags(), cls.getSuperclass(),
                        cls.getInterfaces(), cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
                continue;
            }
            if (type.equals("Lhl4;")) {
                List<Method> methods = new ArrayList<>();
                for (Method method : cls.getMethods()) {
                    if (method.getName().equals("b")
                            && method.getParameterTypes().equals(List.of("Landroidx/fragment/app/FragmentActivity;", "Lrq9;", "Lwra;"))
                            && method.getReturnType().equals("Ljava/lang/Object;")) {
                        methods.add(alias(method));
                        // Registers: v0=tmp, v1=this, v2=activity, v3=rq9, v4=wra
                        var intercept = new ImmutableMethodReference(NAV_BRIDGE, "interceptColdStart",
                                List.of("Landroid/app/Activity;", "Ljava/lang/Object;"), "Z");
                        var original = new ImmutableMethodReference(type, "ugphoto$original$b",
                                method.getParameterTypes(), method.getReturnType());
                        // Offsets:
                        // 0..2: invoke-static {v2, v3}, interceptColdStart (3)
                        // 3: move-result v0 (1)
                        // 4..5: if-eqz v0, +5 (2 -> target=9)
                        // 6..7: sget-object v0, Lhl90;->a:Lhl90; (2)
                        // 8: return-object v0 (1)
                        // 9..11: invoke-virtual/range {v1..v4}, ugphoto$original$b (3)
                        // 12: move-result-object v0 (1)
                        // 13: return-object v0 (1)
                        var body = new ImmutableMethodImplementation(5, List.of(
                                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 2, 3, 0, 0, 0, intercept),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
                                new ImmutableInstruction21t(Opcode.IF_EQZ, 0, 5),
                                new ImmutableInstruction21c(Opcode.SGET_OBJECT, 0, new ImmutableFieldReference("Lhl90;", "a", "Lhl90;")),
                                new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0),
                                new ImmutableInstruction3rc(Opcode.INVOKE_VIRTUAL_RANGE, 1, 4, original),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0)
                        ), List.of(), List.of());
                        methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(),
                                method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                                method.getHiddenApiRestrictions(), body));
                        coldStartCount++;
                    } else {
                        methods.add(method);
                    }
                }
                out5.add(new ImmutableClassDef(type, cls.getAccessFlags(), cls.getSuperclass(),
                        cls.getInterfaces(), cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
                continue;
            }
            out5.add(cls.getType().equals("Lpd9;") ? PatchFolderTimeline.folderRadius(cls, "e", 3, 1710) : cls);
        }

        if (closeCount != 1) throw new IllegalStateException("Expected one Ldv;->d(Context), found " + closeCount);
        if (barCount != 1) throw new IllegalStateException("Expected one Losl;->c, found " + barCount);
        if (mainCount != 2) throw new IllegalStateException("Expected two main activity onCreate hooks, found " + mainCount);
        if (coldStartCount != 1) throw new IllegalStateException("Expected one Lhl4;->b hook, found " + coldStartCount);
        DexPool.writeTo(args[2], new ImmutableDexFile(dex4.getOpcodes(), out4));
        DexPool.writeTo(args[3], new ImmutableDexFile(dex5.getOpcodes(), out5));
        System.out.println("Patched 1.22.0 navigation: dv.d, osl.c, DesktopMainActivity/HomeActivity redirect, hl4.b cold-start guard");
    }
}
