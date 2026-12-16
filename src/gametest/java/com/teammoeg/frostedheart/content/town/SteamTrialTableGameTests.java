package com.teammoeg.frostedheart.content.town;

import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionMode;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionType;
import com.teammoeg.frostedheart.content.town.resource.action.TownResourceActions;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.game.FoldlineGame;
import com.teammoeg.frostedresearch.knowledge.game.NestingGame;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import net.minecraft.resources.ResourceLocation;
import com.teammoeg.frostedresearch.knowledge.SteamPowerGameTests;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock;
import com.teammoeg.frostedresearch.knowledge.experiment.SteamTrial;
import com.teammoeg.steampowered.content.boiler.BoilerTileEntity;
import com.teammoeg.steampowered.content.burner.BurnerBlock;
import com.teammoeg.steampowered.registrate.SPFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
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

    @GameTest(template = "phase0a_empty", batch = "steam_heat", timeoutTicks = 1700)
    public static void assistedHeat(GameTestHelper h) {
        var fixture = new Fixture(h, "steam-heat", 80, 1, ROOM);
        guard(fixture, () -> {
            var town = town(fixture, true);
            var level = fixture.level;
            level.setDayTime(6000);
            var pos = high(76).offset(8, 0, 8);
            fixture.force(pos, true);
            for (var floor : BlockPos.betweenClosed(pos.offset(-3,-1,-3), pos.offset(3,-1,3)))
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            var table = fixture.table(pos);
            fixture.player.setPos(pos.getX()+0.5, pos.getY(), pos.getZ()+2.5);
            try {
                SteamPowerGameTests.install();
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            var service = KnowledgeService.forTeam(fixture.team, level.getGameTime());
            var study = heatStudy(h, service);
            var definition = service.experimentRequirement(study, "steam_heat").orElseThrow();
            for (var part : definition.apparatus().orElseThrow().placements()) {
                var item = SteamTrial.crafted(level, service.teamId(), new ItemStack(BuiltInRegistries.ITEM.get(part.item())));
                var result = town.town().getActionExecutorHandler().execute(new TownResourceActions.ItemStackAction(
                        item, ResourceActionType.ADD, ResourceActionMode.ATTEMPT));
                h.assertTrue(result.allModified(), "warehouse accepts " + item);
            }
            h.assertTrue(table.select(fixture.player, study, "steam_heat"), "select heat");
            table.authorize(fixture.player, table.selection());
            await(fixture, 780, () -> fixture.record(pos).map(r -> r.reason().equals("rig_water")).orElse(false),
                    () -> "expected water shortage " + table.message() + "/" + table.reason() + "/" + table.rigFault()
                            + preparation(fixture, pos).map(p -> p.reason()+p.shortfalls()+" "+p.done()+"/"+p.units().size()), () -> {
                        var session = fixture.record(pos).orElseThrow().session();
                        asTeamMember(fixture, () -> ExperimentRunClock.setManual(fixture.player, pos, session, true));
                        h.assertTrue(fixture.record(pos).orElseThrow().reason().equals("rig_manual"), "take over");
                        asTeamMember(fixture, () -> ExperimentRunClock.setManual(fixture.player, pos, session, false));
                        town.stock(Items.WATER_BUCKET, 1);
                        town.stock(Items.COAL, 2);
                        await(fixture, 680, () -> service.state().research().get(study).stageState().completedTasks().contains("steam_heat"),
                                () -> "insufficient heat " + table.reason() + "/" + table.rigFault() + "/" + table.rigStep()
                                        + " progress=" + table.progress() + " pipe=" + level.getBlockState(pos.offset(0,1,1)), () -> {
                                    h.assertTrue(town.held(Items.BUCKET) == 1 && town.held(Items.COAL) == 0, "bucket returned and both fires fed");
                                    h.assertTrue(service.advanceStage(study, "transfer").succeeded(), "advance after heat");
                                    h.assertTrue(service.recordMinigameWin(study, "layout", NestingGame.FILL).succeeded(), "layout");
                                    h.assertTrue(service.advanceStage(study, "layout").succeeded(), "advance after puzzle");
                                    h.assertTrue(service.minigameLevel(study,"heat_path",FoldlineGame.ID).orElse(-1)==FoldlineGame.HEAT, "U tube");
                                    service.recordMinigameWin(study, "heat_path", FoldlineGame.ID);
                                    h.assertTrue(service.finishResearch(study).size() == 3, "all three results");
                                    finish(fixture);
                                });
                    });
        });
    }

    @GameTest(template = "phase0a_empty", batch = "steam_heat_manual", timeoutTicks = 1700)
    public static void manualHeat(GameTestHelper h) {
        var fixture = new Fixture(h, "manual-heat", 80, 1, ROOM);
        guard(fixture, () -> {
            town(fixture, false);
            var level = fixture.level;
            level.setDayTime(6000);
            var pos = high(77).offset(8, 0, 8);
            fixture.force(pos, true);
            for (var floor : BlockPos.betweenClosed(pos.offset(-3,-1,-3), pos.offset(3,-1,3)))
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            var table = fixture.table(pos);
            fixture.player.setPos(pos.getX()+0.5, pos.getY(), pos.getZ()+2.5);
            try {
                SteamPowerGameTests.install();
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            var service = KnowledgeService.forTeam(fixture.team, level.getGameTime());
            var study = heatStudy(h, service);
            var definition = service.experimentRequirement(study, "steam_heat").orElseThrow();
            for (var part : definition.apparatus().orElseThrow().placements())
                level.setBlockAndUpdate(pos.offset(part.offset()), part.state());
            var fire = (com.teammoeg.frostedheart.util.mixin.ICampfireExtra)level.getBlockEntity(pos.offset(-2,0,1));
            fire.setLifeTime(1600);
            var boiler = (BoilerTileEntity) level.getBlockEntity(pos.offset(-3,1,1));
            boiler.output.setFluid(new FluidStack(SPFluids.STEAM.get(), 100));
            var burner = pos.offset(-3,0,1);
            var rotated = level.getBlockState(burner).cycle(BurnerBlock.FACING);
            h.assertTrue(table.select(fixture.player,study,"steam_heat"), "select line");
            level.setBlockAndUpdate(burner, rotated.setValue(BurnerBlock.REDSTONE_LOCKED, true));
            asTeamMember(fixture, () -> h.assertTrue(!table.start(fixture.player), "locked burner must not pass inspection"));
            level.setBlockAndUpdate(burner, rotated);
            asTeamMember(fixture, () -> h.assertTrue(table.start(fixture.player), "manual start " + table.message()));
            await(fixture, 400, () -> table.reason().equals("heat_open"),
                    () -> "expected reference " + table.reason()+table.rigStep(), () -> {
                        var codec = com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRun.CODEC;
                        var tag = codec.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, fixture.record(pos).orElseThrow()).getOrThrow(false, h::fail);
                        var saved = codec.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag).getOrThrow(false, h::fail);
                        h.assertTrue(saved.progress()==100 && codec.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE,saved)
                                .getOrThrow(false,h::fail).equals(tag), "reference and apparatus survive a save");
                        var inlet = pos.offset(-2,1,1);
                        var valve = level.getBlockState(inlet);
                        valve.use(level, fixture.player, net.minecraft.world.InteractionHand.MAIN_HAND,
                                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(inlet),
                                        net.minecraft.core.Direction.UP, inlet, false));
                        await(fixture, 200, () -> table.progress() >= 140, () -> "expected heating "+table.reason(), () -> {
                            var pipe = pos.offset(0,1,1);
                            var before = level.getBlockState(pipe);
                            level.removeBlock(pipe,false);
                            await(fixture, 80, () -> table.progress() == 100, () -> "broken line must interrupt", () -> {
                                // Ten doses with no water or fuel to make an eleventh.
                                boiler.output.setFluid(new FluidStack(SPFluids.STEAM.get(), 100));
                                level.setBlockAndUpdate(pipe,before);
                                await(fixture, 400, () -> service.state().research().get(study).stageState().completedTasks().contains("steam_heat"),
                                        () -> "expected recovery "+table.reason()+table.rigStep(), () -> {
                                            h.assertTrue(boiler.output.isEmpty(), "all ten doses consumed");
                                            finish(fixture);
                                        });
                            });
                        });
                    });
        });
    }

    private static java.util.UUID heatStudy(GameTestHelper h, KnowledgeService service) {
        var source = new AcquisitionSource("test", java.util.Optional.empty(), 1);
        var project = new ResourceLocation("the_winter_rescue:generator_t2");
        service.produce(KnowledgeElement.idea(project), source);
        for (String result : java.util.List.of("generator_t1_construction", "controlled_refractory_production", "blast_furnace_construction"))
            service.produce(KnowledgeElement.result(new ResourceLocation("the_winter_rescue",result)), source);
        var study = service.startResearch(project).orElseThrow();
        h.assertTrue(service.advanceStage(study,"prepare").succeeded(), "release fittings");
        return study;
    }
}
