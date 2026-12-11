package com.teammoeg.frostedresearch.knowledge.experiment;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentPreparation.Notice;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentPreparation.Pending;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentPreparation.Shortfall;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Tier;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSitePlan.Kind;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSitePlan.Unit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 研究员布置实验空间的施工单、物料规则与存档格式：施工单只补研究员能补的并按顺序排好，做不到的留给玩家；
 * 只有合适的库存才拿来当建材、门和实验桌；布置记录、退料和留言随队伍数据保存，旧存档照常读取。
 * <p>
 * The work list, the stock rules and the save format of site preparation: the work list covers what researchers can do,
 * in order, and leaves the rest to the player; only fitting stock serves as building blocks, doors and benches; a
 * preparation, returned stock and waiting tips survive the team data's save, and an older save still reads.
 */
@GameTestHolder("frostedresearch_prepare")
@PrefixGameTestTemplate(false)
public final class ExperimentSitePlanGameTests {
    private ExperimentSitePlanGameTests() {
    }

    /**
     * 远离其他测试的场地，位于区块中心；高悬在空中，四周和头顶都是开放的天空，不受测试世界地形影响。
     * A site far from every structure and other test, centred in its chunk, and high in the air: open sky all round
     * and above whatever the test world's terrain is.
     */
    static BlockPos remote(int index) {
        return new BlockPos(3000 + 64 * index + 8, 200, 3000 + 8);
    }

