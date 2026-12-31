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

import com.teammoeg.frostedresearch.knowledge.IdeaAcquisitionService;
import com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeIcons;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Stream;

import static com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t;

/**
 * 脉络图的内容。以想法为核心：一个想法是一块，左边是它从哪里来，下面挂着它引出的研究，研究往下分出成果。节点是想法、成果和观察，研究、
 * 联络和触发是它们之间的线。
 * <ul>
 *   <li>平时画队伍学会的想法和它们真正的来源，还没得到的成果画出轮廓；没有当过来源的观察不出现，没学会的想法也不提示。</li>
 *   <li>编辑模式画定义里的全部想法、成果、研究和它们之间所有可能的联系，不看队伍实际怎么得到的。</li>
 * </ul>
 * What the relations graph shows. Ideas are its core: each is a block with what it came from at its left, and below it
 * the studies it opens, which branch into their results. Ideas, results and observations are the nodes; studies, links
 * and triggers are the lines between them.
 * <p>
 * Normally these are the ideas the team has with what really led to them, and results still to come as outlines;
 * observations that led nowhere are left out, and nothing hints at an idea not yet had. The edit mode draws every idea,
 * result and study that is defined with every connection the definitions allow, whatever the team did.
 */
public final class KnowledgeGraphModel {
    /** The last two only stand beside ideas: something that happened, and a mark where nothing on record led to it. */
    public enum Kind {OBSERVATION, IDEA, RESULT, PROJECT, EVENT, GIVEN}

    /** What a line says: put together from these, brought about by this, studied, or simply come by. */
    public enum Tie {LINK, TRIGGER, RESEARCH, GIVEN}

    /**
     * Something on the graph.
     *
     * @param id      the same wherever one thing is drawn, so that every copy lights up together
     * @param glyphs  its icon; an event that can be several things turns through theirs
     * @param owned   false for what the team does not have: a result still to come or, in the edit mode, any definition
     * @param about   what it is, such as an idea or a design, and how it stands
     * @param notes   what else to say when the mouse rests on it
     * @param opens   the knowledge whose page a click shows, or null when it leads to {@code project}'s page
     */
    public record Node(String id, Kind kind, Component title, List<KnowledgeIcon> glyphs, boolean owned, Component about,
                       List<Component> notes, @Nullable KnowledgeKey opens, String project) {
    }

    /** A place where a node is drawn; {@code text} is what stands there, empty on the small squares beside an idea. */
    public record Card(Node node, Component text, int x, int y, int width, int height) {
        public boolean small() {
            return width == SMALL;
        }

        public int centerX() {
            return x + width / 2;
        }

        public int centerY() {
            return y + height / 2;
        }
    }

    /**
     * A line from one node to another through {@code points}, given as x, y pairs.
     *
     * @param faint whether it leads to or out of a study that is not finished
     */
    public record Wire(String from, String to, Tie tie, boolean faint, int[] points) {
    }

    /**
     * Where the materials of one link, or the conditions of one trigger, come together, with the short way from there on.
     *
     * @param from the nodes that meet here
     */
    public record Joint(List<String> from, String to, Tie tie, boolean faint, int[] points) {
    }

    /** Sizes on the canvas; at zoom 1 they are pixels. */
    public static final int SMALL = 18;
    private static final int IDEA_WIDTH = 152, IDEA_HEIGHT = 26;
    /** A study hangs {@code TRUNK} right of the idea's edge, and its results {@code INDENT}. */
    private static final int TRUNK = 9, INDENT = 18;
    private static final int LABEL_HEIGHT = 14, RESULT_HEIGHT = 20, GAP = 3;
    /** How far below an idea's top the first result begins; between them stands only the name of the study. */
    public static final int FIRST_RESULT = IDEA_HEIGHT + GAP + LABEL_HEIGHT;
    /** Rows of what leads to an idea: small squares take more height than lines passing by. */
    private static final int SQUARE_ROW = 20, LINE_ROW = 13;
    /** How far left of an idea its small squares end and its sources meet. */
    private static final int SQUARES = 24, MEET = 14;

