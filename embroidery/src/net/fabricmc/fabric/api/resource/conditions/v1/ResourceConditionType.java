package net.fabricmc.fabric.api.resource.conditions.v1;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/** Miracle Embroidery's stand-in for Fabric API's: a kind of condition, by its id, and how it's read. */
public interface ResourceConditionType<T extends ResourceCondition> {

    Codec<ResourceConditionType<?>> TYPE_CODEC = Identifier.CODEC.comapFlatMap(id -> {
        ResourceConditionType<?> type = ResourceConditions.getConditionType(id);
        return type == null ? DataResult.error(() -> "Unknown resource condition key: " + id) : DataResult.success(type);
    }, ResourceConditionType::id);

    Identifier id();

    MapCodec<T> codec();

    static <T extends ResourceCondition> ResourceConditionType<T> create(Identifier id, MapCodec<T> codec) {
        Objects.requireNonNull(id, "id cannot be null");
        Objects.requireNonNull(codec, "codec cannot be null");
        return new ResourceConditionType<>() {
            @Override
            public Identifier id() {
                return id;
            }

            @Override
            public MapCodec<T> codec() {
                return codec;
            }
        };
    }
}
