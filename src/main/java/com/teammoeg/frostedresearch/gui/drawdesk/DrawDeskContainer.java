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
import com.teammoeg.frostedresearch.knowledge.game.DeskWork;
import com.teammoeg.frostedresearch.knowledge.experiment.DeskAssignments;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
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
    private record Target(UUID run, String stage, String task, ResourceLocation game, int level, int round,
                          DeskCompletion price) {
        boolean calculation() { return game == null; }
    }
    private Target waiting;
    private long readyAt;

    /** Resolve both offers from the same open paper or already paid calculation round. */
    private Target target(KnowledgeService service, UUID run, String task, CompoundTag reply) {
        if (run == null) return null;
        var desk = getBlock();
        var history = service.state().research().get(run);
        if (history == null) return null;
        var stage = history.stageState();
        if (desk.isCalculating(run, task)) {
            int level = desk.getGame().getLvl();
            if (desk.getGame().isEmpty() || service.calculationLevel(run, task).orElse(-1) != level) return null;
            return new Target(run, stage.current(), task, null, level, desk.calculationRound(), DeskCompletion.forCalculation(level));
        }
        var game = service.minigameId(run, task).orElse(null);
        if (game == null || !desk.hasPaper(service, run, task, game)) return null;
        if (stage.completedTasks().contains(task)) {
            reply.putBoolean("done", true);
            return null;
        }
        int level = service.minigameLevel(run, task, game).orElse(-1);
        return new Target(run, stage.current(), task, game, level, 0, DeskCompletion.forGame(game, level));
    }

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
        var desk = getBlock();
        var target = target(service, run, task, reply);
        if (target == null || target.price == null || DeskAssignments.find(CTeamDataManager.get(player), run, task).isPresent()) {
            waiting = null;
            return;
        }
        var price = target.price;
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
        boolean completed = target.calculation() ? desk.finishCalculation(service)
                : desk.finishAutoGame(service, run, task, target.game, target.level);
        if (completed) {
            energy.spend(player, price.cost);
            if (target.calculation()) desk.syncData();
            reply.putBoolean("done", true);
        }
    }

    /**
     * Town work belongs to the team, independently of this menu. A teammate can inspect or withdraw
     * an assignment on another desk without starting another round or spending paper.
     */
    public void townWork(ServerPlayer player, KnowledgeService service, UUID run, String task, Action action,
                         String round, CompoundTag reply) {
        var view = new CompoundTag();
        reply.put("town", view);
        if (run == null) return;
        var team = CTeamDataManager.get(player);
        var level = player.serverLevel();
        var desk = getBlock();
        var pos = desk.getBlockPos();
        var job = DeskAssignments.find(team, run, task).orElse(null);
        if (action == Action.AUTO_TOWN_CANCEL && job != null) {
            var origin = player.server.getLevel(job.dimension());
            if (origin != null && DeskAssignments.cancel(team, origin, job.pos(), run, task)) job = null;
        }
        var target = target(service, run, task, reply);
        var work = job != null ? job.work() : target == null ? null : DeskWork.forPrice(target.price).orElse(null);
        boolean busy = job == null && DeskAssignments.find(team, level, pos).isPresent();
        view.putBoolean("busy", busy);
        if (work == null) return;

        if (action == Action.AUTO_TOWN_START && job == null && !busy && target != null
                && (!target.calculation() || Integer.toString(target.round).equals(round))
                && DeskAssignments.start(team, level, pos, run, task, target.game, target.level, work)) {
            waiting = null;
            job = DeskAssignments.find(team, run, task).orElseThrow();
        }

        view.putBoolean("available", true);
        view.putInt("workers", work.researchers().count());
        view.putInt("education", work.researchers().education());
        view.putInt("ticks", work.duration());
        if (job == null) return;
        view.putBoolean("active", true);
        view.putBoolean("local", level.dimension().equals(job.dimension()) && pos.equals(job.pos()));
        view.putDouble("progress", job.progress() / (double) job.total());
        var origin = player.server.getLevel(job.dimension());
        if (origin == null || service.standby(run)) {
            view.putString("reason", "standby");
            return;
        }
        var staff = DeskAssignments.status(team, origin, job);
        view.putInt("assigned", staff.assigned());
        view.putString("reason", staff.working() ? "working" : staff.state().name().toLowerCase(java.util.Locale.ROOT));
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
