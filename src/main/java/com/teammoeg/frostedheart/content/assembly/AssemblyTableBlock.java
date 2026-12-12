package com.teammoeg.frostedheart.content.assembly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.common.util.FakePlayer;

import javax.annotation.Nullable;

/** One block per target. Only the central clamp owns the work and sends updates. */
public final class AssemblyTableBlock extends Block implements EntityBlock {
    public static final IntegerProperty SLOT = IntegerProperty.create("slot", 0, 8);
    public static final DirectionProperty FRONT = BlockStateProperties.HORIZONTAL_FACING;

    public AssemblyTableBlock(Properties properties) {
        super(properties.pushReaction(PushReaction.BLOCK));
        registerDefaultState(defaultBlockState().setValue(SLOT, 4).setValue(FRONT, Direction.SOUTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SLOT, FRONT);
    }

    public static BlockPos offset(Direction front, int slot) {
        return BlockPos.ZERO.relative(front, slot / 3 - 1).relative(front.getCounterClockWise(), slot % 3 - 1);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        Direction front = context.getHorizontalDirection().getOpposite();
        BlockState state = defaultBlockState().setValue(FRONT, front);
        for (int i = 0; i < 9; i++) {
            BlockPos pos = context.getClickedPos().offset(offset(front, i));
            if (!level.getWorldBorder().isWithinBounds(pos) || !level.getBlockState(pos).canBeReplaced()
                    || !level.isUnobstructed(state, pos, context.getPlayer() == null ? CollisionContext.empty() : CollisionContext.of(context.getPlayer()))) return null;
        }
        return state;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity entity, ItemStack stack) {
        if (level.isClientSide) return;
        for (int slot = 0; slot < 9; slot++) {
            if (slot != 4) level.setBlockAndUpdate(pos.offset(offset(state.getValue(FRONT), slot)), state.setValue(SLOT, slot));
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(SLOT) == 4 ? new AssemblyTableEntity(pos, state) : null;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || player instanceof FakePlayer) return InteractionResult.FAIL;
        int slot = state.getValue(SLOT);
        BlockPos center = pos.subtract(offset(state.getValue(FRONT), slot));
        if (!level.isClientSide && level.getBlockEntity(center) instanceof AssemblyTableEntity table)
            table.interact(player, slot);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Removing an edge removes the center first. Its remaining edges then see no center to remove. */
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!next.is(this) && !level.isClientSide) {
            Direction front = state.getValue(FRONT);
            int slot = state.getValue(SLOT);
            if (slot == 4) {
                if (level.getBlockEntity(pos) instanceof AssemblyTableEntity table) table.dropWork();
                for (int i = 0; i < 9; i++) {
                    BlockPos edge = pos.offset(offset(front, i));
                    if (i != 4 && level.getBlockState(edge) == state.setValue(SLOT, i)) level.removeBlock(edge, false);
                }
            } else {
                BlockPos center = pos.subtract(offset(front, slot));
                if (level.getBlockState(center) == state.setValue(SLOT, 4)) level.removeBlock(center, false);
            }
        }
        super.onRemove(state, level, pos, next, moving);
    }
}
