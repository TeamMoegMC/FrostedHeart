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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge;

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler.IMultiblock;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.FRSpecialDataTypes;
import com.teammoeg.frostedresearch.ResearchHooks;
import com.teammoeg.frostedresearch.api.KnowledgeDataAPI;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import com.teammoeg.frostedresearch.data.ResearchData;
import com.teammoeg.frostedresearch.data.TeamKnowledgeData;
import com.teammoeg.frostedresearch.data.TeamResearchData;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.research.Research;
import com.teammoeg.frostedresearch.research.effects.Effect;
import com.teammoeg.frostedresearch.research.effects.EffectBuilding;
import com.teammoeg.frostedresearch.research.effects.EffectCrafting;
import com.teammoeg.frostedresearch.research.effects.EffectUse;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Builds the sole access read model consumed by gameplay, machines and JEI. Server reads are cached per team and
 * rebuilt only after that team's inputs change.
 */
public final class TechnologyAccessResolver {
    /** Key for fake players and machines without an owning team. */
    private static final UUID OWNERLESS = new UUID(0, 0);
    private static final Map<UUID, Cached> CACHE = new ConcurrentHashMap<>();

    private TechnologyAccessResolver() {
    }

    public static KnowledgeProjection projectKnowledge(TeamKnowledgeData data) {
        List<KnowledgeProjection.FindingEntry> findings = new ArrayList<>();
        ResearchResultCatalog.Snapshot catalog = ResearchResultCatalog.current();
        for (var acquired : data.archive().entries().keySet()) {
            if (acquired.kind() != com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey.Kind.RESULT) continue;
            ResourceLocation resultId = new ResourceLocation(acquired.id());
            if (KnowledgeAvailability.result(resultId) instanceof ResearchResult.Finding finding)
                findings.add(new KnowledgeProjection.FindingEntry(finding.id(), finding.views(), resultSource(finding)));
        }
        return new KnowledgeProjection(findings);
    }

    public static TechnologyAccessProjection project(TeamDataHolder team) {
        return cached(team.getId(), team.getData(FRSpecialDataTypes.KNOWLEDGE_DATA),
                team.getData(FRSpecialDataTypes.RESEARCH_DATA));
    }

    public static TechnologyAccessProjection project(TeamKnowledgeData knowledge, TeamResearchData legacy) {
        ResearchResultCatalog.Snapshot catalog = ResearchResultCatalog.current();
        Set<ResourceLocation> managedRecipes = new LinkedHashSet<>(catalog.managedRecipes());
        managedRecipes.addAll(TemporaryResearchRecipes.managed());
        KnowledgeDefinitions.current().projects().values().forEach(project -> project.orderedStages().forEach(stage -> {
            managedRecipes.addAll(stage.completionRecipes());
            stage.variants().forEach(variant -> variant.completionRecipes().ifPresent(managedRecipes::addAll));
        }));
        knowledge.research().values().forEach(run -> run.stageState().visits().values().forEach(v -> managedRecipes.addAll(v.temporaryRecipes())));
        Set<ResourceLocation> managedMultiblocks = new LinkedHashSet<>(catalog.managedMultiblocks());
        Set<ResourceLocation> managedBlocks = new LinkedHashSet<>(catalog.managedBlocks());
        com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.current().results().values().forEach(definition -> {
            ResearchResult result = definition.result();
            if (result instanceof ResearchResult.Design design) managedRecipes.addAll(design.recipes());
            else if (result instanceof ResearchResult.Construction construction)
                managedMultiblocks.addAll(construction.multiblocks());
            else if (result instanceof ResearchResult.Procedure procedure)
                managedBlocks.addAll(procedure.usableBlocks());
        });
        ResearchHooks.getLockList(ResearchHooks.RECIPE_UNLOCK_LIST).forEach(recipe -> managedRecipes.add(recipe.getId()));
        ResearchHooks.getLockList(ResearchHooks.MULTIBLOCK_UNLOCK_LIST).forEach(multiblock ->
                managedMultiblocks.add(multiblock.getUniqueName()));
        ResearchHooks.getLockList(ResearchHooks.BLOCK_UNLOCK_LIST).forEach(block -> {
            ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
            if (id != null) managedBlocks.add(id);
        });

        Map<ResourceLocation, List<AccessSource>> recipeSources = new LinkedHashMap<>();
        Map<ResourceLocation, List<AccessSource>> multiblockSources = new LinkedHashMap<>();
        Map<ResourceLocation, List<AccessSource>> blockSources = new LinkedHashMap<>();
        addResultSources(knowledge, catalog, recipeSources, multiblockSources, blockSources);
        addLegacySources(legacy, recipeSources, multiblockSources, blockSources);
        var server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        for(var run:ResearchRuns.sorted(knowledge)) {
            if(!run.open() || ResearchRuns.standby(knowledge,run) || LegacyResearchBridge.completedCredit(legacy,run.project())) continue;
            var project=KnowledgeDefinitions.current().projects().get(run.project());
            if(project==null) continue;
            run.stageState().visits().forEach((stageId,visit) -> project.stage(stageId).ifPresent(stage -> {
                if(!visit.ready() || !ResearchStages.availableVisit(run,stageId)) return;
                var declaredRecipes=stage.completionRecipesFor(visit.variant());
                for(var recipe:visit.temporaryRecipes()) if(declaredRecipes.contains(recipe) && server!=null && server.getRecipeManager().byKey(recipe).isPresent())
                    add(recipeSources,recipe,new AccessSource.TemporaryResearchSource(run.project(),run.id(),stageId));
            }));
        }
        return TechnologyAccessProjection.create(managedRecipes, managedMultiblocks, managedBlocks,
                recipeSources, multiblockSources, blockSources);
    }

