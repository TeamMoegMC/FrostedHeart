package com.teammoeg.frostedheart.content.space.communications;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import net.minecraft.server.level.ServerPlayer;

/** Server-thread currency API; station identity is mandatory for every operation. */
public final class StationCreditService {
    private StationCreditService() {}
    public static void sync(ServerPlayer player) {
        TeamDataHolder team=CTeamDataManager.get(player);
        FHNetwork.INSTANCE.sendPlayer(player,StationCreditSyncPacket.capture(team));
    }
    private enum Change { SET, DEPOSIT, WITHDRAW }
    public static boolean set(ServerPlayer player,String station,long amount) { return change(player,station,amount,Change.SET); }
    public static boolean deposit(ServerPlayer player,String station,long amount) { return change(player,station,amount,Change.DEPOSIT); }
    public static boolean withdraw(ServerPlayer player,String station,long amount) { return change(player,station,amount,Change.WITHDRAW); }
    /** Returns the current server-owned balance, or empty while team data is not available. */
    public static java.util.OptionalLong balance(ServerPlayer player,String station) {
        if(StationDirectory.find(station).isEmpty())return java.util.OptionalLong.empty();
        TeamDataHolder team=CTeamDataManager.get(player);
        StationCredits value=team==null?null:wallet(team);
        return value==null?java.util.OptionalLong.empty():java.util.OptionalLong.of(value.balance(station));
    }
    private static boolean change(ServerPlayer player,String station,long amount,Change operation) {
        if(!player.getServer().isSameThread()) throw new IllegalStateException("Currency must be changed on the server thread");
        if(StationDirectory.find(station).isEmpty()) return false;
        TeamDataHolder team=CTeamDataManager.get(player);
        if(team==null) return false;
        StationCredits wallet=wallet(team);
        if(wallet==null)return false;
        boolean applied=switch(operation) {
            case SET -> wallet.setBalance(station,amount);
            case DEPOSIT -> wallet.deposit(station,amount);
            case WITHDRAW -> wallet.withdraw(station,amount);
        };
        if(!applied)return false;
        broadcast(team); return true;
    }
    /** A newly created component can be deferred by the existing team lifecycle; don't spend it until installed. */
    static StationCredits wallet(TeamDataHolder team) {
        StationCredits value=team.getData(FHSpecialDataTypes.STATION_CREDITS);
        return team.getOptional(FHSpecialDataTypes.STATION_CREDITS).orElse(null)==value?value:null;
    }
    static void broadcast(TeamDataHolder team) { team.sendToOnline(FHNetwork.INSTANCE,StationCreditSyncPacket.capture(team)); }
}
