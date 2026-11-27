package com.badsmokes.client.mixin;

import com.badsmokes.client.anim.VillagerSmokeAccess;
import com.badsmokes.client.anim.VillagerSmoking;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Works out whether (and where in their puff cycle) a villager is smoking. */
@Mixin(VillagerRenderer.class)
public abstract class VillagerRendererSmokeMixin {

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/npc/villager/Villager;"
            + "Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;F)V",
            at = @At("TAIL"))
    private void badsmokes$smoke(Villager villager, VillagerRenderState state, float partial, CallbackInfo ci) {
        VillagerSmoking.extract(villager, (VillagerSmokeAccess) (Object) state, partial);
    }
}
