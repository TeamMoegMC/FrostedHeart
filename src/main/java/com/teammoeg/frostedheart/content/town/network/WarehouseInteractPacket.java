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

package com.teammoeg.frostedheart.content.town.network;

import java.util.function.Supplier;

import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseMenu;
import com.teammoeg.frostedheart.content.town.resource.ItemStackResourceKey;
import com.teammoeg.frostedheart.content.town.resource.action.IActionExecutorHandler;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionMode;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionType;
import com.teammoeg.frostedheart.content.town.resource.action.TownResourceActionResults;
import com.teammoeg.frostedheart.content.town.resource.action.TownResourceActions;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

public class WarehouseInteractPacket implements CMessage {
	public enum Action {
		EXTRACT, // 取出 (左键/右键点击网格)
		INSERT   // 放入 (拿着物品点击网格)
	}
	private final Action action;//行为 (取出/放入);
	private final boolean isShift;
	private final int button;// 是否按住了 Shift
	private final ItemStack targetItem; //取出的目标物品

    public WarehouseInteractPacket(Action action, boolean isShift, int button,ItemStack itemStack) {
		this.action = action;
		this.isShift = isShift;
		this.button = button;
		this.targetItem = itemStack;
    }

	public WarehouseInteractPacket(FriendlyByteBuf buffer) {
		this.action = buffer.readEnum(Action.class);
		this.isShift = buffer.readBoolean();
        this.button = buffer.readInt();
		this.targetItem = buffer.readItem();
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> context) {
		context.get().enqueueWork(() -> {
			ServerPlayer player = context.get().getSender();
			if (player == null) return;
            TeamTown town = TeamTown.find(player).orElse(null);
            if (town == null) return;

			if (player.containerMenu instanceof WarehouseMenu warehouseMenu
					&& warehouseMenu.canUseStock()) {
				IActionExecutorHandler executor = town.getActionExecutorHandler();
				ItemStack carried = player.containerMenu.getCarried();

				// 构建存入 Action
				if (this.action == Action.INSERT) {
					ItemStack copyItem = carried.copy();
					if (button==1){
						copyItem.setCount(1);
					}
					TownResourceActions.ItemStackAction action = new TownResourceActions.ItemStackAction(copyItem, ResourceActionType.ADD, ResourceActionMode.MAXIMIZE);
					TownResourceActionResults.ItemStackActionResult result = executor.execute(action);
					if (!result.itemStackModified().isEmpty()) {
						carried.shrink(result.itemStackModified().getCount());
					}
				} else if (this.action == Action.EXTRACT) {
					if (targetItem.isEmpty()) return;
					int amountToTake  = targetItem.getMaxStackSize();
					if (button==1) {
						int halfToTake = (int) Math.ceil(town.getResourceHolder().read(view -> view.get(targetItem)) / 2);
						amountToTake  = (amountToTake  + 1) / 2;
						amountToTake = Math.min(amountToTake, halfToTake);
					}
					// 背包装不下的部分留在原库存，避免按新入库规则销毁。
					try (var tx = town.getResourceHolder().openTransaction()) {
						var key = new ItemStackResourceKey(targetItem);
						int offered = Math.min(amountToTake, (int) Math.floor(tx.get(key)));
						if (offered <= 0) return;
						ItemStack stack = targetItem.copyWithCount(offered);
						int taken = offered;
						if (this.isShift) {
							player.getInventory().add(stack);
							taken -= stack.getCount();
						} else {
							player.containerMenu.setCarried(stack);
						}
						tx.extract(key, taken);
						tx.commit();
					}
				}
				player.containerMenu.broadcastChanges();
			}
		});
		context.get().setPacketHandled(true);
	}
	@Override
	public void encode(FriendlyByteBuf buffer) {
		buffer.writeEnum(this.action);
		buffer.writeBoolean(this.isShift);
		buffer.writeInt(this.button);
		buffer.writeItem(this.targetItem);
	}
}
