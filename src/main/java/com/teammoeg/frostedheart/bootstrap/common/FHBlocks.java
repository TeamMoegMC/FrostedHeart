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

package com.teammoeg.frostedheart.bootstrap.common;

import com.teammoeg.frostedheart.content.world.PileBlock;
import com.teammoeg.frostedheart.content.climate.block.sensor.*;

import com.teammoeg.frostedheart.content.town.buildings.dispatch.*;
import com.google.common.collect.ImmutableMap;
import com.simibubi.create.AllTags;
import com.teammoeg.caupona.CPTags;
import com.teammoeg.caupona.worldgen.DefaultTreeGrower;
import com.teammoeg.chorda.block.CDirectionalFacingBlock;
import com.teammoeg.chorda.block.CDirectionalRotatableBlock;
import com.teammoeg.chorda.util.CFunctionUtils;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.client.FHTabs;
import com.teammoeg.frostedheart.bootstrap.reference.FHFoodProperties;
import com.teammoeg.frostedheart.bootstrap.reference.FHProps;
import com.teammoeg.frostedheart.bootstrap.reference.FHTags;
import com.teammoeg.frostedheart.content.agriculture.FertilizedDirt;
import com.teammoeg.frostedheart.content.agriculture.FertilizedFarmlandBlock;
import com.teammoeg.frostedheart.content.agriculture.Fertilizer.FertilizerType;
import com.teammoeg.frostedheart.content.agriculture.RubberDandelionBlock;
import com.teammoeg.frostedheart.content.agriculture.RyeBlock;
import com.teammoeg.frostedheart.content.agriculture.WhiteTurnipBlock;
import com.teammoeg.frostedheart.content.agriculture.WildRubberDandelionBlock;
import com.teammoeg.frostedheart.content.climate.block.CooledMagmaBlock;
import com.teammoeg.frostedheart.content.climate.snowyleaves.SnowyLeavesBlock;
import com.teammoeg.frostedheart.content.climate.block.LayeredThinIceBlock;
import com.teammoeg.frostedheart.content.climate.block.ThinIceBlock;
import com.teammoeg.frostedheart.content.climate.block.IcicleBlock;
import com.teammoeg.frostedheart.content.climate.block.EaveIcicleBlock;
import com.teammoeg.frostedheart.content.climate.block.wardrobe.WardrobeBlock;
import com.teammoeg.frostedheart.content.climate.block.stove.CassetteStoveBlock;
import com.teammoeg.frostedheart.content.climate.block.stove.IronRoomStoveBlock;
import com.teammoeg.frostedheart.content.climate.player.thermalitem.ThermalReservoirBlock;
import com.teammoeg.frostedheart.content.climate.player.thermalitem.WarmStoneItem;
import com.teammoeg.frostedheart.content.climate.player.thermalitem.WearableThermalProfile;
import com.teammoeg.frostedheart.content.decoration.*;
import com.teammoeg.frostedheart.content.incubator.HeatIncubatorBlock;
import com.teammoeg.frostedheart.content.incubator.IncubatorBlock;
import com.teammoeg.frostedheart.content.robotics.logistics.LogisticChestBlock;
import com.teammoeg.frostedheart.content.robotics.logistics.workers.NetworkCoreTileEntity;
import com.teammoeg.frostedheart.content.robotics.logistics.workers.RequesterTileEntity;
import com.teammoeg.frostedheart.content.robotics.logistics.workers.StorageTileEntity;
import com.teammoeg.frostedheart.content.robotics.logistics.workers.SupplierTileEntity;
import com.teammoeg.frostedheart.content.steamenergy.HeatPipeBlock;
import com.teammoeg.frostedheart.content.steamenergy.charger.ChargerBlock;
import com.teammoeg.frostedheart.content.steamenergy.creative.CreativeHeaterBlock;
import com.teammoeg.frostedheart.content.steamenergy.debug.DebugHeaterBlock;
import com.teammoeg.frostedheart.content.steamenergy.fountain.FountainBlock;
import com.teammoeg.frostedheart.content.steamenergy.fountain.FountainNozzleBlock;
import com.teammoeg.frostedheart.content.steamenergy.sauna.SaunaBlock;
import com.teammoeg.frostedheart.content.steamenergy.steamcore.SteamCoreBlock;
import com.teammoeg.frostedheart.content.town.block.AbstractTownBuildingBlock;
import com.teammoeg.frostedheart.content.town.buildings.house.HouseBlock;
import com.teammoeg.frostedheart.content.town.buildings.hunting.HuntingBaseBlock;
import com.teammoeg.frostedheart.content.town.buildings.logistics.TransportStationBlock;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteBlock;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBaseBlock;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBlock;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseBlock;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseInterfaceBlock;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseLevelEmitterBlock;
import com.teammoeg.frostedheart.content.town.transport.P2PTerminalRole;
import com.teammoeg.frostedheart.content.town.transport.device.P2PTerminalBlock;
import com.teammoeg.frostedheart.content.utility.gunpowderbarrel.GunpowderBarrelBlock;
import com.teammoeg.frostedheart.content.utility.gunpowderbarrel.GunpowderBarrelItem;
import com.teammoeg.frostedheart.content.utility.incinerator.GasVentBlock;
import com.teammoeg.frostedheart.content.utility.incinerator.OilBurnerBlock;
import com.teammoeg.frostedheart.content.utility.vawt.VAWTBlock;
import com.teammoeg.frostedheart.content.utility.vawt.VAWTItem;
import com.teammoeg.frostedheart.content.world.FHFeatures;
import com.teammoeg.frostedheart.infrastructure.gen.FHBlockStateGen;
import com.teammoeg.frostedheart.infrastructure.gen.FHLootGen;
import com.teammoeg.frostedheart.item.FHBlockItem;
import com.teammoeg.frostedheart.util.FUtils;
import com.tterrag.registrate.providers.ProviderType;
import com.tterrag.registrate.providers.loot.RegistrateBlockLootTables;
import com.tterrag.registrate.util.entry.BlockEntry;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.tterrag.registrate.util.nullness.NonNullSupplier;
import net.minecraft.advancements.critereon.StatePropertiesPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.data.loot.packs.VanillaBlockLoot;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import blusunrize.immersiveengineering.api.EnumMetals;
import blusunrize.immersiveengineering.common.register.IEBlocks;
import com.simibubi.create.AllBlocks;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.ApplyBonusCount;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemBlockStatePropertyCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraftforge.common.Tags;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.HashMap;
import java.util.List;
import com.teammoeg.frostedheart.content.world.OreSeam;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import static com.teammoeg.frostedheart.FHMain.REGISTRATE;
import static com.teammoeg.frostedheart.infrastructure.gen.FHBlockStateGen.*;
import static com.teammoeg.frostedheart.infrastructure.gen.FHTagGen.*;
import static net.minecraft.world.level.block.Blocks.*;

@SuppressWarnings("unused")
public class FHBlocks {

