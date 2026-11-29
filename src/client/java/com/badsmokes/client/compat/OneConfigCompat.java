package com.badsmokes.client.compat;

import com.badsmokes.client.gui.SettingsScreen;
import net.minecraft.client.Minecraft;
import org.polyfrost.oneconfig.api.config.v1.Config;
import org.polyfrost.oneconfig.api.config.v1.ConfigEntrypoint;
import org.polyfrost.oneconfig.api.config.v1.annotations.Button;
import org.polyfrost.oneconfig.api.config.v1.annotations.Info;

/**
 * OneConfig: puts Bad Smokes in OneConfig's mod list.
 *
 * The settings themselves stay in our own screen (one place to keep them,
 * saved to config/badsmokes.json), so OneConfig is pointed at it two ways:
 * its "original screen" hook, and a button on the Bad Smokes page.
 *
 * Loaded only through the "oneconfig:config" entrypoint, i.e. only when
 * OneConfig is installed.
 */
public class OneConfigCompat implements ConfigEntrypoint {

    static void openSettings() {
        Minecraft mc = Minecraft.getInstance();
        // run on the next tick: OneConfig closes its own screen first
        mc.execute(() -> mc.setScreen(new SettingsScreen(mc.screen)));
    }

    @Override
    public void registerConfigs(Context context) {
        context.originalScreen(OneConfigCompat::openSettings);
        new Page();
    }

    /** The Bad Smokes page in OneConfig: a short note and the button. */
    public static class Page extends Config {

        @Info(title = "Bad Smokes",
              description = "All settings live in the Bad Smokes settings screen: smoke particles, the habit meter, addiction, litter, fires, drying and aging speed, and more.")
        public String about = "";

        public Page() {
            super("badsmokes_oneconfig.json", "/assets/badsmokes/icon.png", "Bad Smokes", Category.OTHER);
        }

        @Button(title = "Bad Smokes settings", description = "Open the full settings screen", text = "Open")
        public void open() {
            openSettings();
        }
    }
}
