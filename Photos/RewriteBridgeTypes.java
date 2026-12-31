import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.rewriter.DexRewriter;
import com.android.tools.smali.dexlib2.rewriter.Rewriter;
import com.android.tools.smali.dexlib2.rewriter.RewriterModule;
import com.android.tools.smali.dexlib2.rewriter.Rewriters;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.util.Map;

/** Rewrite compile-only bridge placeholders to 1.22.0 default-package Compose types. */
public final class RewriteBridgeTypes {
    private static final Map<String, String> TYPES = Map.of(
            "Ldev/ugphoto/bridge/StubPadding;", "Lsow;",
            "Ldev/ugphoto/bridge/StubComposer;", "Lc7a;",
            "Ldev/ugphoto/bridge/StubUploadItem;", "Llvk;"
    );

    public static void main(String[] args) throws Exception {
        var dex = DexFileFactory.loadDexFile(args[0], null);
        var rewriter = new DexRewriter(new RewriterModule() {
            @Override
            public Rewriter<String> getTypeRewriter(Rewriters rewriters) {
                return type -> TYPES.getOrDefault(type, type);
            }
        });
        DexPool.writeTo(args[1], rewriter.getDexFileRewriter().rewrite(dex));
        System.out.println("Rewrote bridge Compose placeholder types to 1.22.0 Lsow;/Lc7a;");
    }
}
