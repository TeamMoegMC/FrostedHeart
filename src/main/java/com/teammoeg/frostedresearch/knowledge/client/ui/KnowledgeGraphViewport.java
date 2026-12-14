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
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.*;
import java.util.function.Consumer;

/**
 * 普鲁士蓝工程脉络图画布：任意缩放比例下均保持图标与文字清晰可读，悬停高亮因果上下游脉络。
 * <p>
 * Prussian-blue blueprint knowledge graph using Chorda's pan/zoom camera. Renders crisp screen-space typography and
 * real icons/emblems at every zoom level (never collapsing into blank rectangles) and highlights incident lineage on hover.
 */
public final class KnowledgeGraphViewport extends PanZoomViewport {
    private static final int COL_OBS = KnowledgeUiTheme.KIND_OBSERVATION;
    private static final int COL_IDEA = KnowledgeUiTheme.KIND_IDEA;
    private static final int COL_PROJ = KnowledgeUiTheme.KIND_PROJECT;
    private static final int COL_RESULT = KnowledgeUiTheme.KIND_RESULT;
    private static final int EDGE_ACTUAL = 0xFFCFA95E;
    private static final int EDGE_PLANNED = 0xFF6B9EB0;
    private static final int EDGE_BACK = 0xFFC9805C;
    private static final int EDGE_HILITE = 0xFFFFE48A;

    private KnowledgeGraphModel model;
    private final Consumer<KnowledgeGraphModel.Node> open;

    private record NodeText(FormattedCharSequence compact, List<FormattedCharSequence> cardLines, Component kind) {
    }

    private final Map<String, NodeText> textCache = new HashMap<>();
    private final Set<String> matches = new HashSet<>();
    private final Set<String> hoveredNeighbors = new HashSet<>();
    private String query = "", pressed, lastHoveredId;
    private boolean moved, fitted;
    private double drag;
    private double hitX = Double.NaN, hitY = Double.NaN;
    private KnowledgeGraphModel.Node hovered;

    public KnowledgeGraphViewport(UIElement parent, Consumer<KnowledgeGraphModel.Node> open) {
        super(parent, 0.14, 2.2);
        this.open = open;
    }

    public void model(KnowledgeGraphModel model) {
        this.model = model;
        textCache.clear();
        hitX = Double.NaN;
        hovered = null;
        lastHoveredId = null;
        hoveredNeighbors.clear();
        find(query);
        if (!fitted && !model.nodes.isEmpty() && getWidth() > 0) fitInitial();
    }

    public void find(String query) {
        this.query = query.toLowerCase(Locale.ROOT);
        matches.clear();
        if (model != null && !query.isBlank()) {
            for (var node : model.nodes) {
                if (node.title().getString().toLowerCase(Locale.ROOT).contains(this.query)) matches.add(node.id());
            }
        }
    }

    /**
     * Fits the entire graph into the viewport (invoked by the Fit button).
     */
    public void fit() {
        if (model == null || model.nodes.isEmpty()) return;
        fitted = fitToBounds(new WorldBounds(-36, -32, model.width + 44, model.height + 36), 20);
    }

    /**
     * Initial framing when opening the Relations tab: fits everything if the whole graph fits at readable card scale,
     * otherwise frames the top connected cluster at comfortable 68% card zoom so nodes are immediately crisp.
     */
    private void fitInitial() {
        if (model == null || model.nodes.isEmpty() || getWidth() <= 0 || getHeight() <= 0) return;
        fitted = fitToBounds(new WorldBounds(-36, -32, model.width + 44, model.height + 36), 20);
        if (fitted && getCamera().zoom() < 0.62) {
            double zoom = 0.68;
            double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
            for (var node : model.nodes) {
                if (node.kind() == KnowledgeGraphModel.Kind.LINK) continue;
                minX = Math.min(minX, node.x());
                maxX = Math.max(maxX, node.x() + node.width());
                minY = Math.min(minY, node.y());
            }
            if (Double.isFinite(minX)) {
                double cx = (minX + maxX) * 0.5;
                double visH = getHeight() / zoom;
                double cy = minY - 18 + visH * 0.5;
                centerOn(new WorldBounds(cx - 1, cy - 1, cx + 1, cy + 1), zoom);
            }
        }
    }

