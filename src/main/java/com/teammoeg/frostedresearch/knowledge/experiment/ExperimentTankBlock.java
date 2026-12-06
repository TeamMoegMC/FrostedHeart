package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.frostedresearch.FRContents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.templates.FluidTank;

/** One bucket of water, with no device ticker. */
public final class ExperimentTankBlock extends BaseEntityBlock {
    public ExperimentTankBlock(Properties properties) { super(properties); }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Entity(pos, state); }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                            InteractionHand hand, BlockHitResult hit) {
        if (!FluidUtil.getFluidHandler(player.getItemInHand(hand)).isPresent()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof net.minecraft.server.level.ServerPlayer server) {
            var result = com.teammoeg.frostedheart.content.town.ExperimentWorkshop.useTank(server.serverLevel(), pos, server, hand);
            if (result.isPresent()) return result.get();
        }
        return FluidUtil.interactWithFluidHandler(player, hand, level, pos, hit.getDirection())
                ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    public static final class Entity extends BlockEntity {
        private final FluidTank tank = new FluidTank(FluidType.BUCKET_VOLUME, water -> water.getFluid() == Fluids.WATER) {
            @Override protected void onContentsChanged() { setChanged(); }
        };
        private LazyOptional<FluidTank> fluid = LazyOptional.of(() -> tank);

        public Entity(BlockPos pos, BlockState state) {
            super(FRContents.BlockEntityTypes.EXPERIMENT_TANK.get(), pos, state);
        }

        public int storedWater() { return tank.getFluidAmount(); }

        public void restoreWater(int amount) {
            tank.setFluid(amount > 0 ? new net.minecraftforge.fluids.FluidStack(Fluids.WATER, amount)
                    : net.minecraftforge.fluids.FluidStack.EMPTY);
            setChanged();
        }

        @Override public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            if (cap == ForgeCapabilities.FLUID_HANDLER && level instanceof net.minecraft.server.level.ServerLevel server
                    && com.teammoeg.frostedheart.content.town.ExperimentWorkshop.controlled(server, worldPosition)) return LazyOptional.empty();
            return cap == ForgeCapabilities.FLUID_HANDLER && !isRemoved() ? fluid.cast() : super.getCapability(cap, side);
        }

        public void refreshAccess() {
            fluid.invalidate();
            fluid = LazyOptional.of(() -> tank);
        }

        @Override public void invalidateCaps() { super.invalidateCaps(); fluid.invalidate(); }
        @Override public void reviveCaps() { super.reviveCaps(); refreshAccess(); }

        @Override protected void saveAdditional(CompoundTag tag) {
            super.saveAdditional(tag);
            tag.put("tank", tank.writeToNBT(new CompoundTag()));
        }

        @Override public void load(CompoundTag tag) {
            super.load(tag);
            tank.readFromNBT(tag.getCompound("tank"));
        }
    }
}
