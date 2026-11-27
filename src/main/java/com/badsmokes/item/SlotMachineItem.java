package com.badsmokes.item;

import com.badsmokes.component.ModComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * The slot machine item. Crafting one cuts a matching key and puts it
 * straight into the crafter's inventory; the machine and its key share a
 * number (LOCK_ID), which also stays with the machine when it is broken
 * and placed again.
 */
public class SlotMachineItem extends BlockItem {

    public SlotMachineItem(Block block, Properties properties) {
        super(block, properties);
    }

    public static int newLockId(RandomSource r) {
        return 1000 + r.nextInt(9000);
    }

    public static void giveKey(Player player, int id) {
        ItemStack key = new ItemStack(ModItems.MACHINE_KEY);
        key.set(ModComponents.LOCK_ID, id);
        if (!player.getInventory().add(key)) player.drop(key, false, net.minecraft.util.Prediction.SERVER_ONLY);
        player.sendOverlayMessage(Component.translatable("message.badsmokes.slot.got_key", id)
                .withStyle(ChatFormatting.GOLD));
    }

    @Override
    public void onCraftedBy(ItemStack stack, Player player) {
        super.onCraftedBy(stack, player);
        if (player.level().isClientSide() || stack.has(ModComponents.LOCK_ID)) return;
        int id = newLockId(player.getRandom());
        stack.set(ModComponents.LOCK_ID, id);
        giveKey(player, id);
    }
}
