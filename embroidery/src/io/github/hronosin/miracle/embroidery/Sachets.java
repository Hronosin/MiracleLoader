package io.github.hronosin.miracle.embroidery;

import com.google.common.collect.ImmutableList;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Lifecycle;
import net.fabricmc.fabric.api.item.v1.ResourceSource;
import net.fabricmc.fabric.api.loot.v3.FabricLootTableBuilder;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableSource;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProvider;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Loot tables for Fabric API's loot-api-v3 (its LootUtil, its loot mixins and accessors): what
 * loot tables and pools hold, their builders' own lists, tables replaced and changed as they load,
 * every table of a reload told, and drops changed as a table rolls. Public for the stand-ins'
 * builder methods; not an API.
 */
public final class Sachets {

    private Sachets() {
    }

    // ---- what tables, pools and their builders hold (Fabric's accessors)

    private static final VarHandle TABLE_POOLS;
    private static final VarHandle TABLE_MODIFIER;
    private static final VarHandle TABLE_SEQUENCE;
    private static final VarHandle BUILDER_POOLS;
    private static final Field BUILDER_POOLS_FIELD;
    private static final VarHandle POOL_ENTRIES;
    private static final VarHandle POOL_CONDITION;
    private static final VarHandle POOL_MODIFIER;
    private static final VarHandle POOL_ROLLS;
    private static final VarHandle POOL_BONUS_ROLLS;
    private static final VarHandle POOL_BUILDER_ENTRIES;

