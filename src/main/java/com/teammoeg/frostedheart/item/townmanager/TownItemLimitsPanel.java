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

package com.teammoeg.frostedheart.item.townmanager;

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.chorda.client.ui.VirtualItemRenderer;
import com.teammoeg.frostedheart.content.town.client.board.BoardDraw;
import com.teammoeg.frostedheart.content.town.client.board.NoticeBoardIcons;
import com.teammoeg.frostedheart.content.town.client.board.NoticeBoardTheme;
import com.teammoeg.frostedheart.content.town.ui.TownFormat;

import static com.teammoeg.frostedheart.content.town.client.board.NoticeBoardTheme.*;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.client.cui.base.UILayer;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.network.TownItemLimitPacket;
import com.teammoeg.frostedheart.content.town.resource.TeamTownResourceHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import java.util.*;
import java.util.function.Supplier;
import org.lwjgl.glfw.GLFW;

final class TownItemLimitsPanel extends UILayer {
    private final Supplier<TeamTown> town;
    private final Map<ResourceLocation, Double> counts = new HashMap<>();
    private final List<ResourceLocation> choices = new ArrayList<>();
    private ResourceLocation selected;
    private String search = "", amount = "";
    private boolean destroy, editingAmount, replace;
    private int offset, ticks;
    TownItemLimitsPanel(UIElement parent, int width, int height, Supplier<TeamTown> town) {
        super(parent);
        this.town = town;
        setPos(0, 28);
        setSize(width, height);
        refreshStock();
        if (!choices.isEmpty()) select(choices.get(0));
    }

    @Override public void addUIElements() {}
    @Override public void alignWidgets() {}
    @Override public void tick() {
        super.tick();
        if (++ticks % 20 == 0) refreshStock();
    }

    private TeamTownResourceHolder holder() {
        var current = town.get();
        return current == null ? null : current.getResourceHolder();
    }

    private void refreshStock() {
        var stock = holder();
        if (stock == null) return;
        var updated = new HashMap<ResourceLocation, Double>();
        stock.getAllItems().forEach((key, n) ->
                updated.merge(BuiltInRegistries.ITEM.getKey(key.getItem()), n, Double::sum));
        boolean ruleChange = !rules.equals(stock.itemLimits());
        if (ticks > 0 && !ruleChange && counts.equals(updated)) return;
        counts.clear();
        counts.putAll(updated);
        if (selected != null && rules.containsKey(selected) && !stock.itemLimits().containsKey(selected))
            clearLimit();
        rules = stock.itemLimits();
        if (ticks == 0 || ruleChange && limitedOnly) filter();
        else if (!byName) sortChoices();
    }

    private static final int EDIT_HEIGHT = 150, GRID_TOP = 40;
    private static final NoticeBoardTheme THEME = NoticeBoardTheme.INSTANCE;
    private boolean limitedOnly, byName;
    private Map<ResourceLocation, TeamTownResourceHolder.ItemLimit> rules = Map.of();

