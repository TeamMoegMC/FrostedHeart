package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.network.FieldActionPacket;
import com.teammoeg.frostedresearch.knowledge.network.FieldActionPacket.Action;
import com.teammoeg.frostedresearch.knowledge.experiment.CircuitQuestion;
import com.teammoeg.frostedresearch.knowledge.experiment.FieldExperiments;
import com.teammoeg.frostedresearch.knowledge.experiment.TeamExperimentData;
import com.teammoeg.frostedresearch.FRSpecialDataTypes;
import com.teammoeg.frostedresearch.api.KnowledgeDataAPI;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.util.UUID;

import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.SOURCE;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.id;

/** The player path uses vanilla blocks, actual server interactions and a real registered player's notebook. */
@GameTestHolder("frostedresearch_circuits")
@PrefixGameTestTemplate(false)
public final class FieldNotebookGameTests {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    private static final class Scene implements AutoCloseable {
        final GameTestHelper h;
        final ServerLevel level;
        final KnowledgeDefinitions.Snapshot previous = KnowledgeDefinitions.current();
        final TrialKilnGameTests.PlayerFixture actor;
        final KnowledgeService service;
        final UUID run;
        final BlockPos start, lamp, other;
        final ItemStack book = new ItemStack(FRContents.Items.EXPERIMENT_NOTEBOOK.get());

        Scene(GameTestHelper h) throws IOException {
            this.h = h;
            level = h.getLevel();
            actor = new TrialKilnGameTests.PlayerFixture(h);
            SteamPowerGameTests.install();
            service = KnowledgeService.forPlayer(actor.player);
            service.produce(KnowledgeElement.result(id("redstone_miniaturization")), SOURCE);
            run = service.startResearch(id("electron_tube")).orElseThrow();
            start = h.absolutePos(new BlockPos(2, 2, 5));
            lamp = start.offset(7, 0, 1);
            other = start.south(2);
            for (BlockPos pos : BlockPos.betweenClosed(start, start.offset(7, 0, 2))) {
                level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            }
            level.setBlockAndUpdate(lamp, Blocks.REDSTONE_LAMP.defaultBlockState());
            lever(start);
            torch(start.east(2));
            wire(start.east(3));
            for (int i = 3; i < 7; i++) wire(start.offset(i, 0, 1));
        }

        void lever(BlockPos pos) {
            level.setBlockAndUpdate(pos.east(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pos, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL)
                    .setValue(LeverBlock.FACING, Direction.WEST));
        }

        void torch(BlockPos pos) {
            level.setBlockAndUpdate(pos, Blocks.REDSTONE_WALL_TORCH.defaultBlockState()
                    .setValue(RedstoneWallTorchBlock.FACING, Direction.EAST));
        }

        void wire(BlockPos pos) {
            level.setBlockAndUpdate(pos, Blocks.REDSTONE_WIRE.getStateForPlacement(
                    new DirectionalPlaceContext(level, pos, Direction.DOWN, new ItemStack(Items.REDSTONE), Direction.UP)));
        }

        void use(BlockPos pos, ItemStack stack) {
            var player = actor.player;
            player.setItemInHand(HAND, stack);
            player.gameMode.useItemOn(player, level, stack, HAND,
                    new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        }

        void choose(String role) {
            actor.player.setItemInHand(HAND, book);
            FieldExperiments.action(actor.player, new FieldActionPacket(Action.SELECT, run.toString(), role, HAND, page().getInt("question")));
        }

        void setup() {
            h.assertTrue(level.getBlockState(lamp).getValue(RedstoneLampBlock.LIT), "first lamp starts lit");
            choose("");
            use(start, book);
            use(lamp, book);
            h.assertTrue(!level.getBlockState(start).getValue(LeverBlock.POWERED) && page().getLong("a") == start.asLong()
                    && page().getLong("lamp") == lamp.asLong(), "marking a device must not operate it " + page());
            check(1, 0);
            flip(start);
            h.assertTrue(page().getBoolean("measuring"), "hide the next suggestion during the lamp response");
        }

        void flip(BlockPos pos) { use(pos, ItemStack.EMPTY); }

        CompoundTag page() { return service.fieldTrials().getCompound(run.toString()); }

        void check(int question, int verified) {
            var tag = page();
            h.assertTrue(tag.getInt("question") == question && tag.getInt("verified") == verified,
                    "expected question " + question + ", verified mask " + verified + " but got " + tag);
        }

        void either() {
            check(2, 0);
            level.removeBlock(start.east(2), false);
            wire(start.east(2));
            lever(other);
            wire(other.east(2));
            wire(other.east(3));
            use(other, book);
            h.assertTrue(page().getLong("b") == other.asLong(), "second lever marked without a desk");
        }

        void both() {
            check(3, 0);
            for (var pos : new BlockPos[]{start.east(2), other.east(2), lamp.west(), lamp.west(2)}) level.removeBlock(pos, false);
            level.setBlockAndUpdate(lamp.west(2), Blocks.STONE.defaultBlockState());
            torch(start.east(2));
            torch(other.east(2));
            torch(lamp.west());
        }

        void at(long tick, Runnable operation) {
            h.runAtTickTime(tick, () -> {
                try { operation.run(); } catch (RuntimeException | Error ex) { close(); throw ex; }
            });
        }

        public void close() {
            if (service.runActive(service.state().research().get(run))) service.abandonResearch(run);
            actor.close();
            KnowledgeDefinitions.install(previous);
        }
    }

