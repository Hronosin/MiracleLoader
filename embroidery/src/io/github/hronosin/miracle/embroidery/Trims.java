package io.github.hronosin.miracle.embroidery;

import com.mojang.datafixers.util.Either;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.item.v1.CustomDamageHandler;
import net.fabricmc.fabric.api.item.v1.EnchantingContext;
import net.fabricmc.fabric.api.item.v1.EnchantmentEvents;
import net.fabricmc.fabric.api.item.v1.EquipmentSlotProvider;
import net.fabricmc.fabric.api.item.v1.FabricItem;
import net.fabricmc.fabric.api.item.v1.FabricItemStack;
import net.fabricmc.fabric.api.item.v1.ItemClickBehaviorCallback;
import net.fabricmc.fabric.api.item.v1.ResourceSource;
import net.fabricmc.fabric.api.util.EventResult;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.DependantName;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.component.TooltipProvider;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.enchantment.Enchantment;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Fabric API's item module, where the game meets it: what an item's properties carry to the item
 * (an equipment slot, custom damage, a model, more components), a component builder read back,
 * the items asked about enchantments and remainders where Fabric's mixins make the game ask
 * them, the tooltip registry's order, and enchantments changed as they load. Reached from the
 * hooks {@link Stitches} installs, and from Embroidery's {@code FabricItem} faces.
 */
public final class Trims {

    private Trims() {
    }

    // --- the faces' answers: Fabric API's defaults, and the item's own when it has the face ---------

    /**
     * What {@code FabricItem} and {@code FabricItemStack} answer by default, as Fabric's: here so
     * the faces' default methods and the game's hooks share them, and an item without the face
     * (Embroidery didn't put it on {@code Item}) still answers as the game would.
     */
    public static final class Faces {
        private Faces() {
        }

        /** An item's say: its own (a mod's override, or the face's default) when it wears the face, else the default. */
        static FabricItem of(Item item) {
            return (Object) item instanceof FabricItem f ? f : null;
        }

        public static ItemStackTemplate remainder(Item item, ItemStack stack) {
            FabricItem f = of(item);
            return f != null ? f.getCraftingRemainder(stack) : item.getCraftingRemainder();
        }

        public static boolean enchantable(Item item, ItemStack stack, Holder<Enchantment> enchantment, EnchantingContext context) {
            FabricItem f = of(item);
            return f != null ? f.canBeEnchantedWith(stack, enchantment, context) : enchantableByDefault(stack, enchantment, context);
        }

        /** At a table, the enchantment's primary items; elsewhere any it can go on (the game's own questions). */
        public static boolean enchantableByDefault(ItemStack stack, Holder<Enchantment> enchantment, EnchantingContext context) {
            return context == EnchantingContext.PRIMARY ? enchantment.value().isPrimaryItem(stack) : enchantment.value().canEnchant(stack);
        }

        /** {@code EnchantmentEvents.ALLOW_ENCHANTING} first; with no say there, the item's. */
        public static boolean stackEnchantable(ItemStack stack, Holder<Enchantment> enchantment, EnchantingContext context) {
            return EnchantmentEvents.ALLOW_ENCHANTING.invoker().allowEnchanting(enchantment, stack, context)
                    .orElseGet(() -> enchantable(stack.getItem(), stack, enchantment, context));
        }

        public static String creatorNamespace(Item item, ItemStack stack) {
            FabricItem f = of(item);
            return f != null ? f.getCreatorNamespace(stack) : creatorNamespaceByDefault(item, stack);
        }

        /**
         * Whoever made the stack: the item's namespace; a potion's or tipped arrow's, its potion's;
         * an enchanted book's with one enchantment, that enchantment's.
         */
        public static String creatorNamespaceByDefault(Item item, ItemStack stack) {
            Holder<?> holder = stack.typeHolder();
            if ((item instanceof PotionItem || item instanceof TippedArrowItem) && stack.has(DataComponents.POTION_CONTENTS)) {
                Optional<? extends Holder<?>> potion = stack.get(DataComponents.POTION_CONTENTS).potion();
                if (potion.isPresent()) {
                    holder = potion.get();
                }
            } else if (stack.is(Items.ENCHANTED_BOOK) && stack.has(DataComponents.STORED_ENCHANTMENTS)) {
                Set<? extends Holder<?>> enchantments = stack.get(DataComponents.STORED_ENCHANTMENTS).keySet();
                if (enchantments.size() == 1) {
                    holder = enchantments.iterator().next();
                }
            }
            return holder.unwrapKey().orElseThrow().identifier().getNamespace();
        }

