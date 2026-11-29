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

    /**
     * Gesture types, shared with the client action system. Append only: the
     * ordinal is the wire format.
     *   OFFER      arm held out (handing a smoke over, holding your lit one
     *              out for someone, or dipping a smoke into a flame)
     *   LEAN_IN    smoke to the lips, two little draws while it catches
     *   ROLL       both hands working a roll on the rolling table
     *   STUB_TRAY  pressing a smoke out in a placed ashtray
     *   HAND_OUT   holding a smoke out to pass it (held until taken / timeout)
     *   PASS_GIVE  letting go of it (or pulling it back), from the held-out pose
     *   TAKE       reaching out and taking what someone is passing you
     *   LIGHT_FOR  holding a lighter (cigar flag = matches) out to someone
     *   COUGH      fist to the mouth, coughing (smoke blown in your face)
     *   CUT        snipping the cap off a cigar with the cutter
     *   VEND       coin into the vending machine, pressing the button
     *   FLICK      flicking a finished butt away
     *   GRIND      twisting the grinder
     *   PULL       yanking the slot machine lever
     *   KEY_TURN   turning a key in a lock (cigar flag = locking)
     */
    public enum Action { LIGHTER, MATCHES, PACK_DRAW, ASHTRAY, HOLDER_LOAD, HOLDER_SMOKE,
                         OFFER, LEAN_IN, ROLL, STUB_TRAY,
                         HAND_OUT, PASS_GIVE, TAKE, LIGHT_FOR, COUGH, CUT, VEND, FLICK, GRIND,
                         PULL, KEY_TURN }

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
                                    boolean cigar, boolean ring) implements CustomPacketPayload {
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
                        ByteBufCodecs.BOOL, ExhalePuffPayload::ring,
                        ExhalePuffPayload::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server -> owning client: tolerance (0..100) and seconds since the last
     * puff, for the habit meter and the guide's habit page.
     */
    public record HabitPayload(float tolerance, int secondsSinceSmoke, boolean addiction)
            implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<HabitPayload> TYPE =
                new CustomPacketPayload.Type<>(
                        Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "habit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HabitPayload> CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.FLOAT, HabitPayload::tolerance,
                        ByteBufCodecs.VAR_INT, HabitPayload::secondsSinceSmoke,
                        ByteBufCodecs.BOOL, HabitPayload::addiction,
                        HabitPayload::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Client -> Server: the "pass" key was pressed. targetId is the entity
     * id under the crosshair (-1 = nobody in particular).
     */
    public record PassKeyPayload(int targetId) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<PassKeyPayload> TYPE =
                new CustomPacketPayload.Type<>(
                        Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "pass_key"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PassKeyPayload> CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.VAR_INT, PassKeyPayload::targetId,
                        PassKeyPayload::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client -> Server: effective state of the Blow Smoke Rings / Alternate Use keys. */
    public record KeyStatePayload(boolean ring, boolean alt) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<KeyStatePayload> TYPE =
                new CustomPacketPayload.Type<>(
                        Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "key_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, KeyStatePayload> CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.BOOL, KeyStatePayload::ring,
                        ByteBufCodecs.BOOL, KeyStatePayload::alt,
                        KeyStatePayload::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server -> owning client: slot machine key numbers in their ender chest. */
    public record EnderKeysPayload(java.util.List<Integer> ids) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<EnderKeysPayload> TYPE =
                new CustomPacketPayload.Type<>(
                        Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "ender_keys"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EnderKeysPayload> CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), EnderKeysPayload::ids,
                        EnderKeysPayload::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void sendEnderKeys(ServerPlayer sp, java.util.Collection<Integer> ids) {
        ServerPlayNetworking.send(sp, new EnderKeysPayload(new java.util.ArrayList<>(ids)));
    }

    public static void initialize() {
        PayloadTypeRegistry.clientboundPlay().register(
                EnderKeysPayload.TYPE, EnderKeysPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                KeyStatePayload.TYPE, KeyStatePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(KeyStatePayload.TYPE,
                (payload, context) -> KeyState.set(context.player(), payload.ring(), payload.alt()));
        KeyState.register();
        PayloadTypeRegistry.serverboundPlay().register(
                PassKeyPayload.TYPE, PassKeyPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(PassKeyPayload.TYPE,
                (payload, context) -> com.badsmokes.events.Sharing.onPassKey(
                        context.player(), payload.targetId()));
        PayloadTypeRegistry.clientboundPlay().register(
                HabitPayload.TYPE, HabitPayload.CODEC);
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
    public static void sendExhale(ServerPlayer sp, Vec3 mouth, Vec3 look, boolean cigar, boolean ring) {
        ExhalePuffPayload payload = new ExhalePuffPayload(
                sp.getUUID(), mouth.x, mouth.y, mouth.z, look.x, look.y, look.z, cigar, ring);
        for (ServerPlayer tracker : PlayerLookup.tracking(sp)) {
            ServerPlayNetworking.send(tracker, payload);
        }
    }

    public static void sendHabit(ServerPlayer sp, float tolerance, int secondsSinceSmoke, boolean addiction) {
        ServerPlayNetworking.send(sp, new HabitPayload(tolerance, secondsSinceSmoke, addiction));
    }
}
