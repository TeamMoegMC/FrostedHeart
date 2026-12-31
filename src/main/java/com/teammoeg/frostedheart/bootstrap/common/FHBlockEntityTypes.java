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

import com.teammoeg.frostedheart.content.assembly.AssemblyTableEntity;
import com.teammoeg.frostedheart.content.climate.block.sensor.*;

import com.teammoeg.frostedheart.content.town.buildings.dispatch.*;
import com.google.common.collect.ImmutableSet;
import com.simibubi.create.content.kinetics.base.HalfShaftInstance;
import com.teammoeg.frostedheart.content.utility.vawt.VAWTRenderer;
import com.simibubi.create.content.kinetics.base.SingleRotatingInstance;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.block.wardrobe.WardrobeBlockEntity;
import com.teammoeg.frostedheart.content.climate.block.stove.CassetteStoveBlockEntity;
import com.teammoeg.frostedheart.content.climate.block.stove.IronRoomStoveBlockEntity;
import com.teammoeg.frostedheart.content.climate.player.thermalitem.ThermalReservoirBlockEntity;
import com.teammoeg.frostedheart.content.decoration.RelicChestTileEntity;
import com.teammoeg.frostedheart.content.incubator.HeatIncubatorTileEntity;
import com.teammoeg.frostedheart.content.incubator.IncubatorTileEntity;
import com.teammoeg.frostedheart.content.robotics.logistics.workers.NetworkCoreTileEntity;
import com.teammoeg.frostedheart.content.robotics.logistics.workers.RequesterTileEntity;
import com.teammoeg.frostedheart.content.robotics.logistics.workers.StorageTileEntity;
import com.teammoeg.frostedheart.content.robotics.logistics.workers.SupplierTileEntity;
import com.teammoeg.frostedheart.content.steamenergy.HeatPipeTileEntity;
import com.teammoeg.frostedheart.content.steamenergy.charger.ChargerTileEntity;
import com.teammoeg.frostedheart.content.steamenergy.creative.CreativeHeaterBlockEntity;
import com.teammoeg.frostedheart.content.steamenergy.debug.DebugHeaterTileEntity;
import com.teammoeg.frostedheart.content.steamenergy.fountain.FountainTileEntity;
import com.teammoeg.frostedheart.content.steamenergy.sauna.SaunaTileEntity;
import com.teammoeg.frostedheart.content.steamenergy.steamcore.HalfShaftRenderer;
import com.teammoeg.frostedheart.content.steamenergy.steamcore.SteamCoreTileEntity;
import com.teammoeg.frostedheart.content.town.buildings.house.HouseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.hunting.HuntingBaseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.logistics.TransportStationBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBaseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseInterfaceBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseLevelEmitterBlockEntity;
import com.teammoeg.frostedheart.content.town.transport.device.P2PTerminalBlockEntity;
import com.teammoeg.frostedheart.content.utility.gunpowderbarrel.GunpowderBarrelBlockEntity;
import com.teammoeg.frostedheart.content.utility.incinerator.GasVentTileEntity;
import com.teammoeg.frostedheart.content.utility.incinerator.OilBurnerTileEntity;
import com.teammoeg.frostedheart.content.utility.vawt.VAWTBlockEntity;
import com.tterrag.registrate.util.entry.BlockEntityEntry;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityType.BlockEntitySupplier;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.Arrays;
import java.util.Collection;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static com.teammoeg.frostedheart.FHMain.REGISTRATE;

public class FHBlockEntityTypes {
    public static final BlockEntityEntry<CreativeHeaterBlockEntity> CREATIVE_HEATER = REGISTRATE
            .blockEntity("creative_heater", CreativeHeaterBlockEntity::new)
            .validBlocks(FHBlocks.CREATIVE_HEATER)
            .register();

