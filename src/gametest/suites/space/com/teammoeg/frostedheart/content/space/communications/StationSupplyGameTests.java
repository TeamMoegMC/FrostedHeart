package com.teammoeg.frostedheart.content.space.communications;

import java.util.List;
import com.teammoeg.frostedheart.content.space.airdrop.StationAirdropQueue;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import com.google.gson.JsonParser;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraftforge.gametest.*;

/** Actual inventory delivery, persistent team components and recipe/network integration. */
@GameTestHolder("frostedheart_station_supplies")
@PrefixGameTestTemplate(false)
public final class StationSupplyGameTests {
    private static final ResourceLocation ID=new ResourceLocation("frostedheart","test_pack");
    private static Inventory inventory(GameTestHelper h) {
        return new ServerPlayer(h.getLevel().getServer(),h.getLevel(),new GameProfile(UUID.randomUUID(),"supply-test")).getInventory();
    }
    private static StationSupplyRecipe recipe(String station,long price,int stock,ItemStack... items) {
        return new StationSupplyRecipe(station,price,stock,List.of(items));
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void completePurchaseAndSoldOut(GameTestHelper h) {
        var inv=inventory(h);var queue=new StationAirdropQueue();var wallet=new StationCredits();wallet.deposit("columbiat",100);wallet.deposit("other",70);
        var pack=recipe("columbiat",20,2,new ItemStack(Items.BREAD,8),new ItemStack(Items.TORCH,16));
        h.assertTrue(StationSupplyService.purchase(wallet,queue,UUID.randomUUID(),ID,pack)==StationSupplyService.Result.SUCCESS,"Purchase failed");
        h.assertTrue(wallet.balance("columbiat")==80 && wallet.balance("other")==70,"Wrong station debited");
        h.assertTrue(queue.size()==1 && queue.first().contents().size()==2 && queue.first().contents().get(0).getCount()==8,"Partial queued bundle");
        h.assertTrue(StationSupplyService.purchase(wallet,queue,UUID.randomUUID(),ID,pack)==StationSupplyService.Result.SUCCESS,"Second purchase failed");
        h.assertTrue(StationSupplyService.purchase(wallet,queue,UUID.randomUUID(),ID,pack)==StationSupplyService.Result.STOCK,"Sold-out purchase accepted");
        h.assertTrue(wallet.balance("columbiat")==60 && queue.size()==2,"Sold-out purchase mutated state");h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void fullInventoryStillQueuesWholeBundle(GameTestHelper h) {
        var inv=inventory(h);for(int i=0;i<36;i++)inv.items.set(i,new ItemStack(Items.COBBLESTONE,64));
        var wallet=new StationCredits();wallet.deposit("columbiat",100);var queue=new StationAirdropQueue();
        var pack=recipe("columbiat",20,3,new ItemStack(Items.STONE,64),new ItemStack(Items.APPLE));
        h.assertTrue(StationSupplyService.purchase(wallet,queue,UUID.randomUUID(),ID,pack)==StationSupplyService.Result.SUCCESS,"Full inventory blocked queued airdrop");
        h.assertTrue(wallet.balance("columbiat")==80 && queue.size()==1,"Purchase did not enqueue");
        h.assertTrue(inv.countItem(Items.COBBLESTONE)==36*64 && inv.countItem(Items.APPLE)==0,"Items directly delivered");h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void otherStationFundsCannotBuyAndZeroPriceConsumesStock(GameTestHelper h) {
        var inv=inventory(h);var queue=new StationAirdropQueue();var wallet=new StationCredits();wallet.deposit("other",100);
        var pack=recipe("columbiat",20,1,new ItemStack(Items.BREAD));
        h.assertTrue(StationSupplyService.purchase(wallet,queue,UUID.randomUUID(),ID,pack)==StationSupplyService.Result.FUNDS,"Used another station's funds");
        var free=recipe("columbiat",0,1,new ItemStack(Items.BREAD));
        h.assertTrue(StationSupplyService.purchase(wallet,queue,UUID.randomUUID(),ID,free)==StationSupplyService.Result.SUCCESS,"Free bundle failed");
        h.assertTrue(StationSupplyService.purchase(wallet,queue,UUID.randomUUID(),ID,free)==StationSupplyService.Result.STOCK,"Free quota ignored");h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void actualTeamComponentSaveAndLegacyMigration(GameTestHelper h) {
        var holder=new TeamDataHolder(UUID.randomUUID(),null);var wallet=holder.getData(FHSpecialDataTypes.STATION_CREDITS);
        wallet.deposit("columbiat",90);wallet.deposit("other",40);wallet.purchase("columbiat",ID.toString(),20,2);
        CompoundTag saved=new CompoundTag();holder.save(saved,false);
        var restored=new TeamDataHolder(holder.getId(),null);restored.load(saved,false);var account=restored.getData(FHSpecialDataTypes.STATION_CREDITS);
        h.assertTrue(account.balance("columbiat")==70 && account.balance("other")==40,"Balances lost on team save");
        h.assertTrue(account.remaining("columbiat",ID.toString(),2)==1,"Stock reset on save");
        var another=new TeamDataHolder(UUID.randomUUID(),null);h.assertTrue(another.getData(FHSpecialDataTypes.STATION_CREDITS).balance("columbiat")==0,"Team balance leaked");
        CompoundTag old=new CompoundTag();old.putLong("balance",123);
        var migrated=StationCredits.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE,old).result().orElseThrow();
        h.assertTrue(migrated.balance("columbiat")==123 && migrated.balance("other")==0,"Legacy funds duplicated");h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void recipeDatapackAndNetworkCounts(GameTestHelper h) {
        var manager=h.getLevel().getRecipeManager();
        var data=manager.getAllRecipesFor(StationSupplyRecipe.TYPE.get().type());
        h.assertTrue(data.stream().anyMatch(row->row.getId().equals(new ResourceLocation("frostedheart","station_supplies/basic"))),"Data pack recipe not loaded");
        String json="{\"station\":\"columbiat\",\"price\":20,\"stock\":3,\"contents\":[{\"id\":\"minecraft:bread\",\"Count\":8},{\"id\":\"minecraft:torch\",\"Count\":16}]}";
        var parsed=StationSupplyRecipe.TYPE.get().fromJson(ID,JsonParser.parseString(json).getAsJsonObject());
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try {
            StationSupplyRecipe.TYPE.get().toNetwork(b,parsed);var copy=StationSupplyRecipe.TYPE.get().fromNetwork(ID,b);
            h.assertTrue(copy.getData().price()==20 && copy.getData().contents().size()==2 && copy.getData().contents().get(1).getCount()==16,"Recipe sync changed bundle");
        } finally { b.release(); }
        var holder=new TeamDataHolder(UUID.randomUUID(),null);
        var snapshot=new StationSupplySnapshotPacket("columbiat",StationCreditSyncPacket.capture(holder),List.of(new StationSupplyOffer(ID,20,3,List.of(new ItemStack(Items.COBBLESTONE,200)))));
        var first=new FriendlyByteBuf(Unpooled.buffer());var second=new FriendlyByteBuf(Unpooled.buffer());
        try {
            snapshot.encode(first);
            FriendlyByteBuf copy=new FriendlyByteBuf(first.copy());
            try { new StationSupplySnapshotPacket(copy).encode(second); } finally { copy.release(); }
            h.assertTrue(io.netty.buffer.ByteBufUtil.equals(first,second),"Large stack count truncated in shop sync");
        } finally { first.release();second.release(); }
        h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void queuedMetadataAndLargeStackSplitting(GameTestHelper h) {
        var queue=new StationAirdropQueue();var tagged=new ItemStack(Items.BREAD,8);tagged.getOrCreateTag().putString("supply","special");
        var wallet=new StationCredits();wallet.deposit("columbiat",100);
        var pack=recipe("columbiat",5,3,new ItemStack(Items.COBBLESTONE,200),tagged);
        h.assertTrue(StationSupplyService.purchase(wallet,queue,UUID.randomUUID(),ID,pack)==StationSupplyService.Result.SUCCESS,"Queued purchase failed");
        var items=queue.first().contents();
        h.assertTrue(items.stream().filter(item->item.is(Items.COBBLESTONE)).mapToInt(ItemStack::getCount).sum()==200,"Large quantity lost");
        h.assertTrue(items.stream().allMatch(item->item.getCount()<=item.getMaxStackSize()),"Oversized saved stack");
        h.assertTrue(items.stream().anyMatch(item->item.hasTag() && "special".equals(item.getTag().getString("supply")) && item.getCount()==8),"Bundle metadata lost");h.succeed();
    }
}
