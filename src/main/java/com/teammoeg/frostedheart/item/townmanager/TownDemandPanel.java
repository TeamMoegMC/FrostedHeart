package com.teammoeg.frostedheart.item.townmanager;

import com.teammoeg.chorda.client.cui.widgets.ToggleSwitch;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.chorda.client.cui.theme.Coloring;
import com.teammoeg.chorda.client.cui.widgets.TextBox;
import com.teammoeg.chorda.client.ui.VirtualItemRenderer;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.client.board.BoardDraw;
import com.teammoeg.frostedheart.content.town.network.TownDemandPacket;
import com.teammoeg.frostedheart.content.town.resource.*;
import com.teammoeg.frostedheart.content.town.ui.TownFormat;
import com.teammoeg.frostedheart.item.townmanager.TownDemandDraft.Mode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;
import java.util.function.Supplier;

import static com.teammoeg.frostedheart.content.town.client.board.NoticeBoardTheme.*;

/** Each column scrolls independently. Only the current demand is submitted. */
final class TownDemandPanel extends UILayer {
    private static final int ROW = 19, CELL = 20;
    private final Supplier<TeamTown> town;
    private final Map<TownDemand, TownDemandDraft> drafts = new EnumMap<>(TownDemand.class);
    private TownDemand demand = TownDemand.FOOD;
    private TownDemandDraft draft;
    private final Map<ResourceLocation, ItemStack> catalog = new LinkedHashMap<>();
    private final Map<ResourceLocation, Double> counts = new HashMap<>(), values = new HashMap<>();
    private final List<ResourceLocation> choices = new ArrayList<>();
    private final List<ResourceLocation> automatic = new ArrayList<>();
    private final TextBox search = new TextBox(this) {
        @Override public void onTextChanged() { grid.first = 0; filter(); }
    };
    private final Scroll list = new Scroll(), grid = new Scroll();
    private Scroll draggingBar;
    private ResourceLocation dragged;
    private boolean fromGrid, moved, stocked;
    private int ticks;
    private TeamTownResourceHolder lastHolder;
    private final List<Button> buttons = new ArrayList<>();
    private final ToggleSwitch customSwitch = new ToggleSwitch(this, () -> draft.mode == Mode.CUSTOM, custom -> {
        draft.mode = custom ? Mode.CUSTOM : Mode.AUTO;
        list.first = grid.first = 0;
        filter();
    });
    private enum Kind { CATEGORY, MODE, ACTION }
    private record Button(Kind kind, int x, int y, int width, String key, boolean selected, Runnable action) {}

    static Component label(String key, Object... args) {
        return Component.translatable("gui.frostedheart.demand." + key, args);
    }

    TownDemandPanel(UIElement parent, Supplier<TeamTown> town) {
        super(parent);
        this.town = town;
        for (var type : TownDemand.values()) drafts.put(type, new TownDemandDraft());
        draft = drafts.get(demand);
        search.ghostText = label("search").getString();
        search.textColor = Coloring.argb(INK);
        search.setMaxLength(80);
    }

    private int split() { return getWidth() * 3 / 5; }
    private int top() { return 45; }
    private int bottom() { return getHeight() - 26; }
    private int columns() { return Math.max(1, (getWidth() - split() - 18) / CELL); }
    private int leftEnd() { return split() - 15; }
    private boolean wide() { return leftEnd() >= 264; }
    private List<ResourceLocation> rows() {
        return switch (draft.mode) {
            case AUTO -> automatic;
            case CUSTOM -> draft.order;
        };
    }

    @Override public void addUIElements() { add(search); add(customSwitch); }

    @Override public void alignWidgets() {
        dragged = null;
        draggingBar = null;
        customSwitch.setPos(getWidth() - 69, 21 + Math.round((21 - customSwitch.getHeight()) / 2f));
        search.setPosAndSize(split() + 6, top() + 19, getWidth() - split() - 13, 15);
        loadCatalog();
    }

    private void loadCatalog() {
        catalog.clear();
        values.clear();
        for (var tag : demand.itemTags()) {
            for (var holder : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
                var item = holder.value();
                var id = BuiltInRegistries.ITEM.getKey(item);
                if (catalog.containsKey(id)) continue;
                var stack = item.getDefaultInstance();
                catalog.put(id, stack);
                if (demand == TownDemand.FOOD)
                    values.put(id, TeamTownResourceHolder.catalogAmount(stack, ItemResourceAttribute.fromTagKey(tag)));
            }
        }
        refreshStock();
    }

