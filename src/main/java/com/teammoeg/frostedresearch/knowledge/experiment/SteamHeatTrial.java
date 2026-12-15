package com.teammoeg.frostedresearch.knowledge.experiment;

import com.simibubi.create.content.fluids.pipes.FluidPipeBlock;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.content.climate.block.campfire.CampfireGameplay;
import com.teammoeg.frostedheart.util.mixin.ICampfireExtra;
import net.minecraftforge.common.ForgeHooks;
import net.minecraft.world.item.crafting.RecipeType;
import com.teammoeg.frostedheart.content.climate.block.sensor.TemperatureSensorBlockEntity;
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
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.Locale;
import java.util.function.Function;

/**
 * A closed-valve reference followed by ten consecutive one-second warm readings.
 * Each dose leaves the real boiler and condenses at the end of the straight trial line.
 * Only the reference survives unloading. The air field belongs to the live session.
 */
public final class SteamHeatTrial {
    public static final ResourceLocation ID = new ResourceLocation("frostedresearch:steam_heat");
    private static final int REFERENCE = 100;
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
    }

    String label() {
        return sampled ? String.format(Locale.ROOT, "%.1f → %.1f °C", baseline, current) : "ΔT ≥ 5 °C";
    }

    private ThermalFieldKey key(ExperimentRun run) { return ThermalFieldKey.of(ID, run.session, 0); }

    /** Stop heating on a break in the supply, an operator absence or cancellation. */
    void stop(ServerLevel level, ExperimentRun run) {
        if (lastDose >= 0) MinecraftGameplayFields.remove(level, key(run));
        lastDose = -1;
        if (run.progress < run.duration) run.progress = sampled ? REFERENCE : 0;
    }

    private String pause(ServerLevel level, ExperimentRun run, String reason) {
        stop(level, run);
        return reason;
    }

    /** Use the pack campfire's fuel budget. A placed, uncharged fire would go out on its first tick. */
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
        if (!state.getValue(CampfireBlock.LIT)) level.setBlockAndUpdate(fire, state.setValue(CampfireBlock.LIT, true));
        return "";
    }

    String advance(ServerLevel level, TeamDataHolder team, ExperimentRun run, boolean manual,
                   RigStep step, Function<String, BlockPos> at) {
        long now = level.getGameTime();
        if (lastCheck == now) return run.reason;
        for (String role : step.positions())
            if (!level.isPositionEntityTicking(at.apply(role))) return pause(level, run, "rig_delivery");
        if (lastCheck < 0 || now - lastCheck > INTERVAL) stop(level, run);
        if (lastCheck >= 0 && now - lastCheck < INTERVAL) return "";
        lastCheck = now;
        BlockPos boiler = at.apply("boiler"), burner = at.apply("burner"), inlet = at.apply("inlet");
        BlockPos outlet = at.apply("outlet"), fire = at.apply("fire"), probe = at.apply("sensor");
        Direction axis = Direction.fromDelta(inlet.getX()-boiler.getX(), 0, inlet.getZ()-boiler.getZ());
        if (axis == null || !boiler.relative(axis).equals(inlet) || !inlet.relative(axis, 5).equals(outlet)
                || !probe.equals(outlet.above()) || !fire.equals(inlet.below()) || !burner.equals(boiler.below())
                || !(level.getBlockEntity(boiler) instanceof BoilerTileEntity pot)
                || !(level.getBlockEntity(probe) instanceof TemperatureSensorBlockEntity sensor))
            return pause(level, run, "rig_obstructed");
        for (int i = 1; i <= 4; i++) {
            var p = inlet.relative(axis,i);
            var pipe = level.getBlockState(p);
            if (!p.equals(at.apply("pipe"+i)) || !(pipe.getBlock() instanceof FluidPipeBlock)
                    || !FluidPipeBlock.isOpenAt(pipe,axis) || !FluidPipeBlock.isOpenAt(pipe,axis.getOpposite()))
                return pause(level, run, "heat_line");
        }
        if (!manual) {
            // A full boiler shuts its burner off. Use the stored steam before requesting fresh fuel.
            String supply = pot.output.getFluidAmount() >= DOSE_MB ? "" : SteamTrial.supply(level, team, run, boiler, burner, DOSE_MB);
            if (!supply.isEmpty()) return pause(level, run, supply);
            supply = tendFire(level, team, run, fire);
            if (!supply.isEmpty()) return pause(level, run, supply);
        }
        if (!CampfireBlock.isLitCampfire(level.getBlockState(fire))) return pause(level, run, "heat_fire");
        var valve = level.getBlockState(inlet);
        if (!(valve.getBlock() instanceof TrialExchangerBlock) || !(level.getBlockState(outlet).getBlock() instanceof TrialExchangerBlock))
            return pause(level, run, "rig_obstructed");
        if (valve.getValue(BlockStateProperties.OPEN) != sampled) {
            if (manual) return pause(level, run, sampled ? "heat_open" : "heat_close");
            level.setBlockAndUpdate(inlet, valve.setValue(BlockStateProperties.OPEN, sampled));
        }
        if (sensor.sampledAt() < 0 || now - sensor.sampledAt() > INTERVAL
                || pot.output.drain(DOSE_MB, FluidAction.SIMULATE).getAmount() < DOSE_MB)
            return pause(level, run, "heat_steam");
        current = sensor.getTemperature();
        if (!sampled) {
            if (run.progress == 0) baseline = current;
            baseline += (current - baseline) / (1 + run.progress / INTERVAL);
            run.progress += INTERVAL;
            sampled = run.progress >= REFERENCE;
            return sampled && manual ? "heat_open" : "";
        }
        // Count only a reading made after the previous hot dose, never a preheated sensor alone.
        if (lastDose >= 0 && now - lastDose == INTERVAL && sensor.sampledAt() >= lastDose && current >= baseline + RISE)
            run.progress += INTERVAL;
        else run.progress = REFERENCE;
        if (run.progress >= run.duration) {
            stop(level, run);
            level.setBlockAndUpdate(inlet, valve.setValue(BlockStateProperties.OPEN, false));
            return "";
        }
        pot.output.drain(DOSE_MB, FluidAction.EXECUTE);
        pot.setChanged();
        lastDose = now;
        MinecraftGameplayFields.upsertSphere(level, key(run), 0, ThermalAnalyticField.CombineMode.ADD_DELTA,
                outlet.getX()+.5, outlet.getY()+.5, outlet.getZ()+.5, 1.25, 8);
        level.sendParticles(ParticleTypes.CLOUD, outlet.getX()+.5, outlet.getY()+.95, outlet.getZ()+.5, 3, .32,.08,.32,.01);
        return "";
    }
}
