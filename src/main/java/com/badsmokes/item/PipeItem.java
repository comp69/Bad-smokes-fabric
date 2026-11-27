package com.badsmokes.item;

import com.badsmokes.component.ModComponents;
import com.badsmokes.effect.ModEffects;
import com.badsmokes.habit.Habit;
import com.badsmokes.habit.ModAdvancements;
import com.badsmokes.net.ModPackets;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Tobacco pipe. Three states:
 *
 *   empty  ── use with Dried / Fire-Cured Tobacco in the off hand ──> packed
 *   packed ── hold it in the off hand and use a lighter / matches ──> lit
 *   lit    ── use to take a slow puff (8 puffs, 10 with fire-cured) ──> empty
 *
 * It reuses the cigarette holder's data components and animation (it is
 * drawn with the holder's geometry), so the hands, mouth and smoke all work
 * without a new rig. Every bowl smoked costs one durability.
 */
public class PipeItem extends Item {

    public static final int PUFFS = 8;
    public static final int PUFFS_FINE = 10;
    private static final int SMOKE_DURATION = 60;   // == the holder (exhale timing)
    private static final int COOLDOWN = 35;

    public PipeItem(Properties properties) {
        super(properties);
    }

    public static boolean isPacked(ItemStack s) {
        return s.getOrDefault(ModComponents.HOLDER_LOADED, false);
    }

    public static boolean isLit(ItemStack s) {
        return isPacked(s) && s.getOrDefault(ModComponents.PIPE_LIT, false);
    }

    /** Lights a packed pipe (called by lighters and matches). */
    public static void light(ItemStack pipe) {
        pipe.set(ModComponents.PIPE_LIT, true);
        setLook(pipe, 2);
    }

    private static void setLook(ItemStack pipe, int state) {
        if (state == 0) {
            pipe.remove(DataComponents.CUSTOM_MODEL_DATA);
        } else {
            pipe.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(
                    List.of((float) state), List.of(), List.of(), List.of()));
        }
    }

    @Override
    public boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand,
                                                  ItemStack oldStack, ItemStack newStack) {
        return false;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack pipe = player.getItemInHand(hand);

        // ── Lit: puff ─────────────────────────────────────────────────────────
        if (isLit(pipe)) {
            if (player.getCooldowns().isOnCooldown(pipe)) return InteractionResult.FAIL;
            int puffs = pipe.getOrDefault(ModComponents.PUFFS_LEFT, PUFFS);
            if (puffs <= 0) return InteractionResult.FAIL;

            ModPackets.sendAction(player, hand, ModPackets.Action.HOLDER_SMOKE, false);

            if (!level.isClientSide()) {
                boolean fine = pipe.getOrDefault(ModComponents.PIPE_FINE, false);
                puffs--;
                pipe.set(ModComponents.PUFFS_LEFT, puffs);
                pipe.set(ModComponents.IS_SMOKING, true);
                pipe.set(ModComponents.SMOKE_TICKS, SMOKE_DURATION);

                level.playSound(null, player.blockPosition(), SoundEvents.FIRE_AMBIENT,
                        SoundSource.PLAYERS, 0.35f, 1.5f);
                player.addEffect(new MobEffectInstance(ModEffects.SMOKERS_CALM,
                        Habit.duration(player, 400), 0, false, true, true));
                player.addEffect(new MobEffectInstance(ModEffects.NICOTINE_BUZZ,
                        Habit.duration(player, 200), fine ? 1 : 0, false, true, true));
                Habit.onPuff(player, 2.5f);

                if (puffs <= 0) {
                    pipe.set(ModComponents.HOLDER_LOADED, false);
                    pipe.set(ModComponents.PIPE_LIT, false);
                    pipe.remove(ModComponents.PIPE_FINE);
                    setLook(pipe, 0);
                    level.playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH,
                            SoundSource.PLAYERS, 0.2f, 1.3f);
                    Habit.onFinished(player);
                    ModAdvancements.award(player, "pipe_dream");
                    pipe.hurtAndBreak(1, player, hand == InteractionHand.MAIN_HAND
                            ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
                }
            }
            player.getCooldowns().addCooldown(pipe, COOLDOWN);
            return InteractionResult.SUCCESS;
        }

        // ── Packed but not lit: explain ──────────────────────────────────────
        if (isPacked(pipe)) {
            if (!level.isClientSide()) {
                player.sendOverlayMessage(Component.translatable("message.badsmokes.pipe.light")
                        .withStyle(ChatFormatting.GRAY));
            }
            return InteractionResult.FAIL;
        }

        // ── Empty: pack it from the other hand ───────────────────────────────
        InteractionHand otherHand = hand == InteractionHand.MAIN_HAND
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack other = player.getItemInHand(otherHand);
        boolean fine = other.is(ModItems.FIRE_CURED_TOBACCO);
        if (fine || other.is(ModItems.DRIED_TOBACCO)) {
            ModPackets.sendAction(player, hand, ModPackets.Action.HOLDER_LOAD, false);
            if (!level.isClientSide()) {
                other.consume(1, player);
                pipe.set(ModComponents.HOLDER_LOADED, true);
                pipe.set(ModComponents.PIPE_LIT, false);
                pipe.set(ModComponents.PIPE_FINE, fine);
                pipe.set(ModComponents.PUFFS_LEFT, fine ? PUFFS_FINE : PUFFS);
                pipe.set(ModComponents.IS_SMOKING, false);
                pipe.set(ModComponents.SMOKE_TICKS, 0);
                setLook(pipe, 1);
                level.playSound(null, player.blockPosition(), SoundEvents.BUNDLE_INSERT,
                        SoundSource.PLAYERS, 0.6f, 0.8f);
            }
            return InteractionResult.SUCCESS;
        }

        if (!level.isClientSide()) {
            player.sendOverlayMessage(Component.translatable("message.badsmokes.pipe.pack")
                    .withStyle(ChatFormatting.GRAY));
        }
        return InteractionResult.PASS;
    }
}
