package com.badsmokes.client.mixin;

import com.badsmokes.client.anim.SmokingAnimState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * First-person smoking view — a 1:1 port of the 1.16.5 CigaretteMod
 * client/SmokingFirstPersonRenderer.java.
 *
 * 1.16.5 canceled RenderHandEvent and re-rendered the arm + item on ONE
 * shared transform, so hand and cigarette moved welded together:
 *
 *   MOVE_X    = -0.30   (inward toward screen centre)
 *   MOVE_Y    =  0.42   (up toward the lips)
 *   MOVE_Z    =  0.24   (closer to the camera)
 *   PITCH_DEG = -34     (tilt the whole hand up)
 *   ROLL_DEG  =  16     (roll the wrist inward)
 *
 *   e     = smoothstep(lerped armProgress)
 *   dx/dy/dz = MOVE_* * e (MOVE_X and ROLL mirrored by hand side)
 *   INHALE: extraZ =  0.012 * sin(phaseTimer * 0.40)
 *   HOLD:   extraY =  0.004 * sin(phaseTimer * 0.20)
 *   EXHALE: extraZ = -0.05 * k,  extraY = -0.02 * k,  k = phaseTimer / 20
 *
 * CRITICAL: WHERE the transform goes. The 26.x submit pipeline is
 * DEFERRED — renderItem() snapshots the pose matrix at submit time, so:
 *   - HEAD    : stack is still at view origin -> arm flew off-screen
 *   - TAIL    : the item/arm were already submitted -> does literally zero
 * The only correct moment is INSIDE the method, right after vanilla
 * positions the hand via applyItemArmTransform (bob + equip) and BEFORE
 * renderItem() snapshots the pose. That is what the INVOKE injections
 * below do: our shared offset lands directly on top of the hand base
 * transform, composing exactly like 1.16.5's RenderHandEvent patch — one
 * motion carries the whole hand, arm and cigarette welded together.
 *
 * The transform is active whenever armProgress > 0.02 — including
 * LOWERING — so the arm glides back down instead of snapping.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {

    // ── 1.16.5 SmokingFirstPersonRenderer constants (26.1.2 tuned) ────────
    // ── HEIGHT DIAL ────────────────────────────────────────────────────────
    // History on your setup: 0.42 = too low, 0.60 = too high, 0.51 = still
    // rendering up around the top of the head. Dropped to 0.34 so the smoke
    // sits at mouth height instead of over the scalp.
    //   want it LOWER  -> subtract 0.02 at a time
    //   want it HIGHER -> add 0.02 at a time
    // Nothing else needs touching; this is the only vertical control.
    private static final float MOVE_X    = -0.30f;
    private static final float MOVE_Y    =  0.34f;
    private static final float MOVE_Z    =  0.24f;
    private static final float PITCH_DEG = -34f;
    private static final float ROLL_DEG  =  16f;

    // ── FIRST-PERSON ITEM ANGLE DIALS ──────────────────────────────────────
    // These are applied as a TRUE screen-plane spin (see badsmokes$apply:
    // they run BEFORE the pitch tilt). Previously the extra roll was applied
    // after the -34 pitch, so a 90 turn only *looked* like 45 — that is why
    // the cigar came out diagonal "/" instead of flat. Now the number means
    // what it says:
    //     0 = leave as the item model draws it ("|" upright)
    //    90 = quarter turn ("---" flat)
    //    45 = diagonal "/"
    //   +180 flips end-for-end
    //
    // CIGARS: you asked for upright "|", which is the model's own angle.
    private static final float CIGAR_FP_EXTRA_ROLL_DEG  = 0f;
    // CIGARETTE HOLDER: was standing upright "|"; a quarter turn lays it
    // across the mouth like a cigarette.
    private static final float HOLDER_FP_EXTRA_ROLL_DEG = 90f;

    /** INVOKE point shared by both method names (26.1.2 render* / 26.2 submit*). */
    private static final String BADSMOKES$ARM_TRANSFORM =
            "Lnet/minecraft/client/renderer/ItemInHandRenderer;applyItemArmTransform"
            + "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/HumanoidArm;F)V";

    /** One-time diagnostics so a silently-unbound hook is obvious in the log. */
    private static boolean badsmokes$loggedRender = false;
    private static boolean badsmokes$loggedSubmit = false;

    @Inject(method = "renderArmWithItem",
            at = @At(value = "INVOKE", target = BADSMOKES$ARM_TRANSFORM,
                    shift = At.Shift.AFTER),
            require = 0)
    private void badsmokes$fpRender(AbstractClientPlayer player,
                                    float partialTicks, float pitch, InteractionHand hand,
                                    float swingProgress, ItemStack stack, float equipProgress,
                                    PoseStack poseStack, SubmitNodeCollector collector, int light,
                                    CallbackInfo ci) {
        if (!badsmokes$loggedRender) {
            badsmokes$loggedRender = true;
            com.badsmokes.BadSmokes.LOGGER.info(
                    "[Bad Smokes] first-person pose hook ACTIVE (renderArmWithItem, after applyItemArmTransform)");
        }
        badsmokes$apply(player, hand, poseStack);
    }

    @Inject(method = "submitArmWithItem",
            at = @At(value = "INVOKE", target = BADSMOKES$ARM_TRANSFORM,
                    shift = At.Shift.AFTER),
            require = 0)
    private void badsmokes$fpSubmit(AbstractClientPlayer player,
                                    float partialTicks, float pitch, InteractionHand hand,
                                    float swingProgress, ItemStack stack, float equipProgress,
                                    PoseStack poseStack, SubmitNodeCollector collector, int light,
                                    CallbackInfo ci) {
        if (!badsmokes$loggedSubmit) {
            badsmokes$loggedSubmit = true;
            com.badsmokes.BadSmokes.LOGGER.info(
                    "[Bad Smokes] first-person pose hook ACTIVE (submitArmWithItem, after applyItemArmTransform)");
        }
        badsmokes$apply(player, hand, poseStack);
    }

    private void badsmokes$apply(AbstractClientPlayer player, InteractionHand hand,
                                 PoseStack poseStack) {
        SmokingAnimState.Data d = SmokingAnimState.get(player.getUUID());
        if (d == null) return;

        Minecraft mc = Minecraft.getInstance();
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);

        // Model-space left/right of the hand currently being rendered
        boolean renderingLeft = hand == InteractionHand.OFF_HAND
                ? player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT
                : player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
        float f = renderingLeft ? -1f : 1f;

        // ── Smoking cycle transform (1.16.5 exact) ──────────────────────────
        float raw = SmokingAnimState.armProgress(d, pt);
        if (!d.lastStack.isEmpty() && raw > 0.02f) {
            // Only hijack the hand that actually holds the animated stack,
            // resolved by item type exactly like the 1.16.5 renderer:
            ItemStack off  = player.getOffhandItem();
            ItemStack main = player.getMainHandItem();
            boolean inOffhand;
            if (!off.isEmpty() && off.getItem() == d.lastStack.getItem()) {
                inOffhand = true;
            } else if (!main.isEmpty() && main.getItem() == d.lastStack.getItem()) {
                inOffhand = false;
            } else {
                inOffhand = hand == InteractionHand.OFF_HAND; // fell out: still finish the glide
            }

            if ((hand == InteractionHand.OFF_HAND) == inOffhand) {
                float t = raw;
                final float e = t * t * (3f - 2f * t);

                // Small per-phase flourishes, applied to the whole hand
                float extraZ = 0f, extraY = 0f;
                switch (d.phase) {
                    case SmokingAnimState.PHASE_INHALE -> extraZ =
                            0.012f * (float) Math.sin(d.phaseTimer * 0.40f);
                    case SmokingAnimState.PHASE_HOLD -> extraY =
                            0.004f * (float) Math.sin(d.phaseTimer * 0.20f);
                    case SmokingAnimState.PHASE_EXHALE -> {
                        float k = d.phaseTimer / 20f;
                        extraZ = -0.05f * k;
                        extraY = -0.02f * k;
                    }
                    default -> { }
                }

                final float dx = MOVE_X * f * e;
                final float dy = MOVE_Y * e + extraY;
                final float dz = MOVE_Z * e + extraZ;
                final float rotPitch = PITCH_DEG * e;
                final float rotRoll  = ROLL_DEG * f * e;

                // Per-item angle correction, in TRUE screen plane: it must
                // happen before the pitch tilt, otherwise the tilt
                // foreshortens it (90 looked like 45 = the diagonal cigar).
                boolean holder = d.lastStack.is(com.badsmokes.item.ModItems.CIGARETTE_HOLDER);
                float extraRoll = holder ? HOLDER_FP_EXTRA_ROLL_DEG
                                : d.cigar ? CIGAR_FP_EXTRA_ROLL_DEG
                                : 0f;

                poseStack.translate(dx, dy, dz);
                if (extraRoll != 0f) {
                    poseStack.mulPose(Axis.ZP.rotationDegrees(extraRoll * f * e));
                }
                poseStack.mulPose(Axis.XP.rotationDegrees(rotPitch));
                poseStack.mulPose(Axis.ZP.rotationDegrees(rotRoll));
                return;
            }
        }

        // ── One-shot gestures (fabric-port extras) ──────────────────────────
        if (d.action == SmokingAnimState.Action.NONE) return;

        float gt = SmokingAnimState.actionProgress(d, pt);
        boolean actingLeft = !d.rightHand;
        boolean isActingHand = (renderingLeft == actingLeft);

        Pose p = isActingHand ? actingPose(d.action, gt, actingLeft)
                              : supportPose(d.action, gt, actingLeft);
        if (p == null) return;

        poseStack.translate(p.x, p.y, p.z);
        poseStack.mulPose(Axis.XP.rotationDegrees(p.pitch));
        poseStack.mulPose(Axis.YP.rotationDegrees(p.yaw));
        poseStack.mulPose(Axis.ZP.rotationDegrees(p.roll));
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Gesture poses (fabric-port extras; kept from the pre-port version)
    // ═══════════════════════════════════════════════════════════════════════
    private static class Pose {
        float x, y, z, pitch, yaw, roll;
        Pose(float x, float y, float z, float pitch, float yaw, float roll) {
            this.x = x; this.y = y; this.z = z;
            this.pitch = pitch; this.yaw = yaw; this.roll = roll;
        }
    }

    private static Pose actingPose(SmokingAnimState.Action a, float t, boolean left) {
        float f = left ? -1f : 1f;
        switch (a) {
            case LIGHTER: {
                float lift = ramp(t, 0f, 0.26f);
                float flick = window(t, 0.20f, 0.32f);
                float burn = ramp(t, 0.34f, 0.44f);
                float away = ramp(t, 0.80f, 1f);
                float hold = lift - away;
                float flick2 = burn * (1f - away) * shake(t * 30f, 1f, 0f) * 0.004f;
                return new Pose(f * -0.40f * hold,
                        0.30f * hold + 0.012f * flick + flick2,
                        0.30f * hold,
                        -30f * hold, 18f * hold, -24f * flick + 14f * hold);
            }
            case MATCHES: {
                float ready = ramp(t, 0f, 0.12f);
                float strike = window(t, 0.12f, 0.26f);
                float lift = ramp(t, 0.28f, 0.46f);
                float away = ramp(t, 0.84f, 1f);
                float hold = lift - away;
                float shakeT = ramp(t, 0.82f, 1f);
                float wob = shake(shakeT * 6f, 3.4f, 1.6f) * shakeT;
                float dance = hold * shake(t * 24f, 1f, 0f) * 0.005f;
                return new Pose(f * (-0.16f * ready - 0.30f * strike - 0.38f * hold + 0.16f * wob),
                        0.08f * ready + 0.30f * hold + dance,
                        0.05f * ready + 0.29f * hold,
                        -24f * ready - 34f * hold,
                        16f * hold,
                        -20f * strike + 12f * hold + 30f * wob);
            }
            case PACK_DRAW: {
                float raise = ramp(t, 0f, 0.24f) * (1f - ramp(t, 0.76f, 1f));
                float tap = (t > 0.24f && t < 0.58f)
                        ? (float) Math.abs(Math.sin((t - 0.24f) * 18f)) : 0f;
                return new Pose(f * -0.20f * raise,
                        0.16f * raise + 0.01f * tap * raise,
                        0.16f * raise,
                        -22f * raise - 4f * tap * raise, 10f * raise, 10f * raise);
            }
            case ASHTRAY: {
                float lower = ramp(t, 0.04f, 0.26f);
                float liftOff = ramp(t, 0.86f, 1f);
                float press = lower - liftOff;
                float g = (t > 0.28f && t < 0.84f) ? (t - 0.28f) / 0.56f : -1f;
                float grind = (g >= 0f) ? (float) Math.cos(g * Math.PI * 4f) * 0.13f : 0f;
                return new Pose(f * -0.15f * press + f * 0.03f * grind,
                        0.06f * press,
                        0.05f * press,
                        -16f * press, 8f * press, 8f * press + 10f * grind);
            }
            case HOLDER_LOAD: {
                float bring = ramp(t, 0f, 0.34f) * (1f - ramp(t, 0.70f, 1f));
                float pinch = window(t, 0.34f, 0.58f);
                return new Pose(f * -0.18f * bring,
                        0.14f * bring + 0.006f * pinch,
                        0.14f * bring,
                        -18f * bring - 4f * pinch, 8f * bring, 6f * bring);
            }
            case HOLDER_SMOKE: {
                float sip = ramp(t, 0f, 0.22f) * (1f - ramp(t, 0.64f, 1f));
                float puff = window(t, 0.22f, 0.46f);
                return new Pose(f * -0.38f * sip,
                        0.30f * sip,
                        0.26f * sip,
                        -30f * sip,
                        16f * sip,
                        -12f * puff + 14f * sip);
            }
            default: {
                return null;
            }
        }
    }

    /** The non-acting hand, which rises to meet the acting hand on the
     *  two-handed gestures. Mirrored from the acting side. */
    private static Pose supportPose(SmokingAnimState.Action a, float t, boolean actingLeft) {
        float f = actingLeft ? 1f : -1f; // support hand is the opposite side
        switch (a) {
            case LIGHTER: {
                float lift = ramp(t, 0f, 0.26f);
                float away = ramp(t, 0.80f, 1f);
                float hold = lift - away;
                if (hold == 0f) return null;
                return new Pose(f * -0.34f * hold, 0.27f * hold, 0.26f * hold,
                        -26f * hold, -14f * hold, -10f * hold);
            }
            case MATCHES: {
                float ready = ramp(t, 0f, 0.12f);
                float lift = ramp(t, 0.28f, 0.46f);
                float away = ramp(t, 0.84f, 1f);
                float hold = lift - away;
                float v = 0.6f * ready + 0.4f * hold;
                if (v == 0f) return null;
                return new Pose(f * -0.20f * v, 0.14f * v, 0.12f * v,
                        -16f * v, -10f * v, -8f * v);
            }
            case PACK_DRAW: {
                float raise = ramp(t, 0f, 0.24f) * (1f - ramp(t, 0.76f, 1f));
                if (raise == 0f) return null;
                return new Pose(f * -0.12f * raise, 0.10f * raise, 0.10f * raise,
                        -14f * raise, -6f * raise, -6f * raise);
            }
            case ASHTRAY: {
                float lower = ramp(t, 0.04f, 0.26f) * (1f - ramp(t, 0.86f, 1f));
                if (lower == 0f) return null;
                return new Pose(f * -0.10f * lower, 0.04f * lower, 0.03f * lower,
                        -10f * lower, -5f * lower, -5f * lower);
            }
            case HOLDER_LOAD: {
                float bring = ramp(t, 0f, 0.34f) * (1f - ramp(t, 0.70f, 1f));
                if (bring == 0f) return null;
                return new Pose(f * -0.14f * bring, 0.12f * bring, 0.12f * bring,
                        -14f * bring, -6f * bring, -5f * bring);
            }
            case HOLDER_SMOKE: {
                float sip = ramp(t, 0f, 0.22f) * (1f - ramp(t, 0.64f, 1f));
                if (sip == 0f) return null;
                return new Pose(f * -0.06f * sip, 0.10f * sip, 0.08f * sip,
                        -8f * sip, -4f * sip, -4f * sip);
            }
            default: {
                return null;
            }
        }
    }

    // ── tiny easing helpers ─────────────────────────────────────────────────
    private static float ramp(float t, float a, float b) {
        if (b <= a) return t >= b ? 1f : 0f;
        float v = (t - a) / (b - a);
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float window(float t, float a, float b) {
        return ramp(t, a, (a + b) * 0.5f) * (1f - ramp(t, (a + b) * 0.5f, b));
    }

    private static float shake(float x, float freq, float decay) {
        return (float) (Math.sin(x * freq) * Math.exp(-x * decay));
    }
}
