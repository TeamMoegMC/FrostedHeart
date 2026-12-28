package com.teammoeg.frostedresearch.knowledge;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import com.simibubi.create.content.fluids.pump.PumpBlockEntity;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRSpecialDataTypes;
import com.teammoeg.frostedresearch.api.KnowledgeDataAPI;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.experiment.FieldExperiments;
import com.teammoeg.frostedresearch.knowledge.experiment.TeamExperimentData;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.network.FieldActionPacket;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

import static net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;

/** The formal project, two reservoirs and the registered Create pump driven by a hand crank. */
@GameTestHolder("frostedresearch_pump")
@PrefixGameTestTemplate(false)
public final class FieldPumpGameTests {
    private static final String DELIVERY = "deliver_pumped_water";
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static ResourceLocation id(String path) { return new ResourceLocation("the_winter_rescue", path); }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper h;
        final ServerLevel level;
        final KnowledgeDefinitions.Snapshot previous = KnowledgeDefinitions.current();
        final TrialKilnGameTests.PlayerFixture actor;
        final KnowledgeService service;
        final UUID run;
        final ItemStack book = new ItemStack(FRContents.Items.EXPERIMENT_NOTEBOOK.get());
        final BlockPos center, source, receiver, pump, crank;

        Scene(GameTestHelper h) throws IOException {
            this.h = h;
            this.level = h.getLevel();
            SteamPowerGameTests.install();
            actor = new TrialKilnGameTests.PlayerFixture(h);
            service = KnowledgeService.forPlayer(actor.player);
            var cause = new AcquisitionSource("test", Optional.empty(), 0);
            service.produce(KnowledgeElement.idea(id("fluid_transport")), cause);
            service.produce(KnowledgeElement.result(id("bronze_cogwheel_design")), cause);
            run = service.startResearch(id("fluid_transport")).orElseThrow();
            h.assertTrue(service.recordMinigameWin(run, "drawing", new ResourceLocation("frostedresearch:drafting/four_blade_pump")).succeeded()
                    && service.state().research().get(run).stageState().current().equals("assembly"), "drawing the shared rotor opens assembly");
            h.assertTrue(service.recordMinigameWin(run,"assembly", new ResourceLocation("frostedresearch:nesting_pack")).succeeded()
                    && service.advanceStage(run,"assembly").succeeded(), "pack parts");
            var assembly = service.experimentRequirement(run, "assemble_mechanical_pump").orElseThrow();
            h.assertTrue(assembly.materials().size() == 2 && assembly.duration() == 200 && assembly.results().size() == 1,
                    "one pipe and a small cog on two benches");
            h.assertTrue(service.recordExperiment(run, assembly.id()).succeeded()
                    && service.advanceStage(run, "pump_assembly").succeeded(), "enter pumping");
            h.assertTrue(!service.recordExperiment(run, DELIVERY).succeeded(), "a timer cannot certify delivery");
            center = h.absolutePos(new BlockPos(4, 2, 4));
            pump = center.north();
            source = pump.west(2);
            receiver = pump.east(2);
            crank = pump.north().east();
            var layout = service.experimentRequirement(run, DELIVERY).orElseThrow().apparatus().orElseThrow();
            for (var part : layout.placements()) {
                BlockPos at = center.offset(part.offset());
                level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(at, part.state());
            }
            h.assertTrue(level.getBlockState(pump).is(AllBlocks.MECHANICAL_PUMP.get()), "real Create pump");
            actor.player.setItemInHand(HAND, book);
            choose("");
        }

