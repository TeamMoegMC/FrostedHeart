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

package com.teammoeg.frostedresearch.knowledge.network;

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler.IMultiblock;
import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.LockedAccessHints;
import com.teammoeg.frostedresearch.knowledge.LockedAccessHints.Need;
import com.teammoeg.frostedresearch.knowledge.client.LockedAccessTip;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.function.Supplier;

/**
 * 研究锁拒绝了玩家的操作：告诉客户端拒绝了什么、要靠什么解锁，由客户端用 Tip 显示。
 * <p>
 * A research lock refused the player's action. Carries what was refused and what would unlock it; the client shows it
 * as a tip. Names are components so the client translates them.
 *
 * @param action  what the player tried to do
 * @param key     stable identity of the target, so repeated attempts do not stack tips
 * @param subject the target's name
 * @param icon    an item to show with the tip, or empty
 * @param needs   what would unlock it; see {@link LockedAccessHints}
 */
public record LockedAccessTipPacket(Action action, String key, Component subject, ItemStack icon,
                                    List<Need> needs) implements CMessage {
    public enum Action {
        /**
         * Forming a multiblock.
         */
        BUILD,
        /**
         * Using a block or a tool.
         */
        USE
    }

    public LockedAccessTipPacket(FriendlyByteBuf buffer) {
        this(buffer.readEnum(Action.class), buffer.readUtf(), buffer.readComponent(), buffer.readItem(),
                buffer.readList(Need::read));
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeEnum(action);
        buffer.writeUtf(key);
        buffer.writeComponent(subject);
        buffer.writeItem(icon);
        buffer.writeCollection(needs, (out, need) -> need.write(out));
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LockedAccessTip.show(this)));
        context.setPacketHandled(true);
    }

    /**
     * The team cannot form this multiblock. The clicked block is the icon, as formed multiblock blocks have no item.
     */
    public static void buildRefused(ServerPlayer player, IMultiblock multiblock, BlockPos clicked) {
        if (!reachable(player)) return;
        var needs = LockedAccessHints.multiblock(KnowledgeService.forPlayer(player), multiblock.getUniqueName());
        ItemStack icon = new ItemStack(player.level().getBlockState(clicked).getBlock().asItem());
        send(player, new LockedAccessTipPacket(Action.BUILD, multiblock.getUniqueName().toString(),
                multiblock.getDisplayName(), icon, needs));
    }

    /**
     * The team cannot use this block.
     */
    public static void useRefused(ServerPlayer player, Block block) {
        var id = ForgeRegistries.BLOCKS.getKey(block);
        if (id == null || !reachable(player)) return;
        var needs = LockedAccessHints.block(KnowledgeService.forPlayer(player), id);
        send(player, new LockedAccessTipPacket(Action.USE, "block/" + id, block.getName(), new ItemStack(block.asItem()), needs));
    }

    /**
     * The team cannot perform this tool action with the held tool.
     */
    public static void toolRefused(ServerPlayer player, ItemStack tool, String action) {
        if (!reachable(player)) return;
        var needs = LockedAccessHints.toolAction(KnowledgeService.forPlayer(player), action);
        send(player, new LockedAccessTipPacket(Action.USE, "tool/" + action, tool.getItem().getName(tool), tool.copyWithCount(1), needs));
    }

    /**
     * A real connected player; fake players and players created without a connection get no tip.
     */
    private static boolean reachable(ServerPlayer player) {
        return player.connection != null && !(player instanceof FakePlayer);
    }

    private static void send(ServerPlayer player, LockedAccessTipPacket packet) {
        FRNetwork.INSTANCE.sendPlayer(player, packet);
    }
}
