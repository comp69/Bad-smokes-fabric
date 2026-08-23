package com.badsmokes.client.gui;

import com.badsmokes.BadSmokes;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;

import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Custom animated toast (NOT vanilla). Slides in from the right with an
 * ease-out-back bounce, holds, then accelerates off. Queues if several
 * unlock at once.
 */
public final class TutorialToast {

    private static final int W = 190, H = 46;
    private static final long SLIDE_IN = 420, HOLD = 3400, SLIDE_OUT = 380;

    private static final Queue<String> pending = new ArrayDeque<>();
    private static Active active = null;
    private static boolean soundPlayed = false;

    private record Active(String id, long start) {}

    public static void push(String stepId) {
        pending.add(stepId);
        soundPlayed = false;
    }

    public static void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "tutorial_toast"),
                TutorialToast::render);
    }

    private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;

        long now = Util.getMillis();
        if (active == null && !pending.isEmpty()) {
            active = new Active(pending.poll(), now);
            soundPlayed = false;
        }
        if (active == null) return;

        if (!soundPlayed) {
            soundPlayed = true;
            mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.5f, 1.4f);
            mc.player.playSound(SoundEvents.BOOK_PAGE_TURN, 0.7f, 1.1f);
        }

        long t = now - active.start();
        int screenW = mc.getWindow().getGuiScaledWidth();

        float x;
        if (t < SLIDE_IN) {
            float p = t / (float) SLIDE_IN;
            x = screenW + 8 - easeOutBack(p) * (W + 8);
        } else if (t < SLIDE_IN + HOLD) {
            x = screenW - W;
        } else if (t < SLIDE_IN + HOLD + SLIDE_OUT) {
            float p = (t - SLIDE_IN - HOLD) / (float) SLIDE_OUT;
            x = (screenW - W) + p * p * (W + 12);
        } else {
            active = null;
            return;
        }

        int y = 8;
        int ix = (int) x;

        TutorialData.StepDef step = TutorialData.byId(active.id());
        if (step == null) { active = null; return; }

        graphics.fill(ix + 2, y + 2, ix + W + 2, y + H + 2, 0x66000000);
        graphics.fill(ix, y, ix + W, y + H, 0xF014110D);
        graphics.fill(ix, y, ix + 3, y + H, 0xFFE8862C);
        graphics.outline(ix, y, W, H, 0xFF4A4038);

        graphics.text(mc.font, "NEW STEP UNLOCKED", ix + 34, y + 7, 0xFFFFAA66, false);
        graphics.text(mc.font, Component.translatable(
                        "tutorial.badsmokes.step." + step.id() + ".title"),
                ix + 34, y + 19, 0xFFFFE9B8, false);

        String key = com.badsmokes.client.GuideKey.KEY != null
                ? com.badsmokes.client.GuideKey.KEY.getTranslatedKeyMessage().getString()
                : "G";
        graphics.text(mc.font, "open guide with " + key, ix + 34, y + 32, 0xFF9A9184, false);

        // Little ember sparkle
        float sp = 0.5f + 0.5f * (float) Math.sin(now * 0.02);
        int a = (int) (120 + sp * 100);
        graphics.fill(ix + W - 10, y + 6, ix + W - 6, y + 10, (a << 24) | 0xFFB66818);
    }

    private static float easeOutBack(float x) {
        float c1 = 1.70158f, c3 = c1 + 1f;
        return 1 + c3 * (float) Math.pow(x - 1, 3) + c1 * (float) Math.pow(x - 1, 2);
    }

    private TutorialToast() {}
}