    private void refreshStock() {
        var current = town.get();
        lastHolder = current == null ? null : current.getResourceHolder();
        counts.clear();
        automatic.clear();
        if (lastHolder == null) {
            filter();
            return;
        }
        var holder = lastHolder;
        draft.sync(holder.demands.order(demand));
        holder.getAllItems().forEach((key, n) -> {
            var id = BuiltInRegistries.ITEM.getKey(key.getItem());
            if (catalog.containsKey(id)) counts.merge(id, demand == TownDemand.FUEL ? Math.floor(n) : n, Double::sum);
        });
        for (var id : catalog.keySet()) if (stock(id) > 0) automatic.add(id);
        filter();
    }

    private double stock(ResourceLocation id) { return counts.getOrDefault(id, 0d); }
    private static String count(double value) {
        return value > 0 && value < 1 ? "<1" : TownFormat.count((long) value);
    }

    private void filter() {
        String q = search.getText().strip().toLowerCase(Locale.ROOT);
        var excluded = draft.mode == Mode.CUSTOM ? new HashSet<>(draft.order) : Set.of();
        choices.clear();
        catalog.forEach((id, stack) -> {
            if (excluded.contains(id) || stocked && stock(id) <= 0) return;
            if (q.isEmpty() || id.toString().contains(q)
                    || stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains(q)) choices.add(id);
        });
        choices.sort(Comparator.comparingDouble(this::stock).reversed().thenComparing(ResourceLocation::toString));
        layout();
    }

    private void layout() {
        list.layout(leftEnd() + 3, top() + 32, ROW, rows().size());
        grid.layout(getWidth() - 10, top() + 38, CELL, (choices.size() + columns() - 1) / columns());
        buttons.clear();
        int right = getWidth();
        // The first row belongs exclusively to the two material pages.
        int start = 5;
        int size = right >= 310 ? 52 : 21;
        for (var type : TownDemand.values()) {
            buttons.add(new Button(Kind.CATEGORY, start, 23, size, type.id(), type == demand, () -> {
                if (type == demand) return;
                demand = type;
                draft = drafts.get(type);
                list.first = grid.first = 0;
                search.setText("");
                loadCatalog();
            }));
            start += size + 2;
        }
        buttons.add(new Button(Kind.MODE, right - 43, 23, 42, "custom", false,
                () -> customSwitch.onClicked(MouseButton.LEFT)));
        buttons.add(new Button(Kind.ACTION, right - 111, bottom() + 5, 52, "reset", false, () -> {
            draft.mode = Mode.AUTO;
            draft.order.clear();
            list.first = grid.first = 0;
            filter();
        }));
        buttons.add(new Button(Kind.ACTION, right - 56, bottom() + 5, 55, "apply", false, () -> {
            if (canApply()) FHNetwork.INSTANCE.sendToServer(new TownDemandPacket(demand, draft.value()));
        }));
    }

    private boolean valid() {
        return draft.mode != Mode.CUSTOM || !draft.order.isEmpty()
                && draft.order.size() <= TownDemandPacket.MAX_ITEMS && catalog.keySet().containsAll(draft.order);
    }
    private boolean canApply() { return town.get() != null && draft.dirty() && valid(); }

    @Override public void tick() {
        super.tick();
        ticks++;
        if (dragged == null && draggingBar == null) {
            var current = town.get();
            var holder = current == null ? null : current.getResourceHolder();
            if (lastHolder != holder || ticks % 20 == 0
                    || holder != null && draft.changedOnServer(holder.demands.order(demand))) refreshStock();
        } else if (dragged != null && moved && ticks % 3 == 0 && getMouseX() < split()) {
            if (getMouseY() < list.y + 7) list.move(-1);
            if (getMouseY() > list.y + list.height - 7) list.move(1);
        }
    }

