package com.badsmokes.client.net;

import com.badsmokes.client.anim.SmokingAnimState;
import com.badsmokes.net.ModPackets;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;

/**
 * Handles all clientbound payloads.
 * - Action gestures: arm poses play on the acting player AND observers
 * - Puffs: smoking cycle kickoff
 * - Exhales: smoke cloud for OTHER players (== 1.16.5 ExhaleParticlePacket)
 * - Tutorial: progress + unlock toasts
 */
public class ClientReceivers {

    public static void register() {
        // ── Action gestures ───────────────────────────────────────────────────
        ClientPlayNetworking.registerGlobalReceiver(ModPackets.ActionAnimPayload.TYPE,
                (payload, context) -> {
                    SmokingAnimState.Action[] actions = SmokingAnimState.Action.values();
                    SmokingAnimState.Action action = payload.actionOrdinal() >= 0
                            && payload.actionOrdinal() < actions.length
                            ? fromModAction(actions, payload.actionOrdinal())
                            : SmokingAnimState.Action.NONE;
                    SmokingAnimState.startAction(payload.playerId(), action,
                            payload.rightHand(), payload.cigar());
                });

        // ── Puffs ─────────────────────────────────────────────────────────────
        ClientPlayNetworking.registerGlobalReceiver(ModPackets.PuffPayload.TYPE,
                (payload, context) -> {
                    // Animation is driven by components; packet just ensures the
                    // animation exists in the map for observers
                    SmokingAnimState.getOrCreate(payload.playerId());
                });

        // ── Exhale burst for remote players (1.16.5 ExhaleParticlePacket) ─────
        ClientPlayNetworking.registerGlobalReceiver(ModPackets.ExhalePuffPayload.TYPE,
                (payload, context) -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.level == null) return;

                    // 1.16.5: "Don't spawn for local player (they have their own handler)"
                    if (mc.player != null && mc.player.getUUID().equals(payload.playerId())) {
                        return;
                    }

                    Vec3 look = new Vec3(payload.lookX(), payload.lookY(), payload.lookZ());
                    float cfg = com.badsmokes.config.BadSmokesConfig.get().particleDensity;
                    if (cfg <= 0.01f) return;

                    // Sneaking while exhaling blows smoke rings
                    if (payload.ring()) {   // Blow Smoke Rings held (Sneak by default)
                        Vec3 eye = new Vec3(payload.x(), payload.y(), payload.z())
                                .subtract(look.scale(0.35));
                        com.badsmokes.client.anim.SmokeParticles.spawnRing(mc.level, eye, look, 0.055, 1f);
                        com.badsmokes.client.anim.SmokeParticles.spawnRing(mc.level, eye, look, 0.035, 0.8f);
                        return;
                    }
                    int count = Math.max(1, Math.round((payload.cigar() ? 15 : 10) * cfg));

                    // Type 0 = normal exhale (exact 1.16.5 values)
                    for (int i = 0; i < count; i++) {
                        double spread = payload.cigar() ? 0.12 : 0.08;
                        double vx = look.x * 0.08 + (Math.random() - 0.5) * spread;
                        double vy = look.y * 0.08 + Math.random() * 0.03;
                        double vz = look.z * 0.08 + (Math.random() - 0.5) * spread;
                        mc.level.addParticle(
                                payload.cigar() ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                                payload.x() + (Math.random() - 0.5) * 0.1,
                                payload.y() + (Math.random() - 0.5) * 0.05,
                                payload.z() + (Math.random() - 0.5) * 0.1,
                                vx, vy, vz);
                    }
                });

        // ── Slot machine keys in our ender chest (for breaking) ───────────────
        ClientPlayNetworking.registerGlobalReceiver(ModPackets.EnderKeysPayload.TYPE,
                (payload, context) -> com.badsmokes.util.KeyFinder.setClientEnderKeys(payload.ids()));

        // ── Habit meter ───────────────────────────────────────────────────────
        ClientPlayNetworking.registerGlobalReceiver(ModPackets.HabitPayload.TYPE,
                (payload, context) -> com.badsmokes.client.gui.HabitHud.update(
                        payload.tolerance(), payload.secondsSinceSmoke(), payload.addiction()));

        // ── Tutorial unlock + sync ────────────────────────────────────────────
        ClientPlayNetworking.registerGlobalReceiver(ModPackets.UnlockStepPayload.TYPE,
                (payload, context) -> {
                    com.badsmokes.client.gui.TutorialData.unlock(payload.stepId());
                    com.badsmokes.client.gui.TutorialToast.push(payload.stepId());
                });

        ClientPlayNetworking.registerGlobalReceiver(ModPackets.SyncTutorialPayload.TYPE,
                (payload, context) -> com.badsmokes.client.gui.TutorialData.sync(payload.bits()));
    }

    private static SmokingAnimState.Action fromModAction(
            SmokingAnimState.Action[] actions, int ordinal) {
        // Our ActionAnimPayload uses ModPackets.Action; same order as client Action minus NONE slot
        return actions[ordinal + 1];
    }
}
