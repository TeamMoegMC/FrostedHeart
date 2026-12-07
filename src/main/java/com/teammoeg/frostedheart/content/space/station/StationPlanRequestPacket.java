package com.teammoeg.frostedheart.content.space.station;

import java.util.function.Supplier;
import com.teammoeg.chorda.network.CMessage;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Intent-only C2S requests for the current team's station. */
public final class StationPlanRequestPacket implements CMessage {
    private final String station,action,key;private final int layer,index;
    public StationPlanRequestPacket(String station,String action,String key,int layer,int index){this.station=station;this.action=action;this.key=key;this.layer=layer;this.index=index;}
    public StationPlanRequestPacket(FriendlyByteBuf b){station=b.readUtf();action=b.readUtf();key=b.readUtf();layer=b.readVarInt();index=b.readVarInt();}
    @Override public void encode(FriendlyByteBuf b){b.writeUtf(station);b.writeUtf(action);b.writeUtf(key);b.writeVarInt(layer);b.writeVarInt(index);}
    @Override public void handle(Supplier<NetworkEvent.Context> c){var ctx=c.get();ctx.enqueueWork(()->{if(ctx.getSender()!=null)StationPlanService.handle(ctx.getSender(),station,action,key,layer,index);});ctx.setPacketHandled(true);}
}
