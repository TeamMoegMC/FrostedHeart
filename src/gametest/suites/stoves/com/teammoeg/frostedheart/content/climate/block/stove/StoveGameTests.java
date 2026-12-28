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

package com.teammoeg.frostedheart.content.climate.block.stove;

import com.mojang.authlib.GameProfile;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.SinglePlayerTeamAPIProvider;
import com.teammoeg.chorda.dataholders.team.TeamsAPI;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockFace;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.StateStaticThermalResolver;
import com.teammoeg.frostedresearch.ResearchHooks;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.ResearchResultCatalog;
import com.teammoeg.frostedresearch.knowledge.ResearchTopicDefinition;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Dedicated-server interactions through the registered blocks and ray hits on their real outline shapes. */
@GameTestHolder("frostedheart_stoves")
@PrefixGameTestTemplate(false)
public final class StoveGameTests {
    private static final String TEMPLATE = "phase0a_empty";
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    private static final InteractionHand OFF = InteractionHand.OFF_HAND;
    private static final Item[] RAW = {Items.BEEF, Items.PORKCHOP, Items.COD, Items.SALMON};
    private static final int IRON_COAL_TICKS = 3_600;
    private static final int IRON_PLANK_TICKS = 675;
    private static final int IRON_FUEL_CAPACITY = 38_400;
    private static final int HOPPER_CHARCOAL_OFFER = 32;

