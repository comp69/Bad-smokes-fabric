package com.badsmokes.particle;

import com.badsmokes.BadSmokes;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** Particle types. The smoke ring's velocity doubles as its facing direction. */
public final class ModParticles {

    private ModParticles() {}

    public static final SimpleParticleType SMOKE_RING = Registry.register(BuiltInRegistries.PARTICLE_TYPE,
            Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "smoke_ring"), FabricParticleTypes.simple(true));

    public static void initialize() {}
}
