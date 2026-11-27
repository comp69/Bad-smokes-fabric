package com.badsmokes.client.anim;

import com.badsmokes.item.LitSmokeItem;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Per-player smoking animation state.
 *
 * TWO LAYERS
 * ──────────
 * 1. A 20 Hz tick state machine (phases, timers, puff detection). This is
 *    what particles, sounds and the server's exhale packet line up with.
 *
 * 2. A per-FRAME continuous {@link Pose}. Every phase has an authored curve
 *    that is evaluated at (phaseTimer + partialTick), so motion is sampled
 *    at full frame rate instead of stepping 20 times a second. The curves
 *    are built so each phase starts exactly where the previous one ended,
 *    and on top of that a critically damped spring filters every channel,
 *    so interrupted puffs, re-puffs and gestures can never snap.
 *
 * PUFF CHOREOGRAPHY (how people actually smoke)
 * ─────────────────────────────────────────────
 *   RAISING  8t   hand travels to the lips; quick start, gentle approach
 *   INHALE  12t   the draw: lips on the filter, hand presses in slightly,
 *                 chest begins to fill
 *   HOLD     8t   cigarette comes AWAY from the lips while the smoke is
 *                 pulled down into the lungs (the "second breath")
 *   EXHALE  rest  hand settles at chest height, chin lifts and the head
 *                 turns a touch away from the hand to blow the smoke aside
 *   LOWERING      hand relaxes back down, duration scales with distance
 *
 *   RAISING + INHALE + HOLD = 28 ticks, matching the server's
 *   EXHALE_OFFSET_TICKS so remote players' smoke still appears on cue.
 *   EXHALE now stretches to fill the rest of the item's smoke window
 *   instead of looping back into a half-finished second inhale that got
 *   cut off by the timer.
 *
 *   Re-puffing while the hand is still up (holder cooldown < duration)
 *   raises straight from wherever the hand currently is.
 *
 * IDLE
 * ────
 *   While a lit smokable is held: a slow, never-repeating micro-sway plus
 *   breathing, and every 7-16 seconds a little thumb-tap to flick the ash.
 */
public class SmokingAnimState {

    // ── Animation phases ────────────────────────────────────────────────────
    public static final int PHASE_IDLE     = 0;
    public static final int PHASE_NONE     = 0;
    public static final int PHASE_RAISING  = 1;
    public static final int PHASE_INHALE   = 2;
    public static final int PHASE_HOLD     = 3;
    public static final int PHASE_EXHALE   = 4;
    public static final int PHASE_LOWERING = 5;

    // Phase durations in ticks (RAISE + INHALE + HOLD must stay 28: server sync)
    public static final int RAISE_DURATION  = 8;
    public static final int INHALE_DURATION = 12;
    public static final int HOLD_DURATION   = 8;
    /** Nominal exhale length (the real one stretches to fill the smoke window). */
    public static final int EXHALE_DURATION = 20;
    public static final int MIN_EXHALE      = 16;
    public static final int MAX_LOWER       = 16;
    public static final int INHALE_TICKS = INHALE_DURATION;
    public static final int HOLD_TICKS   = HOLD_DURATION;
    public static final int EXHALE_TICKS = EXHALE_DURATION;

    /** Reach while the smoke is pulled into the lungs (cig just off the lips). */
    private static final float HOLD_REACH   = 0.80f;
    /** Relaxed "cigarette by the chin/chest" reach while exhaling. */
    private static final float EXHALE_REACH = 0.55f;
    /** Ticks for the hand to settle from HOLD_REACH to EXHALE_REACH. */
    private static final float EXHALE_SETTLE = 14f;

    public static final int FLICK_TICKS = 11;

