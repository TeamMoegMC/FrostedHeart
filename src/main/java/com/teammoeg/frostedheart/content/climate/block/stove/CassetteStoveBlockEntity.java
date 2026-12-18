/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.climate.block.stove;

import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.MinecraftPhysicalSourceProfile;
import com.teammoeg.frostedresearch.ResearchHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.Arrays;

/** A real canister and four independent campfire servings; never computes fuel from elapsed wall time. */
public final class CassetteStoveBlockEntity extends BlockEntity {
    public static final int FOOD_SLOTS = 4;
    /** Full new canister capacity in loaded, paid server ticks; the spent shell is retained. */
    public static final int FULL_CANISTER_TICKS = 2_400;
    static final MinecraftPhysicalSourceProfile HEAT_PROFILE = MinecraftPhysicalSourceProfile.CASSETTE_STOVE;
    /** Upward air heating in watts during a paid game tick, independent of the number of servings. */
    public static final double ROOM_OUTPUT_W = HEAT_PROFILE.ratedPowerW();

    private final NonNullList<ItemStack> food = NonNullList.withSize(FOOD_SLOTS, ItemStack.EMPTY);
    private final ResourceLocation[] recipeIds = new ResourceLocation[FOOD_SLOTS];
    private final int[] progress = new int[FOOD_SLOTS];
    private final int[] duration = new int[FOOD_SLOTS];
    private final AABB renderBounds;
    private ItemStack canister = ItemStack.EMPTY;

    public CassetteStoveBlockEntity(BlockPos pos, BlockState state) {
        super(FHBlockEntityTypes.CASSETTE_STOVE.get(), pos, state);
        renderBounds = new AABB(pos);
    }

    /** Current serving in a model quadrant (0..3). Read-only view for the renderer; do not mutate. */
    public ItemStack getFood(int slot) {
        return food.get(slot);
    }

    /** Server-owned progress in paid cooking ticks. Taking raw food does not transfer that progress. */
    public int getCookingProgress(int slot) {
        return progress[slot];
    }

    /** Remaining paid ticks on the actual installed stack; no separate fuel reserve exists. */
    public int getRemainingFuelTicks() {
        if (!canister.is(FHItems.ALKANE_CANISTER.get())) return 0;
        return Math.max(0, canister.getMaxDamage() - Math.max(0, canister.getDamageValue()));
    }

