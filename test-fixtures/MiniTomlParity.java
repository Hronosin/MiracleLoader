import io.github.hronosin.miracle.MiniToml;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * MiniToml against the native tool's port (rust/core/src/toml.rs), case by case (1.52).
 * {@code java -cp build/miracle-loader.jar test-fixtures/MiniTomlParity.java corpus.bin}: the corpus is
 * cases as "<byte length>\n<UTF-8 text>"; out comes one line per case, what it parsed to (or
 * "refused: ..." / "crash: ..."), with \ and line breaks escaped. The Rust test prints the same.
 */
public class MiniTomlParity {

    public static void main(String[] args) throws Exception {
        byte[] all = Files.readAllBytes(Path.of(args[0]));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int i = 0;
        while (i < all.length) {
            int nl = i;
            while (all[nl] != '\n') {
                nl++;
            }
            int n = Integer.parseInt(new String(all, i, nl - i, StandardCharsets.US_ASCII));
            String text = new String(all, nl + 1, n, StandardCharsets.UTF_8);
            i = nl + 1 + n;
            String got;
            try {
                got = String.valueOf(MiniToml.parse(text));
            } catch (MiniToml.ParseException e) {
                got = "refused: " + e.getMessage();
            } catch (RuntimeException e) {
                got = "crash: " + e.getClass().getSimpleName();
            }
            out.write((escape(got) + "\n").getBytes(StandardCharsets.UTF_8));
        }
        System.out.write(out.toByteArray());
        System.out.flush();
    }

    static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r");
    }
}
