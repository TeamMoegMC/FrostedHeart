package com.teammoeg.frostedheart.content.town.network;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.town.TeamTownData;
import com.teammoeg.frostedheart.content.town.client.TownClientUpdates;
import com.teammoeg.frostedheart.content.town.resource.TownDemand;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraftforge.network.NetworkEvent;

import java.util.*;
import java.util.function.Supplier;

/** Absent or empty means automatic. Only registry indices cross the wire. */
public record TownDemandPacket(TownDemand demand, Optional<List<ResourceLocation>> order) implements CMessage {
    public static final int MAX_ITEMS = 4096;

    public TownDemandPacket(FriendlyByteBuf buf) {
        this(buf.readEnum(TownDemand.class), buf.readOptional(b -> b.readCollection(
                FriendlyByteBuf.limitValue(ArrayList::new, MAX_ITEMS),
                in -> BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(in.readVarInt())))));
    }

    @Override public void encode(FriendlyByteBuf buf) {
        buf.writeEnum(demand);
        buf.writeOptional(order, (b, items) -> b.writeCollection(items,
                (out, id) -> out.writeVarInt(BuiltInRegistries.ITEM.getId(BuiltInRegistries.ITEM.get(id)))));
    }

    private void apply(TeamTownData data) {
        var rules = data.createTeamTown().getResourceHolder().demands;
        order.ifPresentOrElse(items -> rules.set(demand, items), () -> rules.reset(demand));
    }

    @Override public void handle(Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> {
            if (ctx.getDirection().getReceptionSide().isClient()) {
                if (TownClientUpdates.canApply(ctx.getNetworkManager())) TownClientUpdates.apply(this::apply);
                return;
            }
            var player = ctx.getSender();
            if (player == null) return;
            var tags = demand.itemTags();
            var seen = new HashSet<ResourceLocation>();
            for (var id : order.orElse(List.of())) {
                var item = BuiltInRegistries.ITEM.get(id);
                if (item == Items.AIR || !seen.add(id) || tags.stream().noneMatch(item.builtInRegistryHolder()::is)) return;
            }
            var team = CTeamDataManager.get(player);
            team.getOptional(FHSpecialDataTypes.TOWN_DATA).ifPresent(data -> {
                apply(data);
                team.sendToOnline(FHNetwork.INSTANCE, this);
            });
        });
        ctx.setPacketHandled(true);
    }
}
