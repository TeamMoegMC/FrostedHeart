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

import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeCondition;
import net.minecraft.resources.ResourceLocation;

import java.util.*;
import java.util.function.Predicate;

/**
 * 完整无序匹配；先绑定候选最少的槽位，每一步及时判定可求值的跨输入条件。
 */
public final class LinkMatcher {
    private LinkMatcher() {
    }

    /**
     * Match as many slots as possible to distinct archive entries for progressive hints.
     * Reassign an earlier, broader match when a later slot needs that particular entry.
     * Cross conditions and tag totals still require the complete matcher.
     */
    public static Map<String, KnowledgeKey> partial(List<KnowledgeElement> pool, List<LinkRule.Slot> slots, TagLookup tags) {
        Map<KnowledgeKey, LinkRule.Slot> used = new LinkedHashMap<>();
        for (var slot : slots) assign(slot, pool, tags, used, new HashSet<>());
        Map<String, KnowledgeKey> matches = new LinkedHashMap<>();
        used.forEach((key, slot) -> matches.put(slot.name(), key));
        return Map.copyOf(matches);
    }

    private static boolean assign(LinkRule.Slot slot, List<KnowledgeElement> pool, TagLookup tags,
                                  Map<KnowledgeKey, LinkRule.Slot> used, Set<KnowledgeKey> visited) {
        for (var element : pool) {
            var key = element.key();
            if (visited.contains(key) || !slot.matches(element, tags)) continue;
            var previous = used.get(key);
            if (previous != null) {
                visited.add(key);
                if (!assign(previous, pool, tags, used, visited)) continue;
            }
            used.put(key, slot);
            return true;
        }
        return false;
    }

    public record Match(ResourceLocation ruleId, LinkRule rule, Map<String, KnowledgeKey> bindings) {
        public Match {
            bindings = Map.copyOf(bindings);
        }
    }

    public static List<Match> match(List<KnowledgeElement> selected, Map<ResourceLocation, LinkRule> rules) {
        return match(selected, rules, TagLookup.SERVER);
    }

    public static List<Match> match(List<KnowledgeElement> selected, Map<ResourceLocation, LinkRule> rules, TagLookup tags) {
        if (selected.size() > 5 || selected.stream().map(KnowledgeElement::key).distinct().count() != selected.size())
            return List.of();
        return search(selected, rules, tags, true, Integer.MAX_VALUE, Integer.MAX_VALUE);
    }

    /**
     * 为居民思考寻找每条规则的一个实际组合，直接剪枝槽位候选而非遍历全档案组合。
     */
    public static List<Match> candidates(List<KnowledgeElement> archive, Map<ResourceLocation, LinkRule> rules, int limit) {
        return candidates(archive, rules, limit, TagLookup.SERVER);
    }

    public static List<Match> candidates(List<KnowledgeElement> archive, Map<ResourceLocation, LinkRule> rules, int limit, TagLookup tags) {
        return candidates(archive, rules, limit, tags, Integer.MAX_VALUE);
    }

    /**
     * 同上，但每条规则的回溯至多尝试 {@code steps} 个候选；超出预算的规则视为没有组合。
     * As above, but each rule's backtracking tries at most {@code steps} candidates; a rule that exhausts its budget
     * yields no combination.
     */
    public static List<Match> candidates(List<KnowledgeElement> archive, Map<ResourceLocation, LinkRule> rules, int limit, TagLookup tags, int steps) {
        if (limit <= 0) return List.of();
        Map<KnowledgeKey, KnowledgeElement> unique = new LinkedHashMap<>();
        archive.forEach(element -> unique.putIfAbsent(element.key(), element));
        return search(List.copyOf(unique.values()), rules, tags, false, limit, steps);
    }

    /**
     * 所选元素恰好各占一个槽位时的绑定。 / The binding that places every selected element in exactly one slot.
     */
    public static Optional<Map<String, KnowledgeElement>> bindExact(List<KnowledgeElement> selected, SlotPattern pattern, TagLookup tags) {
        if (selected.size() != pattern.inputs().size() || selected.stream().map(KnowledgeElement::key).distinct().count() != selected.size())
            return Optional.empty();
        return bind(selected, pattern, tags, Integer.MAX_VALUE);
    }

    /** Fill every required slot, allowing only declared optional knowledge among the unused selections. */
    public static Optional<Map<String, KnowledgeElement>> bindWithOptional(List<KnowledgeElement> selected,
            SlotPattern pattern, List<KnowledgeCondition> optional, TagLookup tags) {
        return bindWithOptional(selected, pattern, optional, tags, binding -> true);
    }

