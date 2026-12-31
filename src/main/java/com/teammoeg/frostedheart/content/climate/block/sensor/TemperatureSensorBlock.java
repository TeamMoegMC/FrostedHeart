/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.block.sensor;

import java.util.function.Supplier;
import com.teammoeg.chorda.block.CGuiBlock;
import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

public class TemperatureSensorBlock extends CGuiBlock<TemperatureSensorBlockEntity> {
    /** The dial faces the player. Existing thermometers without a facing default to north. */
    public static final class AirThermometer extends TemperatureSensorBlock {
        public AirThermometer(Properties properties) {
            super(properties, Direction.NORTH);
        }

        @Override protected DirectionProperty facing() { return BlockStateProperties.HORIZONTAL_FACING; }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(facing(), context.getHorizontalDirection().getOpposite());
        }
    }

    public TemperatureSensorBlock(Properties properties) {
        this(properties, Direction.UP);
    }

    private TemperatureSensorBlock(Properties properties, Direction initialFacing) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(facing(), initialFacing).setValue(BlockStateProperties.POWERED, false));
    }

    /** Called by Block during state definition, before instance fields are initialized. */
    protected DirectionProperty facing() { return BlockStateProperties.FACING; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(facing(), BlockStateProperties.POWERED);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(facing(), context.getClickedFace());
    }
    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(facing(), rotation.rotate(state.getValue(facing())));
    }
    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(facing(), mirror.mirror(state.getValue(facing())));
    }
    @Override public Supplier<BlockEntityType<TemperatureSensorBlockEntity>> getBlock() {
        return FHBlockEntityTypes.TEMPERATURE_SENSOR;
    }
    @Override public void onRemove(BlockState state, net.minecraft.world.level.Level level, BlockPos pos,
                                   BlockState replacement, boolean moving) {
        super.onRemove(state, level, pos, replacement, moving);
        if (!state.is(replacement.getBlock()) && state.getValue(BlockStateProperties.POWERED)) {
            level.updateNeighborsAt(pos, this);
            for (Direction side : Direction.values()) level.updateNeighborsAt(pos.relative(side), this);
        }
    }
    @Override public boolean isSignalSource(BlockState state) { return true; }
    @Override public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return state.getValue(BlockStateProperties.POWERED) ? 15 : 0;
    }
    @Override public int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return getSignal(state, level, pos, side);
    }
}
