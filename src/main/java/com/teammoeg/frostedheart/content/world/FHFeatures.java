/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.world;

import java.util.List;
import java.util.function.Function;

import com.mojang.serialization.Codec;
import com.teammoeg.caupona.blocks.plants.BushLogBlock;
import com.teammoeg.caupona.worldgen.LeavingLogReplacer;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.world.features.OreSeamFeature;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.agriculture.WildRubberDandelionBlock;
import com.teammoeg.frostedheart.content.world.features.FHFossilFeature;
import com.teammoeg.frostedheart.content.world.features.CavePyrolusiteFeature;
import com.teammoeg.frostedheart.content.world.features.IceCaveSpringFeature;
import com.teammoeg.frostedheart.content.world.features.IceCaveSurfaceFeature;
import com.teammoeg.frostedheart.content.world.features.IceCaveLargeIceFeature;
import com.teammoeg.frostedheart.content.world.features.IceCaveSpikeFeature;
import com.teammoeg.frostedheart.content.world.features.IceCaveIceBlobFeature;
import com.teammoeg.frostedheart.content.world.features.IceCaveTrapFeature;
import com.teammoeg.frostedheart.content.world.features.IceCaveThinIceColumnFeature;
import com.teammoeg.frostedheart.content.world.features.IceCaveDecorationFeature;
import com.teammoeg.frostedheart.content.world.features.IceCaveSmallCrystalFeature;
import com.teammoeg.frostedheart.content.world.features.FallenLogConfig;
import com.teammoeg.frostedheart.content.world.features.FallenLogFeature;
import com.teammoeg.frostedheart.content.world.features.HotdogFoliagePlacer;
import com.teammoeg.frostedheart.content.world.features.ImprovedFreezeTopLayerFeature;
import com.teammoeg.frostedheart.content.world.features.ImprovedIceSpikeFeature;
import com.teammoeg.frostedheart.content.world.features.GarbagePatchFeature;
import com.teammoeg.frostedheart.content.world.features.LayeredDiskConfiguration;
import com.teammoeg.frostedheart.content.world.features.LayeredDiskFeature;
import com.teammoeg.frostedheart.content.world.features.ShrubTreeConfig;
import com.teammoeg.frostedheart.content.world.features.ShrubTreeFeature;
import com.teammoeg.frostedheart.content.world.features.SpacecraftFeature;
import com.teammoeg.frostedheart.content.world.features.deposit.DepositFeature;
import com.teammoeg.frostedheart.content.world.features.deposit.DepositRegions;
import com.teammoeg.frostedheart.content.world.features.deposit.DepositDensity;
import com.teammoeg.frostedheart.content.world.features.deposit.DepositBiomeSource;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.BootstapContext;
import net.minecraft.data.worldgen.features.FeatureUtils;
import net.minecraft.data.worldgen.placement.PlacementUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.random.SimpleWeightedRandomList;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.DiskFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FossilFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.DiskConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.LargeDripstoneConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomPatchConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.featuresize.TwoLayersFeatureSize;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacerType;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.feature.stateproviders.RandomizedIntStateProvider;
import net.minecraft.world.level.levelgen.feature.stateproviders.WeightedStateProvider;
import net.minecraft.world.level.levelgen.feature.trunkplacers.StraightTrunkPlacer;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.InSquarePlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.RarityFilter;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = FHMain.MODID, bus = net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.MOD)
@SuppressWarnings("unused")
public class FHFeatures {
    public static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(ForgeRegistries.FEATURES, FHMain.MODID);

