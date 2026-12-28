package com.teammoeg.frostedresearch.knowledge;

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import blusunrize.immersiveengineering.api.multiblocks.TemplateMultiblock;
import blusunrize.immersiveengineering.common.blocks.multiblocks.IEMultiblocks;
import com.mojang.authlib.GameProfile;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.handler.ResearchCommonEvents;
import com.teammoeg.frostedresearch.knowledge.LockedAccessHints.Kind;
import com.teammoeg.frostedresearch.knowledge.LockedAccessHints.Need;
import com.teammoeg.frostedresearch.knowledge.definition.IdeaDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.StageDefinition;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.network.LockedAccessTipPacket;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Research-lock hints name a requirement only after its project is discovered: the locked recipes in the knowledge
 * view, and the multiblock, block and tool-action needs sent with a refused action.
 */
@GameTestHolder("frostedresearch_locked_hints")
@PrefixGameTestTemplate(false)
public final class LockedAccessHintGameTests {
    private static ResourceLocation id(String name) {
        return new ResourceLocation("locked_hint_test", name);
    }

    private static final ResourceLocation PROJECT = id("press"), IDEA = id("press_idea"), DESIGN = id("press_design"),
            CONSTRUCTION = id("press_construction"), STAGED = id("kiln"), SURVEY = id("survey"), PROCEDURE = id("survey_method");
    private static final ResourceLocation RECIPE = new ResourceLocation("minecraft:crafting_table");
    private static final ResourceLocation STAGE_RECIPE = new ResourceLocation("minecraft:furnace");
    private static final ResourceLocation OPEN_RECIPE = new ResourceLocation("minecraft:chest");
    private static final ResourceLocation MULTIBLOCK = new ResourceLocation("immersiveengineering:multiblocks/alloy_smelter");
    private static final ResourceLocation BLOCK = new ResourceLocation("minecraft:barrel");
    private static final String TOOL = "locked_hint_test_tool";
    private static final AcquisitionSource SOURCE = new AcquisitionSource("fixture_external", Optional.empty(), 42);

