package com.badsmokes.habit;

import com.badsmokes.config.BadSmokesConfig;
import com.badsmokes.effect.ModEffects;
import com.badsmokes.tutorial.PlayerProgressAccess;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tolerance and withdrawal.
 *
 *   tolerance 0..100   every puff adds a little (cigar > cigarette > holder)
 *   strength           effects last up to ~55% shorter at full tolerance
 *   decay              after 2 minutes without a puff, tolerance drops
 *                      ~0.2 per second (full -> zero in about 8 minutes)
 *   withdrawal         tolerance 35+ and no puff for 3 minutes; the level of
 *                      it scales with tolerance (55+ = II, 75+ = III)
 *   warnings           at 15 / 25 / 35 / 55 / 75 on the way up, 30 seconds
 *                      before a craving, and when it drops back under 35
 *   meter              synced to the client once a second (HabitHud)
 *   quitting           Nicotine Gum clears withdrawal, lowers tolerance and
 *                      buys 3 minutes of calm without feeding the habit
 */
public final class Habit {

    private Habit() {}

    public static final float MAX = 100f;
    private static final long DECAY_AFTER = 2400;      // 2 min
    private static final long CRAVE_AFTER = 3600;      // 3 min
    private static final float DECAY_PER_SECOND = 0.2f;
    private static final float CRAVE_THRESHOLD = 35f;

