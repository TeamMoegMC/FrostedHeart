package com.teammoeg.frostedheart.content.town;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteBuilding;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchPostPlanner;
import com.teammoeg.frostedheart.content.town.buildings.institute.view.InstituteView;
import com.teammoeg.frostedheart.content.town.buildings.institute.view.InstituteViewPresenter;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRSpecialDataTypes;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.gui.drawdesk.game.GenerateInfo;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Researchers;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.experiment.DeskAssignments;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentStaffing;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableIndex;
import com.teammoeg.frostedresearch.knowledge.experiment.TeamExperimentData;
import com.teammoeg.frostedresearch.knowledge.game.AirflowGame;
import com.teammoeg.frostedresearch.knowledge.game.DeskWork;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

import static com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.*;

/** Real institute rosters, shared table posts and the team clock, including an unloaded drawing desk. */
@GameTestHolder("frostedresearch_desk")
@PrefixGameTestTemplate(false)
public final class DeskAssignmentGameTests {
    private static final DeskWork WORK = new DeskWork(100, new Researchers(2, 1));

    private static Fixture study(GameTestHelper h, String name) {
        var previous = KnowledgeDefinitions.current();
        var project = ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"title":"Desk","results":["frostedresearch_offline:offline_result"],"stages":[{"id":"paper","tasks":[
                  {"requirement":{"id":"air","title":"Duct","type":"minigame","game":"frostedresearch:airflow"}},
                  {"requirement":{"id":"cards","title":"Cards","type":"calculation","level":5,"count":2}}
                ]}]}
                """)).result().orElseThrow();
        KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, Map.of(),
                Map.of(RESULT, new ResultDefinition(new ResearchResult.Finding(RESULT, List.of()), "Result", "", List.of(), true)),
                Map.of(), Map.of(), Map.of(PROJECT, project), List.of()));
        return new Fixture(h, name, previous);
    }

    private static DrawingDeskTileEntity desk(Fixture f, BlockPos pos) {
        f.force(pos, true);
        f.level.setBlockAndUpdate(pos, FRContents.Blocks.DRAWING_DESK.get().defaultBlockState());
        var desk = (DrawingDeskTileEntity) f.level.getBlockEntity(pos);
        IOwnerTile.setOwner(desk, f.team.getId());
        return desk;
    }

    private static KnowledgeService service(Fixture f) {
        return KnowledgeService.forTeam(f.team, f.level.getGameTime());
    }

    private static void cards(Fixture f, BlockPos at) {
        cards(f, desk(f, at));
    }

    private static void cards(Fixture f, DrawingDeskTileEntity desk) {
        desk.setCalculation(f.run, "cards", 5);
        desk.getGame().init(GenerateInfo.all[5], new Random(42));
        desk.getGame().setLvl(5);
        f.h.assertTrue(DeskAssignments.start(f.team, f.level, desk.getBlockPos(), f.run, "cards", null, 5, WORK), "reserve one card round");
    }

    private static ExperimentSitePreparationGameTests.Town staff(Fixture f) {
        var town = ExperimentSitePreparationGameTests.town(f, true);
        var specialist = ResearchInstituteGameTests.researcher("Desk", 60, 1);
        town.data.residents.put(specialist.getUUID(), specialist);
        town.institute.addResident(specialist);
        // This small test town has no house building. Town reconciliation may clear the fixture's placeholder
        // address, making a worker ineligible independently of the work hours this test controls.
        f.h.onEachTick(() -> house(town));
        return town;
    }

    private static void house(ExperimentSitePreparationGameTests.Town town) {
        town.data.residents.values().forEach(resident -> {
            if (resident.getHousePos() == null) resident.setHousePos(BlockPos.ZERO);
            if (!town.institute.getResidentsID().contains(resident.getUUID())) town.institute.addResident(resident);
        });
    }

    private static String describe(Fixture f, ExperimentSitePreparationGameTests.Town town, String task) {
        return DeskAssignments.find(f.team, f.run, task) + ", institute workable " + town.institute.isBuildingWorkable()
                + ", eligible " + town.institute.eligibleResearchers(town.town()).size()
                + ", roster " + town.institute.getPosts() + ", time " + f.level.getDayTime();
    }

    @GameTest(template = "phase0a_empty", batch = "desk_staff")
    public static void aDeskAndAnExperimentCompeteForTheSameResearcher(GameTestHelper h) {
        try (var f = study(h, "desk-staff")) {
            f.level.setDayTime(6000);
            var at = remote(401);
            desk(f, at);
            h.assertTrue(DeskAssignments.start(f.team, f.level, at, f.run, "air", AirflowGame.ID, 0, WORK), "queue without an institute");
            var job = DeskAssignments.find(f.team, f.run, "air").orElseThrow();
            h.assertTrue(DeskAssignments.status(f.team, f.level, job).state() == ExperimentStaffing.Status.State.NO_INSTITUTE,
                    "a missing institute leaves the order waiting");
            h.assertTrue(DeskAssignments.cancel(f.team, f.level, at, f.run, "air"), "cancel a waiting order");
            var town = staff(f);
            var experiment = new ExperimentTableIndex.Entry(f.level.dimension(), at.north(), f.run, "trial",
                    ExperimentTableBlockEntity.Status.PREPARING, 0, 200, "", Optional.empty(),
                    Optional.of(new Researchers(1, 1)), 0);
            ExperimentTableIndex.update(f.team.getId(), experiment);
            try {
                h.assertTrue(DeskAssignments.start(f.team, f.level, at, f.run, "air", AirflowGame.ID, 0, WORK), "queue behind a table");
                job = DeskAssignments.find(f.team, f.run, "air").orElseThrow();
                h.assertTrue(DeskAssignments.status(f.team, f.level, job).assigned() == 0,
                        "neither the occupied specialist nor the unqualified resident can work");
            } finally {
                ExperimentTableIndex.remove(f.team.getId(), experiment.key());
            }
            var status = DeskAssignments.status(f.team, f.level, job);
            h.assertTrue(status.working() && status.assigned() == 1 && status.required() == 2, "one person now works two shares");
            var ref = new ResearchInstituteBuilding.PostRef(f.level.dimension(), at);
            var holder = ResearchPostPlanner.holders(town.town(), ref).get(0);
            holder.setEducationLevel(0);
            h.assertTrue(!DeskAssignments.status(f.team, f.level, job).working(), "lost qualification stops work");
            holder.setEducationLevel(1);
            ResearchPostPlanner.setPaused(town.town(), ExperimentTableIndex.posts(f.team.getId()), ref, true);
            h.assertTrue(DeskAssignments.status(f.team, f.level, job).state() == ExperimentStaffing.Status.State.PAUSED
                    && ResearchPostPlanner.holders(town.town(), ref).isEmpty(), "pause releases the researcher");
            ResearchPostPlanner.setPaused(town.town(), ExperimentTableIndex.posts(f.team.getId()), ref, false);
            var journal = new KnowledgeJournalData(service(f).snapshot());
            var posts = InstituteViewPresenter.present(new InstituteViewPresenter.Inputs(town.institute, town.institute.getPos(),
                    List.of(holder), town.town(), journal, "Town", 1)).research().posts();
            h.assertTrue(journal.tables.isEmpty() && journal.deskPosts.size() == 1 && posts.size() == 1
                    && posts.get(0).state() == InstituteView.PostState.ON_POST && posts.get(0).required() == 2,
                    "the institute lists the partial crew without adding a fake experiment table");
            h.assertTrue(DeskAssignments.cancel(f.team, f.level, at, f.run, "air") && town.institute.getPosts().experiment().isEmpty(),
                    "cancellation releases all posts");
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "desk_full_crew", timeoutTicks = 220)
    public static void aFullCrewFilesTheSolvedDuctThenTakesAnotherPost(GameTestHelper h) {
        var f = study(h, "desk-full");
        var town = staff(f);
        var at = remote(404);
        guard(f, () -> {
            f.level.setDayTime(6000);
            town.researcher.setEducationLevel(1);
            var desk = desk(f, at);
            ExperimentSitePreparationGameTests.asTeamMember(f, () ->
                    h.assertTrue(desk.startAirflow(f.player, f.run, "air"), "open an actual duct paper"));
            long began = f.level.getGameTime();
            h.assertTrue(DeskAssignments.start(f.team, f.level, at, f.run, "air", AirflowGame.ID, 0, WORK), "commission the duct");
            h.assertTrue(town.institute.getPosts().experiment().size() == 2 && !desk.airflowView().getBoolean("won"),
                    "both specialists leave theory and the paper starts unsolved");
            await(f, 160, () -> DeskAssignments.find(f.team, f.run, "air").isEmpty(), () -> describe(f, town, "air"), () -> {
                long elapsed = f.level.getGameTime() - began;
                h.assertTrue(elapsed >= 100 && elapsed <= 121, "two workers complete 200 worker-ticks in 100 ticks, plus polling: " + elapsed);
                h.assertTrue(service(f).state().research().get(f.run).stageState().completedTasks().contains("air")
                        && town.institute.getPosts().experiment().isEmpty(), "one real win releases both residents");
                var saved = new CompoundTag();
                desk.writeCustomNBT(saved, false);
                var duct = new AirflowGame();
                duct.load(saved.getCompound("airflow_game"));
                h.assertTrue(duct.won() && java.util.Arrays.stream(duct.path()).anyMatch(cell -> AirflowGame.terrain(cell) == AirflowGame.BED),
                        "the original desk retained a working route through charcoal");
                house(town); // Actions due on the same tick run in no fixed order, so this one may come before staff()'s.
                cards(f, desk);
                h.assertTrue(town.institute.getPosts().experiment().size() == 2 && desk.isTownCalculating(),
                        "the same desk and crew are available for the next task: " + describe(f, town, "cards"));
                h.assertTrue(DeskAssignments.cancel(f.team, f.level, at, f.run, "cards") && !desk.isTownCalculating(),
                        "the second order can be withdrawn normally");
                finish(f);
            });
        });
    }

    @GameTest(template = "phase0a_empty", batch = "desk_offline", timeoutTicks = 1100)
    public static void halfACrewTakesTwiceAsLongWithoutLoadingTheDesk(GameTestHelper h) {
        var f = study(h, "desk-offline");
        var at = remote(402);
        var town = staff(f);
        guard(f, () -> {
            f.level.setDayTime(18000);
            cards(f, at);
            var job = DeskAssignments.find(f.team, f.run, "cards").orElseThrow();
            h.assertTrue(DeskAssignments.status(f.team, f.level, job).state() == ExperimentStaffing.Status.State.OFF_SHIFT,
                    "off shift takes precedence even for half a crew");
            f.force(at, false);
        });
        await(f, 400, () -> f.unloaded(at), () -> "the drawing desk should unload", () -> {
            h.assertTrue(DeskAssignments.find(f.team, f.run, "cards").orElseThrow().progress() == 0, "zero night work");
            f.level.setDayTime(6000);
            long began = f.level.getGameTime();
            await(f, 180, () -> DeskAssignments.find(f.team, f.run, "cards").orElseThrow().progress() >= 100,
                    () -> "one staffed share completed: " + describe(f, town, "cards"), () -> {
                var job = DeskAssignments.find(f.team, f.run, "cards").orElseThrow();
                h.assertTrue(job.progress() < 140 && job.total() == 200 && job.working() == 1, "half complete after one shift of work");
                var saved = TeamExperimentData.CODEC.encodeStart(NbtOps.INSTANCE, f.team.getData(FRSpecialDataTypes.EXPERIMENTS)).result().orElseThrow();
                f.team.setData(FRSpecialDataTypes.EXPERIMENTS, TeamExperimentData.CODEC.parse(NbtOps.INSTANCE, saved).result().orElseThrow());
                var restored = DeskAssignments.find(f.team, f.run, "cards").orElseThrow();
                h.assertTrue(restored.progress() == job.progress() && restored.work().equals(WORK), "worker-ticks and terms survive reload");
                await(f, 200, () -> DeskAssignments.find(f.team, f.run, "cards").isEmpty(), () -> "finish the second share", () -> {
                    long elapsed = f.level.getGameTime() - began;
                    h.assertTrue(elapsed >= 200 && elapsed <= 261 && f.unloaded(at), "two shares, no chunk load, elapsed " + elapsed);
                    var history = service(f).state().research().get(f.run);
                    h.assertTrue(history.calculations().get("cards").equals(List.of(5)) && history.labor().isEmpty()
                            && town.institute.getPosts().experiment().isEmpty(), "one player win, no labor or retained post");
                    finish(f);
                });
            });
        });
    }

    @GameTest(template = "phase0a_empty", batch = "desk_superseded", timeoutTicks = 120)
    public static void anotherWinReleasesTheOrderEvenWithAnOutstandingRound(GameTestHelper h) {
        var f = study(h, "desk-race");
        var at = remote(403);
        var town = staff(f);
        guard(f, () -> {
            f.level.setDayTime(6000);
            cards(f, at);
            h.assertTrue(!DeskAssignments.start(f.team, f.level, at, f.run, "air", AirflowGame.ID, 0, WORK),
                    "one assignment per desk");
            h.assertTrue(service(f).recordCalculation(f.run, "cards", 5).succeeded(), "another player finishes one round");
        });
        await(f, 50, () -> DeskAssignments.find(f.team, f.run, "cards").isEmpty(), () -> "release stale order", () -> {
            h.assertTrue(service(f).calculationLevel(f.run, "cards").isPresent() && town.institute.getPosts().experiment().isEmpty(),
                    "the second round is still outstanding");
            finish(f);
        });
    }
}
