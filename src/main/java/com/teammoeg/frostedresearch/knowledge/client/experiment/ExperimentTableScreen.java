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
package com.teammoeg.frostedresearch.knowledge.client.experiment;

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.HidesSidebarButtons;
import com.teammoeg.chorda.client.cui.base.MenuPrimaryLayer;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.compat.jei.JEICompat;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeClientState;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalButton;
import com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme;
import com.teammoeg.frostedresearch.knowledge.client.experiment.ExperimentTableViewPresenter.*;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableActionPacket;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableActionPacket.Action;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 实验台界面。左侧是材料、产物与背包；右侧列出队伍还需要在实验台完成的实验（每行带「构建实验空间」），
 * 选中的实验显示状态章、按「基本 / 特殊 / 人员」分组的场地检查、材料与产物，底部是进度和操作。
 * 场地检查来自服务端的实时推送；停止与改选需要第二次点击确认。所有判断仍在服务端。
 * <p>
 * The experiment table screen. It holds no items: materials and products stand on experiment benches in the world.
 * The list holds the experiments the team still needs at a table, each with a "build the experiment space" button,
 * and the chosen one shows its status stamp, the site checks grouped as base, special and researchers, the benches
 * with their materials and products, and progress and actions at the bottom. Site checks are pushed live by the
 * server; stopping and switching take a second click. The server still judges everything.
 */
public final class ExperimentTableScreen extends MenuPrimaryLayer<ExperimentTableMenu> implements HidesSidebarButtons {
    private static final int MIN_WIDTH = 320, MAX_WIDTH = 560, MIN_HEIGHT = 210, MAX_HEIGHT = 300, RIGHT = 8, LIST = 150;
    /**
     * Below this width beside the list the list folds into a ‹ › switcher.
     */
    private static final int WIDE = 430;
    /**
     * Tag and tool names show at most this many choices on hover.
     */
    private static final int MAX_CHOICES = 12;
    /**
     * Tone colours on paper: a held line, a special or researcher gap, a base gap.
     */
    static final int GREEN = 0xFF4F7D3F, AMBER = 0xFF9C6A1F, RED = KnowledgeUiTheme.RED;
    /**
     * Ticks a stop or switch waits for its second click.
     */
    private static final int CONFIRM_TICKS = 60;

    private List<Option> options = List.of();
    private int viewed;
    private long serial = -1;
    private int signature;
    private String confirm = "";
    private int confirmTicks;
    private View view = new View(List.of(), Optional.empty());
    private ExperimentTableBlockEntity.Status lastStatus;
    private long shownSecond;
    private final ListView list = new ListView(this);
    private final DetailView detail = new DetailView(this);

    public ExperimentTableScreen(ExperimentTableMenu menu) {
        super(menu);
        setTheme(KnowledgeUiTheme.INSTANCE);
    }

    static Component t(String key, Object... args) {
        return Component.translatable("gui.frostedresearch.experiment." + key, args);
    }

    @Override
    public boolean onInit() {
        var window = Minecraft.getInstance().getWindow();
        setSize(Mth.clamp(window.getGuiScaledWidth() - 16, MIN_WIDTH, MAX_WIDTH), Mth.clamp(window.getGuiScaledHeight() - 16, MIN_HEIGHT, MAX_HEIGHT));
        return super.onInit();
    }

    private ExperimentTableBlockEntity table() {
        return menu.getBlock();
    }

    private boolean wide() {
        return getWidth() - RIGHT - 8 >= WIDE;
    }

