package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.experiment.TrialKilnBlock.Phase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeHooks;
import java.util.*;

/** Keeps the fuel, loaded firing time and research owner of a placed trial kiln. */
public final class TrialKilnBlockEntity extends BlockEntity {
    public static final ResourceLocation EXPERIMENT = new ResourceLocation("frostedresearch:trial_kiln");
    public static final int DURATION = 400;
    private static final int REQUIRED_STICKS = 4;
    private static final int VANILLA_STICK_BURN_TIME = 100;
    public enum Start {STARTED, FUEL_ADDED, FUEL_MISSING, CHOOSE_TARGET, UNAVAILABLE}
    private long fuelValue;
    private int remaining;
    private boolean settled;
    private ResearchSampleBinding binding;
    public TrialKilnBlockEntity(BlockPos pos, BlockState state) { super(FRContents.BlockEntityTypes.TRIAL_KILN.get(), pos, state); }
    public int remaining() { return remaining; }
    public long fuelValue() { return fuelValue; }

    /** Required furnace burn time in game ticks, measured against four sticks. */
    static long requiredFuelValue() {
        int stickBurnTime = ForgeHooks.getBurnTime(new ItemStack(Items.STICK), RecipeType.SMELTING);
        return (long) REQUIRED_STICKS * (stickBurnTime > 0 ? stickBurnTime : VANILLA_STICK_BURN_TIME);
    }
    public TrialKilnVariant variant() { return getBlockState().getValue(TrialKilnBlock.VARIANT); }

