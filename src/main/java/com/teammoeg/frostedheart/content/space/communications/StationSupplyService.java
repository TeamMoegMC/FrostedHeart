package com.teammoeg.frostedheart.content.space.communications;

import java.util.List;
import java.util.Comparator;
import java.util.ArrayList;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.space.station.*;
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
        var stationData=team==null?null:team.getData(com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes.STATIONS);
        if(team!=null && team.getOptional(com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes.STATIONS).orElse(null)!=stationData)stationData=null;
        double discount=stationData==null?0:stationData.stations().values().stream().mapToDouble(SpaceStation::discount).max().orElse(0);
        if(purchase!=null) {
            var recipe=recipes.stream().filter(row->row.getId().equals(purchase)).findFirst();
            Result result=!reachable || recipe.isEmpty() || stationData==null?Result.UNAVAILABLE:
                purchase(wallet,queue,stationData.warehouse(),player.getUUID(),purchase,discounted(recipe.get().getData(),discount));
            if(result==Result.SUCCESS) {
                stationData.changed();
                StationCreditService.broadcast(team);
                player.sendSystemMessage(Component.translatable(recipe.get().getData().hasWarehouseCargo()?"space_station.ui.warehouse_received":"gui.frostedheart.radio.airdrop.queued"));
            } else player.displayClientMessage(Component.translatable("gui.frostedheart.radio.purchase_error."+result.name().toLowerCase(java.util.Locale.ROOT)),true);
        }
        // Rebuild from the current recipes after each transaction; reloading recipes never resets purchase counts.
        List<StationSupplyOffer> offers=new ArrayList<>();
        if(reachable) for(var recipe:recipes) {
            StationSupplyRecipe data=discounted(recipe.getData(),discount);
            offers.add(new StationSupplyOffer(recipe.getId(),data.price(),wallet.remaining(station,recipe.getId().toString(),data.stock()),data.contents(),data.prefabs(),data.population(),data.stationFrames()));
        }
        FHNetwork.INSTANCE.sendPlayer(player,new StationSupplySnapshotPacket(station,StationCreditSyncPacket.capture(team),offers));
    }
    private static StationSupplyRecipe discounted(StationSupplyRecipe recipe,double discount){return new StationSupplyRecipe(recipe.station(),(long)Math.ceil(recipe.price()*(1-discount)),recipe.stock(),recipe.contents(),recipe.prefabs(),recipe.population(),recipe.stationFrames());}
    /** Commit payment, quota and frozen queued cargo together on the server thread; player inventory is untouched. */
    static Result purchase(StationCredits wallet,com.teammoeg.frostedheart.content.space.airdrop.StationAirdropQueue queue,
                           java.util.UUID buyer,ResourceLocation id,StationSupplyRecipe recipe) {
        return purchase(wallet,queue,null,buyer,id,recipe);
    }
    /** Validate every warehouse output before committing payment or quota; physical items alone enter the airdrop queue. */
    public static Result purchase(StationCredits wallet,com.teammoeg.frostedheart.content.space.airdrop.StationAirdropQueue queue,
            StationWarehouse warehouse,java.util.UUID buyer,ResourceLocation id,StationSupplyRecipe recipe){
        if(wallet.balance(recipe.station())<recipe.price())return Result.FUNDS;
        if(wallet.remaining(recipe.station(),id.toString(),recipe.stock())<=0)return Result.STOCK;
        if(recipe.hasWarehouseCargo() && (warehouse==null || !warehouse.canReceive(recipe.prefabs(),recipe.stationFrames(),recipe.population())))return Result.UNAVAILABLE;
        if(!wallet.purchase(recipe.station(),id.toString(),recipe.price(),recipe.stock()))return Result.UNAVAILABLE;
        if(recipe.hasWarehouseCargo())warehouse.receive(recipe.prefabs(),recipe.stationFrames(),recipe.population());
        if(!recipe.contents().isEmpty())queue.enqueue(buyer,recipe.station(),recipe.contents());return Result.SUCCESS;
    }
}
