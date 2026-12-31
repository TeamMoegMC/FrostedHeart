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
package com.teammoeg.frostedresearch.knowledge;

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.teammoeg.chorda.dataholders.team.AbstractTeam;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.bootstrap.common.ToolCompat;
import com.teammoeg.frostedheart.content.research.KnowledgeViews;
import com.teammoeg.frostedheart.content.utility.oredetect.ProspectorPick;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.ResearchHooks;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphLayout;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel.Card;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel.Kind;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel.Tie;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeGraphModel.Wire;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeSnapshotPacket;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeSnapshotTransfer;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.network.NetworkDirection;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 知识札记的三件事：编辑模式只把全部定义发给有权限、又打开了它的玩家，也只为这名玩家放行研究锁；五种成果的内容原样送到客户端；脉络图画出想法真正的来处，
 * 方块不重叠，线不穿过方块。
 * <p>
 * Three things about the journal: the edit mode sends every definition only to a player who has the permission and turned
 * it on, and lifts the research locks for that player alone; what the five types of results give reaches the client unchanged; and the relations graph shows what really led
 * to each idea, with no block over another and no line through one.
 */
@GameTestHolder("frostedresearch_journal")
@PrefixGameTestTemplate(false)
public final class KnowledgeJournalGameTests {
    private static final ResourceLocation NETWORK = new ResourceLocation(FRMain.MODID, "network");
    /** The number the channel gives snapshot fragments; other messages share it at login. */
    private static final int SNAPSHOT = ((ClientboundCustomPayloadPacket) FRNetwork.INSTANCE.get().toVanillaPacket(new KnowledgeSnapshotPacket(
            new KnowledgeSnapshotTransfer.Fragment(UUID.randomUUID(), 0, 1, new byte[0])), NetworkDirection.PLAY_TO_CLIENT)).getData().readUnsignedByte();
    private static final AcquisitionSource GIVEN = new AcquisitionSource("command", Optional.empty(), 42);

    private KnowledgeJournalGameTests() {
    }

    // --- a small datapack ------------------------------------------------------------------------------------------------

    private static ResourceLocation id(String path) {
        return new ResourceLocation("tag_test", path);
    }

    private static KnowledgeKey idea(String path) {
        return KnowledgeKey.idea(id(path));
    }

    private static KnowledgeKey result(String path) {
        return KnowledgeKey.result(id(path));
    }

    /**
     * Charcoal picked up gives {@code embers}, which opens {@code grate}. The design of the grate gives {@code draught} to
     * who has seen a campfire, and opens {@code smoke} without any idea. {@code draught} opens {@code bellows}; what comes
     * of that and a stick are linked into {@code lathe}, as two ideas could be instead. {@code echo_a} and {@code echo_b}
     * each come of what the other's study gives, and a furnace could lead to the second.
     */
    private static void load(GameTestHelper helper) {
        Map<String, String> pack = new LinkedHashMap<>();
        idea(pack, "embers", "'projects':['tag_test:grate']," + triggered("", "'event':'frostedresearch:item_obtained'," + subject("item", "charcoal")));
        idea(pack, "draught", triggered("{" + seen("block", "campfire") + "}", learned("grate_design")));
        idea(pack, "lathe", "'projects':['tag_test:turning']");
        idea(pack, "echo_a", "'projects':['tag_test:echo_a']," + triggered("", learned("echo_b_finding")));
        idea(pack, "echo_b", "'projects':['tag_test:echo_b']," + triggered("", learned("echo_a_finding")));
        result(pack, "grate_design", "'type':'design','recipes':['minecraft:furnace','minecraft:stick']");
        result(pack, "smoke_finding", "'type':'finding'");
        result(pack, "bellows_construction", "'type':'construction','multiblocks':['immersiveengineering:multiblocks/coke_oven']");
        result(pack, "bellows_finding", "'type':'finding','views':['tag_test:pressure','frostedheart:refugee_language']");
        result(pack, "turning_procedure", "'type':'procedure','usable_blocks':['minecraft:grindstone'],'tool_actions':['turn','" + ToolCompat.proPick.name() + "']");
        result(pack, "turning_prototype", "'type':'prototype','modifiers':{'tag_test:speed':0.25,'tag_test:wear':2.0}");
        result(pack, "echo_a_finding", "'type':'finding'");
        result(pack, "echo_b_finding", "'type':'finding'");
        project(pack, "grate", "", "grate_design");
        project(pack, "smoke", ",'access':{'conditions':{'grate':{" + known("result", "grate_design") + "}},'discover_any':['grate']}", "smoke_finding");
        project(pack, "bellows", ",'access':{'conditions':{'idea':{" + known("idea", "draught") + "}},'start_all':['idea']}", "bellows_construction", "bellows_finding");
        project(pack, "turning", "", "turning_procedure", "turning_prototype");
        project(pack, "echo_a", "", "echo_a_finding");
        project(pack, "echo_b", "", "echo_b_finding");
        link(pack, "lathe_by_hand", "lathe", known("result", "bellows_construction"), seen("item", "stick"));
        link(pack, "lathe_by_thought", "lathe", known("idea", "embers"), known("idea", "draught"));
        link(pack, "echo_by_sight", "echo_b", seen("block", "furnace"));
        var loaded = KnowledgeDefinitions.reload(KnowledgeElementsTagsGameTests.resources(pack));
        helper.assertTrue(loaded.applied(), "the test pack must load: " + loaded.diagnostics());
    }

