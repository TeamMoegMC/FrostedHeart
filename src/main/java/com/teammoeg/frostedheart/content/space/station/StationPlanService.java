package com.teammoeg.frostedheart.content.space.station;

import java.util.*;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.space.communications.*;
import net.minecraft.server.level.ServerPlayer;

/** Server-authoritative player station operations; NPC contact IDs are never editable station IDs. */
public final class StationPlanService {
    private StationPlanService(){}
    /** Current radio supplier for imports; its account remains separate from the owned station identity. */
    public static String supplier(){return StationDirectory.initialContacts().stream().filter(StationContact::reachable).map(StationContact::id).findFirst().orElse("");}
    public static long importPrice(SpaceResource r){return switch(r){case ICE,ORE,ORGANICS,WASTEWATER->1;case FOODS,WATER,OXYGEN,CARBON_DIOXIDE->2;case METAL,METAL_PARTS->4;case COMPONENT,FUEL_CELL->8;case EQUIPMENT,RARE_MATERIAL,NUCLEAR_CELL->20;case FUSION_CELL->60;default->0;};}
    public static void handle(ServerPlayer player,String id,String action,String key,int layer,int index){
        var team=CTeamDataManager.get(player);if(team==null)return;
        TeamStations data=team.getData(FHSpecialDataTypes.STATIONS);if(team.getOptional(FHSpecialDataTypes.STATIONS).orElse(null)!=data)return;
        SpaceStation station=data.existing(id);String result="ok";
        try{
            if(action.equals("create")){
                String created=data.create(key);if(created==null)result=data.warehouse().frames()<1?"frame_required":"invalid_name";
                else{id=created;station=data.existing(id);}
            }else if(action.equals("list")){
                // The summary is independent of any NPC or selected player station.
            }else if(StationDirectory.find(id).isPresent()){station=null;result="no_permission";}
            else if(station==null)result="unknown_station";
            else if(action.equals("rename"))result=data.rename(id,key)?"ok":"invalid_name";
            else if(action.equals("build") || action.equals("upgrade"))result=station.build(SectionDefinitions.get(key),station.getLayout().slot(layer,index),action.equals("upgrade"));
            else if(action.equals("deploy"))result=data.warehouse().deploy(station,UUID.fromString(key),station.getLayout().slot(layer,index));
            else if(action.equals("invite"))result=data.warehouse().deployPeople(station,1);
            else if(action.equals("deploy_people"))result=data.warehouse().deployPeople(station,index);
            else if(action.equals("project"))result=station.startProject(StationProjects.get(key));
            else if(action.equals("cancel_project"))result=station.cancelProject(UUID.fromString(key))?"ok":"unknown_order";
            else if(action.equals("cancel"))result=station.cancel(index)?"ok":"unknown_order";
            else if(action.equals("import")){
                SpaceResource resource=SpaceResource.valueOf(key);long amount=20;result=station.canImport(resource,amount);
                long price=(long)Math.ceil(importPrice(resource)*amount*(1-station.discount()));
                if(importPrice(resource)<=0)result="invalid_resource";
                if(result.equals("ok")){if(StationCreditService.withdraw(player,supplier(),price)){station.deposit(resource,amount);station.useCargo(amount);}else result="funds_required";}
            }else if(!action.equals("view")){
                StationSection room=(StationSection)station.sectionAt(station.getLayout().slot(layer,index).anchor()).orElse(null);
                if(room==null)result="unknown_room";
                else result=switch(action){case "repair"->station.repair(room)?"ok":"repair_required";case "toggle"->{room.toggle();yield "ok";}case "demolish"->station.demolish(room);default->"unknown_action";};
            }
        }catch(IllegalArgumentException|IndexOutOfBoundsException ex){result="invalid_action";}
        boolean mutation=!action.equals("view") && !action.equals("list");if(mutation)data.changed();
        var packet=new StationPlanSnapshotPacket(id,team.getId(),station==null?new net.minecraft.nbt.CompoundTag():station.save(),data.summary(),SectionDefinitions.all(),StationProjects.all(),result);
        if(mutation)team.sendToOnline(FHNetwork.INSTANCE,packet);else FHNetwork.INSTANCE.sendPlayer(player,packet);
    }
}
