package net.fabricmc.fabric.api.client.renderer.v1.mesh;

import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

/** The atlas a quad's texture coordinates are in: the blocks' or the items'. */
@SuppressWarnings("deprecation")
public enum QuadAtlas {
    BLOCK(TextureAtlas.LOCATION_BLOCKS, AtlasIds.BLOCKS),
    ITEM(TextureAtlas.LOCATION_ITEMS, AtlasIds.ITEMS);

    private final Identifier location;
    private final Identifier id;

    QuadAtlas(Identifier location, Identifier id) {
        this.location = location;
        this.id = id;
    }

    /** By the atlas texture's location; null for an atlas quads aren't in. */
    public static QuadAtlas ofLocation(Identifier location) {
        for (QuadAtlas a : values()) {
            if (a.location.equals(location)) {
                return a;
            }
        }
        return null;
    }

    /** By the atlas's id; null for an atlas quads aren't in. */
    public static QuadAtlas ofId(Identifier id) {
        for (QuadAtlas a : values()) {
            if (a.id.equals(id)) {
                return a;
            }
        }
        return null;
    }

    public Identifier getTextureLocation() {
        return location;
    }

    public Identifier getId() {
        return id;
    }
}
