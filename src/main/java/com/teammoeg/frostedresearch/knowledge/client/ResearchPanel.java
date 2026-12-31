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
package com.teammoeg.frostedresearch.knowledge.client;

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.client.cui.base.UILayer;
import com.teammoeg.chorda.client.icon.CIcons.CTextureIcon;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.gui.drawdesk.DrawDeskScreen;
import com.teammoeg.frostedresearch.knowledge.client.experiment.ExperimentTableViewPresenter;
import com.teammoeg.frostedresearch.knowledge.client.ui.*;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport;
import com.teammoeg.frostedresearch.knowledge.game.CylinderGame;
import com.teammoeg.frostedresearch.knowledge.game.DraftingSheet;
import com.teammoeg.frostedresearch.knowledge.game.FoldlineGame;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.Action;
import com.teammoeg.frostedresearch.network.FHEffectTriggerPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Consumer;

import static com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t;
import static com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme.*;

/**
 * 一项研究的整页：页头、可能的成果、概述、前置和各个步骤排成一页，可以滚动，下面是开始、推进、完成与放弃按钮。研究页的右半边是它，
 * 脉络图里点开一项研究时弹出的卡片装的也是它，所以从 {@link KnowledgeLayer} 里分出来单独成类。选着哪份记录、状态怎么说、操作怎么发，
 * 仍归札记管。平时还没做到的步骤只写序号；编辑模式和研究目录的预览里，每个步骤都按定义写全。
 * <p>
 * The whole page of one study: its head, then possible results, overview, prerequisites and steps on one scrolling page,
 * with the start, advance, complete and abandon buttons below. It is the right half of the research page and also what
 * the sheet over the relations graph holds when a study is opened there, hence a class of its own beside
 * {@link KnowledgeLayer}. Which run is chosen, how a study stands in words and how actions are sent stay the journal's.
 * Steps not begun usually show only their number; the edit mode and the catalogue's preview write every step out in full
 * as it is defined.
 */
public final class ResearchPanel extends UILayer {
    /** How far the parts of a step and the parts of a task stand in from the edge. */
    private static final int STEP = 14, TASK = 17;

    private final KnowledgeLayer journal;
    private final Consumer<KnowledgeKey> openKnowledge;
    private final int headRoom;
    private final ResearchDossierPage page = new ResearchDossierPage(this);
    private final JournalText reading = new JournalText(this);
    private final FieldTrialPage fieldTrials = new FieldTrialPage(this::refresh);
    @Nullable
    private String project;
    /** Whether the page asks if the run should really be abandoned. */
    private boolean abandoning;

    /**
     * @param openKnowledge where an idea or result named on the page leads
     * @param headRoom      how much of the head's right end is taken by something else
     */
    public ResearchPanel(UIElement parent, KnowledgeLayer journal, Consumer<KnowledgeKey> openKnowledge, int headRoom) {
        super(parent);
        this.journal = journal;
        this.openKnowledge = openKnowledge;
        this.headRoom = headRoom;
        setScissorEnabled(false);
    }

    /** Turns to a study with the next refresh; the one already open stays where it was read. */
    public void show(@Nullable String project) {
        if (!Objects.equals(project, this.project)) abandoning = false;
        this.project = project;
    }

    /** The study shown, or null. */
    @Nullable
    public String project() {
        return project;
    }

    /** Leaves the question whether to abandon the run; false when it was not being asked. */
    public boolean back() {
        if (!abandoning) return false;
        abandoning = false;
        refresh();
        return true;
    }

    /** Whether every step is written out as it is defined. */
    private boolean full() {
        return journal.data().editing || journal.previewing();
    }

    private JournalButton button(int x, int y, int width, int height, Component label, boolean quiet, Runnable action) {
        return KnowledgeLayer.button(this, x, y, width, height, label, quiet, action);
    }

    @Override
    public void addUIElements() {
        var project = journal.researchProject(this.project);
        if (project == null) return;
        int w = getWidth(), bottom = getHeight(), top = 34;
        if (!full() && project.startStatus().equals("LEGACY_COMPLETED")) {
            read(top, Component.translatable("knowledge.frostedresearch.research.legacy_completed"),
                    Component.translatable("knowledge.frostedresearch.research.legacy_completed_explain"));
            addRewardButton(project.id());
            return;
        }
        var run = journal.selectedRun(project.id());
        if (abandoning && run != null) {
            read(top, t("research.abandon.question"), t("research.abandon.explain"));
            int half = (w - 6) / 2;
            button(0, bottom - 20, half, 19, t("research.abandon.confirm"), false, () -> {
                journal.send(Action.ABANDON_RESEARCH, run.id(), "");
                back();
            }).danger();
            button(half + 6, bottom - 20, w - half - 6, 19, t("cancel"), true, this::back);
            return;
        }
        // Several open runs of one project switch above the page.
        var choices = journal.data().openRuns(project.id());
        if (run != null && choices.size() > 1) {
            int index = choices.indexOf(run);
            button(0, top, 18, 16, Component.literal("‹"), true, () -> choose(choices.get(Math.floorMod(index - 1, choices.size()))));
            button(20, top, Math.max(20, w - 40), 16, KnowledgeJournalData.runLabel(run), true, () -> {
            }).setEnabled(false);
            button(w - 18, top, 18, 16, Component.literal("›"), true, () -> choose(choices.get((index + 1) % choices.size())));
            top += 20;
        }
        var displayed = journal.previewing() ? null
                : run != null ? run
                : journal.data().runs.stream().filter(r -> r.project().equals(project.id()) && r.status().equals("completed"))
                .reduce((a, b) -> b).orElse(null);
        fill(project, run, displayed);
        page.setPosAndSize(0, top, w, Math.max(24, bottom - top - 24));
        add(page);
        lifecycleButtons(project, run);
    }

