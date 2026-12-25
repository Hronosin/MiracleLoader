package net.fabricmc.fabric.api.transfer.v1.item.base;

import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleVariantStorage;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Miracle Embroidery's stand-in for Fabric API's: one slot of items, of one variant at a time. */
public abstract class SingleItemStorage extends SingleVariantStorage<ItemVariant> {

    @Override
    protected final ItemVariant getBlankVariant() {
        return ItemVariant.blank();
    }

    public void readValue(ValueInput input) {
        SingleVariantStorage.readValue(this, ItemVariant.CODEC, ItemVariant::blank, input);
    }

    public void writeValue(ValueOutput output) {
        SingleVariantStorage.writeValue(this, ItemVariant.CODEC, output);
    }
}
