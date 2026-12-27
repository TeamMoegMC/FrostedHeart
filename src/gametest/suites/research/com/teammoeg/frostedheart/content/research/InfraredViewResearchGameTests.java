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

import com.teammoeg.frostedresearch.data.TeamKnowledgeData;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.TechnologyAccessResolver;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeLivenessValidator;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.has;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.id;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.learn;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.observed;

/**
 * TWR 红外半径研究线（热源测绘 → 暖区勘测 → 热工诊断）：用 {@code twr-infrared-fixtures} 里的逐字副本验证加载与活性、
 * 观察高温方块必定得到想法、温度梯度与距离、能量塔与住宅的观察字段要求，以及 8 → 16 → 32 → 64 格的半径。
 * 一级塔成形权限与机械泵设计来自其他研究，副本只带它们的成果定义，并在活性检查里视为可达。
 * <p>
 * The TWR infrared radius line, checked with byte-identical copies of its definitions.
 */
@GameTestHolder("frostedheart_knowledge_views")
@PrefixGameTestTemplate(false)
public final class InfraredViewResearchGameTests {
    private static final ResourceLocation MAPPING = id("heat_mapping"), SURVEY = id("heat_field_survey"), DIAGNOSTICS = id("thermal_diagnostics");
    private static final ResourceLocation TOWER = id("generator_t1_construction"), PUMP = id("mechanical_pump_design");

    private InfraredViewResearchGameTests() {
    }

    static TwrKnowledgeFixtures fixtures() {
        return TwrKnowledgeFixtures.in("twr-infrared-fixtures")
                .ideas("heat_mapping", "heat_field_survey", "thermal_diagnostics")
                .projects("heat_mapping", "heat_field_survey", "thermal_diagnostics")
                .results("heat_mapping", "heat_field_survey", "thermal_diagnostics", "generator_t1_construction", "mechanical_pump_design")
                .assumeKnown(KnowledgeKey.result(TOWER), KnowledgeKey.result(PUMP));
    }

    private static KnowledgeElement block(String object, double x, Map<String, ObservationValue> fields) {
        Map<String, ObservationValue> values = new HashMap<>(fields);
        values.put("dimension", ObservationValue.known("minecraft:overworld"));
        values.put("x", ObservationValue.known(x));
        values.put("y", ObservationValue.known(64));
        values.put("z", ObservationValue.known(0));
        return TwrKnowledgeFixtures.observation(Observation.Type.BLOCK, object, values);
    }

    private static KnowledgeElement reading(double x, double temperature) {
        return block("minecraft:snow_block", x, Map.of("temperature", ObservationValue.known(temperature)));
    }

    private static KnowledgeElement tower(double x, String state) {
        return block("frostedheart:generator_t1", x, Map.of(
                "context.multiblock", ObservationValue.known("frostedheart:multiblocks/generator"),
                "context.generator", ObservationValue.known(state),
                "context.multiblock_owner", ObservationValue.known("own")));
    }

    private static KnowledgeElement heatedHouse(double x) {
        return block("frostedheart:house", x, Map.of(
                "context.town_building", ObservationValue.known("house"),
                "block_state.lit", ObservationValue.known("true"),
                "field.town_temperature", ObservationValue.known(12)));
    }

    private static int radius(TeamKnowledgeData data) {
        return KnowledgeViews.infraredScanRadius(TechnologyAccessResolver.projectKnowledge(data), false, 8, 16, 32, 64);
    }

