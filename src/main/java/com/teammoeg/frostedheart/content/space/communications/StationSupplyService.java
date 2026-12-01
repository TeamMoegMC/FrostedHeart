package com.teammoeg.frostedheart.content.space.communications;

import java.util.List;
import java.util.Comparator;
import java.util.ArrayList;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.FHNetwork;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Recipe-backed supply purchases; queued delivery and station accounting commit on the server thread. */
public final class StationSupplyService {
    public enum Result { SUCCESS, UNAVAILABLE, FUNDS, STOCK }
    private StationSupplyService() {}
    public static void handle(ServerPlayer player,String station,ResourceLocation purchase) {
        var contact=StationDirectory.find(station);
        var team=CTeamDataManager.get(player);
        StationCredits wallet=team==null?null:StationCreditService.wallet(team);
        com.teammoeg.frostedheart.content.space.airdrop.StationAirdropQueue queue=team==null?null:team.getData(com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes.AIRDROP_QUEUE);
        if(team!=null && team.getOptional(com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes.AIRDROP_QUEUE).orElse(null)!=queue)queue=null;
        boolean reachable=contact.isPresent() && contact.get().reachable() && wallet!=null && queue!=null;
        var recipes=player.serverLevel().getRecipeManager().getAllRecipesFor(StationSupplyRecipe.TYPE.get().type()).stream()
            .filter(recipe->recipe.getData().station().equals(station)).sorted(Comparator.comparing(recipe->recipe.getId().toString())).toList();
        if(purchase!=null) {
            var recipe=recipes.stream().filter(row->row.getId().equals(purchase)).findFirst();
            Result result=!reachable || recipe.isEmpty()?Result.UNAVAILABLE:purchase(wallet,queue,player.getUUID(),purchase,recipe.get().getData());
            if(result==Result.SUCCESS) {
                StationCreditService.broadcast(team);
                player.sendSystemMessage(Component.translatable("gui.frostedheart.radio.airdrop.queued"));
            } else player.displayClientMessage(Component.translatable("gui.frostedheart.radio.purchase_error."+result.name().toLowerCase(java.util.Locale.ROOT)),true);
        }
        // Rebuild from the current recipes after each transaction; reloading recipes never resets purchase counts.
        List<StationSupplyOffer> offers=new ArrayList<>();
        if(reachable) for(var recipe:recipes) {
            StationSupplyRecipe data=recipe.getData();
            offers.add(new StationSupplyOffer(recipe.getId(),data.price(),wallet.remaining(station,recipe.getId().toString(),data.stock()),data.contents()));
        }
        FHNetwork.INSTANCE.sendPlayer(player,new StationSupplySnapshotPacket(station,StationCreditSyncPacket.capture(team),offers));
    }
    /** Commit payment, quota and frozen queued cargo together on the server thread; player inventory is untouched. */
    static Result purchase(StationCredits wallet,com.teammoeg.frostedheart.content.space.airdrop.StationAirdropQueue queue,
                           java.util.UUID buyer,ResourceLocation id,StationSupplyRecipe recipe) {
        if(wallet.balance(recipe.station())<recipe.price())return Result.FUNDS;
        if(wallet.remaining(recipe.station(),id.toString(),recipe.stock())<=0)return Result.STOCK;
        if(!wallet.purchase(recipe.station(),id.toString(),recipe.price(),recipe.stock()))return Result.UNAVAILABLE;
        queue.enqueue(buyer,recipe.station(),recipe.contents());return Result.SUCCESS;
    }
}
