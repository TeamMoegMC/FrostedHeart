package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.link.*;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** Player-only matching and reservation settlement, without creating synthetic knowledge identities. */
public final class InspirationLinks {
    private InspirationLinks() {}
    public record Material(KnowledgeElement knowledge, ResourceLocation inspiration) {
        public boolean matches(LinkRule.Slot slot) { return knowledge != null ? slot.matches(knowledge, TagLookup.SERVER) : slot.matchesInspiration(inspiration); }
    }
    public record Match(ResourceLocation id, LinkRule rule, Map<String, Material> bindings) {
        public Match { bindings = Map.copyOf(bindings); }
        public List<KnowledgeKey> knowledge() { return bindings.values().stream().filter(m -> m.knowledge != null).map(m -> m.knowledge.key()).toList(); }
        public List<ResourceLocation> inspirations() { return bindings.values().stream().filter(m -> m.inspiration != null).map(Material::inspiration).toList(); }
    }
    public record Attempt(UUID id, KnowledgeService source, Match match, long definitionsRevision) {}
    public static boolean enabled(ResourceLocation id) {
        var definition = KnowledgeDefinitions.current().inspirations().get(id); return definition != null && definition.enabled();
    }
    public static boolean outputAvailable(KnowledgeService service, LinkRule rule, UUID attempt) {
        if (rule.inspirationOutput()) return enabled(rule.output()) && (attempt != null && service.state().inspirations().pending(attempt)
                || !service.state().inspirations().occupied(rule.output()));
        var definition = KnowledgeDefinitions.current().ideas().get(rule.output());
        var query = service.query(KnowledgeKey.idea(rule.output()));
        return definition != null && definition.enabled() && !query.inArchive() && !query.inInbox();
    }
    public static String title(LinkRule rule) {
        return rule.inspirationOutput() ? KnowledgeDefinitions.current().inspirations().get(rule.output()).title()
                : KnowledgeDefinitions.current().ideas().get(rule.output()).title();
    }
    public static String body(LinkRule rule) {
        return rule.inspirationOutput() ? KnowledgeDefinitions.current().inspirations().get(rule.output()).body()
                : KnowledgeDefinitions.current().ideas().get(rule.output()).body();
    }
    public static Optional<Match> match(KnowledgeService service, ResourceLocation id, List<KnowledgeKey> keys,
                                      List<ResourceLocation> inspirations, UUID attempt) {
        var rule = KnowledgeDefinitions.current().links().get(id);
        if (rule == null || keys.size() + inspirations.size() > 5 || new HashSet<>(keys).size() != keys.size()
                || new HashSet<>(inspirations).size() != inspirations.size() || !outputAvailable(service, rule, attempt)) return Optional.empty();
        if (keys.stream().anyMatch(k -> !service.isActive(k)) || inspirations.stream().anyMatch(i -> !enabled(i) || !service.state().inspirations().available(i, attempt))) return Optional.empty();
        if (rule.inspirationOutput() && inspirations.contains(rule.output())) return Optional.empty();
        List<Material> pool = new ArrayList<>();
        keys.forEach(k -> pool.add(new Material(service.entry(k).element(), null)));
        inspirations.forEach(i -> pool.add(new Material(null, i)));
        Map<String, Material> bindings = new LinkedHashMap<>();
        return bind(0, rule, pool, new HashSet<>(), bindings, service.linkOptionalKnowledge(rule))
                ? Optional.of(new Match(id, rule, bindings)) : Optional.empty();
    }
    private static boolean bind(int index, LinkRule rule, List<Material> pool, Set<Integer> used,
                                Map<String, Material> bindings, List<com.teammoeg.frostedresearch.knowledge.definition.KnowledgeCondition> optional) {
        if (index == rule.inputs().size()) {
            for (int i = 0; i < pool.size(); i++) if (!used.contains(i)) {
                var material = pool.get(i);
                if (material.knowledge == null || optional.stream().noneMatch(c -> c.matches(material.knowledge))) return false;
            }
            Map<String, KnowledgeElement> knowledge = new LinkedHashMap<>();
            bindings.forEach((name, material) -> { if (material.knowledge != null) knowledge.put(name, material.knowledge); });
            if (!rule.conditions().stream().allMatch(condition -> condition.matches(knowledge))) return false;
            for (var requirement : rule.tagRequirements()) {
                long total = 0;
                for (var material : bindings.values()) {
                    if (material.knowledge != null) total += requirement.contribution(material.knowledge, TagLookup.SERVER);
                    else total += requirement.members().stream().filter(s -> s.matchesInspiration(material.inspiration)).mapToInt(LinkRule.Slot::amount).max().orElse(0);
                }
                if (total < requirement.value()) return false;
            }
            return true;
        }
        var slot = rule.inputs().get(index);
        for (int i = 0; i < pool.size(); i++) if (!used.contains(i) && pool.get(i).matches(slot)) {
            used.add(i); bindings.put(slot.name(), pool.get(i));
            if (bind(index + 1, rule, pool, used, bindings, optional)) return true;
            used.remove(i); bindings.remove(slot.name());
        }
        return false;
    }
    public static List<Match> preview(KnowledgeService service, List<KnowledgeKey> keys, List<ResourceLocation> inspirations) {
        return KnowledgeDefinitions.current().links().keySet().stream().sorted(Comparator.comparing(ResourceLocation::toString))
                .flatMap(id -> match(service, id, keys, inspirations, null).stream()).toList();
    }
    public static Optional<Attempt> begin(KnowledgeService service, Match match) {
        UUID id = UUID.randomUUID();
        if (!service.state().inspirations().reserve(id, Set.copyOf(match.inspirations()), match.rule.inspirationOutput() ? Optional.of(match.rule.output()) : Optional.empty())) return Optional.empty();
        service.state().inspirationChanged(); service.notifyChanged(); return Optional.of(new Attempt(id, service, match, KnowledgeDefinitions.current().revision()));
    }
    public static boolean valid(Attempt attempt, KnowledgeService current) {
        return current.teamId().equals(attempt.source.teamId()) && current.state() == attempt.source.state()
                && current.state().inspirations().pending(attempt.id) && KnowledgeDefinitions.current().revision() == attempt.definitionsRevision
                && match(current, attempt.match.id, attempt.match.knowledge(), attempt.match.inspirations(), attempt.id).isPresent();
    }
    public static boolean finish(Attempt attempt, boolean success, boolean cancel) {
        var service = attempt.source;
        if (!service.state().inspirations().pending(attempt.id)) return false;
        if (success && !valid(attempt, service)) { refund(attempt); return false; }
        if (success && !attempt.match.rule.inspirationOutput()) {
            var output = KnowledgeElement.idea(attempt.match.rule.output());
            var source = new AcquisitionSource("manual_link:" + attempt.match.id, service.actor(), service.time());
            service.learn(output, source, KnowledgeService.Grant.NORMAL);
            var learned = service.query(output.key());
            if (!learned.inArchive() && !learned.inInbox()) service.receive(output, source);
            var query = service.query(output.key());
            if (!query.inArchive() && !query.inInbox()) { refund(attempt); return false; }
        }
        boolean settled = service.state().inspirations().settle(attempt.id, !cancel, success, attempt.match.id, service.time());
        if (settled) { service.state().inspirationChanged(); service.notifyChanged(); } return settled;
    }
    public static void refund(Attempt attempt) { finish(attempt, false, true); }
}