    /** Every node where it is drawn; a node's main place comes before its small squares. */
    public final List<Card> cards = new ArrayList<>();
    public final List<Wire> wires = new ArrayList<>();
    public final List<Joint> joints = new ArrayList<>();
    public final int width, height;
    /** Where to look first: at the study in progress, else at the newest idea; null on an empty graph. */
    @Nullable
    public final Card focus;

    private final KnowledgeJournalData data;
    private final Function<KnowledgeJournalData.Project, Component> state;
    private final List<Block> blocks = new ArrayList<>();
    private final Map<String, List<Spot>> spots = new HashMap<>();
    private final Map<String, Set<String>> causes = new HashMap<>(), effects = new HashMap<>();

    /** One idea with all that belongs to it; without an idea, a study only results led to, or a single result. */
    private static final class Block {
        final int index;
        @Nullable
        Spot idea;
        final List<Meeting> sources = new ArrayList<>();
        final List<Study> studies = new ArrayList<>();
        int left, height;

        Block(int index) {
            this.index = index;
        }
    }

    /** A node inside a block. Lines leave from the block's right edge at {@code exit} below its top. */
    private static final class Spot {
        final Node node;
        final Block block;
        /** For a result, the study it stands below. */
        final String project;
        int top, exit;

        Spot(Node node, Block block, String project) {
            this.node = node;
            this.block = block;
            this.project = project;
        }
    }

    /** What has to come together for an idea, or what else led to a study. */
    private static final class Meeting {
        final Tie tie;
        final List<Source> sources = new ArrayList<>();
        int y;

        Meeting(Tie tie) {
            this.tie = tie;
        }
    }

    /** One of the things that come together: a line from where it stands, or a small square of its own. */
    private static final class Source {
        final Node node;
        @Nullable
        Spot from;
        int y;

        Source(Node node, @Nullable Spot from) {
            this.node = node;
            this.from = from;
        }

        int row() {
            return from == null ? SQUARE_ROW : LINE_ROW;
        }
    }

    private static final class Study {
        final Spot label;
        final Component text;
        final boolean finished;
        final Meeting openers = new Meeting(Tie.RESEARCH);
        final List<Spot> results = new ArrayList<>();

        Study(Spot label, Component text, boolean finished) {
            this.label = label;
            this.text = text;
            this.finished = finished;
        }
    }

    /**
     * @param history also draws what no longer counts, such as ideas whose definition is gone
     * @param state   how a study stands, in words
     */
    public KnowledgeGraphModel(KnowledgeJournalData data, boolean history, Function<KnowledgeJournalData.Project, Component> state) {
        this.data = data;
        this.state = state;
        Map<KnowledgeKey, Block> ideas = new LinkedHashMap<>();
        for (var entry : data.catalogue) {
            if (entry.key().kind() != KnowledgeKey.Kind.IDEA || !shown(entry, history)) continue;
            Block block = block();
            block.idea = spot(knowledge(entry.key()), block, "");
            ideas.put(entry.key(), block);
        }
        var projects = data.editing ? data.creativeProjects : data.projects.stream().filter(project -> history || project.active()).toList();
        for (var project : projects) study(project, ideas);
        for (var entry : data.catalogue) {
            if (entry.key().kind() != KnowledgeKey.Kind.RESULT || !shown(entry, history) || spots.containsKey(id(entry.key()))) continue;
            Block alone = block();
            alone.idea = spot(knowledge(entry.key()), alone, "");
        }
        // Everything has its place now, so lines know where to start.
        Map<KnowledgeKey, String> givers = new HashMap<>();
        for (var relation : data.relations)
            if (relation.research() && !relation.abandoned()) relation.outputs().forEach(result -> givers.putIfAbsent(result, relation.project()));
        ideas.forEach((idea, block) -> {
            if (data.editing) defined(idea, block, givers);
            else happened(idea, block, givers);
        });
        for (var project : projects) openers(project, ideas, givers);

        cutCircles();
        blocks.forEach(KnowledgeGraphModel::measure);
        List<KnowledgeGraphLayout.Line> lines = new ArrayList<>();
        for (Block block : blocks) for (Source source : incoming(block)) lines.add(line(source, block));
        var layout = new KnowledgeGraphLayout(blocks.stream()
                .map(block -> new KnowledgeGraphLayout.Box(IDEA_WIDTH, block.height, block.left)).toList(), lines);
        width = layout.width;
        height = layout.height;
        int line = 0;
        for (Block block : blocks) {
            Map<Source, int[]> routes = new HashMap<>();
            for (Source source : incoming(block)) routes.put(source, layout.routes.get(line++));
            draw(block, layout.x[block.index], layout.y[block.index], routes);
        }
        // A click or a search finds the full card first.
        cards.sort(Comparator.comparing(Card::small));
        for (Wire wire : wires) {
            effects.computeIfAbsent(wire.from, ignored -> new LinkedHashSet<>()).add(wire.to);
            causes.computeIfAbsent(wire.to, ignored -> new LinkedHashSet<>()).add(wire.from);
        }
        focus = focus();
    }

