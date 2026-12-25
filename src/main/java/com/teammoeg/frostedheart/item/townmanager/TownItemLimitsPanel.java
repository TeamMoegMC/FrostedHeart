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

import com.teammoeg.chorda.client.cui.widgets.ToggleSwitch;
import com.teammoeg.chorda.client.CInputHelper;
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
import com.teammoeg.chorda.client.cui.base.Verifier;
import com.teammoeg.chorda.client.cui.editor.Editors;
import com.teammoeg.chorda.client.cui.theme.Coloring;
import com.teammoeg.chorda.client.cui.widgets.TextBox;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.network.TownItemLimitPacket;
import com.teammoeg.frostedheart.content.town.resource.TeamTownResourceHolder;
import com.teammoeg.frostedheart.content.town.resource.TeamTownResourceHolder.ItemLimit;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import java.util.*;
import java.util.function.Supplier;

/** Edits warehouse rules by item ID, aggregating all stocked NBT variants into one cell. */
final class TownItemLimitsPanel extends UILayer {
    private final Supplier<TeamTown> town;
    private final Map<ResourceLocation, Double> counts = new HashMap<>();
    private final List<ResourceLocation> choices = new ArrayList<>();
    private ResourceLocation selected;
    private enum Action { SAVE, DELETE }
    private Action pressed;
    /** Keep newly picked items visible until the server echoes their rules. */
    private final Set<ResourceLocation> pendingAdds = new HashSet<>();
    private final TextBox amount = new TextBox(this) {
        @Override public void onTextChanged() {
            if (getText().isEmpty()) destroy = false;
        }
    };
    private final TextBox search = new TextBox(this) {
        @Override public void onTextChanged() {
            if (getText().equals(query)) return;
            query = getText();
            offset = 0;
            filter();
        }
    };
    private String query = "";
    private boolean destroy;
    private final ToggleSwitch destroySwitch = new ToggleSwitch(this, () -> destroy, value -> destroy = value) {
        @Override public boolean isEnabled() {
            return super.isEnabled() && selected != null && holder() != null && amount.isTextValid() && maximum() >= 0;
        }
    };
    private int offset, ticks;
    TownItemLimitsPanel(UIElement parent, int width, int height, Supplier<TeamTown> town) {
        super(parent);
        this.town = town;
        setPos(0, 28);
        setSize(width, height);
        amount.ghostText = "∞";
        amount.showGhostWhenFocused = true;
        amount.textColor = search.textColor = Coloring.argb(INK);
        amount.errorColor = Coloring.argb(RED);
        amount.setFilter(Verifier.successOrComponent(value -> value.isEmpty()
                || value.length() <= 10 && value.chars().allMatch(c -> c >= '0' && c <= '9')
                && Long.parseLong(value) <= Integer.MAX_VALUE, () -> label("invalid")));
        search.ghostText = label("search").getString();
        search.setMaxLength(80);
    }

    @Override public void addUIElements() {
        add(amount);
        add(destroySwitch);
        add(search);
    }

    @Override public void alignWidgets() {
        pressed = null;
        destroySwitch.setPos(editorWidth() - 31, 80);
        amount.setPosAndSize(editorWidth() - 75, 34, 68, 16);
        search.setPosAndSize(gridX(), 4, addX() - gridX() - 3, 16);
        refreshStock();
        destroySwitch.setVisible(selected != null);
        amount.setVisible(selected != null);
        scroll(0);
    }

    @Override public void tick() {
        super.tick();
        var stock = holder();
        if (++ticks % 20 == 0 || stock != null && rules != stock.itemLimits()) refreshStock();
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
        var previous = rules;
        rules = stock.itemLimits();
        if (previous == rules && counts.equals(updated)) return;
        counts.clear();
        counts.putAll(updated);
        pendingAdds.removeAll(rules.keySet());
        filter();
        if (selected == null || !configured(selected) && (limitedOnly || !counts.containsKey(selected))) {
            select(choices.isEmpty() ? null : choices.get(offset), false);
        } else if (!Objects.equals(previous.get(selected), rules.get(selected))
                && (!amount.isFocused() || !configured(selected))) {
            select(selected, false);
        }
    }

    private static final int EDIT_HEIGHT = 150, GRID_TOP = 40;
    private static final NoticeBoardTheme THEME = NoticeBoardTheme.INSTANCE;
    private boolean limitedOnly, byName;
    private Map<ResourceLocation, ItemLimit> rules = Map.of();

    private int editorWidth() { return Math.min(176, getWidth() - 112); }
    private int gridX() { return editorWidth() + 12; }
    private int addX() { return getWidth() - 6 - (getWidth() - gridX() < 140 ? 20 : 52); }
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

