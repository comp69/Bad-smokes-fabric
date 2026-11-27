package com.badsmokes.habit;

import com.badsmokes.BadSmokes;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;

/**
 * Grants the code-driven advancements. Each one is a JSON advancement with a
 * single "minecraft:impossible" criterion named "done"; this awards it.
 */
public final class ModAdvancements {

    private ModAdvancements() {}

    public static void award(Player player, String name) {
        if (!(player instanceof ServerPlayer sp)) return;
        MinecraftServer server = sp.level().getServer();
        if (server == null) return;
        AdvancementHolder holder = server.getAdvancements()
                .get(Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, name));
        if (holder != null) {
            sp.getAdvancements().award(holder, "done");
        }
    }
}
