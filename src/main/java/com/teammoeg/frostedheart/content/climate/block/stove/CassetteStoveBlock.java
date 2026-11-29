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

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

import static com.teammoeg.frostedheart.content.climate.block.stove.StoveGeometry.modelBox;

/** Low portable cooktop. Model, picked surfaces and serving positions all use the same south-front frame. */
@Mod.EventBusSubscriber(modid = FHMain.MODID)
public final class CassetteStoveBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    // The enclosure stays exactly 16 wide. Restore the pre-widening height and depth ratios.
    private static final double HEIGHT_SCALE = 16.0 / 14.98;
    private static final double DEPTH_SCALE = (12.05 * HEIGHT_SCALE) / 12.22;
    private static final double PLATE_SURFACE = 4.5;
    public static final float PLATE_Y = (float)(PLATE_SURFACE * HEIGHT_SCALE);
    private static final double PLATE_LEFT = 1.56, PLATE_RIGHT = 9.56;
    private static final double PLATE_BACK = 4.13, PLATE_FRONT = 12.18;
    private static final double BAY_LEFT = 10.45, BAY_BACK = 2.81, BAY_FRONT = 13.18;
    private static final VoxelShape[] SHAPES = new VoxelShape[4];

    static {
        for (Direction front : Direction.Plane.HORIZONTAL) {
            SHAPES[front.get2DDataValue()] = Shapes.or(
                    cassetteBox(front, 1.08, 0, 3.37, 14.92, .43, 4.53),
                    cassetteBox(front, 1.08, 0, 11.69, 14.92, .43, 12.84),
                    cassetteBox(front, 0, .43, 2.52, 16, 2.40, 13.48), // full-width enamel case
                    cassetteBox(front, 0, 2.40, 12.48, 16, 2.97, 13.59),
                    cassetteBox(front, 0, 2.40, 2.46, 16, 2.97, 3.48),
                    cassetteBox(front, 0, 2.40, 3.48, 1.42, 2.97, 12.48),
                    cassetteBox(front, 9.68, 2.40, 3.48, BAY_LEFT, 2.97, 12.48),
                    cassetteBox(front, 11.36, .59, 13.48, 14.78, 2.72, 13.81),
                    cassetteBox(front, 11.750, .443, 13.81, 14.350, 2.878, 14.68), // envelope of both knob poses
                    cassetteBox(front, 10.53, 2.40, BAY_BACK, 15.79, 3.17, BAY_FRONT), // rolled bay seat
                    cassetteBox(front, 10.88, 3.17, 2.97, 15.45, 3.56, 13.02), // stepped approximation of curved shoulders
                    cassetteBox(front, 11.37, 3.56, 2.94, 14.96, 3.91, 13.06),
                    cassetteBox(front, 10.891, 3.60, 10.78, 11.629, 4.075, 12.16), // cover clasp
                    cassetteBox(front, 2.12, 2.40, 4.17, 9.05, 3.74, 11.70),
                    cassetteBox(front, PLATE_LEFT, 3.74, 3.68, PLATE_RIGHT, PLATE_SURFACE, PLATE_FRONT),
                    cassetteBox(front, PLATE_LEFT, PLATE_SURFACE, 3.68, PLATE_RIGHT, 4.72, PLATE_BACK));
        }
    }

    private static double modelDepth(double z) {
        return 8.0 + (z - 8.0) * DEPTH_SCALE;
    }

    private static VoxelShape cassetteBox(Direction front, double x0, double y0, double z0,
                                           double x1, double y1, double z1) {
        return modelBox(front, x0, y0 * HEIGHT_SCALE, modelDepth(z0), x1, y1 * HEIGHT_SCALE, modelDepth(z1));
    }

    public CassetteStoveBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(LIT, false));
    }

    /** Griddle serving center X in model sixteenths; 0/1 are the rear row and 2/3 the front row. */
    public static float foodX(int slot) {
        return (slot & 1) == 0 ? 3.56F : 7.56F;
    }

    /** Griddle serving center Z in model sixteenths, with the knob towards +Z. */
    public static float foodZ(int slot) {
        return (float)modelDepth(slot < 2 ? 6.14 : 10.16);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !(level.getBlockEntity(pos) instanceof CassetteStoveBlockEntity stove))
            return InteractionResult.PASS;

        ItemStack held = player.getItemInHand(hand);
        // The standing empty-hand gesture always operates the knob, even at the center of a full plate.
        if (held.isEmpty() && !player.isShiftKeyDown()) {
            if (level instanceof ServerLevel server) stove.toggle(server, player);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        Vec3 point = hit.getLocation();
        double x = (point.x - pos.getX()) * 16, z = (point.z - pos.getZ()) * 16;
        double y = (point.y - pos.getY()) * 16 / HEIGHT_SCALE;
        Direction front = state.getValue(FACING);
        double localX = switch (front) { case WEST -> z; case NORTH -> 16 - x; case EAST -> 16 - z; default -> x; };
        double localZ = switch (front) { case WEST -> 16 - x; case NORTH -> 16 - z; case EAST -> x; default -> z; };
        localZ = 8.0 + (localZ - 8.0) / DEPTH_SCALE;
        boolean bay = hit.getDirection() != Direction.DOWN && localX >= BAY_LEFT - 0.001 && localX <= 15.80
                && localZ >= BAY_BACK - 0.001 && localZ <= BAY_FRONT + 0.001 && y >= 2.40 && y <= 4.076;
        if (bay && (held.isEmpty() || held.is(FHItems.ALKANE_CANISTER.get()))) {
            if (level instanceof ServerLevel server) stove.useBay(server, player, held);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (hit.getDirection() != Direction.UP || Math.abs(y - PLATE_SURFACE) > 0.01
                || localX < PLATE_LEFT || localX > PLATE_RIGHT || localZ < PLATE_BACK || localZ > PLATE_FRONT)
            return InteractionResult.PASS;
        int slot = (localX < (PLATE_LEFT + PLATE_RIGHT) / 2 ? 0 : 1)
                + (localZ < (PLATE_BACK + PLATE_FRONT) / 2 ? 0 : 2);
        if (held.isEmpty()) {
            if (stove.getFood(slot).isEmpty()) return InteractionResult.PASS;
            if (level instanceof ServerLevel server) stove.takeFood(server, player, slot);
        } else if (!stove.tryPlaceFood(level, player, slot, held)) {
            // Not a cookable serving, or the aimed spot is occupied: preserve normal item/block placement.
            return InteractionResult.PASS;
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * An empty main hand can retrieve a serving or canister even when the other hand holds a
     * shield. Forge otherwise treats crouching with either hand occupied as item use. Leave
     * normal two-empty-hand interactions, held-item placement and explicit denies untouched.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void allowCrouchedCooktopUse(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() == InteractionHand.MAIN_HAND && event.getUseBlock() == Event.Result.DEFAULT
                && event.getItemStack().isEmpty() && !event.getEntity().getOffhandItem().isEmpty()
                && event.getEntity().isShiftKeyDown()
                && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof CassetteStoveBlock)
            event.setUseBlock(Event.Result.ALLOW);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return Block.canSupportCenter(level, pos.below(), Direction.UP);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level,
                                  BlockPos pos, BlockPos neighborPos) {
        if (side == Direction.DOWN && !state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, side, neighbor, level, pos, neighborPos);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CassetteStoveBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        // LevelChunk rebinds the ticker on a state change. An OFF stove has no idle ticks.
        return level.isClientSide || !state.getValue(LIT) ? null
                : createTickerHelper(type, FHBlockEntityTypes.CASSETTE_STOVE.get(), CassetteStoveBlockEntity::serverTick);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && level instanceof ServerLevel server) {
            MinecraftThermalInput.onStoveOutput(server, pos, CassetteStoveBlockEntity.HEAT_PROFILE, 0.0D);
            if (level.getBlockEntity(pos) instanceof CassetteStoveBlockEntity stove) stove.dropContents(server);
        }
        super.onRemove(state, level, pos, next, moving);
    }
}
