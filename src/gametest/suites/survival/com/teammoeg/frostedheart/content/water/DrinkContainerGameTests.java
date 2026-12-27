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

package com.teammoeg.frostedheart.content.water;

import com.mojang.authlib.GameProfile;
import com.teammoeg.frostedheart.bootstrap.common.FHFluids;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.content.water.item.DrinkContainerItem;
import com.teammoeg.frostedheart.content.water.util.WaterLevelUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Checks the raw-water penalty and scooping snow into drink containers. */
@GameTestHolder("frostedheart_drink_containers")
@PrefixGameTestTemplate(false)
public final class DrinkContainerGameTests {
    private static final BlockPos TARGET = new BlockPos(1, 3, 1);

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void rawWaterGivesRottenFleshHunger(GameTestHelper helper) {
        ItemStack cup = filled(new ItemStack(FHItems.wooden_cup.get()), new FluidStack(Fluids.WATER, 250));
        ItemStack thermos = filled(new ItemStack(FHItems.thermos.get()), new FluidStack(Fluids.WATER, 1500));
        Player player = player(helper);
        ItemStack waterBottle = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER);
        for (ItemStack drink : new ItemStack[] {cup, thermos, waterBottle}) {
            int hungry = 0;
            for (int i = 0; i < 1000; i++) {
                player.removeAllEffects();
                helper.assertTrue(WaterLevelUtil.drink(player, drink), "No water recipe for " + drink);
                helper.assertTrue(!player.hasEffect(MobEffects.POISON), "Raw water poisoned the player: " + drink);
                var hunger = player.getEffect(MobEffects.HUNGER);
                if (hunger == null) continue;
                hungry++;
                helper.assertTrue(hunger.getAmplifier() == 0 && hunger.getDuration() == 600, "Hunger was " + hunger);
            }
            // 80% of 1000 has a standard deviation of 12.6.
            helper.assertTrue(hungry > 720 && hungry < 880, "Hunger in " + hungry + " of 1000 drinks of " + drink);
        }
        ItemStack healing = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING);
        helper.assertTrue(!WaterLevelUtil.drink(player, healing), "Other potions must not count as raw water");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void containersScoopOnlyTheLayersTheyNeed(GameTestHelper helper) {
        BlockState twoLayers = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2);
        BlockState[] fullBlocks = {Blocks.SNOW_BLOCK.defaultBlockState(), Blocks.POWDER_SNOW.defaultBlockState(),
                Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 8)};

        // Stacked empty cups: one is filled into the inventory, the rest stay in hand.
        Player player = player(helper);
        ItemStack left = use(helper, player, new ItemStack(FHItems.wooden_cup.get(), 3), twoLayers);
        helper.assertTrue(left.is(FHItems.wooden_cup.get()) && left.getCount() == 2, "Cups left in hand: " + left);
        ItemStack cup = player.getInventory().items.stream()
                .filter(s -> s.is(FHItems.wooden_cup_drink.get())).findFirst().orElse(ItemStack.EMPTY);
        assertSnow(helper, cup, 250);
        assertLayers(helper, 1);
        helper.assertTrue(!DrinkContainerItem.isDrinkable(cup), "Unmelted snow must not be drinkable");

        // A single layer partly fills a 1000 mB container and is used up.
        ItemStack bottle = use(helper, player(helper), new ItemStack(FHItems.IRON_BOTTLE.get()),
                Blocks.SNOW.defaultBlockState());
        assertSnow(helper, bottle, 250);
        assertLayers(helper, 0);

        for (BlockState snow : fullBlocks) {
            // The partly filled bottle takes three more layers.
            assertSnow(helper, use(helper, player(helper), bottle.copy(), snow), 1000);
            assertLayers(helper, 5);
            assertSnow(helper, use(helper, player(helper), new ItemStack(FHItems.LEATHER_WATER_BAG.get()), snow), 1000);
            assertLayers(helper, 4);
            assertSnow(helper, use(helper, player(helper), new ItemStack(FHItems.fluid_bottle.get()), snow), 250);
            assertLayers(helper, 7);
            assertSnow(helper, use(helper, player(helper), new ItemStack(FHItems.thermos.get()), snow), 1500);
            assertLayers(helper, 2);
            assertSnow(helper, use(helper, player(helper), new ItemStack(FHItems.advanced_thermos.get()), snow), 2000);
            assertLayers(helper, 0);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void waterAndSnowDoNotMixAndSneakingEmpties(GameTestHelper helper) {
        ItemStack water = filled(new ItemStack(FHItems.IRON_BOTTLE.get()), new FluidStack(Fluids.WATER, 500));
        use(helper, player(helper), water, Blocks.SNOW_BLOCK.defaultBlockState());
        helper.assertBlockPresent(Blocks.SNOW_BLOCK, TARGET);
        helper.assertTrue(FluidUtil.getFluidContained(water).orElseThrow().getFluid() == Fluids.WATER,
                "Water was replaced by snow");

        ItemStack snow = filled(new ItemStack(FHItems.IRON_BOTTLE.get()), new FluidStack(FHFluids.SNOW.get(), 1000));
        Player player = player(helper);
        player.setShiftKeyDown(true);
        ItemStack emptied = use(helper, player, snow, Blocks.SNOW_BLOCK.defaultBlockState());
        helper.assertTrue(FluidUtil.getFluidContained(emptied).isEmpty(), "Sneaking should empty the snow");
        helper.assertBlockPresent(Blocks.SNOW_BLOCK, TARGET);

        // Without support the rest of the block cannot stay as a layer.
        helper.setBlock(TARGET.below(), Blocks.AIR);
        helper.setBlock(TARGET, Blocks.SNOW_BLOCK);
        assertSnow(helper, useOnTarget(helper, player(helper), new ItemStack(FHItems.wooden_cup.get())), 250);
        assertLayers(helper, 0);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void glassBottlesScoopSnowAndStillTakeWater(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        ItemStack left = rightClick(helper, player, new ItemStack(Items.GLASS_BOTTLE, 3), Blocks.SNOW_BLOCK);
        helper.assertTrue(left.is(Items.GLASS_BOTTLE) && left.getCount() == 2, "Glass bottles left in hand: " + left);
        assertSnow(helper, player.getInventory().items.stream()
                .filter(s -> s.is(FHItems.fluid_bottle.get())).findFirst().orElse(ItemStack.EMPTY), 250);
        assertLayers(helper, 7);

        assertSnow(helper, rightClick(helper, player(helper), new ItemStack(Items.GLASS_BOTTLE), Blocks.POWDER_SNOW), 250);
        assertLayers(helper, 7);

        ItemStack water = rightClick(helper, player(helper), new ItemStack(Items.GLASS_BOTTLE), Blocks.WATER);
        helper.assertTrue(water.is(Items.POTION) && PotionUtils.getPotion(water) == Potions.WATER,
                "Glass bottle on water gave " + water);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void bucketsDoNotTakeSnow(GameTestHelper helper) {
        ItemStack ceramic = new ItemStack(FHItems.ceramic_bucket.get());
        for (Block snow : new Block[] {Blocks.SNOW, Blocks.SNOW_BLOCK, Blocks.POWDER_SNOW}) {
            ItemStack used = rightClick(helper, player(helper), ceramic.copy(), snow);
            helper.assertTrue(FluidUtil.getFluidContained(used).isEmpty(), "Ceramic bucket took " + snow);
            helper.assertBlockPresent(snow, TARGET);
        }
        FluidStack fluid = new FluidStack(FHFluids.SNOW.get(), 1000);
        for (ItemStack bucket : new ItemStack[] {ceramic, new ItemStack(Items.BUCKET)}) {
            int accepted = FluidUtil.getFluidHandler(bucket).orElseThrow(IllegalStateException::new)
                    .fill(fluid, FluidAction.SIMULATE);
            helper.assertTrue(accepted == 0, bucket + " accepted " + accepted + " mB of snow");
        }

        ItemStack powder = rightClick(helper, player(helper), new ItemStack(Items.BUCKET), Blocks.POWDER_SNOW);
        helper.assertTrue(powder.is(Items.POWDER_SNOW_BUCKET), "Bucket on powder snow gave " + powder);
        helper.assertBlockPresent(Blocks.AIR, TARGET);
        ItemStack empty = rightClick(helper, player(helper), new ItemStack(Items.BUCKET), Blocks.SNOW_BLOCK);
        helper.assertTrue(empty.is(Items.BUCKET), "Bucket on a snow block gave " + empty);
        helper.assertBlockPresent(Blocks.SNOW_BLOCK, TARGET);
        helper.succeed();
    }

    /** Uses the held item through the server's own right-click path, including Forge events. */
    private static ItemStack rightClick(GameTestHelper helper, ServerPlayer player, ItemStack stack, Block target) {
        helper.setBlock(TARGET.below(), Blocks.STONE);
        helper.setBlock(TARGET, target);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.gameMode.useItem(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND);
        return player.getMainHandItem();
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "drinker"));
        Vec3 above = Vec3.atBottomCenterOf(helper.absolutePos(TARGET.above(1)));
        player.moveTo(above.x, above.y + 0.5, above.z, 0, 90);
        return player;
    }

    private static ItemStack filled(ItemStack stack, FluidStack fluid) {
        var handler = FluidUtil.getFluidHandler(stack).orElseThrow(IllegalStateException::new);
        handler.fill(fluid, FluidAction.EXECUTE);
        return handler.getContainer();
    }

    private static ItemStack use(GameTestHelper helper, Player player, ItemStack stack, BlockState target) {
        helper.setBlock(TARGET.below(), Blocks.STONE);
        helper.setBlock(TARGET, target);
        return useOnTarget(helper, player, stack);
    }

    private static ItemStack useOnTarget(GameTestHelper helper, Player player, ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return stack.use(helper.getLevel(), player, InteractionHand.MAIN_HAND).getObject();
    }

    private static void assertSnow(GameTestHelper helper, ItemStack stack, int amount) {
        FluidStack content = FluidUtil.getFluidContained(stack).orElse(FluidStack.EMPTY);
        helper.assertTrue(content.getFluid() == FHFluids.SNOW.get() && content.getAmount() == amount,
                "Expected " + amount + " mB of snow in " + stack + ", got " + content.getAmount() + " " + content.getFluid());
    }

    private static void assertLayers(GameTestHelper helper, int layers) {
        BlockState state = helper.getBlockState(TARGET);
        int actual = state.is(Blocks.SNOW) ? state.getValue(SnowLayerBlock.LAYERS) : state.isAir() ? 0 : -1;
        helper.assertTrue(actual == layers, "Expected " + layers + " snow layers, got " + state);
    }
}
