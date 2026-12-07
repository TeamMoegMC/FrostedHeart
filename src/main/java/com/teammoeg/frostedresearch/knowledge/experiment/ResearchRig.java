package com.teammoeg.frostedresearch.knowledge.experiment;

import com.mojang.serialization.Codec;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.furnace.ControlledFiringRecipe;
import com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceBlockEntity;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.state.ResearchHistory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.LivingEntity;

import java.util.*;

/** Inventory and physical evidence owned by one staffed run, until the natural chunks receive them. */
final class ResearchRig {
    static final Codec<ResearchRig> CODEC = CompoundTag.CODEC.xmap(ResearchRig::read, ResearchRig::write);
    private record Cell(BlockPos pos, BlockState state, String role) { }
    private final List<Cell> cells = new ArrayList<>();
    private final Map<BlockPos, ItemStack> toPlace = new LinkedHashMap<>();
    private final Map<BlockPos, ItemStack> toSupply = new LinkedHashMap<>();
    List<ExperimentBenches.Use> benchHolds = List.of();
    private int duration, target, initialWater, received, heatLeft;
    private int rate;
    private UUID reportBatch;
    private int fieldStart;
    private ResourceLocation recipe;
    private int temperature;
    private ItemStack sample = ItemStack.EMPTY, firedInput = ItemStack.EMPTY;
    private int bucketsIn, bucketsOut;
    private boolean finished, manual, fieldOnly = true;
    private long waterWork; // Numerator in mB * ticks-per-bucket. One staffed tick contributes 1,000.
    private boolean cancelled, physicalResult;
    private int actualHeat;
    private transient long[] chunks;

    private boolean anyChunkPresent(ServerLevel level) {
        if (cells.isEmpty()) return true;
        if (chunks == null) chunks = cells.stream().mapToLong(cell -> net.minecraft.world.level.ChunkPos.asLong(cell.pos)).distinct().toArray();
        for (long chunk : chunks) if (level.getChunkSource().getChunkNow(net.minecraft.world.level.ChunkPos.getX(chunk), net.minecraft.world.level.ChunkPos.getZ(chunk)) != null) return true;
        return false;
    }

    int duration() { return duration; }
    boolean manual() { return manual; }
    boolean readyToCheck() { return toPlace.isEmpty(); }
    private boolean pumping() { return target > 0; }
    boolean assembly() { return target == 0 && recipe == null; }

