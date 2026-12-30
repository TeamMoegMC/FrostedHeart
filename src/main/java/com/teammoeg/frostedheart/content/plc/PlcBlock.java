package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.chorda.block.CBlock;
import com.teammoeg.chorda.block.CEntityBlock;
import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import java.util.List;

/** Server-ticked wireless controller. */
public class PlcBlock extends CBlock implements CEntityBlock<Plc> {
    public PlcBlock(Properties properties) { super(properties); }

    @Override
    public java.util.function.Supplier<BlockEntityType<Plc>> getBlock() {
        return FHBlockEntityTypes.PLC;
    }

    /** Keep the loot table's normal drops. Only the PLC item carries its flash to the next placement. */
    @Override public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Plc plc)
            for (ItemStack drop : drops)
                if (drop.is(asItem())) plc.saveFlashTo(drop);
        return drops;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof Plc plc) {
            NetworkHooks.openScreen(server, new SimpleMenuProvider(
                    (id, inventory, owner) -> new PlcMenu(id, inventory, plc), getName()), pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
