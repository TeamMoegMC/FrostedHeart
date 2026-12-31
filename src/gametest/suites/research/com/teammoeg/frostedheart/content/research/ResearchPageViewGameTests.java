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
import com.teammoeg.frostedresearch.knowledge.KnowledgeView;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.ResultIcons;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.SOURCE;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.has;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.id;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.learn;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.observed;

/**
 * 研究详情页的快照：证据记录位显示会用上的记录或空着的原因，阶段列表带状态与当时用上的记录，成果卡片带类型与图标。
 * 用 TWR 作物研究线的逐字副本，在服务端生成快照后按客户端的方式解码。
 * <p>
 * What the research page receives: each evidence slot's record or the reason it is empty, every stage with its state and
 * the records it used, and result cards with type and icon. Built on the server from the TWR crop line and decoded the
 * way the client decodes it.
 */
@GameTestHolder("frostedheart_knowledge_views")
@PrefixGameTestTemplate(false)
public final class ResearchPageViewGameTests {
    private static final ResourceLocation FIELD_IDEA = id("crop_cold_tolerance"), SPECTRUM_IDEA = id("plant_hardiness");
    private static final ResourceLocation FIELD = id("field_crop_tolerance");

    private ResearchPageViewGameTests() {
    }

    private static KnowledgeElement plant(String block, double temperature, String biome) {
        return TwrKnowledgeFixtures.observation(Observation.Type.BLOCK, block, Map.of(
                "temperature", ObservationValue.known(temperature), "biome", ObservationValue.known(biome)));
    }

    /**
     * The snapshot as the client decodes it, without inbox and archive entries: their details name the observer through
     * the client, which a dedicated server cannot load. The page's record views carry what they show themselves.
     */
    private static KnowledgeJournalData page(KnowledgeService service) {
        return page(service, false);
    }

    private static KnowledgeJournalData page(KnowledgeService service, boolean editing) {
        var snapshot = KnowledgeView.create(service, false, editing);
        snapshot.remove("inbox");
        snapshot.remove("archive");
        return new KnowledgeJournalData(snapshot);
    }

    private static KnowledgeJournalData.Requirement requirement(KnowledgeService service, UUID run, String id) {
        return page(service).run(run.toString()).requirements().stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }

    private static boolean is(KnowledgeJournalData.RecordView record, String object) {
        return record != null && record.object().equals(new ResourceLocation(object));
    }

