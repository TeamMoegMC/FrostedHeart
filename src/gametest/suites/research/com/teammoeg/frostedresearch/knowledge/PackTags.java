package com.teammoeg.frostedresearch.knowledge;

import com.google.gson.JsonParser;
import com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The companion pack's own {@code research/} tags, bound on top of the server's tags for one test. Entries of mods that are
 * missing here stay out, as they would in a pack without them.
 */
final class PackTags implements AutoCloseable {
    private final List<Runnable> restore = new ArrayList<>();
    private final Path directory;

    /** @param data the pack's {@code kubejs/data/the_winter_rescue} */
    PackTags(Path data) throws IOException {
        directory = data.resolve("tags");
        bind(BuiltInRegistries.ITEM, "items");
        bind(BuiltInRegistries.BLOCK, "blocks");
        bind(BuiltInRegistries.ENTITY_TYPE, "entity_types");
    }

    private <T> void bind(Registry<T> registry, String folder) throws IOException {
        Map<TagKey<T>, List<Holder<T>>> before = new HashMap<>();
        registry.getTags().forEach(tag -> before.put(tag.getFirst(), tag.getSecond().stream().toList()));
        restore.add(() -> registry.bindTags(before));
        Map<String, List<String>> entries = new HashMap<>();
        try (var files = Files.list(directory.resolve(folder).resolve("research"))) {
            for (var file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                var values = new ArrayList<String>();
                for (var value : JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonArray("values"))
                    values.add(value.isJsonObject() ? value.getAsJsonObject().get("id").getAsString() : value.getAsString());
                entries.put(TwrKnowledgeFixtures.NS + ":research/" + file.getFileName().toString().replace(".json", ""), values);
            }
        }
        Map<TagKey<T>, List<Holder<T>>> after = new HashMap<>(before);
        for (var name : entries.keySet()) {
            Set<Holder<T>> members = new LinkedHashSet<>();
            collect(registry, before, entries, name, members);
            after.put(TagKey.create(registry.key(), new ResourceLocation(name)), List.copyOf(members));
        }
        registry.bindTags(after);
    }

    private static <T> void collect(Registry<T> registry, Map<TagKey<T>, List<Holder<T>>> known, Map<String, List<String>> entries,
                                    String tag, Set<Holder<T>> members) {
        if (!entries.containsKey(tag)) {
            members.addAll(known.getOrDefault(TagKey.create(registry.key(), new ResourceLocation(tag)), List.of()));
            return;
        }
        for (var entry : entries.get(tag)) {
            if (entry.startsWith("#")) collect(registry, known, entries, entry.substring(1), members);
            else registry.getHolder(ResourceKey.create(registry.key(), new ResourceLocation(entry))).ifPresent(members::add);
        }
    }

    @Override
    public void close() {
        restore.forEach(Runnable::run);
    }
}
