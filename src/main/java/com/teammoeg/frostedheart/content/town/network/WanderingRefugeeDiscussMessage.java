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

import java.util.function.Supplier;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.content.research.KnowledgeViews;
import com.teammoeg.frostedheart.content.town.citizen.sync.C2SCitizenActionPacket;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import com.teammoeg.frostedheart.content.town.resident.WanderingRefugee;
import com.teammoeg.frostedheart.content.trade.TradeTalk;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import com.teammoeg.frostedresearch.knowledge.KnowledgeRuntime;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkEvent;

/**
 * 客户端 → 服务端：与流浪难民探讨思路，推进队伍可达前沿的渐进线索。
 */
public class WanderingRefugeeDiscussMessage implements CMessage {
    final int refugeeID;

    public WanderingRefugeeDiscussMessage(int refugeeID) {
        this.refugeeID = refugeeID;
    }

    public WanderingRefugeeDiscussMessage(FriendlyByteBuf buffer) {
        this.refugeeID = buffer.readVarInt();
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(refugeeID);
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            Entity entity = player.level().getEntity(this.refugeeID);
            if (!(entity instanceof WanderingRefugee refugee) || !refugee.isAlive()) return;
            TeamDataHolder holder = CTeamDataManager.get(player);
            if (holder == null) {
                player.displayClientMessage(Component.translatable("message.frostedheart.wandering_refugee.need_team"), false);
                return;
            }
            if (player.distanceTo(entity) > 16.0D) {
                player.displayClientMessage(Component.translatable("message.frostedheart.wandering_refugee.too_far_to_recruit"), false);
                return;
            }
            String name = refugee.getFirstName() + " " + refugee.getLastName();
            if (refugee.getAgeGroup() == Resident.AGE_INFANT) {
                player.displayClientMessage(Component.literal("<" + name + "> ")
                        .append(Component.translatable("message.frostedheart.citizen.discuss.too_young")), false);
                return;
            }
            int education = refugee.isColdSurvivor() ? 2 : 1;
            var service = KnowledgeService.forPlayer(player);
            long day = KnowledgeRuntime.day(player);
            var topic = service.state().dreamTopic(player.getUUID());
            var res = service.discussDetailed(player.getUUID(), refugee.getUUID(), topic, day, education);
            TeamResearchService.flush(holder);
            boolean understood = KnowledgeViews.speaksRefugeeLanguage(player);
            if (!understood) player.displayClientMessage(Component.translatable("message.frostedheart.wandering_refugee.discuss.gestures"), false);
            player.displayClientMessage(C2SCitizenActionPacket.formatDiscussionReply(name, res, education, service.hasOpenIdea()), false);
            if (!understood) TradeTalk.notUnderstood(player);
        });
        ctx.get().setPacketHandled(true);
    }
}
