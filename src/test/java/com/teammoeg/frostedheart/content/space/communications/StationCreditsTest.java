package com.teammoeg.frostedheart.content.space.communications;

import java.util.UUID;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.dataholders.SpecialDataType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;

/** Standalone wallet, migration and team-isolation checks, with no Minecraft registry bootstrap. */
public final class StationCreditsTest {
    private static void check(boolean value,String message) { if(!value)throw new AssertionError(message); }
    public static void main(String[] args) {
        var funded=new StationCredits();int[] changes={0};funded.setPersistenceListener(()->changes[0]++);
        check(funded.deposit("a",100) && funded.deposit("b",200),"deposit");
        check(funded.withdraw("a",40) && funded.balance("a")==60 && funded.balance("b")==200,"station isolation");
        check(!funded.withdraw("a",61) && !funded.withdraw("a",-1) && !funded.deposit("a",Long.MAX_VALUE),"invalid transaction");
        check(changes[0]==3,"failed transactions marked changes");
        check(funded.purchase("a","pack",20,2),"purchase");
        check(funded.balance("a")==40 && funded.remaining("a","pack",2)==1 && funded.remaining("b","pack",2)==2,"stock isolation");
        check(funded.purchase("a","pack",20,2) && !funded.purchase("a","pack",20,2),"stock exhaustion");
        var codec=StationCredits.CODEC;var restored=codec.parse(NbtOps.INSTANCE,codec.encodeStart(NbtOps.INSTANCE,funded).result().orElseThrow()).result().orElseThrow();
        check(restored.balance("a")==20 && restored.balance("b")==200 && restored.remaining("a","pack",2)==0,"save roundtrip");
        check(restored.remaining("a","pack",1)==0 && restored.remaining("a","pack",5)==3,"recipe quota changes reset consumption");
        CompoundTag legacy=new CompoundTag();legacy.putLong("balance",88);
        var migrated=codec.parse(NbtOps.INSTANCE,legacy).result().orElseThrow();
        check(migrated.balance("columbiat")==88 && migrated.balance("a")==0,"legacy duplicated across stations");
        check(codec.parse(NbtOps.INSTANCE,new CompoundTag()).result().orElseThrow().balance("a")==0,"default balance");
        var walletType=new SpecialDataType<StationCredits>("station_credits_test",holder->new StationCredits(),codec);
        var first=new TeamDataHolder(UUID.randomUUID(),null);var second=new TeamDataHolder(UUID.randomUUID(),null);
        first.setData(walletType,funded);check(second.getData(walletType).balance("a")==0,"team isolation");
        check(migrated.deposit("max",Long.MAX_VALUE) && !migrated.deposit("max",1),"overflow");
        check(codec.parse(NbtOps.INSTANCE,codec.encodeStart(NbtOps.INSTANCE,migrated).result().orElseThrow()).result().orElseThrow().balance("max")==Long.MAX_VALUE,"64 bit save");
        int quota=funded.remaining("a","pack",2);
        check(funded.setBalance("a",500) && funded.balance("a")==500 && funded.balance("b")==200,"set affected another station");
        check(funded.remaining("a","pack",2)==quota,"set reset purchase quota");
        check(funded.setBalance("a",0) && funded.balance("a")==0 && !funded.setBalance("a",-1),"set balance bounds");
        System.out.println("Station-specific balances, migration, quotas, persistence listener and team isolation passed");
    }
}
