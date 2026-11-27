package com.badsmokes.client.mixin;

import com.badsmokes.client.anim.SmokingAnimState;
import com.badsmokes.client.anim.SmokingRenderStateAccess;
import com.badsmokes.item.LitSmokeItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/**
 * Third-person smoking item — hide the in-fist render AND draw the
 * cigarette/cigar at the mouth, both from the same hook so the item can
 * never end up invisible (previous split between two mixins could hide it
 * without drawing the mouth copy if one hook mismatched).
 *
 * 1:1 port of 1.16.5:
 *   - mixin/HeldItemLayerMixin              (hide the fist item)
 *   - client/SmokingThirdPersonRenderer     (the item travelling hand->mouth)
 *
 * 26.1.2 signature — VERIFIED from your mappings log:
 *   ItemInHandLayer#submitArmWithItem(ArmedEntityRenderState,
 *        ItemStackRenderState, ItemStack, HumanoidArm, PoseStack,
 *        SubmitNodeCollector, int)
 *
 * At this call the pose stack sits at the fist, deep inside the arm/local
 * space transforms. We invert the current composed matrix to get back to
 * view space, then re-anchor to the smoking player — after that we can run
 * the 1.16.5 mouth math (which is entity-relative + yaw/pitch) exactly.
 *
 * Every constant below is copied from SmokingThirdPersonRenderer verbatim.
 */
@Mixin(ItemInHandLayer.class)
public abstract class ItemInHandLayerSmokeMixin {

    // ── Constants (1.16.5 SmokingThirdPersonRenderer exact) ────────────────
    //
    // SPRITE ORIENTATION — one value per item shape. Rotates the sprite in
    // its own plane, so this is the dial to turn if an item is held at the
    // wrong angle in the mouth:
    //
    //     "|"  vertical ................   0
    //     "/"  diagonal up-right .......  45
    //     "-"  horizontal ..............  90
    //     "\"  diagonal down-right ..... 135
    //
    //   If an item comes out end-for-end (lit tip in the mouth) add 180.
    //   If it comes out perpendicular, add or subtract 90.
    //
    // ── THIRD-PERSON sprite roll (independent of first person) ────────────
    //   0 = "|"   45 = "/"   90 = "-"   135 = "\"   (+180 swaps the ends)
    //
    // Cigars: 315 put the LIT end at the lips, so this is 315 - 180 = 135,
    // which keeps the cigar upright but swaps which end meets the mouth.
    private static final float SPRITE_DEG_CIGARETTE = 90f;
    private static final float SPRITE_DEG_CIGAR     = 135f;
    // Cigarette holder: was standing upright "|" at the cigarette's 90;
    // a quarter turn (0) lays it across the mouth like a cigarette.
    private static final float SPRITE_DEG_HOLDER    = 0f;

    /**
     * Fallback end-swap for the cigar, if 135 still shows the lit tip at
     * the lips on your art. Rotating 180 about Z (i.e. 135 <-> 315) swaps
     * ends for most sprites; if your cigar texture is symmetric enough
     * that it doesn't visibly change, set this to true instead — it
     * mirrors the sprite about its own vertical axis, which always swaps
     * the ends. Only one of the two dials should be needed.
     */
    private static final boolean CIGAR_MIRROR_ENDS = false;

    private static final double HEAD_PIVOT_BELOW_EYES = 0.12;
    private static final double LIP_ABOVE_PIVOT       = 0.08;
    private static final double LIP_FORWARD           = 0.20;
    private static final double LIP_SIDE              = 0.05;

    private static final float DROOP_DEG       = 15f;
    private static final float MOUTH_ANGLE_DEG = 12f;
    private static final float AXIS_PUSH       = 0.50f;

    private static final float SCALE_CIGARETTE = 0.34f;
    private static final float SCALE_CIGAR     = 0.42f;

