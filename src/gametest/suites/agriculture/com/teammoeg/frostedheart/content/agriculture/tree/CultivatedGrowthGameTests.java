package com.teammoeg.frostedheart.content.agriculture.tree;

import java.util.List;

import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.agriculture.FertilizedDirt;
import com.teammoeg.frostedheart.content.agriculture.Fertilizer.FertilizerGrade;
import com.teammoeg.frostedheart.content.agriculture.Fertilizer.FertilizerType;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Complete growth-to-placement regressions for native shapes and accelerated nonideal yield credit. */
@GameTestHolder("frostedheart_cultivated_oak")
@PrefixGameTestTemplate(false)
public class CultivatedGrowthGameTests {
    private static BlockPos ground(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = CultivatedTestEnvironment.origin(helper);
        for (int x = 0; x < 20; x++) for (int z = 0; z < 20; z++)
            level.setBlock(pos.offset(x - 9, -1, z - 9), Blocks.DIRT.defaultBlockState(), 3);
        level.setBlock(pos.east(4).below(), Blocks.GLOWSTONE.defaultBlockState(), 3);
        return pos;
    }
    private record Tree(CultivatedOakBlock sapling, Block logs, boolean giant) {
        String description() {
            return sapling.profileId() + (giant ? " (2x2)" : " (single)");
        }
    }

