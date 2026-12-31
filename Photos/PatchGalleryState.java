import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.util.*;

/** 1.22.0 gallery state, folder visibility, custom settings, home nav bar, and toolbar layout hooks. */
public final class PatchGalleryState {
    private static final String HOME = "Lcom/ugreen/modulescore/album/ui/home/AlbumHomeActivity;";
    private static final String HOME_LAYOUT = "Ln01;";
    private static final String STATE = "Lj990;";
    private static final String CONFIG = "Ltg2;";
    private static final String GALLERY = "Lrck;";
    private static final String SETTINGS_CONTENT = "Ldo20;";
    private static final String SETTINGS = "Lso20;";
    private static final String TOOLBAR = "Lc01;";

    private static Method alias(Method method) {
        return new ImmutableMethod(method.getDefiningClass(), "ugphoto$original$" + method.getName(),
                method.getParameters(), method.getReturnType(), method.getAccessFlags(),
                method.getAnnotations(), method.getHiddenApiRestrictions(), method.getImplementation());
    }

    private static void toolbarBody(Method method, List<Method> methods) {
        var body = method.getImplementation();
        List<Instruction> code = new ArrayList<>();
        var padding = new ImmutableMethodReference(TOOLBAR, "ugphoto$barPadding", List.of("Lc7a;", "I"), "F");
        var dimen = new ImmutableMethodReference("Lha90;", "b", List.of("Lc7a;", "I"), "F");
        // Only the action row's vertical padding and the legacy gesture spacer in 1.22.0.
        Map<Integer,Integer> sites = Map.of(1473, 0x7f07009c, 1480, 0x7f0701c8, 1601, 0x7f0700df);
        int offset = 0, hits = 0;
        for (Instruction ins : body.getInstructions()) {
            if (sites.containsKey(offset)) {
                if (!(ins instanceof FiveRegisterInstruction regs) || !(ins instanceof ReferenceInstruction ref)
                        || !dimen.equals(ref.getReference())
                        || !(code.get(code.size()-1) instanceof com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction id)
                        || id.getNarrowLiteral() != sites.get(offset))
                    throw new IllegalStateException("Unexpected toolbar dimension at " + offset);
                ins = new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, regs.getRegisterC(), regs.getRegisterD(), 0, 0, 0, padding);
                hits++;
            }
            code.add(ins);
            offset += ins.getCodeUnits();
        }
        if (hits != sites.size()) throw new IllegalStateException("Missing toolbar dimensions");
        methods.add(new ImmutableMethod(TOOLBAR, "ugphoto$original$a", method.getParameters(), "V", method.getAccessFlags(),
                method.getAnnotations(), method.getHiddenApiRestrictions(),
                new ImmutableMethodImplementation(body.getRegisterCount(), code, body.getTryBlocks(), body.getDebugItems())));
        methods.add(new ImmutableMethod(TOOLBAR, padding.getName(),
                List.of(new ImmutableMethodParameter("Lc7a;", Set.of(), null), new ImmutableMethodParameter("I", Set.of(), null)),
                "F", 0x1009, Set.of(), Set.of(), new ImmutableMethodImplementation(3, List.of(
                        new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 1, 2, 0, 0, 0, dimen),
                        new ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
                        new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 3, 0, 1, 2, 0, 0,
                                new ImmutableMethodReference("Ldev/ugphoto/bridge/NavigationBarStyle;", "actionPadding",
                                        List.of("F", "Ljava/lang/Object;", "I"), "F")),
                        new ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
                        new ImmutableInstruction11x(Opcode.RETURN, 0)), List.of(), List.of())));
    }

    public static void main(String[] args) throws Exception {
        var dex = DexFileFactory.loadDexFile(args[0], null);
        List<ClassDef> classes = new ArrayList<>();
        List<ClassDef> overflow = new ArrayList<>();
        Set<String> patched = new HashSet<>();
        int homeBars = 0;
        int homeTints = 0;
        int dividers = 0;

        for (ClassDef cls : dex.getClasses()) {
            String type = cls.getType();
            if (!Set.of(HOME, HOME_LAYOUT, STATE, CONFIG, GALLERY, SETTINGS_CONTENT, TOOLBAR).contains(type)) {
                classes.add(cls);
                continue;
            }
            List<Method> methods = new ArrayList<>();
            for (Method method : cls.getMethods()) {
                if (type.equals(HOME_LAYOUT) && method.getName().equals("n") && method.getImplementation() != null) {
                    var body = method.getImplementation();
                    List<Instruction> edited = new ArrayList<>();
                    for (var instruction : body.getInstructions()) {
                        // Only this spacer draws the full-width divider above x1. Preserve all branch offsets.
                        if (instruction.getOpcode() == Opcode.INVOKE_STATIC && instruction instanceof ReferenceInstruction ref
                                && ref.getReference().toString().equals("Lpsm;->i(Lc7a;Lyar;)V")) {
                            edited.addAll(Collections.nCopies(instruction.getCodeUnits(), new ImmutableInstruction10x(Opcode.NOP)));
                            dividers++;
                        } else edited.add(instruction);
                    }
                    methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(), method.getReturnType(),
                            method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(),
                            new ImmutableMethodImplementation(body.getRegisterCount(), edited, body.getTryBlocks(), body.getDebugItems())));
                    continue;
                }
                // 1. AlbumHomeActivity.x1: replace dq30.g(yar, float) -> AlbumHomeActivity.ugphoto$homeBar(yar, float)
                if (type.equals(HOME) && method.getName().equals("x1") && method.getImplementation() != null) {
                    String name = "homeBar";
                    var body = new MutableMethodImplementation(method.getImplementation());
                    var helperRef = new ImmutableMethodReference(HOME, "ugphoto$"+name,
                            List.of("Lyar;", "F", "Ljava/lang/Object;"), "Lyar;");
                    int composer = -1;
                    for (int i = 0; i < body.getInstructions().size(); i++) {
                        var instruction = body.getInstructions().get(i);
                        if (!(instruction instanceof ReferenceInstruction ref)) continue;
                        String target = ref.getReference().toString();
                        if (target.equals("Ln1j;->i0(I)Ln1j;")) composer = ((FiveRegisterInstruction) instruction).getRegisterC();
                        if (target.equals("Lmoc0;->T(Lyar;JLeq20;)Lyar;")) {
                            int color = ((FiveRegisterInstruction) instruction).getRegisterD();
                            body.addInstruction(i++, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, color, 2,
                                    new ImmutableMethodReference("Ldev/ugphoto/bridge/NavigationBarStyle;", "homeTint", List.of("J"), "J")));
                            body.addInstruction(i++, new BuilderInstruction11x(Opcode.MOVE_RESULT_WIDE, color));
                            homeTints++;
                        }
                        if (!target.equals("Ldq30;->g(Lyar;F)Lyar;")) continue;
                        if (composer < 0) throw new IllegalStateException("Missing home Composer");
                        var regs = (FiveRegisterInstruction) instruction;
                        body.replaceInstruction(i, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 3,
                                regs.getRegisterC(), regs.getRegisterD(), composer, 0, 0, helperRef));
                        homeBars++;
                    }
                    methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(), method.getReturnType(),
                            method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(), body));
                    // Static bridge helper so NavigationBarStyle doesn't need compile-time Lyar;
                    methods.add(new ImmutableMethod(HOME, "ugphoto$"+name,
                            List.of(new ImmutableMethodParameter("Lyar;", Set.of(), null),
                                    new ImmutableMethodParameter("F", Set.of(), null),
                                    new ImmutableMethodParameter("Ljava/lang/Object;", Set.of(), null)),
                            "Lyar;", 0x1009, Set.of(), Set.of(),
                            new ImmutableMethodImplementation(4, List.of(
                                    new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 3, 1, 2, 3, 0, 0,
                                            new ImmutableMethodReference("Ldev/ugphoto/bridge/NavigationBarStyle;", name,
                                                    List.of("Ljava/lang/Object;", "F", "Ljava/lang/Object;"), "Ljava/lang/Object;")),
                                    new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                    new ImmutableInstruction21c(Opcode.CHECK_CAST, 0, new ImmutableTypeReference("Lyar;")),
                                    new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0)
                            ), List.of(), List.of())));
                    continue;
                }

                // 2. AlbumHomeActivity.E1() -> Lg990; (attach GalleryMemory once L is initialized)
                if (type.equals(HOME) && method.getName().equals("E1")
                        && method.getParameterTypes().isEmpty() && method.getReturnType().equals("Lg990;")) {
                    methods.add(alias(method));
                    var original = new ImmutableMethodReference(type, "ugphoto$original$E1", List.of(), "Lg990;");
                    var attach = new ImmutableMethodReference("Ldev/ugphoto/bridge/GalleryMemory;", "attach",
                            List.of("Ljava/lang/Object;"), "V");
                    // v0=result, v1=this
                    // 0..2: invoke-virtual {v1}, ugphoto$original$E1 (3)
                    // 3: move-result-object v0 (1)
                    // 4..5: if-eqz v0, +5 (2 -> target=9)
                    // 6..8: invoke-static {v1}, attach (3)
                    // 9: return-object v0 (1)
                    var body = new ImmutableMethodImplementation(2, List.of(
                            new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 1, 0, 0, 0, 0, original),
                            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                            new ImmutableInstruction21t(Opcode.IF_EQZ, 0, 5),
                            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 1, 0, 0, 0, 0, attach),
                            new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0)
                    ), List.of(), List.of());
                    methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(), method.getReturnType(),
                            method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(), body));
                    patched.add(type + method.getName());
                    continue;
                }

                // 3. SettingsScreen content lambda (do20.invoke): intercept FIRST so20.g(String, c7a, int)
                if (type.equals(SETTINGS_CONTENT) && method.getName().equals("invoke") && method.getImplementation() != null) {
                    var body = method.getImplementation();
                    List<Instruction> edited = new ArrayList<>();
                    boolean inserted = false;
                    var hook = new ImmutableMethodReference("Ldev/ugphoto/bridge/ToolbarCustomization;", "settingsHeader",
                            List.of("Ljava/lang/String;", "Ljava/lang/Object;", "I"), "V");
                    for (var instruction : body.getInstructions()) {
                        if (!inserted && instruction instanceof ReferenceInstruction ref
                                && ref.getReference() instanceof MethodReference target
                                && target.getDefiningClass().equals(SETTINGS) && target.getName().equals("g")
                                && target.getParameterTypes().equals(List.of("Ljava/lang/String;", "Lc7a;", "I"))) {
                            if (instruction instanceof FiveRegisterInstruction regs) {
                                instruction = new ImmutableInstruction35c(Opcode.INVOKE_STATIC, regs.getRegisterCount(),
                                        regs.getRegisterC(), regs.getRegisterD(), regs.getRegisterE(), regs.getRegisterF(), regs.getRegisterG(), hook);
                            } else if (instruction instanceof RegisterRangeInstruction regs) {
                                instruction = new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, regs.getStartRegister(), regs.getRegisterCount(), hook);
                            } else throw new IllegalStateException("Unexpected settings header call");
                            inserted = true;
                        }
                        edited.add(instruction);
                    }
                    if (!inserted) throw new IllegalStateException("Missing first settings section in do20.invoke");
                    methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(), method.getReturnType(),
                            method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(),
                            new ImmutableMethodImplementation(body.getRegisterCount(), edited, body.getTryBlocks(), body.getDebugItems())));
                    patched.add(type + method.getName());
                    continue;
                }

                // 4. Bottom toolbar (c01.a, 19 params, param 0 = List, param 16 = Lc7a;)
                boolean toolbar = type.equals(TOOLBAR) && method.getName().equals("a")
                        && method.getParameterTypes().size() == 19
                        && method.getParameterTypes().get(0).equals("Ljava/util/List;");
                if (toolbar) {
                    if (!method.getParameterTypes().get(1).equals("Lyar;"))
                        throw new IllegalStateException("Expected toolbar modifier");
                    toolbarBody(method, methods);
                    var original = new ImmutableMethodReference(type, "ugphoto$original$a", method.getParameterTypes(), "V");
                    int words = 0, composerRegister = -1;
                    for (var param : method.getParameterTypes()) {
                        if (param.equals("Lc7a;")) composerRegister = words + 2;
                        words += param.equals("J") || param.equals("D") ? 2 : 1;
                    }
                    if (composerRegister < 0) throw new IllegalStateException("No toolbar Composer in c01.a");
                    var hook = new ImmutableMethodReference("Ldev/ugphoto/bridge/ToolbarCustomization;", "filter",
                            List.of("Ljava/util/List;", "Ljava/lang/Object;"), "Ljava/util/List;");
                    var surface = new ImmutableMethodReference("Ldev/ugphoto/bridge/NavigationBarStyle;", "actionBar",
                            List.of("Ljava/lang/Object;", "Ljava/lang/Object;"), "Ljava/lang/Object;");
                    if (!method.getParameterTypes().get(9).equals("J") || composerRegister != 21)
                        throw new IllegalStateException("Unexpected c01.a background arguments");
                    var tint = new ImmutableMethodReference("Ldev/ugphoto/bridge/NavigationBarStyle;", "actionTint",
                            List.of("J", "Ljava/lang/Object;"), "J");
                    // Keep the offsets below relative to the start of the filter block.
                    // Offsets:
                    // 0..1: move-object/from16 v0, v2 (2)
                    // 2..3: move-object/from16 v1, composerReg (2)
                    // 4..6: invoke-static {v0, v1}, filter (3)
                    // 7: move-result-object v0 (1)
                    // 8..9: if-eqz v0, +9 (2 -> target=17 = return-void)
                    // 10..11: move-object/from16 v2, v0 (2)
                    // 12..13: and-int/lit8 (composer+1), (composer+1), -7 (2)
                    // 14..16: invoke-static/range {v2..}, original (3)
                    // 17: return-void (1)
                    List<Instruction> instructions = List.of(
                            new ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 1, composerRegister),
                            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 3, 11, 12, 1, 0, 0, tint),
                            new ImmutableInstruction11x(Opcode.MOVE_RESULT_WIDE, 11),
                            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 3, 1, 0, 0, 0, surface),
                            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 3),
                            new ImmutableInstruction21c(Opcode.CHECK_CAST, 3, new ImmutableTypeReference("Lyar;")),
                            new ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 0, 2),
                            new ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 1, composerRegister),
                            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 0, 1, 0, 0, 0, hook),
                            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                            new ImmutableInstruction21t(Opcode.IF_EQZ, 0, 9),
                            new ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 2, 0),
                            new ImmutableInstruction22b(Opcode.AND_INT_LIT8, composerRegister + 1, composerRegister + 1, -7),
                            new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, 2, words, original),
                            new ImmutableInstruction10x(Opcode.RETURN_VOID));
                    methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(),
                            method.getReturnType(), method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(),
                            new ImmutableMethodImplementation(words + 2, instructions, List.of(), List.of())));
                    patched.add(type + method.getName());
                    continue;
                }

                // 5. Folder visibility flag (tg2.q(Z, wra) -> Object) & selectorBuilt (rck.h(Context, Z) -> ArrayList)
                boolean folderFlag = type.equals(CONFIG) && method.getName().equals("q")
                        && method.getParameterTypes().equals(List.of("Z", "Lwra;"));
                boolean selector = type.equals(GALLERY) && method.getName().equals("h")
                        && method.getParameterTypes().equals(List.of("Landroid/content/Context;", "Z"));
                if (folderFlag || selector) {
                    methods.add(alias(method));
                    var original = new ImmutableMethodReference(type, "ugphoto$original$" + method.getName(),
                            method.getParameterTypes(), method.getReturnType());
                    var hook = new ImmutableMethodReference("Ldev/ugphoto/bridge/GalleryMemory;",
                            folderFlag ? "folderFlag" : "selectorBuilt",
                            List.of(folderFlag ? "Z" : "Ljava/util/List;"), folderFlag ? "Z" : "V");
                    List<Instruction> instructions;
                    int regs;
                    if (folderFlag) {
                        // Static method tg2.q(Z, wra): v0=result, v1=flag, v2=continuation
                        regs = 3;
                        instructions = List.of(
                                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 1, 0, 0, 0, 0, hook),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT, 1),
                                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 1, 2, 0, 0, 0, original),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
                    } else {
                        // Static method rck.h(Context, Z): v0=result, v1=ctx, v2=flag
                        regs = 3;
                        instructions = List.of(
                                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 1, 2, 0, 0, 0, original),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0, hook),
                                new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
                    }
                    methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(),
                            method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                            method.getHiddenApiRestrictions(),
                            new ImmutableMethodImplementation(regs, instructions, List.of(), List.of())));
                    patched.add(type + method.getName());
                    continue;
                }

                // 6. UgScalerBoxStateImpl (j990) setters: m(hb90), t(hb90), u(eu80), r(w890)
                String hook = null;
                if (type.equals(STATE) && method.getParameterTypes().size() == 1) {
                    String name = method.getName(), param = method.getParameterTypes().get(0).toString();
                    if ((name.equals("m") || name.equals("t")) && param.equals("Lhb90;")) hook = "changed";
                    if (name.equals("u") && param.equals("Leu80;")) hook = "changed";
                    if (name.equals("r") && param.equals("Lw890;")) hook = "changed";
                }
                if (hook == null) { methods.add(method); continue; }
                if (!method.getReturnType().equals("V")) throw new IllegalStateException("Unexpected return type");
                methods.add(alias(method));
                var original = new ImmutableMethodReference(type, "ugphoto$original$" + method.getName(),
                        method.getParameterTypes(), "V");
                var target = new ImmutableMethodReference("Ldev/ugphoto/bridge/GalleryMemory;", hook,
                        List.of("Ljava/lang/Object;"), "V");
                var body = new ImmutableMethodImplementation(2, List.of(
                        new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 0, 1, 0, 0, 0, original),
                        new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0, target),
                        new ImmutableInstruction10x(Opcode.RETURN_VOID)), List.of(), List.of());
                methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(),
                        method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                        method.getHiddenApiRestrictions(), body));
                patched.add(type + method.getName());
            }
            var edited = new ImmutableClassDef(type, cls.getAccessFlags(), cls.getSuperclass(),
                    cls.getInterfaces(), cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods);
            // Relocate heavy UI classes to sidecar DEX so classes4.dex stays well under 65,535 method refs.
            (Set.of(GALLERY, SETTINGS_CONTENT, TOOLBAR).contains(type) ? overflow : classes).add(edited);
        }
        if (patched.size() != 9) throw new IllegalStateException("Expected nine gallery hooks: " + patched);
        if (homeBars != 1) throw new IllegalStateException("Expected one home bottom-bar inset hook: " + homeBars);
        if (homeTints != 1) throw new IllegalStateException("Missing home tint");
        if (dividers != 1) throw new IllegalStateException("Expected one home divider: " + dividers);
        DexPool.writeTo(args[1], new ImmutableDexFile(dex.getOpcodes(), classes));
        DexPool.writeTo(args[2], new ImmutableDexFile(dex.getOpcodes(), overflow));
        System.out.println("Patched 1.22.0 gallery state, folder visibility, custom settings and toolbar layout (9 hooks)");
    }
}
