package com.badsmokes.item;

import com.badsmokes.BadSmokes;
import com.badsmokes.component.ModComponents;
import com.badsmokes.effect.ModEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Base class for every lit smokable. All puff logic lives here; the concrete
 * variants (cigarette / premium / cigar / cuban) just provide different values.
 *
 * State is stored in data components (not NBT) and synced to clients.
 */
public class LitSmokeItem extends Item {

    private final boolean cigar;
    private final int maxPuffs;
    private final int smokeDuration;
    private final int puffCooldown;

    public LitSmokeItem(Properties properties, boolean cigar, int maxPuffs,
                        int smokeDuration, int puffCooldown) {
        super(properties);
        this.cigar = cigar;
        this.maxPuffs = maxPuffs;
        this.smokeDuration = smokeDuration;
        this.puffCooldown = puffCooldown;
    }

    public boolean isCigar() { return cigar; }
    public int maxPuffs() { return maxPuffs; }
    public int smokeDuration() { return smokeDuration; }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        // Frozen while being stubbed out
        if (stack.getOrDefault(ModComponents.STUB_TICKS, 0) > 0) {
            return InteractionResult.FAIL;
        }

        int puffsLeft = getPuffs(stack);
        if (puffsLeft <= 0) return InteractionResult.FAIL;

        // Cooldown
        long lastPuff = stack.getOrDefault(ModComponents.LAST_PUFF, -10000L);
        if (!level.isClientSide() && (level.getGameTime() - lastPuff) < puffCooldown) {
            return InteractionResult.FAIL;
        }

        if (!level.isClientSide()) {
            ServerLevel server = (ServerLevel) level;

            puffsLeft--;
            stack.set(ModComponents.PUFFS_LEFT, puffsLeft);
            stack.set(ModComponents.IS_SMOKING, true);
            stack.set(ModComponents.SMOKE_TICKS, smokeDuration);
            stack.set(ModComponents.LAST_PUFF, level.getGameTime());

            // Burn the item model down: stage = how many puffs are gone.
            // 26.x CustomModelData holds four lists (floats, booleans, strings, ints).
            int stage = Math.max(0, Math.min(3, maxPuffs - puffsLeft));
            stack.set(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA,
                    new net.minecraft.world.item.component.CustomModelData(
                            java.util.List.of((float) stage),
                            java.util.List.of(),
                            java.util.List.of(),
                            java.util.List.of()));

            // Inhale sound
            level.playSound(null, player.blockPosition(), SoundEvents.FIRE_AMBIENT,
                    SoundSource.PLAYERS, 0.45f, cigar ? 1.3f : 1.9f);

            // Small inhale particles
            Vec3 look = player.getLookAngle();
            Vec3 mouth = player.getEyePosition(1.0f).add(look.scale(0.5));
            server.sendParticles(ParticleTypes.SMOKE, mouth.x, mouth.y - 0.05, mouth.z,
                    cigar ? 6 : 3, 0.08, 0.03, 0.08, 0.005);

            // Effects
            int totalPuffs = maxPuffs - puffsLeft;
            player.addEffect(new MobEffectInstance(ModEffects.NICOTINE_BUZZ,
                    180 + totalPuffs * 30, cigar ? 1 : 0, false, true, true));
            if (cigar) {
                player.addEffect(new MobEffectInstance(ModEffects.SMOKERS_CALM,
                        300 + totalPuffs * 30, 0, false, true, true));
            }

            // Slight saturation nibble, flavours the "buzz"
            player.getFoodData().setSaturation(
                    Math.min(player.getFoodData().getSaturationLevel() + 0.5f, 20f));

            // Last puff: mark spent. The animation will finish, then the item
            // is removed by SmokingTickHandler.
            if (puffsLeft <= 0) {
                stack.set(ModComponents.SPENT, true);
            }

            // Tell nearby clients (and this one) about the puff so the
            // arm animation + smoke can play identically everywhere
            com.badsmokes.net.ModPackets.sendPuff(player, hand == InteractionHand.OFF_HAND, cigar, puffsLeft);
        }

        return InteractionResult.SUCCESS;
    }

    // ── static helpers ────────────────────────────────────────────────────────

    public static int getPuffs(ItemStack stack) {
        return stack.getOrDefault(ModComponents.PUFFS_LEFT, 0);
    }

    public static boolean isSmoking(ItemStack stack) {
        return stack.getOrDefault(ModComponents.IS_SMOKING, false)
                && stack.getOrDefault(ModComponents.SMOKE_TICKS, 0) > 0;
    }

    /** 1.0 fresh -> 0.3 nearly gone. Drives the shrinking visual. */
    public static float puffScale(ItemStack stack, int maxPuffs) {
        int left = stack.getOrDefault(ModComponents.PUFFS_LEFT, maxPuffs);
        return 0.3f + 0.7f * (left / (float) maxPuffs);
    }
}
