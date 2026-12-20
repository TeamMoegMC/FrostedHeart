package com.teammoeg.frostedresearch.knowledge.experiment;

import com.mojang.serialization.Codec;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.fluids.pipes.FluidPipeBlock;
import com.simibubi.create.content.fluids.pump.PumpBlock;
import com.simibubi.create.content.kinetics.crank.HandCrankBlock;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import com.simibubi.create.content.kinetics.simpleRelays.CogWheelBlock;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.content.climate.block.sensor.TemperatureSensorBlock;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.RigStep;
import com.teammoeg.frostedresearch.knowledge.furnace.ControlledFiringRecipe;
import com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceBlockEntity;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.state.ResearchHistory;
import com.teammoeg.steampowered.content.burner.BurnerBlock;
import com.teammoeg.steampowered.content.burner.CastIronBurnerBlock;
import com.teammoeg.steampowered.oldcreatestuff.OldFlywheelBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.*;

/** Inventory and physical evidence owned by one staffed run, until the natural chunks receive them. */
final class ResearchRig {
    static final Codec<ResearchRig> CODEC = CompoundTag.CODEC.xmap(ResearchRig::read, ResearchRig::write);
    private record Cell(BlockPos pos, BlockState state, String role) {
        boolean matches(BlockState actual) { return matchesDevice(state, actual); }
    }

    /** Shared by planning, placement and inspection. Live trials check flow, flame and valve position. */
    static boolean matchesDevice(BlockState expected, BlockState actual) {
        if (actual == expected) return true;
        Block block = expected.getBlock();
        if (!actual.is(block)) return false;
        // The valve toggles, and sensor orientation and redstone output do not affect its reading.
        if (block instanceof TrialExchangerBlock || block instanceof TemperatureSensorBlock) return true;
        if (block instanceof PumpBlock)
            return actual.getValue(PumpBlock.FACING).getAxis() == expected.getValue(PumpBlock.FACING).getAxis()
                    && actual.getValue(BlockStateProperties.WATERLOGGED) == expected.getValue(BlockStateProperties.WATERLOGGED);
        if (block instanceof CampfireBlock || block instanceof FluidPipeBlock)
            return actual.getValue(BlockStateProperties.WATERLOGGED) == expected.getValue(BlockStateProperties.WATERLOGGED);
        if (block instanceof CastIronBurnerBlock)
            actual = actual.setValue(BurnerBlock.FACING, expected.getValue(BurnerBlock.FACING));
        if (block instanceof OldFlywheelBlock)
            actual = actual.setValue(OldFlywheelBlock.CONNECTION, expected.getValue(OldFlywheelBlock.CONNECTION));
        if (actual.hasProperty(BlockStateProperties.LIT))
            actual = actual.setValue(BlockStateProperties.LIT, expected.getValue(BlockStateProperties.LIT));
        return actual == expected;
    }
    private final List<Cell> cells = new ArrayList<>();
    private final Map<BlockPos, ItemStack> toPlace = new LinkedHashMap<>();
    private final Map<BlockPos, ItemStack> toSupply = new LinkedHashMap<>();
    List<ExperimentBenches.Use> benchHolds = List.of();
    private int duration, target, heatLeft;
    private List<RigStep> steps = List.of();
    private int cursor;
    private final Map<String, Cell> named = new HashMap<>();
    private final it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap<String> water = new it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap<>();
    private final it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap<String> waterRoom = new it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap<>();
    private final it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap<String> pendingWater = new it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap<>();
    private final Map<String, Direction> ports = new LinkedHashMap<>();
    private int bucketsOut;
    private boolean crankRundown;
    private transient int idlePumpTicks, handbackTicks;
    private transient boolean waterSampled;
    private record Specimen(ItemStack product, ItemStack input, int temperature, int heated, int fuel) { }
    private final Map<String, Specimen> products = new HashMap<>();
    private final Set<BlockPos> faults = new LinkedHashSet<>();
    private String inlet = "";
    private int supplyLimit;
    private boolean workflow;
    UUID operator;
    private long checkedRevision = -1;
    private transient Map<Long,List<Cell>> layoutByChunk;
    private int landingCursor;
    private String repairTarget = "";
    private net.minecraft.world.level.block.Rotation orientation = net.minecraft.world.level.block.Rotation.NONE;
    private BlockPos origin = BlockPos.ZERO;
    private int rate;
    private ResourceLocation recipe;
    private int temperature;
    private ItemStack sample = ItemStack.EMPTY, firedInput = ItemStack.EMPTY;
    private int bucketsIn;
    private boolean finished, manual, fieldOnly = true;
    private long waterWork; // Numerator in mB * ticks-per-bucket. One staffed tick contributes 1,000.
    private boolean cancelled, physicalResult;
    private int actualHeat;
    private boolean blastLit;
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
    BlockPos pumpSource() { return pumping() ? cell(waterStep().from()).pos : null; }
    BlockPos pumpReceiver() { return pumping() ? cell(waterStep().to()).pos : null; }
    boolean manualPump() { return pumping() && (manual || crankRundown); }
    boolean assembly() { return steps.isEmpty() && target == 0 && recipe == null; }

    private SteamHeatTrial heat;
    private StaffedCircuit circuit;

    boolean circuitTrial() { return circuit != null; }

    boolean heatTrial() { return heat != null; }

    String measureHeat(ServerLevel level, TeamDataHolder team, ExperimentRun run, String reason) {
        if (!reason.isEmpty() && !reason.equals("rig_manual") || !run.hold.isEmpty()) {
            heat.stop(level, run);
            return reason.isEmpty() || reason.equals("rig_manual") ? run.hold : reason;
        }
        return heat.advance(level, team, run, manual, current(), name -> cell(name).pos);
    }

    boolean steamTrial() { return !steps.isEmpty() && current() instanceof RigStep.Steam; }

    private boolean blastTrial() { return !steps.isEmpty() && current() instanceof RigStep.BlastTrial; }

    private BlastTrialBlock blastShell() { return (BlastTrialBlock)cell(current().device()).state.getBlock(); }