    private int editorWidth() { return Math.min(176, getWidth() - 112); }
    private int gridX() { return editorWidth() + 12; }
    private int columns() { return (getWidth() - gridX() - 6) / 18; }
    private int rows() { return (getHeight() - GRID_TOP - 17) / 18; }
    private int pageSize() { return rows() * columns(); }
    private double stock(ResourceLocation id) { return counts.getOrDefault(id, 0d); }
    private static String precise(double n) {
        return java.math.BigDecimal.valueOf(n).setScale(4, java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString();
    }

    private static Component label(String key) {
        return Component.translatable("gui.frostedheart.limits." + key);
    }

    private void clearLimit() {
        amount = "";
        destroy = false;
    }

    private void select(ResourceLocation id) {
        selected = id;
        var rule = rules.get(id);
        amount = rule == null ? "" : Integer.toString(rule.maximum());
        destroy = rule != null && rule.destroy();
        editingAmount = replace = true;
    }

    private void filter() {
        String q = search.toLowerCase(Locale.ROOT);
        choices.clear();
        var ids = limitedOnly ? rules.keySet() : BuiltInRegistries.ITEM.keySet();
        for (var id : ids) {
            var item = BuiltInRegistries.ITEM.get(id);
            if (item != Items.AIR && (q.isEmpty() || id.toString().contains(q)
                    || item.getDescription().getString().toLowerCase(Locale.ROOT).contains(q))) choices.add(id);
        }
        sortChoices();
        offset = 0;
    }

    private void sortChoices() {
        if (byName) choices.sort(Comparator.comparing(id -> BuiltInRegistries.ITEM.get(id).getDescription().getString()));
        else choices.sort(Comparator.comparingDouble(this::stock).reversed()
                .thenComparing(id -> !rules.containsKey(id)).thenComparing(ResourceLocation::toString));
    }

    private void scroll(int lines) {
        int lastRow = (choices.size() + columns() - 1) / columns() - rows();
        offset = Math.max(0, Math.min(offset / columns() + lines, lastRow)) * columns();
    }

    private ResourceLocation hovered() {
        int x = (int) getMouseX() - gridX(), y = (int) getMouseY() - GRID_TOP;
        if (x < 0 || y < 0 || x >= columns() * 18 || y >= rows() * 18) return null;
        int i = offset + y / 18 * columns() + x / 18;
        return i < choices.size() ? choices.get(i) : null;
    }

    @Override public void getTooltip(TooltipBuilder tooltip) {
        var id = hovered();
        if (id == null) return;
        tooltip.accept(BuiltInRegistries.ITEM.get(id).getDescription());
        var rule = rules.get(id);
        tooltip.accept(label("stock").copy().append(" " + precise(stock(id)) + " / " + (rule == null ? "∞" : rule.maximum())));
        if (rule != null) tooltip.accept(label(rule.destroy() ? "destroy" : "reject"));
    }

    @Override public void drawBackground(GuiGraphics g, int x, int y, int width, int height, RenderingHint hint) {
        int w = editorWidth();
        THEME.drawPanel(g, x, y, w, EDIT_HEIGHT);
        NoticeBoardIcons.PIN_BRASS.draw(g, x + w / 2 - 4, y - 2, 8, 8);
        if (selected == null) BoardDraw.wrapped(g, label("select"), x + 8, y + 12, w - 16, INK, 3);
        else drawEditor(g, x + 7, y, w - 14);
        BoardDraw.helpNote(g, label("legend"), List.of(label("colors"), label("reset_tip")),
                x, y + EDIT_HEIGHT + 8, w, height - EDIT_HEIGHT - 8);
        THEME.drawPanel(g, x + w + 6, y, width - w - 6, height);
        drawGrid(g, x + gridX(), y, width - gridX() - 6, height);
    }

    private void drawEditor(GuiGraphics g, int x, int y, int w) {
        var item = BuiltInRegistries.ITEM.get(selected);
        double count = stock(selected);
        int max = amount.isEmpty() ? -1 : Integer.parseInt(amount);
        g.renderItem(item.getDefaultInstance(), x, y + 9);
        BoardDraw.text(g, item.getDescription(), x + 21, y + 7, w - 21, INK);
        BoardDraw.textRight(g, label("stock").copy().append(" " + precise(count)), x + w, y + 20, INK);
        BoardDraw.text(g, label("maximum"), x, y + 39, w - 68, INK);
        THEME.drawTextboxBackground(g, x + w - 68, y + 34, 68, 16, editingAmount);
        BoardDraw.textRight(g, Component.literal(max < 0 ? "∞" : amount), x + w - 3, y + 39, INK);
        double ratio = max < 0 ? 0 : max == 0 ? 1 : Math.min(1, count / max);
        String left = max < 0 ? "∞" : TownFormat.count((long) Math.max(0, max - count));
        BoardDraw.text(g, label("remaining").copy().append(" " + left), x, y + 56, w - 24, INK);
        BoardDraw.textRight(g, Component.literal((int) (ratio * 100) + "%"), x + w, y + 56, INK);
        g.fill(x, y + 68, x + w, y + 73, 0xffd8d5c9);
        g.fill(x, y + 68, x + (int) (w * ratio), y + 73, max >= 0 && count > max ? RED : GREEN_FILL);
        BoardDraw.text(g, label("destroy"), x, y + 82, w - 33, max < 0 ? FAINT : INK);
        int sx = x + w - 30;
        g.fill(sx, y + 79, sx + 30, y + 94, max < 0 ? FAINT : destroy ? RED : MUTED);
        int knob = sx + (destroy ? 17 : 2);
        g.fill(knob, y + 81, knob + 11, y + 92, 0xfffaf7ea);
        BoardDraw.textCentered(g, label(destroy ? "on" : "off"), sx + (destroy ? 9 : 21), y + 83, 0xffffffff);
        BoardDraw.wrapped(g, label(max < 0 ? "reset_tip" : destroy ? "warning" : "reject"), x, y + 99, w, destroy ? RED : MUTED, 2);
        int bw = w / 2 - 2;
        boolean canSave = max >= 0 || rules.containsKey(selected);
        THEME.drawButton(g, x, y + 126, bw, 17, false, canSave);
        THEME.drawButton(g, x + w - bw, y + 126, bw, 17, false, true);
        BoardDraw.textCentered(g, label("save"), x + bw / 2, y + 131, canSave ? GREEN : FAINT);
        BoardDraw.textCentered(g, label("clear"), x + w - bw / 2, y + 131, INK);
    }
    private void drawGrid(GuiGraphics g, int x, int y, int w, int h) {
        THEME.drawTextboxBackground(g, x, y + 4, w, 15, !editingAmount);
        BoardDraw.text(g, search.isEmpty() ? label("search") : Component.literal(search), x + 3, y + 8, w - 6, INK);
        BoardDraw.text(g, Component.literal(limitedOnly ? "[x] " : "[ ] ").append(label("only")), x, y + 25, w - 34, INK);
        BoardDraw.textRight(g, label(byName ? "name" : "quantity"), x + w, y + 25, INK);
        var hover = hovered();
        for (int i = 0; i < pageSize() && offset + i < choices.size(); i++) {
            int sx = x + i % columns() * 18 + 1, sy = y + GRID_TOP + i / columns() * 18 + 1;
            var id = choices.get(offset + i);
            THEME.drawSlot(g, sx, sy, 16, 16);
            if (id.equals(selected)) g.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xff86b7a9);
            else if (id.equals(hover)) g.fill(sx, sy, sx + 16, sy + 16, 0x88ffffff);
            VirtualItemRenderer.drawItem(g, BoardDraw.font(), BuiltInRegistries.ITEM.get(id).getDefaultInstance(), sx, sy);
            double n = stock(id);
            if (n > 0) {
                String text = n < 1 ? "<1" : TownFormat.count((long) n);
                VirtualItemRenderer.drawCount(g, BoardDraw.font(), Component.literal(text).getVisualOrderText(),
                        sx + 17, sy + 9 + BoardDraw.font().lineHeight, 200);
            }
            var rule = rules.get(id);
            if (rule != null) {
                int color = n > rule.maximum() ? RED : n == rule.maximum() ? AMBER : GREEN;
                g.pose().pushPose();
                g.pose().translate(0, 0, 210);
                g.fill(sx, sy, sx + 4, sy + 4, color);
                g.pose().popPose();
            }
        }
        g.flush();
        String page = choices.isEmpty() ? "0" : (offset + 1) + "-" + Math.min(offset + pageSize(), choices.size());
        BoardDraw.textCentered(g, Component.literal("◀ " + page + " / " + choices.size() + " ▶"), x + w / 2, y + h - 13, INK);
    }