    @GameTest(template = TEMPLATE)
    public static void cassetteSwitchIsEmptyMainHandOutsideThePlate(GameTestHelper h) {
        var f = new Fixture(h);
        for (Direction front : Direction.Plane.HORIZONTAL) {
            f.cassette(front);
            for (Direction face : Direction.values()) {
                f.click(f.face(face), MAIN);
                h.assertTrue(!f.lit(), "no fuel: cannot ignite from " + face);
            }
            f.fuel(11);
            for (Direction face : Direction.values()) {
                var hit = f.face(face);
                f.click(hit, MAIN);
                h.assertTrue(f.lit(), "one empty main-hand click lights " + front + "/" + face);
                f.click(hit, OFF);
                h.assertTrue(f.lit(), "the off-hand event cannot toggle a second time");
                f.click(hit, MAIN);
                h.assertTrue(!f.lit(), "one click extinguishes " + front + "/" + face);
                f.click(hit, OFF);
                h.assertTrue(!f.lit(), "off hand cannot ignite either");
            }
            h.assertTrue(f.gas().getRemainingFuelTicks() == 11, "switching itself cannot spend fuel");
            f.level.destroyBlock(f.pos, false);
        }
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void stoveOutlineAndCollisionShareOneBoxInAllFacings(GameTestHelper h) {
        var f = new Fixture(h);
        for (Direction front : Direction.Plane.HORIZONTAL) {
            Direction side = front.getClockWise();
            f.level.setBlockAndUpdate(f.pos.relative(side), Blocks.STONE.defaultBlockState());
            f.level.setBlockAndUpdate(f.pos.relative(side.getOpposite()), Blocks.STONE.defaultBlockState());
            f.cassette(front);
            assertOutlineEnvelope(f, front, CassetteStoveBlock.PLATE_Y, 11.13 * (12.05 * (16.0 / 14.98) / 12.22));
            h.assertTrue(f.outline().toAabbs().size() == 1, "cassette targets with one low box: " + front);
            h.assertTrue(!Shapes.joinIsNotEmpty(f.outline(), f.collision(), BooleanOp.NOT_SAME),
                    "cassette uses the same shape for targeting and movement: " + front);
            assertThermalGeometry(f, front);
            h.assertTrue(f.gas().getBlockState().canSurvive(f.level, f.pos), "cassette is supported on full stone");
            f.food(new ItemStack(Items.BEEF));
            h.assertTrue(f.gas().getFood(0).is(Items.BEEF), "plate remains accessible between flush neighbors");
            f.level.destroyBlock(f.pos, false);
            f.level.setBlockAndUpdate(f.pos.above(), Blocks.STONE.defaultBlockState());
            f.placeIron(front);
            assertIronFullCube(f, front);
            assertThermalGeometry(f, front);
            f.held(new ItemStack(Items.COAL));
            f.click(f.face(front), MAIN);
            h.assertTrue(f.iron().getFuelTicks() == IRON_COAL_TICKS && f.lit(), "front remains accessible between flush neighbors");
            assertIronFullCube(f, front);
            assertThermalGeometry(f, front);
            h.assertTrue(f.level.getBlockState(f.pos.above()).is(Blocks.STONE),
                    "the taller stove still uses one block and does not displace the block above");
            f.level.destroyBlock(f.pos, false);
            f.level.removeBlock(f.pos.above(), false);
            f.level.removeBlock(f.pos.relative(side), false);
            f.level.removeBlock(f.pos.relative(side.getOpposite()), false);
        }
        h.succeed();
    }

    private static void assertOutlineEnvelope(Fixture f, Direction front, double height, double depthUnits) {
        Direction.Axis width = front.getClockWise().getAxis();
        Direction.Axis depth = front.getAxis();
        var bounds = f.outline().bounds();
        f.h.assertTrue(bounds.min(width) == 0.0D && bounds.max(width) == 1.0D,
                "left/right envelope is exactly one cell wide: " + front + " " + bounds);
        boolean fitsDepth = bounds.min(depth) > 0.0D && bounds.max(depth) < 1.0D;
        f.h.assertTrue(fitsDepth && Math.abs((bounds.max(depth) - bounds.min(depth)) * 16.0D - depthUnits) < 1.0E-6,
                "outline has the intended depth without crossing the block: " + front + " " + bounds);
        f.h.assertTrue(bounds.minY == 0.0D && Math.abs(bounds.maxY * 16.0D - height) < 1.0E-6,
                "outline reaches the intended top surface: " + front + " " + bounds);
    }

    private static void assertIronFullCube(Fixture f, Direction front) {
        f.h.assertTrue(f.outline() == Shapes.block() && f.collision() == Shapes.block(),
                "iron stove uses the vanilla full cube for targeting and movement: " + front);
    }

    private static void assertThermalGeometry(Fixture f, Direction front) {
        var state = f.level.getBlockState(f.pos);
        f.h.assertTrue(StateStaticThermalResolver.ventilation(state) == 75,
                "both stove models retain airflow around their bodies: " + front);
    }

    @GameTest(template = TEMPLATE)
    public static void ironStoveUsesMetalSolidAndCampfireAirExchangeOnAllFaces(GameTestHelper h) {
        var profiles = MinecraftThermalProfiles.prepare();
        var signatures = profiles.signatures();
        int stone = profiles.states().signatureId(Blocks.STONE.defaultBlockState());
        int campfire = profiles.states().signatureId(Blocks.CAMPFIRE.defaultBlockState());
        int campfireBody = signatures.materialProfileId(campfire);
        int stoneBody = signatures.materialProfileId(stone);
        for (Direction front : Direction.Plane.HORIZONTAL) {
            var stove = FHBlocks.IRON_ROOM_STOVE.get().defaultBlockState().setValue(IronRoomStoveBlock.FACING, front);
            int cold = profiles.states().signatureId(stove);
            int lit = profiles.states().signatureId(stove.setValue(IronRoomStoveBlock.LIT, true));
            int body = signatures.materialProfileId(cold);
            h.assertTrue(signatures.contactClass(cold) == signatures.contactClass(lit),
                    "lighting does not change the exchange faces: " + front);
            h.assertTrue(profiles.materials().profileOrNull(body).thermalLaw().capacityJPerK() == 4200,
                    "the stove retains its metal body heat capacity");
            for (BlockFace face : BlockFace.values()) {
                int side = face.ordinal();
                h.assertTrue(profiles.materials().faceConductance(body, side) == profiles.materials().faceConductance(campfireBody, side),
                        "same air-side conductance as the campfire: " + face);
                double contact = (side & 1) == 0
                        ? profiles.materials().fullFaceConductance(stoneBody, body, side / 2)
                        : profiles.materials().fullFaceConductance(body, stoneBody, side / 2);
                h.assertTrue(Math.abs(contact - 600.0 / 37) < 1e-9, "metal stove face against stone: " + face);
                h.assertTrue(signatures.contactFraction(cold, stone, side) == 1, "full solid contact: " + face);
            }
        }
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void cassetteRepeatedClicksFillTheNextFreePlateSlot(GameTestHelper h) {
        var f = new Fixture(h);
        for (Direction front : Direction.Plane.HORIZONTAL) {
            f.cassette(front);
            f.held(new ItemStack(FHItems.ALKANE_CANISTER.get()));
            f.click(f.baySide(), MAIN);
            h.assertTrue(f.player.getMainHandItem().isEmpty() && f.gas().getRemainingFuelTicks() == 2400 && !f.lit(),
                    "actual side cover accepts a canister in orientation " + front);
            f.held(new ItemStack(Items.RAW_IRON, 2)); // Furnace input, not a campfire recipe.
            f.click(f.plate(0), MAIN);
            h.assertTrue(f.player.getMainHandItem().getCount() == 2 && f.gas().getFood(0).isEmpty(),
                    "ordinary smelting alone does not admit an item");
            var sameCorner = f.plate(3);
            for (int slot = 0; slot < 4; slot++) {
                var held = new ItemStack(RAW[slot], 2);
                held.setHoverName(Component.literal("portion " + slot));
                f.held(held);
                f.click(f.face(front), MAIN);
                f.click(f.bay(), MAIN);
                f.player.setItemInHand(OFF, held.copy());
                f.click(sameCorner, OFF);
                h.assertTrue(held.getCount() == 2 && f.gas().getFood(slot).isEmpty(),
                        "food requires a main-hand plate hit");
                f.click(sameCorner, MAIN);
                h.assertTrue(held.getCount() == 1 && ItemStack.matches(held, f.gas().getFood(slot)),
                        "the same click adds one named serving to the first open slot " + front + "/" + slot);
            }
            for (int slot = 0; slot < 4; slot++)
                h.assertTrue(f.gas().getFood(slot).is(RAW[slot]), "four distinct servings remain in model order");
            var extra = new ItemStack(Items.BEEF, 2);
            f.held(extra);
            f.click(sameCorner, MAIN);
            h.assertTrue(extra.getCount() == 2, "a full plate does not consume a serving");
            f.selectEmptyHand();
            f.player.setShiftKeyDown(true);
            f.click(f.plate(1), MAIN);
            h.assertTrue(f.gas().getFood(1).isEmpty() && f.player.getMainHandItem().is(RAW[1]) && !f.lit(),
                    "pickup still takes only the selected serving in " + front);
            f.player.setShiftKeyDown(false);
            f.held(extra);
            f.click(sameCorner, MAIN);
            h.assertTrue(extra.getCount() == 1 && f.gas().getFood(1).is(Items.BEEF),
                    "the next click refills the gap even though it targets another corner");
            f.level.destroyBlock(f.pos, false);
        }
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void paidTickAdvancesFourJobsAndSurvivesNbt(GameTestHelper h) {
        var f = new Fixture(h);
        f.cassette(Direction.WEST);
        f.fuel(3);
        for (int i = 0; i < 4; i++) f.food(new ItemStack(RAW[i]));
        f.click(f.face(Direction.NORTH), MAIN);
        f.tick(1);
        f.click(f.plate(2), MAIN);
        h.assertTrue(f.lit() && f.player.getMainHandItem().isEmpty(), "an unfinished plate click neither takes raw food nor toggles");
        f.click(f.face(Direction.NORTH), MAIN);
        h.assertTrue(!f.lit(), "a barehanded body click extinguishes");
        f.tick(4);
        var restored = (CassetteStoveBlockEntity) f.reload();
        h.assertTrue(restored.getRemainingFuelTicks() == 2 && !f.lit(), "reload retains pause and exactly one paid tick");
        for (int i = 0; i < 4; i++)
            h.assertTrue(restored.getFood(i).is(RAW[i]) && restored.getCookingProgress(i) == 1,
                    "frozen job and original input survive in slot " + i);
        f.click(f.face(Direction.SOUTH), MAIN);
        f.player.setShiftKeyDown(true);
        f.click(f.bay(), MAIN);
        h.assertTrue(f.gas().getRemainingFuelTicks() == 2, "live canister is not ejected while burning");
        f.player.setShiftKeyDown(false);
        f.tick(5);
        h.assertTrue(!f.lit() && f.gas().getRemainingFuelTicks() == 0, "last paid tick extinguishes; no debt or free ticks");
        f.player.setShiftKeyDown(true);
        f.click(f.bay(), MAIN);
        var spent = f.find(FHItems.ALKANE_CANISTER.get());
        h.assertTrue(spent.getDamageValue() == 2400 && spent.getHoverName().getString().equals("test can"),
                "exhausted shell retains its item identity, wear and name");
        var pair = new TransientCraftingContainer(f.player.inventoryMenu, 2, 1,
                NonNullList.of(ItemStack.EMPTY, spent.copy(), spent.copy()));
        var repair = new RepairItemRecipe(new ResourceLocation("minecraft", "repair_item"), CraftingBookCategory.MISC);
        h.assertTrue(!spent.isDamageableItem() && !spent.isRepairable() && !repair.matches(pair, f.level),
                "fuel uses the damage bar as a gauge; two spent shells cannot craft a refilled one");
        f.player.setShiftKeyDown(false);
        f.fuel(10);
        f.click(f.face(Direction.WEST), MAIN);
        f.tick(1);
        h.assertTrue(f.gas().getRemainingFuelTicks() == 9, "new can resumes and pays one tick");
        for (int i = 0; i < 4; i++)
            h.assertTrue(f.gas().getCookingProgress(i) == 4, "each job advanced only on the four paid ticks");
        f.level.destroyBlock(f.pos, false);
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void recipeAssemblesOnceAndBareHandServesAnywhereOnPlate(GameTestHelper h) {
        var f = new Fixture(h);
        f.cassette(Direction.NORTH);
        var manager = f.level.getRecipeManager();
        var original = List.copyOf(manager.getRecipes());
        int[] assemblies = {0};
        var recipe = new CampfireCookingRecipe(id("short_cook"), "", CookingBookCategory.FOOD,
                Ingredient.of(Items.BEETROOT), new ItemStack(Items.BAKED_POTATO), 0F, 3) {
            @Override public ItemStack assemble(Container input, RegistryAccess registries) {
                assemblies[0]++;
                return new ItemStack(Items.BREAD, 2).setHoverName(input.getItem(0).getHoverName());
            }
        };
        try {
            manager.replaceRecipes(List.of(recipe));
            f.fuel(20);
            var raw = new ItemStack(Items.BEETROOT).setHoverName(Component.literal("named input"));
            f.food(raw.copy());
            f.food(raw.copy());
            f.click(f.face(Direction.DOWN), MAIN);
            f.tick(2);
            h.assertTrue(assemblies[0] == 0 && ItemStack.matches(f.gas().getFood(0), raw) && ItemStack.matches(f.packetFood(0), raw),
                    "visible item remains the real raw ingredient until the recipe duration");
            f.player.setShiftKeyDown(true);
            f.player.setItemInHand(OFF, new ItemStack(Items.SHIELD));
            // Test the Forge use-block gate too: normally sneaking with an occupied offhand bypasses Block#use.
            f.player.gameMode.useItemOn(f.player, f.level, f.player.getMainHandItem(), MAIN, f.plate(1));
            h.assertTrue(f.gas().getFood(1).isEmpty() && ItemStack.matches(f.find(Items.BEETROOT), raw),
                    "crouching takes the selected unfinished serving back unchanged");
            f.selectEmptyHand();
            f.player.setShiftKeyDown(false);
            f.tick(1);
            var result = f.gas().getFood(0);
            h.assertTrue(assemblies[0] == 1 && result.is(Items.BREAD) && result.getCount() == 2
                    && result.getHoverName().equals(raw.getHoverName()) && ItemStack.matches(f.packetFood(0), result)
                    && f.level.getEntitiesOfClass(ItemEntity.class, new AABB(f.pos).inflate(1),
                            entity -> entity.getItem().is(Items.BREAD)).isEmpty(),
                    "the actual recipe result stays visible on the plate without ejecting items");
            f.reload();
            f.tick(3);
            h.assertTrue(assemblies[0] == 1 && f.gas().getFood(0).getCount() == 2,
                    "reload and further ticks do not produce another result");
            for (int clicks = 1; clicks <= 3; clicks++) {
                f.selectEmptyHand();
                f.click(f.plate(3), MAIN);
                h.assertTrue(f.lit() && f.player.getInventory().countItem(Items.BREAD) == Math.min(clicks, 2)
                        && f.gas().getFood(0).getCount() == Math.max(2 - clicks, 0),
                        "bare hand takes one result from anywhere and never toggles even when empty");
            }
        } finally {
            manager.replaceRecipes(original);
            f.level.destroyBlock(f.pos, false);
        }
        h.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "stove_research")
    public static void campfireDesignIsCheckedAgainstTheInteractingPlayersTeam(GameTestHelper h) {
        var f = new Fixture(h);
        f.cassette(Direction.EAST);
        var previous = ResearchResultCatalog.current();
        var provider = TeamsAPI.getAPI();
        var design = id("cook_design");
        var managedRecipe = f.level.getRecipeManager().getRecipeFor(RecipeType.CAMPFIRE_COOKING,
                new SimpleContainer(new ItemStack(Items.BEEF)), f.level).orElseThrow();
        var topics = new HashMap<>(previous.topics());
        topics.put(id("cook_topic"), new ResearchTopicDefinition(ResearchTopicDefinition.CURRENT_FORMAT, ResearchTopicDefinition.Presentation.EMPTY,
                List.of(new ResearchResult.Design(design, List.of(managedRecipe.getId()))), List.of()));
        // A real, isolated team matters here: Forge fake players use the ownerless projection.
        ServerPlayer owner = new ServerPlayer(f.level.getServer(), f.level, new GameProfile(UUID.randomUUID(), "stove-owner")) {
            @Override public void displayClientMessage(Component message, boolean actionBar) {} // no network client in this test
        };
        boolean granted = false;
        try {
            TeamsAPI.register(new SinglePlayerTeamAPIProvider());
            ResearchResultCatalog.install(new ResearchResultCatalog.Candidate(topics, previous.profiles()));
            var input = new ItemStack(Items.BEEF, 2).setHoverName(Component.literal("locked serving"));
            var before = input.copy();
            owner.setItemInHand(MAIN, input);
            var hit = f.plate(1);
            f.level.getBlockState(f.pos).use(f.level, owner, MAIN, hit);
            h.assertTrue(!ResearchHooks.canUseRecipe(owner, managedRecipe) && ItemStack.matches(input, before)
                    && f.gas().getFood(0).isEmpty(), "locked design leaves both the real hand and first slot unchanged");
            granted = TeamResearchService.grantResult(owner, design).status() == TeamResearchService.Status.ACQUIRED;
            h.assertTrue(granted && ResearchHooks.canUseRecipe(owner, managedRecipe), "fixture grants this team its campfire recipe");
            f.level.getBlockState(f.pos).use(f.level, owner, MAIN, hit);
            h.assertTrue(input.getCount() == 1 && ItemStack.matches(input, f.gas().getFood(0)), "same right click succeeds for the granted team");
            f.food(before.copy());
            h.assertTrue(f.player.getMainHandItem().getCount() == 2 && f.gas().getFood(1).isEmpty(),
                    "one team's grant does not open a second slot to an ownerless player");
        } finally {
            try {
                if (granted) TeamResearchService.revokeResult(owner, design);
            } finally {
                ResearchResultCatalog.install(new ResearchResultCatalog.Candidate(previous.topics(), previous.profiles()));
                TeamsAPI.register(provider);
                var testTeam = CTeamDataManager.INSTANCE.findByExternalTeamId(owner.getUUID());
                if (testTeam != null) CTeamDataManager.INSTANCE.retire(testTeam, false);
            }
        }
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void breakingLitCassetteDropsItsExactContentsOnce(GameTestHelper h) {
        var f = new Fixture(h);
        f.cassette(Direction.SOUTH);
        f.fuel(14);
        f.food(new ItemStack(Items.COD));
        var fish = new ItemStack(Items.SALMON).setHoverName(Component.literal("mine"));
        f.food(fish.copy());
        f.click(f.bay(), MAIN);
        f.tick(3);
        h.assertTrue(f.level.destroyBlock(f.pos, true) && !f.level.destroyBlock(f.pos, true), "ordinary break removes the block once");
        List<ItemStack> drops = f.level.getEntitiesOfClass(ItemEntity.class, new AABB(f.pos).inflate(1))
                .stream().map(ItemEntity::getItem).toList();
        h.assertTrue(count(drops, FHBlocks.CASSETTE_STOVE.asItem()) == 1 && count(drops, FHItems.ALKANE_CANISTER.get()) == 1
                && count(drops, Items.COD) == 1 && count(drops, Items.SALMON) == 1, "one stove, one partial shell and each occupied slot once: " + drops);
        h.assertTrue(drops.stream().anyMatch(stack -> ItemStack.matches(stack, fish))
                && drops.stream().anyMatch(stack -> stack.is(FHItems.ALKANE_CANISTER.get()) && stack.getDamageValue() == 2389
                && stack.getHoverName().getString().equals("test can")), "no refilled or stripped canister, named food preserved");
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void ironAnyFaceLoadsWholeSolidFuelAndPausesWithoutLosingIt(GameTestHelper h) {
        var f = new Fixture(h);
        var front = Direction.WEST;
        f.placeIron(front);
        var door = f.face(front);
        var back = f.face(front.getOpposite());
        f.click(back, MAIN);
        h.assertTrue(!f.lit(), "empty stove cannot ignite");
        f.held(new ItemStack(Items.LAVA_BUCKET));
        f.click(door, MAIN);
        h.assertTrue(f.player.getMainHandItem().is(Items.LAVA_BUCKET) && !f.lit(), "liquid furnace fuel is not a solid fuel");
        f.held(new ItemStack(Items.CHARCOAL, 11));
        f.click(back, OFF);
        h.assertTrue(f.player.getMainHandItem().getCount() == 11 && !f.lit(), "off-hand interaction must not duplicate input");
        f.click(back, MAIN);
        h.assertTrue(f.iron().getFuelTicks() == IRON_COAL_TICKS && f.lit(), "one charcoal at the back auto-ignites for three minutes");
        for (var face : Direction.values()) {
            int before = f.iron().getFuelTicks();
            f.click(f.face(face), MAIN);
            h.assertTrue(f.iron().getFuelTicks() == before + IRON_COAL_TICKS, "solid fuel enters through " + face);
        }
        for (int i = 0; i < 4; i++) f.click(f.face(Direction.UP), MAIN);
        h.assertTrue(f.iron().getFuelTicks() == 10 * IRON_COAL_TICKS && f.player.getMainHandItem().getCount() == 1,
                "ten charcoal provide thirty minutes; the eleventh is not lost");
        f.held(new ItemStack(Items.OAK_PLANKS));
        f.click(back, MAIN);
        int stocked = 10 * IRON_COAL_TICKS + IRON_PLANK_TICKS;
        h.assertTrue(f.iron().getFuelTicks() == stocked && f.player.getMainHandItem().isEmpty(),
                "the last two minutes of the tank can hold shorter fuels");
        f.selectEmptyHand();
        for (var face : Direction.values()) f.click(f.face(face), MAIN);
        h.assertTrue(f.lit() && f.iron().getFuelTicks() == stocked, "checking fuel keeps a running stove lit");
        f.toggleIron(Direction.UP);
        f.click(f.face(Direction.SOUTH), MAIN);
        h.assertTrue(!f.lit() && f.iron().getFuelTicks() == stocked, "checking fuel preserves a manual pause");
        var restored = (IronRoomStoveBlockEntity) f.reload();
        h.assertTrue(!f.lit() && restored.getFuelTicks() == stocked, "iron pause and loaded fuel survive NBT");
        h.runAfterDelay(3, () -> {
            h.assertTrue(restored.getFuelTicks() == stocked && !f.lit(), "off stove spends nothing on real ticks");
            f.toggleIron(Direction.SOUTH);
            h.runAfterDelay(5, () -> {
                h.assertTrue(restored.getFuelTicks() == stocked - 5 && f.lit(), "five actual loaded lit ticks spend exactly five fuel ticks");
                f.level.destroyBlock(f.pos, false);
                h.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE)
    public static void ironBurnsWholeCoalBlocksAndStoresTheFullThirtyTwoMinutes(GameTestHelper h) {
        var f = new Fixture(h);
        f.placeIron(Direction.SOUTH);
        h.assertTrue(IronRoomStoveBlockEntity.MAX_FUEL_TICKS == IRON_FUEL_CAPACITY, "the tank holds 32 minutes at 20 TPS");
        var top = f.face(Direction.UP);
        f.held(new ItemStack(Items.COAL_BLOCK, 2));
        f.click(top, MAIN);
        h.assertTrue(f.iron().getFuelTicks() == 36_000 && f.player.getMainHandItem().getCount() == 1 && f.lit(),
                "one coal block adds exactly 30 minutes to a cold stove");
        f.click(top, MAIN);
        h.assertTrue(f.iron().getFuelTicks() == 36_000 && f.player.getMainHandItem().getCount() == 1,
                "a coal block that does not fit stays whole without crediting any fuel");
        var contents = f.iron().saveWithoutMetadata();
        contents.putInt("FuelTicks", IRON_FUEL_CAPACITY - IRON_COAL_TICKS);
        f.iron().load(contents);
        f.held(new ItemStack(Items.COAL, 2));
        f.click(top, MAIN);
        f.click(top, MAIN);
        h.assertTrue(f.iron().getFuelTicks() == IRON_FUEL_CAPACITY && f.player.getMainHandItem().getCount() == 1,
                "one coal exactly fills the last three minutes and the next piece stays in hand");
        h.assertTrue(((IronRoomStoveBlockEntity) f.reload()).getFuelTicks() == IRON_FUEL_CAPACITY, "32 minutes survives reload exactly");
        f.level.destroyBlock(f.pos, false);
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void brokenIronStoveKeepsItsFuelUntilPlacedAgain(GameTestHelper h) {
        var f = new Fixture(h);
        f.placeIron(Direction.SOUTH);
        f.held(new ItemStack(Items.COAL));
        f.click(f.face(Direction.UP), MAIN);
        for (int i = 0; i < 40; i++) IronRoomStoveBlockEntity.serverTick(f.level, f.pos, f.level.getBlockState(f.pos), f.iron());
        int left = f.iron().getFuelTicks();
        h.assertTrue(f.lit() && left > 0 && left < IRON_COAL_TICKS, "the stove burned part of one coal: " + left);
        ItemStack fuelled = f.breakIron();
        h.assertTrue(IronRoomStoveBlockEntity.fuelTicksIn(fuelled) == left, "the dropped stove carries the unburned fuel: " + fuelled.getTag());

        f.held(fuelled);
        var floor = new BlockHitResult(Vec3.atCenterOf(f.pos.below()).add(0, .5, 0), Direction.UP, f.pos.below(), false);
        f.player.gameMode.useItemOn(f.player, f.level, fuelled, MAIN, floor);
        h.assertTrue(f.level.getBlockState(f.pos).is(FHBlocks.IRON_ROOM_STOVE.get()) && f.player.getMainHandItem().isEmpty(),
                "the player places the same stove back");
        h.assertTrue(f.iron().getFuelTicks() == left && !f.lit(), "the placed stove is paused with the same fuel");
        f.toggleIron(Direction.UP);
        h.assertTrue(f.lit() && f.iron().getFuelTicks() == left, "the kept fuel burns again");

        var contents = f.iron().saveWithoutMetadata();
        contents.putInt("FuelTicks", 0);
        f.iron().load(contents);
        h.assertTrue(ItemStack.isSameItemSameTags(f.breakIron(), new ItemStack(FHBlocks.IRON_ROOM_STOVE.get())),
                "an empty stove still stacks with a new one");
        h.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "stove_hopper", timeoutTicks = 235)
    public static void ironNativeHopperAcceptsWholeFuelWithoutOverridingPause(GameTestHelper h) {
        var f = new Fixture(h);
        f.placeIron(Direction.SOUTH);
        var hopperPos = f.pos.above();
        f.level.setBlockAndUpdate(hopperPos, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        var hopper = (HopperBlockEntity) f.level.getBlockEntity(hopperPos);
        var input = f.iron().getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
        var probe = new ItemStack(Items.COAL, 2);
        h.assertTrue(input.insertItem(0, probe, true).isEmpty() && probe.getCount() == 2
                        && f.iron().getFuelTicks() == 0 && !f.lit(),
                "simulation accepts the offered fuel without modifying the item, stove or block state");
        hopper.setItem(0, new ItemStack(Items.LAVA_BUCKET));
        hopper.setItem(1, new ItemStack(Items.COBBLESTONE, 2));
        int[] pauseReserve = {0};
        h.startSequence().thenIdle(16).thenExecute(() -> {
            h.assertTrue(hopper.getItem(0).is(Items.LAVA_BUCKET) && hopper.getItem(1).getCount() == 2
                            && f.iron().getFuelTicks() == 0 && !f.lit(),
                    "a real hopper keeps both rejected items instead of consuming or igniting the empty stove");
            hopper.setItem(0, new ItemStack(Items.COAL));
            hopper.setItem(1, ItemStack.EMPTY);
        }).thenWaitUntil(() -> {
            h.assertTrue(hopper.getItem(0).isEmpty() && f.lit() && f.iron().getFuelTicks() > 0,
                    "a real hopper pushed one coal and started the empty stove");
        }).thenExecute(() -> {
            f.toggleIron(Direction.NORTH);
            h.assertTrue(!f.lit(), "manual switch from another face pauses the automatically fueled stove");
            pauseReserve[0] = f.iron().getFuelTicks();
            h.assertTrue(pauseReserve[0] <= IRON_COAL_TICKS && pauseReserve[0] >= IRON_COAL_TICKS - 1,
                    "a real hopper insert bought three minutes, less at most one elapsed paid tick");
            hopper.setItem(0, new ItemStack(Items.CHARCOAL, HOPPER_CHARCOAL_OFFER));
        }).thenWaitUntil(() -> {
            h.assertTrue(!f.lit() && f.iron().getFuelTicks() == stockedAfterCharcoal(pauseReserve[0]),
                    "native hopper refills the paused stove without lighting it");
        }).thenIdle(21).thenExecute(() -> {
            h.assertTrue(hopper.getItem(0).is(Items.CHARCOAL) && hopper.getItem(0).getCount() == HOPPER_CHARCOAL_OFFER - acceptedCharcoal(pauseReserve[0])
                            && f.iron().getFuelTicks() == stockedAfterCharcoal(pauseReserve[0]) && !f.lit(),
                    "additional hopper attempts cannot lose the excess when there is no room for one more piece");
            hopper.setItem(1, new ItemStack(Items.OAK_PLANKS));
        }).thenWaitUntil(() -> {
            h.assertTrue(hopper.getItem(1).isEmpty() && hopper.getItem(0).getCount() == HOPPER_CHARCOAL_OFFER - acceptedCharcoal(pauseReserve[0])
                            && f.iron().getFuelTicks() == stockedAfterCharcoal(pauseReserve[0]) + IRON_PLANK_TICKS && !f.lit(),
                    "a shorter fuel can pass the full-check for charcoal without lighting the stove or losing charcoal");
        }).thenExecute(() -> {
            h.assertTrue(input.getStackInSlot(0).isEmpty() && input.extractItem(0, 1, false).isEmpty(),
                    "fuel instantly becomes time, there is no extractable inventory");
            FHMain.LOGGER.info("IRON_STOVE_NATIVE_HOPPER,pausedFuelTicks={},acceptedCharcoal={},keptCharcoal={},acceptedPlankTicks={},fireStayedOff={}",
                    pauseReserve[0], acceptedCharcoal(pauseReserve[0]), hopper.getItem(0).getCount(), IRON_PLANK_TICKS, !f.lit());
            hopper.clearContent();
            f.level.removeBlock(hopperPos, false);
            f.click(f.face(Direction.EAST), MAIN);
            h.assertTrue(!f.lit(), "checking hopper fuel preserves pause");
            f.toggleIron(Direction.EAST);
            h.assertTrue(f.lit(), "sneak-click resumes the refueled stove");
            f.level.destroyBlock(f.pos, false);
        }).thenSucceed();
    }

    /** Whole-charcoal capacity shared by all stages of the live hopper check. */
    private static int acceptedCharcoal(int reserve) {
        return (IRON_FUEL_CAPACITY - reserve) / IRON_COAL_TICKS;
    }
    private static int stockedAfterCharcoal(int reserve) {
        return reserve + acceptedCharcoal(reserve) * IRON_COAL_TICKS;
    }

    private static int count(List<ItemStack> items, Item wanted) {
        return items.stream().filter(stack -> stack.is(wanted)).mapToInt(ItemStack::getCount).sum();
    }
    private static ResourceLocation id(String path) { return new ResourceLocation("frostedheart_stoves", path); }

    /** Produces hits from the frozen model drawing, independent of the block's own hit-to-slot function. */
    private static final class Fixture {
        final GameTestHelper h;
        final ServerLevel level;
        final BlockPos pos;
        final ServerPlayer player;
        Fixture(GameTestHelper helper) {
            h = helper; level = h.getLevel(); pos = h.absolutePos(new BlockPos(5, 3, 5));
            player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "stove-tester"));
            player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        }
        void cassette(Direction front) {
            level.setBlockAndUpdate(pos, FHBlocks.CASSETTE_STOVE.get().defaultBlockState().setValue(CassetteStoveBlock.FACING, front));
            player.getInventory().clearContent();
            player.setShiftKeyDown(false);
        }
        void placeIron(Direction front) {
            level.setBlockAndUpdate(pos, FHBlocks.IRON_ROOM_STOVE.get().defaultBlockState()
                    .setValue(IronRoomStoveBlock.FACING, front));
        }
        /** Breaks the stove the ordinary way and collects its single drop. */
        ItemStack breakIron() {
            h.assertTrue(level.destroyBlock(pos, true), "the stove breaks");
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1));
            h.assertTrue(drops.size() == 1 && drops.get(0).getItem().is(FHBlocks.IRON_ROOM_STOVE.asItem()), "one stove drops: " + drops);
            ItemStack stack = drops.get(0).getItem().copy();
            drops.get(0).discard();
            return stack;
        }
        VoxelShape outline() { return level.getBlockState(pos).getShape(level, pos); }
        VoxelShape collision() { return level.getBlockState(pos).getCollisionShape(level, pos); }
        CassetteStoveBlockEntity gas() { return (CassetteStoveBlockEntity) level.getBlockEntity(pos); }
        IronRoomStoveBlockEntity iron() { return (IronRoomStoveBlockEntity) level.getBlockEntity(pos); }
        boolean lit() { return level.getBlockState(pos).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT); }
        BlockEntity reload() {
            var state = level.getBlockState(pos);
            var restored = BlockEntity.loadStatic(pos, state, level.getBlockEntity(pos).saveWithFullMetadata());
            h.assertTrue(restored != null, "registered entity resolves through vanilla NBT");
            level.removeBlockEntity(pos);
            level.setBlockEntity(restored);
            return restored;
        }
        void held(ItemStack stack) { player.setItemInHand(MAIN, stack); }
        void toggleIron(Direction side) {
            player.setShiftKeyDown(true);
            click(face(side), MAIN);
            player.setShiftKeyDown(false);
        }
        void selectEmptyHand() {
            for (int i = 0; i < 9; i++)
                if (player.getInventory().getItem(i).isEmpty()) { player.getInventory().selected = i; return; }
            throw new AssertionError("fixture needs one empty main hand");
        }
        ItemStack find(Item item) {
            return player.getInventory().items.stream().filter(stack -> stack.is(item)).findFirst().orElse(ItemStack.EMPTY);
        }
        void food(ItemStack input) { held(input); click(plate(3), MAIN); }
        void fuel(int remaining) {
            var can = new ItemStack(FHItems.ALKANE_CANISTER.get()).setHoverName(Component.literal("test can"));
            h.assertTrue(can.getMaxDamage() == 2400 && can.getMaxStackSize() == 1, "physical canister model is a single 2400-tick item");
            can.setDamageValue(2400 - remaining);
            held(can); click(bay(), MAIN);
            h.assertTrue(player.getMainHandItem().isEmpty() && gas().getRemainingFuelTicks() == remaining && !lit(),
                    "inserting a can preserves its exact partial charge and does not ignite");
        }
        ItemStack packetFood(int slot) {
            var replica = new CassetteStoveBlockEntity(pos, level.getBlockState(pos));
            replica.handleUpdateTag(gas().getUpdatePacket().getTag());
            return replica.getFood(slot);
        }
        void tick(int times) {
            for (int i = 0; i < times; i++) CassetteStoveBlockEntity.serverTick(level, pos, level.getBlockState(pos), gas());
        }
        void click(BlockHitResult hit, InteractionHand hand) { level.getBlockState(pos).use(level, player, hand, hit); }
        BlockHitResult face(Direction side) {
            if (side == Direction.UP && level.getBlockState(pos).is(FHBlocks.CASSETTE_STOVE.get()))
                return top(.05, .5); // Top of the chassis, not the cooking plate.
            var center = Vec3.atLowerCornerOf(pos).add(.5, level.getBlockState(pos).is(FHBlocks.CASSETTE_STOVE.get()) ? .13 : .42, .5);
            var offset = Vec3.atLowerCornerOf(side.getNormal()).scale(2);
            return hit(center.add(offset), center.subtract(offset), side);
        }
        BlockHitResult plate(int slot) {
            var hit = top((slot % 2 == 0 ? 3.56 : 7.56) / 16, (slot < 2 ? 6.04098864 : 10.27498093) / 16);
            h.assertTrue(Math.abs((hit.getLocation().y - pos.getY()) * 16.0D - 4.80640854) < 1.0E-6,
                    "bed of each food slot agrees with the newly rendered plate");
            return hit;
        }
        BlockHitResult bay() { return top(12.8 / 16, .5); }
        BlockHitResult baySide() {
            Direction side = level.getBlockState(pos).getValue(CassetteStoveBlock.FACING).getCounterClockWise();
            Vec3 center = Vec3.atLowerCornerOf(pos).add(.5, 3.28971963 / 16, .5);
            Vec3 offset = Vec3.atLowerCornerOf(side.getNormal()).scale(2);
            return hit(center.add(offset), center.subtract(offset), side);
        }
        BlockHitResult top(double x, double z) {
            var front = level.getBlockState(pos).getValue(CassetteStoveBlock.FACING);
            double wx = switch(front) { case WEST -> 1-z; case NORTH -> 1-x; case EAST -> z; default -> x; };
            double wz = switch(front) { case WEST -> x; case NORTH -> 1-z; case EAST -> 1-x; default -> z; };
            var top = Vec3.atLowerCornerOf(pos).add(wx, 2, wz);
            return hit(top, top.add(0, -3, 0), Direction.UP);
        }
        BlockHitResult hit(Vec3 from, Vec3 to, Direction face) {
            var hit = level.getBlockState(pos).getShape(level, pos).clip(from, to, pos);
            h.assertTrue(hit != null && hit.getDirection() == face, "real stove outline must accept aimed ray from " + face);
            return hit;
        }
    }
}
