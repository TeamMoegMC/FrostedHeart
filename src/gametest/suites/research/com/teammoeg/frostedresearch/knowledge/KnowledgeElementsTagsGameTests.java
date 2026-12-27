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
@GameTestHolder("frostedresearch_knowledge_element_tags")
@PrefixGameTestTemplate(false)
public final class KnowledgeElementsTagsGameTests {
    private static final String ROOT = "frostedresearch/knowledge/";
    private static final String TAG = KnowledgeElementsTags.DIRECTORY + "/shared.json";
    private static ResourceLocation id(String path) { return new ResourceLocation("tag_test", path); }

    /** Resource stacks use the same low-to-high order as Minecraft's ResourceManager. */
    @SafeVarargs
    static ResourceManager resources(Map<String, String>... packs) {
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
        pack.put(ROOT + "ideas/source.json", "{\"title\":\"Source\",\"icon\":\"minecraft:paper\"}");
        pack.put(ROOT + "ideas/output.json", "{\"title\":\"Output\",\"icon\":[\"minecraft:paper\",\"minecraft:feather\"]}");
        pack.put(ROOT + "results/source.json", "{\"title\":\"Finding\",\"icon\":\"minecraft:map\",\"result\":{\"type\":\"finding\",\"id\":\"tag_test:source\"}}");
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
            pack.put(KnowledgeElementsTags.DIRECTORY + "/nested.json", "{\"values\":[{\"kind\":\"idea\",\"definition\":\"tag_test:source\"}]}");
            var overlay = Map.of(TAG, "{\"values\":[{\"kind\":\"result\",\"definition\":\"tag_test:source\"}]}");
            h.assertTrue(KnowledgeDefinitions.reload(resources(pack, overlay)).applied(), "append stacks");
            var old = KnowledgeDefinitions.current();
            h.assertTrue(old.knowledgeElementsTags().get(id("shared")).size() == 2, "nested member and appended member");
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

    /** A datapack idea, result or project without an icon is rejected, and the definitions in place stay. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void datapackDefinitionsNeedIcons(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            reload(h, base());
            var loaded = KnowledgeDefinitions.current();
            h.assertTrue(loaded.ideas().get(id("output")).icons().size() == 2 && loaded.results().get(id("source")).icon().isPresent(),
                    "an idea takes two icons and a result one");
            for (var missing : List.of(
                    Map.of(ROOT + "ideas/source.json", "{\"title\":\"Source\"}"),
                    Map.of(ROOT + "results/source.json", "{\"title\":\"Finding\",\"result\":{\"type\":\"finding\",\"id\":\"tag_test:source\"}}"),
                    Map.of(ROOT + "projects/study.json", "{\"title\":\"Study\",\"results\":[\"tag_test:source\"]}"),
                    Map.of(ROOT + "ideas/source.json", "{\"title\":\"Source\",\"icon\":[\"minecraft:paper\",\"minecraft:map\",\"minecraft:book\"]}"))) {
                var pack = base();
                pack.putAll(missing);
                var result = KnowledgeDefinitions.reload(resources(pack));
                h.assertTrue(!result.applied() && result.diagnostics().stream().anyMatch(d -> d.contains("icon")),
                        "a definition without an icon, or an idea with three, is rejected: " + result.diagnostics());
                h.assertTrue(KnowledgeDefinitions.current() == loaded, "the definitions in place stay");
            }
            var withIcon = base();
            withIcon.put(ROOT + "projects/study.json", "{\"title\":\"Study\",\"icon\":\"minecraft:book\",\"results\":[\"tag_test:source\"]}");
            reload(h, withIcon);
            h.assertTrue(KnowledgeDefinitions.current().projects().get(id("study")).icon().map(Object::toString).orElse("").equals("minecraft:book"),
                    "a project with its icon loads");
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
            missing.put("tags/frostedresearch/link_materials/shared.json", base().get(TAG));
            h.assertTrue(!KnowledgeDefinitions.reload(resources(missing)).applied(), "old directory cannot satisfy renamed references");
            h.assertTrue(LinkRule.Slot.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"name\":\"x\",\"kind\":\"idea\",\"tag\":\"tag_test:shared\",\"definition\":\"tag_test:source\"}")).error().isPresent(), "direct and tag selectors cannot mix");
            var legacy = base(); legacy.remove(TAG);
            legacy.put(ROOT + "links/shared.json", "{\"inputs\":[{\"name\":\"material\",\"kind\":\"idea\",\"definition\":\"tag_test:source\"}],\"output\":\"tag_test:output\"}");
            reload(h, legacy);
            h.assertTrue(LinkMatcher.match(List.of(KnowledgeElement.idea(id("source"))), KnowledgeDefinitions.current().links()).size() == 1, "legacy direct format still works");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    private static Map<String, String> weighted(int threshold, int slots) {
        var pack = base();
        var tag = JsonParser.parseString(pack.get(TAG)).getAsJsonObject();
        tag.getAsJsonArray("values").get(2).getAsJsonObject().addProperty("count", 3);
        pack.put(TAG, tag.toString());
        var link = JsonParser.parseString(pack.get(ROOT + "links/shared.json")).getAsJsonObject();
        if (slots == 2) link.getAsJsonArray("inputs").add(JsonParser.parseString("{\"name\":\"second\",\"tag\":\"tag_test:shared\"}"));
        var thresholds = new com.google.gson.JsonObject();
        thresholds.addProperty("tag_test:shared", threshold);
        link.add("tag_requirements", thresholds);
        pack.put(ROOT + "links/shared.json", link.toString());
        return pack;
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void weightedThresholdsAndDistinctInputSums(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            var idea = KnowledgeElement.idea(id("source")); var finding = KnowledgeElement.result(id("source"));
            reload(h, weighted(3, 1));
            var snapshot = KnowledgeDefinitions.current();
            h.assertTrue(LinkMatcher.match(List.of(idea), snapshot.links()).isEmpty(), "one unit does not reach three");
            h.assertTrue(LinkMatcher.match(List.of(finding), snapshot.links()).size() == 1, "one finding provides three units");
            h.assertTrue(LinkMatcher.candidates(List.of(idea, finding), snapshot.links(), 1).get(0).bindings().containsValue(finding.key()), "institute selects sufficient contributor");
            var service = new KnowledgeService(UUID.randomUUID(), new KnowledgeState(), 42, () -> {});
            var source = new AcquisitionSource("command", Optional.empty(), 42);
            service.learn(idea, source, KnowledgeService.Grant.NORMAL); service.learn(finding, source, KnowledgeService.Grant.NORMAL);
            h.assertTrue(service.previewLinks(List.of(idea.key())).isEmpty(), "preview checks counts");
            h.assertTrue(!service.link(id("shared"), List.of(idea.key())).succeeded(), "direct completion cannot bypass threshold");
            h.assertTrue(service.link(id("shared"), List.of(finding.key())).succeeded(), "weighted finding produces output");
            reload(h, weighted(4, 1));
            h.assertTrue(LinkMatcher.match(List.of(finding), KnowledgeDefinitions.current().links()).isEmpty(), "three units do not reach four");
            reload(h, weighted(3, 1));
            h.assertTrue(LinkMatcher.match(List.of(finding), KnowledgeDefinitions.current().links()).size() == 1, "threshold includes equality");
            reload(h, weighted(4, 2));
            h.assertTrue(LinkMatcher.match(List.of(idea, finding), KnowledgeDefinitions.current().links()).size() == 1, "distinct inputs sum to four");
            h.assertTrue(LinkMatcher.match(List.of(finding, finding), KnowledgeDefinitions.current().links()).isEmpty(), "duplicate identity never multiplies contribution");
            reload(h, weighted(5, 2));
            h.assertTrue(LinkMatcher.match(List.of(idea, finding), KnowledgeDefinitions.current().links()).isEmpty(), "four units do not reach five");
            var rule = KnowledgeDefinitions.current().links().get(id("shared"));
            var decoded = LinkRule.CODEC.parse(JsonOps.INSTANCE, LinkRule.CODEC.encodeStart(JsonOps.INSTANCE, rule).result().orElseThrow()).result().orElseThrow();
            h.assertTrue(decoded.tagRequirements().get(0).value() == 5, "threshold survives codec round trip");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void optionalKnowledgeDoesNotAddCountsAndSearchBacktracks(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            var pack = weighted(3, 1);
            var link = JsonParser.parseString(pack.get(ROOT + "links/shared.json")).getAsJsonObject();
            link.add("optional_knowledge", JsonParser.parseString("[{\"kind\":\"idea\",\"definition\":\"tag_test:source\"},{\"kind\":\"result\",\"definition\":\"tag_test:source\"}]"));
            pack.put(ROOT + "links/shared.json", link.toString()); reload(h, pack);
            var service = new KnowledgeService(UUID.randomUUID(), new KnowledgeState(), 42, () -> {});
            var source = new AcquisitionSource("command", Optional.empty(), 42);
            var idea = KnowledgeElement.idea(id("source")); var finding = KnowledgeElement.result(id("source"));
            service.learn(idea, source, KnowledgeService.Grant.NORMAL); service.learn(finding, source, KnowledgeService.Grant.NORMAL);
            var match = service.matchLink(id("shared"), List.of(idea.key(), finding.key())).orElseThrow();
            h.assertTrue(match.bindings().get("material").equals(finding.key()), "backtracks from weak optional candidate to sufficient input");
            link.getAsJsonObject("tag_requirements").addProperty("tag_test:shared", 4);
            pack.put(ROOT + "links/shared.json", link.toString()); reload(h, pack);
            h.assertTrue(service.matchLink(id("shared"), List.of(idea.key(), finding.key())).isEmpty(), "optional spare does not turn three into four");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void nestedMultipliersOverlapsAndObservationDifference(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            var pack = weighted(6, 1);
            pack.put(TAG, "{\"values\":[{\"tag\":\"tag_test:nested\",\"count\":2},{\"kind\":\"result\",\"definition\":\"tag_test:source\",\"count\":1}]}");
            pack.put(KnowledgeElementsTags.DIRECTORY + "/nested.json", "{\"values\":[{\"kind\":\"result\",\"definition\":\"tag_test:source\",\"count\":3}]}");
            reload(h, pack);
            var snapshot = KnowledgeDefinitions.current(); var finding = KnowledgeElement.result(id("source"));
            h.assertTrue(snapshot.links().get(id("shared")).tagRequirements().get(0).contribution(finding, TagLookup.SERVER) == 6, "nested multiplier is six; overlapping member is not added again");
            h.assertTrue(LinkMatcher.match(List.of(finding), snapshot.links()).size() == 1, "nested weighted match");
            pack = weighted(3, 1);
            pack.put(TAG, "{\"values\":[{\"kind\":\"observation\",\"observation_type\":\"item\",\"count\":1},{\"kind\":\"observation\",\"observation_type\":\"item\",\"count\":3,\"conditions\":[{\"field\":\"temperature\",\"operator\":\"gte\",\"value\":{\"state\":\"known\",\"type\":\"number\",\"number\":20}}]}]}");
            reload(h, pack); snapshot = KnowledgeDefinitions.current();
            var cold = new Observation(UUID.randomUUID(), Observation.Type.ITEM, new ResourceLocation("minecraft:stone"), Map.of("temperature", ObservationValue.known(10)), Observation.Source.command(), Optional.empty());
            var warm = new Observation(UUID.randomUUID(), cold.type(), cold.object(), Map.of("temperature", ObservationValue.known(20)), cold.source(), Optional.empty());
            h.assertTrue(snapshot.addsObservationDifference(warm, List.of(cold)), "same tag but different contribution remains useful");
            h.assertTrue(!snapshot.equivalentForResearch(cold, warm), "count difference participates in equivalence");
            h.assertTrue(LinkMatcher.match(List.of(KnowledgeElement.observation(cold)), snapshot.links()).isEmpty(), "weak observation fails");
            h.assertTrue(LinkMatcher.match(List.of(KnowledgeElement.observation(warm)), snapshot.links()).size() == 1, "strong observation passes");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void invalidCountsKeepSnapshot(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            reload(h, weighted(3, 1)); var installed = KnowledgeDefinitions.current();
            for (String count : List.of("0", "-1", "true", "1.5", "\"3\"", "2147483648")) {
                var pack = base(); pack.put(TAG, "{\"values\":[{\"kind\":\"idea\",\"definition\":\"tag_test:source\",\"count\":" + count + "}]}");
                h.assertTrue(!KnowledgeDefinitions.reload(resources(pack)).applied(), "invalid contribution: " + count);
                h.assertTrue(KnowledgeDefinitions.current() == installed, "bad count retains snapshot");
            }
            var overflow = weighted(3, 1);
            overflow.put(TAG, "{\"values\":[{\"tag\":\"tag_test:nested\",\"count\":2147483647}]}");
            overflow.put(KnowledgeElementsTags.DIRECTORY + "/nested.json", "{\"values\":[{\"kind\":\"idea\",\"definition\":\"tag_test:source\",\"count\":2}]}");
            h.assertTrue(!KnowledgeDefinitions.reload(resources(overflow)).applied(), "nested overflow rejected");
            for (String requirement : List.of("true", "{\"tag_test:missing\":1}",
                    "{\"tag_test:shared\":-1}", "{\"tag_test:shared\":true}",
                    "{\"tag_test:shared\":1.5}", "{\"tag_test:shared\":\"3\"}",
                    "{\"tag_test:shared\":2147483648}",
                    "[{\"tag\":\"tag_test:shared\",\"operator\":\"gte\",\"value\":1}]")) {
                var pack = base(); var link = JsonParser.parseString(pack.get(ROOT + "links/shared.json")).getAsJsonObject();
                link.add("tag_requirements", JsonParser.parseString(requirement)); pack.put(ROOT + "links/shared.json", link.toString());
                h.assertTrue(!KnowledgeDefinitions.reload(resources(pack)).applied(), "invalid threshold rejected");
            }
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void sharedTagsRemainReachableInMergedGuidance(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            var pack = weighted(3, 1);
            pack.put(ROOT + "initial/source.json", "[{\"kind\":\"idea\",\"id\":\"tag_test:source\"},{\"kind\":\"result\",\"id\":\"tag_test:source\"}]");
            var link = JsonParser.parseString(pack.get(ROOT + "links/shared.json")).getAsJsonObject();
            link.add("hints", JsonParser.parseString("[\"tag_test:hint\"]"));
            pack.put(ROOT + "links/shared.json", link.toString());
            reload(h, pack);
            var snapshot = KnowledgeDefinitions.current();
            h.assertTrue(com.teammoeg.frostedresearch.knowledge.definition.KnowledgeLivenessValidator.validate(snapshot).isEmpty(), "tag alternatives stay statically reachable");
            var service = new KnowledgeService(UUID.randomUUID(), new KnowledgeState(), 42, () -> {});
            var source = new AcquisitionSource("command", Optional.empty(), 42);
            service.learn(KnowledgeElement.idea(id("source")), source, KnowledgeService.Grant.NORMAL);
            var weak = KnowledgeGuidance.reachableFrontier(service, null).stream().filter(candidate -> id("output").equals(candidate.targetIdea())).findFirst().orElseThrow();
            h.assertTrue(!weak.fullyLinkable(), "hint may guide an input whose contribution is still insufficient");
            service.learn(KnowledgeElement.result(id("source")), source, KnowledgeService.Grant.NORMAL);
            var enough = KnowledgeGuidance.reachableFrontier(service, null).stream().filter(candidate -> id("output").equals(candidate.targetIdea())).findFirst().orElseThrow();
            h.assertTrue(enough.fullyLinkable() && enough.fullBinding().contains(KnowledgeKey.result(id("source"))), "guidance chooses sufficient shared tag input");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }
}