    @Override public boolean onMouseScrolled(double delta) {
        if (!isMouseOver() || getMouseX() < gridX()) return false;
        scroll(delta > 0 ? -1 : 1);
        return true;
    }

    @Override public boolean onMousePressed(MouseButton button) {
        if (!isMouseOver() || button != MouseButton.LEFT || holder() == null) return false;
        int x = (int) getMouseX(), y = (int) getMouseY(), w = editorWidth();
        if (x >= gridX()) {
            if (y < 20) {
                editingAmount = false;
                replace = true;
            } else if (y < GRID_TOP) {
                if (x >= getWidth() - 40) byName = !byName;
                else limitedOnly = !limitedOnly;
                filter();
            } else if (y >= getHeight() - 17) {
                scroll(x < (gridX() + getWidth()) / 2 ? -rows() : rows());
            } else {
                var id = hovered();
                if (id != null) select(id);
            }
        } else if (selected != null && x >= 7 && x < w - 7) {
            if (y >= 34 && y < 50) editingAmount = replace = true;
            if (y >= 79 && y < 94 && !amount.isEmpty()) destroy = !destroy;
            if (y >= 126 && y < 143) {
                boolean reset = x >= w / 2 + 2;
                if (reset) clearLimit();
                if (reset || x < w / 2 - 2 && (!amount.isEmpty() || rules.containsKey(selected))) {
                    int maximum = amount.isEmpty() ? -1 : Integer.parseInt(amount);
                    FHNetwork.INSTANCE.sendToServer(new TownItemLimitPacket(selected, maximum, destroy));
                }
            }
        }
        return true;
    }

    @Override public boolean onIMEInput(char c, int modifier) {
        if (editingAmount) {
            if (c < '0' || c > '9') return false;
            String next = (replace ? "" : amount) + c;
            if (next.length() <= 10 && Long.parseLong(next) <= Integer.MAX_VALUE) amount = next;
        } else {
            if (Character.isISOControl(c) || search.length() >= 80) return false;
            search = (replace ? "" : search) + c;
            filter();
        }
        replace = false;
        return true;
    }

    @Override public boolean onKeyPressed(int key, int scan, int mods) {
        if (key != GLFW.GLFW_KEY_BACKSPACE) return super.onKeyPressed(key, scan, mods);
        if (editingAmount) {
            if (amount.length() <= 1) clearLimit();
            else amount = amount.substring(0, amount.length() - 1);
        } else {
            search = search.substring(0, Math.max(0, search.length() - 1));
            filter();
        }
        replace = false;
        return true;
    }
}
