package com.teammoeg.frostedheart.content.agriculture.tree;

import com.teammoeg.frostedheart.content.agriculture.PlantGenes;
import com.teammoeg.frostedheart.content.climate.network.SoilThermometerUpdatePacket;
import java.util.Locale;
import net.minecraft.nbt.Tag;

import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.content.agriculture.FertilizedDirt;
import com.teammoeg.frostedheart.content.agriculture.Fertilizer.FertilizerGrade;
import com.teammoeg.frostedheart.content.agriculture.Fertilizer.FertilizerType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;

/** Random-tick growth ledger; no per-tick ticker. Only compact fixed-point growth and yield credit survive chunk saves. */
public final class CultivatedOakBlockEntity extends BlockEntity {
    private static final int SCALE = 16;
    /** Retained share of the fertilizer bonus above the unfertilized yield. */
    public static final double INCREASING_BONUS_SCALE = .2;
    /** Retained share of the original acceleration bonus above baseline speed. */
    public static final double ACCELERATED_BONUS_SCALE = .3;
    /** One conditional probability table per cycle length and speed, with no per-sapling storage. */
    private static final java.util.Map<MaturityCurve, double[]> MATURITY_CHANCES = new java.util.concurrent.ConcurrentHashMap<>();
    private short progress;
    private short yieldCredit;
    private int growthTenths;
    private CompoundTag genes = new CompoundTag();

    public CompoundTag genes() { return genes; }

    public void setGenes(CompoundTag value) {
        genes = value.copy();
        setChanged();
    }

    private String waiting = "growing";

    public CultivatedOakBlockEntity(BlockPos pos, BlockState state) {
        super(FHBlockEntityTypes.CULTIVATED_OAK.get(), pos, state);
    }

    /** One random-tick opportunity; explicit temperature also allows deterministic real-world GameTests. */
    public void advance(ServerLevel level, float temperature) {
        advance(level, temperature, level.random);
    }

    /** Uses the same random source passed to the random-tick entry, like Forge saplings. */
    public void advance(ServerLevel level, float temperature, RandomSource random) {
        // Schedule whole, unchanged growth opportunities so speed cannot change yield per step.
        int ticks = growthTenths + PlantGenes.tenths(genes, PlantGenes.SPEED);
        growthTenths = ticks % 10;
        if (ticks != 10) setChanged();
        for (int i = 0; i < ticks / 10 && !isRemoved(); i++)
            advanceOnce(level, temperature, random);
    }

    private void advanceOnce(ServerLevel level, float temperature, RandomSource random) {
        var profile = CultivatedOakProfile.get(((CultivatedOakBlock)getBlockState().getBlock()).profileId());
        if (profile == null) { waiting = "profile"; return; }
        if (level.getMaxLocalRawBrightness(worldPosition.above()) < profile.minLight()) { waiting = "light"; return; }
        BlockState soil = level.getBlockState(worldPosition.below());
        boolean fertilized = soil.is(FHBlocks.FERTILIZED_DIRT.get());
        FertilizerType type = fertilized ? soil.getValue(FertilizedDirt.FERTILIZER) : null;
        FertilizerGrade grade = fertilized ? soil.getValue(FertilizedDirt.GRADE) : FertilizerGrade.BASIC;
        float protection = type == FertilizerType.PRESERVED ? profile.preservedDegrees() * grade.preserve : 0;
        protection += PlantGenes.cold(genes);
        double suitability = profile.suitability(temperature, protection, PlantGenes.heat(genes));
        if (!Double.isFinite(suitability)) { waiting = "temperature"; return; }
        int total = profile.progressPerStage() * 4 * SCALE;
        int maximumProgress = total * 3 / 2;
        boolean mature = getBlockState().getValue(CultivatedOakBlock.AGE) == 4;
        int requiredHeight = profile.minimumBudget();
        if (mature && suitability <= 0) { waiting = "temperature"; return; }
        if (mature && profile.earnedHeight((double)yieldCredit / total) >= requiredHeight) {
            tryGenerate(level, profile, random);
            return;
        }
        double speed = profile.speed(temperature, protection);
        if (type == FertilizerType.ACCELERATED) speed *= acceleratedMultiplier(1 / (.5 * grade.growSpeed));
        int step = (int)Math.round(speed * SCALE);
        int delta = mature ? step : Math.min(step, Math.max(0, maximumProgress - progress));
        double yieldFactor = suitability * (PlantGenes.tenths(genes, PlantGenes.YIELD) / 10.0);
        if (type == FertilizerType.INCREASING) yieldFactor *= 1 + (grade.productivity - 1) * INCREASING_BONUS_SCALE;
        int previousProgress = progress;
        progress = mature ? progress : (short)Math.min(maximumProgress, progress + delta);
        if (!mature && progress > previousProgress) {
            double probability = maturityProbability(progress, step, total);
            mature = probability >= 1 || random.nextDouble() < probability;
        } else if (!mature && progress >= maximumProgress) {
            mature = true;
        }
        yieldCredit = (short)Math.min(Short.MAX_VALUE, yieldCredit + Math.round(delta * yieldFactor));
        // Fertilizer is settled once after successful tree placement, not per growth opportunity.
        int age = mature ? 4
                : Math.min(3, progress / (profile.progressPerStage() * SCALE));
        level.setBlock(worldPosition, getBlockState().setValue(CultivatedOakBlock.AGE, age), 3);
        waiting = age == 4 && profile.earnedHeight((double)yieldCredit / total) < requiredHeight
                ? (suitability <= 0 ? "temperature" : "yield") : "growing";
        setChanged();
        if (mature && profile.earnedHeight((double)yieldCredit / total) >= requiredHeight)
            tryGenerate(level, profile, random);
        // Failed placement retains age=4 for later retries without another maturity draw.
    }

