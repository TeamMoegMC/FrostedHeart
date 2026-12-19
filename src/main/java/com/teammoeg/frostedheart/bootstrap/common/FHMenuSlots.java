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

import java.util.BitSet;

import com.teammoeg.chorda.events.MenuSlotEncoderRegisterEvent;
import com.teammoeg.chorda.menu.CCustomMenuSlot;
import com.teammoeg.chorda.menu.CCustomMenuSlot.Encoders;
import com.teammoeg.chorda.menu.CCustomMenuSlot.NetworkEncoder;
import com.teammoeg.chorda.menu.CCustomMenuSlot.OtherDataSlotEncoder;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.robotics.logistics.Filter;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.SimpleItemKey;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseInterfaceTarget;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseInterfaceTransportView;
import com.teammoeg.frostedheart.content.town.transport.device.P2PTerminalMenuView;

import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class FHMenuSlots {
    /** Long, immutable strings used by PLC menus, including source above the NBT string limit. */
    private static final NetworkEncoder<String> PLC_TEXT_ENCODER = new NetworkEncoder<>() {
        @Override public String read(net.minecraft.network.FriendlyByteBuf buf) { return buf.readUtf(262144); }
        @Override public void write(net.minecraft.network.FriendlyByteBuf buf, String value) { buf.writeUtf(value, 262144); }
    };
    public static final OtherDataSlotEncoder<String> PLC_TEXT = new OtherDataSlotEncoder<>() {
        @Override public String copy(String value) { return value; }
        @Override public String getDefault() { return ""; }
        @Override public NetworkEncoder<String> getEncoder() { return PLC_TEXT_ENCODER; }
    };

    public static final NetworkEncoder<net.minecraft.nbt.CompoundTag> PLC_CHANNELS_ENCODER =
        new NetworkEncoder<>() {
            @Override public net.minecraft.nbt.CompoundTag read(net.minecraft.network.FriendlyByteBuf buf) { return buf.readNbt(); }
            @Override public void write(net.minecraft.network.FriendlyByteBuf buf, net.minecraft.nbt.CompoundTag value) { buf.writeNbt(value); }
        };
    public static final OtherDataSlotEncoder<net.minecraft.nbt.CompoundTag> PLC_CHANNELS_SLOT = new OtherDataSlotEncoder<>() {
        @Override public net.minecraft.nbt.CompoundTag copy(net.minecraft.nbt.CompoundTag value) { return value.copy(); }
        @Override public net.minecraft.nbt.CompoundTag getDefault() { return new net.minecraft.nbt.CompoundTag(); }
        @Override public NetworkEncoder<net.minecraft.nbt.CompoundTag> getEncoder() { return PLC_CHANNELS_ENCODER; }
    };
    public static final NetworkEncoder<net.minecraft.nbt.CompoundTag> WORKSHOP_CONFIGURATION_ENCODER =
        CCustomMenuSlot.Encoders.codec(net.minecraft.nbt.CompoundTag.CODEC);
    public static final OtherDataSlotEncoder<net.minecraft.nbt.CompoundTag> WORKSHOP_CONFIGURATION_SLOT = new OtherDataSlotEncoder<>() {
        @Override public net.minecraft.nbt.CompoundTag copy(net.minecraft.nbt.CompoundTag value) { return value.copy(); }
        @Override public net.minecraft.nbt.CompoundTag getDefault() { return new net.minecraft.nbt.CompoundTag(); }
        @Override public NetworkEncoder<net.minecraft.nbt.CompoundTag> getEncoder() { return WORKSHOP_CONFIGURATION_ENCODER; }
    };
	public static final NetworkEncoder<Filter> FILTER_ENCODER=CCustomMenuSlot.Encoders.codec(Filter.CODEC);
	public static final NetworkEncoder<WarehouseInterfaceTarget> WAREHOUSE_INTERFACE_TARGET_ENCODER =
			CCustomMenuSlot.Encoders.codec(WarehouseInterfaceTarget.CODEC);
	public static final NetworkEncoder<SimpleItemKey> SIMPLE_ITEM_KEY_ENCODER =
			CCustomMenuSlot.Encoders.codec(SimpleItemKey.CODEC);
	public static final NetworkEncoder<WarehouseInterfaceTransportView> WAREHOUSE_INTERFACE_TRANSPORT_VIEW_ENCODER =
			CCustomMenuSlot.Encoders.codec(WarehouseInterfaceTransportView.CODEC);
	public static final NetworkEncoder<P2PTerminalMenuView> P2P_TERMINAL_MENU_VIEW_ENCODER =
			CCustomMenuSlot.Encoders.codec(P2PTerminalMenuView.CODEC);
	public static final OtherDataSlotEncoder<Filter> FILTER_ENCODER_SLOT=new OtherDataSlotEncoder<>(){

		@Override
		public Filter copy(Filter data) {
			if(data==null)
				return null;
			return new Filter(data.getKey(),data.isIgnoreNbt(),data.getSize());
		}

		@Override
		public Filter getDefault() {
			return null;
		}

		@Override
		public NetworkEncoder<Filter> getEncoder() {
			return FILTER_ENCODER;
		}

	};
	public static final OtherDataSlotEncoder<WarehouseInterfaceTarget> WAREHOUSE_INTERFACE_TARGET_ENCODER_SLOT =
			new OtherDataSlotEncoder<>() {
				@Override
				public WarehouseInterfaceTarget copy(WarehouseInterfaceTarget data) {
					return data;
				}

				@Override
				public WarehouseInterfaceTarget getDefault() {
					return null;
				}

				@Override
				public NetworkEncoder<WarehouseInterfaceTarget> getEncoder() {
					return WAREHOUSE_INTERFACE_TARGET_ENCODER;
				}
			};
	public static final OtherDataSlotEncoder<SimpleItemKey> SIMPLE_ITEM_KEY_ENCODER_SLOT =
			new OtherDataSlotEncoder<>() {
				@Override
				public SimpleItemKey copy(SimpleItemKey data) {
					return data;
				}

				@Override
				public SimpleItemKey getDefault() {
					return null;
				}

				@Override
				public NetworkEncoder<SimpleItemKey> getEncoder() {
					return SIMPLE_ITEM_KEY_ENCODER;
				}
			};
	public static final OtherDataSlotEncoder<WarehouseInterfaceTransportView>
			WAREHOUSE_INTERFACE_TRANSPORT_VIEW_ENCODER_SLOT = new OtherDataSlotEncoder<>() {
				@Override
				public WarehouseInterfaceTransportView copy(WarehouseInterfaceTransportView data) {
					return data;
				}

				@Override
				public WarehouseInterfaceTransportView getDefault() {
					return WarehouseInterfaceTransportView.EMPTY;
				}

				@Override
				public NetworkEncoder<WarehouseInterfaceTransportView> getEncoder() {
					return WAREHOUSE_INTERFACE_TRANSPORT_VIEW_ENCODER;
				}
			};
	public static final OtherDataSlotEncoder<P2PTerminalMenuView>
			P2P_TERMINAL_MENU_VIEW_ENCODER_SLOT = new OtherDataSlotEncoder<>() {
				@Override
				public P2PTerminalMenuView copy(P2PTerminalMenuView data) {
					return data;
				}

				@Override
				public P2PTerminalMenuView getDefault() {
					return null;
				}

				@Override
				public NetworkEncoder<P2PTerminalMenuView> getEncoder() {
					return P2P_TERMINAL_MENU_VIEW_ENCODER;
				}
			};
	public FHMenuSlots() {
	}

	@SubscribeEvent
	public static void registerMenuSlot(MenuSlotEncoderRegisterEvent event) {
		event.getRegistry().register(FILTER_ENCODER);
        event.getRegistry().register(WORKSHOP_CONFIGURATION_ENCODER);
		event.getRegistry().register(WAREHOUSE_INTERFACE_TARGET_ENCODER);
		event.getRegistry().register(SIMPLE_ITEM_KEY_ENCODER);
		event.getRegistry().register(WAREHOUSE_INTERFACE_TRANSPORT_VIEW_ENCODER);
		event.getRegistry().register(P2P_TERMINAL_MENU_VIEW_ENCODER);
        event.getRegistry().register(PLC_TEXT_ENCODER);
        event.getRegistry().register(PLC_CHANNELS_ENCODER);
	}
}
