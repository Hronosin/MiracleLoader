package net.fabricmc.fabric.api.item.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.component.BlockTransformer;
import net.minecraft.resources.ResourceKey;

import java.util.List;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a block transformer's transforms, changed as the
 * game loads it (the game's, a mod's or a datapack's, on each load and {@code /reload}), through
 * MiracleToolChain's {@code Vicar.transformers}. The mods' own transforms for the axe, the hoe
 * and the shovel ({@link BlockTransformerHelper}) are in the list already, after the game's, as in
 * Fabric. Listeners run in the order registered.
 */
public final class BlockTransformerEvents {

    /** As the game loads each block transformer. */
    public static final Event<Modify> MODIFY = EventFactory.create(Modify.class);

    /** Fabric's is public: so is this. */
    public BlockTransformerEvents() {
    }

    @FunctionalInterface
    public interface Modify {
        void modify(ResourceKey<BlockTransformer> key, List<BlockTransformer.BlockTransformData> transforms, ResourceSource source,
                HolderGetter.Provider registries);
    }
}