    static {
        try {
            MethodHandles.Lookup table = MethodHandles.privateLookupIn(LootTable.class, MethodHandles.lookup());
            TABLE_POOLS = table.findVarHandle(LootTable.class, "pools", List.class);
            TABLE_MODIFIER = table.findVarHandle(LootTable.class, "modifier", Optional.class);
            TABLE_SEQUENCE = table.findVarHandle(LootTable.class, "randomSequence", Optional.class);
            MethodHandles.Lookup builder = MethodHandles.privateLookupIn(LootTable.Builder.class, MethodHandles.lookup());
            BUILDER_POOLS = builder.findVarHandle(LootTable.Builder.class, "pools", ImmutableList.Builder.class);
            BUILDER_POOLS_FIELD = LootTable.Builder.class.getDeclaredField("pools");
            BUILDER_POOLS_FIELD.setAccessible(true);
            MethodHandles.Lookup pool = MethodHandles.privateLookupIn(LootPool.class, MethodHandles.lookup());
            POOL_ENTRIES = pool.findVarHandle(LootPool.class, "entries", List.class);
            POOL_CONDITION = pool.findVarHandle(LootPool.class, "condition", Optional.class);
            POOL_MODIFIER = pool.findVarHandle(LootPool.class, "modifier", Optional.class);
            POOL_ROLLS = pool.findVarHandle(LootPool.class, "rolls", Holder.class);
            POOL_BONUS_ROLLS = pool.findVarHandle(LootPool.class, "bonusRolls", Holder.class);
            MethodHandles.Lookup poolBuilder = MethodHandles.privateLookupIn(LootPool.Builder.class, MethodHandles.lookup());
            POOL_BUILDER_ENTRIES = poolBuilder.findVarHandle(LootPool.Builder.class, "entries", ImmutableList.Builder.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @SuppressWarnings("unchecked")
    public static List<LootPool> pools(LootTable table) {
        return (List<LootPool>) TABLE_POOLS.get(table);
    }

    @SuppressWarnings("unchecked")
    public static Optional<Holder<LootItemFunction>> modifier(LootTable table) {
        return (Optional<Holder<LootItemFunction>>) TABLE_MODIFIER.get(table);
    }

    @SuppressWarnings("unchecked")
    public static Optional<Identifier> randomSequence(LootTable table) {
        return (Optional<Identifier>) TABLE_SEQUENCE.get(table);
    }

    @SuppressWarnings("unchecked")
    public static ImmutableList.Builder<LootPool> pools(LootTable.Builder builder) {
        return (ImmutableList.Builder<LootPool>) BUILDER_POOLS.get(builder);
    }

    /** The builder's pools, all of them, replaced (Fabric makes the field mutable for it). */
    public static void repool(LootTable.Builder builder, List<LootPool> pools) {
        try {
            BUILDER_POOLS_FIELD.set(builder, ImmutableList.<LootPool>builder().addAll(pools));
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Miracle Embroidery: can't set a loot table builder's pools", e);
        }
    }

    @SuppressWarnings("unchecked")
    public static List<LootPoolEntryContainer> entries(LootPool pool) {
        return (List<LootPoolEntryContainer>) POOL_ENTRIES.get(pool);
    }

    @SuppressWarnings("unchecked")
    public static Optional<Holder<LootItemCondition>> condition(LootPool pool) {
        return (Optional<Holder<LootItemCondition>>) POOL_CONDITION.get(pool);
    }

    @SuppressWarnings("unchecked")
    public static Optional<Holder<LootItemFunction>> modifier(LootPool pool) {
        return (Optional<Holder<LootItemFunction>>) POOL_MODIFIER.get(pool);
    }

    @SuppressWarnings("unchecked")
    public static Holder<ContextIntProvider> rolls(LootPool pool) {
        return (Holder<ContextIntProvider>) POOL_ROLLS.get(pool);
    }

    @SuppressWarnings("unchecked")
    public static Holder<ContextFloatProvider> bonusRolls(LootPool pool) {
        return (Holder<ContextFloatProvider>) POOL_BONUS_ROLLS.get(pool);
    }

    @SuppressWarnings("unchecked")
    public static ImmutableList.Builder<LootPoolEntryContainer> entries(LootPool.Builder builder) {
        return (ImmutableList.Builder<LootPoolEntryContainer>) POOL_BUILDER_ENTRIES.get(builder);
    }

    // ---- tables as they load (Fabric's LootUtil, ReloadableServerRegistriesMixin, ResourceManagerRegistryLoadTaskMixin)

    /** The registries of each reload going on, by its resource manager. */
    private static final Map<ResourceManager, HolderLookup.Provider> RELOADS = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * {@code ReloadableServerRegistries.reload}'s loading of the reloadable registries: its
     * registries known while it loads; once loaded, every loot table told (and each one's holder
     * kept, for its drops); forgotten when done.
     */
    @SuppressWarnings("unchecked")
    static Object reloading(Object manager, Object registries, Supplier<Object> load) {
        ResourceManager rm = (ResourceManager) manager;
        RELOADS.put(rm, (HolderLookup.Provider) registries);
        return ((CompletableFuture<RegistryAccess.Frozen>) load.get())
                .thenApply(frozen -> {
                    Registry<LootTable> tables = frozen.lookupOrThrow(Registries.LOOT_TABLE);
                    LootTableEvents.ALL_LOADED.invoker().onLootTablesLoaded(rm, tables);
                    tables.listElements().forEach(ref -> HOLDERS.put(ref.value(), ref));
                    return frozen;
                })
                .whenComplete((frozen, failure) -> RELOADS.remove(rm));
    }

    /**
     * A registry entry read from a resource: a loot table, during a reload, replaced and changed as
     * the listeners say; anything else as it is.
     */
    @SuppressWarnings("unchecked")
    static Object loaded(Object task, Object ops, Object key, Object resource, Object result) {
        ResourceKey<?> k = (ResourceKey<?>) key;
        if (!k.isFor(Registries.LOOT_TABLE)) {
            return result;
        }
        HolderLookup.Provider registries = RELOADS.get(manager(task));
        if (registries == null) {
            return result;
        }
        RegistryOps<?> o = (RegistryOps<?>) ops;
        HolderLookup.Provider lookup = new Lookup(new HolderGetter.Provider() {
            @Override
            @SuppressWarnings("rawtypes")
            public <T> Optional<? extends HolderGetter<T>> lookup(ResourceKey<? extends Registry<? extends T>> registry) {
                return o.getter((ResourceKey) registry);
            }
        }, registries);
        LootTableSource source = source((Resource) resource);
        return ((Either<Object, Exception>) result).mapLeft(t -> modify((ResourceKey<LootTable>) k, (LootTable) t, source, lookup));
    }

    /** A loot table replaced (the first listener that does), then changed, as Fabric's LootUtil. */
    static LootTable modify(ResourceKey<LootTable> key, LootTable table, LootTableSource source, HolderLookup.Provider registries) {
        LootTable replaced = LootTableEvents.REPLACE.invoker().replaceLootTable(key, table, source, registries);
        if (replaced != null) {
            source = LootTableSource.REPLACED;
            table = replaced;
        }
        LootTable.Builder builder = FabricLootTableBuilder.copyOf(table);
        LootTableEvents.MODIFY.invoker().modifyLootTable(key, builder, source, registries);
        return builder.build();
    }

    /** Where a loot table came from: the game's packs, a mod's, or a data pack. */
    static LootTableSource source(Resource resource) {
        ResourceSource s = Trims.Enchanting.source(resource);
        return switch (s) {
            case VANILLA -> LootTableSource.VANILLA;
            case MOD -> LootTableSource.MOD;
            default -> LootTableSource.DATA_PACK;
        };
    }

    private static final VarHandle MANAGER;

    static {
        try {
            Class<?> task = Class.forName("net.minecraft.resources.ResourceManagerRegistryLoadTask", false, LootTable.class.getClassLoader());
            MANAGER = MethodHandles.privateLookupIn(task, MethodHandles.lookup()).findVarHandle(task, "resourceManager", ResourceManager.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static ResourceManager manager(Object task) {
        return (ResourceManager) MANAGER.get(task);
    }

    /**
     * The registries a loot table's listeners are given while it loads: looked up as the loader
     * does (what's already read), listed as the reload's registries are (Fabric's
     * LootTableHolderProvider and LootTableLookup).
     */
    record Lookup(HolderGetter.Provider reading, HolderLookup.Provider registries) implements HolderLookup.Provider {

        @Override
        public Stream<ResourceKey<? extends Registry<?>>> listRegistryKeys() {
            return registries.listRegistryKeys();
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> Optional<? extends HolderLookup.RegistryLookup<T>> lookup(ResourceKey<? extends Registry<? extends T>> key) {
            Optional<? extends HolderGetter<T>> getter = reading.lookup(key);
            if (getter.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new Registered<>(key, getter.orElseThrow(),
                    (HolderLookup.RegistryLookup<T>) registries.lookup(key).orElse(null)));
        }

        @Override
        public <T> Optional<Holder.Reference<T>> get(ResourceKey<T> key) {
            return reading.lookup(key.registryKey()).flatMap(g -> g.get(key));
        }

        @Override
        public <T> Holder.Reference<T> getOrThrow(ResourceKey<T> key) {
            return reading.lookup(key.registryKey()).orElseThrow().getOrThrow(key);
        }

        @Override
        public <T> HolderSet.Named<T> getOrThrow(TagKey<T> tag) {
            return reading.lookup(tag.registry()).orElseThrow().getOrThrow(tag);
        }

        @Override
        public <T> Optional<HolderSet.Named<T>> get(TagKey<T> tag) {
            return reading.lookup(tag.registry()).flatMap(g -> g.get(tag));
        }
    }

    /** One registry of {@link Lookup}: got as read, listed as registered (empty, stable, if it isn't yet). */
    record Registered<T>(ResourceKey<? extends Registry<? extends T>> key, HolderGetter<T> getter,
                         HolderLookup.RegistryLookup<T> listed) implements HolderLookup.RegistryLookup<T> {

        @Override
        public Stream<Holder.Reference<T>> listElements() {
            return listed != null ? listed.listElements() : Stream.empty();
        }

        @Override
        public Stream<HolderSet.Named<T>> listTags() {
            return listed != null ? listed.listTags() : Stream.empty();
        }

        @Override
        public Lifecycle registryLifecycle() {
            return listed != null ? listed.registryLifecycle() : Lifecycle.stable();
        }

        @Override
        public Optional<Holder.Reference<T>> get(ResourceKey<T> id) {
            return getter.get(id);
        }

        @Override
        public Optional<HolderSet.Named<T>> get(TagKey<T> id) {
            return getter.get(id);
        }
    }

    // ---- drops (Fabric's LootTableMixin)

    /** Each loot table's holder, as its registry has it (Fabric keeps it on the table). */
    private static final Map<LootTable, Holder<LootTable>> HOLDERS = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * {@code LootTable.getRandomItemsRaw(LootContext, Consumer)}: what the table drops, collected,
     * changed by the listeners, then given on.
     */
    @SuppressWarnings("unchecked")
    static void rolled(Object table, Object context, Object consumer, Consumer<Consumer<ItemStack>> roll) {
        LootTable t = (LootTable) table;
        LootContext ctx = (LootContext) context;
        Holder<LootTable> holder = HOLDERS.computeIfAbsent(t, k -> entryOrDirect(ctx.getLevel(), k));
        List<ItemStack> drops = new ObjectArrayList<>();
        roll.accept(drops::add);
        LootTableEvents.MODIFY_DROPS.invoker().modifyLootTableDrops(holder, ctx, drops);
        drops.forEach((Consumer<ItemStack>) consumer);
    }

    /** The table's registry entry, if the server's loot tables have it; else a holder of its own. */
    static Holder<LootTable> entryOrDirect(ServerLevel level, LootTable table) {
        return level.getServer().reloadableRegistries().lookup().lookup(Registries.LOOT_TABLE)
                .orElseThrow(() -> new IllegalStateException("Unable to get loot table registry"))
                .listElements().filter(ref -> ref.value().equals(table)).findFirst()
                .<Holder<LootTable>>map(r -> r).orElseGet(() -> Holder.direct(table));
    }
}
