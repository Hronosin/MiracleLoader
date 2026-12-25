package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.Container;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.material.Fluid;

import java.lang.reflect.Field;
import java.util.Optional;

/**
 * Where the game's own blocks meet storages, as Fabric API's mixins make them meet: hoppers,
 * droppers and crafters moving into (and out of) any storage when there's no container there,
 * and the fluids' sounds. Called by the hooks, with the game's objects as they come.
 */
public final class Spouts {

    private static volatile Field facing;

    private Spouts() {
    }

    /** A hopper with no container before it: into the storage there, one item; null if there's none. */
    public static Boolean hopperOut(Object level, Object pos, Object hopper) {
        HopperBlockEntity self = (HopperBlockEntity) hopper;
        Direction direction = facingOf(self);
        Storage<ItemVariant> target = ItemStorage.SIDED.find((Level) level, ((BlockPos) pos).relative(direction), direction.getOpposite());
        if (target == null) {
            return null;
        }
        return StorageUtil.move(ContainerStorage.of(self, direction), target, v -> true, 1, null) == 1;
    }

    /** A hopper with no container above it: out of the storage there, one item; null if there's none. */
    public static Boolean hopperIn(Object level, Object hopper) {
        Hopper self = (Hopper) hopper;
        BlockPos above = BlockPos.containing(self.getLevelX(), self.getLevelY() + 1, self.getLevelZ());
        Storage<ItemVariant> source = ItemStorage.SIDED.find((Level) level, above, Direction.DOWN);
        if (source == null) {
            return null;
        }
        return StorageUtil.move(source, ContainerStorage.of(self, Direction.UP), v -> true, 1, null) == 1;
    }

    private static Direction facingOf(HopperBlockEntity hopper) {
        try {
            Field f = facing;
            if (f == null) {
                f = HopperBlockEntity.class.getDeclaredField("facing");
                f.setAccessible(true);
                facing = f;
            }
            return (Direction) f.get(hopper);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Embroidery: a hopper's facing can't be read", e);
        }
    }

    /** A crafter with no container before it: what it crafted into the storage there, as much as fits. */
    public static void crafter(Object level, Object pos, Object results, Object direction, Object into, Object remaining) {
        ItemStack left = (ItemStack) remaining;
        if (into != null || left.isEmpty()) {
            return;
        }
        Direction facing = (Direction) direction;
        Storage<ItemVariant> target = ItemStorage.SIDED.find((Level) level, ((BlockPos) pos).relative(facing), facing.getOpposite());
        if (target == null) {
            return;
        }
        try (Transaction transaction = Transaction.openOuter()) {
            long moved = target.insert(ItemVariant.of(left), ((ItemStack) results).getCount(), transaction);
            if (moved > 0) {
                left.shrink((int) moved);
                transaction.commit();
            }
        }
    }

    /**
     * A dropper (26.3) with no container before it: one item of the slot into the storage there;
     * says whether there was one (the dropper then neither drops nor tries further).
     */
    public static boolean dropper(Object level, Object pos, Object dropper, int slot, Object direction, Object into) {
        if (into != null) {
            return false;
        }
        Direction facing = (Direction) direction;
        Storage<ItemVariant> target = ItemStorage.SIDED.find((Level) level, ((BlockPos) pos).relative(facing), facing.getOpposite());
        if (target == null) {
            return false;
        }
        StorageUtil.move(ContainerStorage.of((DispenserBlockEntity) dropper, null).getSlot(slot), target, v -> true, 1, null);
        return true;
    }

    /** A fluid's pickup sound, if its handler gives one; null to leave the game's. */
    public static Optional<SoundEvent> pickupSound(Object fluid) {
        Fluid f = (Fluid) fluid;
        Optional<SoundEvent> sound = FluidVariantAttributes.getHandlerOrDefault(f).getFillSound(FluidVariant.of(f));
        return sound.isPresent() ? sound : null;
    }

    /** A bucket's emptying sound: its fluid's handler's, else the game's. */
    public static Object emptySound(Object bucket, Object sound) {
        Fluid content = Vessels.contentOf((BucketItem) bucket);
        return FluidVariantAttributes.getHandlerOrDefault(content).getEmptySound(FluidVariant.of(content)).orElse((SoundEvent) sound);
    }

    /** A container's setChanged, unless a storage is setting it (then it's told once, when committed). */
    public static void changed(Object container) {
        if (!Spools.quiet(container)) {
            ((Container) container).setChanged();
        }
    }
}
