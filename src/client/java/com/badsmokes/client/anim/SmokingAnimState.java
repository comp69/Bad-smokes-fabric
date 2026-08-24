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
 * This is a line-for-line port of the 1.16.5 CigaretteMod classes
 *   client/SmokingAnimationState.java  (phases + tick state machine)
 *   client/SmokingAnimationTicker.java (per-player driver over ALL players)
 * combined into one class. Every number, speed and transition is identical
 * to the 1.16.5 code:
 *
 *   raise speed          = 1/8   (ModConfig animationRaiseSpeed  = 8)
 *   lower speed          = 1/16  (ModConfig animationLowerSpeed  = 16)
 *   enableIdleAnimation  = true
 *   enableBreathingAnim  = true
 *   INHALE_DURATION      = 12
 *   HOLD_DURATION        = 8
 *   EXHALE_DURATION      = 20
 *
 * Phases: IDLE(0) -> RAISING(1) -> INHALE(2) -> HOLD(3) -> EXHALE(4)
 *         -> (repeat while totalSmokeTimer > 0) -> LOWERING(5) -> IDLE
 *
 * The one-shot gesture system (lighter/matches/pack/ashtray/holder) is kept
 * from the fabric port; 1.16.5 has no equivalent, it is purely additive.
 */
public class SmokingAnimState {

    // ── Animation phases (== 1.16.5) ────────────────────────────────────────
    public static final int PHASE_IDLE     = 0; // 1.16.5 PHASE_IDLE  (alias NONE)
    public static final int PHASE_NONE     = 0;
    public static final int PHASE_RAISING  = 1;
    public static final int PHASE_INHALE   = 2;
    public static final int PHASE_HOLD     = 3;
    public static final int PHASE_EXHALE   = 4;
    public static final int PHASE_LOWERING = 5;

    // Phase durations in ticks (== 1.16.5)
    public static final int INHALE_DURATION = 12;
    public static final int HOLD_DURATION   = 8;
    public static final int EXHALE_DURATION = 20;
    public static final int INHALE_TICKS = INHALE_DURATION;
    public static final int HOLD_TICKS   = HOLD_DURATION;
    public static final int EXHALE_TICKS = EXHALE_DURATION;

    // 1.16.5 ModConfig CLIENT defaults (no config system on this port)
    private static final float RAISE_SPEED = 1f / 8f;  // animationRaiseSpeed
    private static final float LOWER_SPEED = 1f / 16f; // animationLowerSpeed
    private static final boolean ENABLE_IDLE_ANIM      = true;
    private static final boolean ENABLE_BREATHING_ANIM = true;

    public static class Data {
        public float armProgress = 0f;      // 0 = rest, 1 = mouth
        public float prevArmProgress = 0f;
        public int phase = PHASE_IDLE;
        public int phaseTimer = 0;          // ticks in current phase
        public int totalSmokeTimer = 0;     // total smoking duration remaining

        public boolean rightHand = true;    // == isRightHand
        public boolean cigar = false;       // == isCigar
        public boolean wasSmoking = false;
        public ItemStack lastStack = ItemStack.EMPTY;

        // Idle sway (holding but not smoking)
        public float idleTime = 0f;
        public float idleSwayX = 0f;
        public float idleSwayZ = 0f;

        // Breathing (chest expand/contract during inhale -> hold -> exhale)
        public float breathProgress = 0f;
        public float prevBreathProgress = 0f;

        // Exhale flag (== 1.16.5 hasExhaled, set at phaseTimer == 5)
        public boolean hasExhaled = false;

        // ── One-shot gesture override (fabric port addition, not in 1.16.5) ─
        public Action action = Action.NONE;
        public int actionTick = 0, prevActionTick = 0;
    }

    /** Fabric-port gesture extras. Tick lengths preserved for packet compat. */
    public enum Action {
        NONE(0), LIGHTER(34), MATCHES(40), PACK_DRAW(26),
        ASHTRAY(32), HOLDER_LOAD(36), HOLDER_SMOKE(46);
        public final int ticks;
        Action(int t) { this.ticks = t; }
    }