    // Spring smoothing times (seconds). Small: the curves do the shaping,
    // the springs only round off anything discontinuous.
    private static final float SMOOTH_REACH   = 0.055f;
    private static final float SMOOTH_DRAW    = 0.060f;
    private static final float SMOOTH_BREATH  = 0.140f;
    private static final float SMOOTH_EXHALE  = 0.110f;
    private static final float SMOOTH_HOLD    = 0.220f;
    private static final float SMOOTH_GESTURE = 0.120f;

    public static class Data {
        /** Tick-rate reach (0 = rest, 1 = lips). Particles + hide checks. */
        public float armProgress = 0f;
        public float prevArmProgress = 0f;
        public int phase = PHASE_IDLE;
        public int phaseTimer = 0;          // ticks in current phase
        public int totalSmokeTimer = 0;     // smoke window remaining

        public boolean rightHand = true;
        public boolean cigar = false;
        public boolean wasSmoking = false;
        public ItemStack lastStack = ItemStack.EMPTY;

        /** A smokable is in hand right now (lastStack persists after). */
        public boolean holding = false;
        /** ...and it is a lit cigarette/cigar (eligible for ash flicks). */
        public boolean lit = false;

        // Legacy idle sway (kept for API compatibility; Pose.sway* replaces it)
        public float idleTime = 0f;
        public float idleSwayX = 0f;
        public float idleSwayZ = 0f;

        public float breathProgress = 0f;
        public float prevBreathProgress = 0f;

        public boolean hasExhaled = false;

        // Cycle shaping
        public int age = 0;
        public int exhaleTicks = EXHALE_DURATION;
        public int lowerTicks = MAX_LOWER;
        public float raiseFrom = 0f;
        public float lowerFrom = 1f;
        public int lastSyncedTicks = 0;

        // Ash flick
        public int flickTick = -1;
        public int flickCooldown = 160;

        /** Per-player phase offset so two smokers never sway in lockstep. */
        public final float seed = ThreadLocalRandom.current().nextFloat() * 100f;

        // Per-frame continuous pose
        public final Pose pose = new Pose();
        long lastFrameNanos = 0L;
        boolean poseInit = false;

        // One-shot gesture override
        public Action action = Action.NONE;
        public int actionTick = 0, prevActionTick = 0;
        /** Gesture is performed by the MAIN hand (false = off hand). */
        public boolean actionMainHand = true;
        /** The packet's extra flag (matches / taken / select-only, per gesture). */
        public boolean actionFlag = false;
    }

    /**
     * Continuous, per-frame pose. All channels are 0..1 weights except the
     * sway values, which are smooth noise in [-1, 1]. Renderers multiply
     * these by their own (tuned) distances and angles.
     */
    public static final class Pose {
        /** Hand-to-lips travel. */
        public float reach;
        /** Intensity of the draw (lips pressed on the filter). */
        public float draw;
        /** Lungs filled. */
        public float breath;
        /** Exhale head motion (chin up, turned slightly away). */
        public float exhale;
        /** Weight of the relaxed "holding a cigarette" idle pose. */
        public float hold;
        /** Weight of an active one-shot gesture (lighter, ashtray, ...). */
        public float gesture;
        /** Ash-flick tap, signed decaying oscillation. */
        public float flick;
        /** Smooth micro-motion noise. */
        public float swayX, swayY, swayRoll, breathe;

        final Ease.Spring sReach = new Ease.Spring();
        final Ease.Spring sDraw = new Ease.Spring();
        final Ease.Spring sBreath = new Ease.Spring();
        final Ease.Spring sExhale = new Ease.Spring();
        final Ease.Spring sHold = new Ease.Spring();
        final Ease.Spring sGesture = new Ease.Spring();
    }

