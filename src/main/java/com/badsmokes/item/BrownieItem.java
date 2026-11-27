package com.badsmokes.item;

import com.badsmokes.effect.ModEffects;
import com.badsmokes.util.ServerTasks;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Edible: nothing happens for a while... then it hits, harder and longer
 * than a joint.
 */
public class BrownieItem extends Item {

    private static final int KICK_IN = 240;   // 12 s

    public BrownieItem(Properties properties) {
        super(properties);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!level.isClientSide() && entity instanceof ServerPlayer sp) {
            ServerTasks.later(KICK_IN, () -> {
                if (sp.isRemoved() || sp.isDeadOrDying()) return;
                MobEffectInstance cur = sp.getEffect(ModEffects.HIGH);
                int amp = cur == null ? 1 : Math.min(2, cur.getAmplifier() + 1);
                int dur = Math.round(4800 * com.badsmokes.config.BadSmokesConfig.get().effectStrength);
                sp.addEffect(new MobEffectInstance(ModEffects.HIGH, dur, amp, false, true, true));
                sp.sendOverlayMessage(Component.translatable("message.badsmokes.high.brownie")
                        .withStyle(ChatFormatting.GREEN));
                com.badsmokes.habit.ModAdvancements.award(sp, "good_vibes");
            });
        }
        return super.finishUsingItem(stack, level, entity);
    }
}
