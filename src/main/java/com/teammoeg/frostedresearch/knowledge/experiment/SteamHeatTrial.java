package com.teammoeg.frostedresearch.knowledge.experiment;

import com.simibubi.create.content.fluids.pipes.FluidPipeBlock;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.block.campfire.CampfireGameplay;
import com.teammoeg.frostedheart.util.mixin.ICampfireExtra;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticField;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalFieldKey;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftGameplayFields;
import com.teammoeg.frostedresearch.knowledge.definition.RigStep;
import com.teammoeg.steampowered.content.boiler.BoilerTileEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;

/**
 * A closed-valve reference followed by ten consecutive one-second warm readings.
 * Each dose leaves the real boiler and condenses at the end of the straight trial line.
 * Only the reference survives unloading. The air field belongs to the live session.
 */
public final class SteamHeatTrial {
    public static final ResourceLocation ID = new ResourceLocation("frostedresearch:steam_heat");
    static final int REFERENCE = 100;
    static final int DURATION = 300;
    private int progress;
    private BlockPos fault;
    private static final int DOSE_MB = 10;
    private static final int INTERVAL = ExperimentTableBlockEntity.CHECK_INTERVAL;
    private static final float RISE = 5;
    private float baseline;
    private float current;
    private long lastDose = -1;
    private long lastCheck = -1;
    private boolean sampled;

    SteamHeatTrial() {}

    void write(CompoundTag tag) {
        tag.putFloat("air_reference", baseline);
        tag.putFloat("air_last", current);
        tag.putBoolean("air_sampled", sampled);
    }

    void read(CompoundTag tag) {
        baseline = tag.getFloat("air_reference");
        current = tag.getFloat("air_last");
        sampled = tag.getBoolean("air_sampled");
        progress = sampled ? REFERENCE : 0;
    }

    String label() {
        return sampled ? String.format(Locale.ROOT, "%.1f → %.1f °C", baseline, current) : "ΔT ≥ 5 °C";
    }

    int progress() { return progress; }
    boolean sampled() { return sampled; }
    BlockPos fault() { return fault; }

    private ThermalFieldKey key(UUID session) { return ThermalFieldKey.of(ID, session, 0); }

    /** A broken line or unloaded site loses its uninterrupted readings, but keeps a completed reference. */
    void stop(ServerLevel level, UUID session) {
        if (lastDose >= 0 && level != null) MinecraftGameplayFields.remove(level, key(session));
        lastDose = -1;
        if (progress < DURATION) progress = sampled ? REFERENCE : 0;
    }

    void stop(ServerLevel level, ExperimentRun run) {
        stop(level, run.session);
        if (run.progress < run.duration) run.progress = progress;
    }

    private String pause(ServerLevel level, UUID session, String reason, BlockPos position) {
        fault = position;
        stop(level, session);
        return reason;
    }

    /** Relight an extinguished campfire, taking fuel only if its burn time has run out. */
    private static String tendFire(ServerLevel level, TeamDataHolder team, ExperimentRun run, BlockPos fire) {
        var state = level.getBlockState(fire);
        if (!(level.getBlockEntity(fire) instanceof ICampfireExtra camp) || state.getValue(CampfireBlock.WATERLOGGED))
            return "heat_fire";
        if (camp.getLifeTime() == 0) {
            var stack = ExperimentSiteSupply.take(team, item -> {
                int ticks = ForgeHooks.getBurnTime(item, RecipeType.CAMPFIRE_COOKING);
                return ticks > 0 && CampfireGameplay.capacityForFuel(0, ticks) > 0;
            }, 1);
            if (stack.isEmpty()) return "rig_fuel";
            camp.addLifeTime(CampfireGameplay.ticksForFuel(ForgeHooks.getBurnTime(stack, RecipeType.CAMPFIRE_COOKING), 1));
            var container = stack.getCraftingRemainingItem();
            if (!container.isEmpty()) ExperimentPreparations.giveBack(team, level, run.pos, container);
        }
        level.setBlockAndUpdate(fire, state.setValue(CampfireBlock.LIT, true));
        return "";
    }

    String advance(ServerLevel level, TeamDataHolder team, ExperimentRun run, boolean manual,
                   RigStep step, Function<String, BlockPos> at) {
        if (lastCheck == level.getGameTime()) return run.reason;
        String reason = measure(level, run.session, step, at, team, manual ? null : run);
        run.progress = progress;
        return reason;
    }

