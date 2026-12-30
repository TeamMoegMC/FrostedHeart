/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.block.sensor;

import com.teammoeg.chorda.block.entity.CTickableBlockEntity;
import com.teammoeg.chorda.block.entity.CBlockEntity;
import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Shared threshold and redstone controller for thermometers, directional sensors and forecasters. */
public class TemperatureSensorBlockEntity extends CBlockEntity implements MenuProvider, CTickableBlockEntity {
    private float targetTemperature;
    private boolean inverted;
    private boolean measureBlock;

    /** Only the six-way temperature sensor has a switchable probe. */
    public boolean canSelectSource() { return getBlockState().is(FHBlocks.DIRECTIONAL_TEMPERATURE_SENSOR.get()); }

    public boolean measuresBlock() { return measureBlock; }

    /** Immediately recompute the output when the sample source changes. */
    public void toggleSource() {
        if (!canSelectSource()) return;
        measureBlock = !measureBlock;
        setChanged();
        refresh();
    }
    private int startHour;
    private int endHour = 48;

    public boolean isForecast() { return getBlockState().is(FHBlocks.WEATHER_FORECASTER.get()); }
    public int getStartHour() { return startHour; }
    public int getEndHour() { return endHour; }

    /** Both bounds are inclusive offsets from the current climate hour. */
    public void setWindow(int start, int end) {
        if (!isForecast() || start < 0 || start > end || end > 48) return;
        startHour = start;
        endHour = end;
        setChanged();
        refresh();
    }

    private float forecast() {
        WorldClimate climate = WorldClimate.get(level);
        if (climate == null) return Float.NaN;
        float result = climate.getFutureTemp(startHour);
        for (int hour = startHour + 1; hour <= endHour; hour++) {
            float sample = climate.getFutureTemp(hour);
            result = inverted ? Math.min(result, sample) : Math.max(result, sample);
        }
        return result;
    }

    private float temperature;
    private int ticks;
    public TemperatureSensorBlockEntity(BlockPos pos, BlockState state) {
        super(FHBlockEntityTypes.TEMPERATURE_SENSOR.get(), pos, state);
    }
    public float getTargetTemperature() { return targetTemperature; }
    public float getTemperature() { return temperature; }
    public boolean isInverted() { return inverted; }
    public boolean isPowered() { return getBlockState().getValue(BlockStateProperties.POWERED); }
    public void configure(float target, boolean invert) {
        if (!Float.isFinite(target)) return;
        targetTemperature = target;
        inverted = invert;
        setChanged();
        refresh();
    }
    @Override public void tick() {
        if (level != null && !level.isClientSide && ticks++ % 20 == 0) refresh();
    }
    private void refresh() {
        if (level == null || level.isClientSide) return;
        temperature = isForecast() ? forecast() : measureBlock
                ? WorldTemperature.getTempAtBlock(level, worldPosition.relative(getBlockState().getValue(BlockStateProperties.FACING)))
                : (float) WorldTemperature.getTempAtBlock(level, worldPosition, WorldTemperature.BlockTemperatureUse.SURROUNDINGS);
        boolean powered = inverted ? temperature < targetTemperature : isForecast() ? temperature > targetTemperature : temperature >= targetTemperature;
        if (powered != isPowered()) {
            level.setBlock(worldPosition, getBlockState().setValue(BlockStateProperties.POWERED, powered), 3);
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
            for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values())
                level.updateNeighborsAt(worldPosition.relative(side), getBlockState().getBlock());
        }
    }
    @Override public void writeCustomNBT(CompoundTag tag, boolean descPacket) {
        if (isForecast()) {
            tag.putInt("StartHour", startHour);
            tag.putInt("EndHour", endHour);
        }
        tag.putFloat("TargetTemperature", targetTemperature);
        if (canSelectSource()) tag.putBoolean("MeasureBlock", measureBlock);
        tag.putBoolean("Inverted", inverted);
    }
    @Override public void readCustomNBT(CompoundTag tag, boolean descPacket) {
        float target = tag.getFloat("TargetTemperature");
        targetTemperature = Float.isFinite(target) ? target : 0;
        measureBlock = canSelectSource() && tag.getBoolean("MeasureBlock");
        inverted = tag.getBoolean("Inverted");
        startHour = Math.max(0, Math.min(48, tag.getInt("StartHour")));
        endHour = tag.contains("EndHour") ? Math.max(startHour, Math.min(48, tag.getInt("EndHour"))) : 48;
        ticks = 0;
    }
    @Override public Component getDisplayName() { return getBlockState().getBlock().getName(); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new TemperatureSensorMenu(id, inventory, this);
    }
}