    public static final RegistryObject<com.teammoeg.frostedheart.content.world.features.SaltpeterCrystalFeature> SALTPETER_CRYSTAL = register("saltpeter_crystal", com.teammoeg.frostedheart.content.world.features.SaltpeterCrystalFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<OreSeamFeature> ORE_SEAM = register("ore_seam", OreSeamFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<DepositFeature> DEPOSIT = register("deposit", DepositFeature::new, DepositFeature.Config.CODEC);

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void registerDepositCodecs(net.minecraftforge.registries.RegisterEvent event) {
        event.register(Registries.POINT_OF_INTEREST_TYPE, helper -> {
            for (var seam : FHBlocks.ORE_SEAMS)
                helper.register(new net.minecraft.resources.ResourceLocation(FHMain.MODID, seam.id()),
                        new net.minecraft.world.entity.ai.village.poi.PoiType(
                                java.util.Set.of(seam.marker().get().defaultBlockState()), 0, 1));
        });
        event.register(Registries.DENSITY_FUNCTION_TYPE, helper -> {
            helper.register(new net.minecraft.resources.ResourceLocation(FHMain.MODID, "deposit_regions"), DepositRegions.CODEC.codec());
            helper.register(new net.minecraft.resources.ResourceLocation(FHMain.MODID, "deposit_terrain"), DepositDensity.CODEC.codec());
        });
        event.register(Registries.BIOME_SOURCE, helper -> helper.register(
                new net.minecraft.resources.ResourceLocation(FHMain.MODID, "deposit_biomes"), DepositBiomeSource.CODEC));
    }

    public static final RegistryObject<ImprovedFreezeTopLayerFeature> FREEZE_TOP_LAYER = register("freeze_top_layer", ImprovedFreezeTopLayerFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<ImprovedIceSpikeFeature> ICE_SPIKES = register("ice_spikes", ImprovedIceSpikeFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<IceCaveSurfaceFeature> ICE_CAVE_SURFACE = register("ice_cave_surface", IceCaveSurfaceFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<IceCaveThinIceColumnFeature> ICE_CAVE_THIN_ICE_COLUMN = register("ice_cave_thin_ice_column", IceCaveThinIceColumnFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<IceCaveLargeIceFeature> ICE_CAVE_LARGE_ICE = register("ice_cave_large_ice", IceCaveLargeIceFeature::new, LargeDripstoneConfiguration.CODEC);
    public static final RegistryObject<IceCaveSpikeFeature> ICE_CAVE_SPIKE = register("ice_cave_spike", IceCaveSpikeFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<IceCaveIceBlobFeature> ICE_CAVE_ICE_BLOB = register("ice_cave_ice_blob", IceCaveIceBlobFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<IceCaveTrapFeature> ICE_CAVE_TRAP = register("ice_cave_trap", IceCaveTrapFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<IceCaveDecorationFeature> ICE_CAVE_DECORATION = register("ice_cave_decoration", IceCaveDecorationFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<IceCaveSmallCrystalFeature> ICE_CAVE_SMALL_CRYSTAL = register("ice_cave_small_crystal", IceCaveSmallCrystalFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<IceCaveSpringFeature> ICE_CAVE_SPRING = register("ice_cave_spring", IceCaveSpringFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<CavePyrolusiteFeature> CAVE_PYROLUSITE = register("cave_pyrolusite", CavePyrolusiteFeature::new, OreConfiguration.CODEC);
    public static final RegistryObject<com.teammoeg.frostedheart.content.world.features.IcicleFeature> ICICLE =
            register("icicle", com.teammoeg.frostedheart.content.world.features.IcicleFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<DiskFeature> DISK = register("disk", DiskFeature::new, DiskConfiguration.CODEC);
    public static final RegistryObject<GarbagePatchFeature> GARBAGE_PATCH = register("garbage_patch", GarbagePatchFeature::new, DiskConfiguration.CODEC);
    public static final RegistryObject<LayeredDiskFeature> LAYERED_DISK = register("layered_disk", LayeredDiskFeature::new, LayeredDiskConfiguration.CODEC);
    public static final RegistryObject<SpacecraftFeature> SPACECRAFT = register("spacecraft", SpacecraftFeature::new, NoneFeatureConfiguration.CODEC);
    public static final RegistryObject<FHFossilFeature> FH_FOSSIL = register("fossil", FHFossilFeature::new, FossilFeatureConfiguration.CODEC);
    public static final RegistryObject<FallenLogFeature> FALLEN_LOG = register("fallen_log", FallenLogFeature::new, FallenLogConfig.CODEC);
    public static final RegistryObject<ShrubTreeFeature> SHRUB_TREE = register("shrub_tree", ShrubTreeFeature::new, ShrubTreeConfig.CODEC);


    private static <C extends FeatureConfiguration, F extends Feature<C>> RegistryObject<F> register(String name, Function<Codec<C>, F> feature, Codec<C> codec)
    {
        return FEATURES.register(name, () -> feature.apply(codec));
    }

    public static final class FHPlacedFeatures
    {
        public static final ResourceKey<PlacedFeature> FREEZE_TOP_LAYER = key("freeze_top_layer");
        public static final ResourceKey<PlacedFeature> ICE_SPIKES = key("ice_spikes");
        public static final ResourceKey<PlacedFeature> ICE_PATCH = key("ice_patch");
        public static final ResourceKey<PlacedFeature> SNOW_PATCH = key("snow_patch");
        public static final ResourceKey<PlacedFeature> POWDER_SNOW_PATCH = key("powder_snow_patch");
        public static final ResourceKey<PlacedFeature> CLAY_PERMAFROST_PATCH = key("clay_permafrost_patch");
        public static final ResourceKey<PlacedFeature> GRAVEL_PERMAFROST_PATCH = key("gravel_permafrost_patch");
        public static final ResourceKey<PlacedFeature> SPACECRAFT = key("spacecraft");

        public static final ResourceKey<PlacedFeature> FH_FOSSIL = key("fossil");
        // public static final ResourceKey<PlacedFeature> THIN_ICE_PATCH = key("thin_ice_patch");
        public static final ResourceKey<PlacedFeature> WILD_RUBBER_DANDELION = key("wild_rubber_dandelion");

        private static ResourceKey<PlacedFeature> key(String name)
        {
            return ResourceKey.create(Registries.PLACED_FEATURE, FHMain.rl(name));
        }
        
        public static void bootstrap(BootstapContext<PlacedFeature> ctx){
            HolderGetter<ConfiguredFeature<?, ?>> featureLookup = ctx.lookup(Registries.CONFIGURED_FEATURE);
            Holder<ConfiguredFeature<?,?>> wildRubberDandelion = featureLookup.getOrThrow(FHConfiguredFeatures.WILD_RUBBER_DANDELION);
            
            PlacementUtils.register(ctx,WILD_RUBBER_DANDELION,wildRubberDandelion,
                    RarityFilter.onAverageOnceEvery(64),
                    InSquarePlacement.spread(),
                    PlacementUtils.HEIGHTMAP_WORLD_SURFACE,
                    BiomeFilter.biome());
        }
    }
    
    public static final class FHConfiguredFeatures{
        public static final ResourceKey<ConfiguredFeature<?, ?>> WILD_RUBBER_DANDELION = key("wild_rubber_dandelion");
        public static final ResourceKey<ConfiguredFeature<?, ?>> JACK_PINE_CFG = key("jack_pine");

        @SuppressWarnings("SameParameterValue")
        private static ResourceKey<ConfiguredFeature<?, ?>> key(String name){
            return ResourceKey.create(Registries.CONFIGURED_FEATURE, FHMain.rl(name));
        }
        
        public static void bootstrap(BootstapContext<ConfiguredFeature<?, ?>> ctx){
            FeatureUtils.register(ctx, WILD_RUBBER_DANDELION,Feature.RANDOM_PATCH,
                    new RandomPatchConfiguration(64,12,4,
                            PlacementUtils.onlyWhenEmpty(Feature.SIMPLE_BLOCK,
                                    new SimpleBlockConfiguration(
                                            new RandomizedIntStateProvider(
                                                    BlockStateProvider.simple(FHBlocks.WILD_RUBBER_DANDELION.get()),
                                                    WildRubberDandelionBlock.VARIANT,
                                                    UniformInt.of(0,2))))));

            BlockState grownState = FHBlocks.JACK_PINE.log().getDefaultState()
                    .setValue(BushLogBlock.FOILAGED, true)
                    .setValue(BushLogBlock.CDIRS[0], true)
                    .setValue(BushLogBlock.CDIRS[1], true)
                    .setValue(BushLogBlock.CDIRS[2], true)
                    .setValue(BushLogBlock.CDIRS[3], true);

            FeatureUtils.register(ctx, JACK_PINE_CFG, Feature.TREE, new TreeConfiguration.TreeConfigurationBuilder(BlockStateProvider.simple(FHBlocks.JACK_PINE.log().get()),
                            new StraightTrunkPlacer(2, 1, 0),
                            BlockStateProvider.simple(FHBlocks.JACK_PINE.leaves().get()),
                            new HotdogFoliagePlacer(ConstantInt.of(1), ConstantInt.of(0), 2),
                            new TwoLayersFeatureSize(1, 0, 1))
                    .decorators(List.of(new LeavingLogReplacer(BlockStateProvider.simple(grownState))))
                    .dirt(new WeightedStateProvider(
                            SimpleWeightedRandomList.<BlockState>builder()
                                    .add(FHBlocks.DIRT_PERMAFROST.get().defaultBlockState(), 1)
                                    .add(Blocks.SNOW_BLOCK.defaultBlockState(), 2)
                                    .build()
                    )).ignoreVines().build());
        }
    }

    public static class FHFoliagePlacerTypes {
        public static final DeferredRegister<FoliagePlacerType<?>> REGISTER =
                DeferredRegister.create(ForgeRegistries.FOLIAGE_PLACER_TYPES, FHMain.MODID);

        public static final RegistryObject<FoliagePlacerType<HotdogFoliagePlacer>> HOTDOG_FOLIAGE_PLACER =
                REGISTER.register("hotdog_foliage_placer", () -> new FoliagePlacerType<>(HotdogFoliagePlacer.CODEC));
    }

}
