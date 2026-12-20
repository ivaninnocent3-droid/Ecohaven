package io.github.ivaninnocent3_droid.ecohaven;

import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.core.registries.Registries;

public class EcohavenDataGenerator implements DataGeneratorEntrypoint {

    @Override
    public void onInitializeDataGenerator(FabricDataGenerator fabricDataGenerator) {
        // These custom types must be available in the independent datagen JVM.
        GroundObjectFeature.register();
        GroundMaterialProcessor.register();
        TreeBaseProcessor.register();
        io.github.ivaninnocent3_droid.ecohaven.coast.CoastalTreeFilter.register();
        io.github.ivaninnocent3_droid.ecohaven.coast.CoastalScrubFeature.register();
        FabricDataGenerator.Pack pack = fabricDataGenerator.createPack();
        pack.addProvider(EcohavenWorldgenProvider::new);
    }

    @Override
    public void buildRegistry(RegistrySetBuilder registryBuilder) {
        registryBuilder.add(Registries.FEATURE, EcohavenWorldFeatures::configure);
        registryBuilder.add(Registries.PLACED_FEATURE, EcohavenWorldPlacedFeatures::configure);
    }
}
