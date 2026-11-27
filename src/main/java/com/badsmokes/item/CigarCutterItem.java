package com.badsmokes.item;

import com.badsmokes.component.ModComponents;
import com.badsmokes.net.ModPackets;
import com.badsmokes.util.ServerTasks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
 * Guillotine cigar cutter. A cigar won't draw (or light) until its cap is
 * cut off:
 *
 *   cutter in the main hand, cigar in the off hand, right-click
 *     -> both hands come together, the blades snap shut on the head of the
 *        cigar, the cap drops off. The cut cigar stays in your off hand
 *        ready to light; any others in the stack go back in your pocket.
 */
public class CigarCutterItem extends Item {

    /** Ticks into the CUT gesture when the blades close (FpRig SNIP_AT). */
    public static final int SNIP_TICK = 15;

    public CigarCutterItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        ItemStack off = player.getOffhandItem();
        if (!ModItems.needsCut(off)) {
            if (!level.isClientSide()) {
                boolean cut = off.is(ModItems.CIGAR) || off.is(ModItems.CUBAN_CIGAR);
                player.sendOverlayMessage(Component.translatable(cut
                        ? "message.badsmokes.cutter.already" : "message.badsmokes.cutter.hold_cigar")
                        .withStyle(ChatFormatting.GRAY));
            }
            return InteractionResult.FAIL;
        }
        if (player.getCooldowns().isOnCooldown(player.getMainHandItem())) return InteractionResult.FAIL;
        if (level.isClientSide()) return InteractionResult.CONSUME;

        ServerPlayer sp = (ServerPlayer) player;
        player.getCooldowns().addCooldown(player.getMainHandItem(), 30);
        ModPackets.sendAction(player, hand, ModPackets.Action.CUT, off.is(ModItems.CUBAN_CIGAR));
        level.playSound(null, player.blockPosition(), SoundEvents.IRON_TRAPDOOR_OPEN,
                SoundSource.PLAYERS, 0.25f, 2.0f);
        ServerTasks.later(SNIP_TICK, () -> snip(sp));
        // CONSUME: no vanilla swing, the cut gesture owns both hands
        return InteractionResult.CONSUME;
    }

    private static void snip(ServerPlayer player) {
        if (player.isRemoved()) return;
        ItemStack off = player.getOffhandItem();
        ItemStack cutter = player.getMainHandItem();
        if (!ModItems.needsCut(off) || !(cutter.getItem() instanceof CigarCutterItem)) return;

        ItemStack one = off.copyWithCount(1);
        one.set(ModComponents.CUT, true);
        ItemStack rest = off.copyWithCount(off.getCount() - 1);
        player.setItemInHand(InteractionHand.OFF_HAND, one);
        if (!rest.isEmpty() && !player.getInventory().add(rest)) player.drop(rest, false, net.minecraft.util.Prediction.SERVER_ONLY);
        cutter.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);

        ServerLevel level = player.level();
        level.playSound(null, player.blockPosition(), SoundEvents.SHEARS_SNIP, SoundSource.PLAYERS, 0.8f, 1.5f);
        Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.45)).add(0, -0.35, 0);
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, one.getItem()), at.x, at.y, at.z,
                4, 0.03, 0.02, 0.03, 0.02);
        com.badsmokes.habit.ModAdvancements.award(player, "clean_cut");
    }
}