    public void zoom(double multiplier) {
        zoomAt(getWidth() / 2d, getHeight() / 2d, getCamera().zoom() * multiplier);
    }

    private KnowledgeGraphModel.Node underMouse() {
        if (model == null || !isMouseOver()) return null;
        double mx = getMouseX(), my = getMouseY();
        if (mx < 0 || my < 0 || mx > getWidth() || my > getHeight()) return null;
        if (mx == hitX && my == hitY) return hovered;
        hitX = mx;
        hitY = my;
        hovered = null;
        double z = getCamera().zoom();
        // Match the actual screen-space visual bounds so compact low-zoom tags are easy to click.
        for (int i = model.nodes.size() - 1; i >= 0; i--) {
            var node = model.nodes.get(i);
            int[] rect = screenRect(node, z);
            if (mx >= rect[0] && mx <= rect[0] + rect[2] && my >= rect[1] && my <= rect[1] + rect[3]) {
                hovered = node;
                break;
            }
        }
        String newId = hovered == null ? null : hovered.id();
        if (!Objects.equals(newId, lastHoveredId)) {
            lastHoveredId = newId;
            hoveredNeighbors.clear();
            if (newId != null) {
                hoveredNeighbors.add(newId);
                for (var edge : model.edges) {
                    if (edge.from().equals(newId)) hoveredNeighbors.add(edge.to());
                    else if (edge.to().equals(newId)) hoveredNeighbors.add(edge.from());
                }
            }
        }
        return hovered;
    }

    private int localX(double worldX) {
        return worldToScreenX(worldX, 0, getWidth());
    }

    private int localY(double worldY) {
        return worldToScreenY(worldY, 0, getHeight());
    }

    /**
     * Screen-local [x, y, w, h] of a node at zoom {@code z}, capped strictly below column/row pitch to prevent overlap.
     */
    private int[] screenRect(KnowledgeGraphModel.Node node, double z) {
        int sx = localX(node.x());
        int sy = localY(node.y());
        if (node.kind() == KnowledgeGraphModel.Kind.LINK) {
            int cx = localX(node.centerX());
            int cy = localY(node.centerY());
            int s = Math.max(8, (int) Math.round(12 * z));
            return new int[]{cx - s / 2, cy - s / 2, s, s};
        }
        int sw = (int) Math.round(node.width() * z);
        int sh = (int) Math.round(node.height() * z);
        if (z < 0.56) {
            int cx = localX(node.centerX());
            int cy = localY(node.centerY());
            int maxSafeW = Math.max(14, (int) Math.floor(172 * z));
            int maxSafeH = Math.max(8, (int) Math.floor(70 * z));
            int cw = Math.min(maxSafeW, Math.max(sw, 44));
            int ch = Math.min(maxSafeH, Math.max(sh, 15));
            return new int[]{cx - cw / 2, cy - ch / 2, cw, ch};
        }
        return new int[]{sx, sy, Math.max(84, sw), Math.max(32, sh)};
    }

    @Override
    public boolean onMousePressed(MouseButton button) {
        if (!isMouseOver()) return false;
        var node = underMouse();
        pressed = button == MouseButton.LEFT && node != null ? node.id() : null;
        moved = false;
        drag = 0;
        return super.onMousePressed(button);
    }

    @Override
    public boolean onMouseDragged(MouseButton button, double x, double y) {
        drag += Math.abs(x) + Math.abs(y);
        moved |= drag > 3;
        hitX = Double.NaN;
        return super.onMouseDragged(button, x, y);
    }

    @Override
    public boolean onMouseScrolled(double delta) {
        hitX = Double.NaN;
        return super.onMouseScrolled(delta);
    }

    @Override
    public void onMouseReleased(MouseButton button) {
        super.onMouseReleased(button);
        var node = underMouse();
        if (button == MouseButton.LEFT && !moved && pressed != null && node != null && pressed.equals(node.id())) {
            open.accept(node);
        }
        pressed = null;
    }

    @Override
    public void getTooltip(TooltipBuilder tooltip) {
        var node = underMouse();
        if (node != null && !isPanning()) {
            tooltip.accept(node.title());
            Component kind = node.kind() == KnowledgeGraphModel.Kind.PROJECT
                    ? KnowledgePresentation.t(node.completed() ? "graph.project_completed" : "graph.project_available")
                    : node.kind() == KnowledgeGraphModel.Kind.LINK ? KnowledgePresentation.t("graph.connection")
                    : KnowledgePresentation.kind(node.kind().name());
            tooltip.accept(kind.copy().withStyle(s -> s.withColor(kindColor(node.kind()))));
        }
    }

