package io.github.hronosin.miracle.toolchain;

/**
 * Which part of the game a {@link Sacraments} call needs patched, as the Prophecy reads it from a
 * mod's code. Knows nothing of the game, so it can be read at startup.
 */
enum Sacrament {
    /** {@code fuel}: furnaces. */
    FUEL,
    /** {@code compost}: the composter. */
    COMPOST,
    /** {@code flammable}: fire. */
    FIRE,
    /** {@code strip}, {@code till}, {@code flatten}, {@code wax}: tools used on blocks. */
    TOOLS,
    /** {@code weather}: blocks that age (copper's kind), and an axe scraping the age off. */
    WEATHER;

    /** The sacrament a {@link Sacraments} method administers, or null for one that isn't. */
    static Sacrament byMethod(String name) {
        return switch (name) {
            case "fuel" -> FUEL;
            case "compost" -> COMPOST;
            case "flammable" -> FIRE;
            case "strip", "till", "flatten", "wax", "transform" -> TOOLS;
            case "weather" -> WEATHER;
            default -> null;
        };
    }
}
