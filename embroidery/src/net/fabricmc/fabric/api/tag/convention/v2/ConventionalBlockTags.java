package net.fabricmc.fabric.api.tag.convention.v2;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ColorCollection;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the {@code c} (common) tags mods share, as Fabric's
 * convention tags v2 have them; the tags' contents come with Embroidery ({@code data/c/tags/}).
 * Generated from Fabric API's class.
 */
public final class ConventionalBlockTags {
    private ConventionalBlockTags() {
    }

    public static final TagKey<Block> STONES = ConventionalBlockItemTags.STONES.block();
    public static final TagKey<Block> COBBLESTONES = ConventionalBlockItemTags.COBBLESTONES.block();
    public static final TagKey<Block> DEEPSLATE_COBBLESTONES = ConventionalBlockItemTags.DEEPSLATE_COBBLESTONES.block();
    public static final TagKey<Block> INFESTED_COBBLESTONES = ConventionalBlockItemTags.INFESTED_COBBLESTONES.block();
    public static final TagKey<Block> MOSSY_COBBLESTONES = ConventionalBlockItemTags.MOSSY_COBBLESTONES.block();
    public static final TagKey<Block> NORMAL_COBBLESTONES = ConventionalBlockItemTags.NORMAL_COBBLESTONES.block();
    public static final TagKey<Block> NETHERRACKS = ConventionalBlockItemTags.NETHERRACKS.block();
    public static final TagKey<Block> END_STONES = ConventionalBlockItemTags.END_STONES.block();
    public static final TagKey<Block> GRAVELS = ConventionalBlockItemTags.GRAVELS.block();
    public static final TagKey<Block> OBSIDIANS = ConventionalBlockItemTags.OBSIDIANS.block();
    public static final TagKey<Block> NORMAL_OBSIDIANS = ConventionalBlockItemTags.NORMAL_OBSIDIANS.block();
    public static final TagKey<Block> CRYING_OBSIDIANS = ConventionalBlockItemTags.CRYING_OBSIDIANS.block();
    public static final TagKey<Block> FROGLIGHTS = ConventionalBlockItemTags.FROGLIGHTS.block();
    public static final TagKey<Block> ORES = ConventionalBlockItemTags.ORES.block();
    public static final TagKey<Block> COAL_ORES = ConventionalBlockItemTags.COAL_ORES.block();
    public static final TagKey<Block> COPPER_ORES = ConventionalBlockItemTags.COPPER_ORES.block();
    public static final TagKey<Block> DIAMOND_ORES = ConventionalBlockItemTags.DIAMOND_ORES.block();
    public static final TagKey<Block> EMERALD_ORES = ConventionalBlockItemTags.EMERALD_ORES.block();
    public static final TagKey<Block> GOLD_ORES = ConventionalBlockItemTags.GOLD_ORES.block();
    public static final TagKey<Block> IRON_ORES = ConventionalBlockItemTags.IRON_ORES.block();
    public static final TagKey<Block> LAPIS_ORES = ConventionalBlockItemTags.LAPIS_ORES.block();
    public static final TagKey<Block> NETHERITE_SCRAP_ORES = ConventionalBlockItemTags.NETHERITE_SCRAP_ORES.block();
    public static final TagKey<Block> QUARTZ_ORES = ConventionalBlockItemTags.QUARTZ_ORES.block();
    public static final TagKey<Block> REDSTONE_ORES = ConventionalBlockItemTags.REDSTONE_ORES.block();
    public static final TagKey<Block> BARRELS = ConventionalBlockItemTags.BARRELS.block();
    public static final TagKey<Block> WOODEN_BARRELS = ConventionalBlockItemTags.WOODEN_BARRELS.block();
    public static final TagKey<Block> BOOKSHELVES = ConventionalBlockItemTags.BOOKSHELVES.block();
    public static final TagKey<Block> CHESTS = ConventionalBlockItemTags.CHESTS.block();
    public static final TagKey<Block> WOODEN_CHESTS = ConventionalBlockItemTags.WOODEN_CHESTS.block();
    public static final TagKey<Block> TRAPPED_CHESTS = ConventionalBlockItemTags.TRAPPED_CHESTS.block();
    public static final TagKey<Block> ENDER_CHESTS = ConventionalBlockItemTags.ENDER_CHESTS.block();
    public static final TagKey<Block> GLASS_BLOCKS = ConventionalBlockItemTags.GLASS_BLOCKS.block();
    public static final TagKey<Block> GLASS_BLOCKS_COLORLESS = ConventionalBlockItemTags.GLASS_BLOCKS_COLORLESS.block();
    public static final TagKey<Block> GLASS_BLOCKS_CHEAP = ConventionalBlockItemTags.GLASS_BLOCKS_CHEAP.block();
    public static final TagKey<Block> GLASS_BLOCKS_TINTED = ConventionalBlockItemTags.GLASS_BLOCKS_TINTED.block();
    public static final TagKey<Block> GLASS_PANES = ConventionalBlockItemTags.GLASS_PANES.block();
    public static final TagKey<Block> GLASS_PANES_COLORLESS = ConventionalBlockItemTags.GLASS_PANES_COLORLESS.block();
    public static final TagKey<Block> GLAZED_TERRACOTTAS = ConventionalBlockItemTags.GLAZED_TERRACOTTAS.block();
    public static final TagKey<Block> CONCRETES = ConventionalBlockItemTags.CONCRETES.block();
    public static final TagKey<Block> ICE = ConventionalBlockItemTags.ICE.block();
    public static final TagKey<Block> BUDDING_BLOCKS = ConventionalBlockItemTags.BUDDING_BLOCKS.block();
    public static final TagKey<Block> BUDS = ConventionalBlockItemTags.BUDS.block();
    public static final TagKey<Block> CLUSTERS = ConventionalBlockItemTags.CLUSTERS.block();
    public static final TagKey<Block> VILLAGER_JOB_SITES = ConventionalBlockItemTags.VILLAGER_JOB_SITES.block();
    public static final TagKey<Block> SANDS = ConventionalBlockItemTags.SANDS.block();
    public static final TagKey<Block> RED_SANDS = ConventionalBlockItemTags.RED_SANDS.block();
    public static final TagKey<Block> COLORLESS_SANDS = ConventionalBlockItemTags.COLORLESS_SANDS.block();
    public static final TagKey<Block> SMALL_FLOWERS = ConventionalBlockItemTags.SMALL_FLOWERS.block();
    public static final TagKey<Block> TALL_FLOWERS = ConventionalBlockItemTags.TALL_FLOWERS.block();
    public static final TagKey<Block> FLOWERS = ConventionalBlockItemTags.FLOWERS.block();
    public static final TagKey<Block> SANDSTONE_BLOCKS = ConventionalBlockItemTags.SANDSTONE_BLOCKS.block();
    public static final TagKey<Block> SANDSTONE_SLABS = ConventionalBlockItemTags.SANDSTONE_SLABS.block();
    public static final TagKey<Block> SANDSTONE_STAIRS = ConventionalBlockItemTags.SANDSTONE_STAIRS.block();
    public static final TagKey<Block> RED_SANDSTONE_BLOCKS = ConventionalBlockItemTags.RED_SANDSTONE_BLOCKS.block();
    public static final TagKey<Block> RED_SANDSTONE_SLABS = ConventionalBlockItemTags.RED_SANDSTONE_SLABS.block();
    public static final TagKey<Block> RED_SANDSTONE_STAIRS = ConventionalBlockItemTags.RED_SANDSTONE_STAIRS.block();
    public static final TagKey<Block> UNCOLORED_SANDSTONE_BLOCKS = ConventionalBlockItemTags.UNCOLORED_SANDSTONE_BLOCKS.block();
    public static final TagKey<Block> UNCOLORED_SANDSTONE_SLABS = ConventionalBlockItemTags.UNCOLORED_SANDSTONE_SLABS.block();
    public static final TagKey<Block> UNCOLORED_SANDSTONE_STAIRS = ConventionalBlockItemTags.UNCOLORED_SANDSTONE_STAIRS.block();
    public static final TagKey<Block> FENCES = ConventionalBlockItemTags.FENCES.block();
    public static final TagKey<Block> WOODEN_FENCES = ConventionalBlockItemTags.WOODEN_FENCES.block();
    public static final TagKey<Block> NETHER_BRICK_FENCES = ConventionalBlockItemTags.NETHER_BRICK_FENCES.block();
    public static final TagKey<Block> FENCE_GATES = ConventionalBlockItemTags.FENCE_GATES.block();
    public static final TagKey<Block> WOODEN_FENCE_GATES = ConventionalBlockItemTags.WOODEN_FENCE_GATES.block();
    public static final TagKey<Block> BARS = ConventionalBlockItemTags.BARS.block();
    public static final TagKey<Block> IRON_BARS = ConventionalBlockItemTags.IRON_BARS.block();
    public static final TagKey<Block> COPPER_BARS = ConventionalBlockItemTags.COPPER_BARS.block();
    public static final TagKey<Block> PUMPKINS = ConventionalBlockItemTags.PUMPKINS.block();
    public static final TagKey<Block> NORMAL_PUMPKINS = ConventionalBlockItemTags.NORMAL_PUMPKINS.block();
    public static final TagKey<Block> CARVED_PUMPKINS = ConventionalBlockItemTags.CARVED_PUMPKINS.block();
    public static final TagKey<Block> JACK_O_LANTERNS_PUMPKINS = ConventionalBlockItemTags.JACK_O_LANTERNS_PUMPKINS.block();
    public static final TagKey<Block> DYED = ConventionalBlockItemTags.DYED.block();
    public static final TagKey<Block> BLACK_DYED = ConventionalBlockItemTags.BLACK_DYED.block();
    public static final TagKey<Block> BLUE_DYED = ConventionalBlockItemTags.BLUE_DYED.block();
    public static final TagKey<Block> BROWN_DYED = ConventionalBlockItemTags.BROWN_DYED.block();
    public static final TagKey<Block> CYAN_DYED = ConventionalBlockItemTags.CYAN_DYED.block();
    public static final TagKey<Block> GRAY_DYED = ConventionalBlockItemTags.GRAY_DYED.block();
    public static final TagKey<Block> GREEN_DYED = ConventionalBlockItemTags.GREEN_DYED.block();
    public static final TagKey<Block> LIGHT_BLUE_DYED = ConventionalBlockItemTags.LIGHT_BLUE_DYED.block();
    public static final TagKey<Block> LIGHT_GRAY_DYED = ConventionalBlockItemTags.LIGHT_GRAY_DYED.block();
    public static final TagKey<Block> LIME_DYED = ConventionalBlockItemTags.LIME_DYED.block();
    public static final TagKey<Block> MAGENTA_DYED = ConventionalBlockItemTags.MAGENTA_DYED.block();
    public static final TagKey<Block> ORANGE_DYED = ConventionalBlockItemTags.ORANGE_DYED.block();
    public static final TagKey<Block> PINK_DYED = ConventionalBlockItemTags.PINK_DYED.block();
    public static final TagKey<Block> PURPLE_DYED = ConventionalBlockItemTags.PURPLE_DYED.block();
    public static final TagKey<Block> RED_DYED = ConventionalBlockItemTags.RED_DYED.block();
    public static final TagKey<Block> WHITE_DYED = ConventionalBlockItemTags.WHITE_DYED.block();
    public static final TagKey<Block> YELLOW_DYED = ConventionalBlockItemTags.YELLOW_DYED.block();
    public static final ColorCollection<TagKey<Block>> COLOR_DYED = new ColorCollection<>(WHITE_DYED, ORANGE_DYED, MAGENTA_DYED, LIGHT_BLUE_DYED, YELLOW_DYED, LIME_DYED, PINK_DYED, GRAY_DYED, LIGHT_GRAY_DYED, CYAN_DYED, PURPLE_DYED, BLUE_DYED, BROWN_DYED, GREEN_DYED, RED_DYED, BLACK_DYED);
    public static final TagKey<Block> UNDYED_SIMPLE_DYEABLE = ConventionalBlockItemTags.UNDYED_SIMPLE_DYEABLE.block();
    public static final TagKey<Block> REDYEABLE_SIMPLE_DYEABLE = ConventionalBlockItemTags.REDYEABLE_SIMPLE_DYEABLE.block();
    public static final TagKey<Block> SIMPLE_DYEABLE = ConventionalBlockItemTags.SIMPLE_DYEABLE.block();
    public static final TagKey<Block> DYNAMIC_DYEABLE = ConventionalBlockItemTags.DYNAMIC_DYEABLE.block();
    public static final TagKey<Block> DYEABLE = ConventionalBlockItemTags.DYEABLE.block();
    public static final TagKey<Block> STORAGE_BLOCKS = ConventionalBlockItemTags.STORAGE_BLOCKS.block();
    public static final TagKey<Block> STORAGE_BLOCKS_BONE_MEAL = ConventionalBlockItemTags.STORAGE_BLOCKS_BONE_MEAL.block();
    public static final TagKey<Block> STORAGE_BLOCKS_COAL = ConventionalBlockItemTags.STORAGE_BLOCKS_COAL.block();
    public static final TagKey<Block> STORAGE_BLOCKS_COPPER = ConventionalBlockItemTags.STORAGE_BLOCKS_COPPER.block();
    public static final TagKey<Block> STORAGE_BLOCKS_DIAMOND = ConventionalBlockItemTags.STORAGE_BLOCKS_DIAMOND.block();
    public static final TagKey<Block> STORAGE_BLOCKS_DRIED_KELP = ConventionalBlockItemTags.STORAGE_BLOCKS_DRIED_KELP.block();
    public static final TagKey<Block> STORAGE_BLOCKS_EMERALD = ConventionalBlockItemTags.STORAGE_BLOCKS_EMERALD.block();
    public static final TagKey<Block> STORAGE_BLOCKS_GOLD = ConventionalBlockItemTags.STORAGE_BLOCKS_GOLD.block();
    public static final TagKey<Block> STORAGE_BLOCKS_IRON = ConventionalBlockItemTags.STORAGE_BLOCKS_IRON.block();
    public static final TagKey<Block> STORAGE_BLOCKS_LAPIS = ConventionalBlockItemTags.STORAGE_BLOCKS_LAPIS.block();
    public static final TagKey<Block> STORAGE_BLOCKS_NETHERITE = ConventionalBlockItemTags.STORAGE_BLOCKS_NETHERITE.block();
    public static final TagKey<Block> STORAGE_BLOCKS_RAW_COPPER = ConventionalBlockItemTags.STORAGE_BLOCKS_RAW_COPPER.block();
    public static final TagKey<Block> STORAGE_BLOCKS_RAW_GOLD = ConventionalBlockItemTags.STORAGE_BLOCKS_RAW_GOLD.block();
    public static final TagKey<Block> STORAGE_BLOCKS_RAW_IRON = ConventionalBlockItemTags.STORAGE_BLOCKS_RAW_IRON.block();
    public static final TagKey<Block> STORAGE_BLOCKS_REDSTONE = ConventionalBlockItemTags.STORAGE_BLOCKS_REDSTONE.block();
    public static final TagKey<Block> STORAGE_BLOCKS_RESIN = ConventionalBlockItemTags.STORAGE_BLOCKS_RESIN.block();
    public static final TagKey<Block> STORAGE_BLOCKS_SLIME = ConventionalBlockItemTags.STORAGE_BLOCKS_SLIME.block();
    public static final TagKey<Block> STORAGE_BLOCKS_WHEAT = ConventionalBlockItemTags.STORAGE_BLOCKS_WHEAT.block();
    public static final TagKey<Block> OVERWORLD_NATURAL_LOGS = ConventionalBlockItemTags.OVERWORLD_NATURAL_LOGS.block();
    public static final TagKey<Block> NETHER_NATURAL_LOGS = ConventionalBlockItemTags.NETHER_NATURAL_LOGS.block();
    public static final TagKey<Block> NATURAL_LOGS = ConventionalBlockItemTags.NATURAL_LOGS.block();
    public static final TagKey<Block> NATURAL_WOODS = ConventionalBlockItemTags.NATURAL_WOODS.block();
    public static final TagKey<Block> STRIPPED_LOGS = ConventionalBlockItemTags.STRIPPED_LOGS.block();
    public static final TagKey<Block> STRIPPED_WOODS = ConventionalBlockItemTags.STRIPPED_WOODS.block();
    public static final TagKey<Block> PLAYER_WORKSTATIONS_CRAFTING_TABLES = ConventionalBlockItemTags.PLAYER_WORKSTATIONS_CRAFTING_TABLES.block();
    public static final TagKey<Block> PLAYER_WORKSTATIONS_FURNACES = ConventionalBlockItemTags.PLAYER_WORKSTATIONS_FURNACES.block();
    public static final TagKey<Block> RELOCATION_NOT_SUPPORTED = register("relocation_not_supported");
    public static final TagKey<Block> SKULLS = ConventionalBlockItemTags.SKULLS.block();
    public static final TagKey<Block> ROPES = ConventionalBlockItemTags.ROPES.block();
    public static final TagKey<Block> CHAINS = ConventionalBlockItemTags.CHAINS.block();
    public static final TagKey<Block> HIDDEN_FROM_RECIPE_VIEWERS = ConventionalBlockItemTags.HIDDEN_FROM_RECIPE_VIEWERS.block();
    public static final TagKey<Block> ORE_BEARING_GROUND_DEEPSLATE = ConventionalBlockItemTags.ORE_BEARING_GROUND_DEEPSLATE.block();
    public static final TagKey<Block> ORE_BEARING_GROUND_NETHERRACK = ConventionalBlockItemTags.ORE_BEARING_GROUND_NETHERRACK.block();
    public static final TagKey<Block> ORE_BEARING_GROUND_STONE = ConventionalBlockItemTags.ORE_BEARING_GROUND_STONE.block();
    public static final TagKey<Block> ORE_RATES_DENSE = ConventionalBlockItemTags.ORE_RATES_DENSE.block();
    public static final TagKey<Block> ORE_RATES_SINGULAR = ConventionalBlockItemTags.ORE_RATES_SINGULAR.block();
    public static final TagKey<Block> ORE_RATES_SPARSE = ConventionalBlockItemTags.ORE_RATES_SPARSE.block();
    public static final TagKey<Block> ORES_IN_GROUND_DEEPSLATE = ConventionalBlockItemTags.ORES_IN_GROUND_DEEPSLATE.block();
    public static final TagKey<Block> ORES_IN_GROUND_NETHERRACK = ConventionalBlockItemTags.ORES_IN_GROUND_NETHERRACK.block();
    public static final TagKey<Block> ORES_IN_GROUND_STONE = ConventionalBlockItemTags.ORES_IN_GROUND_STONE.block();

    private static TagKey<Block> register(String tagId) {
        return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(TagUtil.C_TAG_NAMESPACE, tagId));
    }
}
