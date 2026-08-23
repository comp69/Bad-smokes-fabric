package com.badsmokes.block;

import com.badsmokes.BadSmokes;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
// NOTE: if your mappings complain about Identifier's package/packageIO, see
// the other files which use net.minecraft.resources.Identifier successfully.
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public class ModBlocks {

    public static final ResourceKey<Block> TOBACCO_CROP_KEY =
            ResourceKey.create(BuiltInRegistries.BLOCK.key(),
                    Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "tobacco_crop"));

    public static final Block TOBACCO_CROP = Registry.register(
            BuiltInRegistries.BLOCK,
            TOBACCO_CROP_KEY,
            new TobaccoCropBlock(
                    Block.Properties.ofFullCopy(Blocks.WHEAT).setId(TOBACCO_CROP_KEY)));

    public static void initialize() {
        // Triggers static init
    }
}
