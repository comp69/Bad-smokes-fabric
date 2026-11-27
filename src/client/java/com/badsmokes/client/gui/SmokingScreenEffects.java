package com.badsmokes.client.gui;

import com.badsmokes.BadSmokes;
import com.badsmokes.client.anim.SmokingAnimState;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * Screen effects when smoking — 1:1 port of the 1.16.5 CigaretteMod
 * client/SmokingScreenEffects.java:
 *
 *   - dark vignette creeping in from the screen edges
 *       INHALE : target 0.15 + breathProgress * 0.1
 *       HOLD   : target 0.25
 *       EXHALE : target 0.2 * (1 - phaseTimer/20)
 *     (smoothed toward target by 0.1 per frame, skipped below 0.01)
 *   - light haze across the whole screen while exhaling
 *       EXHALE with phaseTimer < 10: alpha = (10 - phaseTimer) * 3, 0xCCCCCC
 *
 * 1.16.5 ModConfig default: enableScreenEffects = true.
 *
 * Renders through the same HudElementRegistry pipeline as TutorialToast.
 */
public final class SmokingScreenEffects {

    private static float vignetteIntensity = 0f;

    private SmokingScreenEffects() {}

    public static void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "smoking_screen_effects"),
                SmokingScreenEffects::render);
    }

    private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.hud.isHidden()) return;

        SmokingAnimState.Data data = SmokingAnimState.get(mc.player.getUUID());
        if (data == null) {
            vignetteIntensity += (0f - vignetteIntensity) * 0.1f;
            if (vignetteIntensity < 0.01f) return;
        } else {
            // Determine target vignette based on phase (1.16.5 exact)
            float targetVignette;
            switch (data.phase) {
                case SmokingAnimState.PHASE_INHALE ->
                        targetVignette = 0.15f + data.breathProgress * 0.1f;
                case SmokingAnimState.PHASE_HOLD ->
                        targetVignette = 0.25f;
                case SmokingAnimState.PHASE_EXHALE ->
                        targetVignette = 0.2f * (1f - data.phaseTimer / 20f);
                default -> targetVignette = 0f;
            }

            // Smooth interpolation (0.1 per frame, like the 1.16.5 overlay)
            vignetteIntensity += (targetVignette - vignetteIntensity) * 0.1f;

            if (vignetteIntensity < 0.01f) return;

            int width = mc.getWindow().getGuiScaledWidth();
            int height = mc.getWindow().getGuiScaledHeight();

            // Dark vignette from edges
            int alpha = (int) (vignetteIntensity * 100);
            int color = (alpha << 24) | 0x000000;

            graphics.fill(0, 0, width, height / 6, color);                    // top
            graphics.fill(0, height - height / 6, width, height, color);      // bottom
            graphics.fill(0, 0, width / 8, height, color);                    // left
            graphics.fill(width - width / 8, 0, width, height, color);        // right

            // Slight smoke haze in center during exhale
            if (data.phase == SmokingAnimState.PHASE_EXHALE && data.phaseTimer < 10) {
                int hazeAlpha = (int) ((10 - data.phaseTimer) * 3);
                int hazeColor = (hazeAlpha << 24) | 0xCCCCCC;
                graphics.fill(0, 0, width, height, hazeColor);
            }
            return;
        }

        // data == null but intensity still fading out: keep drawing edges
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        int alpha = (int) (vignetteIntensity * 100);
        int color = (alpha << 24);
        graphics.fill(0, 0, width, height / 6, color);
        graphics.fill(0, height - height / 6, width, height, color);
        graphics.fill(0, 0, width / 8, height, color);
        graphics.fill(width - width / 8, 0, width, height, color);
    }
}
