package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.google.gson.JsonParser;
import com.simibubi.create.content.kinetics.crafter.MechanicalCraftingRecipe;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.assembly.AssemblyPlan;
import com.teammoeg.frostedheart.content.assembly.AssemblyTableBlock;
import com.teammoeg.frostedheart.content.assembly.AssemblyTableEntity;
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
                for (String metal : List.of("bronze", "cast_iron", "steel")) {
                    var grid = grid(metal, id);
                    h.assertTrue(plan.recipes().anyMatch(grid.getId()::equals) && plan.covers(grid),
                            "every ingredient once " + grid.getId());
                    recipes.add(grid);
                }
            }
            manager.replaceRecipes(recipes);
            LegacyResearchBridge.refreshDefinitions();
            ServerPlayer player = actor.player;
            for (int i = 0; i < 9; i++) placeTable(player, center.offset(AssemblyTableBlock.offset(i)));
            var entity = level.getBlockEntity(center);
            click(player, center, 4, item("frostedheart:bronze_ingot"));
            h.assertTrue(!entity.saveWithoutMetadata().contains("Route"), "requires design");
            var service = KnowledgeService.forPlayer(player);
            var run = SteamPowerGameTests.theory(h, service, true);
            for (String locked : List.of("cast_iron_ingot", "steel_ingot", "steel_rod")) {
                click(player, center, 4, item("frostedheart:" + locked));
                h.assertTrue(!entity.saveWithoutMetadata().contains("Route") && !player.getMainHandItem().isEmpty(),
                        "trial must not consume " + locked);
            }
            for (var plan : routes) {
                var stack = assemble(h, player, center, plan, manager.byKey(plan.mechanical()).orElseThrow(), true);
                var tag = stack.getTagElement("BlockEntityTag").getCompound("ForgeData").get(SteamTrial.KEY);
                var proof = ResearchSampleBinding.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow(false, h::fail);
                h.assertTrue(proof.run().equals(run) && proof.requirement().equals("turn_flywheel"), "trial");
            }
            h.assertTrue(!service.requirementsMet(run), "assembling both parts cannot stand in for rotation");
            h.assertTrue(service.recordObservationTask(run, "turn_flywheel").succeeded(), "simulate verified rotation");
            service.finishResearch(run);
            for (var plan : routes) {
                for (var id : plan.recipes().toList()) {
                    var stack = assemble(h, player, center, plan, manager.byKey(id).orElseThrow(), false);
                    h.assertTrue(stack.getTagElement("BlockEntityTag") == null, "production after finalization " + id);
                }
            }
            click(player, center, 4, item("frostedheart:bronze_ingot"));
            click(player, center, 4, item("frostedheart:bronze_hammer"));
            player.setShiftKeyDown(true);
            click(player, center, 4, ItemStack.EMPTY);
            h.assertTrue(entity.saveWithoutMetadata().contains("Route"), "confirm first");
            click(player, center, 4, ItemStack.EMPTY);
            h.assertTrue(player.getInventory().countItem(item("frostedheart:bronze_ingot").getItem()) == 1, "refund");
            level.removeBlock(center.north(), false);
            h.assertTrue(level.getBlockEntity(center) == null, "no workpiece after separation");
            for (int i = 0; i < 9; i++) {
                var pos = center.offset(AssemblyTableBlock.offset(i));
                if (i != 1) h.assertTrue(level.getBlockState(pos) == FHBlocks.ASSEMBLY_TABLE.get().defaultBlockState(), "survivor " + i);
            }
            h.succeed();
        } finally {
            for (int i = 0; i < 9; i++) level.removeBlock(center.offset(AssemblyTableBlock.offset(i)), false);
            manager.replaceRecipes(original);
            KnowledgeDefinitions.install(previous);
            LegacyResearchBridge.refreshDefinitions();
        }
    }

    private static MechanicalCraftingRecipe grid(String metal, String part) {
        var cells = NonNullList.<Ingredient>create();
        boolean wheel = part.equals("flywheel");
        String pattern = wheel ? " PPP PRRRPPRHRPPRRRP PPP " : "PPFPPFRRRSPPPPP";
        for (char cell : pattern.toCharArray()) {
            cells.add(switch (cell) {
                case ' ' -> Ingredient.EMPTY;
                case 'P' -> Ingredient.of(item("frostedheart:" + metal + "_sheet"));
                case 'H' -> Ingredient.of(item("frostedheart:" + metal + "_ingot"));
                case 'R' -> Ingredient.of(item(metal.equals("steel") ? "frostedheart:steel_rod" : "frostedheart:cast_iron_rod"));
                case 'F' -> Ingredient.of(item("create:fluid_pipe"));
                case 'S' -> Ingredient.of(item("create:shaft"));
                default -> throw new IllegalArgumentException(pattern);
            });
        }
        String output = metal + "_" + part;
        return new MechanicalCraftingRecipe(new ResourceLocation("the_winter_rescue:mechanical_crafting/" + output),
                "", 5, wheel ? 5 : 3, cells, item("steampowered:" + output), false);
    }

    private static ItemStack assemble(GameTestHelper h, ServerPlayer player, BlockPos center, AssemblyPlan plan,
                                      Recipe<?> grid, boolean trial) {
        var entity = player.serverLevel().getBlockEntity(center);
        int clicks = 0;
        for (var stage : plan.stages()) {
            for (var part : stage.parts()) {
                var table = (AssemblyTableEntity) entity;
                if (part.model().equals("piston") && !grid.getId().getPath().contains("steel")) {
                    player.setItemInHand(InteractionHand.MAIN_HAND, item("frostedheart:bronze_sheet"));
                    h.assertTrue(table.uniqueRecipe() == null, "a held plate does not select a ghost layout");
                    click(player, center, part.slot(), item("frostedheart:bronze_sheet"));
                    h.assertTrue(table.uniqueRecipe() != null && table.nextTool(part.slot()) == null, "rod must go first");
                    click(player, center, part.slot(), ItemStack.EMPTY);
                    h.assertTrue(table.uniqueRecipe() == null, "withdrawing the plate hides the layout");
                }
                if (trial && part.model().equals("piston")) {
                    var before = entity.saveWithoutMetadata();
                    click(player, center, part.slot(), item("frostedheart:cast_iron_sheet"));
                    h.assertTrue(before.equals(entity.saveWithoutMetadata()) && !player.getMainHandItem().isEmpty(),
                            "locked cast iron plate cannot switch the bronze trial");
                }
                if (stage.name().equals("cylinder")) {
                    var before = entity.saveWithoutMetadata();
                    String wrong = grid.getId().getPath().contains("bronze") ? "cast_iron" : "bronze";
                    click(player, center, part.slot(), item("frostedheart:" + wrong + "_sheet"));
                    h.assertTrue(before.equals(entity.saveWithoutMetadata()), "cannot mix plates after fitting piston");
                }
                click(player, center, part.slot(), grid.getIngredients().get(part.cell()).getItems()[0].copy());
                h.assertTrue(player.getMainHandItem().isEmpty(), "consumed " + part.model() + " for " + grid.getId());
                clicks++;
            }
            h.assertTrue(((AssemblyTableEntity) entity).uniqueRecipe() == grid, "all materials identify this grid");
            if (stage.name().equals("piston")) {
                var before = entity.saveWithoutMetadata();
                click(player, center, 3, item("frostedheart:bronze_hammer"));
                h.assertTrue(before.equals(entity.saveWithoutMetadata()), "rod before head");
            }
            for (var part : stage.parts()) {
                for (var tool : part.tools()) {
                    var table = (AssemblyTableEntity) entity;
                    h.assertTrue(tool.equals(table.nextTool(part.slot())), "only prompt the current tool");
                    if (tool.hammer()) {
                        for (String id : List.of("frostedheart:stone_hammer", "frostedheart:bronze_hammer", "immersiveengineering:hammer"))
                            h.assertTrue(tool.accepts(item(id)), "accept " + id);
                        h.assertTrue(!tool.accepts(item("minecraft:iron_pickaxe")) && !tool.accepts(item("create:wrench")),
                                "no hammer action on pickaxe or wrench");
                    }
                    ItemStack used = tool.hammer() && trial ? item("frostedheart:stone_hammer") : tool.icon().copy();
                    click(player, center, part.slot(), used);
                    if (used.isDamageableItem()) h.assertTrue(used.getDamageValue() == 1, "one point of tool wear");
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
        h.assertTrue(clicks == (grid.getId().getPath().endsWith("flywheel") ? 55 : 48), "click budget");
        var saved = entity.saveWithoutMetadata();
        var stack = ItemStack.of(saved.getCompound("Output"));
        h.assertTrue(stack.is(grid.getResultItem(player.serverLevel().registryAccess()).getItem()), "output " + grid.getId() + saved);
        int before = player.getInventory().countItem(stack.getItem());
        click(player, center, 4, ItemStack.EMPTY);
        h.assertTrue(player.getInventory().countItem(stack.getItem()) == before + 1
                && !entity.saveWithoutMetadata().contains("Output"), "collected");
        return stack;
    }

    /** Every last slot can complete a table, even when another square touches its edge. */
    @GameTest(template = "trial_kiln_empty", batch = "assembly_layout")
    public static void adjacentSquares(GameTestHelper h) {
        var level = h.getLevel();
        var center = h.absolutePos(new BlockPos(2, 2, 2));
        var neighbor = center.east(3);
        try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
            var loose = FHBlocks.ASSEMBLY_TABLE.get().defaultBlockState();
            for (int i = 0; i < 9; i++) placeTable(actor.player, neighbor.offset(AssemblyTableBlock.offset(i)));
            var other = level.getBlockEntity(neighbor);
            h.assertTrue(other != null, "first square");
            for (int i = 8; i > 0; i--) {
                var pos = center.offset(AssemblyTableBlock.offset(i));
                placeTable(actor.player, pos);
                h.assertTrue(level.getBlockState(pos) == loose, "incomplete " + i);
            }
            for (int i = 0; i < 9; i++) {
                actor.player.setYRot(90 * i);
                placeTable(actor.player, center.offset(AssemblyTableBlock.offset(i)));
                h.assertTrue(level.getBlockEntity(center) != null, "joined " + i);
                for (int k = 0; k < 9; k++)
                    h.assertTrue(level.getBlockState(center.offset(AssemblyTableBlock.offset(k))) == loose.setValue(AssemblyTableBlock.SLOT, k), "slot " + k);
                level.removeBlock(center.offset(AssemblyTableBlock.offset((i + 1) % 9)), false);
                h.assertTrue(level.getBlockEntity(center) == null && level.getBlockEntity(neighbor) == other, "independent " + i);
            }
            h.succeed();
        } finally {
            for (int i = 0; i < 9; i++) {
                level.removeBlock(center.offset(AssemblyTableBlock.offset(i)), false);
                level.removeBlock(neighbor.offset(AssemblyTableBlock.offset(i)), false);
            }
        }
    }

    private static void placeTable(ServerPlayer player, BlockPos pos) {
        var state = FHBlocks.ASSEMBLY_TABLE.get().defaultBlockState();
        player.serverLevel().setBlockAndUpdate(pos, state);
        state.getBlock().setPlacedBy(player.serverLevel(), pos, state, player, ItemStack.EMPTY);
    }

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation(id)));
    }

    private static void click(ServerPlayer player, BlockPos center, int slot, ItemStack stack) {
        var pos = center.offset(AssemblyTableBlock.offset(slot));
        var level = player.serverLevel();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        level.getBlockState(pos).use(level, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }
}