    @Override
    public Cursor getCursor() {
        return !isPanning() && underMouse() != null ? Cursor.HAND : super.getCursor();
    }

    @Override
    protected void drawViewportBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        JournalIcons.BLUEPRINT.draw(g, x, y, w, h);
    }

    @Override
    protected void drawViewportContent(GuiGraphics g, int x, int y, int w, int h, Camera camera, RenderingHint hint) {
        // World-aligned architectural drafting grid inside the Prussian-blue blueprint well
        drawBlueprintGrid(g, x + 3, y + 3, w - 6, h - 6, camera);

        if (model == null || model.nodes.isEmpty()) {
            Component empty = KnowledgePresentation.t("graph.empty");
            int ew = getFont().width(empty);
            g.drawString(getFont(), empty, x + (w - ew) / 2, y + h / 2 - 4, 0xFFC8DCE6, false);
            return;
        }
        if (!fitted) fitInitial();
        var hover = underMouse();
        boolean hasHover = hover != null;
        double z = camera.zoom();

        // Pass 1: Connection edges (unhighlighted first, then highlighted lineage on top)
        for (int pass = 0; pass < 2; pass++) {
            for (var edge : model.edges) {
                boolean incident = hasHover && (edge.from().equals(hover.id()) || edge.to().equals(hover.id()));
                if ((pass == 1) != incident) continue;
                var a = model.byId.get(edge.from());
                var b = model.byId.get(edge.to());
                int[] ra = screenRect(a, z);
                int[] rb = screenRect(b, z);
                int sx = x + (a.kind() == KnowledgeGraphModel.Kind.LINK ? ra[0] + ra[2] / 2 : ra[0] + ra[2]);
                int sy = y + ra[1] + ra[3] / 2;
                int tx = x + (b.kind() == KnowledgeGraphModel.Kind.LINK ? rb[0] + rb[2] / 2 : rb[0]);
                int ty = y + rb[1] + rb[3] / 2;
                boolean backward = tx < sx;
                int routeY = y + Math.min(ra[1], rb[1]) - Math.max(8, (int) Math.round(18 * z));
                int minX = Math.min(sx, tx) - 12, maxX = Math.max(sx, tx) + 12;
                int minY = Math.min(Math.min(sy, ty), routeY) - 4, maxY = Math.max(sy, ty) + 4;
                if (maxX < x || minX > x + w || maxY < y || minY > y + h) continue;

                int color = incident ? EDGE_HILITE
                        : edge.planned() ? EDGE_PLANNED
                        : backward ? EDGE_BACK : EDGE_ACTUAL;
                if (hasHover && !incident) {
                    color = (0x66 << 24) | (color & 0x00FFFFFF);
                }
                int thickness = incident ? 2 : 1;
                if (backward) {
                    int out = Math.max(6, (int) Math.round(10 * z));
                    seg(g, sx, sy, sx + out, sy, color, edge.planned(), thickness);
                    seg(g, sx + out, sy, sx + out, routeY, color, edge.planned(), thickness);
                    seg(g, sx + out, routeY, tx - out, routeY, color, edge.planned(), thickness);
                    seg(g, tx - out, routeY, tx - out, ty, color, edge.planned(), thickness);
                    seg(g, tx - out, ty, tx, ty, color, edge.planned(), thickness);
                } else {
                    int mid = sx + Math.floorDiv(tx - sx, 2);
                    seg(g, sx, sy, mid, sy, color, edge.planned(), thickness);
                    seg(g, mid, sy, mid, ty, color, edge.planned(), thickness);
                    seg(g, mid, ty, tx, ty, color, edge.planned(), thickness);
                }
                if (b.kind() != KnowledgeGraphModel.Kind.LINK) {
                    g.fill(tx - 3, ty - 2, tx - 2, ty + 3, color);
                    g.fill(tx - 2, ty - 1, tx - 1, ty + 2, color);
                }
            }
        }

        // Pass 2: Nodes (always crisp & legible in screen space)
        boolean cardMode = z >= 0.56;
        for (var node : model.nodes) {
            int[] r = screenRect(node, z);
            int nx = x + r[0], ny = y + r[1], nw = r[2], nh = r[3];
            if (nx + nw < x || nx > x + w || ny + nh < y || ny > y + h) continue;

            boolean isHover = hover != null && hover.id().equals(node.id());
            boolean isNeighbor = hasHover && hoveredNeighbors.contains(node.id());
            boolean isMatch = matches.contains(node.id());
            boolean dimmed = hasHover && !isNeighbor;

            if (node.kind() == KnowledgeGraphModel.Kind.LINK) {
                drawLinkClasp(g, nx + nw / 2, ny + nh / 2, Math.max(4, nw / 2), isHover || isNeighbor, dimmed);
                continue;
            }

            int accent = kindColor(node.kind());
            if (cardMode) {
                drawCardNode(g, node, nx, ny, nw, nh, accent, isHover, isNeighbor, isMatch, dimmed);
            } else {
                drawCompactNode(g, node, nx, ny, nw, nh, accent, isHover, isNeighbor, isMatch, dimmed);
            }
        }

        // Pass 3: Subtle floating blueprint HUD (Legend bottom-left, zoom readout bottom-right)
        drawBlueprintHud(g, x, y, w, h, z);
    }

    private void drawBlueprintGrid(GuiGraphics g, int x, int y, int w, int h, Camera camera) {
        double z = camera.zoom();
        double step = z < 0.35 ? 128 : z < 0.75 ? 64 : 32;
        double startWX = Math.floor(screenToWorldX(0) / step) * step;
        double endWX = screenToWorldX(w) + step;
        for (double wx = startWX; wx <= endWX; wx += step) {
            int sx = x + localX(wx);
            if (sx >= x && sx < x + w) {
                boolean major = Math.abs(Math.round(wx / step)) % 2 == 0;
                g.fill(sx, y, sx + 1, y + h, major ? 0x386694AC : 0x1D507C94);
            }
        }
        double startWY = Math.floor(screenToWorldY(0) / step) * step;
        double endWY = screenToWorldY(h) + step;
        for (double wy = startWY; wy <= endWY; wy += step) {
            int sy = y + localY(wy);
            if (sy >= y && sy < y + h) {
                boolean major = Math.abs(Math.round(wy / step)) % 2 == 0;
                g.fill(x, sy, x + w, sy + 1, major ? 0x386694AC : 0x1D507C94);
            }
        }
    }

    private void drawLinkClasp(GuiGraphics g, int cx, int cy, int r, boolean bright, boolean dimmed) {
        int rim = dimmed ? 0x80202C34 : 0xFF281F16;
        int fill = bright ? 0xFFFFE48A : dimmed ? 0x908A7448 : 0xFFD4AA54;
        int core = bright ? 0xFF4EC2B0 : 0xFF2D6C64;
        for (int dy = -r; dy <= r; dy++) {
            int span = r - Math.abs(dy);
            g.fill(cx - span, cy + dy, cx + span + 1, cy + dy + 1, Math.abs(dy) == r ? rim : fill);
            if (span > 0) {
                g.fill(cx - span, cy + dy, cx - span + 1, cy + dy + 1, rim);
                g.fill(cx + span, cy + dy, cx + span + 1, cy + dy + 1, rim);
            }
        }
        if (r >= 4) g.fill(cx - 1, cy - 1, cx + 2, cy + 2, core);
    }

    private void drawCardNode(GuiGraphics g, KnowledgeGraphModel.Node node, int x, int y, int w, int h,
                              int accent, boolean hover, boolean neighbor, boolean match, boolean dimmed) {
        // Card surface + drop shadow
        if (node.active() || node.completed()) {
            JournalIcons.PAGE_CARD.draw(g, x, y, w, h);
        } else {
            JournalIcons.PAGE_RECESS.draw(g, x, y, w, h);
        }
        // Color-coded left ribbon
        g.fill(x + 1, y + 2, x + 4, y + h - 3, accent);

        // Glowing golden highlight rim on hover / search match / connected neighbor
        if (hover || match) {
            int rim = match && !hover ? 0xFFFFD86A : 0xFFFFF1B8;
            g.fill(x, y, x + w, y + 1, rim);
            g.fill(x, y + h - 2, x + w, y + h - 1, rim);
            g.fill(x, y, x + 1, y + h - 1, rim);
            g.fill(x + w - 2, y, x + w - 1, y + h - 1, rim);
        } else if (neighbor) {
            g.fill(x, y, x + w - 1, y + 1, EDGE_HILITE);
            g.fill(x, y + h - 2, x + w - 1, y + h - 1, EDGE_HILITE);
        }

        // Miniature pin at top center
        CTextureIcon pin = switch (node.kind()) {
            case OBSERVATION -> JournalIcons.PIN_TEAL;
            case IDEA -> JournalIcons.PIN_BRASS;
            case RESULT -> JournalIcons.PIN_CRIMSON;
            default -> JournalIcons.PIN_SLATE;
        };
        pin.draw(g, x + w / 2 - 4, y - 3, 8, 8);

        // Icon or custom emblem inside brass mount
        int slotSize = h >= 38 ? 20 : 18;
        int sx = x + 7;
        int sy = y + (h - slotSize) / 2;
        KnowledgeIcons.mounted(g, sx, sy, slotSize, node.glyph(), false);

        // Crisp screen-space title + kind/status subtitle vertically balanced inside the card
        int tx = sx + slotSize + 4;
        int tw = Math.max(12, (x + w - 5) - tx);
        NodeText text = textFor(node, tw);
        if (h >= 38) {
            int titleRows = Math.min(2, text.cardLines().size());
            int blockH = titleRows * 10 + 11;
            int ly = y + Math.max(4, (h - blockH) / 2);
            for (int i = 0; i < titleRows; i++, ly += 10) {
                g.drawString(getFont(), text.cardLines().get(i), tx, ly, KnowledgeUiTheme.INK, false);
            }
            if (ly + 8 <= y + h - 3) {
                g.drawString(getFont(), JournalDraw.clip(getFont(), text.kind(), tw), tx, ly + 1, accent, false);
            }
        } else {
            int ly = y + Math.max(4, (h - 20) / 2);
            g.drawString(getFont(), JournalDraw.clip(getFont(), node.title(), tw), tx, ly, KnowledgeUiTheme.INK, false);
            if (ly + 19 <= y + h - 2) {
                g.drawString(getFont(), JournalDraw.clip(getFont(), text.kind(), tw), tx, ly + 11, accent, false);
            }
        }

        if (dimmed) {
            g.fill(x, y, x + w - 1, y + h - 1, 0x55182730);
        }
    }

    /**
     * Compact non-overlapping nameplate / blueprint pill at low zoom so overview maps stay clean and scannable.
     */
    private void drawCompactNode(GuiGraphics g, KnowledgeGraphModel.Node node, int x, int y, int w, int h,
                                 int accent, boolean hover, boolean neighbor, boolean match, boolean dimmed) {
        int bg = node.active() || node.completed() ? 0xFFF4ECDA : 0xFFD9CDB2;
        int border = hover || match ? 0xFFFFE48A : neighbor ? EDGE_ACTUAL : 0xFF6B5C44;
        g.fill(x + 1, y + 1, x + w + 1, y + h + 1, 0x5010181E);
        g.fill(x, y, x + w, y + h, bg);
        g.fill(x, y, x + w, y + 1, border);
        g.fill(x, y + h - 1, x + w, y + h, border);
        g.fill(x, y, x + Math.min(3, w), y + h, accent);
        g.fill(x + w - 1, y, x + w, y + h, border);

        CTextureIcon emblem = nodeEmblem(node);
        var first = node.glyph().first();
        int tx = x + 5;
        if (!first.isEmpty() && h >= 12 && w >= 16) {
            int es = h >= 14 ? 10 : 8;
            KnowledgeIcons.item(g, first, x + 4, y + (h - es) / 2f, es, 0);
            tx = x + 4 + es + 2;
        } else if (emblem != null && h >= 12 && w >= 16) {
            int es = h >= 14 ? 10 : 8;
            emblem.draw(g, x + 4, y + (h - es) / 2, es, es);
            tx = x + 4 + es + 2;
        } else if (w >= 10 && h >= 8) {
            JournalDraw.statusPip(g, x + 5, y + (h - 5) / 2, accent);
            tx = x + 12;
        }
        int tw = (x + w - 3) - tx;
        if (tw >= 10 && h >= 11) {
            var clipped = JournalDraw.clip(getFont(), node.title(), tw);
            g.drawString(getFont(), clipped, tx, y + (h - 8) / 2, KnowledgeUiTheme.INK, false);
        }
        if (dimmed) {
            g.fill(x, y, x + w, y + h, 0x60182730);
        }
    }

    private void drawBlueprintHud(GuiGraphics g, int x, int y, int w, int h, double z) {
        // Bottom-left color legend pill
        int ly = y + h - 16;
        int lx = x + 7;
        Component[] labels = {
                KnowledgePresentation.kind("observation"),
                KnowledgePresentation.kind("idea"),
                KnowledgePresentation.t("graph.project"),
                KnowledgePresentation.kind("result")
        };
        int[] cols = {COL_OBS, COL_IDEA, COL_PROJ, COL_RESULT};
        int legendW = 8;
        for (Component label : labels) legendW += 10 + getFont().width(label) + 7;
        if (legendW < w - 58) {
            g.fill(lx, ly - 1, lx + legendW, ly + 11, 0xB814232C);
            g.fill(lx, ly - 1, lx + legendW, ly, 0x805C889E);
            int cx = lx + 5;
            for (int i = 0; i < labels.length; i++) {
                g.fill(cx, ly + 2, cx + 6, ly + 8, cols[i]);
                cx += 9;
                g.drawString(getFont(), labels[i], cx, ly + 1, 0xFFDDE8EE, false);
                cx += getFont().width(labels[i]) + 7;
            }
        }
        // Bottom-right zoom badge
        String pct = Math.round(z * 100) + "%";
        int pw = getFont().width(pct) + 10;
        int px = x + w - pw - 7;
        g.fill(px, ly - 1, px + pw, ly + 11, 0xB814232C);
        g.fill(px, ly - 1, px + pw, ly, 0x805C889E);
        g.drawString(getFont(), pct, px + 5, ly + 1, 0xFFD8E6EE, false);
    }

    private NodeText textFor(KnowledgeGraphModel.Node node, int width) {
        String key = node.id() + ":" + (width / 8);
        return textCache.computeIfAbsent(key, k -> new NodeText(
                JournalDraw.clip(getFont(), node.title(), width),
                getFont().split(node.title(), Math.max(12, width)),
                node.kind() == KnowledgeGraphModel.Kind.PROJECT
                        ? KnowledgePresentation.t(node.completed() ? "graph.project_completed" : "graph.project_available")
                        : KnowledgePresentation.kind(node.kind().name())));
    }

    private static CTextureIcon nodeEmblem(KnowledgeGraphModel.Node node) {
        return switch (node.kind()) {
            case OBSERVATION -> node.icon().isEmpty() ? JournalIcons.EMBLEM_OBSERVATION : null;
            case IDEA -> JournalIcons.EMBLEM_IDEA;
            case RESULT -> JournalIcons.resultEmblem(node.entry() == null ? "" : node.entry().subtype());
            case PROJECT -> JournalIcons.EMBLEM_RESEARCH;
            case LINK -> JournalIcons.EMBLEM_LINK;
        };
    }

    private static int kindColor(KnowledgeGraphModel.Kind kind) {
        return switch (kind) {
            case OBSERVATION -> COL_OBS;
            case IDEA -> COL_IDEA;
            case RESULT -> COL_RESULT;
            case PROJECT -> COL_PROJ;
            case LINK -> EDGE_ACTUAL;
        };
    }

    private static void seg(GuiGraphics g, int x1, int y1, int x2, int y2, int color, boolean dashed, int thickness) {
        int left = Math.min(x1, x2), top = Math.min(y1, y2), right = Math.max(x1, x2), bottom = Math.max(y1, y2);
        if (!dashed) {
            g.fill(left, top, right + thickness, bottom + thickness, color);
            return;
        }
        if (top == bottom) {
            for (int px = left; px <= right; px += 7)
                g.fill(px, top, Math.min(right + 1, px + 4), top + thickness, color);
        } else {
            for (int py = top; py <= bottom; py += 7)
                g.fill(left, py, left + thickness, Math.min(bottom + 1, py + 4), color);
        }
    }
}
