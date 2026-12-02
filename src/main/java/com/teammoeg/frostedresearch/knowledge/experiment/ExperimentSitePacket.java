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
import com.teammoeg.frostedresearch.knowledge.client.experiment.ExperimentSitePreview;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端对一项实验场地的最新检查，只发给正在看这张实验台的玩家（打开界面或在预览中）。
 * The server's latest check of one experiment's site, sent only to players watching the table: its screen open or
 * its site previewed.
 *
 * @param run         被检查的研究记录 / the research run checked
 * @param requirement 被检查的实验需求 / the experiment requirement checked
 */
public record ExperimentSitePacket(BlockPos table, String run, String requirement,
                                   ExperimentSite.Scan scan) implements CMessage {
    public ExperimentSitePacket(FriendlyByteBuf buffer) {
        this(buffer.readBlockPos(), buffer.readUtf(64), buffer.readUtf(ExperimentTableActionPacket.MAX_ID), ExperimentSite.Scan.read(buffer.readNbt()));
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(table);
        buffer.writeUtf(run, 64);
        buffer.writeUtf(requirement, ExperimentTableActionPacket.MAX_ID);
        buffer.writeNbt(scan.write());
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ExperimentSitePreview.receive(this)));
        context.setPacketHandled(true);
    }
}
