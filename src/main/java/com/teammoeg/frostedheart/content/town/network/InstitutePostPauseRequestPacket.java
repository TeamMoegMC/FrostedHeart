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

package com.teammoeg.frostedheart.content.town.network;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteBuilding;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchPostPlanner;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 玩家在研究所的「岗位」页暂停或恢复一个实验操作岗位。暂停对本队所有研究所生效，随后立即重排岗位，改动随建筑同步给全队。
 * <p>
 * A player pauses or resumes an experiment post on an institute's Posts page. The pause applies to every institute of
 * the team, the posts are re-staffed at once, and the change syncs to the team with the buildings.
 */
public class InstitutePostPauseRequestPacket implements CMessage {
    private final ResearchInstituteBuilding.PostRef post;
    private final boolean pause;

    public InstitutePostPauseRequestPacket(ResearchInstituteBuilding.PostRef post, boolean pause) {
        this.post = post;
        this.pause = pause;
    }

    public InstitutePostPauseRequestPacket(FriendlyByteBuf buffer) {
        this.post = new ResearchInstituteBuilding.PostRef(ResourceKey.create(Registries.DIMENSION, buffer.readResourceLocation()), buffer.readBlockPos());
        this.pause = buffer.readBoolean();
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(post.dimension().location());
        buffer.writeBlockPos(post.table());
        buffer.writeBoolean(pause);
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> {
            ServerPlayer player = context.get().getSender();
            if (player == null) return;
            var team = CTeamDataManager.get(player);
            if (team == null) return;
            team.getOptional(FHSpecialDataTypes.TOWN_DATA).ifPresent(data ->
                    ResearchPostPlanner.setPaused(data.createTeamTown(), ExperimentTableIndex.posts(team.getId()), post, pause));
        });
        context.get().setPacketHandled(true);
    }
}
