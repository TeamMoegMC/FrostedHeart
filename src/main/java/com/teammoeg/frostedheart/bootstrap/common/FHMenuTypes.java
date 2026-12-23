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

import com.teammoeg.frostedheart.content.plc.PlcMenu;
import com.teammoeg.frostedheart.content.plc.Plc;
import com.teammoeg.frostedheart.content.climate.block.sensor.*;

import com.teammoeg.frostedheart.content.town.buildings.dispatch.*;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockState;
import com.teammoeg.frostedheart.content.town.buildings.house.HouseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.house.HouseMenu;
import com.teammoeg.frostedheart.content.town.buildings.hunting.HuntingBaseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.hunting.HuntingBaseMenu;
import com.teammoeg.frostedheart.content.town.buildings.logistics.TransportStationBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.logistics.TransportStationMenu;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteMenu;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBaseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBaseMenu;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineMenu;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseMenu;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseInterfaceBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseInterfaceMenu;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseLevelEmitterBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseLevelEmitterMenu;
import com.teammoeg.frostedheart.content.town.transport.device.P2PTerminalBlockEntity;
import com.teammoeg.frostedheart.content.town.transport.device.P2PTerminalMenu;
import org.apache.commons.lang3.mutable.Mutable;
import org.apache.commons.lang3.mutable.MutableObject;

