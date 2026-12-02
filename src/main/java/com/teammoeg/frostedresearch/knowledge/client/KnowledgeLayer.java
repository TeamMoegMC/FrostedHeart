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

import com.teammoeg.frostedresearch.gui.drawdesk.game.GenerateInfo;

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.chorda.client.cui.widgets.TextBox;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.gui.TechIcons;
import com.teammoeg.frostedresearch.gui.archive.ResearchProjectFrame;
import com.teammoeg.frostedresearch.gui.drawdesk.*;
import com.teammoeg.frostedresearch.knowledge.client.ui.*;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.Action;
import com.teammoeg.frostedresearch.network.FHEffectTriggerPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;

import static com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t;
import static com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme.*;

/**
 * 独立知识札记 CUI；界面状态不决定知识判定。 / Independent knowledge journal surface.
 */
public final class KnowledgeLayer extends UILayer {
    private static final com.teammoeg.chorda.client.icon.CIcons.CTextureIcon DESK_INVENTORY = DrawDeskIcons.ALL.withUV(0, 0, 140, 203, 512, 512);
    private static final Set<String> RESEARCH_ACTIONS = Set.of("ADVANCE_STAGE", "START_RESEARCH", "SUBMIT_SAMPLE", "SUBMIT_EVIDENCE", "CALCULATE",
            "STOP_CALCULATION", "COMPLETE_RESEARCH", "ABANDON_RESEARCH");

    private enum Page {INBOX, ARCHIVE, RELATIONS, HINTS, RESEARCH}

    private enum Mode {READ, CANDIDATES, THINK, DELETE, TOOLS, ABANDON}

    private final DrawDeskContainer menu;
    private final Runnable back, surfaceChanged;
    private final JournalList list;
    private final JournalText reading;
    private final KnowledgeGraphViewport overview;
    private final KnowledgeNodeSheet nodeSheet;
    private KnowledgeGraphModel graphModel;
    private boolean graphDirty = true;
    private final TextBox search, noteTitleBox, noteRemarksBox;
    private KnowledgeJournalData data;
    private Page page = Page.INBOX;
    private Mode mode = Mode.READ;
    private KnowledgeKey.Kind kind = KnowledgeKey.Kind.OBSERVATION;
    private KnowledgeKey focused;
    private String focusedProject;
    private boolean projectDetails, chooseOpeningPage;
    private Runnable creativePreviewBack;
    private int projectTab;
    private final Map<String,String> selectedRuns=new HashMap<>();
    private int hintIndex = -1, candidateIndex, requirementIndex;
    private boolean organize, details, history, filterOpen;
    private String query = "", statusFilter = "", subtype = "", partner = "", draftTitle = "", draftRemarks = "";
    private final LinkedHashSet<KnowledgeKey> selected = new LinkedHashSet<>();
    private final Set<String> expanded = new HashSet<>();
    private final List<CompoundTag> candidates = new ArrayList<>();
    private List<KnowledgeJournalData.Entry> filtered = List.of();
    private Component notice = Component.empty();
    private List<Component> notices = List.of();
    private KnowledgeLayout layout;
    private Language language;
    private long snapshotSerial = -1;
    private JournalButton learn, remove, combine, retrieve;
    private final JournalText toolSelection;
    private ItemStack inspectedStack = ItemStack.EMPTY;
    private KnowledgeKey inspectedKey;
    private java.util.UUID retrievalRequest;
    private boolean retrievePending;
    private Component toolFeedback = Component.empty();
    private boolean inspectedPresent;
    private int noticeTicks;
    private int lastBatchCount = -1;
    private boolean rowsDirty = true;

    public KnowledgeLayer(UIElement parent, DrawDeskContainer menu, Runnable back, Runnable surfaceChanged) {
        super(parent);
        this.menu = menu;
        this.back = back;
        this.surfaceChanged = surfaceChanged;
        setTheme(INSTANCE);
        setScissorEnabled(false);
        list = new JournalList(this, this::rowClicked);
        reading = new JournalText(this);
        toolSelection = new JournalText(this);
        overview = new KnowledgeGraphViewport(this, this::openGraphNode);
        nodeSheet = new KnowledgeNodeSheet(this, this::closeGraphSheet, this::openGraphNode, this::openResearch);
        search = new TextBox(this) {
            @Override
            public void onTextChanged() {
                chooseOpeningPage = false;
                query = getText();
                if (page == Page.RELATIONS) overview.find(query);
                else {
                    list.top();
                    rebuildRows();
                }
            }
        };
        noteTitleBox = new TextBox(this) {
            @Override
            public void onTextChanged() {
                draftTitle = getText();
            }
        };
        noteRemarksBox = new TextBox(this) {
            @Override
            public void onTextChanged() {
                draftRemarks = getText();
            }
        };
        noteTitleBox.setMaxLength(128);
        noteRemarksBox.setMaxLength(2048);
        search.setMaxLength(80);
        search.ghostText = t("search").getString();
        data = new KnowledgeJournalData(KnowledgeClientState.snapshot());
        language = Language.getInstance();
        setSize(456, 246);
    }

    public boolean toolsOpen() {
        return mode == Mode.TOOLS;
    }

    /**
     * 没有绘图台时只读：能翻、能搜、能看，不能整理、联想或用工具。从别处（例如研究所的布告板）打开札记时就是这样。
     * Without a drawing desk the journal is read-only: browse, search and read, but no organising, linking or tools.
     * This is how it opens from elsewhere, such as the research institute's board.
     */
    public boolean readOnly() {
        return menu == null;
    }

    /** The entry the list should scroll to once its rows are built. */
    private KnowledgeKey reveal;

    /** Opens the archive at one entry, choosing its kind tab and scrolling the list to it, as a link from elsewhere does. */
    public void showEntry(KnowledgeKey key) {
        if (key == null) return;
        reveal = key;
        page = Page.ARCHIVE;
        kind = key.kind();
        mode = Mode.READ;
        focused = key;
        query = "";
        statusFilter = "";
        subtype = "";
        rowsDirty = true;
        rebuild();
    }

    public void resize(int width, int height) {
        if (width != getWidth() || height != getHeight() || layout == null) {
            setSize(width, height);
            rebuild();
        }
    }

    public void openLegacyProject(String project) {
        refreshSnapshot();
        if (researchProject(project) != null) openResearch(project);
        else {
            switchPage(Page.RESEARCH);
            notice = Component.translatable("knowledge.frostedresearch.research.legacy_guide"); noticeTicks = 160;
            rebuild();
        }
    }

    public void opened() {
        creativePreviewBack = null;
        refreshSnapshot();
        mode = Mode.READ;
        projectDetails = false;
        chooseOpeningPage = true;
        chooseOpeningResearch();
        rebuild();
        send(Action.REFRESH, List.of(), "", "", "");
    }

    private void chooseOpeningResearch() {
        page = Page.INBOX;
        focusedProject = null;
        rowsDirty = true;
        data.runs.stream().filter(KnowledgeJournalData.Run::open).findFirst().ifPresent(run -> {
            page = Page.RESEARCH;
            focusedProject = run.project();
            selectedRuns.put(run.project(), run.id());
            rowsDirty = true;
        });
    }

    public void refreshSnapshot() {
        if (snapshotSerial == KnowledgeClientState.serial() && language == Language.getInstance()) return;
        snapshotSerial = KnowledgeClientState.serial();
        language = Language.getInstance();
        data = new KnowledgeJournalData(KnowledgeClientState.snapshot());
        if (chooseOpeningPage) {
            chooseOpeningResearch();
            chooseOpeningPage = false;
        }
        pruneLinkCandidates();
        graphDirty = true;
        refreshInspectedPresence();
        Set<KnowledgeKey> retained = new HashSet<>();
        (page == Page.INBOX ? data.inbox : data.archive).forEach(e -> retained.add(e.key()));
        selected.removeIf(key -> !retained.contains(key) || page == Page.ARCHIVE && !data.entry(key).active());
        if (focused != null && data.entry(focused) == null) focused = null;
        if (focusedProject != null && researchProject(focusedProject) == null) focusedProject = null;
        rowsDirty = true;
        rebuild();
    }

    private void rebuild() {
        layout = KnowledgeLayout.of(getWidth(), getHeight(), page == Page.ARCHIVE && mode != Mode.TOOLS);
        refresh();
    }