    /**
     * One-shot gestures. ORDER is the network ordinal (ModPackets.Action + 1)
     * and must not change. Lengths come from the first-person rig.
     */
    public enum Action {
        NONE(null), LIGHTER(FpRig.Gesture.LIGHTER), MATCHES(FpRig.Gesture.MATCHES),
        PACK_DRAW(FpRig.Gesture.PACK_DRAW), ASHTRAY(FpRig.Gesture.ASHTRAY),
        HOLDER_LOAD(FpRig.Gesture.HOLDER_LOAD), HOLDER_SMOKE(FpRig.Gesture.HOLDER_SMOKE),
        OFFER(FpRig.Gesture.OFFER), LEAN_IN(FpRig.Gesture.LEAN_IN),
        ROLL(FpRig.Gesture.ROLL), STUB_TRAY(FpRig.Gesture.STUB_TRAY),
        HAND_OUT(FpRig.Gesture.HAND_OUT), PASS_GIVE(FpRig.Gesture.PASS_GIVE), TAKE(FpRig.Gesture.TAKE),
        LIGHT_FOR(FpRig.Gesture.LIGHT_FOR), COUGH(FpRig.Gesture.COUGH), CUT(FpRig.Gesture.CUT),
        VEND(FpRig.Gesture.VEND), FLICK(FpRig.Gesture.FLICK), GRIND(FpRig.Gesture.GRIND),
        PULL(FpRig.Gesture.PULL), KEY_TURN(FpRig.Gesture.KEY_TURN);
        public final FpRig.Gesture gesture;
        public final int ticks;
        Action(FpRig.Gesture g) {
            this.gesture = g;
            this.ticks = g == null ? 0 : FpRig.ticks(g);
        }
    }

    private static final Map<UUID, Data> map = new HashMap<>();
    private static final Pose EMPTY_POSE = new Pose();

    public static Data get(UUID id) {
        return map.get(id);
    }

    public static Data getOrCreate(UUID id) {
        return map.computeIfAbsent(id, k -> new Data());
    }

    public static void remove(UUID id) {
        map.remove(id);
    }

    public static void clear() {
        map.clear();
    }

    // ── Gesture API ─────────────────────────────────────────────────────────
    /**
     * @param mainHand the gesture's hand (the packet's "rightHand" flag has
     *                 always meant MAIN hand, not the right arm)
     */
    public static void startAction(UUID id, Action action, boolean mainHand, boolean cigar) {
        // The holder sip is already played by the regular smoking cycle
        // (the loaded holder is a smokable); a second gesture fought it.
        if (action == Action.HOLDER_SMOKE || action == Action.NONE) return;
        Data d = getOrCreate(id);
        d.action = action;
        d.actionTick = 0;
        d.prevActionTick = 0;
        d.actionMainHand = mainHand;
        d.actionFlag = cigar;
        d.flickTick = -1;
        // Stubbing out: the smoke hand leaves the lips for the ashtray
        if (action == Action.ASHTRAY || action == Action.STUB_TRAY) startLowering(d);
    }

    public static float actionProgress(Data d, float partial) {
        if (d == null || d.action == Action.NONE) return 0;
        float t = Mth.lerp(partial, d.prevActionTick, d.actionTick) / d.action.ticks;
        return Mth.clamp(t, 0, 1);
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  DRIVER
    //  Priority: smoking OFF hand -> smoking MAIN hand -> held-idle OFF ->
    //            held-idle MAIN -> nothing (keep last side so LOWERING
    //            finishes on the correct arm).
    // ═══════════════════════════════════════════════════════════════════════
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
        }

        ItemStack offhand  = player.getOffhandItem();
        ItemStack mainhand = player.getMainHandItem();

        boolean smokingOff  = isSmoking(offhand);
        boolean smokingMain = isSmoking(mainhand);

        ItemStack stack;
        boolean inOffhand;

        if (smokingOff) {
            stack = offhand;  inOffhand = true;
        } else if (smokingMain) {
            stack = mainhand; inOffhand = false;
        } else if (isSmokable(offhand)) {
            stack = offhand;  inOffhand = true;
        } else if (isSmokable(mainhand)) {
            stack = mainhand; inOffhand = false;
        } else {
            tick(id, false, ItemStack.EMPTY, d.rightHand, d.cigar);
            return;
        }

