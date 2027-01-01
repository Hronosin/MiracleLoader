package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.fabricmc.fabric.api.menu.v1.FabricMenuProvider;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Fabric API's menu module ({@code fabric-menu-api-v1}): a menu opened with data for the client.
 * {@code ServerPlayer.openMenu} sends Fabric's {@code fabric-menu-api-v1:open_screen} payload
 * instead of the game's packet when the provider is an {@link ExtendedMenuProvider} (or a game's
 * {@code SimpleMenuProvider} made of one); the client makes the menu with the data and opens its
 * screen, as the game does with its own packet. Same payload, same bytes as Fabric's: a real
 * Fabric client or server on the other end understands it.
 */
public final class Sleeves {

    static final Identifier OPEN_ID = Identifier.fromNamespaceAndPath("fabric-menu-api-v1", "open_screen");

    private static boolean wired;

    private static final class Reach {
        static final Field CONSTRUCTOR = Wire.field(SimpleMenuProvider.class, "menuConstructor");
    }

    private Sleeves() {
    }

    /** What opens an extended menu: the provider itself, or the one a game's {@code SimpleMenuProvider} wraps; else null. */
    static ExtendedMenuProvider<?> extended(Object provider) {
        if (provider instanceof ExtendedMenuProvider<?> e) {
            return e;
        }
        if (provider instanceof SimpleMenuProvider s && Wire.get(Reach.CONSTRUCTOR, s) instanceof ExtendedMenuProvider<?> e) {
            return e;
        }
        return null;
    }

    /** The payload's type and codec, registered once (the first menu opened, or a client meeting a server). */
    static synchronized void wire() {
        if (!wired) {
            wired = true;
            Wire.PLAY_TO_CLIENT.register(OpenScreen.TYPE, OpenScreen.CODEC);
        }
    }

    /**
     * {@code openMenu}'s {@code closeContainer()} (a menu open already): closed on the client too
     * unless the provider says not to ({@code FabricMenuProvider.shouldCloseCurrentScreen}), when
     * only the server's side of it closes.
     */
    static void closing(Object player, Object provider, Runnable close) {
        if (!(provider instanceof FabricMenuProvider f) || f.shouldCloseCurrentScreen()) {
            close.run();
        } else {
            ((ServerPlayer) player).doCloseContainer();
        }
    }

    /**
     * {@code openMenu}'s {@code send} of the game's open-screen packet: Fabric's payload instead
     * for an extended provider (whose menu is the player's already, as Fabric has it, while it
     * says its data); an extended menu must come from an extended provider and the other way
     * round ({@code IllegalArgumentException}).
     */
    static void opening(Object player, Object provider, Object menuObject, Runnable send) {
        ServerPlayer p = (ServerPlayer) player;
        AbstractContainerMenu menu = (AbstractContainerMenu) menuObject;
        ExtendedMenuProvider<?> extended = extended(provider);
        boolean extendedType = menu.getType() instanceof ExtendedMenuType<?, ?>;
        if (extended == null) {
            if (extendedType) {
                throw new IllegalArgumentException("[Fabric] Extended menu " + BuiltInRegistries.MENU.getKey(menu.getType())
                        + " must be opened with an ExtendedMenuProvider!");
            }
            send.run();
            return;
        }
        p.containerMenu = menu;
        if (!extendedType) {
            throw new IllegalArgumentException("[Fabric] Non-extended menu " + BuiltInRegistries.MENU.getKey(menu.getType())
                    + " must not be opened with an ExtendedMenuProvider!");
        }
        sendOpenPacket(p, extended, menu, menu.containerId);
    }

    /** Fabric's {@code Networking.sendOpenPacket}. */
    @SuppressWarnings("unchecked")
    static <D> void sendOpenPacket(ServerPlayer player, ExtendedMenuProvider<D> provider, AbstractContainerMenu menu, int containerId) {
        java.util.Objects.requireNonNull(player, "player is null");
        java.util.Objects.requireNonNull(provider, "factory is null");
        java.util.Objects.requireNonNull(menu, "menu is null");
        Identifier id = BuiltInRegistries.MENU.getKey(menu.getType());
        if (id == null) {
            System.err.println("[Embroidery] Trying to open unregistered menu " + menu.getType());
            return;
        }
        StreamCodec<RegistryFriendlyByteBuf, Object> codec = (StreamCodec<RegistryFriendlyByteBuf, Object>) codec(id);
        java.util.Objects.requireNonNull(codec, () -> "Codec for " + id + " is not registered!");
        D data = provider.getScreenOpeningData(player);
        wire();
        ServerPlayNetworking.send(player, new OpenScreen(id, containerId, provider.getDisplayName(), codec, data));
    }

