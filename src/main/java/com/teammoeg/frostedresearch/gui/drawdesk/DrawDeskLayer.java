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

import com.teammoeg.chorda.client.CInputHelper;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.chorda.client.cui.base.UILayer;
import com.teammoeg.chorda.client.cui.widgets.Button;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.Lang;
import com.teammoeg.frostedresearch.ResearchHooks;
import com.teammoeg.frostedresearch.api.ClientResearchDataAPI;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.gui.archive.ResearchWorkspaceState;
import com.teammoeg.frostedresearch.knowledge.game.DeskCompletion;
import com.teammoeg.frostedresearch.network.FHDrawingDeskOperationPacket;
import com.teammoeg.frostedresearch.network.FHResearchControlPacket;
import com.teammoeg.frostedresearch.network.FHResearchControlPacket.Operator;
import com.teammoeg.frostedresearch.research.Research;

import net.minecraft.client.gui.GuiGraphics;

public class DrawDeskLayer extends UILayer {
	DrawDeskScreen dd;
	MainGamePanel mgp;
	private DeskCompletionTimer calculation;
	private int calculationRound;

	boolean showHelp;
	private ResearchWorkspaceState.DrawDeskFocusTarget focusTarget =
		ResearchWorkspaceState.DrawDeskFocusTarget.NONE;
	private int focusTicks;


	public DrawDeskLayer(DrawDeskScreen p) {
		super(p);
		dd = p;
		mgp = new MainGamePanel(this, dd);
		mgp.setPosAndSize(165, 25, 218, 164);
	}

	@Override
	public void addUIElements() {

        var game = dd.getDeskGame();
        if (game != null) {
            add(game);
            if (game instanceof DraftingDeskPanel) return;
            var title = new com.teammoeg.chorda.client.cui.widgets.TextField(this).setMaxWidth(108).setText(game.projectTitle());
            title.setPosAndSize(16, 21, 108, 19);
            add(title);
            var help = new com.teammoeg.chorda.client.cui.widgets.TextField(this)
                .setMaxWidth(108)
                .setText(com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t(game.statusKey()));
            help.setPosAndSize(16, 42, 108, 44);
            add(help);
            return;
        }

		add(mgp);
		HelpPanel hp = new HelpPanel(this);
		hp.setPosAndSize(140, 19, 243, 170);
		add(hp);

		DeskProgressPanel p = new DeskProgressPanel(this, dd);
		p.setPosAndSize(14, 19, 111, 68);
		add(p);

		Button techTree = new Button(this, DrawDeskIcons.TECH) {

			@Override
			public void onClicked(MouseButton arg0) {
				dd.showTechTree();
			}

		};
		techTree.setPosAndSize(16, 68, 36, 19);
		techTree.setEnabled(!dd.isLinkGameOpen());

		var desk = dd.getTile();
		if (desk.hasCalculation() && !desk.getGame().isEmpty() && !dd.isLinkGameOpen()) {
			// Card moves refresh this layer. Only a fresh board should discard its countdown.
			if (calculation == null || calculationRound != desk.calculationRound()) {
				if (calculation != null) calculation.cancel();
				calculationRound = desk.calculationRound();
				calculation = new DeskCompletionTimer(this, dd, desk.calculationRun().toString(),
						desk.calculationRequirement(), Integer.toString(calculationRound));
			}
			calculation.button.setPosAndSize(15, 68, 60, 19);
			add(calculation.button);
		} else {
			cancelCalculationWait();
			calculation = null;
			add(techTree);
		}
        Button knowledge = new com.teammoeg.chorda.client.cui.widgets.TextButton(this, net.minecraft.network.chat.Component.translatable("gui.frostedresearch.journal.title"), com.teammoeg.chorda.client.icon.CIcons.nop()) {
            @Override
            public void onClicked(MouseButton button) {
                com.teammoeg.frostedresearch.knowledge.client.KnowledgeScreen.open(dd.getScreen().getScreen(), dd.getMenu());
            }
        };
        knowledge.setTitle(net.minecraft.network.chat.Component.translatable("gui.frostedresearch.journal.title"));
        knowledge.setPosAndSize(78, 68, 49, 19);
        add(knowledge);
		Button techStop = new Button(this, DrawDeskIcons.STOP) {

			@Override
			public void onClicked(MouseButton arg0) {
				Research current = ClientResearchDataAPI.getData().get().getCurrentResearch().get();
				if (current != null)
					FRNetwork.INSTANCE.sendToServer(new FHResearchControlPacket(Operator.PAUSE, current));
			}
		};
		techStop.setPosAndSize(55, 68, 19, 19);
		techStop.setEnabled(!dd.isLinkGameOpen());
		if (calculation == null) add(techStop);
		Button itemSubmit = new Button(this) {

			@Override
			public void getTooltip(TooltipBuilder list) {
				super.getTooltip(list);
				if (!ResearchHooks.canExamine(dd.getTile().getInventory().getStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT)))
					list.accept(Lang.translateGui("draw_desk.unable_examine"));
				else
					list.accept(Lang.translateGui("draw_desk.examine"));
			}

			@Override
			public void render(GuiGraphics matrixStack, int x, int y, int w, int h,RenderingHint hint) {
				if (isMouseOver() || !ResearchHooks.canExamine(dd.getTile().getInventory().getStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT)))
					DrawDeskIcons.EXAMINE.draw(matrixStack, x, y, w, h);
			}

