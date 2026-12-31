package com.teammoeg.frostedresearch.knowledge;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.kinetics.mixer.MixingRecipe;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.recipe.HeatCondition;
import com.simibubi.create.content.processing.recipe.ProcessingRecipeBuilder;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.simibubi.create.foundation.recipe.RecipeFinder;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.util.mixin.ICampfireExtra;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.research.Research;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.api.ResearchDataAPI;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.experiment.BasinHeating;
import com.teammoeg.frostedresearch.knowledge.experiment.FieldExperiments;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.network.FieldActionPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.SOURCE;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.id;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.observation;

/** Exercise the pack's live project with a driven mixer, a single batch and one notebook registration. */
@GameTestHolder("frostedresearch_basin")
@PrefixGameTestTemplate(false)
public final class BasinHeatingGameTests {
    private static final ResourceLocation STUDY = id("heated_mixing");
    private static final String OLD_STUDY = "heating_basin";

    /** What the study needs besides the idea. */
    private static void learnPrerequisites(KnowledgeService service) {
        for (var design : List.of("mechanical_crafter_design", "mechanical_mixer_design"))
            service.produce(KnowledgeElement.result(id(design)), SOURCE);
    }

    /** Linking needs no auxiliary result. Only an old completed study is still owed the items it promised to return. */
    @GameTest(template = "empty", batch = "basin_history")
    public static void linkAndLegacyReturns(GameTestHelper h) throws IOException {
        var previous = KnowledgeDefinitions.current();
        var manager = h.getLevel().getRecipeManager();
        var original = List.copyOf(manager.getRecipes());
        var saved = FHResearch.getResearch(OLD_STUDY);
        var source = KnowledgeGuidanceGameTests.findCompanionKnowledge().resolve("../../../../../config/fhresearches/heating_basin.json").normalize();
        var old = Research.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE,
                com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(source))).getOrThrow(false, h::fail);
        old.setId(OLD_STUDY);
        FHResearch.register(old);
        try {
            var recipes = new ArrayList<Recipe<?>>(original);
            recipes.add(new ProcessingRecipeBuilder<>(MixingRecipe::new, BasinHeating.BURNER_RECIPE)
                    .require(Items.BARRIER).output(AllBlocks.BLAZE_BURNER.asItem()).build());
            manager.replaceRecipes(recipes);
            SteamPowerGameTests.install();
            LegacyResearchBridge.refreshDefinitions();
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                var basin = observation(Observation.Type.BLOCK, "create:basin", Map.of());
                var fire = observation(Observation.Type.BLOCK, "minecraft:campfire", Map.of());
                service.produce(basin, SOURCE);
                service.produce(fire, SOURCE);
                h.assertTrue(service.link(id("heated_mixing_campfire"), List.of(basin.key(), fire.key())).succeeded()
                        && service.isActive(KnowledgeKey.idea(STUDY)), "basin plus campfire");
                learnPrerequisites(service);
                var run = service.startResearch(STUDY).orElseThrow();
                var team = ResearchDataAPI.getData(actor.player).team();
                service.recordObservationTask(run, "test_campfire");
                h.assertTrue(TechnologyAccessResolver.project(team).recipe(BasinHeating.BURNER_RECIPE).allowed(), "temporary");
                service.abandonResearch(run);
                h.assertTrue(!TechnologyAccessResolver.project(team).recipe(BasinHeating.BURNER_RECIPE).allowed(), "revoked");
            }
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                var data = ResearchDataAPI.getData(actor.player);
                var raw = data.get().getData(OLD_STUDY);
                raw.setFinished(true);
                raw.setEffectGranted("d82f6ca75174f52", true);
                LegacyResearchBridge.reconcile(data.team(), KnowledgeService.forPlayer(actor.player));
                h.assertTrue(LegacyResearchBridge.handOverGifts(data.team(), actor.player)
                        && !LegacyResearchBridge.handOverGifts(data.team(), actor.player)
                        && actor.player.getInventory().countItem(FHBlocks.COOLED_MAGMA_BLOCK.asItem()) == 1
                        && actor.player.getInventory().countItem(Items.BUCKET) == 0
                        && !BasinHeating.concealHeat(TechnologyAccessResolver.project(data.team())), "only the unclaimed item, once");
            }
        } finally {
            FHResearch.researches.remove(old);
            if (saved != null) FHResearch.register(saved);
            FHResearch.clearCache();
            manager.replaceRecipes(original);
            KnowledgeDefinitions.install(previous);
            LegacyResearchBridge.refreshDefinitions();
            TechnologyAccessResolver.invalidateAll();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "basin_heat", timeoutTicks = 380)
    public static void thawOverTwoHeatSources(GameTestHelper h) throws IOException {
        var previous = KnowledgeDefinitions.current();
        var level = h.getLevel();
        var manager = level.getRecipeManager();
        var original = List.copyOf(manager.getRecipes());
        // GameTest does not run KubeJS. The second entry only supplies the recipe id checked by temporary grants.
        var thaw = new ProcessingRecipeBuilder<>(MixingRecipe::new, id("test/thaw"))
                .require(FHBlocks.DIRT_PERMAFROST.get()).require(FHItems.BIOMASS.get())
                .output(Items.DIRT).requiresHeat(HeatCondition.HEATED).build();
        var recipes = new ArrayList<Recipe<?>>(original);
        recipes.add(thaw);
        recipes.add(new ProcessingRecipeBuilder<>(MixingRecipe::new, BasinHeating.BURNER_RECIPE)
                .require(Items.BARRIER).output(AllBlocks.BLAZE_BURNER.asItem()).build());
        manager.replaceRecipes(recipes);
        RecipeFinder.LISTENER.onResourceManagerReload(level.getServer().getResourceManager());
        SteamPowerGameTests.install();
        LegacyResearchBridge.refreshDefinitions();
        var actor = new TrialKilnGameTests.PlayerFixture(h);
        var player = actor.player;
        var team = ResearchDataAPI.getData(player).team();
        var service = KnowledgeService.forPlayer(player);
        var pos = h.absolutePos(new BlockPos(3, 3, 3));
        var motor = pos.above(3).east();
        var hand = InteractionHand.MAIN_HAND;
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        Runnable close = () -> {
            actor.close();
            manager.replaceRecipes(original);
            RecipeFinder.LISTENER.onResourceManagerReload(level.getServer().getResourceManager());
            KnowledgeDefinitions.install(previous);
            LegacyResearchBridge.refreshDefinitions();
            TechnologyAccessResolver.invalidateAll();
        };
        level.setBlockAndUpdate(pos, AllBlocks.BASIN.getDefaultState());
        level.setBlockAndUpdate(pos.above(2), AllBlocks.MECHANICAL_MIXER.getDefaultState());
        level.setBlockAndUpdate(motor.below(), AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.DOWN));
        ((CreativeMotorBlockEntity)level.getBlockEntity(motor)).getBehaviour(ScrollValueBehaviour.TYPE).setValue(64);
        var basin = (BasinBlockEntity)level.getBlockEntity(pos);
        var mixer = (MechanicalMixerBlockEntity)level.getBlockEntity(pos.above(2));
        var input = basin.getInputInventory();
        h.runAfterDelay(12, () -> {
            try {
                h.assertTrue(mixer.getSpeed() != 0 && mixer.isSpeedRequirementFulfilled(), "powered mixer " + mixer.getSpeed());
                input.insertItem(0, FHBlocks.DIRT_PERMAFROST.asStack(), false);
                h.assertTrue(!BasinHeating.missingHeat(basin), "incomplete inputs");
                input.insertItem(1, FHItems.BIOMASS.asStack(), false);
                var preview = BasinHeating.unheated(thaw);
                h.assertTrue(preview.getRequiredHeat() == HeatCondition.NONE && thaw.getRequiredHeat() == HeatCondition.HEATED
                        && manager.byKey(preview.getId()).isEmpty(), "preview is display only");
                h.assertTrue(BasinHeating.missingHeat(basin), "missing heat alone: running=" + mixer.running +
                        ", simulated=" + com.simibubi.create.content.processing.basin.BasinRecipe.match(basin, preview)
                        + ", frozen=" + input.countItem(FHBlocks.DIRT_PERMAFROST.asItem()) + ", biomass=" + input.countItem(FHItems.BIOMASS.get()));
                player.setItemInHand(hand, ItemStack.EMPTY);
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, hand, pos, hit));
                h.assertTrue(service.isActive(KnowledgeKey.idea(STUDY)), "guaranteed idea " + service.query(KnowledgeKey.idea(STUDY)));
                h.assertTrue(service.startResearch(STUDY).isEmpty(), "crafter and mixer prerequisites");
                learnPrerequisites(service);
                var run = service.startResearch(STUDY).orElseThrow();
                var book = new ItemStack(FRContents.Items.EXPERIMENT_NOTEBOOK.get());
                player.setItemInHand(hand, book);
                FieldExperiments.action(player, new FieldActionPacket(FieldActionPacket.Action.SELECT, run.toString(), "", hand, 0));
                FieldExperiments.register(player, book, pos);
                level.setBlockAndUpdate(pos.below(), Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true));
                ((ICampfireExtra) level.getBlockEntity(pos.below())).setLifeTime(600);
                h.assertTrue(!TechnologyAccessResolver.project(team).recipe(BasinHeating.BURNER_RECIPE).allowed()
                        && BasinHeating.concealHeat(TechnologyAccessResolver.project(team)), "burner gated");
                h.runAfterDelay(110, () -> {
                    try {
                        var view = service.fieldTrials().getCompound(run.toString());
                        h.assertTrue(view.getString("kind").equals("basin_burner") && view.getLong("basin") == pos.asLong()
                                && input.countItem(FHItems.BIOMASS.get()) == 1, "one registration, intact batch " + view);
                        h.assertTrue(BasinHeating.concealHeat(TechnologyAccessResolver.project(team))
                                && TechnologyAccessResolver.project(team).recipe(BasinHeating.BURNER_RECIPE).sources().stream()
                                .anyMatch(AccessSource.TemporaryResearchSource.class::isInstance), "trial permission");
                        var burner = AllBlocks.BLAZE_BURNER.getDefaultState()
                                .setValue(BlazeBurnerBlock.HEAT_LEVEL, BlazeBurnerBlock.HeatLevel.SMOULDERING);
                        level.setBlockAndUpdate(pos.below(), burner);
                        BlazeBurnerBlock.tryInsert(burner, level, pos.below(), new ItemStack(Items.COAL), false, false, false);
                        h.assertTrue(HeatCondition.HEATED.testBlazeBurner(BasinBlockEntity.getHeatLevelOf(level.getBlockState(pos.below()))),
                                "coal heats burner");
                        h.runAfterDelay(180, () -> {
                            try {
                                h.assertTrue(service.requirementsMet(run) && input.isEmpty(), "real thaw " + service.fieldTrials());
                                service.finishResearch(run);
                                h.assertTrue(!BasinHeating.concealHeat(TechnologyAccessResolver.project(team))
                                        && LegacyResearchBridge.isPrerequisiteCompleted(team, OLD_STUDY)
                                        && service.isActive(KnowledgeKey.result(id("blaze_burner_design")))
                                        && TechnologyAccessResolver.project(team).recipe(BasinHeating.BURNER_RECIPE).sources().stream()
                                        .anyMatch(AccessSource.ResultSource.class::isInstance), "permanent design");
                            } finally { close.run(); }
                            h.succeed();
                        });
                    } catch (Throwable failure) { close.run(); throw failure; }
                });
            } catch (Throwable failure) { close.run(); throw failure; }
        });
    }
}
