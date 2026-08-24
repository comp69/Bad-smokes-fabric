package com.badsmokes.client;

import com.badsmokes.BadSmokes;
import com.badsmokes.client.anim.SmokeParticles;
import com.badsmokes.client.anim.SmokingAnimState;
import com.badsmokes.client.gui.TutorialToast;
import com.badsmokes.client.net.ClientReceivers;
import com.badsmokes.component.ModComponents;
import com.badsmokes.item.ModItems;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Method;

public class BadSmokesClient implements ClientModInitializer {

    /** Flip to false once the first-person hook name is confirmed. */
    private static final boolean DUMP_HAND_RENDERER_METHODS = true;

    @Override
    public void onInitializeClient() {
        // Networking receivers
        ClientReceivers.register();

        // Guide keybind + toast overlay
        GuideKey.register();
        TutorialToast.register();

        // NOTE: SmokingScreenEffects (the 1.16.5 edge vignette + exhale haze)
        // is intentionally NOT registered — those were the translucent black
        // boxes at the screen edges while smoking. The class is still in the
        // project if you ever want it back: add SmokingScreenEffects.register()
        // here and it returns exactly as 1.16.5 had it.

        // Per-tick animation driver over all visible players
        // (== 1.16.5 SmokingAnimationTicker over mc.level.players())
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null || mc.player == null) return;
            for (var player : mc.level.players()) {
                SmokingAnimState.tickPlayer(
                        (net.minecraft.client.player.AbstractClientPlayer) player);
            }

            // 1.16.5 SmokeParticleHandler (local player only)
            SmokeParticles.tick(mc);
        });

        // Drop animation state on disconnect (== 1.16.5 clear())
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                SmokingAnimState.clear());

        // Tooltips
        ItemTooltipCallback.EVENT.register((stack, context, type, tooltip) -> {
            if (stack.is(ModItems.LIT_CIGARETTE) || stack.is(ModItems.LIT_PREMIUM_CIGARETTE)
                    || stack.is(ModItems.LIT_CIGAR) || stack.is(ModItems.LIT_CUBAN_CIGAR)) {
                int max = ModItems.maxPuffs(stack.getItem());
                int left = stack.getOrDefault(ModComponents.PUFFS_LEFT, max);
                boolean smoking = stack.getOrDefault(ModComponents.IS_SMOKING, false);
                tooltip.add(Component.literal("Puffs: " + left + "/" + max)
                        .withStyle(ChatFormatting.GRAY));
                if (smoking) {
                    tooltip.add(Component.literal("♨ Smoking...")
                            .withStyle(ChatFormatting.GOLD));
                }
            }
            if (stack.is(ModItems.CIGARETTE_HOLDER)
                    && stack.getOrDefault(ModComponents.HOLDER_LOADED, false)) {
                int left = stack.getOrDefault(ModComponents.PUFFS_LEFT, 6);
                tooltip.add(Component.literal("Cigarette loaded: " + left + " puffs")
                        .withStyle(ChatFormatting.GOLD));
            }
        });

        if (DUMP_HAND_RENDERER_METHODS) {
            dumpHandRendererMethods();
        }
    }

    /**
     * DIAGNOSTIC — prints every method on ItemInHandRenderer at startup.
     *
     * The first-person smoking transform is applied by a mixin into the
     * "render one arm + its item" method of this class. That method has been
     * renamed repeatedly across versions (renderArmWithItem ->
     * submitArmWithItem, and the outer renderHandsWithItems ->
     * submitHandsWithItems in 26.2), and a mixin whose method NAME does not
     * exist fails SILENTLY under require = 0 — which is exactly the symptom
     * (no crash, no animation).
     *
     * Reflection is used because it cannot crash and needs no genSources.
     * Search your log for "[Bad Smokes] ItemInHandRenderer method" and send
     * me the line whose parameters include InteractionHand — that is the
     * hook name, and wiring it in is a one-line change.
     */
    private static void dumpHandRendererMethods() {
        try {
            Class<?> cls = net.minecraft.client.renderer.ItemInHandRenderer.class;
            BadSmokes.LOGGER.info("[Bad Smokes] ==== ItemInHandRenderer methods ====");
            for (Method m : cls.getDeclaredMethods()) {
                StringBuilder sb = new StringBuilder();
                sb.append("[Bad Smokes] ItemInHandRenderer method: ")
                  .append(m.getName()).append('(');
                Class<?>[] params = m.getParameterTypes();
                for (int i = 0; i < params.length; i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(params[i].getSimpleName());
                }
                sb.append(')');
                BadSmokes.LOGGER.info(sb.toString());
            }
            BadSmokes.LOGGER.info("[Bad Smokes] ==== end ItemInHandRenderer ====");
        } catch (Throwable t) {
            BadSmokes.LOGGER.warn("[Bad Smokes] could not dump ItemInHandRenderer", t);
        }
    }
}
