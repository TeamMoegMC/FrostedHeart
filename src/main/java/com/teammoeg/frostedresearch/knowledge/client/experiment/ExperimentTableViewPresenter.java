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

import com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Tier;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Tone;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSite;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity.Status;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * 实验台界面的展示器：把可选实验、实验台状态和场地检查整理成列表行与详情，不读客户端状态，GameTest 可直接调用。
 * <p>
 * Presenter for the experiment table screen: turns the experiments to choose from, the table's state and the site
 * check into list rows and a detail view. It reads no client state, so GameTests can call it.
 */
public final class ExperimentTableViewPresenter {
    private ExperimentTableViewPresenter() {
    }

    /**
     * One experiment the team still needs at a table.
     */
    public record Option(String run, String requirement, Component title, Component project, int done, int count,
                         int duration,
                         KnowledgeJournalData.Experiment setup, List<KnowledgeJournalData.Table> tables,
                         Component method, List<Line> shortfalls) {
        public boolean is(String run, String requirement) {
            return this.run.equals(run) && this.requirement.equals(requirement);
        }

        /** Field trials count verified states, even while the table owns the controls. */
        public boolean fieldTrial() {
            return setup != null && setup.fieldTrial();
        }
    }

    /**
     * 这张实验台的现状。 / This table as it stands.
     *
     * @param run      绑定的研究记录，没有为空串 / the chosen run, or empty
     * @param progress 已推算到当前时刻的进度 / progress advanced to now
     */
    public record Table(BlockPos pos, String run, String requirement, Status status, String reason, int progress,
                        int duration,
                        List<Line> report, String message, Preparation preparation) {
        public boolean bound(Option option) {
            return option != null && option.is(run, requirement);
        }
    }

    /**
     * 研究所研究员布置这张实验台的实验空间的现状。 / The institute's preparation of the table's site.
     *
     * @param total        单元总数，没有布置时为 0 / units in all, 0 when there is none
     * @param reason       暂停的原因，进行中为空 / why it is held up, empty while it goes on
     * @param shortfalls   到目前为止领不到或放不下的 / what could not be had or put down so far
     * @param availability 现在能否请研究员来：空表示可以，否则是原因 / whether researchers could come now: empty, or why not
     */
    public record Preparation(int done, int total, String reason, List<Line> shortfalls, String availability) {
        public static final Preparation NONE = new Preparation(0, 0, "", List.of(), "no_institute");

        public Preparation {
            shortfalls = List.copyOf(shortfalls);
        }

        public boolean active() {
            return total > 0 || !reason.isEmpty();
        }
    }

    /**
     * @param viewed   正在查看的实验序号 / index of the experiment on view
     * @param scan     服务端对查看中的实验的实时检查 / the server's live check of the experiment on view, if any
     * @param confirm  待确认的操作：{@code stop}、{@code select}，或空串 / the action awaiting a second click, or empty
     * @param gameTime 当前游戏刻，推算其他实验台的进度 / game time now, to advance other tables' progress
     * @param second   当前的秒数，标签名与图标按它轮换 / the current second, which tag names and icons cycle by
     */
    public record Inputs(List<Option> options, int viewed, Table table, Optional<ExperimentSite.Scan> scan,
                         boolean previewing,
                         String confirm, long gameTime, long second) {
    }

    /**
     * How a list row reads at a glance.
     */
    public enum RowState {RUNNING_HERE, PAUSED_HERE, READY_HERE, PREPARING_HERE, RUNNING_ELSEWHERE, OPEN}

    public record Row(Component title, Component subtitle, RowState state, Tone tone, float progress, boolean viewed,
                      boolean here) {
    }

    /**
     * How a checklist line is marked: holds, fails, only explains what is needed, or points out a bench that does not count.
     */
    public enum Mark {OK, FAIL, INFO, HINT}

    /**
     * 检查清单的一行：文字、标记、决定失败颜色的分级、悬停说明；写到物品的行还有图标，标签或工具类型的行有可选的全部物品。
     * A checklist line: text, its mark, the tier that colours a failure and the help shown on hover. A line about an
     * item has its icon, and a tag or tool line lists everything that counts.
     */
    public record Check(Component text, Mark mark, Tier tier, Component help, ItemStack icon, List<Component> choices) {
        public Check(Component text, Mark mark, Tier tier, Component help) {
            this(text, mark, tier, help, ItemStack.EMPTY, List.of());
        }

        public Check {
            choices = List.copyOf(choices);
        }

        /**
         * Whether the text or the icon changes from second to second.
         */
        public boolean cycles() {
            return !choices.isEmpty();
        }
    }

    /**
     * A group of the checklist, with help for its heading.
     */
    public record Group(Component label, List<Check> checks, Component help) {
        public Group(Component label, List<Check> checks) {
            this(label, checks, Component.empty());
        }
    }

