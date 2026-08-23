package com.badsmokes.client;

import com.badsmokes.client.gui.GuideScreen;
import com.badsmokes.client.net.ClientReceivers;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * Registers the "Open Guide" key (default G) + all client packages.
 * Vanilla KeyMapping constructors self-register, so no helper API is needed.
 *
 * NOTE: if KeyMapping.Category.register(...) failed to resolve, swap to the
 * built-in KeyMapping.Category.MISC shown commented below.
 */
public final class GuideKey {

    public static KeyMapping KEY;

    public static void register() {
        ClientReceivers.register();

        KeyMapping.Category category = KeyMapping.Category
                .register(Identifier.fromNamespaceAndPath(
                        com.badsmokes.BadSmokes.MOD_ID, "guide"));
        // KeyMapping.Category category = KeyMapping.Category.MISC;   // fallback

        KEY = new KeyMapping("key.badsmokes.guide", GLFW.GLFW_KEY_G, category);

        // Screens are managed off Minecraft directly, not via gui.
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (KEY.consumeClick()) {
                if (mc.screen instanceof GuideScreen) {
                    mc.setScreen(null);
                } else if (mc.screen == null) {
                    mc.setScreen(GuideScreen.create());
                }
            }
        });
    }

    private GuideKey() {}
}
