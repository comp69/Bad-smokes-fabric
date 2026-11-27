package com.badsmokes.client.anim;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * Enhanced particle handler — 1:1 port of the 1.16.5 CigaretteMod
 * client/SmokeParticleHandler.java.
 *
 * Runs for the LOCAL player only (exactly like 1.16.5, where the handler
 * read mc.player; other players' exhales arrive via the server-sent exhale
 * payload handled in ClientReceivers).
 *
 * 1.16.5 ModConfig defaults baked in (no config system here):
 *   enableSmokeParticles = true,  particleDensity = 5
 *
 * Per-phase behaviour is identical:
 *   IDLE     : every 20 ticks   waist-level wisp (SMOKE, 0,0.015,0)
 *   RAISING  : every 8 ticks    trail wisp between waist and mouth
 *   INHALE   : every 6-d|2 = 4t cigar 2+d|3 = 3 / cig 1+d|4 = 2 particles,
 *              pulled toward the mouth (-look*0.03)
 *   HOLD     : every 10 ticks   30% chance of a tiny ember FLAME
 *   EXHALE   : exhale sound once (FIRE_EXTINGUISH, 0.15, 2.0) then a burst
 *              while phaseTimer < 15 every 2nd tick (cigar 4+d = 9 /
 *              cig 2+d|2 = 4 particles), after that a wisp every 4 ticks
 *   LOWERING : every 12 ticks   trail wisp
 */
public final class SmokeParticles {

    private static final int DENSITY = 5; // == particleDensity config default

    private static int tickCounter = 0;
    private static boolean playedExhaleSound = false;

    private SmokeParticles() {}

