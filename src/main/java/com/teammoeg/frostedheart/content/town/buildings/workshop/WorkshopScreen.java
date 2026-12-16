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

package com.teammoeg.frostedheart.content.town.buildings.workshop;

import java.util.*;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.chorda.client.cui.widgets.TextButton;
import com.teammoeg.frostedheart.content.town.client.board.*;
import com.teammoeg.frostedheart.content.town.ui.view.BoardView.*;
import com.teammoeg.chorda.client.icon.CIcons;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.content.town.pattern.PatternData;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;

/** Input and output limits are saved as they change for the selected installation. */
public class WorkshopScreen extends NoticeBoardBuildingScreen<WorkshopMenu> {
    private static final int MAX_ROWS = 8;
    private int lanes = 1, visibleRows = 3, rowTop, rowHeight, editorX, columnWidth;
    private final Column inputs = new Column(), outputs = new Column();
    private TextButton toggle;
    private int selected = -1;
    private long revision, acknowledged;
    private int[] minimums, maximums;
    private boolean enabled, present, configuring;
    private List<WorkshopRecipe.StackGroup> ingredients = List.of(), products = List.of();
    private Component patternType = Component.empty();
    private boolean wide() { return contentWidth() >= 356; }

    @Override protected int boardHeight(int available) { return 234; }
    private Column dragging;
    private int hoverSlot = -1;
    private long selectAt;

    private void updateHoveredPattern() {
        int next = -1;
        if (configuring && dragging == null && menu.getCarried().isEmpty() && isMouseOver()) {
            for (int i = 0; i < menu.patternSlots(); i++) {
                var slot = menu.getSlot(i);
                if (slot.hasItem() && getMouseX() >= slot.x && getMouseX() < slot.x + 16
                        && getMouseY() >= slot.y && getMouseY() < slot.y + 24) {
                    next = i;
                    break;
                }
            }
        }
        long now = net.minecraft.Util.getMillis();
        if (next != hoverSlot) {
            hoverSlot = next;
            selectAt = now + 150;
        } else if (next >= 0 && now >= selectAt) {
            selectAt = Long.MAX_VALUE;
            if (next != menu.selected()) menu.select(next);
        }
    }

    private final class Column {
        int x;
        final WorkshopLimitBox[] boxes = new WorkshopLimitBox[MAX_ROWS * 2];
        final List<Integer> indices = new ArrayList<>();
        List<ItemStack> stacks = List.of();
        String[] draft = new String[0];
        int offset;


        int cellWidth() { return (columnWidth - 10) / lanes; }
        int first() { return offset * lanes; }
        int capacity() { return visibleRows * lanes; }

