package net.fabricmc.fabric.api.transfer.v1.fluid;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import io.github.hronosin.miracle.embroidery.bobbin.Hems;
import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.ReportedException;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;

/** Miracle Embroidery's stand-in for Fabric API's: a player's hand item and a fluid storage, filled or emptied into each other. */
public final class FluidStorageUtil {

    private FluidStorageUtil() {
    }

    /**
     * Fills the hand's item from the storage, or else empties it into the storage, with the
     * sound; says whether anything moved. Meant for a block's use, on both sides.
     */
    public static boolean interactWithFluidStorage(Storage<FluidVariant> storage, Player player, InteractionHand hand) {
        Storage<FluidVariant> handStorage = ContainerItemContext.forPlayerInteraction(player, hand).find(FluidStorage.ITEM);
        if (handStorage == null) {
            return false;
        }
        Item handItem = player.getItemInHand(hand).getItem();
        try {
            return moveWithSound(storage, handStorage, player, true, handItem) || moveWithSound(handStorage, storage, player, false, handItem);
        } catch (Exception e) {
            CrashReport report = CrashReport.forThrowable(e, "Interacting with fluid storage");
            CrashReportCategory details = report.addCategory("Interaction details");
            details.setDetail("Player", () -> Hems.forPlayer(player));
            details.setDetail("Hand", hand);
            details.setDetail("Hand item", handItem::toString);
            details.setDetail("Fluid storage", () -> java.util.Objects.toString(storage, null));
            throw new ReportedException(report);
        }
    }

    private static boolean moveWithSound(Storage<FluidVariant> from, Storage<FluidVariant> to, Player player, boolean fill, Item handItem) {
        for (StorageView<FluidVariant> view : from) {
            if (view.isResourceBlank()) {
                continue;
            }
            FluidVariant resource = view.getResource();
            long maxExtracted;
            try (Transaction test = Transaction.openOuter()) {
                maxExtracted = view.extract(resource, Long.MAX_VALUE, test);
            }
            try (Transaction move = Transaction.openOuter()) {
                long accepted = to.insert(resource, maxExtracted, move);
                if (accepted > 0 && view.extract(resource, accepted, move) == accepted) {
                    move.commit();
                    SoundEvent sound = fill ? FluidVariantAttributes.getFillSound(resource) : FluidVariantAttributes.getEmptySound(resource);
                    if (resource.isOf(Fluids.WATER)) {
                        if (fill && handItem == Items.GLASS_BOTTLE) {
                            sound = SoundEvents.BOTTLE_FILL;
                        }
                        if (!fill && handItem == Items.POTION) {
                            sound = SoundEvents.BOTTLE_EMPTY;
                        }
                    }
                    player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), sound, SoundSource.PLAYERS, 1, 1);
                    return true;
                }
            }
        }
        return false;
    }
}