    public static final DeferredRegister<BlockEntityType<?>> REGISTER = DeferredRegister.create(
            ForgeRegistries.BLOCK_ENTITY_TYPES, FHMain.MODID);
    public static final RegistryObject<BlockEntityType<com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlockEntity>> CULTIVATED_OAK = REGISTER.register(
            "cultivated_oak_sapling", makeType(com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlockEntity::new,
                    FHBlocks.CULTIVATED_OAK::get, FHBlocks.CULTIVATED_SPRUCE::get, FHBlocks.CULTIVATED_BIRCH::get,
                    FHBlocks.CULTIVATED_JUNGLE::get, FHBlocks.CULTIVATED_ACACIA::get, FHBlocks.CULTIVATED_DARK_OAK::get,
                    FHBlocks.CULTIVATED_MANGROVE::get, FHBlocks.CULTIVATED_CHERRY::get));
    public static final RegistryObject<BlockEntityType<ThermalReservoirBlockEntity>> THERMAL_RESERVOIR = REGISTER.register(
            "thermal_reservoir", makeType(ThermalReservoirBlockEntity::new,
                    FHBlocks.WARM_STONE::get, FHBlocks.HOT_WATER_BAG::get)
    );
    public static final RegistryObject<BlockEntityType<HeatPipeTileEntity>> HEATPIPE = REGISTER.register(
            "heat_pipe", makeType(HeatPipeTileEntity::new, FHBlocks.HEAT_PIPE::get)
    );
    public static final RegistryObject<BlockEntityType<DebugHeaterTileEntity>> DEBUGHEATER = REGISTER.register(
            "debug_heater", makeType(DebugHeaterTileEntity::new,  FHBlocks.DEBUG_HEATER::get)
    );
    public static final RegistryObject<BlockEntityType<AssemblyTableEntity>> ASSEMBLY_TABLE = REGISTER.register(
            "cast_iron_assembly_table", makeType(AssemblyTableEntity::new, FHBlocks.ASSEMBLY_TABLE::get));

    public static final RegistryObject<BlockEntityType<CassetteStoveBlockEntity>> CASSETTE_STOVE = REGISTER.register(
            "cassette_stove", makeType(CassetteStoveBlockEntity::new, FHBlocks.CASSETTE_STOVE::get));
    public static final RegistryObject<BlockEntityType<IronRoomStoveBlockEntity>> IRON_ROOM_STOVE = REGISTER.register(
            "iron_room_stove", makeType(IronRoomStoveBlockEntity::new, FHBlocks.IRON_ROOM_STOVE::get));

    public static final RegistryObject<BlockEntityType<ChargerTileEntity>> CHARGER = REGISTER.register(
            "charger", makeType(ChargerTileEntity::new, FHBlocks.CHARGER::get)
    );

    public static final RegistryObject<BlockEntityType<OilBurnerTileEntity>> OIL_BURNER = REGISTER.register(
            "oil_burner", makeType(OilBurnerTileEntity::new, FHBlocks.OIL_BURNER::get)
    );
    public static final RegistryObject<BlockEntityType<GasVentTileEntity>> GAS_VENT = REGISTER.register(
            "gas_vent", makeType(GasVentTileEntity::new, FHBlocks.GAS_VENT::get)
    );


    public static final RegistryObject<BlockEntityType<RelicChestTileEntity>> RELIC_CHEST = REGISTER.register(
            "relic_chest", makeType(RelicChestTileEntity::new, FHBlocks.RELIC_CHEST::get)
    );



    /*public static final RegistryObject<TileEntityType<SteamCoreTileEntity>> STEAM_CORE = REGISTER.register(
            "steam_core", makeType(SteamCoreTileEntity::new, FHBlocks.steam_core)
    );*/
    public static final BlockEntityEntry<SteamCoreTileEntity> STEAM_CORE = REGISTRATE
        .blockEntity("steam_core", SteamCoreTileEntity::new)
        .instance(() -> HalfShaftInstance::new)
        .validBlocks(FHBlocks.STEAM_CORE)
        .renderer(() -> HalfShaftRenderer::new)
        .register();

    public static final BlockEntityEntry<VAWTBlockEntity> VAWT = REGISTRATE
            .blockEntity("vawt", VAWTBlockEntity::new)
            .instance(() -> SingleRotatingInstance::new, VAWTBlockEntity::brokenPrototype)
            .validBlocks(FHBlocks.FABRIC_VAWT, FHBlocks.METAL_VAWT, FHBlocks.ALLOY_VAWT, FHBlocks.DSP_VAWT,
                    FHBlocks.MECHANICAL_PROTOTYPE)
            .renderer(() -> VAWTRenderer::new)
            .register();