    /** Experiments the team still needs at a table, from the visible snapshot; the table's own target leads the list. */
    private void reloadOptions() {
        serial = KnowledgeClientState.serial();
        var data = new KnowledgeJournalData(KnowledgeClientState.snapshot());
        var table = table();
        List<Option> list = new ArrayList<>();
        for (var run : data.runs)
            if (run.open())
                for (var requirement : run.requirements())
                    if (requirement.experiment() && !requirement.satisfied() && requirement.playerRemaining() > 0) {
                        Component project = run.copies() > 1 ? run.title().copy().append(" · ").append(KnowledgeJournalData.runLabel(run)) : run.title();
                        list.add(new Option(run.id(), requirement.id(), requirement.title(), project, requirement.done(), requirement.count(),
                                requirement.duration(), requirement.setup(), data.tablesFor(run.id(), requirement.id()), requirement.method(), false));
                    }
        for (var project : data.projects) {
            if (project.labAssembly() && project.startStatus().equals("LEARNABLE")) {
                var task = project.requirements().get(0);
                list.add(new Option(project.id(), task.id(), task.title(), project.title(), task.done(), task.count(),
                        task.duration(), task.setup(), List.of(), task.method(), true));
            }
        }
        String boundRun = table.run() == null ? "" : table.run().toString();
        list.sort((a, b) -> Boolean.compare(b.is(boundRun, table.requirement()), a.is(boundRun, table.requirement())));
        Option previous = options.isEmpty() ? null : options.get(Math.floorMod(viewed, options.size()));
        options = List.copyOf(list);
        viewed = 0;
        for (int i = 0; i < options.size(); i++)
            if (previous != null && options.get(i).is(previous.run(), previous.requirement())) viewed = i;
        watch();
    }

    private Option option() {
        return options.isEmpty() ? null : options.get(Math.floorMod(viewed, options.size()));
    }

    /**
     * Subscribes to live checks of the experiment on view.
     */
    private void watch() {
        Option option = option();
        if (option == null || option.startProject()) ExperimentSitePreview.unwatchScreen(table().getBlockPos());
        else ExperimentSitePreview.watchScreen(table().getBlockPos(), UUID.fromString(option.run()), option.requirement());
    }

    void view(int index) {
        if (index == viewed || options.isEmpty()) return;
        viewed = Math.floorMod(index, options.size());
        confirm = "";
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
        watch();
        refresh();
    }

    void preview(Option option) {
        if (option == null || option.startProject()) return;
        var table = table();
        if (ExperimentSitePreview.previewing(table.getBlockPos(), UUID.fromString(option.run()), option.requirement())) {
            ExperimentSitePreview.endPreview(true);
            refresh();
            return;
        }
        ExperimentSitePreview.startPreview(table.getBlockPos(), UUID.fromString(option.run()), option.requirement(), option.title().getString());
        closeGui();
    }

    private void send(Action action, Option option) {
        FRNetwork.INSTANCE.sendToServer(new ExperimentTableActionPacket(table().getBlockPos(), action,
                option == null ? "" : option.run(), option == null ? "" : option.requirement()));
    }

    /**
     * Runs a destructive action on its second click within a few seconds.
     */
    private void confirmThen(String what, Runnable action) {
        if (confirm.equals(what) && confirmTicks > 0) {
            confirm = "";
            action.run();
        } else {
            confirm = what;
            confirmTicks = CONFIRM_TICKS;
        }
        refresh();
    }

    private Inputs inputs() {
        var table = table();
        long time = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
        Option option = option();
        var tableView = new Table(table.getBlockPos(), table.run() == null ? "" : table.run().toString(), table.requirement(), table.status(),
                table.reason(), table.progressAt(time), table.duration(), table.report().lines(), table.message());
        var scan = option == null || option.startProject() ? Optional.<com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSite.Scan>empty()
                : ExperimentSitePreview.screen(table.getBlockPos(), UUID.fromString(option.run()), option.requirement()).map(ExperimentSitePreview.Watched::scan);
        boolean previewing = option != null && !option.startProject() && ExperimentSitePreview.previewing(table.getBlockPos(), UUID.fromString(option.run()), option.requirement());
        return new Inputs(options, viewed, tableView, scan, previewing, confirmTicks > 0 ? confirm : "", time, System.currentTimeMillis() / 1000);
    }

    private JournalButton button(int x, int y, int width, int height, Component label, boolean quiet, Runnable action) {
        JournalButton button = new JournalButton(this, label, quiet, action);
        button.setPosAndSize(x, y, width, height);
        add(button);
        return button;
    }

