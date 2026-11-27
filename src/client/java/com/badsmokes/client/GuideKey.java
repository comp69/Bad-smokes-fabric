package com.badsmokes.client;

import com.badsmokes.client.gui.GuideScreen;
import com.badsmokes.client.net.ClientReceivers;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Registers the "Open Guide" key (default G) + all client packages.
 * Vanilla KeyMapping constructors self-register, so no helper API is needed.
 *
 * NOTE: if KeyMapping.Category.register(...) failed to resolve, swap to the
 * built-in KeyMapping.Category.MISC shown commented below.
 */
public final class GuideKey {

    public static KeyMapping KEY;
    /** Hold a smoke out to pass it (default H). */
    public static KeyMapping PASS;
    /** Held while exhaling: smoke rings. Unbound = use Sneak. */
    public static KeyMapping RING;
    /** Held while clicking: the alternate block action. Unbound = use Sneak. */
    public static KeyMapping ALT;

    private static boolean sentRing, sentAlt, sentOnce;

    /** Effective state: the key itself, or Sneak when it is unbound. */
    private static boolean held(KeyMapping k) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        return k.isUnbound() ? mc.options.keyShift.isDown() : k.isDown();
    }

    public static boolean ringHeld() { return RING != null && held(RING); }
    public static boolean altHeld() { return ALT != null && held(ALT); }

    public static void register() {
        ClientReceivers.register();

        KeyMapping.Category category = KeyMapping.Category
                .register(Identifier.fromNamespaceAndPath(
                        com.badsmokes.BadSmokes.MOD_ID, "guide"));
        // KeyMapping.Category category = KeyMapping.Category.MISC;   // fallback

        // Registered through Fabric so they are listed (and can be rebound)
        // in Options > Controls > Key Binds, under "Bad Smokes".
        KEY = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.badsmokes.guide", InputConstants.KEY_G, category));
        PASS = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.badsmokes.pass", InputConstants.KEY_H, category));
        RING = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.badsmokes.ring", InputConstants.UNKNOWN.getValue(), category));
        ALT = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.badsmokes.alt", InputConstants.UNKNOWN.getValue(), category));

        // Tell the server about the modifier keys BEFORE this tick's clicks
        // are handled, so a click and the key held with it arrive in order.
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            if (mc.player == null || mc.getConnection() == null) {
                sentOnce = false;
                return;
            }
            boolean ring = ringHeld(), alt = altHeld();
            if (!sentOnce || ring != sentRing || alt != sentAlt) {
                sentOnce = true;
                sentRing = ring;
                sentAlt = alt;
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                        new com.badsmokes.net.ModPackets.KeyStatePayload(ring, alt));
            }
        });

        // Screens are managed off Minecraft directly, not via gui.
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (PASS.consumeClick()) {
                if (mc.player == null || mc.gui.screen() != null) continue;
                int target = mc.crosshairPickEntity instanceof net.minecraft.world.entity.player.Player p
                        ? p.getId() : -1;
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                        new com.badsmokes.net.ModPackets.PassKeyPayload(target));
            }
            while (KEY.consumeClick()) {
                if (mc.gui.screen() instanceof GuideScreen) {
                    mc.gui.setScreen(null);
                } else if (mc.gui.screen() == null) {
                    mc.gui.setScreen(GuideScreen.create());
                }
            }
        });
    }

    private GuideKey() {}
}
