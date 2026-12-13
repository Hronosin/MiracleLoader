package net.fabricmc.fabric.api.client.model.loading.v1;

import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4fc;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what changes a model as it's loaded and baked.
 * The events' phases: overriding first, then the default, then wrapping, then the last wrap.
 */
public final class ModelModifier {
    public static final Identifier OVERRIDE_PHASE = Identifier.fromNamespaceAndPath("fabric", "override");
    public static final Identifier DEFAULT_PHASE = Identifier.fromNamespaceAndPath("fabric", "default");
    public static final Identifier WRAP_PHASE = Identifier.fromNamespaceAndPath("fabric", "wrap");
    public static final Identifier WRAP_LAST_PHASE = Identifier.fromNamespaceAndPath("fabric", "wrap_last");

    private ModelModifier() {
    }

    @FunctionalInterface
    public interface OnLoadBlock {
        BlockStateModel.UnbakedRoot modifyModelOnLoad(BlockStateModel.UnbakedRoot model, Context context);

        interface Context {
            BlockState state();
        }
    }

    @FunctionalInterface
    public interface BeforeBakeBlock {
        BlockStateModel.UnbakedRoot modifyModelBeforeBake(BlockStateModel.UnbakedRoot model, Context context);

        interface Context {
            BlockState state();

            ModelBaker baker();
        }
    }

    @FunctionalInterface
    public interface AfterBakeBlock {
        BlockStateModel modifyModelAfterBake(BlockStateModel model, Context context);

        interface Context {
            BlockState state();

            BlockStateModel.UnbakedRoot sourceModel();

            ModelBaker baker();
        }
    }

    @FunctionalInterface
    public interface BeforeBakeItem {
        ItemModel.Unbaked modifyModelBeforeBake(ItemModel.Unbaked model, Context context);

        interface Context {
            Identifier itemId();

            ItemModel.BakingContext bakingContext();

            Matrix4fc transformation();
        }
    }

    @FunctionalInterface
    public interface AfterBakeItem {
        ItemModel modifyModelAfterBake(ItemModel model, Context context);

        interface Context {
            Identifier itemId();

            ItemModel.Unbaked sourceModel();

            ItemModel.BakingContext bakingContext();

            Matrix4fc transformation();
        }
    }
}
