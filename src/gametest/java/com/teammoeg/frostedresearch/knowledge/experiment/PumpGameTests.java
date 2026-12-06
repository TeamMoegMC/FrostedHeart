package com.teammoeg.frostedresearch.knowledge.experiment;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import com.teammoeg.frostedresearch.knowledge.state.ResearchHistory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.UUID;

@GameTestHolder("frostedresearch_pump")
@PrefixGameTestTemplate(false)
public final class PumpGameTests {
    @GameTest(template = "empty")
    public static void standardPortsUseTheSharedBlockAndMoveRealWater(GameTestHelper helper) {
        var level = helper.getLevel();
        var pumpPos = helper.absolutePos(new BlockPos(1, 2, 1));
        var output = pumpPos.east();
        var input = pumpPos.west();
        var block = FRContents.Blocks.FLUID_PROTOTYPE.get();
        level.setBlockAndUpdate(pumpPos, block.defaultBlockState());
        helper.assertTrue(level.getBlockEntity(pumpPos) instanceof PrototypeTuyereBlockEntity, "default mode is the passive tuyere");
        var pumpState = block.defaultBlockState().setValue(PrototypeTuyereBlock.PUMP, true)
                .setValue(PrototypeTuyereBlock.FACING, Direction.EAST);
        level.setBlockAndUpdate(pumpPos, pumpState);
        var pump = (PrototypePumpBlockEntity) level.getBlockEntity(pumpPos);
        var tank = FRContents.Blocks.EXPERIMENT_TANK.get().defaultBlockState();
        level.setBlockAndUpdate(input, tank);
        level.setBlockAndUpdate(output, tank);
        var source = fluid(helper, input);
        var receiver = fluid(helper, output);
        source.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
        receiver.fill(new FluidStack(Fluids.WATER, 997), FluidAction.EXECUTE);
        helper.assertTrue(pump.transferWater(level, 10) == 3, "count only what the receiver can take");
        helper.assertTrue(pump.transferWater(level, 10) == 0 && source.getFluidInTank(0).getAmount() == 997,
                "a full receiver leaves the source alone");
        receiver.drain(1000, FluidAction.EXECUTE);
        level.setBlockAndUpdate(input, Blocks.WATER.defaultBlockState());
        helper.assertTrue(pump.transferWater(level, 10) == 10 && level.getFluidState(input).isEmpty(),
                "a source block really disappears when captured");
        for (int i = 0; i < 99; i++) helper.assertTrue(pump.transferWater(level, 10) == 10, "drain captured source");
        helper.assertTrue(receiver.getFluidInTank(0).getAmount() == 1000, "one source yields one bucket");
        level.setBlockAndUpdate(pumpPos, block.defaultBlockState());
        helper.assertTrue(level.getBlockEntity(pumpPos) instanceof PrototypeTuyereBlockEntity, "mode change restores passive entity");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void sideCrankPowersTheRealPump(GameTestHelper helper) {
        var level = helper.getLevel();
        var pumpPos = helper.absolutePos(new BlockPos(1, 2, 1));
        var state = FRContents.Blocks.FLUID_PROTOTYPE.get().defaultBlockState()
                .setValue(PrototypeTuyereBlock.PUMP, true).setValue(PrototypeTuyereBlock.FACING, Direction.EAST);
        level.setBlockAndUpdate(pumpPos, state);
        level.setBlockAndUpdate(pumpPos.north(), AllBlocks.HAND_CRANK.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.NORTH));
        var pump = (PrototypePumpBlockEntity) level.getBlockEntity(pumpPos);
        var crank = (HandCrankBlockEntity) level.getBlockEntity(pumpPos.north());
        helper.runAfterDelay(2, () -> {
            crank.turn(false);
            helper.assertTrue(pump.getSpeed() != 0 && !pump.isOverStressed(), "Create transmits the crank speed into the shaft face");
        });
        helper.runAfterDelay(22, () -> {
            helper.assertTrue(pump.getSpeed() == 0, "a crank stops the pump when it stops turning");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "pump_definitions")
    public static void measuredTaskIgnoresTheTimerAndSettlesOnce(GameTestHelper helper) {
        var previous = KnowledgeDefinitions.current();
        var key = new ResourceLocation("frostedresearch_pump", "measurement");
        var finished = new ResourceLocation("frostedresearch_pump", "finished");
        var finding = new ResourceLocation("frostedresearch_pump", "finding");
        var project = ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"title":"Pump trial","results":["frostedresearch_pump:finished"],"stages":[{"id":"pumping",
                    "completion_findings":["frostedresearch_pump:finding"],"tasks":[{"requirement":{
                    "id":"delivery","type":"experiment","title":"Pump water",
                    "measurement":{"type":"pump_delivery","target_mb":1000}
                }}]}]}
                """)).getOrThrow(false, message -> {});
        try {
            var definition = new java.util.HashMap<ResourceLocation, ResultDefinition>();
            for (var id : java.util.List.of(finished, finding))
                definition.put(id, new ResultDefinition(new ResearchResult.Finding(id, java.util.List.of()),
                        "Test finding", "", java.util.List.of(), true));
            var fixture = new KnowledgeDefinitions.Snapshot(0, Map.of(), definition, Map.of(), Map.of(), Map.of(key, project), java.util.List.of());
            var errors = KnowledgeDefinitions.validate(fixture);
            helper.assertTrue(errors.isEmpty(), "quantitative project validates without a timer: " + errors);
            KnowledgeDefinitions.install(fixture);
            var service = new KnowledgeService(UUID.randomUUID(), new KnowledgeState(), 1, () -> {});
            var run = service.creativeResearchRun(key).orElseThrow();
            var batch = UUID.randomUUID();
            var report = new ResearchHistory.PumpReport(batch, 1000, true);
            helper.assertTrue(!service.recordExperiment(run, "delivery").succeeded(), "ordinary timer cannot settle pump delivery");
            helper.assertTrue(!service.recordPumpDelivery(run, "delivery", new ResearchHistory.PumpReport(batch, 999, true)).succeeded(), "999 mB is insufficient");
            helper.assertTrue(service.recordPumpDelivery(run, "delivery", report).succeeded(), "a bucket settles the task");
            helper.assertTrue(service.state().research().get(run).experiments().get("delivery") == 1
                    && !service.recordPumpDelivery(run, "delivery", report).succeeded(), "a repeat counts once");
            var restored = KnowledgeState.read(service.state().write()).research().get(run);
            helper.assertTrue(restored.pumpReports().get("delivery").equals(report), "batch, volume and origin round-trip on disk");
            helper.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    private static IFluidHandler fluid(GameTestHelper helper, BlockPos position) {
        return helper.getLevel().getBlockEntity(position).getCapability(ForgeCapabilities.FLUID_HANDLER).orElseThrow(AssertionError::new);
    }
}
