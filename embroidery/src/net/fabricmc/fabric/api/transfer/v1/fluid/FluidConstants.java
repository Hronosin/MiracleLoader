package net.fabricmc.fabric.api.transfer.v1.fluid;

/** Miracle Embroidery's stand-in for Fabric API's: fluid amounts in droplets (81000 a bucket), temperatures and viscosities. */
public final class FluidConstants {

    public static final long BUCKET = 81000;
    public static final long BOTTLE = 27000;
    public static final long BOWL = 27000;
    public static final long BLOCK = 81000;
    public static final long INGOT = 9000;
    public static final long NUGGET = 1000;
    public static final long DROPLET = 1;
    public static final int WATER_TEMPERATURE = 300;
    public static final int LAVA_TEMPERATURE = 1300;
    public static final int WATER_VISCOSITY = 1000;
    public static final int LAVA_VISCOSITY = 6000;
    public static final int LAVA_VISCOSITY_NETHER = 2000;
    public static final int VISCOSITY_RATIO = 200;

    private FluidConstants() {
    }

    /** {@code numerator / denominator} buckets in droplets; refused if that's not a whole number of them. */
    public static long fromBucketFraction(long numerator, long denominator) {
        long product = numerator * BUCKET;
        if (product % denominator != 0) {
            throw new IllegalArgumentException("Not a valid number of droplets!");
        }
        return product / denominator;
    }
}
