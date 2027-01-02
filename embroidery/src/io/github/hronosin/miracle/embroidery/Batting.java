package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.Log;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.CrudeIncrementalIntIdentityHashBiMap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Fabric API's object builder, its entity half (fabric-object-builder-api-v1's
 * FabricDefaultAttributeRegistryImpl and FabricEntityDataRegistryImpl): default attributes go into
 * the game's own table ({@code DefaultAttributes.SUPPLIERS}, opened and made an IdentityHashMap the
 * first time, where Fabric's DefaultAttributesMixin does it as the class loads), and
 * {@code MODIFY} is fired at the end of {@code BuiltInRegistries.bootStrap}, as Fabric's
 * BuiltInRegistriesMixin fires it. Entity data serializers go into a registry of Fabric's name
 * ({@code fabric-object-builder-api-v1:tracked_data_handler}) and into the game's numbering
 * ({@code EntityDataSerializers.SERIALIZERS}), renumbered on each: the game's own first, then the
 * registry's in its order, then any a mod added straight to the game's.
 */
public final class Batting {

    private static final ResourceKey<Registry<EntityDataSerializer<?>>> HANDLER_REGISTRY_KEY =
            ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("fabric-object-builder-api-v1", "tracked_data_handler"));
    private static final List<EntityDataSerializer<?>> VANILLA_HANDLERS = new ArrayList<>();
    private static final List<EntityDataSerializer<?>> EXTERNAL_MODDED_HANDLERS = new ArrayList<>();
    private static MappedRegistry<EntityDataSerializer<?>> handlerRegistry;

    private Batting() {
    }

    /** The game's table of default attributes, made one that takes more (once). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static synchronized Map<EntityType<? extends LivingEntity>, AttributeSupplier> suppliers() {
        Map map = DefaultAttributes.SUPPLIERS;
        if (!(map instanceof IdentityHashMap)) {
            map = new IdentityHashMap<>(map);
            DefaultAttributes.SUPPLIERS = map;
        }
        return map;
    }

    public static void registerAttributes(EntityType<? extends LivingEntity> type, AttributeSupplier container) {
        suppliers().put(type, container);    // Fabric logs an override at debug only: nothing said here
    }

    private static boolean modified;

    /**
     * The game's registries frozen ({@code builder}: 26.4's BuiltinRegistryBuilder that froze them,
     * or null): {@code MODIFY} fired over every type with default attributes, once, for the game's
     * own registries (not the client's of 26.4).
     */
    static synchronized void registriesMade(Object builder) {
        if (modified || builder != null && !gameBuilder(builder)) {
            return;
        }
        modified = true;
        FabricDefaultAttributeRegistry.MODIFY.invoker().modify(Batting::modify);
    }

    /** Whether a 26.4 registry builder is the game's main one: its root registry is {@code BuiltInRegistries.REGISTRY}. */
    private static boolean gameBuilder(Object builder) {
        try {
            Field registry = builder.getClass().getDeclaredField("registry");
            registry.setAccessible(true);
            return registry.get(builder) == net.minecraft.core.registries.BuiltInRegistries.REGISTRY;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private static void modify(Predicate<EntityType<? extends LivingEntity>> predicate, FabricDefaultAttributeRegistry.ModifyConsumer consumer) {
        Map<EntityType<? extends LivingEntity>, AttributeSupplier> suppliers = suppliers();
        for (Map.Entry<EntityType<? extends LivingEntity>, AttributeSupplier> e : List.copyOf(suppliers.entrySet())) {
            if (predicate.test(e.getKey())) {
                AttributeSupplier.Builder builder = AttributeSupplier.builder();
                builder.builder.putAll(e.getValue().instances);
                consumer.accept(e.getKey(), builder);
                suppliers.put(e.getKey(), builder.build());
            }
        }
    }

    /** The game's own serializers: those of its numbering that are one of {@code EntityDataSerializers}' constants. */
    private static void storeVanillaHandlers() {
        if (!VANILLA_HANDLERS.isEmpty()) {
            return;
        }
        Set<Object> constants = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Field f : EntityDataSerializers.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) && EntityDataSerializer.class.isAssignableFrom(f.getType())) {
                try {
                    f.setAccessible(true);
                    constants.add(f.get(null));
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    // not one we can read: it stays out
                }
            }
        }
        for (EntityDataSerializer<?> s : EntityDataSerializers.SERIALIZERS) {
            if (constants.contains(s)) {
                VANILLA_HANDLERS.add(s);
            }
        }
    }

    private static void storeExternalHandlers() {
        for (EntityDataSerializer<?> s : EntityDataSerializers.SERIALIZERS) {
            if (!VANILLA_HANDLERS.contains(s) && (handlerRegistry == null || handlerRegistry.getKey(s) == null)
                    && !EXTERNAL_MODDED_HANDLERS.contains(s)) {
                EXTERNAL_MODDED_HANDLERS.add(s);
                Log.warn("Entity data serializer " + s + " is not managed by vanilla or Fabric API; it may be prone to desynchronization!");
            }
        }
    }

    private static void reorderHandlers() {
        CrudeIncrementalIntIdentityHashBiMap<EntityDataSerializer<?>> map = EntityDataSerializers.SERIALIZERS;
        map.clear();
        for (EntityDataSerializer<?> s : VANILLA_HANDLERS) {
            map.add(s);
        }
        if (handlerRegistry != null) {
            for (EntityDataSerializer<?> s : handlerRegistry) {
                map.add(s);
            }
        }
        for (EntityDataSerializer<?> s : EXTERNAL_MODDED_HANDLERS) {
            map.add(s);
        }
    }

    public static synchronized void registerSerializer(Identifier id, EntityDataSerializer<?> handler) {
        java.util.Objects.requireNonNull(id, "Entity data serializer ID cannot be null!");
        java.util.Objects.requireNonNull(handler, "Entity data serializer cannot be null!");
        storeVanillaHandlers();
        storeExternalHandlers();
        if (VANILLA_HANDLERS.contains(handler) || EXTERNAL_MODDED_HANDLERS.contains(handler)) {
            throw new IllegalArgumentException("Cannot register entity data serializer previously added via EntityDataSerializers.registerSerializer");
        }
        if (handlerRegistry == null) {
            handlerRegistry = FabricRegistryBuilder.create(HANDLER_REGISTRY_KEY).attribute(RegistryAttribute.SYNCED).buildAndRegister();
        }
        Registry.register(handlerRegistry, id, handler);
        reorderHandlers();
    }

    public static synchronized EntityDataSerializer<?> serializer(Identifier id) {
        java.util.Objects.requireNonNull(id, "Entity data serializer ID cannot be null!");
        return handlerRegistry == null ? null : handlerRegistry.getValue(id);
    }

    public static synchronized Identifier serializerId(EntityDataSerializer<?> handler) {
        java.util.Objects.requireNonNull(handler, "Entity data serializer cannot be null!");
        return handlerRegistry == null ? null : handlerRegistry.getKey(handler);
    }
}
