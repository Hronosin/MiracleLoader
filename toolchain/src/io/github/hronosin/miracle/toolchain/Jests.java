package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.api.Internal;
import io.github.hronosin.miracle.api.Marginalia;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The library's jokes in the title screen's bottom right corner (since 1.53.0), a second splash
 * text: a new one each time the title screen opens, never the same twice in a row, in Russian when
 * the game speaks it and in English otherwise. Written at {@link Marginalia#LIBRARY}, so any mod
 * that writes in the corner goes first. {@code title_jokes = false} in the library's config turns
 * them off. Not API.
 */
@Internal
public final class Jests {

    /** English, Russian: one joke each. */
    static final List<String[]> JOKES = List.of(
            new String[] {"Did you know MiracleLoader began as an experiment?",
                    "А вы знали, что MiracleLoader появился как эксперимент?"},
            new String[] {"I only wanted to joke that picking a mod loader is like picking a religion...",
                    "Я же просто хотел пошутить о том, что выбор мод лоудера похож на выбор религии..."},
            new String[] {"Pray, and it shall launch.",
                    "Молитесь, и да запустится."},
            new String[] {"No Gradle was harmed in the making of this mod.",
                    "При создании этого мода ни один Gradle не пострадал."},
            new String[] {"Old Problems Will Go Back. It's in the name.",
                    "Old Problems Will Go Back: старые проблемы вернутся. Так и задумано."},
            new String[] {"Every crash is a test of faith.",
                    "Каждый краш — испытание веры."},
            new String[] {"miracle exorcise casts out caches, not demons.",
                    "miracle exorcise изгоняет кеш, а не бесов."},
            new String[] {"A miracle: it built on the first try.",
                    "Чудо: собралось с первого раза."},
            new String[] {"Amen is exit code 0.",
                    "«Аминь» — это код выхода 0."},
            new String[] {"Mojang's copyright moved to the left. Moved, not excommunicated.",
                    "Копирайт Mojang теперь слева. Подвинули, а не отлучили."},
            new String[] {"This corner is reserved for miracles.",
                    "Этот угол зарезервирован под чудеса."},
            new String[] {"Confession helps: miracle confess.",
                    "Исповедь помогает: miracle confess."},
            new String[] {"Apocrypha: what Java took away, back as library mods.",
                    "Апокрифы: что Java забрала, вернулось модами-библиотеками."},
            new String[] {"Sodium, Iris and JEI walk into a temple. That's not a joke, that's the benchmark.",
                    "Sodium, Iris и JEI заходят в храм. Это не анекдот, это бенчмарк."},
            new String[] {"Baked for eight versions of Minecraft. Bread sold separately.",
                    "Запечено под восемь версий Minecraft. Хлеб продаётся отдельно."},
            new String[] {"Fabric mods are welcome too. They come in through OPWGB.",
                    "Fabric-модам тоже рады. Они заходят через OPWGB."},
            new String[] {"You did use the Rust installer, right?",
                    "Ты же использовал установщик на Rust, да?"});

    private static int last = -1;

    private Jests() {
    }

    static void install() {
        Marginalia.write(Marginalia.LIBRARY, Jests::next);
    }

    /** A joke other than the last one, in the game's language. */
    static synchronized String next() {
        int i;
        if (last < 0) {
            i = ThreadLocalRandom.current().nextInt(JOKES.size());
        } else {
            i = ThreadLocalRandom.current().nextInt(JOKES.size() - 1);
            if (i >= last) {
                i++;
            }
        }
        last = i;
        return JOKES.get(i)[russian() ? 1 : 0];
    }

    private static boolean russian() {
        try {
            String code = net.minecraft.client.Minecraft.getInstance().getLanguageManager().getSelected();
            return code != null && code.startsWith("ru");
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }
}