    private static final Map<UUID, Data> map = new HashMap<>();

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

    // ── Gesture API (fabric extra) ──────────────────────────────────────────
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

    // ═══════════════════════════════════════════════════════════════════════
    //  DRIVER  (== 1.16.5 SmokingAnimationTicker.tickPlayer)
    //  Priority: smoking OFF hand -> smoking MAIN hand -> held-idle OFF ->
    //            held-idle MAIN -> nothing (keep last side so LOWERING
    //            finishes on the correct arm).
    // ═══════════════════════════════════════════════════════════════════════
    public static void tickPlayer(AbstractClientPlayer player) {
        UUID id = player.getUUID();
        Data d = getOrCreate(id);

        // ── One-shot gesture ticking (fabric extra, independent tracker) ─────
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
            stack = offhand;  inOffhand = true;      // held but idle
        } else if (isSmokable(mainhand)) {
            stack = mainhand; inOffhand = false;     // held but idle
        } else {
            // Nothing held. Keep the LAST known side so the lowering animation
            // finishes on the correct arm instead of snapping to the right one.
            tick(id, false, ItemStack.EMPTY, d.rightHand, d.cigar);
            return;
        }

        // ── Resolve the ACTUAL arm, respecting left-handed players ───────────
        HumanoidArm main = player.getMainArm();
        boolean isRightHand;
        if (inOffhand) {
            isRightHand = main != HumanoidArm.RIGHT;   // mainArm.getOpposite()
        } else {
            isRightHand = main == HumanoidArm.RIGHT;
        }

        boolean isCigar = stack.getItem() instanceof LitSmokeItem lit && lit.isCigar();
        boolean smoking = smokingOff || smokingMain;