    /** The same thermometer and steam accounting are used at a freely placed line and at a staffed table. */
    String measure(ServerLevel level, UUID session, RigStep step, Function<String, BlockPos> at,
                   TeamDataHolder team, @javax.annotation.Nullable ExperimentRun operator) {
        boolean manual = operator == null;
        long now = level.getGameTime();
        for (String role : step.positions())
            if (!level.isPositionEntityTicking(at.apply(role))) return pause(level, session, "rig_delivery", at.apply(role));
        if (lastCheck < 0 || now - lastCheck > INTERVAL) stop(level, session);
        if (lastCheck >= 0 && now - lastCheck < INTERVAL) return "";
        lastCheck = now;
        fault = null;
        BlockPos boiler = at.apply("boiler"), burner = at.apply("burner"), inlet = at.apply("inlet");
        BlockPos outlet = at.apply("outlet"), fire = at.apply("fire"), probe = at.apply("sensor");
        Direction axis = Direction.fromDelta(inlet.getX()-boiler.getX(), 0, inlet.getZ()-boiler.getZ());
        if (axis == null || !boiler.relative(axis).equals(inlet) || !inlet.relative(axis, 5).equals(outlet)
                || !probe.equals(outlet.above()) || !fire.equals(inlet.below()) || !burner.equals(boiler.below())
                || !(level.getBlockEntity(boiler) instanceof BoilerTileEntity pot)
                || !level.getBlockState(probe).is(FHBlocks.TEMPERATURE_SENSOR.get()))
            return pause(level, session, "rig_obstructed", inlet);
        for (int i = 1; i <= 4; i++) {
            var p = inlet.relative(axis,i);
            var pipe = level.getBlockState(p);
            if (!p.equals(at.apply("pipe"+i)) || !(pipe.getBlock() instanceof FluidPipeBlock)
                    || !FluidPipeBlock.isOpenAt(pipe,axis) || !FluidPipeBlock.isOpenAt(pipe,axis.getOpposite()))
                return pause(level, session, "heat_line", p);
        }
        var valve = level.getBlockState(inlet);
        if (!(valve.getBlock() instanceof TrialExchangerBlock) || !(level.getBlockState(outlet).getBlock() instanceof TrialExchangerBlock))
            return pause(level, session, "rig_obstructed", inlet);
        if (valve.getValue(BlockStateProperties.OPEN) != sampled) {
            if (manual) return pause(level, session, sampled ? "heat_open" : "heat_close", inlet);
            level.setBlockAndUpdate(inlet, valve.setValue(BlockStateProperties.OPEN, sampled));
        }
        // The air in the thermometer's own cell: the thermometer may be set to show the block in front of it.
        current = (float) WorldTemperature.getTempAtBlock(level, probe, WorldTemperature.BlockTemperatureUse.SURROUNDINGS);
        // Settle the previous dose before drawing any more steam or supplies.
        boolean lit = CampfireBlock.isLitCampfire(level.getBlockState(fire));
        if (lastDose >= 0) {
            boolean warm = lit && current >= baseline + RISE;
            progress = warm ? progress + INTERVAL : REFERENCE;
            if (progress >= DURATION) {
                stop(level, session);
                level.setBlockAndUpdate(inlet, valve.setValue(BlockStateProperties.OPEN, false));
                return "";
            }
        }
        if (pot.output.getFluidAmount() < DOSE_MB) {
            String need = manual ? "" : SteamTrial.supply(level, team, operator, boiler, burner, DOSE_MB);
            return pause(level, session, need.isEmpty() ? "heat_steam" : need, boiler);
        }
        if (!lit) {
            String need = manual ? "heat_fire" : tendFire(level, team, operator, fire);
            if (!need.isEmpty()) return pause(level, session, need, fire);
        }
        if (!sampled) {
            baseline += (current - baseline) / (1 + progress / INTERVAL);
            progress += INTERVAL;
            sampled = progress >= REFERENCE;
            if (sampled && manual) {
                fault = inlet;
                return "heat_open";
            }
            return "";
        }
        pot.output.drain(DOSE_MB, FluidAction.EXECUTE);
        pot.setChanged();
        lastDose = now;
        MinecraftGameplayFields.upsertSphere(level, key(session), 0, ThermalAnalyticField.CombineMode.ADD_DELTA,
                outlet.getX()+.5, outlet.getY()+.5, outlet.getZ()+.5, 1.25, 8);
        level.sendParticles(ParticleTypes.CLOUD, outlet.getX()+.5, outlet.getY()+.95, outlet.getZ()+.5, 3, .32,.08,.32,.01);
        return "";
    }
}
