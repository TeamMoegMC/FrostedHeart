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

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.chorda.client.cui.widgets.TextBox;
import com.teammoeg.chorda.client.icon.CIcons.CTextureIcon;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.gui.TechIcons;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.*;

import static com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t;
import static com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme.*;

/**
 * 寒冬学者手账风格的知识札记 CUI：皮革黄铜装订、双页书脊、顶部凸出索引书签、桌面推演槽与双页研究课题档案。
 * 界面状态不决定知识判定，全部权威仍在服务端。
 * <p>
 * Winter Scholar's Open Field Ledger CUI surface. Presentation never decides server knowledge authority.
 */
public final class KnowledgeLayer extends UILayer {
    private static final CTextureIcon DESK_INVENTORY = DrawDeskIcons.ALL.withUV(0, 0, 140, 203, 512, 512);
    private static final Set<String> RESEARCH_ACTIONS = Set.of(
            "ADVANCE_STAGE", "START_RESEARCH", "SUBMIT_SAMPLE", "SUBMIT_EVIDENCE",
            "CALCULATE", "STOP_CALCULATION", "COMPLETE_RESEARCH", "ABANDON_RESEARCH");
    private static final String[] ROMAN = {"I", "II", "III", "IV", "V"};

    private enum Page {INBOX, ARCHIVE, RELATIONS, HINTS, RESEARCH}

    private enum Mode {INSPIRATIONS, READ, CANDIDATES, THINK, DELETE, TOOLS, ABANDON}

    private final DrawDeskContainer menu;
    private final Runnable back, surfaceChanged;
    private final JournalList list;
    private final JournalText reading;
    private final ResearchTaskList taskList;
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
    private String focusedInspiration;
    private String focusedProject;
    private boolean projectDetails, chooseOpeningPage;
    private Runnable creativePreviewBack;
    private int projectTab;
    private final Map<String, String> selectedRuns = new HashMap<>();
    private int hintIndex = -1, candidateIndex, requirementIndex;
    private boolean organize, details, history, filterOpen;
    private String query = "", statusFilter = "", subtype = "", partner = "", draftTitle = "", draftRemarks = "";
    private final LinkedHashSet<KnowledgeKey> selected = new LinkedHashSet<>();
    private final LinkedHashSet<String> selectedInspirations = new LinkedHashSet<>();
    private int inspirationPage;
    private final Set<String> expanded = new HashSet<>();
    private final List<CompoundTag> candidates = new ArrayList<>();
    private List<KnowledgeJournalData.Entry> filtered = List.of();
    private Component notice = Component.empty();
    private List<Component> notices = List.of();
    private KnowledgeLayout layout;
    private Language language;
    private long snapshotSerial = -1;
    private JournalButton learn, remove, combine, retrieve, ponder;
    private final JournalText toolSelection;
    private ItemStack inspectedStack = ItemStack.EMPTY;
    private KnowledgeKey inspectedKey;
    private UUID retrievalRequest;
    private boolean retrievePending;
    private Component toolFeedback = Component.empty();
    private boolean inspectedPresent;
    private int noticeTicks;
    private int lastBatchCount = -1;
    private boolean rowsDirty = true;
    /**
     * The entry the list should scroll to once its rows are built.
     */
    private KnowledgeKey reveal;
    /**
     * Cached dossier split coordinates for project details rendering.
     */
    private int dossierLeftX, dossierLeftW, dossierSpineX, dossierRightX, dossierRightW, dossierBottom;
    private boolean dossierSplit;

    public KnowledgeLayer(UIElement parent, DrawDeskContainer menu, Runnable back, Runnable surfaceChanged) {
        super(parent);
        this.menu = menu;
        this.back = back;
        this.surfaceChanged = surfaceChanged;
        setTheme(INSTANCE);
        setScissorEnabled(false);
        list = new JournalList(this, this::rowClicked).onDoubleClick(row -> {
            if (page == Page.RESEARCH && row.value() instanceof String proj) {
                chooseOpeningPage = false;
                focusedProject = proj;
                projectDetails = true;
                projectTab = 0;
                rebuild();
            }
        });
        reading = new JournalText(this);
        taskList = new ResearchTaskList(this, idx -> {
            requirementIndex = idx;
            rebuild();
        });
        toolSelection = new JournalText(this);
        toolSelection.ruled(false);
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
        setSize(488, 264);
    }

    public boolean toolsOpen() {
        return mode == Mode.TOOLS;
    }

    /**
     * Without a drawing desk the journal is read-only: browse, search and read, without organising, linking or tools.
     */
    public boolean readOnly() {
        return menu == null;
    }

