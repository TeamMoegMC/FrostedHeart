package com.teammoeg.frostedresearch.knowledge.experiment;

import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;

import javax.annotation.Nullable;

/** Non-destructive water readings for notebook endpoints and a staffed pump under manual control. */
final class WaterMeasurement {
    private static final Direction[] SIDES = Direction.values();

    private WaterMeasurement() {}

    /** Sum the actual ordinary water in all tanks of one accessible storage space. */
    static int amount(IFluidHandler handler) {
        long water = 0;
        for (int i = 0; i < handler.getTanks(); i++) {
            FluidStack stack = handler.getFluidInTank(i);
            if (stack.getFluid() == Fluids.WATER) water += stack.getAmount();
        }
        return (int) Math.min(Integer.MAX_VALUE, water);
    }

    /** One common interval only. A surplus at either end cannot carry into a later reading. */
    static int paired(int beforeFrom, int beforeTo, int nowFrom, int nowTo) {
        return Math.max(0, Math.min(beforeFrom - nowFrom, nowTo - beforeTo));
    }

    /** Create exposes every part of a connected tank as the same underlying reservoir. */
    record Endpoint(BlockPos storage, IFluidHandler handler) {
        boolean same(Endpoint other) {
            return storage.equals(other.storage) || handler == other.handler;
        }
    }

    /** Read only a loaded container. Sided-only providers need not expose the face clicked with the book. */
    @Nullable
    static Endpoint endpoint(ServerLevel level, BlockPos pos) {
        if (!level.isPositionEntityTicking(pos)) return null;
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity == null) return null;
        BlockPos storage = entity instanceof FluidTankBlockEntity tank ? tank.getController() : pos;
        if (storage == null || !level.isPositionEntityTicking(storage)) return null;
        IFluidHandler handler = entity.getCapability(ForgeCapabilities.FLUID_HANDLER).orElse(null);
        if (usable(handler)) return new Endpoint(storage, handler);
        for (var side : SIDES) {
            handler = entity.getCapability(ForgeCapabilities.FLUID_HANDLER, side).orElse(null);
            if (usable(handler)) return new Endpoint(storage, handler);
        }
        return null;
    }

    private static boolean usable(@Nullable IFluidHandler handler) {
        if (handler == null) return false;
        for (int i = 0; i < handler.getTanks(); i++)
            if (handler.getTankCapacity(i) > 0 && (handler.getFluidInTank(i).getFluid() == Fluids.WATER
                    || handler.isFluidValid(i, new FluidStack(Fluids.WATER, 1)))) return true;
        return false;
    }
}
