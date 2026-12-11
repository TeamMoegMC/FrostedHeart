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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.chorda.block.entity.CBlockEntity;
import com.teammoeg.chorda.block.entity.CTickableBlockEntity;
import com.teammoeg.frostedresearch.FRContents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 实验桌上的一组物品，以及占用它的实验台。实验开始时实验台锁定它用到的桌子：放材料的桌子取不走，留给产物的桌子放不进东西。
 * 锁是否有效以实验台是否仍持有这张桌子为准，实验台被拆或换了一次实验，锁就自动失效。
 * <p>
 * The stack on an experiment bench, and the table using it. A table locks the benches its run uses when it starts:
 * materials stay put and benches kept for products stay empty. A lock lasts only while its table still holds the
 * bench for that run, so a broken table or a later run frees it; a table in an unloaded chunk keeps it.
 */
public class ExperimentBenchBlockEntity extends CBlockEntity implements CTickableBlockEntity {
    /**
     * What a locked bench is for.
     */
    public enum Kind {
        /**
         * Holds a material of the run.
         */
        SUPPLY,
        /**
         * Kept empty for a product of the run.
         */
        PRODUCT
    }

    /**
     * @param session 实验台本次实验的编号 / the table's id for this run, new at each start
     */
    public record Lock(BlockPos table, UUID session, Kind kind) {
    }

    private static final int CHECK_INTERVAL = 100;

    private ItemStack stack = ItemStack.EMPTY;
    @Nullable
    private Lock lock;
    /**
     * The lock's kind as the client sees it; the client never learns the table or the session.
     */
    @Nullable
    private Kind shownKind;
    private int idle;

    public ExperimentBenchBlockEntity(BlockPos pos, BlockState state) {
        super(FRContents.BlockEntityTypes.EXPERIMENT_BENCH.get(), pos, state);
    }

    /**
     * 桌上的物品，不要修改 / the stack on the bench; do not modify it.
     */
    public ItemStack stack() {
        return stack;
    }

    /**
     * The kind of lock on the bench, as far as this side knows: checked on the server, synced on the client.
     */
    @Nullable
    public Kind lockKind() {
        if (level != null && level.isClientSide) return shownKind;
        Lock live = liveLock();
        return live == null ? null : live.kind();
    }

    /**
     * The lock if it still holds; a stale one is dropped here.
     */
    @Nullable
    public Lock liveLock() {
        if (lock == null || level == null || level.isClientSide || !level.isLoaded(lock.table())) return lock;
        if (level.getBlockEntity(lock.table()) instanceof ExperimentTableBlockEntity table && table.holds(worldPosition, lock.session()))
            return lock;
        lock = null;
        changed();
        return null;
    }

    /**
     * Whether a table other than the given one holds this bench for one of its runs.
     */
    public boolean lockedByOther(BlockPos table) {
        Lock live = liveLock();
        return live != null && !live.table().equals(table);
    }

    public void lock(BlockPos table, UUID session, Kind kind) {
        Lock next = new Lock(table.immutable(), session, kind);
        if (next.equals(lock)) return;
        lock = next;
        changed();
    }

    /**
     * Frees the bench if this table's run holds it.
     */
    public void unlock(BlockPos table, UUID session) {
        if (lock != null && lock.table().equals(table) && lock.session().equals(session)) {
            lock = null;
            changed();
        }
    }

    /**
     * Takes up to {@code count} items off the bench, e.g. the materials a finished run used up.
     */
    public ItemStack take(int count) {
        if (stack.isEmpty() || count <= 0) return ItemStack.EMPTY;
        ItemStack out = stack.split(count);
        if (stack.isEmpty()) stack = ItemStack.EMPTY;
        changed();
        return out;
    }

    /**
     * Takes everything off the bench, for a broken bench.
     */
    public ItemStack takeAll() {
        ItemStack out = stack;
        stack = ItemStack.EMPTY;
        if (!out.isEmpty()) changed();
        return out;
    }

    /**
     * Puts a product on an empty bench; a bench that holds anything takes nothing. Returns whether it did.
     */
    public boolean receive(ItemStack product) {
        if (!stack.isEmpty() || product.isEmpty()) return false;
        stack = product.copy();
        changed();
        return true;
    }

    /** Place the actual supplied remainder on this bench if its existing stack can accept the whole lot. */
    boolean supply(ItemStack supplied) {
        if (stack.isEmpty()) return receive(supplied);
        if (!ItemStack.isSameItemSameTags(stack, supplied) || stack.getMaxStackSize() - stack.getCount() < supplied.getCount()) return false;
        stack.grow(supplied.getCount());
        changed();
        return true;
    }

    /**
     * Replaces the stack outright; for tests and commands.
     */
    public void setStack(ItemStack next) {
        stack = next.copy();
        changed();
    }

