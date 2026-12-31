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

import com.teammoeg.frostedresearch.FRConfig;
import com.teammoeg.frostedresearch.knowledge.definition.BlockInteraction;
import com.teammoeg.frostedresearch.knowledge.definition.IdeaAcquisition;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeCondition;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.StageDefinition;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport;
import com.teammoeg.frostedresearch.knowledge.link.FieldCondition;
import com.teammoeg.frostedresearch.knowledge.link.LinkRule;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import javax.annotation.Nullable;
import java.util.*;
import java.util.stream.Stream;

/**
 * 快照里想法的来处，分两份。
 * <ul>
 *   <li>{@link #matched}：队伍由行为触发得到的想法，各是因哪些知识而来。存档只记「由行为触发」，没记是哪一条，所以拿想法的定义对照
 *       队伍现有的知识推出来。联络得来的想法另有联络记录，不在这里。</li>
 *   <li>{@link #defined}：编辑模式用，每个想法定义里的全部联络、触发条件、会给出它的实验复盘，和它开启的研究项目。</li>
 * </ul>
 * Where ideas come from, for the snapshot. {@link #matched} tells which of the team's knowledge led to the ideas it had
 * from its own doings: saves only keep that something triggered them, so the definition is compared with what the team
 * knows. Linked ideas have their link records instead. {@link #defined} is for the edit mode: every link, trigger and
 * experiment review that can give an idea, and the projects it opens.
 * <p>
 * NBT per idea: {@code idea}; {@code required} (terms); {@code triggers} ({@code event}, {@code terms}); and in
 * definitions also {@code links} ({@code rule}, {@code terms}, {@code optional}), {@code reviews} and
 * {@code projects} (project ids), {@code chance} and {@code bonuses} ({@code amount}, {@code terms}). A term has a
 * {@code name} (component) and an {@code icon}; a piece of knowledge also has its {@code key}, which alone is enough for
 * what the team has, and anything else a {@code detail} (the condition as the datapack writes it).
 */
final class IdeaOriginView {
    private IdeaOriginView() {
    }

    /** The knowledge behind each idea the team was struck by; what is not on record keeps its trigger as defined. */
    static ListTag matched(KnowledgeService service) {
        ListTag list = new ListTag();
        var ideas = KnowledgeDefinitions.current().ideas();
        Stream.of(service.state().archive().entries(), service.state().inbox().entries()).flatMap(entries -> entries.values().stream())
                .filter(entry -> entry.source().mechanism().equals("behavior")).forEach(entry -> {
                    KnowledgeKey idea = entry.element().key();
                    var definition = idea.kind() == KnowledgeKey.Kind.IDEA ? ideas.get(new ResourceLocation(idea.id())) : null;
                    if (definition == null) return;
                    IdeaAcquisition acquisition = definition.acquisition();
                    ListTag triggers = new ListTag();
                    for (var trigger : acquisition.triggers())
                        trigger.subject().filter(subject -> onRecord(trigger.event(), subject)).flatMap(service::matchKnowledge)
                                .ifPresent(key -> triggers.add(trigger(trigger.event(), List.of(known(key)))));
                    if (triggers.isEmpty()) acquisition.triggers().forEach(trigger -> triggers.add(trigger(service, trigger)));
                    CompoundTag tag = idea(idea);
                    tag.put("required", list(acquisition.required().stream().map(service::matchKnowledge)
                            .flatMap(Optional::stream).distinct().map(IdeaOriginView::known)));
                    tag.put("triggers", triggers);
                    list.add(tag);
                });
        return list;
    }

    /**
     * Whether a trigger's subject is a piece of knowledge rather than a thing in the world: an item merely obtained is
     * described like an observation, but no record of it need exist.
     */
    private static boolean onRecord(ResourceLocation event, KnowledgeCondition subject) {
        return subject.kind() != KnowledgeKey.Kind.OBSERVATION || event.equals(IdeaAcquisitionService.OBSERVATION_COMPLETED);
    }

