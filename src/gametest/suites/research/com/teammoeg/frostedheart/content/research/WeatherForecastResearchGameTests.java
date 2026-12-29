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

package com.teammoeg.frostedheart.content.research;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedresearch.data.TeamKnowledgeData;
import com.teammoeg.frostedresearch.knowledge.IdeaAcquisitionService;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.TechnologyAccessResolver;
import com.teammoeg.frostedresearch.knowledge.definition.IdeaDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeLivenessValidator;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationSampling;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * TWR 天气预报研究链（1 天理论研究、3 天寒暖对照、5 天气候周期）：用与 TWR 数据包逐字相同的定义
 * （{@code twr-forecast-fixtures}，源自 {@code kubejs/data/the_winter_rescue/frostedresearch/knowledge}）验证加载、
 * 初始想法、老存档补发、获得雷达 Finding 后自动出现的想法、成果已掌握时项目不再可开始、寒潮/暖流证据与「不同事件」要求，
 * 以及观察采样的寒潮/暖流字段。
 * <p>
 * The TWR weather forecast research chain, checked with definitions byte-identical to the TWR datapack.
 */
@GameTestHolder("frostedheart_knowledge_views")
@PrefixGameTestTemplate(false)
public final class WeatherForecastResearchGameTests {
    private static final String NS = "the_winter_rescue";
    private static final ResourceLocation BASE_IDEA = id("weather_forecasting"), THREE_IDEA = id("short_range_forecasting"),
            FIVE_IDEA = id("medium_range_forecasting");
    private static final ResourceLocation BASE_PROJECT = BASE_IDEA, THREE_PROJECT = THREE_IDEA, FIVE_PROJECT = FIVE_IDEA;
    private static final ResourceLocation RADAR = id("radar_forecast"), THREE_DAY = id("three_day_forecast"), FIVE_DAY = id("five_day_forecast");
    private static final AcquisitionSource SCENARIO = new AcquisitionSource("scenario", Optional.empty(), 42);

    private WeatherForecastResearchGameTests() {
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(NS, path);
    }

    private static final String FIXTURES = "twr-forecast-fixtures";

    private static <T> T fixture(String path, Codec<T> codec) {
        return TwrKnowledgeFixtures.in(FIXTURES).load(path, codec);
    }

    private static KnowledgeDefinitions.Snapshot forecastDefinitions() {
        return TwrKnowledgeFixtures.in(FIXTURES)
                .ideas("weather_forecasting", "short_range_forecasting", "medium_range_forecasting")
                .projects("weather_forecasting", "short_range_forecasting", "medium_range_forecasting")
                .results("radar_forecast", "three_day_forecast", "five_day_forecast")
                .initial("weather_forecasting")
                .snapshot();
    }

    private static KnowledgeService service(KnowledgeState state) {
        return TwrKnowledgeFixtures.service(state);
    }

    private static boolean has(KnowledgeService service, KnowledgeKey key) {
        return TwrKnowledgeFixtures.has(service, key);
    }

    private static int forecastDays(TeamKnowledgeData data) {
        return KnowledgeViews.visibleForecastDays(TechnologyAccessResolver.projectKnowledge(data), false);
    }

    private static KnowledgeElement climateObservation(String event, long eventStart, long time) {
        Map<String, ObservationValue> values = new HashMap<>();
        values.put("climate_event", ObservationValue.known(event));
        values.put("climate_event_start", ObservationValue.known(eventStart));
        values.put("time", ObservationValue.known(time));
        return KnowledgeElement.observation(new Observation(UUID.randomUUID(), Observation.Type.BLOCK,
                new ResourceLocation("minecraft:snow_block"), values, Observation.Source.command(), Optional.empty()));
    }

