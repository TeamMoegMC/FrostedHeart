package com.teammoeg.frostedheart.content.space.communications;

import java.util.Map;
import java.util.HashMap;
import java.util.List;
import com.teammoeg.frostedheart.FHNetwork;
import net.minecraft.resources.ResourceLocation;

/** Server shop snapshots; reset together with the connection or team balance view. */
final class StationSupplyClient {
    private static final Map<String,List<StationSupplyOffer>> rows=new HashMap<>();
    private static long revision;
    static void reset() { rows.clear();revision++; }
    static void install(String station,List<StationSupplyOffer> offers) { rows.put(station,List.copyOf(offers));revision++; }
    static List<StationSupplyOffer> offers(String station) { return StationCreditClient.balance(station)==null?List.of():rows.getOrDefault(station,List.of()); }
    static long revision() { return revision; }
    static void request(String station) { FHNetwork.INSTANCE.sendToServer(new StationSupplyRequestPacket(station,null)); }
    static void buy(String station,ResourceLocation recipe) { FHNetwork.INSTANCE.sendToServer(new StationSupplyRequestPacket(station,recipe)); }
}