    /** Capture the state and contents of installed equipment without loading another chunk. */
    static boolean survey(LevelChunk chunk, TeamDataHolder team, ExperimentPreparation prep, ProjectRequirement definition) {
        var layout = definition.apparatus().orElseThrow();
        var rotation = ExperimentSitePlan.rotation(prep.orientation);
        var ports = new HashMap<String, Direction>();
        for (var step : layout.operations(definition.measurement())) {
            if (!(step instanceof RigStep.Pump pump)) continue;
            layout.placements().stream().filter(part -> part.role().equals(pump.device()) && part.state().getBlock() instanceof PumpBlock)
                    .findFirst().ifPresent(part -> {
                        Direction front = part.state().rotate(rotation).getValue(PumpBlock.FACING);
                        ports.putIfAbsent(pump.from(), front);
                        ports.putIfAbsent(pump.to(), front.getOpposite());
                    });
        }
        boolean changed = false;
        for (var part : layout.placements()) {
            BlockPos pos = prep.pos.offset(part.offset().rotate(rotation));
            if (pos.getX() >> 4 != chunk.getPos().x || pos.getZ() >> 4 != chunk.getPos().z) continue;
            var previous = prep.departedDevices.remove(pos);
            changed |= previous != null;
            var state = part.state().rotate(rotation);
            if (!matchesDevice(state, chunk.getBlockState(pos))) continue;
            var entity = chunk.getBlockEntity(pos);
            CompoundTag data = new CompoundTag();
            Direction port = ports.get(part.role());
            if (port != null) {
                IFluidHandler tank = waterHandler(chunk, pos, port);
                if (tank == null) continue;
                data.putInt("water", WaterMeasurement.amount(tank));
                data.putInt("water_room", waterRoom(tank));
            } else if (entity instanceof ControlledFurnaceBlockEntity oven && !oven.availableForWork(team.getId())) continue;
            if (state.hasBlockEntity() && entity == null) continue;
            data.put("state", NbtUtils.writeBlockState(state));
            prep.departedDevices.put(pos,data);
            changed = true;
        }
        return changed;
    }

