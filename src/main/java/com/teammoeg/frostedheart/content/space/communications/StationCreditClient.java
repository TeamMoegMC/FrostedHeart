package com.teammoeg.frostedheart.content.space.communications;

import java.util.Map;
import java.util.UUID;
import com.teammoeg.frostedheart.FHNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;

/** Connection-local view of the current team's station balances. */
public final class StationCreditClient {
    private static Connection origin;
    private static UUID teamId;
    private static Map<String,Long> balances=Map.of();
    private StationCreditClient() {}
    public static void reset() { origin=null;teamId=null;balances=Map.of();StationSupplyClient.reset();com.teammoeg.frostedheart.content.space.station.StationPlanClient.reset(); }
    public static void request() { FHNetwork.INSTANCE.sendToServer(new StationCreditRequestPacket()); }
    public static boolean isCurrent(Connection connection) {
        var current=Minecraft.getInstance().getConnection();return current!=null && current.getConnection()==connection;
    }
    public static void apply(Connection connection,UUID team,Map<String,Long> values) {
        if(!isCurrent(connection)) return;
        if(origin!=connection || !java.util.Objects.equals(teamId,team)) { StationSupplyClient.reset();com.teammoeg.frostedheart.content.space.station.StationPlanClient.reset(); }
        origin=connection;teamId=team;balances=Map.copyOf(values);
    }
    public static Long balance(String station) { return teamId!=null && isCurrent(origin)?balances.getOrDefault(station,0L):null; }
}
