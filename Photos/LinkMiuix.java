import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction21c;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction31c;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference;
import com.android.tools.smali.dexlib2.rewriter.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.util.*;

/** Keep the separately optimized MIUIX runtime independent from the host's obfuscated Compose ABI. */
public final class LinkMiuix {
    private static final String PREFIX = "Ldev/ugphoto/miuix/";
    private static final String REPORT = "androidx.lifecycle.LifecycleDispatcher.report_fragment_tag";
    private static final Set<String> JNI = Set.of(
            "Landroidx/graphics/path/ConicConverter;",
            "Landroidx/graphics/path/PathIteratorPreApi34Impl;");

    public static void main(String[] args) throws Exception {
        var module = DexFileFactory.loadDexFile(args[0], null);
        Set<String> shared = new HashSet<>(JNI);
        Map<String, String> relocated = new HashMap<>();
        List<ClassDef> retained = new ArrayList<>();
        for (var cls : module.getClasses()) {
            String type = cls.getType();
            if (type.startsWith(PREFIX)) {
                retained.add(cls);
            } else if (JNI.contains(type) || (type.startsWith("Landroid/") && !type.startsWith("Landroid/support/"))) {
                // R8's platform API fallbacks and the AndroidX path JNI names are supplied by the host.
                shared.add(type);
            } else if (type.startsWith("Landroidx/") || type.startsWith("Landroid/support/")) {
                relocated.put(type, PREFIX + type.substring(1));
                retained.add(cls);
            } else {
                throw new IllegalStateException("Unexpected MIUIX dependency: " + type);
            }
        }
        Set<String> missing = new HashSet<>(shared);
        for (int i = 2; i < args.length && !missing.isEmpty(); i++) {
            for (var cls : DexFileFactory.loadDexFile(args[i], null).getClasses()) missing.remove(cls.getType());
        }
        if (!missing.isEmpty()) throw new IllegalStateException("Host lacks " + missing);
        // These two JNI classes are only registration targets in the pinned release. A future
        // library with an active Java implementation needs a fresh ABI check before sharing them.
        for (var cls : retained) for (var method : cls.getMethods()) {
            if (method.getImplementation() == null) continue;
            for (var ins : method.getImplementation().getInstructions()) {
                if (ins instanceof ReferenceInstruction ref && ref.getReference().toString().contains("Landroidx/graphics/path/"))
                    throw new IllegalStateException("Unexpected reference to shared JNI in " + method);
            }
        }
        var rewriter = new DexRewriter(new RewriterModule() {
            @Override public Rewriter<String> getTypeRewriter(Rewriters ignored) {
                return type -> {
                    int end = type.lastIndexOf('[') + 1;
                    String name = type.substring(end);
                    return type.substring(0, end) + relocated.getOrDefault(name, name);
                };
            }

            @Override public Rewriter<Instruction> getInstructionRewriter(Rewriters rewriters) {
                var base = new InstructionRewriter(rewriters);
                return ins -> {
                    // The Application and the added ComponentActivity each install a lifecycle
                    // fragment. A shared tag would let one runtime retrieve the other's fragment.
                    if ((ins.getOpcode() == Opcode.CONST_STRING || ins.getOpcode() == Opcode.CONST_STRING_JUMBO)
                            && ins instanceof ReferenceInstruction ref && ref.getReference() instanceof StringReference s
                            && s.getString().equals(REPORT)) {
                        int reg = ((OneRegisterInstruction) ins).getRegisterA();
                        var name = new ImmutableStringReference("dev.ugphoto.miuix." + REPORT);
                        return ins.getOpcode() == Opcode.CONST_STRING
                                ? new ImmutableInstruction21c(ins.getOpcode(), reg, name)
                                : new ImmutableInstruction31c(ins.getOpcode(), reg, name);
                    }
                    return base.rewrite(ins);
                };
            }
        });
        var input = new ImmutableDexFile(module.getOpcodes(), retained);
        DexPool.writeTo(args[1], rewriter.getDexFileRewriter().rewrite(input));
        System.out.printf("MIUIX: %d classes, %d relocated, %d shared with host%n",
                retained.size(), relocated.size(), module.getClasses().size() - retained.size());
    }
}