    public static String id(KnowledgeKey key) {
        return "knowledge:" + key.kind() + ":" + key.id();
    }

    public static String id(String project) {
        return "project:" + project;
    }

    /** The first place where a node is drawn, or null. */
    @Nullable
    public Card card(String id) {
        return cards.stream().filter(card -> card.node.id.equals(id)).findFirst().orElse(null);
    }

    /** All that a node came from and all that came of it. */
    public Lineage lineage(String id) {
        return new Lineage(reach(id, causes), reach(id, effects));
    }

    /** Both sets include the node itself. */
    public record Lineage(Set<String> causes, Set<String> effects) {
        public boolean contains(String id) {
            return causes.contains(id) || effects.contains(id);
        }

        /** Whether a line is part of it. */
        public boolean contains(String from, String to) {
            return causes.contains(from) && causes.contains(to) || effects.contains(from) && effects.contains(to);
        }
    }

    private static Set<String> reach(String id, Map<String, Set<String>> next) {
        Set<String> reached = new HashSet<>(Set.of(id));
        Deque<String> open = new ArrayDeque<>(reached);
        while (!open.isEmpty())
            for (String other : next.getOrDefault(open.pop(), Set.of())) if (reached.add(other)) open.add(other);
        return reached;
    }

    private boolean shown(KnowledgeJournalData.Entry entry, boolean history) {
        return data.editing || history || entry.active();
    }

    // --- what is on the graph ------------------------------------------------------------------------------------------

    /** Hangs a study below the first idea that opens it; without one it stands alone. */
    private void study(KnowledgeJournalData.Project project, Map<KnowledgeKey, Block> ideas) {
        var hosts = openedBy(project, ideas);
        Block block = hosts.isEmpty() ? block() : ideas.get(hosts.get(0));
        boolean finished = finished(project);
        // Neither done nor open to the team: not come across yet in the edit mode, or an old record.
        boolean known = finished || project.active();
        Component mark = finished ? Component.literal(" ✓") : !known ? Component.empty() : Component.literal(" · ")
                .append(t(data.openRun(project.id()) != null ? "graph.project_running" : "graph.project_available"));
        Study study = new Study(spot(new Node(id(project.id()), Kind.PROJECT, project.title(), List.of(project.glyph()), known,
                Component.empty().append(t("graph.project")).append(" · ").append(state.apply(project)), List.of(), null, project.id()), block, ""),
                project.title().copy().append(mark), finished);
        Set<String> listed = new HashSet<>();
        for (var outcome : project.outcomes())
            if (listed.add(id(outcome.key()))) study.results.add(spot(result(outcome, project.id()), block, project.id()));
        // What a run gave under an older definition is still its result.
        for (var relation : data.relations)
            if (!data.editing && relation.research() && relation.project().equals(project.id()))
                for (KnowledgeKey key : relation.outputs())
                    if (data.has(key) && listed.add(id(key))) study.results.add(spot(knowledge(key), block, project.id()));
        block.studies.add(study);
    }

    private static boolean finished(KnowledgeJournalData.Project project) {
        return project.completed() || project.startStatus().equals("ALREADY_OWNED") || project.startStatus().equals("LEGACY_COMPLETED");
    }