    public static final RegistryObject<BlockEntityType<GunpowderBarrelBlockEntity>> GUNPOWDER_BARREL = REGISTER.register(
            "gunpowder_barrel", makeType(GunpowderBarrelBlockEntity::new, FHBlocks.GUNPOWDER_BARREL::get)
    );

    public static final RegistryObject<BlockEntityType<FountainTileEntity>> FOUNTAIN = REGISTER.register(
            "fountain", makeType(FountainTileEntity::new, FHBlocks.FOUNTAIN_BASE::get)
    );

    public static final RegistryObject<BlockEntityType<SaunaTileEntity>> SAUNA = REGISTER.register(
            "sauna", makeType(SaunaTileEntity::new, FHBlocks.SAUNA_VENT::get)
    );
    public static final RegistryObject<BlockEntityType<?>> INCUBATOR = REGISTER.register(
            "incubator", makeType(IncubatorTileEntity::new, FHBlocks.INCUBATOR::get)
    );
    public static final RegistryObject<BlockEntityType<?>> INCUBATOR2 = REGISTER.register(
            "heat_incubator", makeType(HeatIncubatorTileEntity::new, FHBlocks.HEAT_INCUBATOR::get)
    );
    public static final RegistryObject<BlockEntityType<HouseBlockEntity>> HOUSE = REGISTER.register(
            "house", makeType(HouseBlockEntity::new, FHBlocks.HOUSE::get)
    );
    public static final RegistryObject<BlockEntityType<WarehouseBlockEntity>> WAREHOUSE = REGISTER.register(
            "warehouse", makeType(WarehouseBlockEntity::new, FHBlocks.WAREHOUSE::get)
    );
    public static final RegistryObject<BlockEntityType<WarehouseInterfaceBlockEntity>> WAREHOUSE_INTERFACE = REGISTER.register(
            "warehouse_interface", makeType(WarehouseInterfaceBlockEntity::new, FHBlocks.WAREHOUSE_INTERFACE::get)
    );
    public static final RegistryObject<BlockEntityType<com.teammoeg.frostedheart.content.plc.Plc>> PLC = REGISTER.register(
            "plc", makeType(com.teammoeg.frostedheart.content.plc.Plc::new, FHBlocks.PLC::get));
    public static final RegistryObject<BlockEntityType<com.teammoeg.frostedheart.content.town.pattern.PatternWorkbenchBlockEntity>> PATTERN_WORKBENCH = REGISTER.register(
            "pattern_workbench", makeType(com.teammoeg.frostedheart.content.town.pattern.PatternWorkbenchBlockEntity::new, FHBlocks.PATTERN_WORKBENCH::get));
    public static final RegistryObject<BlockEntityType<TemperatureSensorBlockEntity>> TEMPERATURE_SENSOR = REGISTER.register(
            "temperature_sensor", makeType(TemperatureSensorBlockEntity::new, FHBlocks.TEMPERATURE_SENSOR::get,
                    FHBlocks.DIRECTIONAL_TEMPERATURE_SENSOR::get, FHBlocks.WEATHER_FORECASTER::get));
    public static final RegistryObject<BlockEntityType<WarehouseLevelEmitterBlockEntity>> WAREHOUSE_LEVEL_EMITTER = REGISTER.register(
            "warehouse_level_emitter", makeType(WarehouseLevelEmitterBlockEntity::new, FHBlocks.WAREHOUSE_LEVEL_EMITTER::get)
    );
    public static final RegistryObject<BlockEntityType<P2PTerminalBlockEntity>> P2P_TERMINAL = REGISTER.register(
            "p2p_terminal", makeType(P2PTerminalBlockEntity::new,
                    FHBlocks.SHIPPING_TERMINAL::get,
                    FHBlocks.RECEIVING_TERMINAL::get,
                    FHBlocks.BIDIRECTIONAL_LOGISTICS_TERMINAL::get)
    );
    public static final RegistryObject<BlockEntityType<MineBlockEntity>> MINE = REGISTER.register(
            "mine", makeType(MineBlockEntity::new, FHBlocks.MINE::get)
    );
    public static final RegistryObject<BlockEntityType<MineBaseBlockEntity>> MINE_BASE = REGISTER.register(
            "mine_base", makeType(MineBaseBlockEntity::new, FHBlocks.MINE_BASE::get)
    );
    public static final RegistryObject<BlockEntityType<HuntingBaseBlockEntity>> HUNTING_BASE = REGISTER.register(
            "hunting_base", makeType(HuntingBaseBlockEntity::new, FHBlocks.HUNTING_BASE::get)
    );
    public static final RegistryObject<BlockEntityType<LaborDispatchBlockEntity>> LABOR_DISPATCH = REGISTER.register(
            "labor_dispatch", makeType(LaborDispatchBlockEntity::new, FHBlocks.LABOR_DISPATCH::get)
    );

