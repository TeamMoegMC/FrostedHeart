package com.teammoeg.frostedheart.content.space.station;

import java.util.*;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.space.communications.StationCreditClient;
import net.minecraft.network.Connection;
import net.minecraft.nbt.CompoundTag;

/** Connection-scoped snapshots; only the server mutates live simulation state. */
public final class StationPlanClient {
    private static Connection origin;private static UUID team;
    private static final Map<String,SpaceStation> states=new HashMap<>();
    private static Map<String,SectionDefinition> catalogue=Map.of();
    private static Map<String,String> names=Map.of();
    private static Map<String,StationProject> projects=Map.of();
    private static StationWarehouse warehouse=new StationWarehouse();
    private static String feedback="ok";private static long revision;
    private StationPlanClient(){}
    public static void reset(){origin=null;team=null;states.clear();catalogue=Map.of();names=Map.of();projects=Map.of();warehouse=new StationWarehouse();revision++;}
    public static void install(Connection connection,String id,UUID owner,CompoundTag n,CompoundTag shared,List<SectionDefinition> ds,List<StationProject> ps,String result){
        if(!StationCreditClient.isCurrent(connection))return;
        if(origin!=connection || !Objects.equals(team,owner))reset();origin=connection;team=owner;
        Map<String,String> own=new LinkedHashMap<>();CompoundTag directory=shared.getCompound("stations");for(String key:directory.getAllKeys())own.put(key,directory.getString(key));names=Collections.unmodifiableMap(own);
        states.keySet().removeIf(key->!names.containsKey(key));warehouse=StationWarehouse.load(shared.getCompound("warehouse"));
        Map<String,StationProject> projectMap=new TreeMap<>();ps.forEach(p->projectMap.put(p.key(),p));projects=Map.copyOf(projectMap);
        if(n.contains("radius"))states.put(id,SpaceStation.load(n));Map<String,SectionDefinition> map=new TreeMap<>();ds.forEach(d->map.put(d.key(),d));catalogue=Map.copyOf(map);feedback=result;revision++;
    }
    public static SpaceStation station(String id){return origin!=null && StationCreditClient.isCurrent(origin)?states.get(id):null;}
    public static Map<String,String> names(){return names;}
    public static StationWarehouse warehouse(){return warehouse;}
    public static Collection<StationProject> projects(){return projects.values();}
    public static StationProject project(String key){return projects.get(key);}
    public static Collection<SectionDefinition> catalogue(){return catalogue.values();}
    public static SectionDefinition definition(String key){return catalogue.get(key);}
    public static String feedback(){return feedback;}
    public static long revision(){return revision;}
    public static void action(String id,String action,String key,int layer,int index){FHNetwork.INSTANCE.sendToServer(new StationPlanRequestPacket(id,action,key,layer,index));}
}
