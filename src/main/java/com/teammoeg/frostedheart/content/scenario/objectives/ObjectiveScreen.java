package com.teammoeg.frostedheart.content.scenario.objectives;

import java.util.Comparator;
import java.util.List;
import com.teammoeg.chorda.client.ClientUtils;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.StringTextComponentParser;
import com.teammoeg.chorda.compat.ftb.FTBQCompat;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.PrimaryLayer;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.chorda.client.cui.base.UILayer;
import com.teammoeg.chorda.client.cui.screenadapter.CUIScreenWrapper;
import com.teammoeg.chorda.client.cui.theme.Coloring;
import com.teammoeg.chorda.client.cui.theme.SimpleTechTheme;
import com.teammoeg.chorda.client.cui.widgets.Button;
import com.teammoeg.chorda.client.cui.widgets.CheckBox;
import com.teammoeg.chorda.client.cui.widgets.ItemSlot;
import com.teammoeg.chorda.client.cui.widgets.LayerScrollBar;
import com.teammoeg.chorda.client.cui.widgets.SimpleLayer;
import com.teammoeg.chorda.client.cui.widgets.TextButton;
import com.teammoeg.chorda.client.cui.widgets.TextField;
import com.teammoeg.chorda.client.icon.CIcons;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.client.FHKeyMappings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client journal and tracked tasks. The server owns visibility, outcomes and tracking. */
@Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT)
public final class ObjectiveScreen extends PrimaryLayer {
    private static final int GOLD = 0xffffce83, PAPER = 0xffe9ece4, CYAN = 0xff8adbd6;
    private static CompoundTag data = new CompoundTag();
    private static boolean received, debug, all;
    private static List<String> journal = List.of(), archives = List.of(), tracked = List.of();
    private final TaskList tasks = new TaskList();
    private final Details details = new Details();
    private CompoundTag displayed = data;
    private List<String> displayedTracking = tracked;
    private boolean displayedDebug, displayedAll;
    private String selected = "";
    private boolean archive;
    private int divider;

    private static Component tr(String key) { return Component.translatable("objectives.frostedheart." + key); }
    private ObjectiveScreen() { setTheme(SimpleTechTheme.INSTANCE); }
    public static void open() { CUIScreenWrapper.open(new ObjectiveScreen()); }
    /** Resolve dialogue translation keys once per snapshot, before measuring text for the HUD. */
    private static void localize(CompoundTag row) {
        for (String key : List.of("name", "category", "description", "hint", "stage", "progress")) {
            String value = row.getString(key);
            if (value.contains("{") && value.contains("}"))
                row.putString(key, StringTextComponentParser.parse(value).getString());
        }
        for (Tag child : row.getList("children", Tag.TAG_COMPOUND)) localize((CompoundTag) child);
    }

    public static void install(CompoundTag next) {
        debug = next.contains("$debug");
        all = next.getBoolean("$debug");
        next.remove("$debug");
        var stories = next.getList("$stories", Tag.TAG_STRING);
        next.remove("$stories");
        for (String id : next.getAllKeys()) {
            var row = next.getCompound(id);
            localize(row);
            for (Tag line : row.getList("lines", Tag.TAG_COMPOUND)) localize((CompoundTag) line);
        }
        var player = Minecraft.getInstance().player;
        boolean focused = next.getAllKeys().stream().anyMatch(id ->
                next.getCompound(id).getBoolean("tracked") && next.getCompound(id).getBoolean("focus"));
        if (received && player != null) for (String id : next.getAllKeys()) {
            var old = data.getCompound(id);
            var row = next.getCompound(id);
            if (focused && !row.getBoolean("tracked")) continue;
            if (row.getString("status").equals("locked")) continue;
            if (!data.contains(id) || !old.getString("stage").equals(row.getString("stage"))
                    || !old.getString("status").equals(row.getString("status")))
                player.displayClientMessage(tr(row.getString("status")).copy().append(" · " + row.getString("name")), true);
        }
        data = next;
        // The saved story queue comes first, followed by available tasks in ID order.
        var ids = new java.util.LinkedHashSet<String>();
        for (Tag id : stories) ids.add(id.getAsString());
        data.getAllKeys().stream().sorted(Comparator
                .comparingInt((String id) -> order(data.getCompound(id)))
                .thenComparing(Comparator.naturalOrder())).forEach(ids::add);
        journal = all ? List.copyOf(ids) : ids.stream().filter(id -> !data.getCompound(id).getBoolean("archived")).toList();
        archives = ids.stream().filter(id -> data.getCompound(id).getBoolean("archived")).toList();
        tracked = ids.stream().filter(id -> data.getCompound(id).getBoolean("tracked")).toList();
        received = true;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        data = new CompoundTag();
        journal = archives = tracked = List.of();
        received = debug = all = false;
    }

