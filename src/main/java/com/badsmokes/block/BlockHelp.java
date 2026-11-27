package com.badsmokes.block;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/** Small shared bits for the workstation blocks. */
final class BlockHelp {

    private BlockHelp() {}

    /** Straight into the inventory, or popped on top of the block if full. */
    static void give(Player player, Level level, BlockPos pos, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (!player.getInventory().add(stack)) {
            Block.popResource(level, pos.above(), stack);
        }
    }

    /** Grey action-bar hint (server side only). */
    static void hint(Player player, String key, Object... args) {
        if (!player.level().isClientSide()) {
            player.sendOverlayMessage(Component.translatable("message.badsmokes." + key, args)
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    static int pct(int step, int steps) {
        return Math.round(100f * step / steps);
    }
}