    public static boolean hasFinding(UUID teamId, ResourceLocation findingId) {
        return KnowledgeDataAPI.getData(teamId)
                .map(data -> projectKnowledge(data.get()).hasFinding(findingId)).orElse(false);
    }

    public static boolean isRecipeUnlocked(UUID teamId, ResourceLocation recipeId) {
        return projection(teamId).recipe(recipeId).allowed();
    }

    public static boolean canFormMultiblock(UUID teamId, ResourceLocation multiblockId) {
        return projection(teamId).multiblock(multiblockId).allowed();
    }

    public static boolean canUseBlock(UUID teamId, ResourceLocation blockId) {
        return projection(teamId).block(blockId).allowed();
    }

    public static TechnologyAccessProjection projection(UUID teamId) {
        TeamDataHolder holder = teamId == null ? null : CTeamDataManager.INSTANCE.get(teamId);
        return holder == null ? cached(OWNERLESS, null, null) : project(holder);
    }

    /** Called with every {@link TeamResearchService#sync} mark, which also covers legacy grants and resets. */
    public static void invalidate(UUID teamId) {
        CACHE.remove(teamId);
    }

    /** Called when lock lists or research definitions are rebuilt, or legacy progress is reconciled after a reload. */
    public static void invalidateAll() {
        CACHE.clear();
    }

    private static TechnologyAccessProjection cached(UUID key, TeamKnowledgeData knowledge, TeamResearchData legacy) {
        Cached cached = CACHE.get(key);
        if (cached != null && cached.current(knowledge, legacy)) return cached.projection();
        cached = Cached.build(knowledge, legacy);
        // A marked team can be part-way through an operation (a repeatable research resets right after its grant),
        // so its reads stay exact until the end-of-tick flush settles the change.
        if (!TeamResearchService.pending(key)) CACHE.put(key, cached);
        return cached.projection();
    }

