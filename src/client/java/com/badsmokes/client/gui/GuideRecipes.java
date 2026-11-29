package com.badsmokes.client.gui;

import com.badsmokes.BadSmokes;
import com.badsmokes.component.ModComponents;
import com.badsmokes.item.ModItems;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the guide draws under each step: real crafting-table grids, read
 * straight from the mod's own recipe files (so they can never drift from
 * the actual recipes), plus "station" pictures for the things that are not
 * crafted: rolling table, drying rack, humidor, cutter, grinder, lighter.
 *
 * Tag ingredients (any planks, any carpet...) cycle through their items
 * once a second, like a recipe viewer.
 */
public final class GuideRecipes {

    private GuideRecipes() {}

    /** One picture: a 3x3 crafting grid, or "inputs -> station -> output". */
    public static final class Visual {
        public final boolean crafting;
        /** crafting: 9 cells (row major); station: the inputs in order. */
        public final List<List<ItemStack>> cells;
        public final ItemStack result;
        /** station only: the block / tool it happens on or with. */
        public final ItemStack station;
        /** station only: translation key of the line under it. */
        public final String note;

        Visual(boolean crafting, List<List<ItemStack>> cells, ItemStack result, ItemStack station, String note) {
            this.crafting = crafting;
            this.cells = cells;
            this.result = result;
            this.station = station;
            this.note = note;
        }
    }

    private static Map<String, List<Visual>> cache;

    public static List<Visual> forStep(String id) {
        if (cache == null) cache = build();
        return cache.getOrDefault(id, List.of());
    }

    /** Tags are only known once in a world, so rebuild when the guide opens. */
    public static void invalidate() {
        cache = null;
    }

    // ── step -> pictures ────────────────────────────────────────────────────

    private static Map<String, List<Visual>> build() {
        Map<String, List<Visual>> m = new HashMap<>();
        add(m, "seeds", craft("tobacco_seeds_from_wheat"), craft("tobacco_seeds"));
        add(m, "harvest", station(ModItems.TOBACCO_SEEDS, Items.FARMLAND, stack(ModItems.TOBACCO_LEAF, 1), "plant"));
        add(m, "rack", craft("drying_rack"));
        add(m, "dry", station(ModItems.TOBACCO_LEAF, ModItems.DRYING_RACK, stack(ModItems.DRIED_TOBACCO, 1), "rack"));
        add(m, "fire_cured", station(ModItems.TOBACCO_LEAF, ModItems.DRYING_RACK,
                stack(ModItems.FIRE_CURED_TOBACCO, 1), "rack_fire"));
        add(m, "supplies", craft("rolling_paper"), craft("filter"));
        add(m, "table", craft("rolling_table"));
        add(m, "roll", table(stack(ModItems.CIGARETTE, 4), ModItems.ROLLING_PAPER, ModItems.DRIED_TOBACCO, ModItems.FILTER));
        add(m, "premium", table(stack(ModItems.PREMIUM_CIGARETTE, 3),
                ModItems.ROLLING_PAPER, ModItems.FIRE_CURED_TOBACCO, ModItems.FILTER));
        add(m, "fire", craft("lighter"), craft("matches"));
        add(m, "light", station(ModItems.CIGARETTE, ModItems.LIGHTER, stack(ModItems.LIT_CIGARETTE, 1), "light"));
        add(m, "wrapper", craft("cigar_wrapper"));
        add(m, "cigar", table(stack(ModItems.CIGAR, 2), ModItems.CIGAR_WRAPPER, ModItems.DRIED_TOBACCO,
                ModItems.DRIED_TOBACCO));
        add(m, "humidor", craft("humidor"));
        add(m, "cuban", station(ModItems.CIGAR, ModItems.HUMIDOR, stack(ModItems.CUBAN_CIGAR, 1), "humidor"));
        add(m, "pack", craft("cigarette_pack"));
        add(m, "gold", craft("gold_lighter"));
        add(m, "ashtray", craft("ashtray"));
        add(m, "holder", craft("cigarette_holder"));
        add(m, "pipe", craft("pipe"), station(ModItems.DRIED_TOBACCO, ModItems.PIPE, packedPipe(), "pipe"));
        add(m, "gum", craft("nicotine_gum"));
        add(m, "cutter", craft("cigar_cutter"), station(ModItems.CIGAR, ModItems.CIGAR_CUTTER, cutCigar(), "cutter"));
        add(m, "litter", craft("filter_from_butts"));
        add(m, "vending", craft("vending_machine"));
        add(m, "cannabis", craft("grinder"),
                station(ModItems.CANNABIS_BUD, ModItems.DRYING_RACK, stack(ModItems.DRIED_CANNABIS, 1), "rack"),
                station(ModItems.DRIED_CANNABIS, ModItems.GRINDER, stack(ModItems.GROUND_CANNABIS, 2), "grinder"));
        add(m, "joint", table(stack(ModItems.JOINT, 2), ModItems.ROLLING_PAPER, ModItems.GROUND_CANNABIS,
                ModItems.FILTER), craft("cannabis_brownie"));
        add(m, "slots", craft("slot_machine"));
        return m;
    }