    /** Called once per client tick from BadSmokesClient. */
    public static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.isPaused()) return;

        tickCounter++;

        SmokingAnimState.Data animData = SmokingAnimState.get(player.getUUID());
        if (animData == null) return;

        int phase = animData.phase;
        float progress = animData.armProgress;
        boolean isCigar = animData.cigar;
        float cfg = com.badsmokes.config.BadSmokesConfig.get().particleDensity;
        if (cfg <= 0.01f) return;                       // smoke turned off in the config
        int density = Math.max(1, Math.round(DENSITY * cfg));

        Vec3 look = player.getLookAngle();
        Vec3 eyePos = player.getEyePosition(1f);

        switch (phase) {
            case SmokingAnimState.PHASE_IDLE -> {
                // Ambient wisps from held cigarette
                if (!animData.lastStack.isEmpty() && tickCounter % 20 == 0) {
                    spawnIdleWisps(mc, player, isCigar);
                }
                // Ash flick: the tap lands ~2 ticks into the gesture
                if (animData.flickTick == 2) {
                    spawnFlickAsh(mc, player);
                }
                playedExhaleSound = false;
            }
            case SmokingAnimState.PHASE_RAISING -> {
                // Light particles trailing as arm raises
                if (tickCounter % 8 == 0) {
                    spawnTrailParticle(mc, player, progress, isCigar);
                }
                playedExhaleSound = false;
            }
            case SmokingAnimState.PHASE_INHALE -> {
                // Particles being drawn toward mouth
                if (tickCounter % (6 - density / 2) == 0) {
                    spawnInhaleParticles(mc, player, look, eyePos, isCigar, density);
                }
                playedExhaleSound = false;
            }
            case SmokingAnimState.PHASE_HOLD -> {
                // Minimal particles - just ember glow on tip
                if (tickCounter % 10 == 0) {
                    spawnEmberParticle(mc, player, eyePos, isCigar);
                }
                playedExhaleSound = false;
            }
            case SmokingAnimState.PHASE_EXHALE -> {
                // Big exhale cloud in look direction
                if (!playedExhaleSound && animData.phaseTimer < 3) {
                    mc.level.playLocalSound(
                            player.getX(), player.getY(), player.getZ(),
                            SoundEvents.FIRE_EXTINGUISH,
                            SoundSource.PLAYERS,
                            0.15f, 2.0f,
                            false);
                    playedExhaleSound = true;
                }

                if (com.badsmokes.client.GuideKey.ringHeld()) {   // Blow Smoke Rings (Sneak by default)             // sneak = blow smoke rings
                    // two rings, one after the other, like a practised smoker
                    if (animData.phaseTimer == 1) spawnRing(mc.level, eyePos, look, 0.060, 1f);
                    else if (animData.phaseTimer == 9 && !isCigar) spawnRing(mc.level, eyePos, look, 0.045, 0.8f);
                    else if (animData.phaseTimer == 9) spawnRing(mc.level, eyePos, look, 0.050, 1f);
                } else if (animData.phaseTimer < 15) { // Main exhale burst
                    int count = isCigar ? 4 + density : 2 + density / 2;
                    if (tickCounter % 2 == 0) {
                        spawnExhaleParticles(mc, player, look, eyePos, isCigar,
                                count, animData.phaseTimer);
                    }
                } else { // Trailing wisps
                    if (tickCounter % 4 == 0) {
                        spawnExhaleTrail(mc, player, look, eyePos, isCigar);
                    }
                }
            }
            case SmokingAnimState.PHASE_LOWERING -> {
                // Light ambient smoke as arm lowers
                if (tickCounter % 12 == 0) {
                    spawnTrailParticle(mc, player, progress, isCigar);
                }
                playedExhaleSound = false;
            }
            default -> { }
        }
    }

    private static void spawnIdleWisps(Minecraft mc, LocalPlayer player, boolean isCigar) {
        // Spawn at approximate cigarette tip position (waist level)
        Vec3 pos = player.position().add(
                (player.getRandom().nextDouble() - 0.5) * 0.3,
                1.0,
                (player.getRandom().nextDouble() - 0.5) * 0.3);

        mc.level.addParticle(ParticleTypes.SMOKE, pos.x, pos.y, pos.z,
                0, 0.015, 0);
    }

    private static void spawnFlickAsh(Minecraft mc, LocalPlayer player) {
        // Hand side, waist height, a little in front of the body
        Vec3 look = player.getLookAngle();
        double fx = look.x, fz = look.z;
        double len = Math.max(1.0e-4, Math.sqrt(fx * fx + fz * fz));
        fx /= len; fz /= len;
        boolean right = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
        SmokingAnimState.Data d = SmokingAnimState.get(player.getUUID());
        if (d != null) right = d.rightHand;
        double side = right ? 1.0 : -1.0;
        // right vector = (-fz, fx) rotated for MC's yaw convention
        double x = player.getX() + fx * 0.35 - fz * 0.30 * side;
        double z = player.getZ() + fz * 0.35 + fx * 0.30 * side;
        double y = player.getY() + 1.05;
        for (int i = 0; i < 3; i++) {
            mc.level.addParticle(ParticleTypes.WHITE_ASH,
                    x + (player.getRandom().nextDouble() - 0.5) * 0.06,
                    y + (player.getRandom().nextDouble() - 0.5) * 0.04,
                    z + (player.getRandom().nextDouble() - 0.5) * 0.06,
                    0, -0.02, 0);
        }
        mc.level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0.01, 0);
    }

    private static void spawnTrailParticle(Minecraft mc, LocalPlayer player,
                                           float progress, boolean isCigar) {
        // Position interpolates between waist and mouth
        double baseY = player.getY() + 1.0;
        double mouthY = player.getEyeY() - 0.1;
        double y = baseY + (mouthY - baseY) * progress;

        Vec3 pos = player.position().add(
                (player.getRandom().nextDouble() - 0.5) * 0.2,
                y - player.getY(),
                (player.getRandom().nextDouble() - 0.5) * 0.2);

        mc.level.addParticle(
                isCigar ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                pos.x, pos.y, pos.z,
                (player.getRandom().nextDouble() - 0.5) * 0.01,
                0.02,
                (player.getRandom().nextDouble() - 0.5) * 0.01);
    }

    private static void spawnInhaleParticles(Minecraft mc, LocalPlayer player,
                                             Vec3 look, Vec3 eyePos, boolean isCigar, int density) {
        // Particles move toward mouth (negative look direction)
        double x = eyePos.x + look.x * 0.4;
        double y = eyePos.y - 0.05;
        double z = eyePos.z + look.z * 0.4;

        int count = isCigar ? 2 + density / 3 : 1 + density / 4;

        for (int i = 0; i < count; i++) {
            double ox = (player.getRandom().nextDouble() - 0.5) * 0.1;
            double oy = (player.getRandom().nextDouble() - 0.5) * 0.05;
            double oz = (player.getRandom().nextDouble() - 0.5) * 0.1;

            // Velocity toward face (negative look)
            mc.level.addParticle(ParticleTypes.SMOKE,
                    x + ox, y + oy, z + oz,
                    -look.x * 0.03, 0.005, -look.z * 0.03);
        }
    }

    private static void spawnEmberParticle(Minecraft mc, LocalPlayer player,
                                           Vec3 eyePos, boolean isCigar) {
        Vec3 look = player.getLookAngle();
        double x = eyePos.x + look.x * 0.3;
        double y = eyePos.y - 0.08;
        double z = eyePos.z + look.z * 0.3;

        // Tiny ember spark
        if (player.getRandom().nextFloat() < 0.3f) {
            mc.level.addParticle(ParticleTypes.FLAME, x, y, z,
                    0, 0.002, 0);
        }
    }

    private static void spawnExhaleParticles(Minecraft mc, LocalPlayer player,
                                             Vec3 look, Vec3 eyePos, boolean isCigar,
                                             int count, int phaseTimer) {
        // Particles move in look direction (matches the 1.16.5 exhale packet
        // numbers so local and remote exhales look identical)
        double x = eyePos.x + look.x * 0.35;
        double y = eyePos.y - 0.02;
        double z = eyePos.z + look.z * 0.35;

        double spread = isCigar ? 0.12 : 0.08;

        for (int i = 0; i < count; i++) {
            double vx = look.x * 0.08 + (player.getRandom().nextDouble() - 0.5) * spread;
            double vy = look.y * 0.08 + player.getRandom().nextDouble() * 0.03;
            double vz = look.z * 0.08 + (player.getRandom().nextDouble() - 0.5) * spread;

            mc.level.addParticle(
                    isCigar ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                    x + (player.getRandom().nextDouble() - 0.5) * 0.1,
                    y + (player.getRandom().nextDouble() - 0.5) * 0.05,
                    z + (player.getRandom().nextDouble() - 0.5) * 0.1,
                    vx, vy, vz);
        }
    }

    /**
     * A smoke ring: one ring-shaped particle that faces the way it was blown,
     * drifts out, slows, widens and fades (see SmokeRingParticle). A couple of
     * faint wisps come out with it.
     */
    public static void spawnRing(net.minecraft.world.level.Level level, Vec3 eyePos, Vec3 look,
                                 double speed, float size) {
        Vec3 f = look.normalize();
        Vec3 c = eyePos.add(f.scale(0.32)).add(0, -0.06, 0);
        Vec3 v = f.scale(speed * (0.9 + 0.2 * size));
        level.addParticle(com.badsmokes.particle.ModParticles.SMOKE_RING, c.x, c.y, c.z, v.x, v.y, v.z);
        for (int i = 0; i < 2; i++) {
            level.addParticle(ParticleTypes.SMOKE, c.x, c.y, c.z,
                    f.x * 0.01 + (Math.random() - 0.5) * 0.006, 0.006, f.z * 0.01 + (Math.random() - 0.5) * 0.006);
        }
    }

    private static void spawnExhaleTrail(Minecraft mc, LocalPlayer player,
                                         Vec3 look, Vec3 eyePos, boolean isCigar) {
        // Slow lazy wisp that hangs in front of the face after the burst
        double x = eyePos.x + look.x * 0.3;
        double y = eyePos.y - 0.02;
        double z = eyePos.z + look.z * 0.3;

        mc.level.addParticle(
                isCigar ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                x, y, z,
                look.x * 0.03, 0.02, look.z * 0.03);
    }
}