    /** Rechecks rule-level count thresholds while backtracking, not after choosing one binding. */
    public static Optional<Map<String, KnowledgeElement>> bindWithOptional(List<KnowledgeElement> selected,
            SlotPattern pattern, List<KnowledgeCondition> optional, TagLookup tags,
            Predicate<Map<String, KnowledgeElement>> complete) {
        if (selected.size() < pattern.inputs().size()
                || selected.stream().map(KnowledgeElement::key).distinct().count() != selected.size()) return Optional.empty();
        if (selected.size() == pattern.inputs().size()) return bind(selected, pattern, tags, Integer.MAX_VALUE, complete);
        var optionalSlots = optional.stream().map(KnowledgeCondition::slot).toList();
        Set<KnowledgeKey> mustBind = new HashSet<>();
        for (var element : selected)
            if (optionalSlots.stream().noneMatch(condition -> condition.matches(element, tags))) mustBind.add(element.key());
        if (mustBind.size() > pattern.inputs().size()) return Optional.empty();
        return bind(selected, pattern, tags, Integer.MAX_VALUE,
                binding -> binding.values().stream().map(KnowledgeElement::key).toList().containsAll(mustBind) && complete.test(binding));
    }

    /**
     * 从候选池中找出任一组满足模式的互异元素，回溯至多尝试 steps 次；超出预算视为没有找到。
     * Finds any binding of distinct pool elements, trying at most {@code steps} candidates; an exhausted budget finds none.
     */
    public static Optional<Map<String, KnowledgeElement>> find(List<KnowledgeElement> pool, SlotPattern pattern, TagLookup tags, int steps) {
        Map<KnowledgeKey, KnowledgeElement> unique = new LinkedHashMap<>();
        pool.forEach(element -> unique.putIfAbsent(element.key(), element));
        return bind(List.copyOf(unique.values()), pattern, tags, steps);
    }

    private static List<Match> search(List<KnowledgeElement> selected, Map<ResourceLocation, LinkRule> rules, TagLookup tags, boolean exact, int limit, int steps) {
        List<Match> matches = new ArrayList<>();
        for (var e : rules.entrySet().stream().sorted(Map.Entry.comparingByKey(Comparator.comparing(ResourceLocation::toString))).toList()) {
            if (matches.size() >= limit) break;
            LinkRule rule = e.getValue();
            if (rule.manualOnly()) continue;
            if (exact && rule.inputs().size() != selected.size() || rule.inputs().size() > selected.size()) continue;
            bind(selected, rule.pattern(), tags, steps, binding -> rule.countsMatch(binding.values(), tags)).ifPresent(bindings -> {
                Map<String, KnowledgeKey> keys = new LinkedHashMap<>();
                rule.inputs().forEach(s -> keys.put(s.name(), bindings.get(s.name()).key()));
                matches.add(new Match(e.getKey(), rule, keys));
            });
        }
        return List.copyOf(matches);
    }

    private static Optional<Map<String, KnowledgeElement>> bind(List<KnowledgeElement> pool, SlotPattern pattern, TagLookup tags, int steps) {
        return bind(pool, pattern, tags, steps, binding -> true);
    }

    private static Optional<Map<String, KnowledgeElement>> bind(List<KnowledgeElement> pool, SlotPattern pattern,
            TagLookup tags, int steps, Predicate<Map<String, KnowledgeElement>> complete) {
        Map<String, List<KnowledgeElement>> candidates = new LinkedHashMap<>();
        for (LinkRule.Slot slot : pattern.inputs()) {
            List<KnowledgeElement> eligible = pool.stream().filter(k -> slot.matches(k, tags))
                    .sorted(Comparator.comparing(k -> k.key().id())).toList();
            if (eligible.isEmpty()) return Optional.empty();
            candidates.put(slot.name(), eligible);
        }
        List<String> order = candidates.keySet().stream().sorted(Comparator.comparingInt(name -> candidates.get(name).size())).toList();
        Map<String, KnowledgeElement> bindings = new LinkedHashMap<>();
        return bind(0, order, candidates, bindings, new HashSet<>(), pattern.conditions(), new int[]{steps}, complete)
                ? Optional.of(Map.copyOf(bindings)) : Optional.empty();
    }

    private static boolean bind(int index, List<String> order, Map<String, List<KnowledgeElement>> candidates,
                                Map<String, KnowledgeElement> bindings, Set<KnowledgeKey> used,
                                List<LinkRule.CrossCondition> conditions, int[] budget,
                                Predicate<Map<String, KnowledgeElement>> complete) {
        if (index == order.size()) return complete.test(bindings);
        String slot = order.get(index);
        for (KnowledgeElement candidate : candidates.get(slot)) {
            if (--budget[0] < 0) return false;
            if (!used.add(candidate.key())) continue;
            bindings.put(slot, candidate);
            if (conditions.stream().allMatch(c -> c.matches(bindings)) && bind(index + 1, order, candidates, bindings, used, conditions, budget, complete))
                return true;
            bindings.remove(slot);
            used.remove(candidate.key());
        }
        return false;
    }
}