        static boolean continueBreaking(Item item, Player player, ItemStack was, ItemStack now) {
            FabricItem f = of(item);
            return f != null && f.allowContinuingBlockBreaking(player, was, now);
        }

        static boolean animate(Item item, Player player, net.minecraft.world.InteractionHand hand, ItemStack was, ItemStack now) {
            FabricItem f = of(item);
            return f == null || f.allowComponentsUpdateAnimation(player, hand, was, now);
        }

        /** A tag's translation key ({@code FabricTagKey}): {@code tag.}, the registry (its namespace unless the game's), the tag, dotted. */
        public static String translationKey(net.minecraft.tags.TagKey<?> tag) {
            StringBuilder b = new StringBuilder("tag.");
            Identifier registry = tag.registry().identifier();
            Identifier id = tag.location();
            if (!registry.getNamespace().equals("minecraft")) {
                b.append(registry.getNamespace()).append(".");
            }
            b.append(registry.getPath().replace("/", ".")).append(".").append(id.getNamespace()).append(".")
                    .append(id.getPath().replace("/", ".").replace(":", "."));
            return b.toString();
        }
    }

    // --- what an item is made with: Item.Properties' extras ---------------------------------------

    /** Item.Properties' extras ({@code FabricItem.Properties}), carried to each item made with them (Fabric's FabricItemInternals). */
    public static final class Made {
        private record Extra(EquipmentSlotProvider slot, CustomDamageHandler damage) {
        }

        private static final Map<Item.Properties, Extra> PENDING = Collections.synchronizedMap(new WeakHashMap<>());
        private static final Map<Item, Extra> ITEMS = Collections.synchronizedMap(new IdentityHashMap<>());

        private Made() {
        }

        public static void equipmentSlot(Item.Properties properties, EquipmentSlotProvider provider) {
            PENDING.compute(properties, (k, e) -> new Extra(provider, e == null ? null : e.damage()));
        }

        public static void customDamage(Item.Properties properties, CustomDamageHandler handler) {
            PENDING.compute(properties, (k, e) -> new Extra(e == null ? null : e.slot(), handler));
        }

        /** An item made: what its properties were given (Fabric's ItemMixin, at the constructor's return). */
        static void made(Object properties, Object item) {
            Extra e = PENDING.get((Item.Properties) properties);
            if (e != null) {
                ITEMS.put((Item) item, e);
            }
        }

        /** The slot a stack goes to by its item's provider; null: the game's answer (Fabric's LivingEntityMixin). */
        static Object slot(Object entity, Object stack) {
            Extra e = ITEMS.get(((ItemStack) stack).getItem());
            return e == null || e.slot() == null ? null : e.slot().getEquipmentSlotForItem((LivingEntity) entity, (ItemStack) stack);
        }

        /** The custom damage handler of a stack's item, or null. */
        static CustomDamageHandler damage(ItemStack stack) {
            Extra e = ITEMS.get(stack.getItem());
            return e == null ? null : e.damage();
        }

        /**
         * {@code ItemStack.hurtAndBreak(amount, entity, slot)}'s inner call, through the item's
         * custom damage handler first, as Fabric's ItemStackMixin: what it answers is the damage
         * the game applies, unless it broke the stack.
         */
        static void hurt(Object self, Object amount, Object level, Object player, Object onBreak, Object entity, Object slot,
                         Hurt original) {
            ItemStack stack = (ItemStack) self;
            CustomDamageHandler handler = damage(stack);
            int damage = (Integer) amount;
            if (handler != null && !((LivingEntity) entity).hasInfiniteMaterials()) {
                boolean[] broke = {false};
                @SuppressWarnings("unchecked")
                Consumer<ItemStack> broken = (Consumer<ItemStack>) onBreak;
                damage = handler.hurtAndBreak(stack, damage, (LivingEntity) entity, (EquipmentSlot) slot, () -> {
                    broke[0] = true;
                    ItemStack copy = stack.copy();
                    stack.shrink(1);
                    broken.accept(copy);
                });
                if (broke[0]) {
                    return;
                }
            }
            original.call(stack, damage, level, player, onBreak);
        }

