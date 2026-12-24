package com.teammoeg.frostedheart.content.town;

import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionMode;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionType;
import com.teammoeg.frostedheart.content.town.resource.action.TownResourceActions;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRSpecialDataTypes;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.experiment.FieldExperiments;
import com.teammoeg.frostedresearch.knowledge.experiment.TeamExperimentData;
import com.teammoeg.frostedresearch.knowledge.network.FieldActionPacket;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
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
        var f = new Fixture(h, "manual-heat", 80, 1, ROOM);
        guard(f, () -> {
            town(f, false);
            var level = f.level;
            level.setDayTime(6000);
            var origin = high(77).offset(8, 0, 8);
            f.force(origin, true);
            try {
                SteamPowerGameTests.install();
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            var service = KnowledgeService.forTeam(f.team, level.getGameTime());
            var study = heatStudy(h, service);
            var definition = service.experimentRequirement(study, "steam_heat").orElseThrow();
            var book = new ItemStack(FRContents.Items.EXPERIMENT_NOTEBOOK.get());
            var hand = InteractionHand.MAIN_HAND;
            f.player.setItemInHand(hand, book);
            java.util.function.Supplier<net.minecraft.nbt.CompoundTag> page =
                    () -> service.fieldTrials().getCompound(study.toString());
            java.util.function.Consumer<BlockPos> mark = pos -> asTeamMember(f, () ->
                    book.onItemUseFirst(new UseOnContext(f.player, hand, new BlockHitResult(Vec3.atCenterOf(pos),
                            Direction.UP, pos, false))));
            // Place only the ten parts and two supports. There is no table, complete floor, or required player position.
            for (var facing : Rotation.values()) {
                for (var part : definition.apparatus().orElseThrow().placements()) {
                    var pos = origin.offset(part.offset().rotate(facing));
                    if (part.role().equals("fire") || part.role().equals("burner"))
                        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
                    level.setBlockAndUpdate(pos, part.state().rotate(facing));
                }
                BlockPos inlet = origin.offset(new BlockPos(-2, 1, 1).rotate(facing));
                BlockPos sensor = origin.offset(new BlockPos(3, 2, 1).rotate(facing));
                asTeamMember(f, () -> FieldExperiments.action(f.player, new FieldActionPacket(FieldActionPacket.Action.SELECT,
                        study.toString(), "", hand, 0)));
                mark.accept(inlet);
                h.assertTrue(page.get().getLong("inlet") == inlet.asLong()
                        && page.get().getString("setup").equals("heat_sensor") && page.get().getString("reason").isEmpty()
                        && !level.getBlockState(inlet).getValue(BlockStateProperties.OPEN), "registration " + facing);
                level.setBlockAndUpdate(inlet.above(), level.getBlockState(sensor));
                mark.accept(inlet.above());
                level.removeBlock(inlet.above(), false);
                mark.accept(sensor.below());
                h.assertTrue(!page.get().contains("sensor"), "reject an unrelated sensor and the outlet itself");
                mark.accept(sensor);
                h.assertTrue(page.get().getLong("sensor") == sensor.asLong() && page.get().getString("setup").equals("heat_ready")
                        && page.get().getString("reason").equals("heat_reference"), "registered sensor " + facing);
                if (facing != Rotation.COUNTERCLOCKWISE_90)
                    for (var part : definition.apparatus().orElseThrow().placements())
                        level.removeBlock(origin.offset(part.offset().rotate(facing)), false);
            }
            java.util.function.Function<String, BlockPos> at = role -> origin.offset(definition.apparatus().orElseThrow()
                    .placements().stream().filter(p -> p.role().equals(role)).findFirst().orElseThrow()
                    .offset().rotate(Rotation.COUNTERCLOCKWISE_90));
            var fire = (com.teammoeg.frostedheart.util.mixin.ICampfireExtra)level.getBlockEntity(at.apply("fire"));
            fire.setLifeTime(2600);
            var boiler = (BoilerTileEntity) level.getBlockEntity(at.apply("boiler"));
            boiler.output.setFluid(new FluidStack(SPFluids.STEAM.get(), 100));
            var burner = at.apply("burner");
            var rotated = level.getBlockState(burner).cycle(BurnerBlock.FACING);
            var inlet = at.apply("inlet");
            f.player.setItemInHand(hand, ItemStack.EMPTY);
            Runnable flip = () -> level.getBlockState(inlet).use(level, f.player, hand,
                    new BlockHitResult(Vec3.atCenterOf(inlet), Direction.UP, inlet, false));
            level.setBlockAndUpdate(burner, rotated.setValue(BurnerBlock.REDSTONE_LOCKED, true));
            await(f, 120, () -> page.get().getLong("fault") == burner.asLong(), () -> "locked burner " + page.get(), () -> {
                level.setBlockAndUpdate(burner, rotated);
                var probe = at.apply("sensor");
                var probeState = level.getBlockState(probe);
                level.removeBlock(probe, false);
                h.assertTrue(page.get().getLong("inlet") == inlet.asLong() && !page.get().contains("sensor")
                        && page.get().getString("setup").equals("heat_sensor"), "only the broken sensor is unbound");
                level.setBlockAndUpdate(probe, probeState);
                f.player.setItemInHand(hand, book);
                mark.accept(probe);
                f.player.setItemInHand(hand, ItemStack.EMPTY);
                flip.run();
                await(f, 120, () -> page.get().getString("reason").equals("heat_close"), () -> "early opening " + page.get(), () -> {
                    h.assertTrue(boiler.output.getFluidAmount() == 100, "early opening must not spend steam");
                    flip.run();
                    await(f, 400, () -> page.get().getString("reason").equals("heat_open"), () -> "expected reference " + page.get(), () -> {
                        var codec = TeamExperimentData.CODEC;
                        var tag = codec.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, f.team.getData(FRSpecialDataTypes.EXPERIMENTS)).getOrThrow(false, h::fail);
                        var saved = codec.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag).getOrThrow(false, h::fail);
                        h.assertTrue(page.get().getInt("progress") == 100 && codec.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE,saved)
                                .getOrThrow(false,h::fail).equals(tag), "reference, inlet and sensor survive a save");
                        flip.run();
                        await(f, 200, () -> page.get().getInt("progress") >= 140, () -> "expected heating "+page.get(), () -> {
                            var pipe = at.apply("pipe2");
                            var before = level.getBlockState(pipe);
                            level.removeBlock(pipe,false);
                            await(f, 80, () -> page.get().getInt("progress") == 100 && page.get().getLong("fault") == pipe.asLong(),
                                    () -> "broken line must interrupt and flag the gap " + page.get(), () -> {
                                boiler.output.setFluid(new FluidStack(SPFluids.STEAM.get(), 100));
                                level.setBlockAndUpdate(pipe,before);
                                await(f, 420, () -> service.state().research().get(study).stageState().completedTasks().contains("steam_heat"),
                                        () -> "expected recovery "+page.get(), () -> {
                                            h.assertTrue(boiler.output.isEmpty() && !level.getBlockState(inlet).getValue(BlockStateProperties.OPEN)
                                                    && page.get().isEmpty(), "ten doses only, valve closed and registration retired");
                                            finish(f);
                                        });
                            });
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