    public static final BlockEntry<ThermalReservoirBlock> WARM_STONE = REGISTRATE
            .block("warm_stone", ThermalReservoirBlock::new)
            .properties(p -> p.strength(0.3F).sound(SoundType.STONE).noOcclusion()
                    .pushReaction(PushReaction.DESTROY))
            .blockstate(FHBlockStateGen.existed())
            .lang("Warm Stone")
            .loot(RegistrateBlockLootTables::dropSelf)
            .item((block, properties) -> new WarmStoneItem(
                    block, properties, WearableThermalProfile.WARM_STONE_DEFAULT))
            .tag(FHTags.Items.CURIOS_WARM_STONE.tag)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Warm Stone")
            .build()
            .register();
    public static final BlockEntry<ThermalReservoirBlock> HOT_WATER_BAG = REGISTRATE
            .block("hot_water_bag", ThermalReservoirBlock::new)
            .properties(p -> p.strength(0.2F).sound(SoundType.WOOL).noOcclusion()
                    .pushReaction(PushReaction.DESTROY))
            .blockstate(FHBlockStateGen.existed())
            .lang("Hot Water Bag")
            .loot(RegistrateBlockLootTables::dropSelf)
            .item((block, properties) -> new WarmStoneItem(
                    block, properties, WearableThermalProfile.HOT_WATER_BAG_DEFAULT))
            .tag(FHTags.Items.CURIOS_WARM_STONE.tag)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Hot Water Bag")
            .build()
            .register();

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, FHMain.MODID);
    public static final RegistryObject<com.teammoeg.frostedheart.content.town.pattern.PatternWorkbenchBlock> PATTERN_WORKBENCH = register("pattern_workbench", com.teammoeg.frostedheart.content.town.pattern.PatternWorkbenchBlock::new, block -> new net.minecraft.world.item.BlockItem(block, new net.minecraft.world.item.Item.Properties()));

    @Deprecated
    protected static <T extends Block> RegistryObject<T> register(String name, Supplier<T> block, String itemName, Function<T, Item> item) {
        RegistryObject<T> blk = BLOCKS.register(name, block);
        FHItems.ITEMS.register(itemName, () -> item.apply(blk.get()));
        return blk;
    }

    @Deprecated
    protected static <T extends Block> RegistryObject<T> register(String name, Supplier<T> block) {
        return register(name, block, name, FHBlockItem::new);
    }

    @Deprecated
    protected static <T extends Block> RegistryObject<T> register(String name, Supplier<T> block, Function<T, Item> item) {
        return register(name, block, name, item);
    }

    private static boolean never(BlockState state, BlockGetter getter, BlockPos pos) {
        return false;
    }

    static {
        REGISTRATE.setCreativeTab(FHTabs.NATURAL_BLOCKS);
    }

    public static final BlockEntry<Block> RUSTED_SHEETMETAL = rustedSheetmetal("rusted_sheetmetal", "Rusted Sheet Metal");
    public static final BlockEntry<Block> HEAVILY_RUSTED_SHEETMETAL = rustedSheetmetal("heavily_rusted_sheetmetal", "Heavily Rusted Sheet Metal");

    private static BlockEntry<Block> rustedSheetmetal(String id, String name) {
        return REGISTRATE.block(id, Block::new)
                .properties(p -> p.strength(3.0F, 1.5F).sound(SoundType.METAL))
                .transform(pickaxeOnly())
                .lang(name)
                .loot((lt, block) -> lt.add(block, LootTable.lootTable()
                        .withPool(LootPool.lootPool().when(LootItemRandomChanceCondition.randomChance(0.8F))
                                .add(LootItem.lootTableItem(FHItems.IRON_PLATING.get())))))
                .simpleItem()
                .register();
    }

    public static final BlockEntry<PileBlock> SCRAP_METAL_PILE = REGISTRATE.block("scrap_metal_pile", PileBlock::new)
            .properties(p -> p.strength(3.0F, 1.5F).sound(SoundType.COPPER))
            .transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.existed())
            .lang("Scrap Metal Pile")
            .loot((lt, block) -> lt.add(block, LootTable.lootTable()
                    .withPool(LootPool.lootPool().when(LootItemRandomChanceCondition.randomChance(0.75F))
                            .add(LootItem.lootTableItem(FHItems.IRON_PARTS.get()))
                            .add(LootItem.lootTableItem(FHItems.IRON_PLATING.get()))
                            .add(LootItem.lootTableItem(FHItems.IRON_FENCE_REMAINS.get()))
                            .add(LootItem.lootTableItem(FHItems.IRON_TRUSS_REMAINS.get())))
                    .withPool(LootPool.lootPool().when(LootItemRandomChanceCondition.randomChance(0.25F))
                            .add(LootItem.lootTableItem(FHItems.RUSTED_IRON_INGOT.get()))
                            .add(LootItem.lootTableItem(FHItems.RUSTED_COPPER_INGOT.get()))
                            .add(LootItem.lootTableItem(FHItems.GRAY_TIN_INGOT.get())))))
            .item().model(FHBlockStateGen.existingItemModel()).build().register();

    public static final BlockEntry<PileBlock> SCRAP_WOOD_PILE = REGISTRATE.block("scrap_wood_pile", PileBlock::new)
            .properties(p -> p.strength(2.0F, 1.0F).sound(SoundType.WOOD))
            .transform(axeOnly())
            .blockstate(FHBlockStateGen.existed())
            .lang("Scrap Wood Pile")
            .loot((lt, block) -> lt.add(block, LootTable.lootTable()
                    .withPool(LootPool.lootPool().when(LootItemRandomChanceCondition.randomChance(0.5F))
                            .add(LootItem.lootTableItem(FHItems.SAWDUST.get())
                                    .apply(SetItemCountFunction.setCount(UniformGenerator.between(1, 4)))))
                    .withPool(LootPool.lootPool().when(LootItemRandomChanceCondition.randomChance(0.3F))
                            .add(LootItem.lootTableItem(Items.OAK_PLANKS)))))
            .item().model(FHBlockStateGen.existingItemModel()).build().register();

    public static final BlockEntry<PileBlock> GARBAGE_PILE = REGISTRATE.block("garbage_pile", PileBlock::new)
            .properties(p -> p.strength(0.8F).sound(SoundType.GRAVEL))
            .tag(BlockTags.MINEABLE_WITH_SHOVEL)
            .blockstate(FHBlockStateGen.existed())
            .lang("Garbage Pile")
            .loot((lt, block) -> lt.add(block, LootTable.lootTable()
                    .withPool(LootPool.lootPool().when(LootItemRandomChanceCondition.randomChance(0.8F))
                            .add(LootItem.lootTableItem(Items.COARSE_DIRT)))
                    .withPool(LootPool.lootPool().when(LootItemRandomChanceCondition.randomChance(0.35F))
                            .add(LootItem.lootTableItem(FHItems.ANTIFREEZE.get()))
                            .add(LootItem.lootTableItem(FHItems.ENGINE_OIL.get()))
                            .add(LootItem.lootTableItem(FHItems.RUST_REMOVER.get()))
                            .add(LootItem.lootTableItem(FHItems.SILICONE_GREASE.get()))
                            .add(LootItem.lootTableItem(FHItems.THINNER.get())))
                    .withPool(LootPool.lootPool().when(LootItemRandomChanceCondition.randomChance(0.03F))
                            .add(LootItem.lootTableItem(FHItems.packed_nuts.get()))
                            .add(LootItem.lootTableItem(FHItems.compressed_biscuits_pack.get()))
                            .add(LootItem.lootTableItem(FHItems.dried_vegetables.get())))))
            .item().model(FHBlockStateGen.existingItemModel()).build().register();

    public static final BlockEntry<IcicleBlock> ICICLE = REGISTRATE.block("icicle", IcicleBlock::new)
            .properties(p -> p.mapColor(MapColor.ICE).randomTicks().strength(.25F).sound(SoundType.GLASS)
                    .noOcclusion().pushReaction(PushReaction.DESTROY)
                    .isRedstoneConductor(FHBlocks::never).isValidSpawn((state, level, pos, type) -> false))
            .blockstate(FHBlockStateGen.icicle())
            .lang("Icicle")
            .loot((lt, block) -> lt.add(block, RegistrateBlockLootTables.createSilkTouchDispatchTable(block, LootItem.lootTableItem(FHItems.ICE_CHIP.get()))))
            .item().model((c, p) -> p.withExistingParent(c.getName(), p.modLoc("block/icicle_tip")))
            .build().register();

    public static final BlockEntry<EaveIcicleBlock> EAVE_ICICLES = REGISTRATE.block("eave_icicles", EaveIcicleBlock::new)
            .initialProperties(ICICLE::get)
            .properties(p -> p.randomTicks())
            .blockstate(FHBlockStateGen.eaveIcicles())
            .lang("Eave Icicles")
            .loot((lt, block) -> lt.add(block, RegistrateBlockLootTables.createSilkTouchDispatchTable(block, LootItem.lootTableItem(FHItems.ICE_CHIP.get()))))
            .item().model((c, p) -> p.withExistingParent(c.getName(), p.modLoc("block/eave_icicles")))
            .build().register();

    public static final BlockEntry<AmethystClusterBlock> SALTPETER_CRYSTAL = REGISTRATE.block("saltpeter_crystal", p -> new AmethystClusterBlock(5, 3, p))
            .properties(p -> p.strength(0.5F).sound(SoundType.CALCITE).noOcclusion())
            .tag(BlockTags.MINEABLE_WITH_PICKAXE)
            .blockstate(FHBlockStateGen.existed())
            .loot((lt, b) -> lt.dropOther(b, FHItems.SALTPETER_SOIL.get()))
            .item().model(FHBlockStateGen.existingItemModel()).build().register();

    public static final BlockEntry<Block> SALTPETER_ROCK = REGISTRATE.block("saltpeter_rock", Block::new)
            .initialProperties(() -> Blocks.STONE).transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.existed())
            .loot((lt, b) -> lt.dropOther(b, FHItems.SALTPETER_SOIL.get()))
            .item().model(FHBlockStateGen.existingItemModel()).build().register();

    public static final BlockEntry<Block> SALTPETER_ORE = REGISTRATE.block("saltpeter_ore", Block::new)
            .initialProperties(() -> Blocks.SANDSTONE).transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.existed())
            .loot((lt, b) -> lt.dropOther(b, FHItems.SALTPETER_SOIL.get()))
            .item().model(FHBlockStateGen.existingItemModel()).build().register();

    public static final BlockEntry<AmethystClusterBlock> ICE_CRYSTAL = REGISTRATE.block("ice_crystal", p -> new AmethystClusterBlock(7, 3, p))
            .properties(p -> p.mapColor(MapColor.ICE).strength(0.5F).sound(SoundType.GLASS)
                    .noOcclusion().lightLevel(state -> 1))
            .tag(BlockTags.MINEABLE_WITH_PICKAXE)
            .blockstate(FHBlockStateGen.existed())
            .lang("Ice Crystal")
            .loot((lt, block) -> lt.add(block, RegistrateBlockLootTables.createSilkTouchOnlyTable(block)))
            .item().model(FHBlockStateGen.existingItemModel())
            .build().register();

    public static final BlockEntry<AmethystClusterBlock> LARGE_ICE_CRYSTAL = REGISTRATE.block("large_ice_crystal", p -> new AmethystClusterBlock(14, 1, p))
            .properties(p -> p.mapColor(MapColor.ICE).strength(0.5F).sound(SoundType.GLASS)
                    .noOcclusion().lightLevel(state -> 3))
            .tag(BlockTags.MINEABLE_WITH_PICKAXE)
            .blockstate(FHBlockStateGen.existed())
            .lang("Large Ice Crystal")
            .loot((lt, block) -> lt.add(block, RegistrateBlockLootTables.createSilkTouchOnlyTable(block)))
            .item().model(FHBlockStateGen.existingItemModel())
            .build().register();

    public static final BlockEntry<Block> GLOWSTONE_CRYSTAL = REGISTRATE.block("glowstone_crystal", Block::new)
            .properties(p -> p.mapColor(MapColor.COLOR_YELLOW).strength(0.5F).sound(SoundType.GLASS)
                    .noOcclusion().lightLevel(state -> 12))
            .color(() -> () -> (state, level, pos, tintIndex) -> 0xE9D78A)
            .blockstate(FHBlockStateGen.existed())
            .lang("Glowstone Crystal")
            .loot((lt, block) -> lt.add(block, LootTable.lootTable().withPool(
                    LootPool.lootPool().setRolls(ConstantValue.exactly(1)).add(
                            LootItem.lootTableItem(FHItems.GLOWSTONE_SHARD.get())
                                    .apply(SetItemCountFunction.setCount(ConstantValue.exactly(2)))))))
            .item().model(FHBlockStateGen.existingItemModel())
            .color(() -> () -> (stack, tintIndex) -> 0xE9D78A)
            .build().register();

    public static final BlockEntry<Block> HYDROTHERMAL_ROCK = REGISTRATE.block("hydrothermal_rock", Block::new)
            .properties(p -> p.mapColor(MapColor.COLOR_GRAY).strength(1.5F).sound(SoundType.STONE))
            .blockstate(FHBlockStateGen.existed())
            .lang("Hydrothermal Rock")
            .loot(RegistrateBlockLootTables::dropSelf)
            .item().model(FHBlockStateGen.existingItemModel())
            .build().register();

    // thin_ice
    public static final BlockEntry<ThinIceBlock> THIN_ICE_BLOCK = REGISTRATE.block("thin_ice", ThinIceBlock::new)
            .properties(p -> p.mapColor(MapColor.ICE).friction(0.98F).randomTicks()
                    .strength(0.25F).sound(SoundType.GLASS).noOcclusion()
                    .isValidSpawn((state, getter, pos, type) -> type == EntityType.POLAR_BEAR)
                    .isRedstoneConductor(FHBlocks::never))
            .tag(BlockTags.ICE, BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON)
            .tag(BlockTags.MINEABLE_WITH_PICKAXE)
            .blockstate(FHBlockStateGen.thinIce(false))
            .lang("Thin Ice Block")
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.ICE_CHIP.get(), ConstantValue.exactly(4))))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();
    public static final BlockEntry<Block> FIRM_ICE_BLOCK = REGISTRATE.block("firm_ice", Block::new)
            .properties(p -> p.mapColor(MapColor.SNOW).friction(0.989F).randomTicks()
                    .strength(4.0F).sound(SoundType.GLASS)
                    .isValidSpawn((state, getter, pos, type) -> type == EntityType.POLAR_BEAR)
                    .isRedstoneConductor(FHBlocks::never))
            .blockstate(FHBlockStateGen.existed())
            .tag(BlockTags.ICE, BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON)
            .tag(BlockTags.MINEABLE_WITH_PICKAXE)
            .lang("Firm Ice Block")
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.ICE_CHIP.get(), ConstantValue.exactly(4))))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();
    // Condensed ore blocks
    public static final BlockEntry<Block> BESNOWED_DEBRIS_BLOCK = REGISTRATE.block("besnowed_debris_block", Block::new)
            .properties(p -> p.mapColor(MapColor.SNOW).strength(0.2F).sound(SoundType.SNOW))
            .tag(BlockTags.MINEABLE_WITH_SHOVEL)
            .tag(BlockTags.SNOW)
            .tag(BlockTags.OVERWORLD_CARVER_REPLACEABLES)
            .blockstate(FHBlockStateGen.simpleCubeAllRandom("besnowed_debris", 3, false))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, Items.SNOWBALL, ConstantValue.exactly(4))))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            
            .build()
            .register();
    public static final BlockEntry<Block> BESNOWED_TWIGS_BLOCK = REGISTRATE.block("besnowed_twigs_block", Block::new)
            .properties(p -> p.mapColor(MapColor.SNOW).strength(0.2F).sound(SoundType.SNOW))
            .tag(BlockTags.MINEABLE_WITH_SHOVEL)
            .tag(BlockTags.SNOW)
            .tag(BlockTags.OVERWORLD_CARVER_REPLACEABLES)
            .blockstate(FHBlockStateGen.simpleCubeAllRandom("besnowed_twigs", 3, false))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, Items.SNOWBALL, ConstantValue.exactly(4))))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();
    public static final BlockEntry<Block> CONDENSED_IRON_ORE_BLOCK = REGISTRATE.block("condensed_iron_ore_block", Block::new)
            .properties(p -> p.mapColor(MapColor.SNOW).strength(0.2F).sound(SoundType.SNOW))
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/condensed_iron_ore"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.CONDENSED_BALL_IRON_ORE.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .lang("Iron Aeroslit Block")
            .register();
    public static final BlockEntry<Block> CONDENSED_COPPER_ORE_BLOCK = REGISTRATE.block("condensed_copper_ore_block", Block::new)
            .properties(p -> p.mapColor(MapColor.SNOW).strength(0.2F).sound(SoundType.SNOW))
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/condensed_copper_ore"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.CONDENSED_BALL_COPPER_ORE.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .lang("Copper Aeroslit Block")
            .register();
    public static final BlockEntry<Block> CONDENSED_GOLD_ORE_BLOCK = REGISTRATE.block("condensed_gold_ore_block", Block::new)
            .properties(p -> p.mapColor(MapColor.SNOW).strength(0.2F).sound(SoundType.SNOW))
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/condensed_gold_ore"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.CONDENSED_BALL_GOLD_ORE.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .lang("Gold Aeroslit Block")
            .register();
    public static final BlockEntry<Block> CONDENSED_ZINC_ORE_BLOCK = REGISTRATE.block("condensed_zinc_ore_block", Block::new)
            .properties(p -> p.mapColor(MapColor.SNOW).strength(0.2F).sound(SoundType.SNOW))
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/condensed_zinc_ore"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.CONDENSED_BALL_ZINC_ORE.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .lang("Zinc Aeroslit Block")
            .register();
    public static final BlockEntry<Block> CONDENSED_SILVER_ORE_BLOCK = REGISTRATE.block("condensed_silver_ore_block", Block::new)
            .properties(p -> p.mapColor(MapColor.SNOW).strength(0.2F).sound(SoundType.SNOW))
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/condensed_silver_ore"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.CONDENSED_BALL_SILVER_ORE.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .lang("Silver Aeroslit Block")
            .register();
    public static final BlockEntry<Block> CONDENSED_TIN_ORE_BLOCK = REGISTRATE.block("condensed_tin_ore_block", Block::new)
            .properties(p -> p.mapColor(MapColor.SNOW).strength(0.2F).sound(SoundType.SNOW))
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/condensed_tin_ore"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.CONDENSED_BALL_TIN_ORE.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .lang("Tin Aeroslit Block")
            .register();
    public static final BlockEntry<Block> CONDENSED_PYRITE_ORE_BLOCK = REGISTRATE.block("condensed_pyrite_ore_block", Block::new)
            .properties(p -> p.mapColor(MapColor.SNOW).strength(0.2F).sound(SoundType.SNOW))
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/condensed_pyrite_ore"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.CONDENSED_BALL_PYRITE_ORE.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .lang("Pyrite Aeroslit Block")
            .register();
    public static final BlockEntry<Block> CONDENSED_NICKEL_ORE_BLOCK = REGISTRATE.block("condensed_nickel_ore_block", Block::new)
            .properties(p -> p.mapColor(MapColor.SNOW).strength(0.2F).sound(SoundType.SNOW))
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/condensed_nickel_ore"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.CONDENSED_BALL_NICKEL_ORE.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .register();
    public static final BlockEntry<Block> CONDENSED_LEAD_ORE_BLOCK = REGISTRATE.block("condensed_lead_ore_block", Block::new)
            .properties(p -> p.mapColor(MapColor.SNOW).strength(0.2F).sound(SoundType.SNOW))
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/condensed_lead_ore"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.CONDENSED_BALL_LEAD_ORE.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .lang("Lead Aeroslit Block")
            .register();

    // sludge blocks
    public static final BlockEntry<Block> IRON_SLUDGE_BLOCK = REGISTRATE.block("iron_sludge_block", Block::new)
            .properties(p -> p.mapColor(MapColor.DIRT).strength(0.2F).sound(SoundType.MUD))
            .tag(FHTags.Blocks.SLUDGE.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/iron_sludge"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.IRON_SLURRY.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .register();
    public static final BlockEntry<Block> COPPER_SLUDGE_BLOCK = REGISTRATE.block("copper_sludge_block", Block::new)
            .properties(p -> p.mapColor(MapColor.DIRT).strength(0.2F).sound(SoundType.MUD))
            .tag(FHTags.Blocks.SLUDGE.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/copper_sludge"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.COPPER_SLURRY.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .register();
    public static final BlockEntry<Block> GOLD_SLUDGE_BLOCK = REGISTRATE.block("gold_sludge_block", Block::new)
            .properties(p -> p.mapColor(MapColor.DIRT).strength(0.2F).sound(SoundType.MUD))
            .tag(FHTags.Blocks.SLUDGE.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/gold_sludge"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.GOLD_SLURRY.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .register();
    public static final BlockEntry<Block> ZINC_SLUDGE_BLOCK = REGISTRATE.block("zinc_sludge_block", Block::new)
            .properties(p -> p.mapColor(MapColor.DIRT).strength(0.2F).sound(SoundType.MUD))
            .tag(FHTags.Blocks.SLUDGE.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/zinc_sludge"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.ZINC_SLURRY.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .register();
    // next
    public static final BlockEntry<Block> SILVER_SLUDGE_BLOCK = REGISTRATE.block("silver_sludge_block", Block::new)
            .properties(p -> p.mapColor(MapColor.DIRT).strength(0.2F).sound(SoundType.MUD))
            .tag(FHTags.Blocks.SLUDGE.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/silver_sludge"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.SILVER_SLURRY.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .register();
    public static final BlockEntry<Block> TIN_SLUDGE_BLOCK = REGISTRATE.block("tin_sludge_block", Block::new)
            .properties(p -> p.mapColor(MapColor.DIRT).strength(0.2F).sound(SoundType.MUD))
            .tag(FHTags.Blocks.SLUDGE.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/tin_sludge"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.TIN_SLURRY.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .register();
    public static final BlockEntry<Block> PYRITE_SLUDGE_BLOCK = REGISTRATE.block("pyrite_sludge_block", Block::new)
            .properties(p -> p.mapColor(MapColor.DIRT).strength(0.2F).sound(SoundType.MUD))
            .tag(FHTags.Blocks.SLUDGE.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/pyrite_sludge"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.PYRITE_SLURRY.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .register();
    public static final BlockEntry<Block> NICKEL_SLUDGE_BLOCK = REGISTRATE.block("nickel_sludge_block", Block::new)
            .properties(p -> p.mapColor(MapColor.DIRT).strength(0.2F).sound(SoundType.MUD))
            .tag(FHTags.Blocks.SLUDGE.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/nickel_sludge"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.NICKEL_SLURRY.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .register();
    public static final BlockEntry<Block> LEAD_SLUDGE_BLOCK = REGISTRATE.block("lead_sludge_block", Block::new)
            .properties(p -> p.mapColor(MapColor.DIRT).strength(0.2F).sound(SoundType.MUD))
            .tag(FHTags.Blocks.SLUDGE.tag)
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/lead_sludge"))
            .loot((lt, block) -> lt.add(block, lt.createSingleItemTableWithSilkTouch(block, FHItems.LEAD_SLURRY.get(), ConstantValue.exactly(4))))
            .simpleItem()
            .register();

    // layered thin ice
    public static final BlockEntry<LayeredThinIceBlock> LAYERED_THIN_ICE = REGISTRATE.block("layered_thin_ice", LayeredThinIceBlock::new)
            .initialProperties(FHBlocks.THIN_ICE_BLOCK::get)
            .properties(BlockBehaviour.Properties::forceSolidOn)
            .tag(BlockTags.MINEABLE_WITH_SHOVEL)
            .tag(BlockTags.MINEABLE_WITH_PICKAXE)
            .tag(BlockTags.ICE)
            .tag(BlockTags.OVERWORLD_CARVER_REPLACEABLES)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, THIN_ICE_BLOCK.get(), FHItems.ICE_CHIP.get())))
            .blockstate(FHBlockStateGen.thinIce(true))
            .item()
            .model(FHBlockStateGen.itemModelLayeredTranslucent("layered_thin_ice", "thin_ice_1"))
            .build()
            .lang("Thin Ice")
            .register();

    // twigs and debris
    public static final BlockEntry<SnowLayerBlock> BESNOWED_DEBRIS = REGISTRATE.block("besnowed_debris", SnowLayerBlock::new)
            .properties(p -> p.mapColor(MapColor.SNOW)
                    .replaceable()
                    .forceSolidOff()
                    .randomTicks()
                    .strength(0.1F)
                    // .requiresCorrectToolForDrops() // no need for this
                    .sound(SoundType.SNOW)
                    .isViewBlocking((state, getter, pos) -> state.getValue(SnowLayerBlock.LAYERS) >= 8)
                    .pushReaction(PushReaction.DESTROY))
            .tag(BlockTags.MINEABLE_WITH_SHOVEL)
            .tag(BlockTags.SNOW)
            .tag(BlockTags.OVERWORLD_CARVER_REPLACEABLES)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, BESNOWED_DEBRIS_BLOCK.get(), Items.SNOWBALL)))
            .blockstate(FHBlockStateGen.layeredRandom("besnowed_debris", "besnowed_debris_block",
                    "besnowed_debris", 3, 8, false))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();
    public static final BlockEntry<SnowLayerBlock> BESNOWED_TWIGS = REGISTRATE.block("besnowed_twigs", SnowLayerBlock::new)
            .properties(p -> p.mapColor(MapColor.SNOW)
                    .replaceable()
                    .forceSolidOff()
                    .randomTicks()
                    .strength(0.1F)
                    // .requiresCorrectToolForDrops() // no need for this
                    .sound(SoundType.SNOW)
                    .isViewBlocking((state, getter, pos) -> state.getValue(SnowLayerBlock.LAYERS) >= 8)
                    .pushReaction(PushReaction.DESTROY))
            .tag(BlockTags.MINEABLE_WITH_SHOVEL)
            .tag(BlockTags.SNOW)
            .tag(BlockTags.OVERWORLD_CARVER_REPLACEABLES)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, BESNOWED_TWIGS_BLOCK.get(), Items.SNOWBALL)))
            .blockstate(FHBlockStateGen.layeredRandom("besnowed_twigs", "besnowed_twigs_block",
                    "besnowed_twigs", 3, 8, false))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();
    // condensed ores
    public static final BlockEntry<SnowLayerBlock> CONDENSED_IRON_ORE = REGISTRATE.block("condensed_iron_ore", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, CONDENSED_IRON_ORE_BLOCK.get(), FHItems.CONDENSED_BALL_IRON_ORE.get())))
            .blockstate(FHBlockStateGen.snowLayered("condensed_iron_ore", "condensed_iron_ore_block", "ore/condensed_iron_ore"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("condensed_iron_ore", "ore/condensed_iron_ore"))
            .build()
            .lang("Iron Aeroslit")
            .register();
    public static final BlockEntry<SnowLayerBlock> CONDENSED_COPPER_ORE = REGISTRATE.block("condensed_copper_ore", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, CONDENSED_COPPER_ORE_BLOCK.get(), FHItems.CONDENSED_BALL_COPPER_ORE.get())))
            .blockstate(FHBlockStateGen.snowLayered("condensed_copper_ore", "condensed_copper_ore_block", "ore/condensed_copper_ore"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("condensed_copper_ore", "ore/condensed_copper_ore"))
            .build()
            .lang("Copper Aeroslit")
            .register();
    public static final BlockEntry<SnowLayerBlock> CONDENSED_GOLD_ORE = REGISTRATE.block("condensed_gold_ore", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, CONDENSED_GOLD_ORE_BLOCK.get(), FHItems.CONDENSED_BALL_GOLD_ORE.get())))
            .blockstate(FHBlockStateGen.snowLayered("condensed_gold_ore", "condensed_gold_ore_block", "ore/condensed_gold_ore"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("condensed_gold_ore", "ore/condensed_gold_ore"))
            .build()
            .lang("Gold Aeroslit")
            .register();
    public static final BlockEntry<SnowLayerBlock> CONDENSED_ZINC_ORE = REGISTRATE.block("condensed_zinc_ore", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, CONDENSED_ZINC_ORE_BLOCK.get(), FHItems.CONDENSED_BALL_ZINC_ORE.get())))
            .blockstate(FHBlockStateGen.snowLayered("condensed_zinc_ore", "condensed_zinc_ore_block", "ore/condensed_zinc_ore"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("condensed_zinc_ore", "ore/condensed_zinc_ore"))
            .build()
            .lang("Zinc Aeroslit")
            .register();
    public static final BlockEntry<SnowLayerBlock> CONDENSED_SILVER_ORE = REGISTRATE.block("condensed_silver_ore", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, CONDENSED_SILVER_ORE_BLOCK.get(), FHItems.CONDENSED_BALL_SILVER_ORE.get())))
            .blockstate(FHBlockStateGen.snowLayered("condensed_silver_ore", "condensed_silver_ore_block", "ore/condensed_silver_ore"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("condensed_silver_ore", "ore/condensed_silver_ore"))
            .build()
            .lang("Silver Aeroslit")
            .register();
    public static final BlockEntry<SnowLayerBlock> CONDENSED_TIN_ORE = REGISTRATE.block("condensed_tin_ore", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, CONDENSED_TIN_ORE_BLOCK.get(), FHItems.CONDENSED_BALL_TIN_ORE.get())))
            .blockstate(FHBlockStateGen.snowLayered("condensed_tin_ore", "condensed_tin_ore_block", "ore/condensed_tin_ore"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("condensed_tin_ore", "ore/condensed_tin_ore"))
            .build()
            .lang("Tin Aeroslit")
            .register();
    public static final BlockEntry<SnowLayerBlock> CONDENSED_PYRITE_ORE = REGISTRATE.block("condensed_pyrite_ore", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, CONDENSED_PYRITE_ORE_BLOCK.get(), FHItems.CONDENSED_BALL_PYRITE_ORE.get())))
            .blockstate(FHBlockStateGen.snowLayered("condensed_pyrite_ore", "condensed_pyrite_ore_block", "ore/condensed_pyrite_ore"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("condensed_pyrite_ore", "ore/condensed_pyrite_ore"))
            .build()
            .lang("Pyrite Aeroslit")
            .register();
    public static final BlockEntry<SnowLayerBlock> CONDENSED_NICKEL_ORE = REGISTRATE.block("condensed_nickel_ore", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, CONDENSED_NICKEL_ORE_BLOCK.get(), FHItems.CONDENSED_BALL_NICKEL_ORE.get())))
            .blockstate(FHBlockStateGen.snowLayered("condensed_nickel_ore", "condensed_nickel_ore_block", "ore/condensed_nickel_ore"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("condensed_nickel_ore", "ore/condensed_nickel_ore"))
            .build()
            .lang("Nickel Aeroslit")
            .register();
    public static final BlockEntry<SnowLayerBlock> CONDENSED_LEAD_ORE = REGISTRATE.block("condensed_lead_ore", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.CONDENSED_ORES.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, CONDENSED_LEAD_ORE_BLOCK.get(), FHItems.CONDENSED_BALL_LEAD_ORE.get())))
            .blockstate(FHBlockStateGen.snowLayered("condensed_lead_ore", "condensed_lead_ore_block", "ore/condensed_lead_ore"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("condensed_lead_ore", "ore/condensed_lead_ore"))
            .build()
            .lang("Lead Aeroslit")
            .register();

    // Sludge
    public static final BlockEntry<SnowLayerBlock> IRON_SLUDGE = REGISTRATE.block("iron_sludge", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.SLUDGE.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, IRON_SLUDGE_BLOCK.get(), FHItems.IRON_SLURRY.get())))
            .blockstate(FHBlockStateGen.snowLayered("iron_sludge", "iron_sludge_block", "ore/iron_sludge"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("iron_sludge", "ore/iron_sludge"))
            .build()
            .register();
    public static final BlockEntry<SnowLayerBlock> COPPER_SLUDGE = REGISTRATE.block("copper_sludge", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.SLUDGE.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, COPPER_SLUDGE_BLOCK.get(), FHItems.COPPER_SLURRY.get())))
            .blockstate(FHBlockStateGen.snowLayered("copper_sludge", "copper_sludge_block", "ore/copper_sludge"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("copper_sludge", "ore/copper_sludge"))
            .build()
            .register();
    public static final BlockEntry<SnowLayerBlock> GOLD_SLUDGE = REGISTRATE.block("gold_sludge", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.SLUDGE.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, GOLD_SLUDGE_BLOCK.get(), FHItems.GOLD_SLURRY.get())))
            .blockstate(FHBlockStateGen.snowLayered("gold_sludge", "gold_sludge_block", "ore/gold_sludge"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("gold_sludge", "ore/gold_sludge"))
            .build()
            .register();
    public static final BlockEntry<SnowLayerBlock> ZINC_SLUDGE = REGISTRATE.block("zinc_sludge", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.SLUDGE.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, ZINC_SLUDGE_BLOCK.get(), FHItems.ZINC_SLURRY.get())))
            .blockstate(FHBlockStateGen.snowLayered("zinc_sludge", "zinc_sludge_block", "ore/zinc_sludge"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("zinc_sludge", "ore/zinc_sludge"))
            .build()
            .register();
    public static final BlockEntry<SnowLayerBlock> SILVER_SLUDGE = REGISTRATE.block("silver_sludge", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.SLUDGE.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, SILVER_SLUDGE_BLOCK.get(), FHItems.SILVER_SLURRY.get())))
            .blockstate(FHBlockStateGen.snowLayered("silver_sludge", "silver_sludge_block", "ore/silver_sludge"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("silver_sludge", "ore/silver_sludge"))
            .build()
            .register();
    public static final BlockEntry<SnowLayerBlock> TIN_SLUDGE = REGISTRATE.block("tin_sludge", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.SLUDGE.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, TIN_SLUDGE_BLOCK.get(), FHItems.TIN_SLURRY.get())))
            .blockstate(FHBlockStateGen.snowLayered("tin_sludge", "tin_sludge_block", "ore/tin_sludge"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("tin_sludge", "ore/tin_sludge"))
            .build()
            .register();
    public static final BlockEntry<SnowLayerBlock> PYRITE_SLUDGE = REGISTRATE.block("pyrite_sludge", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.SLUDGE.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, PYRITE_SLUDGE_BLOCK.get(), FHItems.PYRITE_SLURRY.get())))
            .blockstate(FHBlockStateGen.snowLayered("pyrite_sludge", "pyrite_sludge_block", "ore/pyrite_sludge"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("pyrite_sludge", "ore/pyrite_sludge"))
            .build()
            .register();
    public static final BlockEntry<SnowLayerBlock> NICKEL_SLUDGE = REGISTRATE.block("nickel_sludge", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.SLUDGE.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, NICKEL_SLUDGE_BLOCK.get(), FHItems.NICKEL_SLURRY.get())))
            .blockstate(FHBlockStateGen.snowLayered("nickel_sludge", "nickel_sludge_block", "ore/nickel_sludge"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("nickel_sludge", "ore/nickel_sludge"))
            .build()
            .register();
    public static final BlockEntry<SnowLayerBlock> LEAD_SLUDGE = REGISTRATE.block("lead_sludge", SnowLayerBlock::new)
            .initialProperties(() -> SNOW)
            .tag(FHTags.Blocks.SLUDGE.tag)
            .loot((lt, block) -> lt.add(block, FHLootGen.buildSnowLootTable(block, LEAD_SLUDGE_BLOCK.get(), FHItems.LEAD_SLURRY.get())))
            .blockstate(FHBlockStateGen.snowLayered("lead_sludge", "lead_sludge_block", "ore/lead_sludge"))
            .item()
            .model(FHBlockStateGen.itemModelLayered("lead_sludge", "ore/lead_sludge"))
            .build()
            .register();

    // Stone ores
    public static final BlockEntry<DropExperienceBlock> TIN_ORE = REGISTRATE.block("tin_ore", DropExperienceBlock::new)
            .initialProperties(() -> Blocks.COPPER_ORE)
            .properties(p -> p.mapColor(MapColor.METAL)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.STONE))
            .transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/tin_ore"))
            .loot((lt, b) -> lt.add(b,
                    RegistrateBlockLootTables.createSilkTouchDispatchTable(b,
                            lt.applyExplosionDecay(b, LootItem.lootTableItem(FHItems.RAW_TIN.get())
                                    .apply(ApplyBonusCount.addOreBonusCount(Enchantments.BLOCK_FORTUNE))))))
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .tag(Tags.Blocks.ORES)
            .transform(tagBlockAndItem("ores/tin", "ores_in_ground/stone"))
            .tag(Tags.Items.ORES)
            .build()
            .register();

    public static final BlockEntry<DropExperienceBlock> PYRITE_ORE = REGISTRATE.block("pyrite_ore", DropExperienceBlock::new)
            .initialProperties(() -> Blocks.IRON_ORE)
            .properties(p -> p.mapColor(MapColor.METAL)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.STONE))
            .transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/pyrite_ore"))
            .loot((lt, b) -> lt.add(b,
                    RegistrateBlockLootTables.createSilkTouchDispatchTable(b,
                            lt.applyExplosionDecay(b, LootItem.lootTableItem(FHItems.RAW_PYRITE.get())
                                    .apply(ApplyBonusCount.addOreBonusCount(Enchantments.BLOCK_FORTUNE))))))
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .tag(Tags.Blocks.ORES)
            .transform(tagBlockAndItem("ores/pyrite", "ores/iron", "ores_in_ground/stone"))
            .tag(Tags.Items.ORES)
            .build()
            .register();

    public static final BlockEntry<DropExperienceBlock> HALITE_ORE = REGISTRATE.block("halite_ore", DropExperienceBlock::new)
            .initialProperties(() -> Blocks.COPPER_ORE)
            .properties(p -> p.mapColor(MapColor.SAND)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.STONE))
            .transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/halite_ore"))
            .loot((lt, b) -> lt.add(b,
                    RegistrateBlockLootTables.createSilkTouchDispatchTable(b,
                            lt.applyExplosionDecay(b, LootItem.lootTableItem(FHItems.RAW_HALITE.get())
                                    .apply(ApplyBonusCount.addOreBonusCount(Enchantments.BLOCK_FORTUNE))))))
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .tag(Tags.Blocks.ORES)
            .transform(tagBlockAndItem("ores/halite", "ores/salt", "ores_in_ground/stone"))
            .tag(Tags.Items.ORES)
            .build()
            .register();

    public static final BlockEntry<DropExperienceBlock> SYLVITE_ORE = REGISTRATE.block("sylvite_ore", DropExperienceBlock::new)
            .initialProperties(() -> Blocks.COPPER_ORE)
            .properties(p -> p.mapColor(MapColor.SAND)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.STONE))
            .transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/sylvite_ore"))
            .loot((lt, b) -> lt.add(b,
                    RegistrateBlockLootTables.createSilkTouchDispatchTable(b,
                            lt.applyExplosionDecay(b, LootItem.lootTableItem(FHItems.RAW_SYLVITE.get())
                                    .apply(ApplyBonusCount.addOreBonusCount(Enchantments.BLOCK_FORTUNE))))))
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .tag(Tags.Blocks.ORES)
            .transform(tagBlockAndItem("ores/sylvite", "ores/potash", "ores_in_ground/stone"))
            .tag(Tags.Items.ORES)
            .build()
            .register();

    public static final BlockEntry<DropExperienceBlock> MAGNESITE_ORE = REGISTRATE.block("magnesite_ore", DropExperienceBlock::new)
            .initialProperties(() -> Blocks.COPPER_ORE)
            .properties(p -> p.mapColor(MapColor.SAND)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.STONE))
            .transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/magnesite_ore"))
            .loot((lt, b) -> lt.add(b,
                    RegistrateBlockLootTables.createSilkTouchDispatchTable(b,
                            lt.applyExplosionDecay(b, LootItem.lootTableItem(FHItems.RAW_MAGNESITE.get())
                                    .apply(ApplyBonusCount.addOreBonusCount(Enchantments.BLOCK_FORTUNE))))))
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .tag(Tags.Blocks.ORES)
            .transform(tagBlockAndItem("ores/magnesite", "ores/magnesium", "ores_in_ground/stone"))
            .tag(Tags.Items.ORES)
            .build()
            .register();

    public static final BlockEntry<DropExperienceBlock> PYROLUSITE_ORE = REGISTRATE.block("pyrolusite_ore", DropExperienceBlock::new)
            .initialProperties(() -> Blocks.IRON_ORE)
            .lang("Pyrolusite Ore")
            .properties(p -> p.mapColor(MapColor.COLOR_GRAY).requiresCorrectToolForDrops().sound(SoundType.STONE))
            .transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.existed())
            .loot((lt, b) -> lt.add(b,
                    RegistrateBlockLootTables.createSilkTouchDispatchTable(b,
                            lt.applyExplosionDecay(b, LootItem.lootTableItem(FHItems.RAW_PYROLUSITE.get())
                                    .apply(ApplyBonusCount.addOreBonusCount(Enchantments.BLOCK_FORTUNE))))))
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .tag(Tags.Blocks.ORES)
            .transform(tagBlockAndItem("ores/pyrolusite", "ores_in_ground/stone"))
            .tag(Tags.Items.ORES)
            .model(FHBlockStateGen.existingItemModel())
            .build().register();

    // Deepslate ores

    public static final BlockEntry<DropExperienceBlock> DEEPSLATE_TIN_ORE = REGISTRATE.block("deepslate_tin_ore", DropExperienceBlock::new)
            .initialProperties(() -> Blocks.DEEPSLATE_COPPER_ORE)
            .properties(p -> p.mapColor(MapColor.METAL)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.DEEPSLATE))
            .transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/deepslate_tin_ore"))
            .loot((lt, b) -> lt.add(b,
                    RegistrateBlockLootTables.createSilkTouchDispatchTable(b,
                            lt.applyExplosionDecay(b, LootItem.lootTableItem(FHItems.RAW_TIN.get())
                                    .apply(ApplyBonusCount.addOreBonusCount(Enchantments.BLOCK_FORTUNE))))))
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .tag(Tags.Blocks.ORES)
            .transform(tagBlockAndItem("ores/tin", "ores_in_ground/deepslate"))
            .tag(Tags.Items.ORES)
            .build()
            .register();

    public static final BlockEntry<DropExperienceBlock> DEEPSLATE_PYRITE_ORE = REGISTRATE.block("deepslate_pyrite_ore", DropExperienceBlock::new)
            .initialProperties(() -> Blocks.DEEPSLATE_IRON_ORE)
            .properties(p -> p.mapColor(MapColor.METAL)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.DEEPSLATE))
            .transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/deepslate_pyrite_ore"))
            .loot((lt, b) -> lt.add(b,
                    RegistrateBlockLootTables.createSilkTouchDispatchTable(b,
                            lt.applyExplosionDecay(b, LootItem.lootTableItem(FHItems.RAW_PYRITE.get())
                                    .apply(ApplyBonusCount.addOreBonusCount(Enchantments.BLOCK_FORTUNE))))))
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .tag(Tags.Blocks.ORES)
            .transform(tagBlockAndItem("ores/pyrite", "ores/iron", "ores_in_ground/deepslate"))
            .tag(Tags.Items.ORES)
            .build()
            .register();

    public static final BlockEntry<DropExperienceBlock> DEEPSLATE_HALITE_ORE = REGISTRATE.block("deepslate_halite_ore", DropExperienceBlock::new)
            .initialProperties(() -> Blocks.DEEPSLATE_COPPER_ORE)
            .properties(p -> p.mapColor(MapColor.SAND)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.DEEPSLATE))
            .transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/deepslate_halite_ore"))
            .loot((lt, b) -> lt.add(b,
                    RegistrateBlockLootTables.createSilkTouchDispatchTable(b,
                            lt.applyExplosionDecay(b, LootItem.lootTableItem(FHItems.RAW_HALITE.get())
                                    .apply(ApplyBonusCount.addOreBonusCount(Enchantments.BLOCK_FORTUNE))))))
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .tag(Tags.Blocks.ORES)
            .transform(tagBlockAndItem("ores/halite", "ores/salt", "ores_in_ground/deepslate"))
            .tag(Tags.Items.ORES)
            .build()
            .register();

    public static final BlockEntry<DropExperienceBlock> DEEPSLATE_SYLVITE_ORE = REGISTRATE.block("deepslate_sylvite_ore", DropExperienceBlock::new)
            .initialProperties(() -> Blocks.DEEPSLATE_COPPER_ORE)
            .properties(p -> p.mapColor(MapColor.SAND)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.DEEPSLATE))
            .transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/deepslate_sylvite_ore"))
            .loot((lt, b) -> lt.add(b,
                    RegistrateBlockLootTables.createSilkTouchDispatchTable(b,
                            lt.applyExplosionDecay(b, LootItem.lootTableItem(FHItems.RAW_SYLVITE.get())
                                    .apply(ApplyBonusCount.addOreBonusCount(Enchantments.BLOCK_FORTUNE))))))
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .tag(Tags.Blocks.ORES)
            .transform(tagBlockAndItem("ores/sylvite", "ores/potash", "ores_in_ground/deepslate"))
            .tag(Tags.Items.ORES)
            .build()
            .register();

    public static final BlockEntry<DropExperienceBlock> DEEPSLATE_MAGNESITE_ORE = REGISTRATE.block("deepslate_magnesite_ore", DropExperienceBlock::new)
            .initialProperties(() -> Blocks.DEEPSLATE_COPPER_ORE)
            .properties(p -> p.mapColor(MapColor.SAND)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.DEEPSLATE))
            .transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.simpleCubeAll("ore/deepslate_magnesite_ore"))
            .loot((lt, b) -> lt.add(b,
                    RegistrateBlockLootTables.createSilkTouchDispatchTable(b,
                            lt.applyExplosionDecay(b, LootItem.lootTableItem(FHItems.RAW_MAGNESITE.get())
                                    .apply(ApplyBonusCount.addOreBonusCount(Enchantments.BLOCK_FORTUNE))))))
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .tag(Tags.Blocks.ORES)
            .transform(tagBlockAndItem("ores/magnesite", "ores/magnesium", "ores_in_ground/deepslate"))
            .tag(Tags.Items.ORES)
            .build()
            .register();

    public static final BlockEntry<DropExperienceBlock> DEEPSLATE_PYROLUSITE_ORE = REGISTRATE.block("deepslate_pyrolusite_ore", DropExperienceBlock::new)
            .initialProperties(() -> Blocks.DEEPSLATE_IRON_ORE)
            .lang("Deepslate Pyrolusite Ore")
            .properties(p -> p.mapColor(MapColor.COLOR_GRAY).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE))
            .transform(pickaxeOnly())
            .blockstate(FHBlockStateGen.existed())
            .loot((lt, b) -> lt.add(b,
                    RegistrateBlockLootTables.createSilkTouchDispatchTable(b,
                            lt.applyExplosionDecay(b, LootItem.lootTableItem(FHItems.RAW_PYROLUSITE.get())
                                    .apply(ApplyBonusCount.addOreBonusCount(Enchantments.BLOCK_FORTUNE))))))
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .tag(Tags.Blocks.ORES)
            .transform(tagBlockAndItem("ores/pyrolusite", "ores_in_ground/deepslate"))
            .tag(Tags.Items.ORES)
            .model(FHBlockStateGen.existingItemModel())
            .build().register();

    /** Shared placement lottery. Parameters after salt: weight, radii, Y interval, thickness, secondary denominator. */
    public static final List<OreSeam> ORE_SEAMS = List.of(
            seam("iron_seam", () -> Blocks.IRON_ORE, () -> Blocks.COPPER_ORE,
                    BlockTags.NEEDS_STONE_TOOL, 0x741be91L, 16, 96, 44, 14, 37, 2, 10),
            seam("coal_seam", () -> Blocks.COAL_ORE, () -> PYRITE_ORE.get(),
                    null, 0x2653fa46L, 15, 128, 64, 18, 48, 1, 20),
            seam("copper_seam", () -> Blocks.COPPER_ORE, () -> PYRITE_ORE.get(),
                    BlockTags.NEEDS_STONE_TOOL, 0x456635fbL, 13, 94, 38, 10, 32, 2, 8),
            seam("halite_seam", () -> HALITE_ORE.get(), () -> SYLVITE_ORE.get(),
                    BlockTags.NEEDS_STONE_TOOL, 0x647871b0L, 10, 132, 68, 12, 36, 2, 10),
            seam("manganese_seam", () -> PYROLUSITE_ORE.get(), () -> Blocks.IRON_ORE,
                    BlockTags.NEEDS_STONE_TOOL, 0x838aad65L, 7, 90, 42, 12, 30, 1, 8),
            seam("tin_seam", () -> DEEPSLATE_TIN_ORE.get(), () -> Blocks.DEEPSLATE_COPPER_ORE,
                    BlockTags.NEEDS_STONE_TOOL, 0xa29ce91aL, 7, 84, 22, -36, -12, 2, 10),
            seam("zinc_seam", () -> AllBlocks.ZINC_ORE.get(), () -> IEBlocks.Metals.ORES.get(EnumMetals.LEAD).get(),
                    BlockTags.NEEDS_IRON_TOOL, 0xc1af24cfL, 8, 86, 34, 10, 24, 2, 6),
            seam("lead_seam", () -> IEBlocks.Metals.DEEPSLATE_ORES.get(EnumMetals.LEAD).get(), () -> IEBlocks.Metals.DEEPSLATE_ORES.get(EnumMetals.SILVER).get(),
                    BlockTags.NEEDS_IRON_TOOL, 0xe0c16084L, 5, 88, 26, -38, -12, 2, 16),
            seam("nickel_seam", () -> IEBlocks.Metals.DEEPSLATE_ORES.get(EnumMetals.NICKEL).get(), () -> Blocks.DEEPSLATE_COPPER_ORE,
                    BlockTags.NEEDS_IRON_TOOL, 0xffd39c39L, 5, 82, 30, -50, -25, 2, 8),
            seam("pyrite_seam", () -> DEEPSLATE_PYRITE_ORE.get(), () -> Blocks.DEEPSLATE_GOLD_ORE,
                    BlockTags.NEEDS_STONE_TOOL, 0x11ee5d7eeL, 4, 78, 20, -44, -16, 2, 40),
            seam("silver_seam", () -> IEBlocks.Metals.DEEPSLATE_ORES.get(EnumMetals.SILVER).get(), () -> Blocks.DEEPSLATE_GOLD_ORE,
                    BlockTags.NEEDS_IRON_TOOL, 0x13df813a3L, 2, 72, 16, -48, -20, 1, 20),
            seam("sylvite_seam", () -> SYLVITE_ORE.get(), () -> HALITE_ORE.get(),
                    BlockTags.NEEDS_STONE_TOOL, 0x15d0a4f58L, 4, 108, 52, 10, 26, 1, 5),
            seam("magnesite_seam", () -> MAGNESITE_ORE.get(), () -> HALITE_ORE.get(),
                    BlockTags.NEEDS_STONE_TOOL, 0x17c1c8b0dL, 4, 92, 36, 12, 28, 1, 12)
    );

    /** Markers borrow the primary ore's model and loot without accessing another mod during registration. */
    private static OreSeam seam(String id, Supplier<? extends Block> primary, Supplier<? extends Block> secondary,
                                TagKey<Block> toolTier, long salt, int weight, int majorRadius, int minorRadius,
                                int minY, int maxY, int innerThickness, int secondaryRarity) {
        var builder = REGISTRATE.block(id, Block::new)
                .initialProperties(() -> maxY < 0 ? Blocks.DEEPSLATE_IRON_ORE : Blocks.IRON_ORE)
                .properties(p -> p.lootFrom(primary))
                .transform(pickaxeOnly())
                .blockstate((ctx, gen) -> {
                    var model = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(primary.get()).withPrefix("block/");
                    gen.simpleBlock(ctx.get(), new net.minecraftforge.client.model.generators.ModelFile.UncheckedModelFile(model));
                });
        if (toolTier != null) builder.tag(toolTier);
        var marker = builder.register();
        return new OreSeam(id, marker::get, primary, secondary, salt, weight,
                majorRadius, minorRadius, minY, maxY, innerThickness, secondaryRarity);
    }

    // Additional soil, registrate
    public static final BlockEntry<Block> PEAT = REGISTRATE.block("peat_block", Block::new)
            .initialProperties(() -> MUD)
            .properties(p -> p.mapColor(MapColor.COLOR_BLACK))
            .blockstate(FHBlockStateGen.simpleCubeAll("sediment/peat_block"))
            .loot((lt, b) -> lt.add(b,
                    lt.createSingleItemTableWithSilkTouch(b, FHItems.PEAT.get(), ConstantValue.exactly(4))))
            .tag(FHTags.Blocks.SOIL.tag)
            .transform(tagBlockAndItem("peat"))
            .build()
            .register();

    public static final BlockEntry<RotatedPillarBlock> ROTTEN_WOOD = REGISTRATE.block("rotten_wood_block", RotatedPillarBlock::new)
            .initialProperties(() -> MUD)
            .properties(p -> p.mapColor(MapColor.COLOR_BROWN))
            .blockstate((c, p) -> {
                p.axisBlock(c.get(), FHMain.rl("block/sediment/rotten_wood_block_side"), FHMain.rl("block/sediment/rotten_wood_block_top"));
            })
            .loot((lt, b) -> lt.add(b,
                    lt.createSingleItemTableWithSilkTouch(b, FHItems.ROTTEN_WOOD.get(), ConstantValue.exactly(4))))
            .tag(FHTags.Blocks.SOIL.tag)
            .tag(BlockTags.MUSHROOM_GROW_BLOCK)
            .transform(tagBlockAndItem("rotten_wood"))
            .build()
            .register();

    public static final BlockEntry<Block> BAUXITE = REGISTRATE.block("bauxite_block", Block::new)
            .initialProperties(() -> GRAVEL)
            .properties(p -> p.mapColor(MapColor.COLOR_ORANGE))
            .blockstate(FHBlockStateGen.simpleCubeAll("sediment/bauxite_block"))
            .loot((lt, b) -> lt.add(b,
                    lt.createSingleItemTableWithSilkTouch(b, FHItems.BAUXITE.get(), ConstantValue.exactly(4))))
            .tag(FHTags.Blocks.SOIL.tag)
            .transform(tagBlockAndItem("bauxite"))
            .build()
            .register();

    public static final BlockEntry<Block> KAOLIN = REGISTRATE.block("kaolin_block", Block::new)
            .initialProperties(() -> CLAY)
            .properties(p -> p.mapColor(MapColor.SNOW))
            .blockstate(FHBlockStateGen.simpleCubeAll("sediment/kaolin_block"))
            .loot((lt, b) -> lt.add(b,
                    lt.createSingleItemTableWithSilkTouch(b, FHItems.KAOLIN.get(), ConstantValue.exactly(4))))
            .tag(FHTags.Blocks.SOIL.tag)
            .transform(tagBlockAndItem("kaolin"))
            .build()
            .register();

    public static final BlockEntry<Block> BURIED_MYCELIUM = REGISTRATE.block("buried_mycelium", Block::new)
            .initialProperties(() -> MYCELIUM)
            .properties(p -> p.mapColor(MapColor.COLOR_PURPLE))
            .blockstate(FHBlockStateGen.simpleCubeAll("sediment/buried_mycelium"))
            .tag(FHTags.Blocks.SOIL.tag)
            .tag(BlockTags.MUSHROOM_GROW_BLOCK)
            .transform(tagBlockAndItem("mycelium"))
            .build()
            .register();

    public static final BlockEntry<Block> BURIED_PODZOL = REGISTRATE.block("buried_podzol", Block::new)
            .initialProperties(() -> PODZOL)
            .properties(p -> p.mapColor(MapColor.COLOR_BROWN))
            .blockstate(FHBlockStateGen.simpleCubeAll("sediment/buried_podzol"))
            .tag(FHTags.Blocks.SOIL.tag)
            .tag(BlockTags.MUSHROOM_GROW_BLOCK)
            .transform(tagBlockAndItem("podzol"))
            .build()
            .register();

    // Permafrost, registrate
    public static final BlockEntry<SnowyDirtBlock> DIRT_PERMAFROST = REGISTRATE.block("dirt_permafrost", SnowyDirtBlock::new)
            .initialProperties(() -> DIRT)
            .properties(p -> p.strength(2.0F))
            .blockstate((ctx, prov) -> {
                prov.getVariantBuilder(ctx.getEntry())
                        .partialState().with(SnowyDirtBlock.SNOWY, false)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
                        .addModel()
                        .partialState().with(SnowyDirtBlock.SNOWY, true)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
                        .addModel();
            })
            .tag(FHTags.Blocks.PERMAFROST.tag)
            .item()
            .tag(FHTags.Items.PERMAFROST.tag)
            .build()
            .register();

    public static final BlockEntry<SnowyDirtBlock> MUD_PERMAFROST = REGISTRATE.block("mud_permafrost", SnowyDirtBlock::new)
            .initialProperties(() -> MUD)
            .properties(p -> p.strength(2.0F))
            .blockstate((ctx, prov) -> {
                prov.getVariantBuilder(ctx.getEntry())
                        .partialState().with(SnowyDirtBlock.SNOWY, false)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
                        .addModel()
                        .partialState().with(SnowyDirtBlock.SNOWY, true)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
                        .addModel();
            })
            .tag(FHTags.Blocks.PERMAFROST.tag)
            .item()
            .tag(FHTags.Items.PERMAFROST.tag)
            .build()
            .register();

    public static final BlockEntry<SnowyDirtBlock> GRAVEL_PERMAFROST = REGISTRATE.block("gravel_permafrost", SnowyDirtBlock::new)
            .initialProperties(() -> GRAVEL)
            .properties(p -> p.strength(2.0F))
            .blockstate((ctx, prov) -> {
                prov.getVariantBuilder(ctx.getEntry())
                        .partialState().with(SnowyDirtBlock.SNOWY, false)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
                        .addModel()
                        .partialState().with(SnowyDirtBlock.SNOWY, true)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
                        .addModel();
            })
            .tag(FHTags.Blocks.PERMAFROST.tag)
            .item()
            .tag(FHTags.Items.PERMAFROST.tag)
            .build()
            .register();

    public static final BlockEntry<SnowyDirtBlock> SAND_PERMAFROST = REGISTRATE.block("sand_permafrost", SnowyDirtBlock::new)
            .initialProperties(() -> SAND)
            .properties(p -> p.strength(2.0F))
            .blockstate((ctx, prov) -> {
                prov.getVariantBuilder(ctx.getEntry())
                        .partialState().with(SnowyDirtBlock.SNOWY, false)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
                        .addModel()
                        .partialState().with(SnowyDirtBlock.SNOWY, true)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
                        .addModel();
            })
            .tag(FHTags.Blocks.PERMAFROST.tag)
            .tag(BlockTags.SAND)
            .item()
            .tag(FHTags.Items.PERMAFROST.tag)
            .build()
            .register();

    public static final BlockEntry<SnowyDirtBlock> RED_SAND_PERMAFROST = REGISTRATE.block("red_sand_permafrost", SnowyDirtBlock::new)
            .initialProperties(() -> RED_SAND)
            .properties(p -> p.strength(2.0F))
            .blockstate((ctx, prov) -> {
                prov.getVariantBuilder(ctx.getEntry())
                        .partialState().with(SnowyDirtBlock.SNOWY, false)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
                        .addModel()
                        .partialState().with(SnowyDirtBlock.SNOWY, true)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
                        .addModel();
            })
            .tag(FHTags.Blocks.PERMAFROST.tag)
            .tag(BlockTags.SAND)
            .item()
            .tag(FHTags.Items.PERMAFROST.tag)
            .build()
            .register();

    public static final BlockEntry<SnowyDirtBlock> CLAY_PERMAFROST = REGISTRATE.block("clay_permafrost", SnowyDirtBlock::new)
            .initialProperties(() -> CLAY)
            .properties(p -> p.strength(2.0F))
            .blockstate((ctx, prov) -> {
                prov.getVariantBuilder(ctx.getEntry())
                        .partialState().with(SnowyDirtBlock.SNOWY, false)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
                        .addModel()
                        .partialState().with(SnowyDirtBlock.SNOWY, true)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
                        .addModel();
            })
            // Clay balls and ice chips; silk touch keeps the block, which defrosts into four clay balls
            .loot((lt, block) -> lt.add(block, RegistrateBlockLootTables.createSilkTouchDispatchTable(block,
                            lt.applyExplosionDecay(block, LootItem.lootTableItem(Items.CLAY_BALL)
                                    .apply(SetItemCountFunction.setCount(UniformGenerator.between(2, 4)))))
                    .withPool(LootPool.lootPool().when(FHLootGen.HAS_NO_SILK_TOUCH)
                            .add(lt.applyExplosionDecay(block, LootItem.lootTableItem(FHItems.ICE_CHIP.get())
                                    .apply(SetItemCountFunction.setCount(UniformGenerator.between(1, 3))))))))
            .tag(FHTags.Blocks.PERMAFROST.tag)
            .item()
            .tag(FHTags.Items.PERMAFROST.tag)
            .build()
            .register();

    public static final BlockEntry<SnowyDirtBlock> PEAT_PERMAFROST = REGISTRATE.block("peat_permafrost", SnowyDirtBlock::new)
            .initialProperties(() -> MUD)
            .properties(p -> p.strength(2.0F))
            .blockstate((ctx, prov) -> {
                prov.getVariantBuilder(ctx.getEntry())
                        .partialState().with(SnowyDirtBlock.SNOWY, false)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
                        .addModel()
                        .partialState().with(SnowyDirtBlock.SNOWY, true)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
                        .addModel();
            })
            .tag(FHTags.Blocks.PERMAFROST.tag)
            .item()
            .tag(FHTags.Items.PERMAFROST.tag)
            .build()
            .register();

