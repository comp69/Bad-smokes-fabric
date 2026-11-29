package com.badsmokes.util;

import com.badsmokes.component.ModComponents;
import com.badsmokes.item.ModItems;
import com.badsmokes.net.ModPackets;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds a slot machine's key anywhere a player keeps their things:
 * the inventory (hotbar, off hand, armour slots), inside bundles and
 * shulker boxes in it (nested too), and the ender chest.
 *
 * Breaking is checked on BOTH sides, but the client is never told what is
 * in your ender chest unless you open it. So the server sends each player
 * the key numbers sitting in their ender chest (only those numbers, only
 * when they change) and the client checks against that list.
 */
public final class KeyFinder {

    private KeyFinder() {}

    private static final int MAX_DEPTH = 3;

    /** Client side: key numbers the server says are in our ender chest. */
    private static final Set<Integer> CLIENT_ENDER_KEYS = ConcurrentHashMap.newKeySet();

    /** Server side: what was last sent to each player. */
    private static final Map<UUID, Set<Integer>> SENT = new HashMap<>();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.tickCount % 20 != 7) continue;
                Set<Integer> now = new HashSet<>();
                collect(p.getEnderChestInventory(), now, 0);
                Set<Integer> before = SENT.get(p.getUUID());
                if (!now.equals(before)) {
                    SENT.put(p.getUUID(), now);
                    ModPackets.sendEnderKeys(p, now);
                }
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                SENT.remove(handler.getPlayer().getUUID()));
    }

    /** Client receiver: replace the cached ender chest key list. */
    public static void setClientEnderKeys(Iterable<Integer> ids) {
        CLIENT_ENDER_KEYS.clear();
        for (Integer i : ids) CLIENT_ENDER_KEYS.add(i);
    }

    public static void clearClient() {
        CLIENT_ENDER_KEYS.clear();
    }

    /** Does this player have the key for {@code lockId} on them or in their ender chest? */
    public static boolean hasKey(Player player, int lockId) {
        if (lockId == 0) return false;
        if (inContainer(player.getInventory(), lockId, 0)) return true;
        if (player.level().isClientSide()) return CLIENT_ENDER_KEYS.contains(lockId);
        return inContainer(player.getEnderChestInventory(), lockId, 0);
    }

    private static boolean inContainer(Container c, int lockId, int depth) {
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (inStack(c.getItem(i), lockId, depth)) return true;
        }
        return false;
    }

    private static boolean inStack(ItemStack s, int lockId, int depth) {
        if (s.isEmpty()) return false;
        if (s.is(ModItems.MACHINE_KEY) && s.getOrDefault(ModComponents.LOCK_ID, -1) == lockId) return true;
        if (depth >= MAX_DEPTH) return false;
        BundleContents bundle = s.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null && bundle.itemCopyStream().anyMatch(x -> inStack(x, lockId, depth + 1))) return true;
        ItemContainerContents box = s.get(DataComponents.CONTAINER);
        return box != null && box.nonEmptyItemCopyStream().anyMatch(x -> inStack(x, lockId, depth + 1));
    }

    private static void collect(Container c, Set<Integer> out, int depth) {
        for (int i = 0; i < c.getContainerSize(); i++) collect(c.getItem(i), out, depth);
    }

    private static void collect(ItemStack s, Set<Integer> out, int depth) {
        if (s.isEmpty()) return;
        if (s.is(ModItems.MACHINE_KEY) && s.has(ModComponents.LOCK_ID)) out.add(s.get(ModComponents.LOCK_ID));
        if (depth >= MAX_DEPTH) return;
        BundleContents bundle = s.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) bundle.itemCopyStream().forEach(x -> collect(x, out, depth + 1));
        ItemContainerContents box = s.get(DataComponents.CONTAINER);
        if (box != null) box.nonEmptyItemCopyStream().forEach(x -> collect(x, out, depth + 1));
    }
}
