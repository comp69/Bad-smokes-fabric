package com.badsmokes.client.anim;

import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Particles and sounds timed to the gesture, not to the click:
 *   - lighter / matches: a little flare and smoke the moment the tip catches
 *   - ashtray: hiss + smoke puff when the ember is pressed out, then wisps
 *     while it is ground in
 *
 * For the local player in first person the effect is placed on the solved
 * contact point (so it is exactly where the flame / tip is on screen); for
 * everyone else it goes in front of their chest.
 */
public final class GestureEffects {

    private GestureEffects() {}

    private static final FpRig.Frame FRAME = new FpRig.Frame();

    /** Call after SmokingAnimState.tickPlayer for every player. */
    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        for (Player p : mc.level.players()) {
            SmokingAnimState.Data d = SmokingAnimState.get(p.getUUID());
            if (d == null || d.action == SmokingAnimState.Action.NONE || d.action.ticks <= 0) continue;
            float t0 = d.prevActionTick / (float) d.action.ticks;
            float t1 = d.actionTick / (float) d.action.ticks;
            switch (d.action) {
                case LIGHTER -> { if (crossed(t0, t1, FpRig.LIGHT_AT)) ignite(mc, p, d, false); }
                case MATCHES -> { if (crossed(t0, t1, FpRig.MATCH_LIGHT)) ignite(mc, p, d, true); }
                case ASHTRAY -> {
                    if (crossed(t0, t1, FpRig.ASH_PRESS)) crush(mc, p, d);
                    else if (t1 > FpRig.ASH_PRESS && t1 < 0.78f && d.actionTick % 3 == 0) wisp(mc, p, d);
                }
                case LIGHT_FOR -> {
                    // the little flame burns while it is held out
                    if (t1 > 0.24f && t1 < 0.80f) flame(mc, p, d);
                }
                case COUGH -> {
                    if (crossed(t0, t1, 0.18f) || crossed(t0, t1, 0.44f) || crossed(t0, t1, 0.70f)) cough(mc, p);
                }
                case FLICK -> {
                    if (crossed(t0, t1, FpRig.FLICK_AT)) spark(mc, p);
                }
                case GRIND -> {
                    if (t1 > 0.15f && t1 < 0.85f && d.actionTick % 4 == 0) crumbs(mc, p);
                }
                default -> { }
            }
        }
    }

    private static boolean crossed(float t0, float t1, float at) {
        return t0 < at && t1 >= at;
    }

    private static Vec3 contact(Minecraft mc, Player p, SmokingAnimState.Data d,
                                double forward, double down) {
        boolean fp = p == mc.player && mc.options.getCameraType().isFirstPerson();
        if (fp && GestureRig.evaluate(p, d, 1f, 0f, 0f, FRAME)) {
            return GestureRig.viewToWorld(FRAME.contact);
        }
        return GestureRig.chestPoint(p, 1f, forward, down);
    }

    private static void ignite(Minecraft mc, Player p, SmokingAnimState.Data d, boolean match) {
        Vec3 c = contact(mc, p, d, 0.45, 0.18);
        RandomSource r = p.getRandom();
        for (int i = 0; i < (match ? 2 : 3); i++) {
            mc.level.addParticle(ParticleTypes.SMALL_FLAME,
                    c.x + (r.nextDouble() - 0.5) * 0.03, c.y + 0.01, c.z + (r.nextDouble() - 0.5) * 0.03,
                    0, 0.008, 0);
        }
        for (int i = 0; i < 4; i++) {
            mc.level.addParticle(ParticleTypes.SMOKE,
                    c.x + (r.nextDouble() - 0.5) * 0.05, c.y + 0.02, c.z + (r.nextDouble() - 0.5) * 0.05,
                    (r.nextDouble() - 0.5) * 0.01, 0.02 + r.nextDouble() * 0.01, (r.nextDouble() - 0.5) * 0.01);
        }
    }

    private static void crush(Minecraft mc, Player p, SmokingAnimState.Data d) {
        Vec3 c = contact(mc, p, d, 0.5, 0.45);
        RandomSource r = p.getRandom();
        mc.level.playLocalSound(c.x, c.y, c.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS,
                0.35f, 1.6f + r.nextFloat() * 0.2f, false);
        for (int i = 0; i < 7; i++) {
            mc.level.addParticle(ParticleTypes.SMOKE,
                    c.x + (r.nextDouble() - 0.5) * 0.06, c.y + 0.02, c.z + (r.nextDouble() - 0.5) * 0.06,
                    (r.nextDouble() - 0.5) * 0.02, 0.03 + r.nextDouble() * 0.02, (r.nextDouble() - 0.5) * 0.02);
        }
        mc.level.addParticle(ParticleTypes.WHITE_ASH, c.x, c.y + 0.02, c.z, 0, 0.01, 0);
    }

    private static void flame(Minecraft mc, Player p, SmokingAnimState.Data d) {
        Vec3 c = contact(mc, p, d, 0.62, 0.10);
        mc.level.addParticle(ParticleTypes.SMALL_FLAME, c.x, c.y + 0.01, c.z, 0, 0.004, 0);
        if (p.getRandom().nextInt(3) == 0) {
            mc.level.addParticle(ParticleTypes.SMOKE, c.x, c.y + 0.04, c.z, 0, 0.01, 0);
        }
    }

    /** A splutter of smoke out of the mouth. */
    private static void cough(Minecraft mc, Player p) {
        RandomSource r = p.getRandom();
        Vec3 eye = p.getEyePosition(1f);
        Vec3 look = p.getViewVector(1f);
        Vec3 m = eye.add(look.scale(0.3)).add(0, -0.12, 0);
        for (int i = 0; i < 4; i++) {
            mc.level.addParticle(ParticleTypes.POOF,
                    m.x + (r.nextDouble() - 0.5) * 0.06, m.y, m.z + (r.nextDouble() - 0.5) * 0.06,
                    look.x * 0.05 + (r.nextDouble() - 0.5) * 0.02, 0.01, look.z * 0.05 + (r.nextDouble() - 0.5) * 0.02);
        }
    }

    /** The ember as the butt leaves the fingers. */
    private static void spark(Minecraft mc, Player p) {
        Vec3 c = GestureRig.chestPoint(p, 1f, 0.5, 0.25);
        Vec3 look = p.getViewVector(1f);
        mc.level.addParticle(ParticleTypes.SMALL_FLAME, c.x, c.y, c.z, look.x * 0.08, 0.03, look.z * 0.08);
        mc.level.addParticle(ParticleTypes.SMOKE, c.x, c.y, c.z, look.x * 0.04, 0.02, look.z * 0.04);
    }

    private static void crumbs(Minecraft mc, Player p) {
        Vec3 c = GestureRig.chestPoint(p, 1f, 0.45, 0.35);
        RandomSource r = p.getRandom();
        mc.level.addParticle(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM,
                        com.badsmokes.item.ModItems.GROUND_CANNABIS),
                c.x + (r.nextDouble() - 0.5) * 0.1, c.y, c.z + (r.nextDouble() - 0.5) * 0.1, 0, -0.02, 0);
    }

    private static void wisp(Minecraft mc, Player p, SmokingAnimState.Data d) {
        Vec3 c = contact(mc, p, d, 0.5, 0.45);
        mc.level.addParticle(ParticleTypes.SMOKE, c.x, c.y + 0.02, c.z, 0, 0.015, 0);
    }
}