    /** Recent finished smokes per player, for "Chain Smoker". */
    private static final Map<UUID, Deque<Long>> FINISHED = new HashMap<>();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.tickCount % 20 == 0) tickSecond(p);
            }
        });
    }

    private static PlayerProgressAccess data(Player p) { return PlayerProgressAccess.of(p); }

    public static float tolerance(Player p) { return data(p).badsmokes$getTolerance(); }

    /** Multiplier for effect durations: config strength, eased by tolerance. */
    public static float strength(Player p) {
        float s = BadSmokesConfig.get().effectStrength;
        if (!BadSmokesConfig.get().addiction) return s;
        return s * Math.max(0.45f, 1f - tolerance(p) / 180f);
    }

    /** Scales an effect duration by {@link #strength}, never below 1 second. */
    public static int duration(Player p, int ticks) {
        return Math.max(20, Math.round(ticks * strength(p)));
    }

    /** A puff was taken. weight: cigarette 2, cigar 3, holder 1.5, pipe 2.5. */
    public static void onPuff(Player p, float weight) {
        if (!(p instanceof ServerPlayer sp)) return;
        PlayerProgressAccess d = data(sp);
        long now = sp.level().getGameTime();
        boolean first = d.badsmokes$getLastSmoke() == 0L;
        d.badsmokes$setLastSmoke(now);
        sp.removeEffect(ModEffects.NICOTINE_WITHDRAWAL);
        if (first) ModAdvancements.award(sp, "first_drag");
        if (!BadSmokesConfig.get().addiction) return;

        float before = d.badsmokes$getTolerance();
        float after = Math.min(MAX, before + weight);
        d.badsmokes$setTolerance(after);
        warnRising(sp, before, after);
        sync(sp);
    }

    // Stage thresholds (shared with the client meter)
    public static final float LIKING = 15f, CLOSE = 25f, HOOKED = 35f, DEPENDENT = 55f, HEAVY = 75f;

    /** Warnings as tolerance climbs past each stage, so getting hooked never comes out of nowhere. */
    private static void warnRising(ServerPlayer sp, float before, float after) {
        String key = null;
        ChatFormatting color = ChatFormatting.YELLOW;
        if (crossed(before, after, HEAVY)) { key = "heavy"; color = ChatFormatting.DARK_RED; }
        else if (crossed(before, after, DEPENDENT)) { key = "dependent"; color = ChatFormatting.RED; }
        else if (crossed(before, after, HOOKED)) { key = "hooked"; color = ChatFormatting.RED; }
        else if (crossed(before, after, CLOSE)) { key = "close"; color = ChatFormatting.GOLD; }
        else if (crossed(before, after, LIKING)) { key = "liking"; }
        if (key != null) {
            sp.sendOverlayMessage(Component.translatable("message.badsmokes.habit." + key).withStyle(color));
        }
    }

    private static boolean crossed(float before, float after, float line) {
        return before < line && after >= line;
    }

    /** Sends tolerance + time since the last puff to the player's meter. */
    public static void sync(ServerPlayer sp) {
        PlayerProgressAccess d = data(sp);
        long last = d.badsmokes$getLastSmoke();
        long since = last == 0L ? -1 : Math.max(0, sp.level().getGameTime() - last);
        com.badsmokes.net.ModPackets.sendHabit(sp, d.badsmokes$getTolerance(),
                since < 0 ? -1 : (int) Math.min(Integer.MAX_VALUE, since / 20),
                BadSmokesConfig.get().addiction);
    }

    /** A cigarette / cigar / bowl was smoked to the end. */
    public static void onFinished(Player p) {
        if (!(p instanceof ServerPlayer sp)) return;
        long now = sp.level().getGameTime();
        Deque<Long> q = FINISHED.computeIfAbsent(sp.getUUID(), k -> new ArrayDeque<>());
        q.addLast(now);
        while (!q.isEmpty() && now - q.peekFirst() > 6000) q.removeFirst();   // 5 min
        if (q.size() >= 3) ModAdvancements.award(sp, "chain_smoker");
    }

    /** Nicotine gum: relief without feeding the habit. */
    public static void chewGum(Player p) {
        if (!(p instanceof ServerPlayer sp)) return;
        PlayerProgressAccess d = data(sp);
        boolean craving = sp.hasEffect(ModEffects.NICOTINE_WITHDRAWAL);
        sp.removeEffect(ModEffects.NICOTINE_WITHDRAWAL);
        d.badsmokes$setTolerance(Math.max(0f, d.badsmokes$getTolerance() - 15f));
        d.badsmokes$setLastSmoke(sp.level().getGameTime());
        if (craving) ModAdvancements.award(sp, "cold_turkey");
        sp.sendOverlayMessage(Component.translatable("message.badsmokes.habit.gum")
                .withStyle(ChatFormatting.GREEN));
        sync(sp);
    }

    private static void tickSecond(ServerPlayer sp) {
        PlayerProgressAccess d = data(sp);
        float tol = d.badsmokes$getTolerance();
        if (!BadSmokesConfig.get().addiction || tol <= 0f) {
            // one last update so the meter can hide; then stay quiet
            if (sp.tickCount % 200 == 0) sync(sp);
            return;
        }
        long last = d.badsmokes$getLastSmoke();
        long since = sp.level().getGameTime() - last;
        if (since < 0) {                      // world time went backwards (/time set)
            d.badsmokes$setLastSmoke(sp.level().getGameTime());
            return;
        }

        if (since > DECAY_AFTER) {
            float before = tol;
            tol = Math.max(0f, tol - DECAY_PER_SECOND);
            d.badsmokes$setTolerance(tol);
            if (before >= CRAVE_THRESHOLD && tol < CRAVE_THRESHOLD) {
                sp.removeEffect(ModEffects.NICOTINE_WITHDRAWAL);
                sp.sendOverlayMessage(Component.translatable("message.badsmokes.habit.easing")
                        .withStyle(ChatFormatting.GREEN));
            }
        }

        boolean active = !sp.isCreative() && !sp.isSpectator();
        // a heads-up 30 seconds before the cravings start
        if (active && tol >= CRAVE_THRESHOLD
                && since > CRAVE_AFTER - 600 && since <= CRAVE_AFTER - 580) {
            sp.sendOverlayMessage(Component.translatable("message.badsmokes.habit.craving_soon")
                    .withStyle(ChatFormatting.YELLOW));
        }

        if (tol >= CRAVE_THRESHOLD && since > CRAVE_AFTER && active) {
            int amp = tol >= HEAVY ? 2 : tol >= DEPENDENT ? 1 : 0;
            MobEffectInstance cur = sp.getEffect(ModEffects.NICOTINE_WITHDRAWAL);
            if (cur == null) {
                sp.sendOverlayMessage(Component.translatable("message.badsmokes.habit.craving")
                        .withStyle(ChatFormatting.RED));
            }
            if (cur == null || cur.getAmplifier() != amp || cur.getDuration() < 60) {
                sp.addEffect(new MobEffectInstance(ModEffects.NICOTINE_WITHDRAWAL,
                        240, amp, false, true, true));
            }
        }
        sync(sp);
    }
}
