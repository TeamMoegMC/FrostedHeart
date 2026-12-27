package com.teammoeg.frostedheart.content.town;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteBuilding;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenchBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRun;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSite;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableIndex;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * 开工后的实验按时间推进，不需要区块加载：真实卸载实验台所在区块后到点、结算与回来后的落地，研究员班次，在场时世界被改动才暂停，
 * 两台争最后一次，离开期间研究在别处完成，卸载的实验仍占着空间，拆台，以及没有记录的实验台补建记录。
 * <p>
 * A started experiment keeps time without its chunk: a run finishing while its chunk is genuinely unloaded and settling
 * once it loads, researchers' shifts, only a changed world pausing a loaded run, two tables after the last run, the
 * research finishing elsewhere meanwhile, an unloaded run keeping its space, breaking the table, and a table carrying
 * its own run on without a record. Each test runs in a batch of its own: they install their own definitions and some
 * set the time of day.
 */
@GameTestHolder("frostedresearch_offline")
@PrefixGameTestTemplate(false)
public final class ExperimentOfflineRunGameTests {
    static final ResourceLocation PROJECT = new ResourceLocation("frostedresearch_offline", "offline_study");
    static final ResourceLocation RESULT = new ResourceLocation("frostedresearch_offline", "offline_result");
    /** The default 5x5x5 site. */
    static final String SITE = "{\"site\":{\"size\":5,\"height\":5}}";

    private ExperimentOfflineRunGameTests() {
    }

    /** A site far from every structure and other test, centred in its chunk so its box stays in that chunk. */
    static BlockPos remote(int index) {
        return new BlockPos(3000 + 64 * index + 8, 80, 3000 + 8);
    }