    private final class Scroll {
        int x, y, first, visible, maximum, height, thumb, grab;
        void layout(int x, int y, int step, int total) {
            this.x = x;
            this.y = y;
            visible = Math.max(1, (bottom() - y - 4) / step);
            height = visible * step;
            maximum = Math.max(0, total - visible);
            thumb = Math.max(9, height * visible / Math.max(visible, total));
            move(0);
        }
        void move(int amount) { first = Mth.clamp(first + amount, 0, maximum); }
        int position() { return y + (height - thumb) * first / Math.max(1, maximum); }
        boolean press(int mx, int my) {
            if (maximum == 0 || mx < x - 1 || mx >= x + 7 || my < y || my >= y + height) return false;
            draggingBar = this;
            grab = my >= position() && my < position() + thumb ? my - position() : thumb / 2;
            drag(my);
            return true;
        }
        void drag(int my) {
            first = Mth.clamp(Math.round((my - y - grab) * (float) maximum / Math.max(1, height - thumb)), 0, maximum);
        }
        void draw(GuiGraphics g, int ox, int oy) {
            if (maximum == 0) return;
            g.fill(ox + x, oy + y, ox + x + 5, oy + y + height, 0x3836291c);
            g.fill(ox + x, oy + position(), ox + x + 5, oy + position() + thumb, draggingBar == this ? AMBER : 0xffa7864d);
        }
    }

    private boolean over(int x, int y, int w, int h) {
        return isMouseOver() && getMouseX() >= x && getMouseX() < x + w && getMouseY() >= y && getMouseY() < y + h;
    }

    private int rowAt() {
        if (!over(4, list.y, leftEnd() - 4, list.height)) return -1;
        int index = list.first + ((int) getMouseY() - list.y) / ROW;
        return index < rows().size() ? index : -1;
    }

    private int gap() {
        return Mth.clamp(list.first + Math.round(((float) getMouseY() - list.y) / ROW), 0, rows().size());
    }

    private ResourceLocation candidate() {
        if (!over(split() + 6, grid.y, columns() * CELL, grid.height)) return null;
        int i = (grid.first + ((int) getMouseY() - grid.y) / CELL) * columns()
                + ((int) getMouseX() - split() - 6) / CELL;
        return i < choices.size() ? choices.get(i) : null;
    }

    private String status(ResourceLocation id, int index) {
        if (!catalog.containsKey(id)) return "invalid";
        if (stock(id) <= 0) return "missing";
        return draft.mode == Mode.CUSTOM && index == firstAvailable() ? "first" : "available";
    }

    private int firstAvailable() {
        for (int i = 0; i < draft.order.size(); i++) if (stock(draft.order.get(i)) > 0) return i;
        return -1;
    }

    private String hintKey() {
        if (lastHolder == null) return "waiting";
        if (draft.mode == Mode.AUTO) return "automatic";
        if (draft.order.isEmpty()) return "empty";
        if (!valid()) return "invalid";
        if (firstAvailable() < 0) return "shortage";
        return "hint";
    }

