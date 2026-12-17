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
    private static final int INK = 0xff392916, PAPER = 0xffead8af, ACCENT = 0xffbad3c4;

    TownItemLimitsPanel(UIElement parent, int width, int height, Supplier<TeamTown> town) {
        super(parent);
        this.town = town;
        setPos(0, 28);
        setSize(width, height);
        refreshStock();
        filter();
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
        counts.clear();
        stock.read(v -> v.getAllItems()).forEach((key, n) ->
                counts.merge(BuiltInRegistries.ITEM.getKey(key.getItem()), n, Double::sum));
    }

    private void filter() {
        var stock = holder();
        var ids = new LinkedHashSet<ResourceLocation>();
        if (stock != null) ids.addAll(stock.read(v -> v.itemLimits()).keySet());
        ids.addAll(counts.keySet());
        ids.addAll(BuiltInRegistries.ITEM.keySet());
        String q = search.toLowerCase(Locale.ROOT);
        choices.clear();
        for (var id : ids) {
            var item = BuiltInRegistries.ITEM.get(id);
            if (item != Items.AIR && (q.isEmpty() || id.toString().contains(q)
                    || item.getDescription().getString().toLowerCase(Locale.ROOT).contains(q))) choices.add(id);
        }
        offset = 0;
    }

    private int rows() { return Math.max(1, (getHeight() - 42) / 20); }
    private int split() { return Math.min(getWidth() / 2, getWidth() - 126); }
    private static String label(String key) { return Component.translatable("gui.frostedheart.limits." + key).getString(); }

    private void box(GuiGraphics g, int x, int y, int w, String text, int color) {
        g.fill(x, y, x + w, y + 18, color);
        var font = Minecraft.getInstance().font;
        g.drawString(font, font.plainSubstrByWidth(text, w - 6), x + 3, y + 5, INK, false);
    }

    @Override public void drawBackground(GuiGraphics g, int x, int y, int width, int height, RenderingHint hint) {
        int left = split(), right = width - left - 6, rx = x + left + 6;
        box(g, x, y, left, search.isEmpty() ? label("search") : search, editingAmount ? PAPER : ACCENT);
        var stock = holder();
        if (stock == null) return;
        var rules = stock.read(v -> v.itemLimits());
        for (int i = 0; i < rows() && offset + i < choices.size(); i++) {
            var id = choices.get(offset + i);
            var item = BuiltInRegistries.ITEM.get(id);
            var rule = rules.get(id);
            int top = y + 21 + i * 20;
            box(g, x + 18, top, left - 18, (rule == null ? "" : rule.destroy() ? "! " : "• ")
                    + item.getDescription().getString(), id.equals(selected) ? ACCENT : PAPER);
            g.renderItem(item.getDefaultInstance(), x, top + 1);
        }
        box(g, x, y + height - 18, left, "◀  " + Math.min(offset + 1, choices.size()) + " / " + choices.size() + "  ▶", PAPER);
        if (selected == null) {
            box(g, rx, y, right, label("select"), PAPER);
            return;
        }
        var rule = rules.get(selected);
        box(g, rx, y, right, BuiltInRegistries.ITEM.get(selected).getDescription().getString(), ACCENT);
        box(g, rx, y + 20, right, label("stock") + " " + counts.getOrDefault(selected, 0d).longValue()
                + " / " + (rule == null ? "∞" : rule.maximum()), PAPER);
        box(g, rx, y + 42, right, label("maximum") + " " + amount + (editingAmount ? "_" : ""), editingAmount ? ACCENT : PAPER);
        box(g, rx, y + 64, right, label(destroy ? "destroy" : "reject"), destroy ? 0xffffa080 : PAPER);
        box(g, rx, y + 86, right, label("save"), amount.isEmpty() ? 0xffaaa28e : ACCENT);
        box(g, rx, y + 108, right, label("clear"), PAPER);
        if (destroy) box(g, rx, y + 130, right, label("warning"), 0xffffa080);
    }

    private void scroll(int step) {
        offset = Math.max(0, Math.min(offset + step, choices.size() - rows()));
    }

    @Override public boolean onMouseScrolled(double delta) {
        if (!isMouseOver()) return false;
        scroll(delta > 0 ? -3 : 3);
        return true;
    }

    @Override public boolean onMousePressed(MouseButton button) {
        if (!isMouseOver() || button != MouseButton.LEFT || holder() == null) return false;
        int x = (int) getMouseX(), y = (int) getMouseY();
        if (x < split()) {
            if (y < 19) { editingAmount = false; replace = true; }
            else if (y >= getHeight() - 18) scroll(x < split() / 2 ? -rows() : rows());
            else if (y >= 21 && (y - 21) / 20 < rows()) {
                int index = offset + (y - 21) / 20;
                if (index >= choices.size()) return true;
                selected = choices.get(index);
                var rule = holder().read(v -> v.itemLimits()).get(selected);
                amount = rule == null ? "" : Integer.toString(rule.maximum());
                destroy = rule != null && rule.destroy();
                editingAmount = replace = true;
            }
        } else if (selected != null && x >= split() + 6) {
            if (y >= 42 && y < 60) editingAmount = replace = true;
            if (y >= 64 && y < 82) destroy = !destroy;
            if (y >= 86 && y < 104 && !amount.isEmpty())
                FHNetwork.INSTANCE.sendToServer(new TownItemLimitPacket(selected, Integer.parseInt(amount), destroy));
            if (y >= 108 && y < 126) {
                FHNetwork.INSTANCE.sendToServer(new TownItemLimitPacket(selected, -1, false));
                amount = "";
                destroy = false;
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
        if (editingAmount) amount = amount.substring(0, Math.max(0, amount.length() - 1));
        else {
            search = search.substring(0, Math.max(0, search.length() - 1));
            filter();
        }
        replace = false;
        return true;
    }
}