    @Override
    public void alignWidgets() {
    }

    private void choose(KnowledgeJournalData.Run run) {
        journal.selectRun(run);
        refresh();
    }

    /** Plain words in place of the page. */
    private void read(int top, Component... paragraphs) {
        reading.setPosAndSize(0, top, getWidth(), Math.max(24, getHeight() - top - 26));
        reading.text(List.of(paragraphs));
        add(reading);
    }

    @Override
    public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        var project = journal.researchProject(this.project);
        if (project == null) return;
        KnowledgeIcons.mounted(g, x, y + 1, 24, project.glyph(), false);
        int right = w - headRoom;
        Component state = journal.previewing()
                ? Component.translatable("gui.frostedresearch.archive.new_projects.preview") : journal.researchState(project);
        int accent = journal.previewing() ? GOLD : journal.researchAccent(project);
        int stampW = JournalDraw.stamp(g, getFont(), state, x + right - 2, y + 4, accent, -3.5f);
        int titleW = Math.max(24, right - 32 - stampW);
        g.drawString(getFont(), JournalDraw.clip(getFont(), project.title(), titleW), x + 29, y + 3, INK, false);
        var run = journal.selectedRun(project.id());
        Component sub = run != null && !run.stage().id().isBlank() ? run.stage().title() : t("page.research");
        g.drawString(getFont(), JournalDraw.clip(getFont(), sub, titleW), x + 29, y + 15, MUTED, false);
        JournalDraw.brassRule(g, x, y + 29, w);
    }

    /** Start, or advance / complete and abandon; in a creative preview the way back to the catalogue. */
    private void lifecycleButtons(KnowledgeJournalData.Project project, @Nullable KnowledgeJournalData.Run run) {
        int w = getWidth(), y = getHeight() - 20;
        if (journal.previewing()) {
            button(0, y, w, 19, Component.literal("‹ ").append(t("research.catalogue")), true, journal::closeCreativePreview);
            return;
        }
        if (journal.readOnly() || !journal.data().disclosed(project.id())) return;
        if (run == null) {
            if (addRewardButton(project.id())) return;
            boolean startable = project.startStatus().equals("LEARNABLE") && (project.staged() || !project.requirements().isEmpty());
            if (!startable && (project.completed() || project.startStatus().equals("ALREADY_OWNED"))) return;
            button(0, y, w, 19, t("research.start"), false, () -> journal.send(Action.START_RESEARCH, project.id(), ""))
                    .tooltip(startable ? t("research.start") : journal.researchState(project)).setEnabled(startable);
            return;
        }
        boolean advance = !run.stage().id().isBlank() && !run.stage().last();
        int abandonW = Math.min(54, w / 3);
        int completeW = w - abandonW - 4;
        button(0, y, completeW, 19, t(advance ? "research.advance_stage" : "research.complete"), false, () -> {
            if (advance) journal.send(Action.ADVANCE_STAGE, run.id(), run.stage().id());
            else journal.send(Action.COMPLETE_RESEARCH, run.id(), "");
        }).setEnabled(run.readyToProceed());
        button(completeW + 4, y, abandonW, 19, t("research.abandon"), true, () -> {
            abandoning = true;
            refresh();
        });
    }

    private boolean addRewardButton(String project) {
        var research = LegacyResearchClient.pendingItemReward(project).map(FHResearch::getResearch);
        if (research.isEmpty()) return false;
        button(0, getHeight() - 20, getWidth(), 19, Component.translatable("gui.frostedresearch.research.claim_rewards"), false,
                () -> FRNetwork.INSTANCE.sendToServer(new FHEffectTriggerPacket(research.get())));
        return true;
    }

    /** Possible results, the overview, prerequisites, then every step. */
    private void fill(KnowledgeJournalData.Project project, @Nullable KnowledgeJournalData.Run run,
                      @Nullable KnowledgeJournalData.Run displayed) {
        // A completed board can advance the same run while the journal is hidden.
        page.begin(project.id() + "/" + (run != null ? run.id() + "/" + run.stage().id() + "/" + fieldTrials.question(run)
                : displayed != null ? displayed.id() : ""));
        long standby = journal.data().runs.stream().filter(r -> r.project().equals(project.id()) && r.status().equals("standby")).count();
        if (standby > 0) page.paragraph(t("research.standby", standby), MUTED);
        if (!project.outcomes().isEmpty()) {
            page.heading(t("research.outcomes"), JournalIcons.EMBLEM_RESULT);
            page.mounts(project.outcomes().stream().map(outcome -> new ResearchDossierPage.Mount(KnowledgeIcons.of(outcome), outcome.known(),
                    false, false, KnowledgeIcons.tooltip(getFont(), outcome), opening(outcome.key()))).toList());
        }
        page.paragraph(project.body().getString().isBlank() ? journal.researchState(project) : project.body(), INK);
        prerequisiteBlocks(project, run);
        stepBlocks(project, run, displayed);
    }

    /** Opens the page of an idea, result or observation; null when the reader has none of it. */
    @Nullable
    private Runnable opening(@Nullable KnowledgeKey key) {
        return KnowledgeDetailPage.opening(journal.data(), key, openKnowledge);
    }

    /** Every prerequisite as an icon, met or not; hovering one names it, and clicking opens it. */
    private void prerequisiteBlocks(KnowledgeJournalData.Project project, @Nullable KnowledgeJournalData.Run run) {
        page.gap(3);
        page.heading(t("research.prerequisites"), JournalIcons.EMBLEM_LOCKED);
        var rows = project.accessConditions();
        if (rows.isEmpty()) {
            page.line(t("research.access_none"), null, MUTED);
            return;
        }
        List<ResearchDossierPage.Mount> mounts = new ArrayList<>();
        for (var row : rows) {
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(row.hidden() ? t("research.unknown_knowledge") : row.required() ? row.title() : row.title().copy().append(t("research.reference")));
            tooltip.add(t(row.met() ? "research.prerequisite.met" : "research.prerequisite.unmet").copy().withStyle(style -> style.withColor(0xA89A80)));
            if (!row.hidden()) tooltip.addAll(KnowledgeIcons.wrap(getFont(), row.hint(), 200));
            if (!row.met() && !row.inboxKeys().isEmpty()) tooltip.add(t("research.inbox_available"));
            mounts.add(new ResearchDossierPage.Mount(row.hidden() ? null : row.glyph(), row.met(), !row.met(), !row.required(), tooltip, opening(row.key())));
        }
        page.mounts(mounts);
        for (var group : project.groups())
            if (group.hidden() && !group.hint().getString().isBlank()) page.paragraph(group.hint(), MUTED);
        var inboxKey = rows.stream().filter(row -> !row.met()).flatMap(row -> row.inboxKeys().stream()).findFirst();
        if (inboxKey.isPresent() && run == null && !journal.readOnly() && !journal.previewing())
            page.buttons(List.of(new ResearchDossierPage.Button(t("research.inbox_available"), JournalIcons.EMBLEM_OBSERVATION, false, true,
                    List.of(), () -> journal.showEntry(inboxKey.get()))));
    }

    // --- the steps -----------------------------------------------------------------------------------------------------

    /**
     * Each step in order. A done step keeps what it held; the step being worked on lists its tasks with progress and
     * buttons; the steps after it show only their number, as a notebook has no entry for work not yet begun, unless the
     * page writes every step out in full.
     */
    private void stepBlocks(KnowledgeJournalData.Project project, @Nullable KnowledgeJournalData.Run run,
                            @Nullable KnowledgeJournalData.Run displayed) {
        boolean full = full();
        var stages = displayed != null && !displayed.stage().stages().isEmpty() ? displayed.stage().stages() : project.stagePlan();
        page.gap(3);
        page.heading(t("research.stages"), JournalIcons.EMBLEM_RESEARCH);
        if (stages.isEmpty()) {
            var requirements = run != null ? run.journalRequirements() : project.requirements();
            String status = run != null ? "current" : project.completed() ? "done" : "upcoming";
            page.step(1, t("research.tasks"), status, run != null ? done(requirements) : Component.empty());
            if (requirements.isEmpty()) page.paragraph(t(project.completed() ? "research.state.completed" : "research.no_steps"), MUTED, STEP);
            else taskBlocks(run, requirements, full ? project.requirements() : null, false);
            return;
        }
        boolean hidden = false;
        boolean current = false;
        for (int i = 0; i < stages.size(); i++) {
            var stage = stages.get(i);
            var defined = full ? project.stagePlan().stream().filter(step -> step.id().equals(stage.id())).findFirst().orElse(null) : null;
            if (hidden) {
                page.step(i + 1, Component.empty(), "hidden", Component.empty());
            } else if (stage.done()) {
                page.step(i + 1, stage.title(), "done", Component.empty());
                page.paragraph(stage.objective(), INK, STEP);
                page.paragraph(stage.method(), MUTED, STEP);
                if (!stage.requirements().isEmpty()) taskBlocks(null, stage.requirements(), defined == null ? null : defined.requirements(), true);
                else page.chips(t("research.step.records"), stage.records().stream().map(record -> new ResearchDossierPage.Chip(
                        KnowledgeIcon.observation(record.icon()), record.title(), recordTooltip(record), opening(record.key()))).toList(), "", STEP);
                if (displayed != null) fieldTrials.completed(page, displayed, stage.requirements());
                definedBlocks(project, defined);
                if (!stage.conclusion().getString().isBlank()) page.paragraph(stage.conclusion(), PINE, STEP);
                page.gap(3);
            } else if (run != null && stage.current()) {
                current = true;
                currentStep(project, run, i + 1, defined);
                hidden = !full;
            } else {
                boolean skipped = stage.status().equals("skipped");
                page.step(i + 1, stage.title(), skipped ? "skipped" : "upcoming", skipped ? t("research.step.skipped") : Component.empty());
                if (defined != null) {
                    page.paragraph(defined.objective(), INK, STEP);
                    page.paragraph(defined.method(), MUTED, STEP);
                    taskBlocks(null, defined.requirements(), defined.requirements(), !defined.method().getString().isBlank());
                    definedBlocks(project, defined);
                    page.paragraph(defined.conclusion(), PINE, STEP);
                    page.gap(3);
                } else if (!skipped) {
                    if (run == null && displayed == null) page.paragraph(t("research.stage_after_start"), MUTED, STEP);
                    hidden = true;
                }
            }
        }
        // Without a matching stage entry (its definition is gone) the run's tasks still show.
        if (run != null && !current) currentStep(project, run, stages.size() + 1, null);
    }

    private void currentStep(KnowledgeJournalData.Project project, KnowledgeJournalData.Run run, int number,
                             @Nullable KnowledgeJournalData.StageInfo defined) {
        var stage = run.stage();
        var requirements = run.journalRequirements();
        var progress = done(requirements);
        if (requirements.size() == 1 && requirements.get(0).setup() != null && requirements.get(0).setup().fieldTrial())
            progress = FieldTrialPage.text("tests", Math.max(0, fieldTrials.question(run) - 1));
        page.step(number, stage.title().getString().isBlank() ? t("research.tasks") : stage.title(), "current", progress);
        page.paragraph(stage.objective(), INK, STEP);
        boolean waiting = stage.waitingForResearch();
        if (waiting) page.paragraph(stage.waitInstruction(), GOLD, STEP);
        if (!waiting || defined != null) {
            boolean told = !stage.method().getString().isBlank();
            page.paragraph(stage.method(), MUTED, STEP);
            if (!stage.available()) page.paragraph(t("research.stage_unavailable"), CRIMSON, STEP);
            recipes(t("research.stage.recipes"), stage.recipes(), STEP);
            var structures = structures(stage.multiblocks());
            if (!structures.isEmpty()) page.paragraph(t("research.stage.multiblocks", ComponentUtils.formatList(structures.stream()
                    .map(MultiblockHandler.IMultiblock::getDisplayName).toList(), t("research.stage.multiblocks.and"))), PINE, STEP);
            taskBlocks(waiting ? null : run, run.requirements(), defined == null ? null : defined.requirements(), told);
            if (run.requirements().isEmpty() && stage.available() && stage.ready()) page.paragraph(t("research.stage_ready"), PINE, STEP);
        }
        definedBlocks(project, defined);
        if (defined != null) page.paragraph(defined.conclusion(), PINE, STEP);
        page.gap(3);
    }

    /**
     * What players are not told about a step: where its experiment's review leads, the other courses it may take, and what
     * it opens once done.
     */
    private void definedBlocks(KnowledgeJournalData.Project project, @Nullable KnowledgeJournalData.StageInfo step) {
        if (step == null || step.plan() == null) return;
        var plan = step.plan();
        if (!plan.reviewAny().isEmpty()) {
            page.beginNote();
            page.chips(t("research.prerequisite.met"), chips(plan.reviewAny()), "/");
            for (int i = 0; i < project.stagePlan().size(); i++) {
                var next = project.stagePlan().get(i);
                if (next.id().equals(plan.reviewStep()))
                    page.line(Component.literal("→ ").append(t("research.step", i + 1)).append(" · ").append(next.title()), null, INK);
            }
            page.endNote();
            page.chips(t("kind.idea"), chips(plan.reviewIdea()), "", STEP);
        }
        for (var variant : plan.variants()) {
            page.beginNote();
            page.chips(t("research.prerequisite.met"), chips(variant.when()), "+");
            if (variant.skipped()) page.paragraph(t("research.step.skips"), INK);
            if (variant.method() != null) page.paragraph(variant.method(), MUTED);
            if (variant.requirements() != null) {
                // Only what differs: the tasks this course adds, then those it leaves out without another of the same name in
                // their place.
                var added = without(variant.requirements(), step.requirements());
                taskBlocks(null, added, added, variant.method() != null || !step.method().getString().isBlank());
                var names = added.stream().map(task -> requirementTitle(task).getString()).toList();
                for (var left : without(step.requirements(), variant.requirements()))
                    if (!names.contains(requirementTitle(left).getString()))
                        page.task(new ResearchDossierPage.Task(requirementTitle(left), t("research.step.skipped"), requirementEmblem(left), false));
            }
            if (variant.recipes() != null) opened(variant.recipes(), 0);
            page.endNote();
        }
        opened(plan.recipes(), STEP);
        page.chips(Component.translatable("gui.frostedresearch.effect.building"), structures(plan.multiblocks()).stream().map(structure ->
                new ResearchDossierPage.Chip(KnowledgeIcon.result(ItemStack.EMPTY, "construction"), structure.getDisplayName())).toList(), "", STEP);
        page.chips(t("kind.result"), chips(plan.findings()), "", STEP);
    }

    private static List<KnowledgeJournalData.Requirement> without(List<KnowledgeJournalData.Requirement> tasks, List<KnowledgeJournalData.Requirement> others) {
        return tasks.stream().filter(task -> others.stream().noneMatch(other -> other.id().equals(task.id()))).toList();
    }

    private void opened(List<String> recipes, int indent) {
        recipes(Component.translatable("gui.frostedresearch.effect.crafting"), recipes, indent);
    }

    /** What these recipes make, by icon. One that makes no item is only worth naming to an author, by its id. */
    private void recipes(Component label, List<String> recipes, int indent) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        List<ItemStack> products = new ArrayList<>();
        List<Component> others = new ArrayList<>();
        for (String recipe : recipes) {
            var product = Optional.ofNullable(ResourceLocation.tryParse(recipe)).flatMap(level.getRecipeManager()::byKey)
                    .map(found -> found.getResultItem(level.registryAccess())).orElse(ItemStack.EMPTY);
            if (product.isEmpty()) others.add(Component.literal(recipe));
            else products.add(product);
        }
        page.items(label, products, indent);
        if (full()) others.forEach(id -> page.paragraph(products.isEmpty() ? label.copy().append(" ").append(id) : id, MUTED, indent));
    }

    private static List<MultiblockHandler.IMultiblock> structures(List<String> multiblocks) {
        return multiblocks.stream().map(ResourceLocation::tryParse).filter(Objects::nonNull)
                .map(MultiblockHandler::getByUniqueName).filter(Objects::nonNull).toList();
    }

    private List<ResearchDossierPage.Chip> chips(List<KnowledgeJournalData.Origin.Term> terms) {
        return KnowledgeDetailPage.chips(journal.data(), terms, openKnowledge);
    }

    // --- the tasks -----------------------------------------------------------------------------------------------------

    /** How many of these tasks are done, such as 「1/3」. */
    private static Component done(List<KnowledgeJournalData.Requirement> requirements) {
        if (requirements.isEmpty()) return Component.empty();
        long done = requirements.stream().filter(KnowledgeJournalData.Requirement::satisfied).count();
        return Component.literal(done + "/" + requirements.size());
    }

    /**
     * Each task as a checklist line with its method and details; on the step being worked on, its progress and buttons.
     *
     * @param run     the run working on these tasks, or null when none does
     * @param defined the tasks of the step as they are defined, when all of that is written out; otherwise null
     * @param told    whether the step already says in its own words what to do
     */
    private void taskBlocks(@Nullable KnowledgeJournalData.Run run, List<KnowledgeJournalData.Requirement> requirements,
                            @Nullable List<KnowledgeJournalData.Requirement> defined, boolean told) {
        boolean usable = !journal.readOnly() && !journal.previewing();
        for (var requirement : requirements) {
            if (run != null && fieldTrials.append(page, run, requirement, usable)) continue;
            boolean shownProgress = run != null || requirement.satisfied();
            page.task(new ResearchDossierPage.Task(requirementTitle(requirement), shownProgress ? requirementProgress(requirement) : Component.empty(),
                    requirementEmblem(requirement), requirement.satisfied()));
            page.paragraph(requirement.method(), MUTED, TASK);
            if (requirement.evidence()) evidenceBlocks(requirement);
            if (defined != null) defined.stream().filter(task -> task.id().equals(requirement.id())).findFirst().ifPresent(this::askedFor);
            if (run != null || defined != null) taskDetails(requirement, run, told);
            else if (!requirement.satisfied() && requirement.labor() != null) page.paragraph(t("research.labor.has_collaboration"), MUTED, TASK);
            if (run != null) {
                var post = journal.data().deskPosts.stream().filter(p -> p.run().equals(run.id()) && p.task().equals(requirement.id()))
                        .findFirst().orElse(null);
                if (!requirement.satisfied() && post != null) deskWorkNote(post);
                if (!requirement.satisfied() && usable) page.buttons(requirementButtons(requirement, run, post));
            }
            page.gap(2);
        }
    }

    /** What a task has the team observe, and what an experiment has to be set up with. */
    private void askedFor(KnowledgeJournalData.Requirement task) {
        page.chips(Component.empty(), chips(task.observed()), "+", TASK);
        if (task.setup() == null) return;
        List<Component> place = new ArrayList<>();
        if (task.duration() > 0) place.add(t("research.experiment.each", ExperimentTableViewPresenter.clock(task.duration())));
        List<ResearchDossierPage.Chip> around = new ArrayList<>(), onBenches = new ArrayList<>();
        Component benches = null;
        for (var need : task.setup().needs()) {
            boolean bench = need.tier() == ExperimentReport.Tier.BENCH;
            if (ExperimentTableViewPresenter.heading(need)) {
                benches = Component.translatable("gui.frostedresearch.experiment.group.benches", need.component());
                continue;
            }
            var icon = need.args().stream().flatMap(arg -> arg.icons().stream()).findFirst();
            if (!bench && icon.isEmpty()) place.add(need.component());
            else (bench ? onBenches : around).add(new ResearchDossierPage.Chip(KnowledgeIcon.item(icon.orElse(ItemStack.EMPTY)), need.component()));
        }
        if (!place.isEmpty()) page.paragraph(ComponentUtils.formatList(place, Component.literal(" · ")), INK, TASK);
        page.chips(Component.empty(), around, "", TASK);
        if (benches != null) page.paragraph(benches, INK, TASK);
        page.chips(Component.empty(), onBenches, "", TASK);
    }

    /** The paid card win and any separate daily labor remain distinct from the live institute assignment. */
    private void deskWorkNote(KnowledgeJournalData.DeskPost post) {
        var where = post.pos().getX() + ", " + post.pos().getY() + ", " + post.pos().getZ();
        page.line(t("research.desk.at", where), JournalIcons.EMBLEM_INSTITUTE, INK);
        var status = post.reason().isEmpty() ? t("research.desk.workers", post.working(), post.count())
                : Component.translatable("gui.frostedresearch.experiment.reason." + post.reason());
        page.workProgress(() -> {
            var world = Minecraft.getInstance().level;
            return post.progressAt(world == null ? post.syncTime() : world.getGameTime()) / (double) post.duration();
        }, status, PINE);
    }

    /**
     * The progress of a task: bars for games, experiments and the institute's work. Without a run nothing has been done
     * yet, or all of it.
     */
    private void taskDetails(KnowledgeJournalData.Requirement r, @Nullable KnowledgeJournalData.Run run, boolean told) {
        if (r.type().equals("minigame")) {
            // 研究自己写了做法，就不再重复小游戏的通用说明。 The study's own words stand in for the game's general line.
            if (!r.satisfied() && !told && r.method().getString().isBlank()) page.paragraph(t(minigameKey(r) + "_explain"), MUTED, TASK);
            return;
        }
        if (r.sample()) {
            if (!r.satisfied()) page.paragraph(t("research.sample.explain"), MUTED, TASK);
            return;
        }
        if (r.evidence() || r.type().equals("observation")) return;
        int done = run == null && r.satisfied() ? r.count() : r.done();
        if (r.experiment() && r.count() > 0) {
            long time = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
            var tables = run == null ? List.<KnowledgeJournalData.Table>of() : journal.data().tablesFor(run.id(), r.id());
            float running = tables.stream().filter(table -> table.status().equals("RUNNING") || table.status().equals("PAUSED"))
                    .map(table -> table.progressAt(time) / (float) Math.max(1, table.duration())).max(Float::compare).orElse(0f);
            page.progress(r.count(), Math.min(1f, (done + (r.satisfied() ? 0 : running)) / (float) r.count()),
                    t("research.experiment.progress", done, r.count()), ACCENT);
            if (run != null && !r.satisfied()) page.paragraph(experimentState(r, tables, time), MUTED, TASK);
        } else if (r.count() > 0) {
            page.progress(r.count(), Math.min(1f, done / (float) r.count()), t("research.calculation.progress", done, r.count()), ACCENT);
            if (r.playerRemaining() > 0) page.paragraph(t("research.calculation.explain", r.level()), MUTED, TASK);
        }
        if (r.labor() != null) laborNote(r, run);
    }

    /** One line on where the experiment stands: the first table working on it, or that none has chosen it. */
    private Component experimentState(KnowledgeJournalData.Requirement r, List<KnowledgeJournalData.Table> tables, long time) {
        if (tables.isEmpty()) return r.playerRemaining() > 0 ? t("research.experiment.no_table") : Component.empty();
        var table = tables.get(0);
        Component at = Component.literal(table.pos().getX() + ", " + table.pos().getY() + ", " + table.pos().getZ());
        return switch (table.status()) {
            case "RUNNING" -> t("research.experiment.table.running", at, Math.round(100F * table.progressAt(time) / Math.max(1, table.duration())));
            case "PAUSED" -> t("research.experiment.table.paused", at, Component.translatableWithFallback(
                    "gui.frostedresearch.experiment.reason." + (table.reason().isEmpty() ? "other" : table.reason()),
                    Component.translatable("gui.frostedresearch.experiment.reason.other").getString()));
            default -> !table.preparing() ? t("research.experiment.table.preparing", at)
                    : table.reason().isEmpty() || table.reason().equals("preparing")
                    ? t("research.experiment.table.site_preparing", at, table.progress(), table.duration())
                    : t("research.experiment.table.site_paused", at, Component.translatableWithFallback(
                    "gui.frostedresearch.experiment.reason." + table.reason(),
                    Component.translatable("gui.frostedresearch.experiment.reason.other").getString()));
        };
    }

    /**
     * The institute's part as a note on the page: a bar of its days, who works each day, the items it takes from storage
     * every day, and how the last day went. Without a run nothing has been done yet, or all of it.
     */
    private void laborNote(KnowledgeJournalData.Requirement r, @Nullable KnowledgeJournalData.Run run) {
        var labor = r.labor();
        double share = labor.share();
        double done = run == null ? r.satisfied() ? share : 0
                : labor.required() ? Math.min(labor.done(), share)
                : labor.remaining() <= 1e-6 ? share : Math.max(0, labor.done() - labor.shares() * share);
        int days = Math.max(1, labor.days());
        float fraction = share > 1e-6 ? (float) (done / share) : 0f;
        int whole = Math.min(days, (int) Math.floor(done / Math.max(1, labor.workers()) + 1e-6));
        page.beginNote();
        page.line(t(labor.required() ? "research.labor.title" : "research.labor.title_optional"), JournalIcons.EMBLEM_INSTITUTE, INK);
        page.progress(days, fraction, fraction >= 0.999f ? t("research.labor.complete") : t("research.labor.day_progress", whole, days), PINE);
        page.line(labor.education() > 0 ? t("research.labor.daily_educated", labor.workers(), education(labor.education()))
                : t("research.labor.daily", labor.workers()), null, MUTED);
        page.supplies(t("research.labor.daily_items"), labor.items(), 0);
        if (!labor.required() && labor.shares() > 0) page.line(t("research.labor.shares", labor.shares()), null, MUTED);
        if (run != null && fraction < 0.999f) page.line(lastLaborDay(run, r), null, MUTED);
        page.endNote();
    }

    /** How the institute's last day went for this task. */
    private Component lastLaborDay(KnowledgeJournalData.Run run, KnowledgeJournalData.Requirement r) {
        var day = journal.data().laborDay;
        var allocation = day == null ? null : day.allocation(run.id(), r.id());
        if (allocation == null) return t(day != null && day.total() <= 1e-6 ? "research.labor.day.idle" : "research.labor.day.none");
        if (allocation.given() <= 1e-6) return t(allocation.itemsShort() ? "research.labor.day.no_items" : "research.labor.day.no_workers");
        return t(allocation.itemsShort() ? "research.labor.day.short" : "research.labor.day.worked", workerDays(allocation.given()));
    }

    /** Worker-days as a whole number when whole, else to one decimal. */
    private static String workerDays(double value) {
        double safe = Double.isFinite(value) && value > 0 ? value : 0;
        return Math.abs(safe - Math.rint(safe)) < 0.05 ? Long.toString(Math.round(safe)) : String.format(Locale.ROOT, "%.1f", safe);
    }

    /** One row per evidence slot: the record that would fill it, or why it is still empty. */
    private void evidenceBlocks(KnowledgeJournalData.Requirement requirement) {
        if (requirement.slotViews().isEmpty()) {
            if (!requirement.satisfied()) return;
            page.paragraph(t("research.evidence.used"), MUTED, TASK);
            requirement.bound().forEach(key -> page.paragraph(journal.data().title(key), MUTED, 24));
            return;
        }
        for (int i = 0; i < requirement.slotViews().size(); i++) {
            var view = requirement.slotViews().get(i);
            if (view.filled()) {
                page.slot(i, view, Component.empty(), INK, recordTooltip(view.record()), opening(view.record().key()));
                continue;
            }
            Component reason = slotReason(view);
            List<Component> tooltip = new ArrayList<>(KnowledgeIcons.wrap(getFont(), reason, 200));
            if (view.candidate() != null) {
                tooltip.add(Component.empty());
                tooltip.addAll(recordTooltip(view.candidate()));
            }
            page.slot(i, view, reason, view.reason().equals("none") ? MUTED : AMBER, tooltip, null);
        }
    }

    /** A record's name and what it noted, from the archive when the record is still there. */
    private List<Component> recordTooltip(KnowledgeJournalData.RecordView record) {
        List<Component> lines = new ArrayList<>();
        lines.add(record.title());
        var entry = journal.data().entry(record.key());
        if (entry != null) lines.addAll(entry.summary());
        else if (!record.place().getString().isBlank()) lines.add(record.place());
        return lines;
    }

    /** Why a slot is empty, naming the record that could not be used and the slot it clashes with. */
    private static Component slotReason(KnowledgeJournalData.SlotView view) {
        var candidate = view.candidate();
        Component name = candidate == null ? t("history.record") : candidate.title();
        if (view.reason().equals("shared")) return t("research.evidence.slot.shared", name);
        if (!view.reason().equals("conflict")) return t("research.evidence.slot.none");
        if (view.other() < 0) return t("research.evidence.slot.mismatch_any", name);
        int other = view.other() + 1;
        String operator = view.operator();
        if (view.kind().equals("distance")) {
            if (operator.equals("lt") || operator.equals("lte")) return t("research.evidence.slot.too_far", name, other);
            if (operator.equals("gt") || operator.equals("gte")) return t("research.evidence.slot.too_close", name, other);
            return t("research.evidence.slot.mismatch", name, other);
        }
        boolean object = view.field().equals("object") || view.field().equals("block_object") || view.field().equals("item_block");
        if (view.field().equals("biome")) {
            if (operator.equals("ne") && candidate != null && !candidate.place().getString().isBlank())
                return t("research.evidence.slot.same_biome", name, candidate.place());
            if (operator.equals("eq")) return t("research.evidence.slot.other_biome", name, other);
        } else if (object) {
            if (operator.equals("ne")) return t("research.evidence.slot.same_object", name);
            if (operator.equals("eq")) return t("research.evidence.slot.other_object", name, other);
        } else if (view.field().equals("temperature")) {
            if (operator.equals("gt") || operator.equals("gte")) return t("research.evidence.slot.not_warmer", name, other);
            if (operator.equals("lt") || operator.equals("lte")) return t("research.evidence.slot.not_colder", name, other);
        } else if (view.field().equals("climate_event_start") && operator.equals("ne"))
            return t("research.evidence.slot.same_spell", name, other);
        return t("research.evidence.slot.mismatch", name, other);
    }

    // --- buttons and names ----------------------------------------------------------------------------------------------

    /** The buttons a task offers on the step being worked on. */
    private List<ResearchDossierPage.Button> requirementButtons(KnowledgeJournalData.Requirement requirement, KnowledgeJournalData.Run run,
                                                                 @Nullable KnowledgeJournalData.DeskPost post) {
        if (requirement.type().equals("observation")) return List.of();
        var withdraw = post == null ? null : new ResearchDossierPage.Button(
                Component.translatable("gui.frostedresearch.auto.town_cancel"), null, false, true,
                List.of(Component.translatable("gui.frostedresearch.auto.cancel_warning")),
                () -> journal.send(Action.AUTO_TOWN_CANCEL, run.id(), requirement.id()));
        if (requirement.type().equals("minigame")) {
            boolean foldline = isFoldline(requirement);
            var label = t(minigameKey(requirement) + "_start");
            var open = new ResearchDossierPage.Button(label, JournalIcons.EMBLEM_DESK, true, true, List.of(), () -> {
                if (journal.getParent() instanceof DrawDeskScreen desk) {
                    var project = journal.researchProject(run.project());
                    var title = project == null ? label : project.title();
                    if (isNesting(requirement)) desk.openNesting(run.id(), requirement.id(), title, requirement.game().endsWith("_fill"));
                    else if (isDraft(requirement)) desk.openDraft(run.id(), requirement.id(), title);
                    else if (foldline) desk.openFoldline(run.id(), requirement.id(), title);
                    else if (isCylinder(requirement)) desk.openCylinder(run.id(), requirement.id(), title);
                    else desk.openAirflow(run.id(), requirement.id(), title);
                }
            });
            return withdraw == null ? List.of(open) : List.of(open, withdraw);
        }
        if (requirement.sample())
            return List.of(new ResearchDossierPage.Button(t("research.sample.submit"), null, true, true, List.of(t("research.sample.explain")),
                    () -> journal.send(Action.SUBMIT_SAMPLE, run.id(), requirement.id())));
        // The institute's note and the experiment table show the rest; nothing to press here.
        if (requirement.labor() != null && requirement.playerRemaining() == 0) return List.of();
        if (requirement.experiment()) {
            // Cheat mode only: a started run of this experiment can skip its wait.
            var player = Minecraft.getInstance().player;
            boolean started = journal.data().tablesFor(run.id(), requirement.id()).stream()
                    .anyMatch(table -> table.status().equals("RUNNING") || table.status().equals("PAUSED"));
            if (player == null || !player.hasPermissions(2) || !started) return List.of();
            return List.of(new ResearchDossierPage.Button(t("research.experiment.skip"), JournalIcons.EMBLEM_EXPERIMENT, false, true,
                    List.of(t("research.experiment.skip.explain")),
                    () -> journal.send(Action.SKIP_EXPERIMENT, run.id(), requirement.id())));
        }
        if (requirement.evidence())
            return List.of(new ResearchDossierPage.Button(t("research.evidence.submit"), JournalIcons.EMBLEM_OBSERVATION, true, requirement.ready(),
                    List.of(t(requirement.ready() ? "research.evidence.ready" : "research.evidence.not_ready")),
                    () -> journal.send(Action.SUBMIT_EVIDENCE, run.id(), requirement.id())));
        if (withdraw != null) {
            if (!journal.calculating(run, requirement)) return List.of(withdraw);
            return List.of(new ResearchDossierPage.Button(t("research.desk.view"), null, true, true, List.of(), journal::openDesk), withdraw);
        }
        if (journal.calculating(run, requirement))
            return List.of(new ResearchDossierPage.Button(t("research.calculation.continue"), null, true, true, List.of(), journal::openDesk),
                    new ResearchDossierPage.Button(t("research.calculation.stop"), null, false, true, List.of(),
                            () -> journal.send(Action.STOP_CALCULATION, run.id(), requirement.id())));
        boolean reserved = journal.townCalculating();
        return List.of(new ResearchDossierPage.Button(t("research.calculation.start"), JournalIcons.EMBLEM_DESK, true, !reserved,
                List.of(reserved ? t("research.desk.reserved") : t("research.calculation.explain", requirement.level())),
                () -> journal.send(Action.CALCULATE, run.id(), requirement.id())));
    }

    private static boolean isNesting(KnowledgeJournalData.Requirement r) {
        return r.game().equals("frostedresearch:nesting_pack") || r.game().equals("frostedresearch:nesting_fill");
    }

    private static boolean isDraft(KnowledgeJournalData.Requirement r) {
        return DraftingSheet.matches(ResourceLocation.tryParse(r.game()));
    }

    private static boolean isCylinder(KnowledgeJournalData.Requirement r) {
        return CylinderGame.ID.toString().equals(r.game());
    }

    private static String minigameKey(KnowledgeJournalData.Requirement r) {
        if (isCylinder(r)) return "research.cylinder";
        if (isDraft(r)) return "research.drafting";
        if (isNesting(r)) return r.game().endsWith("_fill") ? "research.nesting_fill" : "research.nesting_pack";
        if (isFoldline(r) && r.level() == FoldlineGame.HEAT) return "research.heat";
        return isFoldline(r) ? "research.foldline" : "research.airflow";
    }

    private static boolean isFoldline(KnowledgeJournalData.Requirement requirement) {
        return FoldlineGame.ID.toString().equals(requirement.game());
    }

    private static CTextureIcon requirementEmblem(KnowledgeJournalData.Requirement r) {
        if (r.experiment()) return JournalIcons.EMBLEM_EXPERIMENT;
        if (r.type().equals("minigame")) return JournalIcons.EMBLEM_DESK;
        if (r.type().equals("observation") || r.evidence()) return JournalIcons.EMBLEM_OBSERVATION;
        if (r.sample()) return JournalIcons.EMBLEM_PROTOTYPE;
        if (r.labor() != null && r.count() == 0) return JournalIcons.EMBLEM_INSTITUTE;
        return JournalIcons.EMBLEM_IDEA;
    }

    private static Component requirementTitle(KnowledgeJournalData.Requirement r) {
        Component title = r.title().getString().isBlank()
                ? t(r.type().equals("minigame") ? minigameKey(r) + "_start"
                : r.type().equals("observation") ? "research.observe_target"
                : r.sample() ? "research.sample"
                : r.evidence() ? "research.evidence"
                : r.experiment() ? "research.experiment" : "research.calculation")
                : r.title();
        return r.optional() ? title.copy().append(t("research.optional")) : title;
    }

    private static Component requirementProgress(KnowledgeJournalData.Requirement r) {
        return r.type().equals("minigame") || r.type().equals("observation")
                ? t(r.satisfied() ? "research.requirement_done" : "research.task_waiting")
                : r.sample() ? t("research.sample.progress", r.done())
                : r.evidence() ? t(r.satisfied() ? "research.evidence.done" : r.ready() ? "research.evidence.ready_short" : "research.evidence.waiting")
                : playerProgress(r);
    }

    private static Component playerProgress(KnowledgeJournalData.Requirement r) {
        Component own = r.experiment() ? t("research.experiment.progress", r.done(), r.count()) : t("research.calculation.progress", r.done(), r.count());
        var labor = r.labor();
        if (labor == null || !labor.required()) return own;
        // Whole days only: the bar on the page shows how far into the next day the institute is.
        int whole = (int) Math.floor(Math.min(labor.done(), labor.share()) / Math.max(1, labor.workers()) + 1e-6);
        Component institute = t("research.labor.days", Math.min(whole, labor.days()), labor.days());
        return r.count() == 0 ? institute : t("research.labor.with", own, institute);
    }

    private static Component education(int level) {
        return Component.translatable("gui.frostedheart.town_manager.education_level." + level);
    }
}
