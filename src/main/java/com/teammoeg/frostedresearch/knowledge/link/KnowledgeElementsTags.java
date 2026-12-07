package com.teammoeg.frostedresearch.knowledge.link;

import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.*;

/** Shared observation/idea/result tags. Resource stacks merge low to high before nested tags resolve. */
public final class KnowledgeElementsTags {
    public static final String DIRECTORY = "tags/frostedresearch/knowledge_elements";

    /** Numeric integers only; JsonOps otherwise also accepts booleans as 0/1. */
    public static final Codec<Integer> COUNT_CODEC = Codec.PASSTHROUGH.comapFlatMap(
            KnowledgeElementsTags::parseCount, value -> new Dynamic<>(JsonOps.INSTANCE, new JsonPrimitive(value)));

    private static DataResult<Integer> parseCount(Dynamic<?> value) {
        var json = value.convert(JsonOps.INSTANCE).getValue();
        if (!json.isJsonPrimitive() || !json.getAsJsonPrimitive().isNumber())
            return DataResult.error(() -> "Tag count must be a nonnegative integer number");
        try {
            int count = json.getAsBigDecimal().intValueExact();
            return count >= 0 ? DataResult.success(count) : DataResult.error(() -> "Tag count cannot be negative");
        } catch (ArithmeticException invalid) {
            return DataResult.error(() -> "Tag count must fit a nonnegative integer");
        }
    }

    private KnowledgeElementsTags() {}

    /** Reads a candidate only; callers publish tags and links together after complete validation. */
    public static Map<ResourceLocation, List<LinkRule.Slot>> load(ResourceManager resources, List<String> errors) {
        Map<ResourceLocation, List<LinkRule.Slot>> raw = new LinkedHashMap<>();
        resources.listResourceStacks(DIRECTORY, id -> id.getPath().endsWith(".json")).entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(ResourceLocation::toString))).forEach(entry -> {
            var file = entry.getKey();
            var id = new ResourceLocation(file.getNamespace(), file.getPath().substring(DIRECTORY.length() + 1, file.getPath().length() - 5));
            List<LinkRule.Slot> values = new ArrayList<>();
            for (var resource : entry.getValue()) {
                try (var reader = resource.openAsReader()) {
                    var json = JsonParser.parseReader(reader).getAsJsonObject();
                    if (json.has("replace")) {
                        if (!json.get("replace").isJsonPrimitive() || !json.getAsJsonPrimitive("replace").isBoolean())
                            throw new IllegalArgumentException("replace must be boolean");
                        if (json.get("replace").getAsBoolean()) values.clear();
                    }
                    for (var value : json.getAsJsonArray("values")) {
                        var member = value.getAsJsonObject().deepCopy();
                        member.addProperty("name", "member");
                        values.add(LinkRule.Slot.CODEC.parse(JsonOps.INSTANCE, member)
                                .getOrThrow(false, message -> { throw new IllegalArgumentException(message); }));
                    }
                } catch (Exception invalid) {
                    errors.add(file + " (" + resource.sourcePackId() + "): " + invalid.getMessage());
                }
            }
            raw.put(id, List.copyOf(values));
        });
        return resolve(raw, errors);
    }

    /** Flattens tag references once; matcher hot paths only visit concrete predicates. */
    public static Map<ResourceLocation, List<LinkRule.Slot>> resolve(Map<ResourceLocation, List<LinkRule.Slot>> raw, List<String> errors) {
        Map<ResourceLocation, List<LinkRule.Slot>> resolved = new LinkedHashMap<>();
        for (var id : raw.keySet()) resolve(id, raw, resolved, new LinkedHashSet<>(), errors);
        return Map.copyOf(resolved);
    }

    private static List<LinkRule.Slot> resolve(ResourceLocation id, Map<ResourceLocation, List<LinkRule.Slot>> raw,
            Map<ResourceLocation, List<LinkRule.Slot>> resolved, Set<ResourceLocation> visiting, List<String> errors) {
        if (resolved.containsKey(id)) return resolved.get(id);
        if (!raw.containsKey(id)) {
            errors.add("Missing link material tag " + id);
            return List.of();
        }
        if (!visiting.add(id)) {
            errors.add("Cyclic link material tags: " + visiting + " -> " + id);
            return List.of();
        }
        Set<LinkRule.Slot> members = new LinkedHashSet<>();
        for (var member : raw.get(id)) {
            if (member.materialTag().isPresent()) {
                for (var nested : resolve(member.materialTag().get(), raw, resolved, visiting, errors)) {
                    try { members.add(nested.withAmount(Math.multiplyExact(member.amount(), nested.amount()))); }
                    catch (ArithmeticException overflow) { errors.add(id + ": nested tag count exceeds integer range"); }
                }
            }
            else members.add(member);
        }
        visiting.remove(id);
        var result = List.copyOf(members);
        resolved.put(id, result);
        return result;
    }
}
