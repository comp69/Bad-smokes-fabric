package com.badsmokes.block;

import com.badsmokes.item.ModItems;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.CropBlock;

/** Wheat-style cannabis plant; drops buds + seeds via its loot table. */
public class CannabisCropBlock extends CropBlock {

    public CannabisCropBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected ItemLike getBaseSeedId() {
        return ModItems.CANNABIS_SEEDS;
    }
}
