package com.badsmokes.client.anim;

import com.badsmokes.item.LitSmokeItem;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Per-player smoking cycle animation state.
 *
 * Ported 1:1 from the 1.16.5 CigaretteMod's SmokingAnimationState so the
 * cycle timing is numerically identical: a CONTINUOUS accumulator that
 * increments/decrements armProgress and breathProgress by a fixed
 * per-tick speed, rather than a fixed-duration phase timer. This matters:
 * if a new puff starts before the arm finishes lowering, the old (and this)
 * system continues smoothly from wherever armProgress currently sits,
 * instead of snapping back to a phase-relative 0.
 *
 * The old raise/lower speeds and idle/breathing toggles came from a Forge
 * config (ModConfig) that has no Fabric-side equivalent in this codebase
 * yet, so the 1.16.5 DEFAULT values are used as constants here:
 *   animationRaiseSpeed = 8, animationLowerSpeed = 16,
 *   enableIdleAnimation = true, enableBreathingAnimation = true.
 *
 * Phases: NONE -> RAISING -> INHALE -> HOLD -> EXHALE -> (repeat or LOWERING) -> NONE
 */
public class SmokingAnimState {

    public static final int PHASE_NONE = 0;
    public static final int PHASE_RAISING = 1;
    public static final int PHASE_INHALE = 2;
    public static final int PHASE_HOLD = 3;
    public static final int PHASE_EXHALE = 4;
    public static final int PHASE_LOWERING = 5;

    // 1.16.5 ModConfig defaults
    private static final float RAISE_SPEED = 1f / 8f;   // animationRaiseSpeed = 8
    private static final float LOWER_SPEED = 1f / 16f;  // animationLowerSpeed = 16
    private static final boolean ENABLE_IDLE_ANIM = true;
    private static final boolean ENABLE_BREATHING_ANIM = true;

    public static final int INHALE_TICKS = 12;
    public static final int HOLD_TICKS = 8;
    public static final int EXHALE_TICKS = 20;

    public static class Data {
        public float armProgress = 0f;
        public float prevArmProgress = 0f;
        public int phase = PHASE_NONE;
        public int phaseTick = 0;
        public boolean rightHand = true;
        public boolean cigar = false;
        public boolean wasSmoking = false;
        public ItemStack lastStack = ItemStack.EMPTY;

        // Idle sway (while holding but not actively smoking)
        public float idleTime = 0f;
        public float idleSwayX = 0f;
        public float idleSwayZ = 0f;

        // Breathing (chest expand/contract during inhale->hold->exhale)
        public float breathProgress = 0f;
        public float prevBreathProgress = 0f;

        public boolean hasExhaled = false;

        // One-shot gesture override (lighter/matches/ashtray/pack/holder)
        public Action action = Action.NONE;
        public int actionTick = 0, prevActionTick = 0;
    }

    public enum Action {
        NONE(0), LIGHTER(34), MATCHES(40), PACK_DRAW(26), ASHTRAY(32),
        HOLDER_LOAD(36), HOLDER_SMOKE(46);
        public final int ticks;
        Action(int t) { this.ticks = t; }
    }

    private static final Map<UUID, Data> map = new HashMap<>();

    public static Data get(UUID id) { return map.get(id); }
    public static Data getOrCreate(UUID id) { return map.computeIfAbsent(id, k -> new Data()); }

    public static void startAction(UUID id, Action action, boolean rightHand, boolean cigar) {
        Data d = getOrCreate(id);
        d.action = action;
        d.actionTick = 0;
        d.prevActionTick = 0;
        d.rightHand = rightHand;
        d.cigar = cigar;
    }

    public static float actionProgress(Data d, float partial) {
        if (d == null || d.action == Action.NONE) return 0;
        float t = Mth.lerp(partial, d.prevActionTick, d.actionTick) / d.action.ticks;
        return Mth.clamp(t, 0, 1);
    }

    // ── Master per-player tick (== old SmokingAnimationState#tick) ─────────────

