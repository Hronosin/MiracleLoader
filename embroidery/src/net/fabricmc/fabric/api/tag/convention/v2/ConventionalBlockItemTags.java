package net.fabricmc.fabric.api.tag.convention.v2;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockItemTagId;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ColorCollection;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the {@code c} (common) tags mods share, as Fabric's
 * convention tags v2 have them; the tags' contents come with Embroidery ({@code data/c/tags/}).
 * Generated from Fabric API's class.
 */
public final class ConventionalBlockItemTags {
    private ConventionalBlockItemTags() {
    }

    public static final BlockItemTagId STONES = register("stones");
    public static final BlockItemTagId COBBLESTONES = register("cobblestones");
    public static final BlockItemTagId DEEPSLATE_COBBLESTONES = register("cobblestones/deepslate");
    public static final BlockItemTagId INFESTED_COBBLESTONES = register("cobblestones/infested");
    public static final BlockItemTagId MOSSY_COBBLESTONES = register("cobblestones/mossy");
    public static final BlockItemTagId NORMAL_COBBLESTONES = register("cobblestones/normal");
    public static final BlockItemTagId NETHERRACKS = register("netherracks");
    public static final BlockItemTagId END_STONES = register("end_stones");
    public static final BlockItemTagId GRAVELS = register("gravels");
    public static final BlockItemTagId OBSIDIANS = register("obsidians");
    public static final BlockItemTagId NORMAL_OBSIDIANS = register("obsidians/normal");
    public static final BlockItemTagId CRYING_OBSIDIANS = register("obsidians/crying");
    public static final BlockItemTagId FROGLIGHTS = register("froglights");
    public static final BlockItemTagId ORES = register("ores");
    public static final BlockItemTagId COAL_ORES = register("ores/coal");
    public static final BlockItemTagId COPPER_ORES = register("ores/copper");
    public static final BlockItemTagId DIAMOND_ORES = register("ores/diamond");
    public static final BlockItemTagId EMERALD_ORES = register("ores/emerald");
    public static final BlockItemTagId GOLD_ORES = register("ores/gold");
    public static final BlockItemTagId IRON_ORES = register("ores/iron");
    public static final BlockItemTagId LAPIS_ORES = register("ores/lapis");
    public static final BlockItemTagId NETHERITE_SCRAP_ORES = register("ores/netherite_scrap");
    public static final BlockItemTagId QUARTZ_ORES = register("ores/quartz");
    public static final BlockItemTagId REDSTONE_ORES = register("ores/redstone");
    public static final BlockItemTagId BARRELS = register("barrels");
    public static final BlockItemTagId WOODEN_BARRELS = register("barrels/wooden");
    public static final BlockItemTagId BOOKSHELVES = register("bookshelves");
    public static final BlockItemTagId CHESTS = register("chests");
    public static final BlockItemTagId WOODEN_CHESTS = register("chests/wooden");
    public static final BlockItemTagId TRAPPED_CHESTS = register("chests/trapped");
    public static final BlockItemTagId ENDER_CHESTS = register("chests/ender");
    public static final BlockItemTagId GLASS_BLOCKS = register("glass_blocks");
    public static final BlockItemTagId GLASS_BLOCKS_COLORLESS = register("glass_blocks/colorless");
    public static final BlockItemTagId GLASS_BLOCKS_CHEAP = register("glass_blocks/cheap");
    public static final BlockItemTagId GLASS_BLOCKS_TINTED = register("glass_blocks/tinted");
    public static final BlockItemTagId GLASS_PANES = register("glass_panes");
    public static final BlockItemTagId GLASS_PANES_COLORLESS = register("glass_panes/colorless");
    public static final BlockItemTagId GLAZED_TERRACOTTAS = register("glazed_terracottas");
    public static final BlockItemTagId CONCRETES = register("concretes");
    public static final BlockItemTagId ICE = register("ice");
    public static final BlockItemTagId BUDDING_BLOCKS = register("budding_blocks");
    public static final BlockItemTagId BUDS = register("buds");
    public static final BlockItemTagId CLUSTERS = register("clusters");
    public static final BlockItemTagId VILLAGER_JOB_SITES = register("villager_job_sites");
    public static final BlockItemTagId SANDS = register("sands");
    public static final BlockItemTagId RED_SANDS = register("sands/red");
    public static final BlockItemTagId COLORLESS_SANDS = register("sands/colorless");
    public static final BlockItemTagId SMALL_FLOWERS = register("flowers/small");
    public static final BlockItemTagId TALL_FLOWERS = register("flowers/tall");
    public static final BlockItemTagId FLOWERS = register("flowers");
    public static final BlockItemTagId SANDSTONE_BLOCKS = register("sandstone/blocks");
    public static final BlockItemTagId SANDSTONE_SLABS = register("sandstone/slabs");
    public static final BlockItemTagId SANDSTONE_STAIRS = register("sandstone/stairs");
    public static final BlockItemTagId RED_SANDSTONE_BLOCKS = register("sandstone/red_blocks");
    public static final BlockItemTagId RED_SANDSTONE_SLABS = register("sandstone/red_slabs");
    public static final BlockItemTagId RED_SANDSTONE_STAIRS = register("sandstone/red_stairs");
    public static final BlockItemTagId UNCOLORED_SANDSTONE_BLOCKS = register("sandstone/uncolored_blocks");
    public static final BlockItemTagId UNCOLORED_SANDSTONE_SLABS = register("sandstone/uncolored_slabs");
    public static final BlockItemTagId UNCOLORED_SANDSTONE_STAIRS = register("sandstone/uncolored_stairs");
    public static final BlockItemTagId FENCES = register("fences");
    public static final BlockItemTagId WOODEN_FENCES = register("fences/wooden");
    public static final BlockItemTagId NETHER_BRICK_FENCES = register("fences/nether_brick");
    public static final BlockItemTagId FENCE_GATES = register("fence_gates");
    public static final BlockItemTagId WOODEN_FENCE_GATES = register("fence_gates/wooden");
    public static final BlockItemTagId BARS = register("bars");
    public static final BlockItemTagId IRON_BARS = register("bars/iron");
    public static final BlockItemTagId COPPER_BARS = register("bars/copper");
    public static final BlockItemTagId PUMPKINS = register("pumpkins");
    public static final BlockItemTagId NORMAL_PUMPKINS = register("pumpkins/normal");
    public static final BlockItemTagId CARVED_PUMPKINS = register("pumpkins/carved");
    public static final BlockItemTagId JACK_O_LANTERNS_PUMPKINS = register("pumpkins/jack_o_lanterns");
    public static final BlockItemTagId DYED = register("dyed");
    public static final BlockItemTagId BLACK_DYED = register("dyed/black");
    public static final BlockItemTagId BLUE_DYED = register("dyed/blue");
    public static final BlockItemTagId BROWN_DYED = register("dyed/brown");
    public static final BlockItemTagId CYAN_DYED = register("dyed/cyan");
    public static final BlockItemTagId GRAY_DYED = register("dyed/gray");
    public static final BlockItemTagId GREEN_DYED = register("dyed/green");
    public static final BlockItemTagId LIGHT_BLUE_DYED = register("dyed/light_blue");
    public static final BlockItemTagId LIGHT_GRAY_DYED = register("dyed/light_gray");
    public static final BlockItemTagId LIME_DYED = register("dyed/lime");
    public static final BlockItemTagId MAGENTA_DYED = register("dyed/magenta");
    public static final BlockItemTagId ORANGE_DYED = register("dyed/orange");
    public static final BlockItemTagId PINK_DYED = register("dyed/pink");
    public static final BlockItemTagId PURPLE_DYED = register("dyed/purple");
    public static final BlockItemTagId RED_DYED = register("dyed/red");
    public static final BlockItemTagId WHITE_DYED = register("dyed/white");
    public static final BlockItemTagId YELLOW_DYED = register("dyed/yellow");
    public static final ColorCollection<BlockItemTagId> COLOR_DYED = new ColorCollection<>(WHITE_DYED, ORANGE_DYED, MAGENTA_DYED, LIGHT_BLUE_DYED, YELLOW_DYED, LIME_DYED, PINK_DYED, GRAY_DYED, LIGHT_GRAY_DYED, CYAN_DYED, PURPLE_DYED, BLUE_DYED, BROWN_DYED, GREEN_DYED, RED_DYED, BLACK_DYED);
    public static final BlockItemTagId UNDYED_SIMPLE_DYEABLE = register("dyeable/simple/undyed");
    public static final BlockItemTagId REDYEABLE_SIMPLE_DYEABLE = register("dyeable/simple/redyeable");
    public static final BlockItemTagId SIMPLE_DYEABLE = register("dyeable/simple");
    public static final BlockItemTagId DYNAMIC_DYEABLE = register("dyeable/dynamic");
    public static final BlockItemTagId DYEABLE = register("dyeable");
    public static final BlockItemTagId STORAGE_BLOCKS = register("storage_blocks");
    public static final BlockItemTagId STORAGE_BLOCKS_BONE_MEAL = register("storage_blocks/bone_meal");
    public static final BlockItemTagId STORAGE_BLOCKS_COAL = register("storage_blocks/coal");
    public static final BlockItemTagId STORAGE_BLOCKS_COPPER = register("storage_blocks/copper");
    public static final BlockItemTagId STORAGE_BLOCKS_DIAMOND = register("storage_blocks/diamond");
    public static final BlockItemTagId STORAGE_BLOCKS_DRIED_KELP = register("storage_blocks/dried_kelp");
    public static final BlockItemTagId STORAGE_BLOCKS_EMERALD = register("storage_blocks/emerald");
    public static final BlockItemTagId STORAGE_BLOCKS_GOLD = register("storage_blocks/gold");
    public static final BlockItemTagId STORAGE_BLOCKS_IRON = register("storage_blocks/iron");
    public static final BlockItemTagId STORAGE_BLOCKS_LAPIS = register("storage_blocks/lapis");
    public static final BlockItemTagId STORAGE_BLOCKS_NETHERITE = register("storage_blocks/netherite");
    public static final BlockItemTagId STORAGE_BLOCKS_RAW_COPPER = register("storage_blocks/raw_copper");
    public static final BlockItemTagId STORAGE_BLOCKS_RAW_GOLD = register("storage_blocks/raw_gold");
    public static final BlockItemTagId STORAGE_BLOCKS_RAW_IRON = register("storage_blocks/raw_iron");
    public static final BlockItemTagId STORAGE_BLOCKS_REDSTONE = register("storage_blocks/redstone");
    public static final BlockItemTagId STORAGE_BLOCKS_RESIN = register("storage_blocks/resin");
    public static final BlockItemTagId STORAGE_BLOCKS_SLIME = register("storage_blocks/slime");
    public static final BlockItemTagId STORAGE_BLOCKS_WHEAT = register("storage_blocks/wheat");
    public static final BlockItemTagId OVERWORLD_NATURAL_LOGS = register("natural_logs/overworld");
    public static final BlockItemTagId NETHER_NATURAL_LOGS = register("natural_logs/nether");
    public static final BlockItemTagId NATURAL_LOGS = register("natural_logs");
    public static final BlockItemTagId NATURAL_WOODS = register("natural_woods");
    public static final BlockItemTagId STRIPPED_LOGS = register("stripped_logs");
    public static final BlockItemTagId STRIPPED_WOODS = register("stripped_woods");
    public static final BlockItemTagId PLAYER_WORKSTATIONS_CRAFTING_TABLES = register("player_workstations/crafting_tables");
    public static final BlockItemTagId PLAYER_WORKSTATIONS_FURNACES = register("player_workstations/furnaces");
    public static final BlockItemTagId SKULLS = register(TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(TagUtil.C_TAG_NAMESPACE, "skulls")), ItemTags.SKULLS);
    public static final BlockItemTagId ROPES = register("ropes");
    public static final BlockItemTagId CHAINS = register("chains");
    public static final BlockItemTagId HIDDEN_FROM_RECIPE_VIEWERS = register("hidden_from_recipe_viewers");
    public static final BlockItemTagId ORE_BEARING_GROUND_DEEPSLATE = register("ore_bearing_ground/deepslate");
    public static final BlockItemTagId ORE_BEARING_GROUND_NETHERRACK = register("ore_bearing_ground/netherrack");
    public static final BlockItemTagId ORE_BEARING_GROUND_STONE = register("ore_bearing_ground/stone");
    public static final BlockItemTagId ORE_RATES_DENSE = register("ore_rates/dense");
    public static final BlockItemTagId ORE_RATES_SINGULAR = register("ore_rates/singular");
    public static final BlockItemTagId ORE_RATES_SPARSE = register("ore_rates/sparse");
    public static final BlockItemTagId ORES_IN_GROUND_DEEPSLATE = register("ores_in_ground/deepslate");
    public static final BlockItemTagId ORES_IN_GROUND_NETHERRACK = register("ores_in_ground/netherrack");
    public static final BlockItemTagId ORES_IN_GROUND_STONE = register("ores_in_ground/stone");

    private static BlockItemTagId register(String tagId) {
        Identifier id = Identifier.fromNamespaceAndPath(TagUtil.C_TAG_NAMESPACE, tagId);
        return BlockItemTagId.create(id, id);
    }

    private static BlockItemTagId register(TagKey<Block> block, TagKey<Item> item) {
        return new BlockItemTagId(block, item);
    }
}
