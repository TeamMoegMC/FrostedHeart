package com.teammoeg.frostedheart.content.town;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.simibubi.create.AllBlocks;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSite;
import com.teammoeg.frostedresearch.knowledge.experiment.PrototypeTuyereBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistent facts for one team experiment. Physical work uses stable, ordered placement units. */
public final class ExperimentWorkOrder {
    public static final int CAPACITY = 1000;
    static final int BUILD_TICKS = 4;
    static final int RATE = 10;

    private record Step(String issue, Optional<BenchTrial> bench, Optional<PumpTasks> pumpTasks) {
        private static final MapCodec<Step> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.optionalFieldOf("issue", "").forGetter(Step::issue),
                BenchTrial.CODEC.optionalFieldOf("bench_trial").forGetter(Step::bench),
                PumpTasks.CODEC.optionalFieldOf("pump_tasks").forGetter(Step::pumpTasks)
        ).apply(i, Step::new));
    }

    public static final Codec<ExperimentWorkOrder> CODEC = RecordCodecBuilder.create(i -> i.group(
            GlobalPos.CODEC.fieldOf("table").forGetter(o -> o.table),
            UUIDUtil.CODEC.fieldOf("table_id").forGetter(o -> o.tableId),
            UUIDUtil.CODEC.fieldOf("run").forGetter(o -> o.run),
            UUIDUtil.CODEC.fieldOf("batch").forGetter(o -> o.batch),
            Direction.CODEC.fieldOf("outlet").forGetter(o -> o.outlet),
            Codec.INT.listOf().fieldOf("paid").forGetter(o -> o.paid),
            Codec.INT.fieldOf("cursor").forGetter(o -> o.cursor),
            Codec.INT.fieldOf("work").forGetter(o -> o.work),
            Codec.INT.fieldOf("supply").forGetter(o -> o.supply),
            Codec.INT.fieldOf("receiver").forGetter(o -> o.receiver),
            Codec.INT.fieldOf("delivered").forGetter(o -> o.delivered),
            Codec.BOOL.fieldOf("pump").forGetter(o -> o.pump),
            Codec.BOOL.fieldOf("cancelled").forGetter(o -> o.cancelled),
            Codec.BOOL.fieldOf("complete").forGetter(o -> o.complete),
            UUIDUtil.CODEC.optionalFieldOf("operator").forGetter(o -> Optional.ofNullable(o.operator)),
            Step.CODEC.forGetter(o -> new Step(o.issue, Optional.ofNullable(o.bench), Optional.ofNullable(o.pumpTasks)))
    ).apply(i, ExperimentWorkOrder::new));

    /** The two tasks selected from a project's pump product and measurement. */
    record PumpTasks(String assembly, String delivery) {
        private static final Codec<PumpTasks> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("assembly").forGetter(PumpTasks::assembly),
                Codec.STRING.fieldOf("delivery").forGetter(PumpTasks::delivery)
        ).apply(i, PumpTasks::new));
    }

    /** Accepted work area and the current ordinary experiment step. */
    record BenchTrial(int radius, int height, String requirement, List<ItemStack> inputs,
                      int constructionRadius, List<Cell> construction) {
        private static final Codec<BenchTrial> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 7).fieldOf("radius").forGetter(BenchTrial::radius),
                Codec.intRange(1, 12).fieldOf("height").forGetter(BenchTrial::height),
                Codec.STRING.fieldOf("task").forGetter(BenchTrial::requirement),
                ItemStack.CODEC.listOf().optionalFieldOf("inputs", List.of()).forGetter(BenchTrial::inputs),
                Codec.intRange(0, 8).optionalFieldOf("construction_radius", 0).forGetter(BenchTrial::constructionRadius),
                Cell.CODEC.listOf().optionalFieldOf("construction", List.of()).forGetter(BenchTrial::construction)
        ).apply(i, BenchTrial::new));

        BenchTrial withTask(String id) { return new BenchTrial(radius, height, id, List.of(), constructionRadius, construction); }
        BenchTrial withInputs(List<ItemStack> items) { return new BenchTrial(radius, height, requirement, items, constructionRadius, construction); }
    }

    final GlobalPos table;
    UUID tableId;
    final UUID run;
    final UUID batch;
    final Direction outlet;
    final List<Cell> layout;
    final List<Integer> paid;
    BenchTrial bench;
    final PumpTasks pumpTasks;
    int cursor, work, supply, receiver, delivered;
    boolean pump, cancelled, complete;
    UUID operator;
    String issue;
    transient int manual;
    transient long persistBeforePlacement;
    transient long wakeAt;
    transient boolean writingBlocks;
    transient boolean validate = true;
    transient boolean worldPending = true;
    transient long nextPlacementTick;
    final transient BitSet applied = new BitSet();

    String requirement() { return bench != null ? bench.requirement() : pump ? pumpTasks.delivery() : pumpTasks.assembly(); }

    int pumpIndex() { return layout.size() - 1; }
    int constructionEnd() { return bench == null ? pumpIndex() : layout.size(); }
    boolean paid(int index) { return paid.contains(index); }
    boolean reused(int index) { return paid.contains(~index); }
    boolean reserved(int index) { return paid(index) || reused(index); }

    ExperimentWorkOrder(GlobalPos table, UUID tableId, UUID run, Direction outlet, PumpTasks tasks) {
        this(table, tableId, run, UUID.randomUUID(), outlet, List.of(), 0, 0, 0, 0, 0,
                false, false, false, Optional.empty(), new Step("", Optional.empty(), Optional.of(tasks)));
    }

    ExperimentWorkOrder(GlobalPos table, UUID tableId, UUID run, Direction facing, BenchTrial trial) {
        this(table, tableId, run, UUID.randomUUID(), facing, List.of(), 0, 0, 0, 0, 0,
                false, false, false, Optional.empty(), new Step("", Optional.of(trial), Optional.empty()));
    }

    private ExperimentWorkOrder(GlobalPos table, UUID tableId, UUID run, UUID batch, Direction outlet, List<Integer> paid,
                          int cursor, int work, int supply, int receiver, int delivered, boolean pump,
                          boolean cancelled, boolean complete, Optional<UUID> operator, Step step) {
        this.table = table;
        this.tableId = tableId;
        this.run = run;
        this.batch = batch;
        this.outlet = outlet;
        this.bench = step.bench().orElse(null);
        this.pumpTasks = step.pumpTasks().orElse(null);
        this.layout = this.bench == null ? layout(table.pos(), outlet) : this.bench.construction();
        this.worldPending = !this.layout.isEmpty() && !cancelled;
        this.paid = new ArrayList<>(paid);
        this.cursor = cursor;
        this.work = work;
        this.supply = supply;
        this.receiver = receiver;
        this.delivered = delivered;
        this.pump = pump;
        this.cancelled = cancelled;
        this.complete = complete;
        this.operator = operator.orElse(null);
        this.issue = step.issue();
    }

    boolean active() { return !cancelled && !complete; }
    BlockPos pos(int x, int y, int z) { return rotate(table.pos(), outlet, x, y, z); }
    BlockPos pumpPos() { return pos(-1, 0, 1); }
    BlockPos source() { return pos(-2, 0, 1); }
    BlockPos sink() { return pos(0, 0, 1); }
    BlockPos crank() { return pos(-1, 0, 0); }
    ExperimentSite.Box footprint() {
        return bench == null ? new ExperimentSite.Box(table.pos(), 3, 6)
                : new ExperimentSite.Box(table.pos(), Math.max(bench.radius(), bench.constructionRadius()),
                        bench.height() + (bench.constructionRadius() > bench.radius() ? 1 : 0));
    }

    ExperimentSite.Box postBox() {
        return bench == null ? new ExperimentSite.Box(table.pos(), 2, 5)
                : new ExperimentSite.Box(table.pos(), bench.radius, bench.height);
    }

    int send(int ticks, int target) {
        int amount = Math.min(Math.min(supply, CAPACITY - receiver), Math.min(target - delivered, RATE * ticks));
        if (amount <= 0) return 0;
        supply -= amount;
        receiver += amount;
        delivered += amount;
        return amount;
    }

    private static BlockPos rotate(BlockPos root, Direction outlet, int x, int y, int z) {
        Direction south = outlet.getClockWise();
        return root.offset(x * outlet.getStepX() + z * south.getStepX(), y,
                x * outlet.getStepZ() + z * south.getStepZ());
    }

    /** A door is one paid cell with two block states, both inside the same chunk. */
    record Cell(BlockPos pos, BlockState state, BlockState upper) {
        private static final Codec<Cell> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Cell::pos),
                BlockState.CODEC.fieldOf("state").forGetter(Cell::state),
                BlockState.CODEC.optionalFieldOf("upper").forGetter(cell -> Optional.ofNullable(cell.upper()))
        ).apply(i, (pos, state, upper) -> new Cell(pos, state, upper.orElse(null))));

        Cell(BlockPos pos, BlockState state) { this(pos, state, null); }
    }

    /** A simple enclosed room with the required interior dimensions. */
    static ArrayList<Cell> room(BlockPos root, Direction facing, int radius, int height, boolean enclosed) {
        var cells = new ArrayList<Cell>();
        var wall = Blocks.COBBLESTONE.defaultBlockState();
        int edge = enclosed ? radius + 1 : radius;
        for (int x = -edge; x <= edge; x++) for (int z = -edge; z <= edge; z++)
            cells.add(new Cell(rotate(root, facing, x, -1, z), wall));
        if (!enclosed) return cells;
        for (int y = 0; y < height; y++) for (int x = -edge; x <= edge; x++) for (int z = -edge; z <= edge; z++) {
            if (Math.abs(x) != edge && Math.abs(z) != edge || x == radius && z == edge && y < 2) continue;
            cells.add(new Cell(rotate(root, facing, x, y, z), wall));
        }
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, facing.getClockWise());
        cells.add(new Cell(rotate(root, facing, radius, 0, edge), door, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER)));
        for (int x = -edge; x <= edge; x++) for (int z = -edge; z <= edge; z++)
            cells.add(new Cell(rotate(root, facing, x, height, z), wall));
        return cells;
    }

    static List<Cell> layout(BlockPos root, Direction outlet) {
        var cells = room(root, outlet, 2, 5, true);
        cells.add(new Cell(rotate(root, outlet, 2, 0, 0), Blocks.TORCH.defaultBlockState()));
        for (int x = -1; x <= 1; x++)
            cells.add(new Cell(rotate(root, outlet, x, 0, -1), FRContents.Blocks.EXPERIMENT_BENCH.get().defaultBlockState()));
        BlockState tank = FRContents.Blocks.EXPERIMENT_TANK.get().defaultBlockState();
        cells.add(new Cell(rotate(root, outlet, -2, 0, 1), tank));
        cells.add(new Cell(rotate(root, outlet, 0, 0, 1), tank));
        cells.add(new Cell(rotate(root, outlet, -1, 0, 0), AllBlocks.HAND_CRANK.getDefaultState()
                .setValue(BlockStateProperties.FACING, outlet.getCounterClockWise())));
        cells.add(new Cell(rotate(root, outlet, -1, 0, 1), FRContents.Blocks.FLUID_PROTOTYPE.get().defaultBlockState()
                .setValue(PrototypeTuyereBlock.PUMP, true).setValue(PrototypeTuyereBlock.FACING, outlet)));
        return List.copyOf(cells);
    }
}
