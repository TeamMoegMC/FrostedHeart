package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.state.*;
import com.teammoeg.frostedresearch.gui.drawdesk.game.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.*;
import java.util.*;

/** Actual link games and durable singleton transactions; no synthetic archive identities. */
@GameTestHolder("frostedresearch_inspiration")
@PrefixGameTestTemplate(false)
public final class InspirationGameTests {
    private static ResourceLocation id(String path) { return new ResourceLocation("tag_test", path); }
    private static Map<String, String> pack() {
        String root = "frostedresearch/knowledge/";
        var pack = new LinkedHashMap<String, String>();
        pack.put(root + "ideas/source.json", "{\"title\":\"Source\",\"icon\":\"minecraft:paper\"}");
        pack.put(root + "ideas/final.json", "{\"title\":\"Final\",\"icon\":\"minecraft:paper\"}");
        for (String name : List.of("alpha", "beta")) pack.put(root + "inspirations/" + name + ".json", "{\"title\":\"" + name + "\"}");
        pack.put(root + "links/make_alpha.json", "{\"inputs\":[{\"name\":\"source\",\"kind\":\"idea\",\"definition\":\"tag_test:source\"}],\"output\":{\"kind\":\"inspiration\",\"definition\":\"tag_test:alpha\"}}");
        pack.put("tags/frostedresearch/knowledge_elements/parts.json", "{\"values\":[{\"kind\":\"inspiration\",\"definition\":\"tag_test:alpha\",\"count\":3}]}");
        pack.put(root + "links/make_beta.json", "{\"inputs\":[{\"name\":\"part\",\"tag\":\"tag_test:parts\"}],\"tag_requirements\":{\"tag_test:parts\":3},\"output\":{\"kind\":\"inspiration\",\"definition\":\"tag_test:beta\"}}");
        pack.put(root + "links/final.json", "{\"inputs\":[{\"name\":\"part\",\"kind\":\"inspiration\",\"definition\":\"tag_test:beta\"}],\"output\":\"tag_test:final\"}");
        return pack;
    }
    private static void load(GameTestHelper h) {
        var result = KnowledgeDefinitions.reload(KnowledgeElementsTagsGameTests.resources(pack()));
        h.assertTrue(result.applied(), "inspiration pack loads: " + result.diagnostics());
    }
    private static KnowledgeService service() {
        var s = new KnowledgeService(UUID.randomUUID(), new KnowledgeState(), 42, () -> {});
        s.learn(KnowledgeElement.idea(id("source")), new AcquisitionSource("test", Optional.empty(), 42), KnowledgeService.Grant.NORMAL);
        return s;
    }
    private static InspirationLinks.Attempt begin(KnowledgeService s, String rule, List<ResourceLocation> materials) {
        var keys = rule.equals("make_alpha") ? List.of(KnowledgeKey.idea(id("source"))) : List.<KnowledgeKey>of();
        return InspirationLinks.begin(s, InspirationLinks.match(s, id(rule), keys, materials, null).orElseThrow()).orElseThrow();
    }
    private static void alpha(KnowledgeService s) { InspirationLinks.finish(begin(s, "make_alpha", List.of()), true, false); }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void chainAndNoAutomaticOrKnowledgeLeak(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            load(h); var s = service();
            h.assertTrue(s.candidateLinks(64).isEmpty(), "institute cannot make or consume inspiration");
            h.assertTrue(!s.link(id("make_alpha"), List.of(KnowledgeKey.idea(id("source")))).succeeded(), "ordinary service entry cannot bypass manual game");
            alpha(s);
            h.assertTrue(s.state().inspirations().held().equals(Set.of(id("alpha"))), "one alpha created");
            h.assertTrue(!s.isActive(KnowledgeKey.idea(id("alpha"))) && !s.isActive(KnowledgeKey.result(id("alpha"))), "not permanent knowledge");
            h.assertTrue(InspirationLinks.preview(s, List.of(KnowledgeKey.idea(id("source"))), List.of()).isEmpty(), "cannot remake held output");
            var beta = begin(s, "make_beta", List.of(id("alpha")));
            h.assertTrue(!s.state().inspirations().available(id("alpha"), null), "input reserved");
            h.assertTrue(InspirationLinks.match(s, id("make_alpha"), List.of(KnowledgeKey.idea(id("source"))), List.of(), null).isEmpty(), "reserved alpha still occupies type");
            h.assertTrue(InspirationLinks.finish(beta, true, false), "weighted shared-tag link completes");
            h.assertTrue(!s.state().inspirations().occupied(id("alpha")) && s.state().inspirations().occupied(id("beta")), "input consumed output made");
            InspirationLinks.finish(begin(s, "final", List.of(id("beta"))), true, false);
            h.assertTrue(s.isActive(KnowledgeKey.idea(id("final"))) && !s.state().inspirations().occupied(id("beta")), "final idea learned");
            alpha(s);
            h.assertTrue(s.state().inspirations().successes(id("make_alpha")) == 2, "consumed materials can be made again");
            h.assertTrue(s.isActive(KnowledgeKey.idea(id("source"))), "knowledge input remains");
            h.succeed();
        } finally { KnowledgeLinkSessions.clear(); KnowledgeDefinitions.install(previous); }
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void failureCancellationCompetitionAndRestart(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            load(h); var s = service();
            var making = begin(s, "make_alpha", List.of());
            h.assertTrue(InspirationLinks.match(s, id("make_alpha"), List.of(KnowledgeKey.idea(id("source"))), List.of(), null).isEmpty(), "parallel output type claim");
            InspirationLinks.finish(making, true, false);
            var attempt = begin(s, "make_beta", List.of(id("alpha")));
            h.assertTrue(InspirationLinks.match(s, id("make_beta"), List.of(), List.of(id("alpha")), null).isEmpty(), "second player cannot use reserved singleton");
            var restarted = KnowledgeState.read(s.state().write());
            h.assertTrue(restarted.inspirations().held().contains(id("alpha")) && !restarted.inspirations().occupied(id("beta")), "unfinished game refunds only inputs at restart");
            InspirationLinks.refund(attempt);
            h.assertTrue(s.state().inspirations().held().contains(id("alpha")), "cancel refunds original singleton");
            var loss = begin(s, "make_beta", List.of(id("alpha")));
            InspirationLinks.finish(loss, false, false); InspirationLinks.refund(loss);
            h.assertTrue(!s.state().inspirations().occupied(id("alpha")) && !s.state().inspirations().occupied(id("beta")), "failure consumes, closing afterwards cannot refund");
            h.assertTrue(KnowledgeState.read(s.state().write()).inspirations().held().isEmpty(), "settled failure stays consumed after restart");
            alpha(s); var other = service(); alpha(other);
            s.state().merge(other.state()); s.state().merge(other.state());
            h.assertTrue(s.state().inspirations().held().size() == 1 && other.state().inspirations().held().isEmpty(), "team merge deduplicates and transfers once");
            h.succeed();
        } finally { KnowledgeLinkSessions.clear(); KnowledgeDefinitions.install(previous); }
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void actualGameWinResetLossAndReloadRefund(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            load(h); var s = service(); UUID player = UUID.randomUUID();
            h.assertTrue(KnowledgeLinkSessions.start(player, 1, BlockPos.ZERO, s, id("make_alpha"), List.of(KnowledgeKey.idea(id("source")))) == KnowledgeService.Status.SUCCESS, "actual game starts");
            var session = KnowledgeLinkSessions.session(player).orElseThrow();
            var solution = session.game().initWithSolution(GenerateInfo.all[session.numbers()], new Random(42)); session.game().setLvl(session.numbers());
            for (var pair : solution) KnowledgeLinkSessions.play(player, s, pair.getFirst(), pair.getSecond());
            var result = KnowledgeLinkSessions.play(player, s, ResearchGame.FINAL_CARD, null);
            h.assertTrue(result.state().equals("completed") && s.state().inspirations().held().contains(id("alpha")), "real solved game produces alpha");
            KnowledgeLinkSessions.start(player, 1, BlockPos.ZERO, s, id("make_beta"), List.of(), List.of(id("alpha")));
            var reset = KnowledgeLinkSessions.reset(player, s);
            h.assertTrue(reset.session() == null && !s.state().inspirations().occupied(id("alpha")), "reset consumes previous inputs; no free restart");
            alpha(s);
            KnowledgeLinkSessions.start(player, 1, BlockPos.ZERO, s, id("make_beta"), List.of(), List.of(id("alpha")));
            load(h); KnowledgeLinkSessions.check(player, s);
            h.assertTrue(s.state().inspirations().held().contains(id("alpha")), "reload cancels and refunds");
            // An unfinished board with no exposed cards has no legal action.
            KnowledgeLinkSessions.start(player, 1, BlockPos.ZERO, s, id("make_beta"), List.of(), List.of(id("alpha")));
            KnowledgeLinkSessions.session(player).orElseThrow().game().clear();
            var failed = KnowledgeLinkSessions.play(player, s, ResearchGame.FINAL_CARD, null);
            h.assertTrue(failed.state().equals("failed") && !s.state().inspirations().occupied(id("alpha")), "no legal moves means failure consumption");
            h.succeed();
        } finally { KnowledgeLinkSessions.clear(); KnowledgeDefinitions.install(previous); }
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void absentNumericThresholdAndDuplicateSlots(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            var pack = pack(); String root = "frostedresearch/knowledge/";
            var tag = com.google.gson.JsonParser.parseString(pack.get("tags/frostedresearch/knowledge_elements/parts.json")).getAsJsonObject();
            tag.getAsJsonArray("values").get(0).getAsJsonObject().addProperty("count", 1);
            pack.put("tags/frostedresearch/knowledge_elements/parts.json", tag.toString());
            var link = com.google.gson.JsonParser.parseString(pack.get(root + "links/make_beta.json")).getAsJsonObject();
            link.remove("tag_requirements"); pack.put(root + "links/make_beta.json", link.toString());
            h.assertTrue(KnowledgeDefinitions.reload(KnowledgeElementsTagsGameTests.resources(pack)).applied(), "optional threshold pack loads");
            var service = service(); alpha(service);
            h.assertTrue(InspirationLinks.match(service, id("make_beta"), List.of(), List.of(id("alpha")), null).isPresent(), "no numeric configuration means no numeric check");
            link.add("tag_requirements", com.google.gson.JsonParser.parseString("{\"tag_test:parts\":3}"));
            pack.put(root + "links/make_beta.json", link.toString());
            h.assertTrue(KnowledgeDefinitions.reload(KnowledgeElementsTagsGameTests.resources(pack)).applied(), "threshold enabled");
            h.assertTrue(InspirationLinks.match(service, id("make_beta"), List.of(), List.of(id("alpha")), null).isEmpty(), "configured threshold is checked");
            link.remove("tag_requirements");
            link.getAsJsonArray("inputs").add(com.google.gson.JsonParser.parseString("{\"name\":\"another\",\"tag\":\"tag_test:parts\"}"));
            pack.put(root + "links/make_beta.json", link.toString());
            h.assertTrue(KnowledgeDefinitions.reload(KnowledgeElementsTagsGameTests.resources(pack)).applied(), "two slot recipe loads");
            h.assertTrue(InspirationLinks.match(service, id("make_beta"), List.of(), List.of(id("alpha"), id("alpha")), null).isEmpty(), "same inspiration cannot occupy two slots");
            h.assertTrue(service.snapshot().getList("inspirations", net.minecraft.nbt.Tag.TAG_COMPOUND).size() == 1, "snapshot carries held materials separately");
            pack = pack();
            pack.put(root + "initial/source.json", "[{\"kind\":\"idea\",\"id\":\"tag_test:source\"}]");
            h.assertTrue(KnowledgeDefinitions.reload(KnowledgeElementsTagsGameTests.resources(pack)).applied(), "chain liveness definitions load");
            h.assertTrue(com.teammoeg.frostedresearch.knowledge.definition.KnowledgeLivenessValidator.validate(KnowledgeDefinitions.current()).stream()
                    .noneMatch(message -> message.contains("unreachable")), "static reachability follows inspiration producers without treating inspiration as knowledge");
            var old = service.state().write(); old.remove("inspirations"); old.putInt("schema_version", 5);
            h.assertTrue(KnowledgeState.read(old).inspirations().held().isEmpty(), "old saves gain an empty inspiration state");
            h.succeed();
        } finally { KnowledgeLinkSessions.clear(); KnowledgeDefinitions.install(previous); }
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void rejectedKnowledgeOutputRefundsMaterials(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        java.util.function.Consumer<com.teammoeg.frostedresearch.knowledge.event.KnowledgeOperationEvent.Check> reject = null;
        try {
            load(h); var service = service(); alpha(service);
            InspirationLinks.finish(begin(service, "make_beta", List.of(id("alpha"))), true, false);
            var attempt = begin(service, "final", List.of(id("beta")));
            reject = event -> {
                if (event.team().equals(service.teamId()) && event.element().key().equals(KnowledgeKey.idea(id("final")))) event.setCanceled(true);
            };
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(reject);
            h.assertTrue(!InspirationLinks.finish(attempt, true, false), "vetoed output is not a success");
            h.assertTrue(service.state().inspirations().held().contains(id("beta")), "output rejected in both archive and inbox refunds the input");
            h.assertTrue(!service.query(KnowledgeKey.idea(id("final"))).inInbox(), "cannot bypass receive veto through production fallback");
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(reject); reject = null;
            InspirationLinks.finish(begin(service, "final", List.of(id("beta"))), true, false);
            h.assertTrue(service.isActive(KnowledgeKey.idea(id("final"))) && !service.state().inspirations().occupied(id("beta")), "normal retry consumes once");
            h.succeed();
        } finally {
            if (reject != null) net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(reject);
            KnowledgeLinkSessions.clear(); KnowledgeDefinitions.install(previous);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void ideaTabMaterialsStayDistinctAndSearchable(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            load(h); var service = service(); alpha(service);
            var data = new com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData(service.snapshot());
            h.assertTrue(data.ideaInspirations("", "", "").size() == 1, "material appears beside ideas");
            h.assertTrue(data.ideaInspirations("alpha", "ACTIVE", "inspiration").size() == 1, "idea page material search and filters");
            h.assertTrue(data.ideaInspirations("missing", "", "").isEmpty(), "unrelated search excludes material");
            h.assertTrue(data.archive.stream().noneMatch(e -> e.key().id().equals(id("alpha").toString())), "presentation does not create a permanent archive entry");
            var pending = begin(service, "make_beta", List.of(id("alpha")));
            data = new com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData(service.snapshot());
            h.assertTrue(data.ideaInspirations("alpha", "ACTIVE", "").isEmpty(), "reserved input cannot appear usable");
            h.assertTrue(data.ideaInspirations("alpha", "DORMANT", "").size() == 1, "reserved singleton stays visible as unavailable");
            InspirationLinks.refund(pending); h.succeed();
        } finally { KnowledgeLinkSessions.clear(); KnowledgeDefinitions.install(previous); }
    }
}