    /** The ideas on the graph that open a project: by definition in the edit mode, else those that really did. */
    private List<KnowledgeKey> openedBy(KnowledgeJournalData.Project project, Map<KnowledgeKey, Block> ideas) {
        if (data.editing) return ideas.keySet().stream().filter(idea -> {
            var origin = data.definitions.get(idea);
            return origin != null && origin.projects().contains(project.id());
        }).toList();
        return Stream.concat(data.relations.stream()
                .filter(relation -> relation.research() && !relation.abandoned() && relation.project().equals(project.id()))
                .flatMap(relation -> relation.inputs().stream()), data.openers.getOrDefault(project.id(), List.of()).stream()
                .map(KnowledgeJournalData.Origin.Term::key)).filter(ideas::containsKey).distinct().toList();
    }

    /** Draws what led to a study besides the idea it hangs below: other ideas, results and observations. */
    private void openers(KnowledgeJournalData.Project project, Map<KnowledgeKey, Block> ideas, Map<KnowledgeKey, String> givers) {
        Spot label = spots.get(id(project.id())).get(0);
        Study study = label.block.studies.stream().filter(other -> other.label == label).findFirst().orElseThrow();
        openedBy(project, ideas).stream().skip(1).forEach(idea -> study.openers.sources.add(source(idea, givers)));
        for (var term : data.openers.getOrDefault(project.id(), List.of()))
            if (term.key() == null || term.key().kind() != KnowledgeKey.Kind.IDEA)
                study.openers.sources.add(source(term, id(project.id()) + "/" + study.openers.sources.size(), null, project.id(), givers));
    }

    /** What really led to an idea: the materials that were linked, what it was triggered by, or else how it was come by. */
    private void happened(KnowledgeKey idea, Block block, Map<KnowledgeKey, String> givers) {
        for (var relation : data.relations) {
            if (relation.research() || !relation.outputs().contains(idea)) continue;
            Meeting link = new Meeting(Tie.LINK);
            relation.inputs().stream().distinct().forEach(key -> link.sources.add(source(key, givers)));
            if (!link.sources.isEmpty()) block.sources.add(link);
        }
        var origin = data.origins.get(idea);
        if (origin != null) triggered(idea, origin, block, givers);
        String mechanism = data.entry(idea).source();
        if (mechanism.startsWith("experiment:") || mechanism.startsWith("research:")) {
            var run = data.run(mechanism.substring(mechanism.indexOf(':') + 1).split("/", 2)[0]);
            if (run != null) reviewed(run.project(), block);
        }
        if (!block.sources.isEmpty()) return;
        Meeting unknown = new Meeting(Tie.GIVEN);
        unknown.sources.add(new Source(new Node(id(idea) + "/given", Kind.GIVEN, KnowledgePresentation.source(mechanism), List.of(), true,
                Component.empty(), List.of(), idea, ""), null));
        block.sources.add(unknown);
    }

    /** Every way the definitions let an idea arise; each link stands for itself. */
    private void defined(KnowledgeKey idea, Block block, Map<KnowledgeKey, String> givers) {
        var origin = data.definitions.get(idea);
        if (origin == null) return;
        for (var link : origin.links()) {
            Meeting meeting = new Meeting(Tie.LINK);
            for (var term : link.terms())
                meeting.sources.add(source(term, id(idea) + "/" + link.rule() + "/" + meeting.sources.size(), idea, "", givers));
            if (!meeting.sources.isEmpty()) block.sources.add(meeting);
        }
        triggered(idea, origin, block, givers);
        origin.reviews().forEach(project -> reviewed(project, block));
    }

