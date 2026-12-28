/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedresearch.knowledge.observation;

import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClockSource;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;

/**
 * 完成时一次采样，后续查看不读取世界。 Samples once when observation completes.
 */
public final class ObservationSampling {
    /**
     * 气候时钟的 0 时是日出，钟表上是早上六点。
     * <p>
     * The climate clock starts its day at sunrise, which people call six in the morning.
     */
    private static final int SUNRISE_HOUR = 6;

    private ObservationSampling() {
    }

    public static Observation block(ServerPlayer player, BlockPos position) {
        BlockState state = player.level().getBlockState(position);
        Map<String, ObservationValue> values = environment(player, Vec3.atLowerCornerOf(position));
        for (Property<?> property : state.getProperties())
            values.put("block_state." + property.getName(), ObservationValue.known(propertyName(state, property)));
        ObservationContributors.contributeBlock(player, position, state, values);
        return new Observation(UUID.randomUUID(), Observation.Type.BLOCK,
                BuiltInRegistries.BLOCK.getKey(state.getBlock()), values, source(player), Optional.empty());
    }

    public static Observation entity(ServerPlayer player, Entity target) {
        Map<String, ObservationValue> values = environment(player, target.position());
        values.put("entity_instance", ObservationValue.known(target.getUUID().toString()));
        ObservationContributors.contributeEntity(player, target, values);
        return new Observation(UUID.randomUUID(), Observation.Type.ENTITY,
                BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()), values, source(player), Optional.empty());
    }

    public static Observation.Source source(ServerPlayer player) {
        return new Observation.Source("player_observation", Optional.of(player.getUUID()),
                Optional.empty(), Optional.empty(), Optional.empty());
    }

    private static <T extends Comparable<T>> String propertyName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    public static Map<String, ObservationValue> environment(ServerPlayer player, Vec3 location) {
        var world = player.serverLevel();
        BlockPos position = BlockPos.containing(location);
        Map<String, ObservationValue> values = new LinkedHashMap<>();
        values.put("dimension", ObservationValue.known(world.dimension().location().toString()));
        values.put("x", number(location.x));
        values.put("y", number(location.y));
        values.put("z", number(location.z));
        values.put("time", ObservationValue.known(world.getGameTime()));
        values.put("biome", world.getBiome(position).unwrapKey()
                .map(key -> ObservationValue.known(key.location().toString()))
                .orElseGet(() -> ObservationValue.unknown(ObservationValue.ValueType.STRING)));
        float temperature = WorldTemperature.getTempAtBlock(world, position);
        values.put("temperature", number(temperature));
        values.put("temperature_type", Float.isFinite(temperature) ? ObservationValue.known(temperatureCategory(temperature))
                : ObservationValue.unknown(ObservationValue.ValueType.STRING));
        // Calendar comes from the climate clock snapshot; dimensions without one remain explicitly unknown.
        WorldClimate climate = WorldClimate.get(world);
        if (climate != null) {
            CompoundTag time = new CompoundTag();
            time.putLong("secs", climate.getSec());
            WorldClockSource clock = new WorldClockSource();
            clock.deserialize(time);
            Calendar calendar = clock.getGameCalendar();
            values.put("year", ObservationValue.known(calendar.get(Calendar.YEAR)));
            values.put("month", ObservationValue.known(calendar.get(Calendar.MONTH) + 1));
            values.put("day", ObservationValue.known(calendar.get(Calendar.DAY_OF_MONTH)));
            values.put("hour", ObservationValue.known(calendar.get(Calendar.HOUR_OF_DAY)));
            values.put("time_period", ObservationValue.known(timePeriod((calendar.get(Calendar.HOUR_OF_DAY) + SUNRISE_HOUR) % 24)));
            values.put("climate", ObservationValue.known(climate.getClimate(new ChunkPos(position)).name().toLowerCase(Locale.ROOT)));
            putClimateEvent(values, climate, climate.forecastBandNow(new ChunkPos(position)));
        }
        return values;
    }

    /**
     * 寒潮与暖流按玩家预报栏当前格的色带判定（{@link WorldClimate#forecastBandNow}）：冷色段为 {@code cold_wave}，
     * 暖色段为 {@code warm_current}，其余为 {@code normal}。预报栏带滞后，色段会延续到气温回到常温附近，
     * 所以不用当下气温的瞬时等级。{@code climate_event_start} 是对应气候事件的开始时间（气候秒），
     * 同一场寒潮或暖流的观察读到相同值，供研究要求「来自不同事件」；平常天气或找不到来源事件时不适用。
     * <p>
     * Cold waves and warm currents follow the band the player's forecast bar shows for the current cell
     * ({@link WorldClimate#forecastBandNow}): a cold band is {@code cold_wave}, a warm band {@code warm_current}, anything
     * else {@code normal}. The bar has hysteresis, so a band lasts until the temperature is back near normal; the instant
     * level of the current temperature is not used. {@code climate_event_start} is the source event's start in climate
     * seconds, equal for every observation of one event so research can ask for different events; it does not apply in
     * normal weather or when no source event is found.
     *
     * @param band 预报栏色带等级 / forecast bar band level
     */
    public static void putClimateEvent(Map<String, ObservationValue> values, WorldClimate climate, int band) {
        values.put("climate_level", ObservationValue.known(band));
        values.put("climate_event", ObservationValue.known(climateEvent(band)));
        WorldClimate.EventSources sources = climate.eventSourcesAt(climate.getSec());
        long start = band < 0 ? sources.coldStart() : band > 0 ? sources.warmStart() : -1;
        values.put("climate_event_start", start >= 0 ? ObservationValue.known(start)
                : ObservationValue.notApplicable(ObservationValue.ValueType.NUMBER));
    }

    public static String climateEvent(int temperatureLevel) {
        return temperatureLevel < 0 ? "cold_wave" : temperatureLevel > 0 ? "warm_current" : "normal";
    }

    /**
     * A reading that is not a finite number is recorded as not collected; observations only hold finite known numbers.
     */
    private static ObservationValue number(double value) {
        return Double.isFinite(value) ? ObservationValue.known(value) : ObservationValue.unknown(ObservationValue.ValueType.NUMBER);
    }

    /**
     * Celsius thresholds used only for the descriptive context classification.
     */
    public static String temperatureCategory(double celsius) {
        return celsius < -20 ? "extreme_cold" : celsius < 0 ? "cold" : celsius < 30 ? "comfortable"
                : celsius < 45 ? "hot" : "extreme_heat";
    }

    /**
     * 把钟表上的钟点（0 为午夜）换成札记里的时段。
     * <p>
     * Names the part of the day for an hour as people read it off a clock, 0 being midnight.
     */
    public static String timePeriod(int hour) {
        return hour < 4 ? "midnight" : hour < 6 ? "predawn" : hour < 9 ? "dawn"
                : hour < 12 ? "morning" : hour < 14 ? "noon" : hour < 18 ? "afternoon" : hour < 21 ? "dusk" : "midnight";
    }
}
