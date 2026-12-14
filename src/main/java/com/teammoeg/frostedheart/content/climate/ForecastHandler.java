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

package com.teammoeg.frostedheart.content.climate;

import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.content.health.dailykitchen.DailyKitchen;
import com.teammoeg.frostedheart.content.health.dailykitchen.WantedFoodCapability;
import com.teammoeg.frostedheart.content.research.KnowledgeViews;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedheart.util.Lang;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.TickEvent;

/**
 * 天气预报的聊天播报：暴风雪预警、早间与晚间预报。所有播报都只看玩家已解锁的预报范围
 * （{@link KnowledgeViews#forecastDays}，每天 24 小时），尚未掌握基础预报时一律不发。
 * <p>
 * Chat weather broadcasts: blizzard warnings plus the morning and evening reports. Every broadcast stays within the
 * player's unlocked forecast horizon ({@link KnowledgeViews#forecastDays}, 24 hours per day); nothing is sent before
 * the base forecast is known.
 */
public class ForecastHandler {
    /** Day time of the morning report, about 06:00. */
    static final int MORNING_REPORT_TIME = 40;
    /** Day time of the evening report, about 18:30. */
    static final int EVENING_REPORT_TIME = 12542;
    /** Both daily reports read temperatures up to this many hours ahead. */
    public static final int REPORT_SPAN_HOURS = 24;
    /** From the morning report, today runs until midnight. */
    public static final int TODAY_END_HOURS = 18;
    /** From the evening report, tomorrow runs from about midnight to the next midnight. */
    public static final int TOMORROW_START_HOURS = 6, TOMORROW_END_HOURS = 29;

    public static void sendForecastMessages(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer serverPlayer) {
            boolean configAllows = FHConfig.SERVER.WEATHER_FORECAST.enablesTemperatureForecast.get();
            boolean forceEnables = FHConfig.SERVER.WEATHER_FORECAST.forceEnableTemperatureForecast.get();
            if (forceEnables || configAllows) sendForecasts(serverPlayer);

            // This is daily kitchen thing, not forecast message.
            // 按"世界日变化 + 当天未生成"触发（而非 ==41 精确时刻），玩家上线/睡醒/错过 41 都能当天补生成。
            // Trigger on "world day changed and not yet generated today" (instead of the exact ==41 tick),
            // so players who join late, wake up after skipping the night, or miss the 41 tick still get
            // today's wanted foods.
            WantedFoodCapability cap = FHCapabilities.WANTED_FOOD.getCapability(serverPlayer).orElse(null);
            long today = serverPlayer.level().getDayTime() / 24000L;
            if (cap != null && today != cap.getLastGeneratedDay() && DailyKitchen.builtinEnabled()) {
                DailyKitchen.generateWantedFood(serverPlayer);
                cap.setLastGeneratedDay((int) today);
            }
        }
    }

    private static void sendForecasts(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        long dayTime = level.getDayTime() % 24000;
        boolean morning = dayTime == MORNING_REPORT_TIME, evening = dayTime == EVENING_REPORT_TIME;
        boolean thisHourB = WorldClimate.isBlizzard(level);
        boolean nextHourB = WorldClimate.isFutureBlizzard(level, 1);
        if (thisHourB == nextHourB && !morning && !evening) return;
        // Resolved only when something would be said: 0 hours until the base forecast Finding is known.
        int horizon = forecastHours(KnowledgeViews.forecastDays(player));
        if (horizon <= 0) return;
        if (!thisHourB && nextHourB)
            player.displayClientMessage(Lang.translateMessage("forecast.blizzard_warning")
                    .withStyle(ChatFormatting.DARK_RED).withStyle(ChatFormatting.BOLD), true);
        else if (thisHourB && !nextHourB)
            player.displayClientMessage(Lang.translateMessage("forecast.blizzard_retreating")
                    .withStyle(ChatFormatting.GREEN).withStyle(ChatFormatting.BOLD), true);
        // Every unlocked tier covers at least a day, so both reports fit; only the tomorrow outlook grows with the tier.
        if (horizon < REPORT_SPAN_HOURS) return;
        if (morning) morningReport(player, level, horizon);
        if (evening) eveningReport(player, level, horizon);
    }

    /** Lookahead hours that a number of forecast days allows. */
    public static int forecastHours(int days) {
        return Math.max(0, days) * KnowledgeViews.HOURS_PER_FORECAST_DAY;
    }

    /** Last hour ahead (inclusive) that the evening "tomorrow" outlook may read within the horizon. */
    public static int tomorrowOutlookEnd(int horizonHours) {
        return Math.min(TOMORROW_END_HOURS, horizonHours);
    }

    private static void morningReport(ServerPlayer player, ServerLevel level, int horizon) {
        // About 06:00: noon, evening, midnight and tomorrow morning are 6, 12, 18 and 24 hours ahead.
        float now = round(WorldTemperature.climate(level, player.blockPosition()));
        TemperatureDisplayHelper.sendTemperatureStatus(player, "forecast.morning", false, now - 10,
                future(level, 6) - 10, future(level, 12) - 10, future(level, 18) - 10, future(level, 24) - 10);
        weatherLine(player, level, 0, Math.min(TODAY_END_HOURS, horizon), "today");
    }

    private static void eveningReport(ServerPlayer player, ServerLevel level, int horizon) {
        // About 18:30: midnight, tomorrow morning, noon and evening are 6, 12, 18 and 24 hours ahead.
        float now = round(WorldTemperature.climate(level, player.blockPosition()));
        TemperatureDisplayHelper.sendTemperatureStatus(player, "forecast.night", false, now - 10,
                future(level, 6) - 10, future(level, 12) - 10, future(level, 18) - 10, future(level, 24) - 10);
        weatherLine(player, level, TOMORROW_START_HOURS, tomorrowOutlookEnd(horizon), "tomorrow");
    }

    /** Says blizzard, snow or clear for the hours {@code from..to} ahead, inclusive; hour 0 is the current weather. */
    private static void weatherLine(ServerPlayer player, ServerLevel level, int from, int to, String when) {
        ChunkPos chunk = new ChunkPos(player.blockPosition());
        boolean blizzard = false, snow = false;
        for (int h = from; h <= to && !blizzard; h++) {
            blizzard = h == 0 ? WorldClimate.isBlizzard(level) : WorldClimate.isFutureBlizzard(level, h);
            if (!snow) snow = h == 0 ? WorldClimate.isSnowing(level, chunk) : WorldClimate.isFutureSnow(level, h);
        }
        String kind = blizzard ? "blizzard" : snow ? "snow" : "clear";
        player.displayClientMessage(Lang.translateMessage("forecast." + kind + "_" + when), false);
    }

    private static float future(ServerLevel level, int hours) {
        return round(WorldClimate.getFutureTemp(level, hours));
    }

    private static float round(float celsius) {
        return Math.round(celsius * 10) / 10.0F;
    }
}
