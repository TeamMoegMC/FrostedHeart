package com.teammoeg.frostedheart.content.town;

import blusunrize.immersiveengineering.api.crafting.BlastFurnaceFuel;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.Fixture;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.definition.IdeaDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.experiment.BlastTrialBlock;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.await;
import static com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.guard;
import static com.teammoeg.frostedheart.content.town.ExperimentSitePreparationGameTests.*;

/** Exercises both shells through the actual experiment table, warehouse and institute. */
@GameTestHolder("frostedresearch_blast_table")
@PrefixGameTestTemplate(false)
public final class BlastTrialTableGameTests {
    @GameTest(template = "phase0a_empty", batch = "blast_table", timeoutTicks = 2600)
    public static void sandyFailureThenRefractorySuccess(GameTestHelper h) {
        var fixture = new Fixture(h, "blast-table", 80, 1, ROOM);
        guard(fixture, () -> {
            var town = town(fixture, true);
            var level = fixture.level;
            level.setDayTime(6000);
            var tablePos = high(73);
            var shell = tablePos.offset(1, 0, 1);
            fixture.force(tablePos, true);
            for (var pos : BlockPos.betweenClosed(tablePos.offset(-2, -1, -2), tablePos.offset(2, -1, 2)))
                level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            var table = fixture.table(tablePos);
            fixture.player.setPos(tablePos.getX() + 0.5, tablePos.getY(), tablePos.getZ() + 2.5);
            var idea = new ResourceLocation("the_winter_rescue:refractory_firing");
            var brick = new ResourceLocation("the_winter_rescue:controlled_refractory_production");
            var project = new ResourceLocation("frostedresearch_offline:blast_trial_test");
            var blastDesign = new ResourceLocation("frostedresearch_offline:blast_design");
            var result = new ResultDefinition(new ResearchResult.Finding(brick, List.of()), "Brick", "", List.of(), true);
            var design = new ResultDefinition(new ResearchResult.Finding(blastDesign, List.of()), "Blast design", "", List.of(), true);
            var definition = ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"title":"Blast trial","results":["frostedresearch_offline:blast_design"],"stages":[{"id":"trial","tasks":[{"requirement":{
                  "id":"fire","type":"observation","title":"Firing",
                  "observation":{"team_current_run":true,"experiment":"frostedresearch:blast_trial","condition":{"kind":"observation","observation_type":"block",
                    "conditions":[{"field":"object","operator":"eq","value":{"state":"known","type":"string","text":"frostedresearch:spent_blast_trial"}}]}},
                  "space":{"site":{"size":5,"height":5},"researchers":{"count":1}},
                  "apparatus":{"placements":[{"role":"furnace","offset":[1,0,1],"item":"frostedresearch:refractory_blast_trial","state":{"Name":"frostedresearch:refractory_blast_trial"}}],
                    "steps":[{"type":"blast_trial","id":"trial","furnace":"furnace"}]}
                }}]}]}
                """)).getOrThrow(false, message -> { throw new AssertionError(message); });
            var snapshot = new KnowledgeDefinitions.Snapshot(0,
                    Map.of(idea, new IdeaDefinition("Refractory firing", "", List.of(), List.of(), true)),
                    Map.of(brick, result, blastDesign, design), Map.of(), Map.of(), Map.of(project, definition,
                        new ResourceLocation("the_winter_rescue:refractory_brick"),
                        new ProjectDefinition("Ordinary Refractory Bricks", List.of(brick))), List.of());
            h.assertTrue(KnowledgeDefinitions.validate(snapshot).isEmpty(), "blast task definition validates");
            KnowledgeDefinitions.install(snapshot);
            var service = KnowledgeService.forTeam(fixture.team, level.getGameTime());
            var study = service.creativeResearchRun(project).orElseThrow();
            var first = journalRun(service, study);
            h.assertTrue(first.getCompound("stage").getList("waiting_for", Tag.TAG_COMPOUND).isEmpty(),
                "the journal allows the first firing before discovering refractory materials");
            var sandyTask = first.getList("requirements", Tag.TAG_COMPOUND).getCompound(0);
            h.assertTrue(sandyTask.getString("title").equals("knowledge.frostedresearch.blast_trial.sandy.title")
                && sandyTask.getString("method").equals("knowledge.frostedresearch.blast_trial.sandy.method"),
                "the first task describes firing and inspecting the sandy prototype");
            var sandy = FRContents.Blocks.SANDY_BLAST_TRIAL.get();
            var refractory = FRContents.Blocks.REFRACTORY_BLAST_TRIAL.get();
            var coke = ForgeRegistries.ITEMS.getValue(new ResourceLocation("immersiveengineering:coal_coke"));
            int burn = BlastFurnaceFuel.getBlastFuelTime(level, new ItemStack(coke));
            h.assertTrue(burn > 0, "IE supplies a blast furnace fuel in the fixture");
            int fuel = 1 + 1199 / burn;
            town.stock(sandy.asItem(), 1);
            town.stock(Items.IRON_INGOT, 2);
            town.stock(coke, fuel * 2);
            h.assertTrue(table.select(fixture.player, study, "fire"), "select sandy experiment");
            table.authorize(fixture.player, table.selection());
            await(fixture, 490, () -> level.getBlockState(shell).is(FRContents.Blocks.CRACKED_BLAST_TRIAL.get()),
                () -> "sandy trial cracks: " + fixture.record(tablePos).map(run -> run.reason() + "/" + run.progress()), () -> {
                    h.assertTrue(!service.requirementsMet(study) && town.held(sandy.asItem()) == 0
                            && town.held(Items.IRON_INGOT) == 1 && town.held(coke) == fuel, "one batch consumed stock without completing the study");
                    h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(shell).inflate(3)).stream()
                            .anyMatch(entity -> entity.getItem().is(Items.IRON_INGOT)), "cracking returns the real iron");
                    asTeamMember(fixture, () -> h.assertTrue(BlastTrialBlock.discoverBrick(fixture.player), "inspecting the shell reveals refractory firing"));
                    h.assertTrue(service.experimentRequirement(study, "fire").isEmpty(), "waits for refractory research");
                    var waiting = journalRun(service, study).getCompound("stage").getList("waiting_for", Tag.TAG_COMPOUND);
                    h.assertTrue(waiting.size() == 1 && waiting.getCompound(0).getBoolean("project")
                        && waiting.getCompound(0).getString("title").equals("Ordinary Refractory Bricks"),
                        "the journal names the project to finish after inspecting the cracked furnace");
                    service.produce(KnowledgeElement.result(brick), new AcquisitionSource("test", Optional.empty(), level.getGameTime()));
                    var resumed = journalRun(service, study);
                    h.assertTrue(resumed.getCompound("stage").getList("waiting_for", Tag.TAG_COMPOUND).isEmpty()
                        && resumed.getList("requirements", Tag.TAG_COMPOUND).getCompound(0).getString("title").equals("Firing"),
                        "learning the result immediately restores the same run's trial page");
                    level.removeBlock(shell, false);
                    town.stock(refractory.asItem(), 1);
                    // The town simulation may clear the fixture resident's dummy house between authorizations.
                    town.researcher.setHousePos(BlockPos.ZERO);
                    town.institute.setAverageLight(15);
                    town.institute.setTemperature(40);
                    town.institute.setConnectivityWorkable(true);
                    if (!town.institute.getResidentsID().contains(town.researcher.getUUID()))
                        town.institute.addResident(town.researcher);
                    h.assertTrue(town.institute.isBuildingWorkable() && !town.institute.eligibleResearchers(town.town()).isEmpty(),
                            "the fixture has a staffed institute for the second authorization");
                    h.assertTrue(table.select(fixture.player, study, "fire"), "select refractory experiment in the same study");
                    table.authorize(fixture.player, table.selection());
                    await(fixture, 300, () -> fixture.record(tablePos).map(run -> run.progress() >= 20).orElse(false),
                        () -> "the refractory batch has lit: " + table.message() + " / " + table.reason()
                            + ", shell=" + level.getBlockState(shell) + ", stock=" + town.held(refractory.asItem())
                            + ", run=" + fixture.record(tablePos).map(run -> run.reason() + "/" + run.progress() + "/" + run.duration())
                            + ", prep=" + preparation(fixture, tablePos).map(prep -> prep.reason() + "/" + prep.done() + "/" + prep.shortfalls() + "/" + prep.manual().lines()), () -> {
                            var batch = fixture.record(tablePos).orElseThrow();
                            h.assertTrue(level.getBlockState(shell).getValue(BlockStateProperties.LIT), "the installed shell shows it is lit");
                            asTeamMember(fixture, () -> ExperimentRunClock.setManual(fixture.player, tablePos, batch.session(), true));
                            h.assertTrue(batch.reason().equals("rig_manual"), "player took over the same batch");
                            h.runAfterDelay(35, () -> guard(fixture, () -> {
                                asTeamMember(fixture, () -> ExperimentRunClock.setManual(fixture.player, tablePos, batch.session(), false));
                                h.assertTrue(batch.progress() >= 45 && town.held(coke) == 0, "handoff retains time and uses fuel once");
                                fixture.force(tablePos, false);
                                await(fixture, 1050, () -> service.requirementsMet(study) && fixture.unloaded(tablePos),
                                    () -> "the refractory trial completes offline: " + batch.reason() + "/" + batch.progress(), () -> {
                                        fixture.force(tablePos, true);
                                        await(fixture, 100, () -> fixture.record(tablePos).isEmpty(),
                                            () -> "finished shell is delivered when reloaded", () -> {
                                                h.assertTrue(level.getBlockState(shell).is(FRContents.Blocks.SPENT_BLAST_TRIAL.get()), "spent shell remains on site");
                                                h.runAfterDelay(10, () -> guard(fixture, () -> {
                                                    var items = level.getEntitiesOfClass(ItemEntity.class, new AABB(shell).inflate(5)).stream()
                                                            .map(ItemEntity::getItem).toList();
                                                    int iron = items.stream().filter(stack -> stack.is(FHItems.CAST_IRON_INGOT.get()))
                                                            .mapToInt(ItemStack::getCount).sum();
                                                    h.assertTrue(iron == 1 && town.held(Items.IRON_INGOT) == 0,
                                                            "one real cast iron and no repeated charge: " + items + ", warehouse iron " + town.held(Items.IRON_INGOT));
                                                    finish(fixture);
                                                }));
                                            });
                                    });
                            }));
                        });
                });
        });
    }

    private static CompoundTag journalRun(KnowledgeService service, UUID run) {
        return service.snapshot().getList("research", Tag.TAG_COMPOUND).stream()
            .map(CompoundTag.class::cast).filter(record -> record.getString("id").equals(run.toString()))
            .findFirst().orElseThrow();
    }
}
