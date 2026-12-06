package com.teammoeg.frostedresearch.knowledge;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.furnace.ControlledFiringRecipe;
import com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceBlockEntity;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.state.ResearchHistory;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Verifies the shared firing finding through a real furnace and companion pack definitions. */
@GameTestHolder("frostedresearch_m4_cp")
@PrefixGameTestTemplate(false)
public final class ControlledFiringKnowledgeGameTests {
    private static final ResourceLocation COKE = id("coke_oven");
    private static final ResourceLocation BRICK = id("refractory_brick");
    private static final KnowledgeKey METHOD = KnowledgeKey.result(id("controlled_firing_method"));

    private static ResourceLocation id(String path) {
        return new ResourceLocation("the_winter_rescue", path);
    }

    static <T> T read(String name, Codec<T> codec) {
        return codec.parse(JsonOps.INSTANCE, fixture(name)).getOrThrow(false, message -> {});
    }

    private static JsonObject fixture(String name) {
        try (var stream = Objects.requireNonNull(ControlledFiringKnowledgeGameTests.class
                .getResourceAsStream("/shared-field-fixtures/" + name + ".json"));
             var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @GameTest(batch = "m4_controlled_firing_method", template = "trial_kiln_empty")
    public static void twoComparableBatchesTeachReusableFiringMethod(GameTestHelper h) {
        var manager = h.getLevel().getRecipeManager();
        var original = List.copyOf(manager.getRecipes());
        try (var scope = new TuyereResearchGameTests.Scope()) {
            var projects = Map.of(COKE, read("coke_oven", ProjectDefinition.CODEC),
                    BRICK, read("refractory_brick", ProjectDefinition.CODEC));
            KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, Map.of(),
                    Map.of(METHOD.definitionId(), read("controlled_firing_method", ResultDefinition.CODEC)),
                    Map.of(), Map.of(), projects, List.of()));
            var recipe = new ControlledFiringRecipe.Serializer().fromJson(id("research/refractory_brick_trial"),
                    fixture("refractory_brick_trial"));
            var recipes = new ArrayList<>(original);
            recipes.removeIf(entry -> entry.getId().equals(recipe.getId()));
            recipes.add(recipe);
            manager.replaceRecipes(recipes);

            var player = scope.actor(h);
            var outsider = scope.actor(h);
            var furnace = furnace(h, new BlockPos(2, 1, 2));
            var secondFurnace = furnace(h, new BlockPos(3, 1, 2));
            var foreignFurnace = furnace(h, new BlockPos(4, 1, 2));
            h.assertTrue(furnace.claim(player.player) && secondFurnace.claim(player.player)
                    && foreignFurnace.claim(outsider.player) && !furnace.claim(outsider.player), "Furnaces use their owning team");
            var service = player.service();
            h.assertTrue(variant(service, COKE).equals("default") && variant(service, BRICK).equals("default"),
                    "Firing method is optional for both research projects");

            fire(h, furnace, 1100, 20, false);
            fire(h, furnace, 1100, 20, false);
            fire(h, furnace, 1110, 21, true);
            fire(h, secondFurnace, 1110, 20, false);
            fire(h, foreignFurnace, 1110, 20, false);
            h.assertTrue(!service.isActive(METHOD) && !outsider.service().isActive(METHOD),
                    "Equal durations, changed temperatures and trials in different furnaces do not qualify");

            var reloaded = (ControlledFurnaceBlockEntity) BlockEntity.loadStatic(furnace.getBlockPos(), furnace.getBlockState(),
                    furnace.saveWithFullMetadata());
            h.getLevel().setBlockEntity(reloaded);
            fire(h, reloaded, 1110, 20, false);
            h.assertTrue(service.isActive(METHOD) && !outsider.service().isActive(METHOD),
                    "Two different outcomes at the same temperature teach only the furnace's team, including after reload");
            h.assertTrue(variant(service, COKE).equals("known_method") && variant(service, BRICK).equals("known_method"),
                    "Both companion projects select the reference method");
            fire(h, reloaded, 1110, 21, true);
            h.assertTrue(service.state().acquisitions().stream().filter(entry -> entry.element().key().equals(METHOD)).count() == 1,
                    "Future firings do not issue duplicate knowledge");
            h.succeed();
        } finally {
            manager.replaceRecipes(original);
        }
    }

    private static ControlledFurnaceBlockEntity furnace(GameTestHelper h, BlockPos pos) {
        h.setBlock(pos, FRContents.Blocks.CONTROLLED_FURNACE.get());
        return (ControlledFurnaceBlockEntity) h.getBlockEntity(pos);
    }

    private static void fire(GameTestHelper h, ControlledFurnaceBlockEntity furnace, int temperature, int seconds,
            boolean transforms) {
        var sample = FHItems.FIRE_CLAY_BALL.get();
        furnace.inventory().setStackInSlot(0, new ItemStack(sample));
        furnace.inventory().setStackInSlot(ControlledFurnaceBlockEntity.FUEL_SLOT, new ItemStack(Items.CHARCOAL));
        furnace.start(temperature, seconds);
        for (int tick = 0; tick < seconds * 20; tick++) furnace.tick();
        var expected = transforms ? FHItems.REFRACTORY_BRICK.get() : sample;
        h.assertTrue(!furnace.running() && furnace.inventory().getStackInSlot(0).is(expected),
                "Actual furnace timer and recipe settle the specimen in its slot");
    }

    private static String variant(KnowledgeService service, ResourceLocation project) {
        var run = ResearchStages.prepare(service, new ResearchHistory(UUID.randomUUID(), project, List.of(), 1, false, List.of()));
        if (project.equals(BRICK)) run = run.withStages(ResearchStages.next(service, run).orElseThrow());
        return run.stageState().visits().get("firing").variant();
    }
}