    public static void tickPlayer(AbstractClientPlayer player) {
        UUID id = player.getUUID();
        Data d = getOrCreate(id);

        d.prevActionTick = d.actionTick;
        if (d.action != Action.NONE) {
            d.actionTick++;
            if (d.actionTick >= d.action.ticks) {
                d.action = Action.NONE;
                d.actionTick = d.prevActionTick = 0;
            }
            // Gestures suspend the smoking cycle entirely (old behaviour:
            // PlayerModelMixin returns early on an active action and never
            // calls into the smoking-cycle arm code at all). We still tick
            // the cycle state below so timers don't drift, matching old's
            // ActionAnimationState/SmokingAnimationState being independent
            // trackers ticked every frame regardless of each other.
        }

        d.prevArmProgress = d.armProgress;
        d.prevBreathProgress = d.breathProgress;

        ItemStack stack = findSmokingStack(player);
        boolean smokingActive = stack != null;
        boolean isRightHand = d.rightHand;
        boolean isCigar = d.cigar;

        if (stack != null) {
            isCigar = ((LitSmokeItem) stack.getItem()).isCigar();
            HumanoidArm main = player.getMainArm();
            boolean useOffhand = stack == player.getOffhandItem();
            isRightHand = useOffhand ? main != HumanoidArm.RIGHT : main == HumanoidArm.RIGHT;
            d.lastStack = stack.copy();
        } else {
            // Nothing currently smoking: check if either hand merely HOLDS
            // an unlit-but-smokable item, for idle sway, same as old
            // SmokingAnimationTicker falling through to "held but idle".
            ItemStack off = player.getOffhandItem();
            ItemStack main = player.getMainHandItem();
            if (off.getItem() instanceof LitSmokeItem) {
                d.lastStack = off.copy();
            } else if (main.getItem() instanceof LitSmokeItem) {
                d.lastStack = main.copy();
            }
            // Keep the LAST known side so lowering finishes on the correct arm.
        }

        d.rightHand = isRightHand;
        d.cigar = isCigar;

        if (smokingActive && !d.wasSmoking) {
            d.phase = PHASE_RAISING;
            d.phaseTick = 0;
            d.hasExhaled = false;
        }
        d.wasSmoking = smokingActive;

        switch (d.phase) {
            case PHASE_NONE:
                if (!d.lastStack.isEmpty() && ENABLE_IDLE_ANIM) {
                    d.idleTime += 0.05f;
                    d.idleSwayX = (float) Math.sin(d.idleTime * 0.5) * 0.02f;
                    d.idleSwayZ = (float) Math.cos(d.idleTime * 0.7) * 0.015f;
                }
                d.armProgress = Math.max(0f, d.armProgress - LOWER_SPEED * 0.5f);
                d.breathProgress = Math.max(0f, d.breathProgress - 0.05f);
                break;

            case PHASE_RAISING:
                d.armProgress = Math.min(1f, d.armProgress + RAISE_SPEED);
                d.phaseTick++;
                if (d.armProgress >= 0.98f) {
                    d.phase = PHASE_INHALE;
                    d.phaseTick = 0;
                    d.armProgress = 1f;
                }
                break;

            case PHASE_INHALE:
                d.armProgress = 1f;
                d.phaseTick++;
                if (ENABLE_BREATHING_ANIM) {
                    d.breathProgress = Math.min(1f, d.breathProgress + 0.08f);
                }
                if (d.phaseTick >= INHALE_TICKS) {
                    d.phase = PHASE_HOLD;
                    d.phaseTick = 0;
                }
                break;

            case PHASE_HOLD:
                d.armProgress = 1f;
                d.breathProgress = 1f;
                d.phaseTick++;
                if (d.phaseTick >= HOLD_TICKS) {
                    d.phase = PHASE_EXHALE;
                    d.phaseTick = 0;
                }
                break;

            case PHASE_EXHALE:
                d.armProgress = 1f - (d.phaseTick / (float) EXHALE_TICKS) * 0.15f;
                d.phaseTick++;
                d.breathProgress = Math.max(0f, d.breathProgress - 0.05f);
                if (!d.hasExhaled && d.phaseTick == 5) {
                    d.hasExhaled = true;
                }
                if (d.phaseTick >= EXHALE_TICKS) {
                    if (smokingActive) {
                        d.phase = PHASE_INHALE;
                        d.phaseTick = 0;
                        d.hasExhaled = false;
                    } else {
                        d.phase = PHASE_LOWERING;
                        d.phaseTick = 0;
                    }
                }
                break;

            case PHASE_LOWERING:
                d.armProgress = Math.max(0f, d.armProgress - LOWER_SPEED);
                d.breathProgress = Math.max(0f, d.breathProgress - 0.03f);
                d.phaseTick++;
                if (d.armProgress <= 0.01f) {
                    d.phase = PHASE_NONE;
                    d.armProgress = 0f;
                    d.phaseTick = 0;
                }
                break;
        }

        // If no longer smoking but still mid-cycle, head to LOWERING (unless
        // already exhaling, which finishes its own taper first) — matches
        // old's totalSmokeTimer-runs-out branch, adapted to component-driven
        // (edge-triggered) smoking detection instead of a countdown timer.
        if (!smokingActive && d.phase >= PHASE_RAISING && d.phase <= PHASE_EXHALE
                && d.phase != PHASE_EXHALE) {
            d.phase = PHASE_LOWERING;
            d.phaseTick = 0;
        }
    }

    private static ItemStack findSmokingStack(AbstractClientPlayer player) {
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        if (main.getItem() instanceof LitSmokeItem && LitSmokeItem.isSmoking(main)) return main;
        if (off.getItem() instanceof LitSmokeItem && LitSmokeItem.isSmoking(off)) return off;
        return null;
    }

    // ── Accessors ────────────────────────────────────────────────────────────

    /** Raw (linear) interpolated arm progress, 0..1 — NOT smoothstepped.
     *  Consumers apply their own eased = t*t*(3-2t), same as old code, so
     *  the easing is applied exactly once (matches old exactly). */
    public static float armProgress(Data d, float partial) {
        if (d == null) return 0f;
        return Mth.clamp(Mth.lerp(partial, d.prevArmProgress, d.armProgress), 0f, 1f);
    }

    public static float breathProgress(Data d, float partial) {
        if (d == null) return 0f;
        return d.prevBreathProgress + (d.breathProgress - d.prevBreathProgress) * partial;
    }

    public static float[] idleSway(Data d) {
        if (d == null) return new float[]{0f, 0f};
        return new float[]{d.idleSwayX, d.idleSwayZ};
    }
}