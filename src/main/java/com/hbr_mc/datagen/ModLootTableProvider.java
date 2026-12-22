package com.hbr_mc.datagen;

import com.hbr_mc.block.ModBlocks;
import com.hbr_mc.item.ModItems;
import net.fabricmc.fabric.api.datagen.v1.FabricDataOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricBlockLootTableProvider;
import net.minecraft.registry.RegistryWrapper;

import java.util.concurrent.CompletableFuture;

public class ModLootTableProvider extends FabricBlockLootTableProvider {
    public ModLootTableProvider(FabricDataOutput output, CompletableFuture<RegistryWrapper.WrapperLookup> registriesFuture) {
        super(output, registriesFuture);
    }

    @Override
    public void generate() {
        oreDrops(ModBlocks.CRYSTAL_ORE, ModItems.RAW_CRYSTAL);
        oreDrops(ModBlocks.DEEPSLATE_CRYSTAL_ORE, ModItems.RAW_CRYSTAL);
        addDrop(ModBlocks.ENERGY_ORE);
        addDrop(ModBlocks.CANCER_CARPET);
    }
}