    /** Every way the loaded definitions let each idea arise, and what it opens. */
    static ListTag defined(KnowledgeService service) {
        var definitions = KnowledgeDefinitions.current();
        ListTag list = new ListTag();
        Map<ResourceLocation, Set<ResourceLocation>> reviews = new HashMap<>();
        definitions.orderedProjects().forEach(project -> definitions.projects().get(project).stages().forEach(stage -> stage.experimentReview()
                .ifPresent(review -> reviews.computeIfAbsent(review.failureIdea(), ignored -> new LinkedHashSet<>()).add(project))));
        definitions.ideas().forEach((id, definition) -> {
            IdeaAcquisition acquisition = definition.acquisition();
            CompoundTag tag = idea(KnowledgeKey.idea(id));
            ListTag links = new ListTag();
            for (ResourceLocation rule : definitions.linksByOutput(id)) {
                LinkRule link = definitions.links().get(rule);
                CompoundTag entry = new CompoundTag();
                entry.putString("rule", rule.toString());
                entry.put("terms", list(link.inputs().stream().map(slot -> term(service, slot, slot.title()))));
                entry.put("optional", conditions(service, service.linkOptionalKnowledge(link)));
                links.add(entry);
            }
            tag.put("links", links);
            tag.put("reviews", ids(reviews.getOrDefault(id, Set.of())));
            tag.put("projects", ids(definitions.projectsByIdea(id)));
            tag.put("required", conditions(service, acquisition.required()));
            tag.put("triggers", list(acquisition.triggers().stream().map(trigger -> trigger(service, trigger))));
            tag.putDouble("chance", acquisition.chance().orElse(FRConfig.SERVER.knowledgeBehaviorChance.get()));
            ListTag bonuses = new ListTag();
            double each = acquisition.optionalBonus().orElse(FRConfig.SERVER.knowledgeBehaviorOptionalBonus.get());
            acquisition.optional().forEach(condition -> bonuses.add(bonus(each, conditions(service, List.of(condition)))));
            acquisition.weightedBonuses().forEach(bonus -> bonuses.add(bonus(bonus.bonus(), conditions(service,
                    Stream.concat(Stream.of(bonus.condition()), bonus.alternatives().stream()).toList()))));
            tag.put("bonuses", bonuses);
            list.add(tag);
        });
        return list;
    }

    /** What else can let a team come across a project, besides the ideas that open it: results and observations, as terms. */
    static ListTag openers(KnowledgeService service, ResourceLocation project) {
        return conditions(service, KnowledgeDefinitions.current().projects().get(project).access().stream()
                .flatMap(access -> access.discovery().stream().map(access.conditions()::get))
                .filter(condition -> condition != null && condition.kind() != KnowledgeKey.Kind.IDEA).toList());
    }

    /**
     * What the team knows that let it come across a project. Its page keeps back a condition no group discloses; the
     * relations graph still shows it, as the team has both ends of that line.
     */
    static ListTag openers(KnowledgeService.ProjectAccessEvaluation found, ResourceLocation project) {
        var access = KnowledgeDefinitions.current().projects().get(project).access();
        return list((access.isEmpty() ? found.sources().stream() : access.get().discovery().stream().map(found.witnesses()::get))
                .filter(Objects::nonNull).distinct().map(IdeaOriginView::known));
    }

    /** What a task has the team observe, or each record it asks for as evidence. */
    static ListTag observed(KnowledgeService service, ProjectRequirement task) {
        return list(Stream.concat(task.observation().stream().map(observation -> observation.condition())
                        .map(condition -> term(service, condition.slot(), condition.title())),
                task.inputs().stream().map(slot -> term(service, slot, slot.title()))));
    }

    /**
     * What a variant of a research step depends on. One that follows the course an earlier step took is named by what
     * that course depended on.
     */
    static ListTag needs(KnowledgeService service, ProjectDefinition project, StageDefinition.Variant variant) {
        ListTag needs = new ListTag();
        variant.when().ifPresent(when -> {
            needs.addAll(conditions(service, when.knowledgeAll()));
            when.tasksAll().stream().map(project::requirement).flatMap(Optional::stream).forEach(task ->
                    needs.add(thing(Component.translatableWithFallback(task.title(), task.title()), null, List.of(task.id()))));
            when.variantsAll().forEach((step, id) -> project.stage(step).stream().flatMap(stage -> stage.variants().stream())
                    .filter(earlier -> earlier.id().equals(id)).forEach(earlier -> needs.addAll(needs(service, project, earlier))));
        });
        return needs;
    }

    /** Pieces of knowledge the reader need not have. */
    static ListTag named(KnowledgeService service, Stream<KnowledgeKey> keys) {
        return list(keys.map(key -> named(service, key)));
    }

    static ListTag ids(Collection<ResourceLocation> ids) {
        return list(ids.stream().map(id -> StringTag.valueOf(id.toString())));
    }

    private static CompoundTag idea(KnowledgeKey key) {
        CompoundTag tag = new CompoundTag();
        tag.put("idea", KnowledgeState.encode(KnowledgeKey.CODEC, key));
        return tag;
    }

