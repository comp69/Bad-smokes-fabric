package com.badsmokes.block.entity;

import com.badsmokes.BadSmokes;
import com.badsmokes.block.ModBlocks;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {

    private ModBlockEntities() {}

    public static final BlockEntityType<SlotMachineBlockEntity> SLOT_MACHINE = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            Identifier.fromNamespaceAndPath(BadSmokes.MOD_ID, "slot_machine"),
            FabricBlockEntityTypeBuilder.create(SlotMachineBlockEntity::new, ModBlocks.SLOT_MACHINE).build());

    public static void initialize() {
        // Triggers static init
    }
}