    private interface Check {
        void run() throws IOException, CommandSyntaxException;
    }

    /** Runs a check with the test pack's definitions, and puts back those that were there. */
    private static void withPack(GameTestHelper helper, Check check) throws IOException, CommandSyntaxException {
        var previous = KnowledgeDefinitions.current();
        try {
            load(helper);
            check.run();
            helper.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    private static void idea(Map<String, String> pack, String name, String rest) {
        file(pack, "ideas/" + name, "{'title':'" + name + "','icon':'minecraft:paper'," + rest + "}");
    }

    private static void result(Map<String, String> pack, String name, String effect) {
        file(pack, "results/" + name, "{'title':'" + name + "','icon':'minecraft:paper','result':{'id':'tag_test:" + name + "'," + effect + "}}");
    }

    private static void project(Map<String, String> pack, String name, String rest, String... results) {
        file(pack, "projects/" + name, "{'title':'" + name + "','icon':'minecraft:paper','results':"
                + Stream.of(results).map(result -> "'tag_test:" + result + "'").toList() + rest + "}");
    }

    private static void link(Map<String, String> pack, String name, String output, String... inputs) {
        List<String> slots = new ArrayList<>();
        for (String input : inputs) slots.add("{'name':'" + slots.size() + "'," + input + "}");
        file(pack, "links/" + name, "{'inputs':" + slots + ",'output':'tag_test:" + output + "'}");
    }

    private static void file(Map<String, String> pack, String path, String json) {
        pack.put(KnowledgeDefinitions.ROOT + path + ".json", json.replace('\'', '"'));
    }

    private static String triggered(String required, String trigger) {
        return "'acquisition':{'chance':1.0,'required':[" + required + "],'triggers':[{" + trigger + "}]}";
    }

    private static String learned(String result) {
        return "'event':'frostedresearch:knowledge_learned','subject':{" + known("result", result) + "}";
    }

    private static String subject(String type, String object) {
        return "'subject':{" + seen(type, object) + "}";
    }

    private static String known(String kind, String name) {
        return "'kind':'" + kind + "','definition':'tag_test:" + name + "'";
    }

    private static String seen(String type, String object) {
        return "'kind':'observation','observation_type':'" + type + "','conditions':[{'field':'object','operator':'eq',"
                + "'value':{'state':'known','type':'string','text':'minecraft:" + object + "'}}]";
    }

    private static KnowledgeElement observation(Observation.Type type, String object) {
        return KnowledgeElement.observation(new Observation(UUID.randomUUID(), type, new ResourceLocation(object), Map.of(),
                Observation.Source.command(), Optional.empty()));
    }

    /** Files an observation, as a player who looked at something does. */
    private static KnowledgeKey see(GameTestHelper helper, KnowledgeService service, Observation.Type type, String object) {
        var seen = observation(type, object);
        helper.assertTrue(service.learn(seen, new AcquisitionSource("observation", Optional.empty(), 42), KnowledgeService.Grant.NORMAL).succeeded(),
                "file the observation of " + object);
        return seen.key();
    }

    private static UUID start(GameTestHelper helper, KnowledgeService service, String project) {
        var run = service.startResearch(id(project));
        helper.assertTrue(run.isPresent(), project + " can be started: " + service.researchStartStatus(id(project)));
        return run.orElseThrow();
    }

    private static void study(GameTestHelper helper, KnowledgeService service, String project) {
        helper.assertTrue(service.completeResearch(start(helper, service, project)).stream().allMatch(KnowledgeService.OperationResult::succeeded),
                "finish " + project);
    }

    private static KnowledgeService service() {
        return new KnowledgeService(UUID.randomUUID(), new KnowledgeState(), 42, () -> {
        });
    }

    // --- players ---------------------------------------------------------------------------------------------------------

    /** A player with a connection that keeps what is sent; a GameTest server gives no one permissions, so the test does. */
    private static final class Reader extends ServerPlayer implements AutoCloseable {
        private final EmbeddedChannel channel;
        int permissions;

        Reader(GameTestHelper helper, String name, int permissions) {
            super(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
            this.permissions = permissions;
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            connection.setProtocol(ConnectionProtocol.PLAY);
            // What an earlier session left on the player is there before the login is handled.
            KnowledgeEditMode.store(this, true);
            server.getPlayerList().placeNewPlayer(connection, this);
        }

        @Override
        protected int getPermissionLevel() {
            return permissions;
        }

        int run(String command) throws CommandSyntaxException {
            var commands = new CommandDispatcher<CommandSourceStack>();
            commands.register(KnowledgeEditMode.command());
            return commands.execute(command, createCommandSourceStack());
        }

        boolean refused(String command) {
            try {
                run(command);
                return false;
            } catch (CommandSyntaxException refused) {
                return true;
            }
        }

        /** What the journal shows by the newest snapshot since the last call, or null when none was sent. */
        KnowledgeJournalData journal() throws IOException {
            var snapshot = snapshot();
            return snapshot == null ? null : new KnowledgeJournalData(snapshot.archiveView());
        }

        KnowledgeSyncSnapshot snapshot() throws IOException {
            var parts = new KnowledgeSnapshotTransfer.Accumulator();
            KnowledgeSyncSnapshot newest = null;
            for (Object message; (message = channel.readOutbound()) != null; ) {
                if (!(message instanceof ClientboundCustomPayloadPacket payload) || !payload.getIdentifier().equals(NETWORK)) continue;
                var buffer = payload.getData();
                if (buffer.readUnsignedByte() != SNAPSHOT) continue;
                var whole = parts.accept(new KnowledgeSnapshotTransfer.Fragment(buffer.readUUID(), buffer.readVarInt(), buffer.readVarInt(),
                        buffer.readByteArray(KnowledgeSnapshotTransfer.CHUNK_BYTES)));
                if (whole.isPresent()) newest = KnowledgeSyncSnapshot.CODEC.parse(NbtOps.INSTANCE, whole.get())
                        .getOrThrow(false, error -> FRMain.LOGGER.error("Knowledge snapshot: {}", error));
            }
            return newest;
        }

        @Override
        public void close() {
            if (server.getPlayerList().getPlayers().contains(this)) server.getPlayerList().remove(this);
            channel.finishAndReleaseAll();
        }
    }

    private record Team(UUID getId, String getName, List<ServerPlayer> members) implements AbstractTeam {
        @Override
        public UUID getOwner() {
            return getId;
        }

        @Override
        public Collection<ServerPlayer> getOnlineMembers() {
            return members;
        }
    }

    // --- the edit mode ---------------------------------------------------------------------------------------------------

    @GameTest(template = "empty", batch = "journal_edit_mode", timeoutTicks = 100)
    public static void onlyOperatorsTurnTheEditModeOn(GameTestHelper helper) throws IOException, CommandSyntaxException {
        withPack(helper, () -> {
            try (var player = new Reader(helper, "journal-player", 0); var operator = new Reader(helper, "journal-operator", 2)) {
                helper.assertTrue(!player.journal().editing, "a player without the permission gets the ordinary journal at login");
                player.permissions = 2;
                helper.assertTrue(!KnowledgeEditMode.active(player), "and the login cleared what an earlier session had left on");
                helper.assertTrue(operator.journal().editing && KnowledgeEditMode.active(operator), "an operator's switch outlasts the session");

                player.permissions = 0;
                helper.assertTrue(player.refused("edit") && player.refused("edit on") && player.refused("edit off")
                        && !KnowledgeEditMode.active(player) && player.journal() == null, "the command is not there for others");

                helper.assertTrue(operator.run("edit") == 1 && !KnowledgeEditMode.active(operator) && !operator.journal().editing, "it flips to off");
                helper.assertTrue(operator.run("edit") == 1 && KnowledgeEditMode.active(operator) && operator.journal().editing, "and to on");
                helper.assertTrue(operator.run("edit off") == 1 && !operator.journal().editing, "off");
                helper.assertTrue(operator.run("edit on") == 1 && operator.journal().editing, "on");
                helper.assertTrue(operator.run("edit on journal-player") == 0 && !KnowledgeEditMode.active(player) && player.journal() == null,
                        "an operator cannot turn it on for a player without the permission");
                player.permissions = 2;
                helper.assertTrue(operator.run("edit on journal-player") == 1 && player.journal().editing, "but can for another operator");
            }
        });
    }

    @GameTest(template = "empty", batch = "journal_edit_mode", timeoutTicks = 100)
    public static void definitionsGoToTheOperatorAlone(GameTestHelper helper) throws IOException, CommandSyntaxException {
        withPack(helper, () -> {
            try (var operator = new Reader(helper, "journal-operator", 2); var teammate = new Reader(helper, "journal-teammate", 0)) {
                var team = CTeamDataManager.INSTANCE.get(new Team(UUID.randomUUID(), "Cinder Row", List.of(operator, teammate)));
                var service = KnowledgeService.forTeam(team, 42);
                service.learn(KnowledgeElement.idea(id("embers")), GIVEN, KnowledgeService.Grant.COMMAND);
                TeamResearchService.flush(team);
                operator.journal();
                teammate.journal();
                var before = service.state().write();

                TeamResearchService.sync(team);
                TeamResearchService.flush(team);
                var all = operator.journal();
                var own = teammate.journal();
                var definitions = KnowledgeDefinitions.current();
                helper.assertTrue(all.editing && keys(all.catalogue).equals(Stream.concat(definitions.ideas().keySet().stream().map(KnowledgeKey::idea),
                        definitions.results().keySet().stream().map(KnowledgeKey::result)).collect(Collectors.toSet())), "every idea and result");
                helper.assertTrue(all.has(idea("embers")) && !all.has(idea("lathe")) && !all.has(result("grate_design")), "and which of them the team has");
                helper.assertTrue(all.creativeProjects.stream().map(KnowledgeJournalData.Project::id).collect(Collectors.toSet())
                        .equals(definitions.projects().keySet().stream().map(ResourceLocation::toString).collect(Collectors.toSet())), "every project");
                helper.assertTrue(all.disclosed("tag_test:grate") && !all.disclosed("tag_test:turning"), "and which of them the team has come across");
                var lathe = all.definitions.get(idea("lathe"));
                helper.assertTrue(lathe.links().stream().map(KnowledgeJournalData.Origin.Link::rule).collect(Collectors.toSet())
                        .equals(Set.of("tag_test:lathe_by_hand", "tag_test:lathe_by_thought"))
                        && lathe.projects().equals(List.of("tag_test:turning")) && lathe.triggers().isEmpty(), "both links of an idea and what it opens");
                var draught = all.definitions.get(idea("draught"));
                helper.assertTrue(draught.links().isEmpty() && draught.required().size() == 1 && draught.triggers().size() == 1
                        && draught.triggers().get(0).terms().get(0).key().equals(result("grate_design")) && draught.chance() == 1
                        && draught.projects().equals(List.of("tag_test:bellows")), "what an idea is triggered by, and a project that asks for it");

                helper.assertTrue(!own.editing && keys(own.catalogue).equals(Set.of(idea("embers"))) && own.creativeProjects.isEmpty()
                        && own.definitions.isEmpty() && own.projects.size() == 1, "a teammate gets only what the team has");
                helper.assertTrue(own.entry(idea("lathe")) == null && own.entry(result("bellows_finding")) == null, "and nothing about the rest");

                // The switch stays, but it counts for nothing without the permission.
                operator.permissions = 1;
                TeamResearchService.send(operator, team);
                var lost = operator.journal();
                helper.assertTrue(!lost.editing && lost.definitions.isEmpty() && lost.catalogue.size() == 1, "a lost permission ends it at the next snapshot");
                helper.assertTrue(service.state().write().equals(before), "looking changes nothing the team knows");
            }
        });
    }

    /** The pack's locks that let this player through; the last one is for a machine of the player's team. */
    private static Set<String> open(GameTestHelper helper, Reader player) {
        var recipe = player.server.getRecipeManager().byKey(new ResourceLocation("minecraft:furnace")).orElseThrow();
        var oven = MultiblockHandler.getByUniqueName(new ResourceLocation("immersiveengineering:multiblocks/coke_oven"));
        var open = new HashSet<String>();
        if (ResearchHooks.canUseRecipe(player, recipe)) open.add("craft");
        if (ResearchHooks.canFormMultiblock(player, oven)) open.add("build");
        if (ResearchHooks.canUseBlock(player, Blocks.GRINDSTONE)) open.add("use");
        if (KnowledgeViews.speaksRefugeeLanguage(player)) open.add("view");
        if (ProspectorPick.doProspect(player, helper.getLevel(), helper.absolutePos(BlockPos.ZERO), FHItems.iron_pro_pick.asStack(), InteractionHand.MAIN_HAND)
                != InteractionResult.FAIL) open.add("tool");
        if (ResearchHooks.canUseRecipe(CTeamDataManager.get(player).getId(), recipe)) open.add("machine");
        return open;
    }

    @GameTest(template = "empty", batch = "journal_edit_mode", timeoutTicks = 100)
    public static void noResearchLockHoldsForTheOperator(GameTestHelper helper) throws IOException, CommandSyntaxException {
        withPack(helper, () -> {
            try (var player = new Reader(helper, "journal-player", 0); var operator = new Reader(helper, "journal-operator", 2)) {
                var all = Set.of("craft", "build", "use", "view", "tool", "machine");
                helper.assertTrue(open(helper, operator).equals(all), "every lock is open in the edit mode: " + open(helper, operator));
                helper.assertTrue(open(helper, player).isEmpty(), "and holds for everyone else: " + open(helper, player));
                var furnace = new ResourceLocation("minecraft:furnace");
                var told = operator.snapshot();
                helper.assertTrue(told.technology().recipe(furnace).allowed() && told.technology().managedMultiblocks().isEmpty()
                        && told.knowledge().managedViews().isEmpty() && !told.archiveView().contains(LockedAccessHints.VIEW_KEY),
                        "the client, and JEI with it, is told of no lock");
                var others = player.snapshot();
                helper.assertTrue(!others.technology().recipe(furnace).allowed() && !others.archiveView().getList(LockedAccessHints.VIEW_KEY, Tag.TAG_COMPOUND).isEmpty(),
                        "others are told what is locked");

                operator.permissions = 1;
                helper.assertTrue(open(helper, operator).isEmpty(), "the locks are back at once without the permission: " + open(helper, operator));
                operator.permissions = 2;
                operator.run("edit off");
                helper.assertTrue(open(helper, operator).isEmpty() && !operator.snapshot().technology().recipe(furnace).allowed(),
                        "and once it is off: " + open(helper, operator));
            }
        });
    }

    private static Set<KnowledgeKey> keys(List<KnowledgeJournalData.Entry> entries) {
        return entries.stream().map(KnowledgeJournalData.Entry::key).collect(Collectors.toSet());
    }

    @GameTest(template = "empty", batch = "journal_results", timeoutTicks = 60)
    public static void resultsOfEveryTypeArriveWhole(GameTestHelper helper) throws IOException, CommandSyntaxException {
        withPack(helper, () -> {
            var names = List.of("grate_design", "bellows_construction", "bellows_finding", "turning_procedure", "turning_prototype");
            helper.assertTrue(names.stream().map(name -> KnowledgeDefinitions.current().results().get(id(name)).result().type()).distinct().count()
                    == ResearchResult.ResultType.values().length, "one result of every type");
            var undiscovered = journal(KnowledgeView.create(service(), false, true));
            var service = service();
            for (String name : names) service.receive(KnowledgeElement.result(id(name)), GIVEN);
            var inbox = journal(service.snapshot());
            service.learnInbox(names.stream().map(KnowledgeJournalGameTests::result).toList());
            var archive = journal(service.snapshot());
            for (String name : names) {
                var defined = KnowledgeDefinitions.current().results().get(id(name)).result();
                for (var journal : List.of(undiscovered, inbox, archive))
                    helper.assertTrue(defined.equals(journal.entry(result(name)).effect()), name + " must arrive as defined");
            }
            helper.assertTrue(inbox.inbox.size() == names.size() && archive.archive.size() == names.size() && !undiscovered.has(result("grate_design")),
                    "received, learned and not yet had");
        });
    }

    /** Sends a snapshot through the fragments the client puts together. */
    private static KnowledgeJournalData journal(CompoundTag snapshot) throws IOException {
        var parts = new KnowledgeSnapshotTransfer.Accumulator();
        Optional<CompoundTag> whole = Optional.empty();
        for (var fragment : KnowledgeSnapshotTransfer.split(snapshot)) whole = parts.accept(fragment);
        return new KnowledgeJournalData(whole.orElseThrow());
    }

    // --- the relations graph ---------------------------------------------------------------------------------------------

    private static KnowledgeGraphModel graph(CompoundTag snapshot) throws IOException {
        return new KnowledgeGraphModel(journal(snapshot), false, project -> Component.empty());
    }

    private static String node(KnowledgeKey key) {
        return KnowledgeGraphModel.id(key);
    }

    private static String node(String project) {
        return KnowledgeGraphModel.id("tag_test:" + project);
    }

    /** What the lines of one sort that end at a node come from. */
    private static Set<String> sources(KnowledgeGraphModel graph, Tie tie, String to) {
        return graph.wires.stream().filter(wire -> wire.to().equals(to) && wire.tie() == tie).map(Wire::from).collect(Collectors.toSet());
    }

    private static Set<Kind> kinds(KnowledgeGraphModel graph, Set<String> nodes) {
        return nodes.stream().map(id -> graph.card(id).node().kind()).collect(Collectors.toSet());
    }

    @GameTest(template = "empty", batch = "journal_graph", timeoutTicks = 60)
    public static void graphShowsWhatLedToEachIdea(GameTestHelper helper) throws IOException, CommandSyntaxException {
        withPack(helper, () -> {
            var service = service();
            var furnace = see(helper, service, Observation.Type.BLOCK, "minecraft:furnace");
            var campfire = see(helper, service, Observation.Type.BLOCK, "minecraft:campfire");
            var stick = see(helper, service, Observation.Type.ITEM, "minecraft:stick");
            IdeaAcquisitionService.fire(service, List.of(new IdeaAcquisitionService.Signal(IdeaAcquisitionService.ITEM_OBTAINED,
                    observation(Observation.Type.ITEM, "minecraft:charcoal"))), () -> 0);
            study(helper, service, "grate");
            helper.assertTrue(service.isActive(idea("draught")), "the grate's design brings the next idea to who has seen a campfire");
            study(helper, service, "bellows");
            helper.assertTrue(service.link(id("lathe_by_hand"), List.of(result("bellows_construction"), stick)).succeeded(), "link two of the finds");
            start(helper, service, "turning");
            service.learn(KnowledgeElement.idea(id("echo_a")), GIVEN, KnowledgeService.Grant.COMMAND);
            var graph = graph(service.snapshot());

            var drawn = graph.cards.stream().map(card -> card.node().id()).collect(Collectors.toSet());
            helper.assertTrue(drawn.containsAll(Stream.of("embers", "draught", "lathe", "echo_a").map(name -> node(idea(name))).toList()), "every idea the team has");
            helper.assertTrue(!drawn.contains(node(furnace)), "an observation that led nowhere stays out");
            helper.assertTrue(!drawn.contains(node(idea("echo_b"))) && !drawn.contains(node("echo_b")) && !drawn.contains(node(result("echo_b_finding"))),
                    "nothing hints at an idea the team has not had");

            var embers = sources(graph, Tie.TRIGGER, node(idea("embers")));
            helper.assertTrue(embers.size() == 1 && kinds(graph, embers).equals(Set.of(Kind.EVENT)), "an item picked up is on no record, so it is an event: " + embers);
            helper.assertTrue(sources(graph, Tie.TRIGGER, node(idea("draught"))).equals(Set.of(node(result("grate_design")), node(campfire))),
                    "what triggered an idea and what that asked for");
            helper.assertTrue(sources(graph, Tie.LINK, node(idea("lathe"))).equals(Set.of(node(result("bellows_construction")), node(stick))),
                    "the link that was made, and not the one that could have been");
            helper.assertTrue(kinds(graph, sources(graph, Tie.GIVEN, node(idea("echo_a")))).equals(Set.of(Kind.GIVEN)), "an idea given by command only gets a mark");
            helper.assertTrue(sources(graph, Tie.RESEARCH, node("bellows")).equals(Set.of(node(idea("draught")))), "a study hangs below its idea");
            helper.assertTrue(sources(graph, Tie.RESEARCH, node("smoke")).equals(Set.of(node(result("grate_design")))), "or starts at the result that opened it");
            for (String name : List.of("bellows_construction", "bellows_finding"))
                helper.assertTrue(sources(graph, Tie.RESEARCH, node(result(name))).equals(Set.of(node("bellows"))) && graph.card(node(result(name))).node().owned(),
                        "both results hang below their study");
            for (String name : List.of("turning_procedure", "turning_prototype", "smoke_finding"))
                helper.assertTrue(!graph.card(node(result(name))).node().owned(), name + " is still to come");
            helper.assertTrue(graph.wires.stream().filter(wire -> wire.tie() == Tie.RESEARCH && wire.to().startsWith("knowledge:RESULT"))
                    .allMatch(wire -> wire.faint() != graph.card(wire.to()).node().owned()), "only finished studies stand out");
            helper.assertTrue(graph.focus.node().id().equals(node("turning")), "it opens at the study in progress");

            var lineage = graph.lineage(node(idea("draught")));
            helper.assertTrue(Stream.of(node(campfire), node(result("grate_design")), node("grate"), node(idea("embers"))).allMatch(lineage.causes()::contains)
                    && Stream.of(node("bellows"), node(result("bellows_construction")), node(idea("lathe")), node("turning")).allMatch(lineage.effects()::contains)
                    && !lineage.contains(node("smoke")) && !lineage.contains(node(stick)) && !lineage.contains(node(idea("echo_a"))),
                    "all an idea came from and all that came of it, and nothing else");
            tidy(helper, graph, "a team's graph");
            helper.assertTrue(drawing(graph).equals(drawing(graph(service.snapshot()))), "the same knowledge draws the same graph");
        });
    }

    @GameTest(template = "empty", batch = "journal_graph", timeoutTicks = 60)
    public static void graphOfTheEditModeShowsEveryDefinition(GameTestHelper helper) throws IOException, CommandSyntaxException {
        withPack(helper, () -> {
            var graph = graph(KnowledgeView.create(service(), false, true));
            complete(helper, graph);
            helper.assertTrue(graph.cards.stream().filter(card -> card.node().kind() == Kind.IDEA).noneMatch(card -> card.node().owned()), "as outlines, for a team without any");
            var links = graph.joints.stream().filter(joint -> joint.tie() == Tie.LINK && joint.to().equals(node(idea("lathe")))).map(KnowledgeGraphModel.Joint::from).toList();
            helper.assertTrue(links.size() == 2 && links.stream().anyMatch(from -> Set.copyOf(from).equals(Set.of(node(idea("embers")), node(idea("draught")))))
                    && links.stream().anyMatch(from -> from.contains(node(result("bellows_construction"))) && kinds(graph, Set.copyOf(from)).equals(Set.of(Kind.RESULT, Kind.OBSERVATION))),
                    "each link by itself: " + links);
            helper.assertTrue(kinds(graph, sources(graph, Tie.TRIGGER, node(idea("draught")))).equals(Set.of(Kind.RESULT, Kind.OBSERVATION)), "the trigger and what it asks for");
            helper.assertTrue(sources(graph, Tie.RESEARCH, node("smoke")).equals(Set.of(node(result("grate_design")))), "a study without an idea");
            helper.assertTrue(sources(graph, Tie.RESEARCH, node("bellows")).equals(Set.of(node(idea("draught")))), "a study that asks for an idea hangs below it");
            // One of the two lines would lead back, so a small square with the same icon stands in for where it starts.
            var circle = Stream.of("echo_a_finding", "echo_b_finding")
                    .map(name -> graph.cards.stream().filter(card -> card.node().id().equals(node(result(name)))).toList()).toList();
            helper.assertTrue(circle.stream().mapToInt(List::size).sum() == 3 && circle.stream().flatMap(List::stream).filter(Card::small).count() == 1
                    && circle.stream().noneMatch(cards -> cards.get(0).small()), "two ideas that lead to each other");
            helper.assertTrue(sources(graph, Tie.TRIGGER, node(idea("echo_a"))).equals(Set.of(node(result("echo_b_finding"))))
                    && sources(graph, Tie.TRIGGER, node(idea("echo_b"))).equals(Set.of(node(result("echo_a_finding")))), "both still show what they come of");
            tidy(helper, graph, "the graph of every definition");
        });
    }

    /** The companion pack's own knowledge, all of it at once and as a team that has studied everything sees it. */
    @GameTest(template = "empty", batch = "journal_graph", timeoutTicks = 200)
    public static void graphOfTheWholePackStaysReadable(GameTestHelper helper) throws IOException {
        if (!Files.isDirectory(KnowledgeGuidanceGameTests.findCompanionKnowledge())) {
            FRMain.LOGGER.info("Skipping graphOfTheWholePackStaysReadable: the companion pack is not beside this checkout");
            helper.succeed();
            return;
        }
        var previous = KnowledgeDefinitions.current();
        try {
            SteamPowerGameTests.install();
            var every = graph(KnowledgeView.create(service(), false, true));
            complete(helper, every);
            tidy(helper, every, "the pack's definitions");
            helper.assertTrue(drawing(every).equals(drawing(graph(KnowledgeView.create(service(), false, true)))), "drawn the same twice");

            var service = service();
            // Always in the same order, as the order things were learnt in decides where they stand.
            KnowledgeDefinitions.current().ideas().keySet().stream().sorted()
                    .forEach(idea -> service.learn(KnowledgeElement.idea(idea), GIVEN, KnowledgeService.Grant.COMMAND));
            KnowledgeDefinitions.current().orderedProjects().forEach(project -> {
                service.completeCreativeResearch(project);
                KnowledgeDefinitions.current().projects().get(project).stages().stream().flatMap(stage -> stage.completionFindings().stream())
                        .forEach(finding -> service.learn(KnowledgeElement.result(finding), GIVEN, KnowledgeService.Grant.COMMAND));
            });
            var late = graph(service.snapshot());
            helper.assertTrue(keys(new KnowledgeJournalData(service.snapshot()).archive).stream().allMatch(key -> late.card(node(key)) != null), "all that a team has");
            helper.assertTrue(late.cards.stream().allMatch(card -> card.node().owned()), "a team that has studied everything has no outlines left");
            tidy(helper, late, "a finished team's graph");
            FRMain.LOGGER.info("Relations graph of the pack: {} x {} with every definition, {} x {} for a finished team",
                    every.width, every.height, late.width, late.height);
            helper.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    /** Every idea, result and project that is defined has its place. */
    private static void complete(GameTestHelper helper, KnowledgeGraphModel graph) {
        var drawn = graph.cards.stream().filter(card -> !card.small()).map(card -> card.node().id()).collect(Collectors.toSet());
        var definitions = KnowledgeDefinitions.current();
        var missing = Stream.of(definitions.ideas().keySet().stream().map(idea -> node(KnowledgeKey.idea(idea))),
                definitions.results().keySet().stream().map(result -> node(KnowledgeKey.result(result))),
                definitions.projects().keySet().stream().map(project -> KnowledgeGraphModel.id(project.toString())))
                .flatMap(nodes -> nodes).filter(node -> !drawn.contains(node)).toList();
        helper.assertTrue(missing.isEmpty(), "not on the graph: " + missing);
    }

    /** No card over another, every line level or upright and between the cards it joins, and none through a third. */
    private static void tidy(GameTestHelper helper, KnowledgeGraphModel graph, String what) {
        for (int i = 0; i < graph.cards.size(); i++) {
            Card card = graph.cards.get(i);
            helper.assertTrue(card.x() >= 0 && card.y() >= 0 && card.x() + card.width() <= graph.width && card.y() + card.height() <= graph.height,
                    what + ": outside the canvas " + card.node().id());
            for (Card other : graph.cards.subList(i + 1, graph.cards.size()))
                helper.assertTrue(!crosses(card, other.x(), other.y(), other.x() + other.width(), other.y() + other.height()),
                        what + ": " + card.node().id() + " over " + other.node().id());
        }
        for (Wire wire : graph.wires) way(helper, graph, what, Set.of(wire.from(), wire.to()), wire.points());
        for (var joint : graph.joints) {
            var ends = new HashSet<>(joint.from());
            ends.add(joint.to());
            way(helper, graph, what, ends, joint.points());
        }
    }

    private static void way(GameTestHelper helper, KnowledgeGraphModel graph, String what, Set<String> ends, int[] points) {
        for (int i = 0; i + 3 < points.length; i += 2) {
            int left = Math.min(points[i], points[i + 2]), right = Math.max(points[i], points[i + 2]);
            int top = Math.min(points[i + 1], points[i + 3]), bottom = Math.max(points[i + 1], points[i + 3]);
            helper.assertTrue(left == right || top == bottom, what + ": a slanted line between " + ends);
            for (Card card : graph.cards)
                helper.assertTrue(ends.contains(card.node().id()) || !crosses(card, left, top, right, bottom),
                        what + ": the line between " + ends + " runs through " + card.node().id());
        }
    }

    private static boolean crosses(Card card, int left, int top, int right, int bottom) {
        return left < card.x() + card.width() && right > card.x() && top < card.y() + card.height() && bottom > card.y();
    }

    private static List<String> drawing(KnowledgeGraphModel graph) {
        return Stream.concat(graph.cards.stream().map(card -> card.node().id() + " " + card.x() + "," + card.y() + " " + card.width() + "x" + card.height()),
                graph.wires.stream().map(wire -> wire.from() + " > " + wire.to() + " " + wire.tie() + " " + wire.faint() + " " + Arrays.toString(wire.points()))).toList();
    }

    /** Graphs of all shapes, with circles, lines across many columns and boxes no line reaches. */
    @GameTest(template = "empty", batch = "journal_graph", timeoutTicks = 200)
    public static void layoutKeepsBoxesAndLinesApart(GameTestHelper helper) {
        for (int seed = 0; seed < 250; seed++) {
            Random random = new Random(seed);
            int count = 1 + random.nextInt(seed % 10 == 0 ? 100 : 30);
            List<KnowledgeGraphLayout.Box> boxes = new ArrayList<>();
            List<int[]> exits = new ArrayList<>(), entries = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int[] exit = new int[1 + random.nextInt(6)], entry = new int[1 + random.nextInt(3)];
                Arrays.setAll(exit, n -> n == 0 ? 13 : 30 + 23 * n);
                Arrays.setAll(entry, n -> 10 + 20 * n);
                boxes.add(new KnowledgeGraphLayout.Box(152, Math.max(20 + 23 * exit.length, 20 * entry.length), new int[]{0, 18, 42}[random.nextInt(3)]));
                exits.add(exit);
                entries.add(entry);
            }
            List<KnowledgeGraphLayout.Line> lines = new ArrayList<>();
            Set<List<Integer>> taken = new HashSet<>();
            for (int i = random.nextInt(count * 2 + 1); i > 0; i--) {
                // Most lines lead on; some lead back, or to where they began.
                int a = random.nextInt(count), b = random.nextInt(count), from = random.nextInt(12) == 0 ? a : Math.min(a, b), to = from == a ? b : a;
                int row = random.nextInt(entries.get(to).length);
                if (taken.add(List.of(to, row)))
                    lines.add(new KnowledgeGraphLayout.Line(from, exits.get(from)[random.nextInt(exits.get(from).length)], to, entries.get(to)[row]));
            }
            var layout = new KnowledgeGraphLayout(boxes, lines);
            var again = new KnowledgeGraphLayout(boxes, lines);
            String what = "layout " + seed;
            helper.assertTrue(Arrays.equals(layout.x, again.x) && Arrays.equals(layout.y, again.y), what + " must not depend on chance");
            for (int i = 0; i < count; i++) {
                helper.assertTrue(layout.x[i] - boxes.get(i).left() >= 0 && layout.y[i] >= 0 && layout.x[i] + 152 <= layout.width
                        && layout.y[i] + boxes.get(i).height() <= layout.height, what + ": a box outside");
                for (int j = i + 1; j < count; j++)
                    helper.assertTrue(!inside(layout, boxes, i, layout.x[j] - boxes.get(j).left(), layout.y[j], layout.x[j] + 152, layout.y[j] + boxes.get(j).height(), true),
                            what + ": boxes over each other");
            }
            boolean[] closing = KnowledgeGraphLayout.closing(count, lines);
            for (int i = 0; i < lines.size(); i++) {
                var line = lines.get(i);
                int[] way = layout.routes.get(i);
                helper.assertTrue(closing[i] == (way.length == 0), what + ": only a line that leads back has no way");
                if (closing[i]) continue;
                helper.assertTrue(way[0] == layout.x[line.from()] + 152 && way[1] == layout.y[line.from()] + line.exitY()
                        && way[way.length - 2] == layout.x[line.to()] && way[way.length - 1] == layout.y[line.to()] + line.entryY(), what + ": a line that misses its ends");
                for (int p = 0; p + 3 < way.length; p += 2) {
                    int top = Math.min(way[p + 1], way[p + 3]), bottom = Math.max(way[p + 1], way[p + 3]);
                    helper.assertTrue(way[p + 2] >= way[p] && (way[p] == way[p + 2] || top == bottom), what + ": a line that slants or runs back");
                    for (int box = 0; box < count; box++)
                        helper.assertTrue(!inside(layout, boxes, box, way[p], top, way[p + 2], bottom, box != line.to()), what + ": a line through a box");
                }
            }
        }
        helper.succeed();
    }

    /** @param room whether what is kept free before the box counts as part of it */
    private static boolean inside(KnowledgeGraphLayout layout, List<KnowledgeGraphLayout.Box> boxes, int box, int left, int top, int right, int bottom, boolean room) {
        return left < layout.x[box] + 152 && right > layout.x[box] - (room ? boxes.get(box).left() : 0)
                && top < layout.y[box] + boxes.get(box).height() && bottom > layout.y[box];
    }
}
