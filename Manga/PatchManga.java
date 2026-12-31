import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.builder.MethodImplementationBuilder;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.util.*;
import static com.android.tools.smali.dexlib2.Opcode.*;

/** UGREEN 1.23.0 (41461). Keep the native login, connection setup and Flutter engine. */
public final class PatchManga {
    static final String ACTIVITY = "Landroid/app/Activity;", STRING = "Ljava/lang/String;";
    static final String HOME = "Lcom/ugreen/modulescore/main/ui/home/HomeActivity;";
    static final String DESKTOP = "Lcom/ugreen/modulescore/desktop/DesktopMainActivity;";
    static final String INIT = "ugmanga$initHome";
    static final String FRAGMENT = "Lio/flutter/embedding/android/FlutterFragment;";
    static final String EXIT = "Lzephyr/ugmanga/MangaExit;", CONTEXT = "Landroid/content/Context;";

    static Method copy(Method m, String name, MethodImplementation impl) {
        return new ImmutableMethod(m.getDefiningClass(), name, m.getParameters(), m.getReturnType(),
                m.getAccessFlags(), m.getAnnotations(), m.getHiddenApiRestrictions(), impl);
    }

    static Method wrapper(Method m) {
        // v0..5 are the arguments of kw00.G, v6 is the activity and v7 its saved state.
        var b = new MethodImplementationBuilder(8);
        var end = b.getLabel("end");
        b.addInstruction(new BuilderInstruction35c(INVOKE_VIRTUAL, 2, 6, 7, 0, 0, 0,
                new ImmutableMethodReference(m.getDefiningClass(), INIT, m.getParameterTypes(), "V")));
        b.addInstruction(new BuilderInstruction35c(INVOKE_VIRTUAL, 1, 6, 0, 0, 0, 0,
                new ImmutableMethodReference(ACTIVITY, "isFinishing", List.of(), "Z")));
        b.addInstruction(new BuilderInstruction11x(MOVE_RESULT, 0));
        b.addInstruction(new BuilderInstruction21t(IF_NEZ, 0, end));
        b.addInstruction(new BuilderInstruction35c(INVOKE_STATIC, 0, 0, 0, 0, 0, 0,
                new ImmutableMethodReference("Lt8u;", "t", List.of(), "Z")));
        b.addInstruction(new BuilderInstruction11x(MOVE_RESULT, 0));
        b.addInstruction(new BuilderInstruction21t(IF_EQZ, 0, end));
        b.addInstruction(new BuilderInstruction35c(INVOKE_STATIC, 1, 6, 0, 0, 0, 0,
                new ImmutableMethodReference(EXIT, "connected", List.of(CONTEXT), "V")));
        // Same application ID and route used by the native comic launcher (iq4).
        b.addInstruction(new BuilderInstruction35c(INVOKE_STATIC, 0, 0, 0, 0, 0, 0,
                new ImmutableMethodReference("Ldv;", "o", List.of(), "Ldv;")));
        b.addInstruction(new BuilderInstruction11x(MOVE_RESULT_OBJECT, 0));
        b.addInstruction(new BuilderInstruction31c(CONST_STRING_JUMBO, 1, new ImmutableStringReference("com.ugreen.comic")));
        b.addInstruction(new BuilderInstruction35c(INVOKE_VIRTUAL, 2, 0, 1, 0, 0, 0,
                new ImmutableMethodReference("Ldv;", "u", List.of(STRING), "V")));
        b.addInstruction(new BuilderInstruction12x(MOVE_OBJECT, 0, 6));
        b.addInstruction(new BuilderInstruction31c(CONST_STRING_JUMBO, 1, new ImmutableStringReference("ug_comic")));
        for (int i = 2; i <= 4; i++) b.addInstruction(new BuilderInstruction11n(CONST_4, i, 0));
        b.addInstruction(new BuilderInstruction21s(CONST_16, 5, 760));
        b.addInstruction(new BuilderInstruction3rc(INVOKE_STATIC_RANGE, 0, 6,
                new ImmutableMethodReference("Lkw00;", "G", List.of("Landroid/content/Context;", STRING,
                        "Ljava/util/HashMap;", STRING, "Z", "I"), "V")));
        b.addInstruction(new BuilderInstruction35c(INVOKE_VIRTUAL, 1, 6, 0, 0, 0, 0,
                new ImmutableMethodReference(ACTIVITY, "finish", List.of(), "V")));
        b.addInstruction(new BuilderInstruction35c(INVOKE_VIRTUAL, 3, 6, 4, 4, 0, 0,
                new ImmutableMethodReference(ACTIVITY, "overridePendingTransition", List.of("I","I"), "V")));
        b.addLabel("end");
        b.addInstruction(new BuilderInstruction10x(RETURN_VOID));
        return copy(m, "onCreate", b.getMethodImplementation());
    }

