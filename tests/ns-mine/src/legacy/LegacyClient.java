package legacy;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.function.Supplier;

/** Written before anyone else thought of the name. */
public class LegacyClient implements Supplier<String> {
    public record Skin<T extends LegacyClient>(T of, List<LegacyClient[]> all) {
    }

    @Override
    public String get() {
        return "mine, " + Hidden.word();
    }

    public static String note() throws IOException {
        try (InputStream in = LegacyClient.class.getResourceAsStream("note.txt")) {
            return in == null ? "no note" : new String(in.readAllBytes());
        }
    }
}