			@Override
			public void onClicked(MouseButton arg0) {
				if (ResearchHooks.canExamine(
						dd.getTile().getInventory().getStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT))) {
					FRNetwork.INSTANCE.sendToServer(new FHDrawingDeskOperationPacket(dd.getTile().getBlockPos(), 3));
				}
			}

		};
		itemSubmit.setPosAndSize(113, 109, 18, 18);
		itemSubmit.setEnabled(!dd.isLinkGameOpen());
		add(itemSubmit);
		int sw = 387;
		int sh = 203;
		this.setSize(sw, sh);
	}

	@Override
	public void alignWidgets() {
	}

	public void closeHelp() {
		showHelp = false;
		mgp.setEnabled(true);
	}

	@Override
	public void drawBackground(GuiGraphics matrixStack, int x, int y, int w, int h, RenderingHint hint) {
		DrawDeskIcons.Background.draw(matrixStack, x, y, w, h);
		if (dd.getDeskGame() != null) {
			// The matching-game grid is baked into Background; other games use the blank parchment.
			DrawDeskIcons.DIALOG.draw(matrixStack, x + 160, y + 19, 215, 170);
		}
	}

	@Override
	public boolean onKeyPressed(int keyCode, int scanCode, int modifier) {
		if (showHelp && CInputHelper.isEsc(keyCode)) {
			closeHelp();
			return true;
		}
		return super.onKeyPressed(keyCode, scanCode, modifier);
	}

	public void focusTarget(ResearchWorkspaceState.DrawDeskFocusTarget target) {
		focusTarget = target;
		focusTicks = target == ResearchWorkspaceState.DrawDeskFocusTarget.NONE ? 0 : 50;
	}

	void cancelCalculationWait() {
		if (calculation != null) calculation.cancel();
	}

	void receiveCalculationWait(net.minecraft.nbt.CompoundTag reply) {
		if (calculation != null) calculation.receive(reply);
	}

	@Override
	public void tick() {
		if (calculation != null && dd.getDeskGame() == null && !dd.isLinkGameOpen()) {
			var desk = dd.getTile();
			if (!desk.hasCalculation() || desk.getGame().isEmpty() || calculationRound != desk.calculationRound())
				refresh();
			else calculation.tick(DeskCompletion.forCalculation(desk.getGame().getLvl()));
		}
		if (focusTicks > 0) {
			focusTicks--;
			if (focusTicks == 0) {
				focusTarget = ResearchWorkspaceState.DrawDeskFocusTarget.NONE;
			}
		}
		super.tick();
	}

	@Override
	public void afterDrawElements(
			GuiGraphics graphics, int parentX, int parentY, int contentX, int contentY, int width, int height) {
		if (focusTicks <= 0) {
			return;
		}
		if (focusTarget == ResearchWorkspaceState.DrawDeskFocusTarget.ITEM_EXAMINE) {
			drawFocusFrame(graphics, parentX + 110, parentY + 89, 24, 42);
		} else if (focusTarget == ResearchWorkspaceState.DrawDeskFocusTarget.THEORY_GAME) {
			drawFocusFrame(graphics, parentX + 162, parentY + 22, 224, 170);
		}
	}

	private static void drawFocusFrame(GuiGraphics graphics, int x, int y, int width, int height) {
		int color = 0xFFE1B95B;
		graphics.fill(x, y, x + width, y + 2, color);
		graphics.fill(x, y + height - 2, x + width, y + height, color);
		graphics.fill(x, y, x + 2, y + height, color);
		graphics.fill(x + width - 2, y, x + width, y + height, color);
	}

	public void openHelp() {
		showHelp = true;
		mgp.setEnabled(false);

	}

}