    private static final double HAND_SIDE     = 0.33;
    private static final double HAND_FORWARD  = 0.10;
    private static final double HAND_HEIGHT_R = 0.62;
    private static final double ARC_HEIGHT    = 0.16;

    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void badsmokes$smokeItem(ArmedEntityRenderState state,
                                     ItemStackRenderState itemRenderState,
                                     ItemStack stackInHand, HumanoidArm arm,
                                     PoseStack poseStack, SubmitNodeCollector collector,
                                     int light, CallbackInfo ci) {
        if (!(state instanceof SmokingRenderStateAccess access)) return;
        UUID id = access.badsmokes$getPlayerUuid();
        if (id == null) return;

        SmokingAnimState.Data d = SmokingAnimState.get(id);
        if (d == null) return;

        Minecraft mc = Minecraft.getInstance();
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        // Same effective reach the arm uses (PlayerModelSmokeMixin): the
        // cycle cross-fades out under gestures, so item and arm stay paired.
        SmokingAnimState.Pose pose = SmokingAnimState.pose(d, pt);
        float t = pose.reach * (1f - pose.gesture);

        // ── Hide flags from the render state (no double render, ever) ───────
        boolean shouldHide = t > 0.02f && !d.lastStack.isEmpty()
                && !stackInHand.isEmpty()
                && stackInHand.getItem() == d.lastStack.getItem()
                && ((arm == HumanoidArm.RIGHT && d.rightHand)
                    || (arm == HumanoidArm.LEFT && !d.rightHand));
        if (!shouldHide) return;

        // One call = one both-sided operation: the fist item is hidden AND we
        // draw the mouth copy here, so visibility is never lost.
        ci.cancel();

        final boolean isCigar = d.lastStack.getItem() instanceof LitSmokeItem lit
                && lit.isCigar();
        final boolean isRight = d.rightHand;
        // Pose curves are already eased; don't ease twice.
        final float e = t;

        // ── Angles (captured with the same partial-tick lerp as 1.16.5) ─────
        float headYaw = access.badsmokes$getHeadYaw();
        float bodyYaw = access.badsmokes$getBodyYaw();
        float pitch   = access.badsmokes$getPitch();

        double hR = Math.toRadians(headYaw);
        double bR = Math.toRadians(bodyYaw);
        double pR = Math.toRadians(pitch);

        double sinH = Math.sin(hR), cosH = Math.cos(hR);
        double sinB = Math.sin(bR), cosB = Math.cos(bR);
        double sinP = Math.sin(pR), cosP = Math.cos(pR);

        double sideMul = isRight ? 1.0 : -1.0;
        double eyeH    = access.badsmokes$getEyeHeight();
        double pivotY  = eyeH - HEAD_PIVOT_BELOW_EYES;

        // Mouth, built from head basis vectors (1.16.5 exact)
        double hfX = -sinH * cosP, hfY = -sinP, hfZ = cosH * cosP;
        double hrX = -cosH,        hrZ = -sinH;
        double huX =  sinH * sinP, huY = cosP, huZ = -cosH * sinP;

        double mouthX = hfX * LIP_FORWARD + huX * LIP_ABOVE_PIVOT + hrX * (LIP_SIDE * sideMul);
        double mouthY = pivotY + hfY * LIP_FORWARD + huY * LIP_ABOVE_PIVOT;
        double mouthZ = hfZ * LIP_FORWARD + huZ * LIP_ABOVE_PIVOT + hrZ * (LIP_SIDE * sideMul);

        // Hand, same convention so it never crosses the body
        double bfX = -sinB, bfZ = cosB;
        double brX = -cosB, brZ = -sinB;

        double handX = brX * (HAND_SIDE * sideMul) + bfX * HAND_FORWARD;
        double handZ = brZ * (HAND_SIDE * sideMul) + bfZ * HAND_FORWARD;
        double handY = eyeH * HAND_HEIGHT_R;

        // Arced blend: hand -> mouth
        double px = Mth.lerp(e, (float) handX, (float) mouthX);
        double py = Mth.lerp(e, (float) handY, (float) mouthY);
        double pz = Mth.lerp(e, (float) handZ, (float) mouthZ);
        py += ARC_HEIGHT * Math.sin(Math.PI * e);

        // Draw: filter pressed to the lips. Exhale: eased forward/aside.
        double push = 0.012 * pose.draw + 0.025 * pose.exhale;
        px += hfX * push;
        pz += hfZ * push;

        float scale = (isCigar ? SCALE_CIGAR : SCALE_CIGARETTE)
                * LitSmokeItem.puffScale(d.lastStack);

        // ── Unwind arm-space back to view space, then re-anchor to the
        //    smoking entity (== the entity-local space 1.16.5's math used,
        //    offset to camera-relative coordinates) ─────────────────────────
        Vec3 entityPos = null;
        for (var p : mc.level.players()) {
            if (p.getUUID().equals(id)) {
                entityPos = p.getPosition(pt);
                break;
            }
        }
        if (entityPos == null) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().position();

        poseStack.pushPose();
        poseStack.mulPose(new Matrix4f(poseStack.last().pose()).invert());

        double ox = entityPos.x - cam.x + px;
        double oy = entityPos.y - cam.y + py;
        double oz = entityPos.z - cam.z + pz;
        poseStack.translate(ox, oy, oz);

        float faceYaw = Mth.rotLerp(e, bodyYaw, headYaw);
        poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-faceYaw));
        poseStack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(pitch * e));
        poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(
                (float) (MOUTH_ANGLE_DEG * -sideMul) * e));
        poseStack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(DROOP_DEG * e));

        poseStack.scale(scale, scale, scale);
        poseStack.translate(0.0D, 0.0D, AXIS_PUSH * e);

        // Sprite alignment last in code = applied first to the vertices
        boolean isHolder = com.badsmokes.item.ModItems.isHolderLike(d.lastStack);
        poseStack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(90f));
        poseStack.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(
                isHolder ? SPRITE_DEG_HOLDER
                         : isCigar ? SPRITE_DEG_CIGAR
                         : SPRITE_DEG_CIGARETTE));
        if (isCigar && CIGAR_MIRROR_ENDS) {
            poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180f));
        }

        ItemStackRenderState itemState = new ItemStackRenderState();
        mc.getItemModelResolver().updateForTopItem(itemState, d.lastStack,
                ItemDisplayContext.NONE, mc.level, null, 0);
        itemState.submit(poseStack, collector, light, OverlayTexture.NO_OVERLAY, 0);

        poseStack.popPose();
    }
}
