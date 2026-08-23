package com.badsmokes.block;

import net.minecraft.world.level.block.CropBlock;

/**
 * Wheat-style tobacco plant. The seed-drop itself is handled by the loot
 * table JSON, so no method override is required.
 */
public class TobaccoCropBlock extends CropBlock {

    public TobaccoCropBlock(Properties properties) {
        super(properties);
    }
}
