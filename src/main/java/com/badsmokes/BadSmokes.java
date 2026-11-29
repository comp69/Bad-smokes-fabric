package com.badsmokes;

import com.badsmokes.block.ModBlocks;
import com.badsmokes.component.ModComponents;
import com.badsmokes.effect.ModEffects;
import com.badsmokes.config.BadSmokesConfig;
import com.badsmokes.events.SmokingTickHandler;
import com.badsmokes.events.WorldInteractions;
import com.badsmokes.habit.Habit;
import com.badsmokes.world.ModLoot;
import com.badsmokes.world.ModVillagers;
import com.badsmokes.item.ModItems;
import com.badsmokes.net.ModPackets;
import com.badsmokes.tutorial.TutorialTracker;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BadSmokes implements ModInitializer {

    public static final String MOD_ID = "badsmokes";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static CreativeModeTab TAB;

    @Override
    public void onInitialize() {
        BadSmokesConfig.load();
        ModComponents.initialize();
        ModBlocks.initialize();
        com.badsmokes.block.entity.ModBlockEntities.initialize();
        ModItems.initialize();
        ModEffects.initialize();
        com.badsmokes.particle.ModParticles.initialize();

        ModPackets.initialize();
        SmokingTickHandler.register();
        WorldInteractions.register();
        com.badsmokes.util.ServerTasks.register();
        com.badsmokes.util.KeyFinder.register();
        com.badsmokes.events.Sharing.register();
        Habit.register();
        ModVillagers.initialize();
        ModLoot.initialize();
        TutorialTracker.register();

        registerCreativeTab();

        LOGGER.info("[Bad Smokes] initialized");
    }

    private static void registerCreativeTab() {
        TAB = CreativeModeTab.builder(CreativeModeTab.Row.TOP, 0)
                .title(Component.translatable("itemGroup.badsmokes"))
                .icon(() -> new ItemStack(ModItems.CIGARETTE_PACK))
                .displayItems((params, output) -> {
                    for (net.minecraft.world.item.Item item : BuiltInRegistries.ITEM) {
                        Identifier id = BuiltInRegistries.ITEM.getKey(item);
                        if (id != null && MOD_ID.equals(id.getNamespace())) {
                            output.accept(item);
                        }
                    }
                })
                .build();

        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,
                Identifier.fromNamespaceAndPath(MOD_ID, "tab"), TAB);
    }
}
