import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.util.*;

/**
 * 1.22.0 local presentation rotation hooks. Original method implementations remain as exact aliases.
 * Args: <dex1_in> <dex4_in> <dex1_out> <dex4_out> <sidecar_out>
 * Relocates Lx9l; from classes.dex (at 65,536 limit) and 6 classes from classes4.dex to sidecar_out.
 */
public final class PatchLocalRotation {
    static final String BRIDGE = "Ldev/ugphoto/bridge/LocalRotation;";
    static final String FRAGMENT = "Lcom/ugreen/imagepreview/view/fragment/ImageFragment;";
    static final String SUB = "Lcom/davemorrissey/labs/subscaleview/SubsamplingScaleImageView;";
    static final String GIF = "Lcom/ugreen/imagepreview/view/BaseScaleLayout;";
    static final String RESOURCE = "La06;";
    static final String BUILDER = "Lx9l;";
    static final String REQUEST = "Lbal;";
    static final String LOADER = "Lcq9;";
    static final String PREVIEW = "Lcom/ugreen/modulescore/album/ui/preview/AlbumPreviewFragment;";
    static final String BASE = "Lcom/ugreen/imagepreview/view/fragment/BaseImagePreviewFragment;";
    static final String BITMAP = "Landroid/graphics/Bitmap;";
    static final Set<String> TYPES = Set.of(FRAGMENT, SUB, GIF, RESOURCE, BUILDER, LOADER, PREVIEW);

