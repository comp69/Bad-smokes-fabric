package com.badsmokes.client.net;

import com.badsmokes.client.anim.SmokingAnimState;
import com.badsmokes.net.ModPackets;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/**
 * Handles all clientbound payloads.
 * - Action gestures: arm poses play on the acting player AND observers
 * - Puffs: smoking cycle kickoff
 * - Tutorial: progress + unlock toasts
 */
public class ClientReceivers {

    public static void register() {
        // ── Action gestures ────────────────────────────────────────────────────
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