    private static void add(Map<String, List<Visual>> m, String id, Visual... vs) {
        List<Visual> list = new ArrayList<>();
        for (Visual v : vs) if (v != null) list.add(v);
        if (!list.isEmpty()) m.put(id, list);
    }

    private static ItemStack stack(ItemLike i, int n) { return new ItemStack(i, n); }

    private static ItemStack cutCigar() {
        ItemStack s = new ItemStack(ModItems.CIGAR);
        s.set(ModComponents.CUT, true);
        return s;
    }

    private static ItemStack packedPipe() {
        ItemStack s = new ItemStack(ModItems.PIPE);
        s.set(ModComponents.PUFFS_LEFT, com.badsmokes.item.PipeItem.PUFFS);
        return s;
    }

    private static Visual station(ItemLike in, ItemLike at, ItemStack out, String note) {
        return new Visual(false, List.of(List.of(new ItemStack(in))), out, new ItemStack(at),
                "tutorial.badsmokes.station." + note);
    }

    /** Rolling table: the pieces go down in order, then it is rolled. */
    private static Visual table(ItemStack out, ItemLike... pieces) {
        List<List<ItemStack>> in = new ArrayList<>();
        for (ItemLike p : pieces) in.add(List.of(new ItemStack(p)));
        return new Visual(false, in, out, new ItemStack(ModItems.ROLLING_TABLE), "tutorial.badsmokes.station.table");
    }

    // ── crafting recipes from the mod's own data files ──────────────────────

    private static Visual craft(String name) {
        String path = "/data/" + BadSmokes.MOD_ID + "/recipe/" + name + ".json";
        try (InputStream in = GuideRecipes.class.getResourceAsStream(path)) {
            if (in == null) return null;
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            String type = o.get("type").getAsString();
            List<List<ItemStack>> cells = new ArrayList<>();
            for (int i = 0; i < 9; i++) cells.add(List.of());
            if (type.endsWith("crafting_shaped")) {
                JsonArray pattern = o.getAsJsonArray("pattern");
                JsonObject key = o.getAsJsonObject("key");
                int rows = pattern.size();
                int cols = 0;
                for (JsonElement r : pattern) cols = Math.max(cols, r.getAsString().length());
                // centre smaller patterns in the 3x3 like the crafting table shows them
                int oy = 0, ox = cols == 1 ? 1 : 0;
                for (int r = 0; r < rows; r++) {
                    String row = pattern.get(r).getAsString();
                    for (int c = 0; c < row.length(); c++) {
                        char ch = row.charAt(c);
                        if (ch == ' ') continue;
                        cells.set((r + oy) * 3 + c + ox, ingredient(key.get(String.valueOf(ch))));
                    }
                }
            } else if (type.endsWith("crafting_shapeless")) {
                JsonArray ings = o.getAsJsonArray("ingredients");
                for (int i = 0; i < ings.size() && i < 9; i++) cells.set(i, ingredient(ings.get(i)));
            } else {
                return null;
            }
            JsonObject res = o.getAsJsonObject("result");
            Item item = item(res.get("id").getAsString());
            int count = res.has("count") ? res.get("count").getAsInt() : 1;
            return new Visual(true, cells, new ItemStack(item, count), ItemStack.EMPTY, null);
        } catch (Exception e) {
            BadSmokes.LOGGER.warn("[Bad Smokes] guide: could not read recipe {}", name, e);
            return null;
        }
    }

    /** "minecraft:stick", "#minecraft:planks" or a list of those. */
    private static List<ItemStack> ingredient(JsonElement e) {
        List<ItemStack> out = new ArrayList<>();
        if (e == null) return out;
        if (e.isJsonArray()) {
            for (JsonElement x : e.getAsJsonArray()) out.addAll(ingredient(x));
            return out;
        }
        String s = e.getAsString();
        if (s.startsWith("#")) {
            TagKey<Item> tag = TagKey.create(Registries.ITEM, Identifier.parse(s.substring(1)));
            for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) out.add(new ItemStack(h.value()));
            if (out.isEmpty()) out.add(new ItemStack(Items.BARRIER));     // tags not synced yet
        } else {
            out.add(new ItemStack(item(s)));
        }
        return out;
    }

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElse(Items.BARRIER);
    }

    /** The alternative to show right now (cycles once a second). */
    public static ItemStack pick(List<ItemStack> options) {
        if (options.isEmpty()) return ItemStack.EMPTY;
        int i = (int) ((System.currentTimeMillis() / 1000L) % options.size());
        return options.get(i);
    }
}