    @Override
    public void addUIElements() {
        learn = remove = combine = null;
        if (mode == Mode.TOOLS) {
            buildTools();
            return;
        }
        if (page == Page.RESEARCH && projectDetails) {
            var project = researchProject(focusedProject);
            var frame = new ResearchProjectFrame(this, project == null ? t("page.research") : project.title(),
                    creativePreviewBack != null ? Component.translatable("gui.frostedresearch.archive.new_projects.preview")
                        : project == null ? Component.empty() : researchState(project),
                    List.of(t("research.tab.description"), t("research.tab.knowledge"), t("research.tab.tasks")),
                    projectTab, tab -> {
                        projectTab = tab;
                        mode = Mode.READ;
                        rebuild();
                    }, this::closeProjectDetails);
            frame.setPosAndSize(0, 0, getWidth(), getHeight());
            add(frame);
            int contentTop = ResearchProjectFrame.CONTENT_TOP + 8;
            reading.setPosAndSize(12, contentTop, getWidth() - 24,
                    Math.max(25, getHeight() - 14 - contentTop));
            reading.color(INK);
            reading.setVisible(true);
            add(reading);
            buildResearchReading(12, getWidth() - 24, getHeight() - 10);
            return;
        }
        buildHeader();
        if (page == Page.RELATIONS) {
            buildGraphPage();
            return;
        }
        int x = 14, w = layout.left();
        if (page == Page.INBOX || page == Page.ARCHIVE) {
            int tabWidth = w / 3;
            for (var value : KnowledgeKey.Kind.values()) {
                button(x + value.ordinal() * tabWidth, layout.header() + 6, tabWidth - 1, 17, t("kind." + value.name().toLowerCase(Locale.ROOT)), true, () -> {
                    rowsDirty = true;
                    kind = value;
                    focused = null;
                    subtype = "";
                    filterOpen = false;
                    list.top();
                    mode = Mode.READ;
                    rebuild();
                }).selected(kind == value);
            }
            search.setPosAndSize(x, layout.header() + 27, w - 23, 16);
            search.ghostText = t("search").getString();
            add(search);
            button(x + w - 20, layout.header() + 27, 20, 16, t("filter.short"), true, () -> {
                filterOpen = !filterOpen;
                rebuild();
            }).tooltip(t("filter.title"));
            if (filterOpen) buildFilters();
        } else {
            search.setPosAndSize(x, layout.header() + 8, w, 17);
            add(search);
            if (page == Page.RELATIONS)
                button(x, layout.header() + 28, w, 16, t(history ? "history.on" : "history.off"), true, () -> {
                    history = !history;
                    rebuildRows();
                }).selected(history);
        }
        list.setPosAndSize(x, layout.listTop() + (filterOpen ? 38 : 0), w, Math.max(25, layout.bottom() - layout.listTop() - (filterOpen ? 38 : 0)));
        list.selection(page == Page.INBOX && organize, value -> value instanceof KnowledgeKey key && selected.contains(key));
        list.setEnabled(mode != Mode.DELETE);
        add(list);
        buildReading();
        if (page == Page.ARCHIVE) buildTray();
        if (rowsDirty) rebuildRows();
        else updateListFocus();
    }

    private void buildHeader() {
        int tabX = getWidth() < KnowledgeLayout.WIDE ? 14 : 105, tabY = getWidth() < KnowledgeLayout.WIDE ? 30 : 12;
        for (Page value : Page.values()) {
            JournalButton tab = button(tabX + value.ordinal() * 43, tabY, 42, 18, t("page." + value.name().toLowerCase(Locale.ROOT)), true, () -> switchPage(value)).selected(page == value);
            if (value == Page.INBOX || value == Page.ARCHIVE) tab.tooltip(capacityLine(value));
        }
        if (!readOnly()) button(getWidth() - 122, 12, 57, 18, t("tools"), true, this::openTools);
        button(getWidth() - 63, 12, 48, 18, t(readOnly() ? "close" : "back"), true, back);
    }

    private void buildFilters() {
        List<String> statuses = page == Page.INBOX ? List.of("", "LEARNABLE", "NO_USE", "NOT_UNDERSTOOD", "NO_NEW_DIFFERENCE", "DEFINITION_UNAVAILABLE") : List.of("", "ACTIVE", "DORMANT");
        button(14, layout.header() + 47, layout.left(), 16, statusFilter.isEmpty() ? t("filter.all") : statusFilter.equals("DORMANT") ? t("filter.dormant") : KnowledgePresentation.status(statusFilter), true, () -> {
            rowsDirty = true;
            statusFilter = statuses.get((statuses.indexOf(statusFilter) + 1) % statuses.size());
            list.top();
            rebuild();
        });
        button(14, layout.header() + 64, layout.left(), 16, subtype.isEmpty() ? t("subtype.all") : KnowledgePresentation.subtype(subtype), true, () -> {
            List<String> types = new ArrayList<>(List.of(""));
            source().stream().filter(e -> e.key().kind() == kind).map(KnowledgeJournalData.Entry::subtype).filter(s -> !s.isBlank()).distinct().sorted().forEach(types::add);
            rowsDirty = true;
            subtype = types.get((types.indexOf(subtype) + 1) % types.size());
            list.top();
            rebuild();
        });
    }

    private JournalButton button(int x, int y, int width, int height, Component label, boolean quiet, Runnable action) {
        JournalButton b = new JournalButton(this, label, quiet, action);
        b.setPosAndSize(x, y, Math.max(1, width), height);
        add(b);
        return b;
    }