    /** Capture only layout items actually taken, or devices verified and reserved in loaded chunks. */
    static ResearchRig prepare(ServerLevel level, TeamDataHolder team, ExperimentPreparation prep, ProjectRequirement definition) {
        var rig = new ResearchRig();
        var rotation = ExperimentSitePlan.rotation(prep.orientation);
        rig.origin = prep.pos;
        rig.orientation = rotation;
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
        rig.steps = specification.operations(definition.measurement());
        rig.workflow = !specification.steps().isEmpty();
        rig.inlet = specification.supply().map(ProjectRequirement.Supply::waterBucketTo).orElse(rig.workflow ? "" : "source");
        rig.supplyLimit = specification.supply().map(ProjectRequirement.Supply::count).orElse(rig.workflow ? 0 : Integer.MAX_VALUE);
        rig.indexNames();
        for (var step : rig.steps) {
            if (step instanceof RigStep.Pump pump && !rig.connectPump(pump)) return null;
            if (step instanceof RigStep.Fire fire && (!rig.cell(fire.device()).state.is(FRContents.Blocks.CONTROLLED_FURNACE.get())
                    || level.getRecipeManager().byKey(fire.firing().recipe()).filter(ControlledFiringRecipe.class::isInstance).isEmpty())) return null;
        }
        rig.enterStep();
        for (var cell : rig.cells) {
            if (rig.toPlace.containsKey(cell.pos) || cell.role.equals("upper")) continue;
            if (!level.hasChunkAt(cell.pos)) {
                var observed = prep.departedDevices.get(cell.pos);
                if (observed == null || !cell.matches(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), observed.getCompound("state")))) return null;
                if (rig.ports.containsKey(cell.role)) {
                    if (!observed.contains("water")) return null;
                    rig.water.put(cell.role, observed.getInt("water"));
                    rig.waterRoom.put(cell.role, observed.getInt("water_room"));
                }
                continue;
            }
            if (!cell.matches(level.getBlockState(cell.pos))) return null;
            if (rig.ports.containsKey(cell.role)) {
                IFluidHandler tank = rig.waterHandler(level, cell);
                if (tank == null) return null;
                rig.refreshWater(cell.role, tank);
            }
            if (level.getBlockEntity(cell.pos) instanceof ControlledFurnaceBlockEntity furnace && !furnace.availableForWork(team.getId())) return null;
        }
        for (var cell : rig.cells) if (!rig.toPlace.containsKey(cell.pos) && level.hasChunkAt(cell.pos))
            rig.bind(level, cell, team.getId(), prep.pos, prep.authorization);
        return rig;
    }

    private Optional<ControlledFiringRecipe> firing(ServerLevel level) {
        return level.getRecipeManager().byKey(recipe).filter(ControlledFiringRecipe.class::isInstance).map(ControlledFiringRecipe.class::cast);
    }

    private void indexNames() { for (Cell cell : cells) named.put(cell.role, cell); }
    private Cell cell(String name) { return named.get(name); }
    private RigStep current() { return steps.get(cursor); }
    private String stepLabel;
    String stepLabel() {
        if (circuitTrial()) return "";
        if (steps.isEmpty()) return "";
        if (heatTrial()) return heat.label();
        if (stepLabel == null) stepLabel = (cursor + 1) + "/" + steps.size() + " · " + current().id() + " · " + current().device();
        return stepLabel;
    }
    BlockPos device() { return circuitTrial() ? origin : cell(current().device()).pos; }
    private RigStep.Pump waterStep() { return (RigStep.Pump) current(); }

    /** Initialize just the operation cursor. Device balances live until final delivery. */
    private void enterStep() {
        stepLabel = null;
        target = rate = actualHeat = heatLeft = 0;
        waterWork = 0;
        waterSampled = false;
        crankRundown = false;
        recipe = null;
        physicalResult = false;
        if (current() instanceof RigStep.Pump p) {
            target = p.target(); rate = p.rate();
            duration = Math.toIntExact(p.staffedTicks());
        } else if (current() instanceof RigStep.Fire f) {
            recipe = f.firing().recipe(); temperature = f.firing().temperature(); duration = f.firing().ticks();
        } else if (blastTrial()) {
            duration = blastShell().duration();
        } else if (current() instanceof RigStep.SteamHeat) {
            heat = new SteamHeatTrial();
            duration = (int) current().staffedTicks();
        } else if (current() instanceof RigStep.Redstone) {
            circuit = new StaffedCircuit();
            duration = (int) current().staffedTicks();
        } else if (steamTrial()) {
            duration = 1;
        }
    }

    /** Resolve the real relay, pipes and container faces from the rotated apparatus. */
    private boolean connectPump(RigStep.Pump step) {
        var pump = cell(step.device());
        if (pump == null || !(pump.state.getBlock() instanceof PumpBlock)) return false;
        Direction front = pump.state.getValue(PumpBlock.FACING);
        var cog = cell(step.cog());
        var crank = cell(step.crank());
        var from = cell(step.from());
        var to = cell(step.to());
        if (cog == null || crank == null || from == null || to == null
                || !(cog.state.getBlock() instanceof CogWheelBlock wheel) || !wheel.isSmallCog()
                || cog.state.getValue(BlockStateProperties.AXIS) != front.getAxis()
                || !crank.state.is(AllBlocks.HAND_CRANK.get())) return false;
        var crankFacing = crank.state.getValue(HandCrankBlock.FACING);
        if (crankFacing.getAxis() != front.getAxis() || !crank.pos.equals(cog.pos.relative(crankFacing))
                || !from.pos.equals(pump.pos.relative(front.getOpposite(), 2)) || !to.pos.equals(pump.pos.relative(front, 2))
                || !throughPipe(cell(step.inputPipe()), pump.pos.relative(front.getOpposite()), front)
                || !throughPipe(cell(step.outputPipe()), pump.pos.relative(front), front)) return false;
        if (Arrays.stream(Direction.values()).noneMatch(dir -> dir.getAxis() != front.getAxis() && pump.pos.relative(dir).equals(cog.pos)))
            return false;
        ports.putIfAbsent(step.from(), front);
        ports.putIfAbsent(step.to(), front.getOpposite());
        return true;
    }

    private static boolean throughPipe(Cell pipe, BlockPos pos, Direction direction) {
        return pipe != null && pipe.pos.equals(pos) && pipe.state.getBlock() instanceof FluidPipeBlock
                && FluidPipeBlock.isOpenAt(pipe.state, direction) && FluidPipeBlock.isOpenAt(pipe.state, direction.getOpposite());
    }

    private static IFluidHandler waterHandler(LevelChunk chunk, BlockPos pos, Direction side) {
        var entity = chunk.getBlockEntity(pos);
        return entity == null ? null : entity.getCapability(ForgeCapabilities.FLUID_HANDLER, side).orElse(null);
    }

    private IFluidHandler waterHandler(ServerLevel level, Cell cell) {
        return waterHandler(level, cell, ports.get(cell.role));
    }

    private IFluidHandler waterHandler(ServerLevel level, Cell cell, Direction side) {
        var chunk = level.getChunkSource().getChunkNow(cell.pos.getX() >> 4, cell.pos.getZ() >> 4);
        return chunk == null || !cell.matches(chunk.getBlockState(cell.pos)) ? null : waterHandler(chunk, cell.pos, side);
    }

    private void bind(ServerLevel level, Cell cell, UUID team, BlockPos table, UUID session) {
        var entity = level.getBlockEntity(cell.pos);
        if (entity instanceof ControlledFurnaceBlockEntity furnace) furnace.reserve(team, table, session);
        if (entity instanceof BlastTrialBlock.Charge charge) charge.reserve(team, table, session);
    }

    private Map<Long, List<Cell>> layout() {
        if (layoutByChunk == null) {
            layoutByChunk = new LinkedHashMap<>();
            for (Cell cell : cells) layoutByChunk.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(cell.pos), k -> new ArrayList<>()).add(cell);
        }
        return layoutByChunk;
    }

    /** Replace one lost device using its declared warehouse item and the existing paid-placement path. */
    void repair(ServerLevel level, TeamDataHolder team, ExperimentRun run, ProjectRequirement definition) {
        var apparatus = definition.apparatus().orElse(null);
        if (apparatus == null || !run.staffed || manual || faults.isEmpty()) return;
        for (var part : apparatus.placements()) {
            var cell = named.get(part.role());
            if (cell == null || !faults.contains(cell.pos) || toPlace.containsKey(cell.pos)) continue;
            var chunk = level.getChunkSource().getChunkNow(cell.pos.getX() >> 4, cell.pos.getZ() >> 4);
            if (chunk == null || !chunk.getBlockState(cell.pos).isAir()) continue;
            var item = blastTrial() ? BuiltInRegistries.ITEM.getKey(cell.state.getBlock().asItem()) : part.item();
            String shortage = item.toString();
            if (!repairTarget.equals(shortage)) { repairTarget = shortage; faultLabel = null; }
            var paid = ExperimentSiteSupply.take(team, stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(item)
                    && (!steamTrial() || SteamTrial.usable(stack, team.getId(), run.run)), 1);
            if (!paid.isEmpty()) {
                toPlace.put(cell.pos, paid);
                install(level, team, run, cell);
                checkCell(chunk, team, run, cell);
                repairTarget = "";
                ExperimentRunClock.changed(team);
            }
            return;
        }
    }

    /** Check each named cell in loaded chunks and retain previous faults in absent chunks. */
    boolean inspect(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        int budget = ExperimentPreparations.LAND_PER_TICK;
        for (var group : layout().entrySet()) {
            long key = group.getKey();
            var chunk = level.getChunkSource().getChunkNow(net.minecraft.world.level.ChunkPos.getX(key), net.minecraft.world.level.ChunkPos.getZ(key));
            if (chunk == null) continue;
            for (Cell cell : group.getValue()) {
                if (toPlace.containsKey(cell.pos) && budget > 0) {
                    budget--;
                    install(level, team, run, cell);
                }
                checkCell(chunk, team, run, cell);
            }
        }
        return faults.isEmpty();
    }

    void leaving(LevelChunk chunk, TeamDataHolder team, ExperimentRun run) {
        var group = layout().get(chunk.getPos().toLong());
        if (group == null || run.outcome != ExperimentRun.Outcome.NONE) return;
        if (heatTrial()) heat.stop((ServerLevel)chunk.getLevel(), run);
        for (Cell cell : group) checkCell(chunk, team, run, cell);
        if (manual && !assembly() && current().positions().stream().map(this::cell).anyMatch(c -> chunk.getPos().equals(new net.minecraft.world.level.ChunkPos(c.pos)))) {
            waterSampled = false;
            if (blastTrial() && faults.isEmpty()) advanceManualBlast((ServerLevel)chunk.getLevel(), run);
            if (!pumping() && chunk.getBlockEntity(device()) instanceof ControlledFurnaceBlockEntity oven && oven.reservedBy(run.session) && oven.accessAllowed()) collectFurnace(oven, run);
            manual = false;
            operator = null;
            run.syncTime = chunk.getLevel().getGameTime();
            ExperimentRunClock.changed(team);
        }
    }

    private void checkCell(LevelChunk chunk, TeamDataHolder team, ExperimentRun run, Cell cell) {
        if (toPlace.containsKey(cell.pos) && cell.matches(chunk.getBlockState(cell.pos)) && !cell.role.equals("bench")) {
            ItemStack paid = toPlace.remove(cell.pos);
            ExperimentPreparations.giveBack(team,(ServerLevel)chunk.getLevel(),run.pos,paid);
            ExperimentRunClock.changed(team);
        }
        boolean ok = !toPlace.containsKey(cell.pos) && (cell.role.equals("upper") || cell.matches(chunk.getBlockState(cell.pos)));
        if (ok && cell.state.hasBlockEntity() && !cell.role.equals("construction")) {
            var entity = chunk.getBlockEntity(cell.pos);
            if (ports.containsKey(cell.role)) {
                var tank = waterHandler(chunk, cell.pos, ports.get(cell.role));
                ok = tank != null;
                if (ok && !manualPump()) refreshWater(cell.role, tank);
            } else if (entity instanceof ControlledFurnaceBlockEntity oven) {
                if (!oven.reservedBy(run.session) && oven.availableForWork(team.getId())) oven.reserve(team.getId(), run.pos, run.session);
                ok = oven.reservedBy(run.session);
            } else if (entity instanceof BlastTrialBlock.Charge charge) {
                ok = charge.reserve(team.getId(), run.pos, run.session);
            } else if (steamTrial() && (cell.role.equals("engine") || cell.role.equals("wheel"))) {
                ok = run.progress >= duration || SteamTrial.installed(entity, team.getId(), run.run);
            } else if (entity == null) ok = false;
        }
        boolean changed = ok ? faults.remove(cell.pos) : faults.add(cell.pos);
        if (changed) {
            faultLabel = null;
            repairTarget = "";
            ExperimentRunClock.changed(team);
        }
    }

    private String faultLabel;

    String fault() {
        if (circuitTrial()) return circuit.fault();
        if (faults.isEmpty()) return "";
        if (faultLabel != null) return faultLabel;
        BlockPos pos = faults.iterator().next();
        for (Cell cell : cells) if (cell.pos.equals(pos)) {
            faultLabel = cell.role + " (" + pos.toShortString() + ")";
            if (!repairTarget.isEmpty()) faultLabel += " · " + repairTarget;
            return faultLabel;
        }
        return "";
    }

    private boolean install(ServerLevel level, TeamDataHolder team, ExperimentRun run, Cell cell) {
        boolean door = cell.state.getBlock() instanceof DoorBlock;
        // Physical placement can notify all neighbors. Wait for the adjacent columns before invoking the block API.
        for (int dx = -1; dx <= 1; dx += 2) for (int dz = -1; dz <= 1; dz += 2)
            if (level.getChunkSource().getChunkNow((cell.pos.getX()+dx) >> 4, (cell.pos.getZ()+dz) >> 4) == null) return false;
        if (!level.isEmptyBlock(cell.pos) || door && !level.isEmptyBlock(cell.pos.above()) || !cell.state.canSurvive(level, cell.pos)) return false;
        if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(cell.pos).expandTowards(0, door ? 1 : 0, 0), LivingEntity::isAlive).isEmpty()) return false;
        if (!level.setBlock(cell.pos, cell.state, door ? Block.UPDATE_CLIENTS : Block.UPDATE_ALL)) return false;
        if (door) level.setBlock(cell.pos.above(), cell.state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        var placed = toPlace.remove(cell.pos);
        if (steamTrial()) SteamTrial.install(level.getBlockEntity(cell.pos), placed);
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

    /** Spend the effective ticks once, carrying only unused whole ticks across step boundaries. */
    String advance(ServerLevel level, TeamDataHolder team, ExperimentRun run, ProjectRequirement definition, int dt) {
        if (manual) return "rig_manual";
        if (crankRundown) return "rig_delivery";
        if (circuitTrial()) return circuit.advance(level, team, run, orientation);
        if (steamTrial()) {
            if (run.progress >= duration) return "";
            for (var role : current().positions())
                if (!level.isPositionEntityTicking(cell(role).pos)) return "rig_delivery";
            return SteamTrial.supply(level, team, run, cell("boiler").pos, cell("burner").pos, 1);
        }
        if (blastTrial()) return advanceBlast(level, team, run, dt);
        if (assembly()) {
            if (definition.type() != ProjectRequirement.Type.EXPERIMENT || definition.measurement().isPresent()) return "unavailable";
            run.progress = Math.min(duration, run.progress + dt);
            return "";
        }
        while (true) {
            if (pumping()) {
                String supply = supplyWater(level, team, run);
                if (!supply.isEmpty()) return supply;
                int previous = deliveredMb();
                int capacity = Math.min(amount(waterStep().from()), room(waterStep().to()));
                long limit = (long)Math.min(target, previous + capacity) * rate;
                long remaining = Math.max(0, limit - waterWork);
                int used = (int)Math.min(dt, (remaining + 999) / 1000);
                waterWork += Math.min((long)used * 1000, remaining);
                moveWater(deliveredMb() - previous);
                if (used > 0) fieldOnly = false;
                showWater(run);
                dt -= used;
            } else if (!physicalResult && run.progress < duration) {
                actualHeat = 0;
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
                    dt -= burn(run, Math.min(dt, duration - run.progress));
                }
            }
            if (run.progress < duration || !nextStep(level, team, run) || dt == 0) return "";
        }
    }

    /** Draws just one furnace charge from stock. An incomplete fuel stack stays in town. */
    private String advanceBlast(ServerLevel level, TeamDataHolder team, ExperimentRun run, int ticks) {
        if (!blastLit) {
            if (!blastMaterialAvailable(KnowledgeService.forTeam(team, level.getGameTime()))) return "blast_material";
            if (sample.isEmpty()) sample = ExperimentSiteSupply.take(team, stack -> stack.is(Items.IRON_INGOT), 1);
            if (sample.isEmpty()) return "blast_iron";
            var tried = new HashSet<net.minecraft.world.item.Item>();
            while (true) {
                var fuel = ExperimentSiteSupply.take(team, stack -> !tried.contains(stack.getItem())
                        && BlastTrialBlock.fuelCount(level, stack) > 0, 64);
                if (fuel.isEmpty()) return "blast_fuel";
                int needed = BlastTrialBlock.fuelCount(level, fuel);
                if (fuel.getCount() >= needed) {
                    fuel.shrink(needed);
                    ExperimentPreparations.giveBack(team, level, run.pos, fuel);
                    lightBlast(level, run);
                    return "";
                }
                tried.add(fuel.getItem());
                ExperimentPreparations.giveBack(team, level, run.pos, fuel);
            }
        }
        updateBlastLight(level, true);
        run.progress = Math.min(duration, run.progress + ticks);
        return "";
    }

    private boolean blastMaterialAvailable(KnowledgeService service) {
        return BlastTrialBlock.prototype(service::isActive) == blastShell();
    }

    /** A material discovery changes the next charge. A lit charge finishes in its original shell. */
    boolean blastTrialNeedsNewShell(KnowledgeService service) {
        return blastTrial() && !blastLit && !blastMaterialAvailable(service);
    }

    private void lightBlast(ServerLevel level, ExperimentRun run) {
        blastLit = true;
        run.syncTime = level.getGameTime();
        updateBlastLight(level, true);
    }

    private void updateBlastLight(ServerLevel level, boolean lit) {
        BlockPos pos = device();
        if (!level.hasChunkAt(pos)) return;
        var state = level.getBlockState(pos);
        if (state.is(blastShell()) && state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT) != lit)
            level.setBlockAndUpdate(pos, state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, lit));
    }

    net.minecraft.world.InteractionResult useBlastTrial(net.minecraft.server.level.ServerPlayer player, TeamDataHolder team,
                                                        ExperimentRun run, BlockPos pos) {
        if (!blastTrial() || !device().equals(pos) || !manual || !player.getUUID().equals(operator))
            return BlastTrialBlock.message(player, "take_over");
        if (blastLit) return BlastTrialBlock.message(player, "burning");
        var level = player.serverLevel();
        if (!blastMaterialAvailable(KnowledgeService.forTeam(team, level.getGameTime())))
            return BlastTrialBlock.message(player, "material");
        var held = player.getMainHandItem();
        if (sample.isEmpty()) {
            if (!held.is(Items.IRON_INGOT)) return BlastTrialBlock.message(player, "iron");
            sample = held.split(1);
            ExperimentRunClock.changed(team);
            return BlastTrialBlock.message(player, "fuel");
        }
        int needed = BlastTrialBlock.fuelCount(level, held);
        if (needed == 0) return BlastTrialBlock.message(player, "fuel");
        if (held.getCount() < needed) return BlastTrialBlock.message(player, "fuel_short", needed);
        held.shrink(needed);
        lightBlast(level, run);
        ExperimentRunClock.changed(team);
        return BlastTrialBlock.message(player, "burning");
    }

    /** The table owns the same charge while the player operates the installed furnace. */
    void advanceManualBlast(ServerLevel level, ExperimentRun run) {
        if (!blastTrial() || !manual || !blastLit) return;
        int ticks = (int)Math.min(ExperimentTableBlockEntity.CHECK_INTERVAL, Math.max(0, level.getGameTime() - run.syncTime));
        run.progress = Math.min(duration, run.progress + ticks);
        run.syncTime = level.getGameTime();
    }

    boolean crackedBlastTrial(ExperimentRun run) {
        return blastTrial() && blastLit && !blastShell().refractory() && run.progress >= duration;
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
        var oven = cell(current().device());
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

    private int amount(String name) { return water.getInt(name); }
    private int room(String name) { return waterRoom.getOrDefault(name, FluidType.BUCKET_VOLUME); }

    /** The virtual balance includes applied work still waiting for its physical container. */
    private void refreshWater(String name, IFluidHandler tank) {
        int pending = pendingWater.getInt(name);
        int capacity = waterRoom(tank);
        water.put(name, Math.max(0, WaterMeasurement.amount(tank) + pending));
        waterRoom.put(name, Math.max(0, capacity - pending));
    }

    private static int waterRoom(IFluidHandler tank) {
        return tank.fill(new FluidStack(Fluids.WATER, 1_000_000), FluidAction.SIMULATE);
    }

    private void changeWater(String name, int delta) {
        water.put(name, amount(name) + delta);
        waterRoom.put(name, room(name) - delta);
        int pending = pendingWater.addTo(name, delta) + delta;
        if (pending == 0) pendingWater.removeInt(name);
    }

    private void moveWater(int moved) {
        if (moved == 0) return;
        changeWater(waterStep().from(), -moved);
        changeWater(waterStep().to(), moved);
    }

    private String supplyWater(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        if (deliveredMb() >= target) return "";
        String to = waterStep().to();
        if (room(to) == 0) {
            if (workflow || amount(to) < FluidType.BUCKET_VOLUME
                    || ExperimentSiteSupply.take(team, stack -> stack.is(Items.BUCKET), 1).isEmpty()) return "rig_empty_bucket";
            changeWater(to, -FluidType.BUCKET_VOLUME);
            bucketsOut++;
        }
        String from = waterStep().from();
        if (amount(from) == 0) {
            if (!inlet.equals(from) || bucketsIn >= supplyLimit || room(from) < FluidType.BUCKET_VOLUME
                    || ExperimentSiteSupply.take(team, stack -> stack.is(Items.WATER_BUCKET), 1).isEmpty()) return "rig_water";
            changeWater(inlet, FluidType.BUCKET_VOLUME);
            bucketsIn++;
            ExperimentPreparations.giveBack(team, level, run.pos, new ItemStack(Items.BUCKET));
        }
        return "";
    }

    /** Apply each outstanding change once. Debits back the credited water, even when the endpoints return separately. */
    private void landWater(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        boolean changed = false;
        for (String name : ports.keySet()) if (pendingWater.getInt(name) < 0)
            changed |= landWater(level, name);
        if (pendingWater.values().stream().anyMatch(amount -> amount < 0)) {
            if (changed) ExperimentRunClock.changed(team);
            return;
        }
        if (bucketsOut > 0) {
            for (int i = 0; i < bucketsOut; i++)
                ExperimentPreparations.giveBack(team, level, run.pos, new ItemStack(Items.WATER_BUCKET));
            bucketsOut = 0;
            changed = true;
        }
        for (String name : ports.keySet()) if (pendingWater.getInt(name) > 0)
            changed |= landWater(level, name);
        if (changed) ExperimentRunClock.changed(team);
    }

    private boolean landWater(ServerLevel level, String name) {
        Cell at = cell(name);
        if (at == null || toPlace.containsKey(at.pos)) return false;
        var tank = waterHandler(level, at);
        if (tank == null) return false;
        int pending = pendingWater.getInt(name);
        var fluid = new FluidStack(Fluids.WATER, Math.abs(pending));
        int applied = pending < 0 ? -tank.drain(fluid, FluidAction.EXECUTE).getAmount() : tank.fill(fluid, FluidAction.EXECUTE);
        if (pending == applied) pendingWater.removeInt(name);
        else pendingWater.put(name, pending - applied);
        refreshWater(name, tank);
        return applied != 0;
    }

    /** Finish exactly one step and keep the shared physical balances for the next one. */
    boolean nextStep(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        if (cursor + 1 >= steps.size() || run.progress < duration) return false;
        if (recipe != null) {
            finishSpecimen(level, run);
            if (sample.isEmpty()) return false;
            var previous = products.put(current().device(), new Specimen(sample, firedInput, temperature, actualHeat, heatLeft));
            if (previous != null) ExperimentPreparations.giveBack(team,level,run.pos,previous.product);
            sample = firedInput = ItemStack.EMPTY;
        }
        cursor++;
        enterStep();
        run.duration = duration;
        run.progress = 0;
        return true;
    }

    int deliveredMb() { return pumping() ? (int)(waterWork / rate) : 0; }
    int targetMb() { return target; }

    private void showWater(ExperimentRun run) {
        run.progress = deliveredMb() >= target ? duration : (int)(waterWork / 1000);
    }

    /** Measure the live apparatus at the end of each tick while the player operates this staffed batch. */
    void samplePump(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        if ((!crankRundown && !run.reason.equals("rig_manual")) || !run.hold.isEmpty()
                || !level.isPositionEntityTicking(pumpSource()) || !level.isPositionEntityTicking(pumpReceiver())) {
            waterSampled = false;
            crankRundown = false;
            return;
        }
        var step = waterStep();
        Direction outlet = cell(step.device()).state.getValue(PumpBlock.FACING);
        var from = waterHandler(level, cell(step.from()), outlet);
        var to = waterHandler(level, cell(step.to()), outlet.getOpposite());
        if (from == null || to == null || from == to) {
            waterSampled = false;
            crankRundown = false;
            return;
        }
        int previousFrom = amount(step.from());
        int previousTo = amount(step.to());
        int nowFrom = WaterMeasurement.amount(from);
        int nowTo = WaterMeasurement.amount(to);
        int sent = waterSampled ? WaterMeasurement.paired(previousFrom, previousTo, nowFrom, nowTo) : 0;
        water.put(step.from(), nowFrom);
        water.put(step.to(), nowTo);
        waterSampled = true;
        if (sent > 0) {
            waterWork = Math.min((long)target * rate, waterWork + (long)sent * rate);
            showWater(run);
            ExperimentRunClock.changed(team);
        }
        if (!crankRundown) return;
        // Some pipe ticks still use the preceding tick's pressure when the drive comes to rest.
        // An unrelated drive can keep the pump spinning indefinitely. Hand back within one work interval.
        idlePumpTicks = crankTurning(level) || sent > 0 ? 0 : idlePumpTicks + 1;
        if (idlePumpTicks >= 2 || ++handbackTicks >= ExperimentTableBlockEntity.CHECK_INTERVAL || deliveredMb() >= target) {
            crankRundown = false;
            waterSampled = false;
            ExperimentRunClock.changed(team);
        }
    }

    private boolean crankTurning(ServerLevel level) {
        BlockPos crankPos = cell(waterStep().crank()).pos;
        return level.hasChunkAt(crankPos) && level.getBlockEntity(crankPos) instanceof HandCrankBlockEntity crank
                && crank.getGeneratedSpeed() != 0;
    }

    boolean submit(ServerLevel level, KnowledgeService service, ExperimentRun run, ProjectRequirement definition) {
        if (steamTrial() || heatTrial()) return run.progress >= duration && service.recordObservationTask(run.run, run.requirement).succeeded();
        if (blastTrial()) return blastLit && blastShell().refractory() && run.progress >= duration
                && service.recordObservationTask(run.run, run.requirement).succeeded();
        if (pumping()) {
            var history = service.state().research().get(run.run);
            var previous = history == null ? null : history.pumpReports().get(run.requirement);
            return previous != null ? previous.batch().equals(run.session) : service.recordPumpDelivery(run.run, run.requirement,
                    new ResearchHistory.PumpReport(run.session, deliveredMb(), fieldOnly)).succeeded();
        }
        // Match the physical furnace's deterministic first eligible recipe at the actual stopping time.
        finishSpecimen(level, run);
        if (sample.isEmpty()) return false;
        var evidence = ItemRetrieval.sample(sample, new LinkedHashMap<>(), new Observation.Source("staffed_firing", Optional.empty(),
                Optional.of(service.teamId()), Optional.of(level.dimension().location()), Optional.of(device())));
        return definition.observation().filter(task -> !task.teamCurrentRun() && !task.acceptRecorded() && task.condition().matches(evidence)).isPresent()
                && service.recordObservationTask(run.run, run.requirement).succeeded();
    }

    /** Use the real recipe result even when a staffed firing completed away from its chunks. */
    private void finishSpecimen(ServerLevel level, ExperimentRun run) {
        if (!physicalResult) {
            if (actualHeat == 0) actualHeat = run.progress;
            var product = level.getRecipeManager().getAllRecipesFor(FRContents.Recipes.CONTROLLED_FIRING.get()).stream()
                .filter(r -> r.matches(sample, temperature) && ControlledFiringRecipe.matchesDuration(actualHeat, r.duration(), r.durationMax()))
                .min(Comparator.comparing(r -> r.id().toString()));
            firedInput = sample.copy();
            sample = product.map(ControlledFiringRecipe::result).orElse(sample);
        }
    }

    /** Apply remaining water and product balances as the corresponding chunks arrive. */
    boolean land(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        if (finished) return true;
        if (circuitTrial() && !circuit.recover(level, team, run)) return false;
        if (!anyChunkPresent(level)) return false;
        landWater(level, team, run);
        boolean changed = false;
        int budget = ExperimentPreparations.LAND_PER_TICK;
        int remaining = cells.size();
        while (remaining-- > 0 && budget > 0 && !cells.isEmpty()) {
            if (landingCursor >= cells.size()) landingCursor = 0;
            var cell = cells.get(landingCursor);
            var chunk = level.getChunkSource().getChunkNow(cell.pos.getX() >> 4, cell.pos.getZ() >> 4);
            if (chunk == null) { landingCursor++; continue; }
            budget--;
            if (!cancelled && toPlace.containsKey(cell.pos)) {
                if (cell.matches(chunk.getBlockState(cell.pos)) && !cell.role.equals("bench")) {
                    ExperimentPreparations.giveBack(team, level, run.pos, toPlace.remove(cell.pos));
                    ExperimentRunClock.changed(team);
                } else if (!install(level, team, run, cell)) { landingCursor++; continue; }
            }
            var entity = chunk.getBlockEntity(cell.pos);
            if (ports.containsKey(cell.role)) {
                if (pendingWater.containsKey(cell.role)) {
                    run.reason = "rig_delivery";
                    if (faults.add(cell.pos)) { faultLabel = null; ExperimentRunClock.changed(team); }
                    landingCursor++; continue;
                }
            } else if (cell.state.is(FRContents.Blocks.CONTROLLED_FURNACE.get())) {
                if (!(entity instanceof ControlledFurnaceBlockEntity furnace) || !furnace.reservedBy(run.session) && !furnace.availableForWork(team.getId())) {
                    if (products.containsKey(cell.role) || recipe != null && current().device().equals(cell.role) && !sample.isEmpty()) {
                        if (faults.add(cell.pos)) { faultLabel = null; ExperimentRunClock.changed(team); }
                        run.reason = "rig_delivery";
                        landingCursor++; continue;
                    }
                } else {
                    if (!furnace.reservedBy(run.session)) furnace.reserve(team.getId(), run.pos, run.session);
                    var output = products.remove(cell.role);
                    if (output != null) {
                        if (recipe != null && current().device().equals(cell.role) && !sample.isEmpty())
                            ExperimentPreparations.giveBack(team,level,run.pos,output.product);
                        else furnace.landTrial(team.getId(), output.product, output.input, output.temperature, output.heated, output.fuel);
                    }
                    if (manual && recipe != null && current().device().equals(cell.role) && furnace.accessAllowed()) { collectFurnace(furnace, run); manual = false; }
                    if (recipe != null && current().device().equals(cell.role) && !sample.isEmpty()) {
                        furnace.landTrial(team.getId(), sample, firedInput, temperature, actualHeat, heatLeft);
                        sample = ItemStack.EMPTY;
                    }
                    furnace.release(run.session);
                }
            } else if (cell.state.getBlock() instanceof BlastTrialBlock shell) {
                var pos = cell.pos;
                if (!cancelled && blastLit && run.progress >= duration) {
                    // Item outputs need the destination chunk's entities as well as its blocks.
                    if (!level.isPositionEntityTicking(pos)) { landingCursor++; continue; }
                    var products = shell.products(sample);
                    if (entity instanceof BlastTrialBlock.Charge charge && charge.reserve(team.getId(), run.pos, run.session)) {
                        if (!shell.deliver(level, pos, products)) { landingCursor++; continue; }
                    } else {
                        ExperimentPreparations.giveBack(team, level, run.pos, new ItemStack(shell.resultBlock()));
                        products.forEach(product -> ExperimentPreparations.giveBack(team, level, run.pos, product));
                    }
                    sample = ItemStack.EMPTY;
                } else if (entity instanceof BlastTrialBlock.Charge charge && run.session.equals(charge.session)) {
                    updateBlastLight(level, false);
                    charge.release(run.session);
                }
            }
            if (faults.remove(cell.pos)) faultLabel = null;
            cells.remove(landingCursor);
            changed = true;
        }
        if (changed) {
            layoutByChunk = null;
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
        if (heatTrial()) heat.stop(level, run);
        cancelled = true;
        for (var stack : toSupply.values()) ExperimentPreparations.giveBack(team, level, run.pos, stack);
        toSupply.clear();
        for (var stack : toPlace.values()) ExperimentPreparations.giveBack(team, level, run.pos, stack);
        toPlace.clear();
    }

    /** Transfer the live containers or specimen before switching the progress writer. */
    boolean handOver(ServerLevel level, TeamDataHolder team, ExperimentRun run, BlockPos device, net.minecraft.server.level.ServerPlayer actor) {
        if (assembly() || !device().equals(device)) return false;
        if (circuitTrial()) {
            if (!FieldExperiments.take(team, run, !manual, level.getGameTime())) return false;
            manual = !manual;
            return true;
        }
        if (manual) {
            if (pumping()) {
                samplePump(level, team, run);
                // Create's crank remains powered for a few ticks after the last turn.
                crankRundown = deliveredMb() < target && waterSampled;
                idlePumpTicks = handbackTicks = 0;
                if (!crankRundown) waterSampled = false;
            }
            if (blastTrial() && faults.isEmpty() && level.hasChunkAt(device)) advanceManualBlast(level, run);
            if (recipe != null && canReturnFurnace(level, run)) collectFurnace((ControlledFurnaceBlockEntity)level.getBlockEntity(device), run);
            manual = false;
            return true;
        }
        if (!inspect(level, team, run)) return false;
        for (var name : current().positions()) if (!level.hasChunkAt(cell(name).pos)) return false;
        if (blastTrial()) {
            if (!(level.getBlockEntity(device) instanceof BlastTrialBlock.Charge charge) || !run.session.equals(charge.session))
                return false;
        } else if (pumping()) {
            String from = waterStep().from();
            String to = waterStep().to();
            Direction outlet = cell(waterStep().device()).state.getValue(PumpBlock.FACING);
            var src = waterHandler(level, cell(from), outlet);
            var dst = waterHandler(level, cell(to), outlet.getOpposite());
            if (src == null || dst == null || src == dst) return false;
            if (run.staffed && !supplyWater(level, team, run).isEmpty()) return false;
            if (!run.staffed && amount(from) == 0 && inlet.equals(from) && bucketsIn < supplyLimit
                    && room(from) >= FluidType.BUCKET_VOLUME && actor != null) {
                var inv = actor.getInventory();
                for (int slot = 0; slot < inv.getContainerSize(); slot++) if (inv.getItem(slot).is(Items.WATER_BUCKET)) {
                    inv.removeItem(slot, 1);
                    inv.placeItemBackInInventory(new ItemStack(Items.BUCKET));
                    changeWater(inlet, FluidType.BUCKET_VOLUME);
                    bucketsIn++;
                    break;
                }
            }
            landWater(level, team, run);
            if (!pendingWater.isEmpty()) return false;
            water.put(from, WaterMeasurement.amount(src));
            water.put(to, WaterMeasurement.amount(dst));
            waterSampled = true;
        } else if (!steamTrial() && !heatTrial()) {
            if (!(level.getBlockEntity(device) instanceof ControlledFurnaceBlockEntity furnace) || !furnace.reservedBy(run.session)) return false;
            if (sample.isEmpty() && operator != null && !run.staffed) {
                if (actor == null) actor = (net.minecraft.server.level.ServerPlayer)level.getPlayerByUUID(operator);
                var firing = firing(level);
                if (actor != null && firing.isPresent()) {
                    var inv = actor.getInventory();
                    for (int i = 0; i < inv.getContainerSize(); i++) {
                        if (firing.get().matches(inv.getItem(i), temperature)) { sample = inv.removeItem(i,1); break; }
                    }
                }
            }
            if (sample.isEmpty() || physicalResult) return false;
            firedInput = sample.copy();
            furnace.operate(run.session, sample, temperature, duration, awaitingInspection(run) ? actualHeat : run.progress, heatLeft);
            if (awaitingInspection(run)) furnace.stop();
            sample = ItemStack.EMPTY;
            heatLeft = 0;
        }
        manual = true;
        return true;
    }

    /** Rebind manual operation to the newly entered step, preserving shared tank contents. */
    boolean activateManualStep(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        manual = false;
        return handOver(level,team,run,device(),null);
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
        if (!manual || !canReturnFurnace(level, run)) return;
        var pos = cell(current().device()).pos;
        if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof ControlledFurnaceBlockEntity furnace
                && furnace.reservedBy(run.session) && !furnace.running()) {
            collectFurnace(furnace, run);
            manual = false;
            operator = null;
        }
    }

    private boolean canReturnFurnace(ServerLevel level, ExperimentRun run) {
        return recipe != null && level.hasChunkAt(device()) && level.getBlockEntity(device()) instanceof ControlledFurnaceBlockEntity oven
                && oven.reservedBy(run.session) && oven.accessAllowed();
    }

    boolean stillMatches(ProjectRequirement definition) {
        if (assembly()) return definition.apparatus().isEmpty();
        long revision = com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.current().revision();
        if (checkedRevision == revision) return true;
        var layout = definition.apparatus().orElse(null);
        if (layout == null || !steps.equals(layout.operations(definition.measurement()))) return false;
        if (workflow != !layout.steps().isEmpty()) return false;
        if (!inlet.equals(layout.supply().map(ProjectRequirement.Supply::waterBucketTo).orElse(workflow ? "" : "source"))
                || supplyLimit != layout.supply().map(ProjectRequirement.Supply::count).orElse(workflow ? 0 : Integer.MAX_VALUE)) return false;
        for (var part : layout.placements()) {
            var bound = named.get(part.role());
            if (bound == null || !bound.pos.equals(origin.offset(part.offset().rotate(orientation)))) return false;
            if (blastTrial() ? !(part.state().getBlock() instanceof BlastTrialBlock)
                    : bound.state != part.state().rotate(orientation)) return false;
        }
        checkedRevision = revision;
        return true;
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
        if (circuitTrial()) circuit.write(out);
        out.putBoolean("finished", finished);
        out.putBoolean("cancelled", cancelled);
        out.putBoolean("manual", manual);
        out.putBoolean("crank_rundown", crankRundown);
        out.putLong("origin", origin.asLong());
        out.putString("orientation", orientation.name());
        out.putInt("step", cursor);
        out.put("steps", RigStep.CODEC.listOf().encodeStart(NbtOps.INSTANCE, steps).getOrThrow(false, ignored -> {}));
        out.putString("inlet", inlet);
        out.putInt("supply_limit", supplyLimit);
        out.putBoolean("workflow", workflow);
        out.putInt("buckets_in", bucketsIn);
        out.putInt("buckets_out", bucketsOut);
        if (operator != null) out.putUUID("operator", operator);
        if (!ports.isEmpty()) {
            CompoundTag tanks = new CompoundTag();
            water.forEach(tanks::putInt);
            out.put("water", tanks);
            CompoundTag capacity = new CompoundTag();
            waterRoom.forEach(capacity::putInt);
            out.put("water_room", capacity);
            CompoundTag pending = new CompoundTag();
            pendingWater.forEach(pending::putInt);
            out.put("pending_water", pending);
            CompoundTag faces = new CompoundTag();
            ports.forEach((name, face) -> faces.putString(name, face.getName()));
            out.put("water_ports", faces);
        }
        CompoundTag outputs = new CompoundTag();
        products.forEach((name, specimen) -> {
            CompoundTag tag = new CompoundTag();
            tag.put("product", specimen.product.save(new CompoundTag()));
            tag.put("input", specimen.input.save(new CompoundTag()));
            tag.putInt("temp", specimen.temperature); tag.putInt("heat", specimen.heated); tag.putInt("fuel", specimen.fuel);
            outputs.put(name, tag);
        });
        out.put("products", outputs);
        out.putLongArray("faults", faults.stream().mapToLong(BlockPos::asLong).toArray());
        if (pumping()) {
            out.putInt("target", target);
            out.putInt("rate", rate);
            out.putLong("water_work", waterWork);
            out.putBoolean("field_only", fieldOnly);
        } else if (blastTrial()) {
            out.putBoolean("blast_lit", blastLit);
            if (!sample.isEmpty()) out.put("sample", sample.save(new CompoundTag()));
        } else if (recipe != null) {
            out.putString("recipe", recipe.toString());
            out.putInt("temperature", temperature);
            out.putInt("heat_left", heatLeft);
            out.putBoolean("physical_result", physicalResult);
            out.putInt("actual_heat", actualHeat);
            if (!sample.isEmpty()) out.put("sample", sample.save(new CompoundTag()));
            if (!firedInput.isEmpty()) out.put("fired_input", firedInput.save(new CompoundTag()));
        }
        if (heatTrial()) heat.write(out);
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
        rig.crankRundown = tag.getBoolean("crank_rundown");
        rig.indexNames();
        rig.origin = BlockPos.of(tag.getLong("origin"));
        if (tag.contains("orientation")) rig.orientation = net.minecraft.world.level.block.Rotation.valueOf(tag.getString("orientation"));
        rig.cursor = tag.getInt("step");
        rig.workflow = tag.getBoolean("workflow");
        rig.inlet = tag.contains("inlet") ? tag.getString("inlet") : "source";
        rig.supplyLimit = tag.contains("supply_limit") ? tag.getInt("supply_limit") : Integer.MAX_VALUE;
        rig.bucketsIn = tag.getInt("buckets_in");
        rig.bucketsOut = tag.getInt("buckets_out");
        rig.operator = tag.hasUUID("operator") ? tag.getUUID("operator") : null;
        for (long pos : tag.getLongArray("faults")) rig.faults.add(BlockPos.of(pos));
        var outputs = tag.getCompound("products");
        for (String name : outputs.getAllKeys()) {
            var specimen = outputs.getCompound(name);
            rig.products.put(name, new Specimen(ItemStack.of(specimen.getCompound("product")), ItemStack.of(specimen.getCompound("input")),
                    specimen.getInt("temp"), specimen.getInt("heat"), specimen.getInt("fuel")));
        }
        var tanks = tag.getCompound("water");
        for (String key : tanks.getAllKeys()) rig.water.put(key, tanks.getInt(key));
        var capacity = tag.getCompound("water_room");
        for (String key : capacity.getAllKeys()) rig.waterRoom.put(key, capacity.getInt(key));
        var pending = tag.getCompound("pending_water");
        for (String key : pending.getAllKeys()) rig.pendingWater.put(key, pending.getInt(key));
        var faces = tag.getCompound("water_ports");
        for (String key : faces.getAllKeys()) rig.ports.put(key, Direction.byName(faces.getString(key)));
        if (tag.contains("steps")) rig.steps = RigStep.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("steps")).getOrThrow(false, ignored -> {});
        if (!rig.steps.isEmpty() && rig.current() instanceof RigStep.Redstone) {
            rig.circuit = new StaffedCircuit();
            rig.circuit.read(tag);
        }
        if (!rig.steps.isEmpty() && rig.current() instanceof RigStep.SteamHeat) {
            rig.heat = new SteamHeatTrial();
            rig.heat.read(tag);
        }
        if (rig.blastTrial()) {
            rig.blastLit = tag.getBoolean("blast_lit");
            rig.sample = ItemStack.of(tag.getCompound("sample"));
        }
        if (tag.contains("recipe")) {
            rig.recipe = new ResourceLocation(tag.getString("recipe"));
            rig.temperature = tag.getInt("temperature");
            rig.heatLeft = tag.getInt("heat_left");
            rig.physicalResult = tag.getBoolean("physical_result");
            rig.actualHeat = tag.getInt("actual_heat");
            rig.sample = ItemStack.of(tag.getCompound("sample"));
            rig.firedInput = ItemStack.of(tag.getCompound("fired_input"));
        } else {
            rig.target = tag.getInt("target");
            rig.rate = tag.getInt("rate");
            rig.waterWork = tag.getLong("water_work");
            rig.fieldOnly = tag.getBoolean("field_only");
        }
        if (!tag.contains("steps") && rig.recipe != null)
            rig.steps = List.of(new RigStep.Fire("firing", "furnace", new ProjectRequirement.Firing(rig.recipe, rig.temperature, rig.duration)));
        return rig;
    }
}
