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

import com.teammoeg.frostedheart.content.town.observation.TownOperationalStatus;
import com.teammoeg.frostedheart.content.town.observation.TownOperationalStatusClientCache;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

public class TownOperationalStatusResponsePacket implements TownViewPacket {
    private final TownOperationalStatus status;
    private final boolean canEditSeal;

    public TownOperationalStatusResponsePacket(TownOperationalStatus status, boolean canEditSeal) {
        this.status = status;
        this.canEditSeal = canEditSeal;
    }

    public TownOperationalStatusResponsePacket(FriendlyByteBuf buffer) {
        this(TownOperationalStatusPacketCodec.read(buffer), buffer.readBoolean());
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        TownOperationalStatusPacketCodec.write(buffer, status);
        buffer.writeBoolean(canEditSeal);
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> {
            if (!com.teammoeg.frostedheart.content.town.client.TownClientUpdates.canApply(context.get().getNetworkManager())) return;
            TownOperationalStatusClientCache.accept(status, canEditSeal);
        });
        context.get().setPacketHandled(true);
    }
}