    private boolean configured(ResourceLocation id) {
        return rules.containsKey(id) || pendingAdds.contains(id);
    }

    private void select(ResourceLocation id, boolean focus) {
        pressed = null;
        selected = id;
        destroySwitch.setVisible(selected != null);
        amount.setVisible(id != null);
        if (id == null) {
            amount.setFocused(false);
            return;
        }
        var rule = rules.get(id);
        amount.setText(rule == null || rule.maximum() == ItemLimit.UNLIMITED ? "" : Integer.toString(rule.maximum()));
        destroy = rule != null && rule.destroy();
        if (focus) {
            amount.setFocused(true);
            amount.selectAll();
        }
    }

    private void pickItem() {
        Editors.EDITOR_SIMPLE_ITEM.open(this, label("add"), null, stack -> {
            if (stack.isEmpty()) return;
            refreshStock();
            var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (!configured(id)) {
                pendingAdds.add(id);
                FHNetwork.INSTANCE.sendToServer(new TownItemLimitPacket(id, TownItemLimitPacket.ADD_IF_ABSENT, false));
            }
            if (query.isEmpty()) filter();
            else search.setText("");
            select(id, true);
            int index = choices.indexOf(id);
            if (index < offset || index >= offset + pageSize()) scroll(index / columns() - offset / columns());
        });
    }

    private void filter() {
        String q = query.toLowerCase(Locale.ROOT);
        choices.clear();
        var ids = new HashSet<>(rules.keySet());
        if (!limitedOnly) ids.addAll(counts.keySet());
        ids.addAll(pendingAdds);
        for (var id : ids) {
            var item = BuiltInRegistries.ITEM.get(id);
            if (item != Items.AIR && (q.isEmpty() || id.toString().contains(q)
                    || item.getDescription().getString().toLowerCase(Locale.ROOT).contains(q))) choices.add(id);
        }
        sortChoices();
        scroll(0);
    }

