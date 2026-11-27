package com.badsmokes.item;

import com.badsmokes.net.ModPackets;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Lighters and matches share lighting logic but differ in flavour.
 * Behavior is a 1:1 port of the 1.16.5 LighterItem / MatchesItem:
 *
 *   LIGHTER / GOLD (reusable, durability cost depends on what you light):
 *     cigarette / premium ........ 1 durability
 *     cigar ...................... 2 durability
 *     cuban ...................... 3 durability
 *     empty flick: FLINTANDSTEEL_USE 0.6/1.2 + FLAME x1
 *     light      : FLINTANDSTEEL_USE 0.7/1.0 + FLAME x3 + SMOKE x2
 *
 *   MATCHES (single use):
 *     empty flick: 30% fizzle (WOOL_BREAK 0.3/1.5, consume, FAIL)
 *                  else FLINTANDSTEEL_USE 0.5/1.2 + FLAME x1, consume
 *     light      : 20% fizzle (same)
 *                  else consume, FLINTANDSTEEL_USE 0.6/1.1 + FLAME x2
 *
 * The fresh lit stack always goes into the off hand if the stub emptied it,
 * otherwise into the inventory (or dropped) — exactly like 1.16.5.
 */
public class IgniterItem extends Item {

    public enum Type { LIGHTER, GOLD, MATCHES }

    private final Type type;

    public IgniterItem(Properties properties, Type type) {
        super(properties);
        this.type = type;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        // 1.16.5: lighter in main hand only
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }

        ItemStack main = player.getMainHandItem();
        ItemStack off  = player.getOffhandItem();

        LitSmokeItem lit = ModItems.litFor(off.getItem());

        // A cigar with its cap still on won't draw: cut it first
        if (ModItems.needsCut(off)) {
            if (!level.isClientSide()) {
                player.sendOverlayMessage(net.minecraft.network.chat.Component
                        .translatable("message.badsmokes.cutter.needs_cut")
                        .withStyle(net.minecraft.ChatFormatting.GRAY));
            }
            return InteractionResult.FAIL;
        }

        // Packed pipe in the off hand: light the bowl
        if (lit == null && off.getItem() instanceof PipeItem
                && PipeItem.isPacked(off) && !PipeItem.isLit(off)) {
            ModPackets.sendAction(player, hand,
                    type == Type.MATCHES ? ModPackets.Action.MATCHES : ModPackets.Action.LIGHTER,
                    false);
            if (!level.isClientSide()) {
                if (type == Type.MATCHES && player.getRandom().nextFloat() < 0.2f) {
                    level.playSound(null, player.blockPosition(),
                            SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.3f, 1.5f);
                    main.shrink(1);
                    return InteractionResult.FAIL;
                }
                PipeItem.light(off);
                if (type == Type.MATCHES) {
                    main.shrink(1);
                } else {
                    main.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
                }
                level.playSound(null, player.blockPosition(),
                        SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, 0.6f, 0.9f);
            }
            return InteractionResult.CONSUME;
        }

        // Gesture (fabric-port extra, cosmetic only)
        if (lit != null) {
            ModPackets.sendAction(player, hand,
                    type == Type.MATCHES
                            ? ModPackets.Action.MATCHES
                            : ModPackets.Action.LIGHTER,
                    lit.isCigar());
        }

        if (lit == null) {
            // Just flick the lighter / strike a match (visual/audio only)
            if (!level.isClientSide()) {
                if (type == Type.MATCHES) {
                    // 1.16.5: 30% chance to fail
                    if (player.getRandom().nextFloat() < 0.3f) {
                        level.playSound(null, player.blockPosition(),
                                SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.3f, 1.5f);
                        main.shrink(1);
                        return InteractionResult.FAIL;
                    }
                    level.playSound(null, player.blockPosition(),
                            SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, 0.5f, 1.2f);
                    Vec3 pos = player.position()
                            .add(player.getLookAngle().scale(0.5)).add(0, 1.2, 0);
                    ((ServerLevel) level).sendParticles(ParticleTypes.FLAME,
                            pos.x, pos.y, pos.z, 1, 0, 0.01, 0, 0.005);
                    main.shrink(1);
                } else {
                    level.playSound(null, player.blockPosition(),
                            SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, 0.6f, 1.2f);
                    Vec3 pos = player.position()
                            .add(player.getLookAngle().scale(0.5)).add(0, 1.2, 0);
                    ((ServerLevel) level).sendParticles(ParticleTypes.FLAME,
                            pos.x, pos.y, pos.z, 1, 0, 0.02, 0, 0.01);
                }
            }
            return InteractionResult.SUCCESS;
        }

        // 1.16.5: 20% chance for a match to fail while lighting
        if (type == Type.MATCHES && !level.isClientSide()
                && player.getRandom().nextFloat() < 0.2f) {
            level.playSound(null, player.blockPosition(),
                    SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.3f, 1.5f);
            main.shrink(1);
            return InteractionResult.FAIL;
        }

        if (!level.isClientSide()) {
            // Light the item
            ItemStack litStack = ModItems.newLit(lit);
            off.shrink(1);
            if (off.isEmpty()) {
                player.setItemInHand(InteractionHand.OFF_HAND, litStack);
            } else if (!player.getInventory().add(litStack)) {
                player.drop(litStack, false, net.minecraft.util.Prediction.SERVER_ONLY);
            }

            // Cost
            if (type == Type.MATCHES) {
                main.shrink(1);
            } else {
                int durabilityUse = durabilityCost(off, lit);
                main.hurtAndBreak(durabilityUse, player, EquipmentSlot.MAINHAND);
            }

            // Strike/flick sound now; the flare + smoke are spawned by every
            // client when the flame actually reaches the tip in the gesture
            // (GestureEffects), instead of at a fixed spot on click.
            level.playSound(null, player.blockPosition(),
                    SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS,
                    type == Type.MATCHES ? 0.6f : 0.7f, type == Type.MATCHES ? 1.1f : 1.0f);
        }

        // CONSUME = no vanilla arm swing; the lighting gesture owns the hand
        return InteractionResult.CONSUME;
    }

    /** 1.16.5 LighterItem durability cost: cig 1 / premium 1 / cigar 2 / cuban 3. */
    private int durabilityCost(ItemStack offhandBeforeShrink, LitSmokeItem lit) {
        if (offhandBeforeShrink.is(ModItems.CUBAN_CIGAR)) return 3;
        if (lit.isCigar()) return 2;
        return 1;
    }
}
