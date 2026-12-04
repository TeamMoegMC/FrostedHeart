package com.teammoeg.frostedheart.content.climate.block;

import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.DormantThermalCooling;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

/**
 * Updates thin-ice cracks from the thermal runtime's melt progress and saves partial cold-repair work.
 */
public final class ThinIcePhaseData extends SavedData {
    private static final String ID = "frostedheart_thin_ice";
    private static final int INTERVAL = 20;
    private static final MaterialSample SAMPLE = new MaterialSample();
    private final Long2DoubleOpenHashMap repairWorkJ = new Long2DoubleOpenHashMap();
    private final LongOpenHashSet active = new LongOpenHashSet();

    public static ThinIcePhaseData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(ThinIcePhaseData::load, ThinIcePhaseData::new, ID);
    }

    static ThinIcePhaseData load(CompoundTag tag) {
        var data = new ThinIcePhaseData();
        for (var item : tag.getList("progress", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) item;
            // Old saves also used positive work for heat cracks. The material record now owns that progress.
            double work = entry.getDouble("work_j");
            if (work < 0) data.repairWorkJ.put(entry.getLong("position"), -work);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        var list = new ListTag();
        for (var entry : repairWorkJ.long2DoubleEntrySet()) {
            var item = new CompoundTag();
            item.putLong("position", entry.getLongKey());
            item.putDouble("work_j", -entry.getDoubleValue());
            list.add(item);
        }
        tag.put("progress", list);
        return tag;
    }

    public static void discard(ServerLevel level, BlockPos pos) {
        var data = level.getDataStorage().get(ThinIcePhaseData::load, ID);
        if (data == null) return;
        if (data.repairWorkJ.remove(pos.asLong()) != 0) data.setDirty();
    }

    /** Returns the visible crack stage earned by this body's heating branch. */
    static int meltCrackStage(MaterialSample sample, int fractureStages) {
        if (sample.branch() != MaterialThermalLaw.HEATING) return 0;
        var edge = sample.law().heating();
        double progress = edge.progress(sample.enthalpyJ());
        // The last stage would break the block and bypass the material's melt result.
        return Math.max(0, Math.min(fractureStages - 1, (int) (4 * progress)));
    }

    public static double coolingBudgetJ() {
        var edge = MinecraftThermalProfiles.materialLaw(Blocks.WATER.defaultBlockState()).cooling();
        return (edge.sourceEnthalpyJ() - edge.targetEnthalpyJ()) / 4;
    }

    /** Activates a body already in its melt interval or eligible for cold repair. */
    public static void observe(ServerLevel level, BlockPos pos, BlockState state) {
        int crack = state.getValue(ThinIceBlock.CRACK);
        double temperature = MinecraftThermalInput.sampleMaterialTemperatureWithEstimate(level, pos, SAMPLE);
        if (SAMPLE.branch() == MaterialThermalLaw.HEATING || canRepair(level, pos, crack, temperature)) {
            get(level).active.add(pos.asLong());
        }
    }

    private static boolean canRepair(ServerLevel level, BlockPos pos, int crack, double temperature) {
        return crack > 0 && temperature < WorldTemperature.WATER_FREEZES && ThinIceBlock.hasAdjacentWater(level, pos);
    }

    /** Updates active ice once per second of game time on the server thread. */
    public static void tick(ServerLevel level) {
        if (level.getGameTime() % INTERVAL != 0) return;
        var data = level.getDataStorage().get(ThinIcePhaseData::load, ID);
        if (data == null || data.active.isEmpty()) return;
        if (level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING) <= 0) return;
        double capacity = MinecraftThermalProfiles.materialLaw(FHBlocks.THIN_ICE_BLOCK.get().defaultBlockState()).capacityJPerK();
        double conductance = DormantThermalCooling.rate(MinecraftThermalProfiles.dormantTemperatureHalfLifeSeconds()) * capacity;
        double coolingBudget = coolingBudgetJ();
        var iterator = data.active.iterator();
        while (iterator.hasNext()) {
            long key = iterator.nextLong();
            var pos = BlockPos.of(key);
            // Unloaded positions retain repair progress and leave the active set.
            if (!level.hasChunkAt(pos) || !level.isPositionEntityTicking(pos)) {
                iterator.remove();
                continue;
            }
            var state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof ThinIceBlock ice)) {
                iterator.remove();
                if (data.repairWorkJ.remove(key) != 0) data.setDirty();
                continue;
            }
            int crack = state.getValue(ThinIceBlock.CRACK);
            double temperature = MinecraftThermalInput.sampleMaterialTemperatureWithEstimate(level, pos, SAMPLE);
            if (SAMPLE.branch() == MaterialThermalLaw.HEATING) {
                int stage = meltCrackStage(SAMPLE, ice.fractureStages(state));
                if (stage > crack) ice.advanceCrack(level, pos, stage - crack);
            } else if (canRepair(level, pos, crack, temperature)
                    && level.getEntitiesOfClass(LivingEntity.class,
                    new AABB(pos.getX(), pos.getY() + state.getCollisionShape(level, pos).max(Direction.Axis.Y) - 0.01,
                            pos.getZ(), pos.getX() + 1, pos.getY() + 1.1, pos.getZ() + 1),
                    ThinIceBlock::canCrack).isEmpty()) {
                double work = data.repairWorkJ.get(key)
                        + conductance * (WorldTemperature.WATER_FREEZES - temperature) * (INTERVAL / 20.0);
                int amount = Math.min(crack, (int) (work / coolingBudget));
                if (amount > 0) {
                    level.setBlockAndUpdate(pos, state.setValue(ThinIceBlock.CRACK, crack - amount));
                    level.sendParticles(ParticleTypes.SNOWFLAKE, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5,
                            2, 0.2, 0.05, 0.2, 0);
                    work -= amount * coolingBudget;
                }
                if (amount == crack) data.repairWorkJ.remove(key);
                else data.repairWorkJ.put(key, work);
                data.setDirty();
            } else {
                iterator.remove();
            }
        }
    }
}
