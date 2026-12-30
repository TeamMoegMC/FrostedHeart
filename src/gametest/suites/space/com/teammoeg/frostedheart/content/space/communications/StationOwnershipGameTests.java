package com.teammoeg.frostedheart.content.space.communications;

import java.util.*;
import com.mojang.authlib.GameProfile;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.space.airdrop.StationAirdropQueue;
import com.teammoeg.frostedheart.content.space.station.*;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.network.*;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraftforge.gametest.*;

/** End-to-end ownership, warehouse purchases, project progression and persistence. */
@GameTestHolder("frostedheart_station_ownership")
@PrefixGameTestTemplate(false)
public final class StationOwnershipGameTests {
    private static final ResourceLocation ORDER=new ResourceLocation("frostedheart","ownership_test");
    private static SpaceStation bare(boolean allRings){SpaceStation s=new SpaceStation(StationShape.playerStation());if(allRings){var n=s.save();n.putInt("unlockedLayers",3);s=SpaceStation.load(n);}return s;}
    private static SectionDefinition room(String id){return SectionDefinitions.get("frostedheart:"+id+"@1");}
    private static void add(SpaceStation s,String type,int layer,int slot){if(!s.place(new StationSection(room(type),s.getLayout().slot(layer,slot))))throw new IllegalStateException(type);}
    @GameTest(template="empty") public static void reducedDensityKeepsLegacySeamLayout(GameTestHelper h){
        SpaceStation fresh=SpaceStation.starter();int[] expected={16,23,29};
        for(int layer=0;layer<3;layer++)h.assertTrue(fresh.getLayout().sectionCount(layer)==expected[layer],"Wrong reduced ring count: "+layer);
        h.assertTrue(fresh.getLayout().sectionCount()==68 && fresh.remainingSlots()==5 && fresh.unlockedLayers()==1,"New station footprint or initial ring changed incorrectly");
        SpaceStation old=new SpaceStation(StationShape.of(64,3,24,16));StationSlot seam=old.getLayout().slot(0,24);
        h.assertTrue(old.place(new StationSection(room("habitat"),seam)),"Legacy seam fixture overlap");
        SpaceStation restored=SpaceStation.load(old.save());int[] legacy={25,34,43};
        for(int layer=0;layer<3;layer++)h.assertTrue(restored.getLayout().sectionCount(layer)==legacy[layer],"Legacy save geometry was reduced");
        h.assertTrue(restored.sectionAt(restored.getLayout().slot(0,24).anchor()).orElseThrow()==restored.sectionAt(restored.getLayout().slot(0,0).anchor()).orElseThrow(),"Legacy cross-seam room lost footprint");h.succeed();
    }
    @GameTest(template="empty") public static void purchaseWarehouseCargoAndAtomicFailure(GameTestHelper h){
        var data=new TeamStations();var wallet=new StationCredits();var queue=new StationAirdropQueue();wallet.deposit("columbiat",500);
        var pack=new StationSupplyRecipe("columbiat",100,1,List.of(new ItemStack(Items.BREAD,8)),Map.of("frostedheart:habitat@1",2),4,1);
        h.assertTrue(StationSupplyService.purchase(wallet,queue,data.warehouse(),UUID.randomUUID(),ORDER,pack)==StationSupplyService.Result.SUCCESS,"Mixed purchase failed");
        h.assertTrue(wallet.balance("columbiat")==400 && data.warehouse().frames()==1 && data.warehouse().people()==4 && data.warehouse().batches().get(0).count()==2,"Warehouse receipt or payment incorrect");
        h.assertTrue(queue.first().contents().size()==1 && queue.first().contents().get(0).getCount()==8,"Non-item cargo entered airdrop or items lost");
        h.assertTrue(StationSupplyService.purchase(wallet,queue,data.warehouse(),UUID.randomUUID(),ORDER,pack)==StationSupplyService.Result.STOCK,"Purchase quota ignored");
        var invalid=new StationSupplyRecipe("columbiat",10,2,List.of(),Map.of("missing:type@1",1),0,0);long balance=wallet.balance("columbiat");
        h.assertTrue(StationSupplyService.purchase(wallet,queue,data.warehouse(),UUID.randomUUID(),new ResourceLocation("test","invalid"),invalid)==StationSupplyService.Result.UNAVAILABLE && wallet.balance("columbiat")==balance,"Invalid prefab spent currency");
        h.assertTrue(wallet.remaining("columbiat","test:invalid",2)==2,"Invalid prefab spent quota");h.succeed();
    }
    @GameTest(template="empty") public static void creationConsumesFrameAndRenameKeepsIdentity(GameTestHelper h){
        var data=new TeamStations();h.assertTrue(data.stations().isEmpty() && data.create("No frame")==null,"Station was created for free");
        data.warehouse().receive(Map.of(),2,0);h.assertTrue(data.create("  ")==null && data.warehouse().frames()==2,"Invalid name consumed a frame");
        String id=data.create("曙光站");h.assertTrue(id!=null && !id.equals("columbiat") && data.warehouse().frames()==1,"Creation did not consume exactly one frame");
        var station=data.existing(id);h.assertTrue(station.name().equals("曙光站") && station.unlockedLayers()==1 && station.sections().stream().allMatch(s->s.getSlot().layer()==0),"New station contains locked outer rooms");
        h.assertTrue(data.rename(id,"晨星站") && data.existing(id)==station && data.warehouse().frames()==1,"Rename replaced identity or spent a frame");
        h.assertTrue(!data.rename("columbiat","NPC edit") && data.existing("columbiat")==null,"NPC contact became editable");
        h.assertTrue(!data.rename(id,"\n") && station.name().equals("晨星站"),"Invalid rename changed the station");h.succeed();
    }
    @GameTest(template="empty") public static void prefabDeploymentIsAtomicAndRespectsLockedRings(GameTestHelper h){
        var warehouse=new StationWarehouse();warehouse.receive(Map.of("frostedheart:habitat@3",2),0,0);var batch=warehouse.batches().get(0);SpaceStation s=bare(false);
        var seam=s.getLayout().slot(0,s.getLayout().sectionCount(0)-1);
        h.assertTrue(warehouse.deploy(s,batch.id(),seam).equals("ok"),"Purchased high-tier prefab could not deploy across seam");
        h.assertTrue(s.stock(SpaceResource.METAL)==0 && s.getConstructions().isEmpty() && warehouse.batch(batch.id()).count()==1,"Prefab charged construction materials or time");
        h.assertTrue(warehouse.deploy(s,batch.id(),seam).equals("occupied") && warehouse.batch(batch.id()).count()==1,"Overlap consumed prefab");
        h.assertTrue(warehouse.deploy(s,batch.id(),s.getLayout().slot(1,0)).equals("ring_locked") && warehouse.batch(batch.id()).count()==1,"Locked ring consumed prefab");
        h.assertTrue(warehouse.deploy(s,batch.id(),s.getLayout().slot(0,4)).equals("ok") && warehouse.batch(batch.id())==null,"Second prefab did not consume exactly once");
        h.assertTrue(warehouse.deploy(s,batch.id(),s.getLayout().slot(0,8)).equals("prefab_missing") && s.sectionCount()==2,"Replayed deployment duplicated a room");h.succeed();
    }
    @GameTest(template="empty") public static void projectsUnlockOneRingAtATimeAndPersist(GameTestHelper h){
        SpaceStation s=bare(false);s.deposit(SpaceResource.METAL,500);s.deposit(SpaceResource.COMPONENT,300);s.deposit(SpaceResource.EQUIPMENT,20);s.deposit(SpaceResource.RESEARCH,1000);
        StationProject first=StationProjects.get("frostedheart:ring_expansion@1"),second=StationProjects.get("frostedheart:ring_expansion@2");
        h.assertTrue(s.canBuild(room("dormitory"),s.getLayout().slot(1,0),false).equals("ring_locked"),"Building bypassed locked ring");
        h.assertTrue(!s.place(new StationSection(room("dormitory"),s.getLayout().slot(1,0))),"Low-level placement bypassed locked ring");
        h.assertTrue(s.startProject(second).equals("invalid_upgrade") && s.startProject(first).equals("ok"),"Project levels can be skipped");
        h.assertTrue(s.startProject(first).equals("project_reserved") && s.stock(SpaceResource.METAL)==440,"Repeated project spent materials");
        s.work(1);h.assertTrue(s.unlockedLayers()==1,"Ring unlocked before completion");CompoundTag saved=s.save();s=SpaceStation.load(saved);h.assertTrue(s.save().equals(saved),"Queued project lost state on save");
        s.work(2);h.assertTrue(s.unlockedLayers()==2 && s.projectTier(first.id().toString())==1,"First project did not unlock exactly one ring");
        h.assertTrue(s.startProject(second).equals("ok"),"Second ring project unavailable");for(int i=0;i<second.days();i++)s.work(3+i);
        h.assertTrue(s.unlockedLayers()==3 && s.remainingSlots()==s.getLayout().sectionCount(),"Final ring not fully available");
        var solar=StationProjects.get("frostedheart:external_solar@1");h.assertTrue(s.startProject(solar).equals("ok"),"Solar project unavailable");
        var order=s.projectQueue().get(0);long metal=s.stock(SpaceResource.METAL);h.assertTrue(s.cancelProject(order.id) && s.stock(SpaceResource.METAL)==metal+40,"Cancel failed to refund project");
        s.startProject(solar);for(int i=0;i<solar.days();i++)s.work(10+i);h.assertTrue(s.projectEffect("power")==80 && s.stock(SpaceResource.ELECTRIC)==80,"External solar not producing power");h.succeed();
    }
    @GameTest(template="empty") public static void purchasedPopulationRequiresTransportBedsAndSupplies(GameTestHelper h){
        SpaceStation s=bare(true);add(s,"habitat",0,0);add(s,"spaceport",2,0);add(s,"solar_array",2,4);
        for(var r:List.of(SpaceResource.FOODS,SpaceResource.WATER,SpaceResource.OXYGEN,SpaceResource.ELECTRIC))s.deposit(r,100);s.work(1);
        var warehouse=new StationWarehouse();warehouse.receive(Map.of(),0,5);
        h.assertTrue(warehouse.deployPeople(s,2).equals("ok") && s.population()==10 && warehouse.people()==3,"Crew deployment failed");
        h.assertTrue(warehouse.deployPeople(s,2).equals("ok") && s.population()==12 && warehouse.people()==1,"Crew count not conserved");
        h.assertTrue(warehouse.deployPeople(s,1).equals("passengers_required") && warehouse.people()==1,"Daily passenger throughput ignored");
        s=SpaceStation.load(s.save());h.assertTrue(warehouse.deployPeople(s,1).equals("passengers_required"),"Reload reset passenger quota");
        s.work(2);long food=s.stock(SpaceResource.FOODS);s.getResources().put(SpaceResource.WATER,0L);
        h.assertTrue(warehouse.deployPeople(s,1).equals("inputs_required") && warehouse.people()==1 && s.stock(SpaceResource.FOODS)==food,"Failed transfer consumed passengers or food");
        s.deposit(SpaceResource.WATER,20);h.assertTrue(warehouse.deployPeople(s,1).equals("ok") && s.population()==13,"Crew did not deploy after supplies restored");h.succeed();
    }
    @GameTest(template="empty") public static void warehouseAndLegacyTeamSaveRemainIndependent(GameTestHelper h){
        var data=new TeamStations();data.warehouse().receive(Map.of("frostedheart:greenhouse@1",2),2,6);String id=data.create("Persistent station");var saved=data.save();var restored=TeamStations.load(saved);
        h.assertTrue(restored.save().equals(saved) && restored.existing(id).name().equals("Persistent station"),"Team warehouse or station name lost");
        h.assertTrue(new TeamStations().warehouse().frames()==0,"Inventory leaked between teams");
        CompoundTag legacy=new CompoundTag(),old=bare(true).save();old.remove("unlockedLayers");old.remove("name");legacy.put("columbiat",old);var migrated=TeamStations.load(legacy);
        h.assertTrue(migrated.existing("columbiat")==null && migrated.stations().size()==1 && migrated.stations().values().iterator().next().unlockedLayers()==3,"Legacy migration lost geometry or retained NPC editing");
        h.assertTrue(restored.warehouse().batches().get(0).definition().json().equals(data.warehouse().batches().get(0).definition().json()),"Purchased prefab specification changed on save");h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=200) public static void realPlayerRequestsCannotModifyNpcOrAnotherTeam(GameTestHelper h){
        var server=h.getLevel().getServer();var player=new ServerPlayer(server,h.getLevel(),new GameProfile(UUID.randomUUID(),"station-owner"));
        var connection=new Connection(PacketFlow.SERVERBOUND);var channel=new EmbeddedChannel(connection);connection.setProtocol(ConnectionProtocol.PLAY);
        Runnable cleanup=()->{if(server.getPlayerList().getPlayers().contains(player))server.getPlayerList().remove(player);channel.finishAndReleaseAll();};
        try{server.getPlayerList().placeNewPlayer(connection,player);var team=CTeamDataManager.get(player);team.getData(FHSpecialDataTypes.STATIONS);
            h.runAfterDelay(40,()->{try{
                var data=team.getData(FHSpecialDataTypes.STATIONS);data.warehouse().receive(Map.of(),1,0);
                StationPlanService.handle(player,"columbiat","view","",0,0);
                StationPlanService.handle(player,"columbiat","rename","Not an NPC",0,0);h.assertTrue(data.stations().isEmpty(),"Viewing NPC created an owned station");
                StationPlanService.handle(player,"","create","Player station",0,0);h.assertTrue(data.stations().size()==1 && data.warehouse().frames()==0,"Server creation intent failed");
                String id=data.stations().keySet().iterator().next();StationPlanService.handle(player,id,"rename","Renamed station",0,0);h.assertTrue(data.existing(id).name().equals("Renamed station"),"Server rename failed");
                var other=new TeamStations();other.warehouse().receive(Map.of(),1,0);String foreign=other.create("Foreign");StationPlanService.handle(player,foreign,"rename","Wrong owner",0,0);h.assertTrue(other.existing(foreign).name().equals("Foreign"),"Request modified another team's station");h.succeed();
            }finally{cleanup.run();}});
        }catch(RuntimeException failure){cleanup.run();throw failure;}
    }
    @GameTest(template="empty") public static void newRecipePayloadsAndSnapshotsRoundTrip(GameTestHelper h){
        var recipes=h.getLevel().getRecipeManager().getAllRecipesFor(StationSupplyRecipe.TYPE.get().type());
        h.assertTrue(recipes.stream().anyMatch(r->r.getData().stationFrames()==1) && recipes.stream().anyMatch(r->r.getData().population()==4) && recipes.stream().filter(r->!r.getData().prefabs().isEmpty()).count()==30,"Default warehouse shop catalogue incomplete");
        var sample=new StationSupplyRecipe("columbiat",10,2,List.of(),Map.of("frostedheart:dormitory@1",2),4,1);var json=StationSupplyRecipe.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE,sample).getOrThrow(false,m->{});
        h.assertTrue(StationSupplyRecipe.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE,json).getOrThrow(false,m->{}).stationFrames()==1,"Recipe codec lost frames");
        var data=new TeamStations();data.warehouse().receive(sample.prefabs(),1,4);String id=data.create("Snapshot");
        var packet=new StationPlanSnapshotPacket(id,UUID.randomUUID(),data.existing(id).save(),data.summary(),SectionDefinitions.all(),StationProjects.all(),"ok");
        var a=new FriendlyByteBuf(Unpooled.buffer());var b=new FriendlyByteBuf(Unpooled.buffer());try{packet.encode(a);var copy=new FriendlyByteBuf(a.copy());try{new StationPlanSnapshotPacket(copy).encode(b);}finally{copy.release();}h.assertTrue(io.netty.buffer.ByteBufUtil.equals(a,b),"Plan snapshot changed warehouse or projects");}finally{a.release();b.release();}h.succeed();
    }
}
