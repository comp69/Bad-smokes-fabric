package com.badsmokes.client.mixin;

import com.badsmokes.client.anim.VillagerSmokeAccess;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A smoking villager's puff: on the draw the crossed arms come up a little
 * (steadying the cigar) and the head dips into it; on the exhale the chin
 * tips up and back to blow the smoke out.
 */
@Mixin(VillagerModel.class)
public abstract class VillagerModelSmokeMixin {

    @Shadow @Final private net.minecraft.client.model.geom.ModelPart head;
    @Shadow @Final private net.minecraft.client.model.geom.ModelPart arms;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;)V",
            at = @At("TAIL"))
    private void badsmokes$puff(VillagerRenderState state, CallbackInfo ci) {
        VillagerSmokeAccess s = (VillagerSmokeAccess) (Object) state;
        if (s.badsmokes$smoke() == 0) return;
        float draw = s.badsmokes$draw();
        float exhale = s.badsmokes$exhale();
        head.xRot += 0.16f * draw - 0.30f * exhale;
        head.zRot += 0.05f * exhale;
        arms.xRot += -0.42f * draw;
        arms.y += -0.6f * draw;
        arms.z += -0.4f * draw;
    }
}
