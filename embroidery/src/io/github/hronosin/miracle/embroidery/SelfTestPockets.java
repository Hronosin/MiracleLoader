package io.github.hronosin.miracle.embroidery;

import com.mojang.serialization.Codec;
import io.github.hronosin.miracle.toolchain.Phylactery;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.permission.v1.MutablePermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionEvents;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Embroidery's self-test of fabric-permission-api-v1 and fabric-data-attachment-api-v1: what each
 * does without a running game, as Fabric's code does it (its jar read with javap). The game's
 * classes bootstrapped first (SelfTest's contents()).
 */
final class SelfTestPockets {

    private SelfTestPockets() {
    }

    static void run(BiConsumer<String, Boolean> check) throws ReflectiveOperationException {
        permissions(check);
        attachments(check);
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("selftest", path);
    }

    private static boolean throwsWith(Runnable r, Class<? extends RuntimeException> kind, String message) {
        try {
            r.run();
            return false;
        } catch (RuntimeException e) {
            return kind.isInstance(e) && message.equals(e.getMessage());
        }
    }

    // --- permissions ---------------------------------------------------------------------------------

    private static void permissions(BiConsumer<String, Boolean> check) {
        check.accept("permissions: the keys are fabric's, by name",
                PermissionContext.NAME.id().equals(Identifier.fromNamespaceAndPath("fabric", "name"))
                        && PermissionContext.BLOCK_POSITION.id().toString().equals("fabric:block_position")
                        && PermissionContext.COMMAND_SOURCE_STACK.id().toString().equals("fabric:command_source_stack")
                        && PermissionContext.key(id("k")).equals(PermissionContext.key(id("k"))));
        check.accept("permissions: nulls are refused as Fabric refuses them",
                throwsWith(() -> PermissionContext.create(null, PermissionContext.Type.OTHER, PermissionLevel.ALL), NullPointerException.class, "uuid cannot be null")
                        && throwsWith(() -> PermissionContext.create(Util.NIL_UUID, null, PermissionLevel.ALL), NullPointerException.class, "type cannot be null")
                        && throwsWith(() -> PermissionContext.create(Util.NIL_UUID, PermissionContext.Type.OTHER, null), NullPointerException.class, "permissionLevel cannot be null")
                        && throwsWith(() -> PermissionContext.key(null), NullPointerException.class, "identifier cannot be null")
                        && throwsWith(() -> PermissionNode.of(null), NullPointerException.class, "key can't be null!")
                        && throwsWith(() -> PermissionNode.ofCustom(id("x"), null, o -> true), NullPointerException.class, "codec can't be null!")
                        && throwsWith(() -> PermissionNode.ofCustom("a", "b", Codec.INT, (Class<Integer>) null), NullPointerException.class, "checkedClass can't be null!"));

        UUID who = new UUID(1, 2);
        MutablePermissionContext custom = PermissionContext.create(who, PermissionContext.Type.PLAYER, PermissionLevel.GAMEMASTERS);
        custom.set(PermissionContext.NAME, "Ann");
        check.accept("permissions: a context of one's own has what was set, null taking it away",
                "Ann".equals(custom.get(PermissionContext.NAME)) && custom.keys().equals(Set.of(PermissionContext.NAME))
                        && custom.set(PermissionContext.NAME, null).keys().isEmpty() && custom.orElse(PermissionContext.NAME, "none").equals("none")
                        && custom.getPermissionContext() == custom && custom.uuid().equals(who));
        custom.set(PermissionContext.NAME, "Ann");
        MutablePermissionContext over = custom.mutable();
        over.set(PermissionContext.NAME, "Bob").set(PermissionContext.LEVEL, null);
        check.accept("permissions: a mutable copy's own keys over the context's, the context unchanged",
                "Bob".equals(over.get(PermissionContext.NAME)) && "Ann".equals(custom.get(PermissionContext.NAME))
                        && over.keys().equals(Set.of(PermissionContext.NAME)) && over.uuid().equals(who)
                        && over.permissionLevel() == PermissionLevel.GAMEMASTERS && over.type() == PermissionContext.Type.PLAYER);

        PermissionNode<Boolean> yes = PermissionNode.of("selftest", "yes");
        PermissionNode<Integer> count = PermissionNode.ofInteger(id("count"));
        check.accept("permissions: a node takes values of its type, null as null, and refuses others (Fabric's message)",
                yes.cast(true) && yes.cast(null) == null && count.cast(3) == 3 && yes.codec() == Codec.BOOL
                        && throwsWith(() -> yes.cast("true"), IllegalArgumentException.class, "The provided value is not compatible with this node's type!")
                        && PermissionNode.ofCustom(id("n"), Codec.STRING.xmap(s -> (CharSequence) s, CharSequence::toString), CharSequence.class).cast("text").equals("text"));

        check.accept("permissions: nobody answering, a check is the default, or the level's",
                custom.checkPermission(id("yes")) == TriState.DEFAULT && !custom.checkPermission(id("yes"), false)
                        && custom.checkPermission(id("yes"), PermissionLevel.MODERATORS) && !custom.checkPermission(id("yes"), PermissionLevel.ADMINS)
                        && custom.checkPermission(count, 7) == 7 && custom.checkPermission(count) == null);
        List<String> asked = new ArrayList<>();
        PermissionEvents.ON_REQUEST.register(new PermissionEvents.OnRequest() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> T handlePermissionRequest(PermissionContext context, PermissionNode<T> node) {
                asked.add("first " + node.key().getPath());
                return node.key().getPath().equals("yes") && context.uuid().equals(who) ? (T) Boolean.TRUE : null;
            }
        });
        PermissionEvents.ON_REQUEST.register(new PermissionEvents.OnRequest() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> T handlePermissionRequest(PermissionContext context, PermissionNode<T> node) {
                asked.add("second " + node.key().getPath());
                return node.key().getPath().equals("count") ? (T) Integer.valueOf(42) : null;
            }
        });
        boolean answered = custom.checkPermission(id("yes")) == TriState.TRUE && custom.checkPermission(count, 7) == 42;
        check.accept("permissions: the first listener with an answer gives it; the others aren't asked after",
                answered && asked.equals(List.of("first yes", "first count", "second count")));
        check.accept("permissions: a requirement asks an owner, and anyone else gets the fallback",
                PermissionPredicates.<PermissionContext>require(id("yes")).test(custom)
                        && !PermissionPredicates.<PermissionContext>require(id("no")).test(custom)
                        && PermissionPredicates.<PermissionContext>require(id("no"), true).test(custom)
                        && !stranger(PermissionPredicates.require(id("yes")))
                        && stranger(PermissionPredicates.require(id("yes"), true))
                        && PermissionPredicates.<PermissionContext>custom(c -> c.uuid().equals(who), false).test(custom));

        MutablePermissionContext offline = PermissionContext.create(who, PermissionContext.Type.PLAYER, PermissionLevel.ALL);
        PermissionEvents.PREPARE_OFFLINE_PLAYER.register((c, s) -> CompletableFuture.completedFuture(m -> m.set(PermissionContext.NAME, "loaded")));
        PermissionEvents.PREPARE_OFFLINE_PLAYER.register((c, s) -> CompletableFuture.completedFuture(null));
        PermissionEvents.PREPARE_OFFLINE_PLAYER.invoker().prepareOfflinePlayer(offline, null).join().accept(offline);
        check.accept("permissions: an offline player's preparers all finish, then each sets what it loaded",
                "loaded".equals(offline.get(PermissionContext.NAME)));

        check.accept("permissions: a permission set's vanilla level, as Fabric reads it",
                Warrants.levelOf(LevelBasedPermissionSet.GAMEMASTER) == PermissionLevel.GAMEMASTERS
                        && Warrants.levelOf(PermissionSet.ALL_PERMISSIONS) == PermissionLevel.OWNERS
                        && Warrants.levelOf(PermissionSet.NO_PERMISSIONS) == PermissionLevel.ALL);

        CommandSourceStack source = new CommandSourceStack(CommandSource.NULL, new Vec3(1.5, 64, -2.5), Vec2.ZERO, null,
                LevelBasedPermissionSet.ADMIN, Component.literal("Tester"), null);
        PermissionContext sc = Warrants.contextOf(source);
        check.accept("permissions: a command source's context: its name, place, the source itself; system, nobody's",
                sc == Warrants.contextOf(source) && "Tester".equals(sc.get(PermissionContext.NAME))
                        && new BlockPos(1, 64, -3).equals(sc.get(PermissionContext.BLOCK_POSITION))
                        && sc.get(PermissionContext.COMMAND_SOURCE_STACK) == source && sc.get(PermissionContext.ENTITY) == null
                        && sc.type() == PermissionContext.Type.SYSTEM && sc.uuid().equals(Util.NIL_UUID)
                        && sc.permissionLevel() == PermissionLevel.ADMINS
                        && sc.keys().equals(Set.of(PermissionContext.POSITION, PermissionContext.BLOCK_POSITION, PermissionContext.LEVEL,
                        PermissionContext.NAME, PermissionContext.COMMAND_SOURCE_STACK, PermissionContext.SERVER)));
        CommandSourceStack quiet = source.withSuppressedOutput();
        Warrants.copied(source, quiet);
        check.accept("permissions: a source made from another keeps its type and uuid", Warrants.contextOf(quiet).type() == sc.type()
                && Warrants.contextOf(quiet).get(PermissionContext.COMMAND_SOURCE_STACK) == quiet);
        check.accept("permissions: what isn't an owner of the game's has no context (Fabric's message)",
                throwsWith(() -> Warrants.contextOf("a stranger"), IllegalStateException.class, "Implemented via Mixin"));
    }

    /** A requirement asked of what isn't an owner, as the game's predicates on any command source are. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean stranger(java.util.function.Predicate<? extends PermissionContextOwnerAlias> requirement) {
        return ((java.util.function.Predicate) requirement).test("a stranger");
    }

    private interface PermissionContextOwnerAlias extends net.fabricmc.fabric.api.permission.v1.PermissionContextOwner {
    }

    // --- attachments ---------------------------------------------------------------------------------

    private static void attachments(BiConsumer<String, Boolean> check) throws ReflectiveOperationException {
        // MiracleToolChain's attachments, as if installed at startup (here, no game runs)
        var installed = Phylactery.class.getDeclaredField("installed");
        installed.setAccessible(true);
        installed.setBoolean(null, true);

        check.accept("attachments: a builder refuses what Fabric's refuses, in its words",
                throwsWith(() -> AttachmentRegistry.builder().persistent(null), NullPointerException.class, "codec cannot be null")
                        && throwsWith(() -> AttachmentRegistry.builder().initializer(null), NullPointerException.class, "initializer cannot be null")
                        && throwsWith(() -> AttachmentRegistry.<Integer>builder().syncWith(null, AttachmentSyncPredicate.all()), NullPointerException.class, "stream codec cannot be null")
                        && throwsWith(() -> AttachmentRegistry.<Integer>builder().syncWith(ByteBufCodecs.VAR_INT.cast(), null), NullPointerException.class, "sync predicate cannot be null")
                        && throwsWith(() -> AttachmentRegistry.<Integer>builder().syncWith(ByteBufCodecs.VAR_INT.cast(), AttachmentSyncPredicate.all(), -1),
                        IllegalArgumentException.class, "maxSyncSize must be positive!")
                        && throwsWith(() -> AttachmentRegistry.builder().buildAndRegister(null), NullPointerException.class, "identifier cannot be null")
                        && throwsWith(() -> AttachmentRegistry.<Integer>builder().syncWith(ByteBufCodecs.VAR_INT.cast(), AttachmentSyncPredicate.all())
                                .buildAndRegister(id("x".repeat(250))), IllegalArgumentException.class,
                        "Identifier length is too long for a synced attachment type (was 259, maximum is 256)"));

        AttachmentType<Integer> mana = AttachmentRegistry.create(id("mana"), b -> b.persistent(Codec.INT).initializer(() -> 10).copyOnDeath());
        AttachmentType<String> note = AttachmentRegistry.createPersistent(id("note"), Codec.STRING);
        AttachmentType<String> scratch = AttachmentRegistry.create(id("scratch"));
        AttachmentType<Integer> shown = AttachmentRegistry.create(id("shown"),
                b -> b.syncWith(ByteBufCodecs.VAR_INT.cast(), AttachmentSyncPredicate.targetOnly()));
        check.accept("attachments: a type is what it was made as",
                mana.isPersistent() && mana.copyOnDeath() && mana.initializer().get() == 10 && !mana.isSynced()
                        && !scratch.isPersistent() && scratch.initializer() == null && shown.isSynced() && !shown.isPersistent()
                        && Pockets.byId(id("note")) == note && mana.identifier().equals(id("mana")));

        SignBlockEntity sign = new SignBlockEntity(BlockPos.ZERO, Blocks.OAK_SIGN.defaultBlockState());
        AttachmentTarget t = Pockets.globals(sign);   // a target whose values the sign wears
        List<String> told = new ArrayList<>();
        t.onAttachedSet(note).register((o, n) -> told.add(o + ">" + n));
        check.accept("attachments: nothing attached: null, and the getters' defaults",
                t.getAttached(note) == null && !t.hasAttached(note) && "d".equals(t.getAttachedOrElse(note, "d"))
                        && "g".equals(t.getAttachedOrGet(note, () -> "g")) && !t.hasAttached(note)
                        && throwsWith(() -> t.getAttachedOrThrow(note), NullPointerException.class, "No value was attached")
                        && throwsWith(() -> t.getAttachedOrCreate(note), IllegalArgumentException.class,
                        "Single-argument getAttachedOrCreate is reserved for attachment types with default initializers")
                        && throwsWith(() -> t.getAttachedOrSet(note, null), NullPointerException.class, "default value cannot be null"));
        String before = t.setAttached(note, "a");
        String again = t.setAttached(note, "a");
        check.accept("attachments: set returns what was there; each set is told, the same value too (Fabric's OnAttachedSet)",
                before == null && "a".equals(again) && told.equals(List.of("null>a", "a>a")) && t.hasAttached(note));
        check.accept("attachments: getAttachedOrCreate makes, getAttachedOrSet sets, modify and remove give what was there",
                t.getAttachedOrCreate(mana) == 10 && t.getAttachedOrSet(scratch, "s").equals("s") && t.getAttachedOrSet(scratch, "z").equals("s")
                        && t.modifyAttached(mana, m -> m + 5) == 10 && t.getAttached(mana) == 15
                        && "a".equals(t.removeAttached(note)) && !t.hasAttached(note) && told.get(told.size() - 1).equals("a>null"));
        check.accept("attachments: the values are MiracleToolChain's: the sign wears them, by the type's id",
                Phylactery.worn(sign).stream().map(Phylactery.Attachment::id).toList().containsAll(List.of("selftest:mana", "selftest:scratch")));

        // saved as Fabric saves them
        t.setAttached(note, "kept");
        RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        TagValueOutput out = TagIO.out(ProblemReporter.DISCARDING, registries);
        Pockets.write(t, out);
        CompoundTag saved = out.buildResult();
        CompoundTag expected = new CompoundTag();
        CompoundTag inner = new CompoundTag();
        inner.putInt("selftest:mana", 15);
        inner.putString("selftest:note", "kept");
        expected.put("fabric:attachments", inner);
        check.accept("attachments: saved under fabric:attachments, by id, in the types' codecs; not the unsaved ones",
                saved.equals(expected));

        SignBlockEntity other = new SignBlockEntity(BlockPos.ZERO, Blocks.OAK_SIGN.defaultBlockState());
        AttachmentTarget u = Pockets.globals(other);
        u.setAttached(scratch, "old");
        CompoundTag loaded = expected.copy();
        loaded.getCompound("fabric:attachments").orElseThrow().putInt("other:unknown", 3);
        loaded.getCompound("fabric:attachments").orElseThrow().put("selftest:scratch", StringTag.valueOf("not saved"));
        loaded.getCompound("fabric:attachments").orElseThrow().put("selftest:mana", IntTag.valueOf(15));
        Pockets.read(u, TagIO.in(ProblemReporter.DISCARDING, registries, loaded));
        check.accept("attachments: read back, what was saved takes the place of all it had; unknown and unsaved types skipped",
                u.getAttached(mana) == 15 && "kept".equals(u.getAttached(note)) && !u.hasAttached(scratch));

        // copied as Fabric copies them: everything, or through a death only what's copied on death
        SignBlockEntity born = new SignBlockEntity(BlockPos.ZERO, Blocks.OAK_SIGN.defaultBlockState());
        SignBlockEntity reborn = new SignBlockEntity(BlockPos.ZERO, Blocks.OAK_SIGN.defaultBlockState());
        Pockets.transfer(t, Pockets.globals(born), false);
        Pockets.transfer(t, Pockets.globals(reborn), true);
        check.accept("attachments: a new target from an old one gets them all; after a death, only those copied on death",
                Pockets.globals(born).getAttached(note).equals("kept") && Pockets.globals(born).getAttached(scratch).equals("s")
                        && Pockets.globals(reborn).getAttached(mana) == 15 && !Pockets.globals(reborn).hasAttached(note));

        Object player = new Object();
        check.accept("attachments: the sync predicates: everyone, the target only, all but the target",
                AttachmentSyncPredicate.all().test(t, null) && AttachmentSyncPredicate.targetOnly().test((AttachmentTarget) null, null)
                        && !AttachmentSyncPredicate.targetOnly().test(t, null) && AttachmentSyncPredicate.allButTarget().test(t, null)
                        && !AttachmentSyncPredicate.allButTarget().test((AttachmentTarget) null, null) && player != null);

        AttachmentType<String> twice = AttachmentRegistry.createPersistent(id("note"), Codec.STRING);
        check.accept("attachments: made again under an id, the new type takes the old one's place (Fabric's warning said)",
                Pockets.byId(id("note")) == twice && twice != note);
    }
}
