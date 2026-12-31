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
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference;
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
    private static final String SHEET = "Lyv80;";
    private static final String CONTENT_PADDING = "Lx3y;";
    private static final String CATEGORY_BAR = "Lb91;";
    private static final String NAV_STYLE = "Ldev/ugphoto/bridge/NavigationBarStyle;";
    private static final String ROWS = "Ldev/ugphoto/bridge/MiuixRows;";
    private static final String SELECTION = "Ldev/ugphoto/bridge/SelectionSheet;";
    private static final String OBJECT = "Ljava/lang/Object;";

    private static int site(MutableMethodImplementation body, int offset, String expected) {
        var code = body.getInstructions();
        for (int index = 0; index < code.size(); index++) {
            var instruction = code.get(index);
            if (instruction.getLocation().getCodeAddress() == offset && instruction instanceof ReferenceInstruction ref
                    && ref.getReference().toString().equals(expected)) return index;
        }
        throw new IllegalStateException("Expected " + expected + " at " + offset);
    }

    private static void modifier(MutableMethodImplementation body, int at, int source, int composer, int dest,
                                 String owner, String name) {
        body.addInstruction(at++, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, source, composer, 0, 0, 0,
                new ImmutableMethodReference(owner, name, List.of(OBJECT, OBJECT), OBJECT)));
        body.addInstruction(at++, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, dest));
        body.addInstruction(at, new BuilderInstruction21c(Opcode.CHECK_CAST, dest, new ImmutableTypeReference("Lyar;")));
    }

    private static Method selection(Method method) {
        var body = new MutableMethodImplementation(method.getImplementation());
        switch (method.getDefiningClass()) {
            case SHEET -> {
                // v5 = native offset modifier, v9 = anchored state, v11 = viewport height,
                // v10 = original overlap in pixels, v2 = composer. Keep the native drag anchors.
                int i = site(body, 123, "Lpq30;->E(Lyar;Lfvi;)Lyar;") + 2;
                body.addInstruction(i++, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 5, 5, 9, 11, 10, 2,
                        new ImmutableMethodReference(SELECTION, "frame", List.of(OBJECT, OBJECT, "I", "I", OBJECT), OBJECT)));
                body.addInstruction(i++, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 5));
                body.addInstruction(i, new BuilderInstruction21c(Opcode.CHECK_CAST, 5, new ImmutableTypeReference("Lyar;")));
            }
            case CONTENT_PADDING -> {
                int i = site(body, 122, "Lqow;->a()F") + 2;
                body.addInstruction(i++, new BuilderInstruction22c(Opcode.IGET_OBJECT, 0, 7,
                        new ImmutableFieldReference(CONTENT_PADDING, "$anchoredDraggableState", "Ljr3;")));
                body.addInstruction(i++, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, 8, 0, 0, 0, 0,
                        new ImmutableMethodReference(SELECTION, "contentPadding", List.of("F", OBJECT), "F")));
                body.addInstruction(i, new BuilderInstruction11x(Opcode.MOVE_RESULT, 8));
            }
            case CATEGORY_BAR -> {
                // Face/pet groups have a separate static row. Apply the native align/background
                // modifier only on the parent and keep the undecorated input for Compose restarts.
                var padding = new ImmutableMethodReference(TOOLBAR, "ugphoto$barPadding", List.of("Lc7a;", "I"), "F");
                for (int pc : new int[]{221, 214}) {
                    int i = site(body, pc, "Lha90;->b(Lc7a;I)F");
                    body.replaceInstruction(i, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, 7, 0, 0, 0, 0, padding));
                }
                int row = site(body, 207, "Lyar;->s(Lyar;)Lyar;");
                body.removeInstruction(row + 1);
                body.replaceInstruction(row, new BuilderInstruction12x(Opcode.MOVE_OBJECT, 1, 0));
                body.removeInstruction(site(body, 200, "Lpsm;->i(Lc7a;Lyar;)V"));
                int surface = site(body, 109, "Lx3q;->O(Lc7a;Lyar;)Lyar;");
                var materialize = ((ReferenceInstruction) body.getInstructions().get(surface)).getReference();
                body.replaceInstruction(surface, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, 7, 4, 0, 0, 0, materialize));
                modifier(body, surface, 14, 7, 4, NAV_STYLE, "categoryBar");
            }
            default -> throw new IllegalArgumentException(method.toString());
        }
        return new ImmutableMethod(method.getDefiningClass(), method.getName(), method.getParameters(), method.getReturnType(),
                method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(), body);
    }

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
        var edited = new MutableMethodImplementation(new ImmutableMethodImplementation(body.getRegisterCount(),
                code, body.getTryBlocks(), body.getDebugItems()));
        // Decorate the resolved modifier, not the input captured by the restart lambda.
        modifier(edited, site(edited, 727, "Lmoc0;->T(Lyar;JLeq20;)Lyar;"), 2, 13, 2, NAV_STYLE, "actionBar");
        methods.add(new ImmutableMethod(TOOLBAR, "ugphoto$original$a", method.getParameters(), "V", method.getAccessFlags(),
                method.getAnnotations(), method.getHiddenApiRestrictions(), edited));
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
            if (!Set.of(HOME, HOME_LAYOUT, STATE, CONFIG, GALLERY, SETTINGS_CONTENT, SETTINGS, TOOLBAR, SHEET, CONTENT_PADDING, CATEGORY_BAR).contains(type)) {
                classes.add(cls);
                continue;
            }
            List<Method> methods = new ArrayList<>();
            for (Method method : cls.getMethods()) {
                if (type.equals(SETTINGS) && Set.of("a", "c", "d", "h", "k").contains(method.getName())) {
                    var style = new MutableMethodImplementation(method.getImplementation());
                    if (method.getName().equals("h")) {
                        // Keep the native separator's layout slot as a transparent group gap.
                        int i = site(style, 61, "Lgs6;->d:J");
                        style.replaceInstruction(i, new BuilderInstruction21s(Opcode.CONST_WIDE_16, 2, 0));
                    } else {
                        int pc = Map.of("a", 176, "c", 152, "d", 178, "k", 386).get(method.getName());
                        int composer = Map.of("a", 11, "c", 5, "d", 5, "k", 0).get(method.getName());
                        int i = site(style, pc, "Lmoc0;->T(Lyar;JLeq20;)Lyar;");
                        int source = ((FiveRegisterInstruction) style.getInstructions().get(i)).getRegisterC();
                        modifier(style, i, source, composer, source, ROWS, "card");
                    }
                    methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(), method.getReturnType(),
                            method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(), style));
                    patched.add(type + method.getName());
                    continue;
                }
                if ((type.equals(SHEET) && method.getName().equals("invoke"))
                        || (type.equals(CONTENT_PADDING) && method.getName().equals("invokeSuspend"))
                        || (type.equals(CATEGORY_BAR) && method.getName().equals("e") && method.getParameterTypes().size() == 5)) {
                    methods.add(selection(method));
                    patched.add(type + method.getName());
                    continue;
                }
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
                            List.of("Lyar;", "F", "Ljava/lang/Object;", "I"), "Lyar;");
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
                        // v13 holds the selected tab index also passed to each y1 icon/label pair.
                        body.replaceInstruction(i, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 4,
                                regs.getRegisterC(), regs.getRegisterD(), composer, 13, 0, helperRef));
                        homeBars++;
                    }
                    methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(), method.getReturnType(),
                            method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(), body));
                    // Static bridge helper so NavigationBarStyle doesn't need compile-time Lyar;
                    methods.add(new ImmutableMethod(HOME, "ugphoto$"+name,
                            List.of(new ImmutableMethodParameter("Lyar;", Set.of(), null),
                                    new ImmutableMethodParameter("F", Set.of(), null),
                                    new ImmutableMethodParameter("Ljava/lang/Object;", Set.of(), null),
                                    new ImmutableMethodParameter("I", Set.of(), null)),
                            "Lyar;", 0x1009, Set.of(), Set.of(),
                            new ImmutableMethodImplementation(5, List.of(
                                    new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 4, 1, 2, 3, 4, 0,
                                            new ImmutableMethodReference("Ldev/ugphoto/bridge/NavigationBarStyle;", name,
                                                    List.of("Ljava/lang/Object;", "F", "Ljava/lang/Object;", "I"), "Ljava/lang/Object;")),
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
                    var screen = new MutableMethodImplementation(new ImmutableMethodImplementation(body.getRegisterCount(),
                            edited, body.getTryBlocks(), body.getDebugItems()));
                    modifier(screen, site(screen, 48, "Ls1u;->D0(Lyar;Lb410;ZI)Lyar;"), 1, 12, 1, ROWS, "page");
                    methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(), method.getReturnType(),
                            method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(), screen));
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
            // PatchFolderTimeline still needs Lb91 in classes4 for the stock folder-cover reads.
            (Set.of(GALLERY, SETTINGS_CONTENT, SETTINGS, TOOLBAR, SHEET, CONTENT_PADDING).contains(type) ? overflow : classes).add(edited);
        }
        if (patched.size() != 17) throw new IllegalStateException("Expected 17 gallery hooks: " + patched);
        if (homeBars != 1) throw new IllegalStateException("Expected one home bottom-bar inset hook: " + homeBars);
        if (homeTints != 1) throw new IllegalStateException("Missing home tint");
        if (dividers != 1) throw new IllegalStateException("Expected one home divider: " + dividers);
        DexPool.writeTo(args[1], new ImmutableDexFile(dex.getOpcodes(), classes));
        DexPool.writeTo(args[2], new ImmutableDexFile(dex.getOpcodes(), overflow));
        System.out.println("Patched 1.22.0 gallery state, folder visibility, custom settings and toolbar layout (17 hooks)");
    }
}
