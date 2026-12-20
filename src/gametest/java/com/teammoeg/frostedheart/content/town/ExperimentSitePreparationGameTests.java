package com.teammoeg.frostedheart.content.town;

import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.dataholders.team.TeamsAPI;
import com.teammoeg.chorda.dataholders.team.TeamsAPIProvider;
import com.teammoeg.chorda.dataholders.team.AbstractTeam;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableActionPacket;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableMenu;
import net.minecraft.server.level.ServerPlayer;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.Fixture;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteBuilding;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchPostPlanner;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseBuilding;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionMode;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionType;
import com.teammoeg.frostedheart.content.town.resource.action.TownResourceActions;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenchBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentPreparation;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentPreparations;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSiteSupply;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.await;
import static com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.guard;

/**
 * 研究员布置实验空间：研究所能否派人；场地加载时逐个放下、只用合适的库存、做完留言「准备就绪」后能开工；场地卸载期间照样领料、
 * 回来后放下；缺料的跳过并写进留言；取消与停止时退料、已放下的留着。发起的是假玩家，不在线，所以留言存进队伍数据，
 * 测试据此核对 Tip 的内容。每个用例单独一个批次，因为它们装自己的研究定义并改昼夜。
 * <p>
 * Researchers preparing experiment sites: whether the institute can send anyone; a loaded site getting its units one by
 * one from fitting stock only, ending in a "ready" notice after which the run starts; an unloaded site having its stock
 * taken all the same and put down once it loads; missing stock skipped and listed; cancelling and stopping giving the
 * stock back and leaving what was put down. The player who asks is a fake player, never online, so the tip is kept in
 * the team's data, where the tests read it. Each test has a batch of its own: they install their own definitions and set
 * the time of day.
 */
@net.minecraftforge.gametest.GameTestHolder("frostedresearch_prepare")
@net.minecraftforge.gametest.PrefixGameTestTemplate(false)
public final class ExperimentSitePreparationGameTests {
    /** An enclosed 5x5x5 room that also wants a gold block; the study puts one clay ball on a bench. */
    static final String ROOM = "{\"site\":{\"size\":5,\"height\":5},\"exposure\":\"enclosed\",\"blocks\":[{\"block\":\"minecraft:gold_block\"}]}";

    private ExperimentSitePreparationGameTests() {
    }

    /**
     * 高悬在空中的场地：门洞和墙洞外面总是开放的天空，房间确实漏风，不受测试世界地形影响（地面以下时周围的岩石会把洞堵上）。
     * A site high in the air, so the doorway and the holes always open onto the sky and the room really leaks, whatever
     * the test world's terrain; underground, the rock around the site would close them.
     */
    static BlockPos high(int index) {
        return ExperimentOfflineRunGameTests.remote(index).atY(200);
    }

    /** The team's town for the test: a working institute, a researcher on its staff and a warehouse with room. */
    static final class Town {
        final GameTestHelper h;
        final TeamDataHolder team;
        final TeamTownData data;
        final ResearchInstituteBuilding institute;
        final Resident researcher;

        Town(GameTestHelper h, TeamDataHolder team, boolean withResearcher) {
            this.h = h;
            this.team = team;
            data = team.getData(FHSpecialDataTypes.TOWN_DATA);
            ResearchInstituteBlockEntity core = ResearchInstituteGameTests.furnishedInstitute(h, team, h.absolutePos(new BlockPos(2, 2, 2)));
            institute = core.getBuilding().orElseThrow();
            core.refresh_safe(institute);
            Runnable workable = () -> {
                institute.setAverageLight(15);
                institute.setTemperature(40);
                institute.setConnectivityWorkable(true);
            };
            workable.run();
            // Rescans replace the fixture's light and temperature during the test.
            h.onEachTick(workable);
            researcher = ResearchInstituteGameTests.researcher("Preparer", 50, 0);
            if (withResearcher) {
                data.residents.put(researcher.getUUID(), researcher);
                institute.addResident(researcher);
            }
            BlockPos origin = h.absolutePos(new BlockPos(11, 2, 2));
            TownBuildingGameTests.buildEnclosedRoom(h, origin);
            var warehouseCore = (WarehouseBlockEntity) TownBuildingGameTests.placeCore(h, team, origin.offset(3, 0, 3), FHBlocks.WAREHOUSE.get());
            WarehouseBuilding warehouse = warehouseCore.getBuilding().orElseThrow();
            warehouseCore.refresh_safe(warehouse);
            Runnable room = () -> {
                warehouse.setIsStructureValid(true);
                warehouse.setConnectivityWorkable(true);
                warehouse.setCapacity(1000);
                data.reloadMaxCapacity();
            };
            room.run();
            h.onEachTick(room);
        }

        TeamTown town() {
            return data.createTeamTown();
        }

        void stock(Item item, int count) {
            var result = town().getActionExecutorHandler().execute(new TownResourceActions.ItemStackAction(new ItemStack(item, count),
                    ResourceActionType.ADD, ResourceActionMode.ATTEMPT));
            if (!result.allModified()) throw new IllegalStateException("the fixture warehouse rejected " + count + " " + item);
        }

        int held(Item item) {
            return (int) Math.round(town().getResourceHolder().get(new ItemStack(item)));
        }
    }

    /** Builds the test's town, cleaning up the fixture when that fails. */
    static Town town(Fixture f, boolean withResearcher) {
        try {
            return new Town(f.h, f.team, withResearcher);
        } catch (RuntimeException | Error e) {
            f.close();
            throw e;
        }
    }

