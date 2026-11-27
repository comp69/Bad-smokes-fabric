package com.badsmokes.effect;

import com.badsmokes.BadSmokes;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/**
 * Status effects — 1:1 port of the 1.16.5 CigaretteMod effects package
 * (NicotineBuzzEffect, SmokersEffect, WithdrawalEffect + ModEffects values):
 *
 *   nicotine_buzz        BENEFICIAL 0x8B4513
 *     +0.05 MOVEMENT_SPEED (MULTIPLY_TOTAL)
 *     every 100 ticks: +0.5 saturation (capped at 20)
 *   smokers_calm         BENEFICIAL 0x4A4A4A
 *     (plain marker effect, no tick logic — same as 1.16.5)
 *   nicotine_withdrawal  HARMFUL    0x666666
 *     -0.10 MOVEMENT_SPEED (MULTIPLY_TOTAL)
 *     -1.0  ATTACK_DAMAGE  (ADDITION)
 *     every tick: amplifier >= 2 → 1% chance of 0.5 magic damage
 *     every 200 ticks: causeFoodExhaustion(1.0 * (amplifier + 1))
 */
public class ModEffects {

    // ── Nicotine buzz (1.16.5 NicotineBuzzEffect) ───────────────────────────
    public static class NicotineBuzzEffect extends MobEffect {
        public NicotineBuzzEffect(MobEffectCategory category, int color) {
            super(category, color);
        }

        @Override
        public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
            // Slight hunger saturation restoration
            if (entity instanceof Player player) {
                player.getFoodData().setSaturation(
                        Math.min(player.getFoodData().getSaturationLevel() + 0.5f, 20f));
            }
            return true;
        }

        @Override
        public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
            return duration % 100 == 0;
        }
    }

    // ── Smoker's calm (1.16.5 SmokersEffect) ────────────────────────────────
    public static class SmokersEffect extends MobEffect {
        public SmokersEffect(MobEffectCategory category, int color) {
            super(category, color);
        }

        @Override
        public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
            return false;
        }
    }

    // ── Nicotine withdrawal (1.16.5 WithdrawalEffect) ───────────────────────
    public static class WithdrawalEffect extends MobEffect {
        public WithdrawalEffect(MobEffectCategory category, int color) {
            super(category, color);
        }

        @Override
        public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
            // Occasional minor damage at high amplifier
            if (amplifier >= 2 && entity.getRandom().nextFloat() < 0.01f) {
                entity.hurt(entity.damageSources().magic(), 0.5f);
                // If your mappings renamed server-side damage, use instead:
                // entity.hurtServer(level, entity.damageSources().magic(), 0.5f);
            }

            // Hunger drain
            if (entity instanceof Player player && entity.tickCount % 200 == 0) {
                player.causeFoodExhaustion(1.0f * (amplifier + 1));
            }
            return true;
        }

        @Override
        public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
            return true;
        }
    }

    // ── High (joints, brownies) ─────────────────────────────────────────────
    /**
     * Mellow: a little slower, slowly heals, and gives you the munchies
     * (hunger drains faster). The client adds the colour wash and the
     * random thoughts (HighScreenEffects).
     */
    public static class HighEffect extends MobEffect {
        public HighEffect(MobEffectCategory category, int color) {
            super(category, color);
        }

        @Override
        public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
            if (entity.getHealth() < entity.getMaxHealth()) entity.heal(0.5f);
            if (entity instanceof Player player) {
                player.causeFoodExhaustion(0.6f * (amplifier + 1));
            }
            return true;
        }

        @Override
        public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
            return duration % Math.max(40, 120 - amplifier * 30) == 0;
        }
    }

    // ── Registration (values == 1.16.5 ModEffects) ──────────────────────────
    public static final Holder<MobEffect> NICOTINE_BUZZ = Registry.registerForHolder(
            BuiltInRegistries.MOB_EFFECT,
            Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "nicotine_buzz"),
            new NicotineBuzzEffect(MobEffectCategory.BENEFICIAL, 0x8B4513)
                    .addAttributeModifier(Attributes.MOVEMENT_SPEED,
                            Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "nicotine_buzz_speed"),
                            0.05f, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));

    public static final Holder<MobEffect> SMOKERS_CALM = Registry.registerForHolder(
            BuiltInRegistries.MOB_EFFECT,
            Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "smokers_calm"),
            new SmokersEffect(MobEffectCategory.BENEFICIAL, 0x4A4A4A));

    public static final Holder<MobEffect> NICOTINE_WITHDRAWAL = Registry.registerForHolder(
            BuiltInRegistries.MOB_EFFECT,
            Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "nicotine_withdrawal"),
            new WithdrawalEffect(MobEffectCategory.HARMFUL, 0x666666)
                    .addAttributeModifier(Attributes.MOVEMENT_SPEED,
                            Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "nicotine_withdrawal_speed"),
                            -0.1f, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)
                    .addAttributeModifier(Attributes.ATTACK_DAMAGE,
                            Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "nicotine_withdrawal_damage"),
                            -1.0f, AttributeModifier.Operation.ADD_VALUE));

    public static final Holder<MobEffect> HIGH = Registry.registerForHolder(
            BuiltInRegistries.MOB_EFFECT,
            Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "high"),
            new HighEffect(MobEffectCategory.NEUTRAL, 0x5CA83A)
                    .addAttributeModifier(Attributes.MOVEMENT_SPEED,
                            Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "high_speed"),
                            -0.06f, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));

    public static void initialize() {
        // Triggers static init
    }
}