        /** The inner {@code hurtAndBreak} call. */
        @FunctionalInterface
        interface Hurt {
            void call(Object stack, int amount, Object level, Object player, Object onBreak);
        }

        // Item.Properties' own fields, as Fabric's ItemPropertiesMixin and access widener reach them
        private static final class Reach {
            static final VarHandle INITIALIZER;
            static final Field MODEL;
            static final VarHandle ID;

            static {
                try {
                    MethodHandles.Lookup l = MethodHandles.privateLookupIn(Item.Properties.class, MethodHandles.lookup());
                    INITIALIZER = l.findVarHandle(Item.Properties.class, "componentInitializer", DataComponentInitializers.Initializer.class);
                    ID = l.findVarHandle(Item.Properties.class, "id", ResourceKey.class);
                    MODEL = Item.Properties.class.getDeclaredField("model");
                    MODEL.setAccessible(true);
                } catch (ReflectiveOperationException e) {
                    throw new ExceptionInInitializerError(e);
                }
            }
        }

        @SuppressWarnings("unchecked")
        public static Item.Properties modifyComponents(Item.Properties properties, DataComponentInitializers.Initializer<Item> initializer) {
            DataComponentInitializers.Initializer<Item> had = (DataComponentInitializers.Initializer<Item>) Reach.INITIALIZER.get(properties);
            Reach.INITIALIZER.set(properties, had.andThen(initializer));
            return properties;
        }

        public static void modelId(Item.Properties properties, Identifier id) {
            try {
                Reach.MODEL.set(properties, DependantName.fixed(id));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Embroidery: can't set an item's model", e);
            }
        }

        @SuppressWarnings("unchecked")
        public static ResourceKey<Item> itemId(Item.Properties properties) {
            return (ResourceKey<Item>) Reach.ID.get(properties);
        }
    }

    // --- a component map's builder, read back --------------------------------------------------

    /** {@code DataComponentMap.Builder}'s map, read as Fabric's DataComponentMapBuilderMixin does. */
    public static final class Built {
        private static final VarHandle MAP;

