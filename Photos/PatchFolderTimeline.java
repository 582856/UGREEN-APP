import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.TypeReference;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.util.*;

/**
 * 1.22.0 folder timeline renderer, preview ordering, active grid, and return scroll hooks.
 * Args: <dex4_in> <sidecar_in> <dex4_out> <sidecar_out>
 * - sidecar_in contains AlbumFolderDetailActivity (from PatchFolderSorting): hook Z() -> zbj.c and u1() -> previewScroll
 * - dex4_in contains Lqh4;: hook folder preview case (CHECK_CAST Lpkn; -> activeGrid, hs9.V1 -> previewPhotos) and relocate Lqh4; to sidecar_out
 */
public final class PatchFolderTimeline {
    static final String DETAIL = "Lcom/ugreen/modulescore/album/ui/folder/AlbumFolderDetailActivity;";
    static final String PREVIEW_LAMBDA = "Lqh4;";
    static final String BRIDGE = "Ldev/ugphoto/bridge/FolderTimeline;";
    static final String CARD = "Ldev/ugphoto/bridge/FolderCard;";
    static final String REFRESH = "Lzbj;";

    private static ImmutableMethod copy(Method method, String name, MethodImplementation body) {
        return new ImmutableMethod(method.getDefiningClass(), name, method.getParameters(), method.getReturnType(),
                method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(), body);
    }