    /**
     * A button's label, whether it is enabled and its tooltip.
     */
    public record Action(Component label, boolean enabled, Component tooltip) {
    }

    /**
     * @param stampTone 状态章的颜色；空表示中性 / the stamp's colour, empty for neutral
     * @param siteTone  场地总色；没有场地为空 / the site's colour, empty without a site
     * @param progress  进度比例，未开始为 -1 / progress share, -1 before a run starts
     */
    public record Detail(Component title, Component subtitle, Component stamp, Optional<Tone> stampTone,
                         Component siteHeader,
                         Optional<Tone> siteTone, Component siteState, List<Group> groups, Component note,
                         float progress,
                         Component progressText, boolean paused, Action preview, Action primary,
                         Optional<Action> secondary) {
    }

    public record View(List<Row> rows, Optional<Detail> detail) {
    }

    static Component t(String key, Object... args) {
        return Component.translatable("gui.frostedresearch.experiment." + key, args);
    }

    public static View present(Inputs inputs) {
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < inputs.options().size(); i++)
            rows.add(row(inputs, inputs.options().get(i), i == inputs.viewed()));
        Option viewed = inputs.options().isEmpty() ? null : inputs.options().get(Math.floorMod(inputs.viewed(), inputs.options().size()));
        return new View(List.copyOf(rows), Optional.ofNullable(viewed).map(option -> detail(inputs, option)));
    }

    private static Row row(Inputs inputs, Option option, boolean viewed) {
        Table table = inputs.table();
        boolean here = table.bound(option);
        Component subtitle = t("row.subtitle", option.project(), option.done(), option.count());
        RowState state;
        float progress = -1;
        Tone tone = Tone.GOOD;
        if (here) {
            tone = ExperimentReport.tone(table.report());
            state = switch (table.status()) {
                case RUNNING -> RowState.RUNNING_HERE;
                case PAUSED -> RowState.PAUSED_HERE;
                default -> table.report().stream().allMatch(Line::ok) ? RowState.READY_HERE : RowState.PREPARING_HERE;
            };
            if (table.status() == Status.RUNNING || table.status() == Status.PAUSED)
                progress = share(table.progress(), table.duration());
            else if (table.preparation().active()) progress = share(table.preparation().done(), table.preparation().total());
        } else {
            var elsewhere = option.tables().stream().filter(other -> !other.pos().equals(table.pos()) && other.started()).findFirst();
            state = elsewhere.isPresent() ? RowState.RUNNING_ELSEWHERE : RowState.OPEN;
            if (elsewhere.isPresent())
                progress = share(elsewhere.get().progressAt(inputs.gameTime()), elsewhere.get().duration());
        }
        if (option.fieldTrial() && (state == RowState.RUNNING_HERE || state == RowState.PAUSED_HERE || state == RowState.RUNNING_ELSEWHERE))
            progress = share(option.done(), option.count());
        return new Row(option.title(), subtitle, state, tone, progress, viewed, here);
    }

    private static Detail detail(Inputs inputs, Option option) {
        Table table = inputs.table();
        boolean bound = table.bound(option);
        boolean started = bound && (table.status() == Status.RUNNING || table.status() == Status.PAUSED);
        Component subtitle = option.fieldTrial() ? option.project()
                : t("detail.subtitle", option.project(), option.done(), option.count(), clock(option.duration()));

        // Site lines: the live check when there is one, else the table's last report, else the definition's needs.
        List<Line> site;
        boolean measured = true;
        if (inputs.scan().isPresent()) site = inputs.scan().get().lines();
        else if (bound) site = table.report().stream().filter(Line::site).toList();
        else {
            site = option.setup() == null ? List.of() : option.setup().needs();
            measured = false;
        }
        boolean hasSite = option.setup() != null && option.setup().hasSite() || inputs.scan().flatMap(ExperimentSite.Scan::box).isPresent();
        Component header = hasSite ? siteHeader(option, inputs.scan()) : t("detail.no_site");
        Optional<Tone> siteTone = hasSite && measured ? Optional.of(ExperimentReport.tone(site)) : Optional.empty();
        Component siteState = siteTone.map(tone -> t("tone." + tone.name().toLowerCase(Locale.ROOT))).orElse(hasSite ? t("tone.unchecked") : Component.empty());

        int step = (int) Math.floorMod(inputs.second(), 1 << 30);
        List<Group> groups = new ArrayList<>();
        if (option.fieldTrial()) {
            List<Check> equipment = new ArrayList<>();
            for (Line line : option.shortfalls()) equipment.add(check(line, true, step));
            equipment.add(new Check(Component.translatable("field.frostedresearch.staff_materials"), Mark.INFO, Tier.CREW, Component.empty()));
            groups.add(new Group(Component.translatable("field.frostedresearch.staff_site"), List.copyOf(equipment)));
        }
        for (Tier tier : List.of(Tier.BASE, Tier.SPECIAL, Tier.CREW)) {
            List<Check> checks = new ArrayList<>();
            for (Line line : site) if (line.tier() == tier) checks.add(check(line, measured, step));
            if (!checks.isEmpty())
                groups.add(new Group(t("tier." + tier.name().toLowerCase(Locale.ROOT)), List.copyOf(checks)));
        }
        // Benches: the live check, else the table's own report, else what the definition asks for.
        List<Line> benches;
        if (inputs.scan().isPresent())
            benches = inputs.scan().get().lines().stream().filter(line -> line.tier() == Tier.BENCH).toList();
        else if (bound) benches = table.report().stream().filter(line -> line.tier() == Tier.BENCH).toList();
        else
            benches = option.setup() == null ? List.of() : option.setup().needs().stream().filter(line -> line.tier() == Tier.BENCH).toList();
        if (!benches.isEmpty()) {
            Line head = benches.get(0);
            boolean headed = heading(head);
            List<Check> checks = new ArrayList<>();
            for (Line line : headed ? benches.subList(1, benches.size()) : benches)
                checks.add(check(line, measured, step));
            groups.add(new Group(headed ? t("group.benches", head.component()) : t("group.benches.plain"), List.copyOf(checks), t("group.benches.help")));
        }
        Preparation preparation = bound && !started ? table.preparation() : Preparation.NONE;
        if (preparation.active() && !preparation.shortfalls().isEmpty()) {
            List<Check> checks = new ArrayList<>();
            for (Line line : preparation.shortfalls()) checks.add(check(line, true, step));
            groups.add(new Group(t("group.prepare"), List.copyOf(checks), t("group.prepare.help")));
        }

        Component stamp;
        Optional<Tone> stampTone;
        if (!bound) {
            boolean elsewhere = option.tables().stream().anyMatch(other -> !other.pos().equals(table.pos()) && other.started());
            stamp = t(elsewhere ? "stamp.elsewhere" : "stamp.open");
            stampTone = Optional.empty();
        } else switch (table.status()) {
            case RUNNING -> {
                stamp = t("stamp.running");
                stampTone = Optional.of(Tone.GOOD);
            }
            case PAUSED -> {
                stamp = t("stamp.paused");
                stampTone = Optional.of(Tone.WARN);
            }
            default -> {
                boolean ready = table.report().stream().allMatch(Line::ok);
                if (preparation.active()) {
                    stamp = t("stamp.site_preparing");
                    stampTone = Optional.of(Tone.WARN);
                } else {
                    stamp = t(ready ? "stamp.ready" : "stamp.preparing");
                    stampTone = Optional.of(ready ? Tone.GOOD : ExperimentReport.tone(table.report()) == Tone.BAD ? Tone.BAD : Tone.WARN);
                }
            }
        }

        float progress = started ? share(table.progress(), table.duration()) : -1;
        Component progressText = Component.empty();
        boolean paused = bound && table.status() == Status.PAUSED;
        if (started && !paused)
            progressText = t("progress.running", Math.round(progress * 100), clock(table.duration() - table.progress()));
        else if (paused)
            progressText = t("progress.paused", reason(table));
        else if (preparation.active()) {
            progress = share(preparation.done(), preparation.total());
            paused = !preparation.reason().isEmpty();
            progressText = paused ? t("prepare.paused", reasonText(preparation.reason()))
                    : t("prepare.progress", preparation.done(), preparation.total());
        }
        if (option.fieldTrial() && started) {
            progress = share(option.done(), option.count());
            if (!paused) progressText = Component.translatable("field.frostedresearch.progress", option.done(), option.count());
        }
        boolean products = option.setup() != null && !option.setup().results().isEmpty();
        String message = (table.message().equals("completed") || table.message().equals("completed_away")) && products
                ? table.message() + ".items" : table.message();
        Component note = ExperimentTableBlockEntity.reviewMessage(message)
                .orElseGet(() -> bound && !message.isBlank() ? t("message." + message) : Component.empty());

        Action preview = inputs.previewing() ? new Action(t("preview.end"), true, t("preview.end.help"))
                : new Action(t("preview.start"), hasSite, hasSite ? t("preview.start.help") : t("detail.no_site"));
        Action primary;
        Optional<Action> secondary = Optional.empty();
        if (!bound) {
            boolean switching = table.status() == Status.RUNNING || table.status() == Status.PAUSED;
            boolean confirming = switching && inputs.confirm().equals("select");
            primary = new Action(t(confirming ? "select.confirm" : "select"), true, t(switching ? "select.stops" : "select.help"));
        } else if (started) {
            primary = new Action(t("start"), false, t("start.running"));
            secondary = Optional.of(new Action(t(inputs.confirm().equals("stop") ? "stop.confirm" : "stop"), true, t("stop.help")));
        } else {
            Optional<Line> missing = table.report().stream().filter(line -> !line.ok()).findFirst();
            primary = new Action(t("start"), missing.isEmpty(), missing.map(line -> t("start.missing", line.component())).orElse(t("start.help")));
            secondary = Optional.of(prepareAction(inputs, table, option.duration() > 0));
        }
        return new Detail(option.title(), subtitle, stamp, stampTone, header, siteTone, siteState, List.copyOf(groups), note, progress,
                progressText, paused, preview, primary, secondary);
    }

    /**
     * 第三个按钮：没开工时请研究所布置，布置中时取消。不需要场地、研究员来不了或场地已经齐了时不可用，并写明原因。
     * The third button before a run starts: ask the institute to prepare the site, or call the researchers off while
     * they are at it. Without a site, without researchers able to come, or with nothing left to do it is disabled and
     * says why.
     */
    private static Action prepareAction(Inputs inputs, Table table, boolean timed) {
        Preparation preparation = table.preparation();
        if (preparation.active())
            return new Action(t(inputs.confirm().equals("cancel_prepare") ? "prepare.cancel.confirm" : "prepare.cancel"), true, t("prepare.cancel.help"));
        if (!timed) return new Action(t("prepare"), false, t("message.pump_start_at_device"));
        return new Action(t("prepare"), true, t("prepare.help"));
    }

    /** A preparation's hold-up in a word or two. */
    static Component reasonText(String reason) {
        return Component.translatableWithFallback("gui.frostedresearch.experiment.reason." + reason,
                Component.translatable("gui.frostedresearch.experiment.reason.other").getString());
    }

    private static Component siteHeader(Option option, Optional<ExperimentSite.Scan> scan) {
        var box = scan.flatMap(ExperimentSite.Scan::box);
        if (box.isPresent()) return t("detail.site", box.get().size(), box.get().height());
        if (option.setup() != null)
            for (Line line : option.setup().needs())
                if (line.key().equals("need.site"))
                    return t("detail.site", line.args().get(0).value(), line.args().get(1).value());
        return t("detail.no_site");
    }

    /**
     * Header lines of the bench group, written into its heading.
     */
    private static final java.util.Set<String> HEADS = java.util.Set.of("bench.need", "bench.need.extra", "bench.locked", "need.bench", "need.bench.extra");

    /** Whether a line says how many benches are needed rather than what goes on them. */
    public static boolean heading(Line line) {
        return HEADS.contains(line.key());
    }

    /**
     * 一行检查。写到物品、方块或生物的行带上图标；标签和工具类型按秒轮换名字和图标，悬停列出全部。
     * One checklist line. A line about an item, block or creature gets its icon; a tag or tool action cycles its name
     * and icon by the second and lists everything that counts on hover.
     */
    static Check check(Line line, boolean measured, int step) {
        Component help = Component.translatableWithFallback("gui.frostedresearch.experiment." + line.key() + ".help", "");
        Mark mark = line.key().startsWith("bench.hint.") ? Mark.HINT : !measured ? Mark.INFO : line.ok() ? Mark.OK : Mark.FAIL;
        ItemStack icon = ItemStack.EMPTY;
        List<Component> choices = List.of();
        for (var arg : line.args()) {
            var members = arg.members();
            if (members.isEmpty()) continue;
            icon = members.get(Math.floorMod(step, members.size())).icon();
            if (members.size() > 1) choices = members.stream().map(member -> member.name()).toList();
            break;
        }
        return new Check(line.component(step), mark, line.tier(), help, icon, choices);
    }

    /**
     * The short reason a paused run gives, from the line holding it.
     */
    static Component reason(Table table) {
        if (table.reason().equals("standby")) return t("message.standby");
        for (Line line : table.report()) if (line.key().equals(table.reason())) return line.component();
        return Component.translatableWithFallback("gui.frostedresearch.experiment.reason." + table.reason(), table.reason());
    }

    static float share(int progress, int duration) {
        return duration <= 0 ? 0 : Math.max(0, Math.min(1, (float) progress / duration));
    }

    /**
     * Ticks as minutes and seconds.
     */
    public static String clock(int ticks) {
        // Rounded up: a run that is not finished never reads 0:00.
        int seconds = (Math.max(0, ticks) + 19) / 20;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    /**
     * Whether two views would draw the same, to rebuild widgets only when something visible changed.
     */
    static boolean sameStructure(View a, View b) {
        return Objects.equals(a.rows().size(), b.rows().size()) && a.detail().isPresent() == b.detail().isPresent();
    }
}
