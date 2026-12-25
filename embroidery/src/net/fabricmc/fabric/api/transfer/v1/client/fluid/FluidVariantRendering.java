package net.fabricmc.fabric.api.transfer.v1.client.fluid;

import net.fabricmc.fabric.api.lookup.v1.custom.ApiProviderMap;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

import java.util.ArrayList;
import java.util.List;

/**
 * Miracle Embroidery's stand-in for Fabric API's: each fluid's render handler (client only), and
 * its tooltip and color asked through it. Water's color, outside the world, is its plains blue.
 */
public final class FluidVariantRendering {

    private static final ApiProviderMap<Fluid, FluidVariantRenderHandler> HANDLERS = ApiProviderMap.create();
    private static final FluidVariantRenderHandler DEFAULT_HANDLER = new FluidVariantRenderHandler() {
    };

    static {
        register(Fluids.WATER, new FluidVariantRenderHandler() {
            @Override
            public int getColor(FluidVariant fluidVariant, BlockAndTintGetter view, BlockPos pos) {
                if (view == null || pos == null) {
                    return 0xFF3F76E4;
                }
                return FluidVariantRenderHandler.super.getColor(fluidVariant, view, pos);
            }
        });
    }

    private FluidVariantRendering() {
    }

    /** Gives {@code fluid} its handler; a second one is refused. */
    public static void register(Fluid fluid, FluidVariantRenderHandler handler) {
        if (HANDLERS.putIfAbsent(fluid, handler) != null) {
            throw new IllegalArgumentException("Duplicate handler registration for fluid " + fluid);
        }
    }

    public static FluidVariantRenderHandler getHandler(Fluid fluid) {
        return HANDLERS.get(fluid);
    }

    public static FluidVariantRenderHandler getHandlerOrDefault(Fluid fluid) {
        FluidVariantRenderHandler handler = HANDLERS.get(fluid);
        return handler == null ? DEFAULT_HANDLER : handler;
    }

    public static List<Component> getTooltip(FluidVariant fluidVariant) {
        return getTooltip(fluidVariant, false, flag());
    }

    public static List<Component> getTooltip(FluidVariant fluidVariant, boolean colored) {
        return getTooltip(fluidVariant, colored, flag());
    }

    public static List<Component> getTooltip(FluidVariant fluidVariant, TooltipFlag tooltipFlag) {
        return getTooltip(fluidVariant, false, tooltipFlag);
    }

    /** The name (colored, if asked), the handler's lines, and with advanced tooltips the fluid's id. */
    public static List<Component> getTooltip(FluidVariant fluidVariant, boolean colored, TooltipFlag tooltipFlag) {
        List<Component> tooltip = new ArrayList<>();
        tooltip.add(colored ? FluidVariantAttributes.getColoredName(fluidVariant) : FluidVariantAttributes.getName(fluidVariant));
        getHandlerOrDefault(fluidVariant.getFluid()).appendTooltip(fluidVariant, tooltip, tooltipFlag);
        if (tooltipFlag.isAdvanced()) {
            tooltip.add(Component.literal(BuiltInRegistries.FLUID.getKey(fluidVariant.getFluid()).toString()).withStyle(ChatFormatting.DARK_GRAY));
        }
        return tooltip;
    }

    public static int getColor(FluidVariant fluidVariant) {
        return getColor(fluidVariant, null, null);
    }

    public static int getColor(FluidVariant fluidVariant, BlockAndTintGetter view, BlockPos pos) {
        return getHandlerOrDefault(fluidVariant.getFluid()).getColor(fluidVariant, view, pos);
    }

    private static TooltipFlag flag() {
        return Minecraft.getInstance().options.advancedItemTooltips ? TooltipFlag.Default.ADVANCED : TooltipFlag.Default.NORMAL;
    }
}