    private static void addResultSources(TeamKnowledgeData knowledge, ResearchResultCatalog.Snapshot catalog,
            Map<ResourceLocation, List<AccessSource>> recipeSources,
            Map<ResourceLocation, List<AccessSource>> multiblockSources,
            Map<ResourceLocation, List<AccessSource>> blockSources) {
        for (var key : knowledge.archive().entries().keySet()) {
            if (key.kind() != com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey.Kind.RESULT) continue;
            ResearchResult result = KnowledgeAvailability.result(new ResourceLocation(key.id()));
            if (result instanceof ResearchResult.Design design)
                design.recipes().forEach(target -> add(recipeSources, target, resultSource(result)));
            else if (result instanceof ResearchResult.Construction construction)
                construction.multiblocks().forEach(target -> add(multiblockSources, target, resultSource(result)));
            else if (result instanceof ResearchResult.Procedure procedure)
                procedure.usableBlocks().forEach(target -> add(blockSources, target, resultSource(result)));
        }
    }

    private static void addLegacySources(TeamResearchData legacy,
            Map<ResourceLocation, List<AccessSource>> recipeSources,
            Map<ResourceLocation, List<AccessSource>> multiblockSources,
            Map<ResourceLocation, List<AccessSource>> blockSources) {
        for (Research research : FHResearch.getAllResearch()) {
            ResearchData state = legacy.getExistingData(research).orElse(null);
            if (state == null) continue;
            if (!state.isCompleted()) continue;
            for (Effect effect : research.getEffects()) {
                if (!state.isEffectGranted(effect)) continue;
                AccessSource source = new AccessSource.LegacySource(research.getId(), effect.getNonce());
                if (effect instanceof EffectCrafting crafting) {
                    for (ResourceLocation rl : crafting.getUnlocks()) add(recipeSources, rl, source);
                } else if (effect instanceof EffectBuilding building) {
                    IMultiblock multiblock = building.getMultiblock();
                    if (multiblock != null) add(multiblockSources, multiblock.getUniqueName(), source);
                } else if (effect instanceof EffectUse use) {
                    for (Block block : use.getBlocks()) {
                        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
                        if (id != null) add(blockSources, id, source);
                    }
                }
            }
        }
    }

    private static AccessSource.ResultSource resultSource(ResearchResult result) {
        var entry = ResearchResultCatalog.current().result(result.id());
        return new AccessSource.ResultSource(entry == null ? result.id() : entry.topicId(), result.type(), result.id());
    }
    private static AccessSource.ResultSource resultSource(ResearchResultCatalog.ResultEntry entry) {
        return new AccessSource.ResultSource(entry.topicId(), entry.result().type(), entry.result().id());
    }

    private static void add(Map<ResourceLocation, List<AccessSource>> sources,
            ResourceLocation target, AccessSource source) {
        List<AccessSource> values = sources.computeIfAbsent(target, ignored -> new ArrayList<>());
        if (!values.contains(source)) values.add(source);
    }

    /**
     * A projection with the inputs it was built from. Catalogue and definition installs replace their snapshots and
     * every knowledge mutation bumps the state revision, so those changes need no explicit invalidation.
     */
    private record Cached(TechnologyAccessProjection projection, TeamKnowledgeData knowledge, long revision,
                          TeamResearchData legacy, ResearchResultCatalog.Snapshot catalog,
                          KnowledgeDefinitions.Snapshot definitions) {
        static Cached build(TeamKnowledgeData knowledge, TeamResearchData legacy) {
            // Inputs are read before building, so a change during the build fails the next current() check.
            ResearchResultCatalog.Snapshot catalog = ResearchResultCatalog.current();
            KnowledgeDefinitions.Snapshot definitions = KnowledgeDefinitions.current();
            long revision = knowledge == null ? 0 : knowledge.mutationRevision();
            TechnologyAccessProjection projection = knowledge == null
                    ? project(new TeamKnowledgeData(), new TeamResearchData()) : project(knowledge, legacy);
            return new Cached(projection, knowledge, revision, legacy, catalog, definitions);
        }

        boolean current(TeamKnowledgeData knowledge, TeamResearchData legacy) {
            return this.knowledge == knowledge && this.legacy == legacy
                    && (knowledge == null || revision == knowledge.mutationRevision())
                    && catalog == ResearchResultCatalog.current() && definitions == KnowledgeDefinitions.current();
        }
    }
}