    private String amount(ResourceLocation id) {
        return java.math.BigDecimal.valueOf(values.getOrDefault(id, 1d))
                .setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private void drawControl(GuiGraphics g, int x, int y, Button b) {
        boolean hover = over(b.x, b.y, b.width, 17);
        int color = b.selected ? AMBER : INK;
        if (b.kind == Kind.ACTION) {
            boolean enabled = !b.key.equals("apply") || canApply();
            INSTANCE.drawButton(g, x, y, b.width, 17, enabled && hover, enabled);
            BoardDraw.textCentered(g, label(b.key), x + b.width / 2, y + 5, enabled ? INK : FAINT);
            return;
        }
        if (b.kind == Kind.CATEGORY && (hover || b.selected)) g.fill(x, y, x + b.width, y + 17, b.selected ? 0x50e8b456 : 0x22634a20);
        if (b.kind == Kind.CATEGORY) {
            var item = b.key.equals(TownDemand.FOOD.id()) ? Items.BREAD : Items.COAL;
            VirtualItemRenderer.drawItem(g, BoardDraw.font(), item.getDefaultInstance(), x + 2, y);
            if (b.width > 21) BoardDraw.text(g, label(b.key), x + 21, y + 5, b.width - 22, color);
            if (b.selected) g.fill(x, y + 16, x + b.width, y + 17, AMBER);
        } else {
            BoardDraw.text(g, label(b.key), x + 2, y + 5, b.width - 2, color);
        }
    }

    @Override public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        INSTANCE.drawPanel(g, x, y + top(), split() - 4, bottom() - top());
        INSTANCE.drawPanel(g, x + split(), y + top(), w - split(), bottom() - top());
        INSTANCE.drawPanel(g, x, y + bottom() + 3, w, 21);
        INSTANCE.drawPanel(g, x, y + 21, w, 21);
        for (Button b : buttons) drawControl(g, x + b.x, y + b.y, b);
        int end = leftEnd();
        int head = y + top() + 6;
        BoardDraw.text(g, label(draft.mode == Mode.AUTO ? "eligible" : "order", rows().size()), x + 7, head, end - 6, INK);
        int stockX = end - (wide() ? 143 : 47);
        BoardDraw.text(g, label("item"), x + 8, head + 13, stockX - 10, MUTED);
        BoardDraw.text(g, label("stock"), x + stockX, head + 13, 32, MUTED);
        if (wide()) {
            BoardDraw.text(g, label(demand == TownDemand.FOOD ? "units" : "fuel_units"), x + stockX + 40, head + 13, 38, MUTED);
            BoardDraw.text(g, label("status"), x + end - 62, head + 13, 45, MUTED);
        }
        int hover = rowAt();
        var rows = rows();
        if (rows.isEmpty()) BoardDraw.wrapped(g, label(draft.mode == Mode.AUTO ? "none" : hintKey()),
                x + 8, y + list.y, end - 12, MUTED, list.height / 10);
        for (int r = 0; r < list.visible && r + list.first < rows.size(); r++) {
            int i = r + list.first, py = y + list.y + r * ROW;
            var id = rows.get(i);
            var stack = catalog.get(id);
            String state = status(id, i);
            int tone = switch (state) {
                case "first" -> GREEN;
                case "available" -> MUTED;
                default -> RED;
            };
            int background = i == hover ? 0x4463ada7 : state.equals("first") ? 0x44ffb438 : (i % 2 == 0 ? 0x112c2411 : 0);
            g.fill(x + 4, py, x + end, py + ROW - 1, background);
            if (draft.mode == Mode.CUSTOM) {
                for (int k = 0; k < 3; k++) g.fill(x + 7, py + 6 + 3*k, x + 14, py + 7 + 3*k, MUTED);
                BoardDraw.textRight(g, Component.literal(Integer.toString(i + 1)), x + 37, py + 5, MUTED);
                BoardDraw.textCentered(g, Component.literal("×"), x + end - 7, py + 5, RED);
            }
            int icon = draft.mode == Mode.CUSTOM ? 40 : 8;
            if (stack != null) VirtualItemRenderer.drawItem(g, BoardDraw.font(), stack, x + icon, py + 1);
            BoardDraw.text(g, stack == null ? Component.literal(id.toString()) : stack.getHoverName(),
                    x + icon + 19, py + 5, stockX - icon - 21, tone == RED ? RED : INK);
            BoardDraw.text(g, Component.literal(count(stock(id))), x + stockX, py + 5, 33, tone == RED ? RED : INK);
            if (wide()) {
                BoardDraw.text(g, Component.literal(amount(id)), x + stockX + 40, py + 5, 38, MUTED);
                BoardDraw.text(g, label(state), x + end - 62, py + 5, 47, tone);
            }
        }
        int gx = x + split() + 6;
        BoardDraw.text(g, Component.literal(stocked ? "[x] " : "[ ] ").append(label("only")), gx, head, w - split() - 12, INK);
        if (choices.isEmpty()) BoardDraw.wrapped(g, label("no_match"), gx, y + grid.y, w - split() - 14, MUTED, grid.height / 10);
        var overItem = candidate();
        for (int i = 0; i < grid.visible * columns(); i++) {
            int index = grid.first * columns() + i;
            if (index >= choices.size()) break;
            var id = choices.get(index);
            int px = gx + i % columns() * CELL + 1, py = y + grid.y + i / columns() * CELL + 1;
            INSTANCE.drawSlot(g, px, py, 16, 16);
            if (id.equals(overItem)) g.fill(px, py, px + 16, py + 16, 0x88ffffff);
            VirtualItemRenderer.drawItem(g, BoardDraw.font(), catalog.get(id), px, py);
            if (stock(id) > 0) VirtualItemRenderer.drawCount(g, BoardDraw.font(),
                    Component.literal(count(stock(id))).getVisualOrderText(), px + 17, py + 9 + BoardDraw.font().lineHeight, 200);
        }
        g.flush();
        list.draw(g, x, y);
        grid.draw(g, x, y);
        Component footer = draft.dirty() ? label("dirty").copy().append("  ").append(label(hintKey())) : label(hintKey());
        BoardDraw.text(g, footer, x + 6, y + bottom() + 9, w - 122, !valid() ? RED : draft.dirty() ? AMBER : MUTED);
        if (dragged != null && moved) {
            if (over(0, list.y - 4, split(), list.height + 8)) {
                int line = y + list.y + (gap() - list.first) * ROW;
                g.fill(x + 4, line - 1, x + end, line + 1, AMBER);
            }
            if (catalog.containsKey(dragged)) VirtualItemRenderer.drawItem(g, BoardDraw.font(), catalog.get(dragged),
                    x + (int) getMouseX() - 8, y + (int) getMouseY() - 8);
        }
    }