    @GameTest(template = "phase0a_empty", batch = "kv_twr_forecast_load", timeoutTicks = 40)
    public static void twrForecastDefinitionsLoadWithoutDiagnostics(GameTestHelper helper) {
        KnowledgeDefinitions.Snapshot snapshot = forecastDefinitions();
        List<String> errors = java.util.stream.Stream.concat(KnowledgeDefinitions.validate(snapshot).stream(),
                KnowledgeDefinitions.iconErrors(snapshot).stream()).toList();
        helper.assertTrue(errors.isEmpty(), "TWR forecast definitions must validate: " + errors);
        List<String> warnings = KnowledgeLivenessValidator.validate(snapshot);
        helper.assertTrue(warnings.isEmpty(), "TWR forecast definitions must be reachable from initial knowledge: " + warnings);
        helper.assertTrue(snapshot.initialKnowledge().equals(List.of(KnowledgeKey.idea(BASE_IDEA))),
                "the base forecast idea is initial knowledge");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "kv_twr_forecast_chain", timeoutTicks = 40)
    public static void forecastResearchChainFromSpawnToFiveDays(GameTestHelper helper) {
        KnowledgeDefinitions.Snapshot previous = KnowledgeDefinitions.current();
        try {
            KnowledgeDefinitions.install(forecastDefinitions());
            TechnologyAccessResolver.invalidateAll();
            TeamKnowledgeData data = new TeamKnowledgeData();
            KnowledgeService service = service(data);
            service.initialize();

            helper.assertTrue(has(service, KnowledgeKey.idea(BASE_IDEA)), "a new team starts with the base forecast idea");
            helper.assertTrue(forecastDays(data) == 0, "before the base Finding there is no forecast, got " + forecastDays(data));
            helper.assertTrue(service.researchStartStatus(BASE_PROJECT) == KnowledgeService.Status.LEARNABLE,
                    "the theory-only base project can start right away, got " + service.researchStartStatus(BASE_PROJECT));
            helper.assertTrue(!has(service, KnowledgeKey.idea(THREE_IDEA)) && !has(service, KnowledgeKey.idea(FIVE_IDEA)),
                    "longer forecasts stay hidden before the base Finding");

            // The story (or the base project) teaches the radar Finding: both follow-up ideas appear at once, no linking.
            helper.assertTrue(service.learn(KnowledgeElement.result(RADAR), SCENARIO, KnowledgeService.Grant.COMMAND).succeeded(),
                    "the base Finding is learned");
            helper.assertTrue(has(service, KnowledgeKey.idea(THREE_IDEA)) && has(service, KnowledgeKey.idea(FIVE_IDEA)),
                    "learning the base Finding must reveal the three- and five-day ideas");
            helper.assertTrue(forecastDays(data) == 1, "the base Finding gives one day, got " + forecastDays(data));
            helper.assertTrue(service.researchStartStatus(BASE_PROJECT) == KnowledgeService.Status.ALREADY_OWNED,
                    "with its Finding already known the base project is no longer startable, got " + service.researchStartStatus(BASE_PROJECT));

            // Three days: one cold-wave and one warm-current observation.
            UUID three = service.startResearch(THREE_PROJECT).orElseThrow();
            helper.assertTrue(service.receive(climateObservation("cold_wave", 1000, 100), SCENARIO).succeeded()
                            && service.receive(climateObservation("normal", 0, 150), SCENARIO).succeeded(),
                    "observations reach the inbox");
            helper.assertTrue(service.submitEvidence(three, "cold_and_warm").status() == KnowledgeService.Status.NO_MATCH,
                    "a cold wave alone is not enough for three days");
            helper.assertTrue(service.receive(climateObservation("warm_current", 2000, 200), SCENARIO).succeeded(), "warm observation received");
            helper.assertTrue(service.submitEvidence(three, "cold_and_warm").succeeded(), "cold wave plus warm current satisfies three days");
            helper.assertTrue(service.submitEvidence(three, "cold_and_warm").status() == KnowledgeService.Status.ALREADY_OWNED,
                    "the evidence requirement is met");
            helper.assertTrue(service.finishResearch(three).stream().allMatch(KnowledgeService.OperationResult::succeeded),
                    "the three-day research finishes through the player path");
            helper.assertTrue(forecastDays(data) == 3, "the three-day Finding gives three days, got " + forecastDays(data));

            // Five days: three different cold waves and three different warm currents. The cold wave (start 1000) and
            // warm current (start 2000) recorded for three days stay in the inbox and count once each.
            UUID five = service.startResearch(FIVE_PROJECT).orElseThrow();
            service.receive(climateObservation("warm_current", 5000, 300), SCENARIO);
            service.receive(climateObservation("warm_current", 6000, 301), SCENARIO);
            service.receive(climateObservation("cold_wave", 9000, 400), SCENARIO);
            service.receive(climateObservation("cold_wave", 9000, 401), SCENARIO);
            helper.assertTrue(service.submitEvidence(five, "climate_cycles").status() == KnowledgeService.Status.NO_MATCH,
                    "two observations of one cold wave count once, leaving only two different cold waves");
            helper.assertTrue(service.finishResearch(five).stream().anyMatch(r -> r.status() == KnowledgeService.Status.REQUIREMENTS_UNMET),
                    "the five-day research cannot finish with two cold waves");
            service.receive(climateObservation("cold_wave", 12000, 500), SCENARIO);
            helper.assertTrue(service.submitEvidence(five, "climate_cycles").succeeded(),
                    "three different cold waves and three different warm currents satisfy five days");
            helper.assertTrue(service.finishResearch(five).stream().allMatch(KnowledgeService.OperationResult::succeeded),
                    "the five-day research finishes through the player path");
            helper.assertTrue(forecastDays(data) == 5, "the five-day Finding gives five days, got " + forecastDays(data));
            helper.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
            TechnologyAccessResolver.invalidateAll();
        }
    }