    /** The cleared site with stone walls and a roof around the box, as the offline tests build it. */
    static void room(Fixture f, BlockPos at) {
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++) {
                f.level.setBlockAndUpdate(at.offset(x, 5, z), Blocks.STONE.defaultBlockState());
                if (Math.abs(x) == 3 || Math.abs(z) == 3)
                    for (int y = 0; y < 5; y++) f.level.setBlockAndUpdate(at.offset(x, y, z), Blocks.STONE.defaultBlockState());
            }
    }

    /**
     * 一间缺东西的房间：南面墙上开一个门洞，东墙上 {@code holes} 个洞，地板上一个洞。玩家站在南边。
     * A room with things missing: a doorway in the south wall, {@code holes} holes in the east wall and one in the
     * floor. The player stands to the south.
     */
    static ExperimentTableBlockEntity brokenRoom(Fixture f, BlockPos at, int holes) {
        f.force(at, true);
        var table = f.table(at);
        room(f, at);
        f.level.setBlockAndUpdate(at.offset(0, 0, 3), Blocks.AIR.defaultBlockState());
        f.level.setBlockAndUpdate(at.offset(0, 1, 3), Blocks.AIR.defaultBlockState());
        for (int i = 0; i < holes; i++) f.level.setBlockAndUpdate(at.offset(3, i % 5, i / 5 - 1), Blocks.AIR.defaultBlockState());
        f.level.setBlockAndUpdate(at.offset(-1, -1, 1), Blocks.AIR.defaultBlockState());
        f.player.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 6.5);
        return table;
    }

    /**
     * 补房间的库存：圆石和石头一样多，金块、门、实验桌和黏土，以及不该用的东西。两种建材一样多时，逐块挑最多的会在它们之间
     * 来回换；研究员应当一直用先挑中的圆石（同样多时按物品 id）。
     * Stock for a broken room: as much cobblestone as stone, the space's gold, a door, a bench and clay, and stock that must
     * stay. With two equal piles, picking the larger one block by block would switch between them; researchers keep to
     * the cobblestone they picked first (by item id among equals).
     */
    static void stockRoom(Town town) {
        town.stock(Items.COBBLESTONE, 30);
        town.stock(Items.STONE, 30);
        // More gold than stone, but the space wants gold, so it never serves as a building block.
        town.stock(Items.GOLD_BLOCK, 40);
        town.stock(Items.SAND, 60);
        town.stock(Items.OAK_LEAVES, 60);
        town.stock(Items.IRON_DOOR, 2);
        town.stock(Items.OAK_DOOR, 1);
        town.stock(FRContents.Blocks.EXPERIMENT_BENCH.get().asItem(), 1);
        town.stock(Items.CLAY_BALL, 4);
    }

    static Optional<ExperimentPreparation> preparation(Fixture f, BlockPos at) {
        return ExperimentPreparations.find(f.team, new ExperimentTableIndex.Key(f.level.dimension(), at));
    }

    static Optional<ExperimentPreparation.Notice> notice(Fixture f) {
        return ExperimentPreparations.notices(f.team).stream().filter(notice -> notice.player().equals(f.player.getUUID())).findFirst();
    }

    static void close(Fixture f) {
        ExperimentPreparations.clear(f.level.getServer(), f.team, Optional.empty());
        f.close();
    }

    static void finish(Fixture f) {
        close(f);
        f.h.succeed();
    }

    /**
     * Whether the broken room is whole again: the holes filled, all of one building block, the door hung, a bench with the
     * clay and the gold block.
     */
    static String missing(Fixture f, BlockPos at, int holes) {
        var level = f.level;
        if (!level.getBlockState(at.offset(-1, -1, 1)).is(Blocks.COBBLESTONE)) return "the floor hole: " + level.getBlockState(at.offset(-1, -1, 1));
        for (int i = 0; i < holes; i++)
            if (!level.getBlockState(at.offset(3, i % 5, i / 5 - 1)).is(Blocks.COBBLESTONE))
                return "wall hole " + i + ": " + level.getBlockState(at.offset(3, i % 5, i / 5 - 1));
        var lower = level.getBlockState(at.offset(0, 0, 3));
        var upper = level.getBlockState(at.offset(0, 1, 3));
        if (!lower.is(Blocks.OAK_DOOR) || lower.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER || !upper.is(Blocks.OAK_DOOR)
                || upper.getValue(DoorBlock.HALF) != DoubleBlockHalf.UPPER) return "the door: " + lower + " " + upper;
        boolean clay = false, gold = false;
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(2, 0, 2))) {
            if (level.getBlockEntity(pos) instanceof ExperimentBenchBlockEntity bench && bench.stack().is(Items.CLAY_BALL)) clay = true;
            if (level.getBlockState(pos).is(Blocks.GOLD_BLOCK)) gold = true;
        }
        if (!clay) return "a bench with clay";
        if (!gold) return "the gold block";
        return "";
    }

    @GameTest(template = "phase0a_empty", batch = "prepare_available", timeoutTicks = 100)
    public static void researchersComeFromAnInstituteWithSomeoneFreeOnShift(GameTestHelper h) {
        var f = new Fixture(h, "prepare-available", 2000, 1, ROOM);
        BlockPos at = high(41);
        guard(f, () -> {
            f.force(at, true);
            f.table(at);
            f.level.setDayTime(6000);
            h.assertTrue(ExperimentSiteSupply.availability(f.team, f.level, at).equals(ExperimentSiteSupply.NO_INSTITUTE),
                    "without an institute nobody comes");
            var town = town(f, false);
            h.assertTrue(ExperimentSiteSupply.availability(f.team, f.level, at).equals("no_researcher"), "an institute without researchers sends nobody");
            town.data.residents.put(town.researcher.getUUID(), town.researcher);
            town.institute.addResident(town.researcher);
            h.assertTrue(ExperimentSiteSupply.availability(f.team, f.level, at).isEmpty(), "a free researcher on shift can come");
            f.level.setDayTime(13000);
            h.assertTrue(ExperimentSiteSupply.availability(f.team, f.level, at).equals("off_shift"), "not off shift");
            f.level.setDayTime(6000);
            // A researcher holding another table's post is not free; one holding this table's post is.
            var elsewhere = new ResearchInstituteBuilding.PostRef(f.level.dimension(), at.offset(100, 0, 0));
            var here = new ResearchInstituteBuilding.PostRef(f.level.dimension(), at);
            town.institute.setPosts(new ResearchInstituteBuilding.Posts(Map.of(town.researcher.getUUID(), elsewhere), List.of()));
            h.assertTrue(ExperimentSiteSupply.availability(f.team, f.level, at).equals("no_researcher"), "the only researcher is busy elsewhere");
            town.institute.setPosts(new ResearchInstituteBuilding.Posts(Map.of(town.researcher.getUUID(), here), List.of()));
            h.assertTrue(ExperimentSiteSupply.availability(f.team, f.level, at).isEmpty(), "the researcher already on this table's post can come");
            town.institute.setPosts(new ResearchInstituteBuilding.Posts(Map.of(), List.of(here)));
            h.assertTrue(ExperimentSiteSupply.availability(f.team, f.level, at).equals("post_paused"), "a paused post sends nobody");
            town.institute.setPosts(ResearchInstituteBuilding.Posts.EMPTY);
            // Taking picks the accepted stock the warehouse holds most of, and only that.
            town.stock(Items.COBBLESTONE, 5);
            town.stock(Items.STONE, 9);
            town.stock(Items.SAND, 50);
            var taken = ExperimentSiteSupply.take(f.team, stack -> stack.is(Items.COBBLESTONE) || stack.is(Items.STONE), 4);
            h.assertTrue(taken.is(Items.STONE) && taken.getCount() == 4 && town.held(Items.STONE) == 5 && town.held(Items.SAND) == 50,
                    "four stone come from the larger pile: " + taken);
            h.assertTrue(ExperimentSiteSupply.take(f.team, stack -> stack.is(Items.DIAMOND_BLOCK), 1).isEmpty(), "nothing comes of nothing");
            h.assertTrue(ExperimentSiteSupply.give(f.team, taken).isEmpty() && town.held(Items.STONE) == 9, "and it goes back");
        });
        ExperimentOfflineRunGameTests.finish(f);
    }

    @GameTest(template = "phase0a_empty", batch = "prepare_loaded", timeoutTicks = 1200)
    public static void researchersPrepareALoadedRoomAndTheTipSaysReady(GameTestHelper h) {
        var f = new Fixture(h, "prepare-loaded", 100, 1, ROOM);
        BlockPos at = high(42);
        int holes = 2;
        var town = town(f, true);
        guard(f, () -> {
            f.level.setDayTime(6000);
            stockRoom(town);
            var table = brokenRoom(f, at, holes);
            h.assertTrue(table.select(f.player, f.run, "timed"), "the room's experiment is chosen");
            table.prepare(f.player);
            h.assertTrue(table.message().equals("prepare.started") && table.preparing(), "researchers set out: " + table.message());
            var preparation = preparation(f, at).orElseThrow();
            // Floor, two wall holes, the door, a bench, the gold block and the clay.
            h.assertTrue(preparation.total() == 7, "seven things to do: " + preparation.units());
            var entry = ExperimentTableIndex.table(f.team.getId(), new ExperimentTableIndex.Key(f.level.dimension(), at)).orElseThrow();
            h.assertTrue(entry.preparing() && entry.onSite() && entry.researchers().isPresent(), "the table posts its researchers on site: " + entry);
            h.assertTrue(!ResearchPostPlanner.holders(town.town(), new ResearchInstituteBuilding.PostRef(f.level.dimension(), at)).isEmpty(),
                    "the institute fills the post at once");
        });
        await(f, 1000, () -> preparation(f, at).isEmpty(), () -> "the researchers finish: " + preparation(f, at).map(value ->
                value.done() + "/" + value.total() + " " + value.reason() + " " + value.shortfalls()), () -> {
            h.assertTrue(missing(f, at, holes).isEmpty(), "the room is whole: missing " + missing(f, at, holes));
            h.assertTrue(town.held(Items.COBBLESTONE) == 27 && town.held(Items.STONE) == 30 && town.held(Items.GOLD_BLOCK) == 39
                            && town.held(Items.SAND) == 60
                            && town.held(Items.OAK_LEAVES) == 60 && town.held(Items.IRON_DOOR) == 2 && town.held(Items.OAK_DOOR) == 0
                            && town.held(FRContents.Blocks.EXPERIMENT_BENCH.get().asItem()) == 0 && town.held(Items.CLAY_BALL) == 3,
                    "only cobblestone built, one wooden door, one bench and one clay ball were used: cobblestone "
                            + town.held(Items.COBBLESTONE) + " stone " + town.held(Items.STONE) + " gold " + town.held(Items.GOLD_BLOCK)
                            + " clay " + town.held(Items.CLAY_BALL));
            var notice = notice(f).orElseThrow(() -> new IllegalStateException("the tip waits for the player who asked"));
            h.assertTrue(notice.kind().equals("ready") && notice.lines().isEmpty() && notice.pos().equals(at),
                    "the tip says the space is ready: " + notice);
            var table = f.tableAt(at);
            h.assertTrue(!table.preparing() && table.status() == ExperimentTableBlockEntity.Status.PREPARING, "the table is its own again");
            h.assertTrue(!ExperimentTableIndex.table(f.team.getId(), new ExperimentTableIndex.Key(f.level.dimension(), at)).orElseThrow().preparing(),
                    "and so is its index entry");
            // The site checks again at the table's pace before it may start.
            h.runAfterDelay(25, () -> guard(f, () -> {
                var ready = f.tableAt(at);
                h.assertTrue(ready.start(f.player), "the experiment starts in the prepared room: " + ready.message() + " " + ready.report().lines());
                ready.stop(f.player);
                finish(f);
            }));
        });
    }

    @GameTest(template = "phase0a_empty", batch = "prepare_unloaded", timeoutTicks = 2400)
    public static void anUnloadedSiteGetsItsStockTakenAndPutDownOnLoad(GameTestHelper h) {
        var f = new Fixture(h, "prepare-unloaded", 100, 1, ROOM);
        BlockPos at = high(43);
        int holes = 12;
        var town = town(f, true);
        guard(f, () -> {
            f.level.setDayTime(6000);
            stockRoom(town);
            var table = brokenRoom(f, at, holes);
            h.assertTrue(table.select(f.player, f.run, "timed"), "the room's experiment is chosen");
            table.prepare(f.player);
            h.assertTrue(table.preparing(), "researchers set out: " + table.message());
            f.force(at, false);
        });
        await(f, 400, () -> f.unloaded(at), () -> "the site unloads", () ->
                await(f, 1200, () -> preparation(f, at).map(ExperimentPreparation::finished).orElse(false),
                        () -> "every unit is worked through while away: " + preparation(f, at).map(value -> value.done() + "/" + value.total()),
                        () -> {
                            var away = preparation(f, at).orElseThrow();
                            h.assertTrue(f.unloaded(at) && !away.pending().isEmpty(), "the stock waits for the site: " + away.pending().size());
                            h.assertTrue(town.held(Items.OAK_DOOR) == 0 && town.held(Items.CLAY_BALL) == 3
                                    && town.held(FRContents.Blocks.EXPERIMENT_BENCH.get().asItem()) == 0, "the door, the bench and the clay were taken while away");
                            h.assertTrue(away.reason().equals("landing"), "the table says it waits to put things down: " + away.reason());
                            f.force(at, true);
                            await(f, 200, () -> preparation(f, at).isEmpty(), () -> "the loaded site gets the rest", () -> {
                                h.assertTrue(missing(f, at, holes).isEmpty(), "the room is whole after loading: missing " + missing(f, at, holes));
                                h.assertTrue(town.held(Items.COBBLESTONE) == 30 - holes - 1 && town.held(Items.STONE) == 30,
                                        "one cobblestone per hole, the stone untouched: " + town.held(Items.COBBLESTONE) + " " + town.held(Items.STONE));
                                h.assertTrue(notice(f).map(notice -> notice.kind().equals("ready")).orElse(false), "the tip says ready: " + notice(f));
                                finish(f);
                            });
                        }));
    }

    @GameTest(template = "phase0a_empty", batch = "prepare_short", timeoutTicks = 800)
    public static void missingStockIsSkippedAndTheTipListsIt(GameTestHelper h) {
        var f = new Fixture(h, "prepare-short", 100, 1, ROOM);
        BlockPos at = high(44);
        var town = town(f, true);
        guard(f, () -> {
            f.level.setDayTime(6000);
            // Stone for the floor hole only; no door, no bench, no gold.
            town.stock(Items.STONE, 1);
            town.stock(Items.CLAY_BALL, 4);
            var table = brokenRoom(f, at, 2);
            h.assertTrue(table.select(f.player, f.run, "timed"), "the room's experiment is chosen");
            table.prepare(f.player);
            h.assertTrue(table.preparing(), "researchers set out even with little stock: " + table.message());
        });
        await(f, 600, () -> preparation(f, at).isEmpty(), () -> "the researchers do what they can", () -> {
            h.assertTrue(f.level.getBlockState(at.offset(-1, -1, 1)).is(Blocks.STONE) && f.level.getBlockState(at.offset(3, 0, -1)).isAir(),
                    "the floor got the only stone and the wall stayed open");
            h.assertTrue(town.held(Items.CLAY_BALL) == 4, "with no bench for it the clay stays in the warehouse");
            var notice = notice(f).orElseThrow(() -> new IllegalStateException("the tip waits for the player who asked"));
            List<String> keys = notice.lines().stream().map(line -> line.key()).toList();
            h.assertTrue(notice.kind().equals("partial"), "the tip says things are left: " + notice.kind());
            for (String key : List.of("prepare.short.building_block", "prepare.short.door", "prepare.short.bench", "prepare.short.block",
                    "prepare.short.no_bench"))
                h.assertTrue(keys.contains(key), "the tip lists " + key + ": " + keys);
            h.assertTrue(notice.lines().stream().anyMatch(line -> line.key().equals("prepare.short.building_block")
                    && line.args().get(line.args().size() - 1).value().equals("2")), "two building blocks were short: " + notice.lines());
            h.assertTrue(keys.contains("site.leaky"), "and what the room still fails: " + keys);
            finish(f);
        });
    }

    @GameTest(template = "phase0a_empty", batch = "prepare_cancel", timeoutTicks = 800)
    public static void cancellingKeepsWhatWasPutDown(GameTestHelper h) {
        var f = new Fixture(h, "prepare-cancel", 100, 1, ROOM);
        BlockPos at = high(45);
        var town = town(f, true);
        guard(f, () -> {
            f.level.setDayTime(6000);
            stockRoom(town);
            var table = brokenRoom(f, at, 2);
            h.assertTrue(table.select(f.player, f.run, "timed"), "the room's experiment is chosen");
            table.prepare(f.player);
        });
        await(f, 400, () -> preparation(f, at).map(value -> value.done() >= 2).orElse(false), () -> "two units are done", () -> {
            var table = f.tableAt(at);
            table.cancelPreparation(f.player);
            h.assertTrue(preparation(f, at).isEmpty() && !table.preparing() && table.message().equals("prepare.cancelled"),
                    "the preparation ends: " + table.message());
            h.assertTrue(f.level.getBlockState(at.offset(-1, -1, 1)).is(Blocks.COBBLESTONE), "the floor hole stays filled");
            h.assertTrue(!ExperimentTableIndex.table(f.team.getId(), new ExperimentTableIndex.Key(f.level.dimension(), at)).orElseThrow().preparing(),
                    "the table is the institute's post as itself again");
            h.assertTrue(notice(f).isEmpty(), "a player who called it off gets no tip");
            int stone = town.held(Items.COBBLESTONE);
            h.runAfterDelay(100, () -> guard(f, () -> {
                h.assertTrue(town.held(Items.COBBLESTONE) == stone && f.level.getBlockState(at.offset(0, 0, 3)).isAir(),
                        "nothing more is taken or built");
                finish(f);
            }));
        });
    }

    @GameTest(template = "phase0a_empty", batch = "one_click_timed", timeoutTicks = 1400)
    public static void authorizationRunsPreparedExperimentWithoutAnotherClick(GameTestHelper h) {
        var f = new Fixture(h, "one-click", 80, 1, ROOM);
        var town = town(f, true);
        BlockPos at = high(47);
        guard(f, () -> {
            f.level.setDayTime(6000);
            stockRoom(town);
            var table = brokenRoom(f, at, 1);
            h.assertTrue(table.select(f.player, f.run, "timed"), "select the current task");
            var batch = table.selection();
            table.authorize(f.player, batch);
            table.authorize(f.player, batch);
        });
        await(f, 1100, f::done, () -> "authorized setup and operation finish at the table: " + f.tableAt(at).message(), () -> {
            h.assertTrue(town.held(Items.CLAY_BALL) == 3 && f.tableAt(at).completed() == 1, "one authorization consumed one specimen");
            finish(f);
        });
    }

    /** Build an empty bench, receive the brick exactly once, and leave all already-placed construction in the world. */
    @GameTest(template = "phase0a_empty", batch = "one_click_assembly_away", timeoutTicks = 1800)
    public static void authorizedAssemblyFromAnEmptyBenchSiteCompletesAway(GameTestHelper h) {
        var f = new Fixture(h, "assembly-away", 80, 1, ROOM);
        var town = town(f, true);
        BlockPos at = high(50);
        guard(f, () -> {
            f.level.setDayTime(6000);
            stockRoom(town);
            var table = brokenRoom(f, at, 4);
            h.assertTrue(table.select(f.player, f.run, "timed"), "select a timed assembly");
            table.authorize(f.player, table.selection());
            f.force(at, false);
        });
        await(f, 400, () -> f.unloaded(at), () -> "empty bench site unloads", () ->
                await(f, 1100, f::done, () -> "assembly while away: " + f.record(at) + preparation(f,at).map(v -> v.reason()+v.pending().size()+v.shortfalls()), () -> {
                    h.assertTrue(f.unloaded(at), "no site ticket needed to finish assembly");
                    f.force(at, true);
                    await(f, 200, () -> f.record(at).isEmpty(), () -> "physical bench settled", () -> {
                        long bricks = BlockPos.betweenClosedStream(at.offset(-2,0,-2), at.offset(2,0,2))
                                .filter(pos -> f.level.getBlockEntity(pos) instanceof ExperimentBenchBlockEntity bench && bench.stack().is(Items.BRICK)).count();
                        h.assertTrue(bricks == 1 && town.held(Items.CLAY_BALL) == 3, "the same bench carries the paid result");
                        finish(f);
                    });
                }));
    }

    @GameTest(template = "phase0a_empty", batch = "one_click_pump", timeoutTicks = 1800)
    public static void oneClickPumpDeliversWhileTheLaboratoryIsUnloaded(GameTestHelper h) { deviceTrial(h, true); }

    @GameTest(template = "phase0a_empty", batch = "one_click_firing", timeoutTicks = 1800)
    public static void oneClickFurnaceObservesItsRealFiredSpecimen(GameTestHelper h) { deviceTrial(h, false); }

    private static void handoff(Fixture f, BlockPos at, java.util.UUID study, java.util.UUID batch, boolean manual) {
        f.player.containerMenu = new ExperimentTableMenu(1,f.player.getInventory(),f.tableAt(at));
        var action = manual ? ExperimentTableActionPacket.Action.TAKE_OVER : ExperimentTableActionPacket.Action.RETURN_TO_STAFF;
        var packet = new ExperimentTableActionPacket(at,action,study.toString(),"trial",batch);
        packet.apply(f.player);
        packet.apply(f.player);
    }

    static void asTeamMember(Fixture f, Runnable operation) {
        var old = TeamsAPI.getAPI();
        TeamsAPI.register(new TeamsAPIProvider() {
            public AbstractTeam getTeamByPlayer(ServerPlayer player) { return player == f.player ? f.team.getTeam() : old.getTeamByPlayer(player); }
            public AbstractTeam getTeamByUuid(java.util.UUID id) { return old.getTeamByUuid(id); }
            public String getProviderName() { return old.getProviderName(); }
        });
        try { operation.run(); } finally { TeamsAPI.register(old); }
    }

    @GameTest(template = "phase0a_empty", batch = "loaded_furnace_after_shift", timeoutTicks = 1800)
    public static void returningToTheLabLetsTheLitChargeBurnAfterHours(GameTestHelper h) {
        deviceTrial(h, false, true);
    }

    private static void deviceTrial(GameTestHelper h, boolean pump) { deviceTrial(h, pump, false); }

    private static void deviceTrial(GameTestHelper h, boolean pump, boolean returnAfterShift) {
        var f = new Fixture(h, returnAfterShift ? "firing-visit" : pump ? "staffed-pump" : "staffed-furnace", 80, 1, ROOM);
        var town = town(f, true);
        BlockPos at = high(returnAfterShift ? 54 : pump ? 48 : 49);
        // The fixture installs its timed project. Restore the test-pack definitions for these two real device tasks.
        com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.install(f.savedDefinitions());
        var service = com.teammoeg.frostedresearch.knowledge.KnowledgeService.forTeam(f.team, f.level.getGameTime());
        var project = new net.minecraft.resources.ResourceLocation("frostedresearch_offline", pump ? "staffed_pump" : "staffed_firing");
        var run = service.creativeResearchRun(project).orElseThrow();
        guard(f, () -> {
            f.level.setDayTime(6000);
            f.force(at, true);
            var table = f.table(at);
            f.player.setPos(at.getX()+0.5, at.getY(), at.getZ()+2.5);
            if (pump) {
                stockPump(town);
            } else {
                town.stock(FRContents.Blocks.CONTROLLED_FURNACE.get().asItem(),1);
                town.stock(Items.CLAY_BALL,1);
                town.stock(Items.COAL,1);
            }
            asTeamMember(f, () -> {
                f.player.containerMenu = new ExperimentTableMenu(1, f.player.getInventory(), table);
                new ExperimentTableActionPacket(at, ExperimentTableActionPacket.Action.SELECT, run.toString(), "trial").apply(f.player);
                var token = table.selection();
                h.assertTrue(token != null, "the open table selected this device experiment");
                var auth = new ExperimentTableActionPacket(at, ExperimentTableActionPacket.Action.PREPARE, run.toString(), "trial", token);
                auth.apply(f.player);
                auth.apply(f.player);
            });
            f.force(at,false);
        });
        if (returnAfterShift) {
            await(f, 900, () -> f.unloaded(at) && f.record(at).map(r -> r.progress() > 0).orElse(false),
                    () -> "the funded furnace is lit while the laboratory is away", () -> {
                var record = f.record(at).orElseThrow();
                f.level.setDayTime(18000);
                int whenLeaving = record.progress();
                h.runAfterDelay(80, () -> guard(f, () -> {
                    h.assertTrue(record.progress() == whenLeaving && f.unloaded(at), "unloaded off-shift fuel stays put");
                    f.force(at, true);
                    await(f, 140, () -> record.progress() == record.duration(), () -> "a loaded furnace keeps burning", () -> {
                        h.assertTrue(service.experimentRequirement(run, "trial").isPresent(), "sampling waits for the researcher");
                        f.level.setDayTime(6000);
                        await(f, 120, () -> f.record(at).isEmpty(), () -> "researcher takes the fired sample", () -> {
                            var furnace = (com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceBlockEntity)f.level.getBlockEntity(at.offset(1,0,1));
                            h.assertTrue(furnace.inventory().getStackInSlot(0).is(Items.BRICK) && service.experimentRequirement(run, "trial").isEmpty(), "one brick, one completed observation");
                            finish(f);
                        });
                    });
                }));
            });
            return;
        }
        await(f, 400, () -> f.unloaded(at), () -> "laboratory chunk unloads", () ->
            await(f, 900, () -> service.experimentRequirement(run,"trial").isEmpty(), () -> "offline device progress: " + preparation(f,at).map(p -> p.reason()+p.done()+p.manual().lines()+p.shortfalls()) + f.record(at).map(r -> r.reason()+r.progress()), () -> {
                h.assertTrue(f.unloaded(at), "the batch archived while the chunk was absent");
                f.force(at,true);
                await(f, 160, () -> f.record(at).isEmpty(), () -> "materialized and settled", () -> {
                    if (pump) {
                        var be = f.level.getBlockEntity(at.offset(2,0,-1));
                        var handler = be.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER).orElseThrow(IllegalStateException::new);
                        h.assertTrue(handler.getFluidInTank(0).getAmount()==1000 && town.held(Items.BUCKET)==1,"one bucket delivered and returned");
                    } else {
                        var furnace = (com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceBlockEntity)f.level.getBlockEntity(at.offset(1,0,1));
                        h.assertTrue(furnace.inventory().getStackInSlot(0).is(Items.BRICK),"recipe product is on the real furnace");
                    }
                    finish(f);
                });
            }));
    }

    @GameTest(template = "phase0a_empty", batch = "pump_split_chunks", timeoutTicks = 2100)
    public static void receiverLandsBeforeItsSourceWithoutReplayingTheWater(GameTestHelper h) {
        var f = new Fixture(h, "split-pump", 80, 1, ROOM);
        var town = town(f, true);
        var at = high(53).offset(0, 0, 8);
        var source = at.offset(-2, 0, -1);
        var receiver = at.offset(2, 0, -1);
        var eastTicket = at.offset(32, 0, 0);
        var westTicket = source.offset(-32, 0, 0);
        com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.install(f.savedDefinitions());
        var service = com.teammoeg.frostedresearch.knowledge.KnowledgeService.forTeam(f.team, f.level.getGameTime());
        var run = service.creativeResearchRun(new net.minecraft.resources.ResourceLocation("frostedresearch_offline", "staffed_pump")).orElseThrow();
        var fluid = net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER;
        var execute = net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        guard(f, () -> {
            f.level.setDayTime(6000);
            f.force(at, true);
            var table = f.table(at);
            f.player.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 2.5);
            // The initial site is loaded and owns both original tanks. No side may depend on placing a neighbor during settlement.
            var rig = service.experimentRequirement(run, "trial").orElseThrow().apparatus().orElseThrow();
            for (var part : rig.placements()) f.level.setBlockAndUpdate(at.offset(part.offset()), part.state());
            town.stock(Items.WATER_BUCKET, 1);
            h.assertTrue(table.select(f.player, run, "trial"), "split-site pump selected");
            table.authorize(f.player, table.selection());
            h.assertTrue(f.record(at).isPresent(), "the ready apparatus was reserved before departure");
            f.force(at, false);
        });
        await(f, 1000, () -> f.unloaded(source) && f.unloaded(receiver) && service.experimentRequirement(run,"trial").isEmpty(),
                () -> "archived with both endpoints unloaded", () -> {
            f.force(eastTicket, true);
            f.level.getChunkAt(receiver);
            f.level.removeBlock(receiver,false);
            await(f,120,()->f.record(at).map(r -> r.reason().equals("rig_delivery")).orElse(false),()->"missing receiver retains the archived bucket",()->{
                f.level.setBlockAndUpdate(receiver, com.simibubi.create.AllBlocks.FLUID_TANK.getDefaultState());
            await(f, 250, () -> !f.unloaded(receiver) && f.unloaded(source) && f.level.getBlockEntity(receiver) instanceof com.simibubi.create.content.fluids.tank.FluidTankBlockEntity be
                            && be.getCapability(fluid).map(t -> t.getFluidInTank(0).getAmount() == 1000).orElse(false),
                    () -> "receiver applied while source remains unloaded, source unloaded=" + f.unloaded(source) + ", record=" + f.record(at).map(r -> r.outcome()+"/"+r.progress())
                            + ", receiver=" + (f.unloaded(receiver) ? "away" : f.level.getBlockEntity(receiver)), () -> {
                var handler = f.level.getChunkSource().getChunkNow(receiver.getX() >> 4, receiver.getZ() >> 4).getBlockEntity(receiver)
                        .getCapability(fluid).orElseThrow(IllegalStateException::new);
                int amount = handler.getFluidInTank(0).getAmount();
                var extracted = handler.drain(1000,execute);
                h.assertTrue(amount == 1000 && extracted.getAmount() == 1000, "the warehouse water is accessible after the receiver lands: amount=" + amount
                        + ", extracted=" + extracted.getAmount() + ", source unloaded=" + f.unloaded(source) + ", record=" + f.record(at).map(r->r.outcome()+"/"+r.progress()));
                f.force(eastTicket, false);
                await(f, 300, () -> f.unloaded(receiver), () -> "receiver goes away again", () -> {
                    f.force(westTicket, true);
                    await(f, 250, () -> !f.unloaded(source) && f.unloaded(receiver) && f.level.getBlockEntity(source) != null,
                            () -> "source lands without loading receiver", () -> {
                        f.force(at, true);
                        await(f, 200, () -> f.record(at).isEmpty(), () -> "handed off both ends", () -> {
                            var tank = f.level.getBlockEntity(receiver).getCapability(fluid).orElseThrow(IllegalStateException::new);
                            h.assertTrue(tank.drain(1000,execute).isEmpty(), "the withdrawn bucket was not replayed when the other end landed");
                            finish(f);
                        });
                    });
                });
            });
            });
        });
    }

    private static void stockPump(Town town) {
        stockPumpEquipment(town, 1, 2);
        town.stock(Items.WATER_BUCKET, 1);
    }

    static void stockPumpEquipment(Town town, int pumps, int tanks) {
        town.stock(com.simibubi.create.AllBlocks.MECHANICAL_PUMP.asItem(), pumps);
        town.stock(com.simibubi.create.AllBlocks.FLUID_TANK.asItem(), tanks);
        town.stock(com.simibubi.create.AllBlocks.FLUID_PIPE.asItem(), 2 * pumps);
        town.stock(com.simibubi.create.AllBlocks.COGWHEEL.asItem(), pumps);
        town.stock(com.simibubi.create.AllBlocks.HAND_CRANK.asItem(), pumps);
    }

    /** Build a two-stage fixture from the existing single-pump project and its registered devices. */
    static net.minecraft.resources.ResourceLocation installTwoPumps(Fixture f, int firstRate, int secondRate) {
        var project = new net.minecraft.resources.ResourceLocation("frostedresearch_offline", "two_pumps");
        var saved = f.savedDefinitions();
        var base = saved.projects().get(new net.minecraft.resources.ResourceLocation("frostedresearch_offline", "staffed_pump"));
        var codec = com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition.CODEC;
        var ops = com.mojang.serialization.JsonOps.INSTANCE;
        var json = codec.encodeStart(ops,base).result().orElseThrow().getAsJsonObject();
        var req = json.getAsJsonArray("stages").get(0).getAsJsonObject().getAsJsonArray("tasks").get(0).getAsJsonObject().getAsJsonObject("requirement");
        req.remove("measurement");
        req.getAsJsonObject("space").getAsJsonObject("site").addProperty("size", 9);
        var layout = req.getAsJsonObject("apparatus");
        var cells = layout.getAsJsonArray("placements");
        var original = cells.deepCopy();
        for (var entry : original) {
            var cell = entry.getAsJsonObject();
            String role = cell.get("role").getAsString();
            if (role.equals("source")) continue;
            cell.addProperty("role", role + "_b");
            var offset = cell.getAsJsonArray("offset");
            offset.set(0,new com.google.gson.JsonPrimitive(offset.get(0).getAsInt()+4));
            cells.add(cell);
        }
        // Center the two pumps around their shared buffer.
        for (var entry : cells) {
            var offset = entry.getAsJsonObject().getAsJsonArray("offset");
            offset.set(0,new com.google.gson.JsonPrimitive(offset.get(0).getAsInt()-2));
        }
        layout.add("supply",com.google.gson.JsonParser.parseString("""
                {"water_bucket_to":"source","count":1}
                """));
        layout.add("steps",com.google.gson.JsonParser.parseString("""
                [{"id":"fill","type":"pump","pump":"pump","crank":"crank","from":"source","to":"receiver","target_mb":1000,"researcher_ticks_per_bucket":%d},
                 {"id":"deliver","type":"pump","pump":"pump_b","crank":"crank_b","cog":"cog_b","input_pipe":"input_pipe_b","output_pipe":"output_pipe_b","from":"receiver","to":"receiver_b","target_mb":1000,"researcher_ticks_per_bucket":%d}]
                """.formatted(firstRate,secondRate)));
        var workflow = codec.parse(ops,json).result().orElseThrow();
        var projects = new java.util.HashMap<>(saved.projects()); projects.put(project,workflow);
        com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.install(new com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.Snapshot(
                0,saved.ideas(),saved.results(),saved.links(),saved.itemRetrievalRules(),projects,saved.initialKnowledge()));
        return project;
    }

    /** A named pump-then-fire task can only be completed by the specimen produced by its terminal oven. */
    @GameTest(template = "phase0a_empty", batch = "pump_then_fire", timeoutTicks = 2200)
    public static void pumpThenFireFromAnEmptyLabWhileAway(GameTestHelper h) {
        var f = new Fixture(h, "pump-then-fire", 80, 1, ROOM);
        var town = town(f, true);
        var saved = f.savedDefinitions();
        var codec = com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition.CODEC;
        var ops = com.mojang.serialization.JsonOps.INSTANCE;
        var id = new net.minecraft.resources.ResourceLocation("frostedresearch_offline", "pump_then_fire");
        var ovenJson = codec.encodeStart(ops, saved.projects().get(new net.minecraft.resources.ResourceLocation("frostedresearch_offline", "staffed_firing"))).result().orElseThrow().getAsJsonObject();
        var pumpJson = codec.encodeStart(ops, saved.projects().get(new net.minecraft.resources.ResourceLocation("frostedresearch_offline", "staffed_pump"))).result().orElseThrow().getAsJsonObject();
        var layout = fixtureLayout(ovenJson);
        var placements = layout.getAsJsonArray("placements");
        fixtureLayout(pumpJson).getAsJsonArray("placements").forEach(placements::add);
        var steps = com.google.gson.JsonParser.parseString("""
                [{"id":"charge","type":"pump","pump":"pump","crank":"crank","from":"source","to":"receiver","target_mb":1000,"researcher_ticks_per_bucket":120},
                 {"id":"sample","type":"fire","furnace":"furnace"}]
                """).getAsJsonArray();
        steps.get(1).getAsJsonObject().add("firing", layout.remove("firing"));
        layout.add("steps", steps);
        layout.add("supply", com.google.gson.JsonParser.parseString("{\"water_bucket_to\":\"source\",\"count\":1}"));
        var projects = new java.util.HashMap<>(saved.projects());
        projects.put(id, codec.parse(ops, ovenJson).result().orElseThrow());
        com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.install(new com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.Snapshot(
                0, saved.ideas(), saved.results(), saved.links(), saved.itemRetrievalRules(), projects, saved.initialKnowledge()));
        var service = com.teammoeg.frostedresearch.knowledge.KnowledgeService.forTeam(f.team, f.level.getGameTime());
        var study = service.creativeResearchRun(id).orElseThrow();
        var at = high(69);
        guard(f, () -> {
            f.force(at, true);
            f.level.setDayTime(6000);
            var table = f.table(at);
            f.player.setPos(at.getX()+0.5,at.getY(),at.getZ()+2.5);
            stockPump(town);
            town.stock(FRContents.Blocks.CONTROLLED_FURNACE.get().asItem(),1);
            town.stock(Items.CLAY_BALL,1);
            town.stock(Items.COAL,1);
            var brick = new ItemStack(Items.BRICK);
            asTeamMember(f, () -> service.observeResearchTarget(f.player,
                    com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval.observe(f.player,brick).observation().orElseThrow(),null,brick));
            h.assertTrue(service.experimentRequirement(study,"trial").isPresent(),"a matching brick in the inventory cannot finish the batch");
            h.assertTrue(table.select(f.player,study,"trial"),"select the mixed layout");
            table.authorize(f.player,table.selection());
            f.force(at,false);
        });
        await(f,1200,()->f.unloaded(at) && service.experimentRequirement(study,"trial").isEmpty(),()->"both steps finish away from the lab",()->{
            f.force(at,true);
            await(f,240,()->f.record(at).isEmpty(),()->"batch delivered",()->{
                var oven = (com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceBlockEntity) f.level.getBlockEntity(at.offset(1,0,1));
                var receiver = f.level.getBlockEntity(at.offset(2,0,-1)).getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER).orElseThrow(IllegalStateException::new);
                h.assertTrue(oven.inventory().getStackInSlot(0).is(Items.BRICK) && receiver.getFluidInTank(0).getAmount()==1000,"brick and water delivered together");
                h.assertTrue(town.held(Items.BUCKET)==1 && town.held(Items.CLAY_BALL)==0,"one input and one returned container");
                finish(f);
            });
        });
    }

    private static com.google.gson.JsonObject fixtureLayout(com.google.gson.JsonObject project) {
        return project.getAsJsonArray("stages").get(0).getAsJsonObject().getAsJsonArray("tasks").get(0).getAsJsonObject()
                .getAsJsonObject("requirement").getAsJsonObject("apparatus");
    }

    /** The two inline pumps need a wider site than the fixture's usual 7x7 floor. */
    private static void extendPumpWorkflowFloor(ServerLevel level, BlockPos table) {
        for (BlockPos pos : BlockPos.betweenClosed(table.offset(-4, -1, -4), table.offset(4, -1, 4)))
            if (level.isEmptyBlock(pos)) level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
    }

    /** A prefilled tank is surveyed at unload while the other devices are still waiting for warehouse stock. */
    @GameTest(template = "phase0a_empty", batch = "partially_built_rig", timeoutTicks = 1800)
    public static void existingTankJoinsPaidConstructionAway(GameTestHelper h) {
        var f = new Fixture(h,"partial-rig",80,1,ROOM);
        var town = town(f,true);
        var at = high(75);
        var project = installTwoPumps(f,120,120);
        var service = com.teammoeg.frostedresearch.knowledge.KnowledgeService.forTeam(f.team,f.level.getGameTime());
        var run = service.creativeResearchRun(project).orElseThrow();
        var fluid = net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER;
        guard(f,()->{
            f.force(at,true);
            f.level.setDayTime(6000);
            var table = f.table(at);
            extendPumpWorkflowFloor(f.level, at);
            f.player.setPos(at.getX()+0.5,at.getY(),at.getZ()+2.5);
            var source = at.offset(-4,0,-1);
            f.level.setBlockAndUpdate(source,com.simibubi.create.AllBlocks.FLUID_TANK.getDefaultState());
            var tank = f.level.getBlockEntity(source).getCapability(fluid).orElseThrow(IllegalStateException::new);
            int filled = tank.fill(new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,1000),
                    net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
            h.assertTrue(filled == 1000, "the original tank contains a full bucket before departure");
            h.assertTrue(table.select(f.player,run,"trial"),"select partial rig");
            table.authorize(f.player,table.selection());
            f.force(at,false);
        });
        await(f,700,()->f.unloaded(at),()->"source departed while still preparing",()->{
            stockPumpEquipment(town, 2, 2);
            await(f,900,()->service.experimentRequirement(run,"trial").isEmpty(),()->"finish from surveyed water and paid devices: "
                    + f.record(at).map(r -> r.reason() + " " + r.progress())
                    + preparation(f, at).map(p -> p.reason() + " " + p.done() + "/" + p.units().size() + " " + p.shortfalls()),()->{
                h.assertTrue(f.unloaded(at),"did not load the prefilled source");
                f.force(at,true);
                await(f,180,()->f.record(at).isEmpty(),()->"settled",()->{
                    var src = f.level.getBlockEntity(at.offset(-4,0,-1)).getCapability(fluid).orElseThrow(IllegalStateException::new);
                    var dst = f.level.getBlockEntity(at.offset(4,0,-1)).getCapability(fluid).orElseThrow(IllegalStateException::new);
                    h.assertTrue(src.getFluidInTank(0).isEmpty() && dst.getFluidInTank(0).getAmount()==1000 && town.held(Items.BUCKET)==0,"used only the original water");
                    finish(f);
                });
            });
        });
    }

    /** Two pumps use one buffer and one session. Blocked future equipment pauses the first operation. */
    @GameTest(template = "phase0a_empty", batch = "double_pump_workflow", timeoutTicks = 1500)
    public static void twoPumpsShareOneBucketAndOneBatch(GameTestHelper h) {
        var f = new Fixture(h, "two-pumps", 80, 1, ROOM);
        var town = town(f,true);
        var at = high(64).offset(0,0,8);
        var project = installTwoPumps(f,160,180);
        var service = com.teammoeg.frostedresearch.knowledge.KnowledgeService.forTeam(f.team,f.level.getGameTime());
        var study = service.creativeResearchRun(project).orElseThrow();
        var definition = service.experimentRequirement(study,"trial").orElseThrow();
        var errors = new java.util.ArrayList<String>(); definition.validate(errors); h.assertTrue(errors.isEmpty(),errors.toString());
        var parts = definition.apparatus().orElseThrow().placements();
        var trigger = parts.stream().filter(part -> part.role().equals("crank_b")).findFirst().orElseThrow();
        var end = parts.stream().filter(part -> part.role().equals("receiver_b")).findFirst().orElseThrow();
        guard(f,()->{
            f.force(at,true); f.level.setDayTime(6000);
            var table = f.table(at);
            extendPumpWorkflowFloor(f.level, at);
            f.player.setPos(at.getX()+0.5,at.getY(),at.getZ()+2.5);
            for (var part : parts) f.level.setBlockAndUpdate(at.offset(part.offset()), part.state());
            town.stock(Items.WATER_BUCKET,1);
            h.assertTrue(table.select(f.player,study,"trial"),"select workflow");
            table.authorize(f.player,table.selection());
        });
        await(f,160,()->f.record(at).map(r -> r.progress()>0).orElse(false),()->"first pump has started",()->{
            var batch = f.record(at).orElseThrow().session();
            f.level.removeBlock(at.offset(trigger.offset()),false);
            await(f,50,()->f.record(at).map(r -> r.reason().equals("rig_obstructed")).orElse(false),()->"missing future crank blocks first pump",()->{
                int paused = f.record(at).orElseThrow().progress();
                h.runAfterDelay(25,()->guard(f,()->{
                    h.assertTrue(f.record(at).orElseThrow().progress()==paused,"no work while blocked");
                    town.stock(com.simibubi.create.AllBlocks.HAND_CRANK.asItem(),1);
                    await(f,550,()->f.record(at).isEmpty(),()->"single batch completes both pumps",()->{
                        var receiver = f.level.getBlockEntity(at.offset(end.offset())).getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER).orElseThrow(IllegalStateException::new);
                        var report = service.state().research().get(study).pumpReports().get("trial");
                        h.assertTrue(f.level.getBlockState(at.offset(trigger.offset())) == trigger.state() && town.held(com.simibubi.create.AllBlocks.HAND_CRANK.asItem()) == 0,"repair charged one crank at the original position");
                        h.assertTrue(receiver.getFluidInTank(0).getAmount()==1000 && town.held(Items.BUCKET)==1 && report.batch().equals(batch) && report.deliveredMb()==1000,"one bucket, one report");
                        finish(f);
                    });
                }));
            });
        });
    }

    /** An off-shift crew cannot advance; the player may still turn the actual Create shaft. */
    @GameTest(template = "phase0a_empty", batch = "pump_manual_handoff", timeoutTicks = 1400)
    public static void physicalPumpAndShiftWorkShareTheSameBucket(GameTestHelper h) {
        var f = new Fixture(h, "pump-handoff", 80, 1, ROOM);
        var town = town(f, true);
        var at = high(54).offset(8, 0, 8);
        var device = at.north();
        com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.install(f.savedDefinitions());
        var service = com.teammoeg.frostedresearch.knowledge.KnowledgeService.forTeam(f.team, f.level.getGameTime());
        var project = new net.minecraft.resources.ResourceLocation("frostedresearch_offline", "staffed_pump");
        var run = service.creativeResearchRun(project).orElseThrow();
        var fluid = net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER;
        guard(f, () -> {
            f.force(at, true);
            f.level.setDayTime(6000);
            var table = f.table(at);
            f.player.setPos(at.getX()+0.5, at.getY(), at.getZ()+2.5);
            var layout = service.experimentRequirement(run,"trial").orElseThrow().apparatus().orElseThrow();
            for (var part : layout.placements()) f.level.setBlockAndUpdate(at.offset(part.offset()), part.state());
            town.stock(Items.WATER_BUCKET, 1);
            h.assertTrue(table.select(f.player,run,"trial"), "select the ready apparatus");
            table.authorize(f.player,table.selection());
            f.level.setDayTime(14000);
        });
        // A building rescan can temporarily leave no room for the bucket returned during takeover.
        await(f, 150, () -> f.record(at).map(r -> r.reason().equals("researchers.off_shift")).orElse(false)
                && town.town().getResourceHolder().getCapacityLeft() >= 1, () -> "off shift with warehouse space", () -> {
            var active = f.record(at).orElseThrow();
            h.assertTrue(active.progress() == 0, "off shift did not pump");
            asTeamMember(f,()->handoff(f,at,run,active.session(),true));
            var crank = (com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity)f.level.getBlockEntity(device.north().east());
            var cog = (com.simibubi.create.content.kinetics.base.KineticBlockEntity)f.level.getBlockEntity(device.north());
            var pump = (com.simibubi.create.content.fluids.pump.PumpBlockEntity)f.level.getBlockEntity(device);
            var receiver = f.level.getBlockEntity(device.east(2)).getCapability(fluid).orElseThrow(IllegalStateException::new);
            var source = f.level.getBlockEntity(device.west(2)).getCapability(fluid).orElseThrow(IllegalStateException::new);
            h.assertTrue(active.reason().equals("rig_manual") && source.getFluidInTank(0).getAmount() == 1000
                    && receiver.getFluidInTank(0).isEmpty(), "takeover installs one bucket in the source: " + active.reason()
                    + ", water=" + source.getFluidInTank(0).getAmount() + "/" + receiver.getFluidInTank(0).getAmount());
            await(f, 450, () -> {
                if (receiver.getFluidInTank(0).getAmount() >= 400) return true;
                crank.turn(false);
                return false;
            }, () -> "hand crank actually transfers water: speed=" + crank.getSpeed() + "/" + cog.getSpeed() + "/" + pump.getSpeed()
                    + ", water=" + source.getFluidInTank(0).getAmount() + "/" + receiver.getFluidInTank(0).getAmount()
                    + ", pipes=" + f.level.getBlockState(device.west()) + "/" + f.level.getBlockState(device.east()), () -> {
                int amount = receiver.getFluidInTank(0).getAmount();
                int remaining = source.getFluidInTank(0).getAmount();
                h.assertTrue(amount >= 400 && amount < 1000 && remaining + amount == 1000,
                        "only the original supply was used during manual operation: source=" + remaining + ", receiver=" + amount
                        + ", progress=" + active.progress() + ", pipes=" + f.level.getBlockState(device.west())
                        + "/" + f.level.getBlockState(device.east()));
                asTeamMember(f,()->handoff(f,at,run,active.session(),false));
                f.level.setDayTime(6000);
                await(f,240,()->f.record(at).isEmpty(),()->"staffed work sends the rest of the original bucket",()->{
                    var report = service.state().research().get(run).pumpReports().get("trial");
                    h.assertTrue(report.batch().equals(active.session()) && !report.field() && report.deliveredMb()==1000, "one mixed batch report");
                    h.assertTrue(receiver.getFluidInTank(0).getAmount()==1000 && source.getFluidInTank(0).isEmpty()
                            && town.held(Items.BUCKET)==1, "water and containers balance: source=" + source.getFluidInTank(0).getAmount()
                            + ", receiver=" + receiver.getFluidInTank(0).getAmount() + ", empty buckets=" + town.held(Items.BUCKET));
                    finish(f);
                });
            });
        });
    }

    /** Returning a hot specimen preserves its real fuel and resumes the same team's trial. */
    @GameTest(template = "phase0a_empty", batch = "furnace_handoff", timeoutTicks = 1000)
    public static void physicalAndStaffedFurnaceShareOneSpecimen(GameTestHelper h) {
        var f = new Fixture(h, "firing-handoff", 80, 1, ROOM);
        var town = town(f,true);
        BlockPos at = high(51), oven = at.offset(1,0,1);
        com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.install(f.savedDefinitions());
        var service = com.teammoeg.frostedresearch.knowledge.KnowledgeService.forTeam(f.team, f.level.getGameTime());
        var project = new net.minecraft.resources.ResourceLocation("frostedresearch_offline", "staffed_firing");
        var run = service.creativeResearchRun(project).orElseThrow();
        guard(f, () -> {
            f.level.setDayTime(6000);
            f.force(at,true);
            var table=f.table(at);
            f.player.setPos(at.getX()+0.5,at.getY(),at.getZ()+2.5);
            town.stock(FRContents.Blocks.CONTROLLED_FURNACE.get().asItem(),1);
            town.stock(Items.CLAY_BALL,1);
            town.stock(Items.COAL,1);
            h.assertTrue(table.select(f.player,run,"trial"),"select firing");
            table.authorize(f.player,table.selection());
        });
        await(f,500,()->f.record(at).map(r->r.progress()>0).orElse(false),()->"firing acquired the specimen",()->{
            var record=f.record(at).orElseThrow();
            asTeamMember(f,()->ExperimentRunClock.setManual(f.player,at,record.session(),true));
            var furnace=(com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceBlockEntity)f.level.getBlockEntity(oven);
            h.assertTrue(furnace.running() && furnace.inventory().getStackInSlot(0).is(Items.CLAY_BALL),"physical furnace has the original specimen");
            h.runAfterDelay(3,()->guard(f,()->{
                asTeamMember(f,()->ExperimentRunClock.setManual(f.player,at,record.session(),false));
                h.assertTrue(furnace.inventory().getStackInSlot(0).isEmpty(),"one writer owns the transferred specimen");
                await(f,160,()->f.record(at).isEmpty(),()->"staffed firing completes the same run",()->{
                    h.assertTrue(service.experimentRequirement(run,"trial").isEmpty() && furnace.inventory().getStackInSlot(0).is(Items.BRICK),"qualified brick and one observation");
                    finish(f);
                });
            }));
        });
    }

    @GameTest(template = "phase0a_empty", batch = "prepare_refund", timeoutTicks = 1600)
    public static void stoppingAnUnloadedPreparationGivesItsStockBack(GameTestHelper h) {
        var f = new Fixture(h, "prepare-refund", 100, 1, ROOM);
        BlockPos at = high(46);
        int holes = 12;
        var town = town(f, true);
        guard(f, () -> {
            f.level.setDayTime(6000);
            stockRoom(town);
            var table = brokenRoom(f, at, holes);
            h.assertTrue(table.select(f.player, f.run, "timed"), "the room's experiment is chosen");
            table.prepare(f.player);
            f.force(at, false);
        });
        await(f, 400, () -> f.unloaded(at), () -> "the site unloads", () ->
                await(f, 800, () -> preparation(f, at).map(value -> value.pending().size() >= 3).orElse(false),
                        () -> "stock is taken while away", () -> {
                            var key = new ExperimentTableIndex.Key(f.level.dimension(), at);
                            h.assertTrue(ExperimentPreparations.clear(f.level.getServer(), f.team, Optional.of(key)) == 1, "the command stops it");
                            h.assertTrue(preparation(f, at).isEmpty() && ExperimentTableIndex.table(f.team.getId(), key).isEmpty(),
                                    "the unloaded table leaves the index");
                            f.force(at, true);
                            await(f, 100, () -> f.tableAt(at) != null, () -> "the site loads", () -> {
                                int placed = 0;
                                if (f.level.getBlockState(at.offset(-1, -1, 1)).is(Blocks.COBBLESTONE)) placed++;
                                for (int i = 0; i < holes; i++)
                                    if (f.level.getBlockState(at.offset(3, i % 5, i / 5 - 1)).is(Blocks.COBBLESTONE)) placed++;
                                h.assertTrue(town.held(Items.COBBLESTONE) + placed == 30 && town.held(Items.STONE) == 30,
                                        "every cobblestone is in the world or back in the warehouse: " + town.held(Items.COBBLESTONE) + " + " + placed);
                                h.assertTrue(town.held(Items.CLAY_BALL) == 4 && town.held(Items.OAK_DOOR) == 1, "the clay and the door went back");
                                h.runAfterDelay(30, () -> guard(f, () -> {
                                    h.assertTrue(!f.tableAt(at).preparing(), "the loaded table knows the preparation is over");
                                    finish(f);
                                }));
                            });
                        }));
    }
}
