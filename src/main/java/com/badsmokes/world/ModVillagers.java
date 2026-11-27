package com.badsmokes.world;

import com.badsmokes.BadSmokes;
import com.badsmokes.block.ModBlocks;
import com.google.common.collect.ImmutableSet;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.object.builder.v1.world.poi.PoiHelper;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.trading.TradeSet;

/**
 * The Tobacconist: a villager who claims a Rolling Table as their job site.
 * Their trades are data driven (data/badsmokes/villager_trade + trade_set),
 * and the job site is added to #minecraft:acquirable_job_site so unemployed
 * villagers go looking for it.
 */
public final class ModVillagers {

    private ModVillagers() {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, path);
    }

    public static final ResourceKey<PoiType> TOBACCONIST_POI =
            ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, id("tobacconist"));

    public static final ResourceKey<VillagerProfession> TOBACCONIST =
            ResourceKey.create(Registries.VILLAGER_PROFESSION, id("tobacconist"));

    private static ResourceKey<TradeSet> trades(int level) {
        return ResourceKey.create(Registries.TRADE_SET, id("tobacconist/level_" + level));
    }

    public static void initialize() {
        PoiHelper.register(id("tobacconist"), 1, 1, ModBlocks.ROLLING_TABLE);

        Int2ObjectMap<ResourceKey<TradeSet>> byLevel = new Int2ObjectOpenHashMap<>();
        for (int i = 1; i <= 5; i++) byLevel.put(i, trades(i));

        Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, TOBACCONIST,
                new VillagerProfession(
                        Component.translatable("entity.badsmokes.villager.tobacconist"),
                        holder -> holder.is(TOBACCONIST_POI),
                        holder -> holder.is(TOBACCONIST_POI),
                        ImmutableSet.of(),
                        ImmutableSet.of(),
                        SoundEvents.VILLAGER_WORK_LEATHERWORKER,
                        byLevel));
    }
}