    private static Instruction hook(String name, List<String> params, String result, int count, int c, int d) {
        return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, count, c, d, 0, 0, 0,
                new ImmutableMethodReference(BRIDGE, name, params, result));
    }
    private static Method alias(Method m) {
        return new ImmutableMethod(m.getDefiningClass(), "ugphoto$original$" + m.getName(), m.getParameters(), m.getReturnType(),
                m.getAccessFlags(), m.getAnnotations(), m.getHiddenApiRestrictions(), m.getImplementation());
    }
    private static Method wrap(Method m, List<Instruction> code, int registers) {
        return new ImmutableMethod(m.getDefiningClass(), m.getName(), m.getParameters(), m.getReturnType(),
                m.getAccessFlags(), m.getAnnotations(), m.getHiddenApiRestrictions(),
                new ImmutableMethodImplementation(registers, code, List.of(), List.of()));
    }
    private static ImmutableMethodReference original(Method m) {
        return new ImmutableMethodReference(m.getDefiningClass(), "ugphoto$original$" + m.getName(),
                m.getParameterTypes(), m.getReturnType());
    }

    public static void main(String[] args) throws Exception {
        List<ClassDef> sidecar = new ArrayList<>();
        Set<String> hooks = new TreeSet<>();
        var opcodes = DexFileFactory.loadDexFile(args[0], null).getOpcodes();

        for (int source = 0; source < 2; source++) {
            var dex = DexFileFactory.loadDexFile(args[source], null);
            List<ClassDef> main = new ArrayList<>();
            for (ClassDef cls : dex.getClasses()) {
                String type = cls.getType();
                if (type.equals("Lrfa;")) { main.add(PatchFolderTimeline.folderRadius(cls, "A", 2, 400)); continue; }
                if (!TYPES.contains(type)) { main.add(cls); continue; }
                List<Method> methods = new ArrayList<>();
                for (Method m : cls.getMethods()) {
                    String name = m.getName();
                    List<Instruction> code = null;
                    int registers = 0;

                    if (type.equals(FRAGMENT) && name.equals("I0") && m.getParameterTypes().isEmpty()) {
                        // 0-arg rotate in 1.22.0 (always -90 deg CCW)
                        registers = 1;
                        code = List.of(
                                hook("rotate", List.of("Ljava/lang/Object;"), "V", 1, 0, 0),
                                new ImmutableInstruction10x(Opcode.RETURN_VOID));
                    } else if (type.equals(FRAGMENT) && name.equals("J1") && m.getParameterTypes().isEmpty()) {
                        registers = 1;
                        code = List.of(
                                hook("bindPreview", List.of("Ljava/lang/Object;"), "V", 1, 0, 0),
                                new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 0, 0, 0, 0, 0, original(m)),
                                new ImmutableInstruction10x(Opcode.RETURN_VOID));
                    } else if (type.equals(FRAGMENT) && name.equals("r0") && m.getParameterTypes().isEmpty()
                            && m.getReturnType().equals("[Ljava/lang/Integer;")) {
                        registers = 2;
                        code = List.of(
                                new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 1, 0, 0, 0, 0, original(m)),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                hook("previewSize", List.of("Ljava/lang/Object;", "[Ljava/lang/Integer;"), "[Ljava/lang/Integer;", 2, 1, 0),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
                    } else if (type.equals(PREVIEW) && name.equals("m0") && m.getParameterTypes().equals(List.of(BASE))
                            && m.getReturnType().equals(BITMAP)) {
                        if ((m.getAccessFlags() & 0x0008) == 0)
                            throw new IllegalStateException("AlbumPreviewFragment.m0 is no longer static");
                        registers = 3;
                        code = List.of(
                                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 2, 0, 0, 0, 0, original(m)),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                new ImmutableInstruction11n(Opcode.CONST_4, 1, 0),
                                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 3, 1, 2, 0, 0, 0,
                                        new ImmutableMethodReference(BRIDGE, "transitionBitmap",
                                                List.of("Ljava/lang/Object;", "Ljava/lang/Object;", BITMAP), BITMAP)),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
                    } else if (type.equals(PREVIEW) && name.equals("b0")
                            && m.getParameterTypes().equals(List.of("Ljava/io/File;", "I", "I"))
                            && m.getReturnType().equals(BITMAP)) {
                        // 1.22.0 param order: (this, File, int, int)
                        registers = 4;
                        code = List.of(
                                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 4, 0, 1, 2, 3, 0,
                                        new ImmutableMethodReference(BRIDGE, "transitionFile",
                                                List.of("Ljava/lang/Object;", "Ljava/io/File;", "I", "I"), BITMAP)),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
                    } else if (type.equals(SUB) && name.equals("s") && m.getParameterTypes().equals(List.of("Z"))
                            && m.getReturnType().equals("V")) {
                        registers = 2;
                        code = List.of(
                                new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 0, 1, 0, 0, 0, original(m)),
                                hook("reloadView", List.of("Ljava/lang/Object;"), "V", 1, 0, 0),
                                new ImmutableInstruction10x(Opcode.RETURN_VOID));
                    } else if (type.equals(GIF) && name.equals("l") && m.getParameterTypes().equals(List.of("Z"))
                            && m.getReturnType().equals("Z")) {
                        // BaseScaleLayout.l(boolean) returns boolean in 1.22.0! v0=ret, v1=this, v2=z
                        registers = 3;
                        code = List.of(
                                new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 1, 2, 0, 0, 0, original(m)),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
                                hook("reloadView", List.of("Ljava/lang/Object;"), "V", 1, 1, 0),
                                new ImmutableInstruction11x(Opcode.RETURN, 0));
                    } else if (((type.equals(SUB) && name.equals("r")) || (type.equals(GIF) && name.equals("m")))
                            && m.getParameterTypes().isEmpty() && m.getReturnType().equals("V")) {
                        registers = 1;
                        code = List.of(
                                hook("resetView", List.of("Ljava/lang/Object;"), "V", 1, 0, 0),
                                new ImmutableInstruction10x(Opcode.RETURN_VOID));
                    } else if (type.equals(RESOURCE) && name.equals("X") && m.getParameterTypes().size() == 11
                            && m.getReturnType().equals("Ljava/lang/String;")) {
                        int words = 1;
                        for (var param : m.getParameterTypes()) words += param.equals("J") || param.equals("D") ? 2 : 1;
                        registers = words + 2;
                        code = List.of(
                                new ImmutableInstruction3rc(Opcode.INVOKE_VIRTUAL_RANGE, 2, words, original(m)),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                hook("thumbnailUrl", List.of("Ljava/lang/Object;", "Ljava/lang/String;"), "Ljava/lang/String;", 2, 2, 0),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
                    } else if (type.equals(LOADER) && name.equals("a")
                            && m.getParameterTypes().equals(List.of(BUILDER, "Ljava/lang/Object;", "Landroid/content/Context;"))
                            && m.getReturnType().equals("V")) {
                        // Static void cq9.a(x9l, Object, Context): v0=builder, v1=model, v2=context
                        registers = 3;
                        code = List.of(
                                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 3, 0, 1, 2, 0, 0, original(m)),
                                hook("imageModel", List.of("Ljava/lang/Object;", "Ljava/lang/Object;"), "V", 2, 0, 1),
                                new ImmutableInstruction10x(Opcode.RETURN_VOID));
                    } else if (type.equals(LOADER) && name.equals("d")
                            && m.getParameterTypes().equals(List.of("Ljava/lang/Object;"))
                            && m.getReturnType().equals("Ljava/lang/String;")) {
                        // Static String cq9.d(Object): v0=ret, v1=arg
                        registers = 2;
                        code = List.of(
                                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 1, 0, 0, 0, 0, original(m)),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                hook("cacheKey", List.of("Ljava/lang/String;"), "Ljava/lang/String;", 1, 0, 0),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
                    } else if (type.equals(BUILDER) && name.equals("a")
                            && m.getParameterTypes().isEmpty() && m.getReturnType().equals(REQUEST)) {
                        registers = 2;
                        code = List.of(
                                new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 1, 0, 0, 0, 0, original(m)),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                hook("imageRequest", List.of("Ljava/lang/Object;"), "Ljava/lang/Object;", 1, 0, 0),
                                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0),
                                new ImmutableInstruction21c(Opcode.CHECK_CAST, 0, new ImmutableTypeReference(REQUEST)),
                                new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
                    }

                    if (code == null) { methods.add(m); continue; }
                    if (m.getImplementation() == null) throw new IllegalStateException("Missing original rotation body");
                    methods.add(alias(m));
                    methods.add(wrap(m, code, registers));
                    hooks.add(type + "->" + name);
                }
                sidecar.add(new ImmutableClassDef(type, cls.getAccessFlags(), cls.getSuperclass(), cls.getInterfaces(),
                        cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
            }
            DexPool.writeTo(args[source + 2], new ImmutableDexFile(dex.getOpcodes(), main));
        }
        if (sidecar.size() != 7 || hooks.size() != 13)
            throw new IllegalStateException("Expected seven native classes / thirteen local-only hooks: " + hooks);
        DexPool.writeTo(args[4], new ImmutableDexFile(opcodes, sidecar));
        System.out.println("Patched thirteen 1.22.0 local display hooks; seven native classes relocated intact");
    }
}
