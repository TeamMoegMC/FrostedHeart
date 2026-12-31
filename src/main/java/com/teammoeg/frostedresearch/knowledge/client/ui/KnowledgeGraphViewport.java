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
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel.Card;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel.Joint;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel.Kind;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel.Lineage;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel.Node;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel.Tie;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel.Wire;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeIcon;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 脉络图的画布：在蓝图上画出 {@link KnowledgeGraphModel} 排好的卡片和线。鼠标移到或点中一处，它的全部上游和下游亮起来，其余变暗。
 * <p>
 * 文字始终按界面的字号画，不随画布缩放，这样才清楚；画布缩小、放不下时，先收起研究的名字，再收起成果的名字，最后只剩想法的图标。
 * <p>
 * The canvas of the relations graph: draws the cards and lines a {@link KnowledgeGraphModel} has laid out on a blueprint.
 * Resting the mouse on something, or clicking it, lights up all it came from and all that came of it, and dims the rest.
 * <p>
 * Words are always drawn at the interface's own size, which keeps them crisp. As the canvas shrinks and they no longer fit,
 * the names of studies go first, then those of results, until only the ideas' icons are left.
 */
public final class KnowledgeGraphViewport extends PanZoomViewport {
    /** The canvas, which whatever is not lit fades into. */
    private static final int BLUEPRINT = 0xFF1F3543;
    private static final int LINK = 0xFFD9AE5C, TRIGGER = 0xFFA98AE8, RESEARCH = 0xFF5FB4DF, GIVEN = 0xFF9DB6C4;
    private static final int STUDY = 0xFFA9DCF3, OUTLINED = 0xFF27485B, OUTLINED_WORDS = 0xFFBFD3DE, LIT = 0xFFFFE48A;
    /** The smallest zooms at which the names of studies, and the words on cards and icons in small squares, can still be read. */
    private static final double NAMES = 0.6, WORDS = 0.46;
    /** How far what is still to come fades into the canvas: unfinished studies and the frames of what the team has not got. */
    private static final float FAINT = 0.4f;

    private final Consumer<KnowledgeKey> openKnowledge;
    private final Consumer<String> openResearch;
    private KnowledgeGraphModel model;
    /** What the mouse rests on, and what was clicked last. */
    @Nullable
    private Card hovered, pressed;
    private String selected = "", lit = "";
    private Lineage lineage;
    private String query = "";
    /** The cards that answer the search, and the nodes they show. */
    private List<Card> matches = List.of();
    private Set<String> marked = Set.of();
    private int match;
    private boolean placed, moved;
    private double drag;
    /** Words cut to their cards, for the current zoom. */
    private final Map<Card, FormattedCharSequence> words = new IdentityHashMap<>();
    private double wordsZoom;

    /**
     * @param openKnowledge shows the page of an idea, result or observation
     * @param openResearch  shows the page of a study, by its id
     */
    public KnowledgeGraphViewport(UIElement parent, Consumer<KnowledgeKey> openKnowledge, Consumer<String> openResearch) {
        super(parent, 0.08, 1.6);
        this.openKnowledge = openKnowledge;
        this.openResearch = openResearch;
    }

    /** Replaces what is drawn. What stood in the middle of the view stays there, wherever the new layout puts it. */
    public void model(KnowledgeGraphModel next) {
        if (placed && model != null) {
            Camera camera = getCamera();
            Card before = model.cards.stream().filter(card -> !card.small() && next.card(card.node().id()) != null)
                    .min(Comparator.comparingDouble(card -> Math.hypot(card.centerX() - camera.x(), card.centerY() - camera.y()))).orElse(null);
            if (before != null) {
                Card after = next.card(before.node().id());
                setCamera(new Camera(camera.x() + after.centerX() - before.centerX(), camera.y() + after.centerY() - before.centerY(), camera.zoom()));
            }
        }
        model = next;
        hovered = pressed = null;
        lit = "";
        lineage = null;
        words.clear();
        if (next.card(selected) == null) selected = "";
        search();
    }

