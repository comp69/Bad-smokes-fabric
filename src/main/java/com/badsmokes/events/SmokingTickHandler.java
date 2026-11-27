package com.badsmokes.events;

import com.badsmokes.component.ModComponents;
import com.badsmokes.item.LitSmokeItem;
import com.badsmokes.item.ModItems;
import com.badsmokes.net.ModPackets;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Server-side driver for lit cigarettes / cigars AND the cigarette holder.
 *
 * Port of the 1.16.5 events/SmokingTickHandler.java, with the burn timer
 * running even when you SCROLL AWAY from the item:
 *
 *   1.16.5 relied on vanilla calling Item#inventoryTick on all 36 main
 *   inventory slots, so a lit cigarette kept burning while you scrolled,
 *   and the custom handler covered the off hand. Fabric has no per-slot
 *   ticking, so EVERY inventory slot is ticked here (each stack once).
 *
 * Per stack, in order:
 *   1. Ashtray stub timer (deferred destruction) — the item stays in hand
 *      for the whole grinding gesture, then hisses out and is removed.
 *   2. Smoke timer countdown; one exhale payload per puff at the moment the
 *      visual cycle reaches EXHALE (raise 8t + inhale 12t + hold 8t = 28).
 *   3. Spent items are deleted once the animation has finished.
 *
 * The CIGARETTE HOLDER is ticked too: it stores IS_SMOKING / SMOKE_TICKS
 * exactly like a lit cigarette, so without a branch here its smoke timer
 * never counted down, IS_SMOKING stayed true forever and the holder
 * appeared "dead" after one use. (That branch existed pre-port; dropping it
 * was a regression, restored here.)
 */
public class SmokingTickHandler {