    private void buildReading() {
        int x = layout.rightX(), w = layout.rightWidth(), top = layout.header() + 12, bottom = layout.bottom();
        var entry = data.entry(focused);
        reading.setPosAndSize(x, top + 35, w, Math.max(25, bottom - top - 69));
        add(reading);
        reading.setVisible(true);
        reading.color(INK);
        if (mode == Mode.DELETE) {
            reading.text(List.of(t("delete.question", selected.size()), t("delete.explain")));
            button(x, bottom - 21, w / 2 - 3, 19, t("delete.confirm"), false, () -> {
                sendSelected(Action.DELETE);
                organize = false;
                mode = Mode.READ;
                rebuild();
            });
            button(x + w / 2 + 2, bottom - 21, w / 2 - 2, 19, t("cancel"), true, () -> {
                mode = Mode.READ;
                rebuild();
            });
            return;
        }
        if (mode == Mode.CANDIDATES) {
            reading.text(candidates.isEmpty() ? List.of(t("link.empty")) : List.of(
                    KnowledgePresentation.text(candidates.get(candidateIndex).getString("title")),
                    KnowledgePresentation.text(candidates.get(candidateIndex).getString("body")),
                    t("link.difficulty", candidates.get(candidateIndex).getInt("missing"), candidates.get(candidateIndex).getInt("numbers"))));
            if (candidates.size() > 1) {
                button(x, top + 14, 22, 16, Component.literal("‹"), true, () -> {
                    candidateIndex = Math.floorMod(candidateIndex - 1, candidates.size());
                    rebuild();
                });
                button(x + 26, top + 14, 22, 16, Component.literal("›"), true, () -> {
                    candidateIndex = (candidateIndex + 1) % candidates.size();
                    rebuild();
                });
                button(x + 52, top + 14, 44, 16, Component.literal((candidateIndex + 1) + " / " + candidates.size()), true, () -> {
                }).setEnabled(false);
            }
            button(x, bottom - 21, w - 48, 19, t("link.accept"), false, () -> send(Action.LINK, List.copyOf(selected), candidates.get(candidateIndex).getString("rule"), "", "")).setEnabled(!candidates.isEmpty());
            button(x + w - 44, bottom - 21, 44, 19, t("cancel"), true, () -> {
                mode = Mode.READ;
                rebuild();
            });
            return;
        }
        if (mode == Mode.THINK && entry != null) {
            reading.text(List.of(t("think.text")));
            button(x, top + 66, w, 20, t("think.sleep"), false, () -> {
                send(Action.DREAM_TOPIC, List.of(focused), "", "", "");
                mode = Mode.READ;
                rebuild();
            });
            button(x, top + 91, w, 20, partner.isBlank() ? t("think.partner") : Component.literal(partner), true, this::cyclePartner);
            button(x, bottom - 21, w - 48, 19, t("think.discuss"), false, () -> send(Action.DISCUSS, List.of(focused), partner, "", "")).setEnabled(!partner.isBlank());
            button(x + w - 44, bottom - 21, 44, 19, t("cancel"), true, () -> {
                mode = Mode.READ;
                rebuild();
            });
            return;
        }
        if (page == Page.HINTS) {
            reading.text(hintIndex >= 0 && hintIndex < data.hints.size() ? List.of(data.hints.get(hintIndex), t("hint.reflect")) : List.of(t("empty.hints")));
            return;
        }
        if (page == Page.RESEARCH) {
            buildResearchReading(x, w, bottom);
            return;
        }
        reading.setVisible(true);
        List<Component> paragraphs = new ArrayList<>();
        if (entry == null) {
            paragraphs.add(capacityLine(page));
            paragraphs.add(t(page == Page.INBOX ? "empty.inbox" : "empty.archive"));
        } else {
            if (!entry.body().getString().isBlank()) paragraphs.add(entry.body());
            paragraphs.addAll(entry.summary());
            if (details) {
                paragraphs.addAll(entry.details());
                paragraphs.add(KnowledgePresentation.source(entry.source()));
            }
            if (page == Page.INBOX && !entry.status().equals("LEARNABLE") || page == Page.ARCHIVE && !entry.active())
                paragraphs.add(KnowledgePresentation.status(entry.status()));
        }
        reading.text(paragraphs);
        if (entry != null) button(x, top + 18, w, 14, t(details ? "details.hide" : "details.show"), true, () -> {
            details = !details;
            rebuild();
        });
        if (readOnly()) {
            // Read-only: nothing to do with the entry here, so the text keeps the whole pane.
        } else if (page == Page.INBOX && organize) {
            learn = button(x, bottom - 45, w / 2 - 3, 19, t("learn.selection", selected.size()), false, () -> sendSelected(Action.LEARN));
            remove = button(x + w / 2 + 2, bottom - 45, w / 2 - 2, 19, t("remove.selection"), true, () -> {
                mode = Mode.DELETE;
                rebuild();
            });
            button(x, bottom - 22, w / 2 - 3, 17, t("select.all"), true, () -> {
                filtered.forEach(e -> selected.add(e.key()));
                rebuild();
            });
            button(x + w / 2 + 2, bottom - 22, w / 2 - 2, 17, t("done"), true, () -> {
                organize = false;
                selected.clear();
                rebuild();
            });
            reading.setHeight(Math.max(20, reading.getHeight() - 23));
        } else {
            if (page == Page.INBOX) {
                learn = button(x, bottom - 23, w / 2 - 3, 20, t("learn"), false, () -> {
                    selected.clear();
                    selected.add(focused);
                    sendSelected(Action.LEARN);
                });
                button(x + w / 2 + 2, bottom - 23, w / 2 - 2, 20, t("organize"), true, () -> {
                    organize = true;
                    selected.clear();
                    rebuild();
                });
            } else {
                combine = button(x, bottom - 23, w / 2 - 3, 20, t(selected.contains(focused) ? "tray.remove" : "tray.add"), false, () -> toggleTray(focused));
                button(x + w / 2 + 2, bottom - 23, w / 2 - 2, 20, t("think"), true, () -> {
                    mode = Mode.THINK;
                    rebuild();
                }).setEnabled(entry != null && entry.active());
            }
            if (entry != null) button(x, bottom - 43, w, 16, t("copy"), true, this::openTools)
                    .tooltip(entry.element().canExportNote() ? t("copy") : t("tools.no_item_notes")).setEnabled(entry.element().canExportNote());
            reading.setHeight(Math.max(20, reading.getHeight() - 21));
        }
        if (learn != null)
            learn.setEnabled(!KnowledgeWorkbenchBatch.running() && (organize ? !selected.isEmpty() : entry != null && entry.status().equals("LEARNABLE")));
        if (remove != null) remove.setEnabled(!selected.isEmpty() && !KnowledgeWorkbenchBatch.running());
        if (combine != null)
            combine.setEnabled(entry != null && entry.active() && (selected.size() < 5 || selected.contains(focused)));
    }

    /**
     * A project's aims and requirements, with the actions its open run allows. The server judges every action.
     */
    private KnowledgeJournalData.Run selectedRun(String project) {
        if (creativePreviewBack != null) return null;
        var run=data.openRun(project,selectedRuns.get(project));
        if(run!=null)selectedRuns.put(project,run.id());
        return run;
    }
    private void buildResearchReading(int x, int w, int bottom) {
        var project = researchProject(focusedProject);
        if (project == null) {
            reading.text(List.of(t(researchProjects().isEmpty() ? "research.empty" : "research.choose")));
            return;
        }
        if (!projectDetails) {
            List<Component> summary = new ArrayList<>();
            summary.add(researchState(project));
            var current = selectedRun(project.id());
            if (current != null && !current.stage().id().isBlank()) summary.add(current.stage().title());
            if (!project.outputTitles().isEmpty()) {
                summary.add(t("graph.expected_results"));
                summary.addAll(project.outputTitles());
            }
            reading.text(summary);
            button(x, bottom - 23, w, 20, t("research.details"), false, () -> {
                chooseOpeningPage = false;
                projectDetails = true;
                projectTab = 0;
                rebuild();
            });
            reading.setHeight(Math.max(20, reading.getHeight() - 23));
            return;
        }
        if (creativePreviewBack == null && project.startStatus().equals("LEGACY_COMPLETED")) {
            reading.text(List.of(Component.translatable("knowledge.frostedresearch.research.legacy_completed"), Component.translatable("knowledge.frostedresearch.research.legacy_completed_explain")));
            addResearchRewardButton(project.id(), x, w, bottom);
            return;
        }
        var run = selectedRun(project.id());
        if (mode == Mode.ABANDON && run != null) {
            reading.text(List.of(t("research.abandon.question"), t("research.abandon.explain")));
            button(x, bottom - 21, w / 2 - 3, 19, t("research.abandon.confirm"), false, () -> {
                send(Action.ABANDON_RESEARCH, List.of(), run.id(), "", "");
                mode = Mode.READ;
                rebuild();
            });
            button(x + w / 2 + 2, bottom - 21, w / 2 - 2, 19, t("cancel"), true, () -> {
                mode = Mode.READ;
                rebuild();
            });
            return;
        }
        var choices=data.openRuns(project.id());
        if(run!=null && choices.size()>1) {
            int index=choices.indexOf(run),row=reading.getY();
            button(x,row,20,19,Component.literal("‹"),true,()->{selectedRuns.put(project.id(),choices.get(Math.floorMod(index-1,choices.size())).id());requirementIndex=0;rebuild();});
            button(x+24,row,w-48,19,KnowledgeJournalData.runLabel(run),true,()->{}).setEnabled(false);
            button(x+w-20,row,20,19,Component.literal("›"),true,()->{selectedRuns.put(project.id(),choices.get((index+1)%choices.size()).id());requirementIndex=0;rebuild();});
            reading.setPosAndSize(x,row+23,w,Math.max(20,reading.getHeight()-23));
        }
        List<Component> paragraphs = new ArrayList<>();
        long standby=data.runs.stream().filter(r -> r.project().equals(project.id()) && r.status().equals("standby")).count();
        if(standby>0)paragraphs.add(t("research.standby",standby));
        if (projectTab == 0) paragraphs.add(project.body().getString().isBlank() ? researchState(project) : project.body());
        if (projectTab == 0 && !project.outputTitles().isEmpty()) {
            paragraphs.add(t("graph.expected_results"));
            paragraphs.addAll(project.outputTitles());
        }
        if (projectTab == 1 && !project.accessConditions().isEmpty()) {
            paragraphs.add(t("research.access"));
            Map<String, Integer> rowNumbers = new LinkedHashMap<>();
            project.accessConditions().forEach(row -> rowNumbers.put(row.id(), rowNumbers.size() + 1));
            for (var row : project.accessConditions()) {
                Component label = row.hidden() ? t("research.unknown_knowledge") : row.title();
                paragraphs.add(Component.literal(rowNumbers.get(row.id()) + ". " + (row.hidden() ? "? " : row.met() ? "✓ " : "○ ")).append(label)
                    .append(row.required() ? Component.empty() : t("research.reference")));
                if (!row.hidden() && !row.hint().getString().isBlank()) paragraphs.add(row.hint());
                if (!row.met() && !row.inboxKeys().isEmpty()) paragraphs.add(t("research.inbox_available"));
            }
            for (var group : project.groups()) {
                paragraphs.add(t("research.access_group", group.conditions().stream().map(rowNumbers::get).filter(Objects::nonNull).map(Object::toString).collect(java.util.stream.Collectors.joining(", "))));
                if (group.hidden() && !group.hint().getString().isBlank()) paragraphs.add(group.hint());
            }
        }
        var requirements = run != null ? run.requirements() : project.requirements();
        boolean actionable = requirements.stream().anyMatch(r -> !r.type().equals("observation"));
        var displayed=creativePreviewBack != null ? null : run!=null ? run : data.runs.stream().filter(r -> r.project().equals(project.id()) && r.status().equals("completed")).reduce((a,b) -> b).orElse(null);
        if(projectTab == 2 && displayed!=null && !displayed.stage().id().isBlank()) {
            List.of(displayed.stage().title(), displayed.stage().objective(), displayed.stage().method()).stream()
                .filter(text -> !text.getString().isBlank()).forEach(paragraphs::add);
            paragraphs.addAll(displayed.stage().conclusions());
            if(run!=null && !run.stage().available()) paragraphs.add(t("research.stage_unavailable"));
            if(run!=null && !run.stage().recipes().isEmpty()) {
                paragraphs.add(t("research.temporary_recipes"));
                var level=net.minecraft.client.Minecraft.getInstance().level;
                if(level!=null) for(String recipe:run.stage().recipes()) level.getRecipeManager().byKey(new net.minecraft.resources.ResourceLocation(recipe))
                    .map(r -> r.getResultItem(level.registryAccess())).filter(stack -> !stack.isEmpty()).ifPresent(stack -> paragraphs.add(stack.getHoverName()));
            }
        }
        if (projectTab == 1 && project.accessConditions().isEmpty()) paragraphs.add(t("research.access_none"));
        if (projectTab == 2 && requirements.isEmpty()) paragraphs.add(t(project.staged() ? project.completed() ? "research.state.completed" : run==null ? "research.stage_after_start" : "research.stage_ready" : "research.no_steps"));
        else if (projectTab == 2) {
            paragraphs.add(t("research.requirements"));
            requirementIndex = Math.floorMod(requirementIndex, requirements.size());
            for (int i = 0; i < requirements.size(); i++) {
                var requirement = requirements.get(i);
                if (!requirement.method().getString().isBlank()) paragraphs.add(requirement.method());
                paragraphs.add(requirementLine(requirement, run != null, run != null && actionable && i == requirementIndex));
            }
            if (run != null) paragraphs.addAll(requirementDetails(requirements.get(requirementIndex), run));
            else requirements.stream().filter(r -> r.labor() != null).findFirst().ifPresent(r -> paragraphs.add(t("research.labor.has_collaboration")));
        }
        reading.text(paragraphs);
        if (creativePreviewBack != null) return;
        if (run == null) {
            if (readOnly()) return;
            if (addResearchRewardButton(project.id(), x, w, bottom)) return;
            boolean startable = project.startStatus().equals("LEARNABLE") && (project.staged() || !requirements.isEmpty());
            button(x, bottom - 23, w, 20, t("research.start"), false,
                    () -> send(Action.START_RESEARCH, List.of(), project.id(), "", ""))
                    .tooltip(startable ? t("research.start") : researchState(project)).setEnabled(startable);
            var inboxKey = project.accessConditions().stream().filter(row -> !row.met()).flatMap(row -> row.inboxKeys().stream()).findFirst();
            if (inboxKey.isPresent()) {
                button(x, bottom - 45, w, 19, t("research.inbox_available"), true, () -> {
                    switchPage(Page.INBOX); focused = inboxKey.get(); rebuild();
                });
            }
            reading.setHeight(Math.max(20, reading.getHeight() - (inboxKey.isPresent() ? 45 : 21)));
            return;
        }
        if (projectTab != 2) {
            button(x, bottom - 45, w, 19, t("research.tab.tasks"), true, () -> {
                projectTab = 2;
                rebuild();
            });
        } else if (!requirements.isEmpty() && actionable) {
            var requirement = requirements.get(requirementIndex);
            int ax = x, aw = w;
            if (requirements.size() > 1) {
                button(x, bottom - 45, 20, 19, Component.literal("‹"), true, () -> {
                    requirementIndex--;
                    rebuild();
                });
                button(x + w - 20, bottom - 45, 20, 19, Component.literal("›"), true, () -> {
                    requirementIndex++;
                    rebuild();
                });
                ax = x + 24;
                aw = w - 48;
            }
            if (!readOnly()) requirementAction(requirement, run, ax, bottom - 45, aw);
        }
        if (readOnly()) return;
        boolean staged=!run.stage().id().isBlank();
        button(x, bottom - 22, w / 2 - 3, 19, t(staged && !run.stage().last() ? "research.advance_stage" : "research.complete"), false,
                () -> { if(staged && !run.stage().last()) send(Action.ADVANCE_STAGE,List.of(),run.id(),"","",run.stage().id());
                        else send(Action.COMPLETE_RESEARCH,List.of(),run.id(),"",""); })
                .setEnabled(staged ? run.stage().available() && run.stage().ready() : !requirements.isEmpty() && requirements.stream().allMatch(KnowledgeJournalData.Requirement::satisfied));
        button(x + w / 2 + 2, bottom - 22, w / 2 - 2, 19, t("research.abandon"), true, () -> {
            mode = Mode.ABANDON;
            rebuild();
        });
        reading.setHeight(Math.max(20, reading.getHeight() - (projectTab != 2 || actionable ? 46 : 23)));
    }

