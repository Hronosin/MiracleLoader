package net.fabricmc.fabric.api.resource.conditions.v1;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.packs.metadata.MetadataSectionType;

import java.util.List;
import java.util.regex.Pattern;

/** Miracle Embroidery's stand-in for Fabric API's: a pack's overlays, each applied when its condition holds. */
public record FabricOverlayMetadataSection(List<Entry> overlays) {

    public static final MetadataSectionType<FabricOverlayMetadataSection> TYPE = new MetadataSectionType<>(ResourceConditions.OVERLAYS_KEY,
            Entry.CODEC.listOf().fieldOf("entries")
                    .xmap(FabricOverlayMetadataSection::new, FabricOverlayMetadataSection::overlays).codec());

    /** One overlay: the directory in the pack, and when it's laid over. */
    public record Entry(ResourceCondition condition, String overlay) {

        private static final Pattern DIRECTORY = Pattern.compile("[-_a-zA-Z0-9.]+");
        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceCondition.CODEC.fieldOf("condition").forGetter(Entry::condition),
                Codec.STRING.validate(d -> DIRECTORY.matcher(d).matches()
                        ? DataResult.success(d) : DataResult.error(() -> "Directory name is invalid")).fieldOf("directory").forGetter(Entry::overlay)
        ).apply(i, Entry::new));
    }
}