    /**
     * 右键：手里有东西就放上整组（潜行只放一个），桌上已有同种物品就补满一组；空手取回整组。被锁时只提示原因。
     * Use: put the held stack on the bench (one item when sneaking) or top up the same item to a full stack; take the
     * stack back empty handed. A locked bench only says why it is locked; a different item is refused, never swapped.
     */
    public InteractionResult use(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (ExperimentBenchBlock.places(held)) return InteractionResult.PASS;
        if (level.isClientSide)
            return held.isEmpty() && stack.isEmpty() && shownKind == null ? InteractionResult.PASS : InteractionResult.SUCCESS;

        Lock live = liveLock();
        if (live != null) {
            player.displayClientMessage(Component.translatable("message.frostedresearch.experiment_bench.locked." + (live.kind() == Kind.SUPPLY ? "supply" : "product")), true);
            sound(FRContents.Sounds.EXPERIMENT_BENCH_LOCKED);
            return InteractionResult.CONSUME;
        }
        if (held.isEmpty()) {
            if (stack.isEmpty()) return InteractionResult.PASS;
            player.setItemInHand(hand, takeAll());
            sound(FRContents.Sounds.EXPERIMENT_BENCH_TAKE);
            return InteractionResult.CONSUME;
        }
        boolean creative = player.getAbilities().instabuild;
        int wanted = player.isSecondaryUseActive() ? 1 : held.getCount();
        if (stack.isEmpty()) {
            stack = creative ? held.copyWithCount(wanted) : held.split(wanted);
        } else if (!ItemStack.isSameItemSameTags(stack, held)) {
            player.displayClientMessage(Component.translatable("message.frostedresearch.experiment_bench.other", stack.getHoverName()), true);
            sound(FRContents.Sounds.EXPERIMENT_BENCH_LOCKED);
            return InteractionResult.CONSUME;
        } else {
            int amount = Math.min(wanted, stack.getMaxStackSize() - stack.getCount());
            if (amount <= 0) {
                player.displayClientMessage(Component.translatable("message.frostedresearch.experiment_bench.full"), true);
                return InteractionResult.CONSUME;
            }
            stack.grow(amount);
            if (!creative) held.shrink(amount);
        }
        sound(FRContents.Sounds.EXPERIMENT_BENCH_PUT);
        changed();
        return InteractionResult.CONSUME;
    }

    private void sound(Supplier<SoundEvent> sound) {
        level.playSound(null, worldPosition, sound.get(), SoundSource.BLOCKS, 0.8f, 0.9f + level.random.nextFloat() * 0.2f);
    }

    /**
     * Saves, shows the change to clients, and tells the tables whose space covers the bench right away.
     */
    private void changed() {
        setChanged();
        if (level == null || level.isClientSide) return;
        BlockState state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        ExperimentTableIndex.nudge(level, worldPosition, 2);
    }

    @Override
    public void tick() {
        if (level == null || level.isClientSide || lock == null) return;
        if (++idle >= CHECK_INTERVAL) {
            idle = 0;
            liveLock();
        }
    }

    @Override
    public AABB getRenderBoundingBox() {
        // The items stand on the top board and rise above the block; a previewed bench's label floats higher.
        return new AABB(worldPosition).expandTowards(0, 1.0, 0);
    }

    @Override
    public void readCustomNBT(CompoundTag nbt, boolean descPacket) {
        stack = nbt.contains("item", Tag.TAG_COMPOUND) ? ItemStack.of(nbt.getCompound("item")) : ItemStack.EMPTY;
        if (descPacket) {
            shownKind = nbt.contains("lock_kind") ? kind(nbt.getString("lock_kind")) : null;
            return;
        }
        lock = null;
        if (nbt.contains("lock", Tag.TAG_COMPOUND)) {
            CompoundTag saved = nbt.getCompound("lock");
            Kind kind = kind(saved.getString("kind"));
            if (saved.hasUUID("session") && kind != null)
                lock = new Lock(BlockPos.of(saved.getLong("table")), saved.getUUID("session"), kind);
        }
    }

    @Override
    public void writeCustomNBT(CompoundTag nbt, boolean descPacket) {
        if (!stack.isEmpty()) nbt.put("item", stack.save(new CompoundTag()));
        if (lock == null) return;
        if (descPacket) {
            nbt.putString("lock_kind", lock.kind().name());
            return;
        }
        CompoundTag saved = new CompoundTag();
        saved.putLong("table", lock.table().asLong());
        saved.putUUID("session", lock.session());
        saved.putString("kind", lock.kind().name());
        nbt.put("lock", saved);
    }

    @Nullable
    private static Kind kind(String name) {
        for (Kind kind : Kind.values())
            if (kind.name().equals(name)) return kind;
        return null;
    }
}
