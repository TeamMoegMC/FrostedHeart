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

import com.teammoeg.frostedresearch.knowledge.client.observation.ObservationPresentation;
import com.teammoeg.frostedresearch.knowledge.model.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/**
 * Decodes one visible snapshot once. No world lookup or codec work belongs in rendering.
 */
public final class KnowledgeJournalData {
    /** @param glyph the icon the archive, graph and research page draw for this entry */
    public record Entry(KnowledgeKey key, KnowledgeElement element, String status, boolean active, String subtype,
                        String source,
                        String group, Component title, Component body, List<Component> summary, List<Component> details,
                        ItemStack icon, String search, KnowledgeIcon glyph) {
    }

    public record Relation(String identity, Component title, List<KnowledgeKey> inputs, List<KnowledgeKey> outputs,
                           boolean active, boolean research, String project, boolean abandoned) {
        public Relation(String identity, Component title, List<KnowledgeKey> inputs, List<KnowledgeKey> outputs, boolean active, boolean research) {
            this(identity, title, inputs, outputs, active, research, "", false);
        }
    }

    /**
     * @param outcomes  the results the project gives, as cards; {@code outputTitles} holds their titles
     * @param stagePlan the project's stages before any run, all upcoming
     */
    public record Project(String id, Component title, List<KnowledgeKey> sources, List<Component> outputTitles,
                          boolean active, boolean completed, Component body, List<Requirement> requirements,
                          String startStatus, String openRun, List<AccessCondition> accessConditions, List<AccessGroup> groups, boolean staged,
                          List<Outcome> outcomes, List<StageInfo> stagePlan, ItemStack icon) {
        public Project(String id,Component title,List<KnowledgeKey> sources,List<Component> outputTitles,boolean active,boolean completed,
                Component body,List<Requirement> requirements,String startStatus,String openRun,List<AccessCondition> accessConditions,List<AccessGroup> groups,boolean staged,
                List<Outcome> outcomes,List<StageInfo> stagePlan) {
            this(id,title,sources,outputTitles,active,completed,body,requirements,startStatus,openRun,accessConditions,groups,staged,outcomes,stagePlan,ItemStack.EMPTY);
        }
        public Project(String id,Component title,List<KnowledgeKey> sources,List<Component> outputTitles,boolean active,boolean completed,
                Component body,List<Requirement> requirements,String startStatus,String openRun,List<AccessCondition> accessConditions,List<AccessGroup> groups,boolean staged) {
            this(id,title,sources,outputTitles,active,completed,body,requirements,startStatus,openRun,accessConditions,groups,staged,List.of(),List.of());
        }
        public KnowledgeIcon glyph() {
            return KnowledgeIcon.project(icon);
        }
        public Project(String id,Component title,List<KnowledgeKey> sources,List<Component> outputTitles,boolean active,boolean completed,
                Component body,List<Requirement> requirements,String startStatus,String openRun,List<AccessCondition> accessConditions,List<AccessGroup> groups) {
            this(id,title,sources,outputTitles,active,completed,body,requirements,startStatus,openRun,accessConditions,groups,false);
        }
        public Project(String id, Component title, List<KnowledgeKey> sources, List<Component> outputTitles, boolean active, boolean completed) {
            this(id, title, sources, outputTitles, active, completed, Component.empty(), List.of(), "", "", List.of(), List.of());
        }
    }

    /**
     * One requirement as the server judged it. {@code slots} counts the team's records that fit each unsatisfied
     * evidence slot; {@code ready} says a full set can be submitted now. {@code done} counts the player's games or
     * experiments together with labor shares standing in for them; {@code playerRemaining} is what is still to be done
     * at a desk or table. {@code labor} is null when town researchers take no part.
     */
    public record Requirement(String id, String type, Component title, int level, int count, int done, boolean satisfied,
                              boolean ready, List<Integer> slots, List<KnowledgeKey> bound, int duration, boolean optional, Component method, String game,
                              int playerDone, int playerRemaining, Labor labor, Experiment setup, List<SlotView> slotViews) {
        public boolean sample() { return type.equals("sample"); }
        public Requirement(String id, String type, Component title, int level, int count, int done, boolean satisfied,
                           boolean ready, List<Integer> slots, List<KnowledgeKey> bound, int duration, boolean optional, Component method, String game,
                           int playerDone, int playerRemaining, Labor labor, Experiment setup) {
            this(id, type, title, level, count, done, satisfied, ready, slots, bound, duration, optional, method, game, playerDone, playerRemaining, labor, setup, List.of());
        }
        public Requirement(String id, String type, Component title, int level, int count, int done, boolean satisfied,
                           boolean ready, List<Integer> slots, List<KnowledgeKey> bound, int duration) {
            this(id, type, title, level, count, done, satisfied, ready, slots, bound, duration, false, Component.empty(), "", done, Math.max(0, count - done), null, null);
        }

        public boolean evidence() {
            return type.equals("evidence");
        }

        public boolean experiment() {
            return type.equals("experiment");
        }
    }

