package com.badsmokes.client.gui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Client-side mirror of guide progress, fed by server packets. */
public final class TutorialData {

    public record StepDef(String id, String parent, Item icon, boolean sideBranch, long bit) {}

    public static final List<StepDef> STEPS = List.of(
            new StepDef("seeds", null, com.badsmokes.item.ModItems.TOBACCO_SEEDS, false, 1L),
            new StepDef("plant", "seeds", Items.WOODEN_HOE, false, 1L << 1),
            new StepDef("harvest", "plant", com.badsmokes.item.ModItems.TOBACCO_LEAF, false, 1L << 2),
            new StepDef("dry", "harvest", com.badsmokes.item.ModItems.DRIED_TOBACCO, false, 1L << 3),
            new StepDef("supplies", "dry", com.badsmokes.item.ModItems.ROLLING_PAPER, false, 1L << 4),
            new StepDef("roll", "supplies", com.badsmokes.item.ModItems.CIGARETTE, false, 1L << 5),
            new StepDef("fire", "roll", com.badsmokes.item.ModItems.LIGHTER, false, 1L << 6),
            new StepDef("light", "fire", com.badsmokes.item.ModItems.LIT_CIGARETTE, false, 1L << 7),
            new StepDef("smoke", "light", com.badsmokes.item.ModItems.LIT_CIGARETTE, false, 1L << 8),
            new StepDef("wrapper", "dry", com.badsmokes.item.ModItems.CIGAR_WRAPPER, true, 1L << 9),
            new StepDef("cigar", "wrapper", com.badsmokes.item.ModItems.CIGAR, true, 1L << 10),
            new StepDef("cuban", "cigar", com.badsmokes.item.ModItems.CUBAN_CIGAR, true, 1L << 11),
            new StepDef("premium", "roll", com.badsmokes.item.ModItems.PREMIUM_CIGARETTE, true, 1L << 12),
            new StepDef("pack", "roll", com.badsmokes.item.ModItems.CIGARETTE_PACK, true, 1L << 13),
            new StepDef("gold", "fire", com.badsmokes.item.ModItems.GOLD_LIGHTER, true, 1L << 14),
            new StepDef("ashtray", "light", com.badsmokes.item.ModItems.ASHTRAY, true, 1L << 15),
            new StepDef("holder", "premium", com.badsmokes.item.ModItems.CIGARETTE_HOLDER, true, 1L << 16),
            new StepDef("connoisseur", "cuban", com.badsmokes.item.ModItems.LIT_CUBAN_CIGAR, true, 1L << 17)
    );

    private static final Set<String> unlocked = new HashSet<>();
    private static boolean hintShown = false;

    private TutorialData() {}

    public static boolean isUnlocked(String id) { return unlocked.contains(id); }
    public static Set<String> allUnlocked() { return unlocked; }

    public static StepDef byId(String id) {
        for (StepDef s : STEPS) if (s.id().equals(id)) return s;
        return null;
    }

    public static void unlock(String id) {
        if (unlocked.add(id)) pushKeyHint(id);
    }

    public static void sync(long bits) {
        unlocked.clear();
        for (StepDef s : STEPS) {
            if ((bits & s.bit()) != 0) unlocked.add(s.id());
        }
    }

    private static void pushKeyHint(String id) {
        if (hintShown || !"seeds".equals(id)) return;
        hintShown = true;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        // First-hint chat needed to go through a 4-arg ChatComponent.addMessage
        // overload in 26.x — rather than fake a MessageSignature/GuiMessageSource
        // pair for a one-off tip, we rely on the toast (which already says
        // which key opens it). Keep state so legacy worlds only show it once.
    }

}
