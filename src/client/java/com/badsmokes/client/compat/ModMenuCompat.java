package com.badsmokes.client.compat;

import com.badsmokes.client.gui.SettingsScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Mod Menu: the "Configure" button on Bad Smokes opens our settings screen.
 * Only loaded by Mod Menu itself (the "modmenu" entrypoint), so the mod
 * runs fine without it installed.
 */
public class ModMenuCompat implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return SettingsScreen::new;
    }
}
