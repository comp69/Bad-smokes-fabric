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
 * Applies the smoking arm pose.
 *
 * Values below are ported 1:1 from the 1.16.5 CigaretteMod's
 * PlayerModelMixin so third-person poses are pixel/degree identical to the
 * original: ARM_RAISE_ANGLE, ARM_INWARD_ANGLE, ARM_LIFT_ANGLE, BODY_ROTATE,
 * HEAD_TILT_X, HEAD_TILT_Y, the inhale/hold wobble constants, the support-arm
 * lerp factor (0.3), and all six gesture curves (Lighter/Matches/Pack
 * Draw/Ashtray/Holder/Holder Smoke) including their exact tick durations.
 *
 * ROBUSTNESS: Mojang has shuffled this method between "setupAnim" and
 * "setupAngles" across recent versions, so we inject BOTH with require = 0.
 * Exactly one resolves; the other is silently skipped.
 */
@Mixin(PlayerModel.class)
public abstract class PlayerModelSmokeMixin {

    // ── Smoking-cycle arm pose (== old PlayerModelMixin) ───────────────────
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

        // ── One-shot action gestures take priority over the smoking cycle ──
        if (d.action != SmokingAnimState.Action.NONE) {
            applyGesture(model, d.action, SmokingAnimState.actionProgress(d, 1f), d.rightHand);
            syncOverlays(model);
            return;
        }

        final float t = SmokingAnimState.armProgress(d, 1f);
        if (t <= 0.001f) return;

        final boolean isRight = d.rightHand;
        final float eased = t * t * (3f - 2f * t);

        // Small breathing wobble once at the mouth (matches old exactly)
        float wobble = 1f;
        if (d.phase == SmokingAnimState.PHASE_INHALE) {
            wobble = 1f + Mth.sin(d.phaseTick * 0.30f) * 0.02f;
        } else if (d.phase == SmokingAnimState.PHASE_HOLD) {
            wobble = 1f + Mth.sin(d.phaseTick * 0.15f) * 0.01f;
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

    /**
     * Third-person arms for the one-shot gestures. Ported 1:1 from old
     * PlayerModelMixin#cigarettemod$actionArms.
     */
    private void applyGesture(PlayerModel model, SmokingAnimState.Action a, float t, boolean right) {
        // Old code: actLeft = side==LEFT, af = actLeft?-1:1, sf = -af.
        // Our "right" flag is the acting hand's side; af below is identical
        // to old's af (mirror for the acting arm), sf identical to old's sf.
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
                actZ = (float) Math.toRadians(22) * press * af;
                supX = (float) Math.toRadians(-34) * press + grind * press;
                supZ = ((float) Math.toRadians(-30) * press + grind * 0.6f) * -sf;
                headX = 0.18f * press;
            }
            case HOLDER_SMOKE -> {
                float raise = ramp(t, 0f, 0.30f);
                float away = ramp(t, 0.74f, 1f);
                float hold = raise - away;
                float poise = window(t, 0.66f, 0.98f);
                actX = (float) Math.toRadians(-96) * hold;
                actZ = ((float) Math.toRadians(30) * hold
                     - (float) Math.toRadians(10) * poise) * af;
                supX = (float) Math.toRadians(-8) * hold;
                supZ = (float) Math.toRadians(-6) * hold * -sf;
                headX = 0.09f * hold;
            }
            case HOLDER_LOAD -> {
                float bring = ramp(t, 0f, 0.32f);
                float away = ramp(t, 0.7f, 1f);
                float base = bring * (1f - away);
                float admire = window(t, 0.62f, 0.95f);
                actX = (float) Math.toRadians(-84) * base
                     + (float) Math.toRadians(-6) * admire;
                actZ = (float) Math.toRadians(30) * base * af;
                supX = (float) Math.toRadians(-84) * base;
                supZ = (float) Math.toRadians(-30) * base * -sf;
                headX = 0.12f * base;
            }
            default -> { return; }
        }

        act.xRot += actX;
        act.zRot += actZ;
        sup.xRot += supX;
        sup.zRot += supZ;

        model.head.xRot += headX;
        model.hat.xRot = model.head.xRot;
        model.hat.yRot = model.head.yRot;
        model.hat.zRot = model.head.zRot;
    }

    private void syncOverlays(PlayerModel model) {
        model.rightSleeve.xRot = model.rightArm.xRot;
        model.rightSleeve.yRot = model.rightArm.yRot;
        model.rightSleeve.zRot = model.rightArm.zRot;
        model.leftSleeve.xRot = model.leftArm.xRot;
        model.leftSleeve.yRot = model.leftArm.yRot;
        model.leftSleeve.zRot = model.leftArm.zRot;
    }

    private static float ramp(float t, float a, float b) {
        if (t <= a) return 0;
        if (t >= b) return 1;
        float x = (t - a) / (b - a);
        return 1 - (float) Math.pow(1 - x, 3);
    }

    private static float window(float t, float a, float b) {
        if (t < a || t > b) return 0;
        return Mth.sin((t - a) / (b - a) * (float) Math.PI);
    }

    private static float shake(float t, float freq, float decay) {
        return Mth.sin(t * freq) * (float) Math.exp(-decay * t);
    }
}