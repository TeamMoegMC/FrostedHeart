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

import com.teammoeg.frostedresearch.knowledge.link.FieldCondition;
import com.teammoeg.frostedresearch.knowledge.link.LinkRule;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;

import java.util.*;

/** Builds localized journal and chat hints from the current binding, never from saved prose. */
public final class AutomaticLinkHints {
    private static final String PREFIX = "@auto_link/";
    private AutomaticLinkHints() {}

    /** Markers include the rule identity because hint strings are deduplicated across the whole team. */
    static List<String> levels(ResourceLocation rule) {
        String base = PREFIX + rule + "/";
        return List.of(base + "1", base + "2", base + "3");
    }

    /** Saved identities never double as player-facing translation keys. */
    public static boolean isGenerated(String key) {
        return key.startsWith(PREFIX);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("gui.frostedresearch.journal.auto_hint." + key, args);
    }

    /** Reveal a known starting point, then missing categories, then the actual combination. */
    static Component render(KnowledgeService service, LinkRule rule, Map<String, KnowledgeKey> matches,
                            boolean ready, int level) {
        if (rule == null) return text("unavailable");
        List<Component> known = new ArrayList<>(), missing = new ArrayList<>();
        for (var slot : rule.inputs()) {
            var key = matches.get(slot.name());
            if (key != null) {
                var element = service.describe(key);
                known.add(element.observation()
                        .map(o -> observed(o.type(), o.object()))
                        .orElseGet(() -> title(element.title(), key.kind())));
            } else if (level > 1) {
                missing.add(describe(service, slot, level >= 3));
            }
        }
        if (level == 1) return known.isEmpty() ? text("start") : text("topic", known.get(0));
        if (level == 2) return missing.isEmpty() ? text("collected") : text("category", join(missing));
        if (ready) return text("ready", join(known));
        if (missing.isEmpty()) return text("retry", join(known));
        return known.isEmpty() ? text("seek", join(missing)) : text("missing", join(known), join(missing));
    }

    private static Component join(List<Component> parts) {
        var result = Component.empty();
        for (var part : parts) {
            if (!result.getSiblings().isEmpty()) result.append(text("separator"));
            result.append(part);
        }
        return result;
    }

    private static Component title(String title, KnowledgeKey.Kind kind) {
        if (title.isBlank() || title.contains(":") && ResourceLocation.tryParse(title) != null) return category(kind);
        return title.startsWith("knowledge.") ? Component.translatableWithFallback(title, "…") : Component.translatableWithFallback(title, title);
    }

    private static Component category(KnowledgeKey.Kind kind) {
        return Component.translatable("gui.frostedresearch.journal.kind." + kind.name().toLowerCase(Locale.ROOT));
    }

    /** What fits a slot, e.g. an observation of water; only its kind when not {@code specific}. */
    static Component describe(KnowledgeService service, LinkRule.Slot slot, boolean specific) {
        if (slot.materialTag().isPresent()) {
            // Only suggest observations, never reveal unowned alternatives hidden in a material tag.
            return slot.alternatives().stream().filter(LinkRule.Slot::hasObservations).findFirst()
                    .map(s -> specific ? text("example", describe(service, s, true)) : category(KnowledgeKey.Kind.OBSERVATION))
                    .orElseGet(() -> text("record"));
        }
        if (slot.kind() != KnowledgeKey.Kind.OBSERVATION) {
            if (!specific) return category(slot.kind());
            var key = new KnowledgeKey(slot.kind(), slot.definition().orElseThrow().toString());
            return title(service.describe(key).title(), slot.kind());
        }

        Observation.Type type = slot.observationType().orElse(null);
        Component label = type == null ? category(slot.kind()) : typeName(type);
        for (var condition : slot.conditions()) {
            boolean block = condition.field().equals("block_object");
            if (!block && !condition.field().equals("object")) continue;
            var target = block ? Observation.Type.BLOCK : type;
            if (target == null) continue;
            if (!specific) return type == null && block ? text("block_or_item") : label;
            if (condition.operator() == FieldCondition.Operator.EQ) {
                var id = condition.value().flatMap(ObservationValue::text).map(ResourceLocation::tryParse);
                if (id.isPresent()) label = observed(target, id.get());
            } else if (condition.operator() == FieldCondition.Operator.TAG) {
                label = condition.tag().flatMap(tag -> example(target, tag))
                        .map(id -> text("example", observed(target, id))).orElse(label);
            }
        }
        if (!specific) return label;
        for (var condition : slot.conditions()) {
            if (condition.field().equals("temperature") && condition.value().flatMap(ObservationValue::number).isPresent()) {
                String op = switch (condition.operator()) {
                    case EQ -> "="; case NE -> "≠"; case LT -> "<"; case LTE -> "≤"; case GT -> ">"; case GTE -> "≥";
                    default -> "";
                };
                label = text("temperature", label, op, condition.value().get().number().get().toString());
            } else if (condition.operator() == FieldCondition.Operator.EQ &&
                    condition.value().flatMap(ObservationValue::text).filter("true"::equals).isPresent()) {
                if (condition.field().equals("item.filled_container")) label = text("filled_container");
                if (condition.field().equals("item.prospector_pick")) label = text("pick");
            }
        }
        return label;
    }

    private static Component typeName(Observation.Type type) {
        return text(type.name().toLowerCase(Locale.ROOT));
    }

    private static Component observed(Observation.Type type, ResourceLocation id) {
        Optional<Component> name = switch (type) {
            case ITEM -> BuiltInRegistries.ITEM.getOptional(id).map(item -> item.getDescription());
            case BLOCK -> BuiltInRegistries.BLOCK.getOptional(id).map(block -> block.getName());
            case ENTITY -> BuiltInRegistries.ENTITY_TYPE.getOptional(id).map(entity -> entity.getDescription());
        };
        return name.map(n -> text("observation", n)).orElseGet(() -> typeName(type));
    }

    private static Optional<ResourceLocation> example(Observation.Type type, ResourceLocation tag) {
        return switch (type) {
            case ITEM -> example(BuiltInRegistries.ITEM, tag);
            case BLOCK -> example(BuiltInRegistries.BLOCK, tag);
            case ENTITY -> example(BuiltInRegistries.ENTITY_TYPE, tag);
        };
    }

    private static <T> Optional<ResourceLocation> example(Registry<T> registry, ResourceLocation tag) {
        return registry.getTag(TagKey.create(registry.key(), tag)).flatMap(set -> set.stream().findFirst())
                .map(holder -> registry.getKey(holder.value()));
    }
}