    private static Instruction callLike(Instruction instruction, MethodReference method) {
        if (instruction instanceof FiveRegisterInstruction r)
            return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, r.getRegisterCount(), r.getRegisterC(), r.getRegisterD(),
                    r.getRegisterE(), r.getRegisterF(), r.getRegisterG(), method);
        RegisterRangeInstruction r = (RegisterRangeInstruction) instruction;
        return new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, r.getStartRegister(), r.getRegisterCount(), method);
    }

    // The three native folder grids already clip the square. Replace just the radius for
    // HomeFolder, leaving the photo radius and the composer's dimension read untouched.
    static ClassDef folderRadius(ClassDef cls, String name, int item, int address) {
        List<Method> methods = new ArrayList<>();
        int hits = 0;
        for (Method method : cls.getMethods()) {
            if (!name.equals(method.getName())) { methods.add(method); continue; }
            var body = new MutableMethodImplementation(method.getImplementation());
            var code = body.getInstructions();
            for (int i = 2; i < code.size(); i++) {
                if (code.get(i).getLocation().getCodeAddress() != address
                        || !(code.get(i) instanceof BuilderInstruction35c shape)
                        || !shape.getReference().toString().equals("Ldm00;->a(F)Lcm00;")
                        || !(code.get(i-2) instanceof BuilderInstruction35c read)
                        || !read.getReference().toString().equals("Lha90;->m(IILc7a;)F")) continue;
                int zero = read.getRegisterD(); // flags=0, reused as zero by the following Box
                var original = body.newLabelForIndex(i);
                body.addInstruction(i++, new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 1, item, 0, 0, 0, 0,
                        new ImmutableMethodReference("La06;", "Q", List.of(), "Z")));
                body.addInstruction(i++, new BuilderInstruction11x(Opcode.MOVE_RESULT, zero));
                body.addInstruction(i++, new BuilderInstruction21t(Opcode.IF_EQZ, zero, original));
                body.addInstruction(i++, new BuilderInstruction21ih(Opcode.CONST_HIGH16, shape.getRegisterC(), Float.floatToIntBits(12f)));
                body.addInstruction(i, new BuilderInstruction11n(Opcode.CONST_4, zero, 0));
                hits++;
                break;
            }
            methods.add(copy(method, name, body));
        }
        if (hits != 1) throw new IllegalStateException("Folder shape changed: " + cls.getType());
        return new ImmutableClassDef(cls.getType(), cls.getAccessFlags(), cls.getSuperclass(), cls.getInterfaces(),
                cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods);
    }

    // DayFour's dense image loader accepts only pictures. Keep folder rows on PhotoItem.
    private static MethodImplementation denseFolders(MethodImplementation impl) {
        var body = new MutableMethodImplementation(impl);
        var code = body.getInstructions();
        for (int i = 0; i < code.size(); i++) {
            if (code.get(i).getLocation().getCodeAddress() != 482
                    || !(code.get(i) instanceof BuilderInstruction21t branch)
                    || branch.getOpcode() != Opcode.IF_EQZ || branch.getRegisterA() != 55
                    || branch.getTarget().getCodeAddress() != 540) continue;
            body.addInstruction(++i, new BuilderInstruction3rc(Opcode.INVOKE_VIRTUAL_RANGE, 48, 1,
                    new ImmutableMethodReference("La06;", "Q", List.of(), "Z")));
            body.addInstruction(++i, new BuilderInstruction11x(Opcode.MOVE_RESULT, 55));
            body.addInstruction(++i, new BuilderInstruction21t(Opcode.IF_NEZ, 55, branch.getTarget()));
            return body;
        }
        throw new IllegalStateException("Dense renderer changed");
    }

    // Dense PhotoItem builds its own modifier. Clip before its background so the corners
    // remain transparent. v11 holds the original grid headers throughout this method.
    private static MethodImplementation denseClip(MethodImplementation impl) {
        var body = new MutableMethodImplementation(impl);
        var code = body.getInstructions();
        for (int i = 0; i < code.size(); i++) {
            if (code.get(i).getLocation().getCodeAddress() != 494
                    || !(code.get(i) instanceof BuilderInstruction11x move)
                    || move.getOpcode() != Opcode.MOVE_RESULT_OBJECT || move.getRegisterA() != 2
                    || !(code.get(i-1) instanceof BuilderInstruction35c ratio)
                    || !ratio.getReference().toString().equals("Ly5a0;->y(Lyar;F)Lyar;")) continue;
            body.addInstruction(++i, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, 2, 11, 0, 0, 0,
                    new ImmutableMethodReference(CARD, "clip", List.of("Ljava/lang/Object;", "Ljava/lang/Object;"), "Ljava/lang/Object;")));
            body.addInstruction(++i, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 2));
            body.addInstruction(++i, new BuilderInstruction21c(Opcode.CHECK_CAST, 2, new ImmutableTypeReference("Lyar;")));
            return body;
        }
        throw new IllegalStateException("Dense cell modifier changed");
    }

    // Only the day grid's PhotoItem and dense PhotoItem call sites need the generation callback.
    private static Method thumbnailRenderer(MethodReference target) {
        List<ImmutableMethodParameter> parameters = new ArrayList<>();
        int reg = 3, headers = -1, callback = -1;
        for (CharSequence raw : target.getParameterTypes()) {
            String type = raw.toString();
            if (type.equals("Ll2u;")) headers = reg;
            if (type.equals("Lfvi;")) callback = reg;
            parameters.add(new ImmutableMethodParameter(type, Set.of(), null));
            reg += type.equals("J") || type.equals("D") ? 2 : 1;
        }
        if (!target.getParameterTypes().get(0).equals("La06;") || headers < 0 || callback <= headers
                || !target.getReturnType().equals("V")) throw new IllegalStateException("Unexpected thumbnail ABI");
        var hook = new ImmutableMethodReference(BRIDGE, "thumbnailStatus",
                List.of("Ljava/lang/Object;", "Ljava/lang/Object;", "Ljava/lang/Object;"), "Ljava/lang/Object;");
        List<Instruction> code = new ArrayList<>();
        code.add(new ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 0, headers));
        if (target.getName().equals("C")) {
            if (reg != 39 || !target.getParameterTypes().get(2).equals("Lyar;")
                    || !target.getParameterTypes().get(5).equals("I") || !target.getParameterTypes().get(6).equals("J"))
                throw new IllegalStateException("Unexpected PhotoItem parameters");
            code.add(new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 3, 3, 5, 0, 0, 0,
                    new ImmutableMethodReference(CARD, "decorate",
                            List.of("Ljava/lang/Object;", "Ljava/lang/Object;", "Ljava/lang/Object;"), "Ljava/lang/Object;")));
            code.add(new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 5));
            code.add(new ImmutableInstruction21c(Opcode.CHECK_CAST, 5, new ImmutableTypeReference("Lyar;")));
            // Supply the native folder icon without the generic file tint. Only these two
            // default-mask bits change, and only for folder cards in a custom timeline.
            code.add(new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 3, 0, 0, 0, 0,
                    new ImmutableMethodReference(CARD, "icon", List.of("Ljava/lang/Object;", "Ljava/lang/Object;"), "I")));
            code.add(new ImmutableInstruction11x(Opcode.MOVE_RESULT, 2));
            code.add(new ImmutableInstruction21t(Opcode.IF_EQZ, 2, 7));
            code.add(new ImmutableInstruction12x(Opcode.MOVE, 8, 2));
            code.add(new ImmutableInstruction21c(Opcode.SGET_WIDE, 9, new ImmutableFieldReference("Los9;", "i", "J")));
            code.add(new ImmutableInstruction22b(Opcode.AND_INT_LIT8, 38, 38, ~0x60));
        }
        code.addAll(List.of(
                new ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 1, callback),
                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 3, 3, 0, 1, 0, 0, hook),
                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, callback),
                new ImmutableInstruction21c(Opcode.CHECK_CAST, callback, new ImmutableTypeReference("Lfvi;")),
                new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, 3, reg - 3, ImmutableMethodReference.of(target)),
                new ImmutableInstruction10x(Opcode.RETURN_VOID)));
        return new ImmutableMethod("Lcz80;", "ugphoto$thumbnail" + target.getName(), parameters, "V", 0x1009,
                Set.of(), Set.of(), new ImmutableMethodImplementation(reg, code, List.of(), List.of()));
    }

    private static Method renderer(MethodReference target) {
        List<Instruction> code = new ArrayList<>();
        List<ImmutableMethodParameter> parameters = new ArrayList<>();
        int count = target.getParameterTypes().size();
        if (count != 65 || !target.getParameterTypes().get(56).equals("Lc7a;"))
            throw new IllegalStateException("Unexpected 1.22.0 folder renderer ABI: count=" + count);
        code.add(new ImmutableInstruction21s(Opcode.CONST_16, 0, count));
        code.add(new ImmutableInstruction22c(Opcode.NEW_ARRAY, 0, 0, new ImmutableTypeReference("[Ljava/lang/Object;")));
        int register = 5, index = 0;
        for (CharSequence raw : target.getParameterTypes()) {
            String type = raw.toString();
            parameters.add(new ImmutableMethodParameter(type, Set.of(), null));
            boolean object = type.startsWith("L") || type.startsWith("[");
            boolean wide = type.equals("J") || type.equals("D");
            code.add(new ImmutableInstruction22x(object ? Opcode.MOVE_OBJECT_FROM16 : wide ? Opcode.MOVE_WIDE_FROM16 : Opcode.MOVE_FROM16, 2, register));
            if (!object) {
                String boxed = switch (type) {
                    case "Z" -> "Ljava/lang/Boolean;";
                    case "I" -> "Ljava/lang/Integer;";
                    case "F" -> "Ljava/lang/Float;";
                    case "J" -> "Ljava/lang/Long;";
                    case "D" -> "Ljava/lang/Double;";
                    default -> throw new IllegalStateException(type);
                };
                var box = new ImmutableMethodReference(boxed, "valueOf", List.of(type), boxed);
                code.add(new ImmutableInstruction35c(Opcode.INVOKE_STATIC, wide ? 2 : 1, 2, 3, 0, 0, 0, box));
                code.add(new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 2));
            }
            code.add(new ImmutableInstruction21s(Opcode.CONST_16, 1, index++));
            code.add(new ImmutableInstruction23x(Opcode.APUT_OBJECT, 2, 0, 1));
            register += wide ? 2 : 1;
        }
        code.add(new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0,
                new ImmutableMethodReference(BRIDGE, "render", List.of("[Ljava/lang/Object;"), "V")));
        code.add(new ImmutableInstruction10x(Opcode.RETURN_VOID));
        return new ImmutableMethod(DETAIL, "ugphoto$timelineList", parameters, "V", 0x1009, Set.of(), Set.of(),
                new ImmutableMethodImplementation(register, code, List.of(), List.of()));
    }

    public static void main(String[] args) throws Exception {
        var dex4 = DexFileFactory.loadDexFile(args[0], null);
        var sidecarIn = DexFileFactory.loadDexFile(args[1], null);
        List<ClassDef> dex4Out = new ArrayList<>();
        List<ClassDef> sidecarOut = new ArrayList<>();
        Set<String> changed = new HashSet<>();

        // 1. Patch AlbumFolderDetailActivity inside sidecarIn
        for (ClassDef cls : sidecarIn.getClasses()) {
            if (!cls.getType().equals(DETAIL)) {
                sidecarOut.add(cls);
                continue;
            }
            List<Method> methods = new ArrayList<>();
            for (Method method : cls.getMethods()) {
                if (method.getName().equals("u1")
                        && method.getParameterTypes().equals(List.of("I", "Loek;", "Ltra;"))) {
                    methods.add(copy(method, "ugphoto$original$u1", method.getImplementation()));
                    // Registers: v0=tmp, v1=unused, v2=this, v3=int, v4=oek, v5=tra
                    List<Instruction> body = List.of(
                            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 2, 4, 0, 0, 0,
                                    new ImmutableMethodReference(BRIDGE, "previewScroll", List.of("Ljava/lang/Object;", "Ljava/lang/Object;"), "Z")),
                            new ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
                            new ImmutableInstruction21t(Opcode.IF_EQZ, 0, 5),
                            new ImmutableInstruction21c(Opcode.SGET_OBJECT, 0, new ImmutableFieldReference("Lhl90;", "a", "Lhl90;")),
                            new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0),
                            new ImmutableInstruction3rc(Opcode.INVOKE_VIRTUAL_RANGE, 2, 4,
                                    new ImmutableMethodReference(DETAIL, "ugphoto$original$u1", method.getParameterTypes(), method.getReturnType())),
                            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                            new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
                    methods.add(copy(method, method.getName(), new ImmutableMethodImplementation(6, body, List.of(), List.of())));
                    changed.add("scroll");
                    continue;
                }
                if (method.getName().equals("Z") && method.getImplementation() != null) {
                    var impl = method.getImplementation();
                    List<Instruction> body = new ArrayList<>();
                    for (Instruction instruction : impl.getInstructions()) {
                        if (instruction instanceof ReferenceInstruction ref && ref.getReference() instanceof MethodReference target) {
                            if (target.getDefiningClass().equals(REFRESH) && target.getName().equals("c")
                                    && target.getParameterTypes().size() == 65) {
                                if (!changed.add("render")) throw new IllegalStateException("Duplicate folder renderer");
                                methods.add(renderer(target));
                                instruction = callLike(instruction, new ImmutableMethodReference(DETAIL, "ugphoto$timelineList", target.getParameterTypes(), "V"));
                            }
                        }
                        body.add(instruction);
                    }
                    methods.add(copy(method, method.getName(),
                            new ImmutableMethodImplementation(impl.getRegisterCount(), body, impl.getTryBlocks(), impl.getDebugItems())));
                    continue;
                }
                methods.add(method);
            }
            sidecarOut.add(new ImmutableClassDef(cls.getType(), cls.getAccessFlags(), cls.getSuperclass(), cls.getInterfaces(),
                    cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
        }

        // 2. Patch Lqh4; from dex4 and relocate to sidecarOut
        for (ClassDef cls : dex4.getClasses()) {
            if (cls.getType().equals("Lb91;")) {
                // Read the display-only fallback inside the native folder branch, where
                // Compose observes the result. Clicks and selection keep the original item.
                List<Method> methods = new ArrayList<>();
                int reads = 0;
                for (Method method : cls.getMethods()) {
                    if (method.getName().equals("E")) {
                        methods.add(copy(method, "E", denseClip(method.getImplementation())));
                        changed.add("dense-clip");
                        continue;
                    }
                    if (!method.getName().equals("C")) { methods.add(method); continue; }
                    var impl = method.getImplementation();
                    List<Instruction> body = new ArrayList<>();
                    for (Instruction ins : impl.getInstructions()) {
                        if (ins instanceof ReferenceInstruction ref && ref.getReference() instanceof MethodReference target
                                && target.getDefiningClass().equals("La06;") && Set.of("N", "W", "J").contains(target.getName())) {
                            String name = switch (target.getName()) {
                                case "N" -> "count";
                                case "W" -> "urls";
                                default -> "ids";
                            };
                            ins = callLike(ins, new ImmutableMethodReference("Ldev/ugphoto/bridge/FolderCover;", name,
                                    List.of("Ljava/lang/Object;"), target.getReturnType()));
                            reads++;
                        }
                        body.add(ins);
                    }
                    methods.add(copy(method, method.getName(), new ImmutableMethodImplementation(
                            impl.getRegisterCount(), body, impl.getTryBlocks(), impl.getDebugItems())));
                }
                if (reads != 8) throw new IllegalStateException("Unexpected folder cover reads: " + reads);
                dex4Out.add(new ImmutableClassDef(cls.getType(), cls.getAccessFlags(), cls.getSuperclass(), cls.getInterfaces(),
                        cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
                changed.add("covers");
                continue;
            }
            if (cls.getType().equals("Lcz80;")) {
                List<Method> methods = new ArrayList<>();
                for (Method method : cls.getMethods()) {
                    if (!method.getName().equals("b") || method.getParameterTypes().size() != 13) {
                        methods.add(method);
                        continue;
                    }
                    var impl = method.getImplementation();
                    List<Instruction> body = new ArrayList<>();
                    for (Instruction instruction : impl.getInstructions()) {
                        if (instruction instanceof ReferenceInstruction ref && ref.getReference() instanceof MethodReference target
                                && target.getDefiningClass().equals("Lb91;") && Set.of("C", "E").contains(target.getName())) {
                            if (changed.add("thumbnail" + target.getName())) methods.add(thumbnailRenderer(target));
                            instruction = callLike(instruction, new ImmutableMethodReference(cls.getType(),
                                    "ugphoto$thumbnail" + target.getName(), target.getParameterTypes(), "V"));
                        }
                        body.add(instruction);
                    }
                    methods.add(copy(method, method.getName(), denseFolders(new ImmutableMethodImplementation(
                            impl.getRegisterCount(), body, impl.getTryBlocks(), impl.getDebugItems()))));
                }
                sidecarOut.add(new ImmutableClassDef(cls.getType(), cls.getAccessFlags(), cls.getSuperclass(), cls.getInterfaces(),
                        cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
                continue;
            }
            if (cls.getType().equals("Lmx80;")) {
                List<Method> methods = new ArrayList<>();
                for (Method method : cls.getMethods()) {
                    if (!method.getName().equals("invoke") || !method.getParameterTypes().equals(List.of("Ljava/lang/Object;"))) {
                        methods.add(method);
                        continue;
                    }
                    methods.add(copy(method, "ugphoto$original$invoke", method.getImplementation()));
                    List<Instruction> body = List.of(
                            new ImmutableInstruction22c(Opcode.IGET_OBJECT, 1, 2,
                                    new ImmutableFieldReference("Lmx80;", "b", "Ljava/util/List;")),
                            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 1, 3, 0, 0, 0,
                                    new ImmutableMethodReference(BRIDGE, "scrollLabel",
                                            List.of("Ljava/util/List;", "Ljava/lang/Object;"), "Ljava/lang/String;")),
                            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                            new ImmutableInstruction21t(Opcode.IF_EQZ, 0, 3),
                            new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0),
                            new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 2, 3, 0, 0, 0,
                                    new ImmutableMethodReference("Lmx80;", "ugphoto$original$invoke",
                                            method.getParameterTypes(), method.getReturnType())),
                            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                            new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
                    methods.add(copy(method, method.getName(), new ImmutableMethodImplementation(4, body, List.of(), List.of())));
                    if (!changed.add("date-label")) throw new IllegalStateException("Duplicate timeline date formatter");
                }
                sidecarOut.add(new ImmutableClassDef(cls.getType(), cls.getAccessFlags(), cls.getSuperclass(), cls.getInterfaces(),
                        cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
                continue;
            }
            if (!cls.getType().equals(PREVIEW_LAMBDA)) {
                dex4Out.add(cls);
                continue;
            }
            List<Method> methods = new ArrayList<>();
            for (Method method : cls.getMethods()) {
                if (!method.getName().equals("invoke") || method.getImplementation() == null) {
                    methods.add(method);
                    continue;
                }
                var impl = method.getImplementation();
                List<Instruction> body = new ArrayList<>();
                boolean inFolderCase = false;
                for (Instruction instruction : impl.getInstructions()) {
                    if (instruction instanceof ReferenceInstruction ref) {
                        if (instruction.getOpcode() == Opcode.CHECK_CAST
                                && ref.getReference() instanceof TypeReference tr
                                && tr.getType().equals(DETAIL)) {
                            inFolderCase = true;
                        } else if (inFolderCase && ref.getReference() instanceof MethodReference target
                                && target.getDefiningClass().equals("Lhs9;") && target.getName().equals("V1")
                                && target.getParameterTypes().equals(List.of("Ljava/util/Collection;"))) {
                            if (!changed.add("preview")) throw new IllegalStateException("Duplicate preview collection in qh4");
                            instruction = callLike(instruction, new ImmutableMethodReference(BRIDGE, "previewPhotos",
                                    List.of("Ljava/util/Collection;"), "Ljava/util/ArrayList;"));
                            inFolderCase = false;
                        } else if (inFolderCase && ref.getReference() instanceof MethodReference target
                                && target.getDefiningClass().equals("Lpkn;")
                                && (target.getName().equals("i") || target.getName().equals("d"))) {
                            // Note: we also intercept activeGrid at qh4's pkn lookup right below!
                        }
                    }
                    body.add(instruction);
                }
                // Wrap qh4.invoke so before invoking original, if this.b/c/d/e/f holds a folder pkn, swap activeGrid via FolderTimeline.activeGrid(qh4)
                // Wait: even simpler! In qh4.invoke, when this is the AlbumFolderDetailActivity case, we hook FolderTimeline.syncPreviewGrid(this) at entry!
                methods.add(copy(method, "ugphoto$original$invoke",
                        new ImmutableMethodImplementation(impl.getRegisterCount(), body, impl.getTryBlocks(), impl.getDebugItems())));
                // Wrapper: v0=result, v1=this, v2=arg0, v3=arg1
                List<Instruction> wrap = List.of(
                        new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 1, 0, 0, 0, 0,
                                new ImmutableMethodReference(BRIDGE, "syncPreviewLambda", List.of("Ljava/lang/Object;"), "V")),
                        new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 3, 1, 2, 3, 0, 0,
                                new ImmutableMethodReference(PREVIEW_LAMBDA, "ugphoto$original$invoke", method.getParameterTypes(), method.getReturnType())),
                        new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                        new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
                methods.add(copy(method, method.getName(), new ImmutableMethodImplementation(4, wrap, List.of(), List.of())));
                changed.add("grid");
            }
            sidecarOut.add(new ImmutableClassDef(cls.getType(), cls.getAccessFlags(), cls.getSuperclass(), cls.getInterfaces(),
                    cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
        }

        if (!changed.equals(Set.of("render", "preview", "scroll", "grid", "date-label", "thumbnailC", "thumbnailE", "covers", "dense-clip")))
            throw new IllegalStateException("Missing timeline boundaries: " + changed);
        DexPool.writeTo(args[2], new ImmutableDexFile(dex4.getOpcodes(), dex4Out));
        DexPool.writeTo(args[3], new ImmutableDexFile(sidecarIn.getOpcodes(), sidecarOut));
        System.out.println("Patched 1.22.0 folder timeline render, preview ordering, active grid, and return scroll");
    }
}
