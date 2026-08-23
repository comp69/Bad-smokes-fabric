package com.badsmokes.item;

import com.badsmokes.component.ModComponents;
import com.badsmokes.effect.ModEffects;
import com.badsmokes.net.ModPackets;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * A classy cigarette holder. Load a cigarette in, then take elegant sips.
 * Holder puffs are slower and cooler — 6 puffs from one cigarette.
 */
public class CigaretteHolderItem extends Item {

    private static final int HOLDER_PUFFS = 6;
    private static final int SMOKE_DURATION = 60;
    private static final int COOLDOWN = 25;

    public CigaretteHolderItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack holder = player.getItemInHand(hand);
        boolean loaded = holder.getOrDefault(ModComponents.HOLDER_LOADED, false);

        // ── Loaded: take an elegant sip ───────────────────────────────────────
        if (loaded) {
            int puffs = holder.getOrDefault(ModComponents.PUFFS_LEFT, HOLDER_PUFFS);
            if (puffs <= 0) {
                return InteractionResult.FAIL;
            }

            long last = holder.getOrDefault(ModComponents.LAST_PUFF, -10000L);
            if (!level.isClientSide() && (level.getGameTime() - last) < COOLDOWN) {
                return InteractionResult.FAIL;
            }

            ModPackets.sendAction(player, hand, ModPackets.Action.HOLDER_SMOKE, false);

            if (!level.isClientSide()) {
                puffs--;
                holder.set(ModComponents.PUFFS_LEFT, puffs);
                holder.set(ModComponents.LAST_PUFF, level.getGameTime());
                holder.set(ModComponents.IS_SMOKING, true);
                holder.set(ModComponents.SMOKE_TICKS, SMOKE_DURATION);

                level.playSound(null, player.blockPosition(),
                        SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 0.3f, 2.0f);
                player.addEffect(new MobEffectInstance(ModEffects.NICOTINE_BUZZ,
                        220, 0, false, true, true));

                if (puffs <= 0) {
                    holder.set(ModComponents.HOLDER_LOADED, false);
                    level.playSound(null, player.blockPosition(),
                            SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.2f, 1.5f);
                }

                // Gentle durability wear on actual puffing
                holder.hurtAndBreak(1, player,
                        hand == InteractionHand.MAIN_HAND
                                ? net.minecraft.world.entity.EquipmentSlot.MAINHAND
                                : net.minecraft.world.entity.EquipmentSlot.OFFHAND);
            }

            return InteractionResult.SUCCESS;
        }

        // ── Empty: try to load a cigarette from the off hand ──────────────────
        ItemStack offhand = player.getOffhandItem();
        if (offhand.is(ModItems.CIGARETTE) || offhand.is(ModItems.PREMIUM_CIGARETTE)) {
            ModPackets.sendAction(player, hand, ModPackets.Action.HOLDER_LOAD, false);

            if (!level.isClientSide()) {
                offhand.shrink(1);
                holder.set(ModComponents.HOLDER_LOADED, true);
                holder.set(ModComponents.PUFFS_LEFT, HOLDER_PUFFS);
                level.playSound(null, player.blockPosition(),
                        SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS,
                        0.5f, 1.2f);
            }
            return InteractionResult.SUCCESS;
        }

        return InteractionResult.PASS;
    }
}