    public static final RegistryObject<BlockEntityType<TransportStationBlockEntity>> TRANSPORT_STATION = REGISTER.register(
            "transport_station", makeType(TransportStationBlockEntity::new, FHBlocks.TRANSPORT_STATION::get)
    );
    public static final RegistryObject<BlockEntityType<com.teammoeg.frostedheart.content.town.buildings.workshop.CraftingWorkshopBlockEntity>> CRAFTING_WORKSHOP = REGISTER.register(
        "crafting_workshop", makeType(com.teammoeg.frostedheart.content.town.buildings.workshop.CraftingWorkshopBlockEntity::new, FHBlocks.CRAFTING_WORKSHOP::get));
    public static final RegistryObject<BlockEntityType<com.teammoeg.frostedheart.content.town.buildings.workshop.BlacksmithBlockEntity>> BLACKSMITH = REGISTER.register(
        "blacksmith", makeType(com.teammoeg.frostedheart.content.town.buildings.workshop.BlacksmithBlockEntity::new, FHBlocks.BLACKSMITH::get));

    public static final RegistryObject<BlockEntityType<ResearchInstituteBlockEntity>> RESEARCH_INSTITUTE = REGISTER.register(
            "research_institute", makeType(ResearchInstituteBlockEntity::new, FHBlocks.RESEARCH_INSTITUTE::get)
    );

    public static final RegistryObject<BlockEntityType<WardrobeBlockEntity>> WARDROBE = REGISTER.register(
            "wardrobe", makeType(WardrobeBlockEntity::new, FHBlocks.WARDROBE::get)
    );

    public static final RegistryObject<BlockEntityType<RequesterTileEntity>> REQUESTER_CHEST = REGISTER.register(
        "requester_chest", makeType(RequesterTileEntity::new, FHBlocks.REQUESTER_CHEST::get)
);
    public static final RegistryObject<BlockEntityType<StorageTileEntity>> STORAGE_CHEST = REGISTER.register(
        "storage_chest", makeType(StorageTileEntity::new, FHBlocks.STORAGE_CHEST::get)
);
    public static final RegistryObject<BlockEntityType<SupplierTileEntity>> SUPPLIER_CHEST = REGISTER.register(
        "supplier_chest", makeType(SupplierTileEntity::new, FHBlocks.SUPPLIER_CHEST::get)
);    public static final RegistryObject<BlockEntityType<NetworkCoreTileEntity>> NETWORK_CORE = REGISTER.register(
    "logistic_test_core", makeType(NetworkCoreTileEntity::new, FHBlocks.TEST_LOGISTIC_CORE::get));
    private static <T extends BlockEntity> Supplier<BlockEntityType<T>> makeType(BlockEntitySupplier<T> create, Supplier<Block> valid) {
        return makeTypeMultipleBlocks(create, () -> ImmutableSet.of(valid.get()));
    }
    @SuppressWarnings("unused")
	private static <T extends BlockEntity> Supplier<BlockEntityType<T>> makeType(BlockEntitySupplier<T> create, Supplier<Block>... valid) {
        return makeTypeMultipleBlocks(create, () -> Arrays.stream(valid).map(Supplier::get).collect(Collectors.toList()));
    }
    private static <T extends BlockEntity> Supplier<BlockEntityType<T>> makeTypeMultipleBlocks(BlockEntitySupplier<T> create, Supplier<Collection<Block>> valid) {
        return () -> new BlockEntityType<>(create, ImmutableSet.copyOf(valid.get()), null);
    }

    public static void init() {}

}
