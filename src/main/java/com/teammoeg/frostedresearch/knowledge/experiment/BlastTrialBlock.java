package com.teammoeg.frostedresearch.knowledge.experiment;

import blusunrize.immersiveengineering.api.crafting.BlastFurnaceFuel;
import blusunrize.immersiveengineering.api.crafting.BlastFurnaceRecipe;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.data.TeamKnowledgeData;
import com.teammoeg.frostedresearch.knowledge.KnowledgeAvailability;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
    private static final int FUEL_MULTIPLIER = 2;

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

        var service = KnowledgeService.forPlayer(server);
        var targets = service.observationTargets(TRIAL);
        if (targets.isEmpty()) return message(server, "project");
        if (charge.running) return message(server, "burning");

        boolean materialUsable = refractory
            ? service.isActive(BRICK)
            : !service.isActive(IDEA) && !service.isActive(BRICK);
        if (!materialUsable) return message(server, "material");

        var stack = player.getItemInHand(hand);
        if (charge.run == null) {
            if (!stack.is(Items.IRON_INGOT)) return message(server, "iron");
            var recipe = BlastFurnaceRecipe.findRecipe(level, stack, null);
            if (recipe == null) return message(server, "recipe");
            charge.run = targets.get(0).run();
            charge.team = service.teamId();
            charge.task = targets.get(0).requirement();
            charge.time = recipe.time;
            charge.product = recipe.output.get().copy();
            charge.slag = recipe.slag.get().copy();
            stack.shrink(1);
            charge.setChanged();
            return message(server, "fuel");
        }

        if (!service.teamId().equals(charge.team) || targets.stream().noneMatch(t -> t.run().equals(charge.run)))
            return message(server, "project");
        int burn = BlastFurnaceFuel.getBlastFuelTime(level, stack);
        if (burn <= 0) return message(server, "fuel");
        int needed = (charge.time * FUEL_MULTIPLIER + burn - 1) / burn;
        if (stack.getCount() < needed) return message(server, "fuel_short", needed);

        charge.running = true;
        stack.shrink(needed);
        level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.LIT, true));
        level.scheduleTick(pos, this, refractory ? charge.time * 3 / 2 : charge.time / 2);
        charge.setChanged();
        return message(server, "burning");
    }

    private static InteractionResult message(ServerPlayer player, String key, Object... arguments) {
        player.displayClientMessage(
            Component.translatable("message.frostedresearch.blast_trial." + key, arguments), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof Charge charge) || !charge.running) return;
        if (refractory) {
            var team = CTeamDataManager.INSTANCE.get(charge.team);
            if (team != null)
                KnowledgeService.forTeam(team, level.getGameTime())
                    .recordObservationTask(charge.run, charge.task);
            popResource(level, pos.above(), charge.product);
            popResource(level, pos.above(), charge.slag);
        } else {
            popResource(level, pos.above(), new ItemStack(Items.IRON_INGOT));
        }
        charge.run = null;
        charge.running = false;
        level.setBlockAndUpdate(pos, (refractory ? FRContents.Blocks.SPENT_BLAST_TRIAL
            : FRContents.Blocks.CRACKED_BLAST_TRIAL).get().defaultBlockState());
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!replacement.is(this) && level.getBlockEntity(pos) instanceof Charge charge && charge.run != null)
            popResource(level, pos, new ItemStack(Items.IRON_INGOT));
        super.onRemove(state, level, pos, replacement, moving);
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder loot) {
        return List.of(new ItemStack(this));
    }

    /** Persists the charge and recipe snapshot while its scheduled firing is pending. */
    public static final class Charge extends BlockEntity {
        private UUID run;
        private UUID team;
        private String task;
        private int time;
        private boolean running;
        private ItemStack product = ItemStack.EMPTY;
        private ItemStack slag = ItemStack.EMPTY;

        public Charge(BlockPos pos, BlockState state) {
            super(FRContents.BlockEntityTypes.BLAST_TRIAL.get(), pos, state);
        }

        @Override
        protected void saveAdditional(CompoundTag tag) {
            super.saveAdditional(tag);
            if (run == null) return;
            tag.putUUID("run", run);
            tag.putUUID("team", team);
            tag.putString("task", task);
            tag.putInt("time", time);
            tag.putBoolean("running", running);
            tag.put("product", product.save(new CompoundTag()));
            tag.put("slag", slag.save(new CompoundTag()));
        }

        @Override
        public void load(CompoundTag tag) {
            super.load(tag);
            if (!tag.hasUUID("run")) return;
            run = tag.getUUID("run");
            team = tag.getUUID("team");
            task = tag.getString("task");
            time = tag.getInt("time");
            running = tag.getBoolean("running");
            product = ItemStack.of(tag.getCompound("product"));
            slag = ItemStack.of(tag.getCompound("slag"));
        }
    }
}
