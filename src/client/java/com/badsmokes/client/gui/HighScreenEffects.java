package com.badsmokes.client.gui;

import com.badsmokes.BadSmokes;
import com.badsmokes.effect.ModEffects;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * While High: a slow, soft colour wash that drifts through greens and
 * purples (stronger at higher levels, never enough to hide anything), a
 * hazy glow at the screen edges, and now and then a random thought in the
 * action bar.
 */
public final class HighScreenEffects {

    private HighScreenEffects() {}

    private static final int THOUGHTS = 14;
    private static float strength;
    private static int nextThought = 400;

    public static void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "high_wash"), HighScreenEffects::draw);

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.player == null || mc.isPaused()) return;
            MobEffectInstance high = mc.player.getEffect(ModEffects.HIGH);
            if (high == null) {
                nextThought = 300;
                return;
            }
            if (!com.badsmokes.config.BadSmokesConfig.get().highThoughts) return;
            if (--nextThought <= 0) {
                nextThought = 500 + mc.player.getRandom().nextInt(700);
                int i = mc.player.getRandom().nextInt(THOUGHTS);
                mc.player.sendOverlayMessage(Component.translatable("message.badsmokes.high.thought." + i)
                        .withStyle(ChatFormatting.GREEN, ChatFormatting.ITALIC));
            }
        });
    }

    private static void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        MobEffectInstance high = mc.player.getEffect(ModEffects.HIGH);
        float target = 0f;
        if (high != null && com.badsmokes.config.BadSmokesConfig.get().highScreenEffects) {
            target = 0.55f + 0.225f * Math.min(2, high.getAmplifier());
            // fade out over the last 10 seconds
            if (!high.isInfiniteDuration()) target *= Mth.clamp(high.getDuration() / 200f, 0f, 1f);
        }
        strength += (target - strength) * 0.02f;
        if (strength < 0.01f) return;

        float time = (mc.player.tickCount + delta.getGameTimeDeltaPartialTick(false)) / 20f;
        int w = g.guiWidth(), h = g.guiHeight();

        // drifting hue between green (0.30) and violet (0.78)
        float hue = 0.54f + 0.24f * (float) Math.sin(time * 0.35f);
        int rgb = Mth.hsvToRgb(hue, 0.55f, 1f) & 0xFFFFFF;
        float breathe = 0.75f + 0.25f * (float) Math.sin(time * 1.3f);
        int washA = Math.round(26 * strength * breathe);
        g.fill(0, 0, w, h, (washA << 24) | rgb);

        // soft glow at the edges, in bands so it fades toward the middle
        int bands = 6;
        for (int i = 0; i < bands; i++) {
            float k = 1f - i / (float) bands;
            int a = Math.round(22 * strength * k * k);
            int bw = Math.max(1, w / 40), bh = Math.max(1, h / 30);
            int c = (a << 24) | (Mth.hsvToRgb(hue + 0.08f, 0.6f, 0.9f) & 0xFFFFFF);
            g.fill(i * bw, 0, (i + 1) * bw, h, c);
            g.fill(w - (i + 1) * bw, 0, w - i * bw, h, c);
            g.fill(0, i * bh, w, (i + 1) * bh, c);
            g.fill(0, h - (i + 1) * bh, w, h - i * bh, c);
        }
    }
}