    private static JournalButton apply(JournalButton button, ExperimentTableViewPresenter.Action action) {
        button.setEnabled(action.enabled());
        if (action.tooltip() != null && !action.tooltip().getString().isEmpty()) button.tooltip(action.tooltip());
        return button;
    }

    @Override
    public void addChildUIElements() {
        if (serial != KnowledgeClientState.serial()) reloadOptions();
        view = ExperimentTableViewPresenter.present(inputs());
        int right = getWidth() - RIGHT - 8;
        int top = 30, bottom = getHeight() - 8;
        int detailX = RIGHT, detailWidth = right;
        if (wide()) {
            list.setPosAndSize(RIGHT, top, LIST, bottom - top);
            add(list);
            detailX = RIGHT + LIST + 8;
            detailWidth = right - LIST - 8;
        } else if (options.size() > 1) {
            button(RIGHT, top, 18, 16, Component.literal("‹"), true, () -> view(viewed - 1));
            // Which experiment of how many is on view, between the arrows.
            button(RIGHT + 22, top, right - 44, 16, t("switcher", Math.floorMod(viewed, options.size()) + 1, options.size()), true, () -> {
            }).setEnabled(false);
            button(RIGHT + right - 18, top, 18, 16, Component.literal("›"), true, () -> view(viewed + 1));
            top += 20;
        } else top += 4;
        var shown = view.detail().orElse(null);
        int footer = bottom - 21;
        detail.setPosAndSize(detailX, top, detailWidth, footer - top - 4);
        add(detail);
        if (shown == null) return;
        Option option = option();
        int third = (detailWidth - 8) / 3;
        apply(button(detailX, footer, third, 19, shown.preview().label(), true, () -> preview(option)), shown.preview());
        var table = table();
        boolean bound = option != null && table.run() != null && option.is(table.run().toString(), table.requirement());
        if (!bound) {
            boolean switching = table.status() == ExperimentTableBlockEntity.Status.RUNNING || table.status() == ExperimentTableBlockEntity.Status.PAUSED;
            apply(button(detailX + third + 4, footer, detailWidth - third - 4, 19, shown.primary().label(), false,
                    () -> {
                        if (switching) confirmThen("select", () -> send(option.startProject() ? Action.SELECT_ASSEMBLY : Action.SELECT, option));
                        else send(option.startProject() ? Action.SELECT_ASSEMBLY : Action.SELECT, option);
                    }), shown.primary());
        } else {
            apply(button(detailX + third + 4, footer, third, 19, shown.primary().label(), false, () -> send(Action.START, option)), shown.primary());
            int stopX = detailX + 2 * third + 8, stopWidth = detailWidth - 2 * third - 8;
            var stop = shown.secondary().orElse(null);
            if (stop != null)
                apply(button(stopX, footer, stopWidth, 19, stop.label(), true, () -> confirmThen("stop", () -> send(Action.STOP, option))), stop);
            else
                button(stopX, footer, stopWidth, 19, t("stop"), true, () -> {
                }).setEnabled(false);
        }
    }

    @Override
    public void alignWidgets() {
    }

