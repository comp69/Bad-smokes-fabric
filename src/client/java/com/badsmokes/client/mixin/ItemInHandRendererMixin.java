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
 * First-person smoking + gestures — a 1:1 port of the Forge 1.16.5 feel.
 *
 *   Smoking cycle: anticipation dip -> rise with overshoot -> wrist lag ->
 *                  breathing bob, micro-tremor, mouse-inertia sway.
 *   Gestures: lighter flick / match strike / pack tap / ashtray grind /
 *             holder load / holder smoke — same curves as Forge's
 *             ActionFirstPersonRenderer, both hands moving together.
 *
 * We inject one shared transform at the head of vanilla's renderArmWithItem
 * and let vanilla draw the arm and item afterwards. One transform = welded
 * together, nothing to learn from Mojang's item/skin pipeline.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {

    // Smoking-cycle constants (Forge parity)
    private static final float MOVE_X = -0.52f;
    private static final float MOVE_Y =  0.42f;
    private static final float MOVE_Z =  0.24f;
    private static final float PITCH_DEG = -34f;
    private static final float ROLL_DEG  =   6f;

    private static final float ANTICIPATION = 0.06f;
    private static final float OVERSHOOT    = 0.05f;
    private static final float WRIST_LAG    = 0.14f;
    private static final float TREMOR       = 0.0022f;
    private static final float SWAY_GAIN    = 0.035f;

    // Inertia sway state (first person only)
    private float swayX, swayY, lastYaw, lastPitch;
    private boolean swayInit = false;

    @Inject(method = "renderArmWithItem", at = @At("HEAD"), require = 0)
    private void badsmokes$fp(AbstractClientPlayer player,
                              float swingAmount, float equipAmount, InteractionHand hand,
                              float pitch, ItemStack stack, float popTime,
                              PoseStack poseStack, SubmitNodeCollector collector, int light,
                              CallbackInfo ci) {

        SmokingAnimState.Data d = SmokingAnimState.get(player.getUUID());
        if (d == null) return;

        boolean smoking = com.badsmokes.item.LitSmokeItem.isSmoking(stack);
        if (!smoking && d.action == SmokingAnimState.Action.NONE) return;

        float pt = Minecraft.getInstance().getDeltaTracker()
                .getGameTimeDeltaPartialTick(false);

        boolean left = hand == InteractionHand.OFF_HAND
                ? player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT
                : player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
        float f = left ? -1f : 1f;
        float age = player.tickCount + pt;

        // ── Smoking cycle transform (Forge parity) ────────────────────────────
        if (smoking) {
            float raw = clamp01(SmokingAnimState.armProgress(d, pt));

            float e = raw * raw * (3f - 2f * raw);
            float antic = -ANTICIPATION * sin01(raw / 0.22f) * (1f - raw);
            float over  = OVERSHOOT * sin01(raw < 0.6f ? 0f : (raw - 0.6f) / 0.4f);
            float ePos = clamp(e + antic + over, -0.12f, 1.14f);
            float eRot = clamp(e - WRIST_LAG * (1f - e) * e * 4f, 0f, 1f);

            // inertia sway from mouse movement
            float yaw = player.getYRot(), pit = player.getXRot();
            if (!swayInit) { lastYaw = yaw; lastPitch = pit; swayInit = true; }
            float dYaw = wrapDeg(yaw - lastYaw);
            float dPit = pit - lastPitch;
            lastYaw = yaw; lastPitch = pit;
            swayX += (clamp(-dYaw * SWAY_GAIN, -0.09f, 0.09f) - swayX) * 0.18f;
            swayY += (clamp(-dPit * SWAY_GAIN, -0.09f, 0.09f) - swayY) * 0.18f;

            float breath = sin(age * 0.09f) * 0.010f * e;
            float trX = sin(age * 0.83f) * TREMOR * e;
            float trY = cos(age * 0.67f) * TREMOR * e;

            float eZ = 0f, eY = 0f, eP = 0f;
            switch (d.phase) {
                case SmokingAnimState.PHASE_INHALE -> {
                    eZ = 0.016f * sin(d.phaseTick * 0.40f);
                    eP = -2.5f * sin(d.phaseTick * 0.30f);
                }
                case SmokingAnimState.PHASE_HOLD ->
                        eY = 0.005f * sin(d.phaseTick * 0.20f);
                case SmokingAnimState.PHASE_EXHALE -> {
                    float k = d.phaseTick / 20f;
                    float ease = k * k * (3f - 2f * k);
                    eZ = -0.06f * ease;
                    eY = -0.03f * ease;
                    eP = 5f * ease;
                }
            }

            float dx = MOVE_X * f * ePos + swayX * e + trX;
            float dy = MOVE_Y * ePos + eY + breath + trY + swayY * e;
            float dz = MOVE_Z * ePos + eZ;
            float rotP = PITCH_DEG * eRot + eP + sin(age * 0.11f) * 0.8f * e;
            float rotR = ROLL_DEG * f * eRot + 3.5f * over * f;

            poseStack.translate(dx, dy, dz);
            poseStack.mulPose(Axis.XP.rotationDegrees(rotP));
            poseStack.mulPose(Axis.ZP.rotationDegrees(rotR));
            return;
        }

        // ── Gesture poses (Forge ActionFirstPersonRenderer parity) ───────────
        boolean actingLeft = !d.rightHand;
        float ft = d == null ? 0f : SmokingAnimState.actionProgress(d, pt);
        boolean isActingHand = (left == actingLeft);

        Pose p = isActingHand ? actingPose(d.action, ft, actingLeft)
                              : supportPose(d.action, ft, actingLeft);
        if (p == null) return;

        poseStack.translate(p.x, p.y, p.z);
        poseStack.mulPose(Axis.XP.rotationDegrees(p.pitch));
        poseStack.mulPose(Axis.YP.rotationDegrees(p.yaw));
        poseStack.mulPose(Axis.ZP.rotationDegrees(p.roll));
    }

    private static class Pose {
        float x, y, z, pitch, yaw, roll;
        Pose(float x, float y, float z, float pitch, float yaw, float roll) {
            this.x = x; this.y = y; this.z = z;
            this.pitch = pitch; this.yaw = yaw; this.roll = roll;
        }
    }

    private Pose actingPose(SmokingAnimState.Action a, float t, boolean left) {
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
                        -12f * ready - 32f * hold,
                        (-30f * strike + 18f * hold),
                        (16f * strike + 12f * hold + 22f * wob));
            }
            case PACK_DRAW: {
                float raise = ramp(t, 0f, 0.22f) * (1f - ramp(t, 0.78f, 1f));
                float tap = (t > 0.24f && t < 0.58f)
                        ? Math.abs(sin((t - 0.24f) * 18f)) * (1f - (t - 0.24f) / 0.34f) : 0f;
                float pluck = window(t, 0.58f, 0.80f);
                return new Pose(f * -0.18f * raise,
                        0.26f * raise - 0.06f * tap + 0.05f * pluck,
                        0.14f * raise + 0.07f * pluck,
                        -18f * raise - 10f * tap,
                        14f * raise,
                        -52f * raise + 10f * pluck);
            }
            case ASHTRAY: {
                float hold = ramp(t, 0f, 0.20f) * (1f - ramp(t, 0.82f, 1f));
                return new Pose(f * -0.10f * hold, 0.12f * hold, 0.10f * hold,
                        -10f * hold, 0f, 6f * hold);
            }
            case HOLDER_LOAD: {
                float bring = ramp(t, 0f, 0.30f);
                float settle = ramp(t, 0.30f, 0.55f);
                float admire = window(t, 0.62f, 0.95f);
                float drop = ramp(t, 0.88f, 1f);
                float base = bring - drop;
                return new Pose(f * -0.26f * base,
                        0.24f * base + 0.03f * admire,
                        0.20f * base,
                        -22f * base - 8f * admire,
                        16f * base,
                        10f * base - 14f * admire + 4f * settle);
            }
            case HOLDER_SMOKE: {
                float hold = ramp(t, 0f, 0.30f) - ramp(t, 0.74f, 1f);
                float sip = window(t, 0.36f, 0.66f);
                float poise = window(t, 0.66f, 0.98f);
                return new Pose(f * -0.44f * hold,
                        0.34f * hold + 0.010f * sip,
                        0.26f * hold + 0.030f * sip,
                        -34f * hold - 4f * sip,
                        20f * hold,
                        16f * hold - 12f * poise);
            }
            default: { return null; }
        }
    }

    private Pose supportPose(SmokingAnimState.Action a, float t, boolean actingLeft) {
        float f = actingLeft ? 1f : -1f;
        switch (a) {
            case LIGHTER: {
                float hold = ramp(t, 0.06f, 0.34f) - ramp(t, 0.78f, 1f);
                float draw = window(t, 0.44f, 0.74f);
                return new Pose(f * -0.36f * hold,
                        0.31f * hold + 0.008f * draw,
                        0.30f * hold + 0.012f * draw,
                        -30f * hold, 16f * hold, -16f * hold);
            }
            case MATCHES: {
                float hold = ramp(t, 0.26f, 0.48f) - ramp(t, 0.82f, 1f);
                float draw = window(t, 0.52f, 0.80f);
                return new Pose(f * -0.34f * hold,
                        0.31f * hold + 0.008f * draw,
                        0.29f * hold + 0.012f * draw,
                        -30f * hold, 16f * hold, -16f * hold);
            }
            case ASHTRAY: {
                float press = ramp(t, 0.04f, 0.26f) - ramp(t, 0.86f, 1f);
                float squash = window(t, 0.26f, 0.86f);
                float g = (t > 0.28f && t < 0.84f) ? (t - 0.28f) / 0.56f : -1f;
                float gx = 0f, gy = 0f;
                if (g >= 0f) {
                    float ang = g * (float) Math.PI * 4f;
                    float amp = 0.030f * (1f - g * 0.35f);
                    gx = cos(ang) * amp;
                    gy = sin(ang) * amp * 0.45f;
                }
                return new Pose(f * -0.20f * press + gx * press,
                        -0.26f * press - 0.03f * squash + gy * press,
                        0.20f * press,
                        34f * press + 6f * squash,
                        (10f * press), (-18f * press));
            }
            case HOLDER_SMOKE: {
                float rest = ramp(t, 0.05f, 0.30f) * (1f - ramp(t, 0.76f, 1f));
                return new Pose(f * -0.06f * rest, -0.05f * rest, 0.04f * rest,
                        8f * rest, 0f, 6f * rest);
            }
            case HOLDER_LOAD: {
                float bring = ramp(t, 0.05f, 0.34f);
                float push = ramp(t, 0.40f, 0.62f);
                float away = ramp(t, 0.68f, 1f);
                float base = bring * (1f - away);
                return new Pose(f * (-0.24f * base + 0.05f * push * (1f - away)),
                        0.24f * base,
                        0.18f * base + 0.06f * push * (1f - away),
                        -20f * base, 14f * base, -8f * base);
            }
            default: { return null; }
        }
    }

    // ── Curves / math ─────────────────────────────────────────────────────────

    private static float ramp(float t, float a, float b) {
        if (t <= a) return 0; if (t >= b) return 1;
        float x = (t - a) / (b - a);
        return 1f - (float) Math.pow(1f - x, 3);
    }
    private static float window(float t, float a, float b) {
        if (t < a || t > b) return 0;
        return (float) Math.sin((t - a) / (b - a) * Math.PI);
    }
    private static float shake(float t, float freq, float decay) {
        return (float) (Math.sin(t * freq) * Math.exp(-decay * t));
    }
    private static float clamp01(float v) { return v < 0 ? 0 : Math.min(1, v); }
    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : Math.min(hi, v);
    }
    private static float sin01(float v) {
        return (float) Math.sin(clamp01(v) * Math.PI);
    }
    private static float sin(float v) { return (float) Math.sin(v); }
    private static float cos(float v) { return (float) Math.cos(v); }
    private static float wrapDeg(float f) {
        f %= 360f; if (f >= 180f) f -= 360f; if (f < -180f) f += 360f; return f;
    }
}
