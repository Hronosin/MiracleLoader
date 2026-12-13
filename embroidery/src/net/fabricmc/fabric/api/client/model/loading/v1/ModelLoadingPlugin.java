package net.fabricmc.fabric.api.client.model.loading.v1;

import io.github.hronosin.miracle.embroidery.Looms;
import net.fabricmc.fabric.api.event.Event;

import java.util.List;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a plugin into the game's model loading, made
 * anew at each resource reload ({@link #initialize}) with the events of that one.
 */
@FunctionalInterface
public interface ModelLoadingPlugin {

    static void register(ModelLoadingPlugin plugin) {
        Looms.register(plugin);
    }

    static List<ModelLoadingPlugin> getAll() {
        return Looms.plugins();
    }

    void initialize(Context context);

    /**
     * What a plugin hooks into, this reload. Embroidery's has the modifiers of block models (on
     * load, before and after baking) and of item models (before and after baking).
     */
    interface Context {
        Event<ModelModifier.OnLoadBlock> modifyBlockModelOnLoad();

        Event<ModelModifier.BeforeBakeBlock> modifyBlockModelBeforeBake();

        Event<ModelModifier.AfterBakeBlock> modifyBlockModelAfterBake();

        Event<ModelModifier.BeforeBakeItem> modifyItemModelBeforeBake();

        Event<ModelModifier.AfterBakeItem> modifyItemModelAfterBake();
    }
}
