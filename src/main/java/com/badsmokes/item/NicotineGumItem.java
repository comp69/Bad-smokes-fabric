package com.badsmokes.item;

import com.badsmokes.habit.Habit;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The way out. Chewing a piece clears Nicotine Withdrawal, knocks tolerance
 * down and holds the cravings off for a few minutes, without feeding the
 * habit the way a smoke would.
 */
public class NicotineGumItem extends Item {

    public NicotineGumItem(Properties properties) {
        super(properties);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!level.isClientSide() && entity instanceof Player player) {
            Habit.chewGum(player);
        }
        return super.finishUsingItem(stack, level, entity);
    }
}
