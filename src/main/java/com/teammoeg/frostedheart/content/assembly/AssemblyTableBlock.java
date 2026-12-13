package com.teammoeg.frostedheart.content.assembly;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.util.FakePlayer;

import javax.annotation.Nullable;

/** One block per target. Only the central clamp owns the work and sends updates. */
public final class AssemblyTableBlock extends Block implements EntityBlock {
    /** A loose table is an ordinary placeable block. Only a complete square gets slots 0..8. */
    public static final int SINGLE = 9;
    public static final IntegerProperty SLOT = IntegerProperty.create("slot", 0, SINGLE);

    public AssemblyTableBlock(Properties properties) {
        super(properties.pushReaction(PushReaction.BLOCK));
        registerDefaultState(defaultBlockState().setValue(SLOT, SINGLE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SLOT);
    }

    /** Row-major world positions shared by placement, clicks, sound and rendering. */
    public static BlockPos offset(int slot) {
        return new BlockPos(slot % 3 - 1, 0, slot / 3 - 1);
    }

    /** Only squares containing the new table can become complete. Never borrow a joined neighbor. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity entity, ItemStack stack) {
        if (level.isClientSide || state.getValue(SLOT) != SINGLE) return;
        for (int candidate = 0; candidate < 9; candidate++) {
            BlockPos center = pos.subtract(offset(candidate));
            if (!complete(level, center)) continue;
            for (int i = 0; i < 9; i++)
                level.setBlockAndUpdate(center.offset(offset(i)), state.setValue(SLOT, i));
            return;
        }
    }

    private boolean complete(Level level, BlockPos center) {
        for (int i = 0; i < 9; i++)
            if (level.getBlockState(center.offset(offset(i))) != defaultBlockState()) return false;
        return true;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(SLOT) == 4 ? new AssemblyTableEntity(pos, state) : null;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.getItemInHand(hand).is(asItem())) return InteractionResult.PASS;
        if (hand != InteractionHand.MAIN_HAND || player instanceof FakePlayer) return InteractionResult.FAIL;
        int slot = state.getValue(SLOT);
        if (slot == SINGLE) {
            if (!level.isClientSide)
                player.displayClientMessage(Component.translatable("assembly.frostedheart.square"), true);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        BlockPos center = pos.subtract(offset(slot));
        if (!level.isClientSide && level.getBlockEntity(center) instanceof AssemblyTableEntity table)
            table.interact(player, slot);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A broken plate drops normally. Release the single shared workpiece and leave the other eight tables. */
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        int slot = state.getValue(SLOT);
        if (slot == 4 && next.is(this) && next.getValue(SLOT) == SINGLE) level.removeBlockEntity(pos);
        if (!level.isClientSide && slot != SINGLE && !next.is(this)) {
            BlockPos center = pos.subtract(offset(slot));
            if (level.getBlockEntity(center) instanceof AssemblyTableEntity table) table.dropWork();
            for (int i = 0; i < 9; i++) {
                if (i == slot) continue;
                BlockPos other = center.offset(offset(i));
                if (level.getBlockState(other) == state.setValue(SLOT, i))
                    level.setBlockAndUpdate(other, defaultBlockState());
            }
        }
        super.onRemove(state, level, pos, next, moving);
    }
}
