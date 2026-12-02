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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.chorda.block.CBlock;
import com.teammoeg.chorda.block.CEntityBlock;
import com.teammoeg.chorda.item.CBlockItem;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRMain;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Supplier;

/**
 * 实验桌：放在实验空间里，最多放一组同种物品，实验需要的材料和产出的东西都在桌上。右键放上手里的物品，潜行只放一个，空手取回。
 * <p>
 * The experiment bench: set inside an experiment space, it holds at most one stack of one item. Materials go on
 * benches and products appear on them. Use it with an item to put the stack on it (one item when sneaking), empty
 * handed to take it back. Breaking it drops what is on it.
 */
@Mod.EventBusSubscriber(modid = FRMain.MODID)
public class ExperimentBenchBlock extends CBlock implements CEntityBlock<ExperimentBenchBlockEntity> {
    /**
     * A small table: the top board, the apron under it, four legs and the shelf between them — the boxes of its model
     * (Scripts/block_art/experiment_bench.py).
     */
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 13, 0, 16, 16, 16), Block.box(1, 11, 1, 15, 13, 15),
            Block.box(1, 0, 1, 4, 11, 4), Block.box(12, 0, 1, 15, 11, 4), Block.box(1, 0, 12, 4, 11, 15),
            Block.box(12, 0, 12, 15, 11, 15), Block.box(2, 3, 2, 14, 4, 14));

    public ExperimentBenchBlock(Properties properties) {
        super(properties);
    }

    @Override
    public Supplier<BlockEntityType<ExperimentBenchBlockEntity>> getBlock() {
        return FRContents.BlockEntityTypes.EXPERIMENT_BENCH;
    }

    @SuppressWarnings("deprecation")
    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @SuppressWarnings("deprecation")
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !(level.getBlockEntity(pos) instanceof ExperimentBenchBlockEntity bench))
            return InteractionResult.PASS;
        return bench.use(player, hand);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        // Only a real removal drops the stack; the block can always be broken, locked or not.
        if (!level.isClientSide && !state.is(replacement.getBlock())) {
            if (level.getBlockEntity(pos) instanceof ExperimentBenchBlockEntity bench) {
                ItemStack stack = bench.takeAll();
                if (!stack.isEmpty()) Containers.dropItemStack(level, pos.getX(), pos.getY() + 0.8, pos.getZ(), stack);
            }
            ExperimentTableIndex.nudge(level, pos, 2);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!level.isClientSide && !old.is(state.getBlock())) ExperimentTableIndex.nudge(level, pos, 2);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from, boolean moving) {
        super.neighborChanged(state, level, pos, neighbor, from, moving);
        // A bench counts only with air above it, so tables nearby look again when that space changes.
        if (!level.isClientSide && from.equals(pos.above())) ExperimentTableIndex.nudge(level, pos, 2);
    }

    /**
     * Whether using a bench with this item should place a block next to it rather than put the item on it.
     */
    static boolean places(ItemStack held) {
        return held.getItem() instanceof BlockItem block && (block.getBlock() instanceof ExperimentBenchBlock || block.getBlock() instanceof ExperimentTableBlock);
    }

    /**
     * 潜行时手里有东西，原版不会调用方块的 use；对实验桌放行，这样潜行右键能只放一个。
     * Vanilla skips a block's use while the player sneaks holding something; let benches have it, so a sneaking use
     * puts a single item.
     */
    @SubscribeEvent
    public static void sneakUse(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !player.isSecondaryUseActive()) return;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || places(held)) return;
        if (event.getLevel().getBlockState(event.getPos()).getBlock() instanceof ExperimentBenchBlock)
            event.setUseBlock(Event.Result.ALLOW);
    }

    /**
     * The bench's item, with a short how-to in its tooltip.
     */
    public static class BenchItem extends CBlockItem {
        public BenchItem(Block block, Item.Properties properties) {
            super(block, properties, FRContents.Tabs.BLOCK_TAB_TYPE);
        }

        @Override
        public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
            super.appendHoverText(stack, level, tooltip, flag);
            for (int i = 1; i <= 3; i++)
                tooltip.add(Component.translatable("block.frostedresearch.experiment_bench.tooltip." + i).withStyle(ChatFormatting.GRAY));
        }
    }
}
