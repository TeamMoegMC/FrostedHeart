package com.teammoeg.frostedheart.content.plc;

import com.mojang.authlib.GameProfile;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** The PLC is crafted from expensive parts, so a survival player must be able to pick it up again. */
@GameTestHolder("frostedheart_plc")
@PrefixGameTestTemplate(false)
public final class PlcDropGameTests {
    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void pickaxeRecoversPlc(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var plc = FHBlocks.PLC.get();
        level.setBlockAndUpdate(pos, plc.defaultBlockState());
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "plc_drop"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        helper.assertTrue(player.hasCorrectToolForDrops(plc.defaultBlockState()), "A pickaxe must be able to harvest the PLC");
        helper.assertTrue(player.gameMode.destroyBlock(pos), "The PLC should break");
        int dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)).stream()
                .map(ItemEntity::getItem).filter(stack -> stack.is(plc.asItem())).mapToInt(ItemStack::getCount).sum();
        helper.assertTrue(dropped == 1, "Expected one PLC, found " + dropped);
        helper.succeed();
    }

    private PlcDropGameTests() {}
}
