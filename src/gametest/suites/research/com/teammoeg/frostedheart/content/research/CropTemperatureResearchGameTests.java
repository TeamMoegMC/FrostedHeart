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
import com.teammoeg.frostedresearch.knowledge.KnowledgeProjection;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.TechnologyAccessResolver;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeLivenessValidator;
import com.teammoeg.frostedresearch.knowledge.definition.LegacyReplacement;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.has;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.id;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.learn;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.observed;

/**
 * TWR 作物温度研究线（作物耐寒 → 植物耐寒谱）：用 {@code twr-crop-fixtures} 里的逐字副本验证加载与活性、观察作物必定得到
 * 想法、同种作物冷暖对照、三种植物三个群系的证据、田间作物与通配视野的解锁，以及土壤温度计的旧研究迁移声明。
 * <p>
 * The TWR crop temperature line, checked with byte-identical copies of its definitions.
 */
@GameTestHolder("frostedheart_knowledge_views")
@PrefixGameTestTemplate(false)
public final class CropTemperatureResearchGameTests {
    private static final ResourceLocation FIELD_IDEA = id("crop_cold_tolerance"), SPECTRUM_IDEA = id("plant_hardiness");
    private static final ResourceLocation FIELD = id("field_crop_tolerance"), HARDINESS = id("plant_hardiness"),
            SOIL_THERMOMETER = id("soil_thermometer_design");

    private CropTemperatureResearchGameTests() {
    }

    static KnowledgeDefinitions.Snapshot definitions() {
        return TwrKnowledgeFixtures.in("twr-crop-fixtures")
                .ideas("crop_cold_tolerance", "plant_hardiness")
                .projects("crop_cold_tolerance", "plant_hardiness")
                .results("field_crop_tolerance", "plant_hardiness", "soil_thermometer_design")
                .snapshot();
    }

    private static KnowledgeElement plant(String block, double temperature, String biome) {
        return TwrKnowledgeFixtures.observation(Observation.Type.BLOCK, block, Map.of(
                "temperature", ObservationValue.known(temperature), "biome", ObservationValue.known(biome)));
    }

    private static boolean unlocked(TeamKnowledgeData data, net.minecraft.world.level.block.Block block) {
        KnowledgeProjection projection = TechnologyAccessResolver.projectKnowledge(data);
        return KnowledgeViews.isCropTemperatureUnlocked(block, projection, false);
    }

    @GameTest(template = "phase0a_empty", batch = "kv_twr_crop_load", timeoutTicks = 40)
    public static void cropDefinitionsLoadWithoutDiagnostics(GameTestHelper helper) {
        KnowledgeDefinitions.Snapshot snapshot = definitions();
        List<String> errors = java.util.stream.Stream.concat(KnowledgeDefinitions.validate(snapshot).stream(),
                KnowledgeDefinitions.iconErrors(snapshot).stream()).toList();
        helper.assertTrue(errors.isEmpty(), "TWR crop definitions must validate: " + errors);
        List<String> warnings = KnowledgeLivenessValidator.validate(snapshot);
        helper.assertTrue(warnings.isEmpty(), "TWR crop research must be reachable: " + warnings);
        ProjectDefinition spectrum = snapshot.projects().get(SPECTRUM_IDEA);
        helper.assertTrue(spectrum.results().contains(SOIL_THERMOMETER) && spectrum.legacyReplacements().size() == 1,
                "the hardiness project grants the soil thermometer and replaces one old research");
        LegacyReplacement legacy = spectrum.legacyReplacements().get(0);
        helper.assertTrue(legacy.research().equals("soil_thermometer")
                        && SOIL_THERMOMETER.equals(legacy.effects().get("4b7f02c44a714ea8"))
                        && legacy.completionFindings().contains(HARDINESS),
                "teams that finished the old soil thermometer research keep the recipe and get the spectrum: " + legacy);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "kv_twr_crop_chain", timeoutTicks = 40)
    public static void cropResearchFromFirstCropToEveryPlant(GameTestHelper helper) {
        TwrKnowledgeFixtures.withInstalled(definitions(), () -> {
            TeamKnowledgeData data = new TeamKnowledgeData();
            KnowledgeService service = TwrKnowledgeFixtures.service(data);
            service.initialize();
            helper.assertTrue(!unlocked(data, Blocks.WHEAT) && !unlocked(data, Blocks.OAK_SAPLING),
                    "every plant's exact ranges start locked once the spectrum is declared");

            observed(service, plant("minecraft:wheat", 0, "minecraft:plains"));
            helper.assertTrue(has(service, KnowledgeKey.idea(FIELD_IDEA)), "observing a crop always gives the first idea");
            UUID field = service.startResearch(FIELD_IDEA).orElseThrow();
            service.receive(plant("minecraft:wheat", 12, "minecraft:plains"), TwrKnowledgeFixtures.SOURCE);
            service.receive(plant("minecraft:carrots", -3, "minecraft:plains"), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(field, "warm_and_cold").status() == KnowledgeService.Status.NO_MATCH,
                    "warm wheat and cold carrots are not the same crop");
            service.receive(plant("minecraft:wheat", -2, "minecraft:plains"), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(field, "warm_and_cold").succeeded(), "the same crop warm and cold is the contrast");

            helper.assertTrue(learn(service, FIELD), "field crop Finding learned");
            helper.assertTrue(unlocked(data, Blocks.WHEAT) && unlocked(data, Blocks.CARROTS) && !unlocked(data, Blocks.OAK_SAPLING),
                    "the first tier covers field crops only");
            helper.assertTrue(has(service, KnowledgeKey.idea(SPECTRUM_IDEA)), "the spectrum idea appears with the first Finding");

            UUID spectrum = service.startResearch(SPECTRUM_IDEA).orElseThrow();
            // Grass, moss and cave vines are plants too: anything with plant temperature data counts. The wheat and
            // carrots from the first stage are plains plants as well.
            service.receive(plant("minecraft:grass", -8, "minecraft:plains"), TwrKnowledgeFixtures.SOURCE);
            service.receive(plant("minecraft:moss_block", -6, "minecraft:plains"), TwrKnowledgeFixtures.SOURCE);
            service.receive(plant("minecraft:cave_vines", 9, "minecraft:lush_caves"), TwrKnowledgeFixtures.SOURCE);
            service.receive(plant("minecraft:grass_block", 2, "minecraft:dripstone_caves"), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(spectrum, "three_plants").status() == KnowledgeService.Status.NO_MATCH,
                    "plants from only two biomes are not a survey, and a grass block is ground, not a plant");
            service.receive(plant("minecraft:moss_block", 4, "minecraft:snowy_plains"), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(spectrum, "three_plants").succeeded(),
                    "three different plants from three biomes complete the survey");

            helper.assertTrue(learn(service, HARDINESS), "spectrum Finding learned");
            helper.assertTrue(unlocked(data, Blocks.OAK_SAPLING) && unlocked(data, Blocks.RED_MUSHROOM),
                    "the spectrum unlocks every plant");
            helper.succeed();
        });
    }
}
