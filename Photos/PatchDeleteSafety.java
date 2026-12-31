import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.util.*;

/** Wrap only 1.22.0 file-delete responses/progress (Lgy9; / Lhy9;); retain original coroutine code. */
public final class PatchDeleteSafety {
    public static void main(String[] args) throws Exception {
        var dex = DexFileFactory.loadDexFile(args[0], null);
        List<ClassDef> main = new ArrayList<>(), sidecar = new ArrayList<>();
        int patched = 0;
        for (ClassDef cls : dex.getClasses()) {
            boolean request = cls.getType().equals("Lgy9;");
            boolean progress = cls.getType().equals("Lhy9;");
            if (!request && !progress) { main.add(cls); continue; }
            List<Method> methods = new ArrayList<>();
            for (Method method : cls.getMethods()) {
                if (!method.getName().equals("invokeSuspend")
                        || !method.getParameterTypes().equals(List.of("Ljava/lang/Object;"))) {
                    methods.add(method); continue;
                }
                String originalName = "ugphoto$original$invokeSuspend";
                methods.add(new ImmutableMethod(cls.getType(), originalName, method.getParameters(),
                        method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                        method.getHiddenApiRestrictions(), method.getImplementation()));
                var original = new ImmutableMethodReference(cls.getType(), originalName,
                        method.getParameterTypes(), method.getReturnType());
                List<com.android.tools.smali.dexlib2.iface.instruction.Instruction> body = new ArrayList<>();
                if (progress) body.add(new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 2, 0, 0, 0, 0,
                        new ImmutableMethodReference("Ldev/ugphoto/bridge/DeleteSafety;", "beforeProgress", List.of("Ljava/lang/Object;"), "V")));
                if (request) body.add(new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 2, 0, 0, 0, 0,
                        new ImmutableMethodReference("Ldev/ugphoto/bridge/DeleteSafety;", "beginRequest", List.of("Ljava/lang/Object;"), "V")));
                body.add(new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 2, 3, 0, 0, 0, original));
                body.add(new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
                if (request) {
                    body.add(new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 2, 0, 0, 0, 0,
                            new ImmutableMethodReference("Ldev/ugphoto/bridge/DeleteSafety;", "response", List.of("Ljava/lang/Object;", "Ljava/lang/Object;"), "Ljava/lang/Object;")));
                    body.add(new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
                }
                body.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
                methods.add(new ImmutableMethod(cls.getType(), method.getName(), method.getParameters(),
                        method.getReturnType(), method.getAccessFlags(), method.getAnnotations(), method.getHiddenApiRestrictions(),
                        new ImmutableMethodImplementation(4, body, List.of(), List.of())));
                patched++;
            }
            sidecar.add(new ImmutableClassDef(cls.getType(), cls.getAccessFlags(), cls.getSuperclass(),
                    cls.getInterfaces(), cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
        }
        if (patched != 2 || sidecar.size() != 2) throw new IllegalStateException("Expected two delete-only coroutine hooks");
        DexPool.writeTo(args[1], new ImmutableDexFile(dex.getOpcodes(), main));
        DexPool.writeTo(args[2], new ImmutableDexFile(dex.getOpcodes(), sidecar));
        System.out.println("Patched two 1.22.0 file-delete coroutine hooks (gy9/hy9)");
    }
}