    /** Ticks into a puff when the visual cycle reaches EXHALE. */
    private static final int EXHALE_OFFSET_TICKS = 28;

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                tickPlayer(player);
            }
        });
    }

    private static void tickPlayer(ServerPlayer player) {
        int slots = player.getInventory().getContainerSize();
        for (int i = 0; i < slots; i++) {
            tickStack(player, i, player.getInventory().getItem(i));
        }
    }

    private static void tickStack(ServerPlayer player, int slot, ItemStack stack) {
        if (stack.isEmpty()) return;

        LitSmokeItem lit = stack.getItem() instanceof LitSmokeItem l ? l : null;
        boolean holder = ModItems.isHolderLike(stack);
        if (lit == null && !holder) return;
        boolean cigar = lit != null && lit.isCigar();

        // Is this stack currently held in a hand? (reference check — the hand
        // lookup returns the same ItemStack instance stored in the slot)
        boolean heldInHand = stack == player.getMainHandItem()
                || stack == player.getOffhandItem();

        // ── 1. Ashtray stub timer: deferred destruction ──────────────────────
        // Runs before anything else so the grinding gesture always finishes
        // with the cigarette still visible in hand.
        int stub = stack.getOrDefault(ModComponents.STUB_TICKS, 0);
        if (stub > 0) {
            stub--;
            stack.set(ModComponents.STUB_TICKS, stub);
            if (stub <= 0) {
                // (the hiss plays client-side when the ember is pressed into
                // the tray, see GestureEffects; the butt just goes quietly)
                player.getInventory().setItem(slot, ItemStack.EMPTY);
            }
            return;
        }

        // CREATIVE FIX / 1.16.5 parity: a stack that has never been smoked
        // carries no smoking components at all (creative menu, /give, loot).
        // 1.16.5 bailed here with `if (tag == null) return;`. Without this a
        // fresh creative lit cigarette read puffs = 0 and got deleted at once.
        // (The holder is exempt: it is driven by HOLDER_LOADED.)
        if (lit != null
                && !stack.has(ModComponents.PUFFS_LEFT)
                && !stack.has(ModComponents.IS_SMOKING)
                && !stack.has(ModComponents.SPENT)) {
            return;
        }

        // ── 1b. Rain / water puts out a lit smoke held in a hand ─────────────
        if (lit != null && heldInHand && WorldInteractions.maybeDouse(player, slot, stack, lit)) {
            return;
        }

        // ── 2. Smoke timer countdown ─────────────────────────────────────────
        if (stack.getOrDefault(ModComponents.IS_SMOKING, false)) {
            int timer = stack.getOrDefault(ModComponents.SMOKE_TICKS, 0) - 1;
            stack.set(ModComponents.SMOKE_TICKS, Math.max(0, timer));

            if (timer > 0) {
                // Visual exhale moment -> tell tracking clients to puff smoke
                int duration = lit != null ? lit.smokeDuration() : 60;
                int exhaleAt = duration - EXHALE_OFFSET_TICKS;
                if (heldInHand && exhaleAt > 0 && timer == exhaleAt) {
                    Vec3 look = player.getLookAngle();
                    Vec3 mouth = player.getEyePosition(1.0f)
                            .add(look.scale(0.35)).add(0, -0.02, 0);
                    boolean ring = com.badsmokes.net.KeyState.ring(player);
                    ModPackets.sendExhale(player, mouth, look, cigar, ring);
                    Sharing.onExhale(player, cigar, lit != null && lit.isHerb(), ring);
                    if (ring) {
                        com.badsmokes.habit.ModAdvancements.award(player, "smoke_ring");
                    }
                }
                return;
            }

            // Animation window is over
            stack.set(ModComponents.IS_SMOKING, false);
            stack.set(ModComponents.SMOKE_TICKS, 0);

            // 1.16.5: the cigarette stops glowing once the drag ends (isFoil)
            if (lit != null) {
                stack.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
            }
        }

        // The holder is never destroyed by this handler — it just empties.
        if (holder) return;

        // ── 3. Spent items: delete once the animation has finished ───────────
        // Deletion is NOT limited to the hand: if you take the last puff and
        // scroll away, the stub must still burn out and vanish on schedule
        // instead of waiting in the hotbar until you scroll back to it.
        // (Only genuinely used-up stacks reach here — creative/no-component
        // stacks bailed out above, so nothing can be wrongly deleted.)
        boolean usedUp = stack.getOrDefault(ModComponents.SPENT, false)
                || (stack.has(ModComponents.PUFFS_LEFT)
                    && stack.getOrDefault(ModComponents.PUFFS_LEFT, 1) <= 0);
        if (usedUp) {
            com.badsmokes.habit.Habit.onFinished(player);
            if (heldInHand && com.badsmokes.config.BadSmokesConfig.get().buttLitter) {
                // flick the butt away: the hand keeps it for the flick, then
                // it flies off and lands as litter
                net.minecraft.world.InteractionHand hand = stack == player.getMainHandItem()
                        ? net.minecraft.world.InteractionHand.MAIN_HAND
                        : net.minecraft.world.InteractionHand.OFF_HAND;
                stack.set(ModComponents.STUB_TICKS, FLICK_TICKS);
                ModPackets.sendAction(player, hand, ModPackets.Action.FLICK, cigar);
                com.badsmokes.util.ServerTasks.later(FLICK_RELEASE, () -> flickButt(player));
                return;
            }
            player.level().playSound(null, player.blockPosition(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS,
                    0.30f, cigar ? 1.2f : 1.5f);
            player.getInventory().setItem(slot, ItemStack.EMPTY);
        }
    }

    /** FLICK gesture: the butt leaves the fingers at FLICK_RELEASE, the stack is gone at FLICK_TICKS. */
    private static final int FLICK_TICKS = 12;
    private static final int FLICK_RELEASE = 8;

    private static void flickButt(ServerPlayer player) {
        if (player.isRemoved()) return;
        Vec3 look = player.getLookAngle();
        Vec3 from = player.getEyePosition().add(look.scale(0.4)).add(0, -0.3, 0);
        net.minecraft.world.entity.item.ItemEntity e = new net.minecraft.world.entity.item.ItemEntity(
                player.level(), from.x, from.y, from.z,
                new ItemStack(com.badsmokes.item.ModItems.BUTT),
                look.x * 0.28, 0.16 + look.y * 0.2, look.z * 0.28);
        e.setPickUpDelay(60);
        e.setThrower(player);
        player.level().addFreshEntity(e);
        player.level().playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH,
                SoundSource.PLAYERS, 0.2f, 1.9f);
    }
}
