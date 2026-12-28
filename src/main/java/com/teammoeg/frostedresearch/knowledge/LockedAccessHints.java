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

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler.IMultiblock;
import blusunrize.immersiveengineering.api.multiblocks.TemplateMultiblock;
import com.teammoeg.frostedresearch.ResearchHooks;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 研究锁的提示：队伍还不能用的配方、多方块、方块或工具动作，要靠什么解锁。只有队伍已经发现了产出该知识的项目时
 * 才写出知识名，否则只记一条匿名的“尚未发现的知识”，标题不会发给客户端。
 * <p>
 * What would open a recipe, multiblock, block or tool action the team cannot use yet. A requirement is named only once
 * the team has discovered a project that yields it; otherwise it stays an anonymous undiscovered need and its title is
 * never sent to the client.
 */
public final class LockedAccessHints {
    /**
     * Key of the locked-recipe list in the team knowledge view.
     */
    public static final String VIEW_KEY = "locked_recipes";

    /**
     * What opens a locked target.
     */
    public enum Kind {
        /**
         * A result of a discovered project.
         */
        RESULT,
        /**
         * A discovered project's stage that temporarily allows a recipe or multiblock until the run ends.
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
        public static final Need UNDISCOVERED = new Need(Kind.UNKNOWN, "");

        public void write(FriendlyByteBuf buffer) {
            buffer.writeEnum(kind);
            buffer.writeUtf(kind == Kind.UNKNOWN ? "" : title);
        }

        public static Need read(FriendlyByteBuf buffer) {
            Kind kind = buffer.readEnum(Kind.class);
            String title = buffer.readUtf();
            return kind == Kind.UNKNOWN ? UNDISCOVERED : new Need(kind, title);
        }
    }

    private LockedAccessHints() {
    }

    /**
     * Whether most of a multiblock already stands around the clicked block, facing any way. IE asks for permission before
     * it looks at the structure, and machines share trigger blocks: the cauldron of a fermenter would bring up the arc
     * furnace too. Parts count by their block alone, so a part turned the wrong way does not hide the hint.
     */
    public static boolean stands(IMultiblock multiblock, Level level, BlockPos clicked) {
        var parts = multiblock.getStructure(level);
        for (var rotation : Rotation.values()) for (var mirror : new Mirror[]{Mirror.NONE, Mirror.FRONT_BACK}) {
            var origin = clicked.subtract(TemplateMultiblock.getAbsoluteOffset(multiblock.getTriggerOffset(), mirror, rotation));
            long found = parts.stream().filter(part -> level.getBlockState(TemplateMultiblock.withSettingsAndOffset(origin, part.pos(),
                    mirror, rotation)).is(part.state().getBlock())).count();
            if (found * 3 >= parts.size() * 2L) return true;
        }
        return false;
    }

    /**
     * Whether a hammer blow on this side of the block would put together a machine that stands here but that the player may
     * not build yet.
     */
    public static boolean refusesMachine(Player player, BlockPos clicked, Direction side) {
        var level = player.level();
        var state = level.getBlockState(clicked);
        // IE takes a blow from above or below as one from where the player stands.
        var front = side.getAxis().isVertical() ? player.getDirection().getOpposite() : side;
        return MultiblockHandler.getMultiblocks().stream().anyMatch(multiblock -> multiblock.isBlockTrigger(state, front, level)
                && !ResearchHooks.canFormMultiblock(player, multiblock) && stands(multiblock, level, clicked));
    }

    /**
     * @param technology    the team's compiled access
     * @param knownProjects projects the team has discovered or has run, the same set the journal lists
     * @return one entry per locked managed recipe: {@code recipe} and its distinct {@code needs}
     */
    public static ListTag encodeRecipes(TechnologyAccessProjection technology, Set<ResourceLocation> knownProjects) {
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
            CompoundTag entry = new CompoundTag();
            entry.putString("recipe", recipe.toString());
            ListTag encoded = new ListTag();
            for (Need need : ordered(needs)) {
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

    /**
     * What would let the team form a multiblock it cannot form now.
     */
    public static List<Need> multiblock(KnowledgeService service, ResourceLocation multiblock) {
        Set<Need> needs = new LinkedHashSet<>(needs(service, result -> result instanceof ResearchResult.Construction construction
                && construction.multiblocks().contains(multiblock)));
        KnowledgeDefinitions.current().projects().forEach((id, project) -> {
            if (project.orderedStages().stream().anyMatch(stage -> stage.completionMultiblocks().contains(multiblock)))
                needs.add(known(service, id) ? new Need(Kind.STAGE, project.title()) : Need.UNDISCOVERED);
        });
        return ordered(needs);
    }

    /**
     * What would let the team use a block it cannot use now.
     */
    public static List<Need> block(KnowledgeService service, ResourceLocation block) {
        return needs(service, result -> result instanceof ResearchResult.Procedure procedure
                && procedure.usableBlocks().contains(block));
    }

    /**
     * What would let the team perform a tool action it cannot perform now, such as {@code prospector_pick}.
     */
    public static List<Need> toolAction(KnowledgeService service, String action) {
        return needs(service, result -> result instanceof ResearchResult.Procedure procedure
                && procedure.toolActions().contains(action));
    }

    private static List<Need> needs(KnowledgeService service, Predicate<ResearchResult> declares) {
        var definitions = KnowledgeDefinitions.current();
        Set<Need> needs = new LinkedHashSet<>();
        Map<ResourceLocation, Boolean> known = new LinkedHashMap<>();
        definitions.results().forEach((id, definition) -> {
            if (!definition.enabled() || !declares.test(definition.result())) return;
            boolean discovered = definitions.projects().entrySet().stream()
                    .anyMatch(project -> project.getValue().results().contains(id)
                            && known.computeIfAbsent(project.getKey(), key -> known(service, key)));
            needs.add(discovered ? new Need(Kind.RESULT, definition.title()) : Need.UNDISCOVERED);
        });
        return ordered(needs);
    }

    /**
     * Matches the journal: a project the team has discovered or has any run of.
     */
    private static boolean known(KnowledgeService service, ResourceLocation project) {
        return service.state().research().values().stream().anyMatch(run -> run.project().equals(project))
                || service.projectAccess(project).discovered();
    }

    /**
     * Named needs first; one anonymous need stands for every undiscovered source, or for no source at all.
     */
    private static List<Need> ordered(Set<Need> needs) {
        List<Need> ordered = new ArrayList<>();
        needs.stream().filter(need -> need.kind() != Kind.UNKNOWN).forEach(ordered::add);
        if (ordered.isEmpty() || needs.contains(Need.UNDISCOVERED)) ordered.add(Need.UNDISCOVERED);
        return List.copyOf(ordered);
    }

    private static void add(Map<ResourceLocation, Set<Need>> locked, ResourceLocation recipe, Need need) {
        Set<Need> needs = locked.get(recipe);
        if (needs != null) needs.add(need);
    }
}