    // The isClose=false branch and unrelated Flutter routes keep their original navigation.
    static Method closeEvent(Method m) {
        var body = new MutableMethodImplementation(m.getImplementation());
        int index = 0;
        for (var insn : m.getImplementation().getInstructions()) {
            if (insn.getOpcode() == INVOKE_VIRTUAL && insn instanceof ReferenceInstruction ref
                    && ref.getReference() instanceof MethodReference call && call.getDefiningClass().equals("Ldv;")
                    && call.getName().equals("b") && call.getParameterTypes().equals(List.of(CONTEXT, STRING))) {
                var regs = (FiveRegisterInstruction) insn;
                if (regs.getRegisterCount() != 3) throw new IllegalStateException("Unexpected close arguments");
                body.replaceInstruction(index, new BuilderInstruction35c(INVOKE_STATIC, 3, regs.getRegisterC(),
                        regs.getRegisterD(), regs.getRegisterE(), 0, 0, new ImmutableMethodReference("Lrk4;",
                        "ugmanga$close", List.of("Ldv;", CONTEXT, STRING), "V")));
                return copy(m, m.getName(), body);
            }
            index++;
        }
        throw new IllegalStateException("Missing Flutter close event");
    }

    static Method closeWrapper() {
        var b = new MethodImplementationBuilder(4);
        b.addInstruction(new BuilderInstruction35c(INVOKE_STATIC, 1, 2, 0, 0, 0, 0,
                new ImmutableMethodReference(EXIT, "close", List.of(CONTEXT), "Z")));
        b.addInstruction(new BuilderInstruction11x(MOVE_RESULT, 0));
        b.addInstruction(new BuilderInstruction21t(IF_NEZ, 0, b.getLabel("end")));
        b.addInstruction(new BuilderInstruction35c(INVOKE_VIRTUAL, 3, 1, 2, 3, 0, 0,
                new ImmutableMethodReference("Ldv;", "b", List.of(CONTEXT, STRING), "V")));
        b.addLabel("end");
        b.addInstruction(new BuilderInstruction10x(RETURN_VOID));
        var args = List.of("Ldv;", CONTEXT, STRING).stream()
                .map(type -> new ImmutableMethodParameter(type, Set.of(), null)).toList();
        return new ImmutableMethod("Lrk4;", "ugmanga$close", args, "V", 0x1009,
                Set.of(), Set.of(), b.getMethodImplementation());
    }

    static Method startup(Method m) {
        var b = new MethodImplementationBuilder(7);
        var normal = b.getLabel("normal");
        // Only replace OpenLocalDeviceConnecting with the platform's OpenLocalLoginPage.
        b.addInstruction(new BuilderInstruction22c(INSTANCE_OF, 0, 3, new ImmutableTypeReference("Liq9;")));
        b.addInstruction(new BuilderInstruction21t(IF_EQZ, 0, normal));
        b.addInstruction(new BuilderInstruction35c(INVOKE_STATIC, 1, 2, 0, 0, 0, 0,
                new ImmutableMethodReference(EXIT, "manual", List.of(CONTEXT), "Z")));
        b.addInstruction(new BuilderInstruction11x(MOVE_RESULT, 0));
        b.addInstruction(new BuilderInstruction21t(IF_EQZ, 0, normal));
        b.addInstruction(new BuilderInstruction21c(SGET_OBJECT, 3, new ImmutableFieldReference("Ljq9;", "a", "Ljq9;")));
        b.addLabel("normal");
        b.addInstruction(new BuilderInstruction3rc(INVOKE_VIRTUAL_RANGE, 1, 6,
                new ImmutableMethodReference("Lfo4;", "ugmanga$dispatch", m.getParameterTypes(), m.getReturnType())));
        b.addInstruction(new BuilderInstruction11x(MOVE_RESULT_OBJECT, 0));
        b.addInstruction(new BuilderInstruction11x(RETURN_OBJECT, 0));
        return copy(m, m.getName(), b.getMethodImplementation());
    }

