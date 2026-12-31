import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.dexbacked.instruction.DexBackedInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.zip.Adler32;

/**
 * UGREEN 1.22.0 builds its Compose theme in code, including the login forms.
 * Patch the theme factories and scoped layout constants. The R8 invoke methods
 * also contain unrelated lambdas outside the listed ranges.
 */
public final class PatchMiuixColors {
    private enum Mode { LIGHT, DARK, BOTH }

    // Start/end are inclusive Dalvik code-unit offsets within the method.
    private record Palette(String owner, String method, int start, int end, Mode mode, int count) {}
    private static final List<Palette> DEX4 = List.of(
            new Palette("La5;", "a", 0x07, 0x2a5, Mode.DARK, 8),
            new Palette("La5;", "b", 0x0a, 0x208, Mode.LIGHT, 5),
            new Palette("Le37;", "O", 0, 0x6ea, Mode.DARK, 15),
            new Palette("Le37;", "Y", 0, 0x6c8, Mode.LIGHT, 12),
            new Palette("Luo2;", "invoke", 0x3c, 0x73b, Mode.LIGHT, 12),
            new Palette("Lr6z;", "invoke", 0x118, 0x284, Mode.DARK, 6),
            new Palette("Lr6z;", "invoke", 0x2a8, 0x3fe, Mode.LIGHT, 5));
    private static final List<Palette> DEX5 = List.of(
            new Palette("Lz4;", "<clinit>", 0, 0x16a, Mode.BOTH, 10));

    private record Dimens(String owner, String name, int before, int after, int... offsets) {}
    private static final List<Dimens> SETTINGS = List.of(
            // Native settings use a 12dp card margin, 16dp content padding and 56dp minimum target.
            new Dimens("Lso20;", "a", 0x01dc, 0x01e7, 160),
            new Dimens("Lso20;", "a", 0x010c, 0x00df, 247),
            new Dimens("Lso20;", "c", 0x01dc, 0x01e7, 136),
            new Dimens("Lso20;", "c", 0x010c, 0x00df, 156),
            new Dimens("Lso20;", "d", 0x01df, 0x01e7, 162),
            new Dimens("Lso20;", "d", 0x010c, 0x00df, 202),
            new Dimens("Lso20;", "d", 0x0621, 0x0622, 327),
            new Dimens("Lso20;", "g", 0x010c, 0x0164, 49),
            new Dimens("Lso20;", "g", 0x01be, 0x01c9, 61),
            new Dimens("Lso20;", "h", 0x009a, 0x0208, 44),
            new Dimens("Lso20;", "k", 0x01dc, 0x01e7, 366),
            new Dimens("Lso20;", "k", 0x010c, 0x00df, 413));
    private static final List<Dimens> LOGIN = List.of(
            // Login form, including the optional device field, uses 16sp/24sp and 56dp inputs.
            new Dimens("Liro;", "invoke", 0x061f, 0x0621, 34),
            new Dimens("Liro;", "invoke", 0x0628, 0x062b, 41),
            new Dimens("Liro;", "invoke", 0x01df, 0x01e7, 470, 760, 1008),
            new Dimens("Liro;", "invoke", 0x009c, 0x00b3, 556, 809),
            // Login button height/radius, followed by the title and its line height.
            new Dimens("Loro;", "e", 0x01d6, 0x01dc, 218),
            new Dimens("Loro;", "e", 0x00b3, 0x0143, 235),
            new Dimens("Loro;", "g", 0x0626, 0x062d, 92),
            new Dimens("Loro;", "g", 0x062f, 0x0636, 99));

    private static void dimensions(DexBackedDexFile dex, ByteBuffer data, List<Dimens> specs) throws IOException {
        for (var spec : specs) {
            int hits = 0;
            for (var cls : dex.getClasses()) {
                if (!spec.owner.equals(cls.getType())) continue;
                for (var method : cls.getMethods()) {
                    if (!spec.name.equals(method.getName()) || method.getImplementation() == null) continue;
                    int pc = 0;
                    for (var ins : method.getImplementation().getInstructions()) {
                        for (int wanted : spec.offsets) {
                            if (pc != wanted) continue;
                            if (ins.getOpcode() != Opcode.CONST || ((NarrowLiteralInstruction) ins).getNarrowLiteral()
                                    != (0x7f070000 | spec.before)) throw new IOException("Unexpected dimension in " + method);
                            data.putInt(((DexBackedInstruction) ins).instructionStart + 2, 0x7f070000 | spec.after);
                            hits++;
                        }
                        pc += ins.getCodeUnits();
                    }
                }
            }
            if (hits != spec.offsets.length) throw new IOException("Missing dimensions: " + spec.owner + spec.name);
        }
    }