    /**
     * 一项实验的准备事项：材料、完成后的产物与场地要求，按定义给出，不依赖实验台的检查。
     * What an experiment needs before any table checks it: its materials, its products and the site's needs.
     *
     * @param materials 每项材料一行，参数为名称与数量 / one line per material, name and count
     * @param result    完成后得到的物品与数量，没有为空 / the item and count each run yields, or null
     * @param needs     场地要求的说明行 / the site's needs as explanation lines
     */
    public record Experiment(List<Material> materials, List<Material> results,
                             List<com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line> needs, boolean fieldTrial) {
        public Experiment(List<Material> materials, List<Material> results,
                          List<com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line> needs) {
            this(materials, results, needs, false);
        }

        /**
         * One material; {@code returned} materials come back when a run completes. {@code name} is the fixed name
         * ({@link com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg#component()}); {@code arg}
         * gives screens the icons and the names to cycle through; {@code icon} is its first icon, or null.
         */
        public record Material(Component name, int count, boolean returned, net.minecraft.world.item.ItemStack icon,
                               com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg arg) {
            Material(com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg arg, int count, boolean returned) {
                this(arg.component(), count, returned, arg.icons().isEmpty() ? null : arg.icons().get(0), arg);
            }
        }

        public boolean hasSite() {
            return needs.stream().anyMatch(line -> line.key().equals("need.site"));
        }
    }

    /**
     * 一张已加载实验台的状态。 / One loaded experiment table as it stands.
     *
     * @param syncTime 记录进度时的游戏刻 / game time the progress was taken at
     */
    /**
     * @param preparing 研究员正在布置实验空间，进度与总数按单元计 / researchers are preparing the site; progress and duration
     *                  count units
     */
    public record Table(String dimension, net.minecraft.core.BlockPos pos, String run, String requirement,
                        String status,
                        int progress, int duration, String reason, long syncTime, boolean preparing) {
        public boolean started() {
            return status.equals("RUNNING") || status.equals("PAUSED");
        }

        /**
         * Progress advanced to the given game time while running.
         */
        public int progressAt(long gameTime) {
            return status.equals("RUNNING") ? (int) Math.min(duration, progress + Math.max(0, gameTime - syncTime)) : progress;
        }
    }

    /** A drawing-desk order. Each on-duty researcher contributes one worker-tick per elapsed game tick. */
    public record DeskPost(String dimension, net.minecraft.core.BlockPos pos, String run, String task,
                           int count, int education, int progress, int duration, int working, long syncTime, String reason) {
        public int progressAt(long gameTime) {
            return (int) Math.min(duration, progress + Math.max(0L, gameTime - syncTime) * working);
        }
    }

    /**
     * Town labor a requirement asks for: researchers per day of at least {@code education}, days per share, the daily
     * items and, once a run exists, the worker-days put in, still useful and the finished optional shares.
     */
    public record Labor(boolean required, int workers, int days, int education, List<Component> items,
                        double done, double remaining, int shares, List<ItemStack> stacks) {
        public double share() {
            return (double) workers * days;
        }
    }

    /** Observation records held and allowed; the base is the configured part of each limit. */
    public record Capacity(int archiveUsed, int archiveLimit, int archiveBase, int inboxUsed, int inboxLimit, int inboxBase) {
        public static final Capacity UNKNOWN = new Capacity(0, 0, 0, 0, 0, 0);
    }

    /**
     * The research institutes' latest day: labor by education level, what each requirement received, the labor left
     * over and the association.
     */
    public record LaborDay(long day, List<Double> labor, List<Double> idle, List<Allocation> allocations,
                           String outcome, double associationLabor, double chance, KnowledgeKey subject,
                           Component subjectTitle) {
        public double total() {
            return labor.stream().mapToDouble(Double::doubleValue).sum();
        }

        public double idleTotal() {
            return idle.stream().mapToDouble(Double::doubleValue).sum();
        }

        public Allocation allocation(String run, String requirement) {
            return allocations.stream().filter(a -> a.run().equals(run) && a.requirement().equals(requirement)).findFirst().orElse(null);
        }
    }

    public record Allocation(String run, String requirement, Component project, Component title, String type,
                             double wanted, double given, boolean itemsShort) {
    }

