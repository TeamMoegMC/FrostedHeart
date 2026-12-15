package com.teammoeg.frostedresearch.knowledge.experiment;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;

/** One reusable fitting. Over a campfire its handle controls steam admission. The far fitting releases heat. */
public final class TrialExchangerBlock extends Block {
    public TrialExchangerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.OPEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.OPEN);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide) {
            String message = "outlet";
            if (level.getBlockState(pos.below()).getBlock() instanceof CampfireBlock) {
                BlockState next = state.cycle(BlockStateProperties.OPEN);
                level.setBlockAndUpdate(pos, next);
                message = next.getValue(BlockStateProperties.OPEN) ? "open" : "closed";
            }
            player.displayClientMessage(Component.translatable("message.frostedresearch.exchanger." + message), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
