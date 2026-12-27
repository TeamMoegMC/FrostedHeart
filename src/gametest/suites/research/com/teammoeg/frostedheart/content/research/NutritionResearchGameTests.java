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
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.has;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.id;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.learn;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.observed;

/**
 * TWR 食物营养研究（寒冬膳食）：用 {@code twr-nutrition-fixtures} 里的逐字副本验证加载与活性、观察本队营养不良的住宅必定
 * 得到想法、三类食材联络、四类食材加炖汤的证据、必需的「居民试吃」协作，以及营养视野的解锁。
 * <p>
 * The TWR food nutrition research, checked with byte-identical copies of its definitions.
 */
@GameTestHolder("frostedheart_knowledge_views")
@PrefixGameTestTemplate(false)
public final class NutritionResearchGameTests {
    private static final ResourceLocation IDEA = id("winter_nutrition"), FINDING = id("winter_nutrition"), LINK = id("winter_nutrition");

    private NutritionResearchGameTests() {
    }

    static KnowledgeDefinitions.Snapshot definitions() {
        return TwrKnowledgeFixtures.in("twr-nutrition-fixtures")
                .ideas("winter_nutrition").projects("winter_nutrition").results("winter_nutrition").links("winter_nutrition")
                .snapshot();
    }

    private static KnowledgeElement house(String owner, int malnourished) {
        return TwrKnowledgeFixtures.observation(Observation.Type.BLOCK, "frostedheart:house", Map.of(
                "context.town_owner", ObservationValue.known(owner), "field.town_malnourished", ObservationValue.known(malnourished)));
    }

    private static KnowledgeElement food(String item) {
        return TwrKnowledgeFixtures.observation(Observation.Type.ITEM, item, Map.of());
    }

    @GameTest(template = "phase0a_empty", batch = "kv_twr_nutrition_load", timeoutTicks = 40)
    public static void nutritionDefinitionsLoadAndTasteTestIsRequired(GameTestHelper helper) {
        KnowledgeDefinitions.Snapshot snapshot = definitions();
        List<String> errors = java.util.stream.Stream.concat(KnowledgeDefinitions.validate(snapshot).stream(),
                KnowledgeDefinitions.iconErrors(snapshot).stream()).toList();
        helper.assertTrue(errors.isEmpty(), "TWR nutrition definitions must validate: " + errors);
        List<String> warnings = KnowledgeLivenessValidator.validate(snapshot);
        helper.assertTrue(warnings.isEmpty(), "TWR nutrition research must be reachable: " + warnings);
        ProjectRequirement.Labor labor = snapshot.projects().get(IDEA).allRequirements().stream()
                .filter(requirement -> requirement.id().equals("tasting")).findFirst()
                .flatMap(ProjectRequirement::labor).orElse(null);
        helper.assertTrue(labor != null, "the taste test is resident labor");
        helper.assertTrue(labor.required() && labor.education() == 1 && labor.workers() * labor.days() == 4 && labor.items().size() == 4,
                "residents must taste four kinds of food for four worker-days: " + labor);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "kv_twr_nutrition_chain", timeoutTicks = 40)
    public static void nutritionResearchFromMalnourishedHouseToExactNutrition(GameTestHelper helper) {
        TwrKnowledgeFixtures.withInstalled(definitions(), () -> {
            TeamKnowledgeData data = new TeamKnowledgeData();
            KnowledgeService service = TwrKnowledgeFixtures.service(data);
            service.initialize();
            helper.assertTrue(!KnowledgeViews.isFoodNutritionUnlocked(TechnologyAccessResolver.projectKnowledge(data), false),
                    "exact nutrition starts locked");

            observed(service, house("own", 0));
            observed(service, house("other", 2));
            helper.assertTrue(!has(service, KnowledgeKey.idea(IDEA)), "a fed house or another team's house gives nothing");
            observed(service, house("own", 1));
            helper.assertTrue(has(service, KnowledgeKey.idea(IDEA)), "your own malnourished house gives the idea");

            // The drawing-desk route: a meat, a staple and a vegetable, judged by their diet values.
            KnowledgeService linker = TwrKnowledgeFixtures.service(new KnowledgeState());
            List<KnowledgeKey> desk = new ArrayList<>();
            for (String item : List.of("minecraft:cooked_chicken", "minecraft:bread", "minecraft:dried_kelp")) {
                KnowledgeElement observation = food(item);
                linker.receive(observation, TwrKnowledgeFixtures.SOURCE);
                helper.assertTrue(linker.query(observation.key()).status() == KnowledgeService.Status.LEARNABLE,
                        item + " is useful to the research, not kept for later");
                linker.learnInbox(observation.key());
                desk.add(observation.key());
            }
            helper.assertTrue(linker.matchLink(LINK, desk).isPresent(), "meat, staple and vegetable link into the idea");

            UUID run = service.startResearch(IDEA).orElseThrow();
            for (String item : List.of("minecraft:cooked_beef", "minecraft:bread", "minecraft:apple", "minecraft:rabbit_stew"))
                service.receive(food(item), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(run, "four_channels").status() == KnowledgeService.Status.NO_MATCH,
                    "without a fat the four kinds of food are incomplete");
            service.receive(food("minecraft:cooked_porkchop"), TwrKnowledgeFixtures.SOURCE);
            helper.assertTrue(service.submitEvidence(run, "four_channels").succeeded(),
                    "a fatty food completes the four kinds of food and the stew");

            helper.assertTrue(learn(service, FINDING), "nutrition Finding learned");
            helper.assertTrue(KnowledgeViews.isFoodNutritionUnlocked(TechnologyAccessResolver.projectKnowledge(data), false),
                    "the Finding unlocks exact nutrition");
            helper.succeed();
        });
    }
}
