package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;
import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Rgct;

/**
 * The library's own entrypoint. It has one job, done at startup: read every mod that depends on
 * it, foresee what each will use, and patch exactly that, in each mod's name. See {@link Prophecy}.
 */
public final class MiracleToolChain implements MiracleMod {

    /** The library's mod id, for {@code depends}. */
    public static final String ID = "miracle-toolchain";

    @Override
    public void transform(Rgct rgct) {
        Commandments settings = Commandments.of(ID);
        if (settings.flag("smite", true,
                "/smite [reason]: operators may crash the server on purpose, with a crash report blaming the heavens."
                        + "\nUseless, and it stays that way.")) {
            Smite.install(rgct);
        }
        Sermons.onArguments(rgct);
        Telepathy.action = settings.text("inquisition", "drop",
                "What the server does with Telepathy batches out of the honest rhythm (replayed, flooded, unknown"
                        + "\nchannels, garbage): \"log\" and carry on, \"drop\" the batch, or \"kick\" the player.");
        Telepathy.batchesPerTick = (int) settings.integer("inquisition_batches_per_tick", 4,
                "Telepathy batches a client may send in one tick before the Inquisition takes an interest.");
        Crossroads.enabled = settings.flag("multiplayer_warning", true,
                "Before the server list, ask once per game when mods change how the game plays (not only how it"
                        + "\nlooks): on servers without them, anti-cheats may see that as cheating.");
        Communion.enabled = settings.flag("communion", true,
                "Compare mods with the other side when a player joins, and turn them away with a list of what's"
                        + "\nmissing instead of letting them crash on the first unknown block.");
        Communion.leaveFaithless = settings.text("faithless_servers", "join",
                "What a client does on a server without MiracleToolChain (vanilla, Paper, the big networks) when"
                        + "\nmods here need the other side too: \"join\" anyway (they play alone there: nothing of"
                        + "\ntheirs in that world, their messages to the server unsent, and the player is told), or \"leave\"").equals("leave");
        boolean jests = settings.flag("title_jokes", true,
                "A joke in the title screen's bottom right corner, a new one each time it opens (any mod that"
                        + "\nwrites there goes first).");
        Communion.timeoutSeconds = (int) Math.max(1, settings.integer("communion_timeout", 10,
                "Seconds the server waits for a joining game to answer communion before deciding it's vanilla"
                        + "\n(only when the server has mods the client must have too)."));

        boolean creation = false;
        boolean beings = false;
        boolean visions = false;
        boolean shrineLooks = false;
        boolean spawns = false;
        boolean telepathy = false;
        boolean gestures = false;
        boolean rites = false;
        boolean fluids = false;
        boolean joshua = false;
        java.util.Set<String> beads = new java.util.TreeSet<>();
        boolean sacristy = false;
        boolean phylactery = false;
        java.util.Set<Sacrament> sacraments = java.util.EnumSet.noneOf(Sacrament.class);
        for (Mods.Mod mod : Mods.all()) {
            if (translated(mod)) {
                // a Fabric mod translated by OPWGB: under Fabric every mod's data and assets are a
                // pack without asking, and its code reads them as such (shaders, textures, recipes)
                Scripture.install(mod.id(), true);
            }
            if (!mod.depends().contains(ID)) {
                continue;
            }
            Prophecy.Foresight f = Prophecy.read(mod.jar());
            f.doubts().forEach(d -> Log.warn("MiracleToolChain: " + mod.id() + ": " + d));
            if (f.empty()) {
                Log.info("MiracleToolChain: " + mod.id() + " depends on the library but uses none of its hooks.");
                continue;
            }
            Rgct theirs = rgct.onBehalfOf(mod.id());
            f.omens().forEach(o -> Omens.install(theirs, o));
            f.blessings().forEach(k -> Blessings.install(theirs, k));
            if (f.sermons()) {
                Sermons.install(theirs);
            }
            if (f.scripture() || f.creation()) {
                // New items and blocks can't do without their models, names and loot tables:
                // a mod that creates things has its data and assets revealed without asking.
                Scripture.install(theirs, f.creation());
            }
            if (f.creation()) {
                Faithful.foresee(mod.id(), Creation.KEY);
                creation = true;
                beings |= f.beings();
                visions |= f.visions();
                shrineLooks |= f.shrineLooks();
                spawns |= f.spawns();
                fluids |= f.fluids();
            }
            if (f.telepathy()) {
                Faithful.foresee(mod.id(), Telepathy.KEY);
                telepathy = true;
            }
            if (f.creation() || f.telepathy()) {
                Communion.bind(mod.id(), f.creation()); // both sides need it, and in the same version
            }
            rites |= f.rites();
            if (f.joshua()) {
                Faithful.foresee(mod.id(), Joshua.KEY);
                joshua = true;
            }
            if (!f.sacraments().isEmpty()) {
                Faithful.foresee(mod.id(), Sacraments.KEY);
                sacraments.addAll(f.sacraments());
            }
            if (!f.beads().isEmpty()) {
                Faithful.foresee(mod.id(), Beads.KEY);
                beads.addAll(f.beads());
            }
            if (f.sacristy() || f.phylactery()) {
                Faithful.foresee(mod.id(), Sacristy.KEY);
                sacristy = true;
            }
            if (f.phylactery()) {
                Faithful.foresee(mod.id(), Phylactery.KEY);
                phylactery = true;
            }
            if (f.gestures()) {
                Faithful.foresee(mod.id(), Gestures.KEY);
                gestures = true;
            }
            Log.info("MiracleToolChain foresees for " + mod.id() + ": " + f);
        }

        // The shared machinery, in the library's own name: one registry, one wire, one keyboard.
        boolean client = Mods.game().client();
        if (creation) {
            Creation.install(rgct, beings, visions, shrineLooks, client);
        }
        if (spawns) {
            Exodus.install(rgct);
        }
        if (fluids) {
            Baptistery.install(rgct);
        }
        if (fluids && client) {
            Fountain.install(rgct);
        }
        if (joshua) {
            Joshua.install(rgct);
        }
        if (!sacraments.isEmpty()) {
            Vicar.install(rgct, sacraments);
        }
        if (Communion.enabled) {
            Communion.install(rgct, client);
        }
        if (client && Crossroads.enabled) {
            Crossroads.install(rgct);
        }
        if (!beads.isEmpty()) {
            Beads.install(rgct, client, beads); // before Telepathy's: what it tells clients goes out the same tick
        }
        if (sacristy) {
            Sacristy.install(rgct);
        }
        if (phylactery) {
            Phylactery.install(rgct, client);
        }
        if (telepathy || rites || phylactery) {
            Telepathy.install(rgct, client);
        }
        if (rites) {
            Rites.install();
        }
        if (gestures && client) {
            Gestures.install(rgct);
        }
        Scripture.installPsalter(rgct);
        if (client) {
            Canon.install(rgct);
        }
        if (client && jests) {
            Jests.install();
        }
    }

    /** Where OPWGB leaves its plan: a jar that has one is a translated Fabric mod. */
    private static boolean translated(Mods.Mod mod) {
        if (mod.jar() == null) {
            return false;
        }
        try (java.util.jar.JarFile jf = new java.util.jar.JarFile(mod.jar().toFile())) {
            return jf.getJarEntry("META-INF/opwgb/plan.txt") != null;
        } catch (java.io.IOException e) {
            return false;
        }
    }
}