    /**
     * What an idea's triggers wait for. Knowledge and observations stand for themselves; everything else, such as an item
     * obtained or a block used, shares one small square that lists them.
     */
    private void triggered(KnowledgeKey idea, KnowledgeJournalData.Origin origin, Block block, Map<KnowledgeKey, String> givers) {
        if (origin.triggers().isEmpty()) return;
        Meeting trigger = new Meeting(Tie.TRIGGER);
        Set<KnowledgeKey> known = new HashSet<>();
        List<KnowledgeJournalData.Origin.Trigger> events = new ArrayList<>();
        List<KnowledgeJournalData.Origin.Term> terms = new ArrayList<>(origin.required());
        for (var way : origin.triggers()) {
            boolean knowledge = !way.terms().isEmpty() && (way.event().equals(IdeaAcquisitionService.OBSERVATION_COMPLETED)
                    || way.terms().stream().allMatch(term -> term.key() != null));
            if (knowledge) terms.addAll(way.terms());
            else events.add(way);
        }
        for (var term : terms)
            if (term.key() == null || known.add(term.key()))
                trigger.sources.add(source(term, id(idea) + "/trigger/" + trigger.sources.size(), idea, "", givers));
        if (!events.isEmpty()) {
            List<Component> notes = new ArrayList<>();
            // Players read what they did; an event without a name is only for authors.
            for (var event : events) if (data.editing || event.named()) notes.add(words(event));
            trigger.sources.add(new Source(new Node(id(idea) + "/event", Kind.EVENT, t("origin.trigger"),
                    events.stream().flatMap(event -> event.terms().stream()).map(KnowledgeJournalData.Origin.Term::glyph)
                            .filter(glyph -> !glyph.first().isEmpty()).distinct().toList(), true,
                    Component.empty(), notes, idea, ""), null));
        }
        block.sources.add(trigger);
    }

    /** A trigger in words: what is done, and to what. */
    private static Component words(KnowledgeJournalData.Origin.Trigger trigger) {
        var words = Component.empty().append(trigger.verb());
        for (int i = 0; i < trigger.terms().size(); i++) words.append(i == 0 ? " " : " + ").append(trigger.terms().get(i).name());
        return words;
    }

    /** An idea that came from the experiment of a study starts at that study's name. */
    private void reviewed(String project, Block block) {
        var labels = spots.get(id(project));
        if (labels == null) return;
        Meeting review = new Meeting(Tie.TRIGGER);
        review.sources.add(new Source(labels.get(0).node, labels.get(0)));
        block.sources.add(review);
    }

    /**
     * A line from where a piece of knowledge stands. What stands nowhere, which goes for every observation, gets a small
     * square. A result that several studies give starts at the one that really gave it.
     */
    private Source source(KnowledgeKey key, Map<KnowledgeKey, String> givers) {
        var places = spots.getOrDefault(id(key), List.of());
        Spot from = places.stream().filter(place -> place.project.equals(givers.get(key))).findFirst().orElse(places.isEmpty() ? null : places.get(0));
        return new Source(from == null ? knowledge(key) : from.node, from);
    }

    /**
     * One part of a definition: a piece of knowledge, or a small square for a condition that names none.
     *
     * @param id    the square's, as nothing else on the graph stands for it
     * @param opens the idea whose definition it is, or null when it is {@code project}'s
     */
    private Source source(KnowledgeJournalData.Origin.Term term, String id, @Nullable KnowledgeKey opens, String project, Map<KnowledgeKey, String> givers) {
        return term.key() != null ? source(term.key(), givers) : new Source(new Node(id, Kind.OBSERVATION, term.name(), List.of(term.glyph()), true,
                KnowledgePresentation.kind("observation"), term.detail(), opens, project), null);
    }

    private Block block() {
        Block block = new Block(blocks.size());
        blocks.add(block);
        return block;
    }

    private Spot spot(Node node, Block block, String project) {
        Spot spot = new Spot(node, block, project);
        spots.computeIfAbsent(node.id, ignored -> new ArrayList<>()).add(spot);
        return spot;
    }

