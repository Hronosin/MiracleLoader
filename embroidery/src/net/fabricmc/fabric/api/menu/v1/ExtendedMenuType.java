package net.fabricmc.fabric.api.menu.v1;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a menu type whose client side is made with the
 * data its {@link ExtendedMenuProvider} sent, read by {@link #getStreamCodec()}. Opened only through
 * an {@code ExtendedMenuProvider}; the game's {@code create(int, Inventory)} refuses.
 */
public class ExtendedMenuType<T extends AbstractContainerMenu, D> extends MenuType<T> {

    private final ExtendedFactory<T, D> factory;
    private final StreamCodec<? super RegistryFriendlyByteBuf, D> streamCodec;

    public ExtendedMenuType(ExtendedFactory<T, D> factory, StreamCodec<? super RegistryFriendlyByteBuf, D> streamCodec) {
        super(null, FeatureFlags.VANILLA_SET);
        this.factory = Objects.requireNonNull(factory, "menu factory cannot be null");
        this.streamCodec = Objects.requireNonNull(streamCodec, "stream codec cannot be null");
    }

    @Override
    public final T create(int containerId, Inventory inventory) {
        throw new UnsupportedOperationException("Use ExtendedMenuType.create(int, Inventory, FriendlyByteBuf)!");
    }

    public T create(int containerId, Inventory inventory, D data) {
        return factory.create(containerId, inventory, data);
    }

    public StreamCodec<? super RegistryFriendlyByteBuf, D> getStreamCodec() {
        return streamCodec;
    }

    @FunctionalInterface
    public interface ExtendedFactory<T extends AbstractContainerMenu, D> {
        T create(int containerId, Inventory inventory, D data);
    }
}
