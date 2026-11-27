package com.badsmokes.client.mixin;

import com.badsmokes.client.anim.Ease;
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

    // ── Motion flavour (radians) ───────────────────────────────────────────
    private static final float DRAW_RAISE_BOOST = 0.03f;  // arm presses in on the draw
    private static final float HEAD_DRAW_X      = 0.035f; // chin dips into the drag
    private static final float HEAD_BREATH_X    = 0.030f; // lifts as lungs fill
    private static final float HEAD_EXHALE_X    = 0.160f; // chin up to blow
    private static final float HEAD_EXHALE_Y    = 0.070f; // turn away from the hand
    private static final float IDLE_HOLD_X      = -0.30f; // forearm carried forward
    private static final float IDLE_HOLD_Z      =  0.06f; // tucked in a touch
    private static final float IDLE_SWAY_X      =  0.035f;
    private static final float IDLE_SWAY_Z      =  0.020f;
    private static final float FLICK_X          =  0.10f;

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

        // Real partial tick: this used to read raw tick values, so the
        // third-person arm moved at 20 FPS no matter the frame rate.
        float pt = net.minecraft.client.Minecraft.getInstance()
                .getDeltaTracker().getGameTimeDeltaPartialTick(false);
        SmokingAnimState.Pose p = SmokingAnimState.pose(d, pt);

        // ── One-shot gestures (own smooth envelopes) ────────────────────────
        if (d.action != SmokingAnimState.Action.NONE) {
            // The gesture's own hand (main/off), resolved to an arm
            boolean mainRight = state.mainArm != net.minecraft.world.entity.HumanoidArm.LEFT;
            boolean actRight = d.actionMainHand == mainRight;
            d$flag = d.actionFlag;
            applyGesture(model, d.action, SmokingAnimState.actionProgress(d, pt), actRight);
        }

        // The cycle cross-fades out while a gesture owns the arms, instead
        // of being switched off (that switch was a visible snap).
        final float w = 1f - p.gesture;
        final float r = p.reach * w;
        // Relaxed "holding a cigarette" pose, fading out as the hand rises
        final float hw = p.hold * (1f - p.reach) * w;

        if (r <= 0.0005f && hw <= 0.0005f) return;

        final boolean isRight = d.rightHand;
        final float side = isRight ? 1f : -1f;

        final float raise  = ARM_RAISE_ANGLE  * r * (1f + DRAW_RAISE_BOOST * p.draw);
        final float inward = ARM_INWARD_ANGLE * r;
        final float lift   = ARM_LIFT_ANGLE   * r;

        // Idle: forearm carried a little forward, slow sway, ash flick tap
        final float idleX = (IDLE_HOLD_X + IDLE_SWAY_X * p.swayX) * hw
                + FLICK_X * p.flick * p.hold;
        final float idleZ = (IDLE_HOLD_Z + IDLE_SWAY_Z * p.swayRoll) * hw;

        ModelPart act = isRight ? model.rightArm : model.leftArm;
        ModelPart sup = isRight ? model.leftArm : model.rightArm;

        act.xRot += raise + idleX;
        act.zRot += (inward + idleZ) * side;
        act.yRot += lift * side;
        turnBody(model, BODY_ROTATE * r * side);

        // Calm the other arm's walk swing while the hand is up
        sup.xRot *= Mth.lerp(r, 1f, 0.3f);

        // Head: settles toward the hand near the lips, dips into the draw,
        // lifts with full lungs, and on the exhale tips the chin up and
        // turns slightly away from the hand to blow the smoke aside.
        float h = Ease.ramp(r, 0.6f, 1f);
        model.head.xRot += HEAD_TILT_X * h
                + (HEAD_DRAW_X * p.draw - HEAD_BREATH_X * p.breath - HEAD_EXHALE_X * p.exhale) * w;
        model.head.yRot += side * (HEAD_TILT_Y * h - HEAD_EXHALE_Y * p.exhale * w);
    }

    /*
     * SKIN FIX: there used to be a syncOverlays() here that copied the arm
     * and head rotations onto the sleeves and the hat. In 26.1 those overlay
     * layers are CHILD parts of the arm/head, so they already follow them;
     * copying the rotation rotated them a second time and the outer skin
     * layer (sleeves, hat, glasses, hair) twisted away from the body.
     */

    /**
     * Turns the torso and keeps the shoulders attached, the way vanilla's
     * attack swing does (arms are not children of the body, so rotating the
     * body alone opened a gap at the shoulder and showed the inner skin).
     */
    private static void turnBody(PlayerModel model, float dy) {
        if (Math.abs(dy) < 1.0e-5f) return;
        model.body.yRot += dy;
        float by = model.body.yRot;
        model.rightArm.z = Mth.sin(by) * 5f;
        model.rightArm.x = -Mth.cos(by) * 5f;
        model.leftArm.z = -Mth.sin(by) * 5f;
        model.leftArm.x = Mth.cos(by) * 5f;
        model.rightArm.yRot += dy;
        model.leftArm.yRot += dy;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  One-shot gesture arms (fabric-port extras; NOT part of 1.16.5)
    // ═══════════════════════════════════════════════════════════════════════
    /** Flag of the gesture being applied (render thread only). */
    @org.spongepowered.asm.mixin.Unique
    private static boolean d$flag;

    private void applyGesture(PlayerModel model, SmokingAnimState.Action a, float t, boolean right) {
        boolean actLeft = !right;
        float af = actLeft ? -1f : 1f;
        float sf = -af;

        ModelPart act = actLeft ? model.leftArm : model.rightArm;
        ModelPart sup = actLeft ? model.rightArm : model.leftArm;

        float actX = 0, actZ = 0, supX = 0, supZ = 0, headX = 0, bodyY = 0;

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
                float tap = com.badsmokes.client.anim.Ease.bell(t, 0.20f, 0.62f)
                        * (float) Math.pow(Math.sin((t - 0.20f) * 18f), 2);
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
                float grind = grind(t);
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
            case OFFER -> {
                // arm out toward the other person (or the flame)
                float e = ramp(t, 0f, 0.28f) * (1f - ramp(t, 0.72f, 1f));
                float bob = (float) Math.sin(t * Math.PI * 4f) * window(t, 0.25f, 0.75f);
                actX = (float) Math.toRadians(-72) * e + (float) Math.toRadians(3) * bob;
                actZ = (float) Math.toRadians(8) * e * af;
                supX = (float) Math.toRadians(-8) * e;
                headX = 0.06f * e;
                bodyY = 0.12f * e * af;
            }
            case LEAN_IN -> {
                // smoke to the lips, head dips toward the flame, two draws
                float l = ramp(t, 0.02f, 0.30f) * (1f - ramp(t, 0.78f, 1f));
                float draws = window(t, 0.40f, 0.55f) + 0.7f * window(t, 0.55f, 0.70f);
                actX = (float) Math.toRadians(-104) * l + (float) Math.toRadians(-3) * draws;
                actZ = (float) Math.toRadians(36) * l * af;
                headX = 0.20f * l + 0.03f * draws;
            }
            case ROLL -> {
                // both hands on the table rolling it back and forth
                float e = ramp(t, 0f, 0.18f) * (1f - ramp(t, 0.82f, 1f));
                float stroke = (float) Math.sin((t - 0.12f) * Math.PI * 6f) * window(t, 0.10f, 0.90f);
                actX = ((float) Math.toRadians(-52) + (float) Math.toRadians(8) * stroke) * e;
                supX = ((float) Math.toRadians(-52) - (float) Math.toRadians(8) * stroke) * e;
                actZ = (float) Math.toRadians(14) * e * af;
                supZ = (float) Math.toRadians(-14) * e * af;
                headX = 0.32f * e;
            }
            case STUB_TRAY -> {
                // down onto the ashtray, ground out with a few twists
                float press = ramp(t, 0.04f, 0.30f) * (1f - ramp(t, 0.84f, 1f));
                float env = window(t, 0.28f, 0.84f);
                float g = Math.max(0f, Math.min(1f, (t - 0.28f) / 0.56f));
                float twist = (float) Math.sin(g * Math.PI * 4f) * (float) Math.sqrt(env);
                actX = (float) Math.toRadians(-46) * press;
                actZ = ((float) Math.toRadians(16) * press + (float) Math.toRadians(9) * twist) * af;
                supX = (float) Math.toRadians(-10) * press;
                headX = 0.28f * press;
            }
            case HAND_OUT -> {
                // arm held out with the smoke, steady, a slow breathing bob
                float e = ramp(t, 0f, 0.06f) * (1f - ramp(t, 0.95f, 1f));
                float bob = (float) Math.sin(t * Math.PI * 9f);
                actX = (float) Math.toRadians(-74) * e + (float) Math.toRadians(1.5f) * bob * e;
                actZ = (float) Math.toRadians(10) * e * af;
                headX = 0.05f * e;
                bodyY = 0.14f * e * af;
            }
            case PASS_GIVE -> {
                // from held out: a small push as it is taken, then back down
                float e = 1f - ramp(t, 0.30f, 1f);
                float push = d$flag ? window(t, 0f, 0.45f) : 0f;
                actX = (float) Math.toRadians(-74) * e + (float) Math.toRadians(-8) * push;
                actZ = (float) Math.toRadians(10) * e * af;
                bodyY = 0.14f * e * af;
            }
            case TAKE -> {
                // reach, close the hand, bring it in
                float e = ramp(t, 0f, 0.35f) * (1f - ramp(t, 0.55f, 1f));
                float grip = window(t, 0.27f, 0.49f);
                actX = (float) Math.toRadians(-78) * e + (float) Math.toRadians(4) * grip;
                actZ = (float) Math.toRadians(6) * e * af;
                headX = 0.06f * e;
                bodyY = 0.10f * e * af;
            }
            case LIGHT_FOR -> {
                // flame held out at their face, other hand cupped round it
                float e = ramp(t, 0.04f, 0.30f) * (1f - ramp(t, 0.80f, 1f));
                float flick = window(t, 0.12f, 0.26f);
                actX = (float) Math.toRadians(-86) * e + (float) Math.toRadians(-6) * flick;
                actZ = (float) Math.toRadians(14) * e * af;
                supX = (float) Math.toRadians(-80) * e;
                supZ = (float) Math.toRadians(-30) * e * -sf;
                headX = 0.12f * e;
                bodyY = 0.10f * e * af;
            }
            case COUGH -> {
                // fist to the mouth, body jerks forward with each cough
                float e = ramp(t, 0f, 0.16f) * (1f - ramp(t, 0.80f, 1f));
                float jolt = window(t, 0.10f, 0.26f) + window(t, 0.36f, 0.52f) + 0.8f * window(t, 0.62f, 0.78f);
                actX = (float) Math.toRadians(-118) * e + (float) Math.toRadians(-6) * jolt;
                actZ = (float) Math.toRadians(40) * e * af;
                supX = (float) Math.toRadians(-14) * e;
                headX = 0.12f * e + 0.22f * jolt;
            }
            case CUT -> {
                // both hands together in front, head down, SNAP
                float e = ramp(t, 0f, 0.26f) * (1f - ramp(t, 0.78f, 1f));
                float snap = window(t, 0.44f, 0.58f);
                actX = (float) Math.toRadians(-62) * e + (float) Math.toRadians(-6) * snap;
                actZ = ((float) Math.toRadians(26) + (float) Math.toRadians(6) * snap) * e * af;
                supX = (float) Math.toRadians(-60) * e;
                supZ = (float) Math.toRadians(-24) * e * -sf;
                headX = 0.30f * e;
            }
            case VEND -> {
                // reach to the slot / button and push
                float e = ramp(t, 0f, 0.20f) * (1f - ramp(t, 0.75f, 1f));
                float push = d$flag ? window(t, 0.18f, 0.55f)
                        : window(t, 0.14f, 0.40f) + window(t, 0.46f, 0.70f);
                float up = d$flag ? 0f : (1f - ramp(t, 0.40f, 0.50f));
                actX = (float) Math.toRadians(-82 - 14 * up) * e + (float) Math.toRadians(-6) * push;
                actZ = (float) Math.toRadians(8) * e * af;
                headX = -0.04f * up * e;
            }
            case FLICK -> {
                // forearm cocks back, then snaps forward to flick it
                float wind = window(t, 0f, 0.66f);
                float snap = ramp(t, 0.48f, 0.66f) * (1f - ramp(t, 0.72f, 1f));
                actX = (float) Math.toRadians(-40) * wind + (float) Math.toRadians(-38) * snap;
                actZ = (float) Math.toRadians(12) * wind * af;
            }
            case PULL -> {
                // arm up to the lever, then yanked down hard
                float reach = ramp(t, 0f, 0.24f);
                float yank = ramp(t, 0.24f, 0.40f);
                float back = ramp(t, 0.58f, 1f);
                float e = reach * (1f - back);
                actX = ((float) Math.toRadians(-150) + (float) Math.toRadians(95) * yank) * e;
                actZ = (float) Math.toRadians(-14) * e * af;
                headX = -0.10f * e;
                bodyY = -0.10f * e * af;
            }
            case KEY_TURN -> {
                // key into the lock, wrist twists
                float e = ramp(t, 0f, 0.26f) * (1f - ramp(t, 0.72f, 1f));
                float turn = ramp(t, 0.34f, 0.52f) * (1f - ramp(t, 0.66f, 0.80f));
                actX = (float) Math.toRadians(-70) * e;
                actZ = (float) Math.toRadians(10) * e * af;
                headX = 0.10f * e;
                act.yRot += (float) Math.toRadians(40) * turn * af * (d$flag ? -1f : 1f);
            }
            case GRIND -> {
                // both hands on the grinder, twisting
                float e = ramp(t, 0f, 0.18f) * (1f - ramp(t, 0.84f, 1f));
                float twist = (float) Math.sin((t - 0.16f) * Math.PI * 7f) * window(t, 0.14f, 0.86f);
                actX = (float) Math.toRadians(-58) * e;
                actZ = ((float) Math.toRadians(24) + (float) Math.toRadians(10) * twist) * e * af;
                supX = (float) Math.toRadians(-56) * e;
                supZ = ((float) Math.toRadians(-22) + (float) Math.toRadians(-8) * twist) * e * -sf;
                headX = 0.26f * e;
            }
            default -> { }
        }

        act.xRot += actX;
        act.zRot += actZ;
        sup.xRot += supX;
        sup.zRot += supZ;
        model.head.xRot += headX;
        turnBody(model, bodyY);
    }

    // ── tiny easing helpers (shared by gestures) ────────────────────────────
    private static float ramp(float t, float a, float b) {
        return com.badsmokes.client.anim.Ease.ramp(t, a, b);
    }

    private static float window(float t, float a, float b) {
        return com.badsmokes.client.anim.Ease.bell(t, a, b);
    }

    /** Ashtray grind: twisting the stub back and forth, eased in and out. */
    private static float grind(float t) {
        float env = com.badsmokes.client.anim.Ease.bell(t, 0.24f, 0.88f);
        float g = (t - 0.24f) / 0.64f;
        return (float) Math.sin(g * Math.PI * 4f) * 0.13f * (float) Math.sqrt(env);
    }

    private static float shake(float x, float freq, float decay) {
        return (float) (Math.sin(x * freq) * Math.exp(-x * decay));
    }
}
