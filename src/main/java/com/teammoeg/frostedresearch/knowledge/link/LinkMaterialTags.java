package com.teammoeg.frostedresearch.knowledge.link;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.*;

/** Shared observation/idea/result tags. Resource stacks merge low to high before nested tags resolve. */
public final class LinkMaterialTags {
    public static final String DIRECTORY = "tags/frostedresearch/link_materials";

    private LinkMaterialTags() {}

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
            if (member.materialTag().isPresent()) members.addAll(resolve(member.materialTag().get(), raw, resolved, visiting, errors));
            else members.add(member);
        }
        visiting.remove(id);
        var result = List.copyOf(members);
        resolved.put(id, result);
        return result;
    }
}