        tick(id, smoking, stack, isRightHand, isCigar);
    }

    /**
     * Anything that can play the smoking cycle: a lit cigarette/cigar, or a
     * LOADED cigarette holder. The holder stores the same IS_SMOKING /
     * SMOKE_TICKS components as a lit smokable, so once it is recognised
     * here it raises to the mouth exactly like the others.
     */
    private static boolean isSmokable(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof LitSmokeItem) return true;
        return stack.is(com.badsmokes.item.ModItems.CIGARETTE_HOLDER)
                && stack.getOrDefault(
                        com.badsmokes.component.ModComponents.HOLDER_LOADED, false);
    }

    private static boolean isSmoking(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof LitSmokeItem) {
            return LitSmokeItem.isSmoking(stack);
        }
        // Cigarette holder: driven by the same two components
        if (stack.is(com.badsmokes.item.ModItems.CIGARETTE_HOLDER)) {
            return stack.getOrDefault(
                            com.badsmokes.component.ModComponents.IS_SMOKING, false)
                    && stack.getOrDefault(
                            com.badsmokes.component.ModComponents.SMOKE_TICKS, 0) > 0;
        }
        return false;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  CORE TICK  (== 1.16.5 SmokingAnimationState.tick)
    // ═══════════════════════════════════════════════════════════════════════
    public static void tick(UUID id, boolean smokingActive, ItemStack stack,
                            boolean isRightHand, boolean isCigar) {
        Data data = getOrCreate(id);

        // Store previous for interpolation
        data.prevArmProgress = data.armProgress;
        data.prevBreathProgress = data.breathProgress;

        float raiseSpeed = RAISE_SPEED;
        float lowerSpeed = LOWER_SPEED;

        // Update metadata
        data.rightHand = isRightHand;
        data.cigar = isCigar;
        if (!stack.isEmpty()) {
            data.lastStack = stack.copy();
        }

        // Live-sync the authoritative smoke timer from the stack (1.16.5 read
        // the same value out of NBT each tick; components replace NBT here).
        // Works for lit smokables AND the loaded cigarette holder.
        if (smokingActive && !stack.isEmpty()
                && stack.has(com.badsmokes.component.ModComponents.SMOKE_TICKS)) {
            data.totalSmokeTimer = stack.getOrDefault(
                    com.badsmokes.component.ModComponents.SMOKE_TICKS, 0);
        }

        // Phase state machine
        if (smokingActive && !data.wasSmoking) {
            // Just started smoking - begin raise phase
            data.phase = PHASE_RAISING;
            data.phaseTimer = 0;
            data.hasExhaled = false;
        }
        data.wasSmoking = smokingActive;

        switch (data.phase) {
            case PHASE_IDLE:
                // Idle sway animation
                if (!data.lastStack.isEmpty() && ENABLE_IDLE_ANIM) {
                    data.idleTime += 0.05f;
                    data.idleSwayX = (float) Math.sin(data.idleTime * 0.5) * 0.02f;
                    data.idleSwayZ = (float) Math.cos(data.idleTime * 0.7) * 0.015f;
                }
                data.armProgress = Math.max(0f, data.armProgress - lowerSpeed * 0.5f);
                data.breathProgress = Math.max(0f, data.breathProgress - 0.05f);
                break;

            case PHASE_RAISING:
                data.armProgress = Math.min(1f, data.armProgress + raiseSpeed);
                data.phaseTimer++;
                if (data.armProgress >= 0.98f) {
                    data.phase = PHASE_INHALE;
                    data.phaseTimer = 0;
                    data.armProgress = 1f;
                }
                break;

            case PHASE_INHALE:
                data.armProgress = 1f;
                data.phaseTimer++;
                // Breathing animation - chest expands
                if (ENABLE_BREATHING_ANIM) {
                    data.breathProgress = Math.min(1f, data.breathProgress + 0.08f);
                }
                if (data.phaseTimer >= INHALE_DURATION) {
                    data.phase = PHASE_HOLD;
                    data.phaseTimer = 0;
                }
                break;

            case PHASE_HOLD:
                data.armProgress = 1f;
                data.breathProgress = 1f; // Chest stays expanded
                data.phaseTimer++;
                if (data.phaseTimer >= HOLD_DURATION) {
                    data.phase = PHASE_EXHALE;
                    data.phaseTimer = 0;
                }
                break;

            case PHASE_EXHALE:
                // Start lowering slightly during exhale
                data.armProgress = 1f - (data.phaseTimer / (float) EXHALE_DURATION) * 0.15f;
                data.phaseTimer++;
                // Breathing animation - chest contracts
                data.breathProgress = Math.max(0f, data.breathProgress - 0.05f);
                // Mark exhale for particle spawning
                if (!data.hasExhaled && data.phaseTimer == 5) {
                    data.hasExhaled = true;
                }
                if (data.phaseTimer >= EXHALE_DURATION) {
                    // Check if still smoking (more timer remaining)
                    if (data.totalSmokeTimer > 0) {
                        data.phase = PHASE_INHALE;
                        data.phaseTimer = 0;
                        data.hasExhaled = false;
                    } else {
                        data.phase = PHASE_LOWERING;
                        data.phaseTimer = 0;
                    }
                }
                break;

            case PHASE_LOWERING:
                data.armProgress = Math.max(0f, data.armProgress - lowerSpeed);
                data.breathProgress = Math.max(0f, data.breathProgress - 0.03f);
                data.phaseTimer++;
                if (data.armProgress <= 0f) {
                    data.phase = PHASE_IDLE;
                    data.phaseTimer = 0;
                }
                break;
        }

        if (data.totalSmokeTimer > 0) {
            data.totalSmokeTimer--;
        }

        // If smoke timer runs out during active phases, transition to lowering
        if (data.totalSmokeTimer <= 0
                && data.phase >= PHASE_RAISING && data.phase <= PHASE_EXHALE) {
            data.phase = PHASE_LOWERING;
            data.phaseTimer = 0;
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  HELPERS  (== 1.16.5 shouldHideHandItem / isRenderedAtMouth)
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

    // ── Interpolated accessors ──────────────────────────────────────────────

    /** Raw (linear) interpolated arm progress, 0..1. Consumers apply their
     *  own smoothstep exactly once (same contract as the 1.16.5 code). */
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
