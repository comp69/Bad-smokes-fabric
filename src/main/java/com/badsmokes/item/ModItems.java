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

    public static final Item ASHTRAY = register("ashtray", AshtrayItem::new,
            new Item.Properties().stacksTo(1));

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

    static {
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

    /** Max puffs for a lit item (used in tooltips). */
    public static int maxPuffs(Item item) {
        return item instanceof LitSmokeItem lit ? lit.maxPuffs() : 0;
    }

    public static void initialize() {
        // Creative tab entry is handled via FAPI tab events in BadSmokes init
    }
}