        void choose(String role) {
            FieldExperiments.action(actor.player, new FieldActionPacket(FieldActionPacket.Action.SELECT, run.toString(), role, HAND, 0));
        }
        void mark(BlockPos pos) {
            book.onItemUseFirst(new UseOnContext(actor.player, HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
        }
        CompoundTag view() { return service.fieldTrials().getCompound(run.toString()); }
        IFluidHandler fluid(BlockPos pos) {
            return level.getBlockEntity(pos).getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP).resolve().orElseThrow();
        }
        void setup(int millibuckets) {
            h.assertTrue(fluid(source).fill(new FluidStack(Fluids.WATER, millibuckets), EXECUTE) == millibuckets, "barrel holds water");
            h.assertTrue(view().getString("setup").equals("water_source"), "choose source first");
            mark(source);
            mark(receiver);
            h.assertTrue(view().getString("setup").equals("water_pump") && !view().contains("pump")
                    && !view().contains("receiver"), "a barrel cannot be the pump " + view());
            mark(pump);
            h.assertTrue(view().getLong("pump") == pump.asLong() && view().getString("setup").equals("water_receiver"),
                    "register the actual pump before the receiver " + view());
            mark(source);
            h.assertTrue(!view().contains("receiver") && view().getLong("source") == source.asLong(), "one container cannot fill both roles " + view());
            mark(receiver);
            h.assertTrue(view().getLong("receiver") == receiver.asLong() && view().getInt("progress") == 0
                    && view().getString("setup").equals("water_ready"), "initial water is not delivery " + view());
            actor.player.setItemInHand(HAND, ItemStack.EMPTY);
        }
        void turn() {
            ((HandCrankBlockEntity) level.getBlockEntity(crank)).turn(false);
        }
        /** Drive the registered pump without letting pipe flow interfere with controlled volume changes. */
        void isolateAndTurn() {
            level.removeBlock(pump.west(), false);
            turn();
        }
        void transfer(int remove, int add) {
            if (remove > 0) fluid(source).drain(remove, EXECUTE);
            if (add > 0) fluid(receiver).fill(new FluidStack(Fluids.WATER, add), EXECUTE);
        }
        void finish() {
            var report = service.state().research().get(run).pumpReports().get(DELIVERY);
            h.assertTrue(report != null && report.field() && report.deliveredMb() == 1000, "exactly one bucket " + report);
            h.assertTrue(view().isEmpty() && service.isActive(KnowledgeKey.result(id("pumped_water_supply"))),
                    "the finding is granted and monitoring stops");
            h.assertTrue(!service.recordPumpDelivery(run, DELIVERY, report).succeeded() && service.finishResearch(run).size() == 2,
                    "one report and two designs");
            close();
            h.succeed();
        }
        void after(int ticks, Runnable task) {
            h.runAfterDelay(ticks, () -> {
                try { task.run(); }
                catch (Throwable failure) { close(); throw failure; }
            });
        }
        @Override public void close() {
            if (service.state().research().get(run).open()) service.abandonResearch(run);
            actor.close();
            KnowledgeDefinitions.install(previous);
        }
    }

    @GameTest(template = "empty", batch = "field_water", timeoutTicks = 120)
    public static void notebookPairsOnlySimultaneousWaterDeltas(GameTestHelper h) throws IOException {
        var f = new Scene(h);
        f.after(4, () -> {
            f.setup(2000);
            f.isolateAndTurn();
            f.after(2, () -> f.transfer(80, 50));
            f.after(4, () -> {
                h.assertTrue(f.view().getInt("progress") == 50, "80 out, 50 in");
                f.transfer(200, 0);
            });
            f.after(6, () -> f.transfer(0, 200));
            f.after(8, () -> {
                f.turn();
                h.assertTrue(f.view().getInt("progress") == 50, "unrelated changes never pair");
                f.fluid(f.source).fill(new FluidStack(Fluids.WATER, 100), EXECUTE);
                f.fluid(f.receiver).drain(100, EXECUTE);
            });
            f.after(10, () -> {
                h.assertTrue(f.view().getInt("progress") == 50, "reverse flow not counted");
                var codec = TeamExperimentData.CODEC;
                var saved = codec.encodeStart(NbtOps.INSTANCE, KnowledgeDataAPI.getData(f.actor.player).team()
                        .getData(FRSpecialDataTypes.EXPERIMENTS)).getOrThrow(false, h::fail);
                var read = codec.parse(NbtOps.INSTANCE, saved).getOrThrow(false, h::fail);
                h.assertTrue(codec.encodeStart(NbtOps.INSTANCE, read).getOrThrow(false, h::fail).equals(saved), "water, pump and endpoints persist");
                f.transfer(1000, 1000);
            });
            f.after(12, f::finish);
        });
    }

