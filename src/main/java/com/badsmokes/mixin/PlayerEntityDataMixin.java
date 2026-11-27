package com.badsmokes.mixin;

import com.badsmokes.tutorial.PlayerProgressAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stores tutorial progress and the smoking habit directly on the player.
 * 26.x persistence uses ValueOutput/ValueInput instead of CompoundTag.
 *
 * (No field initializers: @Unique initializers are not guaranteed to run,
 * and the JVM default 0 is what we want anyway.)
 */
@Mixin(Player.class)
public abstract class PlayerEntityDataMixin implements PlayerProgressAccess {

    private static final String KEY = "badsmokes:progress";
    private static final String KEY_TOLERANCE = "badsmokes:tolerance";
    private static final String KEY_LAST_SMOKE = "badsmokes:last_smoke";

    @Unique private long badsmokes$progressBits;
    @Unique private float badsmokes$tolerance;
    @Unique private long badsmokes$lastSmoke;

    @Override public long badsmokes$getProgress() { return badsmokes$progressBits; }
    @Override public void badsmokes$setProgress(long bits) { badsmokes$progressBits = bits; }

    @Override public float badsmokes$getTolerance() { return badsmokes$tolerance; }
    @Override public void badsmokes$setTolerance(float t) { badsmokes$tolerance = t; }

    @Override public long badsmokes$getLastSmoke() { return badsmokes$lastSmoke; }
    @Override public void badsmokes$setLastSmoke(long t) { badsmokes$lastSmoke = t; }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"), require = 0)
    private void badsmokes$write(ValueOutput output, CallbackInfo ci) {
        output.putLong(KEY, badsmokes$progressBits);
        output.putFloat(KEY_TOLERANCE, badsmokes$tolerance);
        output.putLong(KEY_LAST_SMOKE, badsmokes$lastSmoke);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"), require = 0)
    private void badsmokes$read(ValueInput input, CallbackInfo ci) {
        input.getLong(KEY).ifPresent(v -> badsmokes$progressBits = v);
        badsmokes$tolerance = input.getFloatOr(KEY_TOLERANCE, 0f);
        input.getLong(KEY_LAST_SMOKE).ifPresent(v -> badsmokes$lastSmoke = v);
    }
}