    private static String label(CompoundTag goal) {
        String name = goal.getString("name");
        return name.isBlank() ? tr(goal.getString("type")).getString() + " " + goal.getString("target") : name;
    }

    /** Shared by the in-world HUD and the full-screen choice dialogue. */
    public static Component teamNotice() {
        if (tracked.isEmpty()) return null;
        var row = data.getCompound(tracked.get(0));
        if (row.getBoolean("waiting"))
            return Component.translatable("objectives.frostedheart.wait_team", row.getInt("finished"), row.getInt("readers"));
        if (!row.getBoolean("choosing")) return null;
        var notice = Component.translatable("objectives.frostedheart." + (row.getBoolean("voted") ? "voted" : "vote"),
                row.getInt("votes"), row.getInt("readers") - row.getInt("finished"));
        if (row.contains("seconds")) notice.append(" · " + row.getInt("seconds") + " s");
        return notice;
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        var g = event.getGuiGraphics();
        var notice = teamNotice();
        if (notice != null && (mc.screen == null || mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen))
            g.drawCenteredString(mc.font, notice, g.guiWidth() / 2, 46, GOLD);
        if (mc.screen != null) return;
        int y = 12, x = 6;
        for (String id : tracked) {
            var row = data.getCompound(id);
            String text = row.getString("stage");
            String progress = "";
            for (Tag tag : row.getList("lines", Tag.TAG_COMPOUND)) {
                var goal = (CompoundTag)tag;
                if (goal.getBoolean("done")) continue;
                text = label(goal);
                progress = mc.font.plainSubstrByWidth(goal.getString("progress"), 132);
                break;
            }
            g.fill(x, y, x + 144, y + 28, 0xb013202b);
            g.fill(x, y, x + 2, y + 28, GOLD);
            g.drawString(mc.font, mc.font.plainSubstrByWidth(row.getString("name"), 132), x + 6, y + 4, GOLD);
            int space = progress.isEmpty() ? 132 : Math.max(0, 128 - mc.font.width(progress));
            g.drawString(mc.font, mc.font.plainSubstrByWidth(text, space), x + 6, y + 16, PAPER);
            if (!progress.isEmpty()) g.drawString(mc.font, progress, x + 138 - mc.font.width(progress), y + 16, CYAN);
            y += 31;
        }
    }

    private static int order(CompoundTag row) {
        return switch (row.getString("status")) {
            case "locked" -> 1;
            case "completed", "failed" -> 2;
            default -> 0;
        };
    }

    private List<String> entries() { return archive ? archives : journal; }

    @Override public boolean onInit() {
        setSize(Math.min(494, ClientUtils.screenWidth() - 12), Math.min(308, ClientUtils.screenHeight() - 12));
        divider = width * 2 / 5;
        return true;
    }

    /** Progress updates only rebuild the detail pane. Keep both scrollbars alive across rebuilds. */
    @Override public void onBeforeRender() {
        if (displayed != data) {
            var old = displayed.getCompound(selected);
            var row = data.getCompound(selected);
            if (!tasks.ids.equals(entries()) || displayedDebug != debug || displayedAll != all
                    || !tracked.equals(displayedTracking) || old.getBoolean("archived") != row.getBoolean("archived")
                    || !old.getString("status").equals(row.getString("status"))
                    || old.getBoolean("teamPlayback") != row.getBoolean("teamPlayback")
                    || !old.getString("reset").equals(row.getString("reset"))) {
                refreshElements();
            } else if (!row.equals(old)) {
                details.refresh();
            }
            displayed = data;
        }
        super.onBeforeRender();
    }