    private boolean addResearchRewardButton(String project, int x, int width, int bottom) {
        var research = LegacyResearchClient.pendingItemReward(project).map(FHResearch::getResearch);
        if (research.isEmpty()) return false;
        button(x, bottom - 23, width, 20, Component.translatable("gui.frostedresearch.research.claim_rewards"), false,
                () -> FRNetwork.INSTANCE.sendToServer(new FHEffectTriggerPacket(research.get())));
        reading.setHeight(Math.max(20, reading.getHeight() - 23));
        return true;
    }

    private void requirementAction(KnowledgeJournalData.Requirement requirement, KnowledgeJournalData.Run run, int x, int y, int w) {
        if (requirement.type().equals("observation")) return;
        if (requirement.satisfied()) {
            button(x, y, w, 19, t("research.requirement_done"), true, () -> {
            }).setEnabled(false);
            return;
        }
        if (requirement.type().equals("minigame")) {
            boolean foldline = isFoldline(requirement);
            var label = t(minigameKey(requirement) + "_start");
            button(x,y,w,19,label,false,() -> {
                if (getParent() instanceof DrawDeskScreen desk) {
                    var project = researchProject(run.project());
                    var title = project == null ? label : project.title();
                    if (isNesting(requirement)) desk.openNesting(run.id(), requirement.id(), title, requirement.game().endsWith("_fill"));
                    else if (isDraft(requirement)) desk.openDraft(run.id(), requirement.id(), title);
                    else if (foldline) desk.openFoldline(run.id(), requirement.id(), title);
                    else desk.openAirflow(run.id(), requirement.id(), title);
                }
            });
            return;
        }
        if (requirement.sample()) {
            button(x, y, w, 19, t("research.sample.submit"), false,
                () -> send(Action.SUBMIT_SAMPLE, List.of(), run.id(), "", "", requirement.id()))
                .tooltip(t("research.sample.explain"));
            return;
        }
        if (requirement.labor() != null && requirement.playerRemaining() == 0) {
            // The player's part is done; required institute labor is still under way.
            button(x, y, w, 19, t("research.labor.waiting"), true, () -> {
            }).tooltip(t("research.labor.waiting.explain")).setEnabled(false);
            return;
        }
        if (requirement.experiment()) {
            // Experiments run on an experiment table, which lists the team's experiments itself.
            button(x, y, w, 19, t("research.experiment.at_table"), true, () -> {
            }).tooltip(t("research.experiment.explain", requirement.duration() / 20)).setEnabled(false);
            return;
        }
        if (requirement.evidence()) {
            button(x, y, w, 19, t("research.evidence.submit"), false,
                    () -> send(Action.SUBMIT_EVIDENCE, List.of(), run.id(), "", "", requirement.id()))
                    .tooltip(t(requirement.ready() ? "research.evidence.ready" : "research.evidence.not_ready")).setEnabled(requirement.ready());
            return;
        }
        if (calculating(run, requirement)) {
            button(x, y, w / 2 - 2, 19, t("research.calculation.continue"), false, back);
            button(x + w / 2 + 2, y, w - w / 2 - 2, 19, t("research.calculation.stop"), true,
                    () -> send(Action.STOP_CALCULATION, List.of(), run.id(), "", "", requirement.id()));
        } else button(x, y, w, 19, t("research.calculation.start"), false,
                () -> send(Action.CALCULATE, List.of(), run.id(), "", "", requirement.id()))
                .tooltip(t("research.calculation.explain", GenerateInfo.numberCount(requirement.level())));
    }

