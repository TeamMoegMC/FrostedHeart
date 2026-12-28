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
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.client.cui.base.UILayer;
import com.teammoeg.chorda.client.cui.theme.UIColors;
import com.teammoeg.chorda.client.cui.widgets.Button;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalDraw;
import com.teammoeg.frostedresearch.knowledge.game.DeskCompletion;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** The desk's board: number cards of a calculation or of linking notes, or one of the other desk games. */
public class DrawDeskLayer extends UILayer {
	DrawDeskScreen dd;
	MainGamePanel mgp;
	private DeskCompletionTimer calculation;
	private int calculationRound;

	boolean showHelp;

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
            var help = new CornerNote(this, KnowledgePresentation.t(game.statusKey()));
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
		// The background still paints the old examine button. Games without paper and pen need no slots either.
		boolean slots = dd.getDeskGame() == null && !dd.isLinkGameOpen();
		DrawDeskIcons.BARE_WOOD.draw(matrixStack, x + 113, y + (slots ? 110 : 92), 18, slots ? 17 : 35);
		if (!slots) DrawDeskIcons.BARE_WOOD.draw(matrixStack, x + 113, y + 160, 18, 35);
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

	void cancelCalculationWait() {
		if (calculation != null) calculation.cancel();
	}

	/** How to play, on the note in the desk's corner. It has room for four lines, and none starts with a closing mark. */
	private static final class CornerNote extends UIElement {
		private static final int LINE = 10;
		private final Component text;

		CornerNote(UIElement parent, Component text) {
			super(parent);
			this.text = text;
		}

		@Override
		public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
			int color = UIColors.BUTTON_TEXT.getColorARGB(this, x, y, hint);
			for (var line : JournalDraw.wrap(getFont(), text, w)) {
				g.drawString(getFont(), line, x, y, color, false);
				y += LINE;
			}
		}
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
		super.tick();
	}

	public void openHelp() {
		showHelp = true;
		mgp.setEnabled(false);

	}

}
