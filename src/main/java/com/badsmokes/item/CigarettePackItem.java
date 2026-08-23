package com.badsmokes.item;

import com.badsmokes.net.ModPackets;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Holds 20 cigarettes; right-click to draw one out. */
public class CigarettePackItem extends Item {

    public CigarettePackItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        if (stack.getDamageValue() >= stack.getMaxDamage()) {
            return InteractionResult.FAIL;
        }

        ModPackets.sendAction(player, hand, ModPackets.Action.PACK_DRAW, false);

        if (!level.isClientSide()) {
            ItemStack cigarette = new ItemStack(ModItems.CIGARETTE);
            if (!player.getInventory().add(cigarette)) {
                player.drop(cigarette, false);
            }
            stack.hurtAndBreak(1, player,
                    hand == InteractionHand.MAIN_HAND
                            ? net.minecraft.world.entity.EquipmentSlot.MAINHAND
                            : net.minecraft.world.entity.EquipmentSlot.OFFHAND);
            level.playSound(null, player.blockPosition(),
                    SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS,
                    0.4f, 1.0f + player.getRandom().nextFloat() * 0.1f);
        }

        return InteractionResult.SUCCESS;
    }
}