    /** The current step, its outstanding research prerequisites and the ordered history shown in the journal. */
    public record Stage(String id, Component title, Component objective, Component method, boolean ready,
                        boolean last, boolean available, List<Component> conclusions, List<String> recipes,
                        List<String> multiblocks, List<Component> waitingFor, List<StageInfo> stages) {
        static Stage read(CompoundTag tag) {
            return new Stage(tag.getString("id"),KnowledgePresentation.text(tag.getString("title")),KnowledgePresentation.text(tag.getString("objective")),
                KnowledgePresentation.text(tag.getString("method")),tag.getBoolean("ready"),tag.getBoolean("last"),tag.getBoolean("available"),
                tag.getList("conclusions",Tag.TAG_STRING).stream().map(t -> KnowledgePresentation.text(t.getAsString())).toList(),
                tag.getList("temporary_recipes",Tag.TAG_STRING).stream().map(Tag::getAsString).toList(),
                tag.getList("temporary_multiblocks", Tag.TAG_STRING).stream().map(Tag::getAsString).toList(),
                tag.getList("waiting_for", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                    .map(option -> KnowledgePresentation.t(option.getBoolean("project")
                        ? "research.wait.complete_project" : "research.wait.obtain_result",
                        KnowledgePresentation.text(option.getString("title")))).toList(),
                StageInfo.list(tag.getList("stages", Tag.TAG_COMPOUND)));
        }

        public boolean waitingForResearch() {
            return !waitingFor.isEmpty();
        }

        public Component waitOptions() {
            return ComponentUtils.formatList(waitingFor, KnowledgePresentation.t("research.wait.or"));
        }

        public Component waitInstruction() {
            return KnowledgePresentation.t("research.wait.then_continue", waitOptions());
        }
    }

    /**
     * 研究页上的一条观察记录：记的是什么、在哪个群系。 / One observation record as the research page shows it.
     *
     * @param biome the biome id, empty when the record has none
     */
    public record RecordView(KnowledgeKey key, Observation.Type type, ResourceLocation object, String biome) {
        @javax.annotation.Nullable
        static RecordView read(CompoundTag tag) {
            KnowledgeKey key = KnowledgeJournalData.key(tag.get("key"));
            ResourceLocation object = ResourceLocation.tryParse(tag.getString("object"));
            Observation.Type type = Arrays.stream(Observation.Type.values())
                    .filter(value -> value.name().equalsIgnoreCase(tag.getString("type"))).findFirst().orElse(null);
            return key == null || object == null || type == null ? null : new RecordView(key, type, object, tag.getString("biome"));
        }

        public ItemStack icon() {
            return KnowledgePresentation.icon(type, object);
        }

        public Component title() {
            return KnowledgePresentation.object(type, object);
        }

        public Component place() {
            return biome.isEmpty() ? Component.empty() : KnowledgePresentation.place(biome, false);
        }
    }

    /**
     * 一个证据记录位：会用上的记录，或空着的原因。 / One evidence slot: the record it would use, or why it is empty.
     *
     * @param reason     filled, none, shared or conflict
     * @param candidate  a record that meets the slot but could not be used, or null
     * @param candidates how many records meet the slot on their own
     * @param kind       for a conflict, compare or distance; empty when no single condition explains it
     * @param field      for a compare conflict, the field read on the candidate
     * @param operator   for a conflict, the condition's operator, such as ne or gte
     * @param other      for a conflict, the 0-based slot it clashes with, or -1
     */
    public record SlotView(String reason, @javax.annotation.Nullable RecordView record, @javax.annotation.Nullable RecordView candidate,
                           int candidates, String kind, String field, String operator, int other) {
        public boolean filled() {
            return reason.equals("filled") && record != null;
        }

        static List<SlotView> list(ListTag list) {
            List<SlotView> views = new ArrayList<>();
            for (Tag raw : list) {
                CompoundTag tag = (CompoundTag) raw;
                views.add(new SlotView(tag.getString("reason"),
                        tag.contains("record", Tag.TAG_COMPOUND) ? RecordView.read(tag.getCompound("record")) : null,
                        tag.contains("candidate", Tag.TAG_COMPOUND) ? RecordView.read(tag.getCompound("candidate")) : null,
                        tag.getInt("candidates"), tag.getString("kind"), tag.getString("field"), tag.getString("operator"),
                        tag.contains("other") ? tag.getInt("other") : -1));
            }
            return List.copyOf(views);
        }
    }

    /**
     * 研究的一项成果。 / One result a project gives.
     *
     * @param type  finding, design, construction, procedure or prototype; empty when unknown
     * @param icon  what the result makes or shows, or empty
     * @param known whether the team already knows it
     */
    public record Outcome(Component title, String type, Component body, ItemStack icon, boolean known) {
    }

    /**
     * 研究的一个阶段。 / One stage of a project or run.
     *
     * @param status  done, current, upcoming or skipped
     * @param records for a done stage, the evidence records it used
     */
    public record StageInfo(String id, Component title, String status, Component conclusion, List<RecordView> records,
                            Component objective, Component method, List<Requirement> requirements) {
        public StageInfo(String id, Component title, String status, Component conclusion, List<RecordView> records) {
            this(id, title, status, conclusion, records, Component.empty(), Component.empty(), List.of());
        }

        public boolean done() {
            return status.equals("done");
        }

        public boolean current() {
            return status.equals("current");
        }

        static List<StageInfo> list(ListTag list) {
            List<StageInfo> stages = new ArrayList<>();
            for (Tag raw : list) {
                CompoundTag tag = (CompoundTag) raw;
                List<RecordView> records = new ArrayList<>();
                for (Tag record : tag.getList("records", Tag.TAG_COMPOUND)) {
                    RecordView view = RecordView.read((CompoundTag) record);
                    if (view != null) records.add(view);
                }
                stages.add(new StageInfo(tag.getString("id"), KnowledgePresentation.text(tag.getString("title")),
                        tag.getString("status").isBlank() ? "upcoming" : tag.getString("status"),
                        KnowledgePresentation.text(tag.getString("conclusion")), List.copyOf(records),
                        KnowledgePresentation.text(tag.getString("objective")), KnowledgePresentation.text(tag.getString("method")),
                        KnowledgeJournalData.requirements(tag.getList("requirements", Tag.TAG_COMPOUND))));
            }
            return List.copyOf(stages);
        }
    }

    /** Open runs carry their current task progress alongside the stage history. */
    public record Run(String id, String project, Component title, String status, List<KnowledgeKey> origins, List<Requirement> requirements, Stage stage, long time, int number, int copies) {
        public Run(String id,String project,Component title,String status,List<KnowledgeKey> origins,List<Requirement> requirements,Stage stage) {
            this(id,project,title,status,origins,requirements,stage,0,1,1);
        }
        public boolean open() {
            return status.equals("open");
        }

        /** The same readiness predicate drives the footer button and the research list. */
        public boolean readyToProceed() {
            if (!stage.id().isBlank()) return stage.available() && stage.ready() && !stage.waitingForResearch();
            return !requirements.isEmpty() && requirements.stream().allMatch(Requirement::satisfied);
        }

        /** Tasks shown on the research page while the stage is actionable. */
        public List<Requirement> journalRequirements() {
            return stage.waitingForResearch() ? List.of() : requirements;
        }
    }

    public final List<Entry> inbox;
    public final List<Entry> archive;
    public final List<Relation> relations;
    /** 研究所想到每个想法的城镇日；旧存档里想到的没有记录。 / The town day an institute found each idea on; ideas from older saves have none. */
    public final Map<KnowledgeKey, Long> instituteDays;
    /**
     * One hint thread grouped by source (link rule or {@code idea_hint/...}), carrying all revealed levels and
     * client-safe progress counts.
     */
    public record HintGroup(String source, List<Component> levels, boolean active, int maxLevel, int matchedSlots, int totalSlots) {
        public Component latest() {
            return levels.isEmpty() ? Component.empty() : levels.get(levels.size() - 1);
        }

        public int level() {
            return levels.size();
        }
    }

    public final List<Component> hints;
    public final List<HintGroup> hintGroups;
    public final int activeHintCount;
    public final boolean hasOpenIdea;
    public final int ponderCost;
    public final Map<String, Long> ponderDays;
    public final List<Project> projects;
    public final List<Project> creativeProjects;
    public final List<Run> runs;
    public final Capacity capacity;
    /** Null before any institute has worked. */
    public final LaborDay laborDay;
    /**
     * The team's loaded experiment tables.
     */
    public final List<Table> tables;
    public final List<DeskPost> deskPosts;
    private final Map<KnowledgeKey, Entry> entries;

    public record Inspiration(String id, Component title, Component body, boolean available) {}
    public final List<Inspiration> inspirations;

    /** Materials shown alongside permanent ideas; no synthetic KnowledgeKey or archive entry is created. */
    public List<Inspiration> ideaInspirations(String query, String status, String subtype) {
        if (!subtype.isEmpty() && !subtype.equals("inspiration")) return List.of();
        String needle = query.toLowerCase(Locale.ROOT);
        return inspirations.stream().filter(i -> status.isEmpty() || status.equals(i.available() ? "ACTIVE" : "DORMANT"))
                .filter(i -> (i.title().getString() + " " + i.body().getString()).toLowerCase(Locale.ROOT).contains(needle))
                .sorted(Comparator.comparing(i -> i.title().getString())).toList();
    }

    public KnowledgeJournalData(CompoundTag snapshot) {
        List<Inspiration> materials = new ArrayList<>();
        for (Tag raw : snapshot.getList("inspirations", Tag.TAG_COMPOUND)) {
            var item = (CompoundTag) raw;
            materials.add(new Inspiration(item.getString("id"), KnowledgePresentation.text(item.getString("title")),
                    KnowledgePresentation.text(item.getString("body")), item.getBoolean("available")));
        }
        inspirations = List.copyOf(materials);
        inbox = read(snapshot.getList("inbox", Tag.TAG_COMPOUND));
        archive = read(snapshot.getList("archive", Tag.TAG_COMPOUND));
        Map<KnowledgeKey, Entry> index = new LinkedHashMap<>();
        inbox.forEach(e -> index.put(e.key, e));
        archive.forEach(e -> index.put(e.key, e));
        entries = Map.copyOf(index);
        Map<KnowledgeKey, Long> days = new LinkedHashMap<>();
        for (Tag raw : snapshot.getList("acquisitions", Tag.TAG_COMPOUND)) {
            CompoundTag acquisition = (CompoundTag) raw;
            if (!acquisition.contains("town_day")) continue;
            KnowledgeKey found = key(acquisition.get("key"));
            if (found != null) days.put(found, acquisition.getLong("town_day"));
        }
        instituteDays = Map.copyOf(days);
        List<Relation> relationships = new ArrayList<>();
        for (Tag raw : snapshot.getList("links", Tag.TAG_COMPOUND)) {
            CompoundTag link = (CompoundTag) raw;
            KnowledgeKey output = key(link.get("output"));
            if (output == null) continue;
            List<KnowledgeKey> inputs = new ArrayList<>();
            for (Tag input : link.getList("inputs", Tag.TAG_COMPOUND)) {
                KnowledgeKey k = key(((CompoundTag) input).get("key"));
                if (k != null) inputs.add(k);
            }
            relationships.add(new Relation(link.getString("rule"), title(output), List.copyOf(inputs), List.of(output), link.getBoolean("active"), false));
        }
        List<Run> runs = new ArrayList<>();
        for (Tag raw : snapshot.getList("research", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) raw;
            List<KnowledgeKey> origins = keys(r.getList("origins", Tag.TAG_COMPOUND));
            List<KnowledgeKey> results = new ArrayList<>();
            for (Tag result : r.getList("results", Tag.TAG_COMPOUND)) {
                var k = key(result);
                if (k != null) results.add(k);
            }
            Component title = r.getString("title").isBlank() ? KnowledgePresentation.t("research") : KnowledgePresentation.text(r.getString("title"));
            boolean abandoned = r.getString("status").equals("abandoned");
            relationships.add(new Relation(r.getString("id"), title, origins, List.copyOf(results),
                    !abandoned && r.getBoolean("active"), true, r.getString("project"), abandoned));
            String status = r.getString("status").isBlank() ? r.getBoolean("completed") ? "completed" : "open" : r.getString("status");
            runs.add(new Run(r.getString("id"), r.getString("project"), title, status, origins, requirements(r.getList("requirements", Tag.TAG_COMPOUND)),Stage.read(r.getCompound("stage")),r.getLong("time"),Math.max(1,r.getInt("run_number")),Math.max(1,r.getInt("run_copies"))));
        }
        relations = List.copyOf(relationships);
        this.runs = runs.stream().sorted(com.teammoeg.frostedresearch.knowledge.ResearchRuns.order(Run::time,Run::id)).toList();
        this.projects = projects(snapshot.getList("projects", Tag.TAG_COMPOUND));
        this.creativeProjects = projects(snapshot.getList("creative_projects", Tag.TAG_COMPOUND));
        Map<String, Component> hints = new LinkedHashMap<>();
        record RawGroup(List<Component> levels, boolean active, int maxLevel, int matchedSlots, int totalSlots) {}
        Map<String, RawGroup> grouped = new LinkedHashMap<>();
        for (Tag raw : snapshot.getList("hints", Tag.TAG_COMPOUND)) {
            CompoundTag h = (CompoundTag) raw;
            Component text = h.contains("component") ? Component.Serializer.fromJson(h.getString("component"))
                    : KnowledgePresentation.text(h.getString("text"));
            hints.putIfAbsent(text.getString().strip(), text);
            String source = h.getString("rule");
            boolean active = !h.contains("active") || h.getBoolean("active");
            int maxLevel = Math.max(h.getInt("level"), h.getInt("max_level"));
            int matched = h.getInt("matched_slots");
            int total = h.getInt("total_slots");
            RawGroup existing = grouped.get(source);
            if (existing == null) {
                List<Component> levels = new ArrayList<>();
                levels.add(text);
                grouped.put(source, new RawGroup(levels, active, Math.max(1, maxLevel), matched, total));
            } else {
                String stripped = text.getString().strip();
                if (existing.levels.stream().noneMatch(c -> c.getString().strip().equals(stripped)))
                    existing.levels.add(text);
                grouped.put(source, new RawGroup(existing.levels, existing.active || active,
                        Math.max(existing.maxLevel, maxLevel), Math.max(existing.matchedSlots, matched), Math.max(existing.totalSlots, total)));
            }
        }
        this.hints = List.copyOf(hints.values());
        List<HintGroup> activeGroups = new ArrayList<>();
        List<HintGroup> resolvedGroups = new ArrayList<>();
        grouped.forEach((source, g) -> {
            HintGroup group = new HintGroup(source, List.copyOf(g.levels), g.active, Math.max(g.levels.size(), g.maxLevel), g.matchedSlots, g.totalSlots);
            if (g.active) activeGroups.add(group);
            else resolvedGroups.add(group);
        });
        List<HintGroup> orderedGroups = new ArrayList<>(activeGroups.size() + resolvedGroups.size());
        orderedGroups.addAll(activeGroups);
        orderedGroups.addAll(resolvedGroups);
        this.hintGroups = List.copyOf(orderedGroups);
        this.activeHintCount = activeGroups.size();
        CompoundTag g = snapshot.getCompound("guidance");
        this.hasOpenIdea = !g.contains("has_open_idea") || g.getBoolean("has_open_idea");
        this.ponderCost = g.getInt("ponder_cost");
        Map<String, Long> ponderDayMap = new LinkedHashMap<>();
        CompoundTag pd = g.getCompound("ponder_days");
        for (String playerKey : pd.getAllKeys()) ponderDayMap.put(playerKey, pd.getLong(playerKey));
        this.ponderDays = Map.copyOf(ponderDayMap);
        CompoundTag c = snapshot.getCompound("capacity");
        capacity = c.isEmpty() ? Capacity.UNKNOWN : new Capacity(c.getInt("archive_used"), c.getInt("archive_limit"), c.getInt("archive_base"),
                c.getInt("inbox_used"), c.getInt("inbox_limit"), c.getInt("inbox_base"));
        laborDay = snapshot.contains("labor_report", Tag.TAG_COMPOUND) ? laborDay(snapshot.getCompound("labor_report")) : null;
        tables = tables(snapshot.getList("experiment_tables", Tag.TAG_COMPOUND));
        deskPosts = deskPosts(snapshot.getList("desk_posts", Tag.TAG_COMPOUND));
    }

    public boolean ponderedToday(@javax.annotation.Nullable UUID playerId) {
        if (playerId == null) return false;
        Long day = ponderDays.get(playerId.toString());
        return day != null && day == com.teammoeg.frostedheart.content.climate.ClientClimateData.getDate();
    }

    public boolean hasDeepenableActiveHint() {
        return hintGroups.stream().anyMatch(g -> g.active() && g.level() < g.maxLevel());
    }

    private static List<Project> projects(ListTag tags) {
        List<Project> projects = new ArrayList<>();
        for (Tag raw : tags) {
            CompoundTag project = (CompoundTag) raw;
            List<KnowledgeKey> origins = new ArrayList<>();
            for (Tag origin : project.getList("sources", Tag.TAG_COMPOUND)) {
                var key = key(origin);
                if (key != null) origins.add(key);
            }
            List<Component> outputs = new ArrayList<>();
            List<Outcome> outcomes = new ArrayList<>();
            for (Tag entry : project.getList("outputs", Tag.TAG_COMPOUND)) {
                CompoundTag output = (CompoundTag) entry;
                Component title = KnowledgePresentation.text(output.getString("title"));
                outputs.add(title);
                outcomes.add(new Outcome(title, output.getString("type"), KnowledgePresentation.text(output.getString("body")),
                        output.contains("icon", Tag.TAG_COMPOUND) ? ItemStack.of(output.getCompound("icon")) : ItemStack.EMPTY,
                        output.getBoolean("known")));
            }
            projects.add(new Project(project.getString("id"), KnowledgePresentation.text(project.getString("title")), List.copyOf(origins),
                    List.copyOf(outputs), project.getBoolean("active"), project.getBoolean("completed"),
                    KnowledgePresentation.text(project.getString("body")), requirements(project.getList("requirements", Tag.TAG_COMPOUND)),
                    project.getString("start_status"), project.getString("open_run"), accessConditions(project), accessGroups(project),project.getBoolean("staged"),
                    List.copyOf(outcomes), StageInfo.list(project.getList("stage_plan", Tag.TAG_COMPOUND)),
                    project.contains("icon", Tag.TAG_COMPOUND) ? KnowledgeIcon.read(project.getCompound("icon")).first() : ItemStack.EMPTY));
        }
        return List.copyOf(projects);
    }

    /** @param glyph the knowledge it names, the record that met it, or for an observation the object it asks for */
    public record AccessCondition(String id, boolean required, boolean hidden, Component title, Component hint,
            boolean met, KnowledgeKey key, List<KnowledgeKey> inboxKeys, KnowledgeIcon glyph) {}
    public record AccessGroup(String id, boolean hidden, Component hint, List<String> conditions) {}
    private static List<KnowledgeKey> keys(ListTag list) {
        return list.stream().map(KnowledgeJournalData::key).filter(Objects::nonNull).toList();
    }
    private static List<AccessCondition> accessConditions(CompoundTag project) {
        List<AccessCondition> rows = new ArrayList<>();
        for (Tag raw : project.getList("access_conditions", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            rows.add(new AccessCondition(t.getString("id"), t.getBoolean("required"), t.getBoolean("hidden"),
                KnowledgePresentation.text(t.getString("title")), KnowledgePresentation.text(t.getString("hint")),
                t.getBoolean("met"), key(t.get("key")), keys(t.getList("inbox_keys", Tag.TAG_COMPOUND)),
                t.contains("icon", Tag.TAG_COMPOUND) ? KnowledgeIcon.read(t.getCompound("icon")) : KnowledgeIcon.NONE));
        }
        return List.copyOf(rows);
    }
    private static List<AccessGroup> accessGroups(CompoundTag project) {
        List<AccessGroup> groups = new ArrayList<>();
        for (Tag raw : project.getList("groups", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            groups.add(new AccessGroup(t.getString("id"), t.getBoolean("hidden"), KnowledgePresentation.text(t.getString("unknown_hint")),
                t.getList("conditions", Tag.TAG_STRING).stream().map(Tag::getAsString).toList()));
        }
        return List.copyOf(groups);
    }

    private static LaborDay laborDay(CompoundTag tag) {
        List<Allocation> allocations = new ArrayList<>();
        for (Tag raw : tag.getList("allocations", Tag.TAG_COMPOUND)) {
            CompoundTag a = (CompoundTag) raw;
            allocations.add(new Allocation(a.getString("run"), a.getString("requirement"), KnowledgePresentation.text(a.getString("project_title")),
                    KnowledgePresentation.text(a.getString("title")), a.getString("type"), a.getDouble("wanted"), a.getDouble("given"),
                    a.getBoolean("items_short")));
        }
        CompoundTag association = tag.getCompound("association");
        return new LaborDay(tag.getLong("day"), doubles(tag.getList("labor", Tag.TAG_DOUBLE)), doubles(tag.getList("idle", Tag.TAG_DOUBLE)),
                List.copyOf(allocations), association.getString("outcome"), association.getDouble("labor"), association.getDouble("chance"),
                key(association.get("subject")), KnowledgePresentation.text(association.getString("subject_title")));
    }

    private static List<Double> doubles(ListTag list) {
        List<Double> values = new ArrayList<>();
        for (Tag raw : list) values.add(((NumericTag) raw).getAsDouble());
        return List.copyOf(values);
    }

    private static Labor labor(CompoundTag tag) {
        List<Component> items = new ArrayList<>();
        List<ItemStack> stacks = new ArrayList<>();
        for (Tag raw : tag.getList("items", Tag.TAG_COMPOUND)) {
            CompoundTag item = (CompoundTag) raw;
            Component name = item.contains("item")
                    ? BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(item.getString("item"))).map(i -> i.getDescription())
                    .orElse(Component.literal(item.getString("item")))
                    : tagName(item.getString("tag"));
            items.add(KnowledgePresentation.t("research.labor.item", name, item.getInt("count")));
            // The daily items as icons with their counts; a tag shows its first member.
            ItemStack icon = item.contains("item")
                    ? BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(item.getString("item"))).map(ItemStack::new).orElse(ItemStack.EMPTY)
                    : com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg.tag("item", item.getString("tag")).icons().stream().findFirst().orElse(ItemStack.EMPTY);
            if (!icon.isEmpty()) stacks.add(icon.copyWithCount(Math.max(1, item.getInt("count"))));
        }
        return new Labor(tag.getBoolean("required"), tag.getInt("workers"), tag.getInt("days"), tag.getInt("education"), List.copyOf(items),
                tag.getDouble("done"), tag.getDouble("remaining"), tag.getInt("shares"), List.copyOf(stacks));
    }

    /** An item tag by its translation, or by its members ("Copper Plate or 2 more"); #id only when it is empty. */
    private static Component tagName(String id) {
        return com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg.tag("item", id).component();
    }

    /**
     * A snapshot material or result entry as an argument: an item, a tool action or an item tag.
     */
    private static com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg arg(CompoundTag entry) {
        ResourceLocation item = entry.contains("item") ? ResourceLocation.tryParse(entry.getString("item")) : null;
        if (item != null) return com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg.item(item);
        if (entry.contains("tool"))
            return com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg.tool(entry.getString("tool"));
        return com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg.tag("item", entry.getString("tag"));
    }

    private static List<Requirement> requirements(ListTag list) {
        List<Requirement> result = new ArrayList<>();
        for (Tag raw : list) {
            CompoundTag tag = (CompoundTag) raw;
            List<Integer> slots = new ArrayList<>();
            for (Tag slot : tag.getList("slots", Tag.TAG_INT)) slots.add(((IntTag) slot).getAsInt());
            List<KnowledgeKey> bound = new ArrayList<>();
            for (Tag key : tag.getList("bound", Tag.TAG_COMPOUND)) {
                var k = key(key);
                if (k != null) bound.add(k);
            }
            int done = tag.getInt("done");
            int playerDone = tag.contains("player_done") ? tag.getInt("player_done") : done;
            int playerRemaining = tag.contains("player_remaining") ? tag.getInt("player_remaining") : Math.max(0, tag.getInt("count") - done);
            result.add(new Requirement(tag.getString("id"), tag.getString("type"), KnowledgePresentation.text(tag.getString("title")),
                    tag.getInt("level"), tag.getInt("count"), done, tag.getBoolean("satisfied"), tag.getBoolean("ready"),
                    List.copyOf(slots), List.copyOf(bound), tag.getInt("duration"), tag.getBoolean("optional"), requirementMethod(tag),
                    tag.getString("game"), playerDone, playerRemaining,
                    tag.contains("labor", Tag.TAG_COMPOUND) ? labor(tag.getCompound("labor")) : null,
                    tag.contains("needs", Tag.TAG_COMPOUND) ? experiment(tag) : null,
                    SlotView.list(tag.getList("slot_preview", Tag.TAG_COMPOUND))));
        }
        return List.copyOf(result);
    }

    private static Experiment experiment(CompoundTag tag) {
        List<Experiment.Material> materials = new ArrayList<>();
        for (Tag raw : tag.getList("materials", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            materials.add(new Experiment.Material(arg(entry), entry.getInt("count"), entry.getBoolean("returned")));
        }
        List<Experiment.Material> results = new ArrayList<>();
        for (Tag raw : tag.getList("results", Tag.TAG_COMPOUND)) {
            CompoundTag output = (CompoundTag) raw;
            results.add(new Experiment.Material(arg(output), output.getInt("count"), false));
        }
        return new Experiment(List.copyOf(materials), List.copyOf(results),
                com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.read(tag.getCompound("needs")).lines(),
                tag.getBoolean("field_trial"));
    }

    private static List<DeskPost> deskPosts(ListTag list) {
        List<DeskPost> posts = new ArrayList<>();
        for (Tag raw : list) {
            var tag = (CompoundTag) raw;
            posts.add(new DeskPost(tag.getString("dimension"), net.minecraft.core.BlockPos.of(tag.getLong("pos")),
                    tag.getString("run"), tag.getString("task"), tag.getInt("count"), tag.getInt("education"),
                    tag.getInt("progress"), tag.getInt("duration"), tag.getInt("working"), tag.getLong("sync_time"),
                    tag.getString("reason")));
        }
        return List.copyOf(posts);
    }

    private static List<Table> tables(ListTag list) {
        List<Table> tables = new ArrayList<>();
        for (Tag raw : list) {
            CompoundTag tag = (CompoundTag) raw;
            tables.add(new Table(tag.getString("dimension"), net.minecraft.core.BlockPos.of(tag.getLong("pos")), tag.getString("run"),
                    tag.getString("requirement"), tag.getString("status"), tag.getInt("progress"), tag.getInt("duration"),
                    tag.getString("reason"), tag.getLong("sync_time"), tag.getBoolean("preparing")));
        }
        return List.copyOf(tables);
    }

    /**
     * The loaded tables working on one experiment requirement of a run.
     */
    public List<Table> tablesFor(String run, String requirement) {
        return tables.stream().filter(table -> table.run().equals(run) && table.requirement().equals(requirement)).toList();
    }

    private static Component requirementMethod(CompoundTag tag) {
        if (!tag.contains("preview_method")) return KnowledgePresentation.text(tag.getString("method"));
        var text = Component.empty();
        for (Tag line : tag.getList("preview_method", Tag.TAG_STRING)) {
            if (!text.getString().isEmpty()) text.append("\n");
            text.append(KnowledgePresentation.text(line.getAsString()));
        }
        return text;
    }

    public Run run(String id) {
        return runs.stream().filter(run -> run.id().equals(id)).findFirst().orElse(null);
    }

    public List<Run> openRuns(String project) {
        return runs.stream().filter(run -> run.open() && run.project().equals(project)).toList();
    }
    public Run openRun(String project) { return openRun(project,null); }
    public Run openRun(String project,String selected) {
        var options=openRuns(project);
        return options.stream().filter(r -> r.id().equals(selected)).findFirst().orElse(options.isEmpty()?null:options.get(0));
    }
    public static Component runLabel(Run run) {
        if (run.stage().waitingForResearch()) return KnowledgePresentation.t("research.run_waiting", run.number());
        if (run.requirements().isEmpty()) return KnowledgePresentation.t("research.run_number", run.number());
        long done=run.requirements().stream().filter(Requirement::satisfied).count();
        return run.stage().title().getString().isBlank()
            ? KnowledgePresentation.t("research.run_tasks",run.number(),done,run.requirements().size())
            : KnowledgePresentation.t("research.run_progress",run.number(),run.stage().title(),done,run.requirements().size());
    }

    public Entry entry(KnowledgeKey key) {
        return key == null ? null : entries.get(key);
    }

    public Component title(KnowledgeKey key) {
        var entry = entry(key);
        return entry == null ? KnowledgePresentation.t("history.record") : entry.title;
    }

    public static KnowledgeKey key(Tag tag) {
        return tag == null ? null : KnowledgeKey.CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(null);
    }

    private static List<Entry> read(ListTag records) {
        List<Entry> result = new ArrayList<>();
        for (Tag raw : records) {
            CompoundTag tag = (CompoundTag) raw;
            KnowledgeElement element = KnowledgeElement.CODEC.parse(NbtOps.INSTANCE, tag.getCompound("element")).result().orElse(null);
            if (element == null) continue;
            Component title = KnowledgePresentation.title(element), body = KnowledgePresentation.body(element);
            List<Component> summary = element.observation().map(ObservationPresentation::summary).orElse(List.of());
            List<Component> details = element.observation().map(ObservationPresentation::details).orElse(List.of());
            String searchable = (title.getString() + " " + body.getString() + " " + String.join(" ", summary.stream().map(Component::getString).toList())).toLowerCase(Locale.ROOT);
            ItemStack icon = KnowledgePresentation.icon(element);
            KnowledgeIcon glyph = element.observation().isPresent() ? KnowledgeIcon.observation(icon)
                    : tag.contains("icon", Tag.TAG_COMPOUND) ? KnowledgeIcon.read(tag.getCompound("icon"))
                    : new KnowledgeIcon(element.key().kind().name().toLowerCase(Locale.ROOT), List.of(), tag.getString("subtype"));
            result.add(new Entry(element.key(), element, tag.getString("status"), tag.getBoolean("active"), tag.getString("subtype"), tag.getString("source"), tag.getString("group"), title, body, summary, details, icon, searchable, glyph));
        }
        return List.copyOf(result);
    }
}
