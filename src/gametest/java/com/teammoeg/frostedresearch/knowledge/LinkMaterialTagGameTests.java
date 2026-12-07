package com.teammoeg.frostedresearch.knowledge;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.link.*;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.*;
import net.minecraftforge.gametest.*;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Predicate;

/** End-to-end definition reloads, matching, observation admission and repeatable legacy links. */
@GameTestHolder("frostedresearch_link_tags")
@PrefixGameTestTemplate(false)
public final class LinkMaterialTagGameTests {
    private static final String ROOT = "frostedresearch/knowledge/";
    private static final String TAG = LinkMaterialTags.DIRECTORY + "/shared.json";
    private static ResourceLocation id(String path) { return new ResourceLocation("tag_test", path); }

    /** Resource stacks use the same low-to-high order as Minecraft's ResourceManager. */
    @SafeVarargs
    private static ResourceManager resources(Map<String, String>... packs) {
        Map<ResourceLocation, List<Resource>> stacks = new LinkedHashMap<>();
        for (int i = 0; i < packs.length; i++) {
            String name = "link-tag-test-" + i;
            PackResources pack = (PackResources) Proxy.newProxyInstance(PackResources.class.getClassLoader(),
                    new Class<?>[]{PackResources.class}, (proxy, method, args) -> method.getName().equals("packId") ? name : null);
            packs[i].forEach((path, json) -> stacks.computeIfAbsent(id(path), ignored -> new ArrayList<>())
                    .add(new Resource(pack, () -> new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)))));
        }
        return (ResourceManager) Proxy.newProxyInstance(ResourceManager.class.getClassLoader(),
                new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("listResources") || method.getName().equals("listResourceStacks")) {
                        String prefix = (String) args[0];
                        @SuppressWarnings("unchecked") Predicate<ResourceLocation> filter = (Predicate<ResourceLocation>) args[1];
                        Map<ResourceLocation, Object> found = new LinkedHashMap<>();
                        stacks.forEach((id, values) -> {
                            if (id.getPath().startsWith(prefix + "/") && filter.test(id))
                                found.put(id, method.getName().equals("listResources") ? values.get(values.size() - 1) : List.copyOf(values));
                        });
                        return found;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private static Map<String, String> base() {
        Map<String, String> pack = new LinkedHashMap<>();
        pack.put(ROOT + "ideas/source.json", "{\"title\":\"Source\"}");
        pack.put(ROOT + "ideas/output.json", "{\"title\":\"Output\"}");
        pack.put(ROOT + "results/source.json", "{\"title\":\"Finding\",\"result\":{\"type\":\"finding\",\"id\":\"tag_test:source\"}}");
        pack.put(ROOT + "links/shared.json", "{\"inputs\":[{\"name\":\"material\",\"tag\":\"tag_test:shared\"}],\"output\":\"tag_test:output\"}");
        pack.put(TAG, "{\"values\":[{\"kind\":\"observation\",\"observation_type\":\"item\",\"conditions\":[{\"field\":\"object\",\"operator\":\"tag\",\"tag\":\"minecraft:planks\"}]},{\"kind\":\"idea\",\"definition\":\"tag_test:source\"},{\"kind\":\"result\",\"definition\":\"tag_test:source\"}]}");
        return pack;
    }

    private static void reload(GameTestHelper h, Map<String, String> pack) {
        var result = KnowledgeDefinitions.reload(resources(pack));
        h.assertTrue(result.applied(), "reload: " + result.diagnostics());
    }

    private static Observation item(String name) {
        return new Observation(UUID.randomUUID(), Observation.Type.ITEM, new ResourceLocation("minecraft", name),
                Map.of(), Observation.Source.command(), Optional.empty());
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void mixedTypesUseOneTagAndPreserveKnowledge(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            reload(h, base());
            var snapshot = KnowledgeDefinitions.current();
            var rule = snapshot.links().get(id("shared"));
            var observation = item("oak_planks");
            var elements = List.of(KnowledgeElement.observation(observation), KnowledgeElement.idea(id("source")), KnowledgeElement.result(id("source")));
            for (var element : elements) {
                h.assertTrue(LinkMatcher.match(List.of(element), snapshot.links()).size() == 1, "all three kinds substitute in one slot");
                var state = new KnowledgeState();
                var service = new KnowledgeService(UUID.randomUUID(), state, 42, () -> {});
                h.assertTrue(service.learn(element, new AcquisitionSource("command", Optional.empty(), 42), KnowledgeService.Grant.NORMAL).succeeded(), "learn input");
                h.assertTrue(service.link(id("shared"), List.of(element.key())).succeeded(), "link produces idea");
                h.assertTrue(service.isActive(element.key()), "input knowledge is not consumed");
                h.assertTrue(service.isActive(KnowledgeKey.idea(id("output"))), "output learned");
            }
            h.assertTrue(snapshot.hasObservationUse(observation), "tag-only observation can be learned");
            h.assertTrue(!snapshot.hasObservationUse(item("stone")), "unrelated item has no use");
            h.assertTrue(!snapshot.addsObservationDifference(item("birch_planks"), List.of(observation)), "interchangeable tag members do not inflate archive");
            var decoded = LinkRule.CODEC.parse(JsonOps.INSTANCE, LinkRule.CODEC.encodeStart(JsonOps.INSTANCE, rule).result().orElseThrow()).result().orElseThrow();
            h.assertTrue(decoded.inputs().get(0).materialTag().orElseThrow().equals(id("shared")), "round trip keeps tag reference");
            var two = new SlotPattern(List.of(rule.inputs().get(0), new LinkRule.Slot("other", null, Optional.empty(), Optional.empty(), List.of(), Optional.of(id("shared")), rule.inputs().get(0).alternatives())), List.of());
            h.assertTrue(LinkMatcher.bindExact(List.of(elements.get(1), elements.get(1)), two, TagLookup.SERVER).isEmpty(), "one knowledge identity cannot fill two slots");
            h.assertTrue(LinkMatcher.bindExact(List.of(elements.get(1), elements.get(2)), two, TagLookup.SERVER).isPresent(), "same ID across kinds remains two identities");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void nestedStacksReplaceAndEmptyTags(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            var pack = base();
            pack.put(TAG, "{\"values\":[{\"tag\":\"tag_test:nested\"}]}");
            pack.put(LinkMaterialTags.DIRECTORY + "/nested.json", "{\"values\":[{\"kind\":\"idea\",\"definition\":\"tag_test:source\"}]}");
            var overlay = Map.of(TAG, "{\"values\":[{\"kind\":\"result\",\"definition\":\"tag_test:source\"}]}");
            h.assertTrue(KnowledgeDefinitions.reload(resources(pack, overlay)).applied(), "append stacks");
            var old = KnowledgeDefinitions.current();
            h.assertTrue(old.materialTags().get(id("shared")).size() == 2, "nested member and appended member");
            var replace = Map.of(TAG, "{\"replace\":true,\"values\":[{\"kind\":\"result\",\"definition\":\"tag_test:source\"}]}");
            h.assertTrue(KnowledgeDefinitions.reload(resources(pack, replace)).applied(), "replace stack");
            var current = KnowledgeDefinitions.current();
            h.assertTrue(LinkMatcher.match(List.of(KnowledgeElement.idea(id("source"))), current.links()).isEmpty(), "replace removes lower member");
            h.assertTrue(LinkMatcher.match(List.of(KnowledgeElement.idea(id("source"))), old.links()).size() == 1, "old immutable snapshot keeps old tag resolution");
            h.assertTrue(KnowledgeDefinitions.reload(resources(pack, Map.of(TAG, "{\"replace\":true,\"values\":[]}"))).applied(), "empty tag is valid");
            h.assertTrue(LinkMatcher.match(List.of(KnowledgeElement.result(id("source"))), KnowledgeDefinitions.current().links()).isEmpty(), "empty never matches");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void invalidReloadKeepsSnapshotAndLegacyFormat(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            reload(h, base()); var installed = KnowledgeDefinitions.current();
            for (String invalid : List.of(
                    "{\"values\":[{\"tag\":\"tag_test:missing\"}]}",
                    "{\"values\":[{\"tag\":\"tag_test:shared\"}]}",
                    "{\"values\":[{\"kind\":\"result\",\"definition\":\"tag_test:missing\"}]}",
                    "{\"replace\":1,\"values\":[]}",
                    "{\"values\":[{\"kind\":\"inspiration\",\"definition\":\"tag_test:missing\"}]}",
                    "{\"values\":[{\"kind\":\"idea\",\"definition\":true}]}")) {
                var pack = base(); pack.put(TAG, invalid);
                var result = KnowledgeDefinitions.reload(resources(pack));
                h.assertTrue(!result.applied() && !result.diagnostics().isEmpty(), "invalid candidate rejected: " + invalid);
                h.assertTrue(KnowledgeDefinitions.current() == installed, "failed reload does not change live snapshot");
            }
            var missing = base(); missing.remove(TAG);
            h.assertTrue(!KnowledgeDefinitions.reload(resources(missing)).applied(), "missing top-level tag rejected");
            h.assertTrue(LinkRule.Slot.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"name\":\"x\",\"kind\":\"idea\",\"tag\":\"tag_test:shared\",\"definition\":\"tag_test:source\"}")).error().isPresent(), "direct and tag selectors cannot mix");
            var legacy = base(); legacy.remove(TAG);
            legacy.put(ROOT + "links/shared.json", "{\"inputs\":[{\"name\":\"material\",\"kind\":\"idea\",\"definition\":\"tag_test:source\"}],\"output\":\"tag_test:output\"}");
            reload(h, legacy);
            h.assertTrue(LinkMatcher.match(List.of(KnowledgeElement.idea(id("source"))), KnowledgeDefinitions.current().links()).size() == 1, "legacy direct format still works");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }
}