    /** One timed experiment: a clay ball on a bench, used up into a brick. */
    static KnowledgeDefinitions.Snapshot install(int duration, int count, String space) {
        var previous = KnowledgeDefinitions.current();
        var project = ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"title":"Offline study","results":["frostedresearch_offline:offline_result"],"stages":[
                  {"id":"trial","tasks":[{"requirement":{"id":"timed","type":"experiment","title":"Timed","duration":%d,"count":%d,
                    "materials":[{"item":"minecraft:clay_ball"}],"result":{"item":"minecraft:brick"},"space":%s}}]}
                ]}
                """.formatted(duration, count, space))).getOrThrow(false, message -> {
            throw new IllegalStateException(message);
        });
        KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, Map.of(),
                Map.of(RESULT, new ResultDefinition(new ResearchResult.Finding(RESULT, List.of()), "Finding", "", List.of(), true)),
                Map.of(), Map.of(), Map.of(PROJECT, project), List.of()));
        return previous;
    }

    /**
     * A team with the study open, the remote chunks it forces, and what to put back afterwards. The server runs at the
     * game's real speed until it is closed.
     */
    static final class Fixture implements AutoCloseable {
        final GameTestHelper h;
        final ServerLevel level;
        final TeamDataHolder team;
        final UUID run;
        final FakePlayer player;
        private final KnowledgeDefinitions.Snapshot previous;
        private final long day;
        private final List<BlockPos> forced = new ArrayList<>();
        private boolean closed;

        Fixture(GameTestHelper h, String name, int duration, int count, String space) {
            this(h, name, install(duration, count, space));
        }

        /** Run an alternative definition of the same test project with the usual remote chunk cleanup. */
        Fixture(GameTestHelper h, String name, KnowledgeDefinitions.Snapshot previous) {
            this.h = h;
            level = h.getLevel();
            day = level.getDayTime();
            this.previous = previous;
            team = TownBuildingGameTests.newTeam(h, name);
            run = KnowledgeService.forTeam(team, level.getGameTime()).creativeResearchRun(PROJECT).orElseThrow();
            player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
            RealTimeTicks.hold();
        }

        KnowledgeDefinitions.Snapshot savedDefinitions() { return previous; }

        void force(BlockPos pos, boolean on) {
            level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, on);
            if (on) {
                forced.add(pos);
                level.getChunkAt(pos);
            } else forced.remove(pos);
        }

        boolean unloaded(BlockPos pos) {
            return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null;
        }

        ExperimentTableBlockEntity table(BlockPos at) {
            return site(level, team, at);
        }

        ExperimentBenchBlockEntity bench(BlockPos pos, ItemStack stack) {
            return placeBench(level, pos, stack);
        }

        /** The block entities are new after a chunk loads again. */
        ExperimentTableBlockEntity tableAt(BlockPos pos) {
            return (ExperimentTableBlockEntity) level.getBlockEntity(pos);
        }

        ExperimentBenchBlockEntity benchAt(BlockPos pos) {
            return (ExperimentBenchBlockEntity) level.getBlockEntity(pos);
        }

        Optional<ExperimentRun> record(BlockPos table) {
            return ExperimentRunClock.find(team, new ExperimentTableIndex.Key(level.dimension(), table));
        }

        /** Whether the team's knowledge holds every run the requirement asks for. */
        boolean done() {
            return KnowledgeService.forTeam(team, level.getGameTime()).experimentRequirement(run, "timed").isEmpty();
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            RealTimeTicks.release();
            // A failed test leaves no run behind for the clock to keep releasing.
            ExperimentRunClock.clear(team, Optional.empty());
            for (var job : com.teammoeg.frostedresearch.knowledge.experiment.DeskAssignments.jobs(team.getId()))
                com.teammoeg.frostedresearch.knowledge.experiment.DeskAssignments.cancel(team, level, job.pos(), job.run(), job.task());
            for (BlockPos pos : List.copyOf(forced)) level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, false);
            level.setDayTime(day);
            KnowledgeDefinitions.install(previous);
        }
    }

    /** A cleared 7x7x7 site on a stone floor, whatever the world has there, with the team's table in the middle. */
    static ExperimentTableBlockEntity site(ServerLevel level, TeamDataHolder team, BlockPos at) {
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++) {
                level.setBlockAndUpdate(at.offset(x, -1, z), Blocks.STONE.defaultBlockState());
                for (int y = 0; y <= 6; y++) level.setBlockAndUpdate(at.offset(x, y, z), Blocks.AIR.defaultBlockState());
            }
        level.setBlockAndUpdate(at, FRContents.Blocks.EXPERIMENT_TABLE.get().defaultBlockState());
        var table = (ExperimentTableBlockEntity) level.getBlockEntity(at);
        IOwnerTile.trySetOwner(table, team.getId());
        return table;
    }

    static ExperimentBenchBlockEntity placeBench(ServerLevel level, BlockPos pos, ItemStack stack) {
        level.setBlockAndUpdate(pos, FRContents.Blocks.EXPERIMENT_BENCH.get().defaultBlockState());
        var bench = (ExperimentBenchBlockEntity) level.getBlockEntity(pos);
        bench.setStack(stack);
        return bench;
    }

    /**
     * 每刻查一次，满足后接着做；超过次数就收拾现场再失败，免得测试超时留下定义和强制加载的区块。
     * Checks every tick and goes on once the condition holds; past the limit it cleans up and fails, so a timeout never
     * leaves the definitions or forced chunks behind.
     */
    static void await(Fixture f, int limit, BooleanSupplier condition, Supplier<String> failure, Runnable next) {
        f.h.runAfterDelay(1, () -> {
            try {
                if (condition.getAsBoolean()) next.run();
                else if (limit <= 0) throw new GameTestAssertException(failure.get());
                else await(f, limit - 1, condition, failure, next);
            } catch (RuntimeException | Error e) {
                f.close();
                throw e;
            }
        });
    }

    /** Runs the setup, cleaning up when it fails. */
    static void guard(Fixture f, Runnable body) {
        try {
            body.run();
        } catch (RuntimeException | Error e) {
            f.close();
            throw e;
        }
    }

    static void finish(Fixture f) {
        f.close();
        f.h.succeed();
    }

    /** Whether no clay is left and a brick stands on one of the benches. */
    static boolean settled(Fixture f, BlockPos... benches) {
        boolean brick = false;
        for (BlockPos pos : benches) {
            var stack = f.benchAt(pos).stack();
            if (stack.is(Items.CLAY_BALL)) return false;
            brick |= stack.is(Items.BRICK);
        }
        return brick;
    }

    static boolean unlocked(Fixture f, BlockPos... benches) {
        for (BlockPos pos : benches) if (f.benchAt(pos).lockKind() != null) return false;
        return true;
    }

    @GameTest(template = "empty", batch = "offline_old_town_data", timeoutTicks = 20)
    public static void townDataSavedWithTheRemovedCommissionStillLoads(GameTestHelper h) {
        var team = TownBuildingGameTests.newTeam(h, "offline-old-town");
        TeamTownData data = team.getData(FHSpecialDataTypes.TOWN_DATA);
        var saved = (net.minecraft.nbt.CompoundTag) TeamTownData.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, data)
                .getOrThrow(false, message -> {
                    throw new IllegalStateException(message);
                });
        // The shape the research commission saved before it was removed.
        var workshop = new net.minecraft.nbt.CompoundTag();
        workshop.put("tables", new net.minecraft.nbt.ListTag());
        workshop.put("refunds", new net.minecraft.nbt.ListTag());
        saved.put("experimentWorkshop", workshop);
        var loaded = TeamTownData.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved);
        h.assertTrue(loaded.result().isPresent(), "a town saved with the old commission still loads: " + loaded.error());
        h.assertTrue(loaded.result().get().name.equals(data.name), "and keeps its own fields: " + loaded.result().get().name);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "offline_lines", timeoutTicks = 20)
    public static void onlyWhatTheWorldChangesPausesAStartedRun(GameTestHelper h) {
        var base = ExperimentReport.Tier.BASE;
        var special = ExperimentReport.Tier.SPECIAL;
        h.assertTrue(new ExperimentReport.Line("site.leaky", List.of(), false, special).pausesStarted()
                && new ExperimentReport.Line("site.floor", List.of(), false, base).pausesStarted()
                && new ExperimentReport.Line("site.block", List.of(), false, special).pausesStarted()
                && new ExperimentReport.Line("bench.material", List.of(), false).pausesStarted(), "blocks, creatures and benches still pause");
        h.assertTrue(!new ExperimentReport.Line("site.light", List.of(), false, special).pausesStarted()
                && !new ExperimentReport.Line("site.temperature", List.of(), false, special).pausesStarted(), "light and temperature count at the start only");
        h.assertTrue(!new ExperimentReport.Line("site.unloaded", List.of(), false, base).pausesStarted(), "an unloaded part of the box stays as it was");
        h.assertTrue(!new ExperimentReport.Line("researchers.off_shift", List.of(), false, ExperimentReport.Tier.CREW).pausesStarted(),
                "researchers are the run clock's to judge");
        h.succeed();
    }

    /**
     * 作弊跳过等待：很长的实验立即走完，照常消耗黏土、计入研究；别的研究的实验不受影响。
     * The cheat-mode skip: a long run finishes at once, uses up its clay and counts toward the research, while another
     * research's runs are left alone.
     */
    @GameTest(template = "empty", batch = "offline_skip", timeoutTicks = 300)
    public static void cheatSkipFinishesARunAtOnce(GameTestHelper h) {
        var f = new Fixture(h, "offline-skip", 1_000_000, 1, SITE);
        BlockPos at = remote(30), clay = at.offset(0, 0, 2), spare = at.offset(1, 0, 2);
        var server = h.getLevel().getServer();
        guard(f, () -> {
            f.force(at, true);
            var table = f.table(at);
            f.bench(clay, new ItemStack(Items.CLAY_BALL));
            f.bench(spare, ItemStack.EMPTY);
            h.assertTrue(table.select(f.player, f.run, "timed") && table.start(f.player), "the table starts: " + table.message() + " " + table.reason());
            h.assertTrue(ExperimentRunClock.skip(server, f.team, UUID.randomUUID(), "timed") == 0, "another research's runs are left alone");
            h.assertTrue(ExperimentRunClock.skip(server, f.team, f.run, "other") == 0, "another task's runs are left alone");
            h.assertTrue(ExperimentRunClock.skip(server, f.team, f.run, "timed") == 1, "the run of this task is skipped");
            h.assertTrue(f.done(), "the team's knowledge counts the run at once");
        });
        await(f, 200, () -> settled(f, clay, spare), () -> "the clay is used up into a brick: " + f.benchAt(clay).stack() + " " + f.benchAt(spare).stack(),
                () -> finish(f));
    }

    @GameTest(template = "empty", batch = "offline_unloaded", timeoutTicks = 1400)
    public static void aRunFinishesWhileItsChunkIsUnloaded(GameTestHelper h) {
        var f = new Fixture(h, "offline-unloaded", 200, 1, SITE);
        BlockPos at = remote(0), clay = at.offset(0, 0, 2), spare = at.offset(1, 0, 2);
        guard(f, () -> {
            f.force(at, true);
            var table = f.table(at);
            f.bench(clay, new ItemStack(Items.CLAY_BALL));
            f.bench(spare, ItemStack.EMPTY);
            h.assertTrue(table.select(f.player, f.run, "timed") && table.start(f.player), "the table starts: " + table.message() + " " + table.reason());
            h.assertTrue(f.record(at).map(record -> record.status() == ExperimentTableBlockEntity.Status.RUNNING).orElse(false),
                    "starting leaves a run record in the team's data");
            f.force(at, false);
        });
        await(f, 400, () -> f.unloaded(at), () -> "the site unloads", () -> {
            int left = f.record(at).orElseThrow().progress();
            await(f, 700, () -> f.record(at).map(record -> record.outcome() == ExperimentRun.Outcome.SETTLE).orElse(false),
                    () -> "the run finishes unloaded: " + f.record(at).map(ExperimentRun::progress), () -> {
                        h.assertTrue(f.unloaded(at), "the site is still unloaded when the run finishes");
                        h.assertTrue(f.done(), "the team's knowledge counts the run");
                        h.assertTrue(f.record(at).orElseThrow().progress() > left, "time passed while nobody had the chunk loaded");
                        f.force(at, true);
                        await(f, 100, () -> f.record(at).isEmpty(), () -> "the loaded table settles the run", () -> {
                            h.assertTrue(settled(f, clay, spare), "the clay is used up and a brick is on a bench: "
                                    + f.benchAt(clay).stack() + " " + f.benchAt(spare).stack());
                            h.assertTrue(unlocked(f, clay, spare), "the benches are free again");
                            var loaded = f.tableAt(at);
                            h.assertTrue(loaded.status() == ExperimentTableBlockEntity.Status.IDLE && loaded.message().equals("completed_away")
                                    && loaded.completed() == 1, "the table says the run finished while away: " + loaded.message());
                            finish(f);
                        });
                    });
        });
    }

    /** A working institute in the test structure, as the post tests build it. */
    private static ResearchInstituteBuilding workingInstitute(GameTestHelper h, TeamDataHolder holder) {
        ResearchInstituteBlockEntity core = ResearchInstituteGameTests.furnishedInstitute(h, holder, h.absolutePos(new BlockPos(2, 2, 2)));
        ResearchInstituteBuilding institute = core.getBuilding().orElseThrow();
        core.refresh_safe(institute);
        institute.setAverageLight(15);
        institute.setTemperature(40);
        institute.setConnectivityWorkable(true);
        return institute;
    }

    @GameTest(template = "phase0a_empty", batch = "offline_crew", timeoutTicks = 2200)
    public static void researchersWorkOnlyTheirShiftWhileUnloaded(GameTestHelper h) {
        var f = new Fixture(h, "offline-crew", 400, 1, "{\"site\":{\"size\":5,\"height\":5},\"researchers\":{\"count\":1}}");
        BlockPos at = remote(1), clay = at.offset(0, 0, 2);
        guard(f, () -> {
            var institute = workingInstitute(h, f.team);
            Resident researcher = ResearchInstituteGameTests.researcher("Shift", 50, 0);
            TeamTownData data = f.team.getData(FHSpecialDataTypes.TOWN_DATA);
            data.residents.put(researcher.getUUID(), researcher);
            institute.addResident(researcher);
            f.level.setDayTime(6000);
            f.force(at, true);
            var table = f.table(at);
            f.bench(clay, new ItemStack(Items.CLAY_BALL));
            h.assertTrue(table.select(f.player, f.run, "timed"), "the experiment is chosen and its post goes up");
            h.assertTrue(table.start(f.player), "with the researcher on post the run starts: " + table.reason());
            f.force(at, false);
        });
        await(f, 400, () -> f.unloaded(at), () -> "the site unloads", () -> {
            f.level.setDayTime(13000);
            await(f, 60, () -> f.record(at).map(record -> record.reason().equals("researchers.off_shift")).orElse(false),
                    () -> "the run pauses off shift: " + f.record(at).map(ExperimentRun::reason), () -> {
                        int paused = f.record(at).orElseThrow().progress();
                        h.runAfterDelay(60, () -> guard(f, () -> {
                            h.assertTrue(f.record(at).orElseThrow().progress() == paused && f.unloaded(at),
                                    "no time counts off shift, loaded or not");
                            f.level.setDayTime(6000);
                            await(f, 60, () -> f.record(at).orElseThrow().progress() > paused,
                                    () -> "the run resumes on shift", () ->
                                            await(f, 900, () -> f.record(at).map(record -> record.outcome() == ExperimentRun.Outcome.SETTLE).orElse(false),
                                                    () -> "the run finishes on shift", () -> {
                                                        h.assertTrue(f.done() && f.unloaded(at), "the run counts while its chunk stays unloaded");
                                                        f.force(at, true);
                                                        await(f, 100, () -> f.record(at).isEmpty(), () -> "the table settles on load", () -> {
                                                            h.assertTrue(f.benchAt(clay).stack().is(Items.BRICK), "the clay became a brick");
                                                            finish(f);
                                                        });
                                                    }));
                        }));
                    });
        });
    }

    /** Stone walls and a roof around the 5x5x5 box, leaving it a closed dark room whatever surrounds the site. */
    private static void room(Fixture f, BlockPos at) {
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++) {
                f.level.setBlockAndUpdate(at.offset(x, 5, z), Blocks.STONE.defaultBlockState());
                if (Math.abs(x) == 3 || Math.abs(z) == 3)
                    for (int y = 0; y < 5; y++) f.level.setBlockAndUpdate(at.offset(x, y, z), Blocks.STONE.defaultBlockState());
            }
    }

    @GameTest(template = "empty", batch = "offline_world", timeoutTicks = 1200)
    public static void onlyAChangedWorldPausesALoadedRun(GameTestHelper h) {
        var f = new Fixture(h, "offline-world", 20000, 1,
                "{\"site\":{\"size\":5,\"height\":5},\"light\":{\"max\":4},\"blocks\":[{\"block\":\"minecraft:gold_block\"}]}");
        BlockPos at = remote(2), gold = at.offset(-2, 0, 2);
        guard(f, () -> {
            f.force(at, true);
            f.table(at);
            room(f, at);
            f.level.setBlockAndUpdate(gold, Blocks.GOLD_BLOCK.defaultBlockState());
            f.bench(at.offset(0, 0, 2), new ItemStack(Items.CLAY_BALL));
        });
        // The light engine darkens the new room over the next ticks.
        h.runAfterDelay(40, () -> guard(f, () -> {
            var table = f.tableAt(at);
            h.assertTrue(table.select(f.player, f.run, "timed") && table.start(f.player), "the dark room with its gold block starts: " + table.reason());
            // Light the room: light counts at the start only.
            f.level.setBlockAndUpdate(at.offset(-1, 0, -1), Blocks.GLOWSTONE.defaultBlockState());
        }));
        h.runAfterDelay(180, () -> guard(f, () -> {
            var record = f.record(at).orElseThrow();
            h.assertTrue(f.tableAt(at).report().lines().stream().anyMatch(line -> line.key().equals("site.light") && !line.ok()),
                    "the lit room fails the light line: " + f.tableAt(at).report().lines());
            h.assertTrue(record.status() == ExperimentTableBlockEntity.Status.RUNNING && record.hold().isEmpty() && record.progress() > 0,
                    "a lit room keeps running: " + record.reason() + " hold=" + record.hold());
            f.level.setBlockAndUpdate(gold, Blocks.AIR.defaultBlockState());
            await(f, 200, () -> f.record(at).map(value -> value.status() == ExperimentTableBlockEntity.Status.PAUSED).orElse(false),
                    () -> "taking the gold block away pauses the run", () -> {
                        var paused = f.record(at).orElseThrow();
                        h.assertTrue(paused.hold().equals("site.block") && paused.reason().equals("site.block")
                                        && f.tableAt(at).status() == ExperimentTableBlockEntity.Status.PAUSED,
                                "the table names the missing block and shows the pause: " + paused.hold());
                        int progress = paused.progress();
                        f.level.setBlockAndUpdate(gold, Blocks.GOLD_BLOCK.defaultBlockState());
                        await(f, 200, () -> f.record(at).map(value -> value.status() == ExperimentTableBlockEntity.Status.RUNNING
                                        && value.progress() > progress).orElse(false),
                                () -> "putting the gold block back resumes the run", () -> {
                                    f.tableAt(at).stop(f.player);
                                    h.assertTrue(f.record(at).isEmpty(), "stopping ends the record");
                                    finish(f);
                                });
                    });
        }));
    }

    @GameTest(template = "empty", batch = "offline_two_tables", timeoutTicks = 800)
    public static void twoTablesAfterTheLastRunCountOnce(GameTestHelper h) {
        var f = new Fixture(h, "offline-two", 100, 1, SITE);
        BlockPos first = remote(3), second = remote(4);
        guard(f, () -> {
            for (BlockPos at : List.of(first, second)) {
                f.force(at, true);
                var table = f.table(at);
                f.bench(at.offset(0, 0, 2), new ItemStack(Items.CLAY_BALL));
                h.assertTrue(table.select(f.player, f.run, "timed") && table.start(f.player), "both tables start the last run");
            }
        });
        await(f, 500, () -> f.record(first).isEmpty() && f.record(second).isEmpty(), () -> "both runs end", () -> {
            boolean a = f.benchAt(first.offset(0, 0, 2)).stack().is(Items.BRICK), b = f.benchAt(second.offset(0, 0, 2)).stack().is(Items.BRICK);
            h.assertTrue(a != b, "exactly one table used its clay: " + a + " " + b);
            h.assertTrue(f.benchAt((a ? second : first).offset(0, 0, 2)).stack().is(Items.CLAY_BALL), "the other keeps its clay");
            h.assertTrue(unlocked(f, first.offset(0, 0, 2), second.offset(0, 0, 2)) && f.done(), "both benches are free and the run counted once");
            finish(f);
        });
    }

    @GameTest(template = "empty", batch = "offline_released", timeoutTicks = 1000)
    public static void researchFinishedElsewhereReleasesAnUnloadedRun(GameTestHelper h) {
        var f = new Fixture(h, "offline-released", 6000, 1, SITE);
        BlockPos at = remote(5), clay = at.offset(0, 0, 2);
        guard(f, () -> {
            f.force(at, true);
            var table = f.table(at);
            f.bench(clay, new ItemStack(Items.CLAY_BALL));
            h.assertTrue(table.select(f.player, f.run, "timed") && table.start(f.player), "the run starts");
            f.force(at, false);
        });
        await(f, 400, () -> f.unloaded(at), () -> "the site unloads", () -> {
            h.assertTrue(KnowledgeService.forTeam(f.team, f.level.getGameTime()).recordExperiment(f.run, "timed").succeeded(),
                    "the requirement is met another way");
            await(f, 60, () -> f.record(at).map(record -> record.outcome() == ExperimentRun.Outcome.RELEASE).orElse(false),
                    () -> "the unloaded run is released", () -> {
                        f.force(at, true);
                        await(f, 100, () -> f.record(at).isEmpty(), () -> "the table lets the run go on load", () -> {
                            h.assertTrue(f.benchAt(clay).stack().is(Items.CLAY_BALL) && unlocked(f, clay), "nothing was used up");
                            h.assertTrue(f.tableAt(at).status() == ExperimentTableBlockEntity.Status.IDLE, "the table lets the satisfied experiment go");
                            finish(f);
                        });
                    });
        });
    }

    @GameTest(template = "empty", batch = "offline_space", timeoutTicks = 800)
    public static void anUnloadedRunStillHoldsItsSpace(GameTestHelper h) {
        var f = new Fixture(h, "offline-space", 20000, 1, SITE);
        BlockPos at = remote(6);
        guard(f, () -> {
            f.force(at, true);
            var table = f.table(at);
            f.bench(at.offset(0, 0, 2), new ItemStack(Items.CLAY_BALL));
            h.assertTrue(table.select(f.player, f.run, "timed") && table.start(f.player), "the run starts");
            f.force(at, false);
        });
        await(f, 400, () -> f.unloaded(at), () -> "the site unloads", () -> {
            BlockPos neighbour = at.offset(3, 0, 0);
            var overlapping = ExperimentTableIndex.occupying(f.level.dimension(), new ExperimentSite.Box(neighbour, 2, 5), neighbour);
            h.assertTrue(overlapping.size() == 1 && overlapping.get(0).pos().equals(at),
                    "a table beside it finds the unloaded run in its space: " + overlapping);
            f.force(at, true);
            await(f, 100, () -> f.tableAt(at) != null && f.tableAt(at).started(), () -> "the table loads", () -> {
                f.tableAt(at).stop(f.player);
                h.assertTrue(f.record(at).isEmpty() && ExperimentTableIndex.occupying(f.level.dimension(),
                        new ExperimentSite.Box(neighbour, 2, 5), neighbour).isEmpty(), "stopping frees the space");
                finish(f);
            });
        });
    }

    @GameTest(template = "empty", batch = "offline_broken", timeoutTicks = 400)
    public static void breakingTheTableEndsItsRun(GameTestHelper h) {
        var f = new Fixture(h, "offline-broken", 20000, 1, SITE);
        BlockPos at = remote(7), clay = at.offset(0, 0, 2);
        guard(f, () -> {
            f.force(at, true);
            var table = f.table(at);
            f.bench(clay, new ItemStack(Items.CLAY_BALL));
            h.assertTrue(table.select(f.player, f.run, "timed") && table.start(f.player), "the run starts");
        });
        h.runAfterDelay(45, () -> guard(f, () -> {
            h.assertTrue(f.record(at).map(record -> record.progress() > 0).orElse(false), "the run makes progress");
            f.level.removeBlock(at, false);
            h.assertTrue(f.record(at).isEmpty(), "breaking the table ends its record");
            h.assertTrue(f.benchAt(clay).stack().is(Items.CLAY_BALL) && unlocked(f, clay), "the clay stays and its bench is free");
            finish(f);
        }));
    }

    @GameTest(template = "empty", batch = "offline_adopt", timeoutTicks = 600)
    public static void aTableWithoutARecordCarriesItsOwnRunOn(GameTestHelper h) {
        var f = new Fixture(h, "offline-adopt", 20000, 1, SITE);
        BlockPos at = remote(8);
        guard(f, () -> {
            f.force(at, true);
            var table = f.table(at);
            f.bench(at.offset(0, 0, 2), new ItemStack(Items.CLAY_BALL));
            h.assertTrue(table.select(f.player, f.run, "timed") && table.start(f.player), "the run starts");
        });
        h.runAfterDelay(65, () -> guard(f, () -> {
            int progress = f.tableAt(at).progress();
            h.assertTrue(progress > 0, "the run makes progress");
            h.assertTrue(ExperimentRunClock.clear(f.team, Optional.of(new ExperimentTableIndex.Key(f.level.dimension(), at))) == 1
                    && f.record(at).isEmpty(), "the command forgets the record");
            await(f, 60, () -> f.record(at).isPresent(), () -> "the table records its own run again", () -> {
                var record = f.record(at).orElseThrow();
                h.assertTrue(record.progress() >= progress && record.tableId().equals(f.tableAt(at).tableId()),
                        "the run goes on from the table's own progress: " + record.progress() + " >= " + progress);
                f.tableAt(at).stop(f.player);
                finish(f);
            });
        }));
    }
}
