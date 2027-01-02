package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.embroidery.applique.Applique;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadAtlas;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.model.ModelHelper;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.resource.v1.reloader.ResourceReloaderKeys;
import net.fabricmc.fabric.api.util.EventResult;
import net.fabricmc.fabric.api.util.TriState;
import net.fabricmc.fabric.api.item.v1.BlockTransformerHelper;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.registry.OxidizableBlocksRegistry;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.TooltipProvider;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.reflect.AccessFlag;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The parts of Embroidery that need no running game: events and their phases, the renderer's
 * quads, emitters and meshes, and its lists of
 * what Fabric API injects and opens. Run by test.sh with the game's classes on the class path:
 * {@code java -cp miracle-loader.jar:miracle-embroidery.jar:<26.3's> io.github.hronosin.miracle.embroidery.SelfTest}.
 * Run from the repository: Fabric API's members it checks every stand-in against are in
 * {@value #REFERENCE}. One line per check; exits 1 if any failed.
 */
final class SelfTest {

    private static int passed;
    private static int failed;

    private SelfTest() {
    }

    interface Ping {
        void ping(List<String> out);
    }

    private static Event<Ping> event(Identifier... phases) {
        return phases.length == 0
                ? EventFactory.createArrayBacked(Ping.class, all -> out -> {
                    for (Ping p : all) {
                        p.ping(out);
                    }
                })
                : EventFactory.createWithPhases(Ping.class, all -> out -> {
                    for (Ping p : all) {
                        p.ping(out);
                    }
                }, phases);
    }

    private static List<String> fire(Event<Ping> e) {
        List<String> out = new ArrayList<>();
        e.invoker().ping(out);
        return out;
    }

    public static void main(String[] args) throws IOException {
        Event<Ping> plain = event();
        check("an event with no listeners does nothing", fire(plain).isEmpty());
        plain.register(out -> out.add("a"));
        plain.register(out -> out.add("b"));
        check("listeners hear it in the order they came", fire(plain).equals(List.of("a", "b")));

        Identifier early = Identifier.fromNamespaceAndPath("test", "early");
        Identifier late = Identifier.fromNamespaceAndPath("test", "late");
        Event<Ping> phased = event(early, Event.DEFAULT_PHASE, late);
        phased.register(late, out -> out.add("late"));
        phased.register(out -> out.add("default"));
        phased.register(early, out -> out.add("early"));
        check("default phases go in the order given", fire(phased).equals(List.of("early", "default", "late")));

        Identifier last = Identifier.fromNamespaceAndPath("test", "last");
        phased.register(last, out -> out.add("last"));
        phased.addPhaseOrdering(late, last);
        Identifier first = Identifier.fromNamespaceAndPath("test", "first");
        phased.addPhaseOrdering(first, early);
        phased.register(first, out -> out.add("first"));
        check("phases ordered later fall in place", fire(phased).equals(List.of("first", "early", "default", "late", "last")));

        Event<Ping> cycle = event();
        Identifier x = Identifier.fromNamespaceAndPath("test", "x");
        Identifier y = Identifier.fromNamespaceAndPath("test", "y");
        cycle.addPhaseOrdering(x, y);
        cycle.addPhaseOrdering(y, x);
        cycle.register(x, out -> out.add("x"));
        cycle.register(y, out -> out.add("y"));
        cycle.register(out -> out.add("d"));
        List<String> heard = fire(cycle);
        check("a cycle of phases still has everyone heard", heard.size() == 3 && heard.containsAll(List.of("x", "y", "d")));
        check("a phase can't come before itself", throwsWith(() -> cycle.addPhaseOrdering(x, x), "can't come before itself"));

        // Embroidery's renderer (Applique): quads, as far as they go without a running game
        Renderer renderer = Renderer.get();
        check("the renderer is Embroidery's own (Applique) until a mod brings one", renderer instanceof Applique && Applique.ours());
        List<Direction> lit = new ArrayList<>();
        List<Direction> culled = new ArrayList<>();
        QuadEmitter emitter = renderer.quadEmitter(q -> {
            lit.add(q.lightFace());
            culled.add(q.cullFace());
        });
        for (Direction d : Direction.values()) {
            emitter.square(d, 0, 0, 1, 1, 0).emit();
        }
        check("a square on each face faces out of it (lit as that face)", lit.equals(List.of(Direction.values())));
        check("a square on a face is culled with it", culled.equals(List.of(Direction.values())));
        emitter.square(Direction.UP, 0.25f, 0.25f, 0.75f, 0.75f, 0.5f);
        check("a square in from the face isn't culled; it's where it was asked", emitter.cullFace() == null
                && emitter.y(0) == 0.5f && emitter.x(0) == 0.25f && emitter.z(0) == 0.25f && emitter.nominalFace() == Direction.UP);
        emitter.clear();
        check("a clear quad is white, unlit, untinted, of the block atlas", emitter.color(2) == -1 && emitter.lightmap(1) == 0
                && emitter.tintIndex() == -1 && emitter.atlas() == QuadAtlas.BLOCK && emitter.ambientOcclusion() == TriState.DEFAULT);
        emitter.square(Direction.NORTH, 0, 0, 1, 1, 0).translate(1, 2, 3).multiplyColor(0xFF808080);
        check("translate moves, multiplyColor darkens", emitter.x(0) == 2 && emitter.y(0) == 3 && emitter.z(0) == 3
                && emitter.color(0) == 0xFF808080);
        emitter.uvUnitSquare();
        check("uvUnitSquare goes round the corners as the game's quads do", emitter.u(0) == 0 && emitter.v(1) == 1
                && emitter.u(2) == 1 && emitter.v(3) == 0);
        boolean[] glowing = {true};
        QuadEmitter watched = renderer.quadEmitter(q -> glowing[0] &= q.emissive());
        watched.pushTransform(q -> q.nominalFace() != Direction.DOWN);
        watched.pushTransform(q -> {
            q.emissive(true);
            return true;
        });
        for (Direction d : Direction.values()) {
            watched.square(d, 0, 0, 1, 1, 0).emit();
        }
        check("transforms change each quad emitted", glowing[0]);
        int[] count = {0};
        QuadEmitter dropping = renderer.quadEmitter(q -> count[0]++);
        dropping.pushTransform(q -> q.nominalFace() != Direction.DOWN);
        for (Direction d : Direction.values()) {
            dropping.square(d, 0, 0, 1, 1, 0).emit();
        }
        dropping.popTransform();
        dropping.square(Direction.DOWN, 0, 0, 1, 1, 0).emit();
        check("a transform saying false drops the quad; popped, it's gone", count[0] == 6);
        MutableMesh mesh = renderer.mutableMesh();
        mesh.emitter().square(Direction.EAST, 0, 0, 1, 1, 0).color(0, 0xFF00FF00).emit();
        mesh.emitter().square(Direction.WEST, 0, 0, 1, 1, 0).emit();
        Mesh fixed = mesh.immutableCopy();
        mesh.clear();
        List<Direction> out = new ArrayList<>();
        fixed.outputTo(renderer.quadEmitter(q -> out.add(q.nominalFace())));
        List<Integer> colors = new ArrayList<>();
        fixed.forEach(q -> colors.add(q.color(0)));
        check("a mesh keeps copies of what was emitted into it, cleared or not", fixed.size() == 2 && mesh.size() == 0
                && out.equals(List.of(Direction.EAST, Direction.WEST)));
        check("a mesh's quads are read as they were made", colors.equals(List.of(0xFF00FF00, -1)));
        check("face indexes go both ways; 6 is no face", ModelHelper.toFaceIndex(null) == ModelHelper.NULL_FACE_ID
                && ModelHelper.faceFromIndex(ModelHelper.toFaceIndex(Direction.SOUTH)) == Direction.SOUTH
                && ModelHelper.faceFromIndex(6) == null);
        logins();
        conditions();
        check("a second renderer can't be registered", throwsWith(() -> {
            Renderer.register(renderer);
            Renderer.register(renderer);
        }, "registered already"));

        // reload listeners in order: the game's as they are, mods' after them unless ordered otherwise
        Reloads loader = new Reloads();
        List<PreparableReloadListener> game = List.of(listener("game1"), listener("game2"));
        PreparableReloadListener a = listener("a");
        PreparableReloadListener b = listener("b");
        PreparableReloadListener leader = listener("leader");
        loader.registerReloadListener(Identifier.fromNamespaceAndPath("test", "a"), a);
        loader.registerReloadListener(Identifier.fromNamespaceAndPath("test", "b"), b);
        loader.registerReloadListener(Identifier.fromNamespaceAndPath("test", "leader"), leader);
        check("mods' listeners go after the game's, as registered", loader.order(game).equals(List.of(game.get(0), game.get(1), a, b, leader)));
        loader.addListenerOrdering(Identifier.fromNamespaceAndPath("test", "b"), Identifier.fromNamespaceAndPath("test", "a"));
        loader.addListenerOrdering(Identifier.fromNamespaceAndPath("test", "leader"), ResourceReloaderKeys.BEFORE_VANILLA);
        List<PreparableReloadListener> ordered = loader.order(new ArrayList<>(List.of(game.get(0), a, game.get(1))));
        check("orderings are kept: among mods', and before the game's", ordered.equals(List.of(leader, game.get(0), game.get(1), b, a)));
        loader.addListenerOrdering(Identifier.fromNamespaceAndPath("test", "a"), Identifier.fromNamespaceAndPath("test", "b"));
        check("orderings in a circle leave the mods' after the game's, as registered",
                loader.order(game).equals(List.of(game.get(0), game.get(1), a, b, leader)));

        // what Embroidery stands in for of Fabric API's injected interfaces: only what Fabric API has, as it has it
        String injects = resource(Injects.FILE);
        Set<String> members = new HashSet<>();
        Set<String> ifaces = new HashSet<>();
        for (String line : injects.lines().toList()) {
            String[] f = line.trim().split(" ");
            if (f[0].equals("member")) {
                members.add(f[1] + " " + f[2] + " " + f[3]);
            } else if (f[0].equals("inject")) {
                ifaces.add(f[2]);
            }
        }
        check("the injects list reads", ifaces.size() > 50 && members.size() > 100);
        List<String> strays = new ArrayList<>();
        int mine = 0;
        for (String iface : ifaces) {
            byte[] bytes = bytes(iface);
            if (bytes == null) {
                continue;
            }
            mine++;
            ClassModel cm = ClassFile.of().parse(bytes);
            for (MethodModel m : cm.methods()) {
                if (m.flags().has(AccessFlag.STATIC) || m.flags().has(AccessFlag.PRIVATE)) {
                    continue;
                }
                String key = iface + " " + m.methodName().stringValue() + " " + m.methodType().stringValue();
                if (!members.contains(key)) {
                    strays.add(key);
                }
            }
        }
        check("each injected interface stood in for has only Fabric API's methods" + (strays.isEmpty() ? "" : ": " + strays),
                mine > 0 && strays.isEmpty());
        boolean opens = resource("META-INF/embroidery/opens.txt").lines()
                .filter(l -> !l.isBlank() && !l.startsWith("#"))
                .allMatch(l -> l.matches("(accessible|extendable|mutable) (class \\S+|field \\S+ \\S+ \\S+|method \\S+ \\S+ \\S+)"));
        check("every line of the opens list reads", opens);

        contents();
        lifecycle();
        behaviors();
        interaction();
        itemsBound();
        transactions();
        containerStorage();
        variants();
        vessels();
        lookups();
        screenInput();
        screenDrawing();
        screenWidgets();
        messages();
        recipeSync();
        handshake();
        dyes();
        items();
        tags();
        packetContexts();
        // the level's render events, model and render layers, tooltip components (client/rendering/v1, for Architectury)
        SelfTestTapestry.run(SelfTest::check);
        // permissions and data attachments (fabric-permission-api-v1, fabric-data-attachment-api-v1), as baked for this game
        try {
            String baked = "META-INF/miracle/baked/" + gameVersion() + "/";
            ClassLoader pockets = SelfTest.class.getClassLoader().getResource(baked + "io/github/hronosin/miracle/embroidery/SelfTestPockets.class") != null
                    ? new Baked(SelfTest.class.getClassLoader(), baked) : SelfTest.class.getClassLoader();
            java.lang.reflect.Method run = Class.forName(SelfTestPockets.class.getName(), true, pockets)
                    .getDeclaredMethod("run", java.util.function.BiConsumer.class);
            run.setAccessible(true);
            run.invoke(null, (java.util.function.BiConsumer<String, Boolean>) SelfTest::check);
        } catch (ReflectiveOperationException e) {
            check("permissions and attachments: tested (" + (e.getCause() == null ? e : e.getCause()) + ")", false);
        }
        SelfTestGussets.run(SelfTest::check);
        // entity events, loot tables, entity tracking (for Architectury, group C)
        SelfTestQuilting.run(SelfTest::check);
        SelfTestPleats.run(SelfTest::check);
        wholeModules();
        fabricApi();
        witness();

        System.out.println("Embroidery self-test: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = SelfTest.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) {
                throw new IOException("no " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static byte[] bytes(String internal) throws IOException {
        try (InputStream in = SelfTest.class.getClassLoader().getResourceAsStream(internal + ".class")) {
            return in == null ? null : in.readAllBytes();
        }
    }

    /** Fabric API 0.170.0's public members of the content registries Embroidery stands in for (javap'd). */
    private static final String FABRIC_CONTENT = """
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry static getDefaultInstance()Lnet/fabricmc/fabric/api/registry/FlammableBlockRegistry;
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry static getInstance(Lnet/minecraft/world/level/block/Block;)Lnet/fabricmc/fabric/api/registry/FlammableBlockRegistry;
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry add(Lnet/minecraft/world/level/block/Block;II)V
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry add(Lnet/minecraft/tags/TagKey;II)V
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry$Entry <init>(II)V
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry$Entry getIgniteOdds()I
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry$Entry getBurnOdds()I
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry$Entry equals(Ljava/lang/Object;)Z
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry$Entry hashCode()I
                net/fabricmc/fabric/api/registry/OxidizableBlocksRegistry static registerNextStage(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/registry/OxidizableBlocksRegistry static registerWaxable(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/registry/OxidizableBlocksRegistry static registerWeatheringCopperBlocks(Lnet/minecraft/world/level/block/WeatheringCopperCollection;)V
                net/fabricmc/fabric/api/util/Block2ObjectMap get(Lnet/minecraft/world/level/block/Block;)Ljava/lang/Object;
                net/fabricmc/fabric/api/util/Block2ObjectMap add(Lnet/minecraft/world/level/block/Block;Ljava/lang/Object;)V
                net/fabricmc/fabric/api/util/Block2ObjectMap add(Lnet/minecraft/tags/TagKey;Ljava/lang/Object;)V
                net/fabricmc/fabric/api/util/Block2ObjectMap remove(Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/util/Block2ObjectMap remove(Lnet/minecraft/tags/TagKey;)V
                net/fabricmc/fabric/api/util/Block2ObjectMap clear(Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/util/Block2ObjectMap clear(Lnet/minecraft/tags/TagKey;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerAxe(Lnet/minecraft/core/component/BlockTransformer;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerHoe(Lnet/minecraft/core/component/BlockTransformer;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerShovel(Lnet/minecraft/core/component/BlockTransformer;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerAxe(Lnet/minecraft/core/component/BlockTransformer$BlockTransformData;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerHoe(Lnet/minecraft/core/component/BlockTransformer$BlockTransformData;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerShovel(Lnet/minecraft/core/component/BlockTransformer$BlockTransformData;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents field MODIFY Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyCallback modify(Lnet/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyConsumer modify(Lnet/minecraft/core/component/DataComponentMap$Builder;Lnet/minecraft/core/HolderLookup$Provider;Lnet/minecraft/world/item/Item;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerEvents field MODIFY Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/item/v1/BlockTransformerEvents <init>()V
                net/fabricmc/fabric/api/item/v1/BlockTransformerEvents$Modify modify(Lnet/minecraft/resources/ResourceKey;Ljava/util/List;Lnet/fabricmc/fabric/api/item/v1/ResourceSource;Lnet/minecraft/core/HolderGetter$Provider;)V
                net/fabricmc/fabric/api/item/v1/ResourceSource field VANILLA Lnet/fabricmc/fabric/api/item/v1/ResourceSource;
                net/fabricmc/fabric/api/item/v1/ResourceSource field MOD Lnet/fabricmc/fabric/api/item/v1/ResourceSource;
                net/fabricmc/fabric/api/item/v1/ResourceSource field DATA_PACK Lnet/fabricmc/fabric/api/item/v1/ResourceSource;
                net/fabricmc/fabric/api/item/v1/ResourceSource static values()[Lnet/fabricmc/fabric/api/item/v1/ResourceSource;
                net/fabricmc/fabric/api/item/v1/ResourceSource static valueOf(Ljava/lang/String;)Lnet/fabricmc/fabric/api/item/v1/ResourceSource;
                net/fabricmc/fabric/api/item/v1/ResourceSource isBuiltIn()Z
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext modify(Ljava/util/function/Predicate;Lnet/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyConsumer;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext modify(Lnet/minecraft/world/item/Item;Lnet/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyConsumer;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext modify(Ljava/util/Collection;Lnet/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyConsumer;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext modify(Ljava/util/function/Predicate;Ljava/util/function/BiConsumer;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext modify(Lnet/minecraft/world/item/Item;Ljava/util/function/Consumer;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext modify(Ljava/util/Collection;Ljava/util/function/BiConsumer;)V
            """;

    /** Fabric API 0.170.0's public members of the interaction events module, whole (javap'd). */
    private static final String FABRIC_INTERACTION = """
                net/fabricmc/fabric/api/block/BlockAttackInteractionAware onAttackInteraction(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/core/Direction;)Z
                net/fabricmc/fabric/api/entity/FakePlayer awardStat(Lnet/minecraft/stats/Stat;I)V
                net/fabricmc/fabric/api/entity/FakePlayer field DEFAULT_UUID Ljava/util/UUID;
                net/fabricmc/fabric/api/entity/FakePlayer getTeam()Lnet/minecraft/world/scores/PlayerTeam;
                net/fabricmc/fabric/api/entity/FakePlayer isInvulnerableTo(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;)Z
                net/fabricmc/fabric/api/entity/FakePlayer openHorseInventory(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;Lnet/minecraft/world/Container;)V
                net/fabricmc/fabric/api/entity/FakePlayer openMenu(Lnet/minecraft/world/MenuProvider;)Ljava/util/OptionalInt;
                net/fabricmc/fabric/api/entity/FakePlayer openTextEdit(Lnet/minecraft/world/level/block/entity/SignBlockEntity;Lnet/minecraft/world/level/block/entity/SignTextSlot;)V
                net/fabricmc/fabric/api/entity/FakePlayer resetStat(Lnet/minecraft/stats/Stat;)V
                net/fabricmc/fabric/api/entity/FakePlayer startRiding(Lnet/minecraft/world/entity/Entity;ZZ)Z
                net/fabricmc/fabric/api/entity/FakePlayer startSleeping(Lnet/minecraft/core/BlockPos;)Z
                net/fabricmc/fabric/api/entity/FakePlayer static get(Lnet/minecraft/server/level/ServerLevel;)Lnet/fabricmc/fabric/api/entity/FakePlayer;
                net/fabricmc/fabric/api/entity/FakePlayer static get(Lnet/minecraft/server/level/ServerLevel;Lcom/mojang/authlib/GameProfile;)Lnet/fabricmc/fabric/api/entity/FakePlayer;
                net/fabricmc/fabric/api/entity/FakePlayer tick()V
                net/fabricmc/fabric/api/entity/FakePlayer updateOptions(Lnet/minecraft/server/level/ClientInformation;)V
                net/fabricmc/fabric/api/entity/FakePlayer$FakePlayerKey equals(Ljava/lang/Object;)Z
                net/fabricmc/fabric/api/entity/FakePlayer$FakePlayerKey hashCode()I
                net/fabricmc/fabric/api/entity/FakePlayer$FakePlayerKey level()Lnet/minecraft/server/level/ServerLevel;
                net/fabricmc/fabric/api/entity/FakePlayer$FakePlayerKey profile()Lcom/mojang/authlib/GameProfile;
                net/fabricmc/fabric/api/entity/FakePlayer$FakePlayerKey toString()Ljava/lang/String;
                net/fabricmc/fabric/api/event/client/player/ClientHotbarScrollEvents field AFTER Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/client/player/ClientHotbarScrollEvents field ALLOW Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/client/player/ClientHotbarScrollEvents field BEFORE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/client/player/ClientHotbarScrollEvents$After afterScroll(Lnet/minecraft/world/entity/player/Inventory;IIDD)V
                net/fabricmc/fabric/api/event/client/player/ClientHotbarScrollEvents$Allow allowScroll(Lnet/minecraft/world/entity/player/Inventory;IIDD)Z
                net/fabricmc/fabric/api/event/client/player/ClientHotbarScrollEvents$Before beforeScroll(Lnet/minecraft/world/entity/player/Inventory;IIDD)V
                net/fabricmc/fabric/api/event/client/player/ClientPlayerBlockBreakEvents field AFTER Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/client/player/ClientPlayerBlockBreakEvents$After afterBlockBreak(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/event/client/player/ClientPreAttackCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/client/player/ClientPreAttackCallback onClientPlayerPreAttack(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/player/LocalPlayer;I)Z
                net/fabricmc/fabric/api/event/player/AttackBlockCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/AttackBlockCallback interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/AttackEntityCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/AttackEntityCallback interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/EntityHitResult;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/BlockEvents field USE_ITEM_ON Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/BlockEvents field USE_WITHOUT_ITEM Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/BlockEvents$UseItemOnCallback useItemOn(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/BlockEvents$UseWithoutItemCallback useWithoutItem(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/ItemEvents field USE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/ItemEvents field USE_ON Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/ItemEvents$UseCallback use(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/ItemEvents$UseOnCallback useOn(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/PlayerBlockBreakEvents field AFTER Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/PlayerBlockBreakEvents field BEFORE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/PlayerBlockBreakEvents field CANCELED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/PlayerBlockBreakEvents$After afterBlockBreak(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V
                net/fabricmc/fabric/api/event/player/PlayerBlockBreakEvents$Before beforeBlockBreak(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)Z
                net/fabricmc/fabric/api/event/player/PlayerBlockBreakEvents$Canceled onBlockBreakCanceled(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V
                net/fabricmc/fabric/api/event/player/PlayerPickItemEvents field BLOCK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/PlayerPickItemEvents field ENTITY Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/PlayerPickItemEvents$PickItemFromBlock onPickItemFromBlock(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/item/ItemStack;
                net/fabricmc/fabric/api/event/player/PlayerPickItemEvents$PickItemFromEntity onPickItemFromEntity(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/Entity;Z)Lnet/minecraft/world/item/ItemStack;
                net/fabricmc/fabric/api/event/player/UseBlockCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/UseBlockCallback interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/UseEntityCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/UseEntityCallback interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/EntityHitResult;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/UseItemCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/UseItemCallback interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;
            """;

    /** Fabric API 0.170.0's public members of Event and EventFactory, its behaviors and exception handlings (javap'd). */
    private static final String FABRIC_EVENT_BASE = """
                net/fabricmc/fabric/api/event/Event <init>()V
                net/fabricmc/fabric/api/event/Event addPhaseOrdering(Lnet/minecraft/resources/Identifier;Lnet/minecraft/resources/Identifier;)V
                net/fabricmc/fabric/api/event/Event field DEFAULT_PHASE Lnet/minecraft/resources/Identifier;
                net/fabricmc/fabric/api/event/Event invoker()Ljava/lang/Object;
                net/fabricmc/fabric/api/event/Event register(Ljava/lang/Object;)V
                net/fabricmc/fabric/api/event/Event register(Lnet/minecraft/resources/Identifier;Ljava/lang/Object;)V
                net/fabricmc/fabric/api/event/EventFactory static create(Ljava/lang/Class;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/EventFactory static create(Ljava/lang/Class;Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/EventFactory static create(Ljava/lang/Class;Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/EventFactory static createArrayBacked(Ljava/lang/Class;Ljava/lang/Object;Ljava/util/function/Function;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/EventFactory static createArrayBacked(Ljava/lang/Class;Ljava/util/function/Function;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/EventFactory static createWithPhases(Ljava/lang/Class;Ljava/util/function/Function;[Lnet/minecraft/resources/Identifier;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/EventFactory static getHandlerName(Ljava/lang/Object;)Ljava/lang/String;
                net/fabricmc/fabric/api/event/EventFactory static invalidate()V
                net/fabricmc/fabric/api/event/EventFactory static invoker(Ljava/lang/Class;Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invoker(Ljava/lang/Class;Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;D)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;DLnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;F)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;FLnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;I)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;ILnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;J)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;JLnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;Ljava/lang/Object;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;Ljava/lang/Object;Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static isProfilingEnabled()Z
                net/fabricmc/fabric/api/event/EventFactory$Behavior field ALL_TRUE Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior field ANY_TRUE Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior field CHAIN Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior field FIRST_NON_NULL Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior field INVOKE_ALL Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior field STOP_ON_FALSE Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior field STOP_ON_TRUE Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior static valueOf(Ljava/lang/String;)Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior static values()[Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$ExceptionHandling field ADD_SUPPRESSED Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;
                net/fabricmc/fabric/api/event/EventFactory$ExceptionHandling field PROPAGATE Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;
                net/fabricmc/fabric/api/event/EventFactory$ExceptionHandling field SUPPRESS Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;
                net/fabricmc/fabric/api/event/EventFactory$ExceptionHandling field SUPPRESS_AND_LOG Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;
                net/fabricmc/fabric/api/event/EventFactory$ExceptionHandling static valueOf(Ljava/lang/String;)Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;
                net/fabricmc/fabric/api/event/EventFactory$ExceptionHandling static values()[Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;
            """;

    /** Fabric API 0.170.0's public members of the lifecycle events Embroidery stands in for whole (javap'd). */
    private static final String FABRIC_LIFECYCLE = """
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientBlockEntityEvents field BLOCK_ENTITY_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientBlockEntityEvents field BLOCK_ENTITY_UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientBlockEntityEvents$Load onLoad(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientBlockEntityEvents$Unload onUnload(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientChunkEvents field CHUNK_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientChunkEvents field CHUNK_UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientChunkEvents$Load onChunkLoad(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/world/level/chunk/LevelChunk;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientChunkEvents$Unload onChunkUnload(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/world/level/chunk/LevelChunk;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientEntityEvents field ENTITY_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientEntityEvents field ENTITY_UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientEntityEvents$Load onLoad(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientEntityEvents$Unload onUnload(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientLevelEvents field AFTER_CLIENT_LEVEL_CHANGE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientLevelEvents$AfterClientLevelChange afterLevelChange(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientLifecycleEvents field CLIENT_STARTED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientLifecycleEvents field CLIENT_STOPPING Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientLifecycleEvents$ClientStarted onClientStarted(Lnet/minecraft/client/Minecraft;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientLifecycleEvents$ClientStopping onClientStopping(Lnet/minecraft/client/Minecraft;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents field END_CLIENT_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents field END_LEVEL_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents field START_CLIENT_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents field START_LEVEL_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents$EndLevelTick onEndTick(Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents$EndTick onEndTick(Lnet/minecraft/client/Minecraft;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents$StartLevelTick onStartTick(Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents$StartTick onStartTick(Lnet/minecraft/client/Minecraft;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/CommonLifecycleEvents field TAGS_LOADED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/CommonLifecycleEvents$TagsLoaded onTagsLoaded(Lnet/minecraft/core/RegistryAccess;Z)V
                net/fabricmc/fabric/api/event/lifecycle/v1/EntityLoadData isLoadedFromDisk()Z
                net/fabricmc/fabric/api/event/lifecycle/v1/EntityLoadData spawnReason()Lnet/minecraft/world/entity/EntitySpawnReason;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerBlockEntityEvents field BLOCK_ENTITY_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerBlockEntityEvents field BLOCK_ENTITY_UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerBlockEntityEvents$Load onLoad(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerBlockEntityEvents$Unload onUnload(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents field CHUNK_GENERATE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents field CHUNK_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents field CHUNK_UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents field FULL_CHUNK_STATUS_CHANGE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents$FullChunkStatusChange onFullChunkStatusChange(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/server/level/FullChunkStatus;Lnet/minecraft/server/level/FullChunkStatus;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents$Generate onChunkGenerate(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/LevelChunk;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents$Load onChunkLoad(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/LevelChunk;Z)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents$Unload onChunkUnload(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/LevelChunk;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents field ALLOW_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents field ENTITY_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents field ENTITY_UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents field EQUIPMENT_CHANGE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents$AllowLoad onAllowLoad(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/EntitySpawnReason;Z)Z
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents$EquipmentChange onChange(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents$Load onLoad(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents$Unload onUnload(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLevelEvents field LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLevelEvents field UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLevelEvents$Load onLevelLoad(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLevelEvents$Unload onLevelUnload(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field AFTER_SAVE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field BEFORE_SAVE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field END_DATA_PACK_RELOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field SERVER_STARTED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field SERVER_STARTING Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field SERVER_STOPPED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field SERVER_STOPPING Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field START_DATA_PACK_RELOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field SYNC_DATA_PACK_CONTENTS Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$AfterSave onAfterSave(Lnet/minecraft/server/MinecraftServer;ZZ)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$BeforeSave onBeforeSave(Lnet/minecraft/server/MinecraftServer;ZZ)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$EndDataPackReload endDataPackReload(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/server/packs/resources/CloseableResourceManager;Z)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$ServerStarted onServerStarted(Lnet/minecraft/server/MinecraftServer;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$ServerStarting onServerStarting(Lnet/minecraft/server/MinecraftServer;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$ServerStopped onServerStopped(Lnet/minecraft/server/MinecraftServer;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$ServerStopping onServerStopping(Lnet/minecraft/server/MinecraftServer;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$StartDataPackReload startDataPackReload(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/server/packs/resources/CloseableResourceManager;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$SyncDataPackContents onSyncDataPackContents(Lnet/minecraft/server/level/ServerPlayer;Z)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents field END_LEVEL_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents field END_SERVER_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents field START_LEVEL_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents field START_SERVER_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents$EndLevelTick onEndTick(Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents$EndTick onEndTick(Lnet/minecraft/server/MinecraftServer;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents$StartLevelTick onStartTick(Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents$StartTick onStartTick(Lnet/minecraft/server/MinecraftServer;)V
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents field COPY_FROM Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents field AFTER_RESPAWN Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents field JOIN Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents field LEAVE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents field ALLOW_DEATH Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents$AfterRespawn afterRespawn(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/level/ServerPlayer;Z)V
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents$AllowDeath allowDeath(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/damagesource/DamageSource;F)Z
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents$CopyFrom copyFromPlayer(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/level/ServerPlayer;Z)V
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents$Join onJoin(Lnet/minecraft/server/level/ServerPlayer;)V
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents$Leave onLeave(Lnet/minecraft/server/level/ServerPlayer;)V
            """;

    /** Fabric API 0.170.0's ScreenKeyboardEvents and ScreenMouseEvents (fabric-screen-api-v1 6.0.9), as its jar lists them. */
    private static final String FABRIC_SCREEN_INPUT = """
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents static afterCharType(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents static afterKeyPress(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents static afterKeyRelease(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents static allowCharType(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents static allowKeyPress(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents static allowKeyRelease(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents static beforeCharType(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents static beforeKeyPress(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents static beforeKeyRelease(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents$AfterCharType afterCharType(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/CharacterEvent;)V
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents$AfterKeyPress afterKeyPress(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/KeyEvent;)V
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents$AfterKeyRelease afterKeyRelease(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/KeyEvent;)V
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents$AllowCharType allowCharType(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/CharacterEvent;)Z
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents$AllowKeyPress allowKeyPress(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/KeyEvent;)Z
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents$AllowKeyRelease allowKeyRelease(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/KeyEvent;)Z
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents$BeforeCharType beforeCharType(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/CharacterEvent;)V
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents$BeforeKeyPress beforeKeyPress(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/KeyEvent;)V
                net/fabricmc/fabric/api/client/screen/v1/ScreenKeyboardEvents$BeforeKeyRelease beforeKeyRelease(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/KeyEvent;)V
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents static afterMouseClick(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents static afterMouseDrag(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents static afterMouseRelease(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents static afterMouseScroll(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents static allowMouseClick(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents static allowMouseDrag(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents static allowMouseRelease(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents static allowMouseScroll(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents static beforeMouseClick(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents static beforeMouseDrag(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents static beforeMouseRelease(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents static beforeMouseScroll(Lnet/minecraft/client/gui/screens/Screen;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents$AfterMouseClick afterMouseClick(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/MouseButtonEvent;Z)Z
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents$AfterMouseDrag afterMouseDrag(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/MouseButtonEvent;DDZ)Z
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents$AfterMouseRelease afterMouseRelease(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/MouseButtonEvent;Z)Z
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents$AfterMouseScroll afterMouseScroll(Lnet/minecraft/client/gui/screens/Screen;DDDDZ)Z
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents$AllowMouseClick allowMouseClick(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/MouseButtonEvent;)Z
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents$AllowMouseDrag allowMouseDrag(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/MouseButtonEvent;DD)Z
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents$AllowMouseRelease allowMouseRelease(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/MouseButtonEvent;)Z
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents$AllowMouseScroll allowMouseScroll(Lnet/minecraft/client/gui/screens/Screen;DDDD)Z
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents$BeforeMouseClick beforeMouseClick(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/MouseButtonEvent;)V
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents$BeforeMouseDrag beforeMouseDrag(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/MouseButtonEvent;DD)V
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents$BeforeMouseRelease beforeMouseRelease(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/input/MouseButtonEvent;)V
                net/fabricmc/fabric/api/client/screen/v1/ScreenMouseEvents$BeforeMouseScroll beforeMouseScroll(Lnet/minecraft/client/gui/screens/Screen;DDDD)V
            """;

    /** Fabric API 0.170.0's message module (fabric-message-api-v1 7.1.5), every class of it, as its jar lists them. */
    private static final String FABRIC_MESSAGE = """
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field ALLOW_CHAT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field ALLOW_GAME Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field ALLOW_SUBTITLE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field ALLOW_TITLE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field CHAT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field CHAT_CANCELED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field CLEAR_TITLES Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field GAME Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field GAME_CANCELED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field MODIFY_GAME Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field MODIFY_SUBTITLE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field MODIFY_TITLE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field SUBTITLE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field SUBTITLE_CANCELED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field TITLE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents field TITLE_CANCELED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$AllowChat allowReceiveChatMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/PlayerChatMessage;Lcom/mojang/authlib/GameProfile;Lnet/minecraft/network/chat/ChatType$Bound;Ljava/time/Instant;)Z
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$AllowGame allowReceiveGameMessage(Lnet/minecraft/network/chat/Component;Z)Z
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$AllowSubtitle allowReceiveSubtitle(Lnet/minecraft/network/chat/Component;)Z
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$AllowTitle allowReceiveTitle(Lnet/minecraft/network/chat/Component;)Z
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$Chat onReceiveChatMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/PlayerChatMessage;Lcom/mojang/authlib/GameProfile;Lnet/minecraft/network/chat/ChatType$Bound;Ljava/time/Instant;)V
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$ChatCanceled onReceiveChatMessageCanceled(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/PlayerChatMessage;Lcom/mojang/authlib/GameProfile;Lnet/minecraft/network/chat/ChatType$Bound;Ljava/time/Instant;)V
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$ClearTitles onClearTitles(Z)V
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$Game onReceiveGameMessage(Lnet/minecraft/network/chat/Component;Z)V
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$GameCanceled onReceiveGameMessageCanceled(Lnet/minecraft/network/chat/Component;Z)V
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$ModifyGame modifyReceivedGameMessage(Lnet/minecraft/network/chat/Component;Z)Lnet/minecraft/network/chat/Component;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$ModifySubtitle modifyReceivedSubtitle(Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/Component;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$ModifyTitle modifyReceivedTitle(Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/Component;
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$Subtitle onReceiveSubtitle(Lnet/minecraft/network/chat/Component;)V
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$SubtitleCanceled onReceiveSubtitleCanceled(Lnet/minecraft/network/chat/Component;)V
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$Title onReceiveTitle(Lnet/minecraft/network/chat/Component;)V
                net/fabricmc/fabric/api/client/message/v1/ClientReceiveMessageEvents$TitleCanceled onReceiveTitleCanceled(Lnet/minecraft/network/chat/Component;)V
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents field ALLOW_CHAT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents field ALLOW_COMMAND Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents field CHAT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents field CHAT_CANCELED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents field COMMAND Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents field COMMAND_CANCELED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents field MODIFY_CHAT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents field MODIFY_COMMAND Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents$AllowChat allowSendChatMessage(Ljava/lang/String;)Z
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents$AllowCommand allowSendCommandMessage(Ljava/lang/String;)Z
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents$Chat onSendChatMessage(Ljava/lang/String;)V
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents$ChatCanceled onSendChatMessageCanceled(Ljava/lang/String;)V
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents$Command onSendCommandMessage(Ljava/lang/String;)V
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents$CommandCanceled onSendCommandMessageCanceled(Ljava/lang/String;)V
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents$ModifyChat modifySendChatMessage(Ljava/lang/String;)Ljava/lang/String;
                net/fabricmc/fabric/api/client/message/v1/ClientSendMessageEvents$ModifyCommand modifySendCommandMessage(Ljava/lang/String;)Ljava/lang/String;
                net/fabricmc/fabric/api/message/v1/ServerMessageDecoratorEvent field CONTENT_PHASE Lnet/minecraft/resources/Identifier;
                net/fabricmc/fabric/api/message/v1/ServerMessageDecoratorEvent field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/message/v1/ServerMessageDecoratorEvent field STYLING_PHASE Lnet/minecraft/resources/Identifier;
                net/fabricmc/fabric/api/message/v1/ServerMessageEvents field ALLOW_CHAT_MESSAGE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/message/v1/ServerMessageEvents field ALLOW_COMMAND_MESSAGE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/message/v1/ServerMessageEvents field ALLOW_GAME_MESSAGE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/message/v1/ServerMessageEvents field CHAT_MESSAGE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/message/v1/ServerMessageEvents field COMMAND_MESSAGE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/message/v1/ServerMessageEvents field GAME_MESSAGE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/message/v1/ServerMessageEvents$AllowChatMessage allowChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/chat/ChatType$Bound;)Z
                net/fabricmc/fabric/api/message/v1/ServerMessageEvents$AllowCommandMessage allowCommandMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Lnet/minecraft/commands/CommandSourceStack;Lnet/minecraft/network/chat/ChatType$Bound;)Z
                net/fabricmc/fabric/api/message/v1/ServerMessageEvents$AllowGameMessage allowGameMessage(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/network/chat/Component;Z)Z
                net/fabricmc/fabric/api/message/v1/ServerMessageEvents$ChatMessage onChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/chat/ChatType$Bound;)V
                net/fabricmc/fabric/api/message/v1/ServerMessageEvents$CommandMessage onCommandMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Lnet/minecraft/commands/CommandSourceStack;Lnet/minecraft/network/chat/ChatType$Bound;)V
                net/fabricmc/fabric/api/message/v1/ServerMessageEvents$GameMessage onGameMessage(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/network/chat/Component;Z)V
            """;

    /** Fabric API 0.170.0's recipe sync and recipe access (fabric-recipe-api-v1 10.0.26; its custom ingredients aren't here), as its jar lists them. */
    private static final String FABRIC_RECIPE_SYNC = """
                net/fabricmc/fabric/api/client/recipe/v1/sync/ClientRecipeSynchronizedEvent field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/recipe/v1/sync/ClientRecipeSynchronizedEvent onRecipesSynchronized(Lnet/minecraft/client/Minecraft;Lnet/fabricmc/fabric/api/recipe/v1/sync/SynchronizedRecipes;)V
                net/fabricmc/fabric/api/recipe/v1/FabricRecipeAccess getSynchronizedRecipes()Lnet/fabricmc/fabric/api/recipe/v1/sync/SynchronizedRecipes;
                net/fabricmc/fabric/api/recipe/v1/FabricRecipeManager getAllMatches(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;)Ljava/util/stream/Stream;
                net/fabricmc/fabric/api/recipe/v1/FabricRecipeManager getAllOfType(Lnet/minecraft/world/item/crafting/RecipeType;)Ljava/util/Collection;
                net/fabricmc/fabric/api/recipe/v1/sync/RecipeSynchronization field RECIPE_SYNC_EVENT_PHASE Lnet/minecraft/resources/Identifier;
                net/fabricmc/fabric/api/recipe/v1/sync/RecipeSynchronization static synchronizeRecipeSerializer(Lnet/minecraft/world/item/crafting/RecipeSerializer;)V
                net/fabricmc/fabric/api/recipe/v1/sync/SynchronizedRecipes getAllMatches(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;)Ljava/util/stream/Stream;
                net/fabricmc/fabric/api/recipe/v1/sync/SynchronizedRecipes getAllOfType(Lnet/minecraft/world/item/crafting/RecipeType;)Ljava/util/Collection;
                net/fabricmc/fabric/api/recipe/v1/sync/SynchronizedRecipes getFirstMatch(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;)Ljava/util/Optional;
                net/fabricmc/fabric/api/recipe/v1/sync/SynchronizedRecipes getFirstMatch(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/resources/ResourceKey;)Ljava/util/Optional;
                net/fabricmc/fabric/api/recipe/v1/sync/SynchronizedRecipes getFirstMatch(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/crafting/RecipeHolder;)Ljava/util/Optional;
                net/fabricmc/fabric/api/recipe/v1/sync/SynchronizedRecipes get(Lnet/minecraft/resources/ResourceKey;)Lnet/minecraft/world/item/crafting/RecipeHolder;
                net/fabricmc/fabric/api/recipe/v1/sync/SynchronizedRecipes get(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/resources/ResourceKey;)Lnet/minecraft/world/item/crafting/RecipeHolder;
                net/fabricmc/fabric/api/recipe/v1/sync/SynchronizedRecipes recipes()Ljava/util/Collection;
            """;

    // --- screens' keyboard and mouse, messages, recipe sync ------------------------------------------

    /** A screen made without a running game (no Minecraft, no font): enough to key its events. */
    private static net.minecraft.client.gui.screens.Screen screen(String title) {
        return new net.minecraft.client.gui.screens.Screen(null, null, net.minecraft.network.chat.Component.literal(title)) {
        };
    }

    /** Resource conditions and key contexts (0.22), without a game: what each is, read and asked. */
    private static void conditions() {
        String yes = "{\"condition\": \"fabric:true\"}";
        String no = "{\"condition\": \"fabric:false\"}";
        Map<String, Boolean> all = new java.util.LinkedHashMap<>();
        all.put(yes, true);
        all.put(no, false);
        all.put("[]", true);
        all.put("[" + yes + ", " + yes + "]", true);
        all.put("[" + yes + ", " + no + "]", false);
        all.put("{\"condition\": \"fabric:not\", \"value\": " + no + "}", true);
        all.put("{\"condition\": \"fabric:and\", \"values\": [" + yes + ", " + no + "]}", false);
        all.put("{\"condition\": \"fabric:or\", \"values\": [" + no + ", " + yes + "]}", true);
        all.put("{\"condition\": \"fabric:or\", \"values\": []}", false);
        all.put("{\"condition\": \"fabric:tags_populated\", \"values\": [\"minecraft:logs\"]}", false);       // no registries to ask
        check("conditions: each read from JSON holds or not as Fabric's, a list meaning all of them", all.entrySet().stream()
                .allMatch(e -> Provisos.loads(json("{\"fabric:load_conditions\": " + e.getKey() + "}"), null, "a test") == e.getValue()));
        check("conditions: an unknown one can't be read, and the file it's in is loaded",
                Provisos.loads(json("{\"fabric:load_conditions\": [{\"condition\": \"nobody:knows\"}]}"), null, "a test")
                        && Provisos.loads(json("{\"a\": 1}"), null, "a test") && Provisos.loads(json("[1]"), null, "a test"));

        var game = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext.IN_GAME;
        var screen = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext.IN_SCREEN;
        var any = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext.ALL;
        var container = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext.forScreen(
                net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class);
        var chest = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext.forScreen(
                net.minecraft.client.gui.screens.inventory.ContainerScreen.class);
        var chat = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext.forScreen(net.minecraft.client.gui.screens.ChatScreen.class);
        check("key contexts: which conflict with which, asked from either side", both(game, game) && !both(game, screen) && !both(game, chest)
                && both(any, game) && both(any, screen) && both(any, chat) && both(screen, chest) && both(container, chest) && !both(chat, chest));
    }

    private static com.google.gson.JsonElement json(String s) {
        return com.google.gson.JsonParser.parseString(s);
    }

    private static boolean both(net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext a,
                                net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext b) {
        boolean one = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext.conflicts(a, b);
        if (one != net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext.conflicts(b, a)) {
            throw new AssertionError(a + " and " + b);
        }
        return one;
    }

    /** Login networking's own parts (0.21): the buffers as Fabric makes them, and who answers what. */
    private static void logins() {
        var empty = net.fabricmc.fabric.api.networking.v1.FriendlyByteBufs.empty();
        check("login: an empty buffer has nothing to read and takes nothing", !empty.isReadable() && throwsAny(() -> empty.writeByte(1)));
        var buf = net.fabricmc.fabric.api.networking.v1.FriendlyByteBufs.create().writeByte(1).writeByte(2).writeByte(3);
        var copy = net.fabricmc.fabric.api.networking.v1.FriendlyByteBufs.copy(buf);
        var slice = net.fabricmc.fabric.api.networking.v1.FriendlyByteBufs.slice(buf);
        buf.setByte(0, 9);
        check("login: a copy is its own, a slice the same bytes", copy.getByte(0) == 1 && slice.getByte(0) == 9);
        var two = net.fabricmc.fabric.api.networking.v1.FriendlyByteBufs.readSlice(buf, 2);
        check("login: a slice read moves the buffer on", two.readableBytes() == 2 && buf.readableBytes() == 1);
        Identifier channel = Identifier.fromNamespaceAndPath("embroidery", "selftest");
        Doorbell.Panel<String> panel = new Doorbell.Panel<>();
        check("login: a channel has one receiver, the first, until it's taken off", panel.register(channel, "one")
                && !panel.register(channel, "two") && panel.channels().equals(Set.of(channel))
                && "one".equals(panel.unregister(channel)) && panel.unregister(channel) == null && panel.channels().isEmpty());
    }

    private static boolean throwsAny(Runnable r) {
        try {
            r.run();
            return false;
        } catch (RuntimeException e) {
            return true;
        }
    }

    /**
     * ScreenKeyboardEvents and ScreenMouseEvents: their shapes, and Scenes' hooks around the
     * screen's own answer, as Fabric's: a no consumes the input, the Afters are told and may consume.
     */
    private static void screenInput() throws IOException {
        conformance("screens' keyboard and mouse events", FABRIC_SCREEN_INPUT, 42);
        check("a null screen has no events (Fabric's message)",
                throwsWith(() -> net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents.allowKeyPress(null), "Screen cannot be null")
                        && throwsWith(() -> net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.afterMouseScroll(null), "Screen cannot be null"));
        var s = screen("one");
        var other = screen("two");
        List<String> calls = new ArrayList<>();
        Object answer = Scenes.keyPressed(s, null, (sc, e) -> {
            calls.add("screen");
            return false;
        });
        check("a screen never initialized is just asked (no events of its own yet)", calls.equals(List.of("screen")) && Boolean.FALSE.equals(answer));
        var kb = net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents.class;
        Scenes events = Scenes.of(s);
        events.allowKeyPress.register((sc, e) -> calls.add("allow1"));
        events.beforeKeyPress.register((sc, e) -> calls.add("before"));
        events.afterKeyPress.register((sc, e) -> calls.add("after"));
        Scenes.of(other).beforeKeyPress.register((sc, e) -> calls.add("other's"));
        calls.clear();
        answer = Scenes.keyPressed(s, null, (sc, e) -> {
            calls.add("screen");
            return false;
        });
        check("a key: allowed, then before, the screen, after; the screen's answer stands",
                calls.equals(List.of("allow1", "before", "screen", "after")) && Boolean.FALSE.equals(answer));
        check("the getters give the screen's own events", net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents.allowKeyPress(s) == events.allowKeyPress
                && net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.afterMouseDrag(s) == events.afterMouseDrag && kb != null);
        events.allowKeyPress.register((sc, e) -> {
            calls.add("no");
            return false;
        });
        events.allowKeyPress.register((sc, e) -> calls.add("unasked"));
        calls.clear();
        answer = Scenes.keyPressed(s, null, (sc, e) -> {
            calls.add("screen");
            return false;
        });
        check("a no consumes the key: the next isn't asked, nor the screen, nor before or after; true",
                calls.equals(List.of("allow1", "no")) && Boolean.TRUE.equals(answer));
        calls.clear();
        events.allowCharType.register((sc, e) -> calls.add("char allowed"));
        events.afterCharType.register((sc, e) -> calls.add("char after"));
        events.allowKeyRelease.register((sc, e) -> calls.add("release allowed"));
        Scenes.charTyped(s, null, (sc, e) -> calls.add("typed"));
        Scenes.keyReleased(s, null, (sc, e) -> calls.add("released"));
        check("typing and releasing have events of their own", calls.equals(List.of("char allowed", "typed", "char after", "release allowed", "released")));

        List<Object> told = new ArrayList<>();
        events.afterMouseClick.register((sc, e, consumed) -> {
            told.add(consumed);
            return true;
        });
        events.afterMouseClick.register((sc, e, consumed) -> {
            told.add(consumed);
            return false;
        });
        answer = Scenes.mouseClicked(s, null, false, (sc, e, d) -> false);
        check("after a click: each told whether it's consumed so far; one saying it consumed it makes it so",
                told.equals(List.of(false, true)) && Boolean.TRUE.equals(answer));
        told.clear();
        events.allowMouseScroll.register((sc, x, y, h, v) -> {
            told.add(x + "," + y + "," + h + "," + v);
            return true;
        });
        events.afterMouseScroll.register((sc, x, y, h, v, consumed) -> {
            told.add(consumed);
            return false;
        });
        answer = Scenes.mouseScrolled(s, 1.0, 2.0, 3.0, 4.0, (sc, x, y, h, v) -> true);
        check("a scroll: its amounts asked about, the screen's consuming told after", told.equals(List.of("1.0,2.0,3.0,4.0", true))
                && Boolean.TRUE.equals(answer));
        told.clear();
        events.allowMouseDrag.register((sc, e, dx, dy) -> dx < 10);
        events.beforeMouseDrag.register((sc, e, dx, dy) -> told.add("drag " + dx));
        Object far = Scenes.mouseDragged(s, null, 20.0, 0.0, (sc, e, dx, dy) -> {
            told.add("dragged");
            return false;
        });
        Object near = Scenes.mouseDragged(s, null, 5.0, 0.0, (sc, e, dx, dy) -> {
            told.add("dragged");
            return false;
        });
        check("a drag refused is consumed unseen; one allowed reaches the screen", Boolean.TRUE.equals(far) && Boolean.FALSE.equals(near)
                && told.equals(List.of("drag 5.0", "dragged")));
        told.clear();
        events.allowMouseRelease.register((sc, e) -> false);
        events.afterMouseRelease.register((sc, e, consumed) -> told.add("released after"));
        answer = Scenes.mouseReleased(s, null, (sc, e) -> told.add("released"));
        check("a release refused: true, nobody else told", Boolean.TRUE.equals(answer) && told.isEmpty());
        calls.clear();
        Scenes.keyPressed(other, null, (sc, e) -> false);
        check("another screen's events are its own", calls.equals(List.of("other's")));
    }

    /** A listener of any of the screen events, whatever its shape in this game: it says its name, and whose screen it heard. */
    private static <T> T heard(Class<T> type, List<String> calls, String name, Object screen) {
        return type.cast(java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, m, args) -> {
            if (m.getDeclaringClass() == Object.class) {
                return switch (m.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> name;
                };
            }
            calls.add(name + (args[0] == screen ? "" : " (another screen's)"));
            return null;
        }));
    }

    /** A frame as the Gui draws its screen: around it before and after, inside it the background's and the foreground's. */
    private static void frame(Object screen) {
        Scenes.extract(0, screen, null, 1, 2, 0.5f);
        Scenes.extract(1, screen, null, 1, 2, 0.5f);
        Scenes.extract(4, screen, null, 1, 2, 0.5f);
        Scenes.extract(3, screen, null, 1, 2, 0.5f);
    }

    /**
     * ScreenEvents' drawing: each moment its own event, the screen's own, made anew as it's initialized;
     * and where Stitches puts them in the game's code (as Fabric API's mixins do, read from its jar):
     * before and after around the Gui's drawing of its screen, not the loading overlay's; after the
     * background and the foreground inside the screen's drawing; the foreground again in a container
     * screen's (after its contents) and a recipe book screen's (after the book).
     */
    private static void screenDrawing() throws IOException {
        var events = net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.class;
        check("a null screen has no screen events, nor widgets, font or game (Fabric's message)",
                throwsWith(() -> net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.beforeExtract(null), "Screen cannot be null")
                        && throwsWith(() -> net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterExtract(null), "Screen cannot be null")
                        && throwsWith(() -> net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.remove(null), "Screen cannot be null")
                        && throwsWith(() -> net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterTick(null), "Screen cannot be null")
                        && throwsWith(() -> net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(null), "Screen cannot be null")
                        && throwsWith(() -> net.fabricmc.fabric.api.client.screen.v1.Screens.getFont(null), "Screen cannot be null")
                        && throwsWith(() -> net.fabricmc.fabric.api.client.screen.v1.Screens.getMinecraft(null), "Screen cannot be null"));
        var s = screen("drawn");
        var other = screen("beside");
        List<String> calls = new ArrayList<>();
        frame(s);
        frame(null);
        check("a screen never initialized, and the game's none, are drawn without events", calls.isEmpty());

        Scenes.beforeInit(s, 320, 240);
        Scenes.beforeInit(other, 320, 240);
        var before = net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.beforeExtract(s);
        before.register(heard(net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.BeforeExtract.class, calls, "before", s));
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterBackground(s)
                .register(heard(net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AfterBackground.class, calls, "background", s));
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterForeground(s)
                .register(heard(net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AfterForeground.class, calls, "foreground", s));
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterExtract(s)
                .register(heard(net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AfterExtract.class, calls, "after", s));
        before.register(heard(net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.BeforeExtract.class, calls, "before, second", s));
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterExtract(other)
                .register(heard(net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AfterExtract.class, calls, "the other's after", other));
        frame(s);
        check("a frame: before (its listeners in order), after the background, after the foreground, after; each told its screen",
                calls.equals(List.of("before", "before, second", "background", "foreground", "after")));
        calls.clear();
        frame(other);
        check("another screen's drawing is its own", calls.equals(List.of("the other's after")));
        calls.clear();
        // a container screen, as far as being one goes: made without its constructor (which wants a running game)
        var chest = (net.minecraft.client.gui.screens.Screen) made(net.minecraft.client.gui.screens.inventory.ContainerScreen.class);
        Scenes.beforeInit(chest, 320, 240);
        net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterForeground(chest)
                .register(heard(net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AfterForeground.class, calls, "chest's foreground", chest));
        Scenes.extract(4, chest, null, 1, 2, 0.5f);
        boolean notFromScreens = calls.isEmpty();
        Scenes.extract(2, chest, null, 1, 2, 0.5f);
        check("a container screen's foreground isn't told by the screen's drawing, only inside its own (Fabric's ScreenMixin skips it)",
                notFromScreens && calls.equals(List.of("chest's foreground")));
        calls.clear();
        check("the getters give the screen's own drawing events", before == net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.beforeExtract(s)
                && net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterForeground(s) == Scenes.of(s).afterForeground && events != null);
        Scenes.beforeInit(s, 640, 480);
        frame(s);
        check("initialized again (resized), a screen's events are new: the old listeners hear nothing", calls.isEmpty()
                && before != net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.beforeExtract(s));

        // where the hooks are in the game's code: RGCT does to the game's classes what it does in a game,
        // with Embroidery's hooks as baked for this game (its own variant, 26.4's without the mouse), if any
        ClassLoader game = net.minecraft.client.gui.screens.Screen.class.getClassLoader();
        String version = gameVersion();
        ClassLoader baked = new Baked(SelfTest.class.getClassLoader(), "META-INF/miracle/baked/" + version + "/");
        io.github.hronosin.miracle.rgct.TransformRegistry registry = new io.github.hronosin.miracle.rgct.TransformRegistry();
        try {
            java.lang.reflect.Method hooks = Class.forName(Stitches.class.getName(), true, baked)
                    .getDeclaredMethod("screenDrawing", io.github.hronosin.miracle.rgct.Rgct.class, String.class);
            hooks.setAccessible(true);
            hooks.invoke(null, registry.viewFor("miracle-embroidery"), "net.minecraft.client.gui.screens.Screen");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        java.util.function.BiFunction<String, String, List<String>> woven = (c, m) -> {
            try {
                byte[] b = registry.transform(c.replace('/', '.'), gameBytes(game, c), game);
                return calls(b == null ? gameBytes(game, c) : b, m);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        };
        // the game's drawing, with the mouse and the delta (26.3) or without (26.4)
        boolean mouse = calls(gameBytes(game, "net/minecraft/client/gui/screens/Screen"), "extractRenderStateWithTooltipAndSubtitles")
                .contains("Screen.extractBackground(" + Stitches.GGE + "IIF)V");
        String d = "(" + Stitches.GGE + (mouse ? "IIF" : "") + ")V";
        List<String> gui = woven.apply("net/minecraft/client/gui/Gui", "extractRenderState");
        check("Minecraft " + version + ", before and after: around the Gui's drawing of its screen, the call itself wrapped (Fabric's GuiMixin)",
                gui.contains("WRAPPED") && !gui.contains("Screen.extractRenderStateWithTooltipAndSubtitles" + d));
        List<String> inScreen = woven.apply("net/minecraft/client/gui/screens/Screen", "extractRenderStateWithTooltipAndSubtitles");
        check("Minecraft " + version + ", inside the screen's drawing: after the background, after the foreground, nothing at its head or its end"
                        + " (Fabric's ScreenMixin)" + (mouse ? "" : ", the drawing without the mouse") + ": " + inScreen,
                inScreen.equals(List.of("GuiGraphicsExtractor.nextStratum()V", "Screen.extractBackground" + d, "HOOK",
                        "GuiGraphicsExtractor.nextStratum()V", "Screen.extractRenderState" + d, "HOOK",
                        "GuiGraphicsExtractor.extractDeferredElements(" + (mouse ? "IIF" : "") + ")V")));
        List<String> overlay = woven.apply("net/minecraft/client/gui/screens/LoadingOverlay", "extractRenderState");
        check("Minecraft " + version + ", the loading overlay draws the screen behind it with no before or after (as on Fabric)",
                overlay.contains("Screen.extractRenderStateWithTooltipAndSubtitles" + d) && !overlay.contains("HOOK") && !overlay.contains("WRAPPED"));
        List<String> container = woven.apply("net/minecraft/client/gui/screens/inventory/AbstractContainerScreen", "extractRenderState");
        check("Minecraft " + version + ", a container screen: after the foreground again, after its contents, before the carried item"
                        + " (Fabric's AbstractContainerScreenMixin)",
                follows(container, "AbstractContainerScreen.extractContents" + d, "HOOK") && container.stream().filter("HOOK"::equals).count() == 1
                        && container.indexOf("HOOK") < container.indexOf(container.stream()
                        .filter(c -> c.startsWith("AbstractContainerScreen.extractCarriedItem")).findFirst().orElse("?")));
        List<String> book = woven.apply("net/minecraft/client/gui/screens/inventory/AbstractRecipeBookScreen", "extractRenderState");
        check("Minecraft " + version + ", a recipe book screen: after the foreground again, after the book (Fabric's AbstractRecipeBookScreenMixin)",
                follows(book, "RecipeBookComponent.extractRenderState" + d, "HOOK") && book.stream().filter("HOOK"::equals).count() == 1);
    }

    /** The game's version, as its jar says. */
    static String gameVersion() throws IOException {
        try (InputStream in = net.minecraft.client.gui.screens.Screen.class.getClassLoader().getResourceAsStream("version.json")) {
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            var m = java.util.regex.Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
            if (!m.find()) {
                throw new IOException("the game's version.json names no id");
            }
            return m.group(1);
        }
    }

    /** Embroidery's classes as baked for one game, first; the rest (and what isn't baked) from the parent. */
    static final class Baked extends ClassLoader {
        private final String prefix;

        Baked(ClassLoader parent, String prefix) {
            super(parent);
            this.prefix = prefix;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> c = findLoadedClass(name);
                if (c == null && (name.startsWith("io.github.hronosin.miracle.embroidery.") || name.startsWith("net.fabricmc.fabric."))) {
                    try (InputStream in = getParent().getResourceAsStream(prefix + name.replace('.', '/') + ".class")) {
                        if (in != null) {
                            byte[] b = in.readAllBytes();
                            c = defineClass(name, b, 0, b.length);
                        }
                    } catch (IOException e) {
                        throw new ClassNotFoundException(name, e);
                    }
                }
                if (c == null) {
                    return super.loadClass(name, resolve);
                }
                if (resolve) {
                    resolveClass(c);
                }
                return c;
            }
        }
    }

    /** An object of a class, its constructor never run: its fields are nulls and zeros. */
    static Object made(Class<?> type) {
        try {
            java.lang.reflect.Field f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
            f.setAccessible(true);
            Object unsafe = f.get(null);
            return unsafe.getClass().getMethod("allocateInstance", Class.class).invoke(unsafe, type);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Whether {@code then} comes right after {@code first} in a method's calls. */
    static boolean follows(List<String> calls, String first, String then) {
        int i = calls.indexOf(first);
        return i >= 0 && i + 1 < calls.size() && calls.get(i + 1).equals(then);
    }

    static byte[] gameBytes(ClassLoader game, String internal) throws IOException {
        try (InputStream in = game.getResourceAsStream(internal + ".class")) {
            if (in == null) {
                throw new IOException("the game has no " + internal);
            }
            return in.readAllBytes();
        }
    }

    /**
     * The calls a method makes, the game's own as "Owner.name(desc)" (net.minecraft's only), RGCT's
     * hooks as "HOOK" and a call RGCT wraps as "WRAPPED". The first method so named.
     */
    static List<String> calls(byte[] bytes, String method) {
        ClassModel cm = ClassFile.of().parse(bytes);
        List<String> out = new ArrayList<>();
        String dispatch = "io/github/hronosin/miracle/rgct/HookDispatch";
        for (MethodModel m : cm.methods()) {
            if (!m.methodName().equalsString(method) || m.code().isEmpty()) {
                continue;
            }
            for (var e : m.code().get()) {
                if (e instanceof java.lang.classfile.instruction.InvokeInstruction i) {
                    String owner = i.owner().asInternalName();
                    if (owner.equals(dispatch)) {
                        out.add("HOOK");
                    } else if (owner.startsWith("net/minecraft/")) {
                        out.add(owner.substring(owner.lastIndexOf('/') + 1) + "." + i.name().stringValue() + i.type().stringValue());
                    }
                } else if (e instanceof java.lang.classfile.instruction.InvokeDynamicInstruction i
                        && i.bootstrapMethod().owner().descriptorString().equals("L" + dispatch + ";")) {
                    out.add(i.bootstrapMethod().methodName().equals("bootstrapWrap") ? "WRAPPED" : "HOOK");
                }
            }
            break;
        }
        return out;
    }

    /**
     * Screens.getWidgets: Fabric API's ButtonList, done the same way (read from its jar): the widgets
     * among what the screen draws; one put in goes before the widget at its place in every list the
     * screen has of them; one already there moves; set and remove reach every list too.
     */
    private static void screenWidgets() throws IOException {
        var s = screen("widgets");
        check("a screen made without a game has none, nor a font (Fabric reads the screen's own)",
                net.fabricmc.fabric.api.client.screen.v1.Screens.getMinecraft(s) == null
                        && net.fabricmc.fabric.api.client.screen.v1.Screens.getFont(s) == null);
        List<net.minecraft.client.gui.components.AbstractWidget> widgets = net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(s);
        check("the screen's widgets are one list until it's initialized again", widgets == net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(s));
        var a = widget("a");
        var b = widget("b");
        var c = widget("c");
        var dd = widget("d");
        List<Object> drawn = screenList(s, "renderables");
        List<Object> narrated = screenList(s, "narratables");
        List<?> children = s.children();
        Object picture = java.lang.reflect.Proxy.newProxyInstance(game().getClassLoader(), new Class<?>[] {game()}, (p, m, args) ->
                m.getName().equals("toString") ? "picture" : m.getName().equals("hashCode") ? 7 : m.getName().equals("equals") ? p == args[0] : null);
        drawn.add(picture);
        widgets.add(a);
        widgets.add(b);
        check("added: drawn (after what's drawn and isn't a widget), narrated, listened to; the list has the widgets only",
                drawn.equals(List.of(picture, a, b)) && narrated.equals(List.of(a, b)) && children.equals(List.of(a, b))
                        && widgets.equals(List.of(a, b)) && widgets.size() == 2);
        widgets.add(0, c);
        check("put at a place: before the widget there, in every list", drawn.equals(List.of(picture, c, a, b))
                && narrated.equals(List.of(c, a, b)) && children.equals(List.of(c, a, b)) && widgets.get(0) == c);
        widgets.add(widgets.size(), c);
        check("one already there moves (not twice)", drawn.equals(List.of(picture, a, b, c)) && children.equals(List.of(a, b, c))
                && narrated.equals(List.of(a, b, c)));
        var old = widgets.set(0, dd);
        check("set: the old one gives its places up to the new", old == a && drawn.equals(List.of(picture, dd, b, c))
                && children.equals(List.of(dd, b, c)) && narrated.equals(List.of(dd, b, c)));
        var gone = widgets.remove(1);
        check("removed from every list", gone == b && drawn.equals(List.of(picture, dd, c)) && children.equals(List.of(dd, c))
                && narrated.equals(List.of(dd, c)));
        check("out of range: Fabric's words", throwsWith(() -> widgets.get(5), "Index: 5, Size: 2")
                && throwsWith(() -> widgets.add(3, a), "Index: 3, Size: 2"));
        List<Object> ticked = screenList(s, "updatables");
        check("what the screen ticks (where it ticks widgets, 26.4) is left alone for a widget that isn't ticked",
                ticked == null || ticked.isEmpty());
        Scenes.beforeInit(s, 320, 240);
        check("initialized again: a new list (over the same screen's lists)", widgets != net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(s)
                && net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(s).equals(List.of(dd, c)));
    }

    /** The game's Renderable. */
    private static Class<?> game() {
        return net.minecraft.client.gui.components.Renderable.class;
    }

    /** A button made without a game: enough to be put into a screen's lists. */
    private static net.minecraft.client.gui.components.AbstractWidget widget(String name) {
        return net.minecraft.client.gui.components.Button.builder(net.minecraft.network.chat.Component.literal(name), x -> {
        }).build();
    }

    /** One of the screen's own lists, read as the game has it (null if the game's screens have none so named). */
    @SuppressWarnings("unchecked")
    private static List<Object> screenList(net.minecraft.client.gui.screens.Screen s, String name) {
        try {
            java.lang.reflect.Field f = net.minecraft.client.gui.screens.Screen.class.getDeclaredField(name);
            f.setAccessible(true);
            return (List<Object>) f.get(s);
        } catch (NoSuchFieldException e) {
            return null;
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What the message events' listeners did, for messages(). */
    private static final List<String> TOLD = new ArrayList<>();
    private static String deny = "";

    /** The message module: its shapes, and Tidings asking, changing, telling, or telling it's cancelled, as Fabric's. */
    private static void messages() throws IOException {
        conformance("message events", FABRIC_MESSAGE, 63);
        var receive = net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.class;
        var lit = (java.util.function.Function<String, net.minecraft.network.chat.Component>) net.minecraft.network.chat.Component::literal;
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.ALLOW_GAME.register((m, o) -> {
            TOLD.add("allow1 " + m.getString() + " " + o);
            return !deny.equals("game");
        });
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.ALLOW_GAME.register((m, o) -> {
            TOLD.add("allow2");
            return true;
        });
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.MODIFY_GAME.register((m, o) -> lit.apply(m.getString() + "!"));
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.MODIFY_GAME.register((m, o) -> lit.apply(m.getString() + "?"));
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((m, o) -> TOLD.add("game " + m.getString()));
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME_CANCELED.register((m, o) -> TOLD.add("cancelled " + m.getString()));
        Object shown = Tidings.game(lit.apply("hi"), true);
        check("a game message: allowed by all, changed in turn, told as changed, shown as changed",
                TOLD.equals(List.of("allow1 hi true", "allow2", "game hi!?")) && "hi!?".equals(((net.minecraft.network.chat.Component) shown).getString()));
        TOLD.clear();
        deny = "game";
        shown = Tidings.game(lit.apply("no"), false);
        check("a game message refused: every Allow still asked (Fabric's ALL_TRUE), told it's cancelled, unchanged; not shown",
                TOLD.equals(List.of("allow1 no false", "allow2", "cancelled no")) && shown == null && receive != null);
        TOLD.clear();
        deny = "";

        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.ALLOW_TITLE.register(t -> !deny.equals("title"));
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.MODIFY_TITLE.register(t -> lit.apply("[" + t.getString() + "]"));
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.TITLE.register(t -> TOLD.add("title " + t.getString()));
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.TITLE_CANCELED.register(t -> TOLD.add("no title " + t.getString()));
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.SUBTITLE.register(t -> TOLD.add("subtitle " + t.getString()));
        Tidings.title("hud", lit.apply("T"), (hud, t) -> TOLD.add("set " + ((net.minecraft.network.chat.Component) t).getString()));
        Tidings.subtitle("hud", lit.apply("S"), (hud, t) -> TOLD.add("set " + ((net.minecraft.network.chat.Component) t).getString()));
        deny = "title";
        Tidings.title("hud", lit.apply("U"), (hud, t) -> TOLD.add("set " + ((net.minecraft.network.chat.Component) t).getString()));
        deny = "";
        check("titles: allowed, changed, told, set as changed; refused, told so, not set; subtitles their own",
                TOLD.equals(List.of("title [T]", "set [T]", "subtitle S", "set S", "no title U")));
        TOLD.clear();

        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.ALLOW_CHAT.register((m, signed, sender, bound, at) -> !deny.equals("chat"));
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.CHAT.register((m, signed, sender, bound, at) -> TOLD.add("chat " + m.getString()));
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.CHAT_CANCELED.register((m, signed, sender, bound, at) -> TOLD.add("chat cancelled " + m.getString()));
        boolean yes = Tidings.chat(lit.apply("a"), null, null, null, java.time.Instant.EPOCH);
        deny = "chat";
        boolean no = Tidings.chat(lit.apply("b"), null, null, null, java.time.Instant.EPOCH);
        deny = "";
        check("a chat message: shown and told, or refused and told it's cancelled", yes && !no
                && TOLD.equals(List.of("chat a", "chat cancelled b")));
        TOLD.clear();

        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.ALLOW_COMMAND.register(c -> {
            TOLD.add("allow " + c);
            return !c.startsWith("ban");
        });
        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.ALLOW_COMMAND.register(c -> {
            TOLD.add("allow2 " + c);
            return true;
        });
        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.MODIFY_COMMAND.register(c -> c + " now");
        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.COMMAND.register(c -> TOLD.add("sent " + c));
        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.COMMAND_CANCELED.register(c -> TOLD.add("kept " + c));
        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.MODIFY_CHAT.register(c -> c.toUpperCase());
        String sent = Tidings.sendCommand("say hi");
        String kept = Tidings.sendCommand("ban me");
        String chat = Tidings.sendChat("hello");
        check("sending: a command allowed, changed, told, sent as changed; the first no stops the asking (Fabric's STOP_ON_FALSE)",
                "say hi now".equals(sent) && kept == null && "HELLO".equals(chat)
                        && TOLD.equals(List.of("allow say hi", "allow2 say hi", "sent say hi now", "allow ban me", "kept ban me")));
        TOLD.clear();

        net.fabricmc.fabric.api.message.v1.ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((m, p, b) -> !deny.equals("server"));
        net.fabricmc.fabric.api.message.v1.ServerMessageEvents.CHAT_MESSAGE.register((m, p, b) -> TOLD.add("broadcast"));
        boolean broadcast = Tidings.chatBroadcast(null, null, null);
        deny = "server";
        boolean stopped = Tidings.chatBroadcast(null, null, null);
        deny = "";
        check("the server's chat: allowed, told and sent; refused, nobody told, nothing sent", broadcast && !stopped
                && TOLD.equals(List.of("broadcast")));
        TOLD.clear();

        var decorators = net.fabricmc.fabric.api.message.v1.ServerMessageDecoratorEvent.EVENT;
        decorators.register(net.fabricmc.fabric.api.message.v1.ServerMessageDecoratorEvent.STYLING_PHASE, (p, m) -> lit.apply("<" + m.getString() + ">"));
        decorators.register((p, m) -> lit.apply(m.getString() + " (said)"));
        decorators.register(net.fabricmc.fabric.api.message.v1.ServerMessageDecoratorEvent.CONTENT_PHASE, (p, m) -> lit.apply(m.getString().replace("darn", "d*rn")));
        var decorator = (net.minecraft.network.chat.ChatDecorator) Tidings.decorator();
        check("the server's chat decorator: the content's phase, the default, then the styling's, each on the one before's",
                "<d*rn (said)>".equals(decorator.decorate(null, lit.apply("darn")).getString())
                        && net.fabricmc.fabric.api.message.v1.ServerMessageDecoratorEvent.CONTENT_PHASE.toString().equals("fabric:content")
                        && net.fabricmc.fabric.api.message.v1.ServerMessageDecoratorEvent.STYLING_PHASE.toString().equals("fabric:styling"));
        decorators.register((p, m) -> m.getString().startsWith("null") ? null : m);
        check("a decorator answering null is refused, named (Fabric's message)",
                throwsWith(() -> decorator.decorate(null, lit.apply("null")), "returned null"));
    }

    /** Recipe sync: its shapes, the synced recipes as Fabric's keeps them, and its payload as Fabric's writes it. */
    private static void recipeSync() throws IOException {
        conformance("recipe sync", FABRIC_RECIPE_SYNC, 15);
        check("a null serializer isn't synced (Fabric's message)", throwsWith(
                () -> net.fabricmc.fabric.api.recipe.v1.sync.RecipeSynchronization.synchronizeRecipeSerializer(null), "serializer can't be null!"));
        check("the recipes go in their own phase, fabric:recipe_sync",
                net.fabricmc.fabric.api.recipe.v1.sync.RecipeSynchronization.RECIPE_SYNC_EVENT_PHASE.toString().equals("fabric:recipe_sync"));
        var info = new net.minecraft.world.item.crafting.Recipe.CommonInfo(true);
        var slab = new net.minecraft.world.item.crafting.StonecutterRecipe(info,
                net.minecraft.world.item.crafting.Ingredient.of((net.minecraft.world.level.ItemLike) Items.STONE),
                new net.minecraft.world.item.ItemStackTemplate(Items.STONE_SLAB, 2));
        var stairs = new net.minecraft.world.item.crafting.StonecutterRecipe(info,
                net.minecraft.world.item.crafting.Ingredient.of((net.minecraft.world.level.ItemLike) Items.COBBLESTONE),
                new net.minecraft.world.item.ItemStackTemplate(Items.COBBLESTONE_STAIRS));
        var slabKey = ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, Identifier.fromNamespaceAndPath("test", "slab"));
        var stairsKey = ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, Identifier.fromNamespaceAndPath("test", "stairs"));
        List<net.minecraft.world.item.crafting.RecipeHolder<?>> holders = List.of(
                new net.minecraft.world.item.crafting.RecipeHolder<>(stairsKey, stairs), new net.minecraft.world.item.crafting.RecipeHolder<>(slabKey, slab));
        var synced = Swatches.Synced.of(holders);
        var cutting = net.minecraft.world.item.crafting.RecipeType.STONECUTTING;
        var stone = new net.minecraft.world.item.crafting.SingleRecipeInput(new net.minecraft.world.item.ItemStack(Items.STONE));
        var empty = new net.minecraft.world.item.crafting.SingleRecipeInput(net.minecraft.world.item.ItemStack.EMPTY);
        check("synced recipes: by type in the order given, by key, all", synced.getAllOfType(cutting).size() == 2
                && synced.get(slabKey).value() == slab && synced.recipes().stream().map(h -> h.id()).toList().equals(List.of(stairsKey, slabKey))
                && synced.getAllOfType(net.minecraft.world.item.crafting.RecipeType.SMELTING).isEmpty());
        check("by type and key: only a recipe of that type", synced.get(cutting, slabKey) != null
                && synced.get(net.minecraft.world.item.crafting.RecipeType.SMELTING, slabKey) == null);
        check("matches: those whose ingredients do; nothing for an empty input", synced.getAllMatches(cutting, stone, null).toList().size() == 1
                && synced.getFirstMatch(cutting, stone, null).orElseThrow().id().equals(slabKey)
                && synced.getAllMatches(cutting, empty, null).findAny().isEmpty());
        check("first match, given a recipe that doesn't match: the first that does",
                synced.getFirstMatch(cutting, stone, null, stairsKey).orElseThrow().id().equals(slabKey)
                        && synced.getFirstMatch(cutting, stone, null, slabKey).orElseThrow().id().equals(slabKey));
        check("no recipes synced: none of anything", Swatches.Synced.EMPTY.recipes().isEmpty()
                && Swatches.of(new Object()).recipes().isEmpty());

        // the wire: Fabric's shape, the serializer's id, how many, each key and the serializer's own encoding
        var registries = net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), registries);
        var entry = new Swatches.Entry(net.minecraft.world.item.crafting.StonecutterRecipe.SERIALIZER, holders);
        check("an unsynced serializer's recipes aren't read (Fabric's skip)", throwsWith(() -> {
            Swatches.Shared.CODEC.encode(buf, new Swatches.Shared(List.of(entry)));
            Swatches.Shared.CODEC.decode(buf);
        }, "Tried syncing unsupported packet serializer 'minecraft:stonecutting'!"));
        buf.clear();
        net.fabricmc.fabric.api.recipe.v1.sync.RecipeSynchronization.synchronizeRecipeSerializer(net.minecraft.world.item.crafting.StonecutterRecipe.SERIALIZER);
        Swatches.Shared.CODEC.encode(buf, new Swatches.Shared(List.of(entry)));
        var head = buf.copy();
        int entries = net.minecraft.network.VarInt.read(head);
        Identifier serializer = new net.minecraft.network.FriendlyByteBuf(head).readIdentifier();
        int count = net.minecraft.network.VarInt.read(head);
        var key = new net.minecraft.network.FriendlyByteBuf(head).readResourceKey(net.minecraft.core.registries.Registries.RECIPE);
        check("the payload as Fabric's writes it: entries, the serializer, how many, each key first",
                entries == 1 && serializer.toString().equals("minecraft:stonecutting") && count == 2 && key.equals(stairsKey));
        var back = Swatches.Shared.CODEC.decode(buf);
        var read = back.entries().getFirst();
        check("a synced serializer's recipes read back whole", buf.readableBytes() == 0 && read.serializer() == entry.serializer()
                && read.recipes().stream().map(h -> h.id()).toList().equals(List.of(stairsKey, slabKey))
                && ((net.minecraft.world.item.crafting.StonecutterRecipe) read.recipes().get(1).value()).matches(stone, null)
                && !((net.minecraft.world.item.crafting.StonecutterRecipe) read.recipes().get(0).value()).matches(stone, null));
        var readable = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        Swatches.Readable.CODEC.encode(readable, new Swatches.Readable(Set.of(Identifier.withDefaultNamespace("stonecutting"))));
        check("the client's answer: the serializers it reads, by id", Swatches.Readable.CODEC.decode(readable).synchronizedSerializers()
                .equals(Set.of(Identifier.withDefaultNamespace("stonecutting")))
                && Swatches.Readable.TYPE.id().toString().equals("fabric:recipe_sync/supported_serializers")
                && Swatches.Shared.TYPE.id().toString().equals("fabric:recipe_sync"));
    }

    /** What one side of Fabric's handshake sent, in order: payloads, and "ping <id>" / "restart" for the rest. */
    private static final class Heard implements Basting.Link {
        final List<Object> out = new ArrayList<>();

        @Override
        public void send(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
            out.add(payload);
        }

        @Override
        public void ping(int id) {
            out.add("ping " + Integer.toHexString(id));
        }

        @Override
        public void restart() {
            out.add("restart");
        }

        List<Object> take() {
            List<Object> taken = List.copyOf(out);
            out.clear();
            return taken;
        }
    }

    private static byte[] written(net.minecraft.network.codec.StreamCodec<net.minecraft.network.FriendlyByteBuf, ? super Object> codec, Object value) {
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        codec.encode(buf, value);
        byte[] b = new byte[buf.readableBytes()];
        buf.readBytes(b);
        return b;
    }

    @SuppressWarnings("unchecked")
    private static <T> net.minecraft.network.codec.StreamCodec<net.minecraft.network.FriendlyByteBuf, ? super Object> raw(
            net.minecraft.network.codec.StreamCodec<net.minecraft.network.FriendlyByteBuf, T> codec) {
        return (net.minecraft.network.codec.StreamCodec<net.minecraft.network.FriendlyByteBuf, ? super Object>) (Object) codec;
    }

    private static <T> T readBack(net.minecraft.network.codec.StreamCodec<net.minecraft.network.FriendlyByteBuf, T> codec, byte[] bytes) {
        return codec.decode(new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.wrappedBuffer(bytes)));
    }

    /**
     * Fabric's handshake while configuring (fabric-networking-api-v1 6.4, javap'd): its payloads byte
     * for byte, our server against a Fabric client's moves, our client against a Fabric server's, and
     * ours against ours, each step where Fabric's code takes it.
     */
    private static void handshake() {
        Identifier version = Identifier.parse("c:version");
        Identifier register = Identifier.parse("c:register");
        Identifier serializers = Identifier.fromNamespaceAndPath("fabric", "recipe_sync/supported_serializers");
        Identifier sync = Identifier.fromNamespaceAndPath("fabric", "recipe_sync");
        Identifier hello = Identifier.fromNamespaceAndPath("netprobe", "hello");

        // the payloads, as Fabric's RegistrationPayload, CommonVersionPayload and CommonRegisterPayload write them
        byte[] reg = written(raw(Basting.Register.REGISTER_CODEC), new Basting.Register(true, List.of(Identifier.parse("a:b"), Identifier.parse("c:d"))));
        check("minecraft:register: the ids in ASCII, a zero byte between", new String(reg, StandardCharsets.US_ASCII).equals("a:b\0c:d"));
        check("minecraft:register read back: empty names and what isn't an id skipped (Fabric's addId)",
                readBack(Basting.Register.REGISTER_CODEC, "a:b\0\0Not An Id\0c:d\0".getBytes(StandardCharsets.US_ASCII)).channels()
                        .equals(List.of(Identifier.parse("a:b"), Identifier.parse("c:d")))
                        && readBack(Basting.Register.UNREGISTER_CODEC, "a:b".getBytes(StandardCharsets.US_ASCII)).type().id().toString().equals("minecraft:unregister"));
        check("minecraft:register: a name past 128 characters refused (Fabric's message)", throwsWith(
                () -> readBack(Basting.Register.REGISTER_CODEC, ("a:" + "b".repeat(130)).getBytes(StandardCharsets.US_ASCII)), "Channel identifier is too long"));
        check("c:version: a VarInt array, [1] is 01 01", java.util.Arrays.equals(written(raw(Basting.Version.CODEC), new Basting.Version(new int[] {1})), new byte[] {1, 1})
                && java.util.Arrays.equals(readBack(Basting.Version.CODEC, new byte[] {2, 1, 2}).versions(), new int[] {1, 2}));
        byte[] chans = written(raw(Basting.Channels.CODEC), new Basting.Channels(1, "play", Set.of(Identifier.parse("x:y"))));
        check("c:register: the version, the phase, then the channels counted (1, \"play\", [x:y])", java.util.Arrays.equals(chans,
                new byte[] {1, 4, 'p', 'l', 'a', 'y', 1, 3, 'x', ':', 'y'}) && readBack(Basting.Channels.CODEC, chans).channels().equals(Set.of(Identifier.parse("x:y"))));
        check("the handshake's ids are c:version and c:register; the ping 0xFAB71C", Basting.Version.TYPE.id().equals(version)
                && Basting.Channels.TYPE.id().equals(register) && Basting.PING == 16430876
                && Basting.codec(Identifier.withDefaultNamespace("register")) != null && Basting.codec(hello) == null);
        check("the highest version both speak, else -1", Basting.highestCommon(new int[] {3, 1, 2}, new int[] {1, 2}) == 2
                && Basting.highestCommon(new int[] {2}, new int[] {1}) == -1);

        // our server, a Fabric client on the other end (its moves are ClientConfigurationNetworkAddon's and ClientNetworkingImpl's)
        Set<Identifier> serverHears = Set.of(version, register, serializers);
        Heard toClient = new Heard();
        Basting.Host host = new Basting.Host();
        check("our server: first its configuration channels (sorted), then the ping; the configuration held back",
                host.starting(toClient, serverHears) && toClient.take().equals(List.of(new Basting.Register(true, List.of(register, version, serializers)), "ping fab71c")));
        check("our server: asked to configure again while it waits, it refuses (Fabric's IllegalStateException)",
                threw(() -> host.starting(toClient, serverHears)));
        host.received(new Basting.Register(true, List.of(register, version)), toClient);
        check("our server: the client's channels are its answer: the configuration goes on, once", toClient.take().equals(List.of("restart"))
                && !host.starting(toClient, serverHears) && host.canSend(version));
        host.ponged(toClient);
        check("our server: the pong after it changes nothing", toClient.take().isEmpty());
        check("our server: the handshake's tasks first, c:version then c:register", host.tasks().equals(List.of("c:version", "c:register")));
        host.begin("c:version", toClient, Set.of(hello));
        check("our server: c:version offers [1], and waits for the answer", toClient.take().equals(List.of(new Basting.Version(new int[] {1})))
                && !host.answered("c:version"));
        host.received(new Basting.Version(new int[] {1}), toClient);
        check("our server: the client's version answers it; 1 agreed", host.answered("c:version") && host.negotiated() == 1);
        host.begin("c:register", toClient, Set.of(hello));
        check("our server: c:register says the play channels it hears", toClient.take().equals(List.of(new Basting.Channels(1, "play", Set.of(hello))))
                && !host.answered("c:register"));
        host.received(new Basting.Channels(1, "play", Set.of(sync)), toClient);
        check("our server: the client's play channels kept for the game (what canSend asks there)", host.answered("c:register")
                && host.playChannels().equals(Set.of(sync)));
        check("our server: a c:register of another version refused (Fabric's message)", throwsWith(
                () -> host.received(new Basting.Channels(2, "play", Set.of()), toClient), "Negotiated common packet version: 1 but received packet with version: 2"));
        check("our server: a client speaking no version of ours refused (Fabric's message)", throwsWith(
                () -> new Basting.Host().received(new Basting.Version(new int[] {2}), toClient), "server does not support any requested versions from client"));
        check("our server: not one of the handshake's payloads, not ours", !host.received(new Swatches.Readable(Set.of()), toClient));

        // our server, the game's client (no channels to say): the pong lets it in, nothing more asked
        Basting.Host plain = new Basting.Host();
        plain.starting(toClient, serverHears);
        toClient.take();
        plain.ponged(toClient);
        check("the game's client: its pong lets the configuration go on, without the handshake's tasks",
                toClient.take().equals(List.of("restart")) && !plain.starting(toClient, serverHears) && plain.tasks().isEmpty());
        Basting.Host half = new Basting.Host();
        half.starting(toClient, serverHears);
        half.received(new Basting.Register(true, List.of(version)), toClient);
        check("a client hearing c:version but not c:register: only c:version (Fabric's nesting)", half.tasks().equals(List.of("c:version")));

        // our client, a Fabric server on the other end (its moves: ServerConfigurationNetworkAddon, CommonPacketsImpl)
        Set<Identifier> clientHears = Set.of(version, register);
        Heard toServer = new Heard();
        Basting.Guest guest = new Basting.Guest();
        guest.received(new Basting.Register(true, List.of(version, register, serializers)), toServer, clientHears, Set.of(sync));
        guest.received(new Basting.Register(true, List.of(hello)), toServer, clientHears, Set.of(sync));
        check("our client: the server's channels answered with ours, once", toServer.take().equals(List.of(new Basting.Register(true, List.of(register, version))))
                && guest.canSend(serializers) && guest.canSend(hello));
        check("our client: c:register before c:version refused (Fabric's message)", throwsWith(
                () -> guest.received(new Basting.Channels(1, "play", Set.of()), toServer, clientHears, Set.of(sync)), "Not yet negotiated common packet version"));
        guest.received(new Basting.Version(new int[] {1}), toServer, clientHears, Set.of(sync));
        check("our client: c:version answered with the highest both speak", toServer.take().equals(List.of(new Basting.Version(new int[] {1})))
                && guest.negotiated() == 1);
        guest.received(new Basting.Channels(1, "play", Set.of(hello)), toServer, clientHears, Set.of(sync));
        check("our client: the server's play channels kept, answered with ours", toServer.take().equals(List.of(new Basting.Channels(1, "play", Set.of(sync))))
                && guest.playChannels().equals(Set.of(hello)));
        guest.received(new Basting.Channels(1, "configuration", Set.of(Identifier.parse("x:y"))), toServer, clientHears, Set.of(sync));
        check("our client: configuration channels kept, answered with its own", toServer.take().equals(List.of(new Basting.Channels(1, "configuration", clientHears)))
                && guest.canSend(Identifier.parse("x:y")));
        guest.received(new Basting.Register(false, List.of(hello)), toServer, clientHears, Set.of(sync));
        check("our client: minecraft:unregister takes a channel away", !guest.canSend(hello) && toServer.take().isEmpty());
        check("our client: a server speaking no version of ours refused (Fabric's message)", throwsWith(() -> new Basting.Guest().received(
                new Basting.Version(new int[] {2}), toServer, clientHears, Set.of()), "Client does not support any requested versions from server"));

        // ours against ours: everything one says is the other's to read, in order, as the game's connection carries it
        Basting.Host h = new Basting.Host();
        Basting.Guest g = new Basting.Guest();
        final class Server implements Basting.Link {
            final List<Object> wire = new ArrayList<>();
            final java.util.ArrayDeque<String> tasks = new java.util.ArrayDeque<>();
            final Set<String> begun = new HashSet<>();
            int restarts;

            @Override
            public void send(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
                wire.add(payload);
            }

            @Override
            public void ping(int id) {
                wire.add("ping");
            }

            @Override
            public void restart() {
                restarts++;
                if (!h.starting(this, serverHears)) {
                    tasks.addAll(h.tasks());
                    next();
                }
            }

            /** The game's task queue: one task at a time, the next once the current one is answered. */
            void next() {
                while (!tasks.isEmpty() && h.answered(tasks.peek())) {
                    tasks.poll();
                }
                if (!tasks.isEmpty() && begun.add(tasks.peek())) {
                    h.begin(tasks.peek(), this, Set.of(hello));
                }
            }
        }
        Server server = new Server();
        h.starting(server, serverHears);
        for (int i = 0; i < server.wire.size(); i++) {
            Object m = server.wire.get(i);
            if (m.equals("ping")) {
                h.ponged(server);
                continue;
            }
            List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> replies = new ArrayList<>();
            g.received((net.minecraft.network.protocol.common.custom.CustomPacketPayload) m, replies::add, clientHears, Set.of(sync));
            for (var r : replies) {
                h.received(r, server);
                server.next();
            }
        }
        check("the sync goes as Fabric's asks: the client answers only a server that said it hears the serializers; the server sends only to a client that said it hears the sync",
                Swatches.answers(guest::canSend) && !Swatches.answers(new Basting.Guest()::canSend)
                        && Swatches.sends(host.playChannels()) && !Swatches.sends(plain.playChannels()));
        check("ours to ours: one configuration, 1 agreed, each side's play channels known to the other, the sync's answer allowed",
                !threw(() -> h.negotiated()) && !threw(() -> g.negotiated()) && server.restarts == 1 && h.negotiated() == 1 && g.negotiated() == 1 && h.answered("c:version") && h.answered("c:register")
                        && h.playChannels().equals(Set.of(sync)) && g.playChannels().equals(Set.of(hello)) && g.canSend(serializers));

        // in the game: minecraft:register adds to what a side heard (from the handshake too), minecraft:unregister takes away
        Set<Identifier> hears = new HashSet<>(Set.of(sync));
        Wire.heard(hears, new Basting.Register(true, List.of(hello)));
        boolean added = hears.equals(Set.of(sync, hello));
        Wire.heard(hears, new Basting.Register(false, List.of(sync)));
        check("in the game, minecraft:register adds to what was heard, minecraft:unregister takes away", added && hears.equals(Set.of(hello)));
    }

    private static boolean threw(Runnable r) {
        try {
            r.run();
            return false;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static BlockState wetFarmland() {
        return Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE, 7);
    }

    /** Public members of a class of ours, as Fabric's list writes them. */
    private static List<String> publicMembers(String internal) throws IOException {
        List<String> out = new ArrayList<>();
        ClassModel cm = ClassFile.of().parse(bytes(internal));
        for (MethodModel m : cm.methods()) {
            if (m.flags().has(AccessFlag.PUBLIC) && !m.flags().has(AccessFlag.SYNTHETIC) && !m.flags().has(AccessFlag.BRIDGE)) {
                out.add(internal + " " + (m.flags().has(AccessFlag.STATIC) ? "static " : "") + m.methodName().stringValue()
                        + m.methodType().stringValue());
            }
        }
        for (FieldModel f : cm.fields()) {
            if (f.flags().has(AccessFlag.PUBLIC)) {
                out.add(internal + " field " + f.fieldName().stringValue() + " " + f.fieldType().stringValue());
            }
        }
        return out;
    }

    /** Our public members of {@code list}'s classes against it: none invented, none missing, {@code n} in all. */
    static void conformance(String what, String list, int n) throws IOException {
        java.util.Set<String> fabric = new java.util.HashSet<>(list.strip().lines().map(String::strip).toList());
        java.util.Set<String> classes = new java.util.TreeSet<>();
        fabric.forEach(m -> classes.add(m.substring(0, m.indexOf(' '))));
        java.util.Set<String> ours = new java.util.HashSet<>();
        List<String> invented = new ArrayList<>();
        for (String c : classes) {
            for (String m : publicMembers(c)) {
                ours.add(m);
                if (!fabric.contains(m)) {
                    invented.add(m);
                }
            }
        }
        check(what + ": every public member is Fabric API's own, signature and all" + (invented.isEmpty() ? "" : ": " + invented),
                ours.size() >= Math.min(n, 30) && invented.isEmpty());
        List<String> missing = fabric.stream().filter(m -> !ours.contains(m)).sorted().toList();
        check(what + ": all of Fabric's is here" + (missing.isEmpty() ? "" : ": " + missing), missing.isEmpty());
        check(what + ": nothing more, nothing less (" + fabric.size() + " members)", ours.equals(fabric) && fabric.size() == n);
    }

    /** Fabric API's packet contexts (networking/v1/context), every member, as its jar lists them. */
    private static final String FABRIC_PACKET_CONTEXT = """
                net/fabricmc/fabric/api/networking/v1/context/PacketContext get(Lnet/fabricmc/fabric/api/networking/v1/context/PacketContext$ReadKey;)Ljava/lang/Object;
                net/fabricmc/fabric/api/networking/v1/context/PacketContext orElse(Lnet/fabricmc/fabric/api/networking/v1/context/PacketContext$ReadKey;Ljava/lang/Object;)Ljava/lang/Object;
                net/fabricmc/fabric/api/networking/v1/context/PacketContext orElseThrow(Lnet/fabricmc/fabric/api/networking/v1/context/PacketContext$ReadKey;)Ljava/lang/Object;
                net/fabricmc/fabric/api/networking/v1/context/PacketContext set(Lnet/fabricmc/fabric/api/networking/v1/context/PacketContext$Key;Ljava/lang/Object;)V
                net/fabricmc/fabric/api/networking/v1/context/PacketContext field CONNECTION Lnet/fabricmc/fabric/api/networking/v1/context/PacketContext$ReadKey;
                net/fabricmc/fabric/api/networking/v1/context/PacketContext field GAME_PROFILE Lnet/fabricmc/fabric/api/networking/v1/context/PacketContext$ReadKey;
                net/fabricmc/fabric/api/networking/v1/context/PacketContext field REGISTRY_ACCESS Lnet/fabricmc/fabric/api/networking/v1/context/PacketContext$ReadKey;
                net/fabricmc/fabric/api/networking/v1/context/PacketContext field SERVER_INSTANCE Lnet/fabricmc/fabric/api/networking/v1/context/PacketContext$ReadKey;
                net/fabricmc/fabric/api/networking/v1/context/PacketContext static get()Lnet/fabricmc/fabric/api/networking/v1/context/PacketContext;
                net/fabricmc/fabric/api/networking/v1/context/PacketContext static key(Lnet/minecraft/resources/Identifier;)Lnet/fabricmc/fabric/api/networking/v1/context/PacketContext$Key;
                net/fabricmc/fabric/api/networking/v1/context/PacketContext static orElseThrow()Lnet/fabricmc/fabric/api/networking/v1/context/PacketContext;
                net/fabricmc/fabric/api/networking/v1/context/PacketContext static runWithContext(Lnet/fabricmc/fabric/api/networking/v1/context/PacketContextProvider;Ljava/lang/Runnable;)V
                net/fabricmc/fabric/api/networking/v1/context/PacketContext static runWithoutContext(Ljava/lang/Runnable;)V
                net/fabricmc/fabric/api/networking/v1/context/PacketContext static supplyWithContext(Lnet/fabricmc/fabric/api/networking/v1/context/PacketContextProvider;Ljava/util/function/Supplier;)Ljava/lang/Object;
                net/fabricmc/fabric/api/networking/v1/context/PacketContext static supplyWithoutContext(Ljava/util/function/Supplier;)Ljava/lang/Object;
                net/fabricmc/fabric/api/networking/v1/context/PacketContextProvider getPacketContext()Lnet/fabricmc/fabric/api/networking/v1/context/PacketContext;
                """;

    /** Fabric API's EventResult (api-base), every member. */
    private static final String FABRIC_EVENT_RESULT = """
                net/fabricmc/fabric/api/util/EventResult allowAction()Z
                net/fabricmc/fabric/api/util/EventResult allowAction(Z)Z
                net/fabricmc/fabric/api/util/EventResult getSerializedName()Ljava/lang/String;
                net/fabricmc/fabric/api/util/EventResult field ALLOW Lnet/fabricmc/fabric/api/util/EventResult;
                net/fabricmc/fabric/api/util/EventResult field CODEC Lcom/mojang/serialization/Codec;
                net/fabricmc/fabric/api/util/EventResult field DENY Lnet/fabricmc/fabric/api/util/EventResult;
                net/fabricmc/fabric/api/util/EventResult field PASS Lnet/fabricmc/fabric/api/util/EventResult;
                net/fabricmc/fabric/api/util/EventResult static valueOf(Ljava/lang/String;)Lnet/fabricmc/fabric/api/util/EventResult;
                net/fabricmc/fabric/api/util/EventResult static values()[Lnet/fabricmc/fabric/api/util/EventResult;
                """;

    // --- the item module, convention tags, packet contexts (since 0.16) ---------------------------

    private static net.minecraft.resources.Identifier id(String s) {
        return net.minecraft.resources.Identifier.parse(s);
    }

    /** A holder of a key alone, a mod's (not bound to a value): what a stack names its maker by. */
    private static <T> net.minecraft.core.Holder.Reference<T> standAlone(
            net.minecraft.resources.ResourceKey<? extends net.minecraft.core.Registry<T>> registry, String key) {
        return net.minecraft.core.Holder.Reference.createStandAlone(new net.minecraft.core.HolderOwner<T>() {
        }, net.minecraft.resources.ResourceKey.create(registry, id(key)));
    }

    /**
     * Fabric API's item module, as far as it goes without a running game: the faces' defaults
     * (creator namespace, enchanting, remainders), ALLOW_ENCHANTING's say, the component builder
     * read back, the properties' extras carried to an item, the tooltip registry's order, and
     * enchantments changed as they load. Where the game calls them is the bench's to see.
     */
    private static void items() throws IOException {
        conformance("EventResult", FABRIC_EVENT_RESULT, 9);
        check("EventResult: allow and pass let the action go, deny stops it; with a default, pass gives the default",
                EventResult.ALLOW.allowAction() && EventResult.PASS.allowAction() && !EventResult.DENY.allowAction()
                        && EventResult.ALLOW.allowAction(false) && !EventResult.DENY.allowAction(true)
                        && EventResult.PASS.allowAction(true) && !EventResult.PASS.allowAction(false)
                        && EventResult.PASS.getSerializedName().equals("pass"));
        check("EnchantmentSource: the older name of ResourceSource, back and forth, built-in as Fabric's",
                java.util.Arrays.stream(net.fabricmc.fabric.api.item.v1.EnchantmentSource.values()).allMatch(e ->
                        net.fabricmc.fabric.api.item.v1.EnchantmentSource.fromResourceSource(e.toResourceSource()) == e
                                && e.isBuiltin() == e.toResourceSource().isBuiltIn())
                        && net.fabricmc.fabric.api.item.v1.EnchantmentSource.DATA_PACK.toResourceSource()
                        == net.fabricmc.fabric.api.item.v1.ResourceSource.DATA_PACK);

        var potions = net.minecraft.core.registries.Registries.POTION;
        var brew = SelfTest.<net.minecraft.world.item.alchemy.Potion>standAlone(potions, "testmod:brew");
        var zap = SelfTest.<net.minecraft.world.item.enchantment.Enchantment>standAlone(net.minecraft.core.registries.Registries.ENCHANTMENT, "testmod:zap");
        var other = SelfTest.<net.minecraft.world.item.enchantment.Enchantment>standAlone(net.minecraft.core.registries.Registries.ENCHANTMENT, "othermod:bolt");
        java.util.function.Function<net.minecraft.world.item.ItemStack, String> maker = st -> Trims.Faces.creatorNamespace(st.getItem(), st);
        ItemStack potion = new ItemStack(Items.POTION);
        potion.set(net.minecraft.core.component.DataComponents.POTION_CONTENTS, new net.minecraft.world.item.alchemy.PotionContents(brew));
        ItemStack arrow = new ItemStack(Items.TIPPED_ARROW);
        arrow.set(net.minecraft.core.component.DataComponents.POTION_CONTENTS, new net.minecraft.world.item.alchemy.PotionContents(brew));
        ItemStack splash = new ItemStack(Items.SPLASH_POTION);
        splash.set(net.minecraft.core.component.DataComponents.POTION_CONTENTS, new net.minecraft.world.item.alchemy.PotionContents(brew));
        ItemStack plainPotion = new ItemStack(Items.POTION);
        plainPotion.set(net.minecraft.core.component.DataComponents.POTION_CONTENTS, net.minecraft.world.item.alchemy.PotionContents.EMPTY);
        var one = new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        one.set(zap, 1);
        var two = new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        two.set(zap, 1);
        two.set(other, 2);
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        book.set(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS, one.toImmutable());
        ItemStack books = new ItemStack(Items.ENCHANTED_BOOK);
        books.set(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS, two.toImmutable());
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS, one.toImmutable());
        check("creator namespace: an item's own; a potion's, tipped arrow's or thrown potion's, its potion's",
                maker.apply(new ItemStack(Items.DIRT)).equals("minecraft") && maker.apply(potion).equals("testmod")
                        && maker.apply(arrow).equals("testmod") && maker.apply(splash).equals("testmod")
                        && maker.apply(plainPotion).equals("minecraft"));
        check("creator namespace: an enchanted book with one enchantment, that one's; with two, the book's; an enchanted sword, the sword's",
                maker.apply(book).equals("testmod") && maker.apply(books).equals("minecraft") && maker.apply(sword).equals("minecraft"));

        var swordOnly = net.minecraft.core.HolderSet.direct(BuiltInRegistries.ITEM.wrapAsHolder(Items.DIAMOND_SWORD));
        var blades = net.minecraft.core.HolderSet.direct(BuiltInRegistries.ITEM.wrapAsHolder(Items.DIAMOND_SWORD), BuiltInRegistries.ITEM.wrapAsHolder(Items.DIAMOND_AXE));
        var edge = net.minecraft.core.Holder.direct(net.minecraft.world.item.enchantment.Enchantment.enchantment(
                net.minecraft.world.item.enchantment.Enchantment.definition(blades, swordOnly, 10, 5,
                        net.minecraft.world.item.enchantment.Enchantment.constantCost(1), net.minecraft.world.item.enchantment.Enchantment.constantCost(30),
                        1, net.minecraft.world.entity.EquipmentSlotGroup.MAINHAND)).build(id("testmod:edge")));
        var acceptable = net.fabricmc.fabric.api.item.v1.EnchantingContext.ACCEPTABLE;
        var primary = net.fabricmc.fabric.api.item.v1.EnchantingContext.PRIMARY;
        ItemStack axe = new ItemStack(Items.DIAMOND_AXE);
        ItemStack stick = new ItemStack(Items.STICK);
        ItemStack bare = new ItemStack(Items.DIAMOND_SWORD);
        check("enchanting by default: at a table only the primary items, elsewhere any it goes on (the game's two questions)",
                Trims.Faces.stackEnchantable(bare, edge, primary) && Trims.Faces.stackEnchantable(bare, edge, acceptable)
                        && !Trims.Faces.stackEnchantable(axe, edge, primary) && Trims.Faces.stackEnchantable(axe, edge, acceptable)
                        && !Trims.Faces.stackEnchantable(stick, edge, acceptable));
        net.fabricmc.fabric.api.item.v1.EnchantmentEvents.ALLOW_ENCHANTING.register((h, st, c) ->
                h != edge ? net.fabricmc.fabric.api.util.TriState.DEFAULT
                        : st.is(Items.STICK) ? net.fabricmc.fabric.api.util.TriState.TRUE
                        : st.is(Items.DIAMOND_AXE) ? net.fabricmc.fabric.api.util.TriState.FALSE : net.fabricmc.fabric.api.util.TriState.DEFAULT);
        List<String> asked = new ArrayList<>();
        net.fabricmc.fabric.api.item.v1.EnchantmentEvents.ALLOW_ENCHANTING.register((h, st, c) -> {
            asked.add(c.name());
            return net.fabricmc.fabric.api.util.TriState.FALSE;
        });
        check("ALLOW_ENCHANTING: the first listener with a say decides (a stick takes it, an axe doesn't), the next isn't asked",
                Trims.Faces.stackEnchantable(stick, edge, acceptable) && !Trims.Faces.stackEnchantable(axe, edge, acceptable) && asked.isEmpty());
        check("ALLOW_ENCHANTING: with no say from the first, the next one's (here no), then the item's",
                !Trims.Faces.stackEnchantable(bare, edge, primary) && asked.equals(List.of("PRIMARY")));
        check("crafting remainder by default: the item's own (milk leaves its bucket, dirt nothing)",
                Trims.Faces.remainder(Items.MILK_BUCKET, new ItemStack(Items.MILK_BUCKET)).create().is(Items.BUCKET)
                        && Trims.Faces.remainder(Items.DIRT, new ItemStack(Items.DIRT)) == null);
        check("the game asked: a stack without the face is answered as Fabric's defaults answer",
                Boolean.TRUE.equals(Trims.Asked.enchantable(stick, edge, false))
                        && ((net.minecraft.world.item.ItemStackTemplate) Trims.Asked.remainder(new ItemStack(Items.MILK_BUCKET))).create().is(Items.BUCKET));

        // the component builder, read back
        var builder = net.minecraft.core.component.DataComponentMap.builder();
        var maxStack = net.minecraft.core.component.DataComponents.MAX_STACK_SIZE;
        boolean before = Trims.Built.contains(builder, maxStack) || Trims.Built.get(builder, maxStack) != null;
        int made = Trims.Built.getOrCreate(builder, maxStack, () -> 16);
        int kept = Trims.Built.getOrCreate(builder, maxStack, () -> 32);
        int dflt = Trims.Built.getOrDefault(builder, net.minecraft.core.component.DataComponents.MAX_DAMAGE, 7);
        check("component builder: contains and get see what's set; getOrCreate sets once, getOrDefault too",
                !before && made == 16 && kept == 16 && dflt == 7 && Trims.Built.contains(builder, maxStack)
                        && Trims.Built.get(builder, net.minecraft.core.component.DataComponents.MAX_DAMAGE) == 7);
        check("component builder: no null values (Fabric's words)",
                throwsWith(() -> Trims.Built.getOrDefault(builder, net.minecraft.core.component.DataComponents.DAMAGE, null),
                        "Cannot insert null values to component map builder")
                        && throwsWith(() -> Trims.Built.getOrCreate(builder, net.minecraft.core.component.DataComponents.DAMAGE, () -> null),
                        "Cannot insert null values to component map builder")
                        && !Trims.Built.contains(builder, net.minecraft.core.component.DataComponents.DAMAGE));
        var recipes = net.minecraft.core.component.DataComponents.RECIPES;
        builder.set(recipes, List.of());
        var list = Trims.Built.getOrEmpty(builder, recipes);
        list.add(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, id("testmod:cake")));
        check("component builder: getOrEmpty gives the list set (a copy, mutable, set back) or a new one",
                Trims.Built.get(builder, recipes) == list && builder.build().get(recipes).size() == 1);

        // what an item's properties carry to it
        net.minecraft.world.item.Item.Properties props = new net.minecraft.world.item.Item.Properties();
        net.fabricmc.fabric.api.item.v1.CustomDamageHandler handler = (st, amount, entity, slot, broke) -> amount * 2;
        Trims.Made.equipmentSlot(props, (entity, st) -> net.minecraft.world.entity.EquipmentSlot.HEAD);
        Trims.Made.customDamage(props, handler);
        Trims.Made.made(props, Items.CARVED_PUMPKIN);
        check("properties' extras: an item made with them has its slot and its damage handler, both; another item neither",
                Trims.Made.slot(null, new ItemStack(Items.CARVED_PUMPKIN)) == net.minecraft.world.entity.EquipmentSlot.HEAD
                        && Trims.Made.damage(new ItemStack(Items.CARVED_PUMPKIN)) == handler
                        && Trims.Made.slot(null, new ItemStack(Items.DIRT)) == null && Trims.Made.damage(new ItemStack(Items.DIRT)) == null);
        var hatKey = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, id("testmod:hat"));
        net.minecraft.world.item.Item.Properties named = new net.minecraft.world.item.Item.Properties().setId(hatKey);
        Trims.Made.modelId(named, id("testmod:item/top_hat"));
        Object init = readField(named, "componentInitializer");
        check("properties: itemId is the id set, modelId the model, modifyComponents chains a pass after the item's",
                Trims.Made.itemId(named) == hatKey && Trims.Made.itemId(new net.minecraft.world.item.Item.Properties()) == null
                        && id("testmod:item/top_hat").equals(((net.minecraft.resources.DependantName<?, ?>) readField(named, "model")).get(null))
                        && Trims.Made.modifyComponents(named, (b, r, k) -> b.set(maxStack, 1)) == named && readField(named, "componentInitializer") != init);

        // the tooltip registry's order
        List<net.minecraft.core.component.DataComponentType<?>> order = Trims.Tooltips.order();
        check("tooltip order: read from the game's ItemStack.addDetailsToTooltip, each component once, the attributes among them ("
                        + order.size() + ", first " + net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(order.get(0)) + ")",
                order.size() > 20 && new HashSet<>(order).size() == order.size()
                        && order.contains(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS)
                        && order.indexOf(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS)
                        < order.indexOf(net.minecraft.core.component.DataComponents.UNBREAKABLE));
        tooltipOrder(order);

        // enchantments changed as they load
        var world = net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
        var sharpness = world.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS);
        net.minecraft.world.item.enchantment.Enchantment was = sharpness.value();
        var damage = net.minecraft.world.item.enchantment.EnchantmentEffectComponents.DAMAGE;
        List<String> heard = new ArrayList<>();
        net.fabricmc.fabric.api.item.v1.EnchantmentEvents.MODIFY.register((key, b, source) -> {
            heard.add("modify " + key.identifier() + " " + source);
            if (key.equals(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS)) {
                b.withEffect(damage, new net.minecraft.world.item.enchantment.effects.AddValue(
                        net.minecraft.world.item.enchantment.LevelBasedValue.constant(1)));
                Trims.Enchanting.touched(b);         // what the hook on the builder's methods does in a game
            }
        });
        net.fabricmc.fabric.api.item.v1.EnchantmentEvents.MODIFY_WITH_LOOKUP.register((key, b, source, lookup) ->
                heard.add("lookup " + key.identifier() + " " + (lookup == world)));
        var changed = Trims.Enchanting.modify(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS, was,
                net.fabricmc.fabric.api.item.v1.ResourceSource.VANILLA, world);
        var same = Trims.Enchanting.modify(net.minecraft.world.item.enchantment.Enchantments.SMITE,
                world.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SMITE).value(),
                net.fabricmc.fabric.api.item.v1.ResourceSource.DATA_PACK, world);
        check("enchantments: MODIFY then MODIFY_WITH_LOOKUP, each loaded enchantment with its source and the loader's lookup",
                heard.equals(List.of("modify minecraft:sharpness VANILLA", "lookup minecraft:sharpness true",
                        "modify minecraft:smite DATA_PACK", "lookup minecraft:smite true")));
        check("enchantments: one a listener changed is new, the game's with the change (one more damage effect), the rest as it was",
                changed != null && changed != was && changed.description().equals(was.description())
                        && changed.definition().equals(was.definition()) && changed.exclusiveSet().equals(was.exclusiveSet())
                        && changed.effects().get(damage).size() == was.effects().get(damage).size() + 1
                        && changed.effects().size() == was.effects().size());
        check("enchantments: one nobody changed stays the very one loaded", same == null);
    }

    /** The registry's order, the game's tooltip walked as the hooks see it: first, before and after the game's, nested, last. */
    private static void tooltipOrder(List<net.minecraft.core.component.DataComponentType<?>> order) {
        var unbreakable = net.minecraft.core.component.DataComponents.UNBREAKABLE;
        var rarity = net.minecraft.core.component.DataComponents.RARITY;
        ItemStack stack = new ItemStack(Items.DIAMOND_SWORD);
        stack.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 1);
        stack.set(net.minecraft.core.component.DataComponents.MAX_DAMAGE, 100);
        stack.set(net.minecraft.core.component.DataComponents.DAMAGE, 3);
        stack.set(net.minecraft.core.component.DataComponents.REPAIR_COST, 2);
        stack.set(rarity, net.minecraft.world.item.Rarity.EPIC);
        List<String> lines = new ArrayList<>();
        java.util.function.Function<String, TooltipProvider.Getter<Object>> says = word -> v -> (ctx, out, flag, getter) ->
                out.accept(net.minecraft.network.chat.Component.literal(word));
        Trims.Tooltips.first(net.minecraft.core.component.DataComponents.MAX_DAMAGE, cast(says.apply("first")));
        Trims.Tooltips.before(unbreakable, net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, cast(says.apply("before")));
        Trims.Tooltips.after(unbreakable, rarity, cast(says.apply("after")));
        Trims.Tooltips.after(rarity, net.minecraft.core.component.DataComponents.DAMAGE, cast(says.apply("after-after")));
        Trims.Tooltips.last(net.minecraft.core.component.DataComponents.REPAIR_COST, cast(says.apply("last")));
        java.util.function.Consumer<net.minecraft.network.chat.Component> out = c -> lines.add(c.getString());
        var ctx = net.minecraft.world.item.Item.TooltipContext.EMPTY;
        var display = net.minecraft.world.item.component.TooltipDisplay.DEFAULT;
        var flag = net.minecraft.world.item.TooltipFlag.NORMAL;
        Trims.Tooltips.begin();
        for (var type : order) {
            Trims.Tooltips.reach(stack, type, ctx, display, out, flag);
            if (type == unbreakable) {
                lines.add("UNBREAKABLE");
            }
        }
        Trims.Tooltips.reach(stack, null, ctx, display, out, flag);
        Trims.Tooltips.reach(stack, null, ctx, display, out, flag);
        Trims.Tooltips.end();
        check("tooltip registry: first, then before the game's line, after it (and what's after that), last, once each: " + lines,
                lines.equals(List.of("first", "before", "UNBREAKABLE", "after", "after-after", "last")));
        List<String> none = new ArrayList<>();
        Trims.Tooltips.reach(stack, unbreakable, ctx, display, (java.util.function.Consumer<net.minecraft.network.chat.Component>) c -> none.add(c.getString()), flag);
        check("tooltip registry: outside a tooltip being made, nothing", none.isEmpty());
    }

    @SuppressWarnings("unchecked")
    private static <T> TooltipProvider.Getter<T> cast(TooltipProvider.Getter<Object> g) {
        return (TooltipProvider.Getter<T>) (Object) g;
    }

    private static Object readField(Object o, String name) {
        try {
            java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Fabric API's convention tags: the keys, how they're named, and the names and contents Embroidery's jar brings. */
    private static void tags() throws IOException {
        // a mod that depends on all of Fabric API, or on the convention tags module, has the tags' data as under Fabric
        // (Veinminer's "#c:ores" is in its config, not its classes); one on other modules only doesn't (since 1.46)
        java.util.function.Function<String, Boolean> wants = depends -> {
            try {
                java.nio.file.Path jar = java.nio.file.Files.createTempFile("convention", ".jar");
                try (var out = new java.util.jar.JarOutputStream(java.nio.file.Files.newOutputStream(jar))) {
                    out.putNextEntry(new java.util.jar.JarEntry("fabric.mod.json"));
                    out.write(("{\"schemaVersion\": 1, \"id\": \"m\", \"depends\": {" + depends + "}, \"suggests\": {\"fabric-api\": \"*\"}}").getBytes());
                }
                boolean w = Embroidery.wantsConventionTags(jar);
                java.nio.file.Files.delete(jar);
                return w;
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        };
        check("convention tags: a mod depending on fabric-api or fabric-convention-tags-v2 has them, one on other modules (or suggesting it) doesn't",
                wants.apply("\"minecraft\": \"~26.4\", \"fabric-api\": \"*\"") && wants.apply("\"fabric-convention-tags-v2\": \">=2\"")
                        && !wants.apply("\"fabric-api-base\": \"*\", \"fabric-networking-api-v1\": \"*\""));
        var bosses = net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags.BOSSES;
        check("convention tags: c:bosses, of entity types", bosses.location().equals(id("c:bosses"))
                && bosses.registry().equals(net.minecraft.core.registries.Registries.ENTITY_TYPE));
        check("convention tags: a block-and-item tag's halves are the block and item tags",
                net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags.STONES
                        == net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockItemTags.STONES.block()
                        && net.fabricmc.fabric.api.tag.convention.v2.ConventionalItemTags.STONES
                        == net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockItemTags.STONES.item()
                        && net.fabricmc.fabric.api.tag.convention.v2.ConventionalItemTags.COLOR_DYED.white()
                        == net.fabricmc.fabric.api.tag.convention.v2.ConventionalItemTags.WHITE_DYED
                        && net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockItemTags.SKULLS.item().equals(net.minecraft.tags.ItemTags.SKULLS));
        check("tag names: tag.<registry>.<namespace>.<path>, the game's registries without their namespace, slashes as dots",
                Trims.Faces.translationKey(net.fabricmc.fabric.api.tag.convention.v2.ConventionalItemTags.INGOTS).equals("tag.item.c.ingots")
                        && Trims.Faces.translationKey(net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags.IS_OCEAN).equals("tag.worldgen.biome.c.is_ocean")
                        && Trims.Faces.translationKey(net.minecraft.tags.TagKey.create(net.minecraft.resources.ResourceKey.createRegistryKey(id("testmod:gadget")),
                        id("c:a/b"))).equals("tag.testmod.gadget.c.a.b"));
        String lang = resource("assets/fabric-convention-tags-v2/lang/en_us.json");
        List<String> untranslated = new ArrayList<>();
        int keys = 0;
        for (Class<?> c : List.of(net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags.class,
                net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags.class,
                net.fabricmc.fabric.api.tag.convention.v2.ConventionalEnchantmentTags.class,
                net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags.class,
                net.fabricmc.fabric.api.tag.convention.v2.ConventionalFluidTags.class,
                net.fabricmc.fabric.api.tag.convention.v2.ConventionalItemTags.class,
                net.fabricmc.fabric.api.tag.convention.v2.ConventionalPotionTags.class,
                net.fabricmc.fabric.api.tag.convention.v2.ConventionalStructureTags.class)) {
            for (java.lang.reflect.Field f : c.getFields()) {
                if (f.getType() == net.minecraft.tags.TagKey.class) {
                    try {
                        String key = Trims.Faces.translationKey((net.minecraft.tags.TagKey<?>) f.get(null));
                        keys++;
                        if (!lang.contains("\"" + key + "\"")) {
                            untranslated.add(key);
                        }
                    } catch (IllegalAccessException e) {
                        throw new IllegalStateException(e);
                    }
                }
            }
        }
        // Fabric API's own English leaves out the two dyeable block tags: Embroidery's is Fabric's
        check("tag names: Embroidery's jar names every convention tag in English but the two Fabric's doesn't either (" + keys + " tags)"
                + ": " + untranslated, keys > 400 && untranslated.equals(List.of("tag.block.c.dyeable.simple", "tag.block.c.dyeable.dynamic")));
        check("convention tags: their contents come along (c:bosses has the wither and the ender dragon)",
                resource("data/c/tags/entity_type/bosses.json").contains("minecraft:wither")
                        && resource("data/c/tags/entity_type/bosses.json").contains("minecraft:ender_dragon"));
        // Fabric API's data is for one game version: what it names of the game's may be missing from another (26.3 has no
        // ice caves, and a biome tag naming one stops every world loading), so Embroidery's names it as optional
        List<String> required = new ArrayList<>();
        int entries = 0;
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(java.nio.file.Path.of(
                SelfTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toFile())) {
            for (var e : java.util.Collections.list(z.entries())) {
                if (e.getName().startsWith("data/c/tags/") && e.getName().endsWith(".json")) {
                    String json;
                    try (InputStream in = z.getInputStream(e)) {
                        json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    }
                    var values = com.google.gson.JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("values");
                    for (var v : values) {
                        String id = v.isJsonPrimitive() ? v.getAsString() : v.getAsJsonObject().get("id").getAsString();
                        boolean optional = v.isJsonObject() && v.getAsJsonObject().has("required") && !v.getAsJsonObject().get("required").getAsBoolean();
                        entries++;
                        if (!optional && !id.startsWith("#c:")) {
                            required.add(e.getName() + ": " + id);
                        }
                    }
                }
            }
        } catch (java.net.URISyntaxException e) {
            throw new IOException(e);
        }
        check("convention tags' data: every entry but Embroidery's own c: tags is optional, so another game version loads it ("
                + entries + " entries)" + (required.isEmpty() ? "" : ": " + required.subList(0, Math.min(5, required.size()))),
                entries > 2000 && required.isEmpty());
        check("TagUtil: the namespaces; an entry of a registry asked of a tag not yet bound isn't in it",
                net.fabricmc.fabric.api.tag.convention.v2.TagUtil.C_TAG_NAMESPACE.equals("c")
                        && net.fabricmc.fabric.api.tag.convention.v2.TagUtil.FABRIC_TAG_NAMESPACE.equals("fabric")
                        && !net.fabricmc.fabric.api.tag.convention.v2.TagUtil.isIn(bosses, net.minecraft.world.entity.EntityTypes.WITHER));
    }

    /** A thing holding a connection, as the game's listeners do, and one holding that, as a player holds its listener. */
    private record Holds(net.minecraft.network.Connection connection) {
    }

    private record HoldsHolder(Holds connection) {
    }

    /** Fabric API's packet contexts: one per connection, what it holds, and the one in scope. */
    private static void packetContexts() throws IOException {
        conformance("packet contexts", FABRIC_PACKET_CONTEXT, 16);
        var pc = net.fabricmc.fabric.api.networking.v1.context.PacketContext.class;
        net.minecraft.network.Connection connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        var context = Contexts.of(connection);
        var profile = net.fabricmc.fabric.api.networking.v1.context.PacketContext.GAME_PROFILE;
        check("packet context: one per connection, the same from its listener and its player, holding the connection from the start",
                context == Contexts.of(connection) && context == Contexts.of(new Holds(connection))
                        && context == Contexts.of(new HoldsHolder(new Holds(connection)))
                        && context.get(net.fabricmc.fabric.api.networking.v1.context.PacketContext.CONNECTION) == connection
                        && Contexts.of(new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.CLIENTBOUND)) != context);
        check("packet context: anything else has none (Fabric's words)", throwsWith(() -> Contexts.of("a string"), "Implemented via mixin"));
        com.mojang.authlib.GameProfile me = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Tester");
        boolean missing = throwsWith(() -> context.orElseThrow(profile), "Packet Context is missing the 'fabric:game_profile' value!");
        Contexts.profile(new Holds(connection), me);
        var mine = net.fabricmc.fabric.api.networking.v1.context.PacketContext.<String>key(id("testmod:note"));
        context.set(mine, "hello");
        boolean set = context.get(mine).equals("hello") && context.orElseThrow(profile) == me;
        context.set(mine, null);
        check("packet context: a value set is there, null removes it, orElse and orElseThrow as Fabric's",
                missing && set && context.get(mine) == null && context.orElse(mine, "x").equals("x")
                        && mine.toString().equals("PacketContext.Key[testmod:note]"));
        net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider provider = new net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider() {
            @Override
            public net.fabricmc.fabric.api.networking.v1.context.PacketContext getPacketContext() {
                return context;
            }
        };
        List<Object> seen = new ArrayList<>();
        boolean unset = net.fabricmc.fabric.api.networking.v1.context.PacketContext.get() == null
                && throwsWith(net.fabricmc.fabric.api.networking.v1.context.PacketContext::orElseThrow, "PacketContext is required, but it wasn't set up!");
        net.fabricmc.fabric.api.networking.v1.context.PacketContext.runWithContext(provider, () -> {
            seen.add(net.fabricmc.fabric.api.networking.v1.context.PacketContext.get());
            seen.add(net.fabricmc.fabric.api.networking.v1.context.PacketContext.orElseThrow());
            net.fabricmc.fabric.api.networking.v1.context.PacketContext.runWithoutContext(() -> {
                seen.add(String.valueOf(net.fabricmc.fabric.api.networking.v1.context.PacketContext.get()));
                seen.add(throwsWith(net.fabricmc.fabric.api.networking.v1.context.PacketContext::orElseThrow, "PacketContext is required, but it was disabled!"));
            });
            seen.add(net.fabricmc.fabric.api.networking.v1.context.PacketContext.supplyWithoutContext(
                    () -> String.valueOf(net.fabricmc.fabric.api.networking.v1.context.PacketContext.get())));
        });
        check("packet context: in scope while running with it, hidden without, none outside",
                unset && seen.equals(List.of(context, context, "null", true, "null"))
                        && net.fabricmc.fabric.api.networking.v1.context.PacketContext.supplyWithContext(provider,
                        net.fabricmc.fabric.api.networking.v1.context.PacketContext::get) == context
                        && net.fabricmc.fabric.api.networking.v1.context.PacketContext.supplyWithoutContext(() -> "x").equals("x")
                        && net.fabricmc.fabric.api.networking.v1.context.PacketContext.get() == null);
        io.netty.channel.embedded.EmbeddedChannel channel = new io.netty.channel.embedded.EmbeddedChannel();
        io.netty.channel.ChannelHandlerContext[] handler = new io.netty.channel.ChannelHandlerContext[1];
        channel.pipeline().addLast("packet_handler", connection);
        channel.pipeline().addFirst("decoder", new io.netty.channel.ChannelInboundHandlerAdapter() {
            @Override
            public void handlerAdded(io.netty.channel.ChannelHandlerContext ctx) {
                handler[0] = ctx;
            }
        });
        Object[] during = new Object[1];
        Contexts.scoped(handler[0], () -> during[0] = net.fabricmc.fabric.api.networking.v1.context.PacketContext.get());
        channel.close();
        check("packet context: a packet coded on a connection's pipeline has the connection's context in scope", during[0] == context);
        check("packet context: the play contexts' packetContext is the player's connection's (a default, as Fabric's)",
                hasDefault(net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.Context.class, "packetContext")
                        && hasDefault(net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.Context.class, "packetContext")
                        && pc.isInterface());
    }

    private static boolean hasDefault(Class<?> c, String name) {
        try {
            return c.getMethod(name).isDefault();
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

    /** Fabric API's members, per module, of every module Embroidery stands in for (written by the bench's apireference.py). */
    private static final String REFERENCE = "test-fixtures/fabric-api-members.txt";

    /** The modules Embroidery stands in for whole: each of their members is here. */
    private static final Set<String> WHOLE = Set.of("fabric-lifecycle-events-v1", "fabric-events-interaction-v0",
            "fabric-api-lookup-api-v1", "fabric-transfer-api-v1", "fabric-message-api-v1",
            "fabric-rendering-fluids-v1", "fabric-item-api-v1", "fabric-convention-tags-v2", "fabric-screen-api-v1",
            "fabric-permission-api-v1", "fabric-data-attachment-api-v1", "fabric-creative-tab-api-v1", "fabric-menu-api-v1",
            "fabric-loot-api-v3");

    /** Public classes, or members, of ours under Fabric's api packages that Fabric API doesn't have, and why. */
    private static final Map<String, String> NOT_FABRICS = Map.of(
            "net/fabricmc/fabric/api/client/renderer/v1/model/MeshQuadCollection getQuads(Lnet/minecraft/core/Direction;)Ljava/util/List;",
            "the game's QuadCollection's, overridden: Fabric's gives the game empty lists (its quads go only through the mesh),"
                    + " ours bakes the mesh's quads for whoever asks the game's way",
            "net/fabricmc/fabric/api/client/renderer/v1/model/MeshQuadCollection getAll()Ljava/util/List;",
            "the same");

    /**
     * Every public class of ours under {@code net/fabricmc/fabric/api/}, as the jar has it for the
     * game Fabric API's reference is for (that version's baked variant, if there is one): each is
     * Fabric API's, and each public or protected member of it is too, with its descriptor and
     * static or not. Then how much of each module is here.
     */
    private static void fabricApi() throws IOException {
        java.nio.file.Path ref = java.nio.file.Path.of(System.getProperty("embroidery.reference", REFERENCE));
        if (!java.nio.file.Files.isRegularFile(ref)) {
            check("Fabric API's reference is at " + ref.toAbsolutePath() + " (run from the repository, or -Dembroidery.reference=...)", false);
            return;
        }
        Map<String, String> moduleOf = new java.util.HashMap<>();
        Map<String, List<String>> modules = new java.util.TreeMap<>();
        Set<String> fabric = new HashSet<>();
        Set<String> fabricClasses = new HashSet<>();
        String version = null;
        String module = null;
        for (String l : java.nio.file.Files.readAllLines(ref)) {
            if (l.startsWith("#") || l.isBlank()) {
                continue;
            }
            if (l.startsWith("== ")) {
                module = l.split(" ")[1];
                version = l.substring(l.indexOf("(Fabric API ") + 12, l.length() - 1);
                modules.put(module, new ArrayList<>());
                continue;
            }
            String c = l.substring(0, l.indexOf(' '));
            moduleOf.put(c, module);
            if (l.endsWith(" class")) {
                fabricClasses.add(c);
            } else {
                fabric.add(l);
                modules.get(module).add(l);
            }
        }
        check("Fabric API " + version + "'s reference read: " + modules.size() + " modules, " + fabricClasses.size()
                + " classes, " + fabric.size() + " members", version != null && !fabric.isEmpty());

        // ours, from the jar this class came from: the variant baked for Fabric API's game, if any
        java.nio.file.Path jar;
        try {
            jar = java.nio.file.Path.of(SelfTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (java.net.URISyntaxException e) {
            throw new IOException(e);
        }
        String game = version.substring(version.indexOf('+') + 1);
        String api = "net/fabricmc/fabric/api/";
        Map<String, byte[]> classes = new java.util.TreeMap<>();
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(jar.toFile())) {
            for (String prefix : List.of("META-INF/miracle/baked/" + game + "/", "")) {
                for (var e : java.util.Collections.list(z.entries())) {
                    String n = e.getName();
                    if (n.startsWith(prefix + api) && n.endsWith(".class") && !n.endsWith("package-info.class")) {
                        try (InputStream in = z.getInputStream(e)) {
                            classes.put(n.substring(prefix.length(), n.length() - 6), in.readAllBytes());
                        }
                    }
                }
                if (!classes.isEmpty()) {
                    break;
                }
            }
        }
        Set<String> ours = new HashSet<>();
        List<String> foreign = new ArrayList<>();
        List<String> invented = new ArrayList<>();
        int publicClasses = 0;
        for (var e : classes.entrySet()) {
            ClassModel cm = ClassFile.of().parse(e.getValue());
            if (!cm.flags().has(AccessFlag.PUBLIC)) {
                continue;
            }
            publicClasses++;
            String c = e.getKey();
            if (!fabricClasses.contains(c)) {
                if (!NOT_FABRICS.containsKey(c)) {
                    foreign.add(c);
                }
                continue;
            }
            for (String m : visibleMembers(c, cm)) {
                ours.add(m);
                if (!fabric.contains(m) && !NOT_FABRICS.containsKey(m)) {
                    invented.add(m);
                }
            }
        }
        check("every public class of ours under " + api + " is Fabric API's (" + publicClasses + " classes, "
                + NOT_FABRICS.size() + " classes or members known otherwise)" + (foreign.isEmpty() ? "" : ": not Fabric's: " + foreign),
                publicClasses > 100 && foreign.isEmpty());
        for (String m : invented) {
            String c = m.substring(0, m.indexOf(' '));
            String rest = m.substring(c.length() + 1).replaceFirst("^(protected )?(static )?", "");
            String member = rest.startsWith("field ") ? rest.split(" ")[1] : rest.substring(0, rest.indexOf('('));
            List<String> theirs = fabric.stream().filter(f -> f.startsWith(c + " ")
                    && (f.contains(" " + member + "(") || f.contains(" field " + member + " "))).sorted().toList();
            check("not Fabric API's: " + m + (theirs.isEmpty() ? " (Fabric has no member so named)" : " (Fabric's: " + theirs + ")"), false);
        }
        check("every public or protected member of theirs is Fabric API's own, signature and all (" + ours.size() + " members)",
                ours.size() > 500 && invented.isEmpty());
        for (var e : modules.entrySet()) {
            long here = e.getValue().stream().filter(ours::contains).count();
            int all = e.getValue().size();
            if (WHOLE.contains(e.getKey())) {
                check("Fabric API " + version + ", " + e.getKey() + ": whole (" + all + " members)", here == all);
            } else {
                check("Fabric API " + version + ", " + e.getKey() + ": " + here + " of " + all + " members", here > 0);
            }
        }
    }

    /** Public and protected members of a class of ours, as Fabric API's reference writes them. */
    private static List<String> visibleMembers(String internal, ClassModel cm) {
        List<String> out = new ArrayList<>();
        for (MethodModel m : cm.methods()) {
            String access = m.flags().has(AccessFlag.PUBLIC) ? "" : m.flags().has(AccessFlag.PROTECTED) ? "protected " : null;
            // a bridge is the compiler's, but it's there for mods to call, and Fabric API's reference has them
            boolean bridge = m.flags().has(AccessFlag.BRIDGE);
            if (access != null && (bridge || !m.flags().has(AccessFlag.SYNTHETIC))
                    && !m.methodName().equalsString("<clinit>")) {
                out.add(internal + " " + access + (m.flags().has(AccessFlag.STATIC) ? "static " : "") + m.methodName().stringValue()
                        + m.methodType().stringValue());
            }
        }
        for (FieldModel f : cm.fields()) {
            String access = f.flags().has(AccessFlag.PUBLIC) ? "" : f.flags().has(AccessFlag.PROTECTED) ? "protected " : null;
            if (access != null && !f.flags().has(AccessFlag.SYNTHETIC)) {
                out.add(internal + " " + access + (f.flags().has(AccessFlag.STATIC) ? "static " : "") + "field "
                        + f.fieldName().stringValue() + " " + f.fieldType().stringValue());
            }
        }
        return out;
    }

    /** An object that, like an entity before it's given an id, can't say its hashCode, and equals anything. */
    private static Object noId() {
        return new Object() {
            @Override
            public int hashCode() {
                throw new IllegalStateException("Tried to access entity ID before ID assignment");
            }

            @Override
            public boolean equals(Object o) {
                return true;
            }
        };
    }

    /**
     * The lifecycle events: their shapes (Fabric's whole lifecycle module, every class of it, as its
     * jar lists them, and its player events), and what can be asked of them without a game running.
     */
    private static void lifecycle() throws IOException {
        conformance("lifecycle events", FABRIC_LIFECYCLE, 90);
        List<String> heard = new ArrayList<>();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ALLOW_LOAD.register((e, l, r, d) -> {
            heard.add("no");
            return false;
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ALLOW_LOAD.register((e, l, r, d) -> {
            heard.add("asked anyway");
            return true;
        });
        boolean let = net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ALLOW_LOAD.invoker().onAllowLoad(null, null, null, true);
        check("ALLOW_LOAD: the first no keeps the entity out, and nobody after is asked", !let && heard.equals(List.of("no")));
        heard.clear();
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.ALLOW_DEATH.register((pl, src, amount) -> {
            heard.add("yes " + amount);
            return true;
        });
        boolean dies = net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.ALLOW_DEATH.invoker().allowDeath(null, null, 3f);
        check("ALLOW_DEATH: every yes, and the player dies", dies && heard.equals(List.of("yes 3.0")));
        heard.clear();
        check("ALLOW_DEATH: anything but a player dies as the game says, nobody asked",
                Selvage.dying("not a player", true, null, 1f) && !Selvage.dying("not a player", false, null, 1f) && heard.isEmpty());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((b, l) -> heard.add("server unload"));
        Selvage.blockEntityGone(null, new net.minecraft.nbt.CompoundTag());
        check("BLOCK_ENTITY_UNLOAD: a pending tag taken out of a chunk is no block entity, and says nothing", heard.isEmpty());
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents.CHUNK_UNLOAD.register((l, c) -> heard.add("unload"));
        Selvage.chunkUnloaded(null);
        check("CHUNK_UNLOAD: an empty slot let go of says nothing", heard.isEmpty());
        Selvage.Weak<Object, String> weak = new Selvage.Weak<>();
        Object a = noId();
        Object b = noId();
        weak.put(a, "a");
        weak.put(b, "b");
        weak.put(a, "a again");
        check("EntityLoadData: what's kept of an entity goes by the object itself, never its hashCode (an entity's id, not yet given as it's made)",
                "a again".equals(weak.get(a)) && "b".equals(weak.get(b)) && weak.get(noId()) == null && weak.size() == 2);
        weak.remove(a);
        check("a chunk holder's status forgotten goes by the object itself, the other kept", weak.get(a) == null && "b".equals(weak.get(b)) && weak.size() == 1);
        check("EntityLoadData: an entity nobody saw made has no reason and didn't come from disk",
                Selvage.spawnReason(new Object()) == null && !Selvage.isLoadedFromDisk(new Object()));
    }

    /** Fabric API's content registries, as far as they go without a running game: its classes bootstrapped. */
    private static void contents() throws IOException {
        conformance("content registries", FABRIC_CONTENT, 79);

        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        FlammableBlockRegistry fire = FlammableBlockRegistry.getDefaultInstance();
        check("flammable: a block no mod spoke of has the game's odds (planks 5/20, leaves 30/60, TNT 15/100, stone none)",
                fire.get(Blocks.OAK_PLANKS).equals(new FlammableBlockRegistry.Entry(5, 20))
                        && fire.get(Blocks.OAK_LEAVES).equals(new FlammableBlockRegistry.Entry(30, 60))
                        && fire.get(Blocks.TNT).equals(new FlammableBlockRegistry.Entry(15, 100))
                        && fire.get(Blocks.STONE).equals(new FlammableBlockRegistry.Entry(0, 0)));
        FlammableBlockRegistry.Entry e = new FlammableBlockRegistry.Entry(5, 20);
        check("flammable: an entry is ignite odds, then burn odds, as Fabric's", e.getIgniteOdds() == 5 && e.getBurnOdds() == 20);
        check("flammable: entries are values", e.equals(new FlammableBlockRegistry.Entry(5, 20)) && e.hashCode() == new FlammableBlockRegistry.Entry(5, 20).hashCode()
                && !e.equals(new FlammableBlockRegistry.Entry(20, 5)) && !e.equals(null) && !e.equals("5/20"));
        check("flammable: every fire block reads one book", FlammableBlockRegistry.getInstance(Blocks.FIRE) == fire);
        check("flammable: soul fire isn't a fire block, as in Fabric", throwsWith(() -> FlammableBlockRegistry.getInstance(Blocks.SOUL_FIRE), "not a fire block"));
        check("flammable: nor is stone", throwsWith(() -> FlammableBlockRegistry.getInstance(Blocks.STONE), "not a fire block"));
        check("flammable: null is refused by name", throwsWith(() -> fire.get(null), "get(null)")
                && throwsWith(() -> fire.add((Block) null, e), "add(null") && throwsWith(() -> fire.add(Blocks.STONE, (FlammableBlockRegistry.Entry) null), ", null)")
                && throwsWith(() -> fire.remove((Block) null), "remove(null)") && throwsWith(() -> fire.clear((Block) null), "clear(null)"));
        net.minecraft.tags.TagKey<Block> logs = net.minecraft.tags.BlockTags.LOGS;
        check("flammable: a null tag is refused by name, as a null block",
                throwsWith(() -> fire.add((net.minecraft.tags.TagKey<Block>) null, e), "add(null") && throwsWith(() -> fire.add(logs, (FlammableBlockRegistry.Entry) null), ", null)")
                        && throwsWith(() -> fire.remove((net.minecraft.tags.TagKey<Block>) null), "remove(null)")
                        && throwsWith(() -> fire.clear((net.minecraft.tags.TagKey<Block>) null), "clear(null)"));
        check("flammable: a tag's word with no mods discovered is refused, saying so", throwsWith(() -> fire.add(logs, 5, 5), "hasn't discovered mods yet"));
        check("tools: a null tag, or into a null block or a wet state, is refused before anyone is asked",
                throwsWith(() -> BlockTransformerHelper.registerStripping((net.minecraft.tags.TagKey<Block>) null, Blocks.STONE), "registerStripping(null")
                        && throwsWith(() -> BlockTransformerHelper.registerTilling(logs, (Block) null), "a null block")
                        && throwsWith(() -> BlockTransformerHelper.registerFlattening(logs, wetFarmland()), "isn't"));
        check("flammable: a word with no mods discovered is refused, saying so", throwsWith(() -> fire.add(Blocks.STONE, 5, 5), "hasn't discovered mods yet"));
        check("flammable: nothing outside a mod was written", fire.get(Blocks.STONE).equals(new FlammableBlockRegistry.Entry(0, 0)));

        BlockState farmland = Blocks.FARMLAND.defaultBlockState();
        check("tools: a block's default state names the block", Sampler.byDefault("X", farmland) == Blocks.FARMLAND);
        BlockState wet = farmland.setValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE, 7);
        check("tools: a state that isn't the default is refused, naming the call and the state",
                throwsWith(() -> BlockTransformerHelper.registerTilling(Blocks.DIRT, wet), "BlockTransformerHelper.registerTilling(..., Block{minecraft:farmland}[moisture=7])"));
        check("tools: the same for stripping and flattening", throwsWith(() -> BlockTransformerHelper.registerStripping(Blocks.OAK_LOG, Blocks.STRIPPED_OAK_LOG.defaultBlockState()
                .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, net.minecraft.core.Direction.Axis.X)), "isn't")
                && throwsWith(() -> BlockTransformerHelper.registerFlattening(new Block[]{Blocks.DIRT}, wet), "registerFlattening"));
        check("tools: no blocks, or a null one, is refused before anyone is asked",
                throwsWith(() -> BlockTransformerHelper.registerStripping(new Block[0], Blocks.STONE), "no blocks")
                        && throwsWith(() -> BlockTransformerHelper.registerTilling(new Block[]{Blocks.DIRT, null}, Blocks.FARMLAND), "a null block")
                        && throwsWith(() -> BlockTransformerHelper.registerFlattening(Blocks.DIRT, (Block) null), "a null block")
                        && throwsWith(() -> BlockTransformerHelper.registerStripping((Block) null, Blocks.STONE), "a null block"));
        check("tools: a good call with no mods discovered is refused, saying so",
                throwsWith(() -> BlockTransformerHelper.registerTilling(Blocks.DIRT, farmland), "hasn't discovered mods yet")
                        && throwsWith(() -> OxidizableBlocksRegistry.registerWaxable(Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK), "hasn't discovered mods yet"));
        // 0.9: Fabric's own transforms, made as Fabric makes them
        var predicate = net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.matchesBlocks(Blocks.GRAVEL);
        var provider = net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider.of(Blocks.MOSS_BLOCK);
        var stripping = Sampler.stripping("X", predicate, provider);
        var tilling = Sampler.tilling("X", predicate, provider);
        var flattening = Sampler.flattening("X", predicate, provider);
        // Fabric's recipe, written out here: BlockTransformerHelperImpl.createStripping, createTilling, createFlattening (0.170.0)
        var fabricStripping = net.minecraft.core.component.BlockTransformer.BlockTransformData.builder(
                        net.minecraft.world.level.levelgen.feature.stateproviders.RuleBasedStateProvider.builder().ifTrueThenProvide(predicate,
                                new net.minecraft.world.level.levelgen.feature.stateproviders.CopyPropertiesProvider(net.minecraft.core.Holder.direct(provider))).build())
                .sound(sound("item.axe.strip")).build();
        var above = net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.allOf(predicate,
                net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.matchesTag(net.minecraft.core.Direction.UP, net.minecraft.tags.BlockTags.AIR));
        var fabricTilling = net.minecraft.core.component.BlockTransformer.BlockTransformData.builder(
                        net.minecraft.world.level.levelgen.feature.stateproviders.RuleBasedStateProvider.builder().ifTrueThenProvide(above, provider).build())
                .sound(sound("item.hoe.till")).disallowedFaces(List.of(net.minecraft.core.Direction.DOWN)).build();
        var fabricFlattening = net.minecraft.core.component.BlockTransformer.BlockTransformData.builder(
                        net.minecraft.world.level.levelgen.feature.stateproviders.RuleBasedStateProvider.builder().ifTrueThenProvide(above, provider).build())
                .sound(sound("item.shovel.flatten")).disallowedFaces(List.of(net.minecraft.core.Direction.DOWN)).build();
        String ourStrip = json(stripping), ourTill = json(tilling), ourFlat = json(flattening);
        check("tools: a stripping transform is Fabric's, to the last field (the axe's sound, properties copied)",
                ourStrip.equals(json(fabricStripping)) && ourStrip.contains("item.axe.strip") && ourStrip.contains("copy_properties"));
        check("tools: tilling and flattening are Fabric's, to the last field (their sounds, never from below, only with air above)",
                ourTill.equals(json(fabricTilling)) && ourFlat.equals(json(fabricFlattening))
                        && ourTill.contains("item.hoe.till") && ourFlat.contains("item.shovel.flatten") && ourTill.contains("minecraft:air")
                        && !ourTill.equals(ourFlat));
        check("tools: a predicate's or a provider's null is refused, naming the call",
                throwsWith(() -> BlockTransformerHelper.registerTilling((net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate) null, provider),
                        "BlockTransformerHelper.registerTilling(null, ...)")
                        && throwsWith(() -> BlockTransformerHelper.registerStripping(predicate,
                                (net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider) null), "BlockTransformerHelper.registerStripping(..., null)")
                        && throwsWith(() -> BlockTransformerHelper.registerFlattening(predicate, (BlockState) null), "BlockTransformerHelper.registerFlattening(..., null)")
                        && throwsWith(() -> BlockTransformerHelper.registerFlattening(predicate, (Block) null), "BlockTransformerHelper.registerFlattening: a null block")
                        && throwsWith(() -> BlockTransformerHelper.registerStripping(new Block[0], provider), "BlockTransformerHelper.registerStripping: no blocks")
                        && throwsWith(() -> BlockTransformerHelper.registerTilling((net.minecraft.tags.TagKey<Block>) null, provider), "BlockTransformerHelper.registerTilling(null, ...)")
                        && throwsWith(() -> BlockTransformerHelper.registerAxe((net.minecraft.core.component.BlockTransformer) null), "BlockTransformerHelper.registerAxe(null)")
                        && throwsWith(() -> BlockTransformerHelper.registerShovel((net.minecraft.core.component.BlockTransformer.BlockTransformData) null), "BlockTransformerHelper.registerShovel(null)"));
        check("tools: a good transform with no mods discovered is refused, saying so",
                throwsWith(() -> BlockTransformerHelper.registerTilling(predicate, provider), "hasn't discovered mods yet")
                        && throwsWith(() -> BlockTransformerHelper.registerHoe(tilling), "hasn't discovered mods yet")
                        && throwsWith(() -> BlockTransformerHelper.registerAxe(new net.minecraft.core.component.BlockTransformer(List.of(stripping))), "hasn't discovered mods yet"));
        // 0.10: BlockTransformerEvents.MODIFY, as the game loads a transformer
        check("transformer events: where a transformer came from, as Fabric names it (the game's and mods' built in, a datapack's not)",
                Sampler.fabric(io.github.hronosin.miracle.toolchain.Vicar.Source.GAME) == net.fabricmc.fabric.api.item.v1.ResourceSource.VANILLA
                        && Sampler.fabric(io.github.hronosin.miracle.toolchain.Vicar.Source.MOD) == net.fabricmc.fabric.api.item.v1.ResourceSource.MOD
                        && Sampler.fabric(io.github.hronosin.miracle.toolchain.Vicar.Source.DATA_PACK) == net.fabricmc.fabric.api.item.v1.ResourceSource.DATA_PACK
                        && net.fabricmc.fabric.api.item.v1.ResourceSource.VANILLA.isBuiltIn() && net.fabricmc.fabric.api.item.v1.ResourceSource.MOD.isBuiltIn()
                        && !net.fabricmc.fabric.api.item.v1.ResourceSource.DATA_PACK.isBuiltIn()
                        && java.util.Arrays.toString(net.fabricmc.fabric.api.item.v1.ResourceSource.values()).equals("[VANILLA, MOD, DATA_PACK]"));
        List<String> heardModify = new ArrayList<>();
        var axeKey = net.minecraft.world.item.component.BlockTransformers.AXE;
        net.fabricmc.fabric.api.item.v1.BlockTransformerEvents.MODIFY.register((key, list, source, registries) -> {
            heardModify.add("first " + key.identifier() + " " + source + " " + list.size() + " " + (registries == null));
            if (source == net.fabricmc.fabric.api.item.v1.ResourceSource.DATA_PACK) {
                list.clear();
            } else {
                list.add(stripping);
            }
        });
        net.fabricmc.fabric.api.item.v1.BlockTransformerEvents.MODIFY.register((key, list, source, registries) -> heardModify.add("then " + list.size()));
        List<Object> axeList = new ArrayList<>(List.of(tilling));
        Sampler.transformers(axeKey, axeList, io.github.hronosin.miracle.toolchain.Vicar.Source.GAME, null);
        List<Object> packList = new ArrayList<>(List.of(tilling, flattening));
        Sampler.transformers(axeKey, packList, io.github.hronosin.miracle.toolchain.Vicar.Source.DATA_PACK, null);
        check("transformer events: listeners in the order registered, each seeing the list as the one before left it, changing it in place",
                heardModify.equals(List.of("first minecraft:axe VANILLA 1 true", "then 2", "first minecraft:axe DATA_PACK 2 true", "then 0"))
                        && axeList.equals(List.of(tilling, stripping)) && packList.isEmpty());
        var invoker = net.fabricmc.fabric.api.item.v1.BlockTransformerEvents.MODIFY.invoker();
        check("transformer events: the invoker is its own object, naming its event, equal only to itself",
                invoker.toString().contains("BlockTransformerEvents$Modify") && invoker.equals(invoker) && !invoker.equals(axeList)
                        && invoker.hashCode() == System.identityHashCode(invoker));
        var boom = net.fabricmc.fabric.api.event.EventFactory.create(Runnable.class);
        List<String> ran = new ArrayList<>();
        boom.register(() -> ran.add("a"));
        boom.register(() -> {
            throw new IllegalStateException("b fell");
        });
        boom.register(() -> ran.add("c"));
        check("events: create's invoker calls each listener in order, and a listener's exception is passed on as it was (Fabric's INVOKE_ALL, PROPAGATE)",
                throwsWith(() -> boom.invoker().run(), "b fell") && ran.equals(List.of("a"))
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.create(Object.class), "java.lang.Object is not an interface"));
        check("wax: nulls are refused as Fabric refuses them", throwsWith(() -> OxidizableBlocksRegistry.registerWaxable(null, Blocks.STONE), "Unwaxed block cannot be null!")
                && throwsWith(() -> OxidizableBlocksRegistry.registerWaxable(Blocks.STONE, null), "Waxed block cannot be null!"));
        check("weather: nulls are refused as Fabric refuses them",
                throwsWith(() -> OxidizableBlocksRegistry.registerNextStage(null, Blocks.STONE), "Oxidizable block cannot be null!")
                        && throwsWith(() -> OxidizableBlocksRegistry.registerNextStage(Blocks.STONE, null), "Oxidizable block cannot be null!")
                        && throwsWith(() -> OxidizableBlocksRegistry.registerWeatheringCopperBlocks(null), "copperBlocks cannot be null!"));
        check("weather: a word with no mods discovered is refused, saying so, a family's first word included",
                throwsWith(() -> OxidizableBlocksRegistry.registerNextStage(Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK), "hasn't discovered mods yet")
                        && throwsWith(() -> OxidizableBlocksRegistry.registerWeatheringCopperBlocks(Blocks.COPPER_BLOCK), "hasn't discovered mods yet"));

        // default item components: the context's shorthands, and Embroidery's pass over the game's builders
        List<Item> offered = List.of(Items.STICK, Items.COAL, Items.APPLE);
        List<String> seen = new ArrayList<>();
        DefaultItemComponentEvents.ModifyContext ctx = (which, how) -> {
            for (Item i : offered) {
                if (which.test(i)) {
                    how.modify(null, null, i);
                }
            }
        };
        ctx.modify(Items.COAL, (b, r, i) -> seen.add("one " + i));
        ctx.modify(List.of(Items.STICK, Items.APPLE), (b, r, i) -> seen.add("some " + i));
        ctx.modify(i -> i == Items.APPLE, (b, i) -> seen.add("bi " + i));
        ctx.modify(Items.STICK, b -> seen.add("builder only"));
        ctx.modify(List.of(Items.COAL), (b, i) -> seen.add("bis " + i));
        check("components: each shorthand picks its items and nothing else",
                seen.equals(List.of("one minecraft:coal", "some minecraft:stick", "some minecraft:apple", "bi minecraft:apple",
                        "builder only", "bis minecraft:coal")));

        Map<ResourceKey<?>, DataComponentMap.Builder> built = new java.util.HashMap<>();
        for (Item i : List.of(Items.STICK, Items.COAL, Items.DIAMOND)) {
            built.put(BuiltInRegistries.ITEM.getResourceKey(i).orElseThrow(), DataComponentMap.builder());
        }
        List<String> order = new ArrayList<>();
        DefaultItemComponentEvents.MODIFY.register(c -> {
            c.modify(Items.STICK, b -> b.set(DataComponents.MAX_STACK_SIZE, 16));
            c.modify(i -> true, (b, r, i) -> order.add(BuiltInRegistries.ITEM.getKey(i).getPath()));
        });
        DefaultItemComponentEvents.MODIFY.register(c -> c.modify(Items.STICK, b -> b.set(DataComponents.MAX_STACK_SIZE, 8)));
        Sampler.components(built, null);
        java.util.function.Function<Item, Integer> size = i -> built.get(BuiltInRegistries.ITEM.getResourceKey(i).orElseThrow())
                .build().get(DataComponents.MAX_STACK_SIZE);
        check("components: mods change them in the order they registered, the later on top", size.apply(Items.STICK) == 8);
        check("components: what no mod changes stays as built", size.apply(Items.COAL) == null && size.apply(Items.DIAMOND) == null);
        List<String> registryOrder = new ArrayList<>();
        for (Item i : BuiltInRegistries.ITEM) {
            if (i == Items.STICK || i == Items.COAL || i == Items.DIAMOND) {
                registryOrder.add(BuiltInRegistries.ITEM.getKey(i).getPath());
            }
        }
        check("components: a mod's predicate sees only the items built, in the registry's order", order.equals(registryOrder));
        Sampler.components(built, null);
        check("components: built again (a reload), the mods are asked again", order.size() == 6);
        check("components: a null predicate or change is refused by name",
                throwsWith(() -> Sampler.components(built, null, c -> c.modify((java.util.function.Predicate<Item>) null, (b, r, i) -> { })), "modify(null")
                        && throwsWith(() -> Sampler.components(built, null, c -> c.modify(i -> true, (DefaultItemComponentEvents.ModifyConsumer) null)), "null)"));
    }

    /** A sound of the game's, by id (its fields' types changed in 26.4). */
    private static net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound(String id) {
        return net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.get(net.minecraft.resources.Identifier.withDefaultNamespace(id)).orElseThrow();
    }

    /** A block transform as the game writes it, with the built-in registries (RegistryOps.create's lookup type changed in 26.4). */
    @SuppressWarnings("unchecked")
    private static String json(net.minecraft.core.component.BlockTransformer.BlockTransformData d) {
        Object lookup = net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(net.minecraft.core.registries.BuiltInRegistries.REGISTRY);
        try {
            for (var m : net.minecraft.resources.RegistryOps.class.getMethods()) {
                if (m.getName().equals("create") && m.getParameterCount() == 2 && m.getParameterTypes()[1].isInstance(lookup)) {
                    var ops = (com.mojang.serialization.DynamicOps<com.google.gson.JsonElement>) m.invoke(null, com.mojang.serialization.JsonOps.INSTANCE, lookup);
                    return net.minecraft.core.component.BlockTransformer.BlockTransformData.CODEC.encodeStart(ops, d).getOrThrow().toString();
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        throw new IllegalStateException("no RegistryOps.create for " + lookup.getClass());
    }

    interface Says {
        Object say(String s);

        default String twice(String s) {
            return s + s;
        }
    }

    interface Yes {
        boolean yes(List<String> out);
    }

    interface Count {
        int count(List<String> out);
    }

    interface Wide {
        float wide(List<String> out);
    }

    interface Grow {
        String grow(int n, String s);
    }

    interface Both {
        String both(String a, String b);
    }

    @SuppressWarnings("unchecked")
    private static <T> T invokerOf(java.util.function.Function<T[], T> f, Class<T> type, List<T> listeners) {
        T[] a = (T[]) java.lang.reflect.Array.newInstance(type, listeners.size());
        return f.apply(listeners.toArray(a));
    }

    /** EventFactory's invokers by behavior, as Fabric's combine answers, and their refusals in Fabric's words. */
    private static void behaviors() throws IOException {
        conformance("Event and EventFactory", FABRIC_EVENT_BASE, 42);
        java.util.function.Function<String, Says> answer = a -> s -> a;
        Says firstNonNull = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Says.class,
                net.fabricmc.fabric.api.event.EventFactory.Behavior.FIRST_NON_NULL), Says.class, List.of(s -> null, answer.apply("b"), s -> {
                    throw new IllegalStateException("not asked");
                }));
        Says nobody = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Says.class,
                net.fabricmc.fabric.api.event.EventFactory.Behavior.FIRST_NON_NULL), Says.class, List.of());
        check("FIRST_NON_NULL: the first answer that isn't null, the rest not asked; null if none; default methods as they are",
                "b".equals(firstNonNull.say("x")) && nobody.say("x") == null && firstNonNull.twice("ab").equals("abab")
                        && firstNonNull.toString().contains("Says") && firstNonNull.equals(firstNonNull) && !firstNonNull.equals(nobody));

        List<String> ran = new ArrayList<>();
        java.util.function.BiFunction<String, Boolean, Yes> yes = (n, b) -> out -> {
            out.add(n);
            return b;
        };
        java.util.function.BiFunction<net.fabricmc.fabric.api.event.EventFactory.Behavior, List<Yes>, Yes> yesBy =
                (b, ls) -> invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, b), Yes.class, ls);
        boolean stopTrue = yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_TRUE,
                List.of(yes.apply("a", false), yes.apply("b", true), yes.apply("c", false))).yes(ran);
        String afterStopTrue = String.join("", ran);
        ran.clear();
        boolean stopFalse = yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_FALSE,
                List.of(yes.apply("a", true), yes.apply("b", false), yes.apply("c", true))).yes(ran);
        String afterStopFalse = String.join("", ran);
        ran.clear();
        boolean allTrue = yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.ALL_TRUE,
                List.of(yes.apply("a", true), yes.apply("b", false), yes.apply("c", true))).yes(ran);
        String afterAll = String.join("", ran);
        ran.clear();
        boolean anyTrue = yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.ANY_TRUE,
                List.of(yes.apply("a", false), yes.apply("b", true), yes.apply("c", false))).yes(ran);
        String afterAny = String.join("", ran);
        check("STOP_ON_TRUE and STOP_ON_FALSE stop at the deciding answer; ALL_TRUE and ANY_TRUE ask everyone",
                stopTrue && afterStopTrue.equals("ab") && !stopFalse && afterStopFalse.equals("ab")
                        && !allTrue && afterAll.equals("abc") && anyTrue && afterAny.equals("abc"));
        check("with nobody listening: STOP_ON_TRUE false, STOP_ON_FALSE true, ALL_TRUE true, ANY_TRUE false",
                !yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_TRUE, List.of()).yes(ran)
                        && yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_FALSE, List.of()).yes(ran)
                        && yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.ALL_TRUE, List.of()).yes(ran)
                        && !yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.ANY_TRUE, List.of()).yes(ran));

        Grow chain = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Grow.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.CHAIN),
                Grow.class, List.of((n, s) -> s + n, (n, s) -> s + "-" + n * 2));
        Grow chainNobody = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Grow.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.CHAIN),
                Grow.class, List.of());
        check("CHAIN: each listener given what the one before returned, in the parameter of the return type; the value itself if nobody listens",
                chain.grow(3, "x").equals("x3-6") && chainNobody.grow(3, "x").equals("x"));

        Count until = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Count.class, 0), Count.class,
                List.of(out -> 0, out -> 5, out -> {
                    throw new IllegalStateException("not asked");
                }));
        String same = new String("pass");
        Says identity = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Says.class, (Object) same), Says.class,
                List.of(s -> same, s -> new String("pass")));
        Wide nan = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Wide.class, Float.NaN), Wide.class, List.of(out -> Float.NaN));
        Wide zero = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Wide.class, 0.0f), Wide.class, List.of(out -> -0.0f, out -> 2f));
        check("invokerUntil: the first answer other than the pass value; primitives by value as == compares (NaN never passes, -0 is 0), the rest by identity",
                until.count(ran) == 5 && invokerOf(net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Count.class, 7), Count.class, List.of()).count(ran) == 7
                        && identity.say("x") != same && "pass".equals(identity.say("x"))
                        && Float.isNaN(nan.wide(ran)) && zero.wide(ran) == 2f);

        List<String> heard = new ArrayList<>();
        java.util.function.Function<String, Yes> boom = m -> out -> {
            out.add(m);
            throw new IllegalStateException(m);
        };
        Yes suppress = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_TRUE,
                net.fabricmc.fabric.api.event.EventFactory.ExceptionHandling.SUPPRESS), Yes.class, List.of(boom.apply("one"), yes.apply("two", true)));
        Yes logged = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.ALL_TRUE,
                net.fabricmc.fabric.api.event.EventFactory.ExceptionHandling.SUPPRESS_AND_LOG), Yes.class, List.of(yes.apply("a", true), boom.apply("b")));
        Yes collected = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.ANY_TRUE,
                net.fabricmc.fabric.api.event.EventFactory.ExceptionHandling.ADD_SUPPRESSED), Yes.class,
                List.of(boom.apply("first"), yes.apply("mid", true), boom.apply("second")));
        Yes propagated = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.ANY_TRUE),
                Yes.class, List.of(boom.apply("at once"), yes.apply("never", true)));
        Yes errors = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.ANY_TRUE,
                net.fabricmc.fabric.api.event.EventFactory.ExceptionHandling.SUPPRESS), Yes.class, List.of(out -> {
                    throw new AssertionError("an error");
                }, yes.apply("never", true)));
        boolean suppressed = suppress.yes(heard);
        boolean loggedOk = logged.yes(heard);
        String thrown = null;
        int extra = -1;
        try {
            collected.yes(heard);
        } catch (IllegalStateException e) {
            thrown = e.getMessage();
            extra = e.getSuppressed().length == 1 && "second".equals(e.getSuppressed()[0].getMessage()) ? 1 : 0;
        }
        String errorSays = null;
        try {
            errors.yes(heard);
        } catch (AssertionError e) {
            errorSays = e.getMessage();
        }
        check("exceptions: SUPPRESS skips the listener, SUPPRESS_AND_LOG too, ADD_SUPPRESSED throws the first when all are done with the rest"
                        + " added, PROPAGATE at once, and an Error always goes on",
                suppressed && loggedOk && "first".equals(thrown) && extra == 1
                        && heard.equals(List.of("one", "two", "a", "b", "first", "mid", "second"))
                        && throwsWith(() -> propagated.yes(new ArrayList<>()), "at once") && "an error".equals(errorSays));
        // a short circuit still throws what was kept: Fabric's early return goes through the same rethrow
        Yes decided = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_TRUE,
                net.fabricmc.fabric.api.event.EventFactory.ExceptionHandling.ADD_SUPPRESSED), Yes.class,
                List.of(boom.apply("kept"), yes.apply("decides", true), boom.apply("never asked")));
        List<String> asked = new ArrayList<>();
        String keptSays = null;
        int keptWith = -1;
        try {
            decided.yes(asked);
        } catch (IllegalStateException e) {
            keptSays = e.getMessage();
            keptWith = e.getSuppressed().length;
        }
        check("ADD_SUPPRESSED: an answer that decides early still throws what was kept, the rest not asked",
                "kept".equals(keptSays) && keptWith == 0 && asked.equals(List.of("kept", "decides")));

        check("refusals, in Fabric's words: a class, a non-void INVOKE_ALL, a non-boolean ALL_TRUE, CHAIN without (or with two) parameters of its type",
                throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.create(Object.class), "java.lang.Object is not an interface")
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.create(Says.class),
                        Says.class.getName() + ".say returns java.lang.Object, but INVOKE_ALL needs void")
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invoker(Says.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.ALL_TRUE),
                        "but ALL_TRUE needs boolean")
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.CHAIN),
                        "needs a parameter of its return type boolean for CHAIN")
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invoker(Both.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.CHAIN),
                        "so CHAIN cannot tell which one receives the result of the previous listener"));
        check("refusals: a pass value of another type, two abstract methods, and nulls",
                throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Count.class, 1L),
                        "returns int, but the pass value is a java.lang.Long: only int, long, float and double pass values of the same type are supported")
                        && Integer.valueOf(3).equals(net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Says.class, (Object) 3).apply(new Says[0]).say("x"))
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invoker(java.util.Iterator.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.INVOKE_ALL),
                        "java.util.Iterator has more than one abstract method, write the invoker factory by hand")
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, null), "Tried to create an invoker factory with a null behavior!")
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.ANY_TRUE, null),
                        "Tried to create an invoker factory with a null exception handling!"));
        var made = net.fabricmc.fabric.api.event.EventFactory.create(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_TRUE);
        boolean before = made.invoker().yes(heard);
        made.register(yes.apply("late", true));
        check("create(type, behavior): an event like any, its invoker made again when a listener comes", !before && made.invoker().yes(heard));
    }

    /** Events of the witness's own test, named by their fields; made once the witness is on. */
    static final class Witnessed {
        static final Event<Yes> ASKED = EventFactory.create(Yes.class, EventFactory.Behavior.STOP_ON_TRUE);
        static final Event<Ping> TICK = EventFactory.createArrayBacked(Ping.class, all -> out -> {
            for (Ping p : all) {
                p.ping(out);
            }
        });
    }

    /** What the lines {@code r} logs said, the logger's stream caught while it runs. */
    private static List<String> logged(Runnable r) {
        java.io.PrintStream was = System.out;
        java.io.ByteArrayOutputStream caught = new java.io.ByteArrayOutputStream();
        System.setOut(new java.io.PrintStream(caught, true, StandardCharsets.UTF_8));
        try {
            r.run();
        } finally {
            System.setOut(was);
        }
        return caught.toString(StandardCharsets.UTF_8).lines().toList();
    }

    /** What a firing did: the listeners called, in order, and its answer or its exception (with those added to it). */
    private static String outcome(List<String> calls, java.util.function.Supplier<Object> fire) {
        calls.clear();
        String said;
        try {
            Object got = fire.get();
            said = "answered " + (got instanceof Object[] a ? java.util.Arrays.toString(a) : String.valueOf(got));
        } catch (RuntimeException | Error e) {
            StringBuilder b = new StringBuilder("threw " + e.getClass().getName() + ": " + e.getMessage());
            for (Throwable t : e.getSuppressed()) {
                b.append(" +").append(t.getMessage());
            }
            said = b.toString();
        }
        return calls + " " + said;
    }

    /** Embroidery's witness: off, nothing wrapped; on, the same calls, answers and exceptions, and lines that say them. */
    private static void witness() {
        java.util.concurrent.atomic.AtomicLong now = new java.util.concurrent.atomic.AtomicLong(1_000_000);
        Witness.clock(now::get);
        List<String> calls = new ArrayList<>();
        java.util.function.BiFunction<String, Boolean, Yes> yes = (n, b) -> out -> {
            calls.add(n);
            return b;
        };
        java.util.function.Function<String, Yes> boom = m -> out -> {
            calls.add(m);
            throw new IllegalStateException(m);
        };
        java.util.function.Function<String, Says> says = a -> s -> {
            calls.add(a);
            return a.equals("null") ? null : a + s;
        };
        // every way an event is made, each made, listened to and fired anew: off, then on
        Map<String, java.util.function.Supplier<String>> ways = new java.util.LinkedHashMap<>();
        for (EventFactory.Behavior b : List.of(EventFactory.Behavior.STOP_ON_FALSE, EventFactory.Behavior.STOP_ON_TRUE,
                EventFactory.Behavior.ALL_TRUE, EventFactory.Behavior.ANY_TRUE)) {
            for (EventFactory.ExceptionHandling x : EventFactory.ExceptionHandling.values()) {
                ways.put(b + " " + x, () -> {
                    Event<Yes> e = EventFactory.create(Yes.class, b, x);
                    String before = outcome(calls, () -> e.invoker().yes(calls));
                    e.register(yes.apply("a", true));
                    e.register(boom.apply("b"));
                    e.register(yes.apply("c", false));
                    e.register(boom.apply("d"));
                    e.register(yes.apply("e", true));
                    return before + " / " + outcome(calls, () -> e.invoker().yes(calls));
                });
            }
        }
        ways.put("INVOKE_ALL", () -> {
            Event<Ping> e = EventFactory.create(Ping.class);
            e.register(out -> out.add("a"));
            e.register(out -> out.add("b"));
            return outcome(calls, () -> {
                e.invoker().ping(calls);
                return null;
            });
        });
        ways.put("FIRST_NON_NULL", () -> {
            Event<Says> e = EventFactory.create(Says.class, EventFactory.Behavior.FIRST_NON_NULL);
            e.register(says.apply("null"));
            e.register(says.apply("b"));
            e.register(says.apply("c"));
            return outcome(calls, () -> e.invoker().say("!")) + " " + e.invoker().twice("ab");
        });
        ways.put("CHAIN", () -> {
            Event<Grow> e = EventFactory.create(Grow.class, EventFactory.Behavior.CHAIN);
            e.register((n, str) -> {
                calls.add("a");
                return str + n;
            });
            e.register((n, str) -> {
                calls.add("b");
                return str + "-" + n * 2;
            });
            return outcome(calls, () -> e.invoker().grow(3, "x"));
        });
        ways.put("invokerUntil", () -> {
            Event<Count> e = EventFactory.createArrayBacked(Count.class, EventFactory.invokerUntil(Count.class, 0));
            e.register(out -> {
                calls.add("a");
                return 0;
            });
            e.register(out -> {
                calls.add("b");
                return 5;
            });
            e.register(out -> {
                calls.add("c");
                return 7;
            });
            return outcome(calls, () -> e.invoker().count(calls));
        });
        ways.put("by hand, an Error", () -> {
            Event<Says> e = EventFactory.createArrayBacked(Says.class, s -> null, all -> s -> {
                List<Object> got = new ArrayList<>();
                for (Says l : all) {
                    got.add(l.say(s));
                }
                return got.toArray();
            });
            String nobody = outcome(calls, () -> e.invoker().say("?"));
            e.register(says.apply("a"));
            e.register(says.apply("b"));
            String two = outcome(calls, () -> e.invoker().say("?"));
            e.register(s -> {
                calls.add("err");
                throw new AssertionError("an error");
            });
            e.register(says.apply("never"));
            return nobody + " / " + two + " / " + outcome(calls, () -> e.invoker().say("?"));
        });
        Map<String, String> off = new java.util.LinkedHashMap<>();
        Witness.configure(null);
        ways.forEach((n, w) -> off.put(n, w.get()));
        Map<String, String> on = new java.util.LinkedHashMap<>();
        List<String> onLines = new ArrayList<>(logged(() -> {
            Witness.configure("1");
            ways.forEach((n, w) -> on.put(n, w.get()));
        }));
        List<String> differ = new ArrayList<>();
        off.forEach((n, o) -> {
            if (!o.equals(on.get(n))) {
                differ.add(n + ": " + o + " | " + on.get(n));
            }
        });
        check("witness: every behavior, every exception handling, an Error and a hand-made invoker: the same listeners in the same order,"
                + " the same answers, the same exceptions (and those added to them) as without it" + (differ.isEmpty() ? "" : " " + differ),
                differ.isEmpty() && off.size() == 21 && off.get("ANY_TRUE ADD_SUPPRESSED").equals(
                        "[] answered false / [a, b, c, d, e] threw java.lang.IllegalStateException: b +d"));
        check("witness: on, each firing is a line, a stopped one saying who stopped it, an exception who threw it",
                onLines.stream().anyMatch(l -> l.endsWith("[Witness] SelfTest.Yes([]) 0 listeners => false"))
                        && onLines.stream().anyMatch(l -> l.contains("[Witness] SelfTest.Yes([]) 5 listeners: #0 io.github.hronosin.miracle.embroidery.SelfTest (lambda) -> true; stopped by #0, 4 not asked => true"))
                        && onLines.stream().anyMatch(l -> l.contains("#1 io.github.hronosin.miracle.embroidery.SelfTest (lambda) threw java.lang.IllegalStateException: b")
                                && l.endsWith("=> threw java.lang.IllegalStateException: b (from #1, rethrown)"))
                        && onLines.stream().anyMatch(l -> l.contains("[Witness] SelfTest.Ping([]) 2 listeners: #0 ") && l.endsWith("=> done"))
                        && onLines.stream().anyMatch(l -> l.contains("[Witness] SelfTest.Says(\"?\") 0 listeners => null")));

        // off, and on for other events: the invoker is the factory's own
        Ping made = out -> {
        };
        Ping empty = out -> {
        };
        Witness.configure(null);
        Event<Ping> plain = EventFactory.createArrayBacked(Ping.class, empty, all -> made);
        boolean emptyOff = plain.invoker() == empty;
        plain.register(out -> {
        });
        boolean madeOff = plain.invoker() == made;
        Witness.configure("UseBlockCallback, ServerTickEvents.END_SERVER_TICK");
        Event<Ping> other = EventFactory.createArrayBacked(Ping.class, all -> made);
        other.register(out -> {
        });
        Witness.configure("all");
        Event<Ping> watched = EventFactory.createArrayBacked(Ping.class, empty, all -> made);
        boolean emptyOn = watched.invoker() != empty && java.lang.reflect.Proxy.isProxyClass(watched.invoker().getClass());
        watched.register(out -> {
        });
        check("witness: off, an event's invoker is its factory's own (the empty one too); on, a watcher; on for other events, the factory's own",
                emptyOff && madeOff && other.invoker() == made && emptyOn && watched.invoker() != made
                        && java.lang.reflect.Proxy.isProxyClass(watched.invoker().getClass()) && watched.invoker().toString().equals(made.toString()));
        IllegalStateException thrown = new IllegalStateException("the very one");
        Event<Yes> same = EventFactory.create(Yes.class, EventFactory.Behavior.ANY_TRUE);
        same.register(out -> {
            throw thrown;
        });
        Throwable[] caught = new Throwable[1];
        List<String> threw = logged(() -> {
            try {
                same.invoker().yes(calls);
            } catch (IllegalStateException e) {
                caught[0] = e;
            }
        });
        check("witness: a listener's exception comes through as the very same object, said with its listener",
                caught[0] == thrown && threw.size() == 1 && threw.getFirst().endsWith("1 listener: #0 io.github.hronosin.miracle.embroidery.SelfTest (lambda)"
                        + " threw java.lang.IllegalStateException: the very one => threw java.lang.IllegalStateException: the very one (from #0, rethrown)"));

        // named by their fields; frequent events folded unless named
        Witness.configure("all");
        List<String> folded = logged(() -> {
            Witnessed.ASKED.register(yes.apply("x", false));
            Witnessed.ASKED.register(yes.apply("y", true));
            Witnessed.ASKED.invoker().yes(new ArrayList<>());
            Witnessed.TICK.register(out -> {
            });
            for (int i = 0; i < 10; i++) {
                now.addAndGet(10);
                Witnessed.TICK.invoker().ping(new ArrayList<>());
            }
            now.addAndGet(1000);
            Witness.flush();
            for (int i = 0; i < 10; i++) {
                now.addAndGet(10);
                Witnessed.TICK.invoker().ping(new ArrayList<>());
            }
            now.addAndGet(1000);
            Witness.flush();
            now.addAndGet(9000);
            Witness.flush();
        });
        check("witness: an event is named by the field holding it, and its listeners by the class they were written in",
                folded.stream().anyMatch(l -> l.contains("[Witness] SelfTest.Witnessed.ASKED([]) 2 listeners: #0 io.github.hronosin.miracle.embroidery.SelfTest (lambda) -> false,"
                        + " #1 io.github.hronosin.miracle.embroidery.SelfTest (lambda) -> true => true")));
        List<String> ticks = folded.stream().filter(l -> l.contains("SelfTest.Witnessed.TICK")).map(l -> l.substring(l.indexOf("[Witness]"))).toList();
        String tick = "[Witness] SelfTest.Witnessed.TICK([]) 1 listener: #0 io.github.hronosin.miracle.embroidery.SelfTest (lambda) => done";
        boolean foldedRight = ticks.equals(List.of(tick, tick, tick, "[Witness] SelfTest.Witnessed.TICK fired 10 times in the last second (3 shown, 7 folded), 1 listener(s)",
                tick, tick, tick, "[Witness] SelfTest.Witnessed.TICK fired 10 times in the last 10 seconds (3 shown, 7 folded), 1 listener(s)"));
        check("witness: an event heard more than 3 times a second, not named, is 3 lines and then one saying how often it fired; from then on, so each ten seconds"
                + (foldedRight ? "" : " " + ticks), foldedRight);
        Witness.configure("SelfTest.Witnessed.TICK");
        List<String> named = logged(() -> {
            for (int i = 0; i < 10; i++) {
                now.addAndGet(10);
                Witnessed.TICK.invoker().ping(new ArrayList<>());
            }
            Witnessed.ASKED.invoker().yes(new ArrayList<>());
            now.addAndGet(1000);
            Witness.flush();
        });
        Witness.configure("Witnessed");
        List<String> byHolder = logged(() -> Witnessed.ASKED.invoker().yes(new ArrayList<>()));
        Witness.configure(null);
        List<String> none = logged(() -> Witnessed.TICK.invoker().ping(new ArrayList<>()));
        check("witness: named by its field, an event has every firing said, and the others nothing; named by its holder too; off again, nothing",
                named.stream().filter(l -> l.contains("[Witness] SelfTest.Witnessed.TICK([]) 1 listener")).count() == 10
                        && named.stream().noneMatch(l -> l.contains("ASKED") || l.contains("folded"))
                        && byHolder.stream().anyMatch(l -> l.contains("[Witness] SelfTest.Witnessed.ASKED(")) && none.isEmpty());
    }

    /** The interaction events: their shapes, Fabric's whole module, and what's asked of them without a game. */
    private static void interaction() throws IOException {
        conformance("interaction events", FABRIC_INTERACTION, 58);
        check("interaction events with nobody listening pass: PASS, null, false, true as Fabric's",
                net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(null, null, null, null) == net.minecraft.world.InteractionResult.PASS
                        && net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.invoker().interact(null, null, null) == net.minecraft.world.InteractionResult.PASS
                        && net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker().interact(null, null, null, null, null) == net.minecraft.world.InteractionResult.PASS
                        && net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.invoker().interact(null, null, null, null, null) == net.minecraft.world.InteractionResult.PASS
                        && net.fabricmc.fabric.api.event.player.BlockEvents.USE_ITEM_ON.invoker().useItemOn(null, null, null, null, null, null, null) == null
                        && net.fabricmc.fabric.api.event.player.BlockEvents.USE_WITHOUT_ITEM.invoker().useWithoutItem(null, null, null, null, null) == null
                        && net.fabricmc.fabric.api.event.player.ItemEvents.USE.invoker().use(null, null, null) == null
                        && net.fabricmc.fabric.api.event.player.ItemEvents.USE_ON.invoker().useOn(null) == null
                        && net.fabricmc.fabric.api.event.player.PlayerPickItemEvents.BLOCK.invoker().onPickItemFromBlock(null, null, null, false) == null
                        && net.fabricmc.fabric.api.event.player.PlayerPickItemEvents.ENTITY.invoker().onPickItemFromEntity(null, null, false) == null
                        && !net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback.EVENT.invoker().onClientPlayerPreAttack(null, null, 0)
                        && net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents.ALLOW.invoker().allowScroll(null, 0, 1, 0, 0));
        List<String> asked = new ArrayList<>();
        net.fabricmc.fabric.api.event.player.ItemEvents.USE.register((l, pl, h) -> {
            asked.add("first");
            return null;
        });
        net.fabricmc.fabric.api.event.player.ItemEvents.USE.register((l, pl, h) -> net.minecraft.world.InteractionResult.FAIL);
        net.fabricmc.fabric.api.event.player.ItemEvents.USE.register((l, pl, h) -> {
            asked.add("never");
            return net.minecraft.world.InteractionResult.SUCCESS;
        });
        net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((pl, l, h) -> net.minecraft.world.InteractionResult.PASS);
        net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((pl, l, h) -> net.minecraft.world.InteractionResult.CONSUME);
        net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents.ALLOW.register((i, o, n, x, y) -> n != 4);
        net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents.ALLOW.register((i, o, n, x, y) -> {
            asked.add("allow " + n);
            return true;
        });
        check("ItemEvents: the first answer not null, the rest not asked; UseItemCallback: the first not PASS; ALLOW stops at a false",
                net.fabricmc.fabric.api.event.player.ItemEvents.USE.invoker().use(null, null, null) == net.minecraft.world.InteractionResult.FAIL
                        && net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.invoker().interact(null, null, null) == net.minecraft.world.InteractionResult.CONSUME
                        && !net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents.ALLOW.invoker().allowScroll(null, 0, 4, 0, 0)
                        && net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents.ALLOW.invoker().allowScroll(null, 0, 5, 0, 0)
                        && asked.equals(List.of("first", "allow 5")));
        check("fake players: Fabric's UUID, and a null level or profile refused in Fabric's words",
                net.fabricmc.fabric.api.entity.FakePlayer.DEFAULT_UUID.toString().equals("41c82c87-7afb-4024-ba57-13d2c99cae77")
                        && throwsWith(() -> net.fabricmc.fabric.api.entity.FakePlayer.get((net.minecraft.server.level.ServerLevel) null), "Level may not be null.")
                        && throwsWith(() -> net.fabricmc.fabric.api.entity.FakePlayer.get(null, null), "Level may not be null."));
    }

    /** The items' default components, bound as a server binds them as it loads: stacks need them. */
    private static void itemsBound() {
        net.minecraft.core.HolderLookup.Provider world = net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(net.minecraft.data.registries.VanillaRegistries.createReloadableLookup(world))
                .forEach(net.minecraft.core.component.DataComponentInitializers.PendingComponents::apply);
    }

    /** A storage of one item variant, up to ten: what the transactions are tried on. */
    private static final class Ten extends net.fabricmc.fabric.api.transfer.v1.storage.base.SingleVariantStorage<
            net.fabricmc.fabric.api.transfer.v1.item.ItemVariant> {
        int finalCommits;

        @Override
        protected net.fabricmc.fabric.api.transfer.v1.item.ItemVariant getBlankVariant() {
            return net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.blank();
        }

        @Override
        protected long getCapacity(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant variant) {
            return 10;
        }

        @Override
        protected void onFinalCommit() {
            finalCommits++;
        }
    }

    /** Fabric API's transactions: commit, abort, nesting, the callbacks' order, and Fabric's refusals. */
    private static void transactions() {
        net.fabricmc.fabric.api.transfer.v1.item.ItemVariant dirt = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.DIRT);
        Ten ten = new Ten();
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            ten.insert(dirt, 4, tx);
            tx.commit();
        }
        long committed = ten.getAmount();
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            ten.insert(dirt, 3, tx);
            tx.abort();
        }
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            ten.insert(dirt, 2, tx);
        }
        check("transactions: a commit keeps what was done (once told, at the end), an abort or a close undoes it",
                committed == 4 && ten.getAmount() == 4 && ten.variant.equals(dirt) && ten.finalCommits == 1);

        long inner;
        long afterNestedAbort;
        try (var outer = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            ten.extract(dirt, 1, outer);
            try (var nested = outer.openNested()) {
                ten.extract(dirt, 3, nested);
                inner = ten.getAmount();
            }
            afterNestedAbort = ten.getAmount();
            try (var nested = outer.openNested()) {
                ten.insert(dirt, 5, nested);
                nested.commit();
            }
            outer.abort();
        }
        check("transactions: a nested abort puts back what it did, the outer's own kept; a nested commit is undone by the outer abort",
                inner == 0 && afterNestedAbort == 3 && ten.getAmount() == 4 && ten.finalCommits == 1);

        Ten untouched = new Ten();
        long nestedOnly;
        try (var outer = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            try (var nested = outer.openNested()) {
                untouched.insert(dirt, 6, nested);
                nested.commit();
            }
            nestedOnly = untouched.getAmount();
            outer.abort();
        }
        check("transactions: what only a nested transaction did, committed, is the outer's to keep or undo (its abort undoes it, nobody told)",
                nestedOnly == 6 && untouched.getAmount() == 0 && untouched.variant.isBlank() && untouched.finalCommits == 0);

        List<String> order = new ArrayList<>();
        try (var outer = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            outer.addCloseCallback((t, r) -> order.add("outer a " + r));
            outer.addOuterCloseCallback(r -> order.add("outer-close 1 " + r));
            try (var nested = outer.openNested()) {
                nested.addCloseCallback((t, r) -> order.add("nested a " + r));
                nested.addCloseCallback((t, r) -> order.add("nested b " + r));
                nested.addOuterCloseCallback(r -> order.add("outer-close 2 " + r + " " + net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.getLifecycle()));
                nested.commit();
            }
            outer.addCloseCallback((t, r) -> order.add("outer b " + r + " " + t.nestingDepth()));
            outer.commit();
        }
        check("transactions: close callbacks last to first, nested as they close; outer close callbacks after, last to first, while OUTER_CLOSING",
                order.equals(List.of("nested b COMMITTED", "nested a COMMITTED", "outer b COMMITTED 0", "outer a COMMITTED",
                        "outer-close 2 COMMITTED OUTER_CLOSING", "outer-close 1 COMMITTED")));

        boolean refusals;
        try (var outer = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            var nested = outer.openNested();
            refusals = throwsWith(net.fabricmc.fabric.api.transfer.v1.transaction.Transaction::openOuter, "An outer transaction is already active on this thread.")
                    && throwsWith(outer::commit, "Transaction function was called on a transaction with depth 0, but the current transaction has depth 1.")
                    && throwsWith(() -> outer.getOpenTransaction(2), "There is no open transaction for nesting depth 2")
                    && throwsWith(() -> outer.getOpenTransaction(-1), "Nesting depth may not be negative.")
                    && net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.getCurrentUnsafe() == nested
                    && net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.isOpen();
            nested.abort();
            refusals &= throwsWith(nested::commit, "Transaction function was called on a transaction with depth 1, but the current transaction has depth 0.")
                    && throwsWith(() -> ten.insert(dirt, 1, null), "");
        }
        boolean thread = false;
        try (var outer = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            Throwable[] seen = new Throwable[1];
            Thread other = new Thread(() -> {
                try {
                    outer.openNested();
                } catch (Throwable t) {
                    seen[0] = t;
                }
            }, "another");
            other.start();
            try {
                other.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            thread = seen[0] != null && String.valueOf(seen[0].getMessage()).startsWith("Attempted to access transaction state from thread another,");
        }
        check("transactions: refused as Fabric refuses (a second outer, a call on one not innermost, depths out of range, another thread), in Fabric's words",
                refusals && thread && !net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.isOpen()
                        && net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.getLifecycle() == net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.Lifecycle.NONE);
        List<String> thrown = new ArrayList<>();
        try (var outer = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            outer.addCloseCallback((t, r) -> thrown.add("ran"));
            outer.addCloseCallback((t, r) -> {
                throw new IllegalStateException("boom");
            });
            outer.commit();
        } catch (RuntimeException e) {
            thrown.add(e.getMessage() + " / " + e.getCause().getMessage());
        }
        check("transactions: a callback's exception lets the others run, then is thrown, wrapped in Fabric's words",
                thrown.equals(List.of("ran", "Encountered an exception while invoking a transaction close callback. / boom"))
                        && !net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.isOpen());
    }

    /** A container's storage: into and out of a SimpleContainer, as much as fits, undone by an abort. */
    private static void containerStorage() {
        var dirt = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.DIRT);
        var stone = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.STONE);
        net.minecraft.world.SimpleContainer box = new net.minecraft.world.SimpleContainer(3);
        box.setItem(1, new net.minecraft.world.item.ItemStack(Items.STONE, 60));
        var storage = net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(box, null);
        long in;
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            in = storage.insert(dirt, 100, tx);
            tx.commit();
        }
        check("container storage: as much as fits goes in, each slot to its stack's size (64 + 64 of 100 into the free two)",
                in == 100 && box.getItem(0).is(Items.DIRT) && box.getItem(0).getCount() == 64 && box.getItem(2).getCount() == 36
                        && box.getItem(1).getCount() == 60 && storage.getSlots().size() == 3 && storage.getSlot(1).getResource().equals(stone));
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            long out = storage.extract(dirt, 70, tx);
            long more = storage.insert(stone, 10, tx);
            check("container storage: extract takes no more than it's asked; both go slot by slot, in order, as Fabric's combined storage",
                    out == 70 && more == 10 && box.getItem(0).is(Items.STONE) && box.getItem(0).getCount() == 10
                            && box.getItem(1).getCount() == 60 && box.getItem(2).getCount() == 30);
            tx.abort();
        }
        check("container storage: aborted, every slot is as it was, the same stacks",
                box.getItem(0).getCount() == 64 && box.getItem(1).getCount() == 60 && box.getItem(2).getCount() == 36 && box.getItem(2).is(Items.DIRT));
        long moved = net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil.move(storage,
                net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(new net.minecraft.world.SimpleContainer(1), null),
                v -> v.equals(stone), 5, null);
        check("StorageUtil.move: only what the filter lets through, no more than asked",
                moved == 5 && box.getItem(1).getCount() == 55
                        && net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(box, null) == storage);
        check("container storage: a blank or negative ask is refused as Fabric refuses it",
                throwsWith(() -> storage.insert(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.blank(), 1, null), "")
                        && throwsWith(() -> net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions.notNegative(-1),
                                "Amount may not be negative, but it is: -1"));
    }

    /** Item and fluid variants: one per item, equal by components, what Fabric says they are. */
    private static void variants() {
        var dirt = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.DIRT);
        net.minecraft.world.item.ItemStack named = new net.minecraft.world.item.ItemStack(Items.DIRT, 3);
        named.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Gold"));
        var gold = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(named);
        check("item variants: one per item without components; with them, equal by them, never to the plain one",
                dirt == net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(new net.minecraft.world.item.ItemStack(Items.DIRT, 5))
                        && gold.equals(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(named.copy()))
                        && gold.hashCode() == net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(named.copy()).hashCode()
                        && !gold.equals(dirt) && gold.isOf(Items.DIRT) && gold.hasComponents() && !dirt.hasComponents()
                        && gold.matches(named) && !dirt.matches(named) && gold.getComponents().get(DataComponents.CUSTOM_NAME) != null);
        net.minecraft.world.item.ItemStack back = gold.toStack(7);
        check("item variants: a stack made of one has its components and the count asked; blank is air",
                back.getCount() == 7 && back.getHoverName().getString().equals("Gold")
                        && net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.blank().isBlank()
                        && net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(net.minecraft.world.item.ItemStack.EMPTY).isBlank()
                        && net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.DIRT, gold.getComponentsPatch()).equals(gold) && dirt.getItem() == Items.DIRT);
        var water = net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.WATER);
        // 26.4 has no flowing fluids of their own: water flows as water
        check("fluid variants: a flowing fluid (where the game has one) is its source's; empty is blank",
                BuiltInRegistries.FLUID.getOptional(Identifier.withDefaultNamespace("flowing_water"))
                        .map(f -> net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(f) == water).orElse(true)
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.blank().isBlank()
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.EMPTY).isBlank()
                        && water.isOf(net.minecraft.world.level.material.Fluids.WATER) && !water.isBlank());
        check("fluid attributes: water's and lava's handlers as Fabric's (lava's light 15, 1300 K, 6000 thick without a level; water's 300 K, 1000)",
                net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getLuminance(
                        net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.LAVA)) == 15
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getTemperature(
                        net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.LAVA)) == 1300
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getViscosity(
                        net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.LAVA), null)
                        == net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.LAVA_VISCOSITY
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getViscosity(water, null) == 1000
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getTemperature(water) == 300
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getName(water).getString().equals("Water")
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.isLighterThanAir(water) == false);
    }

    /** A context for the stack in a container's one slot: what the item becomes, it becomes there. */
    private static net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext inSlot(net.minecraft.world.SimpleContainer c) {
        return net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext.ofSingleSlot(
                net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(c, null).getSlot(0));
    }

    /** Fabric's own registrations for the game's vessels: buckets, bottles, cauldrons, shulker boxes. */
    private static void vessels() {
        var water = net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.WATER);
        net.minecraft.world.SimpleContainer held = new net.minecraft.world.SimpleContainer(new net.minecraft.world.item.ItemStack(Items.WATER_BUCKET));
        var full = inSlot(held).find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM);
        var view = full == null ? null : full.iterator().next();
        boolean seen = view != null && view.getResource().equals(water) && view.getAmount() == 81000;
        long drained;
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            drained = full == null ? -1 : full.extract(water, net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET, tx);
            tx.commit();
        }
        check("buckets: a water bucket holds a bucket of water (81000), and drained it's an empty bucket",
                seen && drained == 81000 && held.getItem(0).is(Items.BUCKET) && held.getItem(0).getCount() == 1);
        long filled;
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            filled = inSlot(held).find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM)
                    .insert(net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.LAVA), 81000, tx);
            tx.commit();
        }
        check("buckets: an empty bucket takes a bucket of lava, and is a lava bucket", filled == 81000 && held.getItem(0).is(Items.LAVA_BUCKET));
        net.minecraft.world.SimpleContainer bottle = new net.minecraft.world.SimpleContainer(new net.minecraft.world.item.ItemStack(Items.GLASS_BOTTLE));
        long poured;
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            poured = inSlot(bottle).find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM).insert(water, 81000, tx);
            tx.commit();
        }
        var potion = inSlot(bottle).find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM);
        check("bottles: a glass bottle takes a third of a bucket of water (27000), and is a water bottle, holding it",
                poured == 27000 && bottle.getItem(0).is(Items.POTION) && potion != null && potion.iterator().next().getAmount() == 27000
                        && potion.iterator().next().getResource().equals(water));
        var constant = net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext.withConstant(new net.minecraft.world.item.ItemStack(Items.WATER_BUCKET));
        long fromConstant;
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            fromConstant = constant.find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM).extract(water, 81000, tx);
            tx.commit();
        }
        check("a constant context gives what's asked and stays as it was, as Fabric's",
                fromConstant == 81000 && constant.getItemVariant().isOf(Items.WATER_BUCKET)
                        && constant.getMainSlot().insert(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.DIRT), 1, null) == 0);
        var cauldron = net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent.getForBlock(Blocks.WATER_CAULDRON);
        check("cauldrons: the game's three, as Fabric registers them (water in thirds, by its level); a block again is its registration",
                cauldron.fluid == net.minecraft.world.level.material.Fluids.WATER && cauldron.amountPerLevel == 27000 && cauldron.maxLevel == 3
                        && net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent.getForFluid(net.minecraft.world.level.material.Fluids.LAVA).block == Blocks.LAVA_CAULDRON
                        && net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent.getForBlock(Blocks.CAULDRON).fluid == net.minecraft.world.level.material.Fluids.EMPTY
                        && net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent.registerCauldron(Blocks.WATER_CAULDRON,
                                net.minecraft.world.level.material.Fluids.LAVA, 1, null) == cauldron
                        && throwsWith(() -> net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent.registerCauldron(
                                Blocks.STONE, net.minecraft.world.level.material.Fluids.LAVA, 1, null), "Fluid already has a mapping for a different block."));
        net.minecraft.world.SimpleContainer shulker = new net.minecraft.world.SimpleContainer(new net.minecraft.world.item.ItemStack(Items.SHULKER_BOX));
        long packed;
        long boxed;
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            var inside = inSlot(shulker).find(net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.ITEM);
            packed = inside.insert(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.DIRT), 100, tx);
            boxed = inside.insert(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.SHULKER_BOX), 1, tx);
            tx.commit();
        }
        var contents = shulker.getItem(0).get(DataComponents.CONTAINER);
        check("shulker boxes: items go into the box's contents, never a shulker box",
                packed == 100 && boxed == 0 && shulker.getItem(0).is(Items.SHULKER_BOX) && contents != null
                        && contents.nonEmptyItemCopyStream().mapToInt(net.minecraft.world.item.ItemStack::getCount).sum() == 100);
    }

    /** The lookups: one per id and classes, Fabric's refusals, the first provider kept. */
    private static void lookups() {
        Identifier id = Identifier.fromNamespaceAndPath("selftest", "lookup");
        var items = net.fabricmc.fabric.api.lookup.v1.item.ItemApiLookup.get(id, String.class, Integer.class);
        items.registerForItems((stack, n) -> "first " + n, Items.DIRT);
        items.registerForItems((stack, n) -> "second " + n, Items.DIRT, Items.STONE);
        items.registerFallback((stack, n) -> stack.is(Items.APPLE) ? "fallback" : null);
        check("item lookups: the same for the same id and classes; the first provider for an item is kept; fallbacks after",
                items == net.fabricmc.fabric.api.lookup.v1.item.ItemApiLookup.get(id, String.class, Integer.class)
                        && "first 1".equals(items.find(new net.minecraft.world.item.ItemStack(Items.DIRT), 1))
                        && "second 2".equals(items.find(new net.minecraft.world.item.ItemStack(Items.STONE), 2))
                        && "fallback".equals(items.find(new net.minecraft.world.item.ItemStack(Items.APPLE), 3))
                        && items.find(new net.minecraft.world.item.ItemStack(Items.GLASS), 4) == null
                        && items.getId().equals(id) && items.apiClass() == String.class && items.contextClass() == Integer.class);
        check("lookups: an id taken with other classes, a null, or nothing to register for is refused in Fabric's words",
                throwsWith(() -> net.fabricmc.fabric.api.lookup.v1.item.ItemApiLookup.get(id, Object.class, Integer.class),
                        "Lookup with id selftest:lookup is already registered with api class java.lang.String and context class java.lang.Integer."
                                + " It can't be registered with api class java.lang.Object and context class java.lang.Integer.")
                        && throwsWith(() -> items.registerForItems((s, n) -> "x"), "Must register at least one ItemLike instance with an ItemApiProvider.")
                        && throwsWith(() -> items.registerForItems(null, Items.DIRT), "ItemApiProvider may not be null.")
                        && throwsWith(() -> items.find(null, 1), "ItemStack may not be null.")
                        && throwsWith(() -> items.registerSelf(Items.DIRT), "Failed to register self-implementing items."));
        var blocks = net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup.get(id, String.class, Integer.class);
        net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup.BlockApiProvider<String, Integer> one = (l, p, s, b, n) -> "one";
        blocks.registerForBlocks(one, Blocks.CHEST);
        blocks.registerForBlocks((l, p, s, b, n) -> "two", Blocks.CHEST);
        check("block lookups: their own map, by id apart from items'; the first provider for a block kept; Fabric's refusals",
                blocks.getProvider(Blocks.CHEST) == one && blocks.getProvider(Blocks.STONE) == null
                        && throwsWith(() -> blocks.registerForBlocks(one), "Must register at least one Block instance with a BlockApiProvider.")
                        && throwsWith(() -> blocks.find(null, null, null, null, 1), "Level may not be null.")
                        && throwsWith(() -> blocks.registerForBlockEntities((b, n) -> "x"), "Must register at least one BlockEntityType instance with a BlockEntityApiProvider.")
                        && throwsWith(() -> net.fabricmc.fabric.api.lookup.v1.block.BlockApiCache.create(blocks, null, net.minecraft.core.BlockPos.ZERO),
                                "ServerLevel may not be null."));
        var entities = net.fabricmc.fabric.api.lookup.v1.entity.EntityApiLookup.get(id, String.class, Integer.class);
        net.fabricmc.fabric.api.lookup.v1.entity.EntityApiLookup.EntityApiProvider<String, Integer> pig = (e, n) -> "pig";
        entities.registerForTypes(pig, net.minecraft.world.entity.EntityTypes.PIG);
        entities.registerForTypes((e, n) -> "other", net.minecraft.world.entity.EntityTypes.PIG);
        check("entity lookups: the first provider for a type kept; Fabric's refusals",
                entities.getProvider(net.minecraft.world.entity.EntityTypes.PIG) == pig
                        && throwsWith(() -> entities.registerForTypes(pig), "Must register at least one EntityType instance with an EntityApiProvider.")
                        && throwsWith(() -> entities.find(null, 1), "Entity may not be null."));
        var map = net.fabricmc.fabric.api.lookup.v1.custom.ApiProviderMap.<String, String>create();
        check("ApiProviderMap: putIfAbsent keeps the first, nulls refused in Fabric's words",
                map.putIfAbsent("a", "1") == null && "1".equals(map.putIfAbsent("a", "2")) && "1".equals(map.get("a"))
                        && throwsWith(() -> map.get(null), "Key may not be null.") && throwsWith(() -> map.putIfAbsent("b", null), "Provider may not be null."));
        var lookups = net.fabricmc.fabric.api.lookup.v1.custom.ApiLookupMap.<Object>create((i, a, c) -> i + " " + a.getSimpleName());
        Object made = lookups.getLookup(id, String.class, Integer.class);
        check("ApiLookupMap: one lookup per id, made once, listed; other classes refused",
                made == lookups.getLookup(id, String.class, Integer.class) && "selftest:lookup String".equals(made)
                        && lookups.iterator().hasNext() && throwsWith(() -> lookups.getLookup(id, Object.class, Integer.class), "is already registered"));
    }

    /** Fabric API 0.170.0's public members of the fluid rendering module, whole (javap'd). */
    private static final String FABRIC_FLUIDS = """
                net/fabricmc/fabric/api/client/render/fluid/v1/FluidRenderHandler renderFluid(Lnet/minecraft/client/renderer/block/FluidRenderer;Lnet/minecraft/core/BlockPos;Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/client/renderer/block/FluidRenderer$Output;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/material/FluidState;)V
                net/fabricmc/fabric/api/client/render/fluid/v1/FluidRendering static render(Lnet/minecraft/client/renderer/block/FluidRenderer;Lnet/fabricmc/fabric/api/client/render/fluid/v1/FluidRenderHandler;Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/client/renderer/block/FluidRenderer$Output;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/material/FluidState;Lnet/fabricmc/fabric/api/client/render/fluid/v1/FluidRendering$DefaultRenderer;)V
                net/fabricmc/fabric/api/client/render/fluid/v1/FluidRendering$DefaultRenderer render(Lnet/minecraft/client/renderer/block/FluidRenderer;Lnet/fabricmc/fabric/api/client/render/fluid/v1/FluidRenderHandler;Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/client/renderer/block/FluidRenderer$Output;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/material/FluidState;)V
                net/fabricmc/fabric/api/client/render/fluid/v1/FluidRenderingRegistry static get(Lnet/minecraft/world/level/material/Fluid;)Lnet/fabricmc/fabric/api/client/render/fluid/v1/FluidRenderHandler;
                net/fabricmc/fabric/api/client/render/fluid/v1/FluidRenderingRegistry static getOverride(Lnet/minecraft/world/level/material/Fluid;)Lnet/fabricmc/fabric/api/client/render/fluid/v1/FluidRenderHandler;
                net/fabricmc/fabric/api/client/render/fluid/v1/FluidRenderingRegistry static isBlockTransparent(Lnet/minecraft/world/level/block/Block;)Z
                net/fabricmc/fabric/api/client/render/fluid/v1/FluidRenderingRegistry static register(Lnet/minecraft/world/level/material/Fluid;Lnet/minecraft/client/renderer/block/FluidModel$Unbaked;)V
                net/fabricmc/fabric/api/client/render/fluid/v1/FluidRenderingRegistry static register(Lnet/minecraft/world/level/material/Fluid;Lnet/minecraft/client/renderer/block/FluidModel$Unbaked;Lnet/fabricmc/fabric/api/client/render/fluid/v1/FluidRenderHandler;)V
                net/fabricmc/fabric/api/client/render/fluid/v1/FluidRenderingRegistry static setBlockTransparency(Lnet/minecraft/world/level/block/Block;Z)V
            """;

    /** Fabric API 0.170.0's public members of its blocks' tints by factory and the submit API's two records (javap'd). */
    private static final String FABRIC_TINTS_AND_SUBMITS = """
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit <init>(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Ljava/util/function/Function;Ljava/util/List;Lnet/fabricmc/fabric/api/client/renderer/v1/mesh/Mesh;[IIIILcom/mojang/blaze3d/vertex/PoseStack$Pose;)V
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit distanceToCameraSq()F
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit equals(Ljava/lang/Object;)Z
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit featureType()Lnet/minecraft/client/renderer/feature/FeatureRendererType;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit hashCode()I
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit lightCoords()I
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit mesh()Lnet/fabricmc/fabric/api/client/renderer/v1/mesh/Mesh;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit modelParts()Ljava/util/List;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit overlayCoords()I
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit pose()Lcom/mojang/blaze3d/vertex/PoseStack$Pose;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit renderTypeFunction()Ljava/util/function/Function;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit sheetedDecalPose()Lcom/mojang/blaze3d/vertex/PoseStack$Pose;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit field TYPE Lnet/minecraft/client/renderer/feature/FeatureRendererType;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit tintColor()I
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit tintLayers()[I
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedBlockModelSubmit toString()Ljava/lang/String;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit <init>(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/world/item/ItemDisplayContext;III[ILjava/util/List;Lnet/fabricmc/fabric/api/client/renderer/v1/mesh/MeshView;Lnet/minecraft/client/renderer/item/ItemStackRenderState$FoilType;)V
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit displayContext()Lnet/minecraft/world/item/ItemDisplayContext;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit distanceToCameraSq()F
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit equals(Ljava/lang/Object;)Z
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit featureType()Lnet/minecraft/client/renderer/feature/FeatureRendererType;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit foilType()Lnet/minecraft/client/renderer/item/ItemStackRenderState$FoilType;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit hashCode()I
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit lightCoords()I
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit mesh()Lnet/fabricmc/fabric/api/client/renderer/v1/mesh/MeshView;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit outlineColor()I
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit overlayCoords()I
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit pose()Lcom/mojang/blaze3d/vertex/PoseStack$Pose;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit quads()Ljava/util/List;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit field TYPE Lnet/minecraft/client/renderer/feature/FeatureRendererType;
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit tintLayers()[I
                net/fabricmc/fabric/api/client/renderer/v1/render/submit/ExtendedItemSubmit toString()Ljava/lang/String;
                net/fabricmc/fabric/api/client/rendering/v1/BlockColorRegistry static getFactory(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/fabricmc/fabric/api/client/rendering/v1/BlockTintsFactory;
                net/fabricmc/fabric/api/client/rendering/v1/BlockColorRegistry static register(Ljava/util/List;[Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/client/rendering/v1/BlockColorRegistry static register(Lnet/fabricmc/fabric/api/client/rendering/v1/BlockTintsFactory;[Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/client/rendering/v1/BlockTintsFactory collect(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;Lit/unimi/dsi/fastutil/ints/IntList;)V
            """;

    /**
     * Fluid rendering (Fabric's whole module) and blocks' tints: the shapes, then what can be asked
     * without a game running. Drawing itself (the hooks in the game's renderers, a registered
     * model baked) is the real client's: the bench's dyes mod.
     */
    private static void dyes() throws IOException {
        conformance("fluid rendering", FABRIC_FLUIDS, 9);
        conformance("blocks' tints and the submit records", FABRIC_TINTS_AND_SUBMITS, 36);
        var water = net.minecraft.world.level.material.Fluids.WATER;
        var lava = net.minecraft.world.level.material.Fluids.LAVA;
        var fluids = net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.class;
        var standard = net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.get(water);
        check("a fluid's handler is the default until one is registered (the same for every fluid), and there's no override",
                standard != null && standard == net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.get(lava)
                        && net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.getOverride(water) == null);
        List<String> drawn = new ArrayList<>();
        // the game's renderer, as far as it goes here: it says whether the head's hook would let the handler draw
        var renderer = new net.minecraft.client.renderer.block.FluidRenderer(null) {
            @Override
            public void tesselate(net.minecraft.client.renderer.block.BlockAndTintGetter level, net.minecraft.core.BlockPos pos,
                                  Output output, BlockState state, net.minecraft.world.level.material.FluidState fluid) {
                drawn.add("game" + (Dyes.tesselate(this, level, pos, output, state, fluid) ? " (and the handler again)" : ""));
            }
        };
        var still = water.defaultFluidState();
        var air = Blocks.AIR.defaultBlockState();
        standard.renderFluid(renderer, null, null, null, air, still);
        check("the default handler, on its own, has the game's renderer draw, its head left alone (no handler asked again)",
                drawn.equals(List.of("game")));
        drawn.clear();
        net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandler counting = new net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandler() {
            @Override
            public void renderFluid(net.minecraft.client.renderer.block.FluidRenderer r, net.minecraft.core.BlockPos pos,
                                    net.minecraft.client.renderer.block.BlockAndTintGetter level, net.minecraft.client.renderer.block.FluidRenderer.Output out,
                                    BlockState state, net.minecraft.world.level.material.FluidState fluid) {
                drawn.add("handler");
                net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandler.super.renderFluid(r, pos, level, out, state, fluid);
            }
        };
        var model = new net.minecraft.client.renderer.block.FluidModel.Unbaked(
                new net.minecraft.client.resources.model.sprite.Material(Identifier.withDefaultNamespace("block/water_still")),
                new net.minecraft.client.resources.model.sprite.Material(Identifier.withDefaultNamespace("block/water_flow")), null, null);
        net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.register(water, model, counting);
        check("a handler registered is the fluid's, and its override; another fluid keeps the default",
                net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.get(water) == counting
                        && net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.getOverride(water) == counting
                        && net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.get(lava) == standard
                        && net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.getOverride(lava) == null);
        boolean cancelled = Dyes.tesselate(renderer, null, null, null, air, still);
        check("at the game's renderer's head, the fluid's handler draws (the game's code skipped), and its default is the game's again",
                cancelled && drawn.equals(List.of("handler", "game")));
        drawn.clear();
        net.fabricmc.fabric.api.client.render.fluid.v1.FluidRendering.render(renderer, counting, null, null, null, air, still,
                new net.fabricmc.fabric.api.client.render.fluid.v1.FluidRendering.DefaultRenderer() {
                    @Override
                    public void render(net.minecraft.client.renderer.block.FluidRenderer r, net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandler h,
                                       net.minecraft.client.renderer.block.BlockAndTintGetter level, net.minecraft.core.BlockPos pos,
                                       net.minecraft.client.renderer.block.FluidRenderer.Output out, BlockState state, net.minecraft.world.level.material.FluidState fluid) {
                        drawn.add("handed over" + (h == counting ? ", with its handler" : ""));
                        net.fabricmc.fabric.api.client.render.fluid.v1.FluidRendering.DefaultRenderer.super.render(r, h, level, pos, out, state, fluid);
                    }
                });
        check("FluidRendering.render: the handler's default is the renderer handed over (told the handler), whose own default is the game's",
                drawn.equals(List.of("handler", "handed over, with its handler", "game")));
        drawn.clear();
        counting.renderFluid(renderer, null, null, null, air, still);
        check("once FluidRendering.render returns, a handler's default is the game's again", drawn.equals(List.of("handler", "game")));
        check("registering refuses nulls, in Fabric's words",
                throwsWith(() -> net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.register(null, model), "fluid cannot be null")
                        && throwsWith(() -> net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.register(lava, null), "model cannot be null")
                        && throwsWith(() -> net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.register(lava, model, null), "renderer cannot be null")
                        && net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.getOverride(lava) == null);
        check("a fluid's overlay shows against glass-like blocks and leaves, not stone",
                net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.isBlockTransparent(Blocks.GLASS)
                        && net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.isBlockTransparent(Blocks.ICE)
                        && net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.isBlockTransparent(Blocks.OAK_LEAVES)
                        && !net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.isBlockTransparent(Blocks.STONE));
        net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.setBlockTransparency(Blocks.STONE, true);
        net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.setBlockTransparency(Blocks.GLASS, false);
        check("as set, either way", net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.isBlockTransparent(Blocks.STONE)
                && !net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry.isBlockTransparent(Blocks.GLASS)
                && Dyes.overlaid(Blocks.STONE) && !Dyes.overlaid(Blocks.GLASS));
        check("the fluids' registry is Fabric's shape: final, not to be made", java.lang.reflect.Modifier.isFinal(fluids.getModifiers())
                && fluids.getDeclaredConstructors().length == 1 && java.lang.reflect.Modifier.isPrivate(fluids.getDeclaredConstructors()[0].getModifiers()));

        // blocks' tints: the game's way waits for the game's BlockColors; a factory is one way or the other
        net.minecraft.client.color.block.BlockTintSource green = net.minecraft.client.color.block.BlockTintSources.constant(0xFF00FF00);
        net.fabricmc.fabric.api.client.rendering.v1.BlockTintsFactory factory = (state, level, pos, tints) -> tints.add(0xFF0000FF);
        net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry.register(List.of(green), Blocks.BRICKS);
        net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry.register(factory, Blocks.COBBLESTONE);
        check("a block can't have both, whichever came first, in Fabric's words",
                throwsWith(() -> net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry.register(factory, Blocks.BRICKS),
                        "A static block color provider for the block: Block{minecraft:bricks} has already been registered and as such no dynamic usage is allowed!")
                        && throwsWith(() -> net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry.register(List.of(green), Blocks.COBBLESTONE),
                        "A dynamic block color factory for the block Block{minecraft:cobblestone} has already been registered and as such no static usage is allowed!"));
        check("the factory is the block's (any state), none for another",
                net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry.getFactory(Blocks.COBBLESTONE.defaultBlockState()) == factory
                        && net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry.getFactory(Blocks.BRICKS.defaultBlockState()) == null);
        var colors = new net.minecraft.client.color.block.BlockColors();
        Dyes.colors(colors);
        Dyes.colors(new net.minecraft.client.color.block.BlockColors());
        check("the game's BlockColors, once made, has what waited (the first one made only)",
                colors.getTintSources(Blocks.BRICKS.defaultBlockState()).equals(List.of(green))
                        && colors.getTintSources(Blocks.COBBLESTONE.defaultBlockState()).isEmpty());
        net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry.register(List.of(green), Blocks.STONE_BRICKS);
        check("after, the game's way goes straight to it; a factory for a block it tints is refused",
                colors.getTintSources(Blocks.STONE_BRICKS.defaultBlockState()).equals(List.of(green))
                        && throwsWith(() -> net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry.register(factory, Blocks.STONE_BRICKS),
                        "A static block color provider for the block: Block{minecraft:stone_bricks}"));

        // the submit API's records: Fabric's shapes, for a renderer that draws them (Sodium's)
        var pose = new com.mojang.blaze3d.vertex.PoseStack().last();
        var block = new net.fabricmc.fabric.api.client.renderer.v1.render.submit.ExtendedBlockModelSubmit(pose, l -> null, List.of(),
                null, new int[] {1}, 15728880, 0, -1, null);
        var item = new net.fabricmc.fabric.api.client.renderer.v1.render.submit.ExtendedItemSubmit(pose, net.minecraft.world.item.ItemDisplayContext.GUI,
                15728880, 0, 0, new int[0], List.of(), null, net.minecraft.client.renderer.item.ItemStackRenderState.FoilType.NONE);
        check("the submits are of their own feature types, named as Fabric names them",
                block.featureType() == net.fabricmc.fabric.api.client.renderer.v1.render.submit.ExtendedBlockModelSubmit.TYPE
                        && item.featureType() == net.fabricmc.fabric.api.client.renderer.v1.render.submit.ExtendedItemSubmit.TYPE
                        && "Extended Block Model".equals(block.featureType().name()) && "Extended Item".equals(item.featureType().name())
                        && block.featureType().id() != item.featureType().id());
        check("a block's submit is as far as the block's middle, an item's as its origin, from the camera",
                block.distanceToCameraSq() == 0.75f && item.distanceToCameraSq() == 0f && block.lightCoords() == 15728880);
    }

    /** The modules Embroidery says it brings whole (FabricLoader answers isModLoaded by them) are the ones checked whole. */
    private static void wholeModules() throws IOException {
        Set<String> listed = new HashSet<>(resource("META-INF/embroidery/modules.txt").lines()
                .map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList());
        check("the modules Embroidery says are whole (" + String.join(", ", new java.util.TreeSet<>(listed)) + ") are those checked whole",
                listed.equals(WHOLE));
    }

    static boolean throwsWith(Runnable r, String part) {
        try {
            r.run();
            return false;
        } catch (RuntimeException e) {
            return String.valueOf(e.getMessage()).contains(part);
        }
    }

    /** A reload listener that does nothing; its class's name is {@code name}'s place in nothing. */
    private static PreparableReloadListener listener(String name) {
        return new PreparableReloadListener() {
            @Override
            public java.util.concurrent.CompletableFuture<Void> reload(PreparableReloadListener.SharedState state,
                    java.util.concurrent.Executor prepare, PreparableReloadListener.PreparationBarrier barrier,
                    java.util.concurrent.Executor apply) {
                return java.util.concurrent.CompletableFuture.completedFuture(null);
            }

            @Override
            public String toString() {
                return name;
            }
        };
    }

    private static void check(String what, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("ok    " + what);
        } else {
            failed++;
            System.out.println("FAIL  " + what);
        }
    }
}
