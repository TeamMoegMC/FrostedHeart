package com.teammoeg.frostedheart.content.town;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchPostPlanner;
import com.teammoeg.frostedheart.content.town.citizen.sim.BehaviorSystem;
import com.teammoeg.frostedheart.content.town.resource.ITownResourceKey;
import com.teammoeg.frostedheart.content.town.resource.ItemStackResourceKey;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionMode;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionType;
import com.teammoeg.frostedheart.content.town.resource.action.TownResourceActions.ItemStackAction;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.experiment.*;
import com.teammoeg.frostedresearch.knowledge.state.ResearchHistory;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/** Coordinates a team experiment with the town warehouse, staffing and the research run. */
@Mod.EventBusSubscriber(modid = FHMain.MODID)
public final class ExperimentWorkshop {
    // Researchers' codec references ProjectRequirement, which also uses that codec.
    private static final class DefaultStaff {
        private static final ProjectRequirement.Researchers ONE = new ProjectRequirement.Researchers(1, 0);
    }
    private static final Set<ExperimentWorkshop> ACTIVE = new LinkedHashSet<>();
    private static final Map<GlobalPos, Set<ExperimentWorkshop>> CHUNKS = new HashMap<>();
    private static final Map<GlobalPos, ExperimentWorkshop> DEVICES = new HashMap<>();

