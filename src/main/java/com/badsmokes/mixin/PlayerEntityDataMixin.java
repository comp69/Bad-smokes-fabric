package com.badsmokes.mixin;

import com.badsmokes.tutorial.PlayerProgressAccess;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stores tutorial progress directly on the player.
 * 26.x persistence uses ValueOutput/ValueInput instead of CompoundTag.
 */
@Mixin(Player.class)
public abstract class PlayerEntityDataMixin implements PlayerProgressAccess {

    private static final String KEY = "badsmokes:progress";

    @Unique
    private long badsmokes$progressBits = 0L;

    @Override
    public long badsmokes$getProgress() {
        return badsmokes$progressBits;
    }

    @Override
    public void badsmokes$setProgress(long bits) {
        badsmokes$progressBits = bits;
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"), require = 0)
    private void badsmokes$write(ValueOutput output, CallbackInfo ci) {
        output.putLong(KEY, badsmokes$progressBits);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"), require = 0)
    private void badsmokes$read(ValueInput input, CallbackInfo ci) {
        input.getLong(KEY).ifPresent(v -> badsmokes$progressBits = v);
    }

    @Inject(method = "restoreFrom", at = @At("TAIL"), require = 0)
    private void badsmokes$copyOnRespawn(ServerPlayer from, boolean keepAll,
                                          CallbackInfo ci) {
        badsmokes$progressBits = ((PlayerProgressAccess) from).badsmokes$getProgress();
    }
}
