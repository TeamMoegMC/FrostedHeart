package com.teammoeg.frostedresearch.knowledge.experiment;

import blusunrize.immersiveengineering.api.crafting.BlastFurnaceFuel;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.data.TeamKnowledgeData;
import com.teammoeg.frostedresearch.knowledge.KnowledgeAvailability;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;
import java.util.UUID;

/**
 * A one-shot single-block blast-furnace prototype.
 *
 * <p>The sandy shell cracks during its first charge. The refractory shell finishes one formal blast-furnace
 * recipe, credits the current-run firing task, and remains as a recoverable spent shell. Neither prototype can
 * continue production after that charge.</p>
 */
public final class BlastTrialBlock extends Block implements EntityBlock {
    public static final ResourceLocation TRIAL = new ResourceLocation("frostedresearch:blast_trial");
    private static final KnowledgeKey BRICK = KnowledgeKey.result(
        new ResourceLocation("the_winter_rescue:controlled_refractory_production"));
    private static final KnowledgeKey IDEA = KnowledgeKey.idea(
        new ResourceLocation("the_winter_rescue:refractory_firing"));
    private static final ResourceLocation SAND_RECIPE = new ResourceLocation(
        "the_winter_rescue:research/sandy_blast_trial");
    private static final ResourceLocation BRICK_RECIPE = new ResourceLocation(
        "the_winter_rescue:research/refractory_blast_trial");
    private static final int FUEL_TICKS = 1200;
    private static final int SANDY_TICKS = 300;
    private static final int REFRACTORY_TICKS = 900;
    private static final ResourceLocation SLAG = new ResourceLocation("immersiveengineering", "slag");

    private final boolean refractory;

    public BlastTrialBlock(Properties properties, boolean refractory) {
        super(properties);
        this.refractory = refractory;
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
    }

    /**
     * Selects the prototype available from the current team knowledge.
     *
     * <p>This is evaluated when recipe access is read, not frozen into the design-stage visit, so a team that
     * finishes refractory firing after drawing the furnace can return and use the upgraded prototype.</p>
     */
    public static boolean recipeAvailable(ResourceLocation recipe, TeamKnowledgeData knowledge) {
        if (BRICK_RECIPE.equals(recipe)) return active(knowledge, BRICK);
        if (SAND_RECIPE.equals(recipe)) return !active(knowledge, IDEA) && !active(knowledge, BRICK);
        return true;
    }

    /** The same material gate applies to crafting and to planning a table experiment. */
    public static Block prototype(java.util.function.Predicate<KnowledgeKey> active) {
        if (active.test(BRICK)) return FRContents.Blocks.REFRACTORY_BLAST_TRIAL.get();
        if (active.test(IDEA)) return null;
        return FRContents.Blocks.SANDY_BLAST_TRIAL.get();
    }

    /** Returns the research result to display when the team is between prototype materials. */
    public static ResourceLocation waitingForResearch() {
        return new ResourceLocation(BRICK.id());
    }

    boolean refractory() { return refractory; }

    /** Game ticks to burn through a single charge. */
    public int duration() { return refractory ? REFRACTORY_TICKS : SANDY_TICKS; }

    static int fuelCount(Level level, ItemStack fuel) {
        int burn = BlastFurnaceFuel.getBlastFuelTime(level, fuel);
        return burn <= 0 ? 0 : 1 + (FUEL_TICKS - 1) / burn;
    }

    Block resultBlock() {
        return (refractory ? FRContents.Blocks.SPENT_BLAST_TRIAL : FRContents.Blocks.CRACKED_BLAST_TRIAL).get();
    }

    List<ItemStack> products(ItemStack input) {
        if (!refractory) return List.of(input);
        return List.of(new ItemStack(FHItems.CAST_IRON_INGOT.get()),
            new ItemStack(net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(SLAG)));
    }

    /** Replaces the shell once and leaves the actual products at the experiment site. */
    boolean deliver(ServerLevel level, BlockPos pos, List<ItemStack> products) {
        if (!level.setBlockAndUpdate(pos, resultBlock().defaultBlockState())) return false;
        for (var product : products) popResource(level, pos.above(), product);
        return true;
    }

