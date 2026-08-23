package com.badsmokes.item;

import com.badsmokes.net.ModPackets;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Lighters and matches share lighting logic but differ in flavour:
 *   LIGHTER / GOLD  — reusable, costs durability (more for cigars)
 *   MATCHES         — single use, can fail, gesture differs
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
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }

        ItemStack main = player.getMainHandItem();
        ItemStack off  = player.getOffhandItem();

        LitSmokeItem lit = ModItems.litFor(off.getItem());
        boolean cigar = lit != null && lit.isCigar();

        // Play the gesture on both sides for instant feedback
        ModPackets.sendAction(player, hand,
                type == Type.MATCHES
                        ? ModPackets.Action.MATCHES
                        : ModPackets.Action.LIGHTER,
                cigar);

        if (lit == null) {
            // Nothing to light — just flick/spark
            if (!level.isClientSide()) {
                level.playSound(null, player.blockPosition(),
                        SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS,
                        0.55f, 1.15f);
                Vec3 pos = player.position().add(player.getLookAngle().scale(0.5)).add(0, 1.2, 0);
                ((ServerLevel) level).sendParticles(ParticleTypes.FLAME,
                        pos.x, pos.y, pos.z, 1, 0, 0.02, 0, 0.01);
                if (type == Type.MATCHES && player.getRandom().nextFloat() < 0.25f) {
                    main.shrink(1);
                }
            }
            return InteractionResult.SUCCESS;
        }

        // Matches can fail to light — the flame goes out before it catches
        if (type == Type.MATCHES && !level.isClientSide()
                && player.getRandom().nextFloat() < 0.20f) {
            main.shrink(1);
            level.playSound(null, player.blockPosition(),
                    SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.3f, 1.5f);
            return InteractionResult.FAIL;
        }

        if (!level.isClientSide()) {
            // Replace the unlit item with its lit twin
            ItemStack litStack = ModItems.newLit(lit);
            off.shrink(1);
            if (off.isEmpty()) {
                player.setItemInHand(InteractionHand.OFF_HAND, litStack);
            } else if (!player.getInventory().add(litStack)) {
                player.drop(litStack, false);
            }

            // Cost
            if (type == Type.MATCHES) {
                main.shrink(1);
            } else {
                int cost = lit.isCigar() ? (type == Type.GOLD ? 2 : 3) : 1;
                main.hurtAndBreak(cost, player,
                        net.minecraft.world.entity.EquipmentSlot.MAINHAND);
            }

            level.playSound(null, player.blockPosition(),
                    SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, 0.7f, 1.0f);

            Vec3 pos = player.position().add(player.getLookAngle().scale(0.4)).add(0, 1.1, 0);
            ((ServerLevel) level).sendParticles(ParticleTypes.FLAME,
                    pos.x, pos.y, pos.z, 2, 0.04, 0.04, 0.04, 0.01);
        }

        return InteractionResult.SUCCESS;
    }
}