    /** Conditional chance for a still-growing sapling, using the actual fixed-point progress. */
    static double maturityProbability(int progress, int step, int total) {
        if (progress <= total * 3 / 4) return 0;
        if (progress >= total * 3 / 2) return 1;
        var curve = new MaturityCurve(total, step);
        return MATURITY_CHANCES.computeIfAbsent(curve, MaturityCurve::chances)[progress - total * 3 / 4 - 1];
    }

    /** Discrete bell-shaped maturity times, shared across saplings with the same speed and cycle. */
    private record MaturityCurve(int total, int step) {
        private static final double SPREAD = .12;
        private static final double EARLY_WEIGHT = .8;

        private double weight(int progress, double center) {
            double z = ((double)progress / total - center) / SPREAD;
            return Math.exp(-.5 * z * z) * (progress < total ? EARLY_WEIGHT : 1);
        }

        /** Shift the center until the weighted mean time equals one standard cycle. */
        private double calibratedCenter(int first, int last) {
            double low = 0, high = 1.5;
            for (int iteration = 0; iteration < 50; iteration++) {
                double center = (low + high) / 2;
                double deviation = 0;
                for (int p = first; p <= last; p += step)
                    deviation += (p - total) * weight(p, center);
                if (deviation > 0) high = center;
                else low = center;
            }
            return (low + high) / 2;
        }

        /** Divide each tick's weight by the remaining mass, including the forced final tick. */
        private double[] chances() {
            int start = total * 3 / 4 + 1, limit = total * 3 / 2;
            int first = (start + step - 1) / step * step;
            double[] result = new double[limit - start];
            if (first >= total) {
                // A coarse step can skip the entire early window. Mature at the first feasible tick.
                java.util.Arrays.fill(result, total - start, result.length, 1);
                return result;
            }
            double center = calibratedCenter(first, (limit + step - 1) / step * step);
            // Changing fertilizer can leave progress on any residue modulo the new step.
            for (int end = limit; end < limit + step; end++) {
                double remaining = weight(end, center);
                for (int p = end - step; p >= start; p -= step) {
                    double mass = weight(p, center);
                    remaining += mass;
                    result[p - start] = mass / remaining;
                }
            }
            return result;
        }
    }

    /** Retains the configured share of the original acceleration bonus. */
    private static double acceleratedMultiplier(double originalMultiplier) {
        return 1 + (originalMultiplier - 1) * ACCELERATED_BONUS_SCALE;
    }

