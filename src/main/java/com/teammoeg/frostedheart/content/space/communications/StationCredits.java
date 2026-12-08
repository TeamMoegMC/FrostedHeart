package com.teammoeg.frostedheart.content.space.communications;

import java.util.HashMap;
import java.util.Map;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.chorda.dataholders.PersistentComponent;

/** Team-owned accounts and purchase counts, separately keyed by station. */
public final class StationCredits implements PersistentComponent {
    static final Codec<Long> NONNEGATIVE_LONG=Codec.LONG.flatXmap(
        value->value<0?com.mojang.serialization.DataResult.error(()->"Negative credits"):com.mojang.serialization.DataResult.success(value),
        com.mojang.serialization.DataResult::success);
    private record Account(long balance, Map<String,Integer> purchases) {
        private static final Codec<Account> CODEC=RecordCodecBuilder.create(i->i.group(
            NONNEGATIVE_LONG.optionalFieldOf("balance",0L).forGetter(Account::balance),
            Codec.unboundedMap(Codec.STRING,Codec.intRange(0,Integer.MAX_VALUE))
                .optionalFieldOf("purchases",Map.of()).forGetter(Account::purchases)).apply(i,Account::new));
        private Account { purchases=Map.copyOf(purchases); }
    }
    public static final Codec<StationCredits> CODEC=RecordCodecBuilder.create(i->i.group(
        Codec.unboundedMap(Codec.STRING,Account.CODEC).optionalFieldOf("stations",Map.of()).forGetter(v->Map.copyOf(v.accounts)),
        Codec.LONG.optionalFieldOf("balance",0L).forGetter(v->0L)).apply(i,StationCredits::decode));
    private final Map<String,Account> accounts=new HashMap<>();
    private Runnable changed=()->{};
    public StationCredits() {}
    private static StationCredits decode(Map<String,Account> saved,long legacyBalance) {
        StationCredits result=new StationCredits(); result.accounts.putAll(saved);
        // The old UI only had Columbiat. Migrate its funds once, never duplicate them to other stations.
        if(legacyBalance>0) result.accounts.putIfAbsent("columbiat",new Account(legacyBalance,Map.of()));
        return result;
    }
    @Override public void setPersistenceListener(Runnable listener) { changed=listener==null?()->{}:listener; }
    public long balance(String station) { return account(station).balance(); }
    public Map<String,Long> balances() {
        Map<String,Long> values=new HashMap<>(); accounts.forEach((id,a)->values.put(id,a.balance())); return Map.copyOf(values);
    }
    private Account account(String station) { return accounts.getOrDefault(station,new Account(0,Map.of())); }
    /** Sets only the balance, preserving this station's purchased supply quotas. Zero is a valid balance. */
    public boolean setBalance(String station,long amount) {
        if(amount<0)return false;
        Account old=account(station);
        if(old.balance()==amount)return true;
        accounts.put(station,new Account(amount,old.purchases()));changed.run();return true;
    }
    /** Credits one station; invalid amounts and overflow leave every account unchanged. */
    public boolean deposit(String station,long amount) {
        Account old=account(station);
        if(amount<=0 || amount>Long.MAX_VALUE-old.balance()) return false;
        accounts.put(station,new Account(old.balance()+amount,old.purchases())); changed.run(); return true;
    }
    /** Debits one station only; debt is never created. */
    public boolean withdraw(String station,long amount) {
        Account old=account(station);
        if(amount<=0 || amount>old.balance()) return false;
        accounts.put(station,new Account(old.balance()-amount,old.purchases())); changed.run(); return true;
    }
    public int remaining(String station,String recipe,int stock) {
        return Math.max(0,stock-account(station).purchases().getOrDefault(recipe,0));
    }
    /** Commits payment and one stock unit together. Used when a frozen supply order is added to the team queue. */
    public boolean purchase(String station,String recipe,long price,int stock) {
        Account old=account(station);
        if(price<0 || price>old.balance() || remaining(station,recipe,stock)<=0) return false;
        Map<String,Integer> counts=new HashMap<>(old.purchases()); counts.merge(recipe,1,Integer::sum);
        accounts.put(station,new Account(old.balance()-price,counts)); changed.run(); return true;
    }
}
