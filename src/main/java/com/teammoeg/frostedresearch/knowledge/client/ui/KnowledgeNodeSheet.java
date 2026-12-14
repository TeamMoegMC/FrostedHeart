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
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.client.cui.base.UILayer;
import com.teammoeg.chorda.client.icon.CIcons.CTextureIcon;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t;
import static com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme.*;

/**
 * 脉络图上的节点精装档案卡浮纸：打开阅读不会重置画布缩放或跳转页面。
 * <p>
 * Pinned archival dossier sheet floating above the blueprint graph; inspecting a node never resets the camera.
 */
public final class KnowledgeNodeSheet extends UILayer {
    private final Runnable close;
    private final Consumer<String> research;
    private final JournalText text;
    private final JournalRelation relation;
    private KnowledgeJournalData data;
    private KnowledgeGraphModel.Node node;
    private boolean details;
    private FormattedCharSequence heading = FormattedCharSequence.EMPTY;

    public KnowledgeNodeSheet(UIElement parent, Runnable close, Consumer<String> open, Consumer<String> research) {
        super(parent);
        this.close = close;
        this.research = research;
        text = new JournalText(this);
        relation = new JournalRelation(this, key -> open.accept(KnowledgeGraphModel.knowledgeId(key)));
        setScissorEnabled(false);
        setZIndex(400);
        setVisible(false);
        setEnabled(false);
    }

    public String nodeId() {
        return node == null ? "" : node.id();
    }

    public void show(KnowledgeJournalData data, KnowledgeGraphModel.Node node) {
        if (this.node == null || !this.node.id().equals(node.id())) details = false;
        this.data = data;
        this.node = node;
        setVisible(true);
        setEnabled(true);
        refresh();
    }

    @Override
    public void addUIElements() {
        if (node == null) return;
        int width = getWidth(), height = getHeight();
        heading = JournalDraw.clip(getFont(), node.title(), width - 92);
        JournalButton dismiss = new JournalButton(this, t("graph.close"), true, close);
        dismiss.style(JournalButton.Style.PAPER);
        dismiss.setPosAndSize(width - 36, 13, 21, 17);
        add(dismiss);

        if (node.kind() == KnowledgeGraphModel.Kind.LINK && node.link() != null) {
            relation.setPosAndSize(18, 60, width - 36, height - 76);
            relation.relation(data, node.link());
            add(relation);
            return;
        }

        List<Component> paragraphs = new ArrayList<>();
        var entry = node.entry();
        if (entry != null) {
            if (!entry.body().getString().isBlank()) paragraphs.add(entry.body());
            paragraphs.addAll(entry.summary());
            if (details) {
                paragraphs.addAll(entry.details());
                paragraphs.add(KnowledgePresentation.source(entry.source()));
            }
            if (!entry.active()) paragraphs.add(KnowledgePresentation.status(entry.status()));
            JournalButton expand = new JournalButton(this, t(details ? "details.hide" : "details.show"), true, () -> {
                details = !details;
                refresh();
            });
            expand.style(JournalButton.Style.PAPER);
            expand.setPosAndSize(18, height - 34, width - 36, 19);
            add(expand);
        } else if (node.kind() == KnowledgeGraphModel.Kind.PROJECT) {
            String project = node.project() != null ? node.project().id() : node.link() != null ? node.link().project() : "";
            if (!project.isBlank()) {
                JournalButton open = new JournalButton(this, t("graph.open_research"), false, () -> research.accept(project));
                open.icon(JournalIcons.EMBLEM_RESEARCH, 11);
                open.setPosAndSize(18, height - 34, width - 36, 19);
                add(open);
            }
            paragraphs.add(t(node.completed() ? "graph.research_done" : "graph.research_waiting"));
            if (node.project() != null) {
                paragraphs.add(t("graph.related_sources"));
                for (var idea : node.project().sources()) paragraphs.add(data.title(idea));
                paragraphs.add(t("graph.expected_results"));
                paragraphs.addAll(node.project().outputTitles());
            } else if (node.link() != null) {
                paragraphs.add(t("graph.expected_results"));
                for (var result : node.link().outputs()) paragraphs.add(data.title(result));
            }
        } else {
            paragraphs.add(t("graph.old_record"));
        }
        boolean action = entry != null || node.kind() == KnowledgeGraphModel.Kind.PROJECT;
        text.setPosAndSize(18, 60, width - 36, Math.max(24, height - (action ? 100 : 76)));
        text.ruled(true);
        text.text(paragraphs);
        add(text);
    }

    @Override
    public void alignWidgets() {
    }

    @Override
    public void drawBackground(GuiGraphics g, int x, int y, int width, int height, RenderingHint hint) {
        g.fill(x - getX(), y - getY(), x - getX() + parent.getWidth(), y - getY() + parent.getHeight(), 0xA80C151B);
        drawPaper(g, x, y, width, height);
        if (node == null) return;
        CTextureIcon emblem = switch (node.kind()) {
            case OBSERVATION -> node.icon().isEmpty() ? JournalIcons.EMBLEM_OBSERVATION : null;
            case IDEA -> JournalIcons.EMBLEM_IDEA;
            case RESULT -> JournalIcons.resultEmblem(node.entry() == null ? "" : node.entry().subtype());
            case PROJECT -> JournalIcons.EMBLEM_RESEARCH;
            case LINK -> JournalIcons.EMBLEM_LINK;
        };
        if (node.kind() == KnowledgeGraphModel.Kind.LINK) JournalDraw.specimenMount(g, x + 18, y + 18, 24, node.icon(), emblem);
        else KnowledgeIcons.mounted(g, x + 18, y + 18, 24, node.glyph(), false);
        Component kind = node.kind() == KnowledgeGraphModel.Kind.PROJECT ? t("graph.project")
                : node.kind() == KnowledgeGraphModel.Kind.LINK ? t("graph.connection")
                : KnowledgePresentation.kind(node.kind().name());
        int kindColor = switch (node.kind()) {
            case OBSERVATION -> BRASS;
            case IDEA -> ACCENT;
            case RESULT -> GOLD;
            case PROJECT -> CRIMSON;
            case LINK -> SLATE;
        };
        g.drawString(getFont(), kind, x + 48, y + 18, kindColor, false);
        g.drawString(getFont(), heading, x + 48, y + 30, INK, false);

        // Status stamp for projects or archived entries
        if (node.kind() == KnowledgeGraphModel.Kind.PROJECT) {
            Component st = t(node.completed() ? "graph.project_completed" : "graph.project_available");
            JournalDraw.stamp(g, getFont(), st, x + width - 42, y + 15, node.completed() ? GOLD : ACCENT, -2.5f);
        } else if (node.entry() != null && !node.entry().active()) {
            JournalDraw.stamp(g, getFont(), t("filter.dormant"), x + width - 42, y + 15, AMBER, -2.5f);
        }

        JournalDraw.brassRule(g, x + 18, y + 51, width - 36);
    }
}