    private void sortChoices() {
        if (byName) choices.sort(Comparator.comparing(id -> BuiltInRegistries.ITEM.get(id).getDescription().getString()));
        else choices.sort(Comparator.comparingDouble(this::stock).reversed()
                .thenComparing(id -> !configured(id)).thenComparing(ResourceLocation::toString));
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

    private boolean overAdd() {
        return isMouseOver() && getMouseX() >= addX() && getMouseX() < getWidth() - 6
                && getMouseY() >= 4 && getMouseY() < 20;
    }

    @Override public void getTooltip(TooltipBuilder tooltip) {
        super.getTooltip(tooltip);
        if (overAdd()) tooltip.accept(label("add"));
        var id = hovered();
        if (id == null) return;
        tooltip.accept(BuiltInRegistries.ITEM.get(id).getDescription());
        var rule = rules.get(id);
        boolean finite = rule != null && rule.maximum() != ItemLimit.UNLIMITED;
        tooltip.accept(label("stock").copy().append(" " + precise(stock(id)) + " / " + (finite ? rule.maximum() : "∞")));
        if (finite && rule.destroy()) tooltip.accept(label("destroy_tip").copy().withStyle(ChatFormatting.RED));
    }

    @Override public void drawBackground(GuiGraphics g, int x, int y, int width, int height, RenderingHint hint) {
        int w = editorWidth();
        THEME.drawPanel(g, x, y, w, EDIT_HEIGHT);
        NoticeBoardIcons.PIN_BRASS.draw(g, x + w / 2 - 4, y - 2, 8, 8);
        if (selected == null) BoardDraw.wrapped(g, label("select"), x + 8, y + 12, w - 16, INK, 3);
        else drawEditor(g, x + 7, y, w - 14);
        BoardDraw.helpNote(g, label("legend"), List.of(label("colors"), label("delete_tip")),
                x, y + EDIT_HEIGHT + 8, w, height - EDIT_HEIGHT - 8);
        THEME.drawPanel(g, x + w + 6, y, width - w - 6, height);
        drawGrid(g, x + gridX(), y, width - gridX() - 6, height);
    }

    private int maximum() {
        String value = amount.getLastValidText();
        return value.isEmpty() ? ItemLimit.UNLIMITED : Integer.parseInt(value);
    }

    private int actionWidth() { return (editorWidth() - 18) / 2; }

    /** Use the same bounds for highlighting, pressing and releasing the two paper buttons. */
    private Action hoveredAction() {
        if (selected == null || !isMouseOver() || getMouseY() < 126 || getMouseY() >= 143) return null;
        double x = getMouseX();
        if (x >= 7 && x < 7 + actionWidth() && amount.isTextValid()) return Action.SAVE;
        int right = editorWidth() - 7;
        if (x >= right - actionWidth() && x < right && configured(selected)) return Action.DELETE;
        return null;
    }

    private void drawEditor(GuiGraphics g, int x, int y, int w) {
        var item = BuiltInRegistries.ITEM.get(selected);
        double count = stock(selected);
        int max = maximum();
        g.renderItem(item.getDefaultInstance(), x, y + 9);
        BoardDraw.text(g, item.getDescription(), x + 21, y + 7, w - 21, INK);
        BoardDraw.textRight(g, label("stock").copy().append(" " + precise(count)), x + w, y + 20, INK);
        BoardDraw.text(g, label("maximum"), x, y + 39, w - 68, INK);
        double ratio = max < 0 ? 0 : max == 0 ? 1 : Math.min(1, count / max);
        String left = max < 0 ? "∞" : TownFormat.count((long) Math.max(0, max - count));
        BoardDraw.text(g, label("remaining").copy().append(" " + left), x, y + 56, w - 24, INK);
        BoardDraw.textRight(g, Component.literal((int) (ratio * 100) + "%"), x + w, y + 56, INK);
        g.fill(x, y + 68, x + w, y + 73, 0xffd8d5c9);
        g.fill(x, y + 68, x + (int) (w * ratio), y + 73, max >= 0 && count > max ? RED : GREEN_FILL);
        BoardDraw.text(g, label("destroy"), x, y + 82, w - 33, max < 0 ? FAINT : INK);
        boolean canSave = amount.isTextValid();
        boolean canDelete = configured(selected);
        BoardDraw.wrapped(g, label(!canSave ? "invalid" : destroy ? "warning" : "reject"),
                x, y + 99, w, !canSave || destroy ? RED : MUTED, 2);
        int bw = actionWidth();
        Action hover = hoveredAction();
        boolean saveDown = hover == Action.SAVE && pressed == hover;
        boolean deleteDown = hover == Action.DELETE && pressed == hover;
        THEME.drawButton(g, x, y + 126, bw, 17, hover == Action.SAVE, canSave && !saveDown);
        THEME.drawButton(g, x + w - bw, y + 126, bw, 17, hover == Action.DELETE, canDelete && !deleteDown);
        BoardDraw.textCentered(g, label("save"), x + bw / 2, y + (saveDown ? 132 : 131), canSave ? GREEN : FAINT);
        BoardDraw.textCentered(g, label("delete"), x + w - bw / 2, y + (deleteDown ? 132 : 131), canDelete ? RED : FAINT);
    }
    private void drawGrid(GuiGraphics g, int x, int y, int w, int h) {
        int buttonWidth = getWidth() - 6 - addX();
        THEME.drawButton(g, x + w - buttonWidth, y + 4, buttonWidth, 16, overAdd(), true);
        BoardDraw.textCentered(g, buttonWidth == 20 ? Component.literal("+") : label("add"),
                x + w - buttonWidth / 2, y + 8, INK);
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
            if (configured(id)) {
                int color = rule == null || rule.maximum() == ItemLimit.UNLIMITED ? MUTED
                        : n > rule.maximum() ? RED : n == rule.maximum() ? AMBER : GREEN;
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
        if (super.onMousePressed(button)) return true;
        if (!isMouseOver() || button != MouseButton.LEFT || holder() == null) return false;
        int x = (int) getMouseX(), y = (int) getMouseY(), w = editorWidth();
        if (x >= gridX()) {
            if (overAdd()) pickItem();
            else if (y >= 20 && y < GRID_TOP) {
                if (x >= getWidth() - 40) byName = !byName;
                else limitedOnly = !limitedOnly;
                offset = 0;
                filter();
            } else if (y >= getHeight() - 17) {
                scroll(x < (gridX() + getWidth()) / 2 ? -rows() : rows());
            } else {
                var id = hovered();
                if (id != null) select(id, true);
            }
        } else if (selected != null && x >= 7 && x < w - 7) {
            if (y >= 79 && y < 94) destroySwitch.onClicked(button);
            pressed = hoveredAction();
        }
        return true;
    }

    @Override public void onMouseReleased(MouseButton button) {
        super.onMouseReleased(button);
        if (button != MouseButton.LEFT || pressed == null) return;
        Action action = pressed;
        pressed = null;
        if (action != hoveredAction() || holder() == null) return;
        CInputHelper.playClickSound();
        if (action == Action.DELETE) {
            pendingAdds.remove(selected);
            FHNetwork.INSTANCE.sendToServer(new TownItemLimitPacket(selected, TeamTownResourceHolder.DELETE_LIMIT, false));
        } else {
            FHNetwork.INSTANCE.sendToServer(new TownItemLimitPacket(selected, maximum(), destroy));
        }
    }
}