    /** Capture only layout items actually taken, or devices verified and reserved in loaded chunks. */
    static ResearchRig prepare(ServerLevel level, TeamDataHolder team, ExperimentPreparation prep, ProjectRequirement definition) {
        var rig = new ResearchRig();
        var rotation = ExperimentSitePlan.rotation(prep.orientation);
        var benchInputs = new ArrayList<ItemStack>();
        for (var pending : prep.pending) {
            var unit = prep.units.get(pending.unit());
            if (unit.kind() == ExperimentSitePlan.Kind.APPARATUS && definition.apparatus().filter(rigDefinition -> unit.index() >= 0
                    && unit.index() < rigDefinition.placements().size() && BuiltInRegistries.ITEM.getKey(pending.stack().getItem())
                    .equals(rigDefinition.placements().get(unit.index()).item())).isEmpty()) return null;
            if (unit.kind() == ExperimentSitePlan.Kind.ITEM) {
                if (unit.index() >= definition.materials().size() || !definition.materials().get(unit.index()).matches(pending.stack())) return null;
                benchInputs.add(pending.stack());
                continue;
            }
            if (!(pending.stack().getItem() instanceof net.minecraft.world.item.BlockItem block)) return null;
            var state = block.getBlock().defaultBlockState();
            if (unit.kind() != ExperimentSitePlan.Kind.APPARATUS) {
                if (unit.kind() == ExperimentSitePlan.Kind.DOOR) {
                    state = state.setValue(DoorBlock.FACING, unit.facing().getOpposite());
                    rig.cells.add(new Cell(unit.pos().above(), state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), "upper"));
                }
                rig.cells.add(new Cell(unit.pos(), state, unit.kind() == ExperimentSitePlan.Kind.BENCH ? "bench" : "construction"));
            }
            rig.toPlace.put(unit.pos(), pending.stack());
        }
        if (definition.apparatus().isEmpty()) {
            // Only newly paid benches are virtual. Existing benches with a player's items need a real lock first.
            var benches = rig.cells.stream().filter(c -> c.role.equals("bench")).toList();
            if (benchInputs.size() > benches.size()) return null;
            var virtual = new ArrayList<ExperimentBenches.Found>();
            for (int i = 0; i < benches.size(); i++) {
                var pos = benches.get(i).pos;
                var stack = i < benchInputs.size() ? benchInputs.get(i) : ItemStack.EMPTY;
                virtual.add(new ExperimentBenches.Found(pos, stack, ExperimentBenches.Problem.NONE));
                if (!stack.isEmpty()) rig.toSupply.put(pos, stack);
            }
            var benchPlan = ExperimentBenches.plan(definition, virtual);
            if (!benchPlan.ready()) return null;
            rig.benchHolds = benchPlan.held();
            rig.duration = definition.duration();
            return rig;
        }
        if (!benchInputs.isEmpty()) return null;
        var specification = definition.apparatus().get();
        for (var part : specification.placements())
            rig.cells.add(new Cell(prep.pos.offset(part.offset().rotate(rotation)), part.state().rotate(rotation), part.role()));
        if (specification.firing().isPresent()) {
            var firing = specification.firing().get();
            rig.recipe = firing.recipe();
            rig.temperature = firing.temperature();
            rig.duration = firing.ticks();
        } else {
            var measure = definition.measurement().orElseThrow();
            rig.target = measure.targetMb();
            rig.rate = measure.researcherTicksPerBucket();
            if (rig.rate <= 0 || (long)rig.rate * rig.target > (long)Integer.MAX_VALUE * 1000) return null;
            rig.duration = (int)(((long) rig.target * rig.rate + 999) / 1000);
        }
        for (var cell : rig.cells) {
            if (rig.toPlace.containsKey(cell.pos) || cell.role.equals("upper")) continue;
            if (!level.hasChunkAt(cell.pos) || level.getBlockState(cell.pos) != cell.state) return null;
            if (level.getBlockEntity(cell.pos) instanceof ExperimentTankBlock.Entity tank) {
                if (tank.reserved()) return null;
                if (cell.role.equals("source")) rig.initialWater = tank.amount();
                if (cell.role.equals("receiver")) rig.received = tank.amount();
            }
            if (level.getBlockEntity(cell.pos) instanceof PrototypePumpBlockEntity pump) {
                if (!pump.availableForWork(team.getId(), prep.run, prep.requirement)) return null;
                rig.reportBatch = pump.fieldBatch();
                rig.fieldStart = pump.fieldDelivery();
                rig.waterWork = (long)rig.fieldStart * rig.rate;
            }
            if (level.getBlockEntity(cell.pos) instanceof ControlledFurnaceBlockEntity furnace && !furnace.availableForWork(team.getId())) return null;
        }
        if (rig.pumping() && !rig.connectedPump()) return null;
        if (!rig.pumping() && (!rig.cell("furnace").state.is(FRContents.Blocks.CONTROLLED_FURNACE.get()) || rig.firing(level).isEmpty())) return null;
        for (var cell : rig.cells) if (!rig.toPlace.containsKey(cell.pos) && level.hasChunkAt(cell.pos))
            rig.bind(level, cell, team.getId(), prep.pos, prep.authorization);
        return rig;
    }

    private Optional<ControlledFiringRecipe> firing(ServerLevel level) {
        return level.getRecipeManager().byKey(recipe).filter(ControlledFiringRecipe.class::isInstance).map(ControlledFiringRecipe.class::cast);
    }

    private Cell cell(String role) { return cells.stream().filter(c -> c.role.equals(role)).findFirst().orElseThrow(); }

    private boolean connectedPump() {
        var pump = cell("pump");
        if (!pump.state.is(FRContents.Blocks.FLUID_PROTOTYPE.get()) || !pump.state.getValue(PrototypeTuyereBlock.PUMP)) return false;
        var face = pump.state.getValue(PrototypeTuyereBlock.FACING);
        var shaft = PrototypeTuyereBlock.shaft(pump.state);
        var crank = cell("crank");
        return cell("source").pos.equals(pump.pos.relative(face.getOpposite())) && cell("receiver").pos.equals(pump.pos.relative(face))
                && cell("source").state.is(FRContents.Blocks.EXPERIMENT_TANK.get()) && cell("receiver").state.is(FRContents.Blocks.EXPERIMENT_TANK.get())
                && crank.pos.equals(pump.pos.relative(shaft)) && crank.state.is(com.simibubi.create.AllBlocks.HAND_CRANK.get())
                && crank.state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING) == shaft;
    }

    private void bind(ServerLevel level, Cell cell, UUID team, BlockPos table, UUID session) {
        var entity = level.getBlockEntity(cell.pos);
        if (entity instanceof ExperimentTankBlock.Entity tank) tank.reserve(team, table, session);
        if (entity instanceof PrototypePumpBlockEntity pump) pump.reserve(team, table, session);
        if (entity instanceof ControlledFurnaceBlockEntity furnace) furnace.reserve(team, table, session);
    }

    private static boolean ownsDevice(ServerLevel level, Cell cell, UUID session) {
        return switch (cell.role) {
            case "pump" -> level.getBlockEntity(cell.pos) instanceof PrototypePumpBlockEntity pump && pump.owned(session);
            case "source", "receiver" -> level.getBlockEntity(cell.pos) instanceof ExperimentTankBlock.Entity tank && tank.owned(session);
            case "furnace" -> level.getBlockEntity(cell.pos) instanceof ControlledFurnaceBlockEntity furnace && furnace.reservedBy(session);
            default -> true;
        };
    }

    /** Materialize paid work as chunks return. Never load a chunk or replace another build. */
    private boolean materialize(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        if (!anyChunkPresent(level)) return true;
        int budget = ExperimentPreparations.LAND_PER_TICK;
        for (var cell : cells) {
            if (!level.hasChunkAt(cell.pos)) continue;
            var stock = toPlace.get(cell.pos);
            if (stock == null) {
                if (cell.role.equals("upper")) continue;
                if (level.getBlockState(cell.pos) != cell.state) return false;
                if (!cell.role.equals("construction") && !ownsDevice(level, cell, run.session)) return false;
                continue;
            }
            if (budget-- <= 0) return false;
            if (!install(level, team, run, cell)) return false;
        }
        return true;
    }

    /** Called only for a loaded cell whose block item this run actually holds. */
    private boolean install(ServerLevel level, TeamDataHolder team, ExperimentRun run, Cell cell) {
        boolean door = cell.state.getBlock() instanceof DoorBlock;
        // Physical placement can notify all neighbors. Wait for the adjacent columns before invoking the block API.
        for (int dx = -1; dx <= 1; dx += 2) for (int dz = -1; dz <= 1; dz += 2)
            if (level.getChunkSource().getChunkNow((cell.pos.getX()+dx) >> 4, (cell.pos.getZ()+dz) >> 4) == null) return false;
        if (!level.isEmptyBlock(cell.pos) || door && !level.isEmptyBlock(cell.pos.above()) || !cell.state.canSurvive(level, cell.pos)) return false;
        if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(cell.pos).expandTowards(0, door ? 1 : 0, 0), LivingEntity::isAlive).isEmpty()) return false;
        if (!level.setBlock(cell.pos, cell.state, door ? Block.UPDATE_CLIENTS : Block.UPDATE_ALL)) return false;
        if (door) level.setBlock(cell.pos.above(), cell.state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        toPlace.remove(cell.pos);
        bind(level, cell, team.getId(), run.pos, run.session);
        if (cell.role.equals("bench") && level.getBlockEntity(cell.pos) instanceof ExperimentBenchBlockEntity bench) {
            var supplied = toSupply.remove(cell.pos);
            if (supplied != null) bench.receive(supplied);
            run.authorizedBenches.stream().filter(use -> use.pos().equals(cell.pos)).findFirst().ifPresent(use ->
                    bench.lock(run.pos, run.session, use.role() == ExperimentBenches.Role.MATERIAL ? ExperimentBenchBlockEntity.Kind.SUPPLY : ExperimentBenchBlockEntity.Kind.PRODUCT));
        }
        ExperimentRunClock.changed(team);
        return true;
    }

    String advance(ServerLevel level, TeamDataHolder team, ExperimentRun run, ProjectRequirement definition, int dt) {
        if (!materialize(level, team, run)) return "rig_obstructed";
        if (manual) return "rig_manual";
        if (assembly()) {
            if (definition.type() != ProjectRequirement.Type.EXPERIMENT || definition.measurement().isPresent()) return "unavailable";
            run.progress = Math.min(duration, run.progress + dt);
        } else if (pumping()) {
            if (definition.apparatus().isEmpty() || definition.measurement().map(ProjectRequirement.Measurement::targetMb).orElse(-1) != target) return "unavailable";
            int current = deliveredMb();
            String supply = supplyWater(level, team, run);
            if (!supply.isEmpty()) return supply;
            int available = Math.min(target, current + Math.min(sourceAmount(run), 1000 - receiverAmount(run)));
            waterWork = Math.min((long) available * rate, waterWork + (long) dt * 1000);
            showWater(run);
            if (deliveredMb() > current) fieldOnly = false;
        } else {
            if (physicalResult || run.progress >= duration) return "";
            actualHeat = 0;
            if (definition.apparatus().flatMap(ProjectRequirement.Apparatus::firing).filter(f -> f.recipe().equals(recipe)).isEmpty()) return "unavailable";
            if (sample.isEmpty()) {
                var firing = firing(level).orElse(null);
                if (firing == null) return "unavailable";
                sample = ExperimentSiteSupply.take(team, stack -> firing.matches(stack, temperature), 1);
            }
            if (sample.isEmpty()) return "rig_sample";
            while (run.progress < duration) {
                if (heatLeft == 0) {
                    var fuel = ExperimentSiteSupply.take(team, ControlledFurnaceBlockEntity::isFuel, 1);
                    if (fuel.isEmpty()) return "rig_fuel";
                    heatLeft = ControlledFurnaceBlockEntity.burnTime(fuel);
                    ExperimentPreparations.giveBack(team, level, run.pos, fuel.getCraftingRemainingItem());
                }
                if (dt == 0) break;
                dt -= burn(run, dt);
            }
        }
        return "";
    }

    /** Use the lit charge, stopping the timer at its setpoint even if the fuel burns longer. */
    private int burn(ExperimentRun run, int ticks) {
        int burnt = Math.min(ticks, heatLeft);
        heatLeft -= burnt;
        run.progress += Math.min(burnt, duration - run.progress);
        return burnt;
    }

    /** Between shifts only a real, loaded furnace can burn the charge it already holds. */
    boolean burnLoaded(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        if (recipe == null || manual || physicalResult || heatLeft == 0) return false;
        var oven = cell("furnace");
        var pos = oven.pos;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return false;
        if (toPlace.containsKey(pos)) {
            install(level, team, run, oven); // Deliver the furnace already paid for while this chunk was away.
            return false;
        }
        if (!(chunk.getBlockEntity(pos) instanceof ControlledFurnaceBlockEntity furnace)
                || !furnace.reservedBy(run.session)) return false;
        long elapsed = level.getGameTime() - Math.max(run.syncTime, furnace.loadedAt());
        if (elapsed <= 0) return false;
        if (run.progress < duration) actualHeat = 0;
        burn(run, (int)Math.min(elapsed, ExperimentTableBlockEntity.CHECK_INTERVAL));
        if (actualHeat == 0 && (heatLeft == 0 || run.progress == duration)) {
            actualHeat = run.progress;
            run.progress = duration; // Stopped now. The researcher inspects the actual firing on return.
        }
        return true;
    }

    boolean awaitingInspection(ExperimentRun run) { return run.progress == duration && actualHeat > 0 && !physicalResult; }

    private int sourceAmount(ExperimentRun run) { return initialWater + 1000 * bucketsIn - (deliveredMb() - fieldStart); }
    private int receiverAmount(ExperimentRun run) { return received + (deliveredMb() - fieldStart) - 1000 * bucketsOut; }

    /** Exchange a real warehouse container only at an empty source or full receiver. */
    private String supplyWater(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        if (deliveredMb() >= target) return "";
        if (receiverAmount(run) == 1000) {
            if (ExperimentSiteSupply.take(team, stack -> stack.is(Items.BUCKET), 1).isEmpty()) return "rig_empty_bucket";
            bucketsOut++;
            ExperimentPreparations.giveBack(team, level, run.pos, new ItemStack(Items.WATER_BUCKET));
        }
        if (sourceAmount(run) == 0) {
            if (ExperimentSiteSupply.take(team, stack -> stack.is(Items.WATER_BUCKET), 1).isEmpty()) return "rig_water";
            bucketsIn++;
            ExperimentPreparations.giveBack(team, level, run.pos, new ItemStack(Items.BUCKET));
        }
        return "";
    }

    int deliveredMb() { return pumping() ? (int)(waterWork / rate) : 0; }
    int targetMb() { return target; }

    private void showWater(ExperimentRun run) {
        run.progress = deliveredMb() >= target ? duration : (int)(waterWork / 1000);
    }

    /** Called by the real Create pump while its side shaft is turning. */
    void pump(ServerLevel level, TeamDataHolder team, ExperimentRun run, int allowance) {
        if (!manual || run.outcome != ExperimentRun.Outcome.NONE || !run.reason.equals("rig_manual")) return;
        var source = cell("source").pos;
        var receiver = cell("receiver").pos;
        if (!level.hasChunkAt(source) || !level.hasChunkAt(receiver)
                || !(level.getBlockEntity(source) instanceof ExperimentTankBlock.Entity from)
                || !(level.getBlockEntity(receiver) instanceof ExperimentTankBlock.Entity to)) return;
        int sent = from.pumpInto(to, run.session, Math.min(allowance, target - deliveredMb()));
        if (sent > 0) {
            waterWork = Math.min((long)target * rate, waterWork + (long)sent * rate);
            showWater(run);
            ExperimentRunClock.changed(team);
        }
    }

    boolean submit(ServerLevel level, KnowledgeService service, ExperimentRun run, ProjectRequirement definition) {
        if (pumping()) {
            var history = service.state().research().get(run.run);
            var previous = history == null ? null : history.pumpReports().get(run.requirement);
            var reportId = reportBatch == null ? run.session : reportBatch;
            return previous != null ? previous.batch().equals(reportId) : service.recordPumpDelivery(run.run, run.requirement,
                    new ResearchHistory.PumpReport(reportId, deliveredMb(), fieldOnly)).succeeded();
        }
        // Match the physical furnace's deterministic first eligible recipe at the actual stopping time.
        if (!physicalResult) {
            if (actualHeat == 0) actualHeat = run.progress;
            var product = level.getRecipeManager().getAllRecipesFor(FRContents.Recipes.CONTROLLED_FIRING.get()).stream()
                .filter(r -> r.matches(sample, temperature) && ControlledFiringRecipe.matchesDuration(actualHeat, r.duration(), r.durationMax()))
                .min(Comparator.comparing(r -> r.id().toString()));
            firedInput = sample.copy();
            sample = product.map(ControlledFiringRecipe::result).orElse(sample);
        }
        if (sample.isEmpty()) return false;
        var evidence = ItemRetrieval.sample(sample, new LinkedHashMap<>(), new Observation.Source("staffed_firing", Optional.empty(),
                Optional.of(service.teamId()), Optional.of(level.dimension().location()), Optional.of(cell("furnace").pos)));
        return definition.observation().filter(task -> !task.teamCurrentRun() && !task.acceptRecorded() && task.condition().matches(evidence)).isPresent()
                && service.recordObservationTask(run.run, run.requirement).succeeded();
    }

    /** Retire each original endpoint once when its own chunk arrives. Applied tanks stay locked until both have landed. */
    boolean land(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        if (finished) return true;
        if (!anyChunkPresent(level)) return false;
        boolean changed = false;
        int budget = ExperimentPreparations.LAND_PER_TICK;
        for (var it = cells.iterator(); it.hasNext() && budget > 0;) {
            var cell = it.next();
            var chunk = level.getChunkSource().getChunkNow(cell.pos.getX() >> 4, cell.pos.getZ() >> 4);
            if (chunk == null) continue;
            if (!cancelled && toPlace.containsKey(cell.pos) && !install(level, team, run, cell)) continue;
            var entity = chunk.getBlockEntity(cell.pos);
            if (entity instanceof ExperimentTankBlock.Entity tank && tank.owned(run.session)) {
                tank.land(run.session, cell.role.equals("source") ? sourceAmount(run) : receiverAmount(run));
            } else if (entity instanceof ControlledFurnaceBlockEntity furnace && furnace.reservedBy(run.session)) {
                if (manual) { collectFurnace(furnace, run); manual = false; }
                if (!sample.isEmpty()) {
                    furnace.landTrial(team.getId(), sample, firedInput, temperature, actualHeat, heatLeft);
                    sample = ItemStack.EMPTY;
                }
                furnace.release(run.session);
            } else if (entity instanceof PrototypePumpBlockEntity pump) pump.release(run.session);
            it.remove();
            budget--;
            changed = true;
        }
        if (changed) {
            chunks = null;
            ExperimentRunClock.changed(team);
        }
        if (!cells.isEmpty()) return false;
        if (!sample.isEmpty()) ExperimentPreparations.giveBack(team, level, run.pos, sample);
        sample = ItemStack.EMPTY;
        finished = true;
        ExperimentRunClock.changed(team);
        return true;
    }

    boolean deliveredAll() { return finished; }

    void cancel(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        cancelled = true;
        for (var stack : toSupply.values()) ExperimentPreparations.giveBack(team, level, run.pos, stack);
        toSupply.clear();
        for (var stack : toPlace.values()) ExperimentPreparations.giveBack(team, level, run.pos, stack);
        toPlace.clear();
    }

    /** Transfer the live containers or the real heated specimen before switching the only progress writer. */
    boolean handOver(ServerLevel level, TeamDataHolder team, ExperimentRun run, BlockPos device) {
        if (assembly() || !cell(pumping() ? "pump" : "furnace").pos.equals(device) || !materialize(level, team, run)) return false;
        for (var cell : cells) if (!level.hasChunkAt(cell.pos)) return false;
        if (pumping()) {
            if (!(level.getBlockEntity(cell("source").pos) instanceof ExperimentTankBlock.Entity src)
                    || !(level.getBlockEntity(cell("receiver").pos) instanceof ExperimentTankBlock.Entity dst)
                    || !src.owned(run.session) || !dst.owned(run.session)) return false;
            if (!manual && !supplyWater(level, team, run).isEmpty()) return false;
            src.apply(run.session, sourceAmount(run));
            dst.apply(run.session, receiverAmount(run));
        } else {
            if (!(level.getBlockEntity(device) instanceof ControlledFurnaceBlockEntity furnace) || !furnace.reservedBy(run.session)) return false;
            if (manual) collectFurnace(furnace, run);
            else {
                if (sample.isEmpty() || physicalResult) return false;
                firedInput = sample.copy();
                furnace.operate(run.session, sample, temperature, duration, awaitingInspection(run) ? actualHeat : run.progress, heatLeft);
                if (awaitingInspection(run)) furnace.stop();
                sample = ItemStack.EMPTY;
                heatLeft = 0;
            }
        }
        manual = !manual;
        return true;
    }

    private void collectFurnace(ControlledFurnaceBlockEntity furnace, ExperimentRun run) {
        var work = furnace.handBack(run.session);
        sample = work.sample();
        heatLeft = work.fuel();
        physicalResult = work.stopped();
        actualHeat = physicalResult ? work.heated() : 0;
        run.progress = physicalResult ? duration : work.heated();
    }

    /** A stopped physical furnace supplies its actual product to the same observation check. */
    void observeManualFurnace(ServerLevel level, ExperimentRun run) {
        if (!manual || pumping()) return;
        var pos = cell("furnace").pos;
        if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof ControlledFurnaceBlockEntity furnace
                && furnace.reservedBy(run.session) && !furnace.running()) {
            collectFurnace(furnace, run);
            manual = false;
        }
    }

    private CompoundTag write() {
        var out = new CompoundTag();
        var list = new ListTag();
        for (var cell : cells) {
            var entry = new CompoundTag();
            entry.putLong("pos", cell.pos.asLong());
            entry.putString("role", cell.role);
            entry.put("state", NbtUtils.writeBlockState(cell.state));
            var stock = toPlace.get(cell.pos);
            if (stock != null) entry.put("stock", stock.save(new CompoundTag()));
            var supply = toSupply.get(cell.pos);
            if (supply != null) entry.put("supply", supply.save(new CompoundTag()));
            list.add(entry);
        }
        out.put("cells", list);
        out.putInt("duration", duration);
        out.putBoolean("finished", finished);
        out.putBoolean("cancelled", cancelled);
        out.putBoolean("manual", manual);
        if (pumping()) {
            if (reportBatch != null) out.putUUID("report_batch", reportBatch);
            out.putInt("field_start", fieldStart);
            out.putInt("target", target);
            out.putInt("rate", rate);
            out.putInt("initial_water", initialWater);
            out.putInt("received", received);
            out.putInt("buckets_in", bucketsIn);
            out.putInt("buckets_out", bucketsOut);
            out.putLong("water_work", waterWork);
            out.putBoolean("field_only", fieldOnly);
        } else if (recipe != null) {
            out.putString("recipe", recipe.toString());
            out.putInt("temperature", temperature);
            out.putInt("heat_left", heatLeft);
            out.putBoolean("physical_result", physicalResult);
            out.putInt("actual_heat", actualHeat);
            if (!sample.isEmpty()) out.put("sample", sample.save(new CompoundTag()));
            if (!firedInput.isEmpty()) out.put("fired_input", firedInput.save(new CompoundTag()));
        }
        return out;
    }

    private static ResearchRig read(CompoundTag tag) {
        var rig = new ResearchRig();
        for (var value : tag.getList("cells", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) value;
            var pos = BlockPos.of(entry.getLong("pos"));
            var state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry.getCompound("state"));
            rig.cells.add(new Cell(pos, state, entry.getString("role")));
            if (entry.contains("stock")) rig.toPlace.put(pos, ItemStack.of(entry.getCompound("stock")));
            if (entry.contains("supply")) rig.toSupply.put(pos, ItemStack.of(entry.getCompound("supply")));
        }
        rig.duration = tag.getInt("duration");
        rig.finished = tag.getBoolean("finished");
        rig.cancelled = tag.getBoolean("cancelled");
        rig.manual = tag.getBoolean("manual");
        if (tag.contains("recipe")) {
            rig.recipe = new ResourceLocation(tag.getString("recipe"));
            rig.temperature = tag.getInt("temperature");
            rig.heatLeft = tag.getInt("heat_left");
            rig.physicalResult = tag.getBoolean("physical_result");
            rig.actualHeat = tag.getInt("actual_heat");
            rig.sample = ItemStack.of(tag.getCompound("sample"));
            rig.firedInput = ItemStack.of(tag.getCompound("fired_input"));
        } else {
            if (tag.hasUUID("report_batch")) rig.reportBatch = tag.getUUID("report_batch");
            rig.fieldStart = tag.getInt("field_start");
            rig.target = tag.getInt("target");
            rig.rate = tag.getInt("rate");
            rig.initialWater = tag.getInt("initial_water");
            rig.received = tag.getInt("received");
            rig.bucketsIn = tag.getInt("buckets_in");
            rig.bucketsOut = tag.getInt("buckets_out");
            rig.waterWork = tag.getLong("water_work");
            rig.fieldOnly = tag.getBoolean("field_only");
        }
        return rig;
    }
}
