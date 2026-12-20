package com.teammoeg.frostedresearch.knowledge;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.*;
import com.teammoeg.chorda.dataholders.team.*;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedresearch.*;
import com.teammoeg.frostedresearch.api.*;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.knowledge.definition.*;
import com.teammoeg.frostedresearch.knowledge.experiment.*;
import com.teammoeg.frostedresearch.knowledge.game.AirflowGame;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.state.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;
import net.minecraftforge.gametest.*;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

/** Only loaded by the opt-in source set with the actual Charcoal Pit server dependency. */
@GameTestHolder("frostedresearch_m4_cp")
@PrefixGameTestTemplate(false)
public final class TuyereResearchGameTests {
    static ResourceLocation id(String path) { return new ResourceLocation("the_winter_rescue",path); }
    static final ResourceLocation PROJECT=id("iron_bloomery"),IDEA=id("iron_smelting"),DESIGN=id("iron_bloomery_design");
    static final ResourceLocation TRANSMISSION = id("transmission_machinery");
    private static final KnowledgeKey AIRFLOW = KnowledgeKey.result(id("effective_airflow"));
    static final ResourceLocation NORMAL=id("research/sandy_tuyere"),BLOOMERY=id("research/main_bloomery");
    static final AcquisitionSource SOURCE=new AcquisitionSource("test_external",Optional.empty(),1);
    static <T> T formal(String path,Codec<T> codec) {
        try(var reader=new java.io.InputStreamReader(Objects.requireNonNull(TuyereResearchGameTests.class.getResourceAsStream("/m4-formal-fixtures/"+path+".json")),java.nio.charset.StandardCharsets.UTF_8)) {
            return codec.parse(JsonOps.INSTANCE,JsonParser.parseReader(reader)).getOrThrow(false,error -> {});
        } catch(java.io.IOException e) { throw new IllegalStateException(e); }
    }
    static void install() {
        var transmission = formal("projects/transmission_machinery", ProjectDefinition.CODEC);
        var transmissionIdea = formal("ideas/transmission_machinery", IdeaDefinition.CODEC);
        Map<ResourceLocation, ResultDefinition> results = new HashMap<>();
        results.put(DESIGN, formal("results/iron_bloomery_design", ResultDefinition.CODEC));
        results.put(AIRFLOW.definitionId(), ControlledFiringKnowledgeGameTests.read("effective_airflow", ResultDefinition.CODEC));
        for (var result : transmission.results()) {
            results.put(result, formal("results/" + result.getPath(), ResultDefinition.CODEC));
        }
        var snapshot=new KnowledgeDefinitions.Snapshot(0,Map.of(IDEA,formal("ideas/iron_smelting",IdeaDefinition.CODEC), TRANSMISSION, transmissionIdea),
            results,
            Map.of(IDEA,formal("links/iron_smelting",com.teammoeg.frostedresearch.knowledge.link.LinkRule.CODEC)),
            Map.of(),Map.of(PROJECT,formal("projects/iron_bloomery",ProjectDefinition.CODEC), TRANSMISSION, transmission),List.of());
        if(!KnowledgeDefinitions.validate(snapshot).isEmpty()) throw new IllegalStateException(KnowledgeDefinitions.validate(snapshot).toString());
        KnowledgeDefinitions.install(snapshot);LegacyResearchBridge.refreshDefinitions();TemporaryResearchRecipes.refresh();
    }
    static final class Actor implements AutoCloseable {
        final ServerPlayer player;final io.netty.channel.embedded.EmbeddedChannel channel;final TeamDataHolder team;boolean closed;
        Actor(GameTestHelper h) {
            var server=h.getLevel().getServer();player=new ServerPlayer(server,h.getLevel(),new GameProfile(UUID.randomUUID(),"m4-trial"));
            var connection=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
            channel=new io.netty.channel.embedded.EmbeddedChannel(connection);connection.setProtocol(net.minecraft.network.ConnectionProtocol.PLAY);
            server.getPlayerList().placeNewPlayer(connection,player);player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            team=CTeamDataManager.get(player);
        }
        KnowledgeService service() { return KnowledgeService.forTeam(team,player.serverLevel().getGameTime()); }
        @Override public void close() { if(!closed) { closed=true;player.server.getPlayerList().remove(player);channel.finishAndReleaseAll(); } }
    }
    static final class Scope implements AutoCloseable {
        final KnowledgeDefinitions.Snapshot previous=KnowledgeDefinitions.current();
        final List<Actor> actors=new ArrayList<>();boolean closed;
        Actor actor(GameTestHelper h) { var actor=new Actor(h);actors.add(actor);return actor; }
        @Override public void close() { if(!closed) {
            closed=true;for(var actor:actors) actor.close();KnowledgeDefinitions.install(previous);LegacyResearchBridge.refreshDefinitions();TemporaryResearchRecipes.refresh();
        } }
    }
    static UUID begin(Actor actor) {
        var service=actor.service();
        service.learn(KnowledgeElement.idea(IDEA),SOURCE,KnowledgeService.Grant.NORMAL);
        for(var item:List.of(FHItems.CRUSHED_RAW_PYRITE.get(),Items.CHARCOAL)) service.learn(ItemRetrieval.observe(actor.player,new ItemStack(item)),SOURCE,KnowledgeService.Grant.NORMAL);
        return service.startResearch(PROJECT).orElseThrow();
    }
    static DrawingDeskTileEntity desk(GameTestHelper h,BlockPos local) { h.setBlock(local,FRContents.Blocks.DRAWING_DESK.get());return (DrawingDeskTileEntity)h.getBlockEntity(local); }
    static void solve(DrawingDeskTileEntity desk,Actor actor,UUID run) {
        if(!desk.startAirflow(actor.player,run,"airflow_win")) throw new IllegalStateException("Could not start actual airflow session");
        var strokes=List.of(new AirflowGame.Stroke(AirflowGame.INLET,20*28+18),new AirflowGame.Stroke(20*28+18,14*28+18));
        desk.editAirflow(actor.player,run,"airflow_win",strokes,false);
        if(!desk.airflowView().getBoolean("won")) throw new IllegalStateException("Real excavation failed to connect the charcoal bed");
    }
    static void guard(Scope scope,Runnable work) { try { work.run(); } catch(RuntimeException|Error error) { scope.close();throw error; } }

