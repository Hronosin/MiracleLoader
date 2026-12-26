package io.github.hronosin.miracle.embroidery;

import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;

/** Saved data read and written with a world's registries: the same calls, a provider of another kind in 26.4 (its fallback). */
final class TagIO {

    private TagIO() {
    }

    static ValueInput in(ProblemReporter reporter, RegistryAccess registries, CompoundTag tag) {
        return TagValueInput.create(reporter, registries, tag);
    }

    static TagValueOutput out(ProblemReporter reporter, RegistryAccess registries) {
        return TagValueOutput.createWithContext(reporter, registries);
    }
}
