package com.badsmokes.net;

import com.badsmokes.BadSmokes;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Clientbound payload registrations + side-safe send helpers.
 * Client receivers live in com.badsmokes.client.net.ClientReceivers.
 */
public class ModPackets {

    /** Gesture types, shared with the client action system. */
    public enum Action { LIGHTER, MATCHES, PACK_DRAW, ASHTRAY, HOLDER_LOAD, HOLDER_SMOKE }

    private static final StreamCodec<RegistryFriendlyByteBuf, UUID> UUID_CODEC =
            StreamCodec.of(
                    (buf, id) -> buf.writeUUID(id),
                    buf -> buf.readUUID());

    // ── Payloads ─────────────────────────────────────────────────────────────

    /** Server -> Client: play a one-shot gesture on a player. */
    public record ActionAnimPayload(UUID playerId, int actionOrdinal,
                                    boolean rightHand, boolean cigar)
            implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<ActionAnimPayload> TYPE =
                new CustomPacketPayload.Type<>(
                        Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "action_anim"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ActionAnimPayload> CODEC =
                StreamCodec.composite(
                        UUID_CODEC, ActionAnimPayload::playerId,
                        ByteBufCodecs.VAR_INT, ActionAnimPayload::actionOrdinal,
                        ByteBufCodecs.BOOL, ActionAnimPayload::rightHand,
                        ByteBufCodecs.BOOL, ActionAnimPayload::cigar,
                        ActionAnimPayload::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server -> Client: tutorial step unlocked. */
    public record UnlockStepPayload(String stepId) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<UnlockStepPayload> TYPE =
                new CustomPacketPayload.Type<>(
                        Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "unlock_step"));
        public static final StreamCodec<RegistryFriendlyByteBuf, UnlockStepPayload> CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.STRING_UTF8, UnlockStepPayload::stepId,
                        UnlockStepPayload::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server -> Client: full tutorial bitmask sync (login/respawn). */
    public record SyncTutorialPayload(long bits) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<SyncTutorialPayload> TYPE =
                new CustomPacketPayload.Type<>(
                        Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "sync_tutorial"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncTutorialPayload> CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.VAR_LONG, SyncTutorialPayload::bits,
                        SyncTutorialPayload::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server -> Client: a puff happened for a player (arm animation start). */
    public record PuffPayload(UUID playerId, boolean offhand, boolean cigar, int puffsLeft)
            implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<PuffPayload> TYPE =
                new CustomPacketPayload.Type<>(
                        Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "puff"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PuffPayload> CODEC =
                StreamCodec.composite(
                        UUID_CODEC, PuffPayload::playerId,
                        ByteBufCodecs.BOOL, PuffPayload::offhand,
                        ByteBufCodecs.BOOL, PuffPayload::cigar,
                        ByteBufCodecs.VAR_INT, PuffPayload::puffsLeft,
                        PuffPayload::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server -> tracking clients: exhale particle burst for another player.
     * Direct port of the 1.16.5 network/ExhaleParticlePacket.java (type 0).
     * The smoking player is NOT sent this — their local SmokeParticles
     * handler already spawns the exhale, like in 1.16.5.
     */
    public record ExhalePuffPayload(UUID playerId,
                                    double x, double y, double z,
                                    double lookX, double lookY, double lookZ,
                                    boolean cigar) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<ExhalePuffPayload> TYPE =
                new CustomPacketPayload.Type<>(
                        Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "exhale"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ExhalePuffPayload> CODEC =
                StreamCodec.composite(
                        UUID_CODEC, ExhalePuffPayload::playerId,
                        ByteBufCodecs.DOUBLE, ExhalePuffPayload::x,
                        ByteBufCodecs.DOUBLE, ExhalePuffPayload::y,
                        ByteBufCodecs.DOUBLE, ExhalePuffPayload::z,
                        ByteBufCodecs.DOUBLE, ExhalePuffPayload::lookX,
                        ByteBufCodecs.DOUBLE, ExhalePuffPayload::lookY,
                        ByteBufCodecs.DOUBLE, ExhalePuffPayload::lookZ,
                        ByteBufCodecs.BOOL, ExhalePuffPayload::cigar,
                        ExhalePuffPayload::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void initialize() {
        PayloadTypeRegistry.clientboundPlay().register(
                ActionAnimPayload.TYPE, ActionAnimPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                UnlockStepPayload.TYPE, UnlockStepPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                SyncTutorialPayload.TYPE, SyncTutorialPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                PuffPayload.TYPE, PuffPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                ExhalePuffPayload.TYPE, ExhalePuffPayload.CODEC);
    }

    // ── Send helpers (call from anywhere server-side) ────────────────────────

    public static void sendAction(Player player, InteractionHand hand,
                                  Action action, boolean cigar) {
        if (!(player instanceof ServerPlayer sp)) return;
        boolean right = hand == InteractionHand.MAIN_HAND;
        ActionAnimPayload payload = new ActionAnimPayload(
                player.getUUID(), action.ordinal(), right, cigar);
        for (ServerPlayer tracker : PlayerLookup.tracking(sp)) {
            ServerPlayNetworking.send(tracker, payload);
        }
        ServerPlayNetworking.send(sp, payload);
    }

    public static void sendPuff(Player player, boolean offhand, boolean cigar, int puffsLeft) {
        if (!(player instanceof ServerPlayer sp)) return;
        PuffPayload payload = new PuffPayload(player.getUUID(), offhand, cigar, puffsLeft);
        for (ServerPlayer tracker : PlayerLookup.tracking(sp)) {
            ServerPlayNetworking.send(tracker, payload);
        }
        ServerPlayNetworking.send(sp, payload);
    }

    /** Exhale burst for TRACKING players only (1.16.5 skipped the smoker). */
    public static void sendExhale(ServerPlayer sp, Vec3 mouth, Vec3 look, boolean cigar) {
        ExhalePuffPayload payload = new ExhalePuffPayload(
                sp.getUUID(), mouth.x, mouth.y, mouth.z, look.x, look.y, look.z, cigar);
        for (ServerPlayer tracker : PlayerLookup.tracking(sp)) {
            ServerPlayNetworking.send(tracker, payload);
        }
    }
}