    public Optional<ResearchSampleBinding> binding() { return Optional.ofNullable(binding); }
    private List<ResearchSampleBinding> targets(KnowledgeService service) {
        var targets = new ArrayList<>(service.sampleTargets(EXPERIMENT));
        targets.addAll(service.observationTargets(TrialKilnSamples.experiment(variant().id())));
        return List.copyOf(targets);
    }
    public Optional<ResearchSampleBinding> cycleTarget(KnowledgeService service) {
        var targets = targets(service);
        int current = binding == null ? -1 : targets.indexOf(binding);
        binding = targets.isEmpty() ? null : targets.get((current + 1) % targets.size());
        setChanged(); return binding();
    }
    /** Takes only enough whole fuel items to light the kiln. Short stacks contribute towards the next click. */
    public Start start(KnowledgeService service, ItemStack fuel) {
        if (settled || level == null || level.isClientSide || getBlockState().getValue(TrialKilnBlock.PHASE) != Phase.RAW)
            return Start.UNAVAILABLE;
        int burnTime = fuel.isEmpty() ? 0 : ForgeHooks.getBurnTime(fuel, RecipeType.SMELTING);
        if (burnTime <= 0) return Start.FUEL_MISSING;

        long required = requiredFuelValue();
        long missing = Math.max(0, required - fuelValue);
        int count = (int) Math.min(fuel.getCount(), (missing + burnTime - 1) / burnTime);
        long total = Math.min(fuelValue, required) + (long) count * burnTime;
        boolean ready = total >= required;
        if (ready) {
            var targets = targets(service);
            if (binding == null || !targets.contains(binding)) {
                if (targets.size() > 1) return Start.CHOOSE_TARGET;
                binding = targets.isEmpty() ? null : targets.get(0);
            }
        }
        // Resolve the remaining container per item, including stackable modded fuels.
        for (int i = 0; i < count; i++) {
            ItemStack remainder = fuel.split(1).getCraftingRemainingItem();
            if (!remainder.isEmpty()) {
                Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                    worldPosition.getZ() + 0.5, remainder);
            }
        }
        if (!ready) {
            fuelValue = total;
            setChanged();
            return Start.FUEL_ADDED;
        }
        fuelValue = 0;
        remaining = DURATION;
        level.setBlock(worldPosition, getBlockState().setValue(TrialKilnBlock.PHASE, Phase.BURNING), Block.UPDATE_ALL);
        level.playSound(null, worldPosition, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.5f, 1.2f);
        setChanged();
        return Start.STARTED;
    }

    /** Change the model only at the midpoint and at completion. Cooling also stops the ticker. */
    public static void serverTick(Level level, BlockPos pos, BlockState state, TrialKilnBlockEntity kiln) {
        if (!(level instanceof ServerLevel server) || kiln.settled || !state.getValue(TrialKilnBlock.PHASE).firing()) return;
        if (kiln.remaining > 0) kiln.remaining--;
        if (kiln.remaining == DURATION / 2 || kiln.remaining == 0) {
            boolean done = kiln.remaining == 0;
            server.setBlock(pos, state.setValue(TrialKilnBlock.PHASE, done ? Phase.FINISHED : Phase.HOT), Block.UPDATE_ALL);
            showFiringChange(server, pos, kiln.variant(), done);
        }
        kiln.setChanged();
    }

    private static void showFiringChange(ServerLevel level, BlockPos pos, TrialKilnVariant ratio, boolean done) {
        var sound = switch (ratio) {
            case CLAY_RICH -> SoundEvents.DECORATED_POT_BREAK;
            case SAND_RICH -> SoundEvents.SAND_BREAK;
            case BALANCED -> done ? SoundEvents.DECORATED_POT_PLACE : SoundEvents.FIRE_AMBIENT;
        };
        level.playSound(null, pos, sound, SoundSource.BLOCKS, done ? 0.8f : 0.45f, done ? 0.9f : 1.2f);
        if (ratio == TrialKilnVariant.BALANCED) {
            level.sendParticles(done ? ParticleTypes.SMOKE : ParticleTypes.FLAME,
                pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5, 7, 0.12, 0.05, 0.12, 0.02);
        } else {
            var debris = ratio == TrialKilnVariant.CLAY_RICH ? Blocks.TERRACOTTA : Blocks.SAND;
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, debris.defaultBlockState()),
                pos.getX() + 0.5, pos.getY() + 0.65, pos.getZ() + 0.5, done ? 18 : 8, 0.28, 0.1, 0.28, 0.045);
        }
    }

    /** Read the fired material without collecting it. Only settlement writes the binding onto an item. */
    public ItemStack firedSample() {
        if (settled || getBlockState().getValue(TrialKilnBlock.PHASE) != Phase.FINISHED) return ItemStack.EMPTY;
        ItemStack result = new ItemStack(variant() == TrialKilnVariant.BALANCED
            ? FRContents.Items.FIRED_TRIAL_KILN.get() : FRContents.Items.CRACKED_TRIAL_KILN.get());
        result.getOrCreateTag().putString(TrialKilnSamples.TAG, variant().id());
        return result;
    }

    /** Shared by collection and removal, marking settlement before a block replacement can reenter it. */
    public ItemStack settle() {
        if (settled) return ItemStack.EMPTY;
        ItemStack result = firedSample();
        settled = true;
        setChanged();
        if (result.isEmpty()) return variant().rawStack();
        if (binding != null) binding.write(result);
        return result;
    }

    public void collect(net.minecraft.world.entity.player.Player player) {
        ItemStack result = settle(); player.getInventory().add(result);
        if (!result.isEmpty()) player.drop(result, false);
        if (level != null) level.removeBlock(worldPosition, false);
    }
    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (fuelValue > 0) tag.putLong("fuel_value", fuelValue);
        tag.putInt("remaining", remaining); tag.putBoolean("settled", settled);
        if (binding != null) tag.put("binding", ResearchSampleBinding.CODEC.encodeStart(NbtOps.INSTANCE, binding).result().orElseThrow());
    }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        fuelValue = Math.max(0, tag.getLong("fuel_value"));
        remaining = Math.max(0, Math.min(DURATION, tag.getInt("remaining"))); settled = tag.getBoolean("settled");
        binding = tag.contains("binding") ? ResearchSampleBinding.CODEC.parse(NbtOps.INSTANCE, tag.get("binding")).result().orElse(null) : null;
    }
}
