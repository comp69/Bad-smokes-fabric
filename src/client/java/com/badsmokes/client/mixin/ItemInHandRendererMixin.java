package com.badsmokes.client.mixin;

import com.badsmokes.client.anim.FpRig;
import com.badsmokes.client.anim.GestureRig;
import com.badsmokes.client.anim.SmokingAnimState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * First-person hands.
 *
 * Three layers, applied right after vanilla's applyItemArmTransform (the
 * only point in the deferred 26.x pipeline where a pose change still
 * reaches the submitted item):
 *
 *   1. One-shot gestures (lighter, matches, pack, ashtray, holder) from
 *      {@link FpRig}, which SOLVES the two hands against each other: the
 *      flame is put on the cigarette's foot, the foot into the ashtray's
 *      dish, the dropped cigarette onto the other palm.
 *   2. The smoking cycle (hand to the lips and back) - the tuned 1.16.5
 *      pose, driven by the continuous per-frame pose.
 *   3. Idle life: micro-sway, resting breath, ash flick.
 *
 * Supporting hooks:
 *   - HEAD: draw a bare catching arm for the pack (vanilla never draws an
 *     empty off hand) or hide a butt that has been left in the ashtray.
 *   - renderItem arg: show the UNLIT item until the flame actually catches,
 *     and once the ember is crushed out in the ashtray.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {

    // ── Smoking-cycle pose (1.16.5 SmokingFirstPersonRenderer, 26.1.2 tuned)
    // HEIGHT DIAL history on your setup: 0.42 too low, 0.60 too high, 0.51
    // still over the head -> 0.16 sits at mouth height.
    private static final float MOVE_X    = FpRig.MOVE_X;
    private static final float MOVE_Y    = FpRig.MOVE_Y;
    private static final float MOVE_Z    = FpRig.MOVE_Z;
    private static final float PITCH_DEG = FpRig.PITCH_DEG;
    private static final float ROLL_DEG  = FpRig.ROLL_DEG;

    // Screen-plane spin per item. The cigar used to need 90 here because its
    // sprite is diagonal; the cigar MODELS now carry that correction, so a
    // cigar is held exactly like a cigarette and this is 0.
    private static final float CIGAR_FP_EXTRA_ROLL_DEG  = 0f;
    private static final float HOLDER_FP_EXTRA_ROLL_DEG = 0f;

    // ── Motion flavour dials ──────────────────────────────────────────────
    private static final float DRAW_Z          = 0.018f;
    private static final float DRAW_Y          = 0.004f;
    private static final float DRAW_PITCH_DEG  = -3.0f;
    private static final float BREATH_Y        = 0.010f;
    private static final float EXHALE_OUT_X    = 0.030f;
    private static final float EXHALE_DOWN_Y   = 0.012f;
    private static final float SWAY_X          = 0.0045f;
    private static final float SWAY_Y          = 0.0035f;
    private static final float SWAY_ROLL_DEG   = 0.9f;
    private static final float BREATHE_Y       = 0.0030f;
    private static final float FLICK_Y         = 0.014f;
    private static final float FLICK_PITCH_DEG = 5.0f;
    private static final float FLICK_ROLL_DEG  = 3.0f;

    private static final String BADSMOKES$ARM_TRANSFORM =
            "Lnet/minecraft/client/renderer/ItemInHandRenderer;applyItemArmTransform"
            + "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/HumanoidArm;F)V";
    private static final String BADSMOKES$RENDER_ITEM =
            "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem"
            + "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;"
            + "Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V";

    @Shadow private float mainHandHeight;
    @Shadow private float oMainHandHeight;
    @Shadow private float offHandHeight;
    @Shadow private float oOffHandHeight;

    @Shadow
    protected abstract void renderPlayerArm(PoseStack poseStack, SubmitNodeCollector collector,
                                            int light, float equippedProgress, float swingProgress,
                                            HumanoidArm arm);

    // NOTE: no field initializer here - Mixin does not reliably run
    // initializers of @Unique fields, which left this null (crash on first
    // gesture). Created lazily in badsmokes$frame() instead.
    @Unique private FpRig.Frame badsmokes$frame;

    @Unique
    private FpRig.Frame badsmokes$frame() {
        if (badsmokes$frame == null) badsmokes$frame = new FpRig.Frame();
        return badsmokes$frame;
    }
    @Unique private ItemStack badsmokes$swapTo = null;
    @Unique private static boolean badsmokes$logged = false;

    // ═══════════════════════════════════════════════════════════════════════
    //  HEAD: bare catching arm / hidden butt
    // ═══════════════════════════════════════════════════════════════════════
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void badsmokes$head(AbstractClientPlayer player, float partialTicks, float pitch,
                                InteractionHand hand, float swingProgress, ItemStack stack,
                                float equipProgress, PoseStack poseStack,
                                SubmitNodeCollector collector, int light, CallbackInfo ci) {
        badsmokes$swapTo = null;
        SmokingAnimState.Data d = SmokingAnimState.get(player.getUUID());
        if (d == null) return;

        // A butt being stubbed out stays hidden until the server removes it
        if (!stack.isEmpty() && stack.getOrDefault(
                com.badsmokes.component.ModComponents.STUB_TICKS, 0) > 0
                && d.action != SmokingAnimState.Action.ASHTRAY
                && d.action != SmokingAnimState.Action.STUB_TRAY
                && d.action != SmokingAnimState.Action.FLICK) {
            ci.cancel();
            return;
        }

        float pt = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        if (!badsmokes$gesture(player, d, hand, equipProgress, pt)) return;
        FpRig.Frame f = badsmokes$frame();
        if (hand == GestureRig.actingHand(d)) {
            // the butt has left the fingers
            if (f.actHidden) {
                ci.cancel();
                return;
            }
            // empty acting hand (rolling, taking, coughing...): bare arm on the gesture
            if (f.actBareArm && stack.isEmpty()) {
                int side = GestureRig.side(player, hand);
                poseStack.pushPose();
                poseStack.mulPose(new Matrix4f(f.act));
                renderPlayerArm(poseStack, collector, light, 0f, 0f,
                        side > 0 ? HumanoidArm.RIGHT : HumanoidArm.LEFT);
                poseStack.popPose();
                ci.cancel();
            }
            return;
        }

        if (f.supHidden) {
            ci.cancel();
        } else if (f.supBareArm && stack.isEmpty()) {
            int side = GestureRig.side(player, hand);
            poseStack.pushPose();
            poseStack.mulPose(new Matrix4f(f.sup));
            renderPlayerArm(poseStack, collector, light, 0f, 0f,
                    side > 0 ? HumanoidArm.RIGHT : HumanoidArm.LEFT);
            poseStack.popPose();
            ci.cancel();
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  After applyItemArmTransform: the actual poses
    // ═══════════════════════════════════════════════════════════════════════
    @Inject(method = "renderArmWithItem",
            at = @At(value = "INVOKE", target = BADSMOKES$ARM_TRANSFORM, shift = At.Shift.AFTER),
            require = 0)
    private void badsmokes$pose(AbstractClientPlayer player, float partialTicks, float pitch,
                                InteractionHand hand, float swingProgress, ItemStack stack,
                                float equipProgress, PoseStack poseStack,
                                SubmitNodeCollector collector, int light, CallbackInfo ci) {
        if (!badsmokes$logged) {
            badsmokes$logged = true;
            com.badsmokes.BadSmokes.LOGGER.info("[Bad Smokes] first person pose hook ACTIVE");
        }
        badsmokes$apply(player, hand, stack, equipProgress, poseStack, collector, light);
    }

    /** Swap in the unlit look while the gesture says so. */
    @ModifyArg(method = "renderArmWithItem",
            at = @At(value = "INVOKE", target = BADSMOKES$RENDER_ITEM), index = 1, require = 0)
    private ItemStack badsmokes$swapStack(ItemStack stack) {
        ItemStack swap = badsmokes$swapTo;
        badsmokes$swapTo = null;
        return swap != null ? swap : stack;
    }

    @Unique
    private boolean badsmokes$gesture(AbstractClientPlayer player, SmokingAnimState.Data d,
                                      InteractionHand hand, float thisEquip, float pt) {
        if (d.action == SmokingAnimState.Action.NONE) return false;
        InteractionHand act = GestureRig.actingHand(d);
        float otherEquip = 1f - (hand == InteractionHand.MAIN_HAND
                ? Mth.lerp(pt, oOffHandHeight, offHandHeight)
                : Mth.lerp(pt, oMainHandHeight, mainHandHeight));
        float aEq = hand == act ? thisEquip : otherEquip;
        float sEq = hand == act ? otherEquip : thisEquip;
        return GestureRig.evaluate(player, d, pt, aEq, sEq, badsmokes$frame());
    }

    @Unique
    private void badsmokes$apply(AbstractClientPlayer player, InteractionHand hand, ItemStack stack,
                                 float equipProgress, PoseStack poseStack,
                                 SubmitNodeCollector collector, int light) {
        SmokingAnimState.Data d = SmokingAnimState.get(player.getUUID());
        if (d == null) return;

        Minecraft mc = Minecraft.getInstance();
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        int side = GestureRig.side(player, hand);
        float f = side;

        // ── 1. Gestures ──────────────────────────────────────────────────
        if (badsmokes$gesture(player, d, hand, equipProgress, pt)) {
            FpRig.Frame g = badsmokes$frame();
            if (hand == GestureRig.actingHand(d)) {
                if (g.propOn) badsmokes$prop(player, d, side, equipProgress, g, poseStack, collector, light);
                poseStack.mulPose(new Matrix4f(g.act));
                if (!g.actLit) badsmokes$swapTo = GestureRig.unlitLook(stack);
            } else {
                poseStack.mulPose(new Matrix4f(g.sup));
                if (!g.supLit) badsmokes$swapTo = GestureRig.unlitLook(stack);
            }
            return;
        }

        // ── 2/3. Smoking cycle + idle (continuous per-frame pose) ────────
        SmokingAnimState.Pose p = SmokingAnimState.pose(d, pt);
        final float r = p.reach;
        if (d.lastStack.isEmpty() || (r <= 0.002f && p.hold <= 0.002f)) return;

        // Only touch the hand that actually holds the animated stack
        ItemStack off  = player.getOffhandItem();
        ItemStack main = player.getMainHandItem();
        boolean inOffhand;
        boolean matched = true;
        if (!off.isEmpty() && off.getItem() == d.lastStack.getItem()) {
            inOffhand = true;
        } else if (!main.isEmpty() && main.getItem() == d.lastStack.getItem()) {
            inOffhand = false;
        } else {
            matched = false;
            inOffhand = hand == InteractionHand.OFF_HAND; // fell out: still finish the glide
        }
        if ((hand == InteractionHand.OFF_HAND) != inOffhand) return;

        float live = p.hold * (1f - p.gesture) * (1f - 0.55f * r);
        float swX = (SWAY_X * p.swayX) * live;
        float swY = (SWAY_Y * p.swayY + BREATHE_Y * p.breathe) * live;
        float swRoll = SWAY_ROLL_DEG * p.swayRoll * live;

        if (r > 0.002f) {
            final float dx = MOVE_X * f * r + EXHALE_OUT_X * f * p.exhale;
            final float dy = MOVE_Y * r + DRAW_Y * p.draw + BREATH_Y * p.breath
                    - EXHALE_DOWN_Y * p.exhale;
            final float dz = MOVE_Z * r + DRAW_Z * p.draw;
            final float rotPitch = PITCH_DEG * r + DRAW_PITCH_DEG * p.draw;
            final float rotRoll  = ROLL_DEG * f * r;

            boolean holder = com.badsmokes.item.ModItems.isHolderLike(d.lastStack);
            float extraRoll = holder ? HOLDER_FP_EXTRA_ROLL_DEG
                            : d.cigar ? CIGAR_FP_EXTRA_ROLL_DEG : 0f;

            poseStack.translate(dx + swX * f, dy + swY, dz);
            if (extraRoll != 0f) poseStack.mulPose(Axis.ZP.rotationDegrees(extraRoll * f * r));
            poseStack.mulPose(Axis.XP.rotationDegrees(rotPitch));
            poseStack.mulPose(Axis.ZP.rotationDegrees(rotRoll + swRoll * f));
            return;
        }

        if (matched && (live > 0.0005f || p.flick != 0f)) {
            poseStack.translate(swX * f, swY - FLICK_Y * p.flick, 0f);
            poseStack.mulPose(Axis.XP.rotationDegrees(FLICK_PITCH_DEG * p.flick));
            poseStack.mulPose(Axis.ZP.rotationDegrees((swRoll + FLICK_ROLL_DEG * p.flick) * f));
        }
    }

    /**
     * Draw the gesture's loose item (the butt left in the ashtray, the
     * cigarette falling out of the pack). The rig gives it in view space; the
     * stack here sits at base(side, equip), so undo that first.
     */
    @Unique
    private void badsmokes$prop(AbstractClientPlayer player, SmokingAnimState.Data d, int side,
                                float equip, FpRig.Frame g, PoseStack poseStack,
                                SubmitNodeCollector collector, int light) {
        Minecraft mc = Minecraft.getInstance();
        ItemStack prop;
        if (d.action == SmokingAnimState.Action.ASHTRAY) {
            ItemStack held = player.getItemInHand(GestureRig.other(GestureRig.actingHand(d)));
            prop = GestureRig.unlitLook(held.isEmpty() ? new ItemStack(
                    com.badsmokes.item.ModItems.LIT_CIGARETTE) : held.copy());
        } else if (d.action == SmokingAnimState.Action.CUT) {
            // the cut-off cap: a tiny bit of the cigar
            prop = new ItemStack(d.actionFlag ? com.badsmokes.item.ModItems.CUBAN_CIGAR
                    : com.badsmokes.item.ModItems.CIGAR);
        } else {
            prop = new ItemStack(com.badsmokes.item.ModItems.CIGARETTE);
        }
        Matrix4f rel = FpRig.base(side, equip).invert().mul(g.prop).translate(0.5f, 0.5f, 0.5f);

        poseStack.pushPose();
        poseStack.mulPose(rel);
        ItemStackRenderState state = new ItemStackRenderState();
        mc.getItemModelResolver().updateForTopItem(state, prop, ItemDisplayContext.NONE,
                mc.level, player, 0);
        state.submit(poseStack, collector, light, OverlayTexture.NO_OVERLAY, 0);
        poseStack.popPose();
    }
}
