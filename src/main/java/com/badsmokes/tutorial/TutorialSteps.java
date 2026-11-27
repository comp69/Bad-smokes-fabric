package com.badsmokes.tutorial;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Shared step definitions. Server detects; client renders.
 * Index in the list IS the bit position for the progress bitmask.
 */
public class TutorialSteps {

    public record Step(String id, String parent, Item icon, boolean sideBranch) {}

    private static final List<Step> STEPS = new ArrayList<>();

    static {
        add("seeds",    null,   com.badsmokes.item.ModItems.TOBACCO_SEEDS, false);
        add("plant",    "seeds",Items.WOODEN_HOE, false);
        add("harvest",  "plant",com.badsmokes.item.ModItems.TOBACCO_LEAF, false);
        add("dry",      "rack",com.badsmokes.item.ModItems.DRIED_TOBACCO, false);
        add("supplies", "dry",  com.badsmokes.item.ModItems.ROLLING_PAPER, false);
        add("roll",     "table",com.badsmokes.item.ModItems.CIGARETTE, false);
        add("fire",     "roll", com.badsmokes.item.ModItems.LIGHTER, false);
        add("light",    "fire", com.badsmokes.item.ModItems.LIT_CIGARETTE, false);
        add("smoke",    "light",com.badsmokes.item.ModItems.LIT_CIGARETTE, false);

        add("wrapper",  "dry",  com.badsmokes.item.ModItems.CIGAR_WRAPPER, true);
        add("cigar",    "wrapper",com.badsmokes.item.ModItems.CIGAR, true);
        add("cuban",    "cigar",com.badsmokes.item.ModItems.CUBAN_CIGAR, true);
        add("premium",  "roll", com.badsmokes.item.ModItems.PREMIUM_CIGARETTE, true);
        add("pack",     "roll", com.badsmokes.item.ModItems.CIGARETTE_PACK, true);
        add("gold",     "fire", com.badsmokes.item.ModItems.GOLD_LIGHTER, true);
        add("ashtray",  "light",com.badsmokes.item.ModItems.ASHTRAY, true);
        add("holder",   "premium",com.badsmokes.item.ModItems.CIGARETTE_HOLDER, true);
        add("connoisseur","cuban",com.badsmokes.item.ModItems.LIT_CUBAN_CIGAR, true);

        // Added later: appended so the saved bit positions above never move.
        add("rack",     "harvest", com.badsmokes.item.ModItems.DRYING_RACK, false);
        add("table",    "supplies", com.badsmokes.item.ModItems.ROLLING_TABLE, false);
        add("fire_cured", "dry",  com.badsmokes.item.ModItems.FIRE_CURED_TOBACCO, true);
        add("humidor",  "cigar",  com.badsmokes.item.ModItems.HUMIDOR, true);
        add("pipe",     "dry",    com.badsmokes.item.ModItems.PIPE, true);
        add("gum",      "smoke",  com.badsmokes.item.ModItems.NICOTINE_GUM, true);
        add("pass",     "smoke",  com.badsmokes.item.ModItems.LIT_CIGARETTE, true);
        add("cutter",   "cigar",  com.badsmokes.item.ModItems.CIGAR_CUTTER, true);
        add("litter",   "smoke",  com.badsmokes.item.ModItems.BUTT, true);
        add("vending",  "fire",   com.badsmokes.item.ModItems.VENDING_MACHINE, true);
        add("cannabis", "seeds",  com.badsmokes.item.ModItems.CANNABIS_SEEDS, true);
        add("joint",    "cannabis", com.badsmokes.item.ModItems.JOINT, true);
        add("slots",    "fire",   com.badsmokes.item.ModItems.SLOT_MACHINE, true);
    }

    private static void add(String id, String parent, Item icon, boolean side) {
        STEPS.add(new Step(id, parent, icon, side));
    }

    public static List<Step> all() { return Collections.unmodifiableList(STEPS); }

    public static Step byId(String id) {
        for (Step s : STEPS) if (s.id().equals(id)) return s;
        return null;
    }

    public static int indexOf(String id) {
        for (int i = 0; i < STEPS.size(); i++) if (STEPS.get(i).id().equals(id)) return i;
        return -1;
    }

    public static long bit(String id) {
        int i = indexOf(id);
        return i < 0 ? 0 : (1L << i);
    }

    public static boolean has(long bits, String id) {
        return (bits & bit(id)) != 0;
    }

    public static long withAncestors(long bits, String id) {
        bits |= bit(id);
        Step s = byId(id);
        int guard = 0;
        while (s != null && s.parent() != null && guard++ < 64) {
            bits |= bit(s.parent());
            s = byId(s.parent());
        }
        return bits;
    }
}
