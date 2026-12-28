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

package com.teammoeg.frostedresearch.knowledge;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import com.teammoeg.frostedheart.content.health.energy.PlayerEnergy;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData;
import com.teammoeg.frostedresearch.knowledge.definition.*;
import com.teammoeg.frostedresearch.knowledge.labor.LaborReport;
import com.teammoeg.frostedresearch.knowledge.link.FieldCondition;
import com.teammoeg.frostedresearch.knowledge.link.LinkRule;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import com.teammoeg.frostedresearch.recipe.InspireRecipe;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/**
 * Verifies the idea liveness invariant, frontier guidance, strengthened dream/discuss/ponder flows,
 * institute frontier fallback, snapshot hint grouping, and live TWR datapack liveness.
 */
@GameTestHolder("frostedresearch_guidance")
@PrefixGameTestTemplate(false)
public final class KnowledgeGuidanceGameTests {
    private static final AcquisitionSource EXT = new AcquisitionSource("test", Optional.empty(), 1);

    private static ResourceLocation id(String name) {
        return new ResourceLocation("guidance_test", name);
    }

    private static LinkRule.Slot itemSlot(String slotName, String itemId) {
        return new LinkRule.Slot(slotName, KnowledgeKey.Kind.OBSERVATION, Optional.empty(), Optional.of(Observation.Type.ITEM),
                List.of(new FieldCondition("object", FieldCondition.Operator.EQ,
                        Optional.of(ObservationValue.known(itemId)), Optional.empty())));
    }

    private static LinkRule.Slot resultSlot(String slotName, ResourceLocation resultId) {
        return new LinkRule.Slot(slotName, KnowledgeKey.Kind.RESULT, Optional.of(resultId), Optional.empty(), List.of());
    }

    private static KnowledgeCondition ideaCond(ResourceLocation ideaId) {
        return new KnowledgeCondition(KnowledgeKey.Kind.IDEA, Optional.of(ideaId), Optional.empty(), List.of(), "", "");
    }

    private static KnowledgeCondition resultCond(ResourceLocation resultId) {
        return new KnowledgeCondition(KnowledgeKey.Kind.RESULT, Optional.of(resultId), Optional.empty(), List.of(), "", "");
    }

    private static Observation itemObs(String itemId) {
        return new Observation(UUID.randomUUID(), Observation.Type.ITEM, new ResourceLocation(itemId),
                Map.of(), Observation.Source.command(), Optional.empty());
    }

    private static ResultDefinition finding(ResourceLocation resId) {
        return new ResultDefinition(new ResearchResult.Finding(resId, List.of()), resId.getPath(), "", List.of(), true);
    }

