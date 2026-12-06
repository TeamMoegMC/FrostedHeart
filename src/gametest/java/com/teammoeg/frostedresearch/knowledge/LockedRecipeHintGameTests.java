package com.teammoeg.frostedresearch.knowledge;

import com.mojang.authlib.GameProfile;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.knowledge.definition.IdeaDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.StageDefinition;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The locked-recipe hints sent with the knowledge view name a requirement only after its project is discovered.
 */
@GameTestHolder("frostedresearch_locked_hints")
@PrefixGameTestTemplate(false)
public final class LockedRecipeHintGameTests {
    private static ResourceLocation id(String name) {
        return new ResourceLocation("locked_hint_test", name);
    }

    private static final ResourceLocation PROJECT = id("press"), IDEA = id("press_idea"), DESIGN = id("press_design"), STAGED = id("kiln");
    private static final ResourceLocation RECIPE = new ResourceLocation("minecraft:crafting_table");
    private static final ResourceLocation STAGE_RECIPE = new ResourceLocation("minecraft:furnace");
    private static final ResourceLocation OPEN_RECIPE = new ResourceLocation("minecraft:chest");
    private static final AcquisitionSource SOURCE = new AcquisitionSource("fixture_external", Optional.empty(), 42);

    private static KnowledgeDefinitions.Snapshot definitions() {
        var design = new ResultDefinition(new ResearchResult.Design(DESIGN, List.of(RECIPE)), "Press design", "", List.of(), true);
        var press = new ProjectDefinition("Press", "", List.of(DESIGN), List.of(ProjectRequirement.calculation("calculate", "Calculate", 1, 1)));
        var fire = new StageDefinition("fire", "Fire", "", "", "",
                List.of(new StageDefinition.Task(ProjectRequirement.calculation("fire", "Fire", 1, 1), false, "")), List.of(), List.of(STAGE_RECIPE));
        var kiln = new ProjectDefinition("Kiln", "", List.of(), List.of(), Optional.empty(), List.of(), List.of(fire));
        return new KnowledgeDefinitions.Snapshot(0, Map.of(IDEA, new IdeaDefinition("Idea", "", List.of(), List.of(PROJECT), true)),
                Map.of(DESIGN, design), Map.of(), Map.of(), Map.of(PROJECT, press, STAGED, kiln), List.of());
    }

    private static final class Actor implements AutoCloseable {
        final ServerPlayer player;
        final io.netty.channel.embedded.EmbeddedChannel channel;
        final TeamDataHolder team;
        final KnowledgeService service;

        Actor(GameTestHelper h) {
            var server = h.getLevel().getServer();
            player = new ServerPlayer(server, h.getLevel(), new GameProfile(UUID.randomUUID(), "locked-hints"));
            var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
            channel = new io.netty.channel.embedded.EmbeddedChannel(connection);
            connection.setProtocol(net.minecraft.network.ConnectionProtocol.PLAY);
            server.getPlayerList().placeNewPlayer(connection, player);
            team = CTeamDataManager.get(player);
            service = KnowledgeService.forPlayer(player);
        }

        @Override
        public void close() {
            player.server.getPlayerList().remove(player);
            channel.finishAndReleaseAll();
        }
    }

    /**
     * The hint entry for one recipe, or null when the recipe is not locked for the team.
     */
    private static ListTag needs(Actor actor, ResourceLocation recipe) {
        for (Tag raw : actor.service.snapshot().getList(LockedRecipeHints.VIEW_KEY, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            if (entry.getString("recipe").equals(recipe.toString())) return entry.getList("needs", Tag.TAG_COMPOUND);
        }
        return null;
    }

    private static boolean only(ListTag needs, String kind, String title) {
        if (needs == null || needs.size() != 1) return false;
        CompoundTag need = needs.getCompound(0);
        return need.getString("kind").equals(kind)
                && (title == null ? !need.contains("title") : need.getString("title").equals(title));
    }

    @GameTest(batch = "locked_hints", template = "empty", timeoutTicks = 80)
    public static void namesRequirementsOnlyAfterDiscovery(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        KnowledgeDefinitions.install(definitions());
        try (var actor = new Actor(h)) {
            h.assertTrue(only(needs(actor, RECIPE), "unknown", null),
                    "an undiscovered project's design is an anonymous need and its title is not sent");
            h.assertTrue(only(needs(actor, STAGE_RECIPE), "unknown", null),
                    "an undiscovered project's stage recipe is an anonymous need");
            h.assertTrue(needs(actor, OPEN_RECIPE) == null, "an unmanaged recipe is never listed as locked");

            actor.service.learn(KnowledgeElement.idea(IDEA), SOURCE, KnowledgeService.Grant.NORMAL);
            h.assertTrue(only(needs(actor, RECIPE), "result", "Press design"),
                    "discovering the project names the design that unlocks the recipe");
            h.assertTrue(only(needs(actor, STAGE_RECIPE), "unknown", null),
                    "discovering one project does not reveal another project's stage");

            actor.service.learn(KnowledgeElement.result(DESIGN), SOURCE, KnowledgeService.Grant.NORMAL);
            h.assertTrue(needs(actor, RECIPE) == null, "an acquired design removes the hint");
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }
}
