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

import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.knowledge.client.experiment.ExperimentSiteTip;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 研究员布置实验空间结束：告诉发起的玩家准备就绪，或者还需要他处理什么，由客户端用 Tip 显示。文字是组件，客户端翻译。
 * <p>
 * A site preparation is over: tells the player who asked that the space is ready, or what is left for them, for the
 * client to show as a tip. The text is components, translated on the client.
 *
 * @param key      同一张实验台的标识，新 Tip 替换旧的 / the table's identity, so a new tip replaces an older one
 * @param contents 第一行是标题 / the first is the title
 */
public record ExperimentSiteTipPacket(String key, List<Component> contents, ItemStack icon) implements CMessage {
    public ExperimentSiteTipPacket(FriendlyByteBuf buffer) {
        this(buffer.readUtf(), buffer.readList(FriendlyByteBuf::readComponent), buffer.readItem());
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeUtf(key);
        buffer.writeCollection(contents, FriendlyByteBuf::writeComponent);
        buffer.writeItem(icon);
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ExperimentSiteTip.show(this)));
        context.setPacketHandled(true);
    }

    /**
     * 写出一条消息：标题、实验与实验台位置，然后是提示或还要处理的事。
     * The tip for a notice: the title, the experiment and where its table is, then a hint or what is left to do.
     */
    static ExperimentSiteTipPacket of(ExperimentPreparation.Notice notice) {
        List<Component> contents = new ArrayList<>();
        String kind = notice.kind();
        boolean stopped = kind.startsWith("stopped.");
        contents.add(Component.translatable("tips.frostedresearch.experiment_site." + (stopped ? "stopped" : kind)));
        Component where = Component.literal(notice.pos().getX() + ", " + notice.pos().getY() + ", " + notice.pos().getZ());
        contents.add(Component.translatable("tips.frostedresearch.experiment_site.where",
                notice.title().isEmpty() ? Component.translatable("block.frostedresearch.experiment_table") : Component.translatable(notice.title()), where));
        if (kind.equals("ready")) contents.add(Component.translatable("tips.frostedresearch.experiment_site.ready.hint"));
        else if (stopped) contents.add(Component.translatableWithFallback("tips.frostedresearch.experiment_site." + kind,
                Component.translatable("tips.frostedresearch.experiment_site.stopped.other").getString()));
        for (Line line : notice.lines()) contents.add(Component.translatable("tips.frostedresearch.experiment_site.line", line.component()));
        return new ExperimentSiteTipPacket(notice.pos().toShortString(), contents, new ItemStack(FRContents.Blocks.EXPERIMENT_TABLE.get()));
    }

    /**
     * 发给在线的真实玩家，返回是否发出；假玩家和没有连接的玩家收不到，消息留到下次登录。
     * Sends the tip to a real connected player and says whether it went out; fake players and players without a
     * connection get none, and the notice waits for their next login.
     */
    static boolean send(ServerPlayer player, ExperimentPreparation.Notice notice) {
        if (player.connection == null || player instanceof FakePlayer) return false;
        FRNetwork.INSTANCE.sendPlayer(player, of(notice));
        return true;
    }
}