import com.teammoeg.chorda.menu.MultiBlockMenuServerFactory;
import com.teammoeg.chorda.menu.MultiblockMenuClientFactory;
import com.teammoeg.chorda.menu.MultiblockMenuType;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.block.ClothesInventoryMenu;
import com.teammoeg.frostedheart.content.climate.block.generator.t1.T1GeneratorContainer;
import com.teammoeg.frostedheart.content.climate.block.generator.t1.T1GeneratorState;
import com.teammoeg.frostedheart.content.climate.block.generator.t2.T2GeneratorContainer;
import com.teammoeg.frostedheart.content.climate.block.generator.t2.T2GeneratorState;
import com.teammoeg.frostedheart.content.climate.block.wardrobe.WardrobeBlockEntity;
import com.teammoeg.frostedheart.content.climate.block.wardrobe.WardrobeMenu;
import com.teammoeg.frostedheart.content.decoration.RelicChestContainer;
import com.teammoeg.frostedheart.content.decoration.RelicChestTileEntity;
import com.teammoeg.frostedheart.content.health.screen.HealthStatMenu;
import com.teammoeg.frostedheart.content.incubator.HeatIncubatorTileEntity;
import com.teammoeg.frostedheart.content.incubator.IncubatorT1Container;
import com.teammoeg.frostedheart.content.incubator.IncubatorT2Container;
import com.teammoeg.frostedheart.content.incubator.IncubatorTileEntity;
import com.teammoeg.frostedheart.content.robotics.logistics.core.LogisticCoreMenu;
import com.teammoeg.frostedheart.content.robotics.logistics.core.LogisticState;
import com.teammoeg.frostedheart.content.robotics.logistics.gui.RequesterChestMenu;
import com.teammoeg.frostedheart.content.robotics.logistics.gui.StorageChestMenu;
import com.teammoeg.frostedheart.content.robotics.logistics.gui.SupplierChestMenu;
import com.teammoeg.frostedheart.content.robotics.logistics.workers.RequesterTileEntity;
import com.teammoeg.frostedheart.content.robotics.logistics.workers.StorageTileEntity;
import com.teammoeg.frostedheart.content.robotics.logistics.workers.SupplierTileEntity;
import com.teammoeg.frostedheart.content.steamenergy.HeatStatContainer;
import com.teammoeg.frostedheart.content.steamenergy.sauna.SaunaContainer;
import com.teammoeg.frostedheart.content.steamenergy.sauna.SaunaTileEntity;
import com.teammoeg.frostedheart.content.trade.gui.TradeContainer;
import com.teammoeg.frostedheart.item.snowsack.ui.SnowSackMenu;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.network.IContainerFactory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class FHMenuTypes {
	@FunctionalInterface
	public interface BEMenuFactory<T extends AbstractContainerMenu, BE extends BlockEntity> {
		T get(int id, Inventory inventoryPlayer, BE tile);
	}

	public static final DeferredRegister<MenuType<?>> CONTAINERS = DeferredRegister.create(ForgeRegistries.MENU_TYPES,
		FHMain.MODID);
	public static final RegistryObject<MenuType<com.teammoeg.frostedheart.content.town.pattern.PatternWorkbenchMenu>> PATTERN_WORKBENCH = CONTAINERS.register("pattern_workbench", () -> new MenuType<>(com.teammoeg.frostedheart.content.town.pattern.PatternWorkbenchMenu::new, net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS));
	public static final RegistryObject<MenuType<com.teammoeg.frostedheart.content.town.buildings.workshop.WorkshopMenu>> WORKSHOP =
        register(com.teammoeg.frostedheart.content.town.buildings.workshop.AbstractWorkshopBlockEntity.class, "workshop",
            com.teammoeg.frostedheart.content.town.buildings.workshop.WorkshopMenu::new);
    public static final RegistryObject<MenuType<TradeContainer>> TRADE_GUI = CONTAINERS.register("trade", () -> IForgeMenuType.create(TradeContainer::new));
	public static final RegistryObject<MenuType<HeatStatContainer>> HEAT_STAT = CONTAINERS.register("heat_stat", () -> IForgeMenuType.create(HeatStatContainer::new));
	public static final RegistryObject<MenuType<ClothesInventoryMenu>> CLOTHES_GUI = CONTAINERS.register("clothes", () -> IForgeMenuType.create(ClothesInventoryMenu::new));
	public static final RegistryObject<MenuType<PlcMenu>> PLC = register(Plc.class, "plc", PlcMenu::new);
	public static final RegistryObject<MenuType<HealthStatMenu>> NUTRITION_GUI = CONTAINERS.register("nutrition", () -> IForgeMenuType.create(HealthStatMenu::new));
	
	public static final MultiblockMenuType<T1GeneratorState, T1GeneratorContainer> GENERATOR_T1 = registerMultiblock("generator",T1GeneratorContainer::new,T1GeneratorContainer::new);
	public static final MultiblockMenuType<T2GeneratorState, T2GeneratorContainer> GENERATOR_T2 = registerMultiblock("generator_t2",T2GeneratorContainer::new,T2GeneratorContainer::new);

	public static final RegistryObject<MenuType<RelicChestContainer>> RELIC_CHEST = register(RelicChestTileEntity.class, ("relic_chest"), RelicChestContainer::new);
	
	public static final RegistryObject<MenuType<RequesterChestMenu>> REQUEST_CHEST = register(RequesterTileEntity.class, ("reqeust_chest"), RequesterChestMenu::new);
	public static final RegistryObject<MenuType<StorageChestMenu>> STORAGE_CHEST = register(StorageTileEntity.class,("storage_chest"), StorageChestMenu::new);
	public static final RegistryObject<MenuType<SupplierChestMenu>> SUPPLY_CHEST = register(SupplierTileEntity.class,("supply_chest"), SupplierChestMenu::new);
	public static final MultiblockMenuType<LogisticState,LogisticCoreMenu> LOGISTIC_CORE = registerMultiblock("logistic_core", LogisticCoreMenu::new, LogisticCoreMenu::new);

	public static final RegistryObject<MenuType<SnowSackMenu>> SNOW_SACK = register("snow_sack", SnowSackMenu::new);

	
	public static final RegistryObject<MenuType<SaunaContainer>> SAUNA = register(SaunaTileEntity.class, ("sauna_vent"), SaunaContainer::new);
	public static final RegistryObject<MenuType<IncubatorT1Container>> INCUBATOR_T1 = register(IncubatorTileEntity.class, ("incubator"), IncubatorT1Container::new);
	public static final RegistryObject<MenuType<IncubatorT2Container>> INCUBATOR_T2 = register(HeatIncubatorTileEntity.class, ("heat_incubator"), IncubatorT2Container::new);
	public static final RegistryObject<MenuType<WardrobeMenu>> WARDROBE = register(WardrobeBlockEntity.class, ("wardrobe"), WardrobeMenu::new);

	public static final RegistryObject<MenuType<WarehouseMenu>> WAREHOUSE = register(WarehouseBlockEntity.class, ("warehouse"), WarehouseMenu::new);
	public static final RegistryObject<MenuType<HouseMenu>> HOUSE =
			register(HouseBlockEntity.class, "house", HouseMenu::new);
	public static final RegistryObject<MenuType<MineBaseMenu>> MINE_BASE =
			register(MineBaseBlockEntity.class, "mine_base", MineBaseMenu::new);
	public static final RegistryObject<MenuType<HuntingBaseMenu>> HUNTING_BASE =
			register(HuntingBaseBlockEntity.class, "hunting_base", HuntingBaseMenu::new);
	public static final RegistryObject<MenuType<LaborDispatchMenu>> LABOR_DISPATCH =
			register(LaborDispatchBlockEntity.class, "labor_dispatch", LaborDispatchMenu::new);

	public static final RegistryObject<MenuType<TransportStationMenu>> TRANSPORT_STATION =
			register(TransportStationBlockEntity.class, "transport_station", TransportStationMenu::new);
	public static final RegistryObject<MenuType<ResearchInstituteMenu>> RESEARCH_INSTITUTE =
			register(ResearchInstituteBlockEntity.class, "research_institute", ResearchInstituteMenu::new);
	public static final RegistryObject<MenuType<MineMenu>> MINE =
			register(MineBlockEntity.class, "mine", MineMenu::new);
	public static final RegistryObject<MenuType<WarehouseInterfaceMenu>> WAREHOUSE_INTERFACE =
			register(WarehouseInterfaceBlockEntity.class, "warehouse_interface", WarehouseInterfaceMenu::new);
	public static final RegistryObject<MenuType<WarehouseLevelEmitterMenu>> WAREHOUSE_LEVEL_EMITTER =
			register(WarehouseLevelEmitterBlockEntity.class, "warehouse_level_emitter", WarehouseLevelEmitterMenu::new);
	public static final RegistryObject<MenuType<P2PTerminalMenu>> P2P_TERMINAL =
			register(P2PTerminalBlockEntity.class, "p2p_terminal", P2PTerminalMenu::new);

    public static final RegistryObject<MenuType<TemperatureSensorMenu>> TEMPERATURE_SENSOR =
            register(TemperatureSensorBlockEntity.class, "temperature_sensor", TemperatureSensorMenu::new);

	@SuppressWarnings("unchecked")
	public static <T extends AbstractContainerMenu, BE extends BlockEntity> RegistryObject<MenuType<T>> register(Class<BE> BEClass, String name, BEMenuFactory<T, BE> factory) {
		return CONTAINERS.register(name, () -> IForgeMenuType.create((id, inv, pb) -> {
			BlockEntity be = inv.player.level().getBlockEntity(pb.readBlockPos());
			if (BEClass.isInstance(be))
				return factory.get(id, inv, (BE) be);
			return null;
		}));
	}
	@SuppressWarnings("unchecked")
	public static <T extends AbstractContainerMenu> RegistryObject<MenuType<T>> register(String name, IContainerFactory<T> factory) {
		return CONTAINERS.register(name, () -> IForgeMenuType.create(factory));
	}
	public static <S extends IMultiblockState, C extends AbstractContainerMenu> MultiblockMenuType<S, C> registerMultiblock(
		String name,
		MultiBlockMenuServerFactory<S, C> container,
		MultiblockMenuClientFactory<C> client) {
		RegistryObject<MenuType<C>> typeRef =CONTAINERS.register(name,() -> {
			Mutable<MenuType<C>> typeBox = new MutableObject<>();
			MenuType<C> type = new MenuType<>((id, inv) -> client.create(typeBox.getValue(), id, inv), FeatureFlagSet.of());
			typeBox.setValue(type);
			return type;
		});
		return new MultiblockMenuType<>(typeRef, container);
	}
}