    @Override public void addChildUIElements() {
        displayed = data;
        displayedDebug = debug;
        displayedAll = all;
        displayedTracking = tracked;
        var ids = entries();
        if (!ids.contains(selected)) {
            String current = tracked.isEmpty() ? "" : tracked.get(0);
            selected = ids.isEmpty() ? "" : ids.contains(current) ? current : ids.get(0);
            details.scroll.setValue(0);
            tasks.revealSelection = true;
        }
        var title = tr(archive ? "archives" : "title").copy().append("  " + ids.size());
        text(this, title, 10, 9, width - 165, GOLD).setMaxLines(1);
        button(this, "close", Component.literal("×"), width - 24, 4, 19, PAPER, this::back);
        button(this, "archiveTab", tr(archive ? "back" : "archives"), width - 95, 4, 68, CYAN, () -> {
            archive = !archive;
            tasks.scroll.setValue(0);
            details.scroll.setValue(0);
            refreshElements();
        });
        if (debug) button(this, "filter", tr(all ? "all_debug" : "visible"), width - 151, 4, 53, GOLD, () -> {
            send("", all ? "visible" : "all");
            archive = false;
            tasks.scroll.setValue(0);
            details.scroll.setValue(0);
            refreshElements();
        });
        if (ids.isEmpty()) {
            tasks.ids = List.of();
            text(this, tr("empty"), 0, height / 2, width, PAPER).centerH().setWidth(width);
            return;
        }
        tasks.attach(5, 31, divider - 9, height - 36);
        details.attach(divider + 9, 35, width - divider - 15, height - 70);
        addActions(selected, data.getCompound(selected));
    }

    /** Keep the viewport size set by onInit even when a pane is empty. */
    @Override public void alignWidgets() {}

    private void addActions(String id, CompoundTag row) {
        int x = divider + 8, w = width - x - 8;
        if (debug && row.contains("reset")) {
            int half = (w - 4) / 2;
            button(this, "resetTask", tr("reset_task"), x, height - 24, half, GOLD,
                    () -> send(id, row.getString("reset")));
            x += half + 4;
            w -= half + 4;
        }
        if (row.getBoolean("teamPlayback") && order(row) != 2) {
            text(this, tr("team_playback"), x, height - 19, w, GOLD).centerH().setWidth(w);
            return;
        }
        if ("locked".equals(row.getString("status"))) {
            text(this, tr("locked"), x, height - 19, w, GOLD).centerH().setWidth(w);
            return;
        }
        boolean ended = order(row) == 2;
        if (row.contains("ftbQuest")) {
            int half = (w - 4) / 2;
            button(this, "quest", tr("open_quest"), x, height - 24, half, GOLD,
                    () -> FTBQCompat.openQuest(row.getLong("ftbQuest")));
            x += half + 4;
            w -= half + 4;
        }
        String action = ended ? row.getBoolean("archived") ? "restore" : "archive"
                : row.getBoolean("tracked") ? "untrack" : tracked.isEmpty() ? "track" : "switch";
        button(this, action, tr(action), x, height - 24, w, CYAN, () -> send(id, ended ? "archive" : "track"));
    }

    private static void send(String id, String action) {
        FHNetwork.INSTANCE.sendToServer(new ObjectivePackets.Action(id, action));
    }

    private static void button(UILayer parent, String name, Component title, int x, int y, int w, int color, Runnable action) {
        var button = new TextButton(parent, title, CIcons.nop()) {
            @Override public boolean renderTitleInCenter() { return true; }
            @Override public void onClicked(MouseButton mouse) {
                if (mouse == MouseButton.LEFT) action.run();
            }
        };
        button.setName(name);
        button.setTextColor(Coloring.of(color));
        parent.add(button.setPosAndSize(x, y, w, 18));
    }

    private static TextField text(UILayer parent, Component value, int x, int y, int w, int color) {
        var field = new TextField(parent).setMaxWidth(Math.max(1, w)).setSpacing(12)
                .setColor(Coloring.of(color)).setText(value);
        field.setPos(x, y);
        parent.add(field);
        return field;
    }

    private static Item iconItem(CompoundTag entry) {
        var id = ResourceLocation.tryParse(entry.getString("icon"));
        var item = id == null ? Items.BOOK : BuiltInRegistries.ITEM.get(id);
        return item == Items.AIR ? Items.BOOK : item;
    }

    /** Each pane owns its clipping region. Its scrollbar stays outside the scrolling content. */
    private abstract class Pane extends SimpleLayer {
        final LayerScrollBar scroll = new LayerScrollBar(ObjectiveScreen.this, this);

