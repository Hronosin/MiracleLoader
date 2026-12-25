package net.fabricmc.fabric.api.transfer.v1.fluid;

import io.github.hronosin.miracle.embroidery.bobbin.Bobbin;
import net.fabricmc.fabric.api.lookup.v1.custom.ApiProviderMap;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Miracle Embroidery's stand-in for Fabric API's: each fluid's handler, and its attributes asked
 * through it; a handler's answer out of range is logged and the default's taken instead.
 */
public final class FluidVariantAttributes {

    private static final Logger LOGGER = LoggerFactory.getLogger("fabric-transfer-api-v1");
    private static final ApiProviderMap<Fluid, FluidVariantAttributeHandler> HANDLERS = ApiProviderMap.create();
    private static final FluidVariantAttributeHandler DEFAULT_HANDLER = new FluidVariantAttributeHandler() {
    };

    static {
        Bobbin.wind();
    }

    private FluidVariantAttributes() {
    }

    /** Gives {@code fluid} its handler; a second one is refused. */
    public static void register(Fluid fluid, FluidVariantAttributeHandler handler) {
        if (HANDLERS.putIfAbsent(fluid, handler) != null) {
            throw new IllegalArgumentException("Duplicate handler registration for fluid " + fluid);
        }
    }

    public static FluidVariantAttributeHandler getHandler(Fluid fluid) {
        return HANDLERS.get(fluid);
    }

    public static FluidVariantAttributeHandler getHandlerOrDefault(Fluid fluid) {
        FluidVariantAttributeHandler handler = HANDLERS.get(fluid);
        return handler == null ? DEFAULT_HANDLER : handler;
    }

    public static Component getName(FluidVariant variant) {
        return getHandlerOrDefault(variant.getFluid()).getName(variant);
    }

    public static Component getColoredName(FluidVariant variant) {
        return getHandlerOrDefault(variant.getFluid()).getColoredName(variant);
    }

    public static int getAssociatedColor(FluidVariant variant) {
        return getHandlerOrDefault(variant.getFluid()).getAssociatedColor(variant);
    }

    /** The handler's, else the fluid's own pickup sound, else a bucket's. */
    public static SoundEvent getFillSound(FluidVariant variant) {
        return getHandlerOrDefault(variant.getFluid()).getFillSound(variant)
                .or(() -> variant.getFluid().getPickupSound()).orElse(SoundEvents.BUCKET_FILL);
    }

    public static SoundEvent getEmptySound(FluidVariant variant) {
        return getHandlerOrDefault(variant.getFluid()).getEmptySound(variant).orElse(SoundEvents.BUCKET_EMPTY);
    }

    public static int getLuminance(FluidVariant variant) {
        int luminance = getHandlerOrDefault(variant.getFluid()).getLightEmission(variant);
        if (luminance < 0 || luminance > 15) {
            LOGGER.warn("Broken FluidVariantAttributeHandler. Invalid luminance %d for fluid variant %s".formatted(luminance, variant));
            return DEFAULT_HANDLER.getLightEmission(variant);
        }
        return luminance;
    }

    public static int getTemperature(FluidVariant variant) {
        int temperature = getHandlerOrDefault(variant.getFluid()).getTemperature(variant);
        if (temperature < 0) {
            LOGGER.warn("Broken FluidVariantAttributeHandler. Invalid temperature %d for fluid variant %s".formatted(temperature, variant));
            return DEFAULT_HANDLER.getTemperature(variant);
        }
        return temperature;
    }

    public static int getViscosity(FluidVariant variant, Level level) {
        int viscosity = getHandlerOrDefault(variant.getFluid()).getViscosity(variant, level);
        if (viscosity <= 0) {
            LOGGER.warn("Broken FluidVariantAttributeHandler. Invalid viscosity %d for fluid variant %s".formatted(viscosity, variant));
            return DEFAULT_HANDLER.getViscosity(variant, level);
        }
        return viscosity;
    }

    public static boolean isLighterThanAir(FluidVariant variant) {
        return getHandlerOrDefault(variant.getFluid()).isLighterThanAir(variant);
    }

    /** Kept for mods that call it: the vanilla fluids' names are colored already, as in Fabric. */
    public static void enableColoredVanillaFluidNames() {
    }
}