    /**
     * Marks everything named like this, lights up the first and goes there; asked again for the same, the view stays where
     * it is. Without anything to look for, nothing is lit.
     */
    public void find(String query) {
        if (query.equals(this.query)) return;
        this.query = query;
        search();
        match = -1;
        selected = "";
        findNext();
    }

    public void findNext() {
        if (matches.isEmpty()) return;
        match = (match + 1) % matches.size();
        selected = matches.get(match).node().id();
        show(matches.get(match), Math.max(0.75, getCamera().zoom()));
    }

    private void search() {
        String needle = query.strip().toLowerCase(Locale.ROOT);
        matches = model == null || needle.isEmpty() ? List.of()
                : model.cards.stream().filter(card -> card.node().title().getString().toLowerCase(Locale.ROOT).contains(needle)).toList();
        marked = matches.stream().map(card -> card.node().id()).collect(Collectors.toSet());
    }

    /** Lights up a node, by its id in the {@link KnowledgeGraphModel}, and brings it into the middle. */
    public void select(String node) {
        Card card = model == null ? null : model.card(node);
        if (card == null) return;
        selected = node;
        show(card, getCamera().zoom());
    }

    private void show(Card card, double zoom) {
        placed = true;
        centerOn(new WorldBounds(card.centerX(), card.centerY(), card.centerX(), card.centerY()), zoom);
    }

    /** Shows the whole graph, but never larger than life. */
    public void fit() {
        if (model == null || model.cards.isEmpty()) return;
        centerOn(new WorldBounds(0, 0, model.width, model.height), Math.min(1, whole()));
    }

    /** The zoom at which the whole graph fits, clear of the legend at the bottom. */
    private double whole() {
        return Math.min((getWidth() - 24) / (double) Math.max(1, model.width), (getHeight() - 44) / (double) Math.max(1, model.height));
    }

    /**
     * The first look: all of it while that can still be read, else where the team is at work, in the middle of as much of
     * what that came from and led to as one view can hold.
     */
    private void place() {
        if (placed || getWidth() <= 0 || getHeight() <= 0) return;
        Card focus = model.focus;
        if (focus == null || whole() >= 0.75) fit();
        else {
            Lineage around = model.lineage(focus.node().id());
            double roomX = getWidth() - 24 - focus.width(), roomY = getHeight() - 44 - focus.height();
            double left = 0, right = 0, top = 0, bottom = 0;
            for (Card card : model.cards) {
                double x = card.centerX() - focus.centerX(), y = card.centerY() - focus.centerY();
                if (Math.abs(x) > roomX || Math.abs(y) > roomY || !around.contains(card.node().id())) continue;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
            }
            centerOn(new WorldBounds(focus.centerX() + left, focus.centerY() + top, focus.centerX() + right, focus.centerY() + bottom), 1);
        }
        placed = true;
    }

    public void zoom(double multiplier) {
        zoomAt(getWidth() / 2d, getHeight() / 2d, getCamera().zoom() * multiplier);
    }

    // --- the mouse -----------------------------------------------------------------------------------------------------

    private void updateHovered() {
        double mx = getMouseX(), my = getMouseY();
        boolean inside = isEnabled() && isMouseOver() && mx >= 0 && my >= 0 && mx <= getWidth() && my <= getHeight();
        // While the button is down, what was pressed stays lit until the view moves.
        hovered = isPanning() && !moved ? pressed : null;
        if (inside && !isPanning()) for (Card card : model.cards) {
            if (hidden(card)) continue;
            int[] r = rect(card);
            // Small squares keep a size that can be hit.
            int grow = card.small() ? Math.max(0, (8 - r[2]) / 2) : 0;
            if (mx >= r[0] - grow && mx < r[0] + r[2] + grow && my >= r[1] - grow && my < r[1] + r[3] + grow) {
                hovered = card;
                break;
            }
        }
        String now = hovered != null ? hovered.node().id() : selected;
        if (now.equals(lit)) return;
        lit = now;
        lineage = now.isEmpty() ? null : model.lineage(now);
    }