    private static void assertTransmissionCanStartFromBloomery(GameTestHelper helper, KnowledgeService service) {
        var access = service.projectAccess(TRANSMISSION);
        helper.assertTrue(access.startStatus() == KnowledgeService.Status.LEARNABLE
                && access.origins().equals(List.of(KnowledgeKey.result(DESIGN))),
            "The bloomery design makes transmission learnable through its formal entry condition");
        helper.assertTrue(service.startResearch(TRANSMISSION).isPresent(), "The team starts the transmission project");
    }
    @GameTest(batch="m4_formal_airflow",template="trial_kiln_empty",timeoutTicks=80)
    public static void formalAirflowCanFinalizeWithoutABellows(GameTestHelper h) {
        try(var scope=new Scope()) {
            install();var actor=scope.actor(h);var service=actor.service();
            h.assertTrue(service.startResearch(PROJECT).isEmpty(),"undiscovered formal project cannot start");
            service.learn(KnowledgeElement.idea(IDEA),SOURCE,KnowledgeService.Grant.NORMAL);
            UUID run = service.startResearch(PROJECT).orElseThrow();
            var access = TechnologyAccessResolver.project(actor.team);
            h.assertTrue(!access.recipe(NORMAL).allowed() && !access.recipe(BLOOMERY).allowed(),
                "Starting without ore, fuel or a bellows leaves production recipes locked");
            var desk=desk(h,new BlockPos(1,1,1));h.assertTrue(desk.startAirflow(actor.player,run,"airflow_win"),"formal minigame target starts");
            h.assertTrue(!desk.airflowView().getBoolean("won") && !service.state().research().get(run).stageState().visits().get("airflow").ready(),"unexcavated board is not an automatic win");
            var before=desk.airflowView();var saved=desk.saveWithFullMetadata();var reloaded=BlockEntity.loadStatic(desk.getBlockPos(),desk.getBlockState(),saved);
            h.getLevel().setBlockEntity(reloaded);desk=(DrawingDeskTileEntity)reloaded;
            h.assertTrue(desk.airflowView().equals(before) && desk.startAirflow(actor.player,run,"airflow_win"),"desk NBT reload and reopening preserve current board");
            solve(desk,actor,run);
            h.assertTrue(desk.getInventory().getStackInSlot(DrawingDeskTileEntity.PAPER_SLOT).isEmpty() && desk.getInventory().getStackInSlot(DrawingDeskTileEntity.INK_SLOT).isEmpty(),"airflow needs no paper/ink");
            h.assertTrue(service.requirementsMet(run)
                    && service.state().research().get(run).stageState().order().equals(List.of("airflow")),
                "The airflow drawing is the only stage");
            access = TechnologyAccessResolver.project(actor.team);
            h.assertTrue(!access.recipe(NORMAL).allowed() && !access.recipe(BLOOMERY).allowed()
                    && !service.isActive(AIRFLOW), "The drawing itself grants neither recipes nor the airflow finding");
            var history = service.state().research().get(run);
            desk.editAirflow(actor.player, run, "airflow_win", List.of(), true);
            h.assertTrue(service.state().research().get(run).equals(history), "A repeated drawing result adds no task");
            h.assertTrue(service.finishResearch(run).get(0).succeeded(), "Finalize directly after the drawing");
            var finished = TechnologyAccessResolver.project(actor.team);
            h.assertTrue(finished.recipe(NORMAL).allowed() && finished.recipe(BLOOMERY).allowed(),
                "The Design grants both production recipes");
            assertTransmissionCanStartFromBloomery(h, service);
            h.assertTrue(LegacyResearchBridge.isReplaced("iron"), "The one Design covers both legacy recipe targets");
            h.succeed();
        }
    }
    @GameTest(batch="m4_access_groups",template="empty",timeoutTicks=60)
    public static void formalOreAndFuelAlternativesAndSingleLegacyCompensation(GameTestHelper h) {
        try(var scope=new Scope()) {
            install();var actor=scope.actor(h);var idea=KnowledgeDefinitions.current().ideas().get(IDEA);
            h.assertTrue(idea.acquisition().required().isEmpty() && idea.acquisition().optional().size()==2,"formal idea acquisition keeps both observation groups optional");
            var coke=ForgeRegistries.ITEMS.getValue(new ResourceLocation("immersiveengineering:coal_coke"));
            h.assertTrue(coke!=null,"actual registry contains coke");
            var acquisitionSubject = idea.acquisition().triggers().get(0).subject().orElseThrow();
            var ores = List.of("minecraft:iron_ore", "minecraft:deepslate_iron_ore", "minecraft:raw_iron",
                "minecraft:raw_iron_block", "frostedheart:pyrite_ore", "frostedheart:deepslate_pyrite_ore",
                "frostedheart:raw_pyrite", "frostedheart:crushed_raw_pyrite", "create:crushed_raw_iron",
                "immersiveengineering:dust_iron", "frostedheart:iron_slurry", "frostedheart:iron_sludge",
                "frostedheart:iron_sludge_block", "frostedheart:condensed_iron_ore",
                "frostedheart:condensed_iron_ore_block", "frostedheart:condensed_ball_iron_ore",
                "frostedheart:condensed_pyrite_ore", "frostedheart:condensed_pyrite_ore_block",
                "frostedheart:condensed_ball_pyrite_ore");
            for (String oreId : ores) for (var fuel : List.of(Items.COAL, Items.CHARCOAL, coke)) {
                var service=new KnowledgeService(UUID.randomUUID(),new KnowledgeState(),1,() -> {});
                var oreItem = ForgeRegistries.ITEMS.getValue(new ResourceLocation(oreId));
                h.assertTrue(oreItem != null && oreItem != Items.AIR, "registered ore material " + oreId);
                var ore = ItemRetrieval.observe(actor.player, new ItemStack(oreItem));
                h.assertTrue(acquisitionSubject.matches(ore), "obtaining " + oreId + " qualifies for the inspiration roll");
                var carbon = ItemRetrieval.observe(actor.player, new ItemStack(fuel));
                service.learn(ore, SOURCE, KnowledgeService.Grant.NORMAL);
                service.learn(carbon, SOURCE, KnowledgeService.Grant.NORMAL);
                h.assertTrue(service.matchLink(IDEA, List.of(ore.key(), carbon.key())).isPresent(), "links " + oreId + " and " + fuel);
                service.learn(KnowledgeElement.idea(IDEA), SOURCE, KnowledgeService.Grant.NORMAL);
                h.assertTrue(service.startResearch(PROJECT).isPresent(), "starts research with " + oreId + " and " + fuel);
            }
            var service = new KnowledgeService(UUID.randomUUID(), new KnowledgeState(), 1, () -> {});
            var ingot = ItemRetrieval.observe(actor.player, new ItemStack(Items.IRON_INGOT));
            var carbon = ItemRetrieval.observe(actor.player, new ItemStack(Items.CHARCOAL));
            service.learn(ingot, SOURCE, KnowledgeService.Grant.NORMAL);
            service.learn(carbon, SOURCE, KnowledgeService.Grant.NORMAL);
            h.assertTrue(service.matchLink(IDEA, List.of(ingot.key(), carbon.key())).isEmpty(), "an ingot cannot substitute for ore in the link");
            service.learn(KnowledgeElement.idea(IDEA), SOURCE, KnowledgeService.Grant.NORMAL);
            h.assertTrue(service.startResearch(PROJECT).isPresent(), "an acquired idea suffices to start");
            actor.team.getData(FRSpecialDataTypes.RESEARCH_DATA).getData("iron").setFinished(true);actor.service().initialize();
            h.assertTrue(actor.service().isActive(KnowledgeKey.result(DESIGN)) && actor.service().legacyCompleted(PROJECT) && actor.service().state().research().isEmpty(),"old iron completion imports one dual-recipe Design without new run");
            h.assertTrue(TechnologyAccessResolver.project(actor.team).recipe(NORMAL).allowed() && TechnologyAccessResolver.project(actor.team).recipe(BLOOMERY).allowed(),"legacy compensation grants both actual recipe targets");
            assertTransmissionCanStartFromBloomery(h, actor.service());
            h.succeed();
        }
    }
    @GameTest(batch = "m4_configured_bellows_use", template = "trial_kiln_empty")
    public static void configuredBellowsUseRequiresAnAcceptedInteraction(GameTestHelper h) {
        try (var scope = new Scope()) {
            var idea = id("mechanical_bellows");
            var acquisition = IdeaAcquisition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"triggers":[{"event":"frostedresearch:block_interacted","interaction":{"block":"charcoal_pit:bellows"}}],"chance":1}
                """)).getOrThrow(false, error -> {});
            var definition = new IdeaDefinition("Bellows", "", List.of(), List.of(), true, acquisition);
            KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, Map.of(idea, definition),
                Map.of(), Map.of(), Map.of(), Map.of(), List.of()));
            var actor = scope.actor(h);
            var pos = h.absolutePos(new BlockPos(2, 1, 2));
            var level = h.getLevel();
            var state = charcoalPit.core.ModBlockRegistry.Bellows.defaultBlockState();
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
            level.setBlockAndUpdate(pos, state.setValue(charcoalPit.block.BlockBellows.PUSH, true));
            actor.player.gameMode.useItemOn(actor.player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
            h.assertTrue(!actor.service().isActive(KnowledgeKey.idea(idea)), "A compressed bellows returns PASS");
            level.setBlockAndUpdate(pos, state);
            actor.player.gameMode.useItemOn(actor.player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
            h.assertTrue(actor.service().isActive(KnowledgeKey.idea(idea)), "An accepted press counts before air delivery");
            h.succeed();
        }
    }

    @GameTest(batch = "m4_manual_bellows_idea", template = "trial_kiln_empty", timeoutTicks = 80)
    public static void manualBellowsIdeaRequiresAirDelivery(GameTestHelper h) {
        var scope = new Scope();
        guard(scope, () -> {
            var idea = id("mechanical_bellows");
            var definition = ControlledFiringKnowledgeGameTests.read("mechanical_bellows_idea", IdeaDefinition.CODEC);
            var finding = ControlledFiringKnowledgeGameTests.read("effective_airflow", ResultDefinition.CODEC);
            KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, Map.of(idea, definition),
                Map.of(AIRFLOW.definitionId(), finding), Map.of(), Map.of(), Map.of(), List.of()));
            var actor = scope.actor(h);
            var outsider = scope.actor(h);
            var bellows = new BlockPos(2, 1, 2);
            var tuyere = bellows.east();
            var bloomery = tuyere.east();
            h.setBlock(bellows, charcoalPit.core.ModBlockRegistry.Bellows.defaultBlockState()
                .setValue(charcoalPit.block.BlockBellows.FACING, Direction.EAST));
            h.setBlock(tuyere, charcoalPit.core.ModBlockRegistry.TuyereSandy);
            var level = h.getLevel();
            var pos = h.absolutePos(bellows);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
            actor.player.gameMode.useItemOn(actor.player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
            h.runAfterDelay(35, () -> guard(scope, () -> {
                h.assertTrue(!actor.service().isActive(AIRFLOW) && !actor.service().isActive(KnowledgeKey.idea(idea)),
                    "Bellows movement without air delivery produces neither finding nor idea");
                h.setBlock(bloomery, charcoalPit.core.ModBlockRegistry.Bloomery.defaultBlockState()
                    .setValue(charcoalPit.block.BlockBloomery.DUMMY, false));
                actor.player.gameMode.useItemOn(actor.player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
                outsider.player.gameMode.useItemOn(outsider.player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
                h.assertTrue(!actor.service().isActive(AIRFLOW) && !outsider.service().isActive(AIRFLOW),
                    "Neither click awards knowledge before the scheduled delivery");
            }));
            h.runAfterDelay(50, () -> {
                try {
                    h.assertTrue(actor.service().isActive(AIRFLOW) && actor.service().isActive(KnowledgeKey.idea(idea)),
                        "Real air delivery grants the shared finding and triggers the pack's drive idea");
                    h.assertTrue(!outsider.service().isActive(AIRFLOW), "A second player's click on the pending bellows does not take credit");
                    var source = actor.service().state().archive().entries().get(AIRFLOW).source();
                    h.assertTrue(source.actor().filter(actor.player.getUUID()::equals).isPresent()
                            && source.mechanism().equals(TuyereTrials.MANUAL_BLOW.toString()),
                        "The shared event records the first player as the source of the finding");
                    h.succeed();
                } finally {
                    scope.close();
                }
            });
        });
    }

    @GameTest(batch = "m4_mechanical_bellows", template = "trial_kiln_empty", timeoutTicks = 50)
    public static void redstoneBellowsSuppliesOrdinaryBloomery(GameTestHelper helper) {
        BlockPos bellows = new BlockPos(3, 1, 4);
        BlockPos tuyere = bellows.east();
        BlockPos bloomery = tuyere.east();
        helper.setBlock(bellows, charcoalPit.core.ModBlockRegistry.MechanicalBellows.defaultBlockState()
                .setValue(charcoalPit.block.BlockBellows.FACING, Direction.EAST));
        helper.setBlock(tuyere, charcoalPit.core.ModBlockRegistry.TuyereSandy);
        helper.setBlock(bloomery, charcoalPit.core.ModBlockRegistry.Bloomery.defaultBlockState()
                .setValue(charcoalPit.block.BlockBloomery.DUMMY, false));
        var tile = (charcoalPit.tile.TileBloomery) helper.getBlockEntity(bloomery);
        tile.burnTime = 100;
        helper.setBlock(bellows.north(), Blocks.REDSTONE_BLOCK);
        helper.succeedWhen(() -> helper.assertTrue(tile.airBuffer > 0, "A redstone stroke reaches the normal furnace through the tuyere"));
    }

    @GameTest(batch="m4_bound_item_observation",template="trial_kiln_empty",timeoutTicks=60)
    public static void existingSampleBindingSupportsFreshTeamObservationWithoutSchemaChanges(GameTestHelper h) {
        try(var scope=new Scope()) {
            install();var definitions=KnowledgeDefinitions.current();var project=definitions.projects().get(PROJECT);
            var observation=ProjectRequirement.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseString("""
                {"id":"observe_item","type":"observation","observation":{"experiment":"test:sample","team_current_run":true,
                 "condition":{"kind":"observation","observation_type":"item","conditions":[{"field":"object","operator":"eq","value":{"state":"known","type":"string","text":"minecraft:stone"}}]}}}
                """)).getOrThrow(false,e -> {});
            var trial=new StageDefinition("trial","Trial","Observe","","",List.of(new StageDefinition.Task(observation,false,"")),List.of(),List.of());
            var modified=new ProjectDefinition(project.title(),project.body(),project.results(),List.of(),project.access(),project.legacyReplacements(),List.of(project.stages().get(0),trial));
            KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0,definitions.ideas(),definitions.results(),definitions.links(),Map.of(),Map.of(PROJECT,modified),List.of()));
            var actor=scope.actor(h);var service=actor.service();var run=begin(actor);solve(desk(h,new BlockPos(1,1,1)),actor,run);service.advanceStage(run,"airflow");
            var stack=new ItemStack(Items.STONE);var record=ItemRetrieval.observe(actor.player,stack).observation().orElseThrow();
            service.observeResearchTarget(actor.player,record,null,stack);
            h.assertTrue(!service.requirementsMet(run),"ordinary item is not a trial sample");
            var binding=new ResearchSampleBinding(actor.team.getId(),run,"observe_item",new ResourceLocation("test:sample"));binding.write(stack);
            var wrongRun=new ItemStack(Items.STONE);new ResearchSampleBinding(actor.team.getId(),UUID.randomUUID(),"observe_item",binding.experiment()).write(wrongRun);
            service.observeResearchTarget(actor.player,record,null,wrongRun);h.assertTrue(!service.requirementsMet(run),"wrong run binding is rejected");
            int count=stack.getCount();service.observeResearchTarget(actor.player,record,null,stack);
            h.assertTrue(service.requirementsMet(run) && stack.getCount()==count,"existing M3 binding proves current team item without consumption or extra fields");
            h.succeed();
        }
    }
}
