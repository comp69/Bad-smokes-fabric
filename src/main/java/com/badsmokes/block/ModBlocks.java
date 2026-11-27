package com.badsmokes.block;

import com.badsmokes.BadSmokes;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.function.Function;

public class ModBlocks {

    public static final ResourceKey<Block> TOBACCO_CROP_KEY = key("tobacco_crop");

    public static final Block TOBACCO_CROP = Registry.register(
            BuiltInRegistries.BLOCK,
            TOBACCO_CROP_KEY,
            new TobaccoCropBlock(
                    Block.Properties.ofFullCopy(Blocks.WHEAT).setId(TOBACCO_CROP_KEY)));

    public static final Block DRYING_RACK = register("drying_rack", DryingRackBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.0f)
                    .sound(SoundType.WOOD).noOcclusion().ignitedByLava());

    public static final Block ROLLING_TABLE = register("rolling_table", RollingTableBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.0f)
                    .sound(SoundType.WOOD).noOcclusion().ignitedByLava());

    public static final Block HUMIDOR = register("humidor", HumidorBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BROWN).strength(1.5f)
                    .sound(SoundType.WOOD).noOcclusion());

    public static final Block ASHTRAY = register("ashtray", AshtrayBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(0.6f)
                    .sound(SoundType.DECORATED_POT).noOcclusion());

    public static final ResourceKey<Block> CANNABIS_CROP_KEY = key("cannabis_crop");

    public static final Block CANNABIS_CROP = Registry.register(
            BuiltInRegistries.BLOCK,
            CANNABIS_CROP_KEY,
            new CannabisCropBlock(
                    Block.Properties.ofFullCopy(Blocks.WHEAT).setId(CANNABIS_CROP_KEY)));

    public static final Block VENDING_MACHINE = register("vending_machine", VendingMachineBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(3.0f, 6.0f)
                    .sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(VendingMachineBlock.HALF)
                            == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER ? 10 : 5));

    public static final Block BUTT_LITTER = register("butt_litter", ButtLitterBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE).instabreak()
                    .sound(SoundType.MOSS_CARPET).noOcclusion().noCollision().replaceable()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY));

    public static final Block SLOT_MACHINE = register("slot_machine", SlotMachineBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(4.0f, 1200.0f)
                    .sound(SoundType.METAL).noOcclusion()
                    .lightLevel(s -> s.getValue(SlotMachineBlock.SPINNING) ? 12 : 7));

    private static ResourceKey<Block> key(String name) {
        return ResourceKey.create(BuiltInRegistries.BLOCK.key(),
                Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, name));
    }

    private static Block register(String name, Function<BlockBehaviour.Properties, Block> factory,
                                  BlockBehaviour.Properties props) {
        ResourceKey<Block> k = key(name);
        return Registry.register(BuiltInRegistries.BLOCK, k, factory.apply(props.setId(k)));
    }

    public static void initialize() {
        // Triggers static init
    }
}
