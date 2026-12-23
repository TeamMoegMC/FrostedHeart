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

package com.teammoeg.frostedheart.bootstrap.client;

import com.teammoeg.frostedheart.content.plc.PlcScreen;
import com.teammoeg.frostedheart.content.climate.block.sensor.*;

import com.teammoeg.chorda.client.cui.base.PrimaryLayer;
import com.teammoeg.chorda.client.cui.screenadapter.CUIMenuScreenWrapper;
import com.teammoeg.frostedheart.bootstrap.common.FHMenuTypes;
import com.teammoeg.frostedheart.content.climate.block.ClothesScreen;
import com.teammoeg.frostedheart.content.climate.block.generator.GeneratorScreen;
import com.teammoeg.frostedheart.content.climate.block.generator.t1.T1GeneratorLogic;
import com.teammoeg.frostedheart.content.climate.block.generator.t1.T1GeneratorState;
import com.teammoeg.frostedheart.content.climate.block.generator.t2.T2GeneratorLogic;
import com.teammoeg.frostedheart.content.climate.block.generator.t2.T2GeneratorState;
import com.teammoeg.frostedheart.content.climate.block.wardrobe.WardrobeScreen;
import com.teammoeg.frostedheart.content.decoration.RelicChestScreen;
import com.teammoeg.frostedheart.content.health.screen.HealthStatScreen;
import com.teammoeg.frostedheart.content.incubator.IncubatorT1Screen;
import com.teammoeg.frostedheart.content.incubator.IncubatorT2Screen;
import com.teammoeg.frostedheart.content.robotics.logistics.core.LogisticCoreScreen;
import com.teammoeg.frostedheart.content.robotics.logistics.gui.RequesterChestScreen;
import com.teammoeg.frostedheart.content.robotics.logistics.gui.StorageChestScreen;
import com.teammoeg.frostedheart.content.robotics.logistics.gui.SupplierChestScreen;
import com.teammoeg.frostedheart.content.steamenergy.HeatStatScreen;
import com.teammoeg.frostedheart.content.steamenergy.sauna.SaunaScreen;
import com.teammoeg.frostedheart.content.town.buildings.house.HouseScreen;
import com.teammoeg.frostedheart.content.town.buildings.hunting.HuntingBaseScreen;
import com.teammoeg.frostedheart.content.town.buildings.logistics.TransportStationScreen;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteScreen;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBaseScreen;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineScreen;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseLevelEmitterScreen;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseScreen;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseInterfaceScreen;
import com.teammoeg.frostedheart.content.town.transport.P2PTerminalRole;
import com.teammoeg.frostedheart.content.town.transport.device.P2PBidirectionalTerminalScreen;
import com.teammoeg.frostedheart.content.town.transport.device.P2PEndpointTerminalScreen;
import com.teammoeg.frostedheart.content.town.transport.device.P2PTerminalMenu;
import com.teammoeg.frostedheart.content.town.transport.device.P2PTerminalScreen;
import com.teammoeg.frostedheart.content.trade.gui.TradeScreen;
import com.teammoeg.frostedheart.item.snowsack.ui.SnowSackScreen;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

import java.util.function.Function;

