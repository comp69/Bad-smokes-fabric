package com.badsmokes.client;

import com.badsmokes.client.anim.SmokingAnimState;
import com.badsmokes.client.gui.TutorialToast;
import com.badsmokes.client.net.ClientReceivers;
import com.badsmokes.client.gui.TutorialData;
import com.badsmokes.component.ModComponents;
import com.badsmokes.item.ModItems;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public class BadSmokesClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // Networking receivers
        ClientReceivers.register();

        // Guide keybind + toast overlay
        GuideKey.register();
        TutorialToast.register();

        // Per-tick animation driver over all visible players
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null || mc.player == null) return;
            for (var player : mc.level.players()) {
                SmokingAnimState.tickPlayer(
                        (net.minecraft.client.player.AbstractClientPlayer) player);
            }
        });

        // Tooltips
        ItemTooltipCallback.EVENT.register((stack, context, type, tooltip) -> {
            if (stack.is(ModItems.LIT_CIGARETTE) || stack.is(ModItems.LIT_PREMIUM_CIGARETTE)
                    || stack.is(ModItems.LIT_CIGAR) || stack.is(ModItems.LIT_CUBAN_CIGAR)) {
                int max = ModItems.maxPuffs(stack.getItem());
                int left = stack.getOrDefault(ModComponents.PUFFS_LEFT, max);
                boolean smoking = stack.getOrDefault(ModComponents.IS_SMOKING, false);
                tooltip.add(Component.literal("Puffs: " + left + "/" + max)
                        .withStyle(ChatFormatting.GRAY));
                if (smoking) {
                    tooltip.add(Component.literal("\u2668 Smoking...")
                            .withStyle(ChatFormatting.GOLD));
                }
            }
            if (stack.is(ModItems.CIGARETTE_HOLDER)
                    && stack.getOrDefault(ModComponents.HOLDER_LOADED, false)) {
                int left = stack.getOrDefault(ModComponents.PUFFS_LEFT, 6);
                tooltip.add(Component.literal("Cigarette loaded: " + left + " puffs")
                        .withStyle(ChatFormatting.GOLD));
            }
        });
    }
}
