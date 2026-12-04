package com.teammoeg.frostedheart.content.space.communications;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import com.teammoeg.chorda.network.CMessage;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

/** One coherent server reply contains both balances and shop rows. */
public final class StationSupplySnapshotPacket implements CMessage {
    private final String station;
    private final StationCreditSyncPacket credits;
    private final List<StationSupplyOffer> offers;
    public StationSupplySnapshotPacket(String station,StationCreditSyncPacket credits,List<StationSupplyOffer> offers) {
        this.station=station;this.credits=credits;this.offers=List.copyOf(offers);
    }
    public StationSupplySnapshotPacket(FriendlyByteBuf b) {
        station=b.readUtf();credits=new StationCreditSyncPacket(b);int count=b.readVarInt();List<StationSupplyOffer> rows=new ArrayList<>();
        for(int i=0;i<count;i++) {
            var id=b.readResourceLocation();long price=b.readLong();int stock=b.readVarInt();int size=b.readVarInt();List<ItemStack> items=new ArrayList<>();
            for(int j=0;j<size;j++) { ItemStack item=b.readItem();item.setCount(b.readVarInt());items.add(item); }rows.add(new StationSupplyOffer(id,price,stock,items));
        }
        offers=List.copyOf(rows);
    }
    @Override public void encode(FriendlyByteBuf b) {
        b.writeUtf(station);credits.encode(b);b.writeVarInt(offers.size());
        for(var row:offers) {
            b.writeResourceLocation(row.id());b.writeLong(row.price());b.writeVarInt(row.remaining());b.writeVarInt(row.contents().size());
            row.contents().forEach(item->{b.writeItem(item.copyWithCount(1));b.writeVarInt(item.getCount());});
        }
    }
    @Override public void handle(Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();ctx.enqueueWork(()-> {
            if(!StationCreditClient.isCurrent(ctx.getNetworkManager()))return;
            credits.apply(ctx.getNetworkManager());StationSupplyClient.install(station,offers);
        });ctx.setPacketHandled(true);
    }
}