        static {
            try {
                MAP = MethodHandles.privateLookupIn(DataComponentMap.Builder.class, MethodHandles.lookup())
                        .findVarHandle(DataComponentMap.Builder.class, "map", it.unimi.dsi.fastutil.objects.Reference2ObjectMap.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        private Built() {
        }

        private static Map<?, ?> map(DataComponentMap.Builder builder) {
            return (Map<?, ?>) MAP.get(builder);
        }

        @SuppressWarnings("unchecked")
        public static <T> T get(DataComponentMap.Builder builder, DataComponentType<T> type) {
            return (T) map(builder).get(type);
        }

        public static boolean contains(DataComponentMap.Builder builder, DataComponentType<?> type) {
            return map(builder).containsKey(type);
        }

        /** The value set for {@code type}; set from {@code fallback} first when there's none (null not allowed). */
        public static <T> T getOrCreate(DataComponentMap.Builder builder, DataComponentType<T> type, Supplier<T> fallback) {
            if (!contains(builder, type)) {
                builder.set(type, java.util.Objects.requireNonNull(fallback.get(), "Cannot insert null values to component map builder"));
            }
            return get(builder, type);
        }

        public static <T> T getOrDefault(DataComponentMap.Builder builder, DataComponentType<T> type, T fallback) {
            java.util.Objects.requireNonNull(fallback, "Cannot insert null values to component map builder");
            return getOrCreate(builder, type, () -> fallback);
        }

        /** The list set for {@code type}, copied mutable and set back, or a new empty one set. */
        public static <T> List<T> getOrEmpty(DataComponentMap.Builder builder, DataComponentType<List<T>> type) {
            List<T> list = new ArrayList<>(getOrCreate(builder, type, ArrayList::new));
            builder.set(type, list);
            return list;
        }
    }

    // --- what the game asks an item -------------------------------------------------------------

    /** The game's questions to an item, asked of Fabric API's faces where Fabric's mixins ask them. */
    static final class Asked {
        private Asked() {
        }

        /** Whether the stack takes the enchantment at {@code holder}, in this context ({@code FabricItemStack.canBeEnchantedWith}). */
        static Object enchantable(Object stack, Object holder, boolean primary) {
            @SuppressWarnings("unchecked")
            Holder<Enchantment> h = (Holder<Enchantment>) holder;
            EnchantingContext context = primary ? EnchantingContext.PRIMARY : EnchantingContext.ACCEPTABLE;
            return stack instanceof FabricItemStack f ? f.canBeEnchantedWith(h, context) : Faces.stackEnchantable((ItemStack) stack, h, context);
        }

        /** The remainder of a stack, asked of the stack ({@code FabricItemStack.getCraftingRemainder}). */
        static Object remainder(Object stack) {
            return stack instanceof FabricItemStack f ? f.getCraftingRemainder() : Faces.remainder(((ItemStack) stack).getItem(), (ItemStack) stack);
        }

        /** The remainder of the stack in a crafting grid's {@code slot}. */
        static Object remainder(Object input, Object slot) {
            return remainder(((CraftingInput) input).getItem((Integer) slot));
        }

        /** Fishing goes on with any fishing rod, a mod's too (Fabric's FishingHookMixin). */
        static boolean rod(Object stack) {
            return ((ItemStack) stack).getItem() instanceof FishingRodItem;
        }

        /** A stack clicked onto another in a menu: the listeners first; null: the game's way (Fabric's AbstractContainerMenuMixin). */
        static Object clicked(Object menu, Object player, Object action, Object slot, Object slotStack, Object carried) {
            EventResult r = ItemClickBehaviorCallback.EVENT.invoker().onItemClickBehavior((ItemStack) slotStack, (Slot) slot,
                    (ItemStack) carried, Carried.access((AbstractContainerMenu) menu), (ClickAction) action, (Player) player);
            return r == EventResult.PASS ? null : !r.allowAction();
        }

        private static final class Carried {
            private static final MethodHandle ACCESS;

            static {
                try {
                    ACCESS = MethodHandles.privateLookupIn(AbstractContainerMenu.class, MethodHandles.lookup())
                            .findVirtual(AbstractContainerMenu.class, "createCarriedSlotAccess", java.lang.invoke.MethodType.methodType(SlotAccess.class));
                } catch (ReflectiveOperationException e) {
                    throw new ExceptionInInitializerError(e);
                }
            }

            static SlotAccess access(AbstractContainerMenu menu) {
                try {
                    return (SlotAccess) ACCESS.invokeExact(menu);
                } catch (Throwable t) {
                    throw new IllegalStateException(t);
                }
            }
        }
    }

    // --- tooltips -------------------------------------------------------------------------------

    /** The client's tooltip lines, made: Fabric's {@code ItemTooltipCallback}. */
    static void tooltip(Object stack, Object context, Object flag, Object lines) {
        @SuppressWarnings("unchecked")
        List<Component> list = (List<Component>) lines;
        ItemTooltipCallback.EVENT.invoker().getTooltip((ItemStack) stack, (Item.TooltipContext) context, (TooltipFlag) flag, list);
    }

    /**
     * The tooltip registry ({@code ItemComponentTooltipProviderRegistry}): mods' components drawn
     * first, last, or before or after the game's, in the game's own order, read from
     * {@code ItemStack.addDetailsToTooltip} as Fabric reads it.
     */
    public static final class Tooltips {
        private record Pair<T>(DataComponentType<T> component, TooltipProvider.Getter<T> getter) {
        }

        private static final List<Pair<?>> FIRST = new ArrayList<>();
        private static final List<Pair<?>> LAST = new ArrayList<>();
        private static final Map<DataComponentType<?>, List<Pair<?>>> BEFORE = new IdentityHashMap<>();
        private static final Map<DataComponentType<?>, List<Pair<?>>> AFTER = new IdentityHashMap<>();
        /** The game's attributes, which its tooltip draws by a call of its own, not a component's. */
        static final Object ATTRIBUTES = new Object();
        private static volatile boolean modded;
        private static volatile List<DataComponentType<?>> vanilla;
        /** Per tooltip being made on this thread: how far along the game's order it is (Fabric's local int). */
        private static final ThreadLocal<Deque<int[]>> AT = ThreadLocal.withInitial(ArrayDeque::new);

        private Tooltips() {
        }

        public static <T> void first(DataComponentType<T> type, TooltipProvider.Getter<T> getter) {
            FIRST.add(new Pair<>(type, getter));
            modified();
        }

        public static <T> void last(DataComponentType<T> type, TooltipProvider.Getter<T> getter) {
            LAST.add(new Pair<>(type, getter));
            modified();
        }

        public static <T> void before(DataComponentType<?> anchor, DataComponentType<T> type, TooltipProvider.Getter<T> getter) {
            BEFORE.computeIfAbsent(anchor, k -> new ArrayList<>()).add(new Pair<>(type, getter));
            modified();
        }

        public static <T> void after(DataComponentType<?> anchor, DataComponentType<T> type, TooltipProvider.Getter<T> getter) {
            AFTER.computeIfAbsent(anchor, k -> new ArrayList<>()).add(new Pair<>(type, getter));
            modified();
        }

        private static void modified() {
            modded = true;
            order();
        }

        /** The game's order of components in its tooltip: each first read of a {@code DataComponents} field, and the attributes' call. */
        static List<DataComponentType<?>> order() {
            List<DataComponentType<?>> o = vanilla;
            if (o == null) {
                o = vanilla = scrape();
            }
            return o;
        }

        private static List<DataComponentType<?>> scrape() {
            byte[] bytes;
            try (InputStream in = ItemStack.class.getClassLoader().getResourceAsStream("net/minecraft/world/item/ItemStack.class")) {
                if (in == null) {
                    throw new IllegalStateException("Embroidery: the game's ItemStack isn't readable");
                }
                bytes = in.readAllBytes();
            } catch (IOException e) {
                throw new IllegalStateException("Embroidery: can't read the game's ItemStack", e);
            }
            ClassModel cm = ClassFile.of().parse(bytes);
            String details = "(Lnet/minecraft/world/item/Item$TooltipContext;Lnet/minecraft/world/item/component/TooltipDisplay;"
                    + "Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/TooltipFlag;Ljava/util/function/Consumer;)V";
            String attributes = "(Ljava/util/function/Consumer;Lnet/minecraft/world/item/component/TooltipDisplay;Lnet/minecraft/world/entity/player/Player;)V";
            MethodModel m = cm.methods().stream()
                    .filter(x -> x.methodName().equalsString("addDetailsToTooltip") && x.methodType().equalsString(details))
                    .findAny().orElseThrow(() -> new IllegalStateException("Embroidery: the game's ItemStack has no addDetailsToTooltip"));
            List<DataComponentType<?>> out = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            m.code().orElseThrow().forEach(e -> {
                if (e instanceof FieldInstruction f && f.opcode() == java.lang.classfile.Opcode.GETSTATIC
                        && f.owner().asInternalName().equals("net/minecraft/core/component/DataComponents")
                        && f.typeSymbol().descriptorString().equals("Lnet/minecraft/core/component/DataComponentType;")) {
                    if (seen.add(f.name().stringValue())) {
                        try {
                            out.add((DataComponentType<?>) DataComponents.class.getField(f.name().stringValue()).get(null));
                        } catch (ReflectiveOperationException ex) {
                            throw new IllegalStateException(ex);
                        }
                    }
                } else if (e instanceof InvokeInstruction i && i.name().equalsString("addAttributeTooltips")
                        && i.type().equalsString(attributes) && i.owner().asInternalName().equals("net/minecraft/world/item/ItemStack")) {
                    out.add(DataComponents.ATTRIBUTE_MODIFIERS);
                }
            });
            if (out.isEmpty()) {
                throw new IllegalStateException("Found no component types in appendTooltip method");
            }
            return Collections.unmodifiableList(out);
        }

        /** A tooltip begins: its place in the game's order starts at nothing. */
        static void begin() {
            if (modded) {
                AT.get().push(new int[1]);
            }
        }

        /** A tooltip is done. */
        static void end() {
            if (modded) {
                Deque<int[]> at = AT.get();
                if (!at.isEmpty()) {
                    at.pop();
                }
            }
        }

        /**
         * The game is about to draw {@code type} (null: it's done): what the mods put before it, and
         * after each of the game's components passed on the way, as Fabric's preAppendTooltip.
         */
        static void reach(Object self, Object type, Object context, Object display, Object consumer, Object flag) {
            if (!modded) {
                return;
            }
            Deque<int[]> stack = AT.get();
            if (stack.isEmpty()) {
                return;
            }
            if (type == ATTRIBUTES) {
                type = DataComponents.ATTRIBUTE_MODIFIERS;
            }
            int[] idx = stack.peek();
            ItemStack item = (ItemStack) self;
            Item.TooltipContext ctx = (Item.TooltipContext) context;
            TooltipDisplay shown = (TooltipDisplay) display;
            @SuppressWarnings("unchecked")
            Consumer<Component> out = (Consumer<Component>) consumer;
            TooltipFlag f = (TooltipFlag) flag;
            if (idx[0] == 0) {
                Set<DataComponentType<?>> drawing = new HashSet<>();
                for (Pair<?> p : FIRST) {
                    append(p, item, ctx, shown, out, f, drawing);
                }
            }
            List<DataComponentType<?>> order = order();
            if (idx[0] > order.size()) {
                return;
            }
            while (true) {
                if (idx[0] > 0) {
                    DataComponentType<?> previous = order.get(idx[0] - 1);
                    Set<DataComponentType<?>> drawing = new HashSet<>();
                    drawing.add(previous);
                    around(AFTER, item, previous, ctx, shown, out, f, drawing);
                }
                if (idx[0] == order.size()) {
                    idx[0]++;
                    break;
                }
                DataComponentType<?> next = order.get(idx[0]);
                Set<DataComponentType<?>> drawing = new HashSet<>();
                drawing.add(next);
                around(BEFORE, item, next, ctx, shown, out, f, drawing);
                idx[0]++;
                if (next == type) {
                    break;
                }
            }
            if (type == null) {
                Set<DataComponentType<?>> drawing = new HashSet<>();
                for (Pair<?> p : LAST) {
                    append(p, item, ctx, shown, out, f, drawing);
                }
            }
        }

        private static void around(Map<DataComponentType<?>, List<Pair<?>>> where, ItemStack item, DataComponentType<?> anchor,
                                   Item.TooltipContext ctx, TooltipDisplay shown, Consumer<Component> out, TooltipFlag f,
                                   Set<DataComponentType<?>> drawing) {
            List<Pair<?>> pairs = where.get(anchor);
            if (pairs != null) {
                for (Pair<?> p : pairs) {
                    append(p, item, ctx, shown, out, f, drawing);
                }
            }
        }

        private static <T> void append(Pair<T> p, ItemStack item, Item.TooltipContext ctx, TooltipDisplay shown,
                                       Consumer<Component> out, TooltipFlag f, Set<DataComponentType<?>> drawing) {
            if (!drawing.add(p.component())) {
                return;
            }
            around(BEFORE, item, p.component(), ctx, shown, out, f, drawing);
            item.addToTooltip(p.component(), p.getter(), ctx, shown, out, f);
            around(AFTER, item, p.component(), ctx, shown, out, f, drawing);
            drawing.remove(p.component());
        }
    }

    // --- enchantments, as they load ---------------------------------------------------------------

    /** Enchantments changed by {@code EnchantmentEvents.MODIFY} as the game loads them (Fabric's EnchantmentUtil). */
    static final class Enchanting {
        /** The builder the mods are changing now, and whether any of its methods was called on it. */
        private static final ThreadLocal<Enchantment.Builder> BUILDING = new ThreadLocal<>();
        private static final ThreadLocal<boolean[]> TOUCHED = new ThreadLocal<>();

        private Enchanting() {
        }

        /** A builder method was called: if on the one being changed, it was changed (Fabric's EnchantmentBuilderMixin). */
        static void touched(Object builder) {
            if (BUILDING.get() == builder) {
                TOUCHED.get()[0] = true;
            }
        }

        /**
         * An entry loaded from a resource, about to be registered ({@code ResourceManagerRegistryLoadTask}'s
         * lambda): an enchantment the mods changed comes back as a new pending registration, its
         * info no longer the known pack's (so a client is sent it whole), as Fabric's
         * ResourceManagerRegistryLoadTaskMixin; null: it stands.
         */
        @SuppressWarnings("unchecked")
        static Object loaded(Object ops, Object resource, Object pending) {
            if (pending == null) {
                return null;
            }
            Object[] parts = Pending.parts(pending);
            Optional<Object> left = ((Either<Object, Exception>) parts[1]).left();
            if (left.isEmpty() || !(left.get() instanceof Enchantment enchantment)) {
                return null;
            }
            Enchantment changed = modify((ResourceKey<Enchantment>) parts[0], enchantment, source((Resource) resource),
                    lookup((RegistryOps<?>) ops));
            if (changed == null) {
                return null;
            }
            return Pending.make(parts[0], Either.left(changed),
                    new RegistrationInfo(Optional.empty(), ((RegistrationInfo) parts[2]).lifecycle()));
        }

        /** {@code RegistryLoadTask.PendingRegistration}, a record with a protected constructor. */
        private static final class Pending {
            static final Class<?> TYPE;
            static final MethodHandle KEY;
            static final MethodHandle VALUE;
            static final MethodHandle INFO;
            static final MethodHandle NEW;

            static {
                try {
                    TYPE = Class.forName("net.minecraft.resources.RegistryLoadTask$PendingRegistration", false, Trims.class.getClassLoader());
                    MethodHandles.Lookup l = MethodHandles.privateLookupIn(TYPE, MethodHandles.lookup());
                    KEY = l.findVirtual(TYPE, "key", java.lang.invoke.MethodType.methodType(ResourceKey.class));
                    VALUE = l.findVirtual(TYPE, "value", java.lang.invoke.MethodType.methodType(Either.class));
                    INFO = l.findVirtual(TYPE, "registrationInfo", java.lang.invoke.MethodType.methodType(RegistrationInfo.class));
                    NEW = l.findConstructor(TYPE, java.lang.invoke.MethodType.methodType(void.class, ResourceKey.class, Either.class, RegistrationInfo.class));
                } catch (ReflectiveOperationException e) {
                    throw new ExceptionInInitializerError(e);
                }
            }

            static Object[] parts(Object pending) {
                try {
                    return new Object[]{KEY.invoke(pending), VALUE.invoke(pending), INFO.invoke(pending)};
                } catch (Throwable t) {
                    throw new IllegalStateException(t);
                }
            }

            static Object make(Object key, Object value, Object info) {
                try {
                    return NEW.invoke(key, value, info);
                } catch (Throwable t) {
                    throw new IllegalStateException(t);
                }
            }
        }

        static Enchantment modify(ResourceKey<Enchantment> key, Enchantment enchantment, ResourceSource source, HolderGetter.Provider lookup) {
            Enchantment.Builder builder = Enchantment.enchantment(enchantment.definition());
            builder.exclusiveWith(enchantment.exclusiveSet());
            DataComponentMap.Builder effects = Reach.effects(builder);
            effects.addAll(enchantment.effects());
            for (TypedDataComponent<?> c : enchantment.effects()) {
                if (c.value() instanceof List<?> list) {
                    Reach.effectsList(builder, c.type()).addAll(list);
                }
            }
            boolean[] touched = {false};
            BUILDING.set(builder);
            TOUCHED.set(touched);
            try {
                EnchantmentEvents.MODIFY.invoker().modify(key, builder, source);
                EnchantmentEvents.MODIFY_WITH_LOOKUP.invoker().modify(key, builder, source, lookup);
            } finally {
                BUILDING.remove();
                TOUCHED.remove();
            }
            if (!touched[0]) {
                return null;
            }
            return new Enchantment(enchantment.description(), Reach.definition(builder), Reach.exclusive(builder),
                    Reach.effects(builder).build());
        }

        /** Where a resource came from, in Fabric's words: the game's built-in packs, a mod's, or a datapack. */
        static ResourceSource source(Resource resource) {
            net.minecraft.server.packs.PackLocationInfo at = resource.source().location();
            if (at.source() != PackSource.BUILT_IN) {
                return ResourceSource.DATA_PACK;
            }
            return io.github.hronosin.miracle.toolchain.Scripture.isMods(at.id()) ? ResourceSource.MOD : ResourceSource.VANILLA;
        }

        /** The registries a loader reads with, as a {@code HolderGetter.Provider}. */
        private static HolderGetter.Provider lookup(RegistryOps<?> ops) {
            return new HolderGetter.Provider() {
                @Override
                @SuppressWarnings({"unchecked", "rawtypes"})
                public <T> Optional<? extends HolderGetter<T>> lookup(ResourceKey<? extends net.minecraft.core.Registry<? extends T>> registry) {
                    return ops.getter((ResourceKey) registry);
                }
            };
        }

        /** {@code Enchantment.Builder}'s own fields and its list maker, as Fabric's accessor reaches them. */
        private static final class Reach {
            static final VarHandle DEFINITION;
            static final VarHandle EXCLUSIVE;
            static final VarHandle EFFECTS;
            static final MethodHandle LIST;

            static {
                try {
                    MethodHandles.Lookup l = MethodHandles.privateLookupIn(Enchantment.Builder.class, MethodHandles.lookup());
                    DEFINITION = l.findVarHandle(Enchantment.Builder.class, "definition", Enchantment.EnchantmentDefinition.class);
                    EXCLUSIVE = l.findVarHandle(Enchantment.Builder.class, "exclusiveSet", HolderSet.class);
                    EFFECTS = l.findVarHandle(Enchantment.Builder.class, "effectMapBuilder", DataComponentMap.Builder.class);
                    LIST = l.findVirtual(Enchantment.Builder.class, "getEffectsList",
                            java.lang.invoke.MethodType.methodType(List.class, DataComponentType.class));
                } catch (ReflectiveOperationException e) {
                    throw new ExceptionInInitializerError(e);
                }
            }

            static Enchantment.EnchantmentDefinition definition(Enchantment.Builder b) {
                return (Enchantment.EnchantmentDefinition) DEFINITION.get(b);
            }

            @SuppressWarnings("unchecked")
            static HolderSet<Enchantment> exclusive(Enchantment.Builder b) {
                return (HolderSet<Enchantment>) EXCLUSIVE.get(b);
            }

            static DataComponentMap.Builder effects(Enchantment.Builder b) {
                return (DataComponentMap.Builder) EFFECTS.get(b);
            }

            @SuppressWarnings("unchecked")
            static List<Object> effectsList(Enchantment.Builder b, DataComponentType<?> type) {
                try {
                    return (List<Object>) LIST.invoke(b, type);
                } catch (Throwable t) {
                    throw new IllegalStateException(t);
                }
            }
        }
    }

    // --- the client's ---------------------------------------------------------------------------

    /** What the client asks items, as Fabric's client mixins: loaded only on a client. */
    static final class Client {
        private Client() {
        }

        /**
         * Breaking goes on although the held stack changed, when its item says so (Fabric's
         * MultiPlayerGameModeMixin): {@code now} is the hand's stack, {@code was} the one breaking began with.
         */
        static boolean sameTarget(Object now, Object was, boolean same) {
            if (same) {
                return true;
            }
            ItemStack old = (ItemStack) was;
            ItemStack held = (ItemStack) now;
            Player player = net.minecraft.client.Minecraft.getInstance().player;
            return old.is(held.getItem()) && Faces.continueBreaking(old.getItem(), player, old, held);
        }

        private static final VarHandle MAIN;
        private static final VarHandle OFF;

        static {
            try {
                Class<?> c = net.minecraft.client.player.FirstPersonHandsAndItems.class;
                MethodHandles.Lookup l = MethodHandles.privateLookupIn(c, MethodHandles.lookup());
                MAIN = l.findVarHandle(c, "mainHandItem", ItemStack.class);
                OFF = l.findVarHandle(c, "offHandItem", ItemStack.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        /**
         * Before the hands tick: a stack whose components changed is taken as is, without the
         * re-equip animation, when its item says so (Fabric's FirstPersonHandsAndItemsMixin).
         */
        static void hands(Object hands, Object localPlayer) {
            Player player = (Player) localPlayer;
            ItemStack main = player.getMainHandItem();
            ItemStack had = (ItemStack) MAIN.get(hands);
            if (had.getItem() == main.getItem()
                    && !Faces.animate(had.getItem(), player, net.minecraft.world.InteractionHand.MAIN_HAND, had, main)) {
                MAIN.set(hands, main);
            }
            ItemStack off = player.getOffhandItem();
            ItemStack hadOff = (ItemStack) OFF.get(hands);
            if (hadOff.getItem() == off.getItem()
                    && !Faces.animate(hadOff.getItem(), player, net.minecraft.world.InteractionHand.OFF_HAND, hadOff, off)) {
                OFF.set(hands, off);
            }
        }
    }

}
