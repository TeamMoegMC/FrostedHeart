package com.teammoeg.frostedresearch.knowledge.experiment;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import com.simibubi.create.content.kinetics.base.KineticBlock;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntityTicker;
import com.teammoeg.frostedresearch.FRContents;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/** Shared block for the passive wind inlet and the powered trial pump. */
public final class PrototypeTuyereBlock extends KineticBlock implements EntityBlock {
    public static final BooleanProperty PUMP = BooleanProperty.create("pump");
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final SmartBlockEntityTicker<PrototypePumpBlockEntity> PUMP_TICKER = new SmartBlockEntityTicker<>();

    public PrototypeTuyereBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PUMP, false).setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PUMP, FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return context.getItemInHand().is(FRContents.Items.PROTOTYPE_PUMP.get())
                ? defaultBlockState().setValue(PUMP, true).setValue(FACING, context.getHorizontalDirection())
                : defaultBlockState();
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.getValue(PUMP) ? state.setValue(FACING, rotation.rotate(state.getValue(FACING))) : state;
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    /** The outlet faces forward. The shaft enters on the left when looking along the outlet. */
    public static Direction shaft(BlockState state) { return state.getValue(FACING).getCounterClockWise(); }

    @Override public Direction.Axis getRotationAxis(BlockState state) { return shaft(state).getAxis(); }

    @Override public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        return state.getValue(PUMP) && face == shaft(state)
                && (!(level instanceof net.minecraft.server.level.ServerLevel server)
                || !com.teammoeg.frostedheart.content.town.ExperimentWorkshop.controlled(server, pos));
    }

    @Override protected boolean areStatesKineticallyEquivalent(BlockState oldState, BlockState newState) {
        return oldState.getValue(PUMP).equals(newState.getValue(PUMP)) && shaft(oldState) == shaft(newState);
    }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.ENTITYBLOCK_ANIMATED; }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return state.getValue(PUMP) ? new PrototypePumpBlockEntity(pos, state) : new PrototypeTuyereBlockEntity(pos, state); }
    @Override @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return state.getValue(PUMP) && type == FRContents.BlockEntityTypes.PROTOTYPE_PUMP.get()
                ? (BlockEntityTicker<T>) PUMP_TICKER : null;
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        super.onRemove(state, level, pos, replacement, moving);
        if (replacement.is(this) && !state.getValue(PUMP).equals(replacement.getValue(PUMP))) {
            if (level.getBlockEntity(pos) instanceof PrototypePumpBlockEntity pump) pump.destroy();
            level.removeBlockEntity(pos);
            level.setBlockEntity(newBlockEntity(pos, replacement));
        }
    }

    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity entity,ItemStack stack) {
        super.setPlacedBy(level,pos,state,entity,stack);
        if(entity instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof PrototypeTuyereBlockEntity prototype) {
            prototype.placed(KnowledgeService.forPlayer(player));
            player.displayClientMessage(Component.translatable(prototype.binding().isPresent() ? "message.frostedresearch.tuyere.bound" : "message.frostedresearch.tuyere.unbound"),true);
        }
    }
    @Override public InteractionResult use(BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) {
        if(hand!=InteractionHand.MAIN_HAND || !player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (state.getValue(PUMP)) {
            if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof PrototypePumpBlockEntity pump)
                pump.interact(server);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if(player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof PrototypeTuyereBlockEntity prototype) {
            var service=KnowledgeService.forPlayer(server);var binding=prototype.cycle(service);
            var title=binding.map(service::targetLabel).orElse(Component.empty());
            player.displayClientMessage(binding.isPresent() ? Component.translatable("message.frostedresearch.tuyere.target",title) : Component.translatable("message.frostedresearch.tuyere.no_targets"),true);
        }return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        return new ItemStack(state.getValue(PUMP) ? FRContents.Items.PROTOTYPE_PUMP.get() : asItem());
    }

    @Override public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        if (state.getValue(PUMP) && builder.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY)
                instanceof PrototypePumpBlockEntity pump && pump.getLevel() instanceof net.minecraft.server.level.ServerLevel server
                && com.teammoeg.frostedheart.content.town.ExperimentWorkshop.controlled(server, pump.getBlockPos())) return List.of();
        return List.of(new ItemStack(state.getValue(PUMP) ? FRContents.Items.PROTOTYPE_PUMP.get() : asItem()));
    }
}
