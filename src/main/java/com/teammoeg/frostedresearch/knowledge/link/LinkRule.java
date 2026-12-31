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
package com.teammoeg.frostedresearch.knowledge.link;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeCondition;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/**
 * 数据包联络规则。必需知识通过桌面槽位绑定互异知识身份，顺序不参与规则语义。
 * 辅助知识从档案判定，省略时继承目标想法的行为辅助条件。
 */
public record LinkRule(List<Slot> inputs, List<CrossCondition> conditions, ResourceLocation output,
                       List<String> hints, Optional<List<KnowledgeCondition>> optionalKnowledge, List<TagRequirement> tagRequirements, boolean inspirationOutput) {
    public record Output(String kind, ResourceLocation definition) {
        public static final Codec<Output> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.comapFlatMap(kind -> kind.equals("idea") || kind.equals("inspiration") ? DataResult.success(kind)
                        : DataResult.error(() -> "Link output must be idea or inspiration"), kind -> kind).fieldOf("kind").forGetter(Output::kind),
                ResourceLocation.CODEC.fieldOf("definition").forGetter(Output::definition)
        ).apply(i, Output::new));
    }
    public static final Codec<LinkRule> CODEC = RecordCodecBuilder.create(i -> i.group(
            Slot.CODEC.listOf().fieldOf("inputs").forGetter(LinkRule::inputs),
            CrossCondition.CODEC.listOf().optionalFieldOf("conditions", List.of()).forGetter(LinkRule::conditions),
            Codec.either(ResourceLocation.CODEC, Output.CODEC).fieldOf("output")
                    .forGetter(r -> r.inspirationOutput() ? Either.right(new Output("inspiration", r.output())) : Either.left(r.output())),
            Codec.STRING.listOf().optionalFieldOf("hints", List.of()).forGetter(LinkRule::hints),
            KnowledgeKey.strictOptionalField(KnowledgeCondition.CODEC.listOf(), "optional_knowledge").forGetter(LinkRule::optionalKnowledge),
            KnowledgeKey.strictOptionalField(Codec.unboundedMap(ResourceLocation.CODEC, KnowledgeElementsTags.COUNT_CODEC), "tag_requirements")
                    .forGetter(r -> r.tagRequirements().isEmpty() ? Optional.empty() : Optional.of(r.tagThresholds()))
    ).apply(i, (inputs, conditions, output, hints, optional, counts) ->
            new LinkRule(inputs, conditions, output.map(id -> id, Output::definition), hints, optional, counts.orElse(Map.of()).entrySet().stream()
                    .map(e -> new TagRequirement(e.getKey(), e.getValue(), List.of())).toList(), output.map(id -> false, value -> value.kind().equals("inspiration")))));

    public LinkRule {
        tagRequirements = List.copyOf(tagRequirements);
        inputs = List.copyOf(inputs);
        conditions = List.copyOf(conditions);
        hints = List.copyOf(hints);
        optionalKnowledge = optionalKnowledge.map(List::copyOf);
    }

    public LinkRule(List<Slot> inputs, List<CrossCondition> conditions, ResourceLocation output, List<String> hints,
                    Optional<List<KnowledgeCondition>> optional, List<TagRequirement> requirements) {
        this(inputs, conditions, output, hints, optional, requirements, false);
    }
    /** A tag's inspiration alternatives make the whole recipe manual-only. */
    public boolean manualOnly() { return inspirationOutput || inputs.stream().anyMatch(Slot::hasInspirations); }

    /** Only ordinary idea links with actual archive inputs can explain a missing record. */
    public boolean supportsAutomaticHints() { return !inputs.isEmpty() && !manualOnly(); }

    private Map<ResourceLocation, Integer> tagThresholds() {
        Map<ResourceLocation, Integer> thresholds = new LinkedHashMap<>();
        tagRequirements.forEach(requirement -> thresholds.put(requirement.tag(), requirement.value()));
        return thresholds;
    }

    /** Existing link definitions have no quantity thresholds. */
    public LinkRule(List<Slot> inputs, List<CrossCondition> conditions, ResourceLocation output, List<String> hints,
                    Optional<List<KnowledgeCondition>> optional) {
        this(inputs, conditions, output, hints, optional, List.of());
    }

    /** Thresholds count only actual bound recipe inputs, not optional background knowledge. */
    public boolean countsMatch(Collection<KnowledgeElement> inputs, TagLookup tags) {
        return tagRequirements.stream().allMatch(requirement -> requirement.matches(inputs, tags));
    }

    /** A threshold over the sum of one shared tag's contributions from distinct input identities. */
    public record TagRequirement(ResourceLocation tag, int value, List<Slot> members) {
        public TagRequirement { members = List.copyOf(members); }
        public TagRequirement resolve(Map<ResourceLocation, List<Slot>> tags) {
            return new TagRequirement(tag, value, tags.getOrDefault(tag, List.of()));
        }
        public long contribution(KnowledgeElement element, TagLookup tags) {
            // Overlapping predicates describe alternatives, not multiple copies of the same tag.
            return members.stream().filter(member -> member.matches(element, tags)).mapToInt(Slot::amount).max().orElse(0);
        }
        public boolean matches(Collection<KnowledgeElement> inputs, TagLookup tags) {
            Map<KnowledgeKey, KnowledgeElement> unique = new HashMap<>();
            inputs.forEach(element -> unique.putIfAbsent(element.key(), element));
            long total = unique.values().stream().mapToLong(element -> contribution(element, tags)).sum();
            return total >= value;
        }
    }

    /** Omitted route prerequisites retain existing datapack behavior. Explicit [] means none. */
    public LinkRule(List<Slot> inputs, List<CrossCondition> conditions, ResourceLocation output, List<String> hints) {
        this(inputs, conditions, output, hints, Optional.empty());
    }

    public LinkRule(List<Slot> inputs, List<CrossCondition> conditions, ResourceLocation output) {
        this(inputs, conditions, output, List.of());
    }

    public SlotPattern pattern() {
        return new SlotPattern(inputs, conditions);
    }

    public List<String> validate() {
        List<String> errors = new ArrayList<>();
        if (inputs.size() > 5) errors.add("Link rules allow 0 to 5 explicitly declared input slots");
        if (conditions.size() > 5) errors.add("Link rules allow at most 5 cross conditions");
        validateBindings(inputs, conditions, errors);
        optionalKnowledge.ifPresent(conditions -> conditions.forEach(c -> c.validate(errors)));
        return errors;
    }

    /**
     * Slot names, slot conditions and cross conditions, shared with research evidence. Returns the slots by name.
     */
    public static Map<String, Slot> validateBindings(List<Slot> inputs, List<CrossCondition> conditions, List<String> errors) {
        Map<String, Slot> names = new LinkedHashMap<>();
        for (Slot slot : inputs) {
            if (slot.name.isBlank() || names.putIfAbsent(slot.name, slot) != null)
                errors.add("Empty or duplicate slot name: " + slot.name);
            slot.validate(errors);
            if (slot.amount() != 1) errors.add("count belongs to material tag members, not input slots");
        }
        for (CrossCondition condition : conditions) condition.validate(names, errors);
        return names;
    }

    /**
     * A direct knowledge predicate or an OR over a resolved shared material tag.
     *
     * @param title 作者给这份材料写的名字，可以是文本键；没写为空，不参与匹配 / the author's name for the material, a translation key or
     *              plain text; empty when none is written, and never part of the match
     */
    public record Slot(String name, KnowledgeKey.Kind kind, Optional<ResourceLocation> definition,
                       Optional<Observation.Type> observationType, List<FieldCondition> conditions,
                       Optional<ResourceLocation> materialTag, List<Slot> alternatives, int amount, boolean inspiration,
                       String title) {
        private static final Codec<Slot> RAW_CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Slot::name),
                KnowledgeKey.strictOptionalField(Codec.STRING.comapFlatMap(k -> Set.of("observation", "idea", "result", "inspiration").contains(k) ? DataResult.success(k) : DataResult.error(() -> "Unknown material kind " + k), k -> k), "kind")
                        .forGetter(s -> s.inspiration() ? Optional.of("inspiration") : Optional.ofNullable(s.kind()).map(k -> k.name().toLowerCase(java.util.Locale.ROOT))),
                KnowledgeKey.strictOptionalField(ResourceLocation.CODEC, "definition").forGetter(Slot::definition),
                KnowledgeKey.strictOptionalField(KnowledgeKey.enumCodec(Observation.Type.class), "observation_type").forGetter(Slot::observationType),
                KnowledgeKey.strictOptionalField(FieldCondition.CODEC.listOf(), "conditions")
                        .forGetter(s -> s.conditions().isEmpty() ? Optional.empty() : Optional.of(s.conditions())),
                KnowledgeKey.strictOptionalField(ResourceLocation.CODEC, "tag").forGetter(Slot::materialTag),
                KnowledgeKey.strictOptionalField(KnowledgeElementsTags.COUNT_CODEC, "count")
                        .forGetter(s -> s.amount() == 1 ? Optional.empty() : Optional.of(s.amount())),
                Codec.STRING.optionalFieldOf("title", "").forGetter(Slot::title)
        ).apply(i, (name, kind, definition, type, conditions, tag, count, title) ->
                new Slot(name, kind.filter(k -> !k.equals("inspiration")).map(k -> KnowledgeKey.Kind.valueOf(k.toUpperCase(java.util.Locale.ROOT))).orElse(null), definition, type, conditions.orElse(List.of()), tag, List.of(), count.orElse(1), kind.filter("inspiration"::equals).isPresent(), title)));
        public static final Codec<Slot> CODEC = RAW_CODEC.flatXmap(Slot::checked, Slot::checked);

        private static DataResult<Slot> checked(Slot slot) {
            List<String> errors = new ArrayList<>();
            slot.validate(errors);
            return errors.isEmpty() ? DataResult.success(slot) : DataResult.error(() -> String.join("; ", errors));
        }

        /** Existing direct predicates retain their source and data format. */
        public Slot(String name, KnowledgeKey.Kind kind, Optional<ResourceLocation> definition,
                    Optional<Observation.Type> observationType, List<FieldCondition> conditions) {
            this(name, kind, definition, observationType, conditions, Optional.empty(), List.of());
        }

        /** A resolved tag selector defaults to unit weight outside tag definitions. */
        public Slot(String name, KnowledgeKey.Kind kind, Optional<ResourceLocation> definition,
                    Optional<Observation.Type> observationType, List<FieldCondition> conditions,
                    Optional<ResourceLocation> materialTag, List<Slot> alternatives) {
            this(name, kind, definition, observationType, conditions, materialTag, alternatives, 1);
        }

        public Slot(String name, KnowledgeKey.Kind kind, Optional<ResourceLocation> definition,
                    Optional<Observation.Type> observationType, List<FieldCondition> conditions,
                    Optional<ResourceLocation> tag, List<Slot> alternatives, int amount) {
            this(name, kind, definition, observationType, conditions, tag, alternatives, amount, false);
        }

        /** Slots made in code carry no author's name. */
        public Slot(String name, KnowledgeKey.Kind kind, Optional<ResourceLocation> definition,
                    Optional<Observation.Type> observationType, List<FieldCondition> conditions,
                    Optional<ResourceLocation> tag, List<Slot> alternatives, int amount, boolean inspiration) {
            this(name, kind, definition, observationType, conditions, tag, alternatives, amount, inspiration, "");
        }
        public boolean hasInspirations() { return inspiration || alternatives.stream().anyMatch(Slot::hasInspirations); }
        public boolean matchesInspiration(ResourceLocation id) {
            return materialTag.isPresent() ? alternatives.stream().anyMatch(s -> s.matchesInspiration(id)) : inspiration && definition.filter(id::equals).isPresent();
        }
        public int inspirationContribution(ResourceLocation id) {
            return materialTag.isPresent() ? alternatives.stream().filter(s -> s.matchesInspiration(id)).mapToInt(Slot::amount).max().orElse(0)
                    : matchesInspiration(id) ? amount : 0;
        }
        public Slot withAmount(int amount) {
            return new Slot(name, kind, definition, observationType, conditions, materialTag, alternatives, amount, inspiration, title);
        }

        public int contribution(KnowledgeElement element, TagLookup tags) {
            return materialTag.isPresent() ? alternatives.stream().filter(slot -> slot.matches(element, tags))
                    .mapToInt(Slot::amount).max().orElse(0) : matches(element, tags) ? amount : 0;
        }

        public Slot {
            conditions = List.copyOf(conditions);
            alternatives = List.copyOf(alternatives);
        }

        /** Resolve against the candidate snapshot, never against mutable global definitions. */
        public Slot resolve(Map<ResourceLocation, List<Slot>> tags) {
            return materialTag.isEmpty() ? this : new Slot(name, kind, definition, observationType, conditions,
                    materialTag, tags.getOrDefault(materialTag.get(), List.of()), amount, inspiration, title);
        }

        /** Frontier checks may seek observations, but need one reachable alternative for a shared tag. */
        public boolean nonObservationPrerequisitesMet(Set<KnowledgeKey> known) {
            if (inspiration) return false;
            if (materialTag.isPresent()) return alternatives.stream().anyMatch(slot -> slot.nonObservationPrerequisitesMet(known));
            return kind == KnowledgeKey.Kind.OBSERVATION
                    || definition.map(id -> known.contains(new KnowledgeKey(kind, id.toString()))).orElse(false);
        }

        public boolean hasObservations() {
            return kind == KnowledgeKey.Kind.OBSERVATION || alternatives.stream().anyMatch(Slot::hasObservations);
        }

        public boolean matches(KnowledgeElement element, TagLookup tags) {
            if (materialTag.isPresent()) return alternatives.stream().anyMatch(slot -> slot.matches(element, tags));
            if (inspiration || element.key().kind() != kind) return false;
            if (kind != KnowledgeKey.Kind.OBSERVATION)
                return definition.map(id -> id.toString().equals(element.key().id())).orElse(false);
            return element.observation().filter(o -> observationType.map(t -> t == o.type()).orElse(true))
                    .filter(o -> conditions.stream().allMatch(c -> c.matches(o, tags))).isPresent();
        }

        public void validate(List<String> errors) {
            if (amount < 1) errors.add("Material tag contribution count must be positive");
            if (materialTag.isPresent()) {
                if (inspiration || kind != null || definition.isPresent() || observationType.isPresent() || !conditions.isEmpty())
                    errors.add("Material tag slots cannot also declare a direct knowledge predicate");
            } else if (inspiration) {
                if (definition.isEmpty() || observationType.isPresent() || !conditions.isEmpty()) errors.add("Inspiration requires only definition");
            } else if (kind == null) errors.add("Slot requires kind or tag");
            else if (kind == KnowledgeKey.Kind.OBSERVATION) {
                if (definition.isPresent()) errors.add("Observation slots cannot reference a knowledge definition");
                for (FieldCondition c : conditions) c.validate(observationType, errors);
            } else if (definition.isEmpty() || observationType.isPresent() || !conditions.isEmpty())
                errors.add("Idea/result slots require definition and cannot read observation fields");
        }
    }

    public record CrossCondition(Kind kind, String left, String field, String right, String rightField,
                                 FieldCondition.Operator operator, Optional<Double> value) {
        public enum Kind {COMPARE, DISTANCE}

        public static final Codec<CrossCondition> CODEC = RecordCodecBuilder.create(i -> i.group(
                KnowledgeKey.enumCodec(Kind.class).fieldOf("kind").forGetter(CrossCondition::kind),
                Codec.STRING.fieldOf("left").forGetter(CrossCondition::left),
                Codec.STRING.optionalFieldOf("field", "").forGetter(CrossCondition::field),
                Codec.STRING.fieldOf("right").forGetter(CrossCondition::right),
                Codec.STRING.optionalFieldOf("right_field", "").forGetter(CrossCondition::rightField),
                KnowledgeKey.enumCodec(FieldCondition.Operator.class).fieldOf("operator").forGetter(CrossCondition::operator),
                Codec.DOUBLE.optionalFieldOf("value").forGetter(CrossCondition::value)
        ).apply(i, CrossCondition::new));

        public boolean matches(Map<String, KnowledgeElement> bindings) {
            KnowledgeElement a = bindings.get(left), b = bindings.get(right);
            if (a == null || b == null) return true; // Defer until both referenced slots are bound.
            if (a.observation().isEmpty() || b.observation().isEmpty()) return false;
            Observation oa = a.observation().get(), ob = b.observation().get();
            if (kind == Kind.COMPARE) return FieldCondition.compare(oa.value(field), ob.value(otherField()), operator);
            if (!FieldCondition.compare(oa.value("dimension"), ob.value("dimension"), FieldCondition.Operator.EQ))
                return false;
            double squared = 0;
            for (String axis : List.of("x", "y", "z")) {
                var x = oa.value(axis);
                var y = ob.value(axis);
                if (!x.known() || !y.known() || x.number().isEmpty() || y.number().isEmpty()) return false;
                double d = x.number().get() - y.number().get();
                squared += d * d;
            }
            return value.isPresent() && FieldCondition.compare(ObservationValue.known(Math.sqrt(squared)), ObservationValue.known(value.get()), operator);
        }

        public String otherField() {
            return rightField.isEmpty() ? field : rightField;
        }

        /** The operator as {@code slot} has to meet it: a comparison turns around for the right slot, a distance does not. */
        public FieldCondition.Operator operatorFor(String slot) {
            if (kind == Kind.DISTANCE || slot.equals(left)) return operator;
            return switch (operator) {
                case LT -> FieldCondition.Operator.GT;
                case LTE -> FieldCondition.Operator.GTE;
                case GT -> FieldCondition.Operator.LT;
                case GTE -> FieldCondition.Operator.LTE;
                default -> operator;
            };
        }

        public Set<String> fieldsRead() {
            return kind == Kind.DISTANCE ? Set.of("dimension", "x", "y", "z") : Set.copyOf(List.of(field, otherField()));
        }

        void validate(Map<String, Slot> slots, List<String> errors) {
            Slot a = slots.get(left), b = slots.get(right);
            if (a == null || b == null) {
                errors.add("Cross condition references an unknown slot");
                return;
            }
            if (a.kind != KnowledgeKey.Kind.OBSERVATION || b.kind != KnowledgeKey.Kind.OBSERVATION) {
                errors.add("Cross field conditions require observation slots");
                return;
            }
            if (operator == FieldCondition.Operator.EXISTS || operator == FieldCondition.Operator.UNKNOWN || operator == FieldCondition.Operator.NOT_APPLICABLE || operator == FieldCondition.Operator.TAG)
                errors.add("Cross conditions require a comparison operator");
            if (kind == Kind.DISTANCE) {
                if (value.filter(v -> Double.isFinite(v) && v >= 0).isEmpty())
                    errors.add("Distance requires a finite nonnegative value");
                if (!field.isEmpty() || !rightField.isEmpty())
                    errors.add("Distance reads world coordinates, not a declared field");
                return;
            }
            if (value.isPresent()) errors.add("Field comparison reads the other input, not a constant value");
            var at = ObservationFields.type(field);
            var bt = ObservationFields.type(otherField());
            if (at.isEmpty() || bt.isEmpty() || at.get() != bt.get())
                errors.add("Cross condition fields have unknown or incompatible types");
            else if (operator != FieldCondition.Operator.EQ && operator != FieldCondition.Operator.NE && at.get() != ObservationValue.ValueType.NUMBER)
                errors.add("Ordered cross comparison requires numeric fields");
            if (a.observationType.isPresent() && !ObservationFields.applies(field, a.observationType.get())
                    || b.observationType.isPresent() && !ObservationFields.applies(otherField(), b.observationType.get()))
                errors.add("Cross condition reads an inapplicable field");
        }
    }
}
