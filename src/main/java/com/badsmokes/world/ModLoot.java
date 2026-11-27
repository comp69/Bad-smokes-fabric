package com.badsmokes.world;

import com.badsmokes.item.ModItems;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.EmptyLootItem;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.storage.loot.providers.number.ints.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.ints.UniformGenerator;

import java.util.Set;

/**
 * A little contraband in village houses and shipwreck supply chests, and
 * seeds from wild grass so the whole thing can be started in survival:
 * breaking grass / ferns sometimes drops Tobacco Seeds (about 1 in 12) or,
 * more rarely, Cannabis Seeds (about 1 in 40).
 */
public final class ModLoot {

    private ModLoot() {}

    private static final Set<ResourceKey<LootTable>> HOUSES = Set.of(
            BuiltInLootTables.VILLAGE_PLAINS_HOUSE, BuiltInLootTables.VILLAGE_DESERT_HOUSE,
            BuiltInLootTables.VILLAGE_SAVANNA_HOUSE, BuiltInLootTables.VILLAGE_TAIGA_HOUSE,
            BuiltInLootTables.VILLAGE_SNOWY_HOUSE);

    private static Set<ResourceKey<LootTable>> grass;

    private static Set<ResourceKey<LootTable>> grass() {
        if (grass == null) {
            java.util.HashSet<ResourceKey<LootTable>> g = new java.util.HashSet<>();
            for (net.minecraft.world.level.block.Block b : new net.minecraft.world.level.block.Block[]{
                    net.minecraft.world.level.block.Blocks.SHORT_GRASS,
                    net.minecraft.world.level.block.Blocks.TALL_GRASS,
                    net.minecraft.world.level.block.Blocks.FERN,
                    net.minecraft.world.level.block.Blocks.LARGE_FERN}) {
                b.getLootTable().ifPresent(g::add);
            }
            grass = g;
        }
        return grass;
    }

    public static void initialize() {
        LootTableEvents.MODIFY.register((key, table, source, registries) -> {
            if (!source.isBuiltin()) return;
            if (grass().contains(key)) {
                table.withPool(LootPool.lootPool().setRolls(Holder.direct(new ConstantValue(1)))
                        .when(net.minecraft.world.level.storage.loot.predicates
                                .LootItemRandomChanceCondition.randomChance(0.08f))
                        .add(LootItem.lootTableItem(ModItems.TOBACCO_SEEDS)));
                table.withPool(LootPool.lootPool().setRolls(Holder.direct(new ConstantValue(1)))
                        .when(net.minecraft.world.level.storage.loot.predicates
                                .LootItemRandomChanceCondition.randomChance(0.025f))
                        .add(LootItem.lootTableItem(ModItems.CANNABIS_SEEDS)));
                return;
            }
            if (HOUSES.contains(key)) {
                table.withPool(LootPool.lootPool().setRolls(Holder.direct(new ConstantValue(1)))
                        .add(EmptyLootItem.emptyItem().setWeight(10))
                        .add(item(ModItems.TOBACCO_SEEDS, 1, 4, 8))
                        .add(item(ModItems.MATCHES, 2, 6, 6))
                        .add(item(ModItems.CIGARETTE, 1, 3, 5))
                        .add(item(ModItems.ROLLING_PAPER, 2, 8, 4))
                        .add(item(ModItems.CIGARETTE_PACK, 1, 1, 1))
                        .add(item(ModItems.CANNABIS_SEEDS, 1, 2, 2)));
            } else if (key.equals(BuiltInLootTables.SHIPWRECK_SUPPLY)) {
                table.withPool(LootPool.lootPool().setRolls(Holder.direct(new ConstantValue(1)))
                        .add(EmptyLootItem.emptyItem().setWeight(6))
                        .add(item(ModItems.CIGAR, 1, 2, 5))
                        .add(item(ModItems.DRIED_TOBACCO, 2, 5, 5))
                        .add(item(ModItems.CUBAN_CIGAR, 1, 1, 1))
                        .add(item(ModItems.LIGHTER, 1, 1, 1)));
            }
        });
    }

    private static net.minecraft.world.level.storage.loot.entries.UniformContainerBase.Builder<?> item(ItemLike item, int min, int max, int weight) {
        return LootItem.lootTableItem(item).setWeight(weight)
                .apply(SetItemCountFunction.setCount(Holder.direct(new UniformGenerator(
                        Holder.direct(new ConstantValue(min)), Holder.direct(new ConstantValue(max))))));
    }
}
