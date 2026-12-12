package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.google.gson.JsonParser;
import com.simibubi.create.content.kinetics.crafter.MechanicalCraftingRecipe;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.assembly.AssemblyPlan;
import com.teammoeg.frostedheart.content.assembly.AssemblyTableBlock;
import com.teammoeg.frostedresearch.knowledge.experiment.ResearchSampleBinding;
import com.teammoeg.frostedresearch.knowledge.experiment.SteamTrial;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Exercise the pack's hand routes with Create grids in place of the KubeJS script on GameTest. */
@GameTestHolder("frostedheart_assembly")
@PrefixGameTestTemplate(false)
public final class HandAssemblyGameTests {
    @GameTest(template = "trial_kiln_empty", batch = "assembly")
    public static void handBuiltPrototypes(GameTestHelper h) throws IOException {
        var previous = KnowledgeDefinitions.current();
        var level = h.getLevel();
        var manager = level.getRecipeManager();
        var original = List.copyOf(manager.getRecipes());
        var center = h.absolutePos(new BlockPos(3, 2, 3));
        try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
            SteamPowerGameTests.install();
            var recipes = new ArrayList<Recipe<?>>(original);
            var routes = new ArrayList<AssemblyPlan>();
            for (String id : List.of("flywheel", "steam_engine")) {
                var path = KnowledgeGuidanceGameTests.findCompanionKnowledge().resolve("../../recipes/assembly/" + id + ".json");
                var route = AssemblyPlan.TYPE.get().fromJson(new ResourceLocation("test", id),
                        JsonParser.parseString(Files.readString(path)).getAsJsonObject());
                recipes.add(route);
                var plan = route.getData();
                routes.add(plan);
                boolean wheel = id.equals("flywheel");
                var cells = NonNullList.<Ingredient>create();
                for (char cell : (wheel ? " PPP PRRRPPRHRPPRRRP PPP " : "PPFPPFRRRSPPPPP").toCharArray()) {
                    cells.add(cell == ' ' ? Ingredient.EMPTY : Ingredient.of(BuiltInRegistries.ITEM.get(new ResourceLocation(switch (cell) {
                        case 'P' -> "frostedheart:bronze_sheet";
                        case 'H' -> "frostedheart:bronze_ingot";
                        case 'R' -> "frostedheart:cast_iron_rod";
                        case 'F' -> "create:fluid_pipe";
                        default -> "create:shaft";
                    }))));
                }
                var grid = new MechanicalCraftingRecipe(plan.mechanical(), "", 5, wheel ? 5 : 3, cells,
                        new ItemStack(BuiltInRegistries.ITEM.get(wheel ? SteamTrial.WHEEL : SteamTrial.ENGINE)), false);
                h.assertTrue(plan.covers(grid), "every ingredient once " + id);
                recipes.add(grid);
            }
            manager.replaceRecipes(recipes);
            LegacyResearchBridge.refreshDefinitions();
            ServerPlayer player = actor.player;
            var state = FHBlocks.ASSEMBLY_TABLE.get().defaultBlockState().setValue(AssemblyTableBlock.FRONT, Direction.WEST);
            level.setBlockAndUpdate(center, state);
            state.getBlock().setPlacedBy(level, center, state, player, ItemStack.EMPTY);
            var entity = level.getBlockEntity(center);
            click(player, center, 4, item("frostedheart:bronze_ingot"));
            h.assertTrue(!entity.saveWithoutMetadata().contains("Route"), "requires design");
            var run = SteamPowerGameTests.theory(h, KnowledgeService.forPlayer(player), true);
            for (var plan : routes) {
                var grid = manager.byKey(plan.mechanical()).orElseThrow();
                int clicks = 0;
                for (var stage : plan.stages()) {
                    for (var part : stage.parts()) {
                        click(player, center, part.slot(), grid.getIngredients().get(part.cell()).getItems()[0].copy());
                        h.assertTrue(player.getMainHandItem().isEmpty(), "consumed " + part.model());
                        clicks++;
                    }
                    if (stage.name().equals("piston")) {
                        var before = entity.saveWithoutMetadata();
                        click(player, center, 3, item("frostedheart:bronze_hammer"));
                        h.assertTrue(before.equals(entity.saveWithoutMetadata()), "rod before head");
                    }
                    for (var part : stage.parts()) {
                        for (var tool : part.tools()) {
                            click(player, center, part.slot(), new ItemStack(BuiltInRegistries.ITEM.get(tool)));
                            clicks++;
                            if (clicks == 2) {
                                var before = entity.saveWithoutMetadata();
                                entity.load(before.copy());
                                click(player, center, part.slot(), item("frostedheart:bronze_hammer"));
                                h.assertTrue(before.equals(entity.saveWithoutMetadata()), "wrong tool after load");
                            }
                        }
                    }
                }
                h.assertTrue(clicks == (plan.mechanical().getPath().endsWith("flywheel") ? 55 : 48), "click budget");
                var saved = entity.saveWithoutMetadata();
                var stack = ItemStack.of(saved.getCompound("Output"));
                h.assertTrue(stack.is(grid.getResultItem(level.registryAccess()).getItem()), "output " + plan.mechanical() + saved);
                var tag = stack.getTagElement("BlockEntityTag").getCompound("ForgeData").get(SteamTrial.KEY);
                var proof = ResearchSampleBinding.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow(false, h::fail);
                h.assertTrue(proof.run().equals(run) && proof.requirement().equals("turn_flywheel"), "trial");
                click(player, center, 4, ItemStack.EMPTY);
                h.assertTrue(player.getInventory().countItem(stack.getItem()) == 1 && !entity.saveWithoutMetadata().contains("Output"), "collected");
            }
            click(player, center, 4, item("frostedheart:bronze_ingot"));
            click(player, center, 4, item("frostedheart:bronze_hammer"));
            player.setShiftKeyDown(true);
            click(player, center, 4, ItemStack.EMPTY);
            h.assertTrue(entity.saveWithoutMetadata().contains("Route"), "confirm first");
            click(player, center, 4, ItemStack.EMPTY);
            h.assertTrue(player.getInventory().countItem(item("frostedheart:bronze_ingot").getItem()) == 1, "refund");
            level.removeBlock(center.north(), false);
            for (int i = 0; i < 9; i++) h.assertTrue(level.isEmptyBlock(center.offset(AssemblyTableBlock.offset(Direction.WEST, i))), "removed " + i);
            h.succeed();
        } finally {
            level.removeBlock(center, false);
            manager.replaceRecipes(original);
            KnowledgeDefinitions.install(previous);
            LegacyResearchBridge.refreshDefinitions();
        }
    }

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation(id)));
    }

    private static void click(ServerPlayer player, BlockPos center, int slot, ItemStack stack) {
        var pos = center.offset(AssemblyTableBlock.offset(Direction.WEST, slot));
        var level = player.serverLevel();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        level.getBlockState(pos).use(level, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }
}