    private static boolean active(TeamKnowledgeData knowledge, KnowledgeKey key) {
        var entry = knowledge.archive().entries().get(key);
        return entry != null && KnowledgeAvailability.available(entry.element());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.LIT);
    }

    /** Grants the refractory firing idea for examining or submitting a cracked shell. */
    public static boolean discoverBrick(ServerPlayer player) {
        var service = KnowledgeService.forPlayer(player);
        if (service.isActive(IDEA) || service.isActive(BRICK)) return false;
        return service.produce(KnowledgeElement.idea(new ResourceLocation(IDEA.id())),
            AcquisitionSource.of("cracked_blast_trial", player)).succeeded();
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Charge(pos, state);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos) instanceof Charge charge)) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer server)) return InteractionResult.SUCCESS;

        if (charge.session != null) return ExperimentRunClock.useBlastTrial(server, pos, charge);
        var service = KnowledgeService.forPlayer(server);
        var targets = service.observationTargets(TRIAL);
        if (targets.isEmpty()) return message(server, "project");
        if (charge.running) return message(server, "burning");

        if (prototype(service::isActive) != this) return message(server, "material");

        var stack = player.getItemInHand(hand);
        if (charge.run == null) {
            if (!stack.is(Items.IRON_INGOT)) return message(server, "iron");
            charge.run = targets.get(0).run();
            charge.team = service.teamId();
            charge.task = targets.get(0).requirement();
            charge.input = stack.copyWithCount(1);
            stack.shrink(1);
            charge.setChanged();
            return message(server, "fuel");
        }

        if (!service.teamId().equals(charge.team) || targets.stream().noneMatch(t -> t.run().equals(charge.run)))
            return message(server, "project");
        int needed = fuelCount(level, stack);
        if (needed == 0) return message(server, "fuel");
        if (stack.getCount() < needed) return message(server, "fuel_short", needed);

        charge.running = true;
        stack.shrink(needed);
        level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.LIT, true));
        level.scheduleTick(pos, this, duration());
        charge.setChanged();
        return message(server, "burning");
    }

    static InteractionResult message(ServerPlayer player, String key, Object... arguments) {
        player.displayClientMessage(
            Component.translatable("message.frostedresearch.blast_trial." + key, arguments), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof Charge charge) || !charge.running || charge.session != null) return;
        UUID run = charge.run;
        charge.run = null;
        charge.running = false;
        if (!deliver(level, pos, products(charge.input))) return;
        if (refractory) {
            var team = CTeamDataManager.INSTANCE.get(charge.team);
            if (team != null)
                KnowledgeService.forTeam(team, level.getGameTime())
                    .recordObservationTask(run, charge.task);
        }
    }

    /** The mouth of the furnace shows on one side only. Smoke and sparks at the top tell from anywhere that it burns. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(BlockStateProperties.LIT)) return;
        double x = pos.getX() + .5, y = pos.getY() + 1.05, z = pos.getZ() + .5;
        if (random.nextInt(8) == 0)
            level.playLocalSound(x, y, z, SoundEvents.BLASTFURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 1, 1, false);
        level.addParticle(ParticleTypes.LARGE_SMOKE, x + random.nextDouble() * .4 - .2, y, z + random.nextDouble() * .4 - .2, 0, .05, 0);
        level.addParticle(ParticleTypes.FLAME, x + random.nextDouble() * .4 - .2, y, z + random.nextDouble() * .4 - .2, 0, .02, 0);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!replacement.is(this) && level.getBlockEntity(pos) instanceof Charge charge && charge.run != null)
            popResource(level, pos, charge.input);
        super.onRemove(state, level, pos, replacement, moving);
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder loot) {
        return List.of(new ItemStack(this));
    }

    /** Saves a standalone charge or the table batch that currently owns this shell. */
    public static final class Charge extends BlockEntity {
        private UUID run;
        private UUID team;
        private String task;
        private boolean running;
        private ItemStack input = ItemStack.EMPTY;
        UUID session;
        BlockPos table;

        boolean reserve(UUID owner, BlockPos table, UUID session) {
            if (this.session != null) return this.session.equals(session);
            if (run != null) return false;
            this.team = owner;
            this.table = table;
            this.session = session;
            setChanged();
            return true;
        }

        UUID owner() { return team; }

        void release(UUID session) {
            if (!session.equals(this.session)) return;
            this.session = null;
            table = null;
            team = null;
            setChanged();
        }

        public Charge(BlockPos pos, BlockState state) {
            super(FRContents.BlockEntityTypes.BLAST_TRIAL.get(), pos, state);
        }

        @Override
        protected void saveAdditional(CompoundTag tag) {
            super.saveAdditional(tag);
            if (session != null) {
                tag.putUUID("session", session);
                tag.putLong("table", table.asLong());
                tag.putUUID("team", team);
                return;
            }
            if (run == null) return;
            tag.putUUID("run", run);
            tag.putUUID("team", team);
            tag.putString("task", task);
            tag.putBoolean("running", running);
            tag.put("input", input.save(new CompoundTag()));
        }

        @Override
        public void load(CompoundTag tag) {
            super.load(tag);
            if (tag.hasUUID("session")) {
                session = tag.getUUID("session");
                table = BlockPos.of(tag.getLong("table"));
                team = tag.getUUID("team");
                return;
            }
            if (!tag.hasUUID("run")) return;
            run = tag.getUUID("run");
            team = tag.getUUID("team");
            task = tag.getString("task");
            running = tag.getBoolean("running");
            input = tag.contains("input") ? ItemStack.of(tag.getCompound("input")) : new ItemStack(Items.IRON_INGOT);
        }
    }
}
