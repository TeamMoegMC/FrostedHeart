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
import java.util.UUID;
import net.minecraftforge.fluids.FluidStack;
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
        return FluidUtil.interactWithFluidHandler(player, hand, level, pos, hit.getDirection())
                ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    public static final class Entity extends BlockEntity {
        private UUID session, team;
        private BlockPos table;
        private boolean applied;

        /** Old capability references use the same check as a newly opened container. No tank tick is needed. */
        boolean reserved() {
            if (session == null) return false;
            if (level instanceof net.minecraft.server.level.ServerLevel && team != null) {
                var manager = com.teammoeg.chorda.dataholders.team.CTeamDataManager.INSTANCE;
                var holder = manager == null ? null : manager.get(team);
                if (holder != null) {
                    var key = new ExperimentTableIndex.Key(level.dimension(), table);
                    var run = ExperimentRunClock.find(holder,key).orElse(null);
                    if (run != null && owned(run.session) && run.rig.isPresent() && !run.rig.get().deliveredAll()) return true;
                    if (ExperimentPreparations.find(holder,key).filter(p -> owned(p.authorization)).isPresent()) return true;
                    release(session);
                }
            }
            return session != null;
        }
        boolean owned(UUID batch) { return batch != null && batch.equals(session); }
        int amount() { return tank.getFluidAmount(); }
        /** Moves exactly the water accepted by the other reserved one-bucket tank. */
        int pumpInto(Entity other, UUID batch, int limit) {
            if (!owned(batch) || !other.owned(batch) || limit <= 0) return 0;
            int sent = Math.min(limit, Math.min(amount(), other.tank.getCapacity() - other.amount()));
            if (sent > 0) {
                other.apply(batch, other.amount() + sent);
                apply(batch, amount() - sent);
            }
            return sent;
        }
        /** A replacement may receive a pending balance only when it is empty and unclaimed. */
        boolean bindIfEmpty(UUID owner, BlockPos origin, UUID batch) {
            if (owned(batch)) return true;
            if (reserved() || amount() != 0) return false;
            reserve(owner, origin, batch);
            return true;
        }
        void reserve(UUID owner, BlockPos origin, UUID batch) {
            team = owner;
            table = origin;
            session = batch;
            applied = false;
            setChanged();
        }
        void land(UUID batch, int amount) {
            if (!owned(batch) || applied) return;
            apply(batch, amount);
            applied = true;
            setChanged();
        }
        void apply(UUID batch, int amount) {
            if (owned(batch)) tank.setFluid(amount == 0 ? FluidStack.EMPTY : new FluidStack(Fluids.WATER, amount));
        }
        void release(UUID batch) { if (owned(batch)) { session = null; team = null; table = null; applied = false; setChanged(); } }
        private final FluidTank tank = new FluidTank(FluidType.BUCKET_VOLUME, water -> water.getFluid() == Fluids.WATER) {
            @Override public int fill(FluidStack stack, FluidAction action) { return reserved() ? 0 : super.fill(stack, action); }
            @Override public FluidStack drain(FluidStack stack, FluidAction action) { return reserved() ? FluidStack.EMPTY : super.drain(stack, action); }
            @Override public FluidStack drain(int amount, FluidAction action) { return reserved() ? FluidStack.EMPTY : super.drain(amount, action); }
            @Override protected void onContentsChanged() { setChanged(); }
        };
        private LazyOptional<FluidTank> fluid = LazyOptional.of(() -> tank);

        public Entity(BlockPos pos, BlockState state) {
            super(FRContents.BlockEntityTypes.EXPERIMENT_TANK.get(), pos, state);
        }

        @Override public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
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
            if (session != null) {
                tag.putUUID("research_session", session);
                tag.putUUID("research_team", team);
                tag.putLong("research_table", table.asLong());
                tag.putBoolean("applied", applied);
            }
        }

        @Override public void load(CompoundTag tag) {
            super.load(tag);
            session = tag.hasUUID("research_session") && tag.hasUUID("research_team") ? tag.getUUID("research_session") : null;
            team = session == null ? null : tag.getUUID("research_team");
            table = session == null ? null : BlockPos.of(tag.getLong("research_table"));
            applied = session != null && tag.getBoolean("applied");
            tank.readFromNBT(tag.getCompound("tank"));
        }
    }
}