        HumanoidArm main = player.getMainArm();
        boolean isRightHand = inOffhand ? main != HumanoidArm.RIGHT : main == HumanoidArm.RIGHT;

        boolean isCigar = stack.getItem() instanceof LitSmokeItem lit && lit.isCigar();
        tick(id, smokingOff || smokingMain, stack, isRightHand, isCigar);
    }

    /** A lit cigarette/cigar, or a LOADED cigarette holder. */
    private static boolean isSmokable(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof LitSmokeItem) return true;
        if (stack.is(com.badsmokes.item.ModItems.PIPE)) {
            return com.badsmokes.item.PipeItem.isLit(stack);
        }
        return stack.is(com.badsmokes.item.ModItems.CIGARETTE_HOLDER)
                && stack.getOrDefault(
                        com.badsmokes.component.ModComponents.HOLDER_LOADED, false);
    }

    private static boolean isSmoking(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof LitSmokeItem) {
            return LitSmokeItem.isSmoking(stack);
        }
        if (com.badsmokes.item.ModItems.isHolderLike(stack)) {
            return stack.getOrDefault(
                            com.badsmokes.component.ModComponents.IS_SMOKING, false)
                    && stack.getOrDefault(
                            com.badsmokes.component.ModComponents.SMOKE_TICKS, 0) > 0;
        }
        return false;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  CORE TICK
    // ═══════════════════════════════════════════════════════════════════════
    public static void tick(UUID id, boolean smokingActive, ItemStack stack,
                            boolean isRightHand, boolean isCigar) {
        Data d = getOrCreate(id);
        d.age++;

        d.prevArmProgress = d.armProgress;
        d.prevBreathProgress = d.breathProgress;

        d.rightHand = isRightHand;
        d.cigar = isCigar;
        d.holding = !stack.isEmpty();
        d.lit = d.holding && stack.getItem() instanceof LitSmokeItem;
        if (d.holding) {
            d.lastStack = stack.copy();
        }

        // ── Live-sync the smoke window, detect new puffs ─────────────────────
        boolean newPuff = smokingActive && !d.wasSmoking;
        if (smokingActive && d.holding
                && stack.has(com.badsmokes.component.ModComponents.SMOKE_TICKS)) {
            int synced = stack.getOrDefault(
                    com.badsmokes.component.ModComponents.SMOKE_TICKS, 0);
            // Timer jumped back up = a fresh puff on top of a running one
            if (d.wasSmoking && synced > d.lastSyncedTicks + 1) newPuff = true;
            d.totalSmokeTimer = synced;
            d.lastSyncedTicks = synced;
        }
        d.wasSmoking = smokingActive;

        if (newPuff) {
            d.raiseFrom = reachAt(d, d.phase, d.phaseTimer);
            enter(d, PHASE_RAISING);
            d.hasExhaled = false;
        }

        // Item left the hand mid-puff: don't keep an empty fist at the lips
        if (!d.holding && d.phase >= PHASE_RAISING && d.phase <= PHASE_EXHALE) {
            startLowering(d);
        }

        switch (d.phase) {
            case PHASE_IDLE -> {
                d.idleTime += 0.05f;
                d.idleSwayX = (float) Math.sin(d.idleTime * 0.5) * 0.02f;
                d.idleSwayZ = (float) Math.cos(d.idleTime * 0.7) * 0.015f;
                tickFlick(d);
            }
            case PHASE_RAISING -> {
                if (++d.phaseTimer >= RAISE_DURATION) enter(d, PHASE_INHALE);
            }
            case PHASE_INHALE -> {
                if (++d.phaseTimer >= INHALE_DURATION) enter(d, PHASE_HOLD);
            }
            case PHASE_HOLD -> {
                if (++d.phaseTimer >= HOLD_DURATION) {
                    // Exhale fills whatever is left of the smoke window
                    d.exhaleTicks = Math.max(MIN_EXHALE, d.totalSmokeTimer);
                    enter(d, PHASE_EXHALE);
                }
            }
            case PHASE_EXHALE -> {
                d.phaseTimer++;
                if (!d.hasExhaled && d.phaseTimer == 5) d.hasExhaled = true;
                if (d.phaseTimer >= d.exhaleTicks) startLowering(d);
            }
            case PHASE_LOWERING -> {
                if (++d.phaseTimer >= d.lowerTicks) enter(d, PHASE_IDLE);
            }
            default -> { }
        }
        if (d.phase != PHASE_IDLE) d.flickTick = -1;

        if (d.totalSmokeTimer > 0) d.totalSmokeTimer--;

        // Smoke window closed before the draw finished (EXHALE is allowed
        // to run its minimum length so the smoke always gets blown out)
        if (d.totalSmokeTimer <= 0
                && d.phase >= PHASE_RAISING && d.phase <= PHASE_HOLD) {
            startLowering(d);
        }

        d.armProgress = reachAt(d, d.phase, d.phaseTimer);
        d.breathProgress = breathAt(d, d.phase, d.phaseTimer);
    }

    private static void enter(Data d, int phase) {
        d.phase = phase;
        d.phaseTimer = 0;
    }

    private static void startLowering(Data d) {
        if (d.phase == PHASE_LOWERING || d.phase == PHASE_IDLE) return;
        d.lowerFrom = reachAt(d, d.phase, d.phaseTimer);
        d.lowerTicks = Math.max(6, Math.round(MAX_LOWER * d.lowerFrom));
        enter(d, PHASE_LOWERING);
    }

    private static void tickFlick(Data d) {
        if (d.flickTick >= 0) {
            if (++d.flickTick >= FLICK_TICKS) {
                d.flickTick = -1;
                d.flickCooldown = 140 + ThreadLocalRandom.current().nextInt(180);
            }
            return;
        }
        if (!d.lit || d.action != Action.NONE) return;
        if (--d.flickCooldown <= 0) d.flickTick = 0;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  AUTHORED CURVES  (t = ticks into the phase, fractional)
    // ═══════════════════════════════════════════════════════════════════════

    static float reachAt(Data d, int phase, float t) {
        return switch (phase) {
            case PHASE_RAISING -> Ease.lerp(Ease.reach(t / RAISE_DURATION), d.raiseFrom, 1f);
            case PHASE_INHALE  -> 1f;
            case PHASE_HOLD    -> Ease.lerp(Ease.smoother(t / HOLD_DURATION), 1f, HOLD_REACH);
            case PHASE_EXHALE  -> Ease.lerp(Ease.smoother(t / EXHALE_SETTLE), HOLD_REACH, EXHALE_REACH);
            case PHASE_LOWERING -> Ease.lerp(Ease.inOutSine(t / d.lowerTicks), d.lowerFrom, 0f);
            default -> 0f;
        };
    }

    static float drawAt(int phase, float t) {
        if (phase != PHASE_INHALE) return 0f;
        float env = Ease.ramp(t, 0f, 3f) * (1f - Ease.ramp(t, 9f, INHALE_DURATION));
        // Gentle suck-pulse rather than a dead-still hold
        return env * (0.88f + 0.12f * (float) Math.sin(t * 0.9f));
    }

    static float breathAt(Data d, int phase, float t) {
        return switch (phase) {
            case PHASE_INHALE -> 0.55f * Ease.outCubic(t / INHALE_DURATION);
            case PHASE_HOLD   -> Ease.lerp(Ease.smoother(t / HOLD_DURATION), 0.55f, 1f);
            case PHASE_EXHALE -> 1f - Ease.outCubic(t / Math.max(12f, d.exhaleTicks * 0.7f));
            default -> 0f;
        };
    }

    static float exhaleAt(int phase, float t) {
        if (phase != PHASE_EXHALE) return 0f;
        return Ease.ramp(t, 0f, 5f) * (1f - Ease.ramp(t, 11f, 26f));
    }

    static float flickAt(Data d, float pt) {
        if (d.flickTick < 0) return 0f;
        float u = Ease.clamp01((d.flickTick + pt) / FLICK_TICKS);
        // Quick tap, rebound, small settle - decays to exactly 0
        float attack = Ease.smoother(u / 0.12f);
        float decay = (1f - u) * (1f - u);
        return (float) Math.sin(u * Math.PI * 3.0) * attack * decay;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  PER-FRAME POSE
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Advance and return the continuous pose for this frame. Safe to call
     * several times per frame (first-person, model and item layers all
     * read it); later calls in the same frame see dt ~ 0 and are no-ops.
     */
    public static Pose pose(Data d, float pt) {
        if (d == null) return EMPTY_POSE;
        Pose p = d.pose;

        long now = System.nanoTime();
        float dt = d.poseInit ? Math.min(0.1f, Math.max(0f, (now - d.lastFrameNanos) / 1.0e9f)) : 0f;
        d.lastFrameNanos = now;

        float t = d.phaseTimer + pt;
        float tReach = reachAt(d, d.phase, t);
        float tDraw = drawAt(d.phase, t);
        float tBreath = breathAt(d, d.phase, t);
        float tExhale = exhaleAt(d.phase, t);
        float tHold = d.holding ? 1f : 0f;
        float tGesture = d.action != Action.NONE ? 1f : 0f;

        if (!d.poseInit) {
            d.poseInit = true;
            p.sReach.snap(tReach);
            p.sDraw.snap(tDraw);
            p.sBreath.snap(tBreath);
            p.sExhale.snap(tExhale);
            p.sHold.snap(tHold);
            p.sGesture.snap(tGesture);
        }

        p.reach   = Ease.clamp01(p.sReach.update(tReach, SMOOTH_REACH, dt));
        p.draw    = Ease.clamp01(p.sDraw.update(tDraw, SMOOTH_DRAW, dt));
        p.breath  = Ease.clamp01(p.sBreath.update(tBreath, SMOOTH_BREATH, dt));
        p.exhale  = Ease.clamp01(p.sExhale.update(tExhale, SMOOTH_EXHALE, dt));
        p.hold    = Ease.clamp01(p.sHold.update(tHold, SMOOTH_HOLD, dt));
        p.gesture = Ease.clamp01(p.sGesture.update(tGesture, SMOOTH_GESTURE, dt));
        p.flick   = flickAt(d, pt);

        float clock = d.age + pt;
        p.swayX    = Ease.noise(clock, d.seed);
        p.swayY    = Ease.noise(clock * 1.13f, d.seed + 3.1f);
        p.swayRoll = Ease.noise(clock * 0.87f, d.seed + 7.4f);
        // ~4 s resting breath cycle
        p.breathe  = (float) Math.sin(clock * (2.0 * Math.PI / 80.0) + d.seed);
        return p;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  HELPERS
    // ═══════════════════════════════════════════════════════════════════════

    /** True while the animation has lifted (or is lowering) the item. */
    public static boolean shouldHideHandItem(UUID id) {
        Data d = get(id);
        return d != null && d.armProgress > 0.02f && !d.lastStack.isEmpty();
    }

    /** True when this exact stack is the one being rendered at the mouth. */
    public static boolean isRenderedAtMouth(UUID id, ItemStack stack) {
        Data d = get(id);
        if (d == null || d.armProgress <= 0.02f || d.lastStack.isEmpty()) return false;
        if (stack.isEmpty()) return false;
        return stack.getItem() == d.lastStack.getItem();
    }

    /** Tick-rate reach, interpolated. Prefer {@link #pose} for rendering. */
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