    /** Builds a 2-tier synthetic progression pack: t0_smelt (obs:raw_copper -> r0) -> t1_gear (r0 + obs:iron -> r1), plus behavior-only t0_core. */
    private static KnowledgeDefinitions.Snapshot twoTierPack() {
        ResourceLocation i0 = id("t0_smelt"), r0 = id("smelt_result"), p0 = id("proj_smelt");
        ResourceLocation i1 = id("t1_gear"), r1 = id("gear_result"), p1 = id("proj_gear");
        ResourceLocation iCore = id("t0_core"), rCore = id("core_result"), pCore = id("proj_core");

        Map<ResourceLocation, IdeaDefinition> ideas = new LinkedHashMap<>();
        ideas.put(i0, new IdeaDefinition("Smelt Idea", "", List.of(), List.of(p0), true));
        ideas.put(i1, new IdeaDefinition("Gear Idea", "", List.of(), List.of(p1), true));
        ideas.put(iCore, new IdeaDefinition("Core Idea", "", List.of(), List.of(pCore), true,
                new IdeaAcquisition(List.of(new IdeaAcquisition.Trigger(new ResourceLocation("frostedresearch:item_obtained"), Optional.empty())),
                        List.of(resultCond(r0)), List.of(), Optional.of(1.0)),
                List.of("core.h1", "core.h2", "core.h3")));

        Map<ResourceLocation, ResultDefinition> results = new LinkedHashMap<>();
        results.put(r0, finding(r0));
        results.put(r1, finding(r1));
        results.put(rCore, finding(rCore));

        Map<ResourceLocation, LinkRule> links = new LinkedHashMap<>();
        links.put(i0, new LinkRule(List.of(itemSlot("copper", "minecraft:raw_copper")), List.of(), i0,
                List.of("smelt.h1", "smelt.h2", "smelt.h3"), Optional.of(List.of())));
        links.put(i1, new LinkRule(List.of(resultSlot("prev", r0), itemSlot("iron", "minecraft:iron_ingot")), List.of(), i1,
                List.of("gear.h1", "gear.h2", "gear.h3"), Optional.of(List.of())));

        Map<ResourceLocation, ProjectDefinition> projects = new LinkedHashMap<>();
        projects.put(p0, new ProjectDefinition("Smelt", "", List.of(r0),
                List.of(ProjectRequirement.calculation("c0", "", 0, 1)),
                Optional.of(new ProjectAccess(Map.of("idea", ideaCond(i0)), List.of("idea"), List.of(), List.of())),
                List.of(), List.of()));
        projects.put(p1, new ProjectDefinition("Gear", "", List.of(r1),
                List.of(ProjectRequirement.calculation("c1", "", 0, 1)),
                Optional.of(new ProjectAccess(Map.of("idea", ideaCond(i1), "prev", resultCond(r0)), List.of("idea", "prev"), List.of(), List.of())),
                List.of(), List.of()));
        projects.put(pCore, new ProjectDefinition("Core", "", List.of(rCore),
                List.of(ProjectRequirement.calculation("cc", "", 0, 1)),
                Optional.of(new ProjectAccess(Map.of("idea", ideaCond(iCore), "prev", resultCond(r0)), List.of("idea", "prev"), List.of(), List.of())),
                List.of(), List.of()));

        var snap = new KnowledgeDefinitions.Snapshot(0, ideas, results, links, Map.of(), projects, List.of());
        List<String> errs = KnowledgeDefinitions.validate(snap);
        if (!errs.isEmpty()) throw new IllegalStateException("Invalid test snapshot: " + errs);
        return snap;
    }

