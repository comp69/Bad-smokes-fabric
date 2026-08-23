package com.badsmokes.events;

import com.badsmokes.component.ModComponents;
import com.badsmokes.item.LitSmokeItem;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * Server-side driver for held cigarettes/cigars (and the holder).
 * Counts down smoke timers (both hands), finishes ashtray-stubbed items,
 * and deletes "spent" items only after the animation has ended.
 */
public class SmokingTickHandler {

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                tickHand(player, InteractionHand.MAIN_HAND);
                tickHand(player, InteractionHand.OFF_HAND);
            }
        });
    }

    private static void tickHand(ServerPlayer player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (stack.isEmpty()) return;

        LitSmokeItem lit = stack.getItem() instanceof LitSmokeItem l ? l : null;
        boolean holder = stack.is(com.badsmokes.item.ModItems.CIGARETTE_HOLDER);
        if (lit == null && !holder) return;
        boolean cigar = lit != null && lit.isCigar();

        // ── Ashtray stub timer (deferred destruction) ─────────────────────────
        int stub = stack.getOrDefault(ModComponents.STUB_TICKS, 0);
        if (stub > 0) {
            stub--;
            stack.set(ModComponents.STUB_TICKS, stub);
            if (stub <= 0) {
                player.level().playSound(null, player.blockPosition(),
                        SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS,
                        0.45f, cigar ? 1.0f : 1.3f);
                player.setItemInHand(hand, ItemStack.EMPTY);
            }
            return;
        }

        // ── Smoke timer countdown ─────────────────────────────────────────────
        if (stack.getOrDefault(ModComponents.IS_SMOKING, false)) {
            int timer = stack.getOrDefault(ModComponents.SMOKE_TICKS, 0) - 1;
            stack.set(ModComponents.SMOKE_TICKS, Math.max(0, timer));
            if (timer <= 0) {
                stack.set(ModComponents.IS_SMOKING, false);
            }
        }

        // ── Spent items: delete only after the animation has finished ─────────
        if (!stack.getOrDefault(ModComponents.IS_SMOKING, false)
                && stack.getOrDefault(ModComponents.SPENT, false)) {
            player.level().playSound(null, player.blockPosition(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS,
                    0.35f, cigar ? 1.1f : 1.4f);
            player.setItemInHand(hand, ItemStack.EMPTY);
        }
    }
}
