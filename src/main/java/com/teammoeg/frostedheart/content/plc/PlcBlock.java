package com.teammoeg.frostedheart.content.plc;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Server-ticked wireless controller. */
public class PlcBlock extends Block implements EntityBlock {
    public PlcBlock(Properties properties) { super(properties); }

    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Plc(pos, state); }

    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : (world, pos, block, entity) -> ((Plc) entity).step();
    }

    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof Plc plc) {
            NetworkHooks.openScreen(server, new SimpleMenuProvider(
                    (id, inventory, owner) -> new PlcMenu(id, inventory, plc), Component.literal("PLC")), pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