//    public static final BlockEntry<SnowyDirtBlock> ROTTEN_WOOD_PERMAFROST = REGISTRATE.block("rotten_wood_permafrost", SnowyDirtBlock::new)
//            .initialProperties(() -> MUD)
//            .properties(p -> p.strength(2.0F))
//            .blockstate((ctx, prov) -> {
//                prov.getVariantBuilder(ctx.getEntry())
//                        .partialState().with(SnowyDirtBlock.SNOWY, false)
//                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
//                        .addModel()
//                        .partialState().with(SnowyDirtBlock.SNOWY, true)
//                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
//                        .addModel();
//            })
//            .tag(FHTags.Blocks.PERMAFROST.tag)
//            .tag(BlockTags.MUSHROOM_GROW_BLOCK)
//            .item()
//            .tag(FHTags.Items.PERMAFROST.tag)
//            .build()
//            .register();

    public static final BlockEntry<SnowyDirtBlock> BAUXITE_PERMAFROST = REGISTRATE.block("bauxite_permafrost", SnowyDirtBlock::new)
            .initialProperties(() -> GRAVEL)
            .properties(p -> p.strength(2.0F))
            .blockstate((ctx, prov) -> {
                prov.getVariantBuilder(ctx.getEntry())
                        .partialState().with(SnowyDirtBlock.SNOWY, false)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
                        .addModel()
                        .partialState().with(SnowyDirtBlock.SNOWY, true)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
                        .addModel();
            })
            .tag(FHTags.Blocks.PERMAFROST.tag)
            .item()
            .tag(FHTags.Items.PERMAFROST.tag)
            .build()
            .register();

    public static final BlockEntry<SnowyDirtBlock> KAOLIN_PERMAFROST = REGISTRATE.block("kaolin_permafrost", SnowyDirtBlock::new)
            .initialProperties(() -> CLAY)
            .properties(p -> p.strength(2.0F))
            .blockstate((ctx, prov) -> {
                prov.getVariantBuilder(ctx.getEntry())
                        .partialState().with(SnowyDirtBlock.SNOWY, false)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
                        .addModel()
                        .partialState().with(SnowyDirtBlock.SNOWY, true)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
                        .addModel();
            })
            .tag(FHTags.Blocks.PERMAFROST.tag)
            .item()
            .tag(FHTags.Items.PERMAFROST.tag)
            .build()
            .register();

    public static final BlockEntry<SnowyDirtBlock> MYCELIUM_PERMAFROST = REGISTRATE.block("mycelium_permafrost", SnowyDirtBlock::new)
            .initialProperties(() -> MYCELIUM)
            .properties(p -> p.strength(2.0F))
            .blockstate((ctx, prov) -> {
                prov.getVariantBuilder(ctx.getEntry())
                        .partialState().with(SnowyDirtBlock.SNOWY, false)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
                        .addModel()
                        .partialState().with(SnowyDirtBlock.SNOWY, true)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
                        .addModel();
            })
            .tag(FHTags.Blocks.PERMAFROST.tag)
            .tag(BlockTags.MUSHROOM_GROW_BLOCK)
            .item()
            .tag(FHTags.Items.PERMAFROST.tag)
            .build()
            .register();

    public static final BlockEntry<SnowyDirtBlock> PODZOL_PERMAFROST = REGISTRATE.block("podzol_permafrost", SnowyDirtBlock::new)
            .initialProperties(() -> PODZOL)
            .properties(p -> p.strength(2.0F))
            .blockstate((ctx, prov) -> {
                prov.getVariantBuilder(ctx.getEntry())
                        .partialState().with(SnowyDirtBlock.SNOWY, false)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
                        .addModel()
                        .partialState().with(SnowyDirtBlock.SNOWY, true)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
                        .addModel();
            })
            .tag(FHTags.Blocks.PERMAFROST.tag)
            .tag(BlockTags.MUSHROOM_GROW_BLOCK)
            .item()
            .tag(FHTags.Items.PERMAFROST.tag)
            .build()
            .register();

    public static final BlockEntry<SnowyDirtBlock> ROOTED_DIRT_PERMAFROST = REGISTRATE.block("rooted_dirt_permafrost", SnowyDirtBlock::new)
            .initialProperties(() -> ROOTED_DIRT)
            .properties(p -> p.strength(2.0F))
            .blockstate((ctx, prov) -> {
                prov.getVariantBuilder(ctx.getEntry())
                        .partialState().with(SnowyDirtBlock.SNOWY, false)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
                        .addModel()
                        .partialState().with(SnowyDirtBlock.SNOWY, true)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
                        .addModel();
            })
            .tag(FHTags.Blocks.PERMAFROST.tag)
            .item()
            .tag(FHTags.Items.PERMAFROST.tag)
            .build()
            .register();

    public static final BlockEntry<SnowyDirtBlock> COARSE_DIRT_PERMAFROST = REGISTRATE.block("coarse_dirt_permafrost", SnowyDirtBlock::new)
            .initialProperties(() -> COARSE_DIRT)
            .properties(p -> p.strength(2.0F))
            .blockstate((ctx, prov) -> {
                prov.getVariantBuilder(ctx.getEntry())
                        .partialState().with(SnowyDirtBlock.SNOWY, false)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName())))
                        .addModel()
                        .partialState().with(SnowyDirtBlock.SNOWY, true)
                        .modelForState().modelFile(prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName() + "_snow")))
                        .addModel();
            })
            .tag(FHTags.Blocks.PERMAFROST.tag)
            .item()
            .tag(FHTags.Items.PERMAFROST.tag)
            .build()
            .register();

    // Natural biological blocks
    public static final BlockEntry<HugeMushroomBlock> WHALE_BLOCK = REGISTRATE.block("whale_block", HugeMushroomBlock::new)
            .properties(p -> p.mapColor(MapColor.COLOR_GRAY)
                    .friction(0.8F)
                    .sound(SoundType.MUD)
                    .strength(0.8F)
            )
            .blockstate((c, p) -> {
                p.getExistingMultipartBuilder(c.get());
            })
            .loot(FHLootGen.existed())
            .tag(BlockTags.MINEABLE_WITH_AXE)
            .simpleItem()
            .register();

    public static final BlockEntry<HugeMushroomBlock> WHALE_BELLY_BLOCK = REGISTRATE.block("whale_belly_block", HugeMushroomBlock::new)
            .properties(p -> p.mapColor(MapColor.COLOR_YELLOW)
                    .friction(0.8F)
                    .sound(SoundType.MUD)
                    .strength(0.8F)
            )
            .blockstate((c, p) -> {
                p.getExistingMultipartBuilder(c.get());
            })
            .loot(FHLootGen.existed())
            .tag(BlockTags.MINEABLE_WITH_AXE)
            .simpleItem()
            .register();

    // to block entry
    public static final BlockEntry<GravelBlock> COPPER_GRAVEL = REGISTRATE.block("copper_gravel", GravelBlock::new)
            .initialProperties(() -> GRAVEL)
            .blockstate(FHBlockStateGen.existed())
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .loot((lt, b) -> lt.add(b,
                    lt.createSingleItemTableWithSilkTouch(b, Items.RAW_COPPER, ConstantValue.exactly(1))))
            .register();
    public static final BlockEntry<com.teammoeg.frostedheart.content.agriculture.CottonBlock> COTTON = REGISTRATE
            .block("cotton", p -> new com.teammoeg.frostedheart.content.agriculture.CottonBlock(FHProps.cropProps))
            .blockstate(FHBlockStateGen.existed())
            .loot(FHLootGen.existed())
            .tag(BlockTags.CROPS)
            .lang("Cotton")
            .register();

    public static final BlockEntry<RyeBlock> RYE_BLOCK = REGISTRATE.block("rye_block", p -> new RyeBlock(FHProps.cropProps))
            .blockstate(FHBlockStateGen.existed())
            .loot(FHLootGen.existed())
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Rye")
            .tag(BlockTags.CROPS)
            .register();

