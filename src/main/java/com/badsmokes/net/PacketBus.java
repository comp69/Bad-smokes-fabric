package com.badsmokes.net;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/**
 * Small glue so gameplay classes don't need to import Fabric networking
 * everywhere. Only hold server->client send helpers here.
 */
public final class PacketBus {

    private PacketBus() {}

    public static void stepUnlock(ServerPlayer player, String stepId) {
        ModPackets.UnlockStepPayload payload = new ModPackets.UnlockStepPayload(stepId);
        ServerPlayNetworking.send(player, payload);
    }

    public static void syncTutorial(ServerPlayer player, long bits) {
        ServerPlayNetworking.send(player, new ModPackets.SyncTutorialPayload(bits));
    }
}
