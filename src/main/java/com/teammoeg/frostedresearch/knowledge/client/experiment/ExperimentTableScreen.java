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

import com.teammoeg.chorda.client.CInputHelper.Cursor;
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
import com.teammoeg.frostedresearch.knowledge.client.experiment.ExperimentTableViewPresenter.*;
import com.teammoeg.frostedresearch.knowledge.client.ui.FieldTrialPage;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalButton;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalDraw;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalIcons;
import com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme;
import com.teammoeg.frostedresearch.knowledge.experiment.CircuitQuestion;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableActionPacket;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableActionPacket.Action;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 实验台界面（寒冬学者实验日志簿主题）：左侧为进行中实验目录与「构建实验空间」按钮，中央装订书脊分隔右侧实时场地检查清单、
 * 实验桌材料与产物槽位、状态印章和带刻度进度条。全部判定仍由服务端权威执行。
 * <p>
 * Experiment table screen styled as a matching brass-bound field laboratory logbook. Preserves live server site pushes,
 * JEI icon lookups, wide/narrow responsiveness, and two-click confirmation for destructive actions.
 */
public final class ExperimentTableScreen extends MenuPrimaryLayer<ExperimentTableMenu> implements HidesSidebarButtons {
    private static final int MIN_WIDTH = 320, MAX_WIDTH = 560, MIN_HEIGHT = 216, MAX_HEIGHT = 310;
    private static final int PAD_X = 14, LIST_W = 152, SPINE_GAP = 22;
    /**
     * Below this content width the list folds into a ‹ › switcher.
     */
    private static final int WIDE = 420;
    /**
     * Tag and tool names show at most this many choices on hover.
     */
    private static final int MAX_CHOICES = 12;
    /**
     * Tone colours on paper: a held line, a special or researcher gap, a base gap.
     */
    static final int GREEN = KnowledgeUiTheme.PINE, AMBER = KnowledgeUiTheme.AMBER, RED = KnowledgeUiTheme.CRIMSON;
    /** Ticks a stop or switch waits for its second click. */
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
        setSize(Mth.clamp(window.getGuiScaledWidth() - 16, MIN_WIDTH, MAX_WIDTH),
                Mth.clamp(window.getGuiScaledHeight() - 16, MIN_HEIGHT, MAX_HEIGHT));
        return super.onInit();
    }

    private ExperimentTableBlockEntity table() {
        return menu.getBlock();
    }

    private boolean wide() {
        return getWidth() - PAD_X * 2 >= WIDE;
    }

    private int spineX() {
        return PAD_X + LIST_W + SPINE_GAP / 2;
    }

    /** Experiments the team still needs at a table, from the visible snapshot; the table's own target leads the list. */
    private void reloadOptions() {
        serial = KnowledgeClientState.serial();
        var data = new KnowledgeJournalData(KnowledgeClientState.snapshot());
        var table = table();
        List<Option> list = new ArrayList<>();
        for (var run : data.runs) {
            if (run.open()) {
                for (var requirement : run.requirements()) {
                    if ((requirement.experiment() && requirement.playerRemaining() > 0 || requirement.type().equals("observation") && requirement.duration() > 0) && !requirement.satisfied()) {
                        Component project = run.copies() > 1 ? run.title().copy().append(" · ").append(KnowledgeJournalData.runLabel(run)) : run.title();
                        Component title = requirement.title();
                        int done = requirement.done(), count = requirement.count();
                        List<ExperimentReport.Line> shortfalls = List.of();
                        if (requirement.setup() != null && requirement.setup().fieldTrial()) {
                            var trial = KnowledgeClientState.fieldTrials().getCompound(run.id());
                            shortfalls = missingEquipment(trial);
                            int question = trial.getInt("question");
                            if (question > 0 && question <= 3) {
                                title = FieldTrialPage.text("question", question, FieldTrialPage.text("q" + question + ".title"));
                                done = Integer.bitCount(trial.getInt("verified"));
                                count = CircuitQuestion.of(question).combinations();
                            }
                        }
                        list.add(new Option(run.id(), requirement.id(), title, project, done, count,
                                requirement.duration(), requirement.setup(), data.tablesFor(run.id(), requirement.id()), requirement.method(), shortfalls));
                    }
                }
            }
        }
        String boundRun = table.run() == null ? "" : table.run().toString();
        list.sort((a, b) -> Boolean.compare(b.is(boundRun, table.requirement()), a.is(boundRun, table.requirement())));
        Option previous = options.isEmpty() ? null : options.get(Math.floorMod(viewed, options.size()));
        options = List.copyOf(list);
        viewed = 0;
        for (int i = 0; i < options.size(); i++) {
            if (previous != null && options.get(i).is(previous.run(), previous.requirement())) viewed = i;
        }
        watch();
    }

    /** Preserve the item argument so a missing circuit part has the same JEI actions as normal supplies. */
    private static List<ExperimentReport.Line> missingEquipment(CompoundTag trial) {
        List<ExperimentReport.Line> missing = new ArrayList<>();
        for (Tag raw : trial.getList("shortfalls", Tag.TAG_COMPOUND)) {
            var part = (CompoundTag) raw;
            var id = ResourceLocation.tryParse(part.getString("item"));
            if (id != null && part.getInt("count") > 0)
                missing.add(new ExperimentReport.Line("prepare.short.item", List.of(ExperimentReport.Arg.item(id),
                        ExperimentReport.Arg.text(part.getInt("count"))), false, ExperimentReport.Tier.CREW));
        }
        return List.copyOf(missing);
    }

    private Option option() {
        return options.isEmpty() ? null : options.get(Math.floorMod(viewed, options.size()));
    }

    private void watch() {
        Option option = option();
        if (option == null) ExperimentSitePreview.unwatchScreen(table().getBlockPos());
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
        if (option == null) return;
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
                option == null ? "" : option.run(), option == null ? "" : option.requirement(),
                action == Action.PREPARE || action == Action.CANCEL_PREPARE || action == Action.STOP || action == Action.TAKE_OVER || action == Action.RETURN_TO_STAFF ? table().selection() : null));
    }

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
                table.reason(), table.progressAt(time), table.duration(), table.report().lines(), table.message(),
                new ExperimentTableViewPresenter.Preparation(table.preparationDone(), table.preparationTotal(), table.preparationReason(),
                        table.preparationShort(), table.preparationAvailability()));
        var scan = option == null ? Optional.<com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSite.Scan>empty()
                : ExperimentSitePreview.screen(table.getBlockPos(), UUID.fromString(option.run()), option.requirement()).map(ExperimentSitePreview.Watched::scan);
        boolean previewing = option != null && ExperimentSitePreview.previewing(table.getBlockPos(), UUID.fromString(option.run()), option.requirement());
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
        int innerW = getWidth() - PAD_X * 2;
        int top = 36, bottom = getHeight() - 14;
        int detailX = PAD_X, detailWidth = innerW;
        if (wide()) {
            list.setPosAndSize(PAD_X, top, LIST_W, bottom - top);
            add(list);
            detailX = PAD_X + LIST_W + SPINE_GAP;
            detailWidth = innerW - LIST_W - SPINE_GAP;
        } else if (options.size() > 1) {
            button(PAD_X, top, 18, 16, Component.literal("‹"), true, () -> view(viewed - 1));
            button(PAD_X + 21, top, innerW - 42, 16, t("switcher", Math.floorMod(viewed, options.size()) + 1, options.size()), true, () -> {
            }).setEnabled(false);
            button(PAD_X + innerW - 18, top, 18, 16, Component.literal("›"), true, () -> view(viewed + 1));
            top += 20;
        }
        var shown = view.detail().orElse(null);
        int footer = bottom - 20;
        // Cheat mode only: a started run on this table can skip its wait, from a row above the footer.
        var player = Minecraft.getInstance().player;
        Option viewedOption = option();
        var current = table();
        var trial = viewedOption == null ? new CompoundTag() : KnowledgeClientState.fieldTrials().getCompound(viewedOption.run());
        boolean field = viewedOption != null && (viewedOption.fieldTrial() ||
                trial.getBoolean("active") && viewedOption.requirement().equals(trial.getString("requirement")));
        boolean cheat = !field && shown != null && player != null && player.hasPermissions(2) && viewedOption != null && current.run() != null
                && viewedOption.is(current.run().toString(), current.requirement())
                && (current.status() == ExperimentTableBlockEntity.Status.RUNNING || current.status() == ExperimentTableBlockEntity.Status.PAUSED);
        detail.setPosAndSize(detailX, top, detailWidth, Math.max(40, footer - top - 4 - (cheat ? 22 : 0)));
        add(detail);
        if (cheat) button(detailX, footer - 22, detailWidth, 19, t("skip_wait"), true, () -> send(Action.SKIP, viewedOption))
                .tooltip(t("skip_wait.explain"));
        if (shown == null) return;
        Option option = option();
        int third = (detailWidth - 8) / 3;
        JournalButton previewBtn = apply(button(detailX, footer, third, 19, shown.preview().label(), true, () -> preview(option)), shown.preview());
        previewBtn.icon(JournalIcons.MINI_SITE_CUBE, 10);
        var table = table();
        boolean bound = option != null && table.run() != null && option.is(table.run().toString(), table.requirement());
        if (!bound) {
            boolean switching = table.status() == ExperimentTableBlockEntity.Status.RUNNING || table.status() == ExperimentTableBlockEntity.Status.PAUSED;
            JournalButton selectBtn = apply(button(detailX + third + 4, footer, detailWidth - third - 4, 19, shown.primary().label(), false,
                    () -> {
                        if (switching) confirmThen("select", () -> send(Action.SELECT, option));
                        else send(Action.SELECT, option);
                    }), shown.primary());
            if ("select".equals(confirm) && confirmTicks > 0) selectBtn.danger();
        } else if (field && !table.started()) {
            // A hand-built notebook experiment has no table site. The table can still authorize a staffed rig.
            var action = shown.secondary().orElse(null);
            if (action != null) {
                boolean preparing = table.preparing();
                var authorize = apply(button(detailX + third + 4, footer, detailWidth - third - 4, 19, action.label(), preparing,
                        () -> {
                            if (preparing) confirmThen("cancel_prepare", () -> send(Action.CANCEL_PREPARE, option));
                            else send(Action.PREPARE, option);
                        }), action);
                if ("cancel_prepare".equals(confirm) && confirmTicks > 0) authorize.danger();
            }
        } else {
            if (table.started() && (field || !table.rigStep().isEmpty())) {
                boolean manual = table.playerOperating();
                var handoff = button(detailX + third + 4, footer, third, 19, t(manual ? "return_staff" : "take_over"), false,
                        () -> send(manual ? Action.RETURN_TO_STAFF : Action.TAKE_OVER, option));
                handoff.tooltip(t("current_step", table.rigStep(), table.rigFault()));
            } else if (table.deviceSelected() && !table.preparing() && !table.started()) {
                boolean ready = table.report().lines().stream().noneMatch(line -> !line.ok() && line.tier() != com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Tier.CREW);
                button(detailX + third + 4, footer, third, 19, t("start"), false, () -> send(Action.START, option)).setEnabled(ready);
            } else apply(button(detailX + third + 4, footer, third, 19, shown.primary().label(), false, () -> send(Action.START, option)), shown.primary());
            int stopX = detailX + 2 * third + 8, stopWidth = detailWidth - 2 * third - 8;
            var stop = shown.secondary().orElse(null);
            boolean started = table.status() == ExperimentTableBlockEntity.Status.RUNNING || table.status() == ExperimentTableBlockEntity.Status.PAUSED;
            if (stop != null && started) {
                JournalButton stopBtn = apply(button(stopX, footer, stopWidth, 19, stop.label(), true,
                        () -> confirmThen("stop", () -> send(Action.STOP, option))), stop);
                if ("stop".equals(confirm) && confirmTicks > 0) stopBtn.danger();
            } else if (stop != null && table.preparing()) {
                // Calling the researchers off asks twice, like stopping a run.
                JournalButton cancelBtn = apply(button(stopX, footer, stopWidth, 19, stop.label(), true,
                        () -> confirmThen("cancel_prepare", () -> send(Action.CANCEL_PREPARE, option))), stop);
                if ("cancel_prepare".equals(confirm) && confirmTicks > 0) cancelBtn.danger();
            } else if (stop != null) {
                apply(button(stopX, footer, stopWidth, 19, stop.label(), true, () -> send(Action.PREPARE, option)), stop);
            } else {
                button(stopX, footer, stopWidth, 19, t("stop"), true, () -> {
                }).setEnabled(false);
            }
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
        var scan = option == null ? Optional.empty() : ExperimentSitePreview.screen(table.getBlockPos(), UUID.fromString(option.run()), option.requirement())
                .map(ExperimentSitePreview.Watched::received);
        int now = Objects.hash(table.rigStep(), table.rigFault(), table.playerOperating(), table.run(), table.requirement(), table.status(), table.reason(), table.message(), table.report(),
                KnowledgeClientState.serial(), Language.getInstance(), scan, viewed, table.preparationDone(), table.preparationTotal(),
                table.preparationReason(), table.preparationShort(), table.preparationAvailability());
        if (now != signature) {
            signature = now;
            if (lastStatus != null && lastStatus != table.status()) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PUT, 0.8F));
            }
            lastStatus = table.status();
            refresh();
        } else if (cycling() && System.currentTimeMillis() / 1000 != shownSecond) {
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
        if (wide()) {
            KnowledgeUiTheme.drawLedgerSpread(g, x, y, w, h, 0, spineX(), KnowledgeUiTheme.COVER_INSET);
        } else {
            KnowledgeUiTheme.drawPaper(g, x, y, w, h);
        }
        // Header strip with laboratory flask emblem, title, and angled table status stamp
        JournalIcons.EMBLEM_EXPERIMENT.draw(g, x + PAD_X, y + 12, 16, 16);
        g.drawString(getFont(), Component.translatable("block.frostedresearch.experiment_table"), x + PAD_X + 20, y + 16, KnowledgeUiTheme.INK, false);
        var table = table();
        Component state = switch (table.status()) {
            case IDLE -> t("header.idle");
            case PREPARING -> t("header.preparing");
            case RUNNING -> {
                Option bound = options.isEmpty() ? null : options.get(0);
                if (bound != null && bound.fieldTrial() && bound.is(String.valueOf(table.run()), table.requirement()))
                    yield FieldTrialPage.text("progress", bound.done(), bound.count());
                yield t("header.running", Math.round(ExperimentTableViewPresenter.share(table.progressAt(time()), table.duration()) * 100));
            }
            case PAUSED -> t("header.paused");
        };
        int color = switch (table.status()) {
            case RUNNING -> GREEN;
            case PAUSED -> AMBER;
            case PREPARING -> KnowledgeUiTheme.ACCENT;
            default -> KnowledgeUiTheme.MUTED;
        };
        int chipW = getFont().width(state) + 8;
        JournalDraw.chip(g, getFont(), state, x + w - PAD_X - chipW, y + 14, color);
        if (wide()) {
            JournalDraw.brassRule(g, x + PAD_X, y + 31, LIST_W);
            int rx = x + PAD_X + LIST_W + SPINE_GAP;
            JournalDraw.brassRule(g, rx, y + 31, (x + w - PAD_X) - rx);
        } else {
            JournalDraw.brassRule(g, x + PAD_X, y + 31, w - PAD_X * 2);
        }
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
     * 左侧实验列表：每行一项实验，状态点、标题、项目与次数、迷你进度条及行尾「构建实验空间」立方按钮。
     * Preserves {@code ROW = 30} and {@code BUTTON = 13} hit geometry.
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
        public Cursor getCursor() {
            return hovered() >= 0 ? Cursor.HAND : super.getCursor();
        }

        @Override
        public boolean onMousePressed(MouseButton button) {
            int index = hovered();
            if (index < 0 || button != MouseButton.LEFT) return false;
            if (overButton()) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                preview(options.get(index));
            } else {
                view(index);
            }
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
            tooltip.accept(t("row.state." + row.state().name().toLowerCase(Locale.ROOT)).copy()
                    .withStyle(s -> s.withColor(KnowledgeUiTheme.MUTED)));
        }

        @Override
        public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
            var font = getFont();
            if (view.rows().isEmpty()) {
                drawWrapped(g, t("empty"), x + 2, y + 4, w - 4, KnowledgeUiTheme.MUTED);
                return;
            }
            int visible = Math.max(1, h / ROW);
            boolean hasBar = view.rows().size() > visible;
            int cardW = w - (hasBar ? 5 : 0);
            g.enableScissor(x, y, x + w, y + h);
            int hover = hovered();
            for (int i = scroll; i < view.rows().size() && (i - scroll) * ROW < h; i++) {
                Row row = view.rows().get(i);
                int top = y + (i - scroll) * ROW;
                int dot = switch (row.state()) {
                    case RUNNING_HERE, READY_HERE -> GREEN;
                    case PAUSED_HERE -> AMBER;
                    case PREPARING_HERE -> toneColor(row.tone());
                    case RUNNING_ELSEWHERE -> KnowledgeUiTheme.ACCENT;
                    case OPEN -> 0xFFB0A082;
                };
                if (row.viewed()) {
                    JournalIcons.PAGE_CARD.draw(g, x, top, cardW, ROW - 1);
                    g.fill(x + 1, top + 2, x + 4, top + ROW - 3, dot);
                } else {
                    if (i == hover) g.fill(x + 1, top, x + cardW - 1, top + ROW - 2, KnowledgeUiTheme.HOVER_WASH);
                    g.fill(x + 3, top + ROW - 1, x + cardW - 3, top + ROW, KnowledgeUiTheme.RULE_FAINT);
                }
                JournalDraw.statusPip(g, x + 5, top + 6, dot);
                int textWidth = w - 16 - BUTTON - 4;
                g.drawString(font, clip(row.title(), textWidth), x + 13, top + 4, KnowledgeUiTheme.INK, false);
                g.drawString(font, clip(row.subtitle(), textWidth), x + 13, top + 15, KnowledgeUiTheme.MUTED, false);
                if (row.progress() >= 0) {
                    int barW = Math.max(12, cardW - 18);
                    g.fill(x + 13, top + ROW - 5, x + 13 + barW, top + ROW - 3, KnowledgeUiTheme.PAPER_DARK);
                    int fillCol = row.state() == RowState.PAUSED_HERE ? AMBER
                            : row.state() == RowState.RUNNING_ELSEWHERE ? KnowledgeUiTheme.ACCENT : GREEN;
                    g.fill(x + 13, top + ROW - 5, x + 13 + (int) (barW * row.progress()), top + ROW - 3, fillCol);
                }
                // "Build experiment space" cube button at exact right edge (x + w - BUTTON - 2, top + 3)
                int bx = x + w - BUTTON - 2, by = top + 3;
                boolean overThis = i == hover && overButton();
                KnowledgeUiTheme.drawPaperButton(g, bx, by, BUTTON, BUTTON, overThis, true);
                JournalIcons.MINI_SITE_CUBE.draw(g, bx + 1, by + 1, 11, 11);
            }
            g.disableScissor();
            if (hasBar) {
                JournalDraw.scrollbar(g, x + w - 4, y + 1, h - 2, scroll, Math.max(1, view.rows().size() - visible),
                        visible / (float) view.rows().size());
            }
        }
    }

    /**
     * 右侧实验详情页：标题与倾斜印章、场地状态横幅、分组检查清单（物品挂载黄铜槽位，支持 JEI 查配方/用途）和进度刻度条。
     */
    private final class DetailView extends UIElement {
        private record Painted(FormattedCharSequence text, int color, int indent, Component help, int mark,
                               String symbol, ItemStack icon, List<Component> choices, int height, boolean groupHeader) {
        }

        private final List<Painted> lines = new ArrayList<>();
        private int wrappedWidth = -1, scroll;
        private Detail wrapped;

        DetailView(UIElement parent) {
            super(parent);
        }

        private static final int HEADER = 42, PROGRESS = 20, LINE = 12, ICON_LINE = 20, ICON_X = 11, ICON_INDENT = 33;

        private void wrap(Detail detail, int width) {
            if (detail == wrapped && width == wrappedWidth) return;
            boolean same = wrapped != null && shape(detail) == shape(wrapped) && Objects.equals(detail.note(), wrapped.note());
            wrapped = detail;
            wrappedWidth = width;
            if (!same) scroll = 0;
            lines.clear();
            var font = getFont();
            for (Group group : detail.groups()) {
                lines.add(new Painted(group.label().getVisualOrderText(), KnowledgeUiTheme.BRASS_DARK, 2, group.help(),
                        -1, "", ItemStack.EMPTY, List.of(), LINE + 2, true));
                for (Check check : group.checks()) {
                    int color = switch (check.mark()) {
                        case OK, INFO -> KnowledgeUiTheme.INK;
                        case HINT -> AMBER;
                        case FAIL -> check.tier() == ExperimentReport.Tier.BASE || check.tier() == ExperimentReport.Tier.BENCH ? RED : AMBER;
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
                    int indent = icon ? ICON_INDENT : 11;
                    boolean first = true;
                    for (FormattedCharSequence part : JournalDraw.wrap(font, check.text(), Math.max(10, width - indent - 4))) {
                        lines.add(new Painted(part, color, indent, check.help(), first ? mark : -1, symbol,
                                first ? check.icon() : ItemStack.EMPTY, check.choices(), first && icon ? ICON_LINE : LINE, false));
                        first = false;
                    }
                }
                lines.add(new Painted(FormattedCharSequence.EMPTY, 0, 0, null, -1, "", ItemStack.EMPTY, List.of(), 6, false));
            }
            if (!detail.note().getString().isEmpty()) {
                for (FormattedCharSequence part : JournalDraw.wrap(font, detail.note(), Math.max(10, width - 4))) {
                    lines.add(new Painted(part, KnowledgeUiTheme.ACCENT, 2, null, -1, "", ItemStack.EMPTY, List.of(), LINE, false));
                }
            }
        }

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
            return Math.max(16, getHeight() - listTop() - (detail.progress() >= 0 || detail.paused() ? PROGRESS : 0));
        }

        private int maxScroll(int height) {
            int used = 0;
            for (int i = lines.size() - 1; i >= 0; i--) {
                used += lines.get(i).height();
                if (used > height) return i + 1;
            }
            return 0;
        }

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
            if (getMouseX() < ICON_X - 1 || getMouseX() > ICON_X + 19) return false;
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
            if (my < HEADER && getMouseX() > getWidth() - 74) {
                tooltip.accept(detail.stamp());
                return;
            }
            int index = rowAt(my, detail);
            if (index < 0) return;
            Painted line = lines.get(index);
            // 不同模组常有同名的板和锭，名字只写一遍。 Several mods give their plate or ingot the same name; write it once.
            var names = line.choices().stream().map(Component::getString).distinct().toList();
            if (names.size() > 1) {
                tooltip.accept(t("tag.list"));
                for (int i = 0; i < Math.min(MAX_CHOICES, names.size()); i++) {
                    tooltip.accept(Component.literal(" " + names.get(i)).withStyle(ChatFormatting.GRAY));
                }
                if (names.size() > MAX_CHOICES) {
                    tooltip.accept(t("tag.more", names.size() - MAX_CHOICES).copy().withStyle(ChatFormatting.GRAY));
                }
            }
            Component help = line.help();
            if (help != null && !help.getString().isEmpty()) tooltip.accept(help);
        }

        @Override
        public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
            var font = getFont();
            var detail = view.detail().orElse(null);
            if (detail == null) {
                var review = ExperimentTableBlockEntity.reviewMessage(table().message());
                if (review.isEmpty() && view.rows().isEmpty()) return; // the empty list already says where experiments come from
                Component note = review.orElseGet(() -> t("empty.detail"));
                int height = Math.max(46, JournalDraw.wrap(getFont(), note, w - 20).size() * getFont().lineHeight + 20);
                JournalDraw.pinnedCard(g, x, y + 6, w, height, JournalIcons.PIN_BRASS);
                drawWrapped(g, note, x + 10, y + 16, w - 20, KnowledgeUiTheme.MUTED);
                return;
            }

            // Title + tilted archival status stamp
            Component stamp = detail.stamp();
            int stampColor = detail.stampTone().map(ExperimentTableScreen::toneColor).orElse(KnowledgeUiTheme.MUTED);
            int sw = JournalDraw.stamp(g, font, stamp, x + w - 2, y + 1, stampColor, -2.5f);
            g.drawString(font, clip(detail.title(), Math.max(20, w - sw - 8)), x, y + 1, KnowledgeUiTheme.INK, false);
            g.drawString(font, clip(detail.subtitle(), Math.max(20, w - sw - 8)), x, y + 13, KnowledgeUiTheme.MUTED, false);

            // Site summary banner strip
            int siteColor = detail.siteTone().map(ExperimentTableScreen::toneColor).orElse(KnowledgeUiTheme.MUTED);
            int stripY = y + 25;
            JournalIcons.PAGE_RECESS.draw(g, x, stripY, w, 16);
            g.drawString(font, clip(detail.siteHeader(), w / 2 + 12), x + 5, stripY + 4, KnowledgeUiTheme.INK, false);
            if (!detail.siteState().getString().isEmpty()) {
                int stateW = font.width(detail.siteState()) + 10;
                JournalDraw.chip(g, font, detail.siteState(), x + w - stateW - 2, stripY + 2, siteColor);
            }

            wrap(detail, w - 6);
            int top = y + listTop(), height = listHeight(detail);
            scroll = Mth.clamp(scroll, 0, maxScroll(height));
            int hovered = isMouseOver() ? rowAt((int) getMouseY(), detail) : -1;
            g.enableScissor(x, top, x + w, top + height);
            int ly = top;
            for (int i = scroll; i < lines.size() && ly < top + height; i++) {
                Painted line = lines.get(i);
                if (line.groupHeader()) {
                    g.drawString(font, line.text(), x + line.indent(), ly + 1, line.color(), false);
                    g.fill(x + 2, ly + line.height() - 2, x + w - 8, ly + line.height() - 1, KnowledgeUiTheme.RULE);
                    ly += line.height();
                    continue;
                }
                int textY = ly + (line.height() - 8) / 2;
                if (!line.icon().isEmpty()) {
                    int sx = x + ICON_X, sy = ly + 1;
                    JournalIcons.SLOT.draw(g, sx, sy, 18, 18);
                    if (i == hovered && getMouseX() >= ICON_X - 1 && getMouseX() <= ICON_X + 19) {
                        g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x44FFF8DC);
                    }
                    g.renderFakeItem(line.icon(), sx + 1, sy + 1);
                }
                if (line.mark() != -1) g.drawString(font, line.symbol(), x + 2, textY, line.mark(), false);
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
                JournalDraw.scrollbar(g, x + w - 4, top + 1, height - 2, before, Math.max(1, total - height),
                        height / (float) total);
            }

            if (detail.progress() >= 0 || detail.paused()) {
                int by = y + h - 8;
                float share = live(detail);
                Component text = detail.paused() ? detail.progressText() : liveText(detail, share);
                if (table().targetMb() > 0 && option() != null && option().is(String.valueOf(table().run()), table().requirement())) {
                    share = ExperimentTableViewPresenter.share(table().deliveredMb(), table().targetMb());
                    text = t("progress.water", table().deliveredMb(), table().targetMb());
                    if (detail.paused()) text = text.copy().append(" · ").append(detail.progressText());
                }
                if (option() != null && option().is(String.valueOf(table().run()), table().requirement())) {
                    if (!table().rigFault().isEmpty()) text = Component.literal(table().rigFault()).append(" · ").append(text);
                    else if (!table().rigStep().isEmpty()) text = Component.literal(table().rigStep()).append(" · ").append(text);
                }
                g.drawString(font, clip(text, w), x, by - 11, detail.paused() ? AMBER : KnowledgeUiTheme.MUTED, false);
                JournalDraw.progressBar(g, x, by, w, 7, share, detail.paused() ? AMBER : GREEN, detail.paused());
            }
        }

        private float live(Detail detail) {
            var table = table();
            if (option() != null && option().fieldTrial()) return detail.progress();
            return detail.paused() || table.status() != ExperimentTableBlockEntity.Status.RUNNING ? Math.max(0, detail.progress())
                    : ExperimentTableViewPresenter.share(table.progressAt(time()), table.duration());
        }

        private Component liveText(Detail detail, float share) {
            var table = table();
            if (option() != null && option().fieldTrial()) return detail.progressText();
            if (table.status() != ExperimentTableBlockEntity.Status.RUNNING) return detail.progressText();
            return t("progress.running", Math.round(share * 100), ExperimentTableViewPresenter.clock(table.duration() - table.progressAt(time())));
        }
    }

    private FormattedCharSequence clip(Component text, int width) {
        return JournalDraw.clip(getFont(), text, width);
    }

    private void drawWrapped(GuiGraphics g, Component text, int x, int y, int width, int color) {
        int line = 0;
        for (FormattedCharSequence part : JournalDraw.wrap(getFont(), text, Math.max(10, width))) {
            g.drawString(getFont(), part, x, y + line++ * 11, color, false);
        }
    }
}