//    public static final BlockEntry<WolfBerryBushBlock> WOLFBERRY_BUSH_BLOCK = REGISTRATE.block("wolfberry_bush_block",
//                    p -> new WolfBerryBushBlock(FHProps.berryBushBlocks))
//            .blockstate(FHBlockStateGen.existed())
//            .item()
//            .model(FHBlockStateGen.existingItemModel())
//            .build()
//            .lang("Chinese Wolfberry")
//            .tag(BlockTags.CROPS)
//            .register();

    public static final BlockEntry<WhiteTurnipBlock> WHITE_TURNIP_BLOCK = REGISTRATE.block("white_turnip_block",
                    p -> new WhiteTurnipBlock(FHProps.cropProps))
            .blockstate(FHBlockStateGen.existed())
            .loot(FHLootGen.existed())
            .tag(BlockTags.CROPS)
            .item()
            .properties(p -> p.food(FHFoodProperties.WHITE_TURNIP))
            .tag(CPTags.Items.VEGETABLES)
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("White Turnip")
            .register();
    
    public static final BlockEntry<RubberDandelionBlock> RUBBER_DANDELION = REGISTRATE.block("rubber_dandelion",
                    p -> new RubberDandelionBlock(FHProps.cropProps))
            .blockstate(FHBlockStateGen.existed())
            .tag(BlockTags.CROPS)
            .loot((lootTable,block) ->
                    lootTable.add(block,
                            LootTable.lootTable()
                                    .withPool(LootPool.lootPool().add(LootItem.lootTableItem(block)
                                            .apply(SetItemCountFunction.setCount(ConstantValue.exactly(2)))
                                            .when(LootItemBlockStatePropertyCondition.hasBlockStateProperties(block).setProperties(StatePropertiesPredicate.Builder.properties().hasProperty(RubberDandelionBlock.RUBBER_DANDELION_AGE,3)))))
                                    .withPool(LootPool.lootPool().add(LootItem.lootTableItem(block)))
                    ))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Rubber Root")
            .register();
    
    public static final BlockEntry<WildRubberDandelionBlock> WILD_RUBBER_DANDELION = REGISTRATE.block("wild_rubber_dandelion",
            p -> new WildRubberDandelionBlock(FHProps.cropProps))
            .blockstate(FHBlockStateGen.existed())
            .loot((lootTable,block) ->
                    lootTable.add(block,
                            LootTable.lootTable().withPool(
                                    LootPool.lootPool().add(lootTable.applyExplosionDecay(RUBBER_DANDELION,
                                    LootItem.lootTableItem(RUBBER_DANDELION)
                                            .apply(ApplyBonusCount.addUniformBonusCount(Enchantments.BLOCK_FORTUNE))
                                            .apply(SetItemCountFunction.setCount(UniformGenerator.between(0,3))))))))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Wild Rubber Root")
            .register();

    public static final BlockEntry<CooledMagmaBlock> COOLED_MAGMA_BLOCK = REGISTRATE.block("cooled_magma_block", CooledMagmaBlock::new)
            .properties(p -> p.mapColor(MapColor.STONE).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .simpleItem()
            .register();
    public static final BlockEntry<FertilizedFarmlandBlock> FERTILIZED_FARMLAND = REGISTRATE.block("fertilized_farmland", FertilizedFarmlandBlock::new)
            .initialProperties(() -> Blocks.FARMLAND)
            .blockstate(FHBlockStateGen.farmland())
            .item().model((c,p)->{
            	p.cubeAll(c.getName(), p.mcLoc("block/farmland"));
            }).build()
            .lang("Fertilized Farmland")
            .loot((p,b)->{
                p.dropOther(b, DIRT);
            })
            .register();
    public static final BlockEntry<FertilizedDirt> FERTILIZED_DIRT = REGISTRATE.block("fertilized_dirt", FertilizedDirt::new)
            .initialProperties(() -> DIRT)
            .blockstate((c, p) -> {
                p.getVariantBuilder(c.get())/*.partialState().with(FertilizedDirt.FERTILIZER, 0)
                        .modelForState().modelFile(p.models().withExistingParent("fertilized_dirt",p.mcLoc("block/dirt")).texture("all",p.mcLoc("block/dirt")))
                        .addModel()*/
                        .partialState().with(FertilizedDirt.FERTILIZER, FertilizerType.INCREASING)
                        .modelForState().modelFile(p.models().withExistingParent("fertilized_dirt_increasing",p.mcLoc("block/dirt")).texture("all",p.modLoc("block/fertilized/fertilized_dirt_increasing")))
                        .addModel()
                        .partialState().with(FertilizedDirt.FERTILIZER, FertilizerType.ACCELERATED)
                        .modelForState().modelFile(p.models().withExistingParent("fertilized_dirt_accelerated",p.mcLoc("block/dirt")).texture("all",p.modLoc("block/fertilized/fertilized_dirt_accelerated")))
                        .addModel()
                        .partialState().with(FertilizedDirt.FERTILIZER, FertilizerType.PRESERVED)
                        .modelForState().modelFile(p.models().withExistingParent("fertilized_dirt_preserved",p.mcLoc("block/dirt")).texture("all",p.modLoc("block/fertilized/fertilized_dirt_preserved")))
                        .addModel();
                })
            .item().model((c,p)->{
            	p.cubeAll(c.getName(), p.mcLoc("block/dirt"));
            }).build()
            .tag(BlockTags.DIRT)
            .lang("Fertilized Dirt")
            .loot((p,b)->{
                p.dropOther(b, DIRT);
            })
            .register();

    public static final BlockEntry<com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock> CULTIVATED_OAK = REGISTRATE
            .block("cultivated_oak_sapling", com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock::new)
            .initialProperties(() -> OAK_SAPLING)
            .properties(p -> p.randomTicks().noOcclusion())
            .addLayer(() -> net.minecraft.client.renderer.RenderType::cutout)
            .blockstate((c, p) -> p.getVariantBuilder(c.get()).forAllStates(state ->
                    net.minecraftforge.client.model.generators.ConfiguredModel.builder()
                            .modelFile(p.models().getExistingFile(p.modLoc("block/cultivated_oak_sapling_"
                                    + state.getValue(com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock.AGE))))
                            .build()))
            .lang("Cultivated Oak Sapling")
            .loot((p, b) -> p.dropOther(b, OAK_SAPLING))
            .register();

    public static final BlockEntry<com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock> CULTIVATED_SPRUCE = REGISTRATE
            .block("cultivated_spruce_sapling", p -> new com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock(p, "spruce"))
            .initialProperties(() -> SPRUCE_SAPLING)
            .properties(p -> p.randomTicks().noOcclusion())
            .addLayer(() -> net.minecraft.client.renderer.RenderType::cutout)
            .blockstate((c, p) -> p.getVariantBuilder(c.get()).forAllStates(state ->
                    net.minecraftforge.client.model.generators.ConfiguredModel.builder()
                            .modelFile(p.models().getExistingFile(p.modLoc("block/cultivated_spruce_sapling_"
                                    + state.getValue(com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock.AGE))))
                            .build()))
            .lang("Cultivated Spruce Sapling")
            .loot((p, b) -> p.dropOther(b, SPRUCE_SAPLING))
            .register();

    public static final BlockEntry<com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock> CULTIVATED_BIRCH = REGISTRATE
            .block("cultivated_birch_sapling", p -> new com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock(p, "birch"))
            .initialProperties(() -> BIRCH_SAPLING)
            .properties(p -> p.randomTicks().noOcclusion())
            .addLayer(() -> net.minecraft.client.renderer.RenderType::cutout)
            .blockstate((c, p) -> p.getVariantBuilder(c.get()).forAllStates(state ->
                    net.minecraftforge.client.model.generators.ConfiguredModel.builder()
                            .modelFile(p.models().getExistingFile(p.modLoc("block/cultivated_birch_sapling_"
                                    + state.getValue(com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock.AGE))))
                            .build()))
            .lang("Cultivated Birch Sapling")
            .loot((p, b) -> p.dropOther(b, BIRCH_SAPLING))
            .register();

    public static final BlockEntry<com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock> CULTIVATED_JUNGLE = REGISTRATE
            .block("cultivated_jungle_sapling", p -> new com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock(p, "jungle"))
            .initialProperties(() -> JUNGLE_SAPLING)
            .properties(p -> p.randomTicks().noOcclusion())
            .addLayer(() -> net.minecraft.client.renderer.RenderType::cutout)
            .blockstate((c, p) -> p.getVariantBuilder(c.get()).forAllStates(state ->
                    net.minecraftforge.client.model.generators.ConfiguredModel.builder()
                            .modelFile(p.models().getExistingFile(p.modLoc("block/cultivated_jungle_sapling_"
                                    + state.getValue(com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock.AGE))))
                            .build()))
            .lang("Cultivated Jungle Sapling")
            .loot((p, b) -> p.dropOther(b, JUNGLE_SAPLING))
            .register();

    public static final BlockEntry<com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock> CULTIVATED_ACACIA = REGISTRATE
            .block("cultivated_acacia_sapling", p -> new com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock(p, "acacia"))
            .initialProperties(() -> ACACIA_SAPLING)
            .properties(p -> p.randomTicks().noOcclusion())
            .addLayer(() -> net.minecraft.client.renderer.RenderType::cutout)
            .blockstate((c, p) -> p.getVariantBuilder(c.get()).forAllStates(state ->
                    net.minecraftforge.client.model.generators.ConfiguredModel.builder()
                            .modelFile(p.models().getExistingFile(p.modLoc("block/cultivated_acacia_sapling_"
                                    + state.getValue(com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock.AGE))))
                            .build()))
            .lang("Cultivated Acacia Sapling")
            .loot((p, b) -> p.dropOther(b, ACACIA_SAPLING))
            .register();

    public static final BlockEntry<com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock> CULTIVATED_DARK_OAK = REGISTRATE
            .block("cultivated_dark_oak_sapling", p -> new com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock(p, "dark_oak"))
            .initialProperties(() -> DARK_OAK_SAPLING)
            .properties(p -> p.randomTicks().noOcclusion())
            .addLayer(() -> net.minecraft.client.renderer.RenderType::cutout)
            .blockstate((c, p) -> p.getVariantBuilder(c.get()).forAllStates(state ->
                    net.minecraftforge.client.model.generators.ConfiguredModel.builder()
                            .modelFile(p.models().getExistingFile(p.modLoc("block/cultivated_dark_oak_sapling_"
                                    + state.getValue(com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock.AGE))))
                            .build()))
            .lang("Cultivated Dark Oak Sapling")
            .loot((p, b) -> p.dropOther(b, DARK_OAK_SAPLING))
            .register();

    public static final BlockEntry<com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock> CULTIVATED_MANGROVE = REGISTRATE
            .block("cultivated_mangrove_sapling", p -> new com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock(p, "mangrove"))
            .initialProperties(() -> MANGROVE_PROPAGULE)
            .properties(p -> p.randomTicks().noOcclusion())
            .addLayer(() -> net.minecraft.client.renderer.RenderType::cutout)
            .blockstate((c, p) -> p.getVariantBuilder(c.get()).forAllStates(state ->
                    net.minecraftforge.client.model.generators.ConfiguredModel.builder()
                            .modelFile(p.models().getExistingFile(p.modLoc("block/cultivated_mangrove_sapling_"
                                    + state.getValue(com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock.AGE))))
                            .build()))
            .lang("Cultivated Mangrove Sapling")
            .loot((p, b) -> p.dropOther(b, MANGROVE_PROPAGULE))
            .register();

    public static final BlockEntry<com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock> CULTIVATED_CHERRY = REGISTRATE
            .block("cultivated_cherry_sapling", p -> new com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock(p, "cherry"))
            .initialProperties(() -> CHERRY_SAPLING)
            .properties(p -> p.randomTicks().noOcclusion())
            .addLayer(() -> net.minecraft.client.renderer.RenderType::cutout)
            .blockstate((c, p) -> p.getVariantBuilder(c.get()).forAllStates(state ->
                    net.minecraftforge.client.model.generators.ConfiguredModel.builder()
                            .modelFile(p.models().getExistingFile(p.modLoc("block/cultivated_cherry_sapling_"
                                    + state.getValue(com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock.AGE))))
                            .build()))
            .lang("Cultivated Cherry Sapling")
            .loot((p, b) -> p.dropOther(b, CHERRY_SAPLING))
            .register();

    public static final FUtils.BushWoodSet JACK_PINE = FUtils.registerBushSet(
            "jack_pine",
            DefaultTreeGrower.supply(FHFeatures.FHConfiguredFeatures.JACK_PINE_CFG)
    );

    /*
     * Snowy forms of leaves, one block each holding snow tiers 1 to 3 (tier 0 is the plain leaves). They are separate
     * blocks so that vanilla leaves keep their vanilla block states: a property added to vanilla blocks shifts every
     * vanilla block state ID after them and breaks servers without Frosted Heart. No items; drops, pick block and name
     * come from the plain leaves.
     */
    public static final List<BlockEntry<SnowyLeavesBlock>> SNOWY_LEAVES = List.of(
            snowyLeaves("oak", () -> OAK_LEAVES, () -> OAK_LEAVES),
            snowyLeaves("spruce", () -> SPRUCE_LEAVES, () -> SPRUCE_LEAVES),
            snowyLeaves("birch", () -> BIRCH_LEAVES, () -> BIRCH_LEAVES),
            snowyLeaves("jungle", () -> JUNGLE_LEAVES, () -> JUNGLE_LEAVES),
            snowyLeaves("acacia", () -> ACACIA_LEAVES, () -> ACACIA_LEAVES),
            snowyLeaves("cherry", () -> CHERRY_LEAVES, () -> CHERRY_LEAVES),
            snowyLeaves("dark_oak", () -> DARK_OAK_LEAVES, () -> DARK_OAK_LEAVES),
            snowyLeaves("mangrove", () -> MANGROVE_LEAVES, () -> MANGROVE_LEAVES),
            snowyLeaves("azalea", () -> AZALEA_LEAVES, () -> AZALEA_LEAVES),
            snowyLeaves("flowering_azalea", () -> FLOWERING_AZALEA_LEAVES, () -> FLOWERING_AZALEA_LEAVES),
            snowyLeaves("jack_pine", JACK_PINE.leaves(), () -> SPRUCE_LEAVES)
    );

    /**
     * @param base           the plain leaves, read lazily for the loot table and at runtime
     * @param propertiesFrom a block registered before this one whose properties the snowy form copies
     */
    private static BlockEntry<SnowyLeavesBlock> snowyLeaves(String name,
            NonNullSupplier<? extends Block> base, NonNullSupplier<? extends Block> propertiesFrom) {
        return REGISTRATE.block("snowy_" + name + "_leaves", p -> new SnowyLeavesBlock(p, base))
                .initialProperties(propertiesFrom)
                .properties(p -> p.lootFrom(base))
                .blockstate(FHBlockStateGen.existed())
                .loot(FHLootGen.existed())
                .setData(ProviderType.LANG, NonNullBiConsumer.noop())
                .tag(BlockTags.LEAVES)
                .register();
    }


    static {
        REGISTRATE.setCreativeTab(FHTabs.BUILDING_BLOCKS);
    }

    // Metal blocks, registrate

    public static final BlockEntry<Block> ALUMINUM_BLOCK = REGISTRATE.block("aluminum_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_BLUE).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("aluminum_block"))
            .transform(tagBlockAndItem("storage_blocks/aluminum"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Aluminum")
            .register();

    public static final BlockEntry<Block> STEEL_BLOCK = REGISTRATE.block("steel_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_BLACK).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("steel_block"))
            .transform(tagBlockAndItem("storage_blocks/steel"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Steel")
            .register();

    public static final BlockEntry<Block> ELECTRUM_BLOCK = REGISTRATE.block("electrum_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_YELLOW).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("electrum_block"))
            .transform(tagBlockAndItem("storage_blocks/electrum"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Electrum")
            .register();

    public static final BlockEntry<Block> CONSTANTAN_BLOCK = REGISTRATE.block("constantan_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_ORANGE).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("constantan_block"))
            .transform(tagBlockAndItem("storage_blocks/constantan"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Constantan")
            .register();

    public static final BlockEntry<Block> CAST_IRON_BLOCK = REGISTRATE.block("cast_iron_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_BROWN).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("cast_iron_block"))
            .transform(tagBlockAndItem("storage_blocks/cast_iron"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Cast Iron")
            .register();

    public static final BlockEntry<Block> DURALUMIN_BLOCK = REGISTRATE.block("duralumin_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("duralumin_block"))
            .transform(tagBlockAndItem("storage_blocks/duralumin"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Duralumin")
            .register();

    public static final BlockEntry<Block> SILVER_BLOCK = REGISTRATE.block("silver_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("silver_block"))
            .transform(tagBlockAndItem("storage_blocks/silver"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Silver")
            .register();

    public static final BlockEntry<Block> NICKEL_BLOCK = REGISTRATE.block("nickel_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("nickel_block"))
            .transform(tagBlockAndItem("storage_blocks/nickel"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Nickel")
            .register();

    public static final BlockEntry<Block> LEAD_BLOCK = REGISTRATE.block("lead_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("lead_block"))
            .transform(tagBlockAndItem("storage_blocks/lead"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Lead")
            .register();

    public static final BlockEntry<Block> TITANIUM_BLOCK = REGISTRATE.block("titanium_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("titanium_block"))
            .transform(tagBlockAndItem("storage_blocks/titanium"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Titanium")
            .register();

    public static final BlockEntry<Block> BRONZE_BLOCK = REGISTRATE.block("bronze_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("bronze_block"))
            .transform(tagBlockAndItem("storage_blocks/bronze"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Bronze")
            .register();

    public static final BlockEntry<Block> INVAR_BLOCK = REGISTRATE.block("invar_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("invar_block"))
            .transform(tagBlockAndItem("storage_blocks/invar"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Invar")
            .register();

    public static final BlockEntry<Block> TUNGSTEN_STEEL_BLOCK = REGISTRATE.block("tungsten_steel_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_DIAMOND_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("tungsten_steel_block"))
            .transform(tagBlockAndItem("storage_blocks/tungsten_steel"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Tungsten Steel")
            .register();

    public static final BlockEntry<Block> TIN_BLOCK = REGISTRATE.block("tin_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("tin_block"))
            .transform(tagBlockAndItem("storage_blocks/tin"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Tin")
            .register();

    public static final BlockEntry<Block> MAGNESIUM_BLOCK = REGISTRATE.block("magnesium_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("magnesium_block"))
            .transform(tagBlockAndItem("storage_blocks/magnesium"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Magnesium")
            .register();

    public static final BlockEntry<Block> TUNGSTEN_BLOCK = REGISTRATE.block("tungsten_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_DIAMOND_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("tungsten_block"))
            .transform(tagBlockAndItem("storage_blocks/tungsten"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Tungsten")
            .register();


    // Resource Blocks, registrate
    public static final BlockEntry<Block> MAGNESITE_BLOCK = REGISTRATE.block("magnesite_block", Block::new)
            .initialProperties(() -> RAW_GOLD_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_PINK).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .lang("Block of Raw Magnesite")
            .transform(tagBlockAndItem("storage_blocks/raw_magenesite"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .register();

    public static final BlockEntry<Block> MAGNESIA_BLOCK = REGISTRATE.block("magnesia_block", Block::new)
            .initialProperties(() -> RAW_GOLD_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_PINK).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .lang("Block of Raw Magnesia")
            .transform(tagBlockAndItem("storage_blocks/raw_magenesia"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .register();

    public static final BlockEntry<Block> QUICKLIME_BLOCK = REGISTRATE.block("quicklime_block", Block::new)
            .initialProperties(() -> RAW_GOLD_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_PINK).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .lang("Block of Quicklime")
            .transform(tagBlockAndItem("storage_blocks/quicklime"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .register();

    // Building Blocks
    public static final BlockEntry<Block> GENERATOR_BRICK = REGISTRATE.block("generator_brick", Block::new)
            .properties(p -> p.sound(SoundType.STONE)
                    .mapColor(MapColor.STONE)
                    .requiresCorrectToolForDrops()
                    .strength(2, 10)
            )
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .blockstate(FHBlockStateGen.existed())
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Generator Bricks")
            .register();

    public static final BlockEntry<Block> GENERATOR_CORE_T1 = REGISTRATE.block("generator_core_t1", Block::new)
            .properties(p -> p.sound(SoundType.STONE)
                    .mapColor(MapColor.STONE)
                    .requiresCorrectToolForDrops()
                    .strength(2, 10)
            )
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .blockstate(FHBlockStateGen.existed())
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Basic Generator Core")
            .register();

    public static final BlockEntry<Block> GENERATOR_AMPLIFIER_T1 = REGISTRATE.block("generator_amplifier_r1", Block::new)
            .properties(p -> p.sound(SoundType.STONE)
                    .mapColor(MapColor.STONE)
                    .requiresCorrectToolForDrops()
                    .strength(2, 10)
            )
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .blockstate(FHBlockStateGen.existed())
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Basic Generator Amplifier")
            .register();

    public static final BlockEntry<Block> DURALUMIN_SHEETMETAL = REGISTRATE.block("duralumin_sheetmetal", Block::new)
            .properties(p -> p.mapColor(MapColor.METAL).sound(SoundType.METAL).strength(2, 2))
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .transform(tagBlockAndItem("sheetmetals"))
            .build()
            .register();

    public static final BlockEntry<Block> REFRACTORY_BRICKS = REGISTRATE.block("refractory_bricks", Block::new)
            .initialProperties(() -> BRICKS)
            .properties(p -> p.mapColor(MapColor.COLOR_ORANGE).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .simpleItem()
            .register();

    public static final BlockEntry<Block> HIGH_REFRACTORY_BRICKS = REGISTRATE.block("high_refractory_bricks", Block::new)
            .initialProperties(() -> BRICKS)
            .properties(p -> p.mapColor(MapColor.COLOR_ORANGE).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_STONE_TOOL)
            .simpleItem()
            .register();

    public static final BlockEntry<Block> PACKED_SNOW = REGISTRATE.block("packed_snow", Block::new)
            .initialProperties(() -> SNOW_BLOCK)
            .properties(p -> p.strength(0.5F))
            .tag(BlockTags.MINEABLE_WITH_SHOVEL)
            .tag(BlockTags.SNOW)
            .tag(FHTags.Blocks.SNOW_MOVEMENT.tag)
            .simpleItem()
            .register();

    public static final BlockEntry<SlabBlock> PACKED_SNOW_SLAB = REGISTRATE.block("packed_snow_slab", SlabBlock::new)
            .initialProperties(() -> SNOW_BLOCK)
            .properties(p -> p.strength(0.5F))
            .blockstate((c, p) -> {
                p.slabBlock(c.get(), p.modLoc("block/packed_snow"), p.modLoc("block/packed_snow"));
            })
            .tag(BlockTags.MINEABLE_WITH_SHOVEL)
            .tag(BlockTags.SNOW)
            .tag(BlockTags.SLABS)
            .tag(FHTags.Blocks.SNOW_MOVEMENT.tag)
            .simpleItem()
            .register();

    // Decoration Blocks
    // BLOOD_BLOCK
    public static final BlockEntry<bloodBlock> BLOOD_BLOCK = REGISTRATE.block("blood_block", bloodBlock::new)
            .properties(p -> p.mapColor(MapColor.COLOR_RED)
                    .sound(SoundType.STONE)
                    .strength(0.5F).noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(BlockTags.MINEABLE_WITH_AXE)
            .loot((p, b) -> p.add(b, VanillaBlockLoot.noDrop()))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Blood")
            .register();
    // BONE_BLOCK
    public static final BlockEntry<BoneBlock> BONE_BLOCK = REGISTRATE.block("bone_block", BoneBlock::new)
            .properties(p -> p.mapColor(MapColor.SNOW)
                    .sound(SoundType.BONE_BLOCK)
                    .strength(0.0F).noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(BlockTags.MINEABLE_WITH_AXE)
            .loot((p, b) -> p.add(b, VanillaBlockLoot.noDrop()))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Pile of Bones")
            .register();
    // SMALL_GARAGE
    public static final BlockEntry<SmallGarage> SMALL_GARAGE = REGISTRATE.block("small_garage", SmallGarage::new)
            .properties(p -> p.mapColor(MapColor.COLOR_BROWN)
                    .sound(SoundType.METAL)
                    .strength(0.5F).noOcclusion())
            .tag(BlockTags.MINEABLE_WITH_AXE)
            .blockstate(FHBlockStateGen.existed())
            .loot((p, b) -> p.add(b, VanillaBlockLoot.noDrop()))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Small Garage")
            .register();
    // PACKAGE_BLOCK
    public static final BlockEntry<PackageBlock> PACKAGE_BLOCK = REGISTRATE.block("package_block", PackageBlock::new)
            .properties(p -> p.mapColor(MapColor.COLOR_BROWN)
                    .sound(SoundType.WOOD)
                    .strength(0.5F))
            .tag(BlockTags.MINEABLE_WITH_AXE)
            .blockstate(FHBlockStateGen.existed())
            .loot((p, b) -> p.add(b, VanillaBlockLoot.noDrop()))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Abandoned Package")
            .register();
    // PEBBLE_BLOCK
    public static final BlockEntry<PebbleBlock> PEBBLE_BLOCK = REGISTRATE.block("pebble_block", PebbleBlock::new)
            .properties(p -> p.mapColor(MapColor.STONE)
                    .sound(SoundType.GRAVEL)
                    .strength(0.0F).noOcclusion())
            .tag(BlockTags.MINEABLE_WITH_AXE)
            .blockstate(FHBlockStateGen.existed())
            .loot((p, b) -> p.add(b, VanillaBlockLoot.noDrop()))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Pebbles")
            .register();
    // ODD_MARK
    public static final BlockEntry<OddMark> ODD_MARK = REGISTRATE.block("odd_mark", OddMark::new)
            .properties(p -> p.mapColor(MapColor.COLOR_RED)
                    .sound(SoundType.STONE)
                    .strength(0.0F).noOcclusion())
            .tag(BlockTags.MINEABLE_WITH_AXE)
            .blockstate(FHBlockStateGen.existed())
            .loot((p, b) -> p.add(b, VanillaBlockLoot.noDrop()))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Odd Mark")
            .register();
    // WOODEN_BOX
    public static final BlockEntry<WoodenBox> WOODEN_BOX = REGISTRATE.block("wooden_box", WoodenBox::new)
            .properties(p -> p.mapColor(MapColor.WOOD)
                    .sound(SoundType.WOOD)
                    .strength(0.5F))
            .tag(BlockTags.MINEABLE_WITH_AXE)
            .blockstate(FHBlockStateGen.existed())
            .loot((p, b) -> p.add(b, VanillaBlockLoot.noDrop()))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Wooden Box")
            .register();
    // MAKESHIFT_GENERATOR_BROKEN
    public static final BlockEntry<Block> MAKESHIFT_GENERATOR_BROKEN = REGISTRATE.block("makeshift_generator_broken", Block::new)
            .properties(p -> p.mapColor(MapColor.STONE)
                    .sound(SoundType.STONE)
                    .strength(45.0F, 800.0F))
            .blockstate(FHBlockStateGen.existed())
            .loot((p, b) -> p.add(b, VanillaBlockLoot.noDrop()))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Broken Generator Core")
            .loot((p, b) -> p.add(b, VanillaBlockLoot.noDrop()))
            .register();
    // BROKEN_PLATE
    public static final BlockEntry<Block> BROKEN_PLATE = REGISTRATE.block("broken_plate", Block::new)
            .properties(p -> p.mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(45.0F, 800.0F))
            .blockstate(FHBlockStateGen.existed())
            .loot((p, b) -> p.add(b, VanillaBlockLoot.noDrop()))
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Broken Generator Plating")
            .loot((p, b) -> p.add(b, VanillaBlockLoot.noDrop()))
            .register();

    public static final BlockEntry<Block> CHASSIS = REGISTRATE.block("chassis", Block::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.simpleCubeAll("ruined_machines/chassis"))
            .simpleItem()
            .register();
    public static final BlockEntry<Block> RUINED_FLUCTUATING = REGISTRATE.block("ruined_fluctuating", Block::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.simpleCubeAll("ruined_machines/ruined_fluctuating"))
            .simpleItem()
            .lang("Fluctuating Ruined Block")
            .register();
    public static final BlockEntry<Block> RUINED_JAGGED = REGISTRATE.block("ruined_jagged", Block::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.simpleCubeAll("ruined_machines/ruined_jagged"))
            .simpleItem()
            .lang("Jagged Ruined Block")
            .register();
    // ruined ladder
    public static final BlockEntry<RotatedPillarBlock> RUINED_LADDER = REGISTRATE.block("ruined_ladder", RotatedPillarBlock::new)
            .transform(ruinedMachines())
            .blockstate((c, p) -> {
                p.axisBlock(c.get(), p.modLoc("block/ruined_machines/ruined_ladder"), p.modLoc("block/ruined_machines/ruined_fluctuating"));
            })
            .simpleItem()
            .lang("Ruined Ladder")
            .register();
    // ruined scale tile bordered
    public static final BlockEntry<Block> RUINED_SCALE_TILE_BORDERED = REGISTRATE.block("ruined_scale_tile_bordered", Block::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.simpleCubeAll("ruined_machines/ruined_scale_tile_bordered"))
            .simpleItem()
            .lang("Bordered Ruined Scale Tile")
            .register();
    // ruined scale tile borderless
    public static final BlockEntry<Block> RUINED_SCALE_TILE_BORDERLESS = REGISTRATE.block("ruined_scale_tile_borderless", Block::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.simpleCubeAll("ruined_machines/ruined_scale_tile_borderless"))
            .simpleItem()
            .lang("Borderless Ruined Scale Tile")
            .register();
    // ruined striped bordered
    public static final BlockEntry<Block> RUINED_STRIPED_BORDERED = REGISTRATE.block("ruined_striped_bordered", Block::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.simpleCubeAll("ruined_machines/ruined_striped_bordered"))
            .simpleItem()
            .lang("Bordered Ruined Striped Block")
            .register();
    // ruined striped borderless
    public static final BlockEntry<Block> RUINED_STRIPED_BORDERLESS = REGISTRATE.block("ruined_striped_borderless", Block::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.simpleCubeAll("ruined_machines/ruined_striped_borderless"))
            .simpleItem()
            .lang("Borderless Ruined Striped Block")
            .register();
    // ruined general machine
    // this is a block with six different side textures
    // TODO: need new block types

    public static final BlockEntry<CDirectionalFacingBlock> RUINED_MACHINE_GENERAL = REGISTRATE.block("ruined_machine_general", CDirectionalFacingBlock::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.existed())
            .simpleItem()
            .register();
    // ruined_machine_general_chassis
    public static final BlockEntry<CDirectionalFacingBlock> RUINED_MACHINE_GENERAL_CHASSIS = REGISTRATE.block("ruined_machine_general_chassis", CDirectionalFacingBlock::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.existed())
            .simpleItem()
            .register();
    // ruined_machine_general_screen
    public static final BlockEntry<CDirectionalFacingBlock> RUINED_MACHINE_GENERAL_SCREEN = REGISTRATE.block("ruined_machine_general_screen", CDirectionalFacingBlock::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.existed())
            .simpleItem()
            .register();
    // ruined_machine_general_screen_cracked
    public static final BlockEntry<CDirectionalFacingBlock> RUINED_MACHINE_GENERAL_SCREEN_CRACKED = REGISTRATE.block("ruined_machine_general_screen_cracked", CDirectionalFacingBlock::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.existed())
            .simpleItem()
            .register();
    // ruined_machine_general_storage
    public static final BlockEntry<CDirectionalFacingBlock> RUINED_MACHINE_GENERAL_STORAGE = REGISTRATE.block("ruined_machine_general_storage", CDirectionalFacingBlock::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.existed())
            .simpleItem()
            .register();
    // OBJs
    public static final BlockEntry<CDirectionalRotatableBlock> RUINED_MACHINE_BUTTONS = REGISTRATE.block("ruined_machine_buttons", CDirectionalRotatableBlock::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.rotateOrient("ruined_machine_buttons"))
            .simpleItem()
            .register();
    public static final BlockEntry<CDirectionalRotatableBlock> RUINED_MACHINE_SCREEN = REGISTRATE.block("ruined_machine_screen", CDirectionalRotatableBlock::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.rotateOrient("ruined_machine_screen"))
            .simpleItem()
            .register();
    public static final BlockEntry<CDirectionalRotatableBlock> RUINED_MACHINE_SCREEN_CRACKED = REGISTRATE.block("ruined_machine_screen_cracked", CDirectionalRotatableBlock::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.rotateOrient("ruined_machine_screen_cracked"))
            .simpleItem()
            .register();
    public static final BlockEntry<CDirectionalRotatableBlock> RUINED_MACHINE_SWITCH = REGISTRATE.block("ruined_machine_switch", CDirectionalRotatableBlock::new)
            .transform(ruinedMachines())
            .blockstate(FHBlockStateGen.rotateOrient("ruined_machine_switch"))
            .simpleItem()
            .register();
    //Lab Blocks
    public static final BlockEntry<Block> LAB_BLOCK = REGISTRATE.block("lab_block", Block::new)
            .transform(FHBlockStateGen.lab_block())
            .blockstate(FHBlockStateGen.simpleCubeAll("lab_block/lab_block"))
            .simpleItem()
            .lang("Lab Block")
            .register();
    public static final BlockEntry<Block> STUDDED_LAB_BLOCK = REGISTRATE.block("studded_lab_block", Block::new)
            .transform(FHBlockStateGen.lab_block())
            .blockstate(FHBlockStateGen.simpleCubeAll("lab_block/studded_lab_block"))
            .simpleItem()
            .lang("Studded Lab Block")
            .register();
    public static final BlockEntry<Block> FRAMED_LAB_BLOCK = REGISTRATE.block("framed_lab_block", Block::new)
            .transform(FHBlockStateGen.lab_block())
            .blockstate(FHBlockStateGen.simpleCubeAll("lab_block/framed_lab_block"))
            .simpleItem()
            .lang("framed Lab Block")
            .register();
    public static final BlockEntry<Block> LAB_BLOCK_TILE = REGISTRATE.block("lab_block_tile", Block::new)
            .transform(FHBlockStateGen.lab_block())
            .blockstate(FHBlockStateGen.simpleCubeAll("lab_block/lab_block_tile"))
            .simpleItem()
            .lang("Lab Block Tile")
            .register();
    public static final BlockEntry<Block> LAB_BLOCK_SMALL_TILE = REGISTRATE.block("lab_block_small_tile", Block::new)
            .transform(FHBlockStateGen.lab_block())
            .blockstate(FHBlockStateGen.simpleCubeAll("lab_block/lab_block_small_tile"))
            .lang("Lab Block Small Tile")
            .simpleItem()
            .register();
    public static final BlockEntry<Block> LAB_BLOCK_ACOUSTIC_DIFFUSER = REGISTRATE.block("lab_block_acoustic_diffuser", Block::new)
            .transform(FHBlockStateGen.lab_block())
            .blockstate(FHBlockStateGen.simpleCubeAll("lab_block/lab_block_acoustic_diffuser"))
            .lang("Lab Block Acoustic Diffuser")
            .simpleItem()
            .register();
    public static final BlockEntry<Block> LAB_BLOCK_CABINET = REGISTRATE.block("lab_block_cabinet", Block::new)
            .transform(FHBlockStateGen.lab_block())
            .blockstate(FHBlockStateGen.simpleCubeAll("lab_block/lab_block_cabinet"))
            .lang("Lab Block Cabinet")
            .simpleItem()
            .register();
    public static final BlockEntry<Block> LAB_VENT = REGISTRATE.block("lab_vent", Block::new)
            .transform(FHBlockStateGen.lab_block())
            .blockstate(FHBlockStateGen.simpleCubeAll("lab_block/lab_vent"))
            .lang("Lab Vent")
            .simpleItem()
            .register();
    public static final List<BlockEntry<Block>> LAB_BLOCK_NUMBER=CFunctionUtils.generate(0, 10, i-> REGISTRATE.block("lab_block_number_"+i, Block::new)
        .transform(FHBlockStateGen.lab_block())
        .blockstate(FHBlockStateGen.simpleCubeAll("lab_block/lab_block_number_"+i))
        .lang("Lab Block Number "+i)
        .simpleItem()
        .register());
    public static final List<BlockEntry<Block>> LAB_BLOCK_ALPHABET=CFunctionUtils.generate(0, 26, i-> REGISTRATE.block("lab_block_alphabet_"+Character.toString('a'+i), Block::new)
        .transform(FHBlockStateGen.lab_block())
        .blockstate(FHBlockStateGen.simpleCubeAll("lab_block/lab_block_alphabet_"+Character.toString('a'+i)))
        .lang("Lab Block Alphabet "+Character.toString('A'+i))
        .simpleItem()
        .register());
    public static final String[] SIGN_IDS=new String[] {"stop","restricted","arrow_left","arrow_right","danger"};
    public static final List<BlockEntry<Block>> LAB_BLOCK_SIGN=CFunctionUtils.generate(0, 5, i-> REGISTRATE.block("lab_block_sign_"+SIGN_IDS[i], Block::new)
        .transform(FHBlockStateGen.lab_block())
        .blockstate(FHBlockStateGen.simpleCubeAll("lab_block/lab_block_sign_"+i))
        .simpleItem()
        .register());
    public static final BlockEntry<HDBlock> LAB_BLOCK_SCREEN = REGISTRATE.block("lab_block_screen", HDBlock::new)
            .transform(FHBlockStateGen.lab_block())
            .blockstate(FHBlockStateGen.existed())
            .lang("Lab Block Screen")
            .simpleItem()
            .register();
    public static final String[] SCREEN_IDS=new String[] {"console","flow","dialog","smile"};
    public static final List<BlockEntry<HDBlock>> LAB_BLOCK_SCREEN_ON = CFunctionUtils.generate(0, 4, i->REGISTRATE.block("lab_block_screen_"+SCREEN_IDS[i], HDBlock::new)
            .transform(FHBlockStateGen.lab_block())
            .blockstate(FHBlockStateGen.horizontalFrontBlock("block/lab_block_screen_"+SCREEN_IDS[i],"block/lab_block/lab_block_screen_on_"+i,"block/lab_block/lab_block"))
            .simpleItem()
            .register());
    public static final String[] CONTROL_PANEL_IDS=new String[] {"master","switches","controller"};
    public static final List<BlockEntry<HDBlock>> LAB_CONTROL_PANEL = CFunctionUtils.generate(0, 3, i->REGISTRATE.block("lab_control_panel_"+CONTROL_PANEL_IDS[i], HDBlock::new)
            .transform(FHBlockStateGen.lab_block())
            .blockstate(FHBlockStateGen.horizontalFrontBlock("block/lab_control_panel_"+CONTROL_PANEL_IDS[i],"block/lab_block/lab_control_panel_"+i,"block/lab_block/lab_block"))
            .simpleItem()
            .register());
    public static final BlockEntry<LabPanelLightBlock> LAB_PANEL_LIGHT = REGISTRATE.block("lab_panel_light", LabPanelLightBlock::new)
            .transform(FHBlockStateGen.lab_block())
            .properties(properties -> properties.lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 15 : 0))
            .blockstate(FHBlockStateGen.existed())
            .simpleItem()
            .register();
    public static final BlockEntry<LabPanelLightBlock> LAB_PANEL_LIGHT_INVERSED = REGISTRATE.block("lab_panel_light_inverse", LabPanelLightBlock::new)
        .transform(FHBlockStateGen.lab_block())
        .properties(properties -> properties.lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 0 : 15))
        .blockstate(FHBlockStateGen.existed())
        .item().model(FHBlockStateGen.blockModel("lab_panel_light_on"))
        .build()
        .register();

    public static final BlockEntry<Block> CONCRETE = REGISTRATE.block("concrete", Block::new)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY)
                    .requiresCorrectToolForDrops()
                    .strength(10, 20))
            .tag(BlockTags.MINEABLE_WITH_PICKAXE)
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .blockstate(FHBlockStateGen.existed())
            .item().model(FHBlockStateGen.existingItemModel()).build()
            .register();
    public static final List<BlockEntry<Block>> CONCRETE_CRACKED =  CFunctionUtils.generate(0, 7, i->REGISTRATE.block("concrete_cracked_"+i, Block::new)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY)
                    .requiresCorrectToolForDrops()
                    .strength(8, 20))
            .tag(BlockTags.MINEABLE_WITH_PICKAXE)
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .blockstate(FHBlockStateGen.simpleCubeAll("concrete/concrete_cracked_"+i))
            .simpleItem()
            .register());

    public static final BlockEntry<FHScaffoldingStairsBlock> METAL_SCAFFOLDING_STAIRS = REGISTRATE.block("metal_scaffolding_stairs", FHScaffoldingStairsBlock::new)
            .properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    .sound(SoundType.COPPER)
                    .strength(1.5F, 16))
            .tag(FHTags.Blocks.SCAFFOLDING.tag, BlockTags.MINEABLE_WITH_PICKAXE, BlockTags.NEEDS_STONE_TOOL, AllTags.AllBlockTags.WRENCH_PICKUP.tag)
            .blockstate(existed())
            .item(FHScaffoldingStairBlockItem::new)
            .build()
            .register();
    public static final BlockEntry<FHScaffoldingBlock> METAL_SCAFFOLDING = REGISTRATE.block("metal_scaffolding", FHScaffoldingBlock::new)
            .initialProperties(METAL_SCAFFOLDING_STAIRS)
            .properties(BlockBehaviour.Properties::dynamicShape)
            .tag(FHTags.Blocks.SCAFFOLDING.tag, BlockTags.MINEABLE_WITH_PICKAXE, BlockTags.NEEDS_STONE_TOOL, BlockTags.CLIMBABLE, AllTags.AllBlockTags.WRENCH_PICKUP.tag)
            .blockstate(existed())
            .item(FHScaffoldingBlockItem::new)
            .build()
            .register();

    public static final BlockEntry<FHScaffoldingStairsBlock> WOODEN_SCAFFOLDING_STAIRS = REGISTRATE.block("wooden_scaffolding_stairs", FHScaffoldingStairsBlock::new)
            .properties(p -> p.mapColor(MapColor.PODZOL)
                    .sound(SoundType.WOOD)
                    .noOcclusion()
                    .ignitedByLava()
                    .strength(1, 6))
            .tag(FHTags.Blocks.SCAFFOLDING.tag, BlockTags.MINEABLE_WITH_AXE, AllTags.AllBlockTags.WRENCH_PICKUP.tag)
            .blockstate(existed())
            .item(FHScaffoldingStairBlockItem::new)
            .build()
            .register();
    public static final BlockEntry<FHScaffoldingBlock> WOODEN_SCAFFOLDING = REGISTRATE.block("wooden_scaffolding", FHScaffoldingBlock::new)
            .initialProperties(WOODEN_SCAFFOLDING_STAIRS)
            .properties(BlockBehaviour.Properties::dynamicShape)
            .tag(FHTags.Blocks.SCAFFOLDING.tag, BlockTags.MINEABLE_WITH_AXE, BlockTags.CLIMBABLE, AllTags.AllBlockTags.WRENCH_PICKUP.tag)
            .blockstate(existed())
            .item(FHScaffoldingBlockItem::new)
            .build()
            .register();

    public static final BlockEntry<FHScaffoldingStairsBlock> TIMBER_METAL_SCAFFOLDING_STAIRS = REGISTRATE.block("timber_metal_scaffolding_stairs", FHScaffoldingStairsBlock::new)
            .properties(p -> p.mapColor(MapColor.PODZOL)
                    .noOcclusion()
                    .sound(SoundType.WOOD)
                    .strength(1, 12))
            .tag(FHTags.Blocks.SCAFFOLDING.tag, BlockTags.MINEABLE_WITH_PICKAXE, BlockTags.MINEABLE_WITH_AXE, AllTags.AllBlockTags.WRENCH_PICKUP.tag)
            .blockstate(existed())
            .item(FHScaffoldingStairBlockItem::new)
            .build()
            .register();
    public static final BlockEntry<FHScaffoldingBlock> TIMBER_METAL_SCAFFOLDING = REGISTRATE.block("timber_metal_scaffolding", FHScaffoldingBlock::new)
            .initialProperties(TIMBER_METAL_SCAFFOLDING_STAIRS)
            .properties(BlockBehaviour.Properties::dynamicShape)
            .tag(FHTags.Blocks.SCAFFOLDING.tag, BlockTags.MINEABLE_WITH_PICKAXE, BlockTags.MINEABLE_WITH_AXE, BlockTags.CLIMBABLE, AllTags.AllBlockTags.WRENCH_PICKUP.tag)
            .blockstate(existed())
            .item(FHScaffoldingBlockItem::new)
            .build()
            .register();

    public static final BlockEntry<WarehouseStorageRackBlock> WAREHOUSE_STORAGE_RACK = REGISTRATE.block("warehouse_storage_rack", WarehouseStorageRackBlock::new)
            .initialProperties(() -> Blocks.CHEST)
            .properties(BlockBehaviour.Properties::noOcclusion)
            .blockstate(FHBlockStateGen.existed())
            .simpleItem()
            .register();
    static {
        REGISTRATE.setCreativeTab(FHTabs.FUNCTIONAL_BLOCKS);
    }

    // RELIC_CHEST
    public static final BlockEntry<RelicChestBlock> RELIC_CHEST = REGISTRATE.block("relic_chest", RelicChestBlock::new)
            .properties(t -> t.mapColor(MapColor.METAL)
                    .sound(SoundType.STONE)
                    .requiresCorrectToolForDrops()
                    .strength(35, 600)
                    .noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();
    // INCUBATOR
    public static final BlockEntry<IncubatorBlock> INCUBATOR = REGISTRATE.block("incubator", p -> new IncubatorBlock(FHProps.woodenProps, FHBlockEntityTypes.INCUBATOR))
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.WOODEN_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();
    // HEAT_INCUBATOR
    public static final BlockEntry<HeatIncubatorBlock> HEAT_INCUBATOR = REGISTRATE.block("heat_incubator", p -> new HeatIncubatorBlock(FHProps.metalDecoProps, FHBlockEntityTypes.INCUBATOR2))
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Steam Incubator")
            .register();
    // HEAT_PIPE
    public static final BlockEntry<HeatPipeBlock> HEAT_PIPE = REGISTRATE.block("heat_pipe", HeatPipeBlock::new)
            .properties(t -> t.mapColor(MapColor.STONE)
                    .sound(SoundType.WOOD)
                    .strength(1, 5)
                    .noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.WOODEN_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();
    public static final BlockEntry<Block> ADIABATIC_WALL = REGISTRATE.block("adiabatic_wall", Block::new)
            .properties(p -> p.mapColor(MapColor.COLOR_CYAN).strength(2, 10).sound(SoundType.STONE))
            .blockstate(FHBlockStateGen.existed())
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();
    // DEBUG_HEATER
    public static final BlockEntry<DebugHeaterBlock> DEBUG_HEATER = REGISTRATE.block("debug_heater", DebugHeaterBlock::new)
            .properties(t -> t.mapColor(MapColor.STONE)
                    .sound(SoundType.STONE)
                    .requiresCorrectToolForDrops()
                    .strength(2, 10)
                    .noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();
    public static final BlockEntry<CreativeHeaterBlock> CREATIVE_HEATER = REGISTRATE.block("creative_heater", CreativeHeaterBlock::new)
            .properties(t -> t.mapColor(MapColor.STONE)
                    .sound(SoundType.STONE)
                    .requiresCorrectToolForDrops()
                    .strength(2, 10)
                    .noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();

    public static final BlockEntry<CassetteStoveBlock> CASSETTE_STOVE = REGISTRATE
            .block("cassette_stove", CassetteStoveBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL).sound(SoundType.METAL)
                    .strength(2.0F, 6.0F).requiresCorrectToolForDrops().noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(BlockTags.MINEABLE_WITH_PICKAXE, FHTags.Blocks.METAL_MACHINES.tag)
            .item().model(FHBlockStateGen.existingItemModel()).build()
            .lang("Cassette Stove")
            .register();

    public static final BlockEntry<IronRoomStoveBlock> IRON_ROOM_STOVE = REGISTRATE
            .block("iron_room_stove", IronRoomStoveBlock::new)
            .properties(p -> p.mapColor(MapColor.METAL).sound(SoundType.METAL)
                    .strength(3.0F, 10.0F).requiresCorrectToolForDrops().noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(BlockTags.MINEABLE_WITH_PICKAXE, FHTags.Blocks.METAL_MACHINES.tag)
            .item().model(FHBlockStateGen.existingItemModel()).build()
            .lang("Cast-Iron Room Stove")
            .register();

    // CHARGER
    public static final BlockEntry<ChargerBlock> CHARGER = REGISTRATE.block("charger", ChargerBlock::new)
            .properties(t -> t.mapColor(MapColor.STONE)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .strength(2, 10)
                    .noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Steam Charger")
            .register();
    // OIL_BURNER
    public static final BlockEntry<OilBurnerBlock> OIL_BURNER = REGISTRATE.block("oil_burner", OilBurnerBlock::new)
            .properties(t -> t.mapColor(MapColor.STONE)
                    .sound(SoundType.STONE)
                    .requiresCorrectToolForDrops()
                    .strength(2, 10)
                    .noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("Oil Incinerator")
            .register();
    // GAS_VENT
    public static final BlockEntry<GasVentBlock> GAS_VENT = REGISTRATE.block("gas_vent", GasVentBlock::new)
            .properties(t -> t.mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .strength(2, 10)
                    .noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();

    // SMOKE_BLOCK_T1
    public static final BlockEntry<SmokeBlockT1> SMOKE_BLOCK_T1 = REGISTRATE.block("smoke_block_t1", SmokeBlockT1::new)
            .properties(t -> t.mapColor(MapColor.STONE)
                    .sound(SoundType.STONE)
                    .requiresCorrectToolForDrops()
                    .strength(2, 10)
                    .noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .lang("T1 Smoke Generator")
            .register();

    // SAUNA_VENT
    public static final BlockEntry<SaunaBlock> SAUNA_VENT = REGISTRATE.block("sauna_vent", SaunaBlock::new)
            .properties(t -> t.mapColor(MapColor.STONE)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .strength(2, 10)
                    .noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();
    public static final BlockEntry<FountainBlock> FOUNTAIN_BASE = REGISTRATE.block("fountain_base", FountainBlock::new)
            .properties(t -> t.sound(SoundType.METAL)
                    .mapColor(MapColor.METAL)
                    .requiresCorrectToolForDrops()
                    .strength(2, 10)
                    .noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();
    public static final BlockEntry<FountainNozzleBlock> FOUNTAIN_NOZZLE = REGISTRATE.block("fountain_nozzle", FountainNozzleBlock::new)
            .properties(t -> t.sound(SoundType.METAL)
                    .mapColor(MapColor.METAL)
                    .requiresCorrectToolForDrops()
                    .strength(2, 10)
                    .noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();
    public static final BlockEntry<SteamCoreBlock> STEAM_CORE = REGISTRATE.block("steam_core", SteamCoreBlock::new)
            .properties(t -> t.sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .strength(2, 10)
                    .noOcclusion())
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.SAFE_NBT.tag)
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .item()
            .model(FHBlockStateGen.blockModel("steam_core/item"))
            .build()
            .register();
    public static final BlockEntry<VAWTBlock> FABRIC_VAWT = REGISTRATE.block("fabric_vawt",
                    p -> VAWTBlock.create(FHProps.woodenProps, "fabric", 120, 1.25F, Shapes.or(Block.box(0, 9, 0, 16, 32, 16), Block.box(6, 0, 6, 10, 9, 10))))
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.WOODEN_MACHINES.tag)
            .tag(BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON)
            .lang("VAWT (Fabric)")
            .item((b,p)->new VAWTItem(b,p,b.type))
            .model(FHBlockStateGen.existingItemModel()).build()
            .register();
    public static final BlockEntry<VAWTBlock> METAL_VAWT = REGISTRATE.block("metal_vawt",
                    p -> VAWTBlock.create(FHProps.metalDecoProps, "metal", 240, 1F,Shapes.or(Block.box(0, 9, 0, 16, 32, 16), Block.box(6, 0, 6, 10, 9, 10))))
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .tag(BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON)
            .lang("VAWT (Metal)")
            .item((b,p)->new VAWTItem(b,p,b.type))
            .model(FHBlockStateGen.existingItemModel()).build()
            .register();
    public static final BlockEntry<VAWTBlock> ALLOY_VAWT = REGISTRATE.block("alloy_vawt",
                    p -> VAWTBlock.create(FHProps.metalDecoProps, "alloy", 480, 1.125F, Shapes.or(Block.box(0, 9, 0, 16, 32, 16), Block.box(6, 0, 6, 10, 9, 10))))
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .tag(BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON)
            .lang("VAWT (Alloy)")
            .item((b,p)->new VAWTItem(b,p,b.type))
            .model(FHBlockStateGen.existingItemModel()).build()
            .register();
    public static final BlockEntry<VAWTBlock> DSP_VAWT = REGISTRATE.block("dsp_vawt",
                    p -> VAWTBlock.create(FHProps.metalDecoProps, "dsp", Integer.MAX_VALUE, 1.0F, Shapes.or(Block.box(0, 9, 0, 16, 32, 16), Block.box(6, 0, 6, 10, 9, 10))))
            .blockstate(FHBlockStateGen.existed())
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .tag(BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON)
            .lang("VAWT (DSP)")
            .item((b,p)->new VAWTItem(b,p,b.type))
            .model(FHBlockStateGen.existingItemModel()).build()
            .register();
    public static final BlockEntry<GunpowderBarrelBlock> GUNPOWDER_BARREL = REGISTRATE.block("gunpowder_barrel", p -> new GunpowderBarrelBlock(FHProps.woodenProps))
            .lang("Gunpowder Barrel")
            .tag(FHTags.Blocks.WOODEN_MACHINES.tag)
            .blockstate(FHBlockStateGen.existed())
            .item(GunpowderBarrelItem::new)
            .model(existingItemModel())
            .build()
            .register();
    // WARDROBE, "wardrobe", like Blocks.SPRUCE_DOOR
    public static final BlockEntry<WardrobeBlock> WARDROBE = REGISTRATE.block("wardrobe", WardrobeBlock::new)
            .initialProperties(() -> Blocks.SPRUCE_DOOR)
            .blockstate(FHBlockStateGen.wardrobeState("wardrobe"))
            .tag(FHTags.Blocks.WOODEN_MACHINES.tag)
            .tag(FHTags.Blocks.NON_MOVABLE.tag)
            .item()
            .model(FHBlockStateGen.existingItemModel())
            .build()
            .register();

    // ITown blocks, registrate
    public static final BlockEntry<HouseBlock> HOUSE = REGISTRATE.block("house", HouseBlock::new)
            .properties(t -> AbstractTownBuildingBlock.TOWN_BUILDING_CORE_BLOCK_BASE_PROPERTY)
            .tag(FHTags.Blocks.TOWN_BLOCKS.tag)
            .simpleItem()
            .lang("House")
            .register();

    public static final BlockEntry<WarehouseBlock> WAREHOUSE = REGISTRATE.block("warehouse", WarehouseBlock::new)
            .properties(t -> AbstractTownBuildingBlock.TOWN_BUILDING_CORE_BLOCK_BASE_PROPERTY)
            .tag(FHTags.Blocks.TOWN_BLOCKS.tag)
            .transform(axeOnly())
            .simpleItem()
            .lang("Warehouse")
            .register();

    public static final BlockEntry<WarehouseInterfaceBlock> WAREHOUSE_INTERFACE =
            REGISTRATE.block("warehouse_interface", WarehouseInterfaceBlock::new)
                    .initialProperties(() -> Blocks.IRON_BLOCK)
                    .tag(FHTags.Blocks.TOWN_WALLS.tag)
                    .tag(FHTags.Blocks.METAL_MACHINES.tag)
                    .blockstate(FHBlockStateGen.existed())
                    .item()
                    .model(existingItemModel())
                    .build()
                    .lang("Warehouse Interface")
                    .register();

    public static final BlockEntry<com.teammoeg.frostedheart.content.plc.PlcBlock> PLC = REGISTRATE.block("plc", com.teammoeg.frostedheart.content.plc.PlcBlock::new)
            .initialProperties(() -> Blocks.IRON_BLOCK)
            .tag(FHTags.Blocks.METAL_MACHINES.tag)
            .blockstate(FHBlockStateGen.existed())
            .item().model(existingItemModel()).build()
            .lang("PLC").register();
    public static final BlockEntry<TemperatureSensorBlock> TEMPERATURE_SENSOR =
            REGISTRATE.block("temperature_sensor", TemperatureSensorBlock::new)
                    .initialProperties(() -> Blocks.IRON_BLOCK)
                    .properties(p -> p.noOcclusion())
                    .tag(FHTags.Blocks.METAL_MACHINES.tag)
                    .blockstate(FHBlockStateGen.existed())
                    .item().model(existingItemModel()).build()
                    .lang("Temperature Sensor").register();

    public static final BlockEntry<TemperatureSensorBlock> WEATHER_FORECASTER =
            REGISTRATE.block("weather_forecaster", TemperatureSensorBlock::new)
                    .initialProperties(() -> Blocks.IRON_BLOCK)
                    .properties(p -> p.noOcclusion())
                    .tag(FHTags.Blocks.METAL_MACHINES.tag)
                    .blockstate(FHBlockStateGen.existed())
                    .item().model(existingItemModel()).build()
                    .lang("Weather Forecaster").register();

    public static final BlockEntry<WarehouseLevelEmitterBlock> WAREHOUSE_LEVEL_EMITTER =
            REGISTRATE.block("warehouse_level_emitter", WarehouseLevelEmitterBlock::new)
                    .initialProperties(() -> Blocks.IRON_BLOCK)
                    .tag(FHTags.Blocks.TOWN_WALLS.tag)
                    .tag(FHTags.Blocks.METAL_MACHINES.tag)
                    .blockstate(FHBlockStateGen.existed())
                    .item()
                    .model(existingItemModel())
                    .build()
                    .lang("Warehouse Level Emitter")
                    .register();

    public static final BlockEntry<P2PTerminalBlock> SHIPPING_TERMINAL =
            REGISTRATE.block("shipping_terminal",
                            properties -> new P2PTerminalBlock(properties,
                                    P2PTerminalRole.SHIPPING))
                    .initialProperties(() -> Blocks.IRON_BLOCK)
                    .tag(FHTags.Blocks.TOWN_WALLS.tag)
                    .tag(FHTags.Blocks.METAL_MACHINES.tag)
                    .blockstate(FHBlockStateGen.existed())
                    .item().model(existingItemModel()).build()
                    .lang("Shipping Terminal")
                    .register();

    public static final BlockEntry<P2PTerminalBlock> RECEIVING_TERMINAL =
            REGISTRATE.block("receiving_terminal",
                            properties -> new P2PTerminalBlock(properties,
                                    P2PTerminalRole.RECEIVING))
                    .initialProperties(() -> Blocks.IRON_BLOCK)
                    .tag(FHTags.Blocks.TOWN_WALLS.tag)
                    .tag(FHTags.Blocks.METAL_MACHINES.tag)
                    .blockstate(FHBlockStateGen.existed())
                    .item().model(existingItemModel()).build()
                    .lang("Receiving Terminal")
                    .register();

    public static final BlockEntry<P2PTerminalBlock> BIDIRECTIONAL_LOGISTICS_TERMINAL =
            REGISTRATE.block("bidirectional_logistics_terminal",
                            properties -> new P2PTerminalBlock(properties,
                                    P2PTerminalRole.BIDIRECTIONAL))
                    .initialProperties(() -> Blocks.IRON_BLOCK)
                    .tag(FHTags.Blocks.TOWN_WALLS.tag)
                    .tag(FHTags.Blocks.METAL_MACHINES.tag)
                    .blockstate(FHBlockStateGen.existed())
                    .item().model(existingItemModel()).build()
                    .lang("Bidirectional Logistics Terminal")
                    .register();

    public static final BlockEntry<MineBlock> MINE = REGISTRATE.block("mine", MineBlock::new)
            .properties(t -> AbstractTownBuildingBlock.TOWN_BUILDING_CORE_BLOCK_BASE_PROPERTY)
            .tag(FHTags.Blocks.TOWN_BLOCKS.tag)
            .transform(axeOnly())
            .simpleItem()
            .lang("Mining Camp")
            .register();

    public static final BlockEntry<MineBaseBlock> MINE_BASE = REGISTRATE.block("mine_base", MineBaseBlock::new)
            .properties(t -> AbstractTownBuildingBlock.TOWN_BUILDING_CORE_BLOCK_BASE_PROPERTY)
            .tag(FHTags.Blocks.TOWN_BLOCKS.tag)
            .transform(axeOnly())
            .simpleItem()
            .lang("Mining Base")
            .register();

    public static final BlockEntry<HuntingBaseBlock> HUNTING_BASE = REGISTRATE.block("hunting_base", HuntingBaseBlock::new)
            .properties(t -> AbstractTownBuildingBlock.TOWN_BUILDING_CORE_BLOCK_BASE_PROPERTY)
            .tag(FHTags.Blocks.TOWN_BLOCKS.tag)
            .transform(axeOnly())
            .simpleItem()
            .lang("Hunting Base")
            .register();

    public static final BlockEntry<LaborDispatchBlock> LABOR_DISPATCH = REGISTRATE
            .block("labor_dispatch", LaborDispatchBlock::new)
            .properties(t -> AbstractTownBuildingBlock.TOWN_BUILDING_CORE_BLOCK_BASE_PROPERTY)
            .tag(FHTags.Blocks.TOWN_BLOCKS.tag)
            .transform(axeOnly())
            .blockstate(FHBlockStateGen.simpleCubeAll("transport_station"))
            .simpleItem()
            .lang("Labor Dispatch Agency")
            .register();

    public static final BlockEntry<TransportStationBlock> TRANSPORT_STATION = REGISTRATE
            .block("transport_station", TransportStationBlock::new)
            .properties(t -> AbstractTownBuildingBlock.TOWN_BUILDING_CORE_BLOCK_BASE_PROPERTY)
            .tag(FHTags.Blocks.TOWN_BLOCKS.tag)
            .transform(axeOnly())
            .simpleItem()
            .lang("Transport Station")
            .register();

    public static final BlockEntry<com.teammoeg.frostedheart.content.town.buildings.workshop.CraftingWorkshopBlock> CRAFTING_WORKSHOP = REGISTRATE
        .block("crafting_workshop", com.teammoeg.frostedheart.content.town.buildings.workshop.CraftingWorkshopBlock::new)
        .properties(t -> AbstractTownBuildingBlock.TOWN_BUILDING_CORE_BLOCK_BASE_PROPERTY)
        .tag(FHTags.Blocks.TOWN_BLOCKS.tag)
        .transform(axeOnly())
        .blockstate((ctx, provider) -> {
            var side = provider.modLoc("block/transport_station");
            provider.simpleBlock(ctx.get(), provider.models().cube(ctx.getName(), provider.mcLoc("block/spruce_planks"),
                provider.mcLoc("block/crafting_table_top"), side, side, side, side).texture("particle", side));
        })
        .simpleItem().lang("Crafting Workshop").register();

    public static final BlockEntry<com.teammoeg.frostedheart.content.town.buildings.workshop.BlacksmithBlock> BLACKSMITH = REGISTRATE
        .block("blacksmith", com.teammoeg.frostedheart.content.town.buildings.workshop.BlacksmithBlock::new)
        .properties(t -> AbstractTownBuildingBlock.TOWN_BUILDING_CORE_BLOCK_BASE_PROPERTY)
        .tag(FHTags.Blocks.TOWN_BLOCKS.tag)
        .transform(axeOnly())
        .blockstate((ctx, provider) -> {
            var side = provider.modLoc("block/transport_station");
            provider.simpleBlock(ctx.get(), provider.models().cube(ctx.getName(), provider.mcLoc("block/spruce_planks"),
                provider.mcLoc("block/smithing_table_top"), side, side, side, side).texture("particle", side));
        })
        .simpleItem().lang("Blacksmith").register();

    public static final BlockEntry<ResearchInstituteBlock> RESEARCH_INSTITUTE = REGISTRATE
            .block("research_institute", ResearchInstituteBlock::new)
            .properties(t -> AbstractTownBuildingBlock.TOWN_BUILDING_CORE_BLOCK_BASE_PROPERTY)
            .tag(FHTags.Blocks.TOWN_BLOCKS.tag)
            .transform(axeOnly())
            .simpleItem()
            .lang("Research Institute")
            .register();
    // Logistic blocks
    public static final BlockEntry<LogisticChestBlock<RequesterTileEntity>> REQUESTER_CHEST = REGISTRATE.block("requester_chest", o->new LogisticChestBlock<>(o,FHBlockEntityTypes.REQUESTER_CHEST))
            .initialProperties(() -> Blocks.CHEST)
            .properties(BlockBehaviour.Properties::noOcclusion)
            .blockstate(FHBlockStateGen.simpleObj(FHMain.rl("bot_dock_in")))
            .tag(FHTags.Blocks.METAL_MACHINES.get())
            .simpleItem()
            .register();
    public static final BlockEntry<LogisticChestBlock<StorageTileEntity>> STORAGE_CHEST = REGISTRATE.block("storage_chest", o->new LogisticChestBlock<>(o,FHBlockEntityTypes.STORAGE_CHEST))
            .initialProperties(() -> Blocks.CHEST)
            .properties(BlockBehaviour.Properties::noOcclusion)
            .blockstate(FHBlockStateGen.simpleObj(FHMain.rl("bot_dock_transfer")))
            .tag(FHTags.Blocks.METAL_MACHINES.get())
            .simpleItem()
            .register();
    public static final BlockEntry<LogisticChestBlock<SupplierTileEntity>> SUPPLIER_CHEST = REGISTRATE.block("supplier_chest", o->new LogisticChestBlock<>(o,FHBlockEntityTypes.SUPPLIER_CHEST))
            .initialProperties(() -> Blocks.CHEST)
            .properties(BlockBehaviour.Properties::noOcclusion)
            .blockstate(FHBlockStateGen.simpleObj(FHMain.rl("bot_dock_out")))
            .tag(FHTags.Blocks.METAL_MACHINES.get())
            .simpleItem()
            .register();
    public static final BlockEntry<LogisticChestBlock<NetworkCoreTileEntity>> TEST_LOGISTIC_CORE = REGISTRATE.block("test_logistic_core", o->new LogisticChestBlock<>(o,FHBlockEntityTypes.NETWORK_CORE))
            .initialProperties(() -> Blocks.CHEST)
            .properties(BlockBehaviour.Properties::noOcclusion)
            .blockstate(FHBlockStateGen.simpleObj(FHMain.rl("bot_dispatcher")))
            .tag(FHTags.Blocks.METAL_MACHINES.get())
            .simpleItem()
            .register();
    public static void init() { }

    public static final Map<Block, Supplier<? extends Block>> SNOWY_TERRAIN_BLOCKS = new HashMap<>(new ImmutableMap.Builder<Block, Supplier<? extends Block>>()
            .put(Blocks.DIRT, DIRT_PERMAFROST)
            .put(Blocks.PODZOL, PODZOL_PERMAFROST)
            .put(Blocks.MYCELIUM, MYCELIUM_PERMAFROST)
            .put(Blocks.COARSE_DIRT, COARSE_DIRT_PERMAFROST)
            .put(Blocks.SAND, SAND_PERMAFROST)
            .put(Blocks.RED_SAND, RED_SAND_PERMAFROST)
            .put(Blocks.GRAVEL, GRAVEL_PERMAFROST)
            .put(Blocks.CLAY, CLAY_PERMAFROST)
            .put(Blocks.ROOTED_DIRT, ROOTED_DIRT_PERMAFROST)
            .put(Blocks.MUD, MUD_PERMAFROST)
//            .put(FHBlocks.KAOLIN.get(), KAOLIN_PERMAFROST)
//            .put(FHBlocks.BAUXITE.get(), BAUXITE_PERMAFROST)
//            .put(FHBlocks.PEAT.get(), PEAT_PERMAFROST)
            .build()
    );

    /*
    public static final BlockEntry<Block> ELECTRUM_BLOCK = REGISTRATE.block("electrum_block", Block::new)
            .initialProperties(() -> IRON_BLOCK)
            .properties(p -> p.mapColor(MapColor.COLOR_YELLOW).requiresCorrectToolForDrops())
            .transform(pickaxeOnly())
            .tag(BlockTags.NEEDS_IRON_TOOL)
            .tag(Tags.Blocks.STORAGE_BLOCKS)
            .tag(BlockTags.BEACON_BASE_BLOCKS)
            .blockstate(FHBlockStateGen.simpleCubeAll("electrum_block"))
            .transform(tagBlockAndItem("storage_blocks/electrum"))
            .tag(Tags.Items.STORAGE_BLOCKS)
            .build()
            .lang("Block of Electrum")
            .register();
     */
}