    /** Water moved while stopped is never credited, even on restart. Only the marked pump counts. */
    @GameTest(template = "empty", batch = "field_water_idle", timeoutTicks = 100)
    public static void stoppedPumpPausesAndReplacementStartsANewBatch(GameTestHelper h) throws IOException {
        var f = new Scene(h);
        f.after(6, () -> {
            f.setup(2000);
            f.isolateAndTurn();
            f.after(2, () -> f.transfer(100, 100));
            f.after(15, () -> {
                h.assertTrue(f.view().getInt("progress") == 100 && f.view().getString("reason").equals("water_idle"),
                        "stopping preserves delivery " + f.view());
                f.transfer(300, 300);
            });
            f.after(17, f::turn);
            f.after(19, () -> {
                h.assertTrue(f.view().getInt("progress") == 100 && f.view().getString("reason").isEmpty(),
                        "no credit for stopped transfer on restart " + f.view());
                f.transfer(150, 150);
            });
            var other = f.pump.above(2);
            f.after(21, () -> {
                h.assertTrue(f.view().getInt("progress") == 250, "pumping resumes " + f.view());
                f.level.setBlockAndUpdate(other, f.level.getBlockState(f.pump));
                f.actor.player.setItemInHand(HAND, f.book);
                f.choose("pump");
                f.mark(other);
                h.assertTrue(f.view().getInt("progress") == 0 && f.view().getLong("pump") == other.asLong(), "replaced pump starts over");
                f.turn();
                f.transfer(200, 200);
            });
            f.after(23, () -> {
                h.assertTrue(((PumpBlockEntity) f.level.getBlockEntity(f.pump)).getSpeed() != 0
                        && f.view().getInt("progress") == 0, "running the old pump cannot advance the new one");
                f.level.removeBlock(other, false);
                h.assertTrue(!f.view().contains("pump") && f.view().getString("setup").equals("water_pump")
                        && f.view().contains("source") && f.view().contains("receiver"), "only the pump needs marking again");
                f.mark(f.pump);
            });
            f.after(24, () -> f.transfer(100, 100));
            f.after(26, () -> {
                h.assertTrue(f.view().getInt("progress") == 100, "new baseline after re-registration " + f.view());
                f.level.removeBlock(f.pump, false);
                h.assertTrue(!f.view().contains("pump") && f.view().getInt("progress") == 0, "break clears delivery");
                f.close();
                h.succeed();
            });
        });
    }

    /** Exactly one bucket, and a hand that lets go of the crank while water is still running: not a drop may be missing in the end. */
    @GameTest(template = "empty", batch = "field_real_pump", timeoutTicks = 930)
    public static void realPumpAndCrankDeliverBetweenBarrels(GameTestHelper h) throws IOException {
        var f = new Scene(h);
        f.after(8, () -> f.setup(1000));
        for (int i = 10; i < 730; i += 5) if (i % 80 < 60) f.after(i, () -> {
            if (!f.service.requirementsMet(f.run)) f.turn();
        });
        f.after(42, () -> h.assertTrue(((PumpBlockEntity)f.level.getBlockEntity(f.pump)).getSpeed() != 0,
                "small cog drives the pump"));
        f.after(740, () -> {
            h.assertTrue(f.fluid(f.receiver).getFluidInTank(0).getAmount() == 1000
                    && f.fluid(f.source).getFluidInTank(0).isEmpty(),
                    "Create pipe flow into barrel " + f.view() + " " + f.level.getBlockState(f.pump)
                    + " from=" + f.fluid(f.source).getFluidInTank(0).getAmount() + " to=" + f.fluid(f.receiver).getFluidInTank(0).getAmount());
            f.finish();
        });
    }