    @Override public void getTooltip(TooltipBuilder tooltip) {
        if (dragged != null || draggingBar != null) return;
        super.getTooltip(tooltip);
        for (Button b : buttons) {
            if (b.kind != Kind.ACTION && over(b.x, b.y, b.width, 17)) {
                tooltip.accept(label(b.key));
                return;
            }
        }
        if (getMouseY() >= bottom()) tooltip.accept(label(hintKey()));
        int index = rowAt();
        var id = index < 0 ? candidate() : rows().get(index);
        if (id == null) return;
        var stack = catalog.get(id);
        tooltip.accept(stack == null ? Component.literal(id.toString()) : stack.getHoverName());
        tooltip.accept(label("stock").copy().append(" " + stock(id)));
        if (stack != null) tooltip.accept(label(demand == TownDemand.FOOD ? "units" : "fuel_units").copy().append(" " + amount(id)));
        if (index >= 0) tooltip.accept(label(status(id, index)));
        if (index < 0 || draft.mode == Mode.CUSTOM) tooltip.accept(label(index < 0 ? "add" : "drag"));
    }

    @Override public boolean onMouseScrolled(double delta) {
        if (!isMouseOver() || getMouseY() < top()) return false;
        (getMouseX() < split() ? list : grid).move(-(int) Math.signum(delta));
        return true;
    }

    @Override public boolean onMousePressed(MouseButton button) {
        if (super.onMousePressed(button)) return true;
        if (!isMouseOver() || button != MouseButton.LEFT) return false;
        int mx = (int) getMouseX(), my = (int) getMouseY();
        for (var b : buttons) if (over(b.x, b.y, b.width, 17)) {
            b.action.run();
            return true;
        }
        if (list.press(mx, my) || grid.press(mx, my)) return true;
        if (over(split(), top(), getWidth() - split(), 18)) {
            stocked = !stocked;
            grid.first = 0;
            filter();
            return true;
        }
        int index = rowAt();
        moved = false;
        fromGrid = index < 0;
        if (fromGrid) dragged = candidate();
        else if (draft.mode == Mode.CUSTOM) {
            if (mx >= leftEnd() - 14) {
                draft.order.remove(index);
                filter();
                return true;
            }
            dragged = draft.order.get(index);
        }
        return dragged != null;
    }

    @Override public boolean onMouseDragged(MouseButton button, double dx, double dy) {
        if (draggingBar != null) draggingBar.drag((int) getMouseY());
        else if (dragged != null) moved = true;
        else return super.onMouseDragged(button, dx, dy);
        return true;
    }

    @Override public void onMouseReleased(MouseButton button) {
        super.onMouseReleased(button);
        if (button != MouseButton.LEFT) return;
        draggingBar = null;
        if (dragged == null) return;
        var id = dragged;
        dragged = null;
        boolean append = fromGrid && id.equals(candidate());
        if (!append && !(moved && over(0, list.y - 4, split(), list.height + 8))) return;
        draft.insert(id, append ? draft.order.size() : gap());
        filter();
        if (append) list.first = list.maximum;
    }
}
