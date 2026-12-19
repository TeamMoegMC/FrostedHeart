package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.item.TrialKilnItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import java.util.*;

/** A single world block for the three mixtures, with baked models for each visible change. */
public final class TrialKilnBlock extends BaseEntityBlock {
    public static final EnumProperty<TrialKilnVariant> VARIANT = EnumProperty.create("variant", TrialKilnVariant.class);
    public static final EnumProperty<Phase> PHASE = EnumProperty.create("phase", Phase.class);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 12, 16);

    /** The second half of the firing shows heat damage before the fire goes out. */
    public enum Phase implements StringRepresentable {
        RAW(0), BURNING(7), HOT(10), FINISHED(0);

        private final int light;
        Phase(int light) { this.light = light; }
        public int light() { return light; }
        public boolean firing() { return this == BURNING || this == HOT; }
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    public TrialKilnBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(VARIANT, TrialKilnVariant.BALANCED).setValue(PHASE, Phase.RAW));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return context.getItemInHand().getItem() instanceof TrialKilnItem item
            ? defaultBlockState().setValue(VARIANT, item.variant()) : defaultBlockState();
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        return state.getValue(VARIANT).rawStack();
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(VARIANT, PHASE); }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new TrialKilnBlockEntity(pos, state); }

    /** Ambient effects stay client-side. Only ignition, the hot stage and cooling require a block update. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        Phase phase = state.getValue(PHASE);
        if (!phase.firing()) return;
        double x = pos.getX() + 0.5, y = pos.getY() + 0.76, z = pos.getZ() + 0.5;
        level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0.035, 0);
        if (random.nextInt(3) == 0)
            level.addParticle(ParticleTypes.LAVA, x, y, z, 0, 0, 0);
        if (random.nextInt(8) == 0)
            level.playLocalSound(x, y, z, SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.45f, 1, false);
        if (phase == Phase.HOT && state.getValue(VARIANT) == TrialKilnVariant.SAND_RICH) {
            var grain = new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.SAND.defaultBlockState());
            level.addParticle(grain, x + random.nextDouble() * 0.6 - 0.3, y - 0.1, z - 0.46, 0, 0, 0);
        }
    }

    /** The chunk registers a server ticker only while the kiln is firing. */
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || !state.getValue(PHASE).firing()) return null;
        return createTickerHelper(type, FRContents.BlockEntityTypes.TRIAL_KILN.get(), TrialKilnBlockEntity::serverTick);
    }
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!level.isClientSide && player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof TrialKilnBlockEntity kiln) {
            Phase phase = state.getValue(PHASE);
            ItemStack held = player.getItemInHand(hand);
            if (phase == Phase.FINISHED) {
                player.displayClientMessage(Component.translatable(kiln.variant().outcomeKey()), true);
                if (held.isEmpty()) kiln.collect(player);
            } else if (phase.firing()) {
                player.displayClientMessage(Component.translatable("message.frostedresearch.trial_kiln.running", (kiln.remaining() + 19) / 20), true);
            } else {
                var service = KnowledgeService.forPlayer(server);
                if (held.isEmpty()) {
                    var selected = kiln.cycleTarget(service);
                    Component title = selected.map(service::targetLabel).orElse(Component.empty());
                    player.displayClientMessage(selected.isPresent() ? Component.translatable("message.frostedresearch.trial_kiln.target", title)
                        : Component.translatable("message.frostedresearch.trial_kiln.unbound"), true);
                } else {
                    var start = kiln.start(service, held);
                    String message = "message.frostedresearch.trial_kiln." + start.name().toLowerCase(Locale.ROOT);
                    Component feedback = start == TrialKilnBlockEntity.Start.FUEL_ADDED
                        ? Component.translatable(message, kiln.fuelValue(), TrialKilnBlockEntity.requiredFuelValue())
                        : Component.translatable(message);
                    player.displayClientMessage(feedback, true);
                    if (start == TrialKilnBlockEntity.Start.STARTED && kiln.binding().isEmpty()) player.sendSystemMessage(Component.translatable("message.frostedresearch.trial_kiln.unbound"));
                }
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) { return List.of(); }
    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (state.getBlock() != next.getBlock() && !level.isClientSide && level.getBlockEntity(pos) instanceof TrialKilnBlockEntity kiln) {
            ItemStack result = kiln.settle(); if (!result.isEmpty()) popResource(level, pos, result);
        }
        super.onRemove(state, level, pos, next, moving);
    }
}