    @GameTest(template = "phase0a_empty", batch = "kv_twr_infrared_load", timeoutTicks = 40)
    public static void infraredDefinitionsLoadWithoutDiagnostics(GameTestHelper helper) {
        TwrKnowledgeFixtures fixtures = fixtures();
        List<String> errors = java.util.stream.Stream.concat(KnowledgeDefinitions.validate(fixtures.snapshot()).stream(),
                KnowledgeDefinitions.iconErrors(fixtures.snapshot()).stream()).toList();
        helper.assertTrue(errors.isEmpty(), "TWR infrared definitions must validate: " + errors);
        List<String> warnings = KnowledgeLivenessValidator.validate(fixtures.livenessSnapshot());
        helper.assertTrue(warnings.isEmpty(), "TWR infrared research must be reachable: " + warnings);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "kv_twr_infrared_chain", timeoutTicks = 40)
    public static void infraredResearchFromCampfireToTownNetwork(GameTestHelper helper) {
        TwrKnowledgeFixtures.withInstalled(fixtures().snapshot(), () -> {
            TeamKnowledgeData data = new TeamKnowledgeData();
            KnowledgeService service = TwrKnowledgeFixtures.service(data);
            service.initialize();
            helper.assertTrue(radius(data) == 8, "the managed infrared view starts at 8 blocks, got " + radius(data));

            observed(service, reading(0, 30));
            helper.assertTrue(has(service, KnowledgeKey.idea(MAPPING)), "observing a hot block always gives the first idea");
            UUID mapping = service.startResearch(MAPPING).orElseThrow();
            service.receive(reading(0, 30), TwrKnowledgeFixtures.SOURCE);
            service.receive(reading(40, -20), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(mapping, "hot_and_cold").status() == KnowledgeService.Status.NO_MATCH,
                    "a cold spot 40 blocks away does not show the gradient");
            service.receive(reading(0, -12), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(mapping, "hot_and_cold").status() == KnowledgeService.Status.NO_MATCH,
                    "the heat source read before it was lit is not a second, cold place");
            service.receive(reading(10, -12), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(mapping, "hot_and_cold").succeeded(), "a cold spot within 16 blocks does");
            helper.assertTrue(learn(service, MAPPING) && radius(data) == 16, "the first Finding gives 16 blocks, got " + radius(data));

            helper.assertTrue(!has(service, KnowledgeKey.idea(SURVEY)), "the warm-zone survey needs a formed heat tower");
            helper.assertTrue(learn(service, TOWER) && has(service, KnowledgeKey.idea(SURVEY)),
                    "learning the tower construction reveals the warm-zone survey");
            // The towers stand far from the readings above, which can only serve as the cold outside point.
            UUID survey = service.startResearch(SURVEY).orElseThrow();
            service.receive(tower(1000, "idle"), TwrKnowledgeFixtures.SOURCE);
            service.receive(reading(1002, 6), TwrKnowledgeFixtures.SOURCE);
            service.receive(reading(1010, 3), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(survey, "tower_zone").status() == KnowledgeService.Status.NO_MATCH,
                    "a cold tower does not count");
            service.receive(tower(2000, "burning"), TwrKnowledgeFixtures.SOURCE);
            service.receive(reading(2003, 1), TwrKnowledgeFixtures.SOURCE);
            service.receive(reading(2010, 3), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(survey, "tower_zone").status() == KnowledgeService.Status.NO_MATCH,
                    "readings that do not fall away from the tower are no boundary");
            service.receive(reading(2002, 6), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(survey, "tower_zone").succeeded(),
                    "readings falling from your burning tower to the cold outside map the zone");
            helper.assertTrue(learn(service, SURVEY) && radius(data) == 32, "the second Finding gives 32 blocks, got " + radius(data));

            helper.assertTrue(!has(service, KnowledgeKey.idea(DIAGNOSTICS)), "the survey alone cannot reveal diagnostics");
            helper.assertTrue(learn(service, PUMP) && has(service, KnowledgeKey.idea(DIAGNOSTICS)),
                    "pump design reveals the diagnostics idea");
            UUID diagnostics = service.startResearch(DIAGNOSTICS).orElseThrow();
            service.receive(heatedHouse(0), TwrKnowledgeFixtures.SOURCE);
            service.receive(heatedHouse(30), TwrKnowledgeFixtures.SOURCE);
            service.receive(reading(80, -30), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(diagnostics, "town_heat").status() == KnowledgeService.Status.NO_MATCH,
                    "two heated houses 30 blocks apart are too close");
            service.receive(heatedHouse(60), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(diagnostics, "town_heat").succeeded(),
                    "two heated houses 60 blocks apart and the bitter cold outside survey the town");
            helper.assertTrue(learn(service, DIAGNOSTICS) && radius(data) == 64, "the third Finding gives 64 blocks, got " + radius(data));
            helper.succeed();
        });
    }
}