    /** The data codec of the extended menu type registered under {@code id}, or null. */
    static StreamCodec<? super RegistryFriendlyByteBuf, ?> codec(Identifier id) {
        MenuType<?> type = BuiltInRegistries.MENU.getValue(id);
        return type instanceof ExtendedMenuType<?, ?> e ? e.getStreamCodec() : null;
    }

    /** Fabric's open-screen payload: the menu's id, its number (a byte), its title, and its data. */
    record OpenScreen(Identifier identifier, int containerId, Component title, StreamCodec<RegistryFriendlyByteBuf, Object> innerCodec,
                      Object data) implements CustomPacketPayload {

        static final CustomPacketPayload.Type<OpenScreen> TYPE = new CustomPacketPayload.Type<>(OPEN_ID);
        static final StreamCodec<RegistryFriendlyByteBuf, OpenScreen> CODEC = CustomPacketPayload.codec(OpenScreen::write, OpenScreen::read);

        @SuppressWarnings("unchecked")
        private static OpenScreen read(RegistryFriendlyByteBuf buf) {
            Identifier id = buf.readIdentifier();
            StreamCodec<RegistryFriendlyByteBuf, Object> codec = (StreamCodec<RegistryFriendlyByteBuf, Object>) codec(id);
            int containerId = buf.readByte();
            Component title = ComponentSerialization.STREAM_CODEC.decode(buf);
            Object data = codec == null ? null : codec.decode(buf);
            return new OpenScreen(id, containerId, title, codec, data);
        }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeIdentifier(identifier);
            buf.writeByte(containerId);
            ComponentSerialization.STREAM_CODEC.encode(buf, title);
            innerCodec.encode(buf, data);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The client's side: the payload heard, the menu made with its data, its screen opened. */
    static final class Client {

        private static boolean wired;

        private static final class Reach {
            static final Method GET_CONSTRUCTOR;
            static final Method CREATE;

            static {
                try {
                    GET_CONSTRUCTOR = MenuScreens.class.getDeclaredMethod("getConstructor", MenuType.class);
                    GET_CONSTRUCTOR.setAccessible(true);
                    Class<?> constructor = Class.forName("net.minecraft.client.gui.screens.MenuScreens$ScreenConstructor", false,
                            MenuScreens.class.getClassLoader());
                    CREATE = constructor.getDeclaredMethod("create", AbstractContainerMenu.class, Inventory.class, Component.class);
                    CREATE.setAccessible(true);
                } catch (ReflectiveOperationException e) {
                    throw new ExceptionInInitializerError(e);
                }
            }
        }

        private Client() {
        }

        static synchronized void wire() {
            Sleeves.wire();
            if (!wired) {
                wired = true;
                ClientPlayNetworking.registerGlobalReceiver(OpenScreen.TYPE, (payload, context) -> open(payload, context.client()));
            }
        }

        /** Fabric's {@code ClientNetworking.openScreen}. */
        @SuppressWarnings({"unchecked", "rawtypes"})
        static void open(OpenScreen payload, Minecraft client) {
            Identifier id = payload.identifier();
            MenuType<?> type = BuiltInRegistries.MENU.getValue(id);
            if (type == null) {
                System.err.println("[Embroidery] Unknown menu ID: " + id);
                return;
            }
            if (!(type instanceof ExtendedMenuType extended)) {
                System.err.println("[Embroidery] Received extended opening packet for non-extended menu " + id);
                return;
            }
            try {
                Object constructor = Reach.GET_CONSTRUCTOR.invoke(null, type);
                if (constructor == null) {
                    System.err.println("[Embroidery] Screen not registered for menu " + id + "!");
                    return;
                }
                Inventory inventory = client.player.getInventory();
                AbstractContainerMenu menu = extended.create(payload.containerId(), inventory, payload.data());
                Screen screen = (Screen) Reach.CREATE.invoke(constructor, menu, inventory, payload.title());
                client.player.containerMenu = ((MenuAccess<?>) screen).getMenu();
                client.gui.setScreen(screen);
            } catch (InvocationTargetException e) {
                throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