        Pane(String name) {
            super(ObjectiveScreen.this);
            setName(name);
            scroll.setName(name + "Scroll");
            // Input uses the actual offset. Keep debug actions aligned even during fast scrolling.
            setSmoothScrollEnabled(false);
        }

        void attach(int x, int y, int w, int h) {
            ObjectiveScreen.this.add(setPosAndSize(x, y, w - 10, h));
            ObjectiveScreen.this.add(scroll.setPosAndSize(x + w - 8, y, 8, h));
        }

        @Override public void alignWidgets() {
            scroll.setValue(scroll.getValue());
        }
    }

    private final class TaskList extends Pane {
        private static final int STEP = 30;
        private List<String> ids = List.of();
        private boolean revealSelection;

        TaskList() {
            super("tasks");
            setScrollStep(STEP);
        }

        @Override public void addUIElements() {
            ids = entries();
            for (String id : ids) add(new TaskButton(id));
        }

        @Override public void alignWidgets() {
            align(2, false);
            if (revealSelection) {
                int top = ids.indexOf(selected) * STEP;
                scroll.setValue(Math.max(0, top + STEP - height));
                revealSelection = false;
            }
            super.alignWidgets();
        }

        /** One selectable row with the task icon, name, tracking marker and localized status. */
        private final class TaskButton extends Button {
            private final String id;
            private CompoundTag row;
            private String name, status;
            private int statusColor;

            TaskButton(String id) {
                super(TaskList.this);
                this.id = id;
                setSize(TaskList.this.width, STEP - 2);
                updateRow(data.getCompound(id));
            }

            private void updateRow(CompoundTag next) {
                if (row == null || !next.getString("icon").equals(row.getString("icon")))
                    icon = CIcons.getIcon(iconItem(next));
                row = next;
                title = Component.literal(row.getString("name"));
                name = getFont().plainSubstrByWidth(row.getString("name"), width - 30);
                String state = (row.getBoolean("tracked") ? "◆ " : "")
                        + (row.getBoolean("team") ? tr("team").getString() + " · " : "")
                        + tr(row.getString("status")).getString();
                status = getFont().plainSubstrByWidth(state, width - 30);
                statusColor = order(row) == 0 ? CYAN : 0xffadbcc4;
            }

            @Override public void getTooltip(TooltipBuilder tooltip) {
                if (!name.equals(row.getString("name"))) tooltip.accept(title);
            }

            @Override public void onClicked(MouseButton mouse) {
                if (mouse != MouseButton.LEFT || selected.equals(id)) return;
                selected = id;
                details.scroll.setValue(0);
                refreshElements();
            }