    @Override
    public void tick() {
        var table = table();
        if (confirmTicks > 0 && --confirmTicks == 0) {
            confirm = "";
            refresh();
        }
        Option option = option();
        var scan = option == null || option.startProject() ? Optional.empty() : ExperimentSitePreview.screen(table.getBlockPos(), UUID.fromString(option.run()), option.requirement())
                .map(ExperimentSitePreview.Watched::received);
        // Progress is drawn live; only what changes the layout or the words rebuilds the widgets.
        int now = Objects.hash(table.run(), table.requirement(), table.status(), table.reason(), table.message(), table.report(),
                KnowledgeClientState.serial(), Language.getInstance(), scan, viewed);
        if (now != signature) {
            signature = now;
            if (lastStatus != null && lastStatus != table.status())
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PUT, 0.8F));
            lastStatus = table.status();
            refresh();
        } else if (cycling() && System.currentTimeMillis() / 1000 != shownSecond) {
            // Tag names and icons turn over each second; the words change but the widgets stay.
            view = ExperimentTableViewPresenter.present(inputs());
        }
        shownSecond = System.currentTimeMillis() / 1000;
        super.tick();
    }

    private boolean cycling() {
        return view.detail().map(detail -> detail.groups().stream().anyMatch(group -> group.checks().stream().anyMatch(Check::cycles))).orElse(false);
    }

    @Override
    public void onClosed() {
        ExperimentSitePreview.unwatchScreen(table().getBlockPos());
        super.onClosed();
    }

    @Override
    public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        KnowledgeUiTheme.drawPaper(g, x, y, w, h);
        g.drawString(getFont(), Component.translatable("block.frostedresearch.experiment_table"), x + RIGHT, y + 12, KnowledgeUiTheme.INK, false);
        var table = table();
        Component state = switch (table.status()) {
            case IDLE -> t("header.idle");
            case PREPARING -> t("header.preparing");
            case RUNNING ->
                    t("header.running", Math.round(ExperimentTableViewPresenter.share(table.progressAt(time()), table.duration()) * 100));
            case PAUSED -> t("header.paused");
        };
        int color = switch (table.status()) {
            case RUNNING -> GREEN;
            case PAUSED -> AMBER;
            default -> KnowledgeUiTheme.MUTED;
        };
        g.drawString(getFont(), state, x + w - 8 - getFont().width(state), y + 12, color, false);
        KnowledgeUiTheme.rule(g, x + RIGHT, y + 24, w - RIGHT - 8);
    }

    private static long time() {
        return Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
    }

    static int toneColor(ExperimentReport.Tone tone) {
        return switch (tone) {
            case GOOD -> GREEN;
            case WARN -> AMBER;
            case BAD -> RED;
        };
    }

    /**
     * 左侧实验列表：每行一项实验，状态点、标题、项目与次数、迷你进度，以及行尾的「构建实验空间」。滚轮翻动。
     * The experiment list: a status dot, title, project and count, a mini progress bar and the site button per row.
     */
    private final class ListView extends UIElement {
        private static final int ROW = 30, BUTTON = 13;
        private int scroll;

        ListView(UIElement parent) {
            super(parent);
        }

        private int hovered() {
            if (!isMouseOver()) return -1;
            int index = (int) (getMouseY() / ROW) + scroll;
            return index >= 0 && index < view.rows().size() ? index : -1;
        }

        private boolean overButton() {
            return getMouseX() >= getWidth() - BUTTON - 2 && getMouseX() < getWidth() - 2
                    && Math.floorMod((int) getMouseY(), ROW) >= 3 && Math.floorMod((int) getMouseY(), ROW) < 3 + BUTTON;
        }

        @Override
        public boolean onMousePressed(MouseButton button) {
            int index = hovered();
            if (index < 0 || button != MouseButton.LEFT) return false;
            if (overButton()) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                preview(options.get(index));
            } else view(index);
            return true;
        }

        @Override
        public boolean onMouseScrolled(double delta) {
            if (!isMouseOver()) return false;
            int visible = Math.max(1, getHeight() / ROW);
            scroll = Mth.clamp(scroll - (int) Math.signum(delta), 0, Math.max(0, view.rows().size() - visible));
            return true;
        }

        @Override
        public void getTooltip(TooltipBuilder tooltip) {
            int index = hovered();
            if (index < 0) return;
            Row row = view.rows().get(index);
            if (overButton()) {
                tooltip.accept(t("preview.start"));
                tooltip.accept(t("preview.start.help").copy().withStyle(s -> s.withColor(KnowledgeUiTheme.MUTED)));
                return;
            }
            tooltip.accept(row.title());
            tooltip.accept(row.subtitle());
            tooltip.accept(t("row.state." + row.state().name().toLowerCase(java.util.Locale.ROOT)).copy()
                    .withStyle(s -> s.withColor(KnowledgeUiTheme.MUTED)));
        }

        @Override
        public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
            var font = getFont();
            if (view.rows().isEmpty()) {
                drawWrapped(g, t("empty"), x + 2, y + 2, w - 4, KnowledgeUiTheme.MUTED);
                return;
            }
            g.enableScissor(x, y, x + w, y + h);
            int hover = hovered();
            for (int i = scroll; i < view.rows().size() && (i - scroll) * ROW < h; i++) {
                Row row = view.rows().get(i);
                int top = y + (i - scroll) * ROW;
                if (row.viewed()) g.fill(x, top, x + w, top + ROW - 2, KnowledgeUiTheme.PAPER_DARK);
                else if (i == hover) g.fill(x, top, x + w, top + ROW - 2, 0x33786C57);
                int dot = switch (row.state()) {
                    case RUNNING_HERE, READY_HERE -> GREEN;
                    case PAUSED_HERE -> AMBER;
                    case PREPARING_HERE -> toneColor(row.tone());
                    case RUNNING_ELSEWHERE -> KnowledgeUiTheme.ACCENT;
                    case OPEN -> 0xFFB5A887;
                };
                g.fill(x + 3, top + 5, x + 8, top + 10, dot);
                int textWidth = w - 14 - BUTTON - 4;
                g.drawString(font, clip(row.title(), textWidth), x + 11, top + 4, KnowledgeUiTheme.INK, false);
                g.drawString(font, clip(row.subtitle(), textWidth), x + 11, top + 15, KnowledgeUiTheme.MUTED, false);
                if (row.progress() >= 0) {
                    g.fill(x + 11, top + ROW - 5, x + w - 4, top + ROW - 4, 0xFFC9BA94);
                    g.fill(x + 11, top + ROW - 5, x + 11 + (int) ((w - 15) * row.progress()), top + ROW - 4,
                            row.state() == RowState.PAUSED_HERE ? AMBER : row.state() == RowState.RUNNING_ELSEWHERE ? KnowledgeUiTheme.ACCENT : GREEN);
                }
                // The row's site button, the design's "build the experiment space" beside every experiment.
                int bx = x + w - BUTTON - 2, by = top + 3;
                boolean overThis = i == hover && overButton();
                g.fill(bx, by, bx + BUTTON, by + BUTTON, overThis ? KnowledgeUiTheme.PAPER : 0x55786C57);
                drawFrame(g, bx + 3, by + 3, BUTTON - 6, BUTTON - 6, overThis ? KnowledgeUiTheme.ACCENT : KnowledgeUiTheme.MUTED);
                g.fill(bx + BUTTON / 2, by + BUTTON / 2, bx + BUTTON / 2 + 1, by + BUTTON / 2 + 1, overThis ? KnowledgeUiTheme.ACCENT : KnowledgeUiTheme.MUTED);
            }
            g.disableScissor();
            int visible = Math.max(1, h / ROW);
            if (view.rows().size() > visible) {
                int thumb = Math.max(8, h * visible / view.rows().size());
                int offset = (h - thumb) * scroll / Math.max(1, view.rows().size() - visible);
                g.fill(x + w - 1, y, x + w, y + h, KnowledgeUiTheme.PAPER_DARK);
                g.fill(x + w - 1, y + offset, x + w, y + offset + thumb, KnowledgeUiTheme.MUTED);
            }
        }
    }

    /**
     * 详情：标题与状态章、场地标题与总色、分组的检查清单（悬停看怎么做）、提示语和进度条。写到物品的行带图标，
     * 标签与工具类型的名字和图标按秒轮换，悬停列出全部，点图标可在 JEI 查配方（右键查用途）。内容过长时滚轮翻动。
     * <p>
     * The detail: title and stamp, the site heading and colour, the grouped checklist with help on hover, a note and
     * the progress bar. Lines about items carry their icon; tag and tool names and icons turn over each second and list
     * everything that counts on hover, and clicking the icon looks it up in JEI (right click for uses). Long content
     * scrolls with the wheel.
     */
    private final class DetailView extends UIElement {
        /**
         * @param mark   标记的颜色，没有为 -1 / the mark's colour, or -1 for none
         * @param height 这一行的高度：带图标的行更高 / the row's height, taller with an icon
         */
        private record Painted(FormattedCharSequence text, int color, int indent, Component help, int mark,
                               String symbol,
                               ItemStack icon, List<Component> choices, int height) {
        }

        private final List<Painted> lines = new ArrayList<>();
        private int wrappedWidth = -1, scroll;
        private Detail wrapped;

        DetailView(UIElement parent) {
            super(parent);
        }

        private static final int HEADER = 36, PROGRESS = 16, LINE = 11, ICON_LINE = 18, ICON_X = 11, ICON_INDENT = 30;

        private void wrap(Detail detail, int width) {
            if (detail == wrapped && width == wrappedWidth) return;
            // Words that turn over each second keep the scroll; a different list starts at the top.
            boolean same = wrapped != null && shape(detail) == shape(wrapped) && Objects.equals(detail.note(), wrapped.note());
            wrapped = detail;
            wrappedWidth = width;
            if (!same) scroll = 0;
            lines.clear();
            var font = getFont();
            for (Group group : detail.groups()) {
                lines.add(new Painted(group.label().getVisualOrderText(), KnowledgeUiTheme.MUTED, 0, group.help(), -1, "", ItemStack.EMPTY, List.of(), LINE));
                for (Check check : group.checks()) {
                    int color = switch (check.mark()) {
                        case OK, INFO -> KnowledgeUiTheme.INK;
                        case HINT -> AMBER;
                        case FAIL ->
                                check.tier() == ExperimentReport.Tier.BASE || check.tier() == ExperimentReport.Tier.BENCH ? RED : AMBER;
                    };
                    int mark = switch (check.mark()) {
                        case OK -> GREEN;
                        case INFO -> KnowledgeUiTheme.MUTED;
                        case HINT, FAIL -> color;
                    };
                    String symbol = switch (check.mark()) {
                        case OK -> "✓";
                        case FAIL -> "✗";
                        case INFO -> "•";
                        case HINT -> "!";
                    };
                    boolean icon = !check.icon().isEmpty();
                    int indent = icon ? ICON_INDENT : 10;
                    boolean first = true;
                    for (FormattedCharSequence part : font.split(check.text(), Math.max(10, width - indent - 2))) {
                        lines.add(new Painted(part, color, indent, check.help(), first ? mark : -1, symbol,
                                first ? check.icon() : ItemStack.EMPTY, check.choices(), first && icon ? ICON_LINE : LINE));
                        first = false;
                    }
                }
                lines.add(new Painted(FormattedCharSequence.EMPTY, 0, 0, null, -1, "", ItemStack.EMPTY, List.of(), LINE));
            }
            if (!detail.note().getString().isEmpty())
                for (FormattedCharSequence part : font.split(detail.note(), Math.max(10, width)))
                    lines.add(new Painted(part, KnowledgeUiTheme.ACCENT, 0, null, -1, "", ItemStack.EMPTY, List.of(), LINE));
        }

        /**
         * The groups, their lines and which lines have icons, as one number.
         */
        private static int shape(Detail detail) {
            int hash = detail.groups().size();
            for (Group group : detail.groups())
                for (Check check : group.checks())
                    hash = hash * 31 + (check.icon().isEmpty() ? 1 : 2) + check.mark().ordinal() * 7;
            return hash;
        }

        private int listTop() {
            return HEADER + 4;
        }

        private int listHeight(Detail detail) {
            return getHeight() - listTop() - (detail.progress() >= 0 || detail.paused() ? PROGRESS : 0);
        }

        /**
         * The furthest the list scrolls: the last rows just fill the space.
         */
        private int maxScroll(int height) {
            int used = 0;
            for (int i = lines.size() - 1; i >= 0; i--) {
                used += lines.get(i).height();
                if (used > height) return i + 1;
            }
            return 0;
        }

        /**
         * The row under the mouse, or -1.
         */
        private int rowAt(int my, Detail detail) {
            int ly = listTop(), bottom = listTop() + listHeight(detail);
            if (my < ly || my >= bottom) return -1;
            for (int i = scroll; i < lines.size(); i++) {
                int next = ly + lines.get(i).height();
                if (my < next) return i;
                ly = next;
            }
            return -1;
        }

        @Override
        public boolean onMouseScrolled(double delta) {
            var detail = view.detail().orElse(null);
            if (detail == null || !isMouseOver()) return false;
            scroll = Mth.clamp(scroll - (int) Math.signum(delta) * 2, 0, maxScroll(listHeight(detail)));
            return true;
        }

        @Override
        public boolean onMousePressed(MouseButton button) {
            var detail = view.detail().orElse(null);
            if (detail == null || !isMouseOver()) return false;
            int index = rowAt((int) getMouseY(), detail);
            if (index < 0 || lines.get(index).icon().isEmpty()) return false;
            if (getMouseX() < ICON_X - 1 || getMouseX() > ICON_X + 17) return false;
            switch (button) {
                case LEFT -> JEICompat.showJEIFor(lines.get(index).icon());
                case RIGHT -> JEICompat.showJEIUsageFor(lines.get(index).icon());
                default -> {
                    return false;
                }
            }
            return true;
        }

        @Override
        public void getTooltip(TooltipBuilder tooltip) {
            var detail = view.detail().orElse(null);
            if (detail == null || !isMouseOver()) return;
            int my = (int) getMouseY();
            if (my < HEADER && getMouseX() > getWidth() - 70) {
                tooltip.accept(detail.stamp());
                return;
            }
            int index = rowAt(my, detail);
            if (index < 0) return;
            Painted line = lines.get(index);
            if (!line.choices().isEmpty()) {
                tooltip.accept(t("tag.list"));
                for (int i = 0; i < Math.min(MAX_CHOICES, line.choices().size()); i++)
                    tooltip.accept(Component.literal(" ").append(line.choices().get(i)).withStyle(ChatFormatting.GRAY));
                if (line.choices().size() > MAX_CHOICES)
                    tooltip.accept(t("tag.more", line.choices().size() - MAX_CHOICES).copy().withStyle(ChatFormatting.GRAY));
            }
            Component help = line.help();
            if (help != null && !help.getString().isEmpty()) tooltip.accept(help);
        }

        @Override
        public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
            var font = getFont();
            var detail = view.detail().orElse(null);
            if (detail == null) {
                drawWrapped(g, t("empty.detail"), x, y + 2, w, KnowledgeUiTheme.MUTED);
                return;
            }
            // Stamp: a framed status word, in the run's colour.
            Component stamp = detail.stamp();
            int stampColor = detail.stampTone().map(ExperimentTableScreen::toneColor).orElse(KnowledgeUiTheme.MUTED);
            int sw = font.width(stamp) + 8;
            drawFrame(g, x + w - sw, y, sw, 13, stampColor);
            g.drawString(font, stamp, x + w - sw + 4, y + 3, stampColor, false);
            g.drawString(font, clip(detail.title(), w - sw - 6), x, y + 2, KnowledgeUiTheme.INK, false);
            g.drawString(font, clip(detail.subtitle(), w), x, y + 14, KnowledgeUiTheme.MUTED, false);
            // Site heading with its colour chip.
            int siteColor = detail.siteTone().map(ExperimentTableScreen::toneColor).orElse(KnowledgeUiTheme.MUTED);
            g.drawString(font, clip(detail.siteHeader(), w / 2), x, y + 26, KnowledgeUiTheme.INK, false);
            if (!detail.siteState().getString().isEmpty()) {
                int stateWidth = font.width(detail.siteState());
                g.fill(x + w - stateWidth - 10, y + 27, x + w - stateWidth - 4, y + 33, siteColor);
                g.drawString(font, detail.siteState(), x + w - stateWidth, y + 26, siteColor, false);
            }
            KnowledgeUiTheme.rule(g, x, y + HEADER, w);

            wrap(detail, w - 3);
            int top = y + listTop(), height = listHeight(detail);
            scroll = Mth.clamp(scroll, 0, maxScroll(height));
            int hovered = isMouseOver() ? rowAt((int) getMouseY(), detail) : -1;
            g.enableScissor(x, top, x + w, top + height);
            int ly = top;
            for (int i = scroll; i < lines.size() && ly < top + height; i++) {
                Painted line = lines.get(i);
                int textY = ly + (line.height() - 8) / 2 - (line.height() == LINE ? 1 : 0);
                if (!line.icon().isEmpty()) {
                    if (i == hovered && getMouseX() >= ICON_X - 1 && getMouseX() <= ICON_X + 17)
                        g.fill(x + ICON_X - 1, ly, x + ICON_X + 17, ly + 18, 0x33FFFFFF);
                    g.renderFakeItem(line.icon(), x + ICON_X, ly + 1);
                }
                if (line.mark() != -1) g.drawString(font, line.symbol(), x + 1, textY, line.mark(), false);
                g.drawString(font, line.text(), x + line.indent(), textY, line.color(), false);
                ly += line.height();
            }
            g.disableScissor();
            int total = 0, before = 0;
            for (int i = 0; i < lines.size(); i++) {
                if (i < scroll) before += lines.get(i).height();
                total += lines.get(i).height();
            }
            if (total > height) {
                int thumb = Math.max(8, height * height / total);
                int offset = (height - thumb) * before / Math.max(1, total - height);
                offset = Math.min(offset, height - thumb);
                g.fill(x + w - 2, top, x + w - 1, top + height, KnowledgeUiTheme.PAPER_DARK);
                g.fill(x + w - 2, top + offset, x + w - 1, top + offset + thumb, KnowledgeUiTheme.MUTED);
            }
            if (detail.progress() >= 0 || detail.paused()) {
                int by = y + h - PROGRESS + 3;
                float share = live(detail);
                g.fill(x, by, x + w, by + 5, 0xFFC9BA94);
                int filled = (int) (w * share);
                if (detail.paused()) {
                    // Amber stripes while paused, so a stopped bar never reads as running.
                    for (int sx = 0; sx < filled; sx += 4)
                        g.fill(x + sx, by, x + Math.min(filled, sx + 2), by + 5, AMBER);
                } else g.fill(x, by, x + filled, by + 5, GREEN);
                Component text = detail.paused() ? detail.progressText() : liveText(detail, share);
                g.drawString(font, clip(text, w), x, by - 10, detail.paused() ? AMBER : KnowledgeUiTheme.MUTED, false);
            }
        }

        /**
         * Progress advanced every frame between syncs.
         */
        private float live(Detail detail) {
            var table = table();
            return detail.paused() || table.status() != ExperimentTableBlockEntity.Status.RUNNING ? Math.max(0, detail.progress())
                    : ExperimentTableViewPresenter.share(table.progressAt(time()), table.duration());
        }

        private Component liveText(Detail detail, float share) {
            var table = table();
            if (table.status() != ExperimentTableBlockEntity.Status.RUNNING) return detail.progressText();
            return t("progress.running", Math.round(share * 100), ExperimentTableViewPresenter.clock(table.duration() - table.progressAt(time())));
        }
    }

    private FormattedCharSequence clip(Component text, int width) {
        var font = getFont();
        if (font.width(text) <= width) return text.getVisualOrderText();
        return Language.getInstance().getVisualOrder(font.substrByWidth(text, Math.max(1, width - font.width("…"))));
    }

    private void drawWrapped(GuiGraphics g, Component text, int x, int y, int width, int color) {
        int line = 0;
        for (FormattedCharSequence part : getFont().split(text, Math.max(10, width)))
            g.drawString(getFont(), part, x, y + line++ * 11, color, false);
    }

    private static void drawFrame(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }
}
