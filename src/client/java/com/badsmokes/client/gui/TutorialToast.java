package com.badsmokes.client.gui;

import com.badsmokes.BadSmokes;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Queue;

/**
 * "Guide step unlocked" toast, styled exactly like a vanilla advancement
 * toast: same sprite, same 160x32 size, same slide timing, same sound.
 */
public final class TutorialToast {

    private static final Identifier SPRITE = Identifier.withDefaultNamespace("toast/advancement");
    private static final int W = 160, H = 32;
    private static final long SLIDE = 600, HOLD = 5000;

    private static final Queue<String> pending = new ArrayDeque<>();
    private static Active active = null;

    private record Active(String id, long start) {}

    public static void push(String stepId) {
        if (!com.badsmokes.config.BadSmokesConfig.get().tutorialToasts) return;
        pending.add(stepId);
    }

    public static void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "tutorial_toast"),
                TutorialToast::render);
    }

    private static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.hud.isHidden()) return;

        long now = Util.getMillis();
        if (active == null && !pending.isEmpty()) {
            active = new Active(pending.poll(), now);
            mc.player.playSound(SoundEvents.UI_TOAST_IN, 1.0f, 1.0f);
        }
        if (active == null) return;

        TutorialData.StepDef step = TutorialData.byId(active.id());
        long t = now - active.start();
        if (step == null || t > SLIDE + HOLD + SLIDE) {
            if (step != null) mc.player.playSound(SoundEvents.UI_TOAST_OUT, 1.0f, 1.0f);
            active = null;
            return;
        }

        // Vanilla toast motion: ease in, hold, ease out to the right
        float in = Math.min(1f, t / (float) SLIDE);
        float out = t > SLIDE + HOLD ? (t - SLIDE - HOLD) / (float) SLIDE : 0f;
        float shown = smooth(in) * (1f - smooth(out));
        int x = mc.getWindow().getGuiScaledWidth() - Math.round(W * shown);
        int y = 0;

        g.blitSprite(RenderPipelines.GUI_TEXTURED, SPRITE, x, y, W, H);
        g.fakeItem(new ItemStack(step.icon()), x + 8, y + 8);

        // First unlock tells you how to open the guide; later ones say what's new
        String keyName = com.badsmokes.client.GuideKey.KEY != null
                ? com.badsmokes.client.GuideKey.KEY.getTranslatedKeyMessage().getString() : "G";
        Component header = "seeds".equals(step.id())
                ? Component.translatable("tutorial.badsmokes.open_guide", keyName)
                : Component.translatable("tutorial.badsmokes.newstep");
        g.text(mc.font, header, x + 30, y + 7, 0xFFFFFF00, false);
        g.text(mc.font, Component.translatable("tutorial.badsmokes.step." + step.id() + ".title"),
                x + 30, y + 18, 0xFFFFFFFF, false);
    }

    private static float smooth(float t) {
        return t * t * (3f - 2f * t);
    }

    private TutorialToast() {}
}