    private boolean calculating(KnowledgeJournalData.Run run, KnowledgeJournalData.Requirement requirement) {
        if (menu == null) return false;
        try {
            return menu.getBlock().isCalculating(java.util.UUID.fromString(run.id()), requirement.id());
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private static boolean isNesting(KnowledgeJournalData.Requirement r) {
        return r.game().equals("frostedresearch:nesting_pack") || r.game().equals("frostedresearch:nesting_fill");
    }

    private static boolean isDraft(KnowledgeJournalData.Requirement r) {
        return com.teammoeg.frostedresearch.knowledge.game.DraftingSheet.matches(net.minecraft.resources.ResourceLocation.tryParse(r.game()));
    }

    private static String minigameKey(KnowledgeJournalData.Requirement r) {
        if (isDraft(r)) return "research.drafting";
        if (isNesting(r)) return r.game().endsWith("_fill") ? "research.nesting_fill" : "research.nesting_pack";
        return isFoldline(r) ? "research.foldline" : "research.airflow";
    }

    private static boolean isFoldline(KnowledgeJournalData.Requirement requirement) {
        return com.teammoeg.frostedresearch.knowledge.game.FoldlineGame.ID.toString().equals(requirement.game());
    }

    private Component requirementLine(KnowledgeJournalData.Requirement r, boolean started, boolean selected) {
        Component title = r.title().getString().isBlank()
                ? t(r.type().equals("minigame") ? minigameKey(r) + "_start" : r.type().equals("observation") ? "research.observe_target" : r.sample() ? "research.sample" : r.evidence() ? "research.evidence" : r.experiment() ? "research.experiment" : "research.calculation") : r.title();
        if(r.optional()) title=title.copy().append(t("research.optional"));
        if (!started) return t("research.line.plain", title);
        Component progress = r.type().equals("minigame") || r.type().equals("observation") ? t(r.satisfied() ? "research.requirement_done" : "research.task_waiting") : r.sample() ? t("research.sample.progress", r.done()) : r.evidence()
                ? t(r.satisfied() ? "research.evidence.done" : r.ready() ? "research.evidence.ready_short" : "research.evidence.waiting")
                : playerProgress(r);
        return t(selected ? "research.line.selected" : r.satisfied() ? "research.line.done" : "research.line.open", title, progress);
    }

    /**
     * Games or experiments done, with the days of required institute labor beside them.
     */
    private static Component playerProgress(KnowledgeJournalData.Requirement r) {
        Component own = r.experiment() ? t("research.experiment.progress", r.done(), r.count()) : t("research.calculation.progress", r.done(), r.count());
        var labor = r.labor();
        if (labor == null || !labor.required()) return own;
        Component institute = t("research.labor.days", days(labor.done() / labor.workers()), labor.days());
        return r.count() == 0 ? institute : t("research.labor.with", own, institute);
    }

    /**
     * 实验的现场与准备：哪张实验台在做、做到哪一步，以及要准备的材料、产物和场地要求。
     * Where an experiment runs and how far it is, then the materials, products and site it needs.
     */
    private List<Component> experimentDetails(KnowledgeJournalData.Requirement r, KnowledgeJournalData.Run run) {
        List<Component> lines = new ArrayList<>();
        long time = net.minecraft.client.Minecraft.getInstance().level == null ? 0 : net.minecraft.client.Minecraft.getInstance().level.getGameTime();
        var tables = data.tablesFor(run.id(), r.id());
        // A finished experiment needs no table any more; only point to one while runs are still owed.
        if (tables.isEmpty() && !r.satisfied() && r.playerRemaining() > 0) lines.add(t("research.experiment.no_table"));
        for (var table : tables) {
            Component at = Component.literal(table.pos().getX() + ", " + table.pos().getY() + ", " + table.pos().getZ());
            lines.add(switch (table.status()) {
                case "RUNNING" -> t("research.experiment.table.running", at,
                        Math.round(100F * table.progressAt(time) / Math.max(1, table.duration())));
                case "PAUSED" -> t("research.experiment.table.paused", at, Component.translatableWithFallback(
                        "gui.frostedresearch.experiment.reason." + (table.reason().isEmpty() ? "other" : table.reason()),
                        Component.translatable("gui.frostedresearch.experiment.reason.other").getString()));
                default -> t("research.experiment.table.preparing", at);
            });
        }
        // The site's needs, then the benches: how many, each material used up or kept, and the products.
        for (var need : r.setup().needs())
            lines.add(need.key().equals("need.bench") || need.key().equals("need.bench.extra")
                    ? t("research.experiment.benches", need.component()) : t("research.experiment.need", need.component()));
        return lines;
    }

    private List<Component> requirementDetails(KnowledgeJournalData.Requirement r, KnowledgeJournalData.Run run) {
        List<Component> lines = new ArrayList<>();
        if(r.type().equals("observation")) return lines;
        if(r.type().equals("minigame")) { lines.add(t(minigameKey(r) + "_explain"));return lines; }
        if (r.sample()) { lines.add(t("research.sample.explain")); return lines; }
        if (r.experiment()) {
            if (r.count() > 0) lines.add(t("research.experiment.explain", r.duration() / 20));
            if (r.setup() != null) lines.addAll(experimentDetails(r, run));
            return lines;
        }
        if (!r.evidence()) {
            if (r.count() > 0) lines.add(t("research.calculation.explain", GenerateInfo.numberCount(r.level())));
            if (r.labor() != null) lines.addAll(laborDetails(r, run));
            return lines;
        }
        if (r.satisfied()) {
            lines.add(t("research.evidence.used"));
            r.bound().forEach(key -> lines.add(data.title(key)));
            return lines;
        }
        for (int i = 0; i < r.slots().size(); i++)
            lines.add(r.slots().get(i) == 0 ? t("research.evidence.slot_none", i + 1) : t("research.evidence.slot", i + 1, r.slots().get(i)));
        return lines;
    }

    /**
     * What institute researchers do for this requirement, what they have put in and what the last settlement gave it.
     */
    private List<Component> laborDetails(KnowledgeJournalData.Requirement r, KnowledgeJournalData.Run run) {
        var labor = r.labor();
        List<Component> lines = new ArrayList<>();
        Component who = labor.education() > 0
                ? t("research.labor.workers_educated", labor.workers(), education(labor.education()))
                : t("research.labor.workers", labor.workers());
        lines.add(t(labor.required() ? "research.labor.required" : "research.labor.optional", who, labor.days()));
        if (!labor.items().isEmpty()) {
            MutableComponent items = Component.empty();
            for (int i = 0; i < labor.items().size(); i++) {
                if (i > 0) items.append(t("research.labor.item_separator"));
                items.append(labor.items().get(i));
            }
            lines.add(t("research.labor.items", items));
        }
        if (labor.required()) lines.add(t("research.labor.progress", days(Math.min(labor.done(), labor.share())), days(labor.share())));
        else {
            double current = labor.remaining() <= 1e-6 ? labor.share() : labor.done() - labor.shares() * labor.share();
            lines.add(t("research.labor.progress", days(Math.max(0, current)), days(labor.share())));
            if (labor.shares() > 0) lines.add(t("research.labor.shares", labor.shares()));
        }
        var day = data.laborDay;
        var allocation = day == null ? null : day.allocation(run.id(), r.id());
        if (allocation == null) lines.add(t(day != null && day.total() <= 1e-6 ? "research.labor.last_idle" : "research.labor.none_yet"));
        else if (allocation.given() <= 1e-6)
            lines.add(t(allocation.itemsShort() ? "research.labor.last_no_items" : "research.labor.last_no_workers"));
        else lines.add(t(allocation.itemsShort() ? "research.labor.last_short" : "research.labor.last", days(allocation.given())));
        return lines;
    }

    /** Resident education level names come from the town's translations. */
    private static Component education(int level) {
        return Component.translatable("gui.frostedheart.town_manager.education_level." + level);
    }

    /** Worker-days and days of labor, floored to two decimals so unfinished work never reads as done. */
    private static String days(double value) {
        double safe = Double.isFinite(value) && value > 0 ? value : 0;
        return String.format(Locale.ROOT, "%.2f", Math.floor(safe * 100 + 1e-6) / 100);
    }

    /**
     * Observation records held against the limit; the part granted beyond the configured base is named.
     */
    private Component capacityLine(Page shown) {
        var capacity = data.capacity;
        boolean inbox = shown == Page.INBOX;
        int used = inbox ? capacity.inboxUsed() : capacity.archiveUsed();
        int limit = inbox ? capacity.inboxLimit() : capacity.archiveLimit();
        int extra = limit - (inbox ? capacity.inboxBase() : capacity.archiveBase());
        Component line = t(inbox ? "capacity.inbox" : "capacity.archive", used, limit);
        return extra > 0 ? t("capacity.extended", line, extra) : line;
    }

    /**
     * Projects disclosed by archived ideas, followed by open runs whose idea has since left the archive.
     */
    private List<KnowledgeJournalData.Project> researchProjects() {
        List<KnowledgeJournalData.Project> projects = new ArrayList<>(data.projects.stream().filter(p -> p.active() || history).toList());
        Set<String> known = new HashSet<>();
        projects.forEach(project -> known.add(project.id()));
        for (var run : data.runs)
            if (run.open() && known.add(run.project()))
                projects.add(new KnowledgeJournalData.Project(run.project(), run.title(), run.origins(), List.of(), true, false,
                        Component.empty(), run.requirements(), "", run.id(), List.of(), List.of()));
        return projects;
    }

    private List<KnowledgeJournalData.Project> orderedResearchProjects() {
        var projects = researchProjects();
        Set<String> running = data.runs.stream().filter(KnowledgeJournalData.Run::open)
                .map(KnowledgeJournalData.Run::project).collect(java.util.stream.Collectors.toSet());
        projects.sort(Comparator.comparingInt(project -> researchOrder(project, running)));
        return projects;
    }

    private static int researchOrder(KnowledgeJournalData.Project project, Set<String> running) {
        if (project.startStatus().equals("ALREADY_OWNED") || project.startStatus().equals("LEGACY_COMPLETED")) return 3;
        if (running.contains(project.id())) return 0;
        if (project.startStatus().equals("LEARNABLE") && (project.staged() || !project.requirements().isEmpty())) return 1;
        return project.completed() ? 3 : 2;
    }

    private void pruneLinkCandidates() {
        candidates.removeIf(candidate -> candidate.contains("output") && data.entry(
                new KnowledgeKey(KnowledgeKey.Kind.IDEA, candidate.getString("output"))) != null);
        candidateIndex = Math.min(candidateIndex, Math.max(0, candidates.size() - 1));
    }

    private KnowledgeJournalData.Project researchProject(String id) {
        if (creativePreviewBack != null) {
            var player = Minecraft.getInstance().player;
            return player != null && player.isCreative() ? data.creativeProjects.stream()
                .filter(project -> project.id().equals(id)).findFirst().orElse(null) : null;
        }
        return id == null ? null : researchProjects().stream().filter(project -> project.id().equals(id)).findFirst().orElse(null);
    }

    private Component researchState(KnowledgeJournalData.Project project) {
        var run = selectedRun(project.id());
        if(project.startStatus().equals("ALREADY_OWNED"))return t("research.state.completed");
        if (project.startStatus().equals("LEGACY_COMPLETED")) return Component.translatable("knowledge.frostedresearch.research.legacy_completed");
        if (run != null)
            return !run.requirements().isEmpty() && run.requirements().stream().allMatch(KnowledgeJournalData.Requirement::satisfied)
                ? t("research.state.completable") : t("research.state.open", run.requirements().stream().filter(KnowledgeJournalData.Requirement::satisfied).count(), run.requirements().size());
        if (project.completed() && !project.startStatus().equals("LEARNABLE")) return t("research.state.completed");
        if (project.requirements().isEmpty() && !project.staged()) return t("research.state.no_steps");
        return t(switch (project.startStatus()) {
            case "LEARNABLE" -> "research.state.ready";
            case "ALREADY_OWNED" -> "research.state.completed";
            case "DEFINITION_UNAVAILABLE" -> "research.state.unavailable";
            default -> "research.state.needs_knowledge";
        });
    }

    /**
     * Opens the research page on one project, as the graph's project sheet does.
     */
    void openResearch(String project) {
        switchPage(Page.RESEARCH);
        focusedProject = project;
        projectDetails = true;
        projectTab = 0;
        rowsDirty = true;
        rebuild();
    }

    /** Opens an inspection-only project sheet without changing discoveries, runs or recipe access. */
    public void openCreativeProject(String project, Runnable returnToArchive) {
        chooseOpeningPage = false;
        refreshSnapshot();
        creativePreviewBack = returnToArchive;
        openResearch(project);
    }

    private void buildTray() {
        int y = getHeight() - 55, x = 14, actionWidth = 69, cardWidth = Math.max(30, (getWidth() - 38 - actionWidth) / 5);
        int index = 0;
        for (KnowledgeKey key : selected) {
            button(x + index * cardWidth, y, cardWidth - 3, 28, data.title(key), false, () -> toggleTray(key)).tooltip(t("tray.remove_record", data.title(key)));
            index++;
        }
        button(getWidth() - actionWidth - 15, y, actionWidth, 28, t("link.try"), false, () -> send(Action.PREVIEW_LINK, List.copyOf(selected), "", "", "")).tooltip(t("link.explain"));
    }

    private void buildGraphPage() {
        int width = getWidth(), top = layout.header() + 8;
        search.setPosAndSize(14, top, Math.max(65, width - 223), 17);
        add(search);
        button(width - 204, top, 94, 17, t(history ? "history.on" : "history.off"), true, () -> {
            history = !history;
            graphDirty = true;
            rebuild();
        }).selected(history);
        button(width - 106, top, 44, 17, t("graph.fit"), true, overview::fit);
        button(width - 58, top, 20, 17, Component.literal("−"), true, () -> overview.zoom(1 / 1.25));
        button(width - 34, top, 20, 17, Component.literal("+"), true, () -> overview.zoom(1.25));
        overview.setPosAndSize(14, layout.header() + 31, width - 28, getHeight() - layout.header() - 54);
        add(overview);
        if (graphDirty) {
            graphModel = new KnowledgeGraphModel(data, history);
            overview.model(graphModel);
            graphDirty = false;
        }
        overview.find(query);
        int sheetWidth = Math.min(326, width - 34), sheetHeight = Math.min(250, getHeight() - 24);
        nodeSheet.setPosAndSize((width - sheetWidth) / 2, (getHeight() - sheetHeight) / 2, sheetWidth, sheetHeight);
        if (nodeSheet.isVisible()) {
            var node = graphModel.byId.get(nodeSheet.nodeId());
            if (node == null) closeGraphSheet();
            else nodeSheet.show(data, node);
        }
        add(nodeSheet);
    }

    private void openGraphNode(KnowledgeGraphModel.Node node) {
        getLayerHolder().focusOn(null);
        focused = node.key();
        if (focused != null) kind = focused.kind();
        nodeSheet.show(data, node);
        overview.setEnabled(false);
    }

    private void openGraphNode(String id) {
        if (graphModel != null && graphModel.byId.containsKey(id)) openGraphNode(graphModel.byId.get(id));
    }

    private void closeGraphSheet() {
        nodeSheet.setVisible(false);
        nodeSheet.setEnabled(false);
        overview.setEnabled(true);
    }

    @Override
    public boolean onMousePressed(MouseButton button) {
        if (nodeSheet.isVisible()) {
            if (nodeSheet.isMouseOver()) nodeSheet.onMousePressed(button);
            else closeGraphSheet();
            return true;
        }
        return super.onMousePressed(button);
    }

    @Override
    public boolean onMouseScrolled(double delta) {
        if (nodeSheet.isVisible()) {
            nodeSheet.onMouseScrolled(delta);
            return true;
        }
        return super.onMouseScrolled(delta);
    }

    private void buildTools() {
        int x = 149, w = getWidth() - 165;
        button(getWidth() - 62, 13, 47, 18, t("return"), true, () -> {
            getLayerHolder().focusOn(null);
            mode = Mode.READ;
            surfaceChanged.run();
            rebuild();
        });
        reading.setVisible(true);
        reading.setPosAndSize(x, 40, w, 34);
        reading.text(List.of(toolFeedback.getString().isBlank() ? t("tools.read_help") : toolFeedback));
        reading.color(toolFeedback.getString().isBlank() ? INK : ACCENT);
        add(reading);
        retrieve = button(x, 77, w, 20, t("tools.read"), false, () -> send(Action.RETRIEVE, List.of(), "", "", "")).tooltip(t("tools.read_help"));
        var entry = data.entry(focused);
        toolSelection.setPosAndSize(47, 38, 76, 37);
        toolSelection.text(List.of(entry == null ? t("tools.no_open_note") : entry.title()));
        add(toolSelection);
        updateRetrieveButton();
        noteTitleBox.ghostText = t("note.title").getString();
        noteTitleBox.setText(draftTitle, false);
        noteTitleBox.setPosAndSize(x, 117, w, 18);
        add(noteTitleBox);
        noteRemarksBox.ghostText = t("note.remarks").getString();
        noteRemarksBox.setText(draftRemarks, false);
        noteRemarksBox.setPosAndSize(x, 141, w, 18);
        add(noteRemarksBox);
        button(x, 167, w, 21, t("tools.write"), false, () -> send(Action.EXPORT, List.of(focused), "", draftTitle, draftRemarks)).setEnabled(entry != null && entry.element().canExportNote());
    }

    private void cyclePartner() {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        List<String> partners = mc.level.players().stream().filter(p -> p != mc.player && p.distanceToSqr(mc.player) <= 64).map(p -> p.getGameProfile().getName()).sorted().toList();
        partner = partners.isEmpty() ? "" : partners.get((partners.indexOf(partner) + 1) % partners.size());
        rebuild();
    }

    private List<KnowledgeJournalData.Entry> source() {
        return page == Page.INBOX ? data.inbox : data.archive;
    }

    private void rebuildRows() {
        if (mode == Mode.TOOLS) return;
        List<JournalList.Row> rows = new ArrayList<>();
        String needle = query.toLowerCase(Locale.ROOT);
        if (page == Page.INBOX || page == Page.ARCHIVE) {
            filtered = source().stream().filter(e -> e.key().kind() == kind).filter(e -> subtype.isEmpty() || subtype.equals(e.subtype()))
                    .filter(e -> statusFilter.isEmpty() || statusFilter.equals("DORMANT") ? statusFilter.isEmpty() || !e.active() : statusFilter.equals(e.status()))
                    .filter(e -> e.search().contains(needle)).toList();
            Map<String, List<KnowledgeJournalData.Entry>> groups = new LinkedHashMap<>();
            for (var entry : filtered)
                groups.computeIfAbsent(entry.key().kind() == KnowledgeKey.Kind.OBSERVATION ? entry.group() : entry.key().toString(), k -> new ArrayList<>()).add(entry);
            for (var group : groups.entrySet()) {
                var values = group.getValue();
                var first = values.get(0);
                if (values.size() > 1)
                    rows.add(new JournalList.Row(group.getKey(), first.title(), t(expanded.contains(group.getKey()) ? "group.close" : "group.open", values.size()), first.icon(), true));
                if (values.size() == 1 || expanded.contains(group.getKey())) for (var entry : values)
                    rows.add(new JournalList.Row(entry.key(), entry.title(), page == Page.INBOX ? KnowledgePresentation.status(entry.status()) : entry.summary().isEmpty() ? KnowledgePresentation.subtype(entry.subtype()) : entry.summary().get(0), entry.icon(), false, values.size() > 1 ? 1 : 0));
            }
        } else if (page == Page.RESEARCH) {
            for (var project : orderedResearchProjects())
                if (project.title().getString().toLowerCase(Locale.ROOT).contains(needle))
                    rows.add(new JournalList.Row(project.id(), project.title(), researchState(project), new ItemStack(Items.WRITABLE_BOOK), false));
        } else {
            for (int i = 0; i < data.hints.size(); i++)
                if (data.hints.get(i).getString().toLowerCase(Locale.ROOT).contains(needle))
                    rows.add(new JournalList.Row(i, data.hints.get(i), t("hint.saved"), new ItemStack(Items.FEATHER), false));
        }
        list.rows(rows);
        if (reveal != null) {
            list.reveal(reveal);
            reveal = null;
        }
        rowsDirty = false;
        updateListFocus();
    }

    private void updateListFocus() {
        list.focus(page == Page.HINTS ? hintIndex : page == Page.RESEARCH ? focusedProject : focused);
    }

    private void rowClicked(JournalList.Row row, boolean checkbox) {
        chooseOpeningPage = false;
        if (row.group()) {
            String group = (String) row.value();
            if (!expanded.add(group)) expanded.remove(group);
            rebuildRows();
            return;
        }
        if (row.value() instanceof KnowledgeKey key) {
            if (checkbox) {
                if (!selected.add(key)) selected.remove(key);
            } else {
                focused = key;
                details = false;
                mode = Mode.READ;
            }
        } else if (row.value() instanceof Integer i) hintIndex = i;
        else if (row.value() instanceof String project && page == Page.RESEARCH) {
            if (!project.equals(focusedProject)) requirementIndex = 0;
            focusedProject = project;
            mode = Mode.READ;
        }
        rebuild();
    }

    private void switchPage(Page next) {
        chooseOpeningPage = false;
        projectDetails = false;
        closeGraphSheet();
        notice = Component.empty();
        rowsDirty = true;
        page = next;
        mode = Mode.READ;
        organize = false;
        selected.clear();
        focused = null;
        focusedProject = null;
        requirementIndex = 0;
        hintIndex = -1;
        statusFilter = "";
        subtype = "";
        filterOpen = false;
        list.top();
        rebuild();
    }

    private void toggleTray(KnowledgeKey key) {
        if (key == null) return;
        if (!selected.remove(key) && selected.size() < 5) selected.add(key);
        mode = Mode.READ;
        rebuild();
    }

    private void openTools() {
        chooseOpeningPage = false;
        mode = Mode.TOOLS;
        surfaceChanged.run();
        rebuild();
    }

    private void closeProjectDetails() {
        if (creativePreviewBack != null) {
            var returnToArchive = creativePreviewBack;
            creativePreviewBack = null;
            projectDetails = false;
            returnToArchive.run();
            return;
        }
        projectDetails = false;
        mode = Mode.READ;
        rebuild();
    }

    public boolean goBack() {
        chooseOpeningPage = false;
        if (nodeSheet.isVisible()) {
            closeGraphSheet();
            return true;
        }
        if (mode != Mode.READ) {
            getLayerHolder().focusOn(null);
            mode = Mode.READ;
            surfaceChanged.run();
            rebuild();
            return true;
        }
        if (organize) {
            organize = false;
            selected.clear();
            rebuild();
            return true;
        }
        if (projectDetails) {
            closeProjectDetails();
            return true;
        }
        return false;
    }

    private void sendSelected(Action action) {
        if (!selected.isEmpty() && !readOnly())
            KnowledgeWorkbenchBatch.start(menu.getBlock().getBlockPos(), action, List.copyOf(selected));
    }

    private void send(Action action, List<KnowledgeKey> keys, String rule, String title, String remarks) {
        send(action, keys, rule, title, remarks, "");
    }

    private void send(Action action, List<KnowledgeKey> keys, String rule, String title, String remarks, String requirement) {
        // A read-only journal has no desk to ask; the synced snapshot is all it shows.
        if (readOnly()) return;
        var packet = new KnowledgeWorkbenchActionPacket(menu.getBlock().getBlockPos(), action, keys, rule, title, remarks, requirement);
        if (action == Action.RETRIEVE) {
            retrievalRequest = packet.requestId();
            retrievePending = true;
            inspectedStack = menu.getBlock().getInventory().getStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT).copy();
            updateRetrieveButton();
        }
        FRNetwork.INSTANCE.sendToServer(packet);
    }

    private void updateRetrieveButton() {
        if (retrieve == null || !toolsOpen() || menu == null) return;
        ItemStack input = menu.getBlock().getInventory().getStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT);
        boolean note = com.teammoeg.frostedresearch.knowledge.item.ResearchNotes.isNote(input);
        boolean blank = note && com.teammoeg.frostedresearch.knowledge.item.ResearchNotes.isBlank(input);
        boolean present = note && inspectedKey != null ? data.entry(inspectedKey) != null : inspectedPresent;
        boolean same = !inspectedStack.isEmpty() && ItemStack.isSameItemSameTags(input, inspectedStack);
        retrieve.label(t(retrievePending ? "tools.reading" : same && present ? "tools.recorded" : note ? "tools.read_note" : "tools.read"));
        retrieve.tooltip(t(blank ? "tools.note_not_observable" : "tools.read_help"));
        retrieve.setEnabled(!retrievePending && !input.isEmpty() && !blank && !(same && present));
    }

