package com.badsmokes.mixin;

import com.badsmokes.config.BadSmokesConfig;
import com.badsmokes.habit.ModAdvancements;
import com.badsmokes.item.LitSmokeItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A lit smoke lying on the ground keeps smouldering:
 *   - a thread of smoke rises from it (client)
 *   - water, rain or one minute on the ground puts it out (it is gone)
 *   - lying on / in something flammable (grass, hay, leaves, wool, planks)
 *     it has a small chance every second to start a fire
 */
@Mixin(ItemEntity.class)
public abstract class ItemEntityButtMixin {

    @Inject(method = "tick", at = @At("TAIL"))
    private void badsmokes$smoulder(CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (self.isRemoved()) return;
        if (self.getItem().is(com.badsmokes.item.ModItems.BUTT)) {
            badsmokes$litter(self);
            return;
        }
        if (!(self.getItem().getItem() instanceof LitSmokeItem)) return;
        Level level = self.level();

        if (level.isClientSide()) {
            if (self.tickCount % 5 == 0) {
                level.addParticle(ParticleTypes.SMOKE, self.getX(), self.getY() + 0.15, self.getZ(),
                        0, 0.015, 0);
            }
            return;
        }
        if (self.tickCount % 20 != 0) return;
        ServerLevel sl = (ServerLevel) level;
        BlockPos pos = self.blockPosition();

        if (self.isInWater() || sl.isRainingAt(pos) || self.getAge() > 1200) {
            sl.sendParticles(ParticleTypes.SMOKE, self.getX(), self.getY() + 0.1, self.getZ(),
                    4, 0.05, 0.02, 0.05, 0.01);
            sl.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.2f, 1.8f);
            if (self.isInWater() || !cfgLitter()) {
                self.discard();
            } else {
                // burnt out where it lay: what's left is a butt (-> litter)
                self.setItem(new net.minecraft.world.item.ItemStack(com.badsmokes.item.ModItems.BUTT,
                        self.getItem().getCount()));
            }
            return;
        }

        BadSmokesConfig cfg = BadSmokesConfig.get();
        if (!cfg.buttsStartFires || !self.onGround()) return;
        if (self.getRandom().nextFloat() >= cfg.buttFireChance) return;

        BlockState at = sl.getBlockState(pos);
        BlockState below = sl.getBlockState(pos.below());
        boolean canIgnite;
        if (at.isAir()) {
            canIgnite = below.ignitedByLava() && BaseFireBlock.canBePlacedAt(sl, pos, Direction.UP);
        } else {
            // e.g. short grass: the butt is lying in it
            canIgnite = at.ignitedByLava() && at.canBeReplaced();
        }
        if (!canIgnite) return;

        sl.setBlockAndUpdate(pos, BaseFireBlock.getState(sl, pos));
        self.discard();
        if (self.getOwner() instanceof ServerPlayer owner) {
            ModAdvancements.award(owner, "fire_hazard");
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean cfgLitter() {
        return BadSmokesConfig.get().buttLitter;
    }

    /** A butt that has come to rest on the ground turns into litter. */
    @org.spongepowered.asm.mixin.Unique
    private static void badsmokes$litter(ItemEntity self) {
        Level level = self.level();
        if (level.isClientSide() || !cfgLitter() || !self.onGround() || self.isInWater()) return;
        if (self.getAge() < 30 || self.tickCount % 10 != 0) return;
        BlockPos pos = self.blockPosition();
        int n = self.getItem().getCount();
        while (n > 0 && com.badsmokes.block.ButtLitterBlock.canLitter(level, pos)) {
            com.badsmokes.block.ButtLitterBlock.addButt(level, pos);
            n--;
        }
        if (n <= 0) self.discard();
        else self.getItem().setCount(n);
    }
}
