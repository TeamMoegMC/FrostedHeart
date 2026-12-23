package com.teammoeg.frostedheart.content.agriculture;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** Sparse trait levels shared by planting items, crop records and cultivated saplings. */
public final class PlantGenes {
    public static final String KEY = "FHGenes";
    public static final String COLD = "cold_resistance";
    public static final String HEAT = "heat_resistance";
    public static final String YIELD = "yield";
    public static final String SPEED = "growth_speed";

    /** Signed levels adjust rates in tenths, never below half speed or half yield. */
    public static int tenths(CompoundTag genes, String trait) {
        return 10 + (genes == null ? 0 : Math.max(-5, Math.min(5, genes.getInt(trait))));
    }

    private PlantGenes() {}

    /** Degrees of protection, additive with preserved fertilizer. */
    public static int cold(CompoundTag genes) {
        return degrees(genes, COLD);
    }

    /** Degrees added to upper temperature limits. */
    public static int heat(CompoundTag genes) {
        return degrees(genes, HEAT);
    }

    private static int degrees(CompoundTag genes, String trait) {
        return genes == null ? 0 : 5 * Math.min(5, Math.max(0, genes.getInt(trait)));
    }

    public static void merge(CompoundTag target, CompoundTag source) {
        for (String key : source.getAllKeys())
            if (!target.contains(key) || source.getInt(key) > target.getInt(key)) target.putInt(key, source.getInt(key));
    }

    private record Growth(ServerLevel level, Set<BlockPos> positions) {}
    private static final ThreadLocal<Growth> ACTIVE = new ThreadLocal<>();

    /** Observe only actual block replacements during synchronous cultivated tree generation. */
    static void capture(ServerLevel level, BlockPos pos, BlockState state) {
        Growth growth = ACTIVE.get();
        if (growth != null && growth.level == level && CropFertilization.treePart(state))
            growth.positions.add(pos.immutable());
    }

    public static boolean grow(ServerLevel level, CompoundTag genes, BooleanSupplier place) {
        if (genes.isEmpty()) return place.getAsBoolean();
        Growth previous = ACTIVE.get();
        Growth growth = new Growth(level, new HashSet<>());
        ACTIVE.set(growth);
        try {
            if (!place.getAsBoolean()) return false;
            var records = CropFertilization.records(level);
            for (BlockPos pos : growth.positions) {
                BlockState state = level.getBlockState(pos);
                if (CropFertilization.treePart(state)) records.putGenes(pos, state, genes);
            }
            return true;
        } finally {
            if (previous == null) ACTIVE.remove();
            else ACTIVE.set(previous);
        }
    }
}
