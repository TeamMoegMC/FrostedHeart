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

package com.teammoeg.frostedheart.content.town;

import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteBuilding;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchPostPlanner;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSite;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentStaffing;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 研究所的研究岗位：实验台挂出的「实验操作」岗位由合格研究员中最低教育等级者先补，其余人做「理论推导」；
 * 暂停的岗位不派人；岗位状态随作息变成下班。
 * <p>
 * Institute research posts: an experiment post takes the lowest qualifying education first and leaves the rest to
 * theory work; a paused post gets nobody; a filled post goes off shift with the work hours.
 */
@GameTestHolder("frostedheart_institute")
@PrefixGameTestTemplate(false)
public final class ResearchPostGameTests {
    private ResearchPostGameTests() {
    }

    private static ResearchInstituteBuilding workingInstitute(GameTestHelper helper, TeamDataHolder holder) {
        ResearchInstituteBlockEntity core = ResearchInstituteGameTests.furnishedInstitute(helper, holder, helper.absolutePos(new BlockPos(2, 2, 2)));
        ResearchInstituteBuilding institute = core.getBuilding().orElseThrow();
        core.refresh_safe(institute);
        institute.setAverageLight(15);
        institute.setTemperature(40);
        institute.setConnectivityWorkable(true);
        return institute;
    }

    private static ExperimentTableIndex.Entry post(ServerLevel level, BlockPos table, int count, int education) {
        return new ExperimentTableIndex.Entry(level.dimension(), table, UUID.randomUUID(), "run", ExperimentTableBlockEntity.Status.PREPARING,
                0, 400, "", Optional.of(new ExperimentSite.Box(table, 3, 5)), Optional.of(new ProjectRequirement.Researchers(count, education)), 0);
    }

    private static List<Resident> staff(TeamDataHolder holder, ResearchInstituteBuilding institute, Resident... residents) {
        TeamTownData data = holder.getData(FHSpecialDataTypes.TOWN_DATA);
        for (Resident resident : residents) {
            data.residents.put(resident.getUUID(), resident);
            institute.addResident(resident);
        }
        return List.of(residents);
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void postsTakeQualifiedResearchersAndLeaveTheRestToTheory(GameTestHelper helper) {
        TeamDataHolder holder = TownBuildingGameTests.newTeam(helper, "post-staffing");
        ResearchInstituteBuilding institute = workingInstitute(helper, holder);
        helper.assertTrue(institute.isBuildingWorkable(), "the furnished room works once lit and warm");
        Resident novice = ResearchInstituteGameTests.researcher("Novice", 50, 0);
        Resident assistant = ResearchInstituteGameTests.researcher("Assistant", 50, 1);
        Resident scholar = ResearchInstituteGameTests.researcher("Scholar", 90, 3);
        staff(holder, institute, novice, assistant, scholar);
        TeamTownData data = holder.getData(FHSpecialDataTypes.TOWN_DATA);
        TeamTown town = data.createTeamTown();
        ServerLevel level = helper.getLevel();

        BlockPos table = helper.absolutePos(new BlockPos(12, 2, 2));
        var first = post(level, table, 1, 1);
        ResearchPostPlanner.plan(town, List.of(first));
        var firstRef = new ResearchInstituteBuilding.PostRef(level.dimension(), table);
        helper.assertTrue(ResearchPostPlanner.holders(town, firstRef).equals(List.of(assistant)),
                "the lowest qualifying education takes the post: " + ResearchPostPlanner.holders(town, firstRef));

        try (var tx = data.resources.openTransaction()) {
            data.resources.resetAllServices();
            tx.commit();
        }
        helper.assertTrue(institute.work(town, level), "the institute works");
        var report = institute.getDailyReport();
        helper.assertTrue(report.workerCount() == 2 && report.experimentWorkers() == 1 && report.at(1) == 0 && report.at(0) > 0 && report.at(3) > 0,
                "the post holder gives no theory labor; the others do: " + report);

        BlockPos second = helper.absolutePos(new BlockPos(12, 2, 9));
        var secondRef = new ResearchInstituteBuilding.PostRef(level.dimension(), second);
        var both = List.of(first, post(level, second, 2, 1));
        ResearchPostPlanner.plan(town, both);
        helper.assertTrue(ResearchPostPlanner.holders(town, firstRef).equals(List.of(assistant))
                        && ResearchPostPlanner.holders(town, secondRef).equals(List.of(scholar)),
                "a holder keeps the post and the next post is short of one: " + ResearchPostPlanner.holders(town, secondRef));
        var need = new ProjectRequirement.Researchers(2, 1);
        var short_ = ExperimentStaffing.status(holder, level, second, need);
        helper.assertTrue(short_.state() == ExperimentStaffing.Status.State.SHORT && short_.assigned() == 1, "the second post reads short: " + short_);

        ResearchPostPlanner.setPaused(town, both, firstRef, true);
        helper.assertTrue(ResearchPostPlanner.holders(town, firstRef).isEmpty()
                        && ResearchPostPlanner.holders(town, secondRef).size() == 2,
                "pausing the first post frees its holder for the second: " + ResearchPostPlanner.holders(town, secondRef));
        helper.assertTrue(ExperimentStaffing.status(holder, level, table, new ProjectRequirement.Researchers(1, 1)).state()
                == ExperimentStaffing.Status.State.PAUSED, "a paused post reads paused");
        ResearchPostPlanner.setPaused(town, both, firstRef, false);
        ResearchPostPlanner.plan(town, List.of());
        helper.assertTrue(institute.getPosts().experiment().isEmpty() && institute.getPosts().paused().isEmpty(),
                "withdrawn posts return everyone to theory and forget their pauses");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100, batch = "experiment_post_shift")
    public static void filledPostsGoOffShiftAtNight(GameTestHelper helper) {
        TeamDataHolder holder = TownBuildingGameTests.newTeam(helper, "post-shift");
        ResearchInstituteBuilding institute = workingInstitute(helper, holder);
        staff(holder, institute, ResearchInstituteGameTests.researcher("Day", 50, 0), ResearchInstituteGameTests.researcher("Night", 50, 0));
        TeamTown town = holder.getData(FHSpecialDataTypes.TOWN_DATA).createTeamTown();
        ServerLevel level = helper.getLevel();
        BlockPos table = helper.absolutePos(new BlockPos(12, 2, 2));
        ResearchPostPlanner.plan(town, List.of(post(level, table, 2, 0)));
        var need = new ProjectRequirement.Researchers(2, 0);
        long before = level.getDayTime();
        try {
            level.setDayTime(6000);
            var noon = ExperimentStaffing.status(holder, level, table, need);
            helper.assertTrue(noon.working() && noon.names().size() == 2, "both researchers are on post at noon: " + noon);
            level.setDayTime(18000);
            var night = ExperimentStaffing.status(holder, level, table, need);
            helper.assertTrue(night.state() == ExperimentStaffing.Status.State.OFF_SHIFT && !night.line().ok()
                            && night.line().args().get(3).value().equals("8:00"),
                    "at midnight the post is off shift until eight: " + night.line());
        } finally {
            level.setDayTime(before);
        }
        TeamDataHolder lone = TownBuildingGameTests.newTeam(helper, "post-no-institute");
        helper.assertTrue(ExperimentStaffing.status(lone, level, table, need).state() == ExperimentStaffing.Status.State.NO_INSTITUTE,
                "a team without an institute is asked to build one");
        helper.succeed();
    }
}