    private static CompoundTag bonus(double amount, ListTag terms) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("amount", amount);
        tag.put("terms", terms);
        return tag;
    }

    private static CompoundTag trigger(ResourceLocation event, List<CompoundTag> terms) {
        CompoundTag tag = new CompoundTag();
        tag.putString("event", event.toString());
        tag.put("terms", list(terms.stream()));
        return tag;
    }

    /** A trigger as defined: the thing it is about, without repeating what its verb already says. */
    private static CompoundTag trigger(KnowledgeService service, IdeaAcquisition.Trigger trigger) {
        List<CompoundTag> terms = new ArrayList<>();
        trigger.subject().ifPresent(subject -> terms.add(KnowledgeIconView.target(subject.slot())
                .map(object -> thing(object.component(), KnowledgeIconView.object(object), lines(subject.conditions())))
                .orElseGet(() -> term(service, subject.slot(), subject.title()))));
        trigger.interaction().ifPresent(interaction -> {
            terms.add(block(interaction));
            interaction.held().ifPresent(held -> terms.add(ingredient("held", held)));
            interaction.contains().ifPresent(content -> terms.add(ingredient("contains", content)));
        });
        CompoundTag tag = trigger(trigger.event(), terms);
        if (trigger.actionsPerBatch() > 1) tag.putInt("actions_per_batch", trigger.actionsPerBatch());
        return tag;
    }

    private static CompoundTag block(BlockInteraction interaction) {
        var block = interaction.block();
        var object = block.tag() ? ExperimentReport.Arg.tag("block", block.id().toString()) : ExperimentReport.Arg.block(block.id());
        List<String> detail = new ArrayList<>(List.of("block " + block));
        interaction.sneaking().ifPresent(sneaking -> detail.add("sneaking " + sneaking));
        return thing(object.component(), KnowledgeIconView.object(object), detail);
    }

    private static CompoundTag ingredient(String role, Ingredient ingredient) {
        ItemStack[] items = ingredient.getItems();
        String raw = ingredient.toJson().toString();
        Component name = items.length == 0 ? Component.literal(raw) : items.length == 1 ? items[0].getHoverName()
                : Component.translatable("gui.frostedresearch.experiment.tag.members", items[0].getHoverName(), items.length, items.length - 1);
        return thing(name, KnowledgeIconView.item(items.length == 0 ? ItemStack.EMPTY : items[0]), List.of(role + " " + raw));
    }

    private static ListTag conditions(KnowledgeService service, List<KnowledgeCondition> conditions) {
        return list(conditions.stream().map(condition -> term(service, condition.slot(), condition.title())));
    }

    /**
     * What a slot asks for, by the name its author gave it; without one, an observation is named after its object and a
     * shared material tag by its id.
     */
    private static CompoundTag term(KnowledgeService service, LinkRule.Slot slot, String title) {
        if (slot.kind() == KnowledgeKey.Kind.IDEA || slot.kind() == KnowledgeKey.Kind.RESULT)
            return named(service, new KnowledgeKey(slot.kind(), slot.definition().orElseThrow().toString()));
        if (title.isBlank() && slot.inspiration()) {
            var inspiration = KnowledgeDefinitions.current().inspirations().get(slot.definition().orElseThrow());
            title = inspiration == null ? slot.definition().get().toString() : inspiration.title();
        }
        String tag = slot.materialTag().map(id -> "#" + id).orElse("");
        Component name = !title.isBlank() ? Component.translatableWithFallback(title, title)
                : tag.isEmpty() ? AutomaticLinkHints.describe(service, slot, true) : Component.literal(tag);
        return thing(name, KnowledgeIconView.slot(slot), tag.isEmpty() ? lines(slot.conditions()) : List.of(tag));
    }

    private static List<String> lines(List<FieldCondition> conditions) {
        return conditions.stream().map(condition -> String.join(" ", condition.field(), condition.operator().name().toLowerCase(Locale.ROOT),
                condition.tag().map(tag -> "#" + tag).or(() -> condition.value().map(value -> value.text()
                        .orElseGet(() -> value.number().map(String::valueOf).orElse("")))).orElse("")).strip()).toList();
    }

    /** A piece of knowledge the team has, whose name and icon came with its entry. */
    private static CompoundTag known(KnowledgeKey key) {
        CompoundTag tag = new CompoundTag();
        tag.put("key", KnowledgeState.encode(KnowledgeKey.CODEC, key));
        return tag;
    }

    private static CompoundTag named(KnowledgeService service, KnowledgeKey key) {
        var element = service.describe(key);
        CompoundTag tag = thing(Component.translatableWithFallback(element.title(), element.title()), KnowledgeIconView.of(element), List.of());
        tag.merge(known(key));
        return tag;
    }

    private static CompoundTag thing(Component name, @Nullable CompoundTag icon, List<String> detail) {
        CompoundTag tag = new CompoundTag();
        tag.putString("name", Component.Serializer.toJson(name));
        if (icon != null) tag.put("icon", icon);
        tag.put("detail", list(detail.stream().map(StringTag::valueOf)));
        return tag;
    }

    private static ListTag list(Stream<? extends Tag> tags) {
        ListTag list = new ListTag();
        tags.forEach(list::add);
        return list;
    }
}