public class FHScreens {
    public static void init() {
        registerCUIScreen(FHMenuTypes.WORKSHOP.get(), com.teammoeg.frostedheart.content.town.buildings.workshop.WorkshopScreen::new);
        MenuScreens.register(FHMenuTypes.PATTERN_WORKBENCH.get(), com.teammoeg.frostedheart.content.town.pattern.PatternWorkbenchScreen::new);
        MenuScreens.register(FHMenuTypes.TEMPERATURE_SENSOR.get(), TemperatureSensorScreen::new);
        // Register screens
        MenuScreens.register(FHMenuTypes.GENERATOR_T1.getType(), GeneratorScreen<T1GeneratorState, T1GeneratorLogic>::new);
        MenuScreens.register(FHMenuTypes.GENERATOR_T2.getType(), GeneratorScreen<T2GeneratorState, T2GeneratorLogic>::new);
        MenuScreens.register(FHMenuTypes.RELIC_CHEST.get(), RelicChestScreen::new);

        registerCUIScreen(FHMenuTypes.TRADE_GUI.get(), TradeScreen::new);
        registerCUIScreen(FHMenuTypes.HEAT_STAT.get(), HeatStatScreen::new);
        registerCUIScreen(FHMenuTypes.WAREHOUSE.get(),WarehouseScreen::new);
        registerCUIScreen(FHMenuTypes.HOUSE.get(), HouseScreen::new);
        registerCUIScreen(FHMenuTypes.MINE_BASE.get(), MineBaseScreen::new);
        registerCUIScreen(FHMenuTypes.HUNTING_BASE.get(), HuntingBaseScreen::new);
        registerCUIScreen(FHMenuTypes.TRANSPORT_STATION.get(), TransportStationScreen::new);
        registerCUIScreen(FHMenuTypes.LABOR_DISPATCH.get(), com.teammoeg.frostedheart.content.town.buildings.dispatch.LaborDispatchScreen::new);
        registerCUIScreen(FHMenuTypes.RESEARCH_INSTITUTE.get(), ResearchInstituteScreen::new);
        registerCUIScreen(FHMenuTypes.MINE.get(), MineScreen::new);
        registerCUIScreen(FHMenuTypes.WAREHOUSE_INTERFACE.get(), WarehouseInterfaceScreen::new);
        registerCUIScreen(FHMenuTypes.WAREHOUSE_LEVEL_EMITTER.get(), WarehouseLevelEmitterScreen::new);
        MenuScreens.register(FHMenuTypes.P2P_TERMINAL.get(), FHScreens::createP2PTerminalScreen);
        MenuScreens.register(FHMenuTypes.SAUNA.get(), SaunaScreen::new);
        MenuScreens.register(FHMenuTypes.INCUBATOR_T1.get(), IncubatorT1Screen::new);
        MenuScreens.register(FHMenuTypes.INCUBATOR_T2.get(), IncubatorT2Screen::new);
        MenuScreens.register(FHMenuTypes.CLOTHES_GUI.get(), ClothesScreen::new);
        MenuScreens.register(FHMenuTypes.PLC.get(), PlcScreen::new);
        MenuScreens.register(FHMenuTypes.NUTRITION_GUI.get(), HealthStatScreen::new);
        MenuScreens.register(FHMenuTypes.WARDROBE.get(), WardrobeScreen::new);
        registerCUIScreen(FHMenuTypes.SUPPLY_CHEST.get(),SupplierChestScreen::new);
        registerCUIScreen(FHMenuTypes.STORAGE_CHEST.get(), StorageChestScreen::new);
        registerCUIScreen(FHMenuTypes.REQUEST_CHEST.get(), RequesterChestScreen::new);
        registerCUIScreen(FHMenuTypes.LOGISTIC_CORE.getType(), LogisticCoreScreen::new);
        
        
        MenuScreens.register(FHMenuTypes.SNOW_SACK.get(), SnowSackScreen::new);
    }

    private static P2PTerminalScreen createP2PTerminalScreen(
            P2PTerminalMenu menu,
            net.minecraft.world.entity.player.Inventory inventory,
            net.minecraft.network.chat.Component title
    ) {
        return menu.getRole() == P2PTerminalRole.BIDIRECTIONAL
                ? new P2PBidirectionalTerminalScreen(menu, inventory, title)
                : new P2PEndpointTerminalScreen(menu, inventory, title);
    }

    /*public static <C extends AbstractContainerMenu, S extends BaseScreen> void
    registerFTBScreen(MenuType<C> type, Function<C, S> factory) {
        MenuScreens.register(type, FTBScreenFactory(factory));
    }
    public static <C extends AbstractContainerMenu, S extends BaseScreen> MenuScreens.ScreenConstructor<C, MenuScreenWrapper<C>>
    FTBScreenFactory(Function<C, S> factory) {
        return (c, i, t) ->{
        	S menu=factory.apply(c);
        	MenuScreenWrapper<C> msw=new MenuScreenWrapper<>(menu, c, i, t).disableSlotDrawing();
        	if(menu instanceof ScreenAcceptor sa) {
        		sa.setScreen(msw);
        	}
        	return msw;
        };
    }*/
    public static <C extends AbstractContainerMenu, S extends PrimaryLayer> void
    registerCUIScreen(MenuType<C> type, Function<C, S> factory) {
        MenuScreens.register(type, CUIScreenFactory(factory));
    }

    public static <C extends AbstractContainerMenu, S extends PrimaryLayer> MenuScreens.ScreenConstructor<C, CUIMenuScreenWrapper<C>>
    CUIScreenFactory(Function<C, S> factory) {
        return (c, i, t) -> new CUIMenuScreenWrapper<>(factory.apply(c), c, i, t);
    }
}
