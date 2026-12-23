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
package com.teammoeg.frostedheart.content.town.network;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.town.client.TownClientUpdates;
import com.teammoeg.frostedheart.content.town.resource.TeamTownResourceHolder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** One rule per request. The server echoes its change to the owning team. */
public record TownItemLimitPacket(ResourceLocation item, int maximum, boolean destroy) implements CMessage {
    /** Selecting an item must not overwrite a rule another player has just saved. */
    public static final int ADD_IF_ABSENT = -3;

    public TownItemLimitPacket(FriendlyByteBuf buf) {
        this(buf.readResourceLocation(), buf.readVarInt(), buf.readBoolean());
    }

    @Override public void encode(FriendlyByteBuf buf) {
        buf.writeResourceLocation(item);
        buf.writeVarInt(maximum);
        buf.writeBoolean(destroy);
    }

    private void apply(com.teammoeg.frostedheart.content.town.TeamTownData data) {
        var holder = data.createTeamTown().getResourceHolder();
        if (maximum == ADD_IF_ABSENT && holder.itemLimits().containsKey(item)) return;
        try (var tx = holder.openTransaction()) {
            holder.configureLimit(item, maximum == ADD_IF_ABSENT ? TeamTownResourceHolder.ItemLimit.UNLIMITED : maximum, destroy);
            tx.commit();
        }
    }

    @Override public void handle(Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> {
            if (maximum < ADD_IF_ABSENT || BuiltInRegistries.ITEM.get(item) == Items.AIR) return;
            if (ctx.getDirection().getReceptionSide().isClient()) {
                if (TownClientUpdates.canApply(ctx.getNetworkManager()))
                    TownClientUpdates.apply(this::apply);
                return;
            }
            var player = ctx.getSender();
            if (player == null) return;
            var team = CTeamDataManager.get(player);
            team.getOptional(FHSpecialDataTypes.TOWN_DATA).ifPresent(data -> {
                apply(data);
                team.sendToOnline(FHNetwork.INSTANCE, this);
            });
        });
        ctx.setPacketHandled(true);
    }
}
