package com.teammoeg.frostedheart.content.utility.vawt;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.simibubi.create.AllBlocks;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.TechnologyAccessResolver;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.mojang.serialization.Codec;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Blocks;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_vawt")
@PrefixGameTestTemplate(false)
public final class VAWTNetworkGameTests {
    private static final ResourceLocation PROJECT = id("wind_utilize");
    private static final ResourceLocation PROTOTYPE_RECIPE = id("research/vawt_prototype_one");
    private static final ResourceLocation DIRECT_RECIPE = id("research/vawt_direct_trial");
    private static final ResourceLocation THEORY = id("mechanical_design_basics");

    private static ResourceLocation id(String path) {
        return new ResourceLocation("the_winter_rescue", path);
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 160)
    public static void brokenPlacementAndExhaustionLeaveNoRotation(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos turbine = h.absolutePos(new BlockPos(2, 5, 2)).atY(level.getMaxBuildHeight() - 8);
        BlockPos shaft = turbine.below();
        int range = com.teammoeg.frostedheart.infrastructure.config.FHConfig.SERVER.VAWT.vawtEmptyAreaRange.get();
        for (BlockPos clear : BlockPos.betweenClosed(turbine.offset(-range, 0, -range),
                turbine.offset(range, 0, range).atY(level.getMaxBuildHeight() - 1))) {
            level.setBlockAndUpdate(clear, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        var block = FHBlocks.FABRIC_VAWT.get();
        level.setBlockAndUpdate(shaft, AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        level.setBlockAndUpdate(turbine, block.defaultBlockState());
        var be = (VAWTBlockEntity) level.getBlockEntity(turbine);
        ItemStack broken = new ItemStack(block);
        VAWTItem.setWear(broken, block.type.getDurability());
        block.setPlacedBy(level, turbine, level.getBlockState(turbine), null, broken);
        h.assertTrue(be.isDamaged() && be.getGeneratedSpeed() == 0, "broken item must be inert immediately on placement");
        be.lazyTick();
        h.assertTrue(be.getSpeed() == 0, "broken item must not start a network");
        h.runAfterDelay(25, () -> {
            var axle = (KineticBlockEntity) level.getBlockEntity(shaft);
            h.assertTrue(axle.getSpeed() == 0, "shaft must remain stationary after broken placement");
            level.removeBlock(turbine, false);
            level.setBlockAndUpdate(turbine, block.defaultBlockState());
            var healthy = (VAWTBlockEntity) level.getBlockEntity(turbine);
            healthy.lazyTick();
            h.assertTrue(healthy.getGeneratedSpeed() != 0 && healthy.getSpeed() != 0, "healthy turbine must actually generate in this fixture: " + healthy.getReason());
            h.assertTrue(((KineticBlockEntity) level.getBlockEntity(shaft)).getSpeed() != 0, "healthy turbine must drive the shaft");
            healthy.setDamage(block.type.getDurability() - 1);
            healthy.lazyTick();
            h.assertTrue(healthy.isDamaged() && healthy.getGeneratedSpeed() == 0 && healthy.getSpeed() == 0,
                    "exhaustion must stop the turbine during the same update");
            h.runAfterDelay(25, () -> {
                h.assertTrue(((KineticBlockEntity) level.getBlockEntity(shaft)).getSpeed() == 0,
                        "shaft must lose rotation after source exhaustion");
                h.succeed();
            });
        });
    }
    /** Wait for the roof to occlude skylight before testing the placement diagnosis. */
    @GameTest(template = "phase0a_empty", batch = "wind_roof", timeoutTicks = 100)
    public static void blockedPrototypeExplainsStall(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = outdoorSpot(helper);
        level.setBlockAndUpdate(pos.above(2), Blocks.STONE.defaultBlockState());
        helper.startSequence().thenWaitUntil(() ->
                helper.assertTrue(!level.canSeeSky(pos.above()), "the roof blocks sky light"))
                .thenExecute(() -> {
                    shaft(helper, pos);
                    level.setBlockAndUpdate(pos, FHBlocks.MECHANICAL_PROTOTYPE.getDefaultState());
                    var prototype = (VAWTBlockEntity) level.getBlockEntity(pos);
                    prototype.lazyTick();
                    helper.assertTrue("blocked".equals(VawtTrials.stallReason(prototype)) && !prototype.brokenPrototype(),
                            "a sheltered prototype explains the obstruction without breaking");
                }).thenSucceed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void prototypeBreaksWithoutResearch(GameTestHelper helper) {
        var pos = outdoorSpot(helper);
        var level = helper.getLevel();
        level.setBlockAndUpdate(pos, FHBlocks.MECHANICAL_PROTOTYPE.getDefaultState());
        var prototype = (VAWTBlockEntity) level.getBlockEntity(pos);
        prototype.lazyTick();
        helper.assertTrue("shaft".equals(VawtTrials.stallReason(prototype)), "free spinning calls for a vertical shaft");
        helper.assertTrue(!prototype.isDamaged() && prototype.getSpeed() != 0,
                "a prototype can spin freely in the wind");
        var axle = shaft(helper, pos);
        prototype.lazyTick();
        helper.assertTrue(prototype.trial() == null && prototype.isDamaged() && prototype.brokenPrototype() && axle.getSpeed() == 0,
                "driving the shaft damages and stops the prototype independently of any research binding");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void firstPrototypeRepairsInPlaceAfterTwoStrikes(GameTestHelper helper) {
        try (var fixture = new WindResearch(helper, "WindRepair")) {
            var service = fixture.service;
            var run = fixture.begin(false);
            helper.assertTrue(fixture.allowed(PROTOTYPE_RECIPE) && !fixture.allowed(DIRECT_RECIPE),
                    "ordinary assembly grants only Prototype I");
            var pos = outdoorSpot(helper);
            var level = helper.getLevel();
            var first = place(helper, fixture.player, pos, fixture.result(PROTOTYPE_RECIPE));
            helper.assertTrue(first.trial().run().equals(run), "placement registers the next trial before the desk advances");
            int[] breaks = {0};
            Consumer<PlayLevelSoundEvent.AtPosition> listen = event -> {
                if (event.getLevel() == level && BlockPos.containing(event.getPosition()).equals(pos)
                        && event.getSound().value() == SoundEvents.ITEM_BREAK) breaks[0]++;
            };
            KineticBlockEntity axle;
            MinecraftForge.EVENT_BUS.addListener(listen);
            try {
                first.lazyTick();
                helper.assertTrue(!first.isDamaged() && breaks[0] == 0, "free-spinning turbine does not break");
                axle = shaft(helper, pos);
                first.lazyTick();
                helper.assertTrue(first.isDamaged() && first.getBlockState().getValue(VAWTBlock.DAMAGED)
                        && axle.getSpeed() == 0 && first.firstTrialPending() && breaks[0] == 1,
                        "first failure stops the shaft and plays one break sound");
                helper.assertTrue(service.advanceStage(run, "assembly").succeeded(), "enter normal field stage");
                first.lazyTick();
                helper.assertTrue(breaks[0] == 1, "recording a pending failure must not replay the sound");
            } finally {
                MinecraftForge.EVENT_BUS.unregister(listen);
            }
            helper.assertTrue(service.advanceStage(run, "field_trial").succeeded(), "the actual failure counts at the desk");
            hitWithHammer(fixture.player, pos, InteractionHand.MAIN_HAND);
            helper.assertTrue(first.repairStrikes() == 0, "strikes before the repair drawing do not count");

            helper.assertTrue(service.recordMinigameWin(run, "fit_repair", new ResourceLocation("frostedresearch:nesting_fill")).succeeded(),
                    "accept the repair drawing");
            helper.assertTrue(service.advanceStage(run, "repair").succeeded() && fixture.allowed(PROTOTYPE_RECIPE),
                    "the original materials recipe remains available for recovery during confirmation");

            level.removeBlock(pos, false);
            var replacement = place(helper, fixture.player, pos, fixture.result(PROTOTYPE_RECIPE));
            replacement.lazyTick();
            helper.assertTrue(replacement.isDamaged(),
                    "a replacement for a lost prototype still needs to be driven until it breaks");
            hitWithHammer(fixture.player, pos, InteractionHand.OFF_HAND);
            helper.assertTrue(replacement.repairStrikes() == 0, "the off hand does not count as a strike");
            hitWithHammer(fixture.player, pos, InteractionHand.MAIN_HAND);
            helper.assertTrue(replacement.repairStrikes() == 1 && replacement.isDamaged() && axle.getSpeed() == 0,
                    "the first valid strike leaves the prototype stopped");

            var state = replacement.getBlockState();
            var loaded = new VAWTBlockEntity(replacement.getType(), pos, state);
            loaded.load(replacement.saveWithoutMetadata());
            helper.assertTrue(loaded.repairStrikes() == 1 && loaded.isDamaged() && loaded.trial().equals(replacement.trial()),
                    "a saved and reloaded block entity retains the damage, strike and study");
            var loot = new LootParams.Builder(level).withParameter(LootContextParams.BLOCK_ENTITY, loaded);
            var stack = state.getBlock().getDrops(state, loot).get(0);
            helper.assertTrue(stack.is(FHItems.VAWT_PROTOTYPE_ONE.get()), "a damaged prototype drops a placeable prototype");
            level.removeBlock(pos, false);
            var moved = place(helper, fixture.player, pos, stack);
            helper.assertTrue(moved.repairStrikes() == 1 && moved.isDamaged() && moved.brokenPrototype(),
                    "picking up and replacing a broken prototype keeps its state");

            hitWithHammer(fixture.player, pos, InteractionHand.MAIN_HAND);
            var improved = (VAWTBlockEntity) level.getBlockEntity(pos);
            helper.assertTrue(improved.getBlockState().is(FHBlocks.FABRIC_VAWT.get()) && improved.getDamage() == 0,
                    "the second strike makes a fresh fabric turbine at the same position");
            helper.assertTrue(!service.requirementsMet(run), "the new fabric turbine still has to run");
            improved.lazyTick();
            helper.assertTrue(axle.getSpeed() != 0 && service.requirementsMet(run) && improved.trial() == null,
                    "actual output records resumption immediately without a separate inspection");
            fixture.finish(run);
            helper.succeed();
        }
    }

    /** The prototype and the turbine it leads to share one grid. The table offers whichever the player may make. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void sharedGridOffersTheRecipeThePlayerMayUse(GameTestHelper helper) {
        var manager = helper.getLevel().getRecipeManager();
        var before = List.copyOf(manager.getRecipes());
        var prototype = (ShapedRecipe) manager.byKey(PROTOTYPE_RECIPE).orElseThrow();
        var recipes = new ArrayList<Recipe<?>>(before);
        recipes.add(new ShapedRecipe(id("research/fabric_vawt"), "", CraftingBookCategory.MISC, prototype.getWidth(),
                prototype.getHeight(), prototype.getIngredients(), new ItemStack(FHBlocks.FABRIC_VAWT.get())));
        manager.replaceRecipes(recipes);
        try {
            try (var fixture = new WindResearch(helper, "WindSharedTrial")) {
                helper.assertTrue(fixture.crafted(prototype).isEmpty(), "both recipes start locked");
                fixture.begin(false);
                helper.assertTrue(fixture.crafted(prototype).is(FHItems.VAWT_PROTOTYPE_ONE.get()),
                        "the open study offers the prototype");
            }
            try (var fixture = new WindResearch(helper, "WindSharedDesign")) {
                fixture.service.produce(KnowledgeElement.result(id("fabric_vawt_design")), new AcquisitionSource(
                        "fixture", Optional.of(fixture.player.getUUID()), helper.getLevel().getGameTime()));
                helper.assertTrue(fixture.crafted(prototype).is(FHBlocks.FABRIC_VAWT.get().asItem()),
                        "the learned design offers the fabric turbine");
            }
            helper.succeed();
        } finally {
            manager.replaceRecipes(before);
        }
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void theoryMakesAndTestsAnActualFabricTurbine(GameTestHelper helper) {
        try (var fixture = new WindResearch(helper, "WindDirect")) {
            var service = fixture.service;
            var run = fixture.begin(true);
            helper.assertTrue(fixture.allowed(DIRECT_RECIPE) && !fixture.allowed(PROTOTYPE_RECIPE),
                    "mechanical design opens only the direct fabric recipe");
            helper.assertTrue(service.advanceStage(run, "assembly").succeeded()
                    && service.state().research().get(run).stageState().current().equals("confirmation"),
                    "theory skips the first field test and repair");
            var pos = outdoorSpot(helper);
            var level = helper.getLevel();
            var axle = shaft(helper, pos);
            var regular = place(helper, fixture.player, pos, new ItemStack(FHBlocks.FABRIC_VAWT.get()));
            regular.lazyTick();
            helper.assertTrue(axle.getSpeed() != 0 && !service.requirementsMet(run),
                    "an ordinary fabric turbine drives the axle without taking trial credit");
            regular.setDamage(regular.getDamage() + regular.getDurability());
            var broken = regular.getBlockState().setValue(VAWTBlock.DAMAGED, true);
            level.setBlockAndUpdate(pos, broken);
            hitWithHammer(fixture.player, pos, InteractionHand.MAIN_HAND);
            helper.assertTrue(level.getBlockState(pos).equals(broken) && regular.isDamaged(),
                    "hammering an ordinary damaged turbine does not apply the research repair");

            level.removeBlock(pos, false);
            var result = fixture.result(DIRECT_RECIPE);
            helper.assertTrue(result.is(FHBlocks.FABRIC_VAWT.get().asItem())
                    && result.getOrCreateTag().getBoolean(VawtTrials.DIRECT_TRIAL), "Forge recipe yields an actual fabric turbine with a trial marker");
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            var direct = place(helper, fixture.player, pos, result);
            direct.lazyTick();
            helper.assertTrue(direct.getSpeed() != 0 && !service.requirementsMet(run),
                    "a trial fabric turbine spinning without an axle is insufficient");
            axle = shaft(helper, pos);
            direct.lazyTick();
            helper.assertTrue(axle.getSpeed() != 0 && service.requirementsMet(run) && !direct.directTrial(),
                    "the marked turbine passes only once it drives its shaft");
            fixture.finish(run);
            helper.succeed();
        }
    }

    private static BlockPos outdoorSpot(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 5, 2)).atY(level.getMaxBuildHeight() - 8);
        int range = com.teammoeg.frostedheart.infrastructure.config.FHConfig.SERVER.VAWT.vawtEmptyAreaRange.get();
        for (var clear : BlockPos.betweenClosed(pos.offset(-range, -1, -range),
                pos.offset(range, 0, range).atY(level.getMaxBuildHeight() - 1))) {
            level.setBlockAndUpdate(clear, Blocks.AIR.defaultBlockState());
        }
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        return pos;
    }

    private static KineticBlockEntity shaft(GameTestHelper helper, BlockPos turbine) {
        var level = helper.getLevel();
        var pos = turbine.below();
        level.setBlockAndUpdate(pos, AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        var shaft = (KineticBlockEntity) level.getBlockEntity(pos);
        shaft.attachKinetics();
        return shaft;
    }

    private static VAWTBlockEntity place(GameTestHelper helper, ServerPlayer player, BlockPos pos, ItemStack item) {
        var support = pos.below();
        var hit = new BlockHitResult(Vec3.atCenterOf(support), Direction.UP, support, false);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        helper.assertTrue(item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction(),
                "the turbine is placed through the normal item interaction");
        return (VAWTBlockEntity) helper.getLevel().getBlockEntity(pos);
    }

    private static void hitWithHammer(ServerPlayer player, BlockPos pos, InteractionHand hand) {
        player.setItemInHand(hand, new ItemStack(FHItems.STONE_HAMMER.get()));
        var level = player.serverLevel();
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        level.getBlockState(pos).use(level, player, hand, hit);
    }

    private static <T> T read(String name, Codec<T> codec) {
        var stream = Objects.requireNonNull(VAWTNetworkGameTests.class.getResourceAsStream(
                "/shared-field-fixtures/" + name + ".json"));
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return codec.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow(false, error -> {});
        } catch (java.io.IOException error) {
            throw new IllegalStateException(error);
        }
    }

    private static final class WindResearch implements AutoCloseable {
        final KnowledgeDefinitions.Snapshot original = KnowledgeDefinitions.current();
        final GameTestHelper helper;
        final ServerPlayer player;
        final KnowledgeService service;
        final EmbeddedChannel channel;

        WindResearch(GameTestHelper helper, String name) {
            this.helper = helper;
            var projects = new HashMap<>(original.projects());
            projects.put(PROJECT, read("wind_utilize", ProjectDefinition.CODEC));
            var results = new HashMap<>(original.results());
            for (var result : List.of("mechanical_design_basics", "fabric_vawt_design", "metal_vawt_design", "alloy_vawt_design")) {
                results.put(id(result), read(result, ResultDefinition.CODEC));
            }
            KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, original.ideas(), results, original.links(),
                    original.itemRetrievalRules(), projects, original.initialKnowledge()));
            var level = helper.getLevel();
            var server = level.getServer();
            player = new ServerPlayer(server, level, new GameProfile(UUID.randomUUID(), name));
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            connection.setProtocol(ConnectionProtocol.PLAY);
            server.getPlayerList().placeNewPlayer(connection, player);
            service = KnowledgeService.forPlayer(player);
        }

        UUID begin(boolean theory) {
            helper.assertTrue(!allowed(PROTOTYPE_RECIPE) && !allowed(DIRECT_RECIPE), "both trial recipes start locked");
            if (theory) service.produce(KnowledgeElement.result(THEORY), new AcquisitionSource(
                    "fixture", Optional.of(player.getUUID()), player.level().getGameTime()));
            var run = service.creativeResearchRun(PROJECT).orElseThrow();
            helper.assertTrue(service.recordMinigameWin(run, "draw_rotor", id("drafting/three_blade_vawt")).succeeded(),
                    "accept the rotor drawing");
            helper.assertTrue(service.advanceStage(run, "drawing").succeeded(), "enter the assembly stage");
            helper.assertTrue(service.recordMinigameWin(run, "pack_prototype",
                    new ResourceLocation("frostedresearch:nesting_pack")).succeeded(), "accept the assembly puzzle");
            return run;
        }

        void finish(UUID run) {
            var results = service.finishResearch(run);
            helper.assertTrue(results.size() == 3 && results.stream().allMatch(KnowledgeService.OperationResult::succeeded),
                    "the desk grants all three original designs");
            helper.assertTrue(!allowed(PROTOTYPE_RECIPE) && !allowed(DIRECT_RECIPE), "both trial recipes close at finalization");
        }

        boolean allowed(ResourceLocation recipe) {
            return TechnologyAccessResolver.project(CTeamDataManager.get(player)).recipe(recipe).allowed();
        }

        /** Lays a recipe out at a crafting table and returns what the output slot offers. */
        ItemStack crafted(ShapedRecipe recipe) {
            var table = new CraftingMenu(0, player.getInventory(),
                    ContainerLevelAccess.create(player.level(), player.blockPosition()));
            for (int i = 0; i < recipe.getIngredients().size(); i++) {
                var options = recipe.getIngredients().get(i).getItems();
                if (options.length > 0)
                    table.getSlot(1 + i / recipe.getWidth() * 3 + i % recipe.getWidth()).set(options[0].copy());
            }
            return table.getSlot(0).getItem().copy();
        }

        ItemStack result(ResourceLocation id) {
            var level = player.serverLevel();
            return level.getRecipeManager().byKey(id).orElseThrow().getResultItem(level.registryAccess()).copy();
        }

        @Override
        public void close() {
            player.server.getPlayerList().remove(player);
            channel.finishAndReleaseAll();
            KnowledgeDefinitions.install(original);
        }
    }
}