    @GameTest(template = "phase0a_empty", batch = "kv_twr_forecast_old_save", timeoutTicks = 40)
    public static void oldSavesReceiveBaseIdeaAndFollowUpsWithoutLinking(GameTestHelper helper) {
        KnowledgeDefinitions.Snapshot previous = KnowledgeDefinitions.current();
        try {
            KnowledgeDefinitions.install(forecastDefinitions());
            // A save initialized before the forecast research existed: no initial grant happens any more.
            KnowledgeState old = new KnowledgeState();
            old.initialize();
            KnowledgeService service = service(old);
            service.initialize();
            helper.assertTrue(!has(service, KnowledgeKey.idea(BASE_IDEA)), "initial knowledge is only granted to new teams");
            KnowledgeElement observation = climateObservation("normal", 0, 10);
            IdeaAcquisitionService.fire(service, List.of(new IdeaAcquisitionService.Signal(IdeaAcquisitionService.OBSERVATION_COMPLETED,
                    observation)), () -> 0.99);
            helper.assertTrue(has(service, KnowledgeKey.idea(BASE_IDEA)), "the next observation hands an old save the base idea");
            helper.assertTrue(!has(service, KnowledgeKey.idea(THREE_IDEA)), "follow-ups still need the base Finding");

            // A team that got the Finding before these ideas existed picks them up on its next observation.
            KnowledgeState withFinding = new KnowledgeState();
            withFinding.initialize();
            KnowledgeService earlier = service(withFinding);
            KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, Map.of(), Map.of(RADAR,
                    fixture("results/" + RADAR.getPath(), ResultDefinition.CODEC)), Map.of(), Map.of(), Map.of(), List.of()));
            helper.assertTrue(earlier.learn(KnowledgeElement.result(RADAR), SCENARIO, KnowledgeService.Grant.COMMAND).succeeded(),
                    "Finding learned under the older definitions");
            KnowledgeDefinitions.install(forecastDefinitions());
            IdeaAcquisitionService.fire(earlier, List.of(new IdeaAcquisitionService.Signal(IdeaAcquisitionService.OBSERVATION_COMPLETED,
                    observation)), () -> 0.99);
            helper.assertTrue(has(earlier, KnowledgeKey.idea(THREE_IDEA)) && has(earlier, KnowledgeKey.idea(FIVE_IDEA)),
                    "teams that already know the base Finding get the follow-up ideas on their next observation");
            helper.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    @GameTest(template = "phase0a_empty", batch = "kv_twr_forecast_sampling", timeoutTicks = 40)
    public static void observationsRecordColdWavesAndWarmCurrents(GameTestHelper helper) {
        helper.assertTrue(ObservationSampling.climateEvent(-3).equals("cold_wave")
                        && ObservationSampling.climateEvent(-1).equals("cold_wave")
                        && ObservationSampling.climateEvent(0).equals("normal")
                        && ObservationSampling.climateEvent(1).equals("warm_current"),
                "cold waves are the forecast bar's cold bands and warm currents its warm band");
        WorldClimate climate = WorldClimate.get(helper.getLevel());
        helper.assertTrue(climate != null, "the test level has a climate");
        Map<String, ObservationValue> normal = new HashMap<>();
        ObservationSampling.putClimateEvent(normal, 0, -1);
        helper.assertTrue(normal.get("climate_event").equals(ObservationValue.known("normal"))
                        && normal.get("climate_level").equals(ObservationValue.known(0))
                        && normal.get("climate_event_start").equals(ObservationValue.notApplicable(ObservationValue.ValueType.NUMBER)),
                "normal weather has no event identity: " + normal);
        Map<String, ObservationValue> cold = new HashMap<>();
        ObservationSampling.putClimateEvent(cold, -2, 4200);
        helper.assertTrue(cold.get("climate_event").equals(ObservationValue.known("cold_wave"))
                        && cold.get("climate_level").equals(ObservationValue.known(-2))
                        && cold.get("climate_event_start").equals(ObservationValue.known(4200L)),
                "a cold band is a cold wave: " + cold);
        Map<String, ObservationValue> warm = new HashMap<>();
        ObservationSampling.putClimateEvent(warm, 1, 6000);
        helper.assertTrue(warm.get("climate_event").equals(ObservationValue.known("warm_current")),
                "a warm band is a warm current, whatever the temperature reads: " + warm);
        // A real sample reads the band the forecast bar shows for that chunk.
        BlockPos here = helper.absolutePos(new BlockPos(1, 1, 1));
        Map<String, ObservationValue> sampled = ObservationSampling.environment(
                net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(helper.getLevel()), net.minecraft.world.phys.Vec3.atLowerCornerOf(here));
        var chunk = new net.minecraft.world.level.ChunkPos(here);
        int band = climate.forecastBandNow(chunk);
        long start = climate.forecastBandStart(chunk);
        helper.assertTrue(sampled.get("climate_level").equals(ObservationValue.known(band))
                        && sampled.get("climate_event").equals(ObservationValue.known(ObservationSampling.climateEvent(band))),
                "a sampled observation follows the forecast bar band " + band + ": " + sampled);
        helper.assertTrue(band == 0 ? start < 0 : start >= 0 && start <= climate.getSec(),
                "only a cold or warm band has a start, and it lies behind us: band " + band + " since " + start);
        helper.succeed();
    }
}
