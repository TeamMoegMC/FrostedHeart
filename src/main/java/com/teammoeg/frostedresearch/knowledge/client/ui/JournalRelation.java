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

import com.teammoeg.chorda.client.CInputHelper.Cursor;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.chorda.client.icon.CIcons.CTextureIcon;
import com.teammoeg.frostedresearch.knowledge.client.*;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.*;
import java.util.function.Consumer;

/**
 * 局部联络推导关系图：黄铜连线与精装卡片节点，点击任意卡片即可跳查对应札记。
 * <p>
 * Local relation drawing inside a link sheet. Nodes fit the reading page with tactile cards and brass linkages.
 */
public final class JournalRelation extends UIElement {
    private record Node(KnowledgeKey key, int x, int y, int w, int h, FormattedCharSequence text) {
    }

    public record Geometry(int columns, int cardWidth, int cardHeight, int rows, int jointY, int contentHeight) {
        public static Geometry fit(int width, int height, int inputs, int outputs) {
            int columns = inputs > 2 && width >= 210 ? 3 : Math.max(1, Math.min(2, inputs));
            int rows = (inputs + columns - 1) / columns;
            int cardHeight = Math.max(20, Math.min(28, (height - 20 - Math.max(0, rows + outputs - 1) * 5) / Math.max(1, rows + outputs)));
            int jointY = rows * (cardHeight + 5) + 4;
            return new Geometry(columns, (width - (columns - 1) * 7) / columns, cardHeight, rows, jointY, jointY + 18 + outputs * (cardHeight + 5));
        }
    }

    private KnowledgeJournalData data;
    private KnowledgeJournalData.Relation relation;
    private final List<Node> nodes = new ArrayList<>();
    private final Consumer<KnowledgeKey> open;
    private int layoutWidth = -1, layoutHeight = -1, scroll, contentHeight;
    private Language language;
    private int jointY;

    public JournalRelation(UIElement parent, Consumer<KnowledgeKey> open) {
        super(parent);
        this.open = open;
    }

    public void relation(KnowledgeJournalData data, KnowledgeJournalData.Relation relation) {
        this.data = data;
        this.relation = relation;
        layoutWidth = -1;
    }

    private void layout() {
        if (relation == null || layoutWidth == getWidth() && layoutHeight == getHeight() && language == Language.getInstance())
            return;
        layoutWidth = getWidth();
        layoutHeight = getHeight();
        language = Language.getInstance();
        nodes.clear();
        Geometry geometry = Geometry.fit(getWidth() - 6, getHeight(), relation.inputs().size(), relation.outputs().size());
        int columns = geometry.columns(), card = geometry.cardWidth(), cardHeight = geometry.cardHeight();
        for (int i = 0; i < relation.inputs().size(); i++) {
            add(relation.inputs().get(i), (i % columns) * (card + 7), (i / columns) * (cardHeight + 5), card, cardHeight);
        }
        jointY = geometry.jointY();
        int y = jointY + 18;
        int outW = Math.min(170, getWidth() - 6);
        for (KnowledgeKey key : relation.outputs()) {
            add(key, Math.max(0, (getWidth() - 6 - outW) / 2), y, outW, cardHeight);
            y += cardHeight + 5;
        }
        contentHeight = geometry.contentHeight();
        scroll = Math.min(scroll, Math.max(0, contentHeight - getHeight()));
    }

    private void add(KnowledgeKey key, int x, int y, int w, int h) {
        nodes.add(new Node(key, x, y, w, h, JournalDraw.clip(getFont(), data.title(key), Math.max(8, w - 24))));
    }

    private Node hoveredNode() {
        if (!isMouseOver()) return null;
        layout();
        for (Node node : nodes) {
            if (getMouseX() >= node.x && getMouseX() < node.x + node.w
                    && getMouseY() + scroll >= node.y && getMouseY() + scroll < node.y + node.h) {
                return node;
            }
        }
        return null;
    }