    private void tryGenerate(ServerLevel level, CultivatedOakProfile.Profile profile, RandomSource random) {
        int budget = profile.earnedHeight(progress > 0 ? (double)yieldCredit / progress : 0);
        if (!profile.giantTrees().isEmpty() && budget >= profile.maxHeight()) {
            var group = CultivatedGiantTree.find(level, worldPosition, getBlockState().getBlock());
            if (group != null) {
                String reason = CultivatedGiantTree.generate(level, group, profile, random);
                if (reason != null) {
                    for (BlockPos pos : group.members())
                        if (level.getBlockEntity(pos) instanceof CultivatedOakBlockEntity restored) restored.waiting = reason;
                }
                return;
            }
        }
        if (profile.giantOnly()) { waiting = "square"; return; }
        var tree = profile.atHeight(level, random, budget, false, worldPosition);
        if (tree == null) { waiting = "profile"; return; }
        // Vanilla TreeFeature handles core clearance and any cross-chunk reads/writes.
        CompoundTag saved = saveWithFullMetadata();
        BlockState sapling = getBlockState(), soil = level.getBlockState(worldPosition.below());
        level.setBlock(worldPosition, Blocks.AIR.defaultBlockState(), 2);
        boolean success = PlantGenes.grow(level, genes, () -> Feature.TREE.place(tree, level, level.getChunkSource().getGenerator(),
                random, worldPosition));
        if (success) {
            level.setBlock(worldPosition.below(), soil, 3);
            CultivatedTreeFertilizer.consumeAfterSuccess(level, worldPosition);
        } else {
            level.setBlock(worldPosition, sapling, 3);
            if (level.getBlockEntity(worldPosition) instanceof CultivatedOakBlockEntity restored) {
                restored.load(saved);
                restored.waiting = "space";
                restored.setChanged();
            }
        }
    }

    /** Credit earned so far, including immature saplings; no forecast of future yield. */
    int accumulatedYieldCredit() { return Math.max(0, yieldCredit); }

    /** Authoritative thermometer fields, including cold protection from this sapling's own soil. */
    public SoilThermometerUpdatePacket.TreeInfo thermometerInfo() {
        var profile = CultivatedOakProfile.get(((CultivatedOakBlock)getBlockState().getBlock()).profileId());
        if (profile == null) return null;
        float min = profile.minTemp() - PlantGenes.cold(genes);
        if (level != null) {
            BlockState soil = level.getBlockState(worldPosition.below());
            if (soil.is(FHBlocks.FERTILIZED_DIRT.get()) && soil.getValue(FertilizedDirt.FERTILIZER) == FertilizerType.PRESERVED)
                min -= profile.preservedDegrees() * soil.getValue(FertilizedDirt.GRADE).preserve;
        }
        return new SoilThermometerUpdatePacket.TreeInfo(
                getBlockState().getValue(CultivatedOakBlock.AGE), progress / (float)SCALE,
                profile.progressPerStage() * 4, waiting, min, profile.maxTemp() + PlantGenes.heat(genes), profile.idealMin(), profile.idealMax(), profile.minLight());
    }

    public Component status() {
        return Component.translatable("message.frostedheart.cultivated_oak.status",
                getBlockState().getValue(CultivatedOakBlock.AGE),
                String.format(Locale.ROOT, "%.2f", progress / (double)SCALE),
                Component.translatable("message.frostedheart.cultivated_oak." + waiting));
    }
    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (growthTenths != 0) tag.putByte("growthTenths", (byte)growthTenths);
        if (!genes.isEmpty()) tag.put(PlantGenes.KEY, genes.copy());
        tag.putShort("p", progress);
        tag.putShort("v", yieldCredit);
    }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        growthTenths = tag.getByte("growthTenths");
        genes = tag.getCompound(PlantGenes.KEY).copy();
        progress = tag.contains("p", Tag.TAG_SHORT) ? tag.getShort("p") : compact(tag.getDouble("Progress"));
        yieldCredit = tag.contains("v", Tag.TAG_SHORT) ? tag.getShort("v") : compact(tag.getDouble("YieldCredit"));
    }
    /** Migrates the original double ledger to nonnegative 1/16 units. */
    private static short compact(double value) {
        return (short)Math.max(0, Math.min(Short.MAX_VALUE, Math.round(value * SCALE)));
    }

}