    private void refreshInspectedPresence() {
        inspectedPresent = inspectedKey != null && data.inbox.stream().anyMatch(e -> e.key().equals(inspectedKey));
    }

    public void batchProgress() {
        notice = t("batch.progress", KnowledgeWorkbenchBatch.completed(), KnowledgeWorkbenchBatch.total());
        noticeTicks = 100;
    }

    public void receiveReply(CompoundTag payload) {
        if (projectDetails && payload.getString("message").equals("research.start.success")) projectTab = 2;
        if (payload.contains("nesting") || payload.contains("airflow") || payload.getString("action").endsWith("_FOLDLINE")) return; // Late reply after returning from the desk game.
        if (payload.contains("link_state")) {
            String linkState = payload.getString("link_state");
            if (linkState.equals("completed") || linkState.equals("cancelled")) {
                mode = Mode.READ; candidates.clear();
                if (linkState.equals("completed")) selected.clear();
                notice = t(linkState.equals("completed") ? "link.completed" : "link.cancelled"); noticeTicks = 100;
            }
            rebuild(); return;
        }
        boolean retrieval = payload.getString("action").equals("RETRIEVE");
        // Research replies lead with their own message rather than a generic status.
        boolean research = RESEARCH_ACTIONS.contains(payload.getString("action"));
        if (retrieval && payload.hasUUID("request") && payload.getUUID("request").equals(retrievalRequest)) {
            retrievePending = false;
            inspectedKey = KnowledgeJournalData.key(payload.get("retrieved_key"));
            refreshInspectedPresence();
            if (inspectedKey != null && data.entry(inspectedKey) != null) {
                focused = inspectedKey;
                kind = inspectedKey.kind();
                rowsDirty = true;
                page = data.inbox.stream().anyMatch(e -> e.key().equals(inspectedKey)) ? Page.INBOX : Page.ARCHIVE;
            }
        }
        List<Component> feedback = new ArrayList<>();
        ListTag results = payload.getList("results", Tag.TAG_COMPOUND);
        if (results.size() > 1) {
            int learned = 0;
            for (Tag raw : results) if (((CompoundTag) raw).getString("status").equals("SUCCESS")) learned++;
            feedback.add(t("batch.complete", learned, results.size() - learned));
        } else
            for (Tag raw : results) feedback.add(KnowledgePresentation.status(((CompoundTag) raw).getString("status")));
        if (payload.contains("message")) {
            Component message = payload.getString("message").equals("retrieve.unavailable") && !feedback.isEmpty() ? feedback.get(0) : message(payload.getString("message"));
            if (retrieval) {
                feedback.add(0, message);
                toolFeedback = message;
            } else if (research) feedback.add(0, message);
            else feedback.add(message);
        }
        if (payload.contains("candidates")) {
            candidates.clear();
            for (Tag raw : payload.getList("candidates", Tag.TAG_COMPOUND)) candidates.add((CompoundTag) raw);
            candidateIndex = 0;
            pruneLinkCandidates();
            mode = Mode.CANDIDATES;
            if (candidates.isEmpty()) feedback.add(t("link.empty"));
        }
        if (payload.getBoolean("linked")) {
            mode = Mode.READ;
            selected.clear();
            feedback.add(t("link.discovered"));
        }
        if (payload.getBoolean("exported")) {
            draftTitle = "";
            draftRemarks = "";
        }
        if (payload.getBoolean("calculate")) {
            // The matching game is on the drawing desk surface; the journal keeps its page for the return.
            notices = List.copyOf(feedback);
            notice = feedback.isEmpty() ? Component.empty() : feedback.get(0);
            noticeTicks = 100;
            back.run();
            return;
        }
        notices = List.copyOf(feedback);
        notice = feedback.isEmpty() ? Component.empty() : feedback.get(0);
        noticeTicks = 100;
        rebuild();
    }