    void toggle(ServerLevel server, Player player) {
        boolean lit = getBlockState().getValue(CassetteStoveBlock.LIT);
        if (!lit && getRemainingFuelTicks() == 0) {
            hint(player, "no_fuel");
            server.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.24F, 0.58F);
            return;
        }
        setLit(server, !lit);
        if (lit) MinecraftThermalInput.onStoveOutput(server, worldPosition, HEAT_PROFILE, 0.0D);
        server.playSound(null, worldPosition, lit ? SoundEvents.LEVER_CLICK : SoundEvents.FLINTANDSTEEL_USE,
                SoundSource.BLOCKS, 0.42F, lit ? 0.76F : 1.18F);
    }

    private void setLit(ServerLevel server, boolean lit) {
        server.setBlockAndUpdate(worldPosition, getBlockState().setValue(CassetteStoveBlock.LIT, lit));
    }

    void useBay(ServerLevel server, Player player, ItemStack held) {
        if (getBlockState().getValue(CassetteStoveBlock.LIT)) {
            hint(player, "turn_off");
            return;
        }
        if (held.isEmpty()) {
            if (canister.isEmpty()) return;
            player.setItemInHand(InteractionHand.MAIN_HAND, canister);
            canister = ItemStack.EMPTY;
        } else {
            if (!canister.isEmpty()) {
                hint(player, "bay_full");
                return;
            }
            // Fuel is a physical exchange even in creative: removing a can returns that same stack.
            canister = held.split(1);
        }
        setChanged();
        server.playSound(null, worldPosition, SoundEvents.ARMOR_EQUIP_IRON, SoundSource.BLOCKS, 0.45F, 1.28F);
    }

    private static void hint(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.frostedheart.cassette_stove." + key), true);
    }

    /** Only insertion scans campfire recipes. The FH player research gate runs before taking the serving. */
    boolean tryPlaceFood(Level level, Player player, ItemStack held) {
        int slot = 0;
        while (slot < FOOD_SLOTS && !food.get(slot).isEmpty()) slot++;
        if (slot == FOOD_SLOTS) return false;
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CAMPFIRE_COOKING,
                new SimpleContainer(held.copyWithCount(1)), level).orElse(null);
        if (recipe == null || !ResearchHooks.canUseRecipe(player, recipe)) return false;
        if (level instanceof ServerLevel server) {
            food.set(slot, player.getAbilities().instabuild ? held.copyWithCount(1) : held.split(1));
            recipeIds[slot] = recipe.getId();
            duration[slot] = Math.max(1, recipe.getCookingTime());
            progress[slot] = 0;
            visibleChanged(server);
            player.awardStat(Stats.INTERACT_WITH_CAMPFIRE);
            server.playSound(null, worldPosition, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.38F, 1.05F);
        }
        return true;
    }

    /** Serve the first finished portion without requiring the player to aim at a slot. */
    void takeReadyFood(ServerLevel server, Player player) {
        for (int slot = 0; slot < FOOD_SLOTS; slot++) {
            if (recipeIds[slot] == null && duration[slot] > 0 && progress[slot] >= duration[slot]
                    && !food.get(slot).isEmpty()) {
                takeFood(server, player, slot);
                return;
            }
        }
    }

    void takeFood(ServerLevel server, Player player, int slot) {
        ItemStack serving = food.get(slot);
        if (serving.isEmpty()) return;
        player.setItemInHand(InteractionHand.MAIN_HAND, serving.split(1));
        if (serving.isEmpty()) {
            food.set(slot, ItemStack.EMPTY);
            recipeIds[slot] = null;
            duration[slot] = progress[slot] = 0;
        }
        visibleChanged(server);
        server.playSound(null, worldPosition, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.36F, 1.12F);
    }

    /** One paid tick cooks all occupied raw slots and prepays exactly one room-output interval. */
    public static void serverTick(Level level, BlockPos pos, BlockState state, CassetteStoveBlockEntity stove) {
        if (!(level instanceof ServerLevel server) || !state.getValue(CassetteStoveBlock.LIT)) return;
        int remaining = stove.getRemainingFuelTicks();
        if (remaining == 0) {
            stove.setLit(server, false);
            MinecraftThermalInput.onStoveOutput(server, pos, HEAT_PROFILE, 0.0D);
            return;
        }
        if (!MinecraftThermalInput.onStoveOutput(server, pos, HEAT_PROFILE, ROOM_OUTPUT_W)) return;
        // Don't use hurtAndBreak: a spent, named or otherwise customized shell must remain removable.
        stove.canister.setDamageValue(stove.canister.getMaxDamage() - remaining + 1);
        boolean changed = false;
        for (int slot = 0; slot < FOOD_SLOTS; slot++) {
            if (stove.recipeIds[slot] == null) continue;
            if (stove.progress[slot] < stove.duration[slot]) ++stove.progress[slot];
            if (stove.progress[slot] >= stove.duration[slot]) changed |= stove.finishIfDue(server, slot);
        }
        if (changed) stove.visibleChanged(server);
        else server.blockEntityChanged(pos); // exact persistence, no comparator notifications or per-tick BE packets
        if (remaining == 1) {
            // This last unit already paid for [now, now+1). Let the thermal bridge expire it next tick.
            stove.setLit(server, false);
            server.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.32F, 0.74F);
        }
    }

    /**
     * Re-resolve only the approved identity at the completion boundary, so a data reload cannot
     * yield a stale output or substitute a different research-gated recipe. Never preview a random
     * result: assemble once on an isolated input, then replace atomically. Removed/nonmatching/
     * disabled recipes leave the original item available to pick up, with no per-tick retry loop.
     */
    private boolean finishIfDue(ServerLevel server, int slot) {
        var current = server.getRecipeManager().byKey(recipeIds[slot]).orElse(null);
        if (current instanceof CampfireCookingRecipe recipe && recipe.getType() == RecipeType.CAMPFIRE_COOKING) {
            SimpleContainer input = new SimpleContainer(food.get(slot).copy());
            if (recipe.matches(input, server)) {
                duration[slot] = Math.max(1, recipe.getCookingTime());
                if (progress[slot] < duration[slot]) return false;
                ItemStack result = recipe.assemble(input, server.registryAccess());
                if (!result.isEmpty() && result.isItemEnabled(server.enabledFeatures())) {
                    food.set(slot, result.copy());
                    recipeIds[slot] = null;
                    return true;
                }
            }
        }
        recipeIds[slot] = null;
        progress[slot] = 0; // Cancelled raw food can still be retrieved deliberately, but is not a finished serving.
        return false;
    }

    private void visibleChanged(ServerLevel server) {
        setChanged();
        server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Breaking the stove releases ordinary items; partial cooking never travels with its raw item. */
    void dropContents(ServerLevel server) {
        Containers.dropContents(server, worldPosition, food);
        food.clear();
        if (!canister.isEmpty()) {
            ItemStack remaining = canister;
            canister = ItemStack.EMPTY;
            Containers.dropItemStack(server, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), remaining);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        ContainerHelper.saveAllItems(tag, food);
        if (!canister.isEmpty()) tag.put("Canister", canister.save(new CompoundTag()));
        ListTag jobs = new ListTag();
        for (int i = 0; i < FOOD_SLOTS; i++) {
            if (food.get(i).isEmpty()) continue;
            CompoundTag job = new CompoundTag();
            job.putByte("Slot", (byte)i);
            if (recipeIds[i] != null) job.putString("Recipe", recipeIds[i].toString());
            job.putInt("Progress", progress[i]);
            job.putInt("Duration", duration[i]);
            jobs.add(job);
        }
        tag.put("Cooking", jobs);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        food.clear();
        ContainerHelper.loadAllItems(tag, food);
        canister = ItemStack.of(tag.getCompound("Canister"));
        Arrays.fill(recipeIds, null);
        Arrays.fill(progress, 0);
        Arrays.fill(duration, 0);
        ListTag jobs = tag.getList("Cooking", Tag.TAG_COMPOUND);
        for (int i = 0; i < jobs.size(); i++) {
            CompoundTag job = jobs.getCompound(i);
            int slot = job.getByte("Slot");
            if (slot < 0 || slot >= FOOD_SLOTS || food.get(slot).isEmpty()) continue;
            if (job.contains("Recipe", Tag.TAG_STRING)) recipeIds[slot] = ResourceLocation.tryParse(job.getString("Recipe"));
            duration[slot] = Math.max(1, job.getInt("Duration"));
            progress[slot] = Math.max(0, job.getInt("Progress"));
        }
    }

    /** Initial chunk and subsequent visible updates send only the four observed stacks, not fuel or counters. */
    @Override
    public CompoundTag getUpdateTag() {
        return ContainerHelper.saveAllItems(new CompoundTag(), food);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AABB getRenderBoundingBox() {
        return renderBounds;
    }
}
