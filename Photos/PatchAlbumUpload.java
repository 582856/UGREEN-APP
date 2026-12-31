import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.util.*;

/** Only the album selection worker. Generic folder uploads use a separate coroutine. */
public final class PatchAlbumUpload {
    public static void main(String[] args) throws Exception {
        var dex = DexFileFactory.loadDexFile(args[0], null);
        List<ClassDef> classes = new ArrayList<>();
        int hits = 0;
        for (ClassDef cls : dex.getClasses()) {
            if (cls.getType().equals("Ly4m;")) { classes.add(PatchFolderTimeline.folderRadius(cls, "l", 0, 551)); continue; }
            if (!cls.getType().equals("Lwv90;")) { classes.add(cls); continue; }
            List<Method> methods = new ArrayList<>();
            for (Method method : cls.getMethods()) {
                if (!method.getName().equals("invokeSuspend")) { methods.add(method); continue; }
                var body = new MutableMethodImplementation(method.getImplementation());
                int index = 0;
                for (Instruction insn : method.getImplementation().getInstructions()) {
                    index++;
                    if (insn.getOpcode() != Opcode.IGET_OBJECT || !(insn instanceof ReferenceInstruction ref)
                            || !(ref.getReference() instanceof FieldReference field)
                            || !field.getDefiningClass().equals(cls.getType()) || !field.getName().equals("$beans")
                            || !field.getType().equals("Ljava/util/List;")) continue;
                    int list = ((TwoRegisterInstruction) insn).getRegisterA();
                    var files = new ImmutableMethodReference("Ldev/ugphoto/bridge/AlbumUpload;", "files",
                            List.of(field.getType()), field.getType());
                    body.addInstruction(index, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, list, 0, 0, 0, 0, files));
                    body.addInstruction(index + 1, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, list));
                    hits++;
                }
                methods.add(new ImmutableMethod(cls.getType(), method.getName(), method.getParameters(),
                        method.getReturnType(), method.getAccessFlags(), method.getAnnotations(),
                        method.getHiddenApiRestrictions(), body));
            }
            classes.add(new ImmutableClassDef(cls.getType(), cls.getAccessFlags(), cls.getSuperclass(), cls.getInterfaces(),
                    cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
        }
        if (hits != 1) throw new IllegalStateException("Expected one album selection read, found " + hits);
        DexPool.writeTo(args[1], new ImmutableDexFile(dex.getOpcodes(), classes));
    }
}