        void create(int left) {
            x = left;
            for (int i = 0; i < capacity(); i++) {
                final int cell = i;
                boxes[i] = new WorkshopLimitBox(WorkshopScreen.this) {
                    @Override public void onTextChanged() {
                        super.onTextChanged();
                        int row = first() + cell;
                        if (!isVisible() || row >= indices.size()) return;
                        parseLimit(getText()).ifPresent(value -> edit(Column.this, indices.get(row), value));
                    }
                };
                boxes[i].setPosAndSize(x + (i % lanes) * cellWidth() + 26, rowTop + 18 * (i / lanes), cellWidth() - 31, 16);
                add(boxes[i]);
            }
        }
        void load(List<ItemStack> items, int[] values) {
            stacks = items;
            indices.clear();
            draft = new String[items.size()];
            for (int i = 0; i < items.size(); i++) {
                draft[i] = WorkshopLimit.format(values[i]);
                if (!items.get(i).isEmpty()) indices.add(i);
            }
            offset = 0;
            showRows();
        }
        void capture() {
            for (int i = 0; i < capacity() && first() + i < indices.size(); i++)
                draft[indices.get(first() + i)] = boxes[i].getText();
        }
        void showRows() {
            offset = Math.min(offset, max());
            for (int i = 0; i < capacity(); i++) {
                boxes[i].setFocused(false);
                boxes[i].setVisible(configuring && first() + i < indices.size());
                if (first() + i < indices.size()) boxes[i].setText(draft[indices.get(first() + i)], false);
            }
        }
        int max() { return Math.max(0, (indices.size() + lanes - 1) / lanes - visibleRows); }
        int thumb() { return max() == 0 ? rowHeight : Math.max(9, rowHeight * visibleRows / (visibleRows + max())); }
        void scroll(int next) {
            next = Math.max(0, Math.min(max(), next));
            if (next == offset) return;
            capture();
            offset = next;
            showRows();
        }
        void seek() {
            scroll((int)Math.round((getMouseY() - rowTop - thumb() / 2.0) * max() / (rowHeight - thumb())));
        }
        void draw(GuiGraphics g, int left, int top) {
            int px = left + x, py = top + rowTop;
            g.drawString(getFont(), t(this == inputs ? "inputs" : "outputs"), px, py - 11, NoticeBoardTheme.INK, false);
            if (max() > 0) {
                g.fill(px + columnWidth - 13, py, px + columnWidth - 7, py + rowHeight, 0x55221100);
                int y = py + offset * (rowHeight - thumb()) / max();
                g.fill(px + columnWidth - 13, y, px + columnWidth - 7, y + thumb(), NoticeBoardTheme.INK);
                g.fill(px + columnWidth - 12, y + 1, px + columnWidth - 8, y + thumb() - 1, NoticeBoardTheme.AMBER);
            }
            for (int i = 0; i < capacity() && first() + i < indices.size(); i++) {
                ItemStack stack = stacks.get(indices.get(first() + i));
                int y = py + (i / lanes) * 18;
                px = left + x + (i % lanes) * cellWidth();
                g.renderItem(stack, px, y);
                g.renderItemDecorations(getFont(), stack, px, y);
                g.drawString(getFont(), this == inputs ? "≥" : "≤", px + 17, y + 4, NoticeBoardTheme.INK, false);
            }
        }
    }
    public WorkshopScreen(WorkshopMenu menu) {
        super(menu);
    }
    private static Component t(String key, Object... args) { return Component.translatable("workshop.frostedheart." + key, args); }
    private static final CIcons.CTextureIcon POWER_ON = powerIcon("power_on");
    private static final CIcons.CTextureIcon POWER_OFF = powerIcon("power_off");

    private static CIcons.CTextureIcon powerIcon(String name) {
        return CIcons.getIcon(new net.minecraft.resources.ResourceLocation(
                com.teammoeg.frostedheart.FHMain.MODID, "textures/gui/workshop/" + name + ".png"));
    }