    @Override
    public Cursor getCursor() {
        Node n = hoveredNode();
        return n != null && data.entry(n.key) != null ? Cursor.HAND : super.getCursor();
    }

    @Override
    public boolean onMousePressed(MouseButton button) {
        if (!isMouseOver() || button != MouseButton.LEFT) return false;
        Node n = hoveredNode();
        if (n != null && data.entry(n.key) != null) {
            open.accept(n.key);
            return true;
        }
        return true;
    }

    @Override
    public void getTooltip(TooltipBuilder tooltip) {
        Node n = hoveredNode();
        if (n != null) tooltip.accept(data.title(n.key));
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        if (relation == null) return;
        layout();
        Node hover = hoveredNode();
        g.enableScissor(x, y, x + w, y + h);
        int baseY = y - scroll;
        int center = x + (w - 6) / 2;
        for (int i = 0; i < relation.inputs().size(); i++) {
            Node node = nodes.get(i);
            int nx = x + node.x + node.w / 2, ny = baseY + node.y + node.h;
            g.fill(nx, ny, nx + 2, baseY + jointY + 1, KnowledgeUiTheme.BRASS);
            g.fill(Math.min(nx, center), baseY + jointY, Math.max(nx, center) + 2, baseY + jointY + 2, KnowledgeUiTheme.BRASS);
        }
        // Central brass junction diamond
        g.fill(center - 3, baseY + jointY - 3, center + 5, baseY + jointY + 5, KnowledgeUiTheme.BRASS_DARK);
        g.fill(center - 2, baseY + jointY - 2, center + 4, baseY + jointY + 4, KnowledgeUiTheme.ACCENT);
        g.fill(center, baseY + jointY + 5, center + 2, baseY + jointY + 18, KnowledgeUiTheme.BRASS);

        for (Node node : nodes) {
            int nx = x + node.x, ny = baseY + node.y;
            int accent = switch (node.key.kind()) {
                case OBSERVATION -> KnowledgeUiTheme.BRASS;
                case IDEA -> KnowledgeUiTheme.ACCENT;
                case RESULT -> KnowledgeUiTheme.GOLD;
            };
            JournalIcons.PAGE_CARD.draw(g, nx, ny, node.w, node.h);
            g.fill(nx + 1, ny + 2, nx + 4, ny + node.h - 3, accent);
            if (node == hover && data.entry(node.key) != null) {
                g.fill(nx + 4, ny + 1, nx + node.w - 2, ny + node.h - 2, KnowledgeUiTheme.HOVER_WASH);
            }
            var entry = data.entry(node.key);
            CTextureIcon emblem = entry == null || node.key.kind() != KnowledgeKey.Kind.OBSERVATION
                    ? JournalIcons.emblemFor(node.key.kind(), entry == null ? "" : entry.subtype())
                    : null;
            if (emblem != null) emblem.draw(g, nx + 7, ny + (node.h - 12) / 2, 12, 12);
            else if (entry != null && !entry.icon().isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(nx + 6, ny + (node.h - 12) / 2f, 0);
                g.pose().scale(0.75f, 0.75f, 1f);
                g.renderFakeItem(entry.icon(), 0, 0);
                g.pose().popPose();
            }
            g.drawString(getFont(), node.text, nx + 21, ny + (node.h - 9) / 2, KnowledgeUiTheme.INK, false);
        }
        g.disableScissor();
        if (contentHeight > h) {
            JournalDraw.scrollbar(g, x + w - 4, y + 1, h - 2, scroll, Math.max(1, contentHeight - h), h / (float) contentHeight);
        }
    }

    @Override
    public boolean onMouseScrolled(double delta) {
        if (!isMouseOver()) return false;
        layout();
        scroll = Mth.clamp(scroll - (int) Math.signum(delta) * 24, 0, Math.max(0, contentHeight - getHeight()));
        return true;
    }
}