    /** What the journal has on record, or once had: a note that is gone still shows where an idea came from. */
    private Node knowledge(KnowledgeKey key) {
        var entry = data.entry(key);
        Kind kind = Kind.valueOf(key.kind().name());
        if (entry == null) return new Node(id(key), kind, t("history.record"), List.of(new KnowledgeIcon(key.kind().name().toLowerCase(Locale.ROOT), List.of(), "")),
                false, KnowledgePresentation.kind(key.kind().name()), List.of(t("graph.old_record")), null, "");
        Component about = kind == Kind.RESULT && !entry.subtype().isBlank() ? KnowledgePresentation.subtype(entry.subtype()) : KnowledgePresentation.kind(kind.name());
        if (!entry.owned() || !entry.active())
            about = about.copy().append(" · ").append(entry.owned() ? t("filter.dormant") : Component.translatable("gui.frostedresearch.archive.locked"));
        return new Node(id(key), kind, entry.title(), List.of(entry.glyph()), entry.owned(), about,
                kind == Kind.RESULT ? List.of(entry.body()) : entry.summary(), key, "");
    }

    /** A result as its study lists it; until it is known only the study has a page for it. */
    private Node result(KnowledgeJournalData.Outcome outcome, String project) {
        if (data.entry(outcome.key()) != null) return knowledge(outcome.key());
        return new Node(id(outcome.key()), Kind.RESULT, outcome.title(), List.of(KnowledgeIcons.of(outcome)), false,
                KnowledgeIcons.typeName(outcome), List.of(outcome.body()), null, project);
    }

    @Nullable
    private Card focus() {
        for (var run : data.runs) if (run.open() && card(id(run.project())) != null) return card(id(run.project()));
        for (int i = data.archive.size() - 1; i >= 0; i--) {
            KnowledgeKey key = data.archive.get(i).key();
            if (key.kind() == KnowledgeKey.Kind.IDEA && card(id(key)) != null) return card(id(key));
        }
        return cards.isEmpty() ? null : cards.get(0);
    }

    // --- where it stands -----------------------------------------------------------------------------------------------

    private static Stream<Meeting> meetings(Block block) {
        return Stream.concat(block.sources.stream(), block.studies.stream().map(study -> study.openers));
    }

    /** What reaches a block by a line. */
    private static List<Source> incoming(Block block) {
        return meetings(block).flatMap(meeting -> meeting.sources.stream()).filter(source -> source.from != null).toList();
    }

    private static KnowledgeGraphLayout.Line line(Source source, Block block) {
        return new KnowledgeGraphLayout.Line(source.from.block.index, source.from.exit, block.index, source.y);
    }

    /** Where definitions go round in a circle, the line that would lead back becomes a small square with the same icon. */
    private void cutCircles() {
        List<Source> sources = new ArrayList<>();
        List<KnowledgeGraphLayout.Line> lines = new ArrayList<>();
        for (Block block : blocks)
            for (Source source : incoming(block)) {
                sources.add(source);
                lines.add(line(source, block));
            }
        boolean[] closing = KnowledgeGraphLayout.closing(blocks.size(), lines);
        for (int i = 0; i < closing.length; i++) if (closing[i]) sources.get(i).from = null;
    }

    /** Decides every height inside a block: what the idea came from on the left, its studies and their results on the right. */
    private static void measure(Block block) {
        int row = 0, y = 0;
        if (block.idea != null) {
            int needed = block.sources.stream().flatMap(meeting -> meeting.sources.stream()).mapToInt(Source::row).sum();
            row = Math.max(0, (IDEA_HEIGHT - needed) / 2);
            for (Meeting meeting : block.sources) row = stack(meeting, row);
            y = block.idea.node.kind == Kind.IDEA ? IDEA_HEIGHT : RESULT_HEIGHT;
            block.idea.exit = y / 2;
        }
        for (Study study : block.studies) {
            y += y == 0 ? 0 : GAP;
            study.label.top = y;
            study.label.exit = y + LABEL_HEIGHT - 1;
            if (!study.openers.sources.isEmpty())
                row = stack(study.openers, Math.max(row, y + LABEL_HEIGHT / 2 - study.openers.sources.get(0).row() / 2));
            y += LABEL_HEIGHT;
            for (Spot result : study.results) {
                y += result == study.results.get(0) ? 0 : GAP;
                result.top = y;
                result.exit = y + RESULT_HEIGHT / 2;
                y += RESULT_HEIGHT;
            }
        }
        block.height = Math.max(y, row);
        block.left = meetings(block).allMatch(meeting -> meeting.sources.isEmpty()) ? 0
                : meetings(block).flatMap(meeting -> meeting.sources.stream()).anyMatch(source -> source.from == null) ? SQUARES + SMALL : INDENT;
    }

