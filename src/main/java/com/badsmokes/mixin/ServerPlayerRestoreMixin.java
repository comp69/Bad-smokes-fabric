package com.badsmokes.mixin;

import com.badsmokes.tutorial.PlayerProgressAccess;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Carries guide progress and the smoking habit over to the new player
 * object on respawn / returning from the End. (restoreFrom lives on
 * ServerPlayer, not Player, so it needs its own mixin.)
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerRestoreMixin {

    @Inject(method = "restoreFrom", at = @At("TAIL"))
    private void badsmokes$copyOnRespawn(ServerPlayer from, boolean keepAll, CallbackInfo ci) {
        PlayerProgressAccess now = (PlayerProgressAccess) this;
        PlayerProgressAccess old = (PlayerProgressAccess) from;
        now.badsmokes$setProgress(old.badsmokes$getProgress());
        now.badsmokes$setTolerance(old.badsmokes$getTolerance());
        now.badsmokes$setLastSmoke(old.badsmokes$getLastSmoke());
    }
}