    private record Table(GlobalPos pos, UUID id) {
        private static final Codec<Table> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("pos").forGetter(Table::pos), UUIDUtil.CODEC.fieldOf("id").forGetter(Table::id)
        ).apply(i, Table::new));
    }

    private record Saved(List<Table> tables, Optional<ExperimentWorkOrder> order, List<ItemStack> refunds) {
        private static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
                Table.CODEC.listOf().optionalFieldOf("tables", List.of()).forGetter(Saved::tables),
                ExperimentWorkOrder.CODEC.optionalFieldOf("order").forGetter(Saved::order),
                ItemStack.CODEC.listOf().optionalFieldOf("refunds", List.of()).forGetter(Saved::refunds)
        ).apply(i, Saved::new));
    }

    public static final Codec<ExperimentWorkshop> CODEC = Saved.CODEC.xmap(ExperimentWorkshop::new,
            value -> new Saved(List.copyOf(value.tables.values()), Optional.ofNullable(value.order), List.copyOf(value.refunds)));

    private final Map<GlobalPos, Table> tables = new LinkedHashMap<>();
    private final List<ItemStack> refunds = new ArrayList<>();
    private ExperimentWorkOrder order;
    private TeamTownData town;
    private TeamDataHolder owner;
    private Component status = Component.empty();
    private ItemStack waitingForItem = ItemStack.EMPTY;
    private boolean needsStaffing = true;
    private long staffCheck;
    private boolean staffed;
    private KnowledgeService knowledge;
    private long checkedKnowledge = -1;
    private long checkedDefinitions = -1;
    private ResearchHistory run;
    private ProjectRequirement task;
    private boolean saveRequested;
    private static int nextCheckpointTick;

    ExperimentWorkshop() {}

    private ExperimentWorkshop(Saved saved) {
        saved.tables.forEach(table -> tables.put(table.pos(), table));
        order = saved.order.orElse(null);
        refunds.addAll(saved.refunds);
    }

    Optional<ExperimentWorkshop> saved() {
        return tables.isEmpty() && order == null && refunds.isEmpty() ? Optional.empty() : Optional.of(this);
    }

    void attach(TeamTownData town, TeamDataHolder owner) {
        this.town = town;
        this.owner = owner;
        index(true);
    }

    void detach() { index(false); }

    public static ExperimentWorkshop of(TeamDataHolder owner) {
        return owner == null ? null : owner.getOptional(FHSpecialDataTypes.TOWN_DATA).map(TeamTownData::experimentWorkshop).orElse(null);
    }

    public static void register(ServerLevel level, ExperimentTableBlockEntity table, TeamDataHolder owner) {
        var workshop = of(owner);
        if (workshop == null) return;
        var at = GlobalPos.of(level.dimension(), table.getBlockPos());
        var entry = new Table(at, table.workshopId());
        if (!entry.equals(workshop.tables.put(at, entry))) {
            workshop.changed();
            workshop.wake();
        }
    }

    public static void removed(ServerLevel level, BlockPos pos, UUID team) {
        var manager = CTeamDataManager.INSTANCE;
        var workshop = manager == null || team == null ? null : of(manager.findByHolderId(team));
        if (workshop != null && workshop.tables.remove(GlobalPos.of(level.dimension(), pos)) != null) {
            workshop.changed();
            workshop.wake();
        }
    }

    public static boolean ownsRun(UUID team, UUID id) {
        var manager = CTeamDataManager.INSTANCE;
        var workshop = manager == null ? null : of(manager.findByHolderId(team));
        return workshop != null && workshop.order != null && workshop.order.active() && workshop.order.run.equals(id);
    }

    private static GlobalPos key(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension, int x, int z) {
        return GlobalPos.of(dimension, new BlockPos(x, 0, z));
    }

    private void index(boolean add) {
        if (order == null) return;
        if (add && (order.active() || order.worldPending)) ACTIVE.add(this);
        if (!add) ACTIVE.remove(this);
        var box = order.footprint();
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
            var key = key(order.table.dimension(), x, z);
            if (add) CHUNKS.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(this);
            else {
                var set = CHUNKS.get(key);
                if (set != null && set.remove(this) && set.isEmpty()) CHUNKS.remove(key);
            }
        }
        if (order.bench != null) return;
        for (BlockPos pos : List.of(order.source(), order.sink(), order.pumpPos(), order.crank())) {
            var key = GlobalPos.of(order.table.dimension(), pos);
            if (add) DEVICES.put(key, this);
            else DEVICES.remove(key, this);
        }
    }

    private void changed() { if (town != null) town.persistentChanged(); }

    void wake() {
        if (order != null) {
            order.wakeAt = 0;
            order.nextPlacementTick = 0;
        }
    }

    /** Recheck a blocked material step only when its warehouse stock changes. */
    void stockChanged(ITownResourceKey key) {
        if (order == null || !order.active() || !(key instanceof ItemStackResourceKey item)) return;
        switch (order.issue) {
            case "missing_item" -> {
                if (item.matches(waitingForItem)) order.wakeAt = 0;
            }
            case "missing_assembly" -> {
                if (task == null || task.materials().stream().anyMatch(rule -> rule.matches(item.toItemStack()))) order.wakeAt = 0;
            }
            case "water" -> {
                if (FluidUtil.getFluidContained(item.toItemStack()).map(fluid -> fluid.getFluid() == Fluids.WATER).orElse(false))
                    order.wakeAt = 0;
            }
            default -> { }
        }
    }

    void staffingChanged() {
        if (order == null || !order.active()) return;
        needsStaffing = true;
        staffCheck = 0;
        wake();
    }

    public static boolean occupies(ServerLevel level, ExperimentSite.Box box) {
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
            var matches = CHUNKS.get(key(level.dimension(), x, z));
            if (matches == null) continue;
            for (var workshop : matches) if (workshop.order.footprint().intersects(box)) return true;
        }
        return false;
    }

    public static void blockChanged(ServerLevel level, BlockPos pos) {
        if (CHUNKS.isEmpty()) return;
        var list = CHUNKS.get(key(level.dimension(), pos.getX() >> 4, pos.getZ() >> 4));
        if (list == null) return;
        for (var workshop : list) {
            var order = workshop.order;
            if (!order.writingBlocks && order.footprint().near(pos, 1)) {
                order.validate = true;
                workshop.wake();
                if (order.worldPending && !order.cancelled) ACTIVE.add(workshop);
            }
        }
    }

    @SubscribeEvent public static void chunkLoaded(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || CHUNKS.isEmpty()) return;
        var pos = event.getChunk().getPos();
        var workshops = CHUNKS.get(key(level.dimension(), pos.x, pos.z));
        if (workshops == null) return;
        for (var workshop : workshops) {
            workshop.order.validate = true;
            workshop.wake();
            if (workshop.order.worldPending && !workshop.order.cancelled) ACTIVE.add(workshop);
        }
    }

    public int modeAt(ServerLevel level, BlockPos pos) {
        return matchesTable(level, pos) && order.active() ? (order.operator == null ? 1 : 2) : 0;
    }

    public boolean matchesTable(ServerLevel level, BlockPos pos) {
        return order != null && order.table.dimension().equals(level.dimension()) && order.table.pos().equals(pos);
    }

    public Optional<ExperimentTableIndex.Entry> post() {
        if (order == null || !order.active() || order.operator != null || order.issue.equals("table_missing")) return Optional.empty();
        return Optional.of(new ExperimentTableIndex.Entry(order.table.dimension(), order.table.pos(), order.run,
                order.requirement(),
                ExperimentTableBlockEntity.Status.RUNNING, order.bench == null ? order.delivered : order.work,
                order.bench == null ? ExperimentWorkOrder.CAPACITY : task == null ? 0 : task.duration(), order.issue,
                Optional.of(order.postBox()), Optional.of(staffing()), 0));
    }

    private ProjectRequirement.Researchers staffing() {
        return task == null ? DefaultStaff.ONE : task.space().researchers().orElse(DefaultStaff.ONE);
    }

    private void restaff() { ResearchPostPlanner.plan(town.createTeamTown(), ExperimentTableIndex.posts(owner.getId())); }

    /** Batch identity and status for the research institute's commission card. */
    public List<Component> display() {
        if (order == null && tables.isEmpty()) return List.of(text("no_table"));
        if (order != null) {
            var title = owner.getOptional(com.teammoeg.frostedresearch.FRSpecialDataTypes.KNOWLEDGE_DATA)
                    .map(data -> data.research().get(order.run)).map(ResearchHistory::project)
                    .map(KnowledgeDefinitions.current().projects()::get).map(definition -> Component.translatable(definition.title()))
                    .orElse(Component.translatable("gui.frostedresearch.commission.title"));
            return List.of(title, status.equals(Component.empty()) ? restoredStatus() : status,
                    Component.literal(order.batch.toString()), Component.literal(Integer.toString(
                            !order.active() ? 3 : order.operator == null ? 1 : 2)));
        }
        if (!status.equals(Component.empty())) return List.of(status);
        return List.of(text("available", tables.size()));
    }

    private Component restoredStatus() {
        if (order.complete) return text(order.bench == null ? "complete" : "experiment_complete");
        if (order.cancelled) return text("cancelled");
        if (order.operator != null) return text("manual");
        return order.bench == null ? text("progress", order.delivered, ExperimentWorkOrder.CAPACITY) : text("started_experiment");
    }

    /** Applies a card action only when the card still identifies the current batch. */
    public void cardAction(ServerPlayer player, UUID batch, int action) {
        if (Objects.equals(batch, order == null ? null : order.batch)) action(player, action);
    }

    /** The institute and table only submit actions for their own team. */
    public void action(ServerPlayer player, int action) {
        if (owner == null || CTeamDataManager.get(player) != owner) return;
        if (action == 0) {
            if (order != null && order.active()) rebind(player.server);
            return;
        }
        if (action == 4 && order == null) { collectRefunds(player); return; }
        if (order == null) return;
        if (action == 1 && order.active() && order.operator == null) {
            if (!order.table.dimension().equals(player.serverLevel().dimension())
                    || player.distanceToSqr(Vec3.atCenterOf(order.table.pos())) > 64
                    || !allChunksLoaded(player.serverLevel(), order)) return;
            order.operator = player.getUUID();
            order.manual = 0;
            status = text("manual");
        } else if (action == 2 && order.active()) {
            order.operator = null;
            order.manual = 0;
            status = text("resumed");
        } else if (action == 3 && order.active()) {
            cancel();
            return;
        } else if (action == 4 && !order.active()) {
            if (release(player.server)) collectRefunds(player);
            return;
        } else return;
        order.wakeAt = 0;
        staffCheck = 0;
        changed();
        restaff();
    }

    ExperimentWorkOrder currentOrder() { return order; }

    /** Commissions a selected project from team knowledge at a registered lab. */
    public void commission(ServerPlayer player, ResourceLocation project, UUID runId) {
        if (owner == null || CTeamDataManager.get(player) != owner || order != null) return;
        if (tables.isEmpty()) { status = text("no_table"); return; }
        var service = KnowledgeService.forPlayer(player);
        var research = runId == null ? service.openRun(project).orElse(null) : service.state().research().get(runId);
        if (runId != null && (research == null || !research.project().equals(project))) return;
        if (research == null) research = service.startResearch(project).map(service.state().research()::get).orElse(null);
        start(player.serverLevel(), service, player.position(), research);
    }

    void start(ServerLevel level, KnowledgeService service, Vec3 origin, ResearchHistory research) {
        if (order != null) return;
        if (tables.isEmpty()) { status = text("no_table"); return; }
        if (level == null || !service.runActive(research)) { status = text("unavailable"); return; }
        var definition = KnowledgeDefinitions.current().projects().get(research.project());
        if (definition == null) { status = text("unavailable"); return; }
        var pumpTasks = pumpTasks(definition);
        if (pumpTasks != null && !readyForCommission(service, research, pumpTasks)) { status = text("unavailable"); return; }
        var requirement = pumpTasks == null ? nextExperiment(service, research) : null;
        if (pumpTasks == null && requirement == null) { status = text("waiting_stage"); return; }
        var selected = tables.values().stream().filter(t -> t.pos.dimension().equals(level.dimension()))
                .sorted(Comparator.comparingDouble(t -> origin.distanceToSqr(Vec3.atCenterOf(t.pos.pos())))).toList();
        for (Table table : selected) {
            if (!level.hasChunkAt(table.pos.pos()) || !(level.getBlockEntity(table.pos.pos()) instanceof ExperimentTableBlockEntity entity)
                    || !entity.workshopId().equals(table.id) || !owner.getId().equals(IOwnerTile.getOwner(entity))) continue;
            if (entity.status() == ExperimentTableBlockEntity.Status.RUNNING || entity.status() == ExperimentTableBlockEntity.Status.PAUSED) continue;
            if (pumpTasks == null) {
                var box = requirement.space().site().map(site -> ExperimentSite.Box.of(table.pos.pos(), site))
                        .orElseGet(() -> new ExperimentSite.Box(table.pos.pos(), 0, 1));
                if (!availableBench(level, box)) continue;
                var trial = planBench(level, box, requirement);
                if (trial == null) continue;
                order = new ExperimentWorkOrder(table.pos, table.id, research.id(), Direction.SOUTH, trial);
                task = requirement;
                knowledge = null;
                invalidateResearch();
                index(true);
                changed();
                status = text("started_experiment");
                restaff();
                return;
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                var candidate = new ExperimentWorkOrder(table.pos, table.id, research.id(), direction, pumpTasks);
                if (!preview(level, candidate)) continue;
                var field = new ResearchSampleBinding(owner.getId(), research.id(), pumpTasks.delivery(), research.project());
                if (PendingResearchProofs.hasBinding(level, field)) { status = text("field_running"); return; }
                knowledge = null;
                invalidateResearch();
                order = candidate;
                var source = tank(level, order.source());
                if (source != null) order.supply = source.storedWater();
                index(true);
                refreshTank(source);
                refreshTank(tank(level, order.sink()));
                checkpoint();
                status = text("started");
                restaff();
                return;
            }
        }
        status = text("site_unavailable");
    }

    private static boolean availableBench(ServerLevel level, ExperimentSite.Box box) {
        return level.hasChunksAt(box.minX() - 1, box.floorY(), box.minZ() - 1, box.maxX() + 1, box.top(), box.maxZ() + 1)
                && !occupies(level, box) && ExperimentTableIndex.occupying(level.dimension(), box, box.table()).isEmpty();
    }

    /** Reuses a suitable room and benches, and records only the missing construction units. */
    private static ExperimentWorkOrder.BenchTrial planBench(ServerLevel level, ExperimentSite.Box box, ProjectRequirement task) {
        var scan = ExperimentSite.scan(level, box.table(), task.space(), Optional.empty());
        boolean floorMissing = false;
        boolean roomMissing = false;
        for (var line : scan.lines()) {
            if (!line.pauses() || line.ok()) continue;
            switch (line.key()) {
                case "site.floor" -> floorMissing = true;
                case "site.leaky" -> roomMissing = true;
                default -> { return null; }
            }
        }
        int outer = roomMissing ? box.radius() + 1 : box.radius();
        boolean building = floorMissing || roomMissing;
        var footprint = new ExperimentSite.Box(box.table(), outer, box.height() + (roomMissing ? 1 : 0));
        if (building && !availableBench(level, footprint)) return null;
        var missing = new ArrayList<ExperimentWorkOrder.Cell>();
        if (building) {
            for (var cell : ExperimentWorkOrder.room(box.table(), Direction.SOUTH, box.radius(), box.height(), roomMissing)) {
                if (matches(level, cell)) continue;
                if (!canPlace(level, cell)) return null;
                missing.add(cell);
            }
        }
        int needed = ExperimentBenches.count(task).max();
        if (needed > 0) {
            var benches = FRContents.Blocks.EXPERIMENT_BENCH.get();
            var found = ExperimentBenches.find(level, box);
            var available = found.stream().filter(bench -> bench.problem() == ExperimentBenches.Problem.NONE && bench.stack().isEmpty()).count();
            for (int z = box.minZ(); z <= box.maxZ() && available < needed; z++) {
                for (int x = box.minX(); x <= box.maxX() && available < needed; x++) {
                    var pos = new BlockPos(x, box.bottom(), z);
                    if (pos.distManhattan(box.table()) <= 1 || !level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above())) continue;
                    missing.add(new ExperimentWorkOrder.Cell(pos, benches.defaultBlockState()));
                    available++;
                }
            }
            if (available < needed) return null;
        }
        return new ExperimentWorkOrder.BenchTrial(box.radius(), box.height(), task.id(), List.of(), outer, List.copyOf(missing));
    }

    private static ProjectRequirement nextExperiment(KnowledgeService service, ResearchHistory run) {
        return service.requirements(run).stream().filter(requirement -> requirement.type() == ProjectRequirement.Type.EXPERIMENT
                && requirement.measurement().isEmpty() && !service.requirementMet(run, requirement)).findFirst().orElse(null);
    }

    private static ExperimentWorkOrder.PumpTasks pumpTasks(ProjectDefinition definition) {
        String assembly = null;
        String delivery = null;
        var pumpItem = ForgeRegistries.ITEMS.getKey(FRContents.Items.PROTOTYPE_PUMP.get());
        for (var requirement : definition.allRequirements()) {
            if (requirement.type() != ProjectRequirement.Type.EXPERIMENT) continue;
            if (requirement.results().stream().anyMatch(result -> result.item().equals(pumpItem))) assembly = requirement.id();
            if (requirement.measurement().map(ProjectRequirement.Measurement::type).orElse(null)
                    == ProjectRequirement.Measurement.Type.PUMP_DELIVERY) delivery = requirement.id();
        }
        return delivery == null ? null : new ExperimentWorkOrder.PumpTasks(assembly == null ? "" : assembly, delivery);
    }

    private static boolean readyForCommission(KnowledgeService service, ResearchHistory research, ExperimentWorkOrder.PumpTasks tasks) {
        UUID runId = research.id();
        for (;;) {
            if (service.experimentRequirement(runId, tasks.assembly()).isPresent()
                    || service.experimentRequirement(runId, tasks.delivery()).isPresent()) return true;
            if (!service.advanceStage(runId, research.stageState().current()).succeeded()) return false;
            research = service.state().research().get(runId);
        }
    }

    private boolean preview(ServerLevel level, ExperimentWorkOrder candidate) {
        var box = candidate.footprint();
        if (box.floorY() < level.getMinBuildHeight() || box.top() >= level.getMaxBuildHeight()
                || !allChunksLoaded(level, candidate)
                || occupies(level, box) || !ExperimentTableIndex.occupying(level.dimension(), box, box.table()).isEmpty()) return false;
        for (int i = 0; i < candidate.pumpIndex(); i++) {
            var cell = candidate.layout.get(i);
            if (matches(level, cell)) candidate.paid.add(~i);
            else if (!canPlace(level, cell)) return false;
        }
        for (var pos : operatingPositions(candidate)) {
            if (!ExperimentSite.passable(level, pos) || !ExperimentSite.passable(level, pos.above())) return false;
        }
        var output = tank(level, candidate.sink());
        var pump = candidate.layout.get(candidate.pumpIndex());
        return (output == null || output.storedWater() == 0) && (canPlace(level, pump) || matches(level, pump));
    }

    void rebind(MinecraftServer server) {
        var level = server.getLevel(order.table.dimension());
        var record = tables.get(order.table);
        if (level == null || record == null || !level.hasChunkAt(order.table.pos())
                || !(level.getBlockEntity(order.table.pos()) instanceof ExperimentTableBlockEntity table)
                || !owner.getId().equals(IOwnerTile.getOwner(table))) return;
        order.tableId = record.id;
        order.validate = true;
        wake();
        changed();
        restaff();
    }

    public static Set<UUID> activeTeams() {
        Set<UUID> teams = new HashSet<>();
        for (var workshop : ACTIVE) if (workshop.order.active()) teams.add(workshop.owner.getId());
        return teams;
    }

    public static void tickActive(MinecraftServer server) {
        if (ACTIVE.isEmpty()) return;
        boolean checkpoint = false;
        var iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            var workshop = iterator.next();
            var level = server.getLevel(workshop.order.table.dimension());
            if (level != null) workshop.tick(level);
            checkpoint |= workshop.saveRequested;
            if (!workshop.order.active() && !workshop.order.worldPending && !workshop.saveRequested) iterator.remove();
        }
        int serverTick = server.getTickCount();
        if (checkpoint && serverTick >= nextCheckpointTick) {
            nextCheckpointTick = serverTick + 20;
            for (var workshop : ACTIVE) workshop.saveRequested = false;
            CTeamDataManager.INSTANCE.checkpoint();
        }
    }

    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        ACTIVE.clear();
        CHUNKS.clear();
        DEVICES.clear();
        nextCheckpointTick = 0;
    }

    void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (order.active() && order.wakeAt == Long.MAX_VALUE && (checkedDefinitions != KnowledgeDefinitions.current().revision()
                || knowledge != null && checkedKnowledge != knowledge.state().mutationRevision())) wake();
        if (order.active() && order.validate && now >= order.wakeAt && !validateSite(level)) return;
        if (order.worldPending && !order.cancelled && now >= order.nextPlacementTick) materialize(level, now);
        if (order.bench != null) {
            if (now >= order.wakeAt && order.active()) tickBench(level, now);
            return;
        }
        if (!order.active() || now < order.wakeAt) return;
        refreshResearch(now);
        if (run == null || run.abandoned()) { cancel(); return; }
        if (run.pumpReports().containsKey(order.pumpTasks.delivery())) {
            if (!run.completed()) knowledge.finishResearch(order.run);
            finishIfReady();
            if (order.active()) order.wakeAt = now + 20;
            return;
        }
        if (run.completed()) { finishIfReady(); return; }
        if (!knowledge.runActive(run)) { waitFor("unavailable", now, 20); return; }
        if (!canWork(level, now)) return;
        if (order.cursor < order.constructionEnd()) {
            if (order.operator == null) build(level, now);
            else advanceExisting(level);
            return;
        }
        if (!order.pump) assemble(level, now);
        else pump(now);
    }

    private void refreshResearch(long now) {
        long definitions = com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.current().revision();
        if (knowledge == null || checkedKnowledge < 0) knowledge = KnowledgeService.forTeam(owner, now);
        var state = knowledge.state();
        if (checkedKnowledge == state.mutationRevision() && checkedDefinitions == definitions) return;
        checkedKnowledge = state.mutationRevision();
        checkedDefinitions = definitions;
        run = state.research().get(order.run);
        task = knowledge.experimentRequirement(order.run, order.requirement()).orElse(null);
    }

    private boolean validateSite(ServerLevel level) {
        long now = level.getGameTime();
        var registered = tables.get(order.table);
        if (registered == null || !registered.id.equals(order.tableId)
                || level.hasChunkAt(order.table.pos()) && !(level.getBlockEntity(order.table.pos()) instanceof ExperimentTableBlockEntity)) {
            boolean first = !order.issue.equals("table_missing");
            order.manual = 0;
            waitFor("table_missing", now, 20);
            if (first) restaff();
            return false;
        }
        if (level.hasChunkAt(order.table.pos()) && level.getBlockEntity(order.table.pos()) instanceof ExperimentTableBlockEntity entity
                && !order.tableId.equals(entity.workshopId())) {
            waitFor("table_missing", now, 20);
            return false;
        }
        if (order.bench != null && task != null && order.cursor == order.constructionEnd() && !order.worldPending
                && allChunksLoaded(level, order)) {
            var scan = ExperimentSite.scan(level, order.table.pos(), task.space(), Optional.empty());
            if (scan.lines().stream().anyMatch(line -> line.pauses() && !line.ok())) {
                waitFor("site_unavailable", now, 20);
                return false;
            }
        }
        for (int i = 0; i < order.layout.size(); i++) {
            if (!order.reserved(i)) continue;
            var cell = order.layout.get(i);
            var chunk = chunk(level, cell.pos());
            if (chunk == null || matches(level, cell)) continue;
            if (order.reused(i) || ExperimentConstructionReceipts.has(chunk, order.batch, i) || !canPlace(level, cell)) {
                order.manual = 0;
                waitFor("site_blocked", now, 20, cell.pos().toShortString());
                return false;
            }
        }
        if (order.bench == null && order.cursor == order.constructionEnd() && allChunksLoaded(level, order)) {
            for (BlockPos pos : operatingPositions(order)) {
                if (!ExperimentSite.passable(level, pos) || !ExperimentSite.passable(level, pos.above())) {
                    waitFor("site_blocked", now, 20, pos.toShortString());
                    return false;
                }
            }
        }
        if (!order.issue.isEmpty()) {
            if (order.issue.equals("table_missing")) needsStaffing = true;
            order.issue = "";
            status = Component.empty();
            staffCheck = 0;
            changed();
        }
        order.validate = false;
        return true;
    }

    private boolean canWork(ServerLevel level, long now) {
        if (order.operator != null) {
            var player = level.getServer().getPlayerList().getPlayer(order.operator);
            if (player != null && player.serverLevel() == level && player.distanceToSqr(Vec3.atCenterOf(order.table.pos())) <= 64
                    && allChunksLoaded(level, order)) return true;
            order.manual = 0;
            waitFor("manual", now, 10);
            return false;
        }
        if (!BehaviorSystem.isWorkTime(level)) { waitFor("off_shift", now, 20); return false; }
        if (now >= staffCheck) {
            staffCheck = now + 20;
            if (needsStaffing) {
                needsStaffing = false;
                restaff();
            }
            staffed = ExperimentStaffing.status(owner, level, order.table.pos(), staffing()).working();
        }
        if (!staffed) { waitFor("no_staff", now, 20); return false; }
        return true;
    }

    /** Ordinary assembly runs against the commissioned materials, including while the accepted lab is unloaded. */
    private void tickBench(ServerLevel level, long now) {
        refreshResearch(now);
        if (run == null || run.abandoned()) { cancel(); return; }
        if (run.completed()) { finishIfReady(); return; }
        if (order.validate && !validateSite(level)) return;
        if (order.cursor < order.constructionEnd()) {
            if (canWork(level, now)) {
                if (order.operator == null) build(level, now);
                else advanceExisting(level);
            }
            return;
        }
        if (order.worldPending && allChunksLoaded(level, order)) {
            waitFor("building_pending", now, 20);
            return;
        }
        if (task == null) {
            returnBenchInputs();
            var service = KnowledgeService.forTeam(owner, now);
            service.advanceStage(order.run, run.stageState().current());
            service.finishResearch(order.run);
            if (service.state().research().get(order.run).completed()) { finishIfReady(); return; }
            var next = nextExperiment(service, service.state().research().get(order.run));
            if (next == null) { waitFor("waiting_stage", now, 20); return; }
            var footprint = order.postBox();
            var nextBox = next.space().site().map(site -> ExperimentSite.Box.of(order.table.pos(), site));
            if ((nextBox.isPresent() && !nextBox.get().equals(footprint)) || !allChunksLoaded(level, order)) {
                waitFor("site_unavailable", now, 20);
                return;
            }
            order.bench = order.bench.withTask(next.id());
            order.work = 0;
            order.validate = true;
            invalidateResearch();
            staffingChanged();
            changed();
            return;
        }
        if (!canWork(level, now)) return;
        if (order.bench.inputs().isEmpty() && !task.materials().isEmpty()) {
            var materials = reserveMaterials(task);
            if (materials == null) { waitForStock("missing_assembly"); return; }
            order.bench = order.bench.withInputs(materials.stream().map(Allocated::stack).toList());
            changed();
        }
        if (++order.work < task.duration()) {
            status = text("assembling", order.work, task.duration());
            changed();
            return;
        }
        var selected = selectMaterials(task, order.bench.inputs());
        if (selected == null) {
            returnBenchInputs();
            order.work = 0;
            return;
        }
        var service = KnowledgeService.forTeam(owner, now);
        var settlement = service.settleExperiment(order.run, task.id());
        if (settlement.progress().succeeded()) {
            // Returned tools and products use the same item definitions as the experiment bench.
            ExperimentBenches.productStacks(task).forEach(this::refund);
            selected.stream().filter(Allocated::returns).map(Allocated::stack).forEach(this::refund);
            clearBenchInputs();
            service.advanceStage(order.run, run.stageState().current());
            service.finishResearch(order.run);
            if (service.state().research().get(order.run).completed()) finishIfReady();
            else status = text("trial_recorded");
        } else returnBenchInputs();
        order.work = 0;
        invalidateResearch();
        changed();
    }

    private void returnBenchInputs() {
        order.bench.inputs().forEach(this::refund);
        clearBenchInputs();
    }

    private void clearBenchInputs() {
        if (order.bench.inputs().isEmpty()) return;
        order.bench = order.bench.withInputs(List.of());
        changed();
    }

    private void advanceExisting(ServerLevel level) {
        int before = order.cursor;
        while (order.cursor < order.constructionEnd()) {
            int index = order.cursor;
            var cell = order.layout.get(index);
            if (!order.reserved(index)) {
                if (chunk(level, cell.pos()) == null || !matches(level, cell)) break;
                order.paid.add(~index);
            }
            order.cursor++;
        }
        if (before != order.cursor) {
            order.work = 0;
            order.validate = true;
            changed();
        }
    }

    private void build(ServerLevel level, long now) {
        advanceExisting(level);
        if (order.cursor == order.constructionEnd()) { order.validate = true; changed(); return; }
        if (order.operator == null && order.work < ExperimentWorkOrder.BUILD_TICKS) {
            order.work++;
            changed();
            if (order.work < ExperimentWorkOrder.BUILD_TICKS) return;
        }
        var cell = order.layout.get(order.cursor);
        if (level.hasChunkAt(cell.pos()) && matches(level, cell)) {
            order.paid.add(~order.cursor++);
        } else {
            if (level.hasChunkAt(cell.pos()) && !canPlace(level, cell)) {
                waitFor("site_blocked", now, 20, cell.pos().toShortString());
                return;
            }
            var item = new ItemStack(cell.state().getBlock());
            if (!take(item)) { waitForItem(item); return; }
            order.paid.add(order.cursor++);
            checkpoint();
        }
        order.work = 0;
        status = text("building", order.cursor, order.constructionEnd());
        changed();
    }

    private void assemble(ServerLevel level, long now) {
        int index = order.pumpIndex();
        var cell = order.layout.get(index);
        boolean loaded = level.hasChunkAt(cell.pos());
        boolean reuse = loaded && matches(level, cell);
        if (loaded && !reuse && !canPlace(level, cell)) {
            waitFor("site_blocked", now, 20, cell.pos().toShortString());
            return;
        }
        String assembly = order.pumpTasks.assembly();
        if (!assembly.isEmpty() && run.experiments().getOrDefault(assembly, 0) == 0) {
            if (reuse) { waitFor("site_blocked", now, 20, cell.pos().toShortString()); return; }
            if (task == null) { waitFor("unavailable", now, 20); return; }
            if (order.work < task.duration()) {
                order.work++;
                status = text("assembling", order.work, task.duration());
                changed();
                if (order.work < task.duration()) return;
            }
            var materials = reserveMaterials(task);
            if (materials == null) { waitForStock("missing_assembly"); return; }
            if (!knowledge.settleExperiment(order.run, assembly).progress().succeeded()) {
                materials.stream().map(Allocated::stack).forEach(this::refund);
                invalidateResearch();
                waitFor("waiting_stage", now, 20);
                return;
            }
            materials.stream().filter(Allocated::returns).map(Allocated::stack).forEach(this::refund);
        } else if (!reuse) {
            var replacement = new ItemStack(FRContents.Items.PROTOTYPE_PUMP.get());
            if (!take(replacement)) { waitForItem(replacement); return; }
        }
        order.pump = true;
        order.paid.add(reuse ? ~index : index);
        order.work = 0;
        knowledge.advanceStage(order.run, run.stageState().current());
        invalidateResearch();
        checkpoint();
    }

    private void invalidateResearch() { checkedKnowledge = -1; }

    private record Allocated(ItemStack stack, boolean returns) {}

    private List<Allocated> reserveMaterials(ProjectRequirement requirement) {
        if (requirement.materials().isEmpty()) return List.of();
        var stock = town.createTeamTown().getResourceHolder();
        var candidates = new ArrayList<ItemStack>();
        if (requirement.materials().stream().allMatch(rule -> rule.item().isPresent())) {
            for (var id : requirement.materials().stream().flatMap(rule -> rule.item().stream()).distinct().toList()) {
                var key = new ItemStackResourceKey(ForgeRegistries.ITEMS.getValue(id));
                int count = (int) stock.get(key);
                if (count > 0) candidates.add(key.toItemStack().copyWithCount(count));
            }
        }
        var selection = selectMaterials(requirement, candidates);
        if (selection == null) {
            candidates.clear();
            stock.visitItemStock((key, count) -> candidates.add(key.toItemStack().copyWithCount(count)));
            selection = selectMaterials(requirement, candidates);
        }
        if (selection == null) return null;
        int taken = 0;
        for (var entry : selection) {
            if (!take(entry.stack())) {
                for (int i = 0; i < taken; i++) refund(selection.get(i).stack());
                return null;
            }
            taken++;
        }
        return selection;
    }

    private static List<Allocated> selectMaterials(ProjectRequirement requirement, List<ItemStack> inventory) {
        var rules = new ArrayList<>(requirement.materials());
        rules.sort(Comparator.comparingInt(rule -> rule.item().isPresent() ? 0 : rule.tag().isPresent() ? 1 : 2));
        int[] used = new int[inventory.size()];
        var result = new ArrayList<Allocated>();
        for (var rule : rules) {
            int needed = rule.count();
            for (int i = 0; i < inventory.size() && needed > 0; i++) {
                var stack = inventory.get(i);
                int count = Math.min(stack.getCount() - used[i], needed);
                if (count <= 0 || !rule.matches(stack)) continue;
                result.add(new Allocated(stack.copyWithCount(count), rule.returnOnComplete()));
                used[i] += count;
                needed -= count;
            }
            if (needed != 0) return null;
        }
        return result;
    }

    private void pump(long now) {
        if (order.operator != null && order.manual <= 0) { waitFor("manual", now, 1); return; }
        if (order.operator != null) order.manual--;
        if (task == null || task.measurement().isEmpty()) {
            knowledge.advanceStage(order.run, run.stageState().current());
            invalidateResearch();
            waitFor("unavailable", now, 20);
            return;
        }
        int target = task.measurement().get().targetMb();
        if (order.supply == 0 && order.operator == null) {
            refill();
            if (order.supply == 0) { waitForStock("water"); return; }
        }
        if (order.send(1, target) != 0) {
            status = text("progress", order.delivered, target);
            changed();
        }
        if (order.delivered >= target) {
            knowledge.recordPumpDelivery(order.run, order.pumpTasks.delivery(), new ResearchHistory.PumpReport(order.batch, order.delivered, false));
            knowledge.finishResearch(order.run);
            finishIfReady();
        } else if (order.receiver == ExperimentWorkOrder.CAPACITY) waitForStock("full");
        else if (order.supply == 0 && order.operator != null) waitForStock("water");
    }

    private void refill() {
        var stock = town.createTeamTown().getResourceHolder().getAllResources();
        for (var candidate : stock.entrySet()) {
            if (!(candidate.getKey() instanceof ItemStackResourceKey key) || candidate.getValue() < 1) continue;
            var stack = key.toItemStack();
            var fluid = FluidUtil.getFluidContained(stack).orElse(FluidStack.EMPTY);
            if (fluid.getFluid() != Fluids.WATER || fluid.getAmount() != ExperimentWorkOrder.CAPACITY) continue;
            var result = FluidUtil.tryEmptyContainer(stack, new net.minecraftforge.fluids.capability.templates.FluidTank(ExperimentWorkOrder.CAPACITY),
                    ExperimentWorkOrder.CAPACITY, null, true);
            if (!result.isSuccess() || !take(stack)) continue;
            order.supply = ExperimentWorkOrder.CAPACITY;
            refund(result.getResult());
            changed();
            return;
        }
    }

    private void finishIfReady() {
        var finished = knowledge.state().research().get(order.run);
        if (finished == null || !finished.completed()) { status = text("review"); return; }
        order.complete = true;
        order.operator = null;
        status = text(order.bench == null ? "complete" : "experiment_complete");
        changed();
        restaff();
    }

    void cancel() {
        if (order.bench != null) returnBenchInputs();
        order.cancelled = true;
        order.operator = null;
        order.manual = 0;
        order.worldPending = false;
        status = text("cancelled");
        changed();
        restaff();
    }

    private void waitForItem(ItemStack item) {
        waitingForItem = item;
        waitForStock("missing_item", item.getHoverName(), item.getCount());
    }

    private void waitForStock(String issue, Object... args) {
        waitUntil(issue, Long.MAX_VALUE, args);
    }

    private void waitFor(String issue, long now, int delay, Object... args) {
        waitUntil(issue, now + delay, args);
    }

    private void waitUntil(String issue, long deadline, Object... args) {
        if (!order.issue.equals(issue)) { order.issue = issue; changed(); }
        order.wakeAt = deadline;
        status = text(issue, args);
    }

    private void checkpoint() {
        changed();
        order.worldPending = true;
        if (order.cursor == order.constructionEnd()) order.validate = true;
        order.nextPlacementTick = 0;
        if (owner.isServerBound()) {
            order.persistBeforePlacement = owner.recordState().currentRevision();
            saveRequested = true;
        }
    }

    /** Applies paid units in loaded chunks, skipping cells that cannot be placed on this pass. */
    private void materialize(ServerLevel level, long now) {
        if (owner.isServerBound() && owner.recordState().persistedRevision() < order.persistBeforePlacement) return;
        int end = order.pump ? order.layout.size() : order.cursor;
        int budget = 8;
        boolean retryLoaded = false;
        for (int index = order.applied.nextClearBit(0); index < end; index = order.applied.nextClearBit(index + 1)) {
            if (!order.paid(index)) {
                order.applied.set(index);
                continue;
            }
            var cell = order.layout.get(index);
            var chunk = chunk(level, cell.pos());
            if (chunk == null) continue;
            if (ExperimentConstructionReceipts.has(chunk, order.batch, index)) {
                order.applied.set(index);
                continue;
            }
            if (matches(level, cell)) {
                // A matching unit was supplied in the world after this order paid for it.
                order.paid.remove(Integer.valueOf(index));
                order.paid.add(~index);
                refund(constructionItem(index));
                order.applied.set(index);
                continue;
            }
            if (budget == 0) break;
            if (!canPlace(level, cell) || !cell.state().canSurvive(level, cell.pos())
                    || !level.getEntitiesOfClass(ServerPlayer.class, new AABB(cell.pos())).isEmpty()
                    || cell.upper() != null && !level.getEntitiesOfClass(ServerPlayer.class, new AABB(cell.pos().above())).isEmpty()) {
                retryLoaded = true;
                continue;
            }
            budget--;
            if (placePaidCell(level, chunk, cell, index)) order.applied.set(index);
            else retryLoaded = true;
        }
        order.worldPending = order.applied.nextClearBit(0) < end;
        if (!order.worldPending && order.bench != null && end == order.constructionEnd()) order.validate = true;
        order.nextPlacementTick = budget == 0 ? now + 1 : retryLoaded ? now + 20 : Long.MAX_VALUE;
    }

    private boolean placePaidCell(ServerLevel level, LevelChunk chunk, ExperimentWorkOrder.Cell cell, int index) {
        order.writingBlocks = true;
        try {
            var old = level.getBlockState(cell.pos());
            if (!level.setBlock(cell.pos(), cell.state(), Block.UPDATE_CLIENTS)) return false;
            if (cell.upper() != null && !level.setBlock(cell.pos().above(), cell.upper(), Block.UPDATE_CLIENTS)) {
                level.setBlock(cell.pos(), old, Block.UPDATE_CLIENTS);
                return false;
            }
            ExperimentConstructionReceipts.set(chunk, owner.getId(), order.batch, index);
            level.updateNeighborsAt(cell.pos(), cell.state().getBlock());
            return true;
        } finally {
            order.writingBlocks = false;
        }
    }

    boolean retainsReceipt(UUID batch) { return order != null && order.batch.equals(batch); }

    /** Settles a finished or cancelled order once its original site can be reconciled. */
    boolean release(MinecraftServer server) {
        if (order == null || order.active()) return false;
        if (order.bench != null && order.paid.stream().noneMatch(index -> index >= 0)) {
            retire();
            return true;
        }
        var level = server.getLevel(order.table.dimension());
        if (level == null || !allChunksLoaded(level, order)) { status = text("pending"); return false; }
        var source = order.bench == null ? tank(level, order.source()) : null;
        var sink = order.bench == null ? tank(level, order.sink()) : null;
        if (order.supply > 0 && source == null || order.receiver > 0 && sink == null) { status = text("pending"); return false; }
        for (int index : order.paid) {
            if (index < 0) continue;
            var cell = order.layout.get(index);
            var chunk = chunk(level, cell.pos());
            boolean applied = ExperimentConstructionReceipts.has(chunk, order.batch, index);
            if (!applied && !order.cancelled) { status = text("pending"); return false; }
        }
        for (int index : order.paid) {
            if (index < 0) continue;
            var cell = order.layout.get(index);
            var chunk = chunk(level, cell.pos());
            boolean applied = ExperimentConstructionReceipts.has(chunk, order.batch, index);
            if (!applied) {
                refund(constructionItem(index));
            }
            // Keep the receipt until the retired order is durable.
        }
        if (source != null) source.restoreWater(order.supply);
        if (sink != null) sink.restoreWater(order.receiver);
        retire();
        refreshTank(source);
        refreshTank(sink);
        return true;
    }

    private void retire() {
        index(false);
        order = null;
        run = null;
        task = null;
        invalidateResearch();
        status = Component.empty();
        changed();
    }

    private ItemStack constructionItem(int index) {
        return new ItemStack(order.bench == null && index == order.pumpIndex() ? FRContents.Items.PROTOTYPE_PUMP.get()
                : order.layout.get(index).state().getBlock().asItem());
    }

    private boolean take(ItemStack stack) {
        return town.createTeamTown().getActionExecutorHandler().execute(new ItemStackAction(stack, ResourceActionType.COST,
                ResourceActionMode.ATTEMPT)).allModified();
    }

    private void refund(ItemStack stack) {
        if (stack.isEmpty()) return;
        var left = town.createTeamTown().getActionExecutorHandler().execute(new ItemStackAction(stack,
                ResourceActionType.ADD, ResourceActionMode.MAXIMIZE)).itemStackLeft();
        if (!left.isEmpty()) refunds.add(left);
        changed();
    }

    private void collectRefunds(ServerPlayer player) {
        if (refunds.isEmpty()) return;
        for (var stack : refunds) player.getInventory().placeItemBackInInventory(stack);
        refunds.clear();
        changed();
    }

    private static boolean matches(ServerLevel level, ExperimentWorkOrder.Cell cell) {
        var state = level.getBlockState(cell.pos());
        if (cell.upper() != null) return state.is(cell.state().getBlock())
                && state.getValue(DoorBlock.FACING) == cell.state().getValue(DoorBlock.FACING)
                && state.getValue(DoorBlock.HALF) == cell.state().getValue(DoorBlock.HALF)
                && level.getBlockState(cell.pos().above()).is(cell.upper().getBlock())
                && level.getBlockState(cell.pos().above()).getValue(DoorBlock.HALF) == cell.upper().getValue(DoorBlock.HALF);
        if (cell.state().is(Blocks.COBBLESTONE))
            return state.isCollisionShapeFullBlock(level, cell.pos()) && level.getBlockEntity(cell.pos()) == null;
        return state == cell.state();
    }

    /** Automatic construction only fills air, including both halves of a door. */
    private static boolean canPlace(ServerLevel level, ExperimentWorkOrder.Cell cell) {
        return level.isEmptyBlock(cell.pos())
                && (cell.upper() == null || level.isEmptyBlock(cell.pos().above()));
    }

    private static List<BlockPos> operatingPositions(ExperimentWorkOrder candidate) {
        return List.of(candidate.pos(1,0,0), candidate.pos(-1,0,-2), candidate.pos(0,0,-2), candidate.pos(1,0,-2),
                candidate.pos(-2,0,0), candidate.pos(-1,0,2), candidate.pos(1,0,1), candidate.pos(2,0,2),
                candidate.pos(2,0,4));
    }

    private static boolean allChunksLoaded(ServerLevel level, ExperimentWorkOrder candidate) {
        var box = candidate.footprint();
        return level.hasChunksAt(box.minX() - 1, box.floorY(), box.minZ() - 1, box.maxX() + 1, box.top(), box.maxZ() + 1);
    }

    private static LevelChunk chunk(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static void refreshTank(ExperimentTankBlock.Entity tank) { if (tank != null) tank.refreshAccess(); }

    private static ExperimentTankBlock.Entity tank(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof ExperimentTankBlock.Entity tank ? tank : null;
    }

    public static boolean controlled(ServerLevel level, BlockPos pos) {
        return !DEVICES.isEmpty() && DEVICES.containsKey(GlobalPos.of(level.dimension(), pos));
    }

    /** Bound tanks draw their world interaction from the same quantities the researchers use. */
    public static Optional<InteractionResult> useTank(ServerLevel level, BlockPos pos, ServerPlayer player, InteractionHand hand) {
        var workshop = DEVICES.get(GlobalPos.of(level.dimension(), pos));
        if (workshop == null) return Optional.empty();
        if (CTeamDataManager.get(player) != workshop.owner) return Optional.of(InteractionResult.FAIL);
        var order = workshop.order;
        boolean supply = order.source().equals(pos);
        if (!supply && !order.sink().equals(pos)) return Optional.empty();
        IFluidHandler handler = new IFluidHandler() {
            public int getTanks() { return 1; }
            public FluidStack getFluidInTank(int ignored) { return new FluidStack(Fluids.WATER, supply ? order.supply : order.receiver); }
            public int getTankCapacity(int ignored) { return ExperimentWorkOrder.CAPACITY; }
            public boolean isFluidValid(int ignored, FluidStack resource) { return supply && resource.getFluid() == Fluids.WATER; }
            public int fill(FluidStack stack, FluidAction action) {
                int accepted = isFluidValid(0, stack) ? Math.min(stack.getAmount(), ExperimentWorkOrder.CAPACITY - order.supply) : 0;
                if (action.execute() && accepted > 0) {
                    order.supply += accepted;
                    workshop.changed();
                    workshop.wake();
                }
                return accepted;
            }
            public FluidStack drain(FluidStack stack, FluidAction action) {
                return stack.getFluid() == Fluids.WATER ? drain(stack.getAmount(), action) : FluidStack.EMPTY;
            }
            public FluidStack drain(int maximum, FluidAction action) {
                int amount = Math.min(maximum, supply ? order.supply : order.receiver);
                if (action.execute() && amount > 0) {
                    if (supply) order.supply -= amount;
                    else order.receiver -= amount;
                    workshop.changed();
                    workshop.wake();
                }
                return new FluidStack(Fluids.WATER, amount);
            }
        };
        return Optional.of(FluidUtil.interactWithFluidHandler(player, hand, handler) ? InteractionResult.CONSUME : InteractionResult.PASS);
    }

    @SubscribeEvent
    public static void rightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND) return;
        var level = player.serverLevel();
        var workshop = DEVICES.get(GlobalPos.of(level.dimension(), event.getPos()));
        if (workshop == null || !workshop.order.crank().equals(event.getPos())) return;
        var order = workshop.order;
        if (!(level.getBlockEntity(event.getPos()) instanceof HandCrankBlockEntity crank)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (order.active() && player.getUUID().equals(order.operator)) {
            crank.turn(player.isShiftKeyDown());
            order.manual = 10;
            workshop.wake();
        }
    }

    /** A manual builder submits one real placement at the next blueprinted cell. */
    @SubscribeEvent
    public static void buildByHand(net.minecraftforge.event.level.BlockEvent.EntityPlaceEvent event) {
        if (CHUNKS.isEmpty() || !(event.getEntity() instanceof ServerPlayer player)) return;
        var level = player.serverLevel();
        var pos = event.getPos();
        var workshops = CHUNKS.get(key(level.dimension(), pos.getX() >> 4, pos.getZ() >> 4));
        if (workshops == null) return;
        for (var workshop : workshops) {
            var order = workshop.order;
            if (!order.active() || !player.getUUID().equals(order.operator) || order.cursor >= order.constructionEnd()) continue;
            while (order.cursor < order.constructionEnd() && order.reserved(order.cursor)) order.cursor++;
            if (order.cursor >= order.constructionEnd()) return;
            var cell = order.layout.get(order.cursor);
            if (!cell.pos().equals(pos) || !matches(level, cell)) continue;
            // The player supplies this block. It is an existing cell and creates no refundable town payment.
            order.paid.add(~order.cursor++);
            order.work = 0;
            workshop.changed();
            workshop.wake();
        }
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("gui.frostedresearch.commission." + key, args);
    }
}
