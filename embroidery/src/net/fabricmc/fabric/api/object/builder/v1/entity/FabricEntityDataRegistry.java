package net.fabricmc.fabric.api.object.builder.v1.entity;

import io.github.hronosin.miracle.embroidery.Batting;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.resources.Identifier;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a mod's entity data serializers, by id, numbered
 * after the game's own (so a client and a server with the same mods number them alike).
 */
public final class FabricEntityDataRegistry {

    private FabricEntityDataRegistry() {
    }

    public static void register(Identifier id, EntityDataSerializer<?> handler) {
        Batting.registerSerializer(id, handler);
    }

    public static EntityDataSerializer<?> get(Identifier id) {
        return Batting.serializer(id);
    }

    public static Identifier getId(EntityDataSerializer<?> handler) {
        return Batting.serializerId(handler);
    }
}