    /** Old machinery taken apart at the desk is used up; it gives experience, and hints for as long as there are any. */
    @GameTest(template = "trial_kiln_empty", batch = "take_apart")
    public static void takingMachineryApartTeachesAndHints(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        var manager = h.getLevel().getRecipeManager();
        var recipes = List.copyOf(manager.getRecipes());
        try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
            KnowledgeDefinitions.install(twoTierPack());
            var withClock = new ArrayList<Recipe<?>>(recipes);
            withClock.add(new InspireRecipe(id("clock"), Ingredient.of(Items.CLOCK), 40));
            manager.replaceRecipes(withClock);
            h.setBlock(new BlockPos(1, 1, 1), FRContents.Blocks.DRAWING_DESK.get());
            var desk = (DrawingDeskTileEntity) h.getBlockEntity(new BlockPos(1, 1, 1));
            var player = actor.player;
            var state = KnowledgeService.forPlayer(player).state();
            desk.getInventory().setStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT, new ItemStack(Items.STONE));
            h.assertTrue(desk.takeApart(player).isEmpty() && player.totalExperience == 0
                    && desk.getInventory().getStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT).getCount() == 1, "a stone teaches nothing");
            desk.getInventory().setStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT, new ItemStack(Items.CLOCK, 5));
            var said = new ArrayList<String>();
            for (int taken = 1; taken <= 4; taken++) {
                int before = state.hints().values().stream().mapToInt(List::size).sum();
                var hint = desk.takeApart(player).orElseThrow();
                int after = state.hints().values().stream().mapToInt(List::size).sum();
                h.assertTrue(player.totalExperience == 40 * taken
                        && desk.getInventory().getStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT).getCount() == 5 - taken,
                        "one clock used up for its experience each time: " + taken);
                h.assertTrue(after == before + (hint.succeeded() ? 1 : 0), "one hint at a time");
                if (hint.succeeded()) said.add(hint.hintMessage().getString());
            }
            h.assertTrue(!said.isEmpty() && said.equals(List.of("smelt.h1", "smelt.h2", "smelt.h3").subList(3 - said.size(), 3))
                    && desk.takeApart(player).orElseThrow().status() == KnowledgeService.Status.NO_HINT,
                    "the hints come in order and run out: " + said);
            h.succeed();
        } finally {
            manager.replaceRecipes(recipes);
            KnowledgeDefinitions.install(previous);
        }
    }

    /** An idea that only some players' deeds bring about may opt out of hints; forgetting to write them is still reported. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void anIdeaMayOptOutOfHints(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            var grave = id("grave");
            for (boolean hinted : new boolean[]{true, false}) for (boolean written : new boolean[]{true, false}) {
                var acquisition = new IdeaAcquisition(List.of(new IdeaAcquisition.Trigger(id("killed"), Optional.empty())),
                        List.of(), List.of(), Optional.of(1.0), Optional.empty(), List.of(), hinted);
                var snap = new KnowledgeDefinitions.Snapshot(0, Map.of(grave, new IdeaDefinition("Grave", "", List.of(), List.of(),
                        true, acquisition, written ? List.of("grave.h1") : List.of())), Map.of(), Map.of(), Map.of(), Map.of(), List.of());
                h.assertTrue(KnowledgeLivenessValidator.validate(snap).isEmpty() == (written || !hinted),
                        "a missing hint is reported unless the idea opted out: hinted " + hinted + ", written " + written);
                KnowledgeDefinitions.install(snap);
                var service = new KnowledgeService(UUID.randomUUID(), new KnowledgeState(), 1, () -> {});
                h.assertTrue(KnowledgeGuidance.reachableFrontier(service, null).size() == (hinted && written ? 1 : 0),
                        "an idea without hints is never pointed at: hinted " + hinted + ", written " + written);
            }
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    /** Exercise the actual journal serialization, dream replies, save/load and changing archive. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void automaticHintsTrackLiveRecordsAndRespectAuthoredOverrides(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            var gear = id("gear");
            var idea = id("press");
            var route = id("hammer");
            var block = new LinkRule.Slot("stump", KnowledgeKey.Kind.OBSERVATION, Optional.empty(), Optional.empty(),
                    List.of(new FieldCondition("block_object", FieldCondition.Operator.EQ,
                            Optional.of(ObservationValue.known("minecraft:oak_log")), Optional.empty())));
            var rule = new LinkRule(List.of(resultSlot("gear", gear), block), List.of(), idea);
            var ideas = Map.of(idea, new IdeaDefinition("Secret output", "", List.of(), List.of(), true));
            var snap = new KnowledgeDefinitions.Snapshot(0, ideas, Map.of(gear, finding(gear)),
                    Map.of(route, rule), Map.of(), Map.of(), List.of(KnowledgeKey.result(gear)));
            KnowledgeDefinitions.install(snap);
            h.assertTrue(KnowledgeLivenessValidator.validate(snap).isEmpty(), "generated tiers count as coverage");
            var state = new KnowledgeState();
            var service = new KnowledgeService(UUID.randomUUID(), state, 1, () -> {});
            service.initialize();
            var first = new KnowledgeJournalData(KnowledgeView.create(service)).hintGroups.get(0);
            h.assertTrue(first.maxLevel() == 3 && first.level() == 1 && first.matchedSlots() == 1
                    && first.latest().getString().contains("gear"), "level 1 names known input: " + first);
            UUID player = UUID.randomUUID();
            service.setDreamTopic(player, KnowledgeKey.result(gear));
            var second = service.dreamDetailed(player, 1);
            String category = Component.Serializer.toJson(second.hintMessage());
            h.assertTrue(category.contains("block_or_item") && !category.contains("oak_log")
                    && !category.contains("@auto_link") && !category.contains("Secret output"), "category only: " + category);
            var third = service.discussDetailed(player, UUID.randomUUID(), KnowledgeKey.result(gear), 2, 2);
            String message = Component.Serializer.toJson(third.hintMessage());
            h.assertTrue(message.contains("block.minecraft.oak_log") && message.contains("gear"), "specific reply: " + message);
            var restored = KnowledgeState.read(state.write());
            var resumed = new KnowledgeService(UUID.randomUUID(), restored, 2, () -> {});
            resumed.initialize();
            var journal = new KnowledgeJournalData(KnowledgeView.create(resumed)).hintGroups.get(0);
            h.assertTrue(journal.level() == 3 && message.equals(Component.Serializer.toJson(journal.latest())),
                    "chat and restored journal agree");
            var log = KnowledgeElement.observation(new Observation(UUID.randomUUID(), Observation.Type.ITEM,
                    new ResourceLocation("minecraft:oak_log"), Map.of("item_block", ObservationValue.known("minecraft:oak_log")),
                    Observation.Source.command(), Optional.empty()));
            h.assertTrue(resumed.learn(log, EXT, KnowledgeService.Grant.NORMAL).succeeded(), "block item observation learned");
            // Reading observation details in the journal needs a real Minecraft client.
            var ready = KnowledgeView.create(resumed).getList("hints", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(2);
            h.assertTrue(ready.getInt("matched_slots") == 2 && ready.getString("component").contains("auto_hint.ready"),
                    "record added without spending a new hint: " + ready);
            resumed.forget(log.key());
            h.assertTrue(KnowledgeGuidance.hintMetadata(resumed).get(2).matchedSlots() == 1,
                    "forgetting reopens the missing slot");
            var authored = new LinkRule(rule.inputs(), List.of(), idea, List.of("writer.hint"));
            restored.reconcileHints(Map.of(route, authored), ideas);
            h.assertTrue(restored.hints().get(route).equals(List.of("writer.hint")), "shorter hand-written override wins");
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    /** Independent routes keep separate progress. An idea with a missing result stays hidden. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void automaticHintsConnectReachableIdeasAndRequireDistinctRecords(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            var base = id("base");
            var part = id("part");
            var output = id("combined");
            var one = new LinkRule.Slot("one", KnowledgeKey.Kind.IDEA, Optional.of(base), Optional.empty(), List.of());
            var two = new LinkRule.Slot("two", KnowledgeKey.Kind.IDEA, Optional.of(part), Optional.empty(), List.of());
            var ideas = Map.of(base, new IdeaDefinition("First idea", "", List.of(), List.of(), true),
                    part, new IdeaDefinition("Second idea", "", List.of(), List.of(), true),
                    output, new IdeaDefinition("Hidden idea", "", List.of(), List.of(), true));
            var combine = new LinkRule(List.of(one, two), List.of(), output);
            var any = new LinkRule.Slot("any", KnowledgeKey.Kind.OBSERVATION, Optional.empty(),
                    Optional.of(Observation.Type.ITEM), List.of());
            var find = new LinkRule(List.of(any, itemSlot("iron", "minecraft:iron_ingot")), List.of(), part);
            var gated = new LinkRule(List.of(one, resultSlot("late", id("later"))), List.of(), output);
            KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, ideas, Map.of(id("later"), finding(id("later"))),
                    Map.of(output, combine, part, find, id("late"), gated), Map.of(), Map.of(), List.of(KnowledgeKey.idea(base))));
            var state = new KnowledgeState();
            var service = new KnowledgeService(UUID.randomUUID(), state, 1, () -> {});
            service.initialize();
            var topic = KnowledgeKey.idea(base);
            var frontier = KnowledgeGuidance.reachableFrontier(service, topic);
            h.assertTrue(frontier.size() == 2 && frontier.get(0).sourceKey().equals(output), "topic and result gate: " + frontier);
            var opts = new KnowledgeGuidance.Options(false, false, 3, true, false);
            KnowledgeGuidance.advance(service, topic, 1, null, opts);
            var hint = KnowledgeGuidance.advance(service, topic, 1, null, opts);
            h.assertTrue(hint.hintMessage().getString().contains("Second idea"), "name the other reachable idea");
            KnowledgeGuidance.advance(service, null, 1, null, opts);
            h.assertTrue(state.hints().size() == 2, "two rules have independent generated levels");
            service.learn(KnowledgeElement.observation(itemObs("minecraft:iron_ingot")), EXT, KnowledgeService.Grant.NORMAL);
            var partial = KnowledgeGuidance.reachableFrontier(service, null).stream()
                    .filter(c -> part.equals(c.ruleId())).findFirst().orElseThrow();
            h.assertTrue(partial.matchedSlots() == 1 && !partial.fullyLinkable(), "one observation cannot fill both slots");
            service.learn(KnowledgeElement.observation(itemObs("minecraft:stick")), EXT, KnowledgeService.Grant.NORMAL);
            h.assertTrue(KnowledgeGuidance.reachableFrontier(service, null).stream().anyMatch(c ->
                    part.equals(c.ruleId()) && c.fullyLinkable() && c.fullBinding().stream().distinct().count() == 2),
                    "move the first record to the more specific slot");
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void dayZeroAndCompletionKeepLivenessInvariant(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            var snap = twoTierPack();
            KnowledgeDefinitions.install(snap);
            h.assertTrue(KnowledgeLivenessValidator.validate(KnowledgeDefinitions.current()).isEmpty(),
                    "synthetic 2-tier pack must pass liveness validation");

            KnowledgeState state = new KnowledgeState();
            KnowledgeService s = new KnowledgeService(UUID.randomUUID(), state, 1, () -> {});
            s.initialize();

            h.assertTrue(!s.hasOpenIdea(), "Day 0 empty team has no open idea yet");
            h.assertTrue(s.hasActiveHint(), "Day 0 initialize must immediately populate an active frontier hint");
            h.assertTrue(state.hasHint("smelt.h1"), "Day 0 hint must target reachable T0 smelt, not T1: " + state.hints());
            h.assertTrue(!state.hasHint("gear.h1") && !state.hasHint("core.h1"), "T1 hints must not spoil before r0");

            // Idempotent re-initialize must not mutate state revision (preserves login/reload invariant).
            long rev = state.mutationRevision();
            s.initialize();
            h.assertTrue(state.mutationRevision() == rev, "re-initialize must be idempotent once guidance exists");

            //提前拿到需要前置成果的 T1 想法但还没拿到 r0：不算可推进开放想法，T0 活跃提示仍保留
            s.learn(KnowledgeElement.idea(id("t1_gear")), EXT, KnowledgeService.Grant.NORMAL);
            h.assertTrue(!s.hasOpenIdea(), "idea whose project still lacks result prerequisite is not actionable");
            h.assertTrue(s.hasActiveHint(), "T0 active hint remains live while T1 cannot start");

            // Start and finish p0 -> r0 learned, p1 now becomes actionable (since t1_gear is already learned!)
            s.learn(KnowledgeElement.idea(id("t0_smelt")), EXT, KnowledgeService.Grant.NORMAL);
            h.assertTrue(s.hasOpenIdea(), "learning t0_smelt makes p0 open");
            UUID run0 = s.startResearch(id("proj_smelt")).orElseThrow();
            s.recordCalculation(run0, "c0", 0);
            s.finishResearch(run0);
            h.assertTrue(s.hasOpenIdea(), "finishing p0 unlocks p1 because t1_gear was already held");

            // Complete p1 -> now 0 open ideas, only behavior-only t0_core remains -> ensureGuidance must reveal core.h1!
            UUID run1 = s.startResearch(id("proj_gear")).orElseThrow();
            s.recordCalculation(run1, "c1", 0);
            s.finishResearch(run1);
            h.assertTrue(!s.hasOpenIdea(), "after finishing p0 and p1, no open idea remains");
            h.assertTrue(s.hasActiveHint(), "completing last open project must immediately reveal behavior idea hint");
            h.assertTrue(state.hasHint("core.h1"), "behavior-only idea hint stored under idea_hint/ key: " + state.hints());
            h.assertTrue(state.hints().containsKey(KnowledgeGuidance.ideaHintKey(id("t0_core"))),
                    "idea-level hint must use idea_hint/ namespace prefix");

            // Save/load round-trip preserves idea_hint/ key and active/resolved metadata without schema bump.
            KnowledgeState restored = KnowledgeState.read(state.write());
            h.assertTrue(restored.hasHint("core.h1") && restored.hasHint("smelt.h1"), "hints round-trip across save/load");
            KnowledgeService s2 = new KnowledgeService(UUID.randomUUID(), restored, 2, () -> {});
            var journal = new KnowledgeJournalData(KnowledgeView.create(s2));
            h.assertTrue(journal.activeHintCount == 1 && !journal.hasOpenIdea,
                    "client journal separates active clue (1) from resolved hint: active=" + journal.activeHintCount);
            h.assertTrue(journal.hintGroups.get(0).active() && !journal.hintGroups.get(1).active(),
                    "active clue sorts before resolved history");
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void dreamFixesFindFirstDeadlockAndTriggersEpiphanyWhenStuck(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            KnowledgeDefinitions.install(twoTierPack());
            KnowledgeState state = new KnowledgeState();
            KnowledgeService s = new KnowledgeService(UUID.randomUUID(), state, 1, () -> {});
            s.initialize(); // reveals smelt.h1

            UUID player = UUID.randomUUID();
            // Empty archive: dream still deepens smelt.h1 -> smelt.h2 -> smelt.h3 (never NOT_FOUND!)
            var d1 = s.dreamDetailed(player, 1);
            h.assertTrue(d1.succeeded() && d1.outcome() == KnowledgeGuidance.Outcome.HINT_DEEPENED && d1.hintText().equals("smelt.h2"),
                    "day 1 dream on empty archive deepens to tier 2: " + d1);
            var d1Repeat = s.dreamDetailed(player, 1);
            h.assertTrue(d1Repeat.status() == KnowledgeService.Status.DAILY_LIMIT, "same-day dream respects daily limit");
            var d2 = s.dreamDetailed(player, 2);
            h.assertTrue(d2.succeeded() && d2.outcome() == KnowledgeGuidance.Outcome.HINT_DEEPENED && d2.hintText().equals("smelt.h3"),
                    "day 2 dream deepens to tier 3: " + d2);

            // Archive now gets raw_copper -> rule is fully linkable and all 3 hints are exhausted, while open ideas == 0!
            var obs = KnowledgeElement.observation(itemObs("minecraft:raw_copper"));
            h.assertTrue(s.learn(obs, EXT, KnowledgeService.Grant.NORMAL).succeeded(), "raw_copper archived");
            var d3 = s.dreamDetailed(player, 3);
            h.assertTrue(d3.succeeded() && d3.outcome() == KnowledgeGuidance.Outcome.EPIPHANY
                            && KnowledgeKey.idea(id("t0_smelt")).equals(d3.idea()),
                    "day 3 dream triggers epiphany for stuck fully-linkable rule: " + d3);
            h.assertTrue(s.isActive(KnowledgeKey.idea(id("t0_smelt"))), "epiphany learns the idea into archive");

            // Complete p0; even if player's dreamTopic still points to old obs (raw_copper, now exhausted),
            // day 4 dream MUST fall back to frontier (t1_gear or t0_core) instead of deadlocking!
            s.setDreamTopic(player, obs.key());
            UUID run0 = s.startResearch(id("proj_smelt")).orElseThrow();
            s.recordCalculation(run0, "c0", 0);
            s.finishResearch(run0); // auto-reveals tier 1 of next frontier
            var d4 = s.dreamDetailed(player, 4);
            h.assertTrue(d4.succeeded() && (d4.outcome() == KnowledgeGuidance.Outcome.HINT_DEEPENED || d4.outcome() == KnowledgeGuidance.Outcome.HINT_NEW),
                    "dream with exhausted dreamTopic falls back to frontier instead of findFirst deadlock: " + d4);
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void ponderAndResidentDiscussRespectCapsAndStuckRescue(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            KnowledgeDefinitions.install(twoTierPack());
            KnowledgeState state = new KnowledgeState();
            KnowledgeService s = new KnowledgeService(UUID.randomUUID(), state, 1, () -> {});
            s.initialize(); // reveals smelt.h1, open ideas == 0

            var server = h.getLevel().getServer();
            ServerPlayer player = new ServerPlayer(server, h.getLevel(),
                    new GameProfile(UUID.randomUUID(), "ponder-tester"));
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            EmbeddedChannel channel = new EmbeddedChannel(connection);
            connection.setProtocol(ConnectionProtocol.PLAY);
            try {
                server.getPlayerList().placeNewPlayer(connection, player);
                // Drain player energy to 0 to prove stuck pondering never deadlocks on low energy!
                FHCapabilities.PLAYER_ENERGY.getCapability(player).ifPresent(e -> e.spend(player, e.points()));
                h.assertTrue(PlayerEnergy.available(player) == 0, "energy drained to 0");

                // Stuck: continuously deepens smelt.h1 -> smelt.h2 -> smelt.h3 on the SAME day for 0 energy!
                var p1 = s.ponderDetailed(player, null, 1);
                var p2 = s.ponderDetailed(player, null, 1);
                h.assertTrue(p1.succeeded() && p1.hintText().equals("smelt.h2"), "stuck ponder #1 deepens to tier 2 for free: " + p1);
                h.assertTrue(p2.succeeded() && p2.hintText().equals("smelt.h3"), "stuck ponder #2 continuously deepens to tier 3 on same day: " + p2);

                // Unlock r0 and give t0_core so team HAS an open idea -> test education cap + energy-charged ponder!
                s.learn(KnowledgeElement.idea(id("t0_smelt")), EXT, KnowledgeService.Grant.NORMAL);
                UUID run0 = s.startResearch(id("proj_smelt")).orElseThrow();
                s.recordCalculation(run0, "c0", 0);
                s.finishResearch(run0);
                s.learn(KnowledgeElement.idea(id("t0_core")), EXT, KnowledgeService.Grant.NORMAL);
                h.assertTrue(s.hasOpenIdea(), "team now has open project proj_core");

                // While NOT stuck: 0 energy blocks normal ponder cleanly.
                var blocked = s.ponderDetailed(player, null, 2);
                h.assertTrue(blocked.status() == KnowledgeService.Status.INSUFFICIENT_ENERGY,
                        "normal ponder checks energy when team already has an open idea: " + blocked);

                // Restore energy: normal ponder succeeds once, deducts energy, then hits DAILY_LIMIT on same day.
                PlayerEnergy.reward(player, 5_000);
                int before = PlayerEnergy.available(player);
                var paid = s.ponderDetailed(player, null, 2);
                h.assertTrue(paid.succeeded(), "normal ponder succeeds with energy: " + paid);
                h.assertTrue(PlayerEnergy.available(player) < before, "normal ponder deducts personal energy");
                h.assertTrue(s.ponderDetailed(player, null, 2).status() == KnowledgeService.Status.DAILY_LIMIT,
                        "normal ponder respects once-per-day limit while open ideas exist");

                // While NOT stuck: education 1 resident caps at tier 2, education 2 scholar unlocks tier 3!
                UUID lowEduA = UUID.randomUUID(), lowEduB = UUID.randomUUID(), lowEduC = UUID.randomUUID(), scholar = UUID.randomUUID();
                if (!state.hasHint("gear.h1")) {
                    var r1 = s.discussDetailed(player.getUUID(), lowEduA, null, 3, 1);
                    h.assertTrue(r1.succeeded() && r1.hintText().equals("gear.h1"), "edu-1 reveals tier 1: " + r1);
                }
                if (!state.hasHint("gear.h2")) {
                    var r2 = s.discussDetailed(player.getUUID(), lowEduB, null, 3, 1);
                    h.assertTrue(r2.succeeded() && r2.hintText().equals("gear.h2"), "edu-1 deepens to tier 2: " + r2);
                }
                var r3Blocked = s.discussDetailed(player.getUUID(), lowEduC, null, 3, 1);
                h.assertTrue(r3Blocked.status() == KnowledgeService.Status.NO_HINT,
                        "edu-1 caps at tier 2 during normal play (not stuck): " + r3Blocked);
                var r3Scholar = s.discussDetailed(player.getUUID(), scholar, null, 3, 2);
                h.assertTrue(r3Scholar.succeeded() && r3Scholar.hintText().equals("gear.h3"),
                        "edu-2 scholar unlocks tier 3: " + r3Scholar);

                // Institute fallback: once all frontier hints are revealed and none fully linkable, returns NOTHING.
                var inst = s.instituteAssociation(RandomSource.create(1), 5);
                h.assertTrue(inst.outcome() == LaborReport.Outcome.NOTHING,
                        "once all frontier hints are revealed and none fully linkable, institute cleanly returns NOTHING: " + inst);
            } finally {
                if (server.getPlayerList().getPlayers().contains(player)) server.getPlayerList().remove(player);
                channel.finishAndReleaseAll();
            }
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void realTwrDatapackPassesLivenessAndDayZeroInvariant(GameTestHelper h) {
        String configured = System.getProperty("twrKnowledgeDir");
        Path twrKnowledge = configured == null || configured.isBlank()
            ? findCompanionKnowledge()
            : Paths.get(configured);
        if (!Files.isDirectory(twrKnowledge)) {
            h.succeed();
            return;
        }
        System.out.println("TWR knowledge validation path: " + twrKnowledge);
        var previous = KnowledgeDefinitions.current();
        try {
            var ideas = readDir(twrKnowledge.resolve("ideas"), IdeaDefinition.CODEC);
            var results = readDir(twrKnowledge.resolve("results"), ResultDefinition.CODEC);
            var links = readDir(twrKnowledge.resolve("links"), LinkRule.CODEC);
            var projects = readDir(twrKnowledge.resolve("projects"), ProjectDefinition.CODEC);
            var initial = readDir(twrKnowledge.resolve("initial"), KnowledgeKey.CODEC.listOf()).values().stream()
                    .flatMap(List::stream).distinct().toList();
            var snap = new KnowledgeDefinitions.Snapshot(0, ideas, results, links, Map.of(), projects, initial);
            var iconErrors = KnowledgeDefinitions.iconErrors(snap);
            h.assertTrue(iconErrors.isEmpty(), "TWR knowledge icons: " + iconErrors);
            // The test server may run without these mods of the pack. What a definition names from them is checked in the pack.
            List<String> absent = Stream.of("charcoal_pit", "immersiveindustry").filter(mod -> !ModList.get().isLoaded(mod)).toList();
            List<String> structural = KnowledgeDefinitions.validate(snap).stream()
                    .filter(err -> absent.stream().noneMatch(mod ->
                            err.contains("unknown space block " + mod + ":") || err.contains("unknown material item " + mod + ":")))
                    .toList();
            h.assertTrue(structural.isEmpty(), "TWR knowledge structural errors: " + structural);
            List<String> liveness = KnowledgeLivenessValidator.validate(snap);
            h.assertTrue(liveness.isEmpty(), "TWR knowledge liveness issues: " + liveness);

            KnowledgeDefinitions.install(snap);
            KnowledgeState state = new KnowledgeState();
            KnowledgeService s = new KnowledgeService(UUID.randomUUID(), state, 1, () -> {});
            s.initialize();
            var forecast = new ResourceLocation("the_winter_rescue:weather_forecasting");
            h.assertTrue(s.hasOpenIdea() && s.researchStartStatus(forecast) == KnowledgeService.Status.LEARNABLE,
                    "a new team can study the one-day forecast even before recovering the radar");
            s.produce(KnowledgeElement.result(new ResourceLocation("the_winter_rescue:radar_forecast")), EXT);
            h.assertTrue(s.researchStartStatus(forecast) == KnowledgeService.Status.ALREADY_OWNED,
                    "recovering the radar supersedes the one-day study");
            h.assertTrue(s.hasOpenIdea() || s.hasActiveHint(), "guidance survives the prologue");
            // Radar recovery can immediately open both longer forecasts. Finish them before checking the fallback.
            for (String result : List.of("three_day_forecast", "five_day_forecast"))
                s.produce(KnowledgeElement.result(new ResourceLocation("the_winter_rescue", result)), EXT);
            h.assertTrue(!s.hasOpenIdea() && s.hasActiveHint(), "fallback hint after the last forecast: " + state.hints());
            h.assertTrue(state.hasHint("knowledge.the_winter_rescue.earthen_smelter.link.hint1"),
                    "the first hint after the prologue targets earthen_smelter: " + state.hints());
            h.assertTrue(!state.hasHint("knowledge.the_winter_rescue.fluid_transport.link.hint1")
                            && !state.hasHint("knowledge.the_winter_rescue.mechanical_saw.link.hint1"),
                    "real TWR Day 0 hint must not spoil T2 cogwheel-gated projects: " + state.hints());
            h.succeed();
        } catch (IOException e) {
            throw new RuntimeException(e);
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    static Path findCompanionKnowledge() {
        Path current = Paths.get("").toAbsolutePath().normalize();
        for (Path cursor = current; cursor != null; cursor = cursor.getParent()) {
            Path sibling = cursor.resolveSibling("TheWinterRescue");
            Path child = cursor.resolve("TheWinterRescue");
            for (Path candidate : List.of(sibling, child)) {
                Path knowledge = candidate.resolve("kubejs").resolve("data")
                    .resolve("the_winter_rescue").resolve("frostedresearch").resolve("knowledge");
                if (Files.isDirectory(knowledge)) return knowledge;
            }
        }
        return current.resolve("missing-companion");
    }

    static <T> Map<ResourceLocation, T> readDir(Path dir, Codec<T> codec) throws IOException {
        Map<ResourceLocation, T> out = new LinkedHashMap<>();
        if (!Files.isDirectory(dir)) return out;
        try (var stream = Files.walk(dir)) {
            List<Path> files = stream.filter(p -> p.toString().endsWith(".json")).sorted().toList();
            for (Path file : files) {
                String rel = dir.relativize(file).toString().replace('\\', '/');
                String path = rel.substring(0, rel.length() - 5);
                ResourceLocation id = new ResourceLocation("the_winter_rescue", path);
                String raw = Files.readString(file, StandardCharsets.UTF_8);
                T decoded = codec.parse(JsonOps.INSTANCE, JsonParser.parseString(raw))
                        .getOrThrow(false, err -> { throw new IllegalStateException(file + ": " + err); });
                out.put(id, decoded);
            }
        }
        return out;
    }
}
