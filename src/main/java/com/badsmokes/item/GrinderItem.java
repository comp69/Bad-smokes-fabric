package com.badsmokes.item;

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
 * Herb grinder: grinder in the main hand, Dried Cannabis in the off hand,
 * right-click. Both hands twist the grinder a few turns and one dried bud
 * comes out as two Ground Cannabis, ready for the rolling table.
 */
public class GrinderItem extends Item {

    /** Length of the GRIND gesture in ticks (FpRig). */
    public static final int GRIND_TICKS = 34;

    public GrinderItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        ItemStack off = player.getOffhandItem();
        if (!off.is(ModItems.DRIED_CANNABIS)) {
            if (!level.isClientSide()) {
                player.sendOverlayMessage(Component.translatable("message.badsmokes.grinder.hold_bud")
                        .withStyle(ChatFormatting.GRAY));
            }
            return InteractionResult.FAIL;
        }
        if (player.getCooldowns().isOnCooldown(player.getMainHandItem())) return InteractionResult.FAIL;
        if (level.isClientSide()) return InteractionResult.CONSUME;

        ServerPlayer sp = (ServerPlayer) player;
        player.getCooldowns().addCooldown(player.getMainHandItem(), GRIND_TICKS + 2);
        ModPackets.sendAction(player, hand, ModPackets.Action.GRIND, false);
        for (int i = 0; i < 3; i++) {
            ServerTasks.later(6 + i * 8, () -> {
                if (sp.isRemoved()) return;
                sp.level().playSound(null, sp.blockPosition(), SoundEvents.GRINDSTONE_USE,
                        SoundSource.PLAYERS, 0.25f, 1.9f + sp.getRandom().nextFloat() * 0.1f);
            });
        }
        ServerTasks.later(GRIND_TICKS - 4, () -> finish(sp));
        return InteractionResult.CONSUME;
    }

    private static void finish(ServerPlayer player) {
        if (player.isRemoved()) return;
        ItemStack off = player.getOffhandItem();
        ItemStack grinder = player.getMainHandItem();
        if (!off.is(ModItems.DRIED_CANNABIS) || !(grinder.getItem() instanceof GrinderItem)) return;
        off.shrink(1);
        ItemStack out = new ItemStack(ModItems.GROUND_CANNABIS, 2);
        if (!player.getInventory().add(out)) player.drop(out, false, net.minecraft.util.Prediction.SERVER_ONLY);
        grinder.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
        ServerLevel level = player.level();
        Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.5)).add(0, -0.4, 0);
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, ModItems.GROUND_CANNABIS),
                at.x, at.y, at.z, 6, 0.05, 0.02, 0.05, 0.03);
        level.playSound(null, player.blockPosition(), SoundEvents.AZALEA_LEAVES_BREAK, SoundSource.PLAYERS, 0.5f, 1.4f);
    }
}