    /** Enumerate the first-maturity distribution instead of estimating it from random samples. */
    @GameTest(template = "phase0a_empty")
    public static void bellShapedMaturity(GameTestHelper helper) {
        int[] steps = {16, 21, 30, 50};
        double[] previousEarly = {.43312, .60376, .49786, .77646};
        for (int i = 0; i < steps.length; i++) {
            int step = steps[i], peak = 0;
            double alive = 1, early = 0, mean = 0, previous = 0;
            boolean falling = false;
            for (int p = step; p < 384 + step; p += step) {
                double chance = CultivatedOakBlockEntity.maturityProbability(p, step, 256);
                helper.assertTrue(chance >= 0 && chance <= 1 && (p > 192 || chance == 0),
                        "no maturation through 75% and valid conditional probability");
                double mass = alive * chance;
                if (mass < previous) falling = true;
                if (mass > previous) {
                    helper.assertTrue(!falling, "maturity must have a single peak");
                    peak = p;
                }
                previous = mass;
                if (p < 256) early += mass;
                mean += p * mass;
                alive -= mass;
            }
            helper.assertTrue(alive == 0 && Math.abs(mean - 256) < 1e-9 && Math.abs(peak - 256) < step,
                    "maturity peaks near the standard cycle and preserves its mean: " + step);
            helper.assertTrue(early < previousEarly[i] && early > previousEarly[i] - .06,
                    "slight decrease in early maturity for step " + step + ": " + early);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void nativeGrowthMatrix(GameTestHelper helper) {
        var level = helper.getLevel();
        var trees = List.of(
                new Tree(FHBlocks.CULTIVATED_BIRCH.get(), Blocks.BIRCH_LOG, false),
                new Tree(FHBlocks.CULTIVATED_JUNGLE.get(), Blocks.JUNGLE_LOG, false),
                new Tree(FHBlocks.CULTIVATED_JUNGLE.get(), Blocks.JUNGLE_LOG, true),
                new Tree(FHBlocks.CULTIVATED_ACACIA.get(), Blocks.ACACIA_LOG, false),
                new Tree(FHBlocks.CULTIVATED_CHERRY.get(), Blocks.CHERRY_LOG, false),
                new Tree(FHBlocks.CULTIVATED_MANGROVE.get(), Blocks.MANGROVE_LOG, false));
        BlockPos pos = ground(helper);
        var sequence = helper.startSequence();
        for (Tree tree : trees) {
            sequence.thenExecute(() -> {
                // Clear the previous canopy while reusing the prepared dirt plot.
                CultivatedTestEnvironment.clearAbove(helper, pos);
                if (tree.giant()) {
                    for (BlockPos member : List.of(pos.east(), pos.south(), pos.east().south())) {
                        level.setBlock(member, tree.sapling().defaultBlockState(), 3);
                        CompoundTag tag = new CompoundTag();
                        tag.putShort("p", (short) 16);
                        tag.putShort("v", (short) 256);
                        level.getBlockEntity(member).load(tag);
                    }
                }
                level.setBlock(pos, tree.sapling().defaultBlockState(), 3);
            }).thenIdle(1).thenWaitUntil(() -> helper.assertTrue(level.getMaxLocalRawBrightness(pos.above()) >= 9,
                    "restore growing light after the previous canopy: " + tree.description()))
                    .thenExecute(() -> assertNativeGrowth(helper, pos, tree));
        }
        sequence.thenSucceed();
    }

    private static void assertNativeGrowth(GameTestHelper helper, BlockPos pos, Tree tree) {
        var level = helper.getLevel();
        var profile = CultivatedOakProfile.get(tree.sapling().profileId());
        var random = RandomSource.create(3);
        for (int i = 0; i < 24 && level.getBlockEntity(pos) instanceof CultivatedOakBlockEntity sapling; i++)
            sapling.advance(level, 20, random);
        // Rooted native shapes may legitimately reject one seed. Subsequent random ticks retry.
        for (int attempt = 0; attempt < 12 && level.getBlockEntity(pos) instanceof CultivatedOakBlockEntity sapling; attempt++) {
            sapling.advance(level, 20, RandomSource.create(7 + attempt * 31));
        }
        helper.assertTrue(!(level.getBlockEntity(pos) instanceof CultivatedOakBlockEntity),
                "native growth must actually place a tree: " + tree.description());
        int count = 0;
        for (int y = 0; y < 36; y++) for (int x = -8; x <= 9; x++) for (int z = -8; z <= 9; z++) {
            if (level.getBlockState(pos.offset(x, y, z)).is(tree.logs())) count++;
        }
        int expected = tree.giant() ? 4 * profile.maxHeight() + 8 : profile.maxHeight();
        helper.assertTrue(count >= expected * .5 && count <= expected * 1.6,
                "complete native shape wood near expectation for " + tree.description()
                        + ": expected " + expected + " actual " + count);
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void accelerationCreditsTheEntireAcceleratedStep(GameTestHelper helper) {
        var level = helper.getLevel();BlockPos pos = ground(helper);
        level.setBlock(pos, FHBlocks.CULTIVATED_OAK.getDefaultState(), 3);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.getMaxLocalRawBrightness(pos.above()) >= 9,
                "fixture light ready")).thenExecute(() -> {
            int[] steps = {21, 30, 50};int index = 0;
            for (FertilizerGrade grade : FertilizerGrade.values()) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(pos, FHBlocks.CULTIVATED_OAK.getDefaultState(), 3);
                level.setBlock(pos.below(), FHBlocks.FERTILIZED_DIRT.getDefaultState()
                        .setValue(FertilizedDirt.FERTILIZER, FertilizerType.ACCELERATED)
                        .setValue(FertilizedDirt.GRADE, grade).setValue(FertilizedDirt.STORAGE, 8), 3);
                ((CultivatedOakBlockEntity)level.getBlockEntity(pos)).advance(level, 10);
                var tag = level.getBlockEntity(pos).saveWithFullMetadata();int step = steps[index++];
                helper.assertTrue(tag.getShort("p") == step && tag.getShort("v") == Math.round(step * .75),
                        "every accelerated unit earns current-temperature yield: " + grade);
                helper.assertTrue(level.getBlockState(pos.below()).getValue(FertilizedDirt.STORAGE) == 8,
                        "accelerated progress never charges fertilizer before a successful tree");
            }
            helper.succeed();
        });
    }
}