    private TextButton powerSwitch() {
        TextButton button = new TextButton(this, Component.empty(), CIcons.nop()) {
            @Override public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
                (WorkshopScreen.this.enabled ? POWER_ON : POWER_OFF).draw(g, x, y, w, h);
                if (isMouseOver()) g.fill(x + 2, y + 1, x + w - 2, y + h - 1, 0x30FFFFFF);
            }

            @Override public void getTooltip(TooltipBuilder tip) {
                tip.accept(t(WorkshopScreen.this.enabled ? "power_off" : "power_on"));
            }

            @Override public void onClicked(MouseButton mouse) {
                if (mouse == MouseButton.LEFT && present) {
                    WorkshopScreen.this.enabled = !WorkshopScreen.this.enabled;
                    submit();
                }
            }
        };
        button.setPosAndSize(WorkshopMenu.SLOT_X + 4, wide() ? 107 : 131, 24, 12);
        return button;
    }
    @Override protected void addTabs(List<Tab> tabs, boolean detailed) {
        tabs.add(new Tab(CIcons.getIcon(menu.getBlock().getBlockState().getBlock()), t("overview"), false, this::overview));
        tabs.add(new Tab(CIcons.getIcon(FHItems.TOWN_PATTERN.get()), t("settings"), false, this::settings));
    }

    @Override protected long dataSerial() {
        return activeTab == 0 ? menu.state().hashCode() : 0;
    }

    private void header(UILayer layer, Component subtitle) {
        var status = menu.state().getBoolean("Ready") ? Status.RUNNING : Status.STOPPED;
        trackStatus(status);
        BoardWidgets.header(layer, contentWidth(), activeTab == 0,
                new Header(menu.getBlock().getDisplayName(), subtitle, status, List.of(), 0),
                CIcons.getIcon(menu.getBlock().getBlockState().getBlock()), "", this::stampScale);
    }

    private void overview(UILayer layer) {
        var v = menu.state();
        header(layer, t(v.getBoolean("Ready") ? "ready" : "idle"));
        int w = contentWidth(), installed = v.getInt("Installed");
        int enabled = v.getInt("Enabled"), running = v.getInt("Running"), workers = v.getInt("Workers");
        boolean road = v.getBoolean("Road"), ready = v.getBoolean("Ready"), smith = v.contains("Furnaces");
        var stats = List.of(
            new Stat(t("climate"), Component.literal(String.format(Locale.ROOT, "%.1f °C", v.getFloat("Temperature"))),
                    t(road ? "connected" : "disconnected"), road ? Tone.NORMAL : Tone.BAD, List.of()),
            new Stat(t("jobs"), Component.literal(v.getInt("Assigned") + " / " + v.getInt("Seats")),
                    t("workers", workers), workers > 0 ? Tone.NORMAL : Tone.WARN, List.of()),
            new Stat(t("equipment"), Component.literal(Integer.toString(smith
                    ? v.getInt("Furnaces") + v.getInt("Blast") : v.getInt("Seats"))),
                    smith ? t("machines", v.getInt("Furnaces"), v.getInt("Blast")) : t("benches", v.getInt("Seats")),
                    Tone.NORMAL, List.of()),
            new Stat(t("settings"), Component.literal(installed + " / " + menu.patternSlots()), t("open"), Tone.GOOD, List.of(), 1));
        int[] widths = BoardWidgets.widths(w, 6, 1, 1, 1, 1);
        var pins = List.of(NoticeBoardIcons.PIN_RED, NoticeBoardIcons.PIN_BLUE, NoticeBoardIcons.PIN_GREEN, NoticeBoardIcons.PIN_BRASS);
        float[] tilts = {.5f, -.4f, .3f, -.6f};
        int x = 0;
        for (int i = 0; i < stats.size(); i++) {
            BoardWidgets.stat(layer, stats.get(i), x, 38, widths[i], 46, pins.get(i), tilts[i], 0, this::openTab);
            x += widths[i] + 6;
        }
        int left = (int)(w * .58) - 6;
        List<Chip> chips = new ArrayList<>();
        chips.add(Chip.of(t(ready ? "ready" : "idle"), ready ? Tone.GOOD : Tone.BAD));
        chips.add(Chip.of(t(road ? "connected" : "disconnected"), road ? Tone.GOOD : Tone.BAD));
        chips.add(Chip.of(t("workers", workers), workers > 0 ? Tone.GOOD : Tone.WARN));
        chips.add(Chip.of(t("running", running, enabled), running > 0 ? Tone.GOOD : Tone.WARN));
        BoardWidgets.conditions(layer, t("conditions"), chips, 0, 94, left, 0);

        List<Note> notes = new ArrayList<>();
        if (!road) notes.add(note("road"));
        else if (!ready) notes.add(note("structure"));
        if (workers == 0) notes.add(note("staff"));
        if (installed == 0) notes.add(note("empty"));
        if (installed > 0 && enabled == 0) notes.add(note("disabled"));
        if (v.getInt("Shortages") > 0) notes.add(note("supply"));
        else if (ready && workers > 0 && enabled > 0 && running == 0) notes.add(note("waiting"));
        composeNotes(notes, notes.isEmpty() ? List.of(new Note(NoteKind.TALK, "", t("normal"), Component.empty(), menu.getBlock().getDisplayName())) : List.of());
        noteStack(layer, left + 10, 98, w - left - 16, contentHeight() - 104);
    }

    private Note note(String key) {
        return new Note(NoteKind.IMPROVE, key, t("note." + key), t("action." + key), menu.getBlock().getDisplayName());
    }

    private WorkshopRecipe.State stateAt(int slot) {
        String name = menu.state().getString("State" + slot);
        return name.isEmpty() ? null : WorkshopRecipe.State.valueOf(name);
    }

    private Component stateLabel(WorkshopRecipe.State state) {
        return t("state." + state.name().toLowerCase(Locale.ROOT));
    }

    private void settings(UILayer layer) {
        header(layer, t("settings"));
    }

    @Override public void addChildUIElements() {
        if (configuring) {
            inputs.capture();
            outputs.capture();
        }
        super.addChildUIElements();
        dragging = null;
        configuring = activeTab == 1;
        menu.setSlotVisible(configuring);
        if (!configuring) return;
        for (int i = 0; i < menu.patternSlots(); i++) {
            final int slot = i;
            var pattern = menu.getSlot(i);
            add(new HitArea(this, pattern.x, pattern.y + 17, 16, 7)
                    .tooltip(() -> {
                        var state = pattern.hasItem() ? stateAt(slot) : null;
                        return state == null ? List.of() : List.of(stateLabel(state));
                    })
                    .painter((g, x, y, w, h) -> {
                        var state = pattern.hasItem() ? stateAt(slot) : null;
                        if (state != null) WorkshopStatusIcon.get(state).draw(g, x + (w - 8) / 2, y, 8, 7);
                    }));
        }
        visibleRows = wide() ? MAX_ROWS : 3;
        rowTop = wide() ? 54 : 74;
        rowHeight = visibleRows * 18;
        editorX = WorkshopMenu.SLOT_X + (wide() ? 176 : 0);
        columnWidth = (CONTENT_X + contentWidth() - editorX) / 2;
        lanes = columnWidth >= 158 ? 2 : 1;
        inputs.create(editorX);
        outputs.create(editorX + columnWidth);
        toggle = powerSwitch();
        add(toggle);
        inputs.showRows();
        outputs.showRows();
        toggle.setVisible(present);
    }

    private void reload() {
        var state = menu.state();
        var recipe = state.getCompound("Recipe");
        selected = menu.selected();
        acknowledged = revision = state.getLong("Revision");
        dragging = null;
        enabled = recipe.getBoolean("Enabled");
        var pattern = PatternData.read(ItemStack.of(recipe.getCompound("Pattern")));
        present = pattern.isPresent();
        patternType = pattern.<Component>map(r -> Component.translatable("pattern.frostedheart.type." + r.type().getPath()))
                .orElse(Component.empty());
        ingredients = pattern.map(WorkshopRecipe::ingredients).orElse(List.of());
        minimums = recipe.getIntArray("Minimums").clone();
        maximums = recipe.getIntArray("Maximums").clone();
        inputs.load(ingredients.stream().map(WorkshopRecipe.StackGroup::total).toList(),
                ingredients.stream().mapToInt(group -> minimums[group.first()]).toArray());
        products = pattern.map(WorkshopRecipe::products).orElse(List.of());
        outputs.load(products.stream().map(WorkshopRecipe.StackGroup::total).toList(),
                products.stream().mapToInt(group -> maximums[group.first()]).toArray());
        toggle.setVisible(present && configuring);
    }
    private void edit(Column column, int index, int value) {
        if (!present || !configuring) return;
        var group = (column == inputs ? ingredients : products).get(index);
        int[] limits = column == inputs ? minimums : maximums;
        if (limits[group.first()] == value) return;
        for (int slot : group.slots()) limits[slot] = value;
        submit();
    }

    private void submit() {
        // Ordered edits can arrive faster than menu synchronization. Keep the input focused
        // while the server acknowledges the revisions already sent by this screen.
        com.teammoeg.frostedheart.FHNetwork.INSTANCE.sendToServer(
            new WorkshopMenu.Apply(menu.containerId, selected, revision++, minimums.clone(), maximums.clone(), enabled));
    }

    @Override public void onBeforeRender() {
        super.onBeforeRender();
        updateHoveredPattern();
        if (!configuring) return;
        var state = menu.state();
        long current = state.getLong("Revision");
        if (selected != menu.selected() || current - acknowledged < 0 || revision - current < 0) {
            reload();
        } else if (current != acknowledged) {
            acknowledged = current;
            var saved = state.getCompound("Recipe");
            if (current == revision && (enabled != saved.getBoolean("Enabled")
                    || !Arrays.equals(minimums, saved.getIntArray("Minimums"))
                    || !Arrays.equals(maximums, saved.getIntArray("Maximums")))) reload();
        }
    }
    private Column hovered() { return getMouseX() < outputs.x ? inputs : outputs; }
    private boolean inRows() { return configuring && getMouseX() >= editorX && getMouseX() < editorX + 2 * columnWidth && isMouseOver() && getMouseY() >= rowTop && getMouseY() < rowTop + rowHeight; }
    @Override public boolean onMouseScrolled(double amount) {
        if (!inRows() || amount == 0) return super.onMouseScrolled(amount);
        Column column = hovered();
        for (int i = 0; i < column.capacity(); i++) {
            var box = column.boxes[i];
            if (box.isVisible() && box.isMouseOver()) return box.onMouseScrolled(amount);
        }
        column.scroll(column.offset + (amount > 0 ? -1 : 1));
        return true;
    }
    @Override public boolean onMousePressed(MouseButton button) {
        Column column = hovered();
        if (button == MouseButton.LEFT && inRows() && column.max() > 0
                && getMouseX() >= column.x + columnWidth - 14 && getMouseX() < column.x + columnWidth - 6) {
            dragging = column;
            column.seek();
            return true;
        }
        return super.onMousePressed(button);
    }
    @Override public boolean onMouseDragged(MouseButton button, double dx, double dy) {
        if (dragging == null) return super.onMouseDragged(button, dx, dy);
        dragging.seek();
        return true;
    }
    @Override public void onMouseReleased(MouseButton button) {
        dragging = null;
        super.onMouseReleased(button);
    }
    @Override public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        super.drawBackground(g, x, y, w, h, hint);
        if (!configuring) return;
        var theme = NoticeBoardTheme.INSTANCE;
        // A single sheet runs from the pattern row through the hotbar.
        theme.drawPanel(g, x + CONTENT_X, y + 34, contentWidth(), h - PAD - 34);
        for (var slot : menu.slots) theme.drawSlot(g, x + slot.x, y + slot.y, 16, 16);
        if (wide()) {
            int divider = x + editorX - 9;
            g.fill(divider, y + 40, divider + 1, y + 219, 0x44362D20);
            g.drawString(getFont(), t("inventory"), x + WorkshopMenu.SLOT_X, y + 134, NoticeBoardTheme.INK, false);
        }
        if (wide()) {
            drawPatternInfo(g, x + WorkshopMenu.SLOT_X, y + 68);
            int middle = x + outputs.x - 8;
            g.fill(middle, y + 40, middle + 1, y + 199, 0x44362D20);
        }
        inputs.draw(g, x, y);
        outputs.draw(g, x, y);
    }

    private void drawPatternInfo(GuiGraphics g, int x, int y) {
        var recipe = menu.state().getCompound("Recipe");
        // The selected slot and its details share a continuous tab outline.
        int tab = x + menu.selected() * 18;
        int edge = 0xFFAE7126, paper = 0xFFFFE5AD;
        int panelTop = y - 3;
        g.fill(x - 1, panelTop - 1, x + 161, y + 59, edge);
        g.fill(x, panelTop, x + 160, y + 58, paper);
        g.fill(tab - 1, y - 30, tab + 17, panelTop, edge);
        g.fill(tab, y - 29, tab + 16, panelTop, paper);
        BoardDraw.text(g, t("slot", selected + 1), x + 5, y + 5, 70, NoticeBoardTheme.INK);
        if (!present) {
            BoardDraw.text(g, t("insert"), x + 5, y + 27, 150, NoticeBoardTheme.MUTED);
            return;
        }
        BoardDraw.text(g, patternType, x + 76, y + 5, 80, NoticeBoardTheme.MUTED);
        ItemStack product = outputs.stacks.get(0);
        g.renderItem(product, x + 5, y + 19);
        BoardDraw.text(g, Component.literal(product.getCount() + " × ").append(product.getHoverName()),
                x + 25, y + 23, 130, NoticeBoardTheme.INK);
        var state = stateAt(selected);
        if (state != null) BoardDraw.text(g, state == WorkshopRecipe.State.RUNNING
                ? t("threads", recipe.getInt("Threads")) : stateLabel(state),
                x + 35, y + 42, 120, NoticeBoardTheme.MUTED);
    }
}
