package com.teammoeg.frostedheart.content.world.block;

import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Set;
import java.util.TreeSet;

/** Checks the generated frozen clay loot table after datapack loading. */
@GameTestHolder("frostedheart_clay_permafrost")
@PrefixGameTestTemplate(false)
public final class ClayPermafrostLootGameTests {
    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void dropsClayBallsAndIceChipsUnlessSilkTouched(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(1, 4, 1));
        var clay = FHBlocks.CLAY_PERMAFROST.get();
        var silk = new ItemStack(Items.IRON_SHOVEL);
        silk.enchant(Enchantments.SILK_TOUCH, 1);

        for (ItemStack tool : new ItemStack[] {ItemStack.EMPTY, new ItemStack(Items.IRON_SHOVEL)}) {
            Set<Integer> balls = new TreeSet<>();
            Set<Integer> chips = new TreeSet<>();
            for (int i = 0; i < 300; i++) {
                var drops = Block.getDrops(clay.defaultBlockState(), level, pos, null, null, tool);
                helper.assertTrue(drops.size() == 2 && drops.get(0).is(Items.CLAY_BALL)
                        && drops.get(1).is(FHItems.ICE_CHIP.get()), "Expected clay balls and ice chips, got " + drops);
                balls.add(drops.get(0).getCount());
                chips.add(drops.get(1).getCount());
            }
            helper.assertTrue(balls.equals(Set.of(2, 3, 4)), "Clay ball counts " + balls);
            helper.assertTrue(chips.equals(Set.of(1, 2, 3)), "Ice chip counts " + chips);
        }
        var kept = Block.getDrops(clay.defaultBlockState(), level, pos, null, null, silk);
        helper.assertTrue(kept.size() == 1 && kept.get(0).is(clay.asItem()) && kept.get(0).getCount() == 1,
                "Silk touch should keep the block, got " + kept);
        helper.succeed();
    }
}
