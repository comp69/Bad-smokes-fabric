package com.badsmokes.item;

import com.badsmokes.BadSmokes;
import com.badsmokes.block.ModBlocks;
import com.badsmokes.component.ModComponents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.component.Consumables;

import java.util.HashMap;
import java.util.Map;

public class ModItems {

    private static final Map<Item, LitSmokeItem> LIT_FOR = new HashMap<>();

    private static ResourceKey<Item> key(String name) {
        return ResourceKey.create(BuiltInRegistries.ITEM.key(),
                Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, name));
    }

    private static <T extends Item> T register(String name,
                                               java.util.function.Function<Item.Properties, T> factory,
                                               Item.Properties props) {
        ResourceKey<Item> k = key(name);
        T item = factory.apply(props.setId(k));
        Registry.register(BuiltInRegistries.ITEM, k, item);
        return item;
    }

    // ── Fire ─────────────────────────────────────────────────────────────────
    public static final Item LIGHTER = register("lighter",
            p -> new IgniterItem(p, IgniterItem.Type.LIGHTER),
            new Item.Properties().durability(64));

    public static final Item GOLD_LIGHTER = register("gold_lighter",
            p -> new IgniterItem(p, IgniterItem.Type.GOLD),
            new Item.Properties().durability(256).rarity(Rarity.UNCOMMON));

    public static final Item MATCHES = register("matches",
            p -> new IgniterItem(p, IgniterItem.Type.MATCHES),
            new Item.Properties().stacksTo(16));

    // ── Cigarettes ───────────────────────────────────────────────────────────
    public static final Item CIGARETTE = register("cigarette", Item::new,
            new Item.Properties().stacksTo(20));

    public static final Item PREMIUM_CIGARETTE = register("premium_cigarette", Item::new,
            new Item.Properties().stacksTo(10).rarity(Rarity.UNCOMMON));

    public static final Item LIT_CIGARETTE = register("lit_cigarette",
            p -> new LitSmokeItem(p, false, 4, 50, 30),
            new Item.Properties().stacksTo(1));

    public static final Item LIT_PREMIUM_CIGARETTE = register("lit_premium_cigarette",
            p -> new LitSmokeItem(p, false, 6, 60, 30),
            new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));

    // ── Cigars ───────────────────────────────────────────────────────────────
    public static final Item CIGAR = register("cigar", Item::new,
            new Item.Properties().stacksTo(8));

    public static final Item CUBAN_CIGAR = register("cuban_cigar", Item::new,
            new Item.Properties().stacksTo(4).rarity(Rarity.RARE));

    public static final Item LIT_CIGAR = register("lit_cigar",
            p -> new LitSmokeItem(p, true, 8, 70, 50),
            new Item.Properties().stacksTo(1));

    public static final Item LIT_CUBAN_CIGAR = register("lit_cuban_cigar",
            p -> new LitSmokeItem(p, true, 12, 80, 50),
            new Item.Properties().stacksTo(1).rarity(Rarity.RARE));

    // ── Pack + accessories ───────────────────────────────────────────────────
    public static final Item CIGARETTE_PACK = register("cigarette_pack",
            CigarettePackItem::new, new Item.Properties().durability(20));

    /** Held: stub out the off-hand smoke. Placed: a tray you can rest a smoke on. */
    public static final Item ASHTRAY = register("ashtray",
            p -> new AshtrayItem(ModBlocks.ASHTRAY, p),
            new Item.Properties().stacksTo(16));

    public static final Item CIGARETTE_HOLDER = register("cigarette_holder",
            CigaretteHolderItem::new,
            new Item.Properties().durability(100).rarity(Rarity.UNCOMMON));

    // ── Materials ────────────────────────────────────────────────────────────
    public static final Item TOBACCO_SEEDS = register("tobacco_seeds",
            p -> new BlockItem(ModBlocks.TOBACCO_CROP, p),
            new Item.Properties());

    public static final Item TOBACCO_LEAF  = register("tobacco_leaf", Item::new, new Item.Properties());
    public static final Item DRIED_TOBACCO = register("dried_tobacco", Item::new, new Item.Properties());
    public static final Item ROLLING_PAPER = register("rolling_paper", Item::new, new Item.Properties());
    public static final Item CIGAR_WRAPPER = register("cigar_wrapper", Item::new, new Item.Properties());
    public static final Item FILTER        = register("filter", Item::new, new Item.Properties());
    /** Leaves cured on a drying rack above a lit campfire: stronger, smokier. */
    public static final Item FIRE_CURED_TOBACCO = register("fire_cured_tobacco", Item::new,
            new Item.Properties().rarity(Rarity.UNCOMMON));

    // ── Pipe + quitting ──────────────────────────────────────────────────────
    public static final Item PIPE = register("pipe", PipeItem::new,
            new Item.Properties().durability(48));

    public static final Item NICOTINE_GUM = register("nicotine_gum", NicotineGumItem::new,
            new Item.Properties().stacksTo(16).food(
                    new FoodProperties.Builder().nutrition(0).saturationModifier(0f)
                            .alwaysEdible().build(),
                    Consumables.defaultFood().consumeSeconds(1.0f).build()));

    // ── Workstations ─────────────────────────────────────────────────────────
    public static final Item DRYING_RACK = register("drying_rack",
            p -> new BlockItem(ModBlocks.DRYING_RACK, p),
            new Item.Properties().useBlockDescriptionPrefix());

    public static final Item ROLLING_TABLE = register("rolling_table",
            p -> new BlockItem(ModBlocks.ROLLING_TABLE, p),
            new Item.Properties().useBlockDescriptionPrefix());

    public static final Item HUMIDOR = register("humidor",
            p -> new BlockItem(ModBlocks.HUMIDOR, p),
            new Item.Properties().useBlockDescriptionPrefix());

    // ── Cigar cutter, butts, vending ─────────────────────────────────────────
    public static final Item CIGAR_CUTTER = register("cigar_cutter", CigarCutterItem::new,
            new Item.Properties().durability(128));

    /** What is left of a smoke. Litter if flicked away; goes in an ashtray. */
    public static final Item BUTT = register("butt", Item::new, new Item.Properties());

    public static final Item VENDING_MACHINE = register("vending_machine",
            p -> new net.minecraft.world.item.DoubleHighBlockItem(ModBlocks.VENDING_MACHINE, p),
            new Item.Properties().useBlockDescriptionPrefix());

    public static final Item SLOT_MACHINE = register("slot_machine",
            p -> new SlotMachineItem(ModBlocks.SLOT_MACHINE, p),
            new Item.Properties().useBlockDescriptionPrefix().rarity(Rarity.UNCOMMON));

    /** Opens / locks the slot machine with the same number. */
    public static final Item MACHINE_KEY = register("machine_key", Item::new,
            new Item.Properties().stacksTo(1));

    // ── Cannabis ─────────────────────────────────────────────────────────────
    public static final Item CANNABIS_SEEDS = register("cannabis_seeds",
            p -> new BlockItem(ModBlocks.CANNABIS_CROP, p),
            new Item.Properties());

    public static final Item CANNABIS_BUD     = register("cannabis_bud", Item::new, new Item.Properties());
    public static final Item DRIED_CANNABIS   = register("dried_cannabis", Item::new, new Item.Properties());
    public static final Item GROUND_CANNABIS  = register("ground_cannabis", Item::new, new Item.Properties());

    public static final Item GRINDER = register("grinder", GrinderItem::new,
            new Item.Properties().durability(96));

    public static final Item JOINT = register("joint", Item::new,
            new Item.Properties().stacksTo(16));

    public static final Item LIT_JOINT = register("lit_joint",
            p -> new LitSmokeItem(p, false, 5, 55, 30, true),
            new Item.Properties().stacksTo(1));

    public static final Item CANNABIS_BROWNIE = register("cannabis_brownie", BrownieItem::new,
            new Item.Properties().stacksTo(16).food(
                    new FoodProperties.Builder().nutrition(4).saturationModifier(0.4f)
                            .alwaysEdible().build()));

    static {
        LIT_FOR.put(JOINT, (LitSmokeItem) LIT_JOINT);
        LIT_FOR.put(CIGARETTE, (LitSmokeItem) LIT_CIGARETTE);
        LIT_FOR.put(PREMIUM_CIGARETTE, (LitSmokeItem) LIT_PREMIUM_CIGARETTE);
        LIT_FOR.put(CIGAR, (LitSmokeItem) LIT_CIGAR);
        LIT_FOR.put(CUBAN_CIGAR, (LitSmokeItem) LIT_CUBAN_CIGAR);
    }

    /** Given an unlit smokable, returns its lit twin (or null). */
    public static LitSmokeItem litFor(Item unlit) {
        return LIT_FOR.get(unlit);
    }

    /** Creates a fresh lit stack with a full component loadout. */
    public static ItemStack newLit(LitSmokeItem lit) {
        ItemStack stack = new ItemStack(lit);
        stack.set(ModComponents.PUFFS_LEFT, lit.maxPuffs());
        stack.set(ModComponents.IS_SMOKING, false);
        stack.set(ModComponents.SMOKE_TICKS, 0);
        stack.set(ModComponents.SPENT, false);
        return stack;
    }

    /** Given a lit smokable, returns its unlit twin (or null). */
    public static Item unlitFor(Item lit) {
        for (Map.Entry<Item, LitSmokeItem> e : LIT_FOR.entrySet()) {
            if (e.getValue() == lit) return e.getKey();
        }
        return null;
    }

    /** Unlit cigarette / premium / cigar / cuban. */
    public static boolean isUnlitSmoke(ItemStack s) {
        return !s.isEmpty() && litFor(s.getItem()) != null;
    }

    /** Cigars (and Cubans) must have the cap cut off before they will light. */
    public static boolean needsCut(ItemStack s) {
        return (s.is(CIGAR) || s.is(CUBAN_CIGAR)) && !s.getOrDefault(ModComponents.CUT, false);
    }

    /** An unlit smoke that is ready to light right now (cigars cut). */
    public static boolean isLightable(ItemStack s) {
        return isUnlitSmoke(s) && !needsCut(s);
    }

    /** Anything you can hand to someone: unlit or lit cigarettes and cigars. */
    public static boolean isSmoke(ItemStack s) {
        return isUnlitSmoke(s) || s.getItem() instanceof LitSmokeItem;
    }

    /** Holder and pipe share the holder's animation and tick logic. */
    public static boolean isHolderLike(ItemStack s) {
        return s.is(CIGARETTE_HOLDER) || s.is(PIPE);
    }

    /** A lit stack that has already burnt down to {@code puffs} puffs. */
    public static ItemStack litWithPuffs(LitSmokeItem lit, int puffs) {
        ItemStack stack = newLit(lit);
        puffs = Math.max(1, Math.min(lit.maxPuffs(), puffs));
        stack.set(ModComponents.PUFFS_LEFT, puffs);
        int stage = Math.max(0, Math.min(3, lit.maxPuffs() - puffs));
        if (stage > 0) {
            stack.set(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA,
                    new net.minecraft.world.item.component.CustomModelData(
                            java.util.List.of((float) stage), java.util.List.of(),
                            java.util.List.of(), java.util.List.of()));
        }
        return stack;
    }

    /**
     * Lights one unlit smoke held in {@code hand}. The lit one ends up in
     * that hand (ready to smoke); any spares go back into the inventory.
     */
    public static boolean lightInHand(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        LitSmokeItem lit = litFor(held.getItem());
        if (lit == null) return false;
        ItemStack spares = held.copyWithCount(held.getCount() - 1);
        player.setItemInHand(hand, newLit(lit));
        if (!spares.isEmpty() && !player.getInventory().add(spares)) {
            player.drop(spares, false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
        return true;
    }

    /** Max puffs for a lit item (used in tooltips). */
    public static int maxPuffs(Item item) {
        return item instanceof LitSmokeItem lit ? lit.maxPuffs() : 0;
    }

    public static void initialize() {
        // Creative tab entry is handled via FAPI tab events in BadSmokes init
    }
}
