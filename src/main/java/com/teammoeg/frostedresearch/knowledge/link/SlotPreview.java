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

package com.teammoeg.frostedresearch.knowledge.link;

import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 证据记录位的预览：按定义顺序尽量多地填上互不重复的记录，并为空着的位说明原因。
 * <p>
 * Previews evidence slots: fills as many slots as it can with distinct records, in declared order, and says why each
 * empty slot is empty. A full match always wins; otherwise the search keeps the binding with the most filled slots
 * within its step budget.
 */
public final class SlotPreview {
    /** Why a slot is in its state. */
    public enum Reason {
        /** A record fills the slot. */
        FILLED,
        /** No record meets the slot's own conditions. */
        NONE,
        /** Every record that meets the slot already fills another slot. */
        SHARED,
        /** A record meets the slot but clashes with a filled slot, such as the same plant or the same biome. */
        CONFLICT
    }

    /** The time a record notes; older ones without it come first. */
    private static final Comparator<KnowledgeElement> BY_TIME = Comparator.comparingDouble(element -> element.observation()
            .flatMap(observation -> observation.value("time").number()).orElse(0D));

    /**
     * One slot. {@code candidate} is a record that meets the slot but could not be used, the newest one because that is
     * the note the player has just made; for a conflict,
     * {@code kind}/{@code field}/{@code operator}/{@code other} name the first cross condition it fails and the slot it
     * fails against (0-based), {@code -1} when no single condition explains it. {@code field} is read on the candidate
     * and {@code operator} is what the candidate would have to meet, whichever side of the condition its slot is on.
     */
    public record Slot(String name, Reason reason, @Nullable KnowledgeElement record, int candidates,
                       @Nullable KnowledgeElement candidate, @Nullable LinkRule.CrossCondition.Kind kind, String field,
                       @Nullable FieldCondition.Operator operator, int other) {
    }

    private SlotPreview() {
    }

    public static List<Slot> preview(List<KnowledgeElement> pool, SlotPattern pattern, TagLookup tags, int steps) {
        Map<KnowledgeKey, KnowledgeElement> unique = new LinkedHashMap<>();
        pool.forEach(element -> unique.putIfAbsent(element.key(), element));
        List<LinkRule.Slot> slots = pattern.inputs();
        List<List<KnowledgeElement>> candidates = new ArrayList<>();
        // Older notes take the slots first, so a new note does not push an old one off the page.
        for (LinkRule.Slot slot : slots)
            candidates.add(unique.values().stream().filter(element -> slot.matches(element, tags))
                    .sorted(BY_TIME.thenComparing(element -> element.key().id())).toList());

        Map<String, KnowledgeElement> best = LinkMatcher.find(List.copyOf(unique.values()), pattern, tags, steps).orElse(null);
        if (best == null) {
            Search search = new Search(slots, candidates, pattern.conditions(), steps);
            search.run(0, new LinkedHashMap<>(), new HashSet<>());
            best = search.best;
        }

        List<Slot> result = new ArrayList<>();
        Set<KnowledgeKey> used = new HashSet<>();
        best.values().forEach(element -> used.add(element.key()));
        for (int i = 0; i < slots.size(); i++) {
            LinkRule.Slot slot = slots.get(i);
            KnowledgeElement bound = best.get(slot.name());
            List<KnowledgeElement> eligible = candidates.get(i);
            if (bound != null) {
                result.add(new Slot(slot.name(), Reason.FILLED, bound, eligible.size(), null, null, "", null, -1));
                continue;
            }
            if (eligible.isEmpty()) {
                result.add(new Slot(slot.name(), Reason.NONE, null, 0, null, null, "", null, -1));
                continue;
            }
            KnowledgeElement free = eligible.stream().filter(element -> !used.contains(element.key())).max(BY_TIME).orElse(null);
            if (free == null) {
                result.add(new Slot(slot.name(), Reason.SHARED, null, eligible.size(), eligible.get(0), null, "", null, -1));
                continue;
            }
            Map<String, KnowledgeElement> trial = new HashMap<>(best);
            trial.put(slot.name(), free);
            LinkRule.CrossCondition failing = pattern.conditions().stream()
                    .filter(condition -> (condition.left().equals(slot.name()) || condition.right().equals(slot.name())) && !condition.matches(trial))
                    .findFirst().orElse(null);
            int other = -1;
            String field = "";
            if (failing != null) {
                boolean left = failing.left().equals(slot.name());
                String otherName = left ? failing.right() : failing.left();
                for (int j = 0; j < slots.size(); j++) if (slots.get(j).name().equals(otherName)) other = j;
                field = left ? failing.field() : failing.otherField();
            }
            result.add(new Slot(slot.name(), Reason.CONFLICT, null, eligible.size(), free,
                    failing == null ? null : failing.kind(), field, failing == null ? null : failing.operatorFor(slot.name()), other));
        }
        return List.copyOf(result);
    }

    /** Depth-first search over slots in declared order, each either bound or left empty, keeping the fullest binding. */
    private static final class Search {
        final List<LinkRule.Slot> slots;
        final List<List<KnowledgeElement>> candidates;
        final List<LinkRule.CrossCondition> conditions;
        int budget;
        Map<String, KnowledgeElement> best = Map.of();

        Search(List<LinkRule.Slot> slots, List<List<KnowledgeElement>> candidates, List<LinkRule.CrossCondition> conditions, int budget) {
            this.slots = slots;
            this.candidates = candidates;
            this.conditions = conditions;
            this.budget = budget;
        }

        void run(int index, Map<String, KnowledgeElement> bindings, Set<KnowledgeKey> used) {
            if (budget <= 0 || bindings.size() + (slots.size() - index) <= best.size()) return;
            if (index == slots.size()) {
                best = Map.copyOf(bindings);
                return;
            }
            String name = slots.get(index).name();
            for (KnowledgeElement candidate : candidates.get(index)) {
                if (--budget < 0) return;
                if (used.contains(candidate.key())) continue;
                bindings.put(name, candidate);
                if (conditions.stream().allMatch(condition -> condition.matches(bindings))) {
                    used.add(candidate.key());
                    run(index + 1, bindings, used);
                    used.remove(candidate.key());
                }
                bindings.remove(name);
            }
            run(index + 1, bindings, used);
        }
    }
}