    private static KnowledgeDefinitions.Snapshot definitions() {
        var design = new ResultDefinition(new ResearchResult.Design(DESIGN, List.of(RECIPE)), "Press design", "", List.of(), true);
        var construction = new ResultDefinition(new ResearchResult.Construction(CONSTRUCTION, List.of(MULTIBLOCK)),
                "Press construction", "", List.of(), true);
        var procedure = new ResultDefinition(new ResearchResult.Procedure(PROCEDURE, List.of(BLOCK), List.of(TOOL)),
                "Survey method", "", List.of(), true);
        var press = new ProjectDefinition("Press", "", List.of(DESIGN, CONSTRUCTION),
                List.of(ProjectRequirement.calculation("calculate", "Calculate", 1, 1)));
        var survey = new ProjectDefinition("Survey", "", List.of(PROCEDURE),
                List.of(ProjectRequirement.calculation("survey", "Survey", 1, 1)));
        var fire = new StageDefinition("fire", "Fire", "", "", "",
                List.of(new StageDefinition.Task(ProjectRequirement.calculation("fire", "Fire", 1, 1), false, "")), List.of(), List.of(STAGE_RECIPE));
        var kiln = new ProjectDefinition("Kiln", "", List.of(), List.of(), Optional.empty(), List.of(), List.of(fire));
        return new KnowledgeDefinitions.Snapshot(0, Map.of(IDEA, new IdeaDefinition("Idea", "", List.of(), List.of(PROJECT), true)),
                Map.of(DESIGN, design, CONSTRUCTION, construction, PROCEDURE, procedure), Map.of(), Map.of(),
                Map.of(PROJECT, press, STAGED, kiln, SURVEY, survey), List.of());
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
        for (Tag raw : actor.service.snapshot().getList(LockedAccessHints.VIEW_KEY, Tag.TAG_COMPOUND)) {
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

    private static boolean formCancelled(Actor actor, MultiblockHandler.IMultiblock multiblock) {
        var event = new MultiblockHandler.MultiblockFormEvent(actor.player, multiblock, actor.player.blockPosition(), ItemStack.EMPTY);
        MinecraftForge.EVENT_BUS.post(event);
        return event.isCanceled();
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

    @GameTest(batch = "locked_hints", template = "empty", timeoutTicks = 80)
    public static void refusedActionsNameRequirementsOnlyAfterDiscovery(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        KnowledgeDefinitions.install(definitions());
        try (var actor = new Actor(h)) {
            var multiblock = MultiblockHandler.getByUniqueName(MULTIBLOCK);
            h.assertTrue(multiblock != null, "the real IE alloy smelter multiblock must exist");
            List<Need> anonymous = List.of(Need.UNDISCOVERED);
            h.assertTrue(LockedAccessHints.multiblock(actor.service, MULTIBLOCK).equals(anonymous)
                            && LockedAccessHints.block(actor.service, BLOCK).equals(anonymous)
                            && LockedAccessHints.toolAction(actor.service, TOOL).equals(anonymous),
                    "undiscovered construction and procedure results are anonymous needs");
            h.assertTrue(formCancelled(actor, multiblock), "a locked multiblock refuses formation and sends its hint");

            BlockPos pos = new BlockPos(2, 1, 1);
            h.setBlock(pos, Blocks.BARREL);
            BlockPos absolute = h.absolutePos(pos);
            var click = new PlayerInteractEvent.RightClickBlock(actor.player, InteractionHand.MAIN_HAND, absolute,
                    new BlockHitResult(Vec3.atCenterOf(absolute), net.minecraft.core.Direction.UP, absolute, false));
            ResearchCommonEvents.canUseBlock(click);
            h.assertTrue(click.getUseBlock() == Event.Result.DENY, "a locked block refuses use and sends its hint");

            actor.service.learn(KnowledgeElement.idea(IDEA), SOURCE, KnowledgeService.Grant.NORMAL);
            h.assertTrue(LockedAccessHints.multiblock(actor.service, MULTIBLOCK).equals(List.of(new Need(Kind.RESULT, "Press construction"))),
                    "discovering the project names the construction that unlocks the multiblock");
            h.assertTrue(LockedAccessHints.block(actor.service, BLOCK).equals(anonymous),
                    "discovering one project does not reveal another project's procedure");

            actor.service.learn(KnowledgeElement.result(CONSTRUCTION), SOURCE, KnowledgeService.Grant.NORMAL);
            h.assertTrue(!formCancelled(actor, multiblock), "an acquired construction lets formation proceed");

            var sent = new LockedAccessTipPacket(LockedAccessTipPacket.Action.BUILD, MULTIBLOCK.toString(),
                    Component.literal("Smelter"), new ItemStack(Items.BRICK), List.of(new Need(Kind.RESULT, "Press construction"), Need.UNDISCOVERED));
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            sent.encode(buffer);
            var received = new LockedAccessTipPacket(buffer);
            h.assertTrue(received.action() == sent.action() && received.key().equals(sent.key())
                            && received.subject().getString().equals("Smelter") && received.icon().is(Items.BRICK)
                            && received.needs().equals(sent.needs()),
                    "the tip packet round-trips its action, target, icon and needs");
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    /**
     * The hammer asks about every machine that starts at the clicked block. Only the one that stands there is named, also when
     * a few of its parts are missing or turned, and a lone trigger block names none.
     */
    @GameTest(batch = "locked_hints", template = "phase0a_empty")
    public static void onlyTheMachineThatStandsThereIsNamed(GameTestHelper h) {
        var level = h.getLevel();
        TemplateMultiblock[] machines = {IEMultiblocks.FERMENTER, IEMultiblocks.ARC_FURNACE, IEMultiblocks.SAWMILL, IEMultiblocks.MIXER, IEMultiblocks.METAL_PRESS};
        for (var built : machines) {
            var origin = h.absolutePos(new BlockPos(7, 1, 7));
            var trigger = origin.offset(built.getTriggerOffset());
            var parts = built.getStructure(level);
            for (var part : parts) if (origin.offset(part.pos()).equals(trigger)) level.setBlockAndUpdate(trigger, part.state());
            h.assertTrue(!LockedAccessHints.stands(built, level, trigger), "a lone block is not " + built.getUniqueName());
            for (var part : parts) level.setBlockAndUpdate(origin.offset(part.pos()), part.state().rotate(Rotation.CLOCKWISE_90));
            level.setBlockAndUpdate(origin.offset(parts.get(0).pos()), Blocks.AIR.defaultBlockState());
            for (var asked : machines)
                h.assertTrue(LockedAccessHints.stands(asked, level, trigger) == (asked == built), built.getUniqueName() + " stands, asked for " + asked.getUniqueName());
            for (var part : parts) level.setBlockAndUpdate(origin.offset(part.pos()), Blocks.AIR.defaultBlockState());
        }
        h.succeed();
    }
}
