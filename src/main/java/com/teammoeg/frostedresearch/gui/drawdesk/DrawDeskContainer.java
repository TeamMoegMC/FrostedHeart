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

package com.teammoeg.frostedresearch.gui.drawdesk;

import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.Action;
import com.teammoeg.frostedresearch.knowledge.game.DeskCompletion;
import com.teammoeg.frostedresearch.knowledge.game.FoldlineGame;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import java.util.UUID;
import com.teammoeg.chorda.client.cui.menu.CUISlot;
import com.teammoeg.chorda.client.cui.menu.CUISlotItemHandler;
import com.teammoeg.chorda.menu.CBlockEntityMenu;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;

import net.minecraft.world.entity.player.Inventory;

public class DrawDeskContainer extends CBlockEntityMenu<DrawingDeskTileEntity> {
    /** Each open menu owns its wait. Closing the desk or disconnecting discards it. */
    private record Target(UUID run, String stage, String task, ResourceLocation game, DeskCompletion price) {}
    private Target waiting;
    private long readyAt;

    /**
     * Process an owner's request against the current stage. Repeated starts keep their original deadline.
     * A win and its charge settle together on the server thread, only if this task still needs a win.
     */
    public void autoComplete(ServerPlayer player, KnowledgeService service, UUID run, String task,
                             Action action, CompoundTag reply) {
        reply.putInt("remaining", -1);
        if (action == Action.AUTO_CANCEL) {
            if (waiting != null && waiting.run.equals(run) && waiting.task.equals(task)) waiting = null;
            return;
        }
        var game = service.minigameId(run, task).orElse(null);
        if (game == null || !getBlock().hasPaper(run, task, game)) {
            waiting = null;
            return;
        }
        var stage = service.state().research().get(run).stageState();
        if (stage.completedTasks().contains(task)) {
            waiting = null;
            reply.putBoolean("done", true);
            return;
        }
        int level = service.minigameLevel(run, task, game).orElse(-1);
        var price = DeskCompletion.forGame(game, level);
        if (price == null) return;
        Target target = new Target(run, stage.current(), task, game, price);
        long now = player.serverLevel().getGameTime();
        if (action == Action.AUTO_FINISH && !target.equals(waiting)) return;
        var energy = FHCapabilities.PLAYER_ENERGY.getCapability(player).orElse(null);
        if (energy == null || energy.points() < price.cost) {
            waiting = null;
            reply.putInt("shortfall", price.cost - (energy == null ? 0 : energy.points()));
            return;
        }
        if (!target.equals(waiting)) {
            waiting = target;
            readyAt = now + price.seconds * 20L;
        }
        if (now < readyAt || action == Action.AUTO_START) {
            reply.putInt("remaining", (int) Math.max(0, readyAt - now));
            return;
        }
        waiting = null;
        boolean completed = FoldlineGame.ID.equals(game) && level == FoldlineGame.HEAT
                ? getBlock().finishAutoHeatDrawing(service, run, task)
                : service.recordMinigameWin(run, task, game).succeeded();
        if (completed) {
            energy.spend(player, price.cost);
            if (price == DeskCompletion.DRAFT) getBlock().finishAutoDraft(run, task);
            reply.putBoolean("done", true);
        }
    }

	public DrawDeskContainer(int id, Inventory inventoryPlayer, DrawingDeskTileEntity tile) {
		super(FRContents.MenuTypes.DRAW_DESK.get(), tile, id, inventoryPlayer.player, 3);
		this.addSlot(new CUISlotItemHandler(tile.getInventory(), DrawingDeskTileEntity.PAPER_SLOT, 114, 161));
		this.addSlot(new CUISlotItemHandler(tile.getInventory(), DrawingDeskTileEntity.INK_SLOT, 114, 178));
		this.addSlot(new CUISlotItemHandler(tile.getInventory(), DrawingDeskTileEntity.EXAMINE_SLOT, 114, 93));
		for (int i = 0; i < 36; i++) {
			int posi = i;
			if (i < 9)
				posi += 27;
			else
				posi -= 9;
			addSlot(new CUISlot(inventoryPlayer, i, 10 + (posi % 6) * 17, 93 + (posi / 6) * 17));
		}
		// this.inventorySlots.get(0).set

	}



	/*
	 * @Override public boolean quickMoveIn(ItemStack slotStack) {
	 * 
	 * return this.moveItemStackTo(slotStack, 0,1,
	 * false)||this.moveItemStackTo(slotStack, 1, 2,
	 * false)||this.moveItemStackTo(slotStack, 2, 3, false); }
	 */
}