            @Override public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
                var next = data.getCompound(id);
                if (row != next) updateRow(next);
                boolean focus = selected.equals(id);
                if (focus || isMouseOver()) {
                    g.fill(x, y, x + w, y + h, focus ? 0xff34515e : 0xff263944);
                    if (focus) g.fill(x, y, x + 2, y + h, GOLD);
                }
                drawIcon(g, x + 6, y + 6, 16, 16);
                g.drawString(getFont(), name, x + 26, y + 4, focus ? GOLD : PAPER, false);
                g.drawString(getFont(), status, x + 26, y + 16, statusColor, false);
            }
        }
    }

    /** Wrapping text and trigger controls share the same scrollable coordinate space. */
    private final class Details extends Pane {
        Details() { super("details"); }

        @Override public void addUIElements() {
            var row = data.getCompound(selected);
            int y = paragraph(row.getString("name"), 0, GOLD);
            y = paragraph(row.getString("category"), y, CYAN);
            if (order(row) == 0 && (!row.getBoolean("team") || row.getBoolean("forceFocus"))) {
                addFocus(selected, row, y);
                y += 21;
            }
            y = paragraph(row.getString("description"), y + 3, PAPER);
            if (!row.getString("hint").isBlank()) {
                var note = new TextField(this) {
                    @Override public void drawBackground(GuiGraphics g, int x, int y, int w, int h) {
                        g.fill(x - 7, y - 5, x + w + 7, y + h + 5, 0xff223b45);
                        g.fill(x - 7, y - 5, x - 5, y + h + 5, CYAN);
                    }
                };
                int wrap = width - 14;
                note.setMinWidth(wrap).setMaxWidth(wrap).setSpacing(12).setColor(Coloring.of(PAPER))
                        .setText(tr("hint").copy().withStyle(style -> style.withColor(CYAN & 0xffffff))
                                .append("\n").append(Component.literal(row.getString("hint")).withStyle(s -> s.withColor(PAPER & 0xffffff))));
                note.setPos(7, y + 8);
                add(note);
                y += note.getHeight() + 18;
            }
            y = paragraph(row.getString("stage"), y + 5, GOLD);
            var lines = row.getList("lines", Tag.TAG_COMPOUND);
            if (!lines.isEmpty()) {
                y = paragraph(tr("conditions").getString(), y + 2, CYAN);
                conditions(selected, lines, 0, y);
            }
        }

        /** Keep the label clickable and show the server's mandatory setting as a read-only check. */
        private void addFocus(String id, CompoundTag row, int y) {
            boolean forced = row.getBoolean("forceFocus");
            var label = tr(forced ? "focus_forced" : "focus");
            var box = new CheckBox(this, CIcons.nop(), CIcons.getIcon(Component.literal("✓")), row.getBoolean("focus")) {
                @Override public void onSwitched() {
                    send(id, isChecked() ? "focus" : "unfocus");
                }

                @Override public void getTooltip(TooltipBuilder tooltip) {
                    tooltip.accept(tr("focus_tip"));
                }

                @Override public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
                    int color = forced ? GOLD : isMouseOver() ? PAPER : CYAN;
                    g.fill(x, y + 2, x + 13, y + 15, color);
                    g.fill(x + 1, y + 3, x + 12, y + 14, 0xff12212c);
                    super.render(g, x + 2, y + 4, 9, 9, hint);
                    g.drawString(getFont(), label, x + 18, y + 4, color, false);
                }
            };
            box.setName("focus");
            box.setEnabled(!forced);
            add(box.setPosAndSize(0, y, Math.min(width, getFont().width(label) + 20), 17));
        }

        private int paragraph(String value, int y, int color) {
            if (value.isBlank()) return y;
            return y + text(this, Component.literal(value), 0, y, width, color).getHeight() + 5;
        }

        private int conditions(String id, ListTag lines, int indent, int y) {
            for (Tag tag : lines) {
                var goal = (CompoundTag) tag;
                boolean done = goal.getBoolean("done");
                boolean force = debug && goal.contains("button"), reset = debug && goal.contains("reset");
                int controls = (force ? 48 : 0) + (reset ? 48 : 0);
                int room = width - indent - 22;
                boolean stacked = room - controls < 90;
                var slot = new ItemSlot(this, iconItem(goal).getDefaultInstance());
                slot.setPos(indent, y + 2);
                slot.setHoverOverlayEnabled(false);
                slot.setEnabled(false);
                add(slot);
                var line = Component.literal((done ? "✓ " : "") + label(goal));
                if (!goal.getString("progress").isBlank()) {
                    line.append(Component.literal("  " + goal.getString("progress")).withStyle(s -> s.withColor(CYAN & 0xffffff)));
                }
                int h = text(this, line, indent + 22, y + 5, stacked ? room : room - controls, done ? CYAN : PAPER).getHeight();
                int next = y + Math.max(22, h + 10);
                int by = stacked ? next : y + 1;
                if (force) button(this, "force", tr("force"), width - controls + 2, by, 46, GOLD,
                        () -> send(id, goal.getString("button")));
                if (reset) button(this, "reset", tr("reset"), width - 46, by, 46, GOLD,
                        () -> send(id, goal.getString("reset")));
                if (stacked && controls > 0) next += 21;
                int childIndent = width - indent > 125 ? indent + 12 : indent;
                y = conditions(id, goal.getList("children", Tag.TAG_COMPOUND), childIndent, next);
            }
            return y;
        }
    }

    @Override public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xff647681);
        g.fill(x, y, x + w, y + h, 0xff12212c);
        g.fill(x, y, x + w, y + 26, 0xff293d4b);
        if (entries().isEmpty()) return;
        g.fill(x, y + 26, x + divider, y + h, 0xff101c26);
        g.fill(x + divider, y + 26, x + divider + 1, y + h, 0xff465965);
        g.fill(x + divider + 1, y + h - 30, x + w, y + h, 0xff223542);
    }

    @Override public boolean onKeyPressed(int key, int scan, int mods) {
        if (FHKeyMappings.objectives.get().matches(key, scan)) { back(); return true; }
        return super.onKeyPressed(key, scan, mods);
    }
}