    /** Any starting position, including a repeated input or an interrupted round, must have a way forward. */
    @GameTest(template = "phase0a_empty", batch = "circuit_player")
    public static void suggestionsReachAllMissingStatesFromAnyInput(GameTestHelper h) {
        for (var rule : CircuitQuestion.values()) {
            int states = rule.combinations(), complete = (1 << states) - 1;
            for (int initial = 0; initial < states; initial++) {
                for (int previous = 0; previous < complete; previous++) {
                    int input = initial, verified = previous;
                    for (int i = 0; i < states && verified != complete; i++) {
                        var role = rule.nextLever(input, verified);
                        h.assertTrue(role.equals("a") || states == 4 && role.equals("b"), "only suggest a registered lever");
                        int next = input ^ (role.equals("a") ? 1 : 2);
                        if (states == 4 && (verified & (1 << next)) != 0)
                            h.assertTrue((verified & (1 << (next ^ 3))) != 0, "use an untested adjacent state first");
                        input = next;
                        verified |= 1 << input;
                    }
                    h.assertTrue(verified == complete, "suggestions stalled for " + rule + " at " + initial + "/" + previous);
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "circuit_player", timeoutTicks = 330)
    public static void allTenStatesWithoutAnExperimentTable(GameTestHelper h) throws IOException {
        var s = new Scene(h);
        s.at(12, s::setup);
        s.at(24, () -> {
            s.check(1, 2);
            h.assertTrue(!s.page().getBoolean("measuring"), "show the next lever after a successful reading");
            var data = KnowledgeDataAPI.getData(s.actor.player).team().getData(FRSpecialDataTypes.EXPERIMENTS);
            var tag = TeamExperimentData.CODEC.encodeStart(NbtOps.INSTANCE, data).result().orElseThrow();
            var roundTrip = TeamExperimentData.CODEC.parse(NbtOps.INSTANCE, tag).result().orElseThrow();
            h.assertTrue(tag.equals(TeamExperimentData.CODEC.encodeStart(NbtOps.INSTANCE, roundTrip).result().orElseThrow()),
                    "position, run, progress and report round trip through the team codec");
            s.flip(s.start);
        });
        s.at(35, s::either);
        // Reverse the order shown in the drawing. The first response must be sampled at tick zero.
        s.at(48, () -> s.flip(s.other));
        s.at(52, () -> {
            s.check(2, 4);
            h.assertTrue(s.page().getList("readings", Tag.TAG_COMPOUND).getCompound(2).getInt("response") == 0,
                    "direct wire lit the lamp immediately");
            s.flip(s.start);
        });
        s.at(61, () -> s.check(2, 4));
        s.at(67, () -> { s.check(2, 12); s.flip(s.other); });
        s.at(82, () -> { s.check(2, 14); s.flip(s.start); });
        s.at(94, s::both);
        s.at(112, () -> s.flip(s.start));
        s.at(130, () -> { s.check(3, 2); s.flip(s.other); });
        s.at(144, () -> { s.check(3, 10); s.flip(s.start); });
        s.at(159, () -> { s.check(3, 14); s.flip(s.other); });
        s.at(178, () -> {
            s.check(4, 0);
            h.assertTrue(!s.page().getBoolean("active") && !s.page().contains("lamp")
                    && s.page().getList("readings", Tag.TAG_COMPOUND).size() == 10
                    && s.service.experimentRequirement(s.run, "assemble").isPresent(), "assembly opens immediately, physical rig is released");
            s.flip(s.start);
            h.assertTrue(s.level.getBlockState(s.start).getValue(LeverBlock.POWERED), "normal operation after the final reading");
            s.close();
            h.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "circuit_retry", timeoutTicks = 200)
    public static void overlapIsLocalButWrongAnswersAndReplacementResetTheRound(GameTestHelper h) throws IOException {
        var s = new Scene(h);
        s.at(12, s::setup);
        s.at(24, () -> { s.check(1, 2); s.flip(s.start); });
        s.at(25, () -> s.flip(s.start));
        s.at(37, () -> {
            s.check(1, 2);
            h.assertTrue(!s.page().getBoolean("measuring"), "an interrupted measurement releases the guide");
            h.assertTrue(s.page().getList("readings", Tag.TAG_COMPOUND).getCompound(1).getString("outcome").equals("interrupted"),
                    "overlap cancels the unfinished reading only");
            s.flip(s.start);
        });
        s.at(46, s::either);
        s.at(55, () -> s.flip(s.start));
        s.at(61, () -> {
            s.check(2, 2);
            s.level.removeBlock(s.other.east(2), false);
            s.flip(s.other);
        });
        s.at(75, () -> { s.check(2, 10); s.flip(s.start); });
        s.at(87, () -> {
            s.check(2, 0);
            var notes = s.page().getList("readings", Tag.TAG_COMPOUND);
            h.assertTrue(notes.getCompound(notes.size() - 1).getString("outcome").equals("unstable"),
                    "a dark interval fails a requested hold");
            s.wire(s.other.east(2));
        });
        s.at(101, () -> s.flip(s.other));
        s.at(116, () -> {
            s.check(2, 1);
            s.level.removeBlock(s.lamp, false);
            s.level.setBlockAndUpdate(s.lamp, Blocks.REDSTONE_LAMP.defaultBlockState());
            s.check(2, 0);
            h.assertTrue(!s.page().contains("lamp"), "same-position replacement needs registration");
            var replacement = new ItemStack(FRContents.Items.EXPERIMENT_NOTEBOOK.get());
            s.actor.player.setItemInHand(HAND, replacement);
            FieldExperiments.action(s.actor.player, new FieldActionPacket(Action.SELECT, s.run.toString(), "lamp", HAND, 2));
            s.use(s.lamp, replacement);
            h.assertTrue(s.page().getLong("lamp") == s.lamp.asLong(), "another notebook can continue");
            s.service.abandonResearch(s.run);
            h.assertTrue(s.page().isEmpty(), "abandon removes the run's devices and report");
            s.close();
            h.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "circuit_deadline", timeoutTicks = 105)
    public static void finalRedstoneTickCountsButLaterTransitionsDoNot(GameTestHelper h) throws IOException {
        var s = new Scene(h);
        var delay = s.lamp.west(3);
        s.level.setBlockAndUpdate(delay, Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING, Direction.WEST)
                .setValue(RepeaterBlock.DELAY, 4));
        s.at(18, s::setup);
        s.at(32, () -> s.check(1, 0));
        s.at(36, () -> {
            s.check(1, 2);
            h.assertTrue(s.page().getList("readings", Tag.TAG_COMPOUND).getCompound(0).getInt("response") == 14,
                    "7 redstone ticks, followed by a separate stability confirmation");
            s.level.setBlockAndUpdate(delay.east(), Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING, Direction.WEST)
                    .setValue(RepeaterBlock.DELAY, 4));
        });
        s.at(47, () -> s.flip(s.start));
        s.at(73, () -> {
            s.check(1, 0);
            h.assertTrue(s.page().getList("readings", Tag.TAG_COMPOUND).getCompound(1).getString("outcome").equals("timeout"),
                    "a later correct result cannot repair a timeout");
            s.close();
            h.succeed();
        });
    }
}
