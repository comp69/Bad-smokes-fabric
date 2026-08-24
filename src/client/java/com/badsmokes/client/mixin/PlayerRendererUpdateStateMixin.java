package com.badsmokes.client.mixin;

import com.badsmokes.client.anim.SmokingAnimState;
import com.badsmokes.client.anim.SmokingRenderStateAccess;
import com.badsmokes.item.LitSmokeItem;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stamps the acting player's UUID onto the render state so the model mixin
 * can pick the correct pose for that specific player.
 *
 * Also fills the display data for the 1.16.5 third-person parity port:
 * which stack travels to the mouth, cigar flag, which fist to hide, and the
 * interpolated rotations the SmokingThirdPersonRenderer math consumes
 * (== MathHelper.rotLerp / MathHelper.lerp in the 1.16.5 renderer).
 *
 * EntityRenderer#extractRenderState(Entity, EntityRenderState, float) is
 * called once per entity per frame.
 */
@Mixin(EntityRenderer.class)
public abstract class PlayerRendererUpdateStateMixin {

    @Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
    private void badsmokes$stampUuid(Entity entity, EntityRenderState state,
                                     float tickDelta, CallbackInfo ci) {
        if (!(entity instanceof AbstractClientPlayer player)) return;
        if (!(state instanceof AvatarRenderState)) return;

        SmokingRenderStateAccess access = (SmokingRenderStateAccess) state;
        access.badsmokes$setPlayerUuid(player.getUUID());

        SmokingAnimState.Data d = SmokingAnimState.get(player.getUUID());
        if (d == null || d.armProgress <= 0.02f || d.lastStack.isEmpty()) {
            access.badsmokes$setMouthStack(ItemStack.EMPTY);
            access.badsmokes$setMouthCigar(false);
            access.badsmokes$setHideHands(false, false);
        } else {
            access.badsmokes$setMouthStack(d.lastStack);

            boolean cigar = d.lastStack.getItem() instanceof LitSmokeItem lit
                    && lit.isCigar();
            access.badsmokes$setMouthCigar(cigar);

            // Which fist holds the animated stack? Same item-type matching the
            // 1.16.5 SmokingFirstPersonRenderer / HandItemHider used.
            ItemStack off  = player.getOffhandItem();
            ItemStack main = player.getMainHandItem();
            boolean inOffhand = !off.isEmpty() && off.getItem() == d.lastStack.getItem();
            boolean inMain    = !main.isEmpty() && main.getItem() == d.lastStack.getItem();

            boolean hideOff  = inOffhand;
            boolean hideMain = !inOffhand && inMain;
            access.badsmokes$setHideHands(
                    convertToRightLeft(player, true, hideMain),
                    convertToRightLeft(player, false, hideOff));
        }

        // == 1.16.5: rotLerp(pt, yHeadRotO, yHeadRot) etc.
        float headYaw = Mth.rotLerp(tickDelta, player.yHeadRotO, player.getYHeadRot());
        float bodyYaw = Mth.rotLerp(tickDelta, player.yBodyRotO, player.yBodyRot);
        float pitch   = Mth.lerp(tickDelta, player.xRotO, player.getXRot());
        access.badsmokes$setRotations(headYaw, bodyYaw, pitch);
        access.badsmokes$setEyeHeight(player.getEyeHeight());
    }

    /** Hand flags are stored per InteractionHand; the render pipeline works
     *  in absolute left/right, so convert through the main arm. */
    private static boolean convertToRightLeft(AbstractClientPlayer player,
                                              boolean mainHand, boolean hide) {
        if (!hide) return false;
        boolean mainIsRight = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
        return mainHand ? mainIsRight : !mainIsRight;
    }
}
