import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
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
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.util.*;

/** 1.22.0 scoped per-folder sorting hooks (gt1 delegate, mt1.c1 query, AlbumFolderDetailActivity.B1, bq1 menu state). */
public final class PatchFolderSorting {
    static final String DELEGATE = "Lgt1;";
    static final String VM = "Lmt1;";
    static final String DETAIL = "Lcom/ugreen/modulescore/album/ui/folder/AlbumFolderDetailActivity;";
    static final String MENU_LAMBDA = "Lbq1;";
    static final String UP_LAMBDA = "Laq1;";
    static final String BRIDGE = "Ldev/ugphoto/bridge/FolderSorting;";

    private static ImmutableMethodReference bridge(String name, List<String> args, String result) {
        return new ImmutableMethodReference(BRIDGE, name, args, result);
    }
    private static Method body(Method method, List<Instruction> code, int registers) {
        return new ImmutableMethod(method.getDefiningClass(), method.getName(), method.getParameters(),
                method.getReturnType(), method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(),
                new ImmutableMethodImplementation(registers, code, List.of(), List.of()));
    }
    private static Method alias(Method method) {
        return new ImmutableMethod(method.getDefiningClass(), "ugphoto$original$" + method.getName(), method.getParameters(),
                method.getReturnType(), method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(),
                method.getImplementation());
    }
    private static ImmutableMethodReference original(Method method) {
        return new ImmutableMethodReference(method.getDefiningClass(), "ugphoto$original$" + method.getName(),
                method.getParameterTypes(), method.getReturnType());
    }
    private static Instruction callLike(Instruction old, MethodReference target) {
        if (old instanceof FiveRegisterInstruction r)
            return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, r.getRegisterCount(), r.getRegisterC(),
                    r.getRegisterD(), r.getRegisterE(), r.getRegisterF(), r.getRegisterG(), target);
        if (old instanceof RegisterRangeInstruction r)
            return new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, r.getStartRegister(), r.getRegisterCount(), target);
        throw new IllegalStateException("Unexpected native menu call");
    }
    private static Method helper(String owner, String name, List<String> params, String result, int registers, List<Instruction> code) {
        List<ImmutableMethodParameter> parameters = new ArrayList<>();
        for (String type : params) parameters.add(new ImmutableMethodParameter(type, Set.of(), null));
        return new ImmutableMethod(owner, name, parameters, result, 0x1009, Set.of(), Set.of(),
                new ImmutableMethodImplementation(registers, code, List.of(), List.of()));
    }

    public static void main(String[] args) throws Exception {
        var dex = DexFileFactory.loadDexFile(args[0], null);
        var previousSidecar = DexFileFactory.loadDexFile(args[1], null);
        List<ClassDef> main = new ArrayList<>(), sidecar = new ArrayList<>(previousSidecar.getClasses());
        Set<String> patched = new HashSet<>();
        int arrows = 0;

        for (ClassDef cls : dex.getClasses()) {
            String type = cls.getType();
            if (!Set.of(DELEGATE, VM, DETAIL, MENU_LAMBDA, UP_LAMBDA).contains(type)) {
                main.add(cls);
                continue;
            }
            List<Method> methods = new ArrayList<>();
            for (Method method : cls.getMethods()) {
                // The title arrow and system Back use separate callbacks. Leave pq1.handleOnBackPressed intact.
                if (type.equals(UP_LAMBDA) && method.getName().equals("invoke")) {
                    var impl = method.getImplementation();
                    List<Instruction> edited = new ArrayList<>();
                    for (var instruction : impl.getInstructions()) {
                        if (instruction instanceof ReferenceInstruction ref && ref.getReference() instanceof MethodReference target
                                && target.getDefiningClass().equals(DETAIL) && target.getName().equals("A1")
                                && target.getParameterTypes().isEmpty() && target.getReturnType().equals("V")) {
                            arrows++;
                            instruction = callLike(instruction, new ImmutableMethodReference(type, "ugphoto$up", List.of(DETAIL), "V"));
                            methods.add(helper(type, "ugphoto$up", List.of(DETAIL), "V", 2, List.of(
                                    new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 1, 0, 0, 0, 0,
                                            new ImmutableMethodReference("Ldev/ugphoto/bridge/FolderMemory;", "navigateUp",
                                                    List.of("Landroid/app/Activity;"), "Z")),
                                    new ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
                                    new ImmutableInstruction21t(Opcode.IF_NEZ, 0, 5),
                                    new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 1, 0, 0, 0, 0, target),
                                    new ImmutableInstruction10x(Opcode.RETURN_VOID))));
                        }
                        edited.add(instruction);
                    }
                    methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(), method.getReturnType(),
                            method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(),
                            new ImmutableMethodImplementation(impl.getRegisterCount(), edited, impl.getTryBlocks(), impl.getDebugItems())));
                    continue;
                }
                // 1. gt1.getValue(Object, grm) -> Object
                if (type.equals(DELEGATE) && method.getName().equals("getValue")
                        && method.getParameterTypes().equals(List.of("Ljava/lang/Object;", "Lgrm;"))
                        && method.getReturnType().equals("Ljava/lang/Object;")) {
                    methods.add(alias(method));
                    // v0=result, v1=this(gt1), v2=owner, v3=prop
                    methods.add(body(method, List.of(
                            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 3, 1, 2, 3, 0, 0,
                                    bridge("readDelegate", List.of("Ljava/lang/Object;", "Ljava/lang/Object;", "Ljava/lang/Object;"), "Ljava/lang/Object;")),
                            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                            new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0)), 4));
                    patched.add("read");
                    continue;
                }
                // 2. gt1.setValue(Object, grm, Object) -> V
                if (type.equals(DELEGATE) && method.getName().equals("setValue")
                        && method.getParameterTypes().equals(List.of("Ljava/lang/Object;", "Lgrm;", "Ljava/lang/Object;"))
                        && method.getReturnType().equals("V")) {
                    methods.add(alias(method));
                    // v0=this(gt1), v1=owner, v2=prop, v3=value
                    methods.add(body(method, List.of(
                            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 4, 0, 1, 2, 3, 0,
                                    bridge("writeDelegate", List.of("Ljava/lang/Object;", "Ljava/lang/Object;", "Ljava/lang/Object;", "Ljava/lang/Object;"), "V")),
                            new ImmutableInstruction10x(Opcode.RETURN_VOID)), 4));
                    patched.add("write");
                    continue;
                }
                // 3. mt1.c1(Lmt1;Lk8i;Lk8i$a;I)V (STATIC queryFolderList)
                if (type.equals(VM) && method.getName().equals("c1")
                        && method.getParameterTypes().equals(List.of("Lmt1;", "Lk8i;", "Lk8i$a;", "I"))
                        && method.getReturnType().equals("V")) {
                    methods.add(alias(method));
                    // Static: v0=vm, v1=k8i, v2=k8i$a, v3=int
                    methods.add(body(method, List.of(
                            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 0, 3, 0, 0, 0,
                                    bridge("beforeQuery", List.of("Ljava/lang/Object;", "I"), "I")),
                            new ImmutableInstruction11x(Opcode.MOVE_RESULT, 3),
                            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 4, 0, 1, 2, 3, 0, original(method)),
                            new ImmutableInstruction10x(Opcode.RETURN_VOID)), 4));
                    patched.add("query");
                    continue;
                }
                // 4. AlbumFolderDetailActivity.B1() -> Lmt1;
                if (type.equals(DETAIL) && method.getName().equals("B1")
                        && method.getParameterTypes().isEmpty() && method.getReturnType().equals(VM)) {
                    methods.add(alias(method));
                    // v0=vm, v1=this
                    methods.add(body(method, List.of(
                            new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 1, 0, 0, 0, 0, original(method)),
                            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 1, 0, 0, 0, 0,
                                    bridge("bind", List.of("Ljava/lang/Object;", "Ljava/lang/Object;"), "V")),
                            new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0)), 2));
                    patched.add("bind");
                    continue;
                }
                // 5. bq1.invoke: replace gt1.getValue -> ugphoto$sortMenuInitial, followed by e.f -> ugphoto$sortMenuState
                if (type.equals(MENU_LAMBDA) && method.getName().equals("invoke") && method.getImplementation() != null) {
                    var impl = method.getImplementation();
                    List<Instruction> edited = new ArrayList<>();
                    MethodReference nativeState = null;
                    boolean awaitingState = false;
                    for (Instruction instruction : impl.getInstructions()) {
                        if (instruction instanceof ReferenceInstruction ref && ref.getReference() instanceof MethodReference target) {
                            if (target.getDefiningClass().equals(DELEGATE) && target.getName().equals("getValue")) {
                                if (!patched.add("menuInitial")) throw new IllegalStateException("Multiple menu sort initializers in bq1");
                                instruction = callLike(instruction, new ImmutableMethodReference(MENU_LAMBDA,
                                        "ugphoto$sortMenuInitial", List.of(DELEGATE, "Ljava/lang/Object;", "Lgrm;"), "Ljava/lang/Object;"));
                                awaitingState = true;
                            } else if (awaitingState && target.getDefiningClass().equals("Landroidx/compose/runtime/e;") && target.getName().equals("f")) {
                                nativeState = target;
                                instruction = callLike(instruction, new ImmutableMethodReference(MENU_LAMBDA,
                                        "ugphoto$sortMenuState", target.getParameterTypes(), target.getReturnType()));
                                awaitingState = false;
                                patched.add("menuState");
                            }
                        }
                        edited.add(instruction);
                    }
                    if (nativeState == null || awaitingState || nativeState.getParameterTypes().size() != 1)
                        throw new IllegalStateException("Native sort menu state boundary not found in bq1");
                    methods.add(new ImmutableMethod(type, method.getName(), method.getParameters(), method.getReturnType(),
                            method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(),
                            new ImmutableMethodImplementation(impl.getRegisterCount(), edited, impl.getTryBlocks(), impl.getDebugItems())));
                    methods.add(helper(MENU_LAMBDA, "ugphoto$sortMenuInitial",
                            List.of(DELEGATE, "Ljava/lang/Object;", "Lgrm;"), "Ljava/lang/Object;", 4, List.of(
                                    new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 3, 1, 2, 3, 0, 0,
                                            bridge("menuInitial", List.of("Ljava/lang/Object;", "Ljava/lang/Object;", "Ljava/lang/Object;"), "Ljava/lang/Object;")),
                                    new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                    new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0))));
                    methods.add(helper(MENU_LAMBDA, "ugphoto$sortMenuState",
                            List.of("Ljava/lang/Object;"), nativeState.getReturnType(), 2, List.of(
                                    new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 1, 0, 0, 0, 0, nativeState),
                                    new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                    new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0,
                                            bridge("menuCreated", List.of("Ljava/lang/Object;"), "V")),
                                    new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0))));
                    continue;
                }
                methods.add(method);
            }
            sidecar.add(new ImmutableClassDef(type, cls.getAccessFlags(), cls.getSuperclass(), cls.getInterfaces(),
                    cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
        }

        if (arrows != 1) throw new IllegalStateException("Expected one folder up action: " + arrows);
        if (patched.size() != 6) throw new IllegalStateException("Expected six folder sort boundaries: " + patched);
        if (main.size() + sidecar.size() != dex.getClasses().size() + previousSidecar.getClasses().size())
            throw new IllegalStateException("Class count changed");
        DexPool.writeTo(args[2], new ImmutableDexFile(dex.getOpcodes(), main));
        DexPool.writeTo(args[3], new ImmutableDexFile(dex.getOpcodes(), sidecar));
        System.out.println("Patched six 1.22.0 folder sorting boundaries (gt1/mt1/AlbumFolderDetailActivity/bq1)");
    }
}
