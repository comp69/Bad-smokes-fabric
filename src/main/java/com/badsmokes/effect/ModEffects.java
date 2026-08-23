package com.badsmokes.effect;

import com.badsmokes.BadSmokes;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * Simple status effects. Gameplay (saturation feed etc.) is handled in the
 * puff code, so these are attribute-free visual/gameplay markers.
 */
public class ModEffects {

    public static class SmokingEffect extends MobEffect {
        public SmokingEffect(MobEffectCategory category, int color) {
            super(category, color);
        }
    }

    public static final Holder<MobEffect> NICOTINE_BUZZ = Registry.registerForHolder(
            BuiltInRegistries.MOB_EFFECT,
            Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "nicotine_buzz"),
            new SmokingEffect(MobEffectCategory.BENEFICIAL, 0x8B4513));

    public static final Holder<MobEffect> SMOKERS_CALM = Registry.registerForHolder(
            BuiltInRegistries.MOB_EFFECT,
            Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "smokers_calm"),
            new SmokingEffect(MobEffectCategory.BENEFICIAL, 0x4A4A4A));

    public static final Holder<MobEffect> NICOTINE_WITHDRAWAL = Registry.registerForHolder(
            BuiltInRegistries.MOB_EFFECT,
            Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "nicotine_withdrawal"),
            new SmokingEffect(MobEffectCategory.HARMFUL, 0x666666));

    public static void initialize() {
        // Triggers static init
    }
}