    private static Component message(String token) {
        if(token.equals("research.start.legacy_completed")) return Component.translatable("knowledge.frostedresearch.research.legacy_completed");
        return t(switch (token) {
            case "note.not_observable" -> "tools.note_not_observable";
            case "retrieve.received" -> "tools.received";
            case "retrieve.already_recorded" -> "tools.recorded_message";
            case "note.unreadable" -> "tools.unreadable";
            case "note.exported" -> "tools.written";
            case "retrieve.empty" -> "tools.empty";
            case "note.output_full" -> "tools.output_full";
            case "note.blank_required" -> "tools.blank_required";
            case "note.not_exportable" -> "tools.no_item_notes";
            case "discussion.invited" -> "think.invited";
            case "discussion.unavailable" -> "think.unavailable";
            case "desk.unavailable" -> "tools.closed";
            case "research.start.success" -> "research.msg.started";
            case "research.start.active" -> "research.msg.running";
            case "research.start.already_owned" -> "research.state.completed";
            case "research.start.definition_unavailable" -> "research.state.unavailable";
            case "research.start.not_understood", "research.start.invalid_input", "research.start.not_found" -> "research.state.needs_knowledge";
            case "research.start.requirements_unmet" -> "research.state.no_steps";
            case "research.sample_done" -> "research.requirement_done";
            case "research.sample_submitted" -> "research.sample.submitted";
            case "research.sample_missing" -> "research.sample.missing";
            case "research.evidence_submitted" -> "research.msg.evidence_submitted";
            case "research.evidence_missing" -> "research.msg.evidence_missing";
            case "research.calculation_started" -> "research.msg.calculation_started";
            case "research.calculation_prepare" -> "research.msg.calculation_prepare";
            case "research.calculation_stopped" -> "research.msg.calculation_stopped";
            case "research.stage_advanced" -> "research.stage_advanced";
            case "research.completed" -> "research.msg.completed";
            case "research.unmet" -> "research.msg.unmet";
            case "research.abandoned" -> "research.msg.abandoned";
            default -> "status.unchanged";
        });
    }

