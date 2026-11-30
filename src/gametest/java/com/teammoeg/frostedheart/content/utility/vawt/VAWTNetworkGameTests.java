package com.teammoeg.frostedheart.content.utility.vawt;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.simibubi.create.AllBlocks;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.experiment.PendingResearchProofs;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationSampling;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;

import java.util.HashMap;
import java.util.UUID;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_vawt")
@PrefixGameTestTemplate(false)
public final class VAWTNetworkGameTests {
    @GameTest(template = "phase0a_empty", timeoutTicks = 160)
    public static void brokenPlacementAndExhaustionLeaveNoRotation(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos turbine = h.absolutePos(new BlockPos(2, 5, 2)).atY(level.getMaxBuildHeight() - 8);
        BlockPos shaft = turbine.below();
        int range = com.teammoeg.frostedheart.infrastructure.config.FHConfig.SERVER.VAWT.vawtEmptyAreaRange.get();
        for (BlockPos clear : BlockPos.betweenClosed(turbine.offset(-range, 0, -range),
                turbine.offset(range, 0, range).atY(level.getMaxBuildHeight() - 1))) {
            level.setBlockAndUpdate(clear, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        var block = FHBlocks.FABRIC_VAWT.get();
        level.setBlockAndUpdate(shaft, AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        level.setBlockAndUpdate(turbine, block.defaultBlockState());
        var be = (VAWTBlockEntity) level.getBlockEntity(turbine);
        ItemStack broken = new ItemStack(block);
        VAWTItem.setWear(broken, block.type.getDurability());
        block.setPlacedBy(level, turbine, level.getBlockState(turbine), null, broken);
        h.assertTrue(be.isDamaged() && be.getGeneratedSpeed() == 0, "broken item must be inert immediately on placement");
        be.lazyTick();
        h.assertTrue(be.getSpeed() == 0, "broken item must not start a network");
        h.runAfterDelay(25, () -> {
            var axle = (KineticBlockEntity) level.getBlockEntity(shaft);
            h.assertTrue(axle.getSpeed() == 0, "shaft must remain stationary after broken placement");
            level.removeBlock(turbine, false);
            level.setBlockAndUpdate(turbine, block.defaultBlockState());
            var healthy = (VAWTBlockEntity) level.getBlockEntity(turbine);
            healthy.lazyTick();
            h.assertTrue(healthy.getGeneratedSpeed() != 0 && healthy.getSpeed() != 0, "healthy turbine must actually generate in this fixture: " + healthy.getReason());
            h.assertTrue(((KineticBlockEntity) level.getBlockEntity(shaft)).getSpeed() != 0, "healthy turbine must drive the shaft");
            healthy.setDamage(block.type.getDurability() - 1);
            healthy.lazyTick();
            h.assertTrue(healthy.isDamaged() && healthy.getGeneratedSpeed() == 0 && healthy.getSpeed() == 0,
                    "exhaustion must stop the turbine during the same update");
            h.runAfterDelay(25, () -> {
                h.assertTrue(((KineticBlockEntity) level.getBlockEntity(shaft)).getSpeed() == 0,
                        "shaft must lose rotation after source exhaustion");
                h.succeed();
            });
        });
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void prototypesRequireRealOutputAndBindTheObservedResult(GameTestHelper helper) {
        var original = KnowledgeDefinitions.current();
        var project = new ResourceLocation("frostedheart_vawt", "field_tests");
        var definition = ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"title":"Wind field tests","results":[],"stages":[
                  {"id":"first","title":"First","tasks":[{"requirement":{
                    "id":"first_trial","type":"observation","observation":{
                      "experiment":"the_winter_rescue:vawt_trial_one","team_current_run":true,
                      "condition":{"kind":"observation","observation_type":"block"}
                    }}}]},
                  {"id":"second","title":"Second","tasks":[{"requirement":{
                    "id":"second_trial","type":"observation","observation":{
                      "experiment":"the_winter_rescue:vawt_trial_two","team_current_run":true,
                      "condition":{"kind":"observation","observation_type":"block"}
                    }}}]}
                ]}
                """)).getOrThrow(false, message -> {});
        var projects = new HashMap<>(original.projects());
        projects.put(project, definition);
        KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, original.ideas(), original.results(), original.links(),
                original.itemRetrievalRules(), projects, original.initialKnowledge()));

        var level = helper.getLevel();
        var server = level.getServer();
        var player = new ServerPlayer(server, level, new GameProfile(UUID.randomUUID(), "WindTrialTester"));
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        connection.setProtocol(ConnectionProtocol.PLAY);
        server.getPlayerList().placeNewPlayer(connection, player);
        try {
            var service = KnowledgeService.forPlayer(player);
            var run = service.creativeResearchRun(project).orElseThrow(() -> new IllegalStateException("could not start trial fixture"));
            var turbine = helper.absolutePos(new BlockPos(2, 5, 2)).atY(level.getMaxBuildHeight() - 8);
            var range = com.teammoeg.frostedheart.infrastructure.config.FHConfig.SERVER.VAWT.vawtEmptyAreaRange.get();
            for (BlockPos clear : BlockPos.betweenClosed(turbine.offset(-range, -1, -range),
                    turbine.offset(range, 0, range).atY(level.getMaxBuildHeight() - 1))) {
                level.setBlockAndUpdate(clear, Blocks.AIR.defaultBlockState());
            }
            level.setBlockAndUpdate(turbine, FHBlocks.VAWT_PROTOTYPE_ONE.getDefaultState());
            var first = (VAWTBlockEntity) level.getBlockEntity(turbine);
            VawtTrials.placed(first, player, first.getBlockState());
            first.lazyTick();
            helper.assertTrue(!first.isDamaged(), "free-spinning turbine must not complete the trial");

            level.setBlockAndUpdate(turbine.below(), AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
            var shaft = (KineticBlockEntity) level.getBlockEntity(turbine.below());
            shaft.attachKinetics();
            first.lazyTick();
            helper.assertTrue(first.isDamaged() && shaft.getSpeed() == 0, "first trial stops driving the shaft upon damage");
            helper.assertTrue(service.advanceStage(run, "first").succeeded(), "first trial advances the research");

            level.setBlockAndUpdate(turbine, FHBlocks.VAWT_PROTOTYPE_TWO.getDefaultState());
            var second = (VAWTBlockEntity) level.getBlockEntity(turbine);
            VawtTrials.placed(second, player, second.getBlockState());
            second.lazyTick();
            helper.assertTrue(level.getBlockState(turbine).is(FHBlocks.FABRIC_VAWT.get()), "second trial produces a normal fabric turbine");
            var binding = PendingResearchProofs.get(level).at(turbine).orElseThrow(() -> new IllegalStateException("missing trial observation proof"));
            helper.assertTrue(binding.run().equals(run) && binding.requirement().equals("second_trial"), "only the trial output has the observation proof");
            level.setBlockAndUpdate(turbine.above(), FHBlocks.FABRIC_VAWT.getDefaultState());
            service.observeResearchTarget(player, ObservationSampling.block(player, turbine.above()), turbine.above(), ItemStack.EMPTY);
            helper.assertTrue(!service.observationTargets(binding.experiment()).isEmpty(), "another fabric turbine is not evidence");
            service.observeResearchTarget(player, ObservationSampling.block(player, turbine), turbine, ItemStack.EMPTY);
            helper.assertTrue(service.observationTargets(binding.experiment()).isEmpty()
                    && PendingResearchProofs.get(level).at(turbine).isEmpty(), "observing the field-test output records and clears its proof");
            helper.succeed();
        } finally {
            server.getPlayerList().remove(player);
            channel.finishAndReleaseAll();
            KnowledgeDefinitions.install(original);
        }
    }
}
