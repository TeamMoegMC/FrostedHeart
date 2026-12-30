package com.teammoeg.frostedheart.content.plc;

import com.mojang.authlib.GameProfile;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** The PLC is crafted from expensive parts, so a survival player must be able to pick it up again. */
@GameTestHolder("frostedheart_plc")
@PrefixGameTestTemplate(false)
public final class PlcDropGameTests {
    private static ItemStack mine(GameTestHelper helper, FakePlayer player, BlockPos pos) {
        var level = helper.getLevel();
        var plc = FHBlocks.PLC.get();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        helper.assertTrue(player.hasCorrectToolForDrops(plc.defaultBlockState()), "A pickaxe must be able to harvest the PLC");
        helper.assertTrue(player.gameMode.destroyBlock(pos), "The PLC should break");
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2),
                item -> item.isAlive() && item.getItem().is(plc.asItem()));
        helper.assertTrue(drops.size() == 1 && drops.get(0).getItem().getCount() == 1, "Expected one PLC");
        ItemStack stack = drops.get(0).getItem().copy();
        drops.get(0).discard();
        return stack;
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void pickaxeRecoversPlc(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var block = FHBlocks.PLC.get();
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "plc_drop"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5);
        var plc = (Plc) level.getBlockEntity(pos);
        var config = new CompoundTag();
        config.putString("code", "flash = {count: 42}; scratch = 1;");
        plc.apply(config);
        plc.control(PlcMenu.RUN);
        plc.tick();
        ItemStack stack = mine(helper, player, pos);
        var tag = BlockItem.getBlockEntityData(stack);
        helper.assertTrue(tag != null && tag.getCompound("flash").getInt("count") == 42
                && !tag.contains("plc") && !tag.contains("state") && !tag.contains("energy"), "Unexpected PLC item data");
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var floor = new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false);
        player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, floor);
        var placed = (Plc) level.getBlockEntity(pos);
        helper.assertTrue(placed != null && !placed.hasProgram() && player.getMainHandItem().isEmpty(),
                "Expected to place the recovered PLC without the program");
        config.putString("code", "count = flash.count; flash = null;");
        placed.apply(config);
        placed.control(PlcMenu.RUN);
        placed.tick();
        helper.assertTrue(placed.getExecutionData().getInt("count") == 42, "Placed PLC lost flash");
        helper.assertTrue(ItemStack.isSameItemSameTags(mine(helper, player, pos), new ItemStack(block)),
                "Clearing flash should allow stacking with a new PLC");
        helper.succeed();
    }

    private PlcDropGameTests() {}
}
