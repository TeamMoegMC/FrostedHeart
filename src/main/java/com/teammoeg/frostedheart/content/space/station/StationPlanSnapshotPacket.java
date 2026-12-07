package com.teammoeg.frostedheart.content.space.station;

import java.util.*;
import java.util.function.Supplier;
import com.teammoeg.chorda.network.CMessage;
import com.google.gson.JsonParser;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Owned station state, team inventory and name directory in one coherent response. */
public final class StationPlanSnapshotPacket implements CMessage {
    private final String station,result;private final UUID team;private final CompoundTag state,shared;
    private final List<SectionDefinition> definitions;private final List<StationProject> projects;
    public StationPlanSnapshotPacket(String station,UUID team,CompoundTag state,CompoundTag shared,Collection<SectionDefinition> definitions,Collection<StationProject> projects,String result){this.station=station;this.team=team;this.state=state;this.shared=shared;this.definitions=List.copyOf(definitions);this.projects=List.copyOf(projects);this.result=result;}
    public StationPlanSnapshotPacket(FriendlyByteBuf b){
        station=b.readUtf();team=b.readUUID();result=b.readUtf();state=b.readNbt();shared=b.readNbt();int count=b.readVarInt();List<SectionDefinition> ds=new ArrayList<>();
        for(int i=0;i<count;i++)ds.add(SectionDefinition.parse(b.readResourceLocation(),JsonParser.parseString(b.readUtf()).getAsJsonObject()));definitions=List.copyOf(ds);
        count=b.readVarInt();List<StationProject> ps=new ArrayList<>();for(int i=0;i<count;i++)ps.add(StationProject.parse(b.readResourceLocation(),JsonParser.parseString(b.readUtf()).getAsJsonObject()));projects=List.copyOf(ps);
    }
    @Override public void encode(FriendlyByteBuf b){
        b.writeUtf(station);b.writeUUID(team);b.writeUtf(result);b.writeNbt(state);b.writeNbt(shared);b.writeVarInt(definitions.size());for(var d:definitions){b.writeResourceLocation(d.id());b.writeUtf(d.json());}
        b.writeVarInt(projects.size());for(var p:projects){b.writeResourceLocation(p.id());b.writeUtf(p.json());}
    }
    @Override public void handle(Supplier<NetworkEvent.Context> c){var ctx=c.get();ctx.enqueueWork(()->StationPlanClient.install(ctx.getNetworkManager(),station,team,state,shared,definitions,projects,result));ctx.setPacketHandled(true);}
}