    private static int stack(Meeting meeting, int row) {
        for (Source source : meeting.sources) {
            source.y = row + source.row() / 2;
            row += source.row();
        }
        meeting.y = (int) Math.round(meeting.sources.stream().mapToInt(source -> source.y).average().orElse(row));
        return row;
    }

    private void draw(Block block, int x, int y, Map<Source, int[]> routes) {
        int bends = 0, sources = block.sources.size();
        for (int i = 0; i < sources; i++) {
            Meeting meeting = block.sources.get(i);
            // One way in runs straight on; several enter spread over the idea's edge, the lower ones bending closer to it.
            int entry = sources == 1 ? Math.max(4, Math.min(IDEA_HEIGHT - 4, meeting.y)) : IDEA_HEIGHT * (i + 1) / (sources + 1);
            meet(meeting, block.idea.node.id, x, y, entry, x, Math.min(bends++, 3), routes, false);
        }
        if (block.idea != null) {
            boolean idea = block.idea.node.kind == Kind.IDEA;
            cards.add(new Card(block.idea.node, block.idea.node.title, idea ? x : x + INDENT, y,
                    idea ? IDEA_WIDTH : IDEA_WIDTH - INDENT, idea ? IDEA_HEIGHT : RESULT_HEIGHT));
        }
        int trunk = x + TRUNK;
        for (Study study : block.studies) {
            int label = study.label.top + LABEL_HEIGHT / 2;
            boolean faint = !study.finished;
            String id = study.label.node.id;
            if (!study.openers.sources.isEmpty()) meet(study.openers, id, x, y, label, trunk, Math.min(bends++, 3), routes, faint);
            if (block.idea != null) wires.add(new Wire(block.idea.node.id, id, Tie.RESEARCH, faint, new int[]{trunk, y + IDEA_HEIGHT, trunk, y + label}));
            cards.add(new Card(study.label.node, study.text, x + INDENT - 1, y + study.label.top, IDEA_WIDTH - INDENT + 1, LABEL_HEIGHT));
            for (Spot result : study.results) {
                wires.add(new Wire(id, result.node.id, Tie.RESEARCH, faint,
                        new int[]{trunk, y + label, trunk, y + result.exit, x + INDENT, y + result.exit}));
                cards.add(new Card(result.node, result.node.title, x + INDENT, y + result.top, IDEA_WIDTH - INDENT, RESULT_HEIGHT));
            }
        }
    }

    /** Brings the sources of one meeting together at the left of a block and leads on to {@code entry}. */
    private void meet(Meeting meeting, String to, int x, int y, int entry, int end, int bend, Map<Source, int[]> routes, boolean faint) {
        int joint = x - MEET, height = y + meeting.y;
        for (Source source : meeting.sources) {
            int at = y + source.y;
            int[] way = routes.get(source);
            if (way == null) {
                cards.add(new Card(source.node, Component.empty(), x - SQUARES - SMALL, at - SMALL / 2, SMALL, SMALL));
                way = new int[]{x - SQUARES, at, joint, at};
            } else {
                // A line from a study starts under the study's name.
                if (source.node.kind == Kind.PROJECT) way = concat(new int[]{way[0] - IDEA_WIDTH + INDENT, way[1]}, way);
                way[way.length - 2] = joint;
            }
            wires.add(new Wire(source.node.id, to, meeting.tie, faint, at == height ? way : concat(way, new int[]{joint, height})));
        }
        int turn = x - 8 + 2 * bend;
        joints.add(new Joint(meeting.sources.stream().map(source -> source.node.id).toList(), to, meeting.tie, faint,
                height == y + entry ? new int[]{joint, height, end, height} : new int[]{joint, height, turn, height, turn, y + entry, end, y + entry}));
    }

    private static int[] concat(int[] a, int[] b) {
        int[] both = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, both, a.length, b.length);
        return both;
    }
}