    static ProjectRequirement requirement(String space) {
        return ProjectRequirement.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"id":"timed","type":"experiment","title":"Timed","duration":100,"count":1,
                 "materials":[{"item":"minecraft:clay_ball","count":3}],"result":{"item":"minecraft:brick"},"space":%s}
                """.formatted(space))).getOrThrow(false, message -> {
            throw new IllegalStateException(message);
        });
    }

    private static List<Unit> of(ExperimentSitePlan.Plan plan, Kind kind) {
        return plan.units().stream().filter(unit -> unit.kind() == kind).toList();
    }

    /** The first eight paid deliveries depend on the bench behind them. Only the next tick may install it. */
    @GameTest(template = "empty", batch = "landing_attempt_budget", timeoutTicks = 40)
    public static void deferredItemsLeaveTheNextLandingTurnToTheirBench(GameTestHelper h) {
        var level = h.getLevel();
        var at = h.absolutePos(new BlockPos(2, 16, 2));
        var bench = at.east();
        var definition = requirement("{\"site\":{\"size\":5,\"height\":5}}");
        var units = new ArrayList<Unit>();
        var paid = new ArrayList<Pending>();
        for (int i = 0; i < ExperimentPreparations.LAND_PER_TICK; i++) {
            units.add(new Unit(Kind.ITEM, at, Direction.NORTH, 0, 1));
            paid.add(new Pending(i, new ItemStack(Items.CLAY_BALL)));
        }
        paid.add(new Pending(units.size(), new ItemStack(FRContents.Blocks.EXPERIMENT_BENCH.get())));
        units.add(Unit.block(Kind.BENCH, bench));
        var team = new com.teammoeg.chorda.dataholders.team.TeamDataHolder(UUID.randomUUID(), null);
        var prep = new ExperimentPreparation(level.dimension(), at, UUID.randomUUID(), UUID.randomUUID(), "timed", UUID.randomUUID(),
                "Timed", Optional.of(new ExperimentSite.Box(at, 2, 5)), new ProjectRequirement.Researchers(1, 0),
                units, new ExperimentReport(List.of()), units.size(), 0, units.size(), paid, List.of(), "landing", true);
        h.assertTrue(ExperimentPreparations.landPending(level, team, prep, definition) == 0 && prep.pending().equals(paid),
                "eight deferred attempts exhaust one tick, retaining the actual items");
        h.assertTrue(ExperimentPreparations.landPending(level, team, prep, definition) == 1
                && level.getBlockState(bench).is(FRContents.Blocks.EXPERIMENT_BENCH.get())
                && prep.pending().equals(paid.subList(0, paid.size() - 1)), "the bench lands on the next turn");
        level.removeBlock(bench, false);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "prepare_plan", timeoutTicks = 100)
    public static void thePlanCoversWhatResearchersCanDoAndLeavesTheRest(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = remote(40);
        level.setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
        try {
            level.getChunkAt(at);
            // A 9x9 stone floor with nothing above it, two holes and a fence post in the floor.
            for (int x = -4; x <= 4; x++)
                for (int z = -4; z <= 4; z++) {
                    level.setBlockAndUpdate(at.offset(x, -1, z), Blocks.STONE.defaultBlockState());
                    for (int y = 0; y <= 7; y++) level.setBlockAndUpdate(at.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            level.setBlockAndUpdate(at, FRContents.Blocks.EXPERIMENT_TABLE.get().defaultBlockState());
            BlockPos hole = at.offset(1, -1, 1), otherHole = at.offset(-2, -1, 0), fence = at.offset(-2, -1, -2);
            level.setBlockAndUpdate(hole, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(otherHole, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(fence, Blocks.OAK_FENCE.defaultBlockState());
            var definition = requirement("{\"site\":{\"size\":5,\"height\":5},\"exposure\":\"enclosed\","
                    + "\"blocks\":[{\"block\":\"minecraft:gold_block\"}],\"entities\":[{\"entity\":\"minecraft:cow\"}]}");
            var plan = ExperimentSitePlan.plan(level, at, definition, Direction.SOUTH);

            var floors = of(plan, Kind.FLOOR);
            h.assertTrue(floors.size() == 2 && floors.stream().anyMatch(unit -> unit.pos().equals(hole))
                    && floors.stream().anyMatch(unit -> unit.pos().equals(otherHole)), "both holes are filled, the fence is not: " + floors);
            h.assertTrue(plan.manual().stream().anyMatch(line -> line.key().equals("site.floor")),
                    "the fence in the floor is the player's: " + plan.manual());
            h.assertTrue(plan.manual().stream().anyMatch(line -> line.key().equals("site.entity")),
                    "so is the cow the experiment wants: " + plan.manual());
            h.assertTrue(plan.manual().stream().noneMatch(line -> line.key().equals("site.leaky") || line.key().equals("site.block")),
                    "researchers close the room and bring the gold block themselves: " + plan.manual());

            // The shell: a 7x7 ring five high around the box and a 7x7 roof, with a doorway on the south side.
            var walls = of(plan, Kind.WALL);
            h.assertTrue(walls.size() == 24 * 5 - 2 + 49, "the ring and the roof, less the doorway: " + walls.size());
            var doors = of(plan, Kind.DOOR);
            h.assertTrue(doors.size() == 1 && doors.get(0).pos().equals(at.offset(0, 0, 3)) && doors.get(0).facing() == Direction.SOUTH,
                    "one door on the side of the player who asked: " + doors);
            h.assertTrue(walls.stream().noneMatch(unit -> unit.pos().equals(at.offset(0, 0, 3)) || unit.pos().equals(at.offset(0, 1, 3))),
                    "no wall goes into the doorway");

            var benches = of(plan, Kind.BENCH);
            h.assertTrue(benches.size() == 1, "one bench holds the clay and then the brick: " + benches);
            BlockPos bench = benches.get(0).pos();
            h.assertTrue(bench.getY() == at.getY() && bench.distManhattan(at) > 1 && !bench.equals(at.offset(0, 0, 2)),
                    "the bench stands on the floor, not beside the table nor in front of the door: " + bench);
            var blocks = of(plan, Kind.BLOCK);
            h.assertTrue(blocks.size() == 1 && blocks.get(0).index() == 0 && !blocks.get(0).pos().equals(bench),
                    "one gold block, on a cell of its own: " + blocks);
            var items = of(plan, Kind.ITEM);
            h.assertTrue(items.size() == 1 && items.get(0).index() == 0 && items.get(0).count() == 3, "the clay goes on as one load: " + items);

            // Floor, shell and door, bench, the space's blocks, then the items.
            List<Kind> order = new ArrayList<>();
            for (Unit unit : plan.units()) if (order.isEmpty() || order.get(order.size() - 1) != unit.kind()) order.add(unit.kind());
            h.assertTrue(order.equals(List.of(Kind.FLOOR, Kind.WALL, Kind.DOOR, Kind.BENCH, Kind.BLOCK, Kind.ITEM)),
                    "the units come in building order: " + order);

            // A site that is complete leaves researchers nothing to do.
            var open = requirement("{\"site\":{\"size\":5,\"height\":5}}");
            level.setBlockAndUpdate(hole, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(otherHole, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(fence, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(at.offset(2, 0, 2), FRContents.Blocks.EXPERIMENT_BENCH.get().defaultBlockState());
            ((ExperimentBenchBlockEntity) level.getBlockEntity(at.offset(2, 0, 2))).setStack(new ItemStack(Items.CLAY_BALL, 3));
            var nothing = ExperimentSitePlan.plan(level, at, open, Direction.SOUTH);
            h.assertTrue(nothing.units().isEmpty() && nothing.manual().isEmpty(), "a ready open site needs nothing: " + nothing);
        } finally {
            level.setChunkForced(at.getX() >> 4, at.getZ() >> 4, false);
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "prepare_stock", timeoutTicks = 20)
    public static void onlyFittingStockServesTheResearchers(GameTestHelper h) {
        var definition = requirement("{\"site\":{\"size\":5,\"height\":5},\"blocks\":[{\"block\":\"minecraft:gold_block\"}]}");
        for (var good : List.of(Items.STONE, Items.COBBLESTONE, Items.OAK_PLANKS, Items.BRICKS))
            h.assertTrue(ExperimentSitePlan.buildingBlock(new ItemStack(good), definition), "a full plain block builds: " + good);
        for (var bad : List.of(Items.SAND, Items.GRAVEL, Items.OAK_LEAVES, Items.ICE, Items.PACKED_ICE, Items.SNOW_BLOCK, Items.TNT,
                Items.CHEST, Items.FURNACE, Items.OAK_SLAB, Items.OAK_STAIRS, Items.STICK, Items.GOLD_BLOCK))
            h.assertTrue(!ExperimentSitePlan.buildingBlock(new ItemStack(bad), definition),
                    "falling, decaying, melting, partial, block-entity, non-block and wanted blocks do not: " + bad);
        h.assertTrue(!ExperimentSitePlan.buildingBlock(new ItemStack(FRContents.Blocks.EXPERIMENT_BENCH.get()), definition)
                && !ExperimentSitePlan.buildingBlock(new ItemStack(FRContents.Blocks.EXPERIMENT_TABLE.get()), definition),
                "nor benches and tables");
        h.assertTrue(ExperimentSitePlan.handDoor(new ItemStack(Items.OAK_DOOR)) && ExperimentSitePlan.handDoor(new ItemStack(Items.SPRUCE_DOOR)),
                "a wooden door opens by hand");
        h.assertTrue(!ExperimentSitePlan.handDoor(new ItemStack(Items.IRON_DOOR)) && !ExperimentSitePlan.handDoor(new ItemStack(Items.STONE)),
                "an iron door needs redstone and stone is no door");
        h.assertTrue(ExperimentSitePlan.bench(new ItemStack(FRContents.Blocks.EXPERIMENT_BENCH.get())) && !ExperimentSitePlan.bench(new ItemStack(Items.CRAFTING_TABLE)),
                "only an experiment bench is a bench");
        var gold = definition.space().blocks().get(0);
        h.assertTrue(ExperimentSitePlan.spaceBlock(new ItemStack(Items.GOLD_BLOCK), gold) && !ExperimentSitePlan.spaceBlock(new ItemStack(Items.IRON_BLOCK), gold),
                "the space's block is the one it names");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "prepare_codec", timeoutTicks = 20)
    public static void aPreparationSurvivesTheSave(GameTestHelper h) {
        BlockPos at = new BlockPos(100, 64, -40);
        UUID table = UUID.randomUUID(), run = UUID.randomUUID(), requester = UUID.randomUUID();
        var units = List.of(Unit.block(Kind.FLOOR, at.offset(1, -1, 0)), new Unit(Kind.DOOR, at.offset(0, 0, 3), Direction.EAST, -1, 1),
                new Unit(Kind.ITEM, at, Direction.NORTH, 0, 3));
        var manual = new ExperimentReport(List.of(new Line("site.light", List.of(Arg.text(7)), false, Tier.SPECIAL)));
        var preparation = new ExperimentPreparation(Level.OVERWORLD, at, table, run, "timed", requester, "Timed",
                Optional.of(new ExperimentSite.Box(at, 2, 5)), new ProjectRequirement.Researchers(2, 1), units, manual, 2, 20, 2,
                List.of(new Pending(1, new ItemStack(Items.OAK_DOOR))), List.of(new Shortfall("building_block", -1, 4)),
                "researchers.off_shift", false);
        var data = new TeamExperimentData();
        data.putPreparation(preparation);
        data.addReturn(new ItemStack(Items.STONE, 5));
        var notice = new Notice(requester, "partial", "Timed", at, List.of(new Line("prepare.short.door", List.of(Arg.text(1)), false, Tier.BASE)));
        data.addNotice(notice);
        var saved = TeamExperimentData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow(false, message -> {
            throw new IllegalStateException(message);
        });
        var back = TeamExperimentData.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow(false, message -> {
            throw new IllegalStateException(message);
        });
        var read = back.preparation(preparation.key()).orElseThrow();
        h.assertTrue(read.units().equals(units) && read.cursor() == 2 && read.work == 20 && read.done() == 2 && !read.finished(),
                "the work list and how far it got come back: " + read.units());
        h.assertTrue(read.tableId().equals(table) && read.run().equals(run) && read.requester().equals(requester)
                && read.requirement().equals("timed") && read.title().equals("Timed"), "so do the table, the run and who asked");
        h.assertTrue(read.box().equals(preparation.box()) && read.crew.equals(preparation.crew), "and the site and the post");
        h.assertTrue(read.pending().size() == 1 && read.pending().get(0).unit() == 1 && read.pending().get(0).stack().is(Items.OAK_DOOR),
                "stock taken while away is kept: " + read.pending());
        h.assertTrue(read.shortfalls().equals(preparation.shortfalls()) && read.reason().equals("researchers.off_shift")
                && read.manual().equals(manual), "so are the shortfalls, the hold-up and what is the player's");
        h.assertTrue(back.returns().size() == 1 && back.returns().get(0).is(Items.STONE) && back.returns().get(0).getCount() == 5,
                "returned stock waits: " + back.returns());
        h.assertTrue(back.notices().equals(List.of(notice)), "and so does the tip for the player who was away: " + back.notices());
        var entry = read.entry();
        h.assertTrue(entry.preparing() && entry.onSite() && !entry.started() && entry.status() == ExperimentTableBlockEntity.Status.PREPARING
                        && entry.researchers().equals(Optional.of(new ProjectRequirement.Researchers(2, 1))) && entry.reason().equals("researchers.off_shift")
                        && entry.progress() == 2 && entry.duration() == 3,
                "the index entry stands without the definition: " + entry);
        // A save from before preparations reads as having none.
        var old = new CompoundTag();
        old.put("runs", new net.minecraft.nbt.ListTag());
        var older = TeamExperimentData.CODEC.parse(NbtOps.INSTANCE, old).getOrThrow(false, message -> {
            throw new IllegalStateException(message);
        });
        h.assertTrue(older.preparations().isEmpty() && older.returns().isEmpty() && older.notices().isEmpty(), "an older save has no preparations");
        h.succeed();
    }
}
