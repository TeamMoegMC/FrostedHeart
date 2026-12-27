package com.teammoeg.frostedheart.content.space.communications;

import java.util.Map;
import java.util.HashMap;
import java.util.UUID;
import java.util.function.Supplier;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.network.CMessage;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Team identity and station-specific balances, never a client-submitted wallet. */
public final class StationCreditSyncPacket implements CMessage {
    private final UUID teamId;
    private final Map<String,Long> balances;
    private StationCreditSyncPacket(UUID teamId,Map<String,Long> balances) { this.teamId=teamId; this.balances=Map.copyOf(balances); }
    static StationCreditSyncPacket capture(TeamDataHolder team) {
        StationCredits wallet=team==null?null:StationCreditService.wallet(team);
        return new StationCreditSyncPacket(wallet==null?null:team.getId(),wallet==null?Map.of():wallet.balances());
    }
    public StationCreditSyncPacket(FriendlyByteBuf buffer) {
        teamId=buffer.readBoolean()?buffer.readUUID():null;
        Map<String,Long> values=new HashMap<>(); int count=buffer.readVarInt();
        for(int i=0;i<count;i++) values.put(buffer.readUtf(),buffer.readLong());
        balances=Map.copyOf(values);
    }
    @Override public void encode(FriendlyByteBuf buffer) {
        buffer.writeBoolean(teamId!=null); if(teamId!=null) buffer.writeUUID(teamId);
        buffer.writeVarInt(balances.size()); balances.forEach((id,value)->{buffer.writeUtf(id);buffer.writeLong(value);});
    }
    void apply(Connection origin) { StationCreditClient.apply(origin,teamId,balances); }
    @Override public void handle(Supplier<NetworkEvent.Context> context) {
        var ctx=context.get(); ctx.enqueueWork(()->apply(ctx.getNetworkManager())); ctx.setPacketHandled(true);
    }
}
