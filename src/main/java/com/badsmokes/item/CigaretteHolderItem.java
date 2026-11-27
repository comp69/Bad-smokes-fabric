package com.badsmokes.item;

import com.badsmokes.component.ModComponents;
import com.badsmokes.effect.ModEffects;
import com.badsmokes.net.ModPackets;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Cigarette Holder - elegant accessory (1.16.5 CigaretteHolderItem + the
 * Fabric port's animation support).
 *
 *   - load : a cigarette from the OFF hand (regular or premium) is inserted;
 *            holder gains 6 puffs, ARMOR_EQUIP_LEATHER 0.5/1.2
 *   - smoke: FIRE_AMBIENT 0.3/2.0, refined nicotine buzz, 25t cooldown;
 *            unloads with FIRE_EXTINGUISH 0.2/1.5 when the last puff goes
 *
 * FIXES in this pass (the holder had stopped working entirely):
 *   * IS_SMOKING / SMOKE_TICKS are written again on every sip. Without them
 *     the smoking animation never started AND SmokingTickHandler had
 *     nothing to count down.
 *   * The cooldown is only applied on a SUCCESSFUL action, so a failed
 *     click can no longer lock the holder out.
 *   * Loading accepts premium cigarettes as well as regular ones.
 *   * PUFFS_LEFT is only consulted when the holder is actually loaded, so a
 *     creative-spawned holder (no components) loads normally.
 */
public class CigaretteHolderItem extends Item {

    private static final int HOLDER_PUFFS = 6;
    private static final int SMOKE_DURATION = 60;
    private static final int COOLDOWN = 25;

    public CigaretteHolderItem(Properties properties) {
        super(properties);
    }

    /**
     * Same first-puff glitch fix as LitSmokeItem: every sip rewrites the
     * holder's components, and vanilla would treat the changed stack as a
     * new item and play its down-up re-equip bounce. Cancel it.
     */
    @Override
    public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand,
                                                  ItemStack oldStack, ItemStack newStack) {
        return false;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack holder = player.getItemInHand(hand);
        boolean loaded = holder.getOrDefault(ModComponents.HOLDER_LOADED, false);

        // ── Loaded: take an elegant sip ───────────────────────────────────────
        if (loaded) {
            if (player.getCooldowns().isOnCooldown(holder)) {
                return InteractionResult.FAIL;
            }

            int puffs = holder.getOrDefault(ModComponents.PUFFS_LEFT, HOLDER_PUFFS);
            if (puffs <= 0) {
                // Out of puffs but still flagged loaded — clean up and stop.
                if (!level.isClientSide()) {
                    holder.set(ModComponents.HOLDER_LOADED, false);
                }
                return InteractionResult.FAIL;
            }

            ModPackets.sendAction(player, hand, ModPackets.Action.HOLDER_SMOKE, false);

            if (!level.isClientSide()) {
                puffs--;
                holder.set(ModComponents.PUFFS_LEFT, puffs);
                holder.set(ModComponents.LAST_PUFF, level.getGameTime());

                // Drives the smoking animation + the server tick countdown
                holder.set(ModComponents.IS_SMOKING, true);
                holder.set(ModComponents.SMOKE_TICKS, SMOKE_DURATION);

                level.playSound(null, player.blockPosition(),
                        SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 0.3f, 2.0f);
                player.addEffect(new MobEffectInstance(ModEffects.NICOTINE_BUZZ,
                        com.badsmokes.habit.Habit.duration(player, 220), 0, false, true, true));
                com.badsmokes.habit.Habit.onPuff(player, 1.5f);

                if (puffs <= 0) {
                    holder.set(ModComponents.HOLDER_LOADED, false);
                    com.badsmokes.habit.Habit.onFinished(player);
                    level.playSound(null, player.blockPosition(),
                            SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.2f, 1.5f);
                    // Burning through a cigarette wears the holder
                    holder.hurtAndBreak(1, player,
                            hand == InteractionHand.MAIN_HAND
                                    ? EquipmentSlot.MAINHAND
                                    : EquipmentSlot.OFFHAND);
                }
            }

            player.getCooldowns().addCooldown(holder, COOLDOWN);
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
                holder.set(ModComponents.IS_SMOKING, false);
                holder.set(ModComponents.SMOKE_TICKS, 0);
                level.playSound(null, player.blockPosition(),
                        SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS,
                        0.5f, 1.2f);
            }
            return InteractionResult.SUCCESS;
        }

        return InteractionResult.PASS;
    }
}
