package com.badsmokes.client.mixin;

import com.badsmokes.client.anim.SmokingAnimState;
import com.badsmokes.client.anim.SmokingRenderStateAccess;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/**
 * Raises the smoking arm toward the mouth (third person).
 *
 * 1:1 port of the 1.16.5 CigaretteMod mixin/PlayerModelMixin.java:
 *   ARM_RAISE_ANGLE = -110 deg   ("brings the fist up beside the jaw")
 *   ARM_INWARD_ANGLE =  38 deg   ("tuck the elbow in so the hand crosses the lips")
 *   ARM_LIFT_ANGLE  =  -8 deg
 *   BODY_ROTATE     = 0.10
 *   HEAD_TILT_X     = 0.06
 *   HEAD_TILT_Y     = 0.04
 *   support arm     = xRot *= lerp(eased, 1, 0.3)
 *   head tilt       = only when eased > 0.6, smoothstepped remap
 *   wobble          = INHALE 1+sin(phaseTimer*0.30)*0.02
 *                     HOLD   1+sin(phaseTimer*0.15)*0.01
 *
 * The arm that moves comes from Data.rightHand, which the ticker works out
 * once per tick (off-hand smoking moves the off arm, like the 1.16.5 fix).
 *
 * The one-shot gestures (lighter/matches/pack/ashtray/holder) are additive
 * fabric-port extras; 1.16.5 had no equivalent.
 *
 * ROBUSTNESS: Mojang has shuffled this method between "setupAnim" and
 * "setupAngles" across recent versions, so we inject BOTH with require = 0.
 * Exactly one resolves; the other is silently skipped.
 */
@Mixin(PlayerModel.class)
public abstract class PlayerModelSmokeMixin {

    // ── Smoking-cycle arm pose (== 1.16.5 PlayerModelMixin) ────────────────
    private static final float ARM_RAISE_ANGLE  = (float) Math.toRadians(-110f);
    private static final float ARM_INWARD_ANGLE = (float) Math.toRadians(38f);
    private static final float ARM_LIFT_ANGLE   = (float) Math.toRadians(-8f);
    private static final float BODY_ROTATE      = 0.10f;
    private static final float HEAD_TILT_X      = 0.06f;
    private static final float HEAD_TILT_Y      = 0.04f;

    @Inject(method = "setupAnim", at = @At("TAIL"), require = 0)
    private void badsmokes$smokeArmA(AvatarRenderState state, CallbackInfo ci) {
        badsmokes$apply(state);
    }

    @Inject(method = "setupAngles", at = @At("TAIL"), require = 0)
    private void badsmokes$smokeArmB(AvatarRenderState state, CallbackInfo ci) {
        badsmokes$apply(state);
    }

    private void badsmokes$apply(AvatarRenderState state) {
        UUID id = ((SmokingRenderStateAccess) (Object) state).badsmokes$getPlayerUuid();
        if (id == null) return;

        SmokingAnimState.Data d = SmokingAnimState.get(id);
        if (d == null) return;

        PlayerModel model = (PlayerModel) (Object) this;

        // ── One-shot gestures take priority over the cycle (fabric extra) ───
        if (d.action != SmokingAnimState.Action.NONE) {
            applyGesture(model, d.action, SmokingAnimState.actionProgress(d, 1f), d.rightHand);
            syncOverlays(model);
            return;
        }

        // == 1.16.5: if (d == null || d.armProgress <= 0) return;
        final float t = d.armProgress;
        if (t <= 0f) return;

        final boolean isRight = d.rightHand;
        final float eased = t * t * (3f - 2f * t);

        // Small breathing wobble once at the mouth (matches 1.16.5 exactly)
        float wobble = 1f;
        if (d.phase == SmokingAnimState.PHASE_INHALE) {
            wobble = 1f + Mth.sin(d.phaseTimer * 0.30f) * 0.02f;
        } else if (d.phase == SmokingAnimState.PHASE_HOLD) {
            wobble = 1f + Mth.sin(d.phaseTimer * 0.15f) * 0.01f;
        }

        final float raise  = ARM_RAISE_ANGLE  * eased * wobble;
        final float inward = ARM_INWARD_ANGLE * eased;
        final float lift   = ARM_LIFT_ANGLE   * eased;

        if (isRight) {
            model.rightArm.xRot += raise;
            model.rightArm.zRot += inward;
            model.rightArm.yRot += lift;
            model.body.yRot     += BODY_ROTATE * eased;

            model.rightSleeve.xRot = model.rightArm.xRot;
            model.rightSleeve.yRot = model.rightArm.yRot;
            model.rightSleeve.zRot = model.rightArm.zRot;

            model.leftArm.xRot *= Mth.lerp(eased, 1f, 0.3f);
            model.leftSleeve.xRot = model.leftArm.xRot;
        } else {
            model.leftArm.xRot += raise;
            model.leftArm.zRot -= inward;
            model.leftArm.yRot -= lift;
            model.body.yRot    -= BODY_ROTATE * eased;

            model.leftSleeve.xRot = model.leftArm.xRot;
            model.leftSleeve.yRot = model.leftArm.yRot;
            model.leftSleeve.zRot = model.leftArm.zRot;

            model.rightArm.xRot *= Mth.lerp(eased, 1f, 0.3f);
            model.rightSleeve.xRot = model.rightArm.xRot;
        }

        if (eased > 0.6f) {
            float h = (eased - 0.6f) / 0.4f;
            h = h * h * (3f - 2f * h);
            model.head.xRot += HEAD_TILT_X * h;
            model.head.yRot += (isRight ? HEAD_TILT_Y : -HEAD_TILT_Y) * h;
            model.hat.xRot = model.head.xRot;
            model.hat.yRot = model.head.yRot;
            model.hat.zRot = model.head.zRot;
        }
    }

