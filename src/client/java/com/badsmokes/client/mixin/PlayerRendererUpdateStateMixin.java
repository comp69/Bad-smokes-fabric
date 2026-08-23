package com.badsmokes.client.mixin;

import com.badsmokes.client.anim.SmokingRenderStateAccess;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stamps the acting player's UUID onto the render state so the model mixin
 * can pick the correct pose for that specific player.
 *
 * EntityRenderer#extractRenderState(Entity, EntityRenderState, float) is
 * called once per entity per frame — average cost of our check is two
 * instanceofs.
 */
@Mixin(EntityRenderer.class)
public abstract class PlayerRendererUpdateStateMixin {

    @Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
    private void badsmokes$stampUuid(Entity entity, EntityRenderState state,
                                     float tickDelta, CallbackInfo ci) {
        if (!(entity instanceof AbstractClientPlayer player)) return;
        if (!(state instanceof AvatarRenderState)) return;

        ((SmokingRenderStateAccess) state).badsmokes$setPlayerUuid(player.getUUID());
    }
}