    // Leave fixed foregrounds, overlays, pressed states and image backgrounds intact.
    private static int color(int argb, Mode mode) {
        boolean night = mode == Mode.DARK;
        return switch (argb) {
            case 0xff007bff, 0xff0055ff, 0xff5389ff, 0xff2693ff, 0xff1472ff ->
                    night ? 0xff277af7 : 0xff3482ff;
            case 0xff308cf0 -> 0xff277af7;
            case 0xffff3e33, 0xffea3f24, 0xffeb4f46 -> night ? 0xfff12522 : 0xffe94634;
            case 0xff111111 -> 0xff000000;
            case 0xff1f1f1f, 0xff1a1a1a, 0xff202020, 0xff232324, 0xff1e1e1e ->
                    mode == Mode.LIGHT ? argb : 0xff242424;
            case 0xff162b40, 0xff1c2330 -> 0xff2b3b54;
            case 0xfff8f8f8, 0xfff5f5f9 -> night ? argb : 0xfff7f7f7;
            case 0xffecf5ff, 0xffedf3ff, 0xffebf5ff -> night ? argb : 0xffeaf2ff;
            case 0xe6000000 -> night ? argb : 0xff000000;
            case 0xe6ffffff -> mode == Mode.LIGHT ? argb : 0xfff2f2f2;
            default -> argb;
        };
    }

    private static void patch(String input, String output, List<Palette> palettes, List<Dimens> sizes) throws Exception {
        byte[] bytes = Files.readAllBytes(Path.of(input));
        var data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        var dex = new DexBackedDexFile(null, bytes);
        dimensions(dex, data, sizes);
        int[] edits = new int[palettes.size()];
        for (var cls : dex.getClasses()) {
            for (int k = 0; k < palettes.size(); k++) {
                Palette p = palettes.get(k);
                if (!p.owner.equals(cls.getType())) continue;
                for (var method : cls.getMethods()) {
                    if (!p.method.equals(method.getName()) || method.getImplementation() == null) continue;
                    int pc = 0;
                    for (var i : method.getImplementation().getInstructions()) {
                        if (pc > p.end) break;
                        if (pc >= p.start && i.getOpcode() == Opcode.CONST_WIDE) {
                            long raw = ((WideLiteralInstruction) i).getWideLiteral();
                            int original = (int) raw;
                            int replacement = color(original, p.mode);
                            if (raw == Integer.toUnsignedLong(original) && replacement != original) {
                                // Format 51l stores the 64-bit literal after opcode and register.
                                int offset = ((DexBackedInstruction) i).instructionStart + 2;
                                if (data.getLong(offset) != raw) throw new IOException("Bad DEX offset");
                                data.putLong(offset, Integer.toUnsignedLong(replacement));
                                edits[k]++;
                            }
                        }
                        pc += i.getCodeUnits();
                    }
                }
            }
        }
        for (int k = 0; k < palettes.size(); k++) {
            if (edits[k] != palettes.get(k).count) {
                throw new IOException("Unexpected palette " + palettes.get(k) + ", edits=" + edits[k]);
            }
        }
        // Refresh the standard DEX header. The instruction widths and layout are unchanged.
        var signature = MessageDigest.getInstance("SHA-1");
        signature.update(bytes, 32, bytes.length - 32);
        System.arraycopy(signature.digest(), 0, bytes, 12, 20);
        var checksum = new Adler32();
        checksum.update(bytes, 12, bytes.length - 12);
        data.putInt(8, (int) checksum.getValue());
        Files.write(Path.of(output), bytes);
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 4) throw new IllegalArgumentException("dex4_in dex5_in dex4_out dex5_out");
        patch(args[0], args[2], DEX4, SETTINGS);
        patch(args[1], args[3], DEX5, LOGIN);
    }
}