    /** Copy arm rotations to the sleeve overlays (gesture path). */
    private static void syncOverlays(PlayerModel model) {
        model.rightSleeve.xRot = model.rightArm.xRot;
        model.rightSleeve.yRot = model.rightArm.yRot;
        model.rightSleeve.zRot = model.rightArm.zRot;
        model.leftSleeve.xRot  = model.leftArm.xRot;
        model.leftSleeve.yRot  = model.leftArm.yRot;
        model.leftSleeve.zRot  = model.leftArm.zRot;
        model.hat.xRot = model.head.xRot;
        model.hat.yRot = model.head.yRot;
        model.hat.zRot = model.head.zRot;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  One-shot gesture arms (fabric-port extras; NOT part of 1.16.5)
    // ═══════════════════════════════════════════════════════════════════════
    private void applyGesture(PlayerModel model, SmokingAnimState.Action a, float t, boolean right) {
        boolean actLeft = !right;
        float af = actLeft ? -1f : 1f;
        float sf = -af;

        ModelPart act = actLeft ? model.leftArm : model.rightArm;
        ModelPart sup = actLeft ? model.rightArm : model.leftArm;

        float actX = 0, actZ = 0, supX = 0, supZ = 0, headX = 0;

        switch (a) {
            case LIGHTER -> {
                float lift = ramp(t, 0f, 0.3f) * (1f - ramp(t, 0.75f, 1f));
                actX = (float) Math.toRadians(-88) * lift;
                actZ = (float) Math.toRadians(34) * lift * af;
                supX = (float) Math.toRadians(-80) * lift;
                supZ = (float) Math.toRadians(-30) * lift * -sf;
                headX = 0.10f * lift;
            }
            case MATCHES -> {
                float strike = window(t, 0.14f, 0.32f);
                float lift = ramp(t, 0.32f, 0.58f) * (1f - ramp(t, 0.80f, 1f));
                float shakeT = ramp(t, 0.78f, 1f);
                float wob = shake(shakeT * 6f, 3.4f, 1.6f) * shakeT;
                actX = (float) Math.toRadians(-50) * strike
                     + (float) Math.toRadians(-86) * lift;
                actZ = ((float) Math.toRadians(64) * strike
                     + (float) Math.toRadians(30) * lift
                     + (float) Math.toRadians(40) * wob) * af;
                supX = (float) Math.toRadians(-78) * lift;
                supZ = (float) Math.toRadians(-28) * lift * -sf;
                headX = 0.08f * lift;
            }
            case PACK_DRAW -> {
                float raise = ramp(t, 0f, 0.24f) * (1f - ramp(t, 0.76f, 1f));
                float tap = (t > 0.24f && t < 0.58f)
                        ? Math.abs(Mth.sin((t - 0.24f) * 18f)) : 0f;
                actX = (float) Math.toRadians(-72) * raise
                     + (float) Math.toRadians(-8) * tap * raise;
                actZ = (float) Math.toRadians(26) * raise * af;
                supX = (float) Math.toRadians(-58) * raise;
                supZ = (float) Math.toRadians(-22) * raise * -sf;
                headX = 0.06f * raise;
            }
            case ASHTRAY -> {
                float lower = ramp(t, 0.04f, 0.26f);
                float liftOff = ramp(t, 0.86f, 1f);
                float press = lower - liftOff;
                float g = (t > 0.28f && t < 0.84f) ? (t - 0.28f) / 0.56f : -1f;
                float grind = (g >= 0f) ? Mth.cos(g * (float) Math.PI * 4f) * 0.13f : 0f;
                actX = (float) Math.toRadians(-40) * press;
                actZ = ((float) Math.toRadians(22) * press
                     + (float) Math.toRadians(12) * grind) * af;
                supX = (float) Math.toRadians(-35) * press;
                supZ = (float) Math.toRadians(-16) * press * -sf;
                headX = 0.08f * press;
            }
            case HOLDER_LOAD -> {
                float bring = ramp(t, 0f, 0.34f) * (1f - ramp(t, 0.70f, 1f));
                float pinch = window(t, 0.34f, 0.58f);
                actX = (float) Math.toRadians(-58) * bring
                     + (float) Math.toRadians(-10) * pinch;
                actZ = (float) Math.toRadians(24) * bring * af;
                supX = (float) Math.toRadians(-64) * bring;
                supZ = (float) Math.toRadians(-20) * bring * -sf;
                headX = 0.07f * bring;
            }
            case HOLDER_SMOKE -> {
                float sip = ramp(t, 0f, 0.22f) * (1f - ramp(t, 0.64f, 1f));
                float puff = window(t, 0.22f, 0.46f);
                actX = (float) Math.toRadians(-96) * sip;
                actZ = ((float) Math.toRadians(28) * sip
                     + (float) Math.toRadians(-6) * puff) * af;
                supX = (float) Math.toRadians(-18) * sip;
                headX = 0.09f * sip;
            }
            default -> { }
        }

        act.xRot += actX;
        act.zRot += actZ;
        sup.xRot += supX;
        sup.zRot += supZ;
        model.head.xRot += headX;
    }

    // ── tiny easing helpers (shared by gestures) ────────────────────────────
    private static float ramp(float t, float a, float b) {
        if (b <= a) return t >= b ? 1f : 0f;
        return Mth.clamp((t - a) / (b - a), 0f, 1f);
    }

    private static float window(float t, float a, float b) {
        return ramp(t, a, (a + b) * 0.5f) * (1f - ramp(t, (a + b) * 0.5f, b));
    }

    private static float shake(float x, float freq, float decay) {
        return (float) (Math.sin(x * freq) * Math.exp(-x * decay));
    }
}
