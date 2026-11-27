package com.badsmokes.net;

import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side view of the mod's rebindable modifier keys.
 *
 *   Blow Smoke Rings ... held while exhaling = a smoke ring
 *   Alternate Use ...... held while clicking = the "sneak" version of a
 *                        block action (rest a smoke on the ashtray rim,
 *                        take leaves off the rack, clear the rolling table,
 *                        open the humidor early) and stops a click on a
 *                        player from lighting their smoke
 *
 * Both are unbound by default, which means "use the Sneak key" - exactly
 * the old behaviour. The client sends the effective state whenever it
 * changes (ModPackets.KeyStatePayload); a player we never heard from (e.g.
 * a fake player) falls back to sneaking.
 */
public final class KeyState {

    private KeyState() {}

    private record Held(boolean ring, boolean alt) {}

    private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();

    public static void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                HELD.remove(handler.getPlayer().getUUID()));
    }

    static void set(Player player, boolean ring, boolean alt) {
        HELD.put(player.getUUID(), new Held(ring, alt));
    }

    /** Is this player holding Blow Smoke Rings (or Sneak, if it is unbound)? */
    public static boolean ring(Player player) {
        Held h = HELD.get(player.getUUID());
        return h != null ? h.ring() : player.isShiftKeyDown();
    }

    /** Is this player holding Alternate Use (or Sneak, if it is unbound)? */
    public static boolean alt(Player player) {
        Held h = HELD.get(player.getUUID());
        return h != null ? h.alt() : player.isShiftKeyDown();
    }
}