    @Override
    public void alignWidgets() {
    }

    @Override
    public void tick() {
        if (creativePreviewBack != null && (Minecraft.getInstance().player == null || !Minecraft.getInstance().player.isCreative())) {
            closeProjectDetails();
            return;
        }
        if (noticeTicks > 0 && --noticeTicks == 0) notice = Component.empty();
        if (language != Language.getInstance()) refreshSnapshot();
        if (toolsOpen()) updateRetrieveButton();
        int count = KnowledgeWorkbenchBatch.running() ? KnowledgeWorkbenchBatch.completed() : -1;
        if (count != lastBatchCount) {
            lastBatchCount = count;
            if (count >= 0) batchProgress();
            if (learn != null)
                learn.setEnabled(count < 0 && (organize ? !selected.isEmpty() : data.entry(focused) != null && data.entry(focused).status().equals("LEARNABLE")));
            if (remove != null) remove.setEnabled(count < 0 && !selected.isEmpty());
        }
        super.tick();
    }

    @Override
    public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        if (page == Page.RESEARCH && projectDetails && mode != Mode.TOOLS) return;
        drawPaper(g, x, y, w, h);
        if (mode == Mode.TOOLS) {
            DESK_INVENTORY.draw(g, x, y, 140, 203);
            g.drawString(getFont(), t("tools.current_note"), x + 21, y + 20, MUTED, false);
            var opened = data.entry(focused);
            if (opened != null) g.renderItem(opened.icon(), x + 24, y + 39);
            else TechIcons.Question.draw(g, x + 24, y + 39, 16, 16);
            g.drawString(getFont(), t("tools.title"), x + 149, y + 18, INK, false);
            Component copying = data.entry(focused) == null ? t("tools.choose_note") : t("tools.copying", data.entry(focused).title());
            g.drawString(getFont(), Language.getInstance().getVisualOrder(getFont().substrByWidth(copying, w - 166)), x + 149, y + 103, MUTED, false);
            return;
        }
        g.drawString(getFont(), t("title"), x + 18, y + 17, INK, false);
        rule(g, x + 14, y + layout.header() + 1, w - 28);
        if (page == Page.RELATIONS) return;
        g.fill(x + layout.rightX() - 9, y + layout.header() + 8, x + layout.rightX() - 8, y + layout.bottom(), PAPER_DARK);
        var project = page == Page.RESEARCH ? researchProject(focusedProject) : null;
        Component title = mode == Mode.CANDIDATES ? t("link.possibilities") : mode == Mode.DELETE ? t("delete.title") : mode == Mode.THINK ? t("think")
                : mode == Mode.ABANDON ? t("research.abandon.title") : page == Page.HINTS ? t("page.hints")
                : page == Page.RESEARCH ? project == null ? t("page.research") : project.title()
                : data.entry(focused) == null ? t("reading.title") : data.entry(focused).title();
        g.drawString(getFont(), Language.getInstance().getVisualOrder(getFont().substrByWidth(title, layout.rightWidth())), x + layout.rightX(), y + layout.header() + 12, INK, false);
    }

    @Override
    public void afterDrawElements(GuiGraphics g, int px, int py, int cx, int cy, int w, int h) {
        if (!notice.getString().isBlank())
            g.drawString(getFont(), Language.getInstance().getVisualOrder(getFont().substrByWidth(notice, w - 34)), px + 17, py + h - 15, ACCENT, false);
    }

    @Override
    public void getTooltip(TooltipBuilder tooltip) {
        if (nodeSheet.isVisible()) {
            nodeSheet.getTooltip(tooltip);
            return;
        }
        if (getMouseY() > getHeight() - 22 && !notices.isEmpty()) notices.forEach(tooltip::accept);
        else super.getTooltip(tooltip);
    }
}
