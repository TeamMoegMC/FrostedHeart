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

import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 队伍仍无法使用的受管配方，以及每个配方要靠什么解锁。只有队伍已经发现了产出该知识的项目时才写出知识名，
 * 否则只记一条匿名的“尚未发现的知识”，标题不会发给客户端。
 * <p>
 * The managed recipes a team still cannot use and what would open each one. A requirement is named only once the team
 * has discovered a project that yields it; otherwise it stays an anonymous undiscovered need and its title is never
 * sent to the client.
 */
public final class LockedRecipeHints {
    /**
     * Key of the hint list in the team knowledge view.
     */
    public static final String VIEW_KEY = "locked_recipes";

    /**
     * What opens a locked recipe.
     */
    public enum Kind {
        /**
         * A Design result of a discovered project.
         */
        RESULT,
        /**
         * A discovered project's stage that temporarily allows the recipe while the run is at that stage.
         */
        STAGE,
        /**
         * Anything the team has not discovered yet, including targets with no knowledge source at all.
         */
        UNKNOWN;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Kind byId(String id) {
            for (Kind kind : values()) if (kind.id().equals(id)) return kind;
            return UNKNOWN;
        }
    }

    public record Need(Kind kind, String title) {
        static final Need UNDISCOVERED = new Need(Kind.UNKNOWN, "");
    }

    private LockedRecipeHints() {
    }

    /**
     * @param technology    the team's compiled access
     * @param knownProjects projects the team has discovered or has run, the same set the journal lists
     * @return one entry per locked managed recipe: {@code recipe} and its distinct {@code needs}
     */
    public static ListTag encode(TechnologyAccessProjection technology, Set<ResourceLocation> knownProjects) {
        Map<ResourceLocation, Set<Need>> locked = new LinkedHashMap<>();
        for (ResourceLocation recipe : technology.managedRecipes())
            if (!technology.recipe(recipe).allowed()) locked.put(recipe, new LinkedHashSet<>());
        ListTag list = new ListTag();
        if (locked.isEmpty()) return list;

        var definitions = KnowledgeDefinitions.current();
        Set<ResourceLocation> knownResults = new HashSet<>();
        definitions.projects().forEach((id, project) -> {
            if (knownProjects.contains(id)) knownResults.addAll(project.results());
        });
        definitions.results().forEach((id, definition) -> {
            if (!definition.enabled() || !(definition.result() instanceof ResearchResult.Design design)) return;
            Need need = knownResults.contains(id) ? new Need(Kind.RESULT, definition.title()) : Need.UNDISCOVERED;
            for (ResourceLocation recipe : design.recipes()) add(locked, recipe, need);
        });
        definitions.projects().forEach((id, project) -> {
            Need need = knownProjects.contains(id) ? new Need(Kind.STAGE, project.title()) : Need.UNDISCOVERED;
            project.orderedStages().forEach(stage -> {
                Set<ResourceLocation> recipes = new LinkedHashSet<>(stage.completionRecipes());
                stage.variants().forEach(variant -> variant.completionRecipes().ifPresent(recipes::addAll));
                for (ResourceLocation recipe : recipes) add(locked, recipe, need);
            });
        });

        locked.forEach((recipe, needs) -> {
            // Named needs first; one anonymous line stands for every undiscovered source of this recipe.
            Set<Need> ordered = new LinkedHashSet<>();
            needs.stream().filter(need -> need.kind() != Kind.UNKNOWN).forEach(ordered::add);
            if (ordered.isEmpty() || needs.contains(Need.UNDISCOVERED)) ordered.add(Need.UNDISCOVERED);
            CompoundTag entry = new CompoundTag();
            entry.putString("recipe", recipe.toString());
            ListTag encoded = new ListTag();
            for (Need need : ordered) {
                CompoundTag tag = new CompoundTag();
                tag.putString("kind", need.kind().id());
                if (need.kind() != Kind.UNKNOWN) tag.putString("title", need.title());
                encoded.add(tag);
            }
            entry.put("needs", encoded);
            list.add(entry);
        });
        return list;
    }

    private static void add(Map<ResourceLocation, Set<Need>> locked, ResourceLocation recipe, Need need) {
        Set<Need> needs = locked.get(recipe);
        if (needs != null) needs.add(need);
    }
}
