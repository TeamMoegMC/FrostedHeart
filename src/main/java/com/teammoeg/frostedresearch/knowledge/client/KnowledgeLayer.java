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
import com.teammoeg.frostedresearch.recipe.InspireRecipe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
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
    private final ResearchDossierPage dossierPage;
    private final FieldTrialPage fieldTrials = new FieldTrialPage(this::rebuild);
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
    private boolean chooseOpeningPage;
    private Runnable creativePreviewBack;
    private final Map<String, String> selectedRuns = new HashMap<>();
    private int hintIndex = -1, candidateIndex;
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
    private JournalButton learn, remove, combine, retrieve, takeApart, ponder;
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

    public KnowledgeLayer(UIElement parent, DrawDeskContainer menu, Runnable back, Runnable surfaceChanged) {
        super(parent);
        this.menu = menu;
        this.back = back;
        this.surfaceChanged = surfaceChanged;
        setTheme(INSTANCE);
        setScissorEnabled(false);
        list = new JournalList(this, this::rowClicked);
        reading = new JournalText(this);
        dossierPage = new ResearchDossierPage(this);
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

    /** An individual reading does not invalidate the archive, graph, selection or unsaved notes. */
    void refreshFieldTrials() {
        if (page == Page.RESEARCH && mode == Mode.READ && focusedProject != null) rebuild();
    }

    private void rebuild() {
        boolean showTray = page == Page.ARCHIVE && mode != Mode.TOOLS && !readOnly();
        layout = KnowledgeLayout.of(getWidth(), getHeight(), showTray);
        refresh();
    }

    @Override
    public void addUIElements() {
        learn = remove = combine = retrieve = takeApart = ponder = null;
        if (mode == Mode.TOOLS) {
            buildTools();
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
            case OBSERVATION -> KIND_OBSERVATION;
            case IDEA -> KIND_IDEA;
            case RESULT -> KIND_RESULT;
        };
    }

    private static int pageRibbon(Page p) {
        return switch (p) {
            case INBOX -> CRIMSON;
            case ARCHIVE -> ACCENT;
            case RELATIONS -> SLATE;
            case HINTS -> AMBER;
            case RESEARCH -> KIND_PROJECT;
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
        int toolsW = wide ? iconButtonWidth("tools", 60) : 46;
        // Only creative players can open the list of every study.
        int catalogueW = !readOnly() && Minecraft.getInstance().player.isCreative() ? wide ? iconButtonWidth("catalogue", 66) : 46 : 0;
        int rightButtonsW = readOnly() ? 48 : catalogueW > 0 ? catalogueW + 4 + toolsW : toolsW;
        int toolsX = rightEdge - rightButtonsW;
        int desiredEnergyW = getWidth() >= 580 ? 112 : getWidth() >= 500 ? 94 : getWidth() >= 420 ? 74 : getWidth() >= 340 ? 54 : 0;
        int energyReserve = desiredEnergyW > 0 ? desiredEnergyW + 8 : 0;
        int tabAreaW = Math.max(150, getWidth() - 24 - rightButtonsW - energyReserve - 6);
        int tabGap = 2;
        int tabW = Math.min(wide ? 68 : 46, (tabAreaW - tabGap * 4) / 5);
        // A tab with a long word may widen into the free room and into the longer half of the energy meter.
        int spare = tabAreaW - tabW * 5 - tabGap * 4 + Math.max(0, desiredEnergyW - 74);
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
            int wider = Math.min(spare, Math.max(0, tab.fullWidth() - tabW));
            tab.setWidth(tabW + wider);
            spare -= wider;
            tx += tabW + wider + tabGap;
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
            if (catalogueW > 0) button(rightEdge - catalogueW, 2, catalogueW, 17, t("catalogue"), true, () -> {
                if (getParent() instanceof DrawDeskScreen desk) desk.showCatalogue();
            }).style(JournalButton.Style.PAPER).icon(wide ? JournalIcons.EMBLEM_DESK : null, 10);
            button(toolsX, 2, toolsW, 17, t("tools"), true, this::openTools)
                    .style(JournalButton.Style.PAPER)
                    .icon(wide ? JournalIcons.EMBLEM_TOOLS : null, 10);
        } else {
            button(toolsX, 2, 48, 17, t("close"), true, back)
                    .style(JournalButton.Style.PAPER);
        }
    }

    /** The width a header button with a small icon needs for its word, at least {@code least}. */
    private int iconButtonWidth(String label, int least) {
        return Math.max(least, getFont().width(t(label)) + 21);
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
                    KnowledgePresentation.linkDifficulty(candidates.get(candidateIndex).getInt("missing"), candidates.get(candidateIndex).getInt("numbers"))));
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
            buildResearchPage(x, top, w, bottom);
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
     * 研究列表右边的研究页：可能的成果、概述、前置与各个步骤排成一页，可以滚动，下面是开始、推进、完成与放弃按钮。
     * The research page beside the research list: possible results, overview, prerequisites and steps on one scrolling
     * page, with the start, advance, complete and abandon buttons below it.
     */
    private void buildResearchPage(int x, int top, int w, int bottom) {
        var project = researchProject(focusedProject);
        if (project == null) {
            reading.setPosAndSize(x, top + 36, w, Math.max(28, bottom - top - 40));
            reading.text(List.of(t(researchProjects().isEmpty() ? "research.empty" : "research.choose")));
            return;
        }
        int pageTop = top + 34;
        if (creativePreviewBack == null && project.startStatus().equals("LEGACY_COMPLETED")) {
            reading.setPosAndSize(x, pageTop, w, Math.max(24, bottom - pageTop - 26));
            reading.text(List.of(
                    Component.translatable("knowledge.frostedresearch.research.legacy_completed"),
                    Component.translatable("knowledge.frostedresearch.research.legacy_completed_explain")));
            addResearchRewardButton(project.id(), x, w, bottom);
            return;
        }
        var run = selectedRun(project.id());
        if (mode == Mode.ABANDON && run != null) {
            reading.setPosAndSize(x, pageTop, w, Math.max(24, bottom - pageTop - 26));
            reading.text(List.of(t("research.abandon.question"), t("research.abandon.explain")));
            int half = (w - 6) / 2;
            button(x, bottom - 20, half, 19, t("research.abandon.confirm"), false, () -> {
                send(Action.ABANDON_RESEARCH, List.of(), run.id(), "", "");
                mode = Mode.READ;
                rebuild();
            }).danger();
            button(x + half + 6, bottom - 20, w - half - 6, 19, t("cancel"), true, () -> {
                mode = Mode.READ;
                rebuild();
            });
            return;
        }
        reading.setVisible(false);
        // Several open runs of one project switch above the page.
        var choices = data.openRuns(project.id());
        if (run != null && choices.size() > 1) {
            int index = choices.indexOf(run);
            button(x, pageTop, 18, 16, Component.literal("‹"), true, () -> {
                selectedRuns.put(project.id(), choices.get(Math.floorMod(index - 1, choices.size())).id());
                rebuild();
            });
            button(x + 20, pageTop, Math.max(20, w - 40), 16, KnowledgeJournalData.runLabel(run), true, () -> {
            }).setEnabled(false);
            button(x + w - 18, pageTop, 18, 16, Component.literal("›"), true, () -> {
                selectedRuns.put(project.id(), choices.get((index + 1) % choices.size()).id());
                rebuild();
            });
            pageTop += 20;
        }
        var displayed = creativePreviewBack != null ? null
                : run != null ? run
                : data.runs.stream().filter(r -> r.project().equals(project.id()) && r.status().equals("completed"))
                .reduce((a, b) -> b).orElse(null);
        fillResearchPage(project, run, displayed);
        dossierPage.setPosAndSize(x, pageTop, w, Math.max(24, bottom - pageTop - 24));
        add(dossierPage);
        lifecycleButtons(project, run, x, w, bottom);
    }

    /** Start, or advance / complete and abandon; in a creative preview the way back to the catalogue. */
    private void lifecycleButtons(KnowledgeJournalData.Project project, @Nullable KnowledgeJournalData.Run run, int x, int w, int bottom) {
        if (creativePreviewBack != null) {
            button(x, bottom - 20, w, 19, Component.literal("‹ ").append(t("research.catalogue")), true, this::closeCreativePreview);
            return;
        }
        if (readOnly()) return;
        if (run == null) {
            if (addResearchRewardButton(project.id(), x, w, bottom)) return;
            boolean startable = project.startStatus().equals("LEARNABLE") && (project.staged() || !project.requirements().isEmpty());
            if (!startable && (project.completed() || project.startStatus().equals("ALREADY_OWNED"))) return;
            button(x, bottom - 20, w, 19, t("research.start"), false,
                    () -> send(Action.START_RESEARCH, List.of(), project.id(), "", ""))
                    .tooltip(startable ? t("research.start") : researchState(project)).setEnabled(startable);
            return;
        }
        boolean staged = !run.stage().id().isBlank();
        boolean canFinish = run.readyToProceed();
        int abandonW = Math.min(54, w / 3);
        int completeW = w - abandonW - 4;
        button(x, bottom - 20, completeW, 19,
                t(staged && !run.stage().last() ? "research.advance_stage" : "research.complete"), false,
                () -> {
                    if (staged && !run.stage().last())
                        send(Action.ADVANCE_STAGE, List.of(), run.id(), "", "", run.stage().id());
                    else send(Action.COMPLETE_RESEARCH, List.of(), run.id(), "", "");
                }).setEnabled(canFinish);
        button(x + completeW + 4, bottom - 20, abandonW, 19, t("research.abandon"), true, () -> {
            mode = Mode.ABANDON;
            rebuild();
        });
    }

    /** Possible results, the overview, prerequisites, then every step. */
    private void fillResearchPage(KnowledgeJournalData.Project project, @Nullable KnowledgeJournalData.Run run,
                                  @Nullable KnowledgeJournalData.Run displayed) {
        var page = dossierPage;
        // A completed board can advance the same run while the journal is hidden.
        page.begin(project.id() + "/" + (run != null ? run.id() + "/" + run.stage().id() + "/" + fieldTrials.question(run)
                : displayed != null ? displayed.id() : ""));
        long standby = data.runs.stream().filter(r -> r.project().equals(project.id()) && r.status().equals("standby")).count();
        if (standby > 0) page.paragraph(t("research.standby", standby), MUTED);
        if (!project.outcomes().isEmpty()) {
            page.heading(t("research.outcomes"), JournalIcons.EMBLEM_RESULT);
            page.outcomes(project.outcomes());
        }
        page.paragraph(project.body().getString().isBlank() ? researchState(project) : project.body(), INK);
        prerequisiteBlocks(page, project, run);
        stepBlocks(page, project, run, displayed);
    }

    /** Every prerequisite as an icon, met or not; hovering one names it. */
    private void prerequisiteBlocks(ResearchDossierPage page, KnowledgeJournalData.Project project, @Nullable KnowledgeJournalData.Run run) {
        page.gap(3);
        page.heading(t("research.prerequisites"), JournalIcons.EMBLEM_LOCKED);
        var rows = project.accessConditions();
        if (rows.isEmpty()) {
            page.line(t("research.access_none"), null, MUTED);
            return;
        }
        List<ResearchDossierPage.Prereq> cells = new ArrayList<>();
        for (var row : rows) {
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(row.hidden() ? t("research.unknown_knowledge") : row.required() ? row.title() : row.title().copy().append(t("research.reference")));
            tooltip.add(t(row.met() ? "research.prerequisite.met" : "research.prerequisite.unmet").copy().withStyle(style -> style.withColor(0xA89A80)));
            if (!row.hidden()) tooltip.addAll(KnowledgeIcons.wrap(getFont(), row.hint(), 200));
            if (!row.met() && !row.inboxKeys().isEmpty()) tooltip.add(t("research.inbox_available"));
            cells.add(new ResearchDossierPage.Prereq(row.glyph(), row.met(), row.hidden(), !row.required(), tooltip));
        }
        page.prereqs(cells);
        for (var group : project.groups())
            if (group.hidden() && !group.hint().getString().isBlank()) page.paragraph(group.hint(), MUTED);
        var inboxKey = rows.stream().filter(row -> !row.met()).flatMap(row -> row.inboxKeys().stream()).findFirst();
        if (inboxKey.isPresent() && run == null && !readOnly() && creativePreviewBack == null)
            page.buttons(List.of(new ResearchDossierPage.Button(t("research.inbox_available"), JournalIcons.EMBLEM_OBSERVATION, false, true,
                    List.of(), () -> {
                switchPage(Page.INBOX);
                focused = inboxKey.get();
                rebuild();
            })));
    }

    /**
     * Each step in order. A done step keeps what it held; the step being worked on lists its tasks with progress and
     * buttons; the steps after it show only their number, as a notebook has no entry for work not yet begun.
     */
    private void stepBlocks(ResearchDossierPage page, KnowledgeJournalData.Project project, @Nullable KnowledgeJournalData.Run run,
                            @Nullable KnowledgeJournalData.Run displayed) {
        var stages = displayed != null && !displayed.stage().stages().isEmpty() ? displayed.stage().stages() : project.stagePlan();
        page.gap(3);
        page.heading(t("research.stages"), JournalIcons.EMBLEM_RESEARCH);
        if (stages.isEmpty()) {
            var requirements = run != null ? run.journalRequirements() : project.requirements();
            String status = run != null ? "current" : project.completed() ? "done" : "upcoming";
            page.step(1, t("research.tasks"), status, run != null ? done(requirements) : Component.empty());
            if (requirements.isEmpty()) page.paragraph(t(project.completed() ? "research.state.completed" : "research.no_steps"), MUTED, 14);
            else taskBlocks(page, run, requirements, run != null);
            return;
        }
        boolean hidden = false;
        boolean current = false;
        for (int i = 0; i < stages.size(); i++) {
            var stage = stages.get(i);
            if (hidden) {
                page.step(i + 1, Component.empty(), "hidden", Component.empty());
                continue;
            }
            if (stage.done()) {
                page.step(i + 1, stage.title(), "done", Component.empty());
                page.paragraph(stage.objective(), INK, 14);
                page.paragraph(stage.method(), MUTED, 14);
                if (!stage.requirements().isEmpty()) taskBlocks(page, null, stage.requirements(), false);
                else if (!stage.records().isEmpty())
                    page.items(t("research.step.records"), stage.records().stream().map(KnowledgeJournalData.RecordView::icon).toList(), 14);
                if (displayed != null) fieldTrials.completed(page, displayed, stage.requirements());
                if (!stage.conclusion().getString().isBlank()) page.paragraph(stage.conclusion(), PINE, 14);
                page.gap(3);
            } else if (stage.status().equals("skipped")) {
                page.step(i + 1, stage.title(), "skipped", t("research.step.skipped"));
            } else if (run != null && stage.current()) {
                current = true;
                currentStep(page, run, i + 1);
                hidden = true;
            } else {
                page.step(i + 1, stage.title(), "upcoming", Component.empty());
                if (run == null && displayed == null) {
                    var preview = project.requirements();
                    if (preview.isEmpty()) page.paragraph(t("research.stage_after_start"), MUTED, 14);
                    else taskBlocks(page, null, preview, false);
                }
                hidden = true;
            }
        }
        // Without a matching stage entry (its definition is gone) the run's tasks still show.
        if (run != null && !current) currentStep(page, run, stages.size() + 1);
    }

    private void currentStep(ResearchDossierPage page, KnowledgeJournalData.Run run, int number) {
        var stage = run.stage();
        var requirements = run.journalRequirements();
        var progress = done(requirements);
        if (requirements.size() == 1 && requirements.get(0).setup() != null && requirements.get(0).setup().fieldTrial())
            progress = FieldTrialPage.text("tests", Math.max(0, fieldTrials.question(run) - 1));
        page.step(number, stage.title().getString().isBlank() ? t("research.tasks") : stage.title(), "current", progress);
        page.paragraph(stage.objective(), INK, 14);
        if (stage.waitingForResearch()) {
            page.paragraph(stage.waitInstruction(), GOLD, 14);
            page.gap(3);
            return;
        }
        page.paragraph(stage.method(), MUTED, 14);
        if (!stage.available()) page.paragraph(t("research.stage_unavailable"), CRIMSON, 14);
        var level = Minecraft.getInstance().level;
        if (level != null && !stage.recipes().isEmpty()) {
            List<ItemStack> outputs = new ArrayList<>();
            for (String recipe : stage.recipes()) {
                var id = ResourceLocation.tryParse(recipe);
                if (id != null) level.getRecipeManager().byKey(id).map(r -> r.getResultItem(level.registryAccess()))
                        .filter(stack -> !stack.isEmpty()).ifPresent(outputs::add);
            }
            page.items(t("research.stage.recipes"), outputs, 14);
        }
        var structures = stage.multiblocks().stream().map(ResourceLocation::tryParse).filter(Objects::nonNull)
                .map(MultiblockHandler::getByUniqueName).filter(Objects::nonNull).map(MultiblockHandler.IMultiblock::getDisplayName).toList();
        if (!structures.isEmpty())
            page.paragraph(t("research.stage.multiblocks", ComponentUtils.formatList(structures, t("research.stage.multiblocks.and"))), PINE, 14);
        taskBlocks(page, run, run.requirements(), true);
        if (run.requirements().isEmpty() && stage.available() && stage.ready()) page.paragraph(t("research.stage_ready"), PINE, 14);
        page.gap(3);
    }

    /** How many of these tasks are done, such as 「1/3」. */
    private static Component done(List<KnowledgeJournalData.Requirement> requirements) {
        if (requirements.isEmpty()) return Component.empty();
        long done = requirements.stream().filter(KnowledgeJournalData.Requirement::satisfied).count();
        return Component.literal(done + "/" + requirements.size());
    }

    /**
     * Each task as a checklist line with its method and details; on the step being worked on, its progress and buttons.
     */
    private void taskBlocks(ResearchDossierPage page, @Nullable KnowledgeJournalData.Run run, List<KnowledgeJournalData.Requirement> requirements,
                            boolean active) {
        for (var requirement : requirements) {
            if (active && run != null && fieldTrials.append(page, run, requirement, !readOnly() && creativePreviewBack == null))
                continue;
            boolean shownProgress = run != null || requirement.satisfied();
            page.task(new ResearchDossierPage.Task(requirementTitle(requirement), shownProgress ? requirementProgress(requirement) : Component.empty(),
                    requirementEmblem(requirement), requirement.satisfied()));
            page.paragraph(requirement.method(), MUTED, 17);
            if (requirement.evidence()) evidenceBlocks(page, requirement);
            if (active && run != null) {
                taskDetails(page, requirement, run);
                var post = data.deskPosts.stream().filter(p -> p.run().equals(run.id()) && p.task().equals(requirement.id()))
                        .findFirst().orElse(null);
                if (!requirement.satisfied() && post != null) deskWorkNote(page, post);
                if (!requirement.satisfied() && !readOnly() && creativePreviewBack == null)
                    page.buttons(requirementButtons(requirement, run, post));
            } else if (run == null && !requirement.satisfied() && requirement.labor() != null) {
                page.paragraph(t("research.labor.has_collaboration"), MUTED, 17);
            }
            page.gap(2);
        }
    }

    /** The paid card win and any separate daily labor remain distinct from the live institute assignment. */
    private void deskWorkNote(ResearchDossierPage page, KnowledgeJournalData.DeskPost post) {
        var where = post.pos().getX() + ", " + post.pos().getY() + ", " + post.pos().getZ();
        page.line(t("research.desk.at", where), JournalIcons.EMBLEM_INSTITUTE, INK);
        var status = post.reason().isEmpty() ? t("research.desk.workers", post.working(), post.count())
                : Component.translatable("gui.frostedresearch.experiment.reason." + post.reason());
        page.workProgress(() -> {
            var world = Minecraft.getInstance().level;
            return post.progressAt(world == null ? post.syncTime() : world.getGameTime()) / (double) post.duration();
        }, status, PINE);
    }

    /** The progress of a task being worked on: bars for games, experiments and the institute's work. */
    private void taskDetails(ResearchDossierPage page, KnowledgeJournalData.Requirement r, KnowledgeJournalData.Run run) {
        if (r.type().equals("minigame")) {
            // 研究自己写了做法，就不再重复小游戏的通用说明。 The study's own words stand in for the game's general line.
            boolean told = !run.stage().method().getString().isBlank() || !r.method().getString().isBlank();
            if (!r.satisfied() && !told) page.paragraph(t(minigameKey(r) + "_explain"), MUTED, 17);
            return;
        }
        if (r.sample()) {
            if (!r.satisfied()) page.paragraph(t("research.sample.explain"), MUTED, 17);
            return;
        }
        if (r.evidence() || r.type().equals("observation")) return;
        if (r.experiment() && r.count() > 0) {
            long time = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
            var tables = data.tablesFor(run.id(), r.id());
            float running = tables.stream().filter(table -> table.status().equals("RUNNING") || table.status().equals("PAUSED"))
                    .map(table -> table.progressAt(time) / (float) Math.max(1, table.duration())).max(Float::compare).orElse(0f);
            page.progress(r.count(), Math.min(1f, (r.done() + (r.satisfied() ? 0 : running)) / (float) r.count()),
                    t("research.experiment.progress", r.done(), r.count()), ACCENT);
            if (!r.satisfied()) page.paragraph(experimentState(r, tables, time), MUTED, 17);
        } else if (r.count() > 0) {
            page.progress(r.count(), Math.min(1f, r.done() / (float) r.count()), t("research.calculation.progress", r.done(), r.count()), ACCENT);
            if (r.playerRemaining() > 0) page.paragraph(t("research.calculation.explain", r.level()), MUTED, 17);
        }
        if (r.labor() != null) laborNote(page, r, run);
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
     * every day, and how the last day went.
     */
    private void laborNote(ResearchDossierPage page, KnowledgeJournalData.Requirement r, KnowledgeJournalData.Run run) {
        var labor = r.labor();
        double share = labor.share();
        double done = labor.required() ? Math.min(labor.done(), share)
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
        if (fraction < 0.999f) page.line(lastLaborDay(run, r), null, MUTED);
        page.endNote();
    }

    /** How the institute's last day went for this task. */
    private Component lastLaborDay(KnowledgeJournalData.Run run, KnowledgeJournalData.Requirement r) {
        var day = data.laborDay;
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
    private void evidenceBlocks(ResearchDossierPage page, KnowledgeJournalData.Requirement requirement) {
        if (requirement.slotViews().isEmpty()) {
            if (!requirement.satisfied()) return;
            page.paragraph(t("research.evidence.used"), MUTED, 17);
            requirement.bound().forEach(key -> page.paragraph(data.title(key), MUTED, 24));
            return;
        }
        for (int i = 0; i < requirement.slotViews().size(); i++) {
            var view = requirement.slotViews().get(i);
            if (view.filled()) {
                page.slot(i, view, Component.empty(), INK, recordTooltip(view.record()));
                continue;
            }
            Component reason = slotReason(view);
            List<Component> tooltip = new ArrayList<>(KnowledgeIcons.wrap(getFont(), reason, 200));
            if (view.candidate() != null) {
                tooltip.add(Component.empty());
                tooltip.addAll(recordTooltip(view.candidate()));
            }
            page.slot(i, view, reason, view.reason().equals("none") ? MUTED : AMBER, tooltip);
        }
    }

    /** A record's name and what it noted, from the archive when the record is still there. */
    private List<Component> recordTooltip(KnowledgeJournalData.RecordView record) {
        List<Component> lines = new ArrayList<>();
        lines.add(record.title());
        var entry = data.entry(record.key());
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

    /** The buttons a task offers on the step being worked on. */
    private List<ResearchDossierPage.Button> requirementButtons(KnowledgeJournalData.Requirement requirement, KnowledgeJournalData.Run run,
                                                                 @Nullable KnowledgeJournalData.DeskPost post) {
        if (requirement.type().equals("observation")) return List.of();
        var withdraw = post == null ? null : new ResearchDossierPage.Button(
                Component.translatable("gui.frostedresearch.auto.town_cancel"), null, false, true,
                List.of(Component.translatable("gui.frostedresearch.auto.cancel_warning")),
                () -> send(Action.AUTO_TOWN_CANCEL, List.of(), run.id(), "", "", requirement.id()));
        if (requirement.type().equals("minigame")) {
            boolean foldline = isFoldline(requirement);
            var label = t(minigameKey(requirement) + "_start");
            var open = new ResearchDossierPage.Button(label, JournalIcons.EMBLEM_DESK, true, true, List.of(), () -> {
                if (getParent() instanceof DrawDeskScreen desk) {
                    var project = researchProject(run.project());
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
                    () -> send(Action.SUBMIT_SAMPLE, List.of(), run.id(), "", "", requirement.id())));
        // The institute's note and the experiment table show the rest; nothing to press here.
        if (requirement.labor() != null && requirement.playerRemaining() == 0) return List.of();
        if (requirement.experiment()) {
            // Cheat mode only: a started run of this experiment can skip its wait.
            var player = Minecraft.getInstance().player;
            boolean started = data.tablesFor(run.id(), requirement.id()).stream()
                    .anyMatch(table -> table.status().equals("RUNNING") || table.status().equals("PAUSED"));
            if (player == null || !player.hasPermissions(2) || !started) return List.of();
            return List.of(new ResearchDossierPage.Button(t("research.experiment.skip"), JournalIcons.EMBLEM_EXPERIMENT, false, true,
                    List.of(t("research.experiment.skip.explain")),
                    () -> send(Action.SKIP_EXPERIMENT, List.of(), run.id(), "", "", requirement.id())));
        }
        if (requirement.evidence())
            return List.of(new ResearchDossierPage.Button(t("research.evidence.submit"), JournalIcons.EMBLEM_OBSERVATION, true, requirement.ready(),
                    List.of(t(requirement.ready() ? "research.evidence.ready" : "research.evidence.not_ready")),
                    () -> send(Action.SUBMIT_EVIDENCE, List.of(), run.id(), "", "", requirement.id())));
        if (withdraw != null) {
            if (!calculating(run, requirement)) return List.of(withdraw);
            return List.of(new ResearchDossierPage.Button(t("research.desk.view"), null, true, true, List.of(), back), withdraw);
        }
        if (calculating(run, requirement))
            return List.of(new ResearchDossierPage.Button(t("research.calculation.continue"), null, true, true, List.of(), back),
                    new ResearchDossierPage.Button(t("research.calculation.stop"), null, false, true, List.of(),
                            () -> send(Action.STOP_CALCULATION, List.of(), run.id(), "", "", requirement.id())));
        boolean reserved = menu != null && menu.getBlock().isTownCalculating();
        return List.of(new ResearchDossierPage.Button(t("research.calculation.start"), JournalIcons.EMBLEM_DESK, true, !reserved,
                List.of(reserved ? t("research.desk.reserved") : t("research.calculation.explain", requirement.level())),
                () -> send(Action.CALCULATE, List.of(), run.id(), "", "", requirement.id())));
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
        if (isFoldline(r) && r.level() == com.teammoeg.frostedresearch.knowledge.game.FoldlineGame.HEAT) return "research.heat";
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
        // Whole days only: the bar on the page shows how far into the next day the institute is.
        int whole = (int) Math.floor(Math.min(labor.done(), labor.share()) / Math.max(1, labor.workers()) + 1e-6);
        Component institute = t("research.labor.days", Math.min(whole, labor.days()), labor.days());
        return r.count() == 0 ? institute : t("research.labor.with", own, institute);
    }

    private static Component education(int level) {
        return Component.translatable("gui.frostedheart.town_manager.education_level." + level);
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
        if (run != null) {
            if (run.readyToProceed())
                return t(!run.stage().id().isBlank() && !run.stage().last() ? "research.state.advance" : "research.state.completable");
            if (run.requirements().isEmpty()) return t("research.stage_unavailable");
            return t("research.state.open", run.requirements().stream().filter(KnowledgeJournalData.Requirement::satisfied).count(), run.requirements().size());
        }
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
            return run.readyToProceed() ? PINE : ACCENT;
        }
        if (project.startStatus().equals("LEARNABLE") && (project.staged() || !project.requirements().isEmpty()))
            return PINE;
        return CRIMSON;
    }

    /** Opens the research page with a project chosen. */
    void openResearch(String project) {
        switchPage(Page.RESEARCH);
        focusedProject = project;
        rowsDirty = true;
        rebuild();
    }

    /** Opens an inspection-only project page without changing discoveries, runs or recipe access. */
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
        takeApart = button(x + 6, 66, w - 12, 19, t("tools.take_apart"), false, () -> send(Action.TAKE_APART, List.of(), "", "", ""))
                .icon(JournalIcons.EMBLEM_TOOLS, 11)
                .tooltip(t("tools.take_apart.help"));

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
                                false, values.size() > 1 ? 1 : 0, accent, -1f, entry.glyph()));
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
                        ItemStack.EMPTY, JournalIcons.EMBLEM_RESEARCH, false, 0, researchAccent(project), progress, project.glyph()));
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
            focusedProject = project;
            mode = Mode.READ;
        }
        rebuild();
    }

    private void switchPage(Page next) {
        chooseOpeningPage = false;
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

    /** Leaves a creative preview for the catalogue it was opened from. */
    private void closeCreativePreview() {
        if (creativePreviewBack == null) return;
        var returnToArchive = creativePreviewBack;
        creativePreviewBack = null;
        focusedProject = null;
        returnToArchive.run();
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
        if (creativePreviewBack != null) {
            closeCreativePreview();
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
        // Old machinery can also be taken apart; the second button then shares the row.
        boolean scrap = InspireRecipe.find(input).isPresent();
        int row = getWidth() - 184, half = (row - 4) / 2;
        retrieve.setWidth(scrap ? half : row);
        takeApart.setPosAndSize(retrieve.getX() + row - half, retrieve.getY(), half, retrieve.getHeight());
        takeApart.setVisible(scrap);
        takeApart.setEnabled(scrap);
    }

    private void refreshInspectedPresence() {
        inspectedPresent = inspectedKey != null && data.inbox.stream().anyMatch(e -> e.key().equals(inspectedKey));
    }

    public void batchProgress() {
        notice = t("batch.progress", KnowledgeWorkbenchBatch.completed(), KnowledgeWorkbenchBatch.total());
        noticeTicks = 100;
    }

    public void receiveReply(CompoundTag payload) {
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
        boolean atTools = retrieval || payload.getString("action").equals("TAKE_APART");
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
                    ? feedback.get(0) : payload.contains("hint")
                    ? t("tools.took_apart_hint", Component.Serializer.fromJson(payload.getString("hint")))
                    : message(payload.getString("message"));
            if (atTools) {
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

    /** The desk's last calculation is solved; the page it was started from opens again and says so. */
    public void calculationSolved() {
        notice = t("research.msg.calculation_solved");
        noticeTicks = 100;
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
            case "take_apart.done" -> "tools.took_apart";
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
            case "research.desk_reserved" -> "research.desk.reserved";
            case "research.stage_advanced" -> "research.stage_advanced";
            case "research.completed" -> "research.msg.completed";
            case "research.unmet" -> "research.msg.unmet";
            case "research.abandoned" -> "research.msg.abandoned";
            case "research.experiment.skipped" -> "research.experiment.skipped";
            default -> "status.unchanged";
        });
    }

    @Override
    public void alignWidgets() {
    }

    @Override
    public void tick() {
        if (creativePreviewBack != null && (Minecraft.getInstance().player == null || !Minecraft.getInstance().player.isCreative())) {
            closeCreativePreview();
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
            KnowledgeIcons.mounted(g, rx, ry + 1, 24, project.glyph(), false);
            Component state = creativePreviewBack != null
                    ? Component.translatable("gui.frostedresearch.archive.new_projects.preview") : researchState(project);
            int accent = creativePreviewBack != null ? GOLD : researchAccent(project);
            int stampW = JournalDraw.stamp(g, getFont(), state, rx + rw - 2, ry + 4, accent, -3.5f);
            g.drawString(getFont(), JournalDraw.clip(getFont(), project.title(), Math.max(24, rw - 32 - stampW)),
                    rx + 29, ry + 3, INK, false);
            var run = selectedRun(project.id());
            Component sub = run != null && !run.stage().id().isBlank() ? run.stage().title() : t("page.research");
            g.drawString(getFont(), JournalDraw.clip(getFont(), sub, Math.max(24, rw - 32 - stampW)),
                    rx + 29, ry + 15, MUTED, false);
            JournalDraw.brassRule(g, rx, ry + 29, rw);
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

        KnowledgeIcons.mounted(g, rx, ry + 1, 24, entry.glyph(), false);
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

    private void drawToolsBackground(GuiGraphics g, int x, int y, int w, int h) {
        // Outer leather-and-brass cover framing both the left wooden inventory and right parchment work sheet
        JournalIcons.COVER.draw(g, x, y, w, h);
        // Right parchment folio page
        JournalIcons.PAGE.draw(g, x + 144, y + 6, Math.max(40, w - 150), h - 12);
        // Left wooden desk inventory aligned cleanly with DrawDeskContainer slots
        DESK_INVENTORY.draw(g, x, y, 140, 203);
        DrawDeskIcons.BARE_WOOD.draw(g, x + 113, y + 110, 18, 17);  // over the painted examine button
        g.drawString(getFont(), t("tools.current_note"), x + 21, y + 20, MUTED, false);
        var opened = data.entry(focused);
        if (opened != null) {
            KnowledgeIcons.mounted(g, x + 22, y + 36, 20, opened.glyph(), false);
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
