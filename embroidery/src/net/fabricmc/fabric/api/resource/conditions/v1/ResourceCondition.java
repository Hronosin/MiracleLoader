package net.fabricmc.fabric.api.resource.conditions.v1;

import com.mojang.serialization.Codec;
import net.minecraft.resources.RegistryOps;

import java.util.List;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a condition a resource is loaded under
 * ({@code "fabric:load_conditions"} in its JSON).
 */
public interface ResourceCondition {

    /** One condition: its {@code "condition"} says which type, the rest is the type's own. */
    Codec<ResourceCondition> CODEC = ResourceConditionType.TYPE_CODEC
            .dispatch("condition", ResourceCondition::getType, ResourceConditionType::codec);

    Codec<List<ResourceCondition>> LIST_CODEC = CODEC.listOf();

    /** One condition, or a list of them that must all hold. */
    Codec<ResourceCondition> CONDITION_CODEC = Codec.withAlternative(CODEC, LIST_CODEC,
            all -> ResourceConditions.and(all.toArray(ResourceCondition[]::new)));

    ResourceConditionType<?> getType();

    /** Whether it holds; {@code registryInfo} finds registries, null where there are none (the client's resources, overlays). */
    boolean test(RegistryOps.RegistryInfoLookup registryInfo);
}
