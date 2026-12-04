package com.teammoeg.frostedheart.content.space.airdrop;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.chorda.dataholders.PersistentComponent;
import com.teammoeg.chorda.io.CodecUtil;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.item.ItemStack;

/** Team-owned FIFO of frozen purchases; cooldown advances only after a successful dispatch. */
public final class StationAirdropQueue implements PersistentComponent {
    public static final int COOLDOWN_TICKS=400;
    public record Order(UUID id,UUID buyer,String station,List<ItemStack> contents) {
        public static final Codec<Order> CODEC=RecordCodecBuilder.create(i->i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Order::id),UUIDUtil.CODEC.fieldOf("buyer").forGetter(Order::buyer),
            Codec.STRING.fieldOf("station").forGetter(Order::station),
            CodecUtil.ITEMSTACK_STRING_CODEC.listOf().fieldOf("contents").forGetter(Order::contents)).apply(i,Order::new));
        public Order {
            List<ItemStack> stacks=new ArrayList<>();
            // Vanilla entity item NBT uses a byte count: normalize large recipe quantities into actual stacks.
            for(ItemStack entry:contents) {
                ItemStack remainder=entry.copy();
                while(!remainder.isEmpty())stacks.add(remainder.split(remainder.getMaxStackSize()));
            }
            contents=List.copyOf(stacks);
        }
        @Override public List<ItemStack> contents() { return contents.stream().map(ItemStack::copy).toList(); }
    }
    public static final Codec<StationAirdropQueue> CODEC=RecordCodecBuilder.create(i->i.group(
        Order.CODEC.listOf().optionalFieldOf("orders",List.of()).forGetter(q->List.copyOf(q.orders)),
        Codec.LONG.optionalFieldOf("ready_at",0L).forGetter(q->q.readyAt)).apply(i,StationAirdropQueue::new));
    private final List<Order> orders=new ArrayList<>();
    private long readyAt;
    private Runnable changed=()->{};
    private boolean blockedNotified;
    public StationAirdropQueue() {}
    private StationAirdropQueue(List<Order> orders,long readyAt) { this.orders.addAll(orders);this.readyAt=readyAt; }
    @Override public void setPersistenceListener(Runnable listener) { changed=listener==null?()->{}:listener; }
    public int size() { return orders.size(); }
    public Order first() { return orders.isEmpty()?null:orders.get(0); }
    public void enqueue(UUID buyer,String station,List<ItemStack> contents) {
        orders.add(new Order(UUID.randomUUID(),buyer,station,contents));changed.run();
    }
    public boolean canDispatch(long now) { return !orders.isEmpty() && now>=readyAt; }
    /** Called only once the entity was accepted by the world. */
    public void dispatched(long now) {
        if(orders.isEmpty())return;
        orders.remove(0);readyAt=now+COOLDOWN_TICKS;blockedNotified=false;changed.run();
    }
    /** One chat notice for a blocked head entry, rather than a notice every retry tick. */
    public boolean shouldNotifyBlocked() { if(blockedNotified)return false;blockedNotified=true;return true; }
}