    /** A place on this element, as x, y, width and height. */
    private int[] rect(Card card) {
        double zoom = getCamera().zoom();
        int left = worldToScreenX(card.x(), 0, getWidth()), top = worldToScreenY(card.y(), 0, getHeight());
        int right = worldToScreenX(card.x() + card.width(), 0, getWidth()), bottom = worldToScreenY(card.y() + card.height(), 0, getHeight());
        // An idea takes over the room its studies' names no longer use.
        if (card.node().kind() == Kind.IDEA && !card.small() && zoom < WORDS)
            bottom = Math.max(bottom, top + Math.min(13, (int) Math.round(KnowledgeGraphModel.FIRST_RESULT * zoom)));
        return new int[]{left, top, Math.max(2, right - left), Math.max(2, bottom - top)};
    }

    private boolean hidden(Card card) {
        return card.node().kind() == Kind.PROJECT && !card.small() && getCamera().zoom() < NAMES;
    }

    @Override
    public boolean onMousePressed(MouseButton button) {
        if (!isMouseOver()) return false;
        pressed = button == MouseButton.LEFT ? hovered : null;
        moved = false;
        drag = 0;
        return super.onMousePressed(button);
    }

    @Override
    public boolean onMouseDragged(MouseButton button, double x, double y) {
        drag += Math.abs(x) + Math.abs(y);
        moved |= drag > 3;
        return super.onMouseDragged(button, x, y);
    }

    @Override
    public void onMouseReleased(MouseButton button) {
        boolean clicked = button == MouseButton.LEFT && isPanning() && !moved;
        super.onMouseReleased(button);
        if (!clicked) return;
        selected = pressed == null ? "" : pressed.node().id();
        if (pressed != null) open(pressed);
        pressed = null;
    }

    private void open(Card card) {
        Node node = card.node();
        Card place = model.card(node.id());
        // A small square of something that stands elsewhere leads there first.
        if (card.small() && place != null && !place.small()) show(place, getCamera().zoom());
        else if (node.opens() != null) openKnowledge.accept(node.opens());
        else if (!node.project().isEmpty()) openResearch.accept(node.project());
    }

    @Override
    public void getTooltip(TooltipBuilder tooltip) {
        if (hovered == null || isPanning()) return;
        Node node = hovered.node();
        tooltip.accept(node.title());
        if (!node.about().getString().isEmpty()) tooltip.accept(node.about().copy().withStyle(style -> style.withColor(color(node.kind()))));
        for (Component note : node.notes()) KnowledgeIcons.wrap(getFont(), note, 180).forEach(tooltip);
    }

    @Override
    public Cursor getCursor() {
        return !isPanning() && hovered != null && (hovered.node().opens() != null || !hovered.node().project().isEmpty()) ? Cursor.HAND : super.getCursor();
    }

    // --- drawing -------------------------------------------------------------------------------------------------------