    static Method back(Method m) {
        var b = new MethodImplementationBuilder(2);
        b.addInstruction(new BuilderInstruction35c(INVOKE_STATIC, 1, 1, 0, 0, 0, 0,
                new ImmutableMethodReference("Lzephyr/ugmanga/MangaSplit;", "back", List.of("Ljava/lang/Object;"), "Z")));
        b.addInstruction(new BuilderInstruction11x(MOVE_RESULT, 0));
        b.addInstruction(new BuilderInstruction21t(IF_NEZ, 0, b.getLabel("end")));
        b.addInstruction(new BuilderInstruction35c(INVOKE_VIRTUAL, 1, 1, 0, 0, 0, 0,
                new ImmutableMethodReference(FRAGMENT, "ugmanga$back", List.of(), "V")));
        b.addLabel("end");
        b.addInstruction(new BuilderInstruction10x(RETURN_VOID));
        return copy(m, m.getName(), b.getMethodImplementation());
    }

    public static void main(String[] args) throws Exception {
        for (int i=0; i<3; i++) {
            var dex = DexFileFactory.loadDexFile(args[i], null);
            String target = i == 0 ? DESKTOP : i == 1 ? HOME : FRAGMENT;
            List<ClassDef> classes = new ArrayList<>();
            int hits = 0;
            for (var c : dex.getClasses()) {
                if (!c.getType().equals(target) && !c.getType().equals(i == 0 ? "Lrk4;" : "Lfo4;")) {
                    classes.add(c); continue;
                }
                List<Method> methods = new ArrayList<>();
                for (var m : c.getMethods()) {
                    if (c.getType().equals(FRAGMENT) && m.getName().equals("onBackPressed") && m.getParameters().isEmpty()) {
                        methods.add(copy(m, "ugmanga$back", m.getImplementation()));
                        methods.add(back(m));
                        hits++;
                    } else if (c.getType().equals("Lrk4;") && m.getName().equals("a")
                            && m.getParameterTypes().equals(List.of("Ljava/lang/Object;"))) {
                        methods.add(closeEvent(m));
                        methods.add(closeWrapper());
                        hits++;
                    } else if (c.getType().equals("Lfo4;") && m.getName().equals("g")
                            && m.getParameterTypes().equals(List.of("Landroidx/fragment/app/FragmentActivity;",
                                    "Llq9;", "Ldn4;", "Len4;", "Ldra;"))) {
                        methods.add(copy(m, "ugmanga$dispatch", m.getImplementation()));
                        methods.add(startup(m));
                        hits++;
                    } else if (i < 2 && c.getType().equals(target) && m.getName().equals("onCreate") && m.getParameterTypes().equals(List.of("Landroid/os/Bundle;"))) {
                        methods.add(copy(m, INIT, m.getImplementation()));
                        methods.add(wrapper(m));
                        hits++;
                    } else methods.add(m);
                }
                classes.add(new ImmutableClassDef(c.getType(), c.getAccessFlags(), c.getSuperclass(), c.getInterfaces(),
                        c.getSourceFile(), c.getAnnotations(), c.getFields(), methods));
            }
            if (hits != (i == 2 ? 1 : 2)) throw new IllegalStateException(target);
            DexPool.writeTo(args[i+3], new ImmutableDexFile(dex.getOpcodes(), classes));
        }
    }
}