    /** A notebook must neither hold a chunk ticket nor infer delivery while one endpoint was absent. */
    @GameTest(template = "empty", batch = "field_water_unload", timeoutTicks = 1200)
    public static void missingReadingsAreNotPairedOnReload(GameTestHelper h) throws IOException {
        var f = new Scene(h);
        var remote = f.receiver.east(1024).atY(200);
        int x = remote.getX() >> 4, z = remote.getZ() >> 4;
        f.level.setChunkForced(x, z, true);
        f.level.setBlockAndUpdate(remote, f.level.getBlockState(f.receiver));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(f.level.isPositionEntityTicking(remote), "remote barrel is ticking"))
                .thenExecute(() -> {
                    f.fluid(f.source).fill(new FluidStack(Fluids.WATER, 1500), EXECUTE);
                    f.mark(f.source);
                    f.mark(f.pump);
                    f.mark(remote);
                    f.isolateAndTurn();
                    f.actor.player.setItemInHand(HAND, ItemStack.EMPTY);
                })
                .thenExecuteAfter(2, () -> {
                    f.fluid(f.source).drain(100, EXECUTE);
                    f.fluid(remote).fill(new FluidStack(Fluids.WATER, 100), EXECUTE);
                })
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(f.view().getInt("progress") == 100, "measured before unload");
                    f.level.setChunkForced(x, z, false);
                })
                .thenWaitUntil(() -> h.assertTrue(f.level.getChunkSource().getChunkNow(x, z) == null, "the notebook lets the barrel unload"))
                .thenExecute(() -> {
                    f.turn();
                    f.fluid(f.source).drain(500, EXECUTE);
                    f.level.setChunkForced(x, z, true);
                    f.level.getChunkAt(remote);
                    f.fluid(remote).fill(new FluidStack(Fluids.WATER, 500), EXECUTE);
                })
                .thenWaitUntil(() -> h.assertTrue(f.level.isPositionEntityTicking(remote), "remote barrel ticks again"))
                .thenExecuteAfter(3, () -> {
                    h.assertTrue(f.view().getInt("progress") == 100, "the 500 mB gap is not a measurement");
                    f.turn();
                    f.fluid(f.source).drain(900, EXECUTE);
                    f.fluid(remote).fill(new FluidStack(Fluids.WATER, 900), EXECUTE);
                })
                .thenExecuteAfter(3, () -> {
                    f.level.setChunkForced(x, z, false);
                    f.finish();
                });
    }

    @GameTest(template = "empty", batch = "field_water_changes", timeoutTicks = 100)
    public static void removingAContainerResetsProgressAndRejectsBothPartsOfOneTank(GameTestHelper h) throws IOException {
        var f = new Scene(h);
        f.after(6, () -> {
            f.setup(2000);
            f.isolateAndTurn();
            f.after(2, () -> f.transfer(120, 120));
            f.after(4, () -> {
                h.assertTrue(f.view().getInt("progress") == 120, "partial progress");
                f.level.removeBlock(f.receiver, false);
                h.assertTrue(!f.view().contains("receiver") && f.view().getInt("progress") == 0, "unbound on break");
                f.actor.player.setItemInHand(HAND, f.book);
                f.level.setBlockAndUpdate(f.receiver, AllBlocks.FLUID_TANK.getDefaultState());
                f.level.setBlockAndUpdate(f.receiver.above(), AllBlocks.FLUID_TANK.getDefaultState());
            });
            f.after(15, () -> {
                f.mark(f.receiver);
                f.turn();
            });
            f.after(16, () -> f.transfer(100, 100));
            f.after(18, () -> {
                h.assertTrue(f.view().getInt("progress") == 100, "barrel and tank work together " + f.view());
                f.choose("source");
                f.mark(f.receiver.above());
                h.assertTrue(f.view().getLong("source") == f.source.asLong(), "one Create tank has only one storage space");
                f.close();
                h.succeed();
            });
        });
    }
}