    @Override
    protected void drawViewportBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        JournalIcons.BLUEPRINT.draw(g, x, y, w, h);
    }

    @Override
    protected void drawViewportContent(GuiGraphics g, int x, int y, int w, int h, Camera camera, RenderingHint hint) {
        if (model == null || model.cards.isEmpty()) {
            g.drawManaged(() -> drawGrid(g, x + 3, y + 3, w - 6, h - 6));
            Component empty = KnowledgePresentation.t("graph.empty");
            g.drawString(getFont(), empty, x + (w - getFont().width(empty)) / 2, y + h / 2 - 4, 0xFFC8DCE6, false);
            return;
        }
        place();
        updateHovered();
        double zoom = getCamera().zoom();
        if (zoom != wordsZoom) words.clear();
        wordsZoom = zoom;
        // Every line is a run of fills; together they go to the screen in one batch.
        g.drawManaged(() -> {
            drawGrid(g, x + 3, y + 3, w - 6, h - 6);
            for (int pass = 0; pass < 2; pass++) {
                boolean bright = pass == 1;
                for (Wire wire : model.wires) if (lit(wire.from(), wire.to()) == bright) drawLine(g, wire.points(), wire.tie(), wire.faint(), bright, x, y, w, h);
                for (Joint joint : model.joints)
                    if (joint.from().stream().anyMatch(from -> lit(from, joint.to())) == bright) {
                        drawLine(g, joint.points(), joint.tie(), joint.faint(), bright, x, y, w, h);
                        drawJoint(g, joint, bright, x, y);
                    }
            }
        });
        for (Card card : model.cards) {
            if (hidden(card)) continue;
            int[] r = rect(card);
            if (r[0] + r[2] < 0 || r[0] > w || r[1] + r[3] < 0 || r[1] > h) continue;
            drawCard(g, card, x + r[0], y + r[1], r[2], r[3], zoom);
        }
        drawLegend(g, x, y, w, h, zoom);
    }

    /** Without anything lit, all lines show in their own colours and none is brighter. */
    private boolean lit(String from, String to) {
        return lineage != null && lineage.contains(from, to);
    }

    private static int color(Tie tie) {
        return switch (tie) {
            case LINK -> LINK;
            case TRIGGER -> TRIGGER;
            case RESEARCH -> RESEARCH;
            case GIVEN -> GIVEN;
        };
    }

    private static int color(Kind kind) {
        return switch (kind) {
            case OBSERVATION -> KnowledgeUiTheme.KIND_OBSERVATION;
            case IDEA -> KnowledgeUiTheme.KIND_IDEA;
            case RESULT -> KnowledgeUiTheme.KIND_RESULT;
            case PROJECT -> RESEARCH;
            case EVENT -> TRIGGER;
            case GIVEN -> GIVEN;
        };
    }

    private static int mix(int color, int other, float share) {
        int mixed = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8)
            mixed = mixed << 8 | Math.round(Mth.lerp(share, color >> shift & 0xFF, other >> shift & 0xFF));
        return mixed;
    }

    private int shade(int color, boolean bright) {
        return bright ? mix(color, 0xFFFFFFFF, 0.35f) : lineage != null ? mix(color, BLUEPRINT, 0.72f) : color;
    }

    private void drawLine(GuiGraphics g, int[] points, Tie tie, boolean faint, boolean bright, int x, int y, int w, int h) {
        int color = shade(faint && !bright ? mix(color(tie), BLUEPRINT, FAINT) : color(tie), bright);
        int thick = bright || tie == Tie.RESEARCH && !faint && getCamera().zoom() >= NAMES ? 2 : 1;
        int ax = worldToScreenX(points[0], x, w), ay = worldToScreenY(points[1], y, h);
        for (int i = 2; i < points.length; i += 2) {
            int bx = worldToScreenX(points[i], x, w), by = worldToScreenY(points[i + 1], y, h);
            // Only what is in sight.
            int left = Math.max(x, Math.min(ax, bx)), right = Math.min(x + w, Math.max(ax, bx) + thick);
            int top = Math.max(y, Math.min(ay, by)), bottom = Math.min(y + h, Math.max(ay, by) + thick);
            if (left < right && top < bottom) g.fill(left, top, right, bottom, color);
            ax = bx;
            ay = by;
        }
    }

    /**
     * Links meet in a clasp and triggers in a spark; zoomed out, where only a tick would be left of the spark, in a clasp
     * too. The lines run right into it, so they stay whole at any zoom.
     */
    private void drawJoint(GuiGraphics g, Joint joint, boolean bright, int x, int y) {
        if (joint.tie() == Tie.GIVEN || joint.tie() == Tie.RESEARCH) return;
        int cx = worldToScreenX(joint.points()[0], x, getWidth()), cy = worldToScreenY(joint.points()[1], y, getHeight());
        int color = shade(color(joint.tie()), bright), reach = (int) Math.round(4 * Math.min(1, getCamera().zoom()));
        for (int row = -reach; row <= reach; row++) {
            int left = reach - Math.abs(row);
            int span = joint.tie() == Tie.LINK || reach < 3 ? left : left * left / reach;
            g.fill(cx - span, cy + row, cx + span + 1, cy + row + 1, color);
        }
    }

    private void drawCard(GuiGraphics g, Card card, int x, int y, int w, int h, double zoom) {
        Node node = card.node();
        boolean bright = lineage != null && lineage.contains(node.id()), under = card == hovered;
        if (node.kind() == Kind.PROJECT && !card.small()) {
            int color = under ? 0xFFFFFFFF : shade(node.owned() ? STUDY : mix(STUDY, BLUEPRINT, 0.4f), bright);
            g.drawString(getFont(), words(card, w), x, y + (h - 8) / 2, color, false);
            return;
        }
        int color = color(node.kind());
        boolean plain = zoom < NAMES;
        if (node.owned() && !plain) JournalIcons.PAGE_CARD.draw(g, x, y, w, h);
        else if (node.owned()) g.fill(x, y, x + w, y + h, KnowledgeUiTheme.PAPER);
        else {
            g.fill(x, y, x + w, y + h, OUTLINED);
            frame(g, x, y, w, h, mix(color, BLUEPRINT, FAINT));
        }
        if (card.small()) frame(g, x, y, w, h, color);
        else g.fill(x, y, x + Math.max(1, (int) Math.min(4, 4 * zoom)), y + h, color);
        int[] icon = icon(card, w, h);
        if (icon != null) drawIcon(g, node, x + icon[0], y + icon[1], icon[2]);
        if (!card.small() && worded(card, w)) {
            int left = icon == null ? edge() : icon[0] + Math.round(icon[2] * KnowledgeIcons.width(node.glyphs().get(0)) / 16f) + 4;
            g.drawString(getFont(), words(card, w - 4 - left), x + left, y + (h - 8) / 2, node.owned() ? KnowledgeUiTheme.INK : OUTLINED_WORDS, false);
        }
        if (under || marked.contains(node.id())) frame(g, x - 1, y - 1, w + 2, h + 2, under ? 0xFFFFF6D0 : LIT);
        if (lineage != null && !bright) {
            // Items and their badges draw well above the canvas.
            g.pose().pushPose();
            g.pose().translate(0, 0, 350);
            g.fill(x, y, x + w, y + h, 0xB8000000 | BLUEPRINT & 0xFFFFFF);
            g.pose().popPose();
        }
    }

    /** Whether a card {@code w} wide has room for its words. */
    private boolean worded(Card card, int w) {
        return getCamera().zoom() >= WORDS || card.node().kind() == Kind.IDEA && w >= 44;
    }

    /** How far from a card's left edge its contents begin. */
    private int edge() {
        return (int) Math.min(7, 7 * getCamera().zoom());
    }

    /** Where the icon of a card {@code w} by {@code h} stands: from its left, from its top, and how large; null when it has none. */
    @Nullable
    private int[] icon(Card card, int w, int h) {
        Kind kind = card.node().kind();
        if (card.small()) return getCamera().zoom() >= WORDS ? new int[]{2, 2, w - 4} : null;
        boolean worded = worded(card, w);
        int size = Math.min(worded ? h - (h > 20 ? 6 : 3) : h, 20);
        if (kind == Kind.PROJECT || size < 6 || !worded && kind != Kind.IDEA) return null;
        // Without words beside it, an idea's icon stands in the middle and as large as it can. A result's badge stands out below its icon.
        return new int[]{worded ? edge() : (w - size) / 2, (h - size) / 2 - (kind == Kind.RESULT ? 1 : 0), size};
    }

    private FormattedCharSequence words(Card card, int room) {
        return words.computeIfAbsent(card, ignored -> JournalDraw.clip(getFont(), card.text(), room));
    }

    /** The icon a node shows now: an event that can be several things shows one after another. */
    private static KnowledgeIcon glyph(Node node) {
        return node.glyphs().get((int) (System.currentTimeMillis() / 1200 % node.glyphs().size()));
    }

    private static void drawIcon(GuiGraphics g, Node node, int x, int y, int size) {
        if (node.glyphs().isEmpty()) {
            (node.kind() == Kind.GIVEN ? JournalIcons.EMBLEM_TOOLS : JournalIcons.EMBLEM_HINT).draw(g, x, y, size, size);
            return;
        }
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(size / 16f, size / 16f, 1);
        KnowledgeIcons.draw(g, 0, 0, glyph(node));
        g.pose().popPose();
    }

    private static void frame(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    private void drawGrid(GuiGraphics g, int x, int y, int w, int h) {
        double zoom = getCamera().zoom();
        double step = zoom < 0.35 ? 128 : zoom < 0.75 ? 64 : 32;
        for (double at = Math.floor(screenToWorldX(0) / step) * step; at <= screenToWorldX(w); at += step) {
            int column = worldToScreenX(at, x, getWidth());
            if (column >= x && column < x + w) g.fill(column, y, column + 1, y + h, Math.floorMod(Math.round(at / step), 2) == 0 ? 0x386694AC : 0x1D507C94);
        }
        for (double at = Math.floor(screenToWorldY(0) / step) * step; at <= screenToWorldY(h); at += step) {
            int row = worldToScreenY(at, y, getHeight());
            if (row >= y && row < y + h) g.fill(x, row, x + w, row + 1, Math.floorMod(Math.round(at / step), 2) == 0 ? 0x386694AC : 0x1D507C94);
        }
    }

    /** What the colours mean at the bottom left, and the zoom at the bottom right. */
    private void drawLegend(GuiGraphics g, int x, int y, int w, int h, double zoom) {
        int top = y + h - 17, left = x + 7;
        Kind[] kinds = {Kind.OBSERVATION, Kind.IDEA, Kind.RESULT};
        Tie[] ties = {Tie.LINK, Tie.TRIGGER, Tie.RESEARCH};
        Component[] names = {KnowledgePresentation.kind("observation"), KnowledgePresentation.kind("idea"), KnowledgePresentation.kind("result"),
                KnowledgePresentation.t("link.try"), KnowledgePresentation.t("origin.trigger"), KnowledgePresentation.t("page.research")};
        int width = 5;
        for (int i = 0; i < names.length; i++) width += (i < 3 ? 9 : 17) + getFont().width(names[i]) + 7;
        g.pose().pushPose();
        // Above the items on the cards.
        g.pose().translate(0, 0, 360);
        if (width < w - 58) {
            g.fill(left, top - 1, left + width, top + 11, 0xD014232C);
            g.fill(left, top - 1, left + width, top, 0x805C889E);
            int at = left + 5;
            for (int i = 0; i < names.length; i++) {
                if (i < 3) g.fill(at, top + 2, at + 6, top + 8, color(kinds[i]));
                else g.fill(at, top + 5, at + 14, top + (ties[i - 3] == Tie.RESEARCH ? 7 : 6), color(ties[i - 3]));
                at += i < 3 ? 9 : 17;
                g.drawString(getFont(), names[i], at, top + 1, 0xFFDDE8EE, false);
                at += getFont().width(names[i]) + 7;
            }
        }
        String percent = Math.round(zoom * 100) + "%";
        int badge = getFont().width(percent) + 10;
        int right = x + w - 7;
        g.fill(right - badge, top - 1, right, top + 11, 0xD014232C);
        g.fill(right - badge, top - 1, right, top, 0x805C889E);
        g.drawString(getFont(), percent, right - badge + 5, top + 1, 0xFFD8E6EE, false);
        g.pose().popPose();
    }
}