    @GameTest(template = "phase0a_empty", batch = "kv_research_page_slots", timeoutTicks = 40)
    public static void evidenceSlotsShowTheirRecordsAndWhyOneIsEmpty(GameTestHelper helper) {
        TwrKnowledgeFixtures.withInstalled(CropTemperatureResearchGameTests.definitions(), () -> {
            KnowledgeService service = TwrKnowledgeFixtures.service(new TeamKnowledgeData());
            service.initialize();
            observed(service, plant("minecraft:wheat", 0, "minecraft:plains"));
            var project = page(service).projects.stream().filter(p -> p.id().equals(FIELD_IDEA.toString())).findFirst().orElseThrow();
            var card = project.outcomes().isEmpty() ? null : project.outcomes().get(0);
            helper.assertTrue(project.outcomes().size() == 1 && card.type().equals("finding") && card.icon().is(Items.WHEAT) && !card.known(),
                    "the field crop Finding shows as wheat with a finding badge, not yet known: " + project.outcomes());
            helper.assertTrue(project.stagePlan().stream().map(KnowledgeJournalData.StageInfo::id).toList().equals(List.of("contrast", "trial", "tabulate"))
                            && project.stagePlan().stream().allMatch(stage -> stage.status().equals("upcoming")),
                    "before a run the page lists every stage as upcoming: " + project.stagePlan());
            helper.assertTrue(project.stagePlan().stream().allMatch(stage -> stage.plan() == null && stage.requirements().isEmpty()
                    && stage.method().getString().isEmpty()), "and tells nothing else about them");
            var defined = page(service, true).creativeProjects.stream().filter(p -> p.id().equals(FIELD_IDEA.toString())).findFirst().orElseThrow().stagePlan();
            helper.assertTrue(defined.size() == 3 && defined.stream().allMatch(stage -> stage.plan() != null && !stage.requirements().isEmpty()
                    && !stage.method().getString().isEmpty()), "the edit mode has every stage in full: " + defined);
            var pair = defined.get(0).requirements().stream().filter(r -> r.id().equals("warm_and_cold")).findFirst().orElseThrow().observed();
            helper.assertTrue(pair.size() == 2 && pair.stream().noneMatch(term -> term.name().getString().isBlank()),
                    "with what each record has to be: " + pair);

            UUID field = service.startResearch(FIELD_IDEA).orElseThrow();
            service.receive(plant("minecraft:wheat", 12, "minecraft:plains"), SOURCE);
            service.receive(plant("minecraft:carrots", -3, "minecraft:plains"), SOURCE);
            var waiting = requirement(service, field, "warm_and_cold");
            helper.assertTrue(waiting.slotViews().size() == 2, "one view per slot: " + waiting.slotViews());
            var warm = waiting.slotViews().get(0);
            var cold = waiting.slotViews().get(1);
            helper.assertTrue(!waiting.ready() && warm.filled() && is(warm.record(), "minecraft:wheat")
                    && warm.record().biome().equals("minecraft:plains"), "the warm wheat fills the first slot: " + warm);
            helper.assertTrue(cold.reason().equals("conflict") && cold.kind().equals("compare") && cold.field().equals("object")
                            && cold.operator().equals("eq") && cold.other() == 0 && is(cold.candidate(), "minecraft:carrots"),
                    "the cold carrots are named as not the same crop as the first record: " + cold);

            service.receive(plant("minecraft:wheat", -2, "minecraft:plains"), SOURCE);
            var ready = requirement(service, field, "warm_and_cold");
            helper.assertTrue(ready.ready() && ready.slotViews().stream().allMatch(KnowledgeJournalData.SlotView::filled),
                    "cold wheat completes the pair and every slot shows a record: " + ready.slotViews());

            helper.assertTrue(service.submitEvidence(field, "warm_and_cold").succeeded(), "the pair is submitted");
            var used = requirement(service, field, "warm_and_cold");
            helper.assertTrue(used.satisfied() && used.slotViews().size() == 2
                            && used.slotViews().stream().allMatch(view -> view.filled() && is(view.record(), "minecraft:wheat")),
                    "a finished evidence task still shows the records it used: " + used.slotViews());

            helper.assertTrue(service.advanceStage(field, "contrast").succeeded(), "the contrast stage is done");
            var stages = page(service).run(field.toString()).stage().stages();
            helper.assertTrue(stages.size() == 3 && stages.get(0).done() && stages.get(1).current()
                    && stages.get(2).status().equals("upcoming"), "done, current and upcoming in order: " + stages);
            helper.assertTrue(stages.get(0).records().size() == 2 && stages.get(0).records().stream().allMatch(record -> is(record, "minecraft:wheat")),
                    "the done stage lists the records it used: " + stages.get(0).records());
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "kv_research_page_survey", timeoutTicks = 40)
    public static void surveySlotNamesTheRecordThatRepeatsAPlantOrBiome(GameTestHelper helper) {
        TwrKnowledgeFixtures.withInstalled(CropTemperatureResearchGameTests.definitions(), () -> {
            KnowledgeService service = TwrKnowledgeFixtures.service(new TeamKnowledgeData());
            service.initialize();
            helper.assertTrue(learn(service, FIELD) && has(service, KnowledgeKey.idea(SPECTRUM_IDEA)), "the spectrum idea follows the first Finding");
            UUID spectrum = service.startResearch(SPECTRUM_IDEA).orElseThrow();
            service.receive(plant("minecraft:grass", -8, "minecraft:plains"), SOURCE);
            service.receive(plant("minecraft:moss_block", -6, "minecraft:plains"), SOURCE);
            service.receive(plant("minecraft:cave_vines", 9, "minecraft:lush_caves"), SOURCE);
            service.receive(plant("minecraft:grass_block", 2, "minecraft:dripstone_caves"), SOURCE);
            var survey = requirement(service, spectrum, "three_plants");
            var slots = survey.slotViews();
            helper.assertTrue(slots.size() == 3 && slots.get(0).filled() && slots.get(1).filled() && !survey.ready()
                            && !slots.get(0).record().biome().equals(slots.get(1).record().biome()),
                    "two plants from two biomes fill the first two slots: " + slots);
            var third = slots.get(2);
            helper.assertTrue(third.reason().equals("conflict") && third.kind().equals("compare") && third.operator().equals("ne")
                            && (third.field().equals("biome") || third.field().equals("object")) && (third.other() == 0 || third.other() == 1)
                            && third.candidate() != null && !is(third.candidate(), "minecraft:grass_block"),
                    "the third slot names a plant that repeats a plant or a biome, never the grass block: " + third);

            service.receive(TwrKnowledgeFixtures.observation(Observation.Type.BLOCK, "minecraft:dandelion", Map.of(
                    "temperature", ObservationValue.known(-4), "biome", ObservationValue.known("minecraft:plains"),
                    "time", ObservationValue.known(1000))), SOURCE);
            var later = requirement(service, spectrum, "three_plants").slotViews();
            var newest = later.get(2);
            helper.assertTrue(is(newest.candidate(), "minecraft:dandelion") && newest.field().equals("biome"),
                    "of several plants that repeat a biome the third slot names the one noted last: " + newest);
            helper.assertTrue(later.get(0).record().key().equals(slots.get(0).record().key()) && later.get(1).record().key().equals(slots.get(1).record().key()),
                    "a new note leaves the filled slots as they were: " + later);

            service.receive(plant("minecraft:moss_block", 4, "minecraft:snowy_plains"), SOURCE);
            var full = requirement(service, spectrum, "three_plants");
            helper.assertTrue(full.ready() && full.slotViews().stream().allMatch(KnowledgeJournalData.SlotView::filled),
                    "a third biome fills the survey: " + full.slotViews());
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "kv_research_page_icons", timeoutTicks = 40)
    public static void resultCardsShowWhatEachResultMakes(GameTestHelper helper) {
        ResourceLocation finding = id("card_finding"), declared = id("card_declared"), design = id("card_design"),
                construction = id("card_construction"), procedure = id("card_procedure"), tool = id("card_tool"), missing = id("card_missing");
        Map<ResourceLocation, ResultDefinition> results = Map.of(
                finding, new ResultDefinition(new ResearchResult.Finding(finding, List.of()), "", "", List.of(), true),
                declared, new ResultDefinition(new ResearchResult.Finding(declared, List.of()), "", "", List.of(), true,
                        Optional.of(new ResourceLocation("minecraft:bread"))),
                design, new ResultDefinition(new ResearchResult.Design(design, List.of(new ResourceLocation("minecraft:oak_planks"))), "", "", List.of(), true),
                construction, new ResultDefinition(new ResearchResult.Construction(construction,
                        List.of(new ResourceLocation("frostedheart", "multiblocks/generator"))), "", "", List.of(), true),
                procedure, new ResultDefinition(new ResearchResult.Procedure(procedure, List.of(new ResourceLocation("minecraft:crafting_table"))), "", "", List.of(), true),
                tool, new ResultDefinition(new ResearchResult.Procedure(tool, List.of(), List.of("prospector_pick")), "", "", List.of(), true),
                missing, new ResultDefinition(new ResearchResult.Design(missing, List.of(new ResourceLocation("frostedheart", "no_such_recipe"))), "", "", List.of(), true));
        TwrKnowledgeFixtures.withInstalled(new KnowledgeDefinitions.Snapshot(1, Map.of(), results, Map.of(), Map.of(), Map.of(), List.of()), () -> {
            helper.assertTrue(ResultIcons.icon(finding).isEmpty() && ResultIcons.type(finding).equals("finding"),
                    "a Finding without an icon falls back to its badge");
            helper.assertTrue(ResultIcons.icon(declared).is(Items.BREAD), "a declared icon wins");
            helper.assertTrue(ResultIcons.icon(design).is(Items.OAK_PLANKS) && ResultIcons.type(design).equals("design"),
                    "a design shows its recipe's output");
            helper.assertTrue(!ResultIcons.icon(construction).isEmpty() && ResultIcons.type(construction).equals("construction"),
                    "a construction shows a block of its multiblock: " + ResultIcons.icon(construction));
            helper.assertTrue(ResultIcons.icon(procedure).is(Items.CRAFTING_TABLE) && ResultIcons.type(procedure).equals("procedure"),
                    "a procedure shows its first usable block");
            var pick = ResultIcons.icon(tool);
            helper.assertTrue(!pick.isEmpty() && pick.canPerformAction(net.minecraftforge.common.ToolAction.get("prospector_pick")),
                    "a procedure with only a tool action shows a tool that can do it: " + pick);
            helper.assertTrue(ResultIcons.icon(missing).isEmpty(), "a recipe that is not loaded leaves the badge");
            helper.succeed();
        });
    }
}
