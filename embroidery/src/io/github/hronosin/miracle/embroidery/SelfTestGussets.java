package io.github.hronosin.miracle.embroidery;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTabOutput;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * The self-test of Fabric API's creative tab, menu and particle provider modules, as far as they go
 * without a running game (its registries bootstrapped).
 */
final class SelfTestGussets {

    private SelfTestGussets() {
    }

    @SuppressWarnings("unchecked")
    static void run(BiConsumer<String, Boolean> check) {
        // --- creative tabs
        check.accept("creative tabs: Fabric's builder refuses a tab with no title, as Fabric's",
                throwsWith(() -> FabricCreativeModeTab.builder().build(), "No display name set for CreativeModeTab"));
        CreativeModeTab unplaced = FabricCreativeModeTab.builder().title(Component.literal("Unplaced")).build();
        check.accept("creative tabs: a tab of Fabric's builder has no place until the pages give it one",
                unplaced.row() == null && unplaced.column() == -1);

        CreativeModeTab.ItemDisplayParameters params = new CreativeModeTab.ItemDisplayParameters(FeatureFlags.VANILLA_SET, false, null);
        List<ItemStack> display = new LinkedList<>();
        List<ItemStack> search = new LinkedList<>();
        FabricCreativeModeTabOutput out = new FabricCreativeModeTabOutput(params, display, search);
        out.accept(Items.STONE);
        out.accept(Items.DIRT);
        out.insertAfter(Items.STONE, Items.GRANITE);
        out.insertBefore(new ItemStack(Items.STONE), List.of(new ItemStack(Items.ANDESITE)), CreativeModeTab.TabVisibility.PARENT_TAB_ONLY);
        out.insertAfter(Items.BEDROCK, Items.DIORITE);
        check.accept("creative tabs: stacks go in after, before, or last when what they follow isn't there; a tab's own only in it",
                items(display).equals(List.of(Items.ANDESITE, Items.STONE, Items.GRANITE, Items.DIRT, Items.DIORITE))
                        && items(search).equals(List.of(Items.STONE, Items.GRANITE, Items.DIRT, Items.DIORITE)));
        check.accept("creative tabs: a stack of two is refused, as Fabric's",
                throwsWith(() -> out.accept(new ItemStack(Items.STONE, 2)), "Stack size must be exactly 1"));
        check.accept("creative tabs: the output tells the features and whether operator items show",
                out.getEnabledFeatures() == FeatureFlags.VANILLA_SET && !out.shouldShowOpRestrictedItems());
        var building = Shelves.key("building_blocks");
        check.accept("creative tabs: one event a tab, the same each time asked",
                CreativeModeTabEvents.modifyOutputEvent(building) == CreativeModeTabEvents.modifyOutputEvent(building)
                        && CreativeModeTabEvents.modifyOutputEvent(building) != CreativeModeTabEvents.modifyOutputEvent(Shelves.key("op_blocks")));
        check.accept("creative tabs: the game's keys are the game's tabs",
                BuiltInRegistries.CREATIVE_MODE_TAB.getValue(building) != null
                        && BuiltInRegistries.CREATIVE_MODE_TAB.getValue(Shelves.key("inventory")) != null);

        // --- menus with data
        StreamCodec<RegistryFriendlyByteBuf, String> text = (StreamCodec<RegistryFriendlyByteBuf, String>) (StreamCodec<?, ?>) ByteBufCodecs.STRING_UTF8;
        // (an ExtendedMenuType is made only with the game's MenuType constructor opened, as Embroidery does
        // in the game: the real-game probe of test.sh makes them)
        ExtendedMenuProvider<String> provider = new ExtendedMenuProvider<>() {
            @Override
            public String getScreenOpeningData(ServerPlayer player) {
                return "data";
            }

            @Override
            public Component getDisplayName() {
                return Component.literal("Title");
            }

            @Override
            public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
                return null;
            }
        };
        check.accept("menus: an extended provider is found as itself or in a game's simple provider made of it, a plain one not",
                Sleeves.extended(provider) == provider
                        && Sleeves.extended(new SimpleMenuProvider(provider, Component.literal("x"))) == provider
                        && Sleeves.extended(new SimpleMenuProvider((id, inv, p) -> null, Component.literal("x"))) == null);
        boolean[] closed = new boolean[1];
        Sleeves.closing(null, provider, () -> closed[0] = true);
        check.accept("menus: opening closes the screen before unless the provider says not to (it closes by default)",
                closed[0] && new net.fabricmc.fabric.api.menu.v1.FabricMenuProvider() { }.shouldCloseCurrentScreen());

        RegistryAccess access = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
        Identifier id = Identifier.fromNamespaceAndPath("test", "box");
        Sleeves.OpenScreen.CODEC.encode(buf, new Sleeves.OpenScreen(id, 300, Component.literal("Box"),
                (StreamCodec<RegistryFriendlyByteBuf, Object>) (StreamCodec<?, ?>) text, "inside"));
        Identifier readId = buf.readIdentifier();
        int container = buf.readByte();
        Component title = ComponentSerialization.STREAM_CODEC.decode(buf);
        String data = text.decode(buf);
        check.accept("menus: the open-screen payload is Fabric's bytes: id, the number as a byte, the title, the data",
                readId.equals(id) && container == (byte) 300 && title.getString().equals("Box") && data.equals("inside")
                        && buf.readableBytes() == 0 && Sleeves.OPEN_ID.toString().equals("fabric-menu-api-v1:open_screen"));
        RegistryFriendlyByteBuf again = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
        Sleeves.OpenScreen.CODEC.encode(again, new Sleeves.OpenScreen(id, 5, Component.literal("Box"),
                (StreamCodec<RegistryFriendlyByteBuf, Object>) (StreamCodec<?, ?>) text, "inside"));
        Sleeves.OpenScreen back = Sleeves.OpenScreen.CODEC.decode(again);
        check.accept("menus: a payload for a menu nobody registered reads with no data (the client says so, as Fabric's)",
                back.identifier().equals(id) && back.containerId() == 5 && back.data() == null);

        // --- particle providers
        check.accept("particles: one registry of providers",
                ParticleProviderRegistry.getInstance() == ParticleProviderRegistry.getInstance() && ParticleProviderRegistry.getInstance() != null);
        check.accept("particles: a null type is refused",
                throwsWith(() -> ParticleProviderRegistry.getInstance().register(null,
                        (ParticleProviderRegistry.PendingParticleProvider<net.minecraft.core.particles.SimpleParticleType>) s -> null), "particle type"));
    }

    private static List<net.minecraft.world.item.Item> items(List<ItemStack> stacks) {
        return stacks.stream().map(ItemStack::getItem).toList();
    }

    private static boolean throwsWith(Runnable r, String part) {
        try {
            r.run();
            return false;
        } catch (RuntimeException e) {
            return String.valueOf(e.getMessage()).contains(part);
        }
    }
}
