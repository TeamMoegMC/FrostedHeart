package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeHooks;
import java.util.*;

public final class TrialKilnBlockEntity extends BlockEntity {
    public static final ResourceLocation EXPERIMENT = new ResourceLocation("frostedresearch:trial_kiln");
    public static final int DURATION = 400;
    private static final int REQUIRED_STICKS = 4;
    private static final int VANILLA_STICK_BURN_TIME = 100;
    private static final String VARIANT_TAG = "variant";
    public enum Start {STARTED, FUEL_ADDED, FUEL_MISSING, CHOOSE_TARGET, UNAVAILABLE}
    private TrialKilnVariant variant = TrialKilnVariant.BALANCED;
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
    public TrialKilnVariant variant() { return variant; }

    /** Set the ratio supplied by the placement item and publish it to watching clients. */
    void setVariant(TrialKilnVariant variant) {
        if (this.variant == variant) return;
        this.variant = variant;
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString(VARIANT_TAG, variant.id());
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
    public Optional<ResearchSampleBinding> binding() { return Optional.ofNullable(binding); }
    private List<ResearchSampleBinding> targets(KnowledgeService service) {
        var targets = new ArrayList<>(service.sampleTargets(EXPERIMENT));
        targets.addAll(service.observationTargets(TrialKilnSamples.experiment(variant.id())));
        return List.copyOf(targets);
    }
    public Optional<ResearchSampleBinding> cycleTarget(KnowledgeService service) {
        var targets = targets(service);
        int current = binding == null ? -1 : targets.indexOf(binding);
        binding = targets.isEmpty() ? null : targets.get((current + 1) % targets.size());
        setChanged(); return binding();
    }
    /** Adds one fuel item and starts the trial as soon as the required burn time is covered. */
    public Start start(KnowledgeService service, ItemStack fuel) {
        if (settled || getBlockState().getValue(TrialKilnBlock.PHASE) != 0 || level == null || level.isClientSide) return Start.UNAVAILABLE;
        int burnTime = fuel.isEmpty() ? 0 : ForgeHooks.getBurnTime(fuel, RecipeType.SMELTING);
        if (burnTime <= 0) return Start.FUEL_MISSING;

        long required = requiredFuelValue();
        long total = Math.min(fuelValue, required) + burnTime;
        boolean ready = total >= required;
        if (ready) {
            var targets = targets(service);
            if (binding == null || !targets.contains(binding)) {
                if (targets.size() > 1) return Start.CHOOSE_TARGET;
                binding = targets.isEmpty() ? null : targets.get(0);
            }
        }
        ItemStack remainder = fuel.split(1).getCraftingRemainingItem();
        if (!remainder.isEmpty()) {
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                worldPosition.getZ() + 0.5, remainder);
        }
        if (!ready) {
            fuelValue = total;
            setChanged();
            return Start.FUEL_ADDED;
        }
        fuelValue = 0;
        remaining = DURATION;
        level.setBlock(worldPosition, getBlockState().setValue(TrialKilnBlock.PHASE, 1), 3); setChanged();
        return Start.STARTED;
    }
    public static void serverTick(Level level, BlockPos pos, BlockState state, TrialKilnBlockEntity kiln) {
        if (level.isClientSide || kiln.settled || state.getValue(TrialKilnBlock.PHASE) != 1) return;
        if (kiln.remaining > 0) kiln.remaining--;
        if (kiln.remaining == 0) level.setBlock(pos, state.setValue(TrialKilnBlock.PHASE, kiln.variant == TrialKilnVariant.BALANCED ? 2 : 3), 3);
        kiln.setChanged();
    }
    /** Shared by collection and removal, marking settlement before a block replacement can reenter it. */
    public ItemStack settle() {
        if (settled) return ItemStack.EMPTY;
        settled = true; setChanged();
        int phase = getBlockState().getValue(TrialKilnBlock.PHASE);
        ItemStack result = phase < 2 ? variant.rawStack()
            : new ItemStack(phase == 2 ? FRContents.Items.FIRED_TRIAL_KILN.get() : FRContents.Items.CRACKED_TRIAL_KILN.get());
        if (phase >= 2) {
            result.getOrCreateTag().putString(TrialKilnSamples.TAG, variant.id());
            if (binding != null) binding.write(result);
        }
        return result;
    }
    public void collect(net.minecraft.world.entity.player.Player player) {
        ItemStack result = settle(); player.getInventory().add(result);
        if (!result.isEmpty()) player.drop(result, false);
        if (level != null) level.removeBlock(worldPosition, false);
    }
    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString(VARIANT_TAG, variant.id());
        if (fuelValue > 0) tag.putLong("fuel_value", fuelValue);
        tag.putInt("remaining", remaining); tag.putBoolean("settled", settled);
        if (binding != null) tag.put("binding", ResearchSampleBinding.CODEC.encodeStart(NbtOps.INSTANCE, binding).result().orElseThrow());
    }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        variant = TrialKilnVariant.fromId(tag.getString(VARIANT_TAG));
        fuelValue = Math.max(0, tag.getLong("fuel_value"));
        remaining = Math.max(0, Math.min(DURATION, tag.getInt("remaining"))); settled = tag.getBoolean("settled");
        binding = tag.contains("binding") ? ResearchSampleBinding.CODEC.parse(NbtOps.INSTANCE, tag.get("binding")).result().orElse(null) : null;
    }
}