    /** Opens the archive at one entry, choosing its kind tab and scrolling the list to it. */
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
            notice = Component.translatable("knowledge.frostedresearch.research.legacy_guide");
            noticeTicks = 160;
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
        selectedInspirations.removeIf(id -> data.inspirations.stream().noneMatch(i -> i.id().equals(id) && i.available()));
        selected.removeIf(key -> !retained.contains(key) || page == Page.ARCHIVE && !data.entry(key).active());
        if (focused != null && data.entry(focused) == null) focused = null;
        if (focusedInspiration != null && data.inspirations.stream().noneMatch(i -> i.id().equals(focusedInspiration))) focusedInspiration = null;
        if (focusedProject != null && researchProject(focusedProject) == null) focusedProject = null;
        rowsDirty = true;
        rebuild();
    }

    private void rebuild() {
        boolean showTray = page == Page.ARCHIVE && mode != Mode.TOOLS && !readOnly();
        layout = KnowledgeLayout.of(getWidth(), getHeight(), showTray);
        refresh();
    }

    @Override
    public void addUIElements() {
        learn = remove = combine = retrieve = ponder = null;
        if (mode == Mode.TOOLS) {
            buildTools();
            return;
        }
        if (page == Page.RESEARCH && projectDetails) {
            buildProjectDossier();
            return;
        }
        buildHeader();
        if (page == Page.RELATIONS) {
            buildGraphPage();
            return;
        }
        int x = layout.leftX(), w = layout.left(), top = layout.pageTop();
        int listStartY;
        if (page == Page.INBOX || page == Page.ARCHIVE) {
            int gap = 2;
            int tabW = (w - gap * 2) / 3;
            for (var value : KnowledgeKey.Kind.values()) {
                int count = countKind(value);
                CTextureIcon kindIcon = layout.wide() ? JournalIcons.emblemFor(value, "") : null;
                int tabAccent = kindAccent(value);
                int tx = x + value.ordinal() * (tabW + gap);
                int tw = value.ordinal() == 2 ? w - value.ordinal() * (tabW + gap) : tabW;
                button(tx, top + 2, tw, 17, t("kind." + value.name().toLowerCase(Locale.ROOT)), true, () -> {
                    rowsDirty = true;
                    kind = value;
                    focused = null;
                    subtype = "";
                    filterOpen = false;
                    list.top();
                    mode = Mode.READ;
                    rebuild();
                }).style(JournalButton.Style.SUB_TAB).icon(kindIcon, 10).ribbon(tabAccent).selected(kind == value)
                        .tooltip(t("kind." + value.name().toLowerCase(Locale.ROOT)).copy().append(" (" + count + ")"));
            }
            int searchY = top + 23;
            search.setPosAndSize(x, searchY, w - 24, 16);
            search.ghostText = t("search").getString();
            add(search);
            boolean hasFilter = !statusFilter.isEmpty() || !subtype.isEmpty();
            button(x + w - 21, searchY, 21, 16, Component.empty(), true, () -> {
                filterOpen = !filterOpen;
                rebuild();
            }).style(JournalButton.Style.PAPER).icon(JournalIcons.MINI_FILTER, 10)
                    .ribbon(ACCENT).selected(filterOpen || hasFilter).tooltip(t("filter.title"));
            listStartY = searchY + 20;
            if (filterOpen) {
                buildFilters(x, listStartY, w);
                listStartY += 38;
            }
        } else {
            int searchY = top + 3;
            search.setPosAndSize(x, searchY, w, 16);
            search.ghostText = t("search").getString();
            add(search);
            listStartY = searchY + 21;
        }
        list.setPosAndSize(x, listStartY, w, Math.max(28, layout.bottom() - listStartY));
        list.selection(page == Page.INBOX && organize, value -> value instanceof KnowledgeKey key && selected.contains(key));
        list.setEnabled(mode != Mode.DELETE);
        add(list);
        buildReading();
        if (page == Page.ARCHIVE && !readOnly()) buildTray();
        if (rowsDirty) rebuildRows();
        else updateListFocus();
    }

    private int countKind(KnowledgeKey.Kind k) {
        int n = page == Page.ARCHIVE && k == KnowledgeKey.Kind.IDEA ? data.inspirations.size() : 0;
        for (var e : source()) if (e.key().kind() == k) n++;
        return n;
    }

    private static int kindAccent(KnowledgeKey.Kind k) {
        return switch (k) {
            case OBSERVATION -> BRASS;
            case IDEA -> ACCENT;
            case RESULT -> GOLD;
        };
    }

    private static int pageRibbon(Page p) {
        return switch (p) {
            case INBOX -> CRIMSON;
            case ARCHIVE -> ACCENT;
            case RELATIONS -> SLATE;
            case HINTS -> AMBER;
            case RESEARCH -> GOLD;
        };
    }

    private static CTextureIcon pageEmblem(Page p) {
        return switch (p) {
            case INBOX -> JournalIcons.EMBLEM_OBSERVATION;
            case ARCHIVE -> JournalIcons.EMBLEM_RESULT;
            case RELATIONS -> JournalIcons.EMBLEM_LINK;
            case HINTS -> JournalIcons.EMBLEM_HINT;
            case RESEARCH -> JournalIcons.EMBLEM_RESEARCH;
        };
    }

    private void buildHeader() {
        boolean wide = layout.wide();
        int openRuns = (int) data.runs.stream().filter(KnowledgeJournalData.Run::open).count();
        int rightEdge = getWidth() - 12;
        int deskW = wide ? 60 : 45;
        int toolsW = wide ? 60 : 46;
        int rightButtonsW = readOnly() ? 48 : (deskW + 4 + toolsW);
        int toolsX = rightEdge - rightButtonsW;
        int desiredEnergyW = getWidth() >= 580 ? 112 : getWidth() >= 500 ? 94 : getWidth() >= 420 ? 74 : getWidth() >= 340 ? 54 : 0;
        int energyReserve = desiredEnergyW > 0 ? desiredEnergyW + 8 : 0;
        int tabAreaW = Math.max(150, getWidth() - 24 - rightButtonsW - energyReserve - 6);
        int tabGap = 2;
        int tabW = Math.min(wide ? 68 : 46, (tabAreaW - tabGap * 4) / 5);
        int tx = 12;
        for (Page value : Page.values()) {
            String badge = switch (value) {
                case INBOX -> data.inbox.isEmpty() ? null : String.valueOf(data.inbox.size());
                case HINTS -> data.activeHintCount > 0 ? String.valueOf(data.activeHintCount) : null;
                case RESEARCH -> openRuns == 0 ? null : String.valueOf(openRuns);
                default -> null;
            };
            JournalButton tab = button(tx, 1, tabW, KnowledgeLayout.TAB_BAND,
                    t("page." + value.name().toLowerCase(Locale.ROOT)), true, () -> switchPage(value))
                    .style(JournalButton.Style.LEDGER_TAB)
                    .ribbon(pageRibbon(value))
                    .badge(badge)
                    .selected(page == value);
            if (wide && tabW >= 56) tab.icon(pageEmblem(value), 10);
            if (value == Page.INBOX || value == Page.ARCHIVE) tab.tooltip(capacityLine(value));
            tx += tabW + tabGap;
        }
        int tabsEnd = tx - tabGap;
        int maxEnergyW = toolsX - 4 - (tabsEnd + 4);
        int energyW = Math.min(desiredEnergyW, maxEnergyW);
        if (energyW >= 36) {
            JournalEnergyMeter meter = new JournalEnergyMeter(this, readOnly(), () -> data.hasOpenIdea, () -> data.ponderCost);
            meter.setPosAndSize(toolsX - 4 - energyW, 2, energyW, 17);
            add(meter);
        }
        if (!readOnly()) {
            button(rightEdge - deskW, 2, deskW, 17, t("back"), true, back)
                    .style(JournalButton.Style.PAPER)
                    .icon(wide ? JournalIcons.EMBLEM_DESK : null, 10);
            button(toolsX, 2, toolsW, 17, t("tools"), true, this::openTools)
                    .style(JournalButton.Style.PAPER)
                    .icon(wide ? JournalIcons.EMBLEM_TOOLS : null, 10);
        } else {
            button(toolsX, 2, 48, 17, t("close"), true, back)
                    .style(JournalButton.Style.PAPER);
        }
    }

    private void buildFilters(int x, int y, int w) {
        List<String> statuses = page == Page.INBOX
                ? List.of("", "LEARNABLE", "NO_USE", "NOT_UNDERSTOOD", "NO_NEW_DIFFERENCE", "DEFINITION_UNAVAILABLE")
                : List.of("", "ACTIVE", "DORMANT");
        button(x, y, w, 16,
                statusFilter.isEmpty() ? t("filter.all") : statusFilter.equals("DORMANT") ? t("filter.dormant") : KnowledgePresentation.status(statusFilter),
                true, () -> {
                    rowsDirty = true;
                    statusFilter = statuses.get((statuses.indexOf(statusFilter) + 1) % statuses.size());
                    list.top();
                    rebuild();
                }).style(JournalButton.Style.PAPER).selected(!statusFilter.isEmpty());
        button(x, y + 19, w, 16,
                subtype.isEmpty() ? t("subtype.all") : KnowledgePresentation.subtype(subtype),
                true, () -> {
                    List<String> types = new ArrayList<>(List.of(""));
                    source().stream().filter(e -> e.key().kind() == kind).map(KnowledgeJournalData.Entry::subtype)
                            .filter(s -> !s.isBlank()).distinct().sorted().forEach(types::add);
                    if (page == Page.ARCHIVE && kind == KnowledgeKey.Kind.IDEA && !data.inspirations.isEmpty()) types.add("inspiration");
                    rowsDirty = true;
                    subtype = types.get((types.indexOf(subtype) + 1) % types.size());
                    list.top();
                    rebuild();
                }).style(JournalButton.Style.PAPER).selected(!subtype.isEmpty());
    }

    private JournalButton button(int x, int y, int width, int height, Component label, boolean quiet, Runnable action) {
        JournalButton b = new JournalButton(this, label, quiet, action);
        b.setPosAndSize(x, y, Math.max(1, width), height);
        add(b);
        return b;
    }

    private void buildReading() {
        int x = layout.rightX(), w = layout.rightWidth(), top = layout.pageTop(), bottom = layout.bottom();
        var entry = data.entry(focused);
        reading.color(INK);
        reading.ruled(true);
        reading.setVisible(true);
        add(reading);

        if (mode == Mode.DELETE) {
            reading.setPosAndSize(x, top + 34, w, Math.max(24, bottom - top - 62));
            reading.text(List.of(t("delete.question", selected.size()), t("delete.explain")));
            int half = (w - 6) / 2;
            button(x, bottom - 20, half, 19, t("delete.confirm"), false, () -> {
                sendSelected(Action.DELETE);
                organize = false;
                mode = Mode.READ;
                rebuild();
            }).danger();
            button(x + half + 6, bottom - 20, w - half - 6, 19, t("cancel"), true, () -> {
                mode = Mode.READ;
                rebuild();
            });
            return;
        }

        if (mode == Mode.INSPIRATIONS) {
            reading.setPosAndSize(x, top + 30, w, 28);
            reading.text(List.of(t("inspiration.explain")));
            int rows = Math.max(1, (bottom - top - 90) / 24);
            int pages = Math.max(1, (data.inspirations.size() + rows - 1) / rows);
            inspirationPage = Math.floorMod(inspirationPage, pages);
            for (int row = 0; row < rows; row++) {
                int index = inspirationPage * rows + row;
                if (index >= data.inspirations.size()) break;
                var item = data.inspirations.get(index);
                boolean chosen = selectedInspirations.contains(item.id());
                button(x, top + 65 + row * 24, w, 20,
                        Component.literal(chosen ? "✓ " : "").append(item.title()), true, () -> {
                            if (!selectedInspirations.remove(item.id()) && selected.size() + selectedInspirations.size() < 5) selectedInspirations.add(item.id());
                            rebuild();
                        }).tooltip(item.body()).setEnabled(item.available() && (chosen || selected.size() + selectedInspirations.size() < 5));
            }
            button(x, bottom - 20, 40, 19, Component.literal("‹"), true, () -> { inspirationPage--; rebuild(); });
            button(x + 44, bottom - 20, 40, 19, Component.literal("›"), true, () -> { inspirationPage++; rebuild(); });
            button(x + 88, bottom - 20, w - 88, 19, t("cancel"), true, () -> { mode = Mode.READ; rebuild(); });
            return;
        }

        if (mode == Mode.CANDIDATES) {
            int textTop = top + (candidates.size() > 1 ? 52 : 34);
            reading.setPosAndSize(x, textTop, w, Math.max(24, bottom - textTop - 26));
            reading.text(candidates.isEmpty() ? List.of(t("link.empty")) : List.of(
                    KnowledgePresentation.text(candidates.get(candidateIndex).getString("title")),
                    KnowledgePresentation.text(candidates.get(candidateIndex).getString("body")),
                    t("link.difficulty", candidates.get(candidateIndex).getInt("missing"), candidates.get(candidateIndex).getInt("numbers"))));
            if (candidates.size() > 1) {
                button(x, top + 30, 22, 16, Component.literal("‹"), true, () -> {
                    candidateIndex = Math.floorMod(candidateIndex - 1, candidates.size());
                    rebuild();
                });
                button(x + 25, top + 30, 46, 16, Component.literal((candidateIndex + 1) + " / " + candidates.size()), true, () -> {
                }).setEnabled(false);
                button(x + 74, top + 30, 22, 16, Component.literal("›"), true, () -> {
                    candidateIndex = (candidateIndex + 1) % candidates.size();
                    rebuild();
                });
            }
            button(x, bottom - 20, w - 52, 19, t("link.accept"), false,
                    () -> send(Action.LINK, List.copyOf(selected), candidates.get(candidateIndex).getString("rule"), "", ""))
                    .icon(JournalIcons.EMBLEM_LINK, 11).setEnabled(!candidates.isEmpty());
            button(x + w - 48, bottom - 20, 48, 19, t("cancel"), true, () -> {
                mode = Mode.READ;
                rebuild();
            });
            return;
        }

        if (mode == Mode.THINK && entry != null) {
            reading.setPosAndSize(x, top + 34, w, Math.max(24, Math.min(48, bottom - top - 134)));
            reading.text(List.of(t("think.text")));
            int cardY = reading.getY() + reading.getHeight() + 6;
            ponder = button(x, cardY, w, 20, t("ponder"), false, () -> {
                send(Action.PONDER, List.of(focused), "", "", "");
                mode = Mode.READ;
                rebuild();
            }).icon(JournalIcons.EMBLEM_HINT, 11);
            updatePonderButton();
            button(x, cardY + 24, w, 20, t("think.sleep"), true, () -> {
                send(Action.DREAM_TOPIC, List.of(focused), "", "", "");
                mode = Mode.READ;
                rebuild();
            }).icon(JournalIcons.EMBLEM_HINT, 11);
            button(x, cardY + 48, w, 19, partner.isBlank() ? t("think.partner") : Component.literal(partner), true, this::cyclePartner);
            button(x, bottom - 20, w - 52, 19, t("think.discuss"), false,
                    () -> send(Action.DISCUSS, List.of(focused), partner, "", "")).setEnabled(!partner.isBlank());
            button(x + w - 48, bottom - 20, 48, 19, t("cancel"), true, () -> {
                mode = Mode.READ;
                rebuild();
            });
            return;
        }

        if (page == Page.HINTS) {
            if (hintIndex < 0 && !data.hintGroups.isEmpty()) hintIndex = 0;
            if (hintIndex >= data.hintGroups.size()) hintIndex = data.hintGroups.isEmpty() ? -1 : 0;
            var group = (hintIndex >= 0 && hintIndex < data.hintGroups.size()) ? data.hintGroups.get(hintIndex) : null;
            boolean showPonder = !readOnly() && (group == null || group.active());
            reading.setPosAndSize(x, top + 36, w, Math.max(28, bottom - top - (showPonder ? 64 : 40)));
            if (group != null) {
                List<Component> paras = new ArrayList<>();
                for (int i = group.levels().size() - 1; i >= 0; i--) {
                    paras.add(group.levels().get(i));
                }
                if (group.active() && group.totalSlots() > 0) {
                    paras.add(t("hint.slots_progress", group.matchedSlots(), group.totalSlots()));
                }
                reading.text(paras);
            } else {
                reading.text(List.of(t("empty.hints")));
            }
            if (showPonder) {
                ponder = button(x, bottom - 20, w, 19, t("ponder"), false,
                        () -> send(Action.PONDER, List.of(), "", "", "")).icon(JournalIcons.EMBLEM_HINT, 11);
                updatePonderButton();
            }
            return;
        }

        if (page == Page.RESEARCH) {
            buildResearchOverview(x, top, w, bottom);
            return;
        }

        var material = focusedInspiration();
        if (material != null) {
            reading.setPosAndSize(x, top + 36, w, Math.max(28, bottom - top - 66));
            reading.text(List.of(material.body(), t("inspiration.explain"),
                    t(material.available() ? "inspiration.list.available" : "inspiration.list.unavailable")));
            if (!readOnly()) button(x, bottom - 20, w, 19,
                    t(selectedInspirations.contains(material.id()) ? "tray.remove" : "tray.add"), false, () -> {
                        if (!selectedInspirations.remove(material.id()) && selected.size() + selectedInspirations.size() < 5) selectedInspirations.add(material.id());
                        rebuild();
                    }).icon(JournalIcons.EMBLEM_LINK, 11)
                    .setEnabled(material.available() && (selectedInspirations.contains(material.id()) || selected.size() + selectedInspirations.size() < 5));
            return;
        }

        // INBOX / ARCHIVE reading pane
        List<Component> paragraphs = new ArrayList<>();
        if (entry == null) {
            // Empty page: capacity ledger card is drawn in drawBackground, prose sits cleanly below it.
            reading.setPosAndSize(x, top + 76, w, Math.max(24, bottom - top - 106));
            paragraphs.add(t(page == Page.INBOX ? "empty.inbox" : "empty.archive"));
            reading.text(paragraphs);
            if (!readOnly() && page == Page.INBOX && !data.inbox.isEmpty()) {
                button(x + w - 84, bottom - 20, 84, 19, t("organize"), true, () -> {
                    organize = true;
                    selected.clear();
                    rebuild();
                });
            }
            return;
        }

        if (!entry.body().getString().isBlank()) paragraphs.add(entry.body());
        paragraphs.addAll(entry.summary());
        if (details) {
            paragraphs.addAll(entry.details());
            paragraphs.add(KnowledgePresentation.source(entry.source()));
        }
        if (page == Page.INBOX && !entry.status().equals("LEARNABLE") || page == Page.ARCHIVE && !entry.active()) {
            paragraphs.add(KnowledgePresentation.status(entry.status()));
        }
        reading.text(paragraphs);

        int toggleW = Math.min(98, w / 2);
        button(x + w - toggleW, top + 34, toggleW, 15, t(details ? "details.hide" : "details.show"), true, () -> {
            details = !details;
            rebuild();
        }).style(JournalButton.Style.PAPER);

        int textTop = top + 53;
        if (readOnly()) {
            reading.setPosAndSize(x, textTop, w, Math.max(24, bottom - textTop - 4));
            return;
        }

        if (page == Page.INBOX && organize) {
            int half = (w - 5) / 2;
            learn = button(x, bottom - 42, half, 19, t("learn.selection", selected.size()), false, () -> sendSelected(Action.LEARN));
            remove = button(x + half + 5, bottom - 42, w - half - 5, 19, t("remove.selection"), true, () -> {
                mode = Mode.DELETE;
                rebuild();
            }).danger();
            button(x, bottom - 19, half, 18, t("select.all"), true, () -> {
                filtered.forEach(e -> selected.add(e.key()));
                rebuild();
            });
            button(x + half + 5, bottom - 19, w - half - 5, 18, t("done"), true, () -> {
                organize = false;
                selected.clear();
                rebuild();
            });
            reading.setPosAndSize(x, textTop, w, Math.max(22, bottom - 46 - textTop));
        } else {
            int footerTop = bottom - 20;
            int copyW = Math.min(86, w / 3);
            if (page == Page.INBOX) {
                int mainW = w - copyW - 76 - 8;
                if (mainW >= 64) {
                    learn = button(x, footerTop, mainW, 19, t("learn"), false, () -> {
                        selected.clear();
                        selected.add(focused);
                        sendSelected(Action.LEARN);
                    });
                    button(x + mainW + 4, footerTop, 76, 19, t("organize"), true, () -> {
                        organize = true;
                        selected.clear();
                        rebuild();
                    });
                    button(x + w - copyW, footerTop, copyW, 19, t("copy"), true, this::openTools)
                            .icon(JournalIcons.EMBLEM_TOOLS, 10)
                            .tooltip(entry.element().canExportNote() ? t("copy") : t("tools.no_item_notes"))
                            .setEnabled(entry.element().canExportNote());
                    reading.setPosAndSize(x, textTop, w, Math.max(22, footerTop - 6 - textTop));
                } else {
                    int half = (w - 4) / 2;
                    learn = button(x, footerTop, half, 19, t("learn"), false, () -> {
                        selected.clear();
                        selected.add(focused);
                        sendSelected(Action.LEARN);
                    });
                    button(x + half + 4, footerTop, w - half - 4, 19, t("organize"), true, () -> {
                        organize = true;
                        selected.clear();
                        rebuild();
                    });
                    button(x, footerTop - 21, w, 17, t("copy"), true, this::openTools)
                            .icon(JournalIcons.EMBLEM_TOOLS, 10)
                            .tooltip(entry.element().canExportNote() ? t("copy") : t("tools.no_item_notes"))
                            .setEnabled(entry.element().canExportNote());
                    reading.setPosAndSize(x, textTop, w, Math.max(22, footerTop - 25 - textTop));
                }
            } else {
                int thinkW = Math.min(82, (w - 8) / 3);
                int trayW = w - thinkW - copyW - 8;
                if (trayW >= 72) {
                    combine = button(x, footerTop, trayW, 19, t(selected.contains(focused) ? "tray.remove" : "tray.add"), false, () -> toggleTray(focused))
                            .icon(JournalIcons.EMBLEM_LINK, 10);
                    button(x + trayW + 4, footerTop, thinkW, 19, t("think"), true, () -> {
                        mode = Mode.THINK;
                        rebuild();
                    }).icon(JournalIcons.EMBLEM_HINT, 10).setEnabled(entry.active());
                    button(x + w - copyW, footerTop, copyW, 19, t("copy"), true, this::openTools)
                            .icon(JournalIcons.EMBLEM_TOOLS, 10)
                            .tooltip(entry.element().canExportNote() ? t("copy") : t("tools.no_item_notes"))
                            .setEnabled(entry.element().canExportNote());
                    reading.setPosAndSize(x, textTop, w, Math.max(22, footerTop - 6 - textTop));
                } else {
                    int half = (w - 4) / 2;
                    combine = button(x, footerTop, half, 19, t(selected.contains(focused) ? "tray.remove" : "tray.add"), false, () -> toggleTray(focused));
                    button(x + half + 4, footerTop, w - half - 4, 19, t("think"), true, () -> {
                        mode = Mode.THINK;
                        rebuild();
                    }).setEnabled(entry.active());
                    button(x, footerTop - 21, w, 17, t("copy"), true, this::openTools)
                            .icon(JournalIcons.EMBLEM_TOOLS, 10)
                            .tooltip(entry.element().canExportNote() ? t("copy") : t("tools.no_item_notes"))
                            .setEnabled(entry.element().canExportNote());
                    reading.setPosAndSize(x, textTop, w, Math.max(22, footerTop - 25 - textTop));
                }
            }
        }
        if (learn != null) {
            learn.setEnabled(!KnowledgeWorkbenchBatch.running() && (organize ? !selected.isEmpty() : entry.status().equals("LEARNABLE")));
        }
        if (remove != null) remove.setEnabled(!selected.isEmpty() && !KnowledgeWorkbenchBatch.running());
        if (combine != null) {
            combine.setEnabled(entry.active() && (selected.size() + selectedInspirations.size() < 5 || selected.contains(focused)));
        }
    }

    /**
     * Right-hand preview page on the Research index spread.
     */
    private void buildResearchOverview(int x, int top, int w, int bottom) {
        var project = researchProject(focusedProject);
        if (project == null) {
            reading.setPosAndSize(x, top + 36, w, Math.max(28, bottom - top - 40));
            reading.text(List.of(t(researchProjects().isEmpty() ? "research.empty" : "research.choose")));
            return;
        }
        var current = selectedRun(project.id());
        // Space reserved for header (32), optional progress bar (16), and expected result chips (30 when present)
        int textTop = top + 38;
        if (current != null) textTop += 16;
        if (!project.outputTitles().isEmpty()) textTop += 34;

        List<Component> summary = new ArrayList<>();
        if (!project.body().getString().isBlank()) {
            summary.add(project.body());
        }
        if (current != null && !current.stage().id().isBlank() && !current.stage().objective().getString().isBlank()) {
            summary.add(current.stage().objective());
        }
        if (current != null && current.stage().waitingForResearch()) {
            summary.add(current.stage().waitInstruction());
        } else if (current != null) {
            for (var req : current.journalRequirements()) {
                Component line = Component.literal((req.satisfied() ? "● " : "○ ")).append(req.title());
                summary.add(line);
            }
        }
        if (summary.isEmpty()) {
            summary.add(researchState(project));
        }
        reading.text(summary);
        int btnW = Math.min(168, w);
        int btnX = x + w - btnW;
        button(btnX, bottom - 20, btnW, 19, t("research.details"), false, () -> {
            chooseOpeningPage = false;
            projectDetails = true;
            projectTab = current != null ? 2 : 0;
            rebuild();
        }).icon(JournalIcons.EMBLEM_RESEARCH, 11);
        reading.setPosAndSize(x, textTop, w, Math.max(22, bottom - 26 - textTop));
    }

    /**
     * Full double-page open Research Dossier:
     * Left page holds the project crest, status stamp, stage banner, expected outcomes, and Start/Complete/Abandon
     * actions; Right page holds the 3 ledger tabs (Description / Prerequisites / Stage Tasks) and task actions.
     */
    private void buildProjectDossier() {
        var project = researchProject(focusedProject);
        int w = getWidth(), h = getHeight();
        int coverTop = KnowledgeLayout.TAB_BAND;
        int pageTop = coverTop + 11;
        dossierBottom = h - 15;
        dossierSplit = w >= 380;

        if (dossierSplit) {
            dossierLeftX = 15;
            dossierLeftW = Math.min(204, Math.max(146, w * 38 / 100));
            dossierSpineX = dossierLeftX + dossierLeftW + 11;
            dossierRightX = dossierSpineX + 13;
            dossierRightW = Math.max(120, w - dossierRightX - 15);
        } else {
            dossierLeftX = 15;
            dossierLeftW = w - 30;
            dossierSpineX = -1;
            dossierRightX = 15;
            dossierRightW = w - 30;
        }

        // Top protruding tab strip: Return on left, 3 Dossier Tabs over the right page
        int backW = Math.min(82, Math.max(54, w / 5));
        button(12, 2, backW, 17, Component.literal("‹ ").append(t("return")), true, this::closeProjectDetails)
                .style(JournalButton.Style.PAPER);

        List<Component> tabNames = List.of(
                t("research.tab.description"),
                t("research.tab.knowledge"),
                t("research.tab.tasks"));
        int[] tabColors = {BRASS, SLATE, ACCENT};
        int tabStart = dossierSplit ? dossierRightX - 4 : backW + 20;
        int tabTotalW = Math.max(130, w - 12 - tabStart);
        int tabGap = 2;
        int tabW = (tabTotalW - tabGap * 2) / 3;
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            int tx = tabStart + i * (tabW + tabGap);
            int tw = i == 2 ? tabTotalW - i * (tabW + tabGap) : tabW;
            button(tx, 1, tw, KnowledgeLayout.TAB_BAND, tabNames.get(i), true, () -> {
                projectTab = idx;
                mode = Mode.READ;
                rebuild();
            }).style(JournalButton.Style.LEDGER_TAB).ribbon(tabColors[i]).selected(projectTab == i);
        }

        reading.color(INK);
        reading.ruled(true);
        reading.setVisible(true);
        add(reading);

        if (project == null) {
            reading.setPosAndSize(dossierRightX, pageTop + 8, dossierRightW, Math.max(24, dossierBottom - pageTop - 16));
            reading.text(List.of(t("research.choose")));
            return;
        }

        if (creativePreviewBack == null && project.startStatus().equals("LEGACY_COMPLETED")) {
            reading.setPosAndSize(dossierRightX, pageTop + 26, dossierRightW, Math.max(24, dossierBottom - pageTop - 54));
            reading.text(List.of(
                    Component.translatable("knowledge.frostedresearch.research.legacy_completed"),
                    Component.translatable("knowledge.frostedresearch.research.legacy_completed_explain")));
            addResearchRewardButton(project.id(), dossierSplit ? dossierLeftX : dossierRightX,
                    dossierSplit ? dossierLeftW : dossierRightW, dossierBottom);
            return;
        }

        var run = selectedRun(project.id());
        if (mode == Mode.ABANDON && run != null) {
            reading.setPosAndSize(dossierRightX, pageTop + 26, dossierRightW, Math.max(24, dossierBottom - pageTop - 56));
            reading.text(List.of(t("research.abandon.question"), t("research.abandon.explain")));
            int half = (dossierRightW - 6) / 2;
            button(dossierRightX, dossierBottom - 20, half, 19, t("research.abandon.confirm"), false, () -> {
                send(Action.ABANDON_RESEARCH, List.of(), run.id(), "", "");
                mode = Mode.READ;
                rebuild();
            }).danger();
            button(dossierRightX + half + 6, dossierBottom - 20, dossierRightW - half - 6, 19, t("cancel"), true, () -> {
                mode = Mode.READ;
                rebuild();
            });
            return;
        }

        // Multi-run switcher on the left page (or top of single page)
        var choices = data.openRuns(project.id());
        int switchX = dossierSplit ? dossierLeftX : dossierRightX;
        int switchW = dossierSplit ? dossierLeftW : dossierRightW;
        int switchY = dossierSplit ? pageTop + 44 : pageTop + 2;
        if (run != null && choices.size() > 1) {
            int index = choices.indexOf(run);
            button(switchX, switchY, 18, 16, Component.literal("‹"), true, () -> {
                selectedRuns.put(project.id(), choices.get(Math.floorMod(index - 1, choices.size())).id());
                requirementIndex = 0;
                rebuild();
            });
            button(switchX + 20, switchY, Math.max(20, switchW - 40), 16, KnowledgeJournalData.runLabel(run), true, () -> {
            }).setEnabled(false);
            button(switchX + switchW - 18, switchY, 18, 16, Component.literal("›"), true, () -> {
                selectedRuns.put(project.id(), choices.get((index + 1) % choices.size()).id());
                requirementIndex = 0;
                rebuild();
            });
        }

        // Build Right-Page content for active tab
        int rx = dossierRightX, rw = dossierRightW;
        int rTop = pageTop + (dossierSplit ? 22 : (run != null && choices.size() > 1 ? 22 : 4));
        int rBottom = dossierBottom;
        var requirements = run != null ? run.journalRequirements() : project.requirements();
        boolean actionable = requirements.stream().anyMatch(r -> !r.type().equals("observation"));

        List<Component> paragraphs = new ArrayList<>();
        long standby = data.runs.stream().filter(r -> r.project().equals(project.id()) && r.status().equals("standby")).count();
        if (standby > 0) paragraphs.add(t("research.standby", standby));

        if (projectTab == 0) {
            paragraphs.add(project.body().getString().isBlank() ? researchState(project) : project.body());
            if (!dossierSplit && !project.outputTitles().isEmpty()) {
                paragraphs.add(t("graph.expected_results"));
                paragraphs.addAll(project.outputTitles());
            }
            reading.text(paragraphs);
            int rightActionH = 0;
            if (run != null) {
                int jumpW = Math.min(130, rw);
                button(rx + rw - jumpW, rBottom - 20, jumpW, 19, t("research.tab.tasks"), true, () -> {
                    projectTab = 2;
                    rebuild();
                }).icon(JournalIcons.EMBLEM_RESEARCH, 10);
                rightActionH = 24;
            }
            reading.setPosAndSize(rx, rTop, rw, Math.max(24, rBottom - rTop - rightActionH - (dossierSplit ? 2 : 26)));
        } else if (projectTab == 1) {
            if (project.accessConditions().isEmpty()) {
                paragraphs.add(t("research.access_none"));
            } else {
                paragraphs.add(t("research.access"));
                Map<String, Integer> rowNumbers = new LinkedHashMap<>();
                project.accessConditions().forEach(row -> rowNumbers.put(row.id(), rowNumbers.size() + 1));
                for (var row : project.accessConditions()) {
                    Component label = row.hidden() ? t("research.unknown_knowledge") : row.title();
                    paragraphs.add(Component.literal(rowNumbers.get(row.id()) + ". " + (row.hidden() ? "? " : row.met() ? "✓ " : "○ "))
                            .append(label)
                            .append(row.required() ? Component.empty() : t("research.reference")));
                    if (!row.hidden() && !row.hint().getString().isBlank()) paragraphs.add(row.hint());
                    if (!row.met() && !row.inboxKeys().isEmpty()) paragraphs.add(t("research.inbox_available"));
                }
                for (var group : project.groups()) {
                    paragraphs.add(t("research.access_group", group.conditions().stream()
                            .map(rowNumbers::get).filter(Objects::nonNull).map(Object::toString)
                            .collect(java.util.stream.Collectors.joining(", "))));
                    if (group.hidden() && !group.hint().getString().isBlank()) paragraphs.add(group.hint());
                }
            }
            reading.text(paragraphs);
            var inboxKey = project.accessConditions().stream().filter(row -> !row.met())
                    .flatMap(row -> row.inboxKeys().stream()).findFirst();
            int rightActionH = 0;
            if (inboxKey.isPresent() && !readOnly() && creativePreviewBack == null) {
                int bw = Math.min(156, rw);
                button(rx + rw - bw, rBottom - 20, bw, 19, t("research.inbox_available"), true, () -> {
                    switchPage(Page.INBOX);
                    focused = inboxKey.get();
                    rebuild();
                });
                rightActionH = 24;
            }
            reading.setPosAndSize(rx, rTop, rw, Math.max(24, rBottom - rTop - rightActionH - (dossierSplit ? 2 : 26)));
        } else {
            // Stage Tasks tab (projectTab == 2): Interactive clickable task cards + selected task details + action button
            var displayed = creativePreviewBack != null ? null
                    : run != null ? run
                    : data.runs.stream().filter(r -> r.project().equals(project.id()) && r.status().equals("completed"))
                    .reduce((a, b) -> b).orElse(null);

            int contentY = rTop;
            if (requirements.isEmpty()) {
                if (displayed != null && !displayed.stage().id().isBlank()) {
                    var stage = displayed.stage();
                    var instruction = stage.waitingForResearch() ? stage.waitInstruction() : stage.method();
                    List.of(stage.title(), stage.objective(), instruction).stream()
                            .filter(text -> !text.getString().isBlank()).forEach(paragraphs::add);
                    if (!stage.waitingForResearch()) paragraphs.addAll(stage.conclusions());
                    if (run != null && !run.stage().available()) paragraphs.add(t("research.stage_unavailable"));
                }
                if (!project.staged()) paragraphs.add(t("research.no_steps"));
                else if (project.completed()) paragraphs.add(t("research.state.completed"));
                else if (run == null) paragraphs.add(t("research.stage_after_start"));
                else if (run.stage().available() && run.stage().ready()) paragraphs.add(t("research.stage_ready"));
                reading.text(paragraphs);
                reading.setPosAndSize(rx, contentY, rw, Math.max(24, rBottom - contentY - (dossierSplit ? 2 : 26)));
            } else {
                requirementIndex = Math.floorMod(requirementIndex, requirements.size());
                List<ResearchTaskList.Item> cards = new ArrayList<>();
                for (var req : requirements) {
                    Component title = requirementTitle(req);
                    Component progress = run != null ? requirementProgress(req) : Component.empty();
                    float ratio = requirementRatio(req);
                    cards.add(new ResearchTaskList.Item(
                            title, progress, requirementEmblem(req), req.satisfied(), req.optional(),
                            run != null && actionable, ratio));
                }
                int maxCardRows = Math.max(2, Math.min(4, (rBottom - contentY - 76) / 22));
                int listH = ResearchTaskList.preferredHeight(cards.size(), maxCardRows);
                taskList.setPosAndSize(rx, contentY, rw, listH);
                taskList.items(cards, requirementIndex);
                add(taskList);
                contentY += listH + 6;

                var activeReq = requirements.get(requirementIndex);
                if (!activeReq.method().getString().isBlank()) paragraphs.add(activeReq.method());
                if (displayed != null && !displayed.stage().id().isBlank()) {
                    if (!displayed.stage().method().getString().isBlank()) paragraphs.add(displayed.stage().method());
                    paragraphs.addAll(displayed.stage().conclusions());
                    if (run != null && !run.stage().available()) paragraphs.add(t("research.stage_unavailable"));
                }
                if (run != null) {
                    paragraphs.addAll(requirementDetails(activeReq, run));
                } else {
                    requirements.stream().filter(r -> r.labor() != null).findFirst()
                            .ifPresent(r -> paragraphs.add(t("research.labor.has_collaboration")));
                }
                reading.text(paragraphs);

                int taskActionReserve = 0;
                if (run != null && actionable && !readOnly() && creativePreviewBack == null) {
                    int actY = dossierSplit ? rBottom - 20 : rBottom - 43;
                    int ax = rx, aw = rw;
                    if (requirements.size() > 1) {
                        button(rx, actY, 18, 19, Component.literal("‹"), true, () -> {
                            requirementIndex--;
                            rebuild();
                        });
                        button(rx + rw - 18, actY, 18, 19, Component.literal("›"), true, () -> {
                            requirementIndex++;
                            rebuild();
                        });
                        ax = rx + 22;
                        aw = rw - 44;
                    }
                    requirementAction(activeReq, run, ax, actY, aw);
                    taskActionReserve = dossierSplit ? 25 : 48;
                } else if (!dossierSplit) {
                    taskActionReserve = 25;
                }
                reading.setPosAndSize(rx, contentY, rw, Math.max(20, rBottom - contentY - taskActionReserve));
            }
        }

        // Lifecycle actions (Start / Advance / Complete / Abandon) anchored at bottom of Left Page (or single page bottom)
        if (creativePreviewBack != null || readOnly()) return;
        int lx = dossierSplit ? dossierLeftX : dossierRightX;
        int lw = dossierSplit ? dossierLeftW : dossierRightW;
        if (run == null) {
            if (addResearchRewardButton(project.id(), lx, lw, dossierBottom)) return;
            boolean startable = project.startStatus().equals("LEARNABLE") && (project.staged() || !requirements.isEmpty());
            button(lx, dossierBottom - 20, lw, 19, t("research.start"), false,
                    () -> send(Action.START_RESEARCH, List.of(), project.id(), "", ""))
                    .tooltip(startable ? t("research.start") : researchState(project)).setEnabled(startable);
            var inboxKey = project.accessConditions().stream().filter(row -> !row.met())
                    .flatMap(row -> row.inboxKeys().stream()).findFirst();
            if (inboxKey.isPresent() && projectTab != 1) {
                button(lx, dossierBottom - 42, lw, 18, t("research.inbox_available"), true, () -> {
                    switchPage(Page.INBOX);
                    focused = inboxKey.get();
                    rebuild();
                });
            }
            return;
        }
        boolean staged = !run.stage().id().isBlank();
        boolean canFinish = staged
                ? run.stage().available() && run.stage().ready()
                : !requirements.isEmpty() && requirements.stream().allMatch(KnowledgeJournalData.Requirement::satisfied);
        int abandonW = Math.min(54, lw / 3);
        int completeW = lw - abandonW - 4;
        button(lx, dossierBottom - 20, completeW, 19,
                t(staged && !run.stage().last() ? "research.advance_stage" : "research.complete"), false,
                () -> {
                    if (staged && !run.stage().last())
                        send(Action.ADVANCE_STAGE, List.of(), run.id(), "", "", run.stage().id());
                    else send(Action.COMPLETE_RESEARCH, List.of(), run.id(), "", "");
                }).setEnabled(canFinish);
        button(lx + completeW + 4, dossierBottom - 20, abandonW, 19, t("research.abandon"), true, () -> {
            mode = Mode.ABANDON;
            rebuild();
        });
    }

    private KnowledgeJournalData.Run selectedRun(String project) {
        if (creativePreviewBack != null) return null;
        var run = data.openRun(project, selectedRuns.get(project));
        if (run != null) selectedRuns.put(project, run.id());
        return run;
    }

    private boolean addResearchRewardButton(String project, int x, int width, int bottom) {
        var research = LegacyResearchClient.pendingItemReward(project).map(FHResearch::getResearch);
        if (research.isEmpty()) return false;
        button(x, bottom - 20, width, 19, Component.translatable("gui.frostedresearch.research.claim_rewards"), false,
                () -> FRNetwork.INSTANCE.sendToServer(new FHEffectTriggerPacket(research.get())));
        return true;
    }

    private void requirementAction(KnowledgeJournalData.Requirement requirement, KnowledgeJournalData.Run run, int x, int y, int w) {
        if (requirement.type().equals("observation")) return;
        if (requirement.satisfied()) {
            button(x, y, w, 19, t("research.requirement_done"), true, () -> {
            }).icon(JournalIcons.MINI_CHECK_ON, 10).setEnabled(false);
            return;
        }
        if (requirement.type().equals("minigame")) {
            boolean foldline = isFoldline(requirement);
            var label = t(minigameKey(requirement) + "_start");
            button(x, y, w, 19, label, false, () -> {
                if (getParent() instanceof DrawDeskScreen desk) {
                    var project = researchProject(run.project());
                    var title = project == null ? label : project.title();
                    if (isNesting(requirement)) desk.openNesting(run.id(), requirement.id(), title, requirement.game().endsWith("_fill"));
                    else if (isDraft(requirement)) desk.openDraft(run.id(), requirement.id(), title);
                    else if (foldline) desk.openFoldline(run.id(), requirement.id(), title);
                    else if (isCylinder(requirement)) desk.openCylinder(run.id(), requirement.id(), title);
                    else desk.openAirflow(run.id(), requirement.id(), title);
                }
            }).icon(JournalIcons.EMBLEM_DESK, 11);
            return;
        }
        if (requirement.sample()) {
            button(x, y, w, 19, t("research.sample.submit"), false,
                    () -> send(Action.SUBMIT_SAMPLE, List.of(), run.id(), "", "", requirement.id()))
                    .tooltip(t("research.sample.explain"));
            return;
        }
        if (requirement.labor() != null && requirement.playerRemaining() == 0) {
            button(x, y, w, 19, t("research.labor.waiting"), true, () -> {
            }).icon(JournalIcons.EMBLEM_INSTITUTE, 11).tooltip(t("research.labor.waiting.explain")).setEnabled(false);
            return;
        }
        if (requirement.experiment()) {
            button(x, y, w, 19, t("research.experiment.at_table"), true, () -> {
            }).icon(JournalIcons.EMBLEM_EXPERIMENT, 11).tooltip(t("research.experiment.explain", requirement.duration() / 20)).setEnabled(false);
            return;
        }
        if (requirement.evidence()) {
            button(x, y, w, 19, t("research.evidence.submit"), false,
                    () -> send(Action.SUBMIT_EVIDENCE, List.of(), run.id(), "", "", requirement.id()))
                    .icon(JournalIcons.EMBLEM_OBSERVATION, 11)
                    .tooltip(t(requirement.ready() ? "research.evidence.ready" : "research.evidence.not_ready"))
                    .setEnabled(requirement.ready());
            return;
        }
        if (calculating(run, requirement)) {
            int half = (w - 4) / 2;
            button(x, y, half, 19, t("research.calculation.continue"), false, back);
            button(x + half + 4, y, w - half - 4, 19, t("research.calculation.stop"), true,
                    () -> send(Action.STOP_CALCULATION, List.of(), run.id(), "", "", requirement.id()));
        } else {
            button(x, y, w, 19, t("research.calculation.start"), false,
                    () -> send(Action.CALCULATE, List.of(), run.id(), "", "", requirement.id()))
                    .icon(JournalIcons.EMBLEM_DESK, 11)
                    .tooltip(t("research.calculation.explain", requirement.level()));
        }
    }

    private boolean calculating(KnowledgeJournalData.Run run, KnowledgeJournalData.Requirement requirement) {
        if (menu == null) return false;
        try {
            return menu.getBlock().isCalculating(UUID.fromString(run.id()), requirement.id());
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private static boolean isNesting(KnowledgeJournalData.Requirement r) {
        return r.game().equals("frostedresearch:nesting_pack") || r.game().equals("frostedresearch:nesting_fill");
    }

    private static boolean isDraft(KnowledgeJournalData.Requirement r) {
        return com.teammoeg.frostedresearch.knowledge.game.DraftingSheet.matches(ResourceLocation.tryParse(r.game()));
    }

    private static boolean isCylinder(KnowledgeJournalData.Requirement r) {
        return com.teammoeg.frostedresearch.knowledge.game.CylinderGame.ID.toString().equals(r.game());
    }

    private static String minigameKey(KnowledgeJournalData.Requirement r) {
        if (isCylinder(r)) return "research.cylinder";
        if (isDraft(r)) return "research.drafting";
        if (isNesting(r)) return r.game().endsWith("_fill") ? "research.nesting_fill" : "research.nesting_pack";
        return isFoldline(r) ? "research.foldline" : "research.airflow";
    }

    private static boolean isFoldline(KnowledgeJournalData.Requirement requirement) {
        return com.teammoeg.frostedresearch.knowledge.game.FoldlineGame.ID.toString().equals(requirement.game());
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

    private static float requirementRatio(KnowledgeJournalData.Requirement r) {
        if (r.satisfied()) return 1f;
        if (r.count() > 0) return Math.min(1f, r.done() / (float) r.count());
        if (r.labor() != null && r.labor().share() > 1e-6) return (float) Math.min(1.0, r.labor().done() / r.labor().share());
        return 0f;
    }

    private static Component playerProgress(KnowledgeJournalData.Requirement r) {
        Component own = r.experiment() ? t("research.experiment.progress", r.done(), r.count()) : t("research.calculation.progress", r.done(), r.count());
        var labor = r.labor();
        if (labor == null || !labor.required()) return own;
        Component institute = t("research.labor.days", days(labor.done() / labor.workers()), labor.days());
        return r.count() == 0 ? institute : t("research.labor.with", own, institute);
    }

    private List<Component> experimentDetails(KnowledgeJournalData.Requirement r, KnowledgeJournalData.Run run) {
        List<Component> lines = new ArrayList<>();
        long time = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
        var tables = data.tablesFor(run.id(), r.id());
        if (tables.isEmpty() && !r.satisfied() && r.playerRemaining() > 0) lines.add(t("research.experiment.no_table"));
        for (var table : tables) {
            Component at = Component.literal(table.pos().getX() + ", " + table.pos().getY() + ", " + table.pos().getZ());
            lines.add(switch (table.status()) {
                case "RUNNING" -> t("research.experiment.table.running", at,
                        Math.round(100F * table.progressAt(time) / Math.max(1, table.duration())));
                case "PAUSED" -> t("research.experiment.table.paused", at, Component.translatableWithFallback(
                        "gui.frostedresearch.experiment.reason." + (table.reason().isEmpty() ? "other" : table.reason()),
                        Component.translatable("gui.frostedresearch.experiment.reason.other").getString()));
                default -> !table.preparing() ? t("research.experiment.table.preparing", at)
                        : table.reason().isEmpty() || table.reason().equals("preparing")
                        ? t("research.experiment.table.site_preparing", at, table.progress(), table.duration())
                        : t("research.experiment.table.site_paused", at, Component.translatableWithFallback(
                        "gui.frostedresearch.experiment.reason." + table.reason(),
                        Component.translatable("gui.frostedresearch.experiment.reason.other").getString()));
            });
        }
        for (var need : r.setup().needs()) {
            lines.add(need.key().equals("need.bench") || need.key().equals("need.bench.extra")
                    ? t("research.experiment.benches", need.component()) : t("research.experiment.need", need.component()));
        }
        return lines;
    }

    private List<Component> requirementDetails(KnowledgeJournalData.Requirement r, KnowledgeJournalData.Run run) {
        List<Component> lines = new ArrayList<>();
        if (r.type().equals("observation")) return lines;
        if (r.type().equals("minigame")) {
            lines.add(t(minigameKey(r) + "_explain"));
            return lines;
        }
        if (r.sample()) {
            lines.add(t("research.sample.explain"));
            return lines;
        }
        if (r.experiment()) {
            if (r.count() > 0) lines.add(t("research.experiment.explain", r.duration() / 20));
            if (r.setup() != null) lines.addAll(experimentDetails(r, run));
            return lines;
        }
        if (!r.evidence()) {
            if (r.count() > 0) lines.add(t("research.calculation.explain", r.level()));
            if (r.labor() != null) lines.addAll(laborDetails(r, run));
            return lines;
        }
        if (r.satisfied()) {
            lines.add(t("research.evidence.used"));
            r.bound().forEach(key -> lines.add(data.title(key)));
            return lines;
        }
        for (int i = 0; i < r.slots().size(); i++) {
            lines.add(r.slots().get(i) == 0 ? t("research.evidence.slot_none", i + 1) : t("research.evidence.slot", i + 1, r.slots().get(i)));
        }
        return lines;
    }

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

    private static Component education(int level) {
        return Component.translatable("gui.frostedheart.town_manager.education_level." + level);
    }

    private static String days(double value) {
        double safe = Double.isFinite(value) && value > 0 ? value : 0;
        return String.format(Locale.ROOT, "%.2f", Math.floor(safe * 100 + 1e-6) / 100);
    }

    private Component capacityLine(Page shown) {
        var capacity = data.capacity;
        boolean inbox = shown == Page.INBOX;
        int used = inbox ? capacity.inboxUsed() : capacity.archiveUsed();
        int limit = inbox ? capacity.inboxLimit() : capacity.archiveLimit();
        int extra = limit - (inbox ? capacity.inboxBase() : capacity.archiveBase());
        Component line = t(inbox ? "capacity.inbox" : "capacity.archive", used, limit);
        return extra > 0 ? t("capacity.extended", line, extra) : line;
    }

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
        candidates.removeIf(candidate -> candidate.getBoolean("inspiration")
                ? data.inspirations.stream().anyMatch(i -> i.id().equals(candidate.getString("output")))
                : candidate.contains("output") && data.entry(new KnowledgeKey(KnowledgeKey.Kind.IDEA, candidate.getString("output"))) != null);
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
        if (project.startStatus().equals("ALREADY_OWNED")) return t("research.state.completed");
        if (project.startStatus().equals("LEGACY_COMPLETED")) return Component.translatable("knowledge.frostedresearch.research.legacy_completed");
        if (run != null && run.stage().waitingForResearch()) return t("research.state.waiting_for_research");
        if (run != null)
            return !run.requirements().isEmpty() && run.requirements().stream().allMatch(KnowledgeJournalData.Requirement::satisfied)
                    ? t("research.state.completable")
                    : t("research.state.open", run.requirements().stream().filter(KnowledgeJournalData.Requirement::satisfied).count(), run.requirements().size());
        if (project.completed() && !project.startStatus().equals("LEARNABLE")) return t("research.state.completed");
        if (project.requirements().isEmpty() && !project.staged()) return t("research.state.no_steps");
        return t(switch (project.startStatus()) {
            case "LEARNABLE" -> "research.state.ready";
            case "ALREADY_OWNED" -> "research.state.completed";
            case "DEFINITION_UNAVAILABLE" -> "research.state.unavailable";
            default -> "research.state.needs_knowledge";
        });
    }

    private int researchAccent(KnowledgeJournalData.Project project) {
        var run = selectedRun(project.id());
        if (project.startStatus().equals("ALREADY_OWNED") || project.startStatus().equals("LEGACY_COMPLETED")
                || (project.completed() && !project.startStatus().equals("LEARNABLE"))) return GOLD;
        if (run != null) {
            if (run.stage().waitingForResearch()) return GOLD;
            boolean done = !run.requirements().isEmpty() && run.requirements().stream().allMatch(KnowledgeJournalData.Requirement::satisfied);
            return done ? PINE : ACCENT;
        }
        if (project.startStatus().equals("LEARNABLE") && (project.staged() || !project.requirements().isEmpty()))
            return PINE;
        return CRIMSON;
    }

    /** Opens the research page directly onto a project's full double-page dossier. */
    void openResearch(String project) {
        switchPage(Page.RESEARCH);
        focusedProject = project;
        projectDetails = true;
        projectTab = 0;
        rowsDirty = true;
        rebuild();
    }

    /** Opens an inspection-only project dossier without changing discoveries, runs or recipe access. */
    public void openCreativeProject(String project, Runnable returnToArchive) {
        chooseOpeningPage = false;
        refreshSnapshot();
        creativePreviewBack = returnToArchive;
        openResearch(project);
    }

    /** Bottom inlaid oak desk strip holding up to 5 selected archival knowledge cards and the Link trigger. */
    private void buildTray() {
        int stripX = 11, stripY = layout.trayTop(), stripW = getWidth() - 22;
        int actionW = 108;
        int slotsW = stripW - actionW - 18;
        int cardW = Math.max(28, (slotsW - 12) / 5);
        int cardY = stripY + 5;
        int index = 0;
        for (KnowledgeKey key : selected) {
            var entry = data.entry(key);
            CTextureIcon emblem = entry == null || key.kind() == KnowledgeKey.Kind.OBSERVATION
                    ? JournalIcons.EMBLEM_OBSERVATION : JournalIcons.emblemFor(key.kind(), entry.subtype());
            button(stripX + 6 + index * (cardW + 3), cardY, cardW, 24, data.title(key), true, () -> toggleTray(key))
                    .style(JournalButton.Style.CARD)
                    .ribbon(kindAccent(key.kind()))
                    .icon(cardW >= 54 ? emblem : null, 10)
                    .tooltip(t("tray.remove_record", data.title(key)));
            index++;
        }
        for (String id : selectedInspirations) {
            var item = data.inspirations.stream().filter(i -> i.id().equals(id)).findFirst().orElse(null);
            if (item == null) continue;
            button(stripX + 6 + index * (cardW + 3), cardY, cardW, 24, item.title(), true, () -> {
                selectedInspirations.remove(id); rebuild();
            }).style(JournalButton.Style.CARD).icon(JournalIcons.EMBLEM_HINT, 10);
            index++;
        }
        button(stripX + stripW - actionW - 6, cardY, 50, 24, t("inspiration.title"), true,
                () -> { mode = Mode.INSPIRATIONS; rebuild(); }).icon(JournalIcons.EMBLEM_HINT, 10);
        button(stripX + stripW - 60, cardY, 54, 24, t("link.try"), false,
                () -> send(Action.PREVIEW_LINK, List.copyOf(selected), "", "", ""))
                .icon(JournalIcons.EMBLEM_LINK, 11)
                .tooltip(t("link.explain"));
    }

    private void buildGraphPage() {
        int width = getWidth(), top = layout.pageTop() + 2;
        int controlsW = 196;
        search.setPosAndSize(15, top, Math.max(64, width - 30 - controlsW - 6), 17);
        add(search);
        int cx = width - 15 - controlsW;
        button(cx, top, 98, 17, t(history ? "history.on" : "history.off"), true, () -> {
            history = !history;
            graphDirty = true;
            rebuild();
        }).style(JournalButton.Style.PAPER).icon(JournalIcons.MINI_HISTORY, 10).ribbon(SLATE).selected(history);
        button(cx + 102, top, 46, 17, t("graph.fit"), true, overview::fit)
                .style(JournalButton.Style.PAPER).icon(JournalIcons.MINI_FIT, 10);
        button(cx + 152, top, 20, 17, Component.literal("−"), true, () -> overview.zoom(1 / 1.25))
                .style(JournalButton.Style.PAPER);
        button(cx + 176, top, 20, 17, Component.literal("+"), true, () -> overview.zoom(1.25))
                .style(JournalButton.Style.PAPER);

        int vpTop = top + 22;
        int vpH = Math.max(60, getHeight() - vpTop - 16);
        overview.setPosAndSize(15, vpTop, width - 30, vpH);
        add(overview);
        if (graphDirty) {
            graphModel = new KnowledgeGraphModel(data, history);
            overview.model(graphModel);
            graphDirty = false;
        }
        overview.find(query);
        int sheetW = Math.min(334, width - 32), sheetH = Math.min(252, getHeight() - 24);
        nodeSheet.setPosAndSize((width - sheetW) / 2, (getHeight() - sheetH) / 2, sheetW, sheetH);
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

    /** Copy & examine tools page integrated seamlessly alongside the left wooden drawing-desk inventory. */
    private void buildTools() {
        int x = 156, w = getWidth() - 172;
        button(getWidth() - 64, 12, 50, 17, Component.literal("‹ ").append(t("return")), true, () -> {
            getLayerHolder().focusOn(null);
            mode = Mode.READ;
            surfaceChanged.run();
            rebuild();
        }).style(JournalButton.Style.PAPER);

        // Card 1: Examine item or note in EXAMINE_SLOT
        reading.setVisible(true);
        reading.ruled(false);
        reading.setPosAndSize(x + 6, 38, w - 12, 26);
        reading.text(List.of(toolFeedback.getString().isBlank() ? t("tools.read_help") : toolFeedback));
        reading.color(toolFeedback.getString().isBlank() ? MUTED : ACCENT);
        add(reading);
        retrieve = button(x + 6, 66, w - 12, 19, t("tools.read"), false, () -> send(Action.RETRIEVE, List.of(), "", "", ""))
                .icon(JournalIcons.EMBLEM_OBSERVATION, 11)
                .tooltip(t("tools.read_help"));

        // Left upper specimen preview card over the wooden inventory
        var entry = data.entry(focused);
        toolSelection.setPosAndSize(47, 38, 76, 37);
        toolSelection.text(List.of(entry == null ? t("tools.no_open_note") : entry.title()));
        add(toolSelection);
        updateRetrieveButton();

        // Card 2: Export selected journal entry onto a blank research note
        noteTitleBox.ghostText = t("note.title").getString();
        noteTitleBox.setText(draftTitle, false);
        noteTitleBox.setPosAndSize(x + 6, 118, w - 12, 17);
        add(noteTitleBox);
        noteRemarksBox.ghostText = t("note.remarks").getString();
        noteRemarksBox.setText(draftRemarks, false);
        noteRemarksBox.setPosAndSize(x + 6, 140, w - 12, 17);
        add(noteRemarksBox);
        button(x + 6, 164, w - 12, 20, t("tools.write"), false,
                () -> send(Action.EXPORT, List.of(focused), "", draftTitle, draftRemarks))
                .icon(JournalIcons.EMBLEM_TOOLS, 11)
                .setEnabled(entry != null && entry.element().canExportNote());
    }

    private void cyclePartner() {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        List<String> partners = mc.level.players().stream()
                .filter(p -> p != mc.player && p.distanceToSqr(mc.player) <= 64)
                .map(p -> p.getGameProfile().getName()).sorted().toList();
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
            filtered = source().stream()
                    .filter(e -> e.key().kind() == kind)
                    .filter(e -> subtype.isEmpty() || subtype.equals(e.subtype()))
                    .filter(e -> statusFilter.isEmpty() || statusFilter.equals("DORMANT") ? statusFilter.isEmpty() || !e.active() : statusFilter.equals(e.status()))
                    .filter(e -> e.search().contains(needle)).toList();
            Map<String, List<KnowledgeJournalData.Entry>> groups = new LinkedHashMap<>();
            for (var entry : filtered) {
                groups.computeIfAbsent(entry.key().kind() == KnowledgeKey.Kind.OBSERVATION ? entry.group() : entry.key().toString(),
                        k -> new ArrayList<>()).add(entry);
            }
            for (var group : groups.entrySet()) {
                var values = group.getValue();
                var first = values.get(0);
                if (values.size() > 1) {
                    rows.add(new JournalList.Row(group.getKey(), first.title(),
                            t(expanded.contains(group.getKey()) ? "group.close" : "group.open", values.size()),
                            first.icon(), null, true, 0, BRASS));
                }
                if (values.size() == 1 || expanded.contains(group.getKey())) {
                    for (var entry : values) {
                        CTextureIcon emblem = entry.key().kind() == KnowledgeKey.Kind.OBSERVATION
                                ? null : JournalIcons.emblemFor(entry.key().kind(), entry.subtype());
                        int accent = page == Page.INBOX ? JournalDraw.statusColor(entry.status()) : kindAccent(entry.key().kind());
                        Component sub = page == Page.INBOX
                                ? KnowledgePresentation.status(entry.status())
                                : entry.summary().isEmpty() ? KnowledgePresentation.subtype(entry.subtype()) : entry.summary().get(0);
                        rows.add(new JournalList.Row(entry.key(), entry.title(), sub, entry.icon(), emblem,
                                false, values.size() > 1 ? 1 : 0, accent));
                    }
                }
            }
            if (page == Page.ARCHIVE && kind == KnowledgeKey.Kind.IDEA) {
                for (var material : data.ideaInspirations(query, statusFilter, subtype))
                    rows.add(new JournalList.Row(material, material.title(),
                            t("inspiration.title"),
                            ItemStack.EMPTY, JournalIcons.EMBLEM_HINT, false, 0, material.available() ? AMBER : MUTED));
            }
        } else if (page == Page.RESEARCH) {
            for (var project : orderedResearchProjects()) {
                if (!project.title().getString().toLowerCase(Locale.ROOT).contains(needle)) continue;
                var run = selectedRun(project.id());
                float progress = -1f;
                if (run != null && !run.journalRequirements().isEmpty()) {
                    long done = run.requirements().stream().filter(KnowledgeJournalData.Requirement::satisfied).count();
                    progress = done / (float) run.requirements().size();
                } else if (project.completed() || project.startStatus().equals("ALREADY_OWNED") || project.startStatus().equals("LEGACY_COMPLETED")) {
                    progress = 1f;
                }
                rows.add(new JournalList.Row(project.id(), project.title(), researchState(project),
                        ItemStack.EMPTY, JournalIcons.EMBLEM_RESEARCH, false, 0, researchAccent(project), progress));
            }
        } else {
            for (int i = 0; i < data.hintGroups.size(); i++) {
                var group = data.hintGroups.get(i);
                boolean matched = needle.isEmpty() || group.levels().stream()
                        .anyMatch(c -> c.getString().toLowerCase(Locale.ROOT).contains(needle));
                if (!matched) continue;
                Component subtitle = group.active()
                        ? (group.totalSlots() > 0
                        ? t("hint.active_slots", group.matchedSlots(), group.totalSlots())
                        : t("hint.active"))
                        : t("hint.resolved");
                rows.add(new JournalList.Row(i, group.latest(), subtitle,
                        ItemStack.EMPTY, JournalIcons.EMBLEM_HINT, false, 0, group.active() ? AMBER : MUTED));
            }
        }
        list.rows(rows);
        if (reveal != null) {
            list.reveal(reveal);
            reveal = null;
        }
        rowsDirty = false;
        updateListFocus();
    }

    private KnowledgeJournalData.Inspiration focusedInspiration() {
        return page != Page.ARCHIVE || kind != KnowledgeKey.Kind.IDEA || focusedInspiration == null ? null
                : data.inspirations.stream().filter(i -> i.id().equals(focusedInspiration)).findFirst().orElse(null);
    }

    private void updateListFocus() {
        list.focus(page == Page.HINTS ? hintIndex : page == Page.RESEARCH ? focusedProject
                : focusedInspiration() != null ? focusedInspiration() : focused);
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
                focusedInspiration = null;
                details = false;
                mode = Mode.READ;
            }
        } else if (row.value() instanceof KnowledgeJournalData.Inspiration material) {
            focusedInspiration = material.id(); focused = null; details = false; mode = Mode.READ;
        } else if (row.value() instanceof Integer i) {
            hintIndex = i;
        } else if (row.value() instanceof String project && page == Page.RESEARCH) {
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
        focusedInspiration = null;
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
        if (!selected.remove(key) && selected.size() + selectedInspirations.size() < 5) selected.add(key);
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
        if (readOnly()) return;
        var packet = new KnowledgeWorkbenchActionPacket(menu.getBlock().getBlockPos(), action, keys, rule, title, remarks, requirement,
                action == Action.PREVIEW_LINK || action == Action.LINK ? selectedInspirations.stream().map(ResourceLocation::new).toList() : List.of());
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
        if (payload.contains("cylinder") || payload.contains("nesting") || payload.contains("airflow") || payload.getString("action").endsWith("_FOLDLINE")) return;
        if (payload.contains("link_state")) {
            String linkState = payload.getString("link_state");
            if (linkState.equals("completed") || linkState.equals("cancelled") || linkState.equals("failed")) {
                mode = Mode.READ;
                candidates.clear();
                if (linkState.equals("completed")) selected.clear();
                if (!linkState.equals("cancelled")) selectedInspirations.clear();
                notice = t(linkState.equals("failed") ? "link.failed" : linkState.equals("completed") ? "link.completed" : "link.cancelled");
                noticeTicks = 100;
            }
            rebuild();
            return;
        }
        boolean retrieval = payload.getString("action").equals("RETRIEVE");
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
        } else {
            for (Tag raw : results) feedback.add(KnowledgePresentation.status(((CompoundTag) raw).getString("status")));
        }
        if (payload.contains("message")) {
            Component message = payload.getString("message").equals("retrieve.unavailable") && !feedback.isEmpty()
                    ? feedback.get(0) : message(payload.getString("message"));
            if (retrieval) {
                feedback.add(0, message);
                toolFeedback = message;
            } else if (research) {
                feedback.add(0, message);
            } else {
                feedback.add(message);
            }
        }
        if (payload.getString("action").equals("PONDER") && payload.contains("hint_source")) {
            String source = payload.getString("hint_source");
            page = Page.HINTS;
            mode = Mode.READ;
            rowsDirty = true;
            for (int i = 0; i < data.hintGroups.size(); i++) {
                if (data.hintGroups.get(i).source().equals(source)) {
                    hintIndex = i;
                    break;
                }
            }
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
        if (token.equals("research.start.legacy_completed"))
            return Component.translatable("knowledge.frostedresearch.research.legacy_completed");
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
            case "ponder.hint" -> "ponder.msg.hint";
            case "ponder.deepened" -> "ponder.msg.deepened";
            case "ponder.low_energy" -> "ponder.msg.low_energy";
            case "ponder.daily_limit" -> "ponder.msg.daily_limit";
            case "ponder.none" -> "ponder.msg.none";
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
        if (ponder != null) updatePonderButton();
        int count = KnowledgeWorkbenchBatch.running() ? KnowledgeWorkbenchBatch.completed() : -1;
        if (count != lastBatchCount) {
            lastBatchCount = count;
            if (count >= 0) batchProgress();
            if (learn != null) {
                learn.setEnabled(count < 0 && (organize ? !selected.isEmpty() : data.entry(focused) != null && data.entry(focused).status().equals("LEARNABLE")));
            }
            if (remove != null) remove.setEnabled(count < 0 && !selected.isEmpty());
        }
        super.tick();
    }

    /** Refreshes the ponder button's enabled texture and hover tooltip from live client energy and daily quota. */
    private void updatePonderButton() {
        if (ponder == null) return;
        var player = Minecraft.getInstance().player;
        int points = player == null
                ? com.teammoeg.frostedheart.content.health.energy.PlayerEnergy.NEUTRAL
                : Math.max(0, com.teammoeg.frostedheart.content.health.energy.PlayerEnergy.available(player));
        boolean usedToday = player != null && data.ponderedToday(player.getUUID());
        if (!data.hasOpenIdea) {
            boolean repeatable = data.activeHintCount == 0 || data.hasDeepenableActiveHint();
            if (!repeatable && usedToday) {
                ponder.setEnabled(false);
                ponder.tooltip(t("ponder.tip.daily_limit"));
            } else {
                ponder.setEnabled(true);
                ponder.tooltip(t("ponder.tip.free_stuck"));
            }
            return;
        }
        if (usedToday) {
            ponder.setEnabled(false);
            ponder.tooltip(t("ponder.tip.daily_limit"));
            return;
        }
        if (data.ponderCost > 0 && points < data.ponderCost) {
            ponder.setEnabled(false);
            ponder.tooltip(t("ponder.tip.low_energy", data.ponderCost));
            return;
        }
        ponder.setEnabled(true);
        ponder.tooltip(data.ponderCost > 0
                ? t("ponder.tip.cost", data.ponderCost)
                : t("ponder.tip.free"));
    }

    @Override
    public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        if (mode == Mode.TOOLS) {
            drawToolsBackground(g, x, y, w, h);
            return;
        }
        if (page == Page.RESEARCH && projectDetails) {
            drawProjectDossierBackground(g, x, y, w, h);
            return;
        }
        if (page == Page.RELATIONS) {
            drawOpenFolio(g, x, y, w, h, layout.coverTop());
            return;
        }

        // Open leather-bound double-page ledger
        int bottomInset = page == Page.ARCHIVE && !readOnly() ? layout.trayHeight() + 10 : COVER_INSET;
        drawLedgerSpread(g, x, y, w, h, layout.coverTop(), layout.spineX(), bottomInset);

        // Draw Archive bottom oak drafting strip with 5 etched deduction slots
        if (page == Page.ARCHIVE && !readOnly()) {
            drawLinkDeskStrip(g, x + 11, y + layout.trayTop(), w - 22, layout.trayHeight());
        }

        // Draw Right-Page Specimen Header / Empty Ledger Card / Research Overview Header
        drawRightPageHeader(g, x + layout.rightX(), y + layout.pageTop(), layout.rightWidth(), layout.bottom() - layout.pageTop());
    }

    private void drawLinkDeskStrip(GuiGraphics g, int sx, int sy, int sw, int sh) {
        JournalIcons.DESK_STRIP.draw(g, sx, sy, sw, sh);
        int actionW = 68;
        int slotsW = sw - actionW - 18;
        int cardW = Math.max(28, (slotsW - 12) / 5);
        int cardY = sy + 5;
        for (int i = selected.size() + selectedInspirations.size(); i < 5; i++) {
            int cx = sx + 6 + i * (cardW + 3);
            g.fill(cx, cardY, cx + cardW, cardY + 24, 0x451A1008);
            g.fill(cx, cardY, cx + cardW, cardY + 1, 0x8024160B);
            g.fill(cx, cardY + 23, cx + cardW, cardY + 24, 0x60A67E4A);
            g.fill(cx, cardY, cx + 1, cardY + 24, 0x8024160B);
            g.fill(cx + cardW - 1, cardY, cx + cardW, cardY + 24, 0x60A67E4A);
            String numeral = ROMAN[i];
            int nw = getFont().width(numeral);
            g.drawString(getFont(), numeral, cx + (cardW - nw) / 2, cardY + 8, 0x80D8B878, false);
        }
    }

    private void drawRightPageHeader(GuiGraphics g, int rx, int ry, int rw, int rh) {
        if (mode == Mode.INSPIRATIONS || mode == Mode.CANDIDATES || mode == Mode.DELETE || mode == Mode.THINK) {
            CTextureIcon em = mode == Mode.CANDIDATES ? JournalIcons.EMBLEM_LINK
                    : mode == Mode.THINK ? JournalIcons.EMBLEM_HINT : JournalIcons.EMBLEM_OBSERVATION;
            Component title = mode == Mode.INSPIRATIONS ? t("inspiration.title") : mode == Mode.CANDIDATES ? t("link.possibilities")
                    : mode == Mode.DELETE ? t("delete.title") : t("think");
            JournalDraw.specimenMount(g, rx, ry + 1, 22, null, em);
            g.drawString(getFont(), JournalDraw.clip(getFont(), title, rw - 28), rx + 27, ry + 8,
                    mode == Mode.DELETE ? CRIMSON : INK, false);
            JournalDraw.brassRule(g, rx, ry + 26, rw);
            return;
        }
        if (page == Page.HINTS) {
            JournalDraw.specimenMount(g, rx, ry + 1, 22, null, JournalIcons.EMBLEM_HINT);
            g.drawString(getFont(), t("page.hints"), rx + 27, ry + 4, INK, false);
            Component sub;
            if (hintIndex >= 0 && hintIndex < data.hintGroups.size()) {
                var group = data.hintGroups.get(hintIndex);
                sub = group.active() ? t("hint.active") : t("hint.resolved");
            } else {
                sub = Component.literal(data.hintGroups.isEmpty() ? "" : String.valueOf(data.hintGroups.size()));
            }
            if (!sub.getString().isBlank()) g.drawString(getFont(), sub, rx + 27, ry + 15, MUTED, false);
            JournalDraw.brassRule(g, rx, ry + 28, rw);
            return;
        }
        if (page == Page.RESEARCH) {
            var project = researchProject(focusedProject);
            if (project == null) {
                JournalDraw.specimenMount(g, rx, ry + 1, 22, null, JournalIcons.EMBLEM_RESEARCH);
                g.drawString(getFont(), t("page.research"), rx + 27, ry + 8, INK, false);
                JournalDraw.brassRule(g, rx, ry + 28, rw);
                return;
            }
            JournalDraw.specimenMount(g, rx, ry + 1, 24, null, JournalIcons.EMBLEM_RESEARCH);
            Component state = researchState(project);
            int accent = researchAccent(project);
            int stampW = JournalDraw.stamp(g, getFont(), state, rx + rw - 2, ry + 4, accent, -3.5f);
            g.drawString(getFont(), JournalDraw.clip(getFont(), project.title(), Math.max(24, rw - 32 - stampW)),
                    rx + 29, ry + 3, INK, false);
            var run = selectedRun(project.id());
            Component sub = run != null && !run.stage().id().isBlank() ? run.stage().title() : t("page.research");
            g.drawString(getFont(), JournalDraw.clip(getFont(), sub, Math.max(24, rw - 32 - stampW)),
                    rx + 29, ry + 15, MUTED, false);
            JournalDraw.brassRule(g, rx, ry + 29, rw);

            int cy = ry + 36;
            if (run != null && !run.stage().waitingForResearch()) {
                long done = run.requirements().stream().filter(KnowledgeJournalData.Requirement::satisfied).count();
                int total = run.requirements().size();
                float share = total > 0 ? done / (float) total : 0f;
                JournalDraw.progressBar(g, rx, cy, rw, 8, share, accent, false);
                cy += 14;
            }
            if (!project.outputTitles().isEmpty()) {
                g.drawString(getFont(), t("graph.expected_results"), rx, cy, MUTED, false);
                cy += 11;
                int chipX = rx;
                for (var out : project.outputTitles()) {
                    int maxChipW = Math.max(48, (rw - 4) / 2);
                    int cw = JournalDraw.emblemChip(g, getFont(), JournalIcons.EMBLEM_RESULT, out, chipX, cy,
                            Math.min(maxChipW, rx + rw - chipX), GOLD);
                    chipX += cw + 4;
                    if (chipX > rx + rw - 46) break;
                }
            }
            return;
        }

        var material = focusedInspiration();
        if (material != null) {
            JournalDraw.specimenMount(g, rx, ry + 1, 24, ItemStack.EMPTY, JournalIcons.EMBLEM_HINT);
            int stampW = JournalDraw.stamp(g, getFont(), t("inspiration.title"), rx + rw - 2, ry + 4, AMBER, -3.5f);
            int titleW = Math.max(24, rw - 32 - stampW);
            g.drawString(getFont(), JournalDraw.clip(getFont(), material.title(), titleW), rx + 29, ry + 3, INK, false);
            g.drawString(getFont(), JournalDraw.clip(getFont(), t(material.available() ? "inspiration.list.available" : "inspiration.list.unavailable"), titleW), rx + 29, ry + 15, MUTED, false);
            JournalDraw.brassRule(g, rx, ry + 29, rw);
            return;
        }

        // INBOX or ARCHIVE reading pane
        var entry = data.entry(focused);
        if (entry == null) {
            JournalDraw.specimenMount(g, rx, ry + 1, 22, null, pageEmblem(page));
            g.drawString(getFont(), t("reading.title"), rx + 27, ry + 8, INK, false);
            JournalDraw.brassRule(g, rx, ry + 28, rw);
            // Draw handsome pinned Archival Capacity Ledger Card
            int cardY = ry + 34;
            JournalDraw.pinnedCard(g, rx, cardY, rw, 36, page == Page.INBOX ? JournalIcons.PIN_CRIMSON : JournalIcons.PIN_TEAL);
            var cap = data.capacity;
            boolean isInbox = page == Page.INBOX;
            int used = isInbox ? cap.inboxUsed() : cap.archiveUsed();
            int limit = Math.max(1, isInbox ? cap.inboxLimit() : cap.archiveLimit());
            float ratio = Math.min(1f, used / (float) limit);
            int barCol = ratio >= 0.9f ? CRIMSON : ratio >= 0.7f ? AMBER : ACCENT;
            g.drawString(getFont(), JournalDraw.clip(getFont(), capacityLine(page), rw - 16), rx + 8, cardY + 7, INK, false);
            JournalDraw.progressBar(g, rx + 8, cardY + 20, rw - 16, 8, ratio, barCol, false);
            return;
        }

        CTextureIcon emblem = entry.key().kind() == KnowledgeKey.Kind.OBSERVATION
                ? null : JournalIcons.emblemFor(entry.key().kind(), entry.subtype());
        JournalDraw.specimenMount(g, rx, ry + 1, 24, entry.icon(), emblem);
        Component stampText = page == Page.INBOX
                ? KnowledgePresentation.status(entry.status())
                : entry.active() ? KnowledgePresentation.status("ACTIVE") : t("filter.dormant");
        int stampColor = page == Page.INBOX
                ? JournalDraw.statusColor(entry.status())
                : entry.active() ? PINE : AMBER;
        int stampW = JournalDraw.stamp(g, getFont(), stampText, rx + rw - 2, ry + 4, stampColor, -3.5f);
        int titleW = Math.max(24, rw - 32 - stampW);
        g.drawString(getFont(), JournalDraw.clip(getFont(), entry.title(), titleW), rx + 29, ry + 3, INK, false);
        Component sub = KnowledgePresentation.kind(entry.key().kind().name());
        if (!entry.subtype().isBlank()) {
            sub = sub.copy().append(" · ").append(KnowledgePresentation.subtype(entry.subtype()));
        }
        g.drawString(getFont(), JournalDraw.clip(getFont(), sub, titleW), rx + 29, ry + 15, MUTED, false);
        JournalDraw.brassRule(g, rx, ry + 29, rw);
    }

    private void drawProjectDossierBackground(GuiGraphics g, int x, int y, int w, int h) {
        int coverTop = KnowledgeLayout.TAB_BAND;
        int pageTop = coverTop + 11;
        drawLedgerSpread(g, x, y, w, h, coverTop, dossierSpineX, COVER_INSET);

        var project = researchProject(focusedProject);
        if (project == null) return;
        var run = selectedRun(project.id());

        // Left Page: Dossier Cover, Status Stamp, Progress, Current Stage Card, Expected Results
        if (dossierSplit) {
            int lx = x + dossierLeftX, ly = y + pageTop, lw = dossierLeftW;
            JournalDraw.specimenMount(g, lx, ly + 1, 24, null, JournalIcons.EMBLEM_RESEARCH);
            int titleW = lw - 29;
            var titleLines = getFont().split(project.title(), Math.max(20, titleW));
            for (int i = 0; i < Math.min(2, titleLines.size()); i++) {
                g.drawString(getFont(), titleLines.get(i), lx + 29, ly + 2 + i * 10, INK, false);
            }
            int cy = ly + 28;
            Component state = creativePreviewBack != null
                    ? Component.translatable("gui.frostedresearch.archive.new_projects.preview")
                    : researchState(project);
            int accent = creativePreviewBack != null ? GOLD : researchAccent(project);
            JournalDraw.stamp(g, getFont(), state, lx + lw - 2, cy - 1, accent, -2.5f);
            cy += 17;

            // Leave space if multi-run switcher buttons occupy this band
            if (run != null && data.openRuns(project.id()).size() > 1) {
                cy += 20;
            }

            JournalDraw.brassRule(g, lx, cy, lw);
            cy += 7;

            int bottomGuard = y + dossierBottom - 26;
            if (run == null && project.accessConditions().stream().anyMatch(c -> !c.met() && !c.inboxKeys().isEmpty()) && projectTab != 1) {
                bottomGuard -= 22;
            }

            // Progress bar for active runs
            if (run != null && !run.journalRequirements().isEmpty() && cy + 16 < bottomGuard) {
                long done = run.requirements().stream().filter(KnowledgeJournalData.Requirement::satisfied).count();
                int total = run.requirements().size();
                JournalDraw.progressBar(g, lx, cy, lw, 8, done / (float) total, accent, false);
                cy += 12;
            }

            // Current stage pinned card (content-fitted height when staged and active)
            if (run != null && !run.stage().id().isBlank() && cy + 28 < bottomGuard) {
                boolean waiting = run.stage().waitingForResearch();
                var objective = waiting ? run.stage().waitOptions() : run.stage().objective();
                var objLines = objective.getString().isBlank()
                        ? List.<net.minecraft.util.FormattedCharSequence>of()
                        : getFont().split(objective, Math.max(20, lw - 14));
                int objRows = Math.min(2, objLines.size());
                boolean hasRecipes = !waiting && !run.stage().recipes().isEmpty() && Minecraft.getInstance().level != null;
                long stageDone = run.requirements().stream().filter(KnowledgeJournalData.Requirement::satisfied).count();
                int stageTotal = run.requirements().size();
                int neededH = 18 + (objRows > 0 ? objRows * 10 + 3 : (stageTotal > 0 ? 11 : 2)) + (hasRecipes ? 19 : 0);
                int cardH = Math.max(26, Math.min(bottomGuard - cy - 4, neededH));
                JournalDraw.pinnedCard(g, lx, cy, lw, cardH, JournalIcons.PIN_TEAL);
                g.drawString(getFont(), JournalDraw.clip(getFont(), run.stage().title(), lw - 14), lx + 7, cy + 6, ACCENT, false);
                int sy = cy + 17;
                if (objRows > 0) {
                    for (int i = 0; i < objRows && sy + 9 < cy + cardH - 3; i++, sy += 10) {
                        g.drawString(getFont(), objLines.get(i), lx + 7, sy, INK, false);
                    }
                } else if (stageTotal > 0 && sy + 9 <= cy + cardH - 3) {
                    g.drawString(getFont(), t("research.state.running", stageDone, stageTotal), lx + 7, sy, MUTED, false);
                    sy += 11;
                }
                // Miniature temporary recipe icons along bottom of stage card when room allows
                if (hasRecipes && sy + 16 <= cy + cardH - 2) {
                    var level = Minecraft.getInstance().level;
                    int ix = lx + 7;
                    for (String recipe : run.stage().recipes()) {
                        if (ix + 16 > lx + lw - 6) break;
                        var opt = level.getRecipeManager().byKey(new ResourceLocation(recipe));
                        if (opt.isPresent()) {
                            ItemStack out = opt.get().getResultItem(level.registryAccess());
                            if (!out.isEmpty()) {
                                g.renderFakeItem(out, ix, sy);
                                ix += 18;
                            }
                        }
                    }
                }
                cy += cardH + 6;
            }

            // Expected results section
            if (!project.outputTitles().isEmpty() && cy + 26 < bottomGuard) {
                g.drawString(getFont(), t("graph.expected_results"), lx, cy, MUTED, false);
                cy += 11;
                for (var out : project.outputTitles()) {
                    if (cy + 16 > bottomGuard) break;
                    JournalDraw.emblemChip(g, getFont(), JournalIcons.EMBLEM_RESULT, out, lx, cy, lw, GOLD);
                    cy += 17;
                }
            }
        }

        // Right Page section heading above content
        int rx = x + dossierRightX, ry = y + pageTop, rw = dossierRightW;
        if (dossierSplit) {
            Component heading = mode == Mode.ABANDON ? t("research.abandon.title")
                    : projectTab == 0 ? t("research.tab.description")
                    : projectTab == 1 ? t("research.tab.knowledge")
                    : t("research.tab.tasks");
            CTextureIcon em = projectTab == 0 ? JournalIcons.EMBLEM_RESEARCH
                    : projectTab == 1 ? JournalIcons.EMBLEM_LOCKED : JournalIcons.EMBLEM_EXPERIMENT;
            em.draw(g, rx, ry + 1, 14, 14);
            g.drawString(getFont(), heading, rx + 18, ry + 4, mode == Mode.ABANDON ? CRIMSON : INK, false);
            JournalDraw.brassRule(g, rx, ry + 17, rw);
        }
    }

    private void drawToolsBackground(GuiGraphics g, int x, int y, int w, int h) {
        // Outer leather-and-brass cover framing both the left wooden inventory and right parchment work sheet
        JournalIcons.COVER.draw(g, x, y, w, h);
        // Right parchment folio page
        JournalIcons.PAGE.draw(g, x + 144, y + 6, Math.max(40, w - 150), h - 12);
        // Left wooden desk inventory aligned cleanly with DrawDeskContainer slots
        DESK_INVENTORY.draw(g, x, y, 140, 203);
        g.drawString(getFont(), t("tools.current_note"), x + 21, y + 20, MUTED, false);
        var opened = data.entry(focused);
        if (opened != null) {
            CTextureIcon em = opened.key().kind() == KnowledgeKey.Kind.OBSERVATION
                    ? null : JournalIcons.emblemFor(opened.key().kind(), opened.subtype());
            JournalDraw.specimenMount(g, x + 22, y + 36, 20, opened.icon(), em);
        } else {
            JournalIcons.SLOT.draw(g, x + 22, y + 36, 20, 20);
            TechIcons.Question.draw(g, x + 24, y + 38, 16, 16);
        }

        int rx = x + 156, rw = w - 172;
        JournalIcons.EMBLEM_TOOLS.draw(g, rx, y + 13, 14, 14);
        g.drawString(getFont(), t("tools.title"), rx + 18, y + 16, INK, false);
        JournalDraw.brassRule(g, rx, y + 30, rw);

        // Card 1: Examine item/note
        JournalDraw.pinnedCard(g, rx, y + 34, rw, 56, JournalIcons.PIN_TEAL);

        // Card 2: Copy/export note
        JournalDraw.pinnedCard(g, rx, y + 98, rw, 93, JournalIcons.PIN_BRASS);
        Component copying = opened == null ? t("tools.choose_note") : t("tools.copying", opened.title());
        g.drawString(getFont(), JournalDraw.clip(getFont(), copying, rw - 14), rx + 7, y + 104, MUTED, false);
    }

    @Override
    public void afterDrawElements(GuiGraphics g, int px, int py, int cx, int cy, int w, int h) {
        if (mode == Mode.TOOLS || notice.getString().isBlank()) return;
        // Draw floating brass-bordered toast ribbon cleanly at the bottom-right of the open ledger
        var clipped = JournalDraw.clip(getFont(), notice, Math.min(260, w - 36));
        int tw = getFont().width(clipped);
        int bw = tw + 16;
        int bx = px + (w - bw) / 2;
        int by = py + h - 18;
        JournalIcons.PAGE_CARD.draw(g, bx, by, bw, 15);
        g.fill(bx + 1, by + 2, bx + 4, by + 13, ACCENT);
        g.drawString(getFont(), clipped, bx + 8, by + 3, ACCENT, false);
    }

    @Override
    public void getTooltip(TooltipBuilder tooltip) {
        if (nodeSheet.isVisible()) {
            nodeSheet.getTooltip(tooltip);
            return;
        }
        if (mode != Mode.TOOLS && getMouseY() > getHeight() - 22 && !notices.isEmpty()) notices.forEach(tooltip::accept);
        else super.getTooltip(tooltip);
    }
}
