package com.teammoeg.frostedheart.content.town;

import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionMode;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionType;
import com.teammoeg.frostedheart.content.town.resource.action.TownResourceActions;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.SteamPowerGameTests;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock;
import com.teammoeg.frostedresearch.knowledge.experiment.SteamTrial;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.Fixture;
import static com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.await;
import static com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.guard;
import static com.teammoeg.frostedheart.content.town.ExperimentSitePreparationGameTests.*;

/** The institute must use the crafted pair and real consumables even after the player takes over. */
@GameTestHolder("frostedresearch_steam")
@PrefixGameTestTemplate(false)
public final class SteamTrialTableGameTests {
    @GameTest(template = "phase0a_empty", batch = "steam_table", timeoutTicks = 1200)
    public static void assistedEngine(GameTestHelper h) {
        var fixture = new Fixture(h, "steam-table", 80, 1, ROOM);
        guard(fixture, () -> {
            var town = town(fixture, true);
            var level = fixture.level;
            level.setDayTime(6000);
            var pos = high(73).offset(8, 0, 8);
            fixture.force(pos, true);
            for (var floor : BlockPos.betweenClosed(pos.offset(-2,-1,-2), pos.offset(2,-1,2)))
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            var table = fixture.table(pos);
            fixture.player.setPos(pos.getX()+0.5, pos.getY(), pos.getZ()+2.5);
            try {
                SteamPowerGameTests.install();
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            var service = KnowledgeService.forTeam(fixture.team, level.getGameTime());
            var study = SteamPowerGameTests.theory(h, service, true);
            var definition = service.experimentRequirement(study, "turn_flywheel").orElseThrow();
            for (var part : definition.apparatus().orElseThrow().placements()) {
                var item = SteamTrial.crafted(level, service.teamId(), new ItemStack(BuiltInRegistries.ITEM.get(part.item())));
                var result = town.town().getActionExecutorHandler().execute(new TownResourceActions.ItemStackAction(
                        item, ResourceActionType.ADD, ResourceActionMode.ATTEMPT));
                h.assertTrue(result.allModified(), "warehouse accepts " + item);
            }
            h.assertTrue(table.select(fixture.player, study, "turn_flywheel"), "select steam");
            table.authorize(fixture.player, table.selection());
            await(fixture, 350, () -> fixture.record(pos).map(r -> r.reason().equals("rig_water")).orElse(false),
                    () -> "expected water shortage " + table.message() + "/" + table.reason() + "/" + table.rigFault()
                            + preparation(fixture, pos).map(p -> p.reason()+p.shortfalls()), () -> {
                        var session = fixture.record(pos).orElseThrow().session();
                        asTeamMember(fixture, () -> ExperimentRunClock.setManual(fixture.player, pos, session, true));
                        h.assertTrue(fixture.record(pos).orElseThrow().reason().equals("rig_manual"), "take over");
                        asTeamMember(fixture, () -> ExperimentRunClock.setManual(fixture.player, pos, session, false));
                        town.stock(Items.WATER_BUCKET, 1);
                        town.stock(Items.COAL, 2);
                        await(fixture, 450, () -> service.requirementsMet(study),
                                () -> "wheel not running " + table.reason() + "/" + table.rigFault()
                                        + level.getBlockState(pos.offset(-1,1,1)) + level.getBlockState(pos.offset(1,1,1)), () -> {
                                    h.assertTrue(town.held(Items.BUCKET) == 1 && town.held(Items.COAL) == 1, "one bucket and one coal");
                                    finish(fixture);
                                });
                    });
        });
    }
}
