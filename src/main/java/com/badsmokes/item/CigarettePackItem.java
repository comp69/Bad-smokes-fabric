package com.badsmokes.item;

import com.badsmokes.net.ModPackets;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Cigarette Pack - Contains 20 cigarettes, right-click to draw one.
 * 1:1 port of the 1.16.5 CigarettePackItem:
 *
 *   - fails (and plays nothing) when the pack is empty
 *   - first draw (damage becomes 1): BOOK_PAGE_TURN 0.5/1.2 "pack open"
 *   - every draw: ARMOR_EQUIP_LEATHER 0.4 / (1.0 + rand * 0.1)
 *   - 10 tick vanilla cooldown to prevent spam
 */
public class CigarettePackItem extends Item {

    public CigarettePackItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        if (stack.getDamageValue() >= stack.getMaxDamage()) {
            // Pack is empty
            return InteractionResult.FAIL;
        }

        // Gesture (fabric-port extra, cosmetic only)
        ModPackets.sendAction(player, hand, ModPackets.Action.PACK_DRAW, false);

        if (!level.isClientSide()) {
            // Draw a cigarette
            ItemStack cigarette = new ItemStack(ModItems.CIGARETTE);
            if (!player.getInventory().add(cigarette)) {
                player.drop(cigarette, false, net.minecraft.util.Prediction.SERVER_ONLY);
            }

            // Damage the pack (reduce cigarettes)
            stack.hurtAndBreak(1, player,
                    hand == InteractionHand.MAIN_HAND
                            ? EquipmentSlot.MAINHAND
                            : EquipmentSlot.OFFHAND);

            if (stack.getDamageValue() == 1) {
                // First draw - open pack sound (== 1.16.5)
                level.playSound(null, player.blockPosition(),
                        SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.5f, 1.2f);
            }
            level.playSound(null, player.blockPosition(),
                    SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS,
                    0.4f, 1.0f + player.getRandom().nextFloat() * 0.1f);
        }

        // Cooldown to prevent spam (== 1.16.5)
        player.getCooldowns().addCooldown(stack, 10);

        // CONSUME = no vanilla arm swing; the draw gesture owns the hand
        return InteractionResult.CONSUME;
    }
}
