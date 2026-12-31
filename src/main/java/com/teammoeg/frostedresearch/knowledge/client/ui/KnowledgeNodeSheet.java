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
/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.client.ui;

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.UILayer;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeLayer;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation;
import com.teammoeg.frostedresearch.knowledge.client.ResearchPanel;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.function.Consumer;

import static com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t;
import static com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme.*;

/**
 * 浮在脉络图上的一张卡片，装着一条知识的 {@link KnowledgeDetailPage}，或一项研究的 {@link ResearchPanel}；看完关掉，画布还停在原处。
 * <p>
 * A sheet over the relations graph that holds the {@link KnowledgeDetailPage} of a piece of knowledge or the
 * {@link ResearchPanel} of a study; when it closes, the canvas is where it was.
 */
public final class KnowledgeNodeSheet extends UILayer {
    /** How far in from the sheet's sides its content stands. */
    public static final int MARGIN = 18;

    private final Runnable close;
    private final ResearchDossierPage page;
    private final KnowledgeDetailPage detail;
    private final ResearchPanel study;
    private KnowledgeJournalData data;
    /** The knowledge shown, or null while the sheet shows a study. */
    @Nullable
    private KnowledgeJournalData.Entry entry;

    public KnowledgeNodeSheet(KnowledgeLayer journal, Runnable close, Consumer<KnowledgeKey> open, Consumer<String> research) {
        super(journal);
        this.close = close;
        page = new ResearchDossierPage(this);
        detail = new KnowledgeDetailPage(page, open, research);
        // The close button stands at the right end of the study's head.
        study = new ResearchPanel(this, journal, open, 22);
        setScissorEnabled(false);
        setZIndex(400);
        setVisible(false);
        setEnabled(false);
    }

    /** The knowledge shown, or null. */
    @Nullable
    public KnowledgeKey key() {
        return entry == null ? null : entry.key();
    }

    /** The study shown, by its id, or null. */
    @Nullable
    public String project() {
        return study.project();
    }

    /** Shows a piece of knowledge with the next refresh. */
    public void show(KnowledgeJournalData data, KnowledgeJournalData.Entry entry) {
        this.data = data;
        this.entry = entry;
        study.show(null);
        setVisible(true);
        setEnabled(true);
    }

    /** Shows a study with the next refresh, without a question an earlier look at it left open. */
    public void show(String project) {
        entry = null;
        study.show(null);
        study.show(project);
        setVisible(true);
        setEnabled(true);
    }

    /** Leaves a question the sheet is asking; false when there is none. */
    public boolean back() {
        return study.back();
    }

    /** How the entry stands, when that is worth a stamp. */
    private Component standing() {
        return !entry.owned() ? Component.translatable("gui.frostedresearch.archive.locked") : entry.active() ? Component.empty() : t("filter.dormant");
    }

    @Override
    public void addUIElements() {
        int width = getWidth(), height = getHeight();
        if (entry != null) {
            detail.show(data, entry, !entry.owned() || entry.active() ? Component.empty() : KnowledgePresentation.status(entry.status()));
            page.setPosAndSize(MARGIN, 58, width - MARGIN * 2, height - 74);
            add(page);
        } else if (project() != null) {
            study.setPosAndSize(MARGIN, 14, width - MARGIN * 2, height - 30);
            add(study);
        }
        JournalButton dismiss = new JournalButton(this, t("graph.close"), true, close);
        dismiss.style(JournalButton.Style.PAPER);
        dismiss.setPosAndSize(width - 36, 13, 21, 17);
        add(dismiss);
    }

    @Override
    public void alignWidgets() {
    }

    @Override
    public void drawBackground(GuiGraphics g, int x, int y, int width, int height, RenderingHint hint) {
        g.fill(x - getX(), y - getY(), x - getX() + parent.getWidth(), y - getY() + parent.getHeight(), 0xA80C151B);
        drawPaper(g, x, y, width, height);
        if (entry == null) return;
        KnowledgeIcons.mounted(g, x + MARGIN, y + 18, 24, entry.glyph(), false);
        var kind = entry.key().kind();
        g.drawString(getFont(), KnowledgePresentation.kind(kind.name()), x + 48, y + 18, kindAccent(kind), false);
        g.drawString(getFont(), JournalDraw.clip(getFont(), entry.title(), width - 92), x + 48, y + 30, INK, false);
        if (!standing().getString().isEmpty()) JournalDraw.stamp(g, getFont(), standing(), x + width - 42, y + 15, entry.owned() ? AMBER : MUTED, -2.5f);
        JournalDraw.brassRule(g, x + MARGIN, y + 51, width - MARGIN * 2);
    }
}
