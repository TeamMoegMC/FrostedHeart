package com.teammoeg.frostedheart.content.space.station;

import java.util.*;
import com.mojang.serialization.Codec;
import com.teammoeg.chorda.dataholders.PersistentComponent;
import net.minecraft.nbt.CompoundTag;

/** Player-created team stations are separate from NPC contacts; all members share the unplaced warehouse. */
public final class TeamStations implements PersistentComponent {
    public static final Codec<TeamStations> CODEC=CompoundTag.CODEC.xmap(TeamStations::load,TeamStations::save);
    private final Map<String,SpaceStation> stations=new LinkedHashMap<>();
    private StationWarehouse warehouse=new StationWarehouse();
    private Runnable changed=()->{};
    public TeamStations(){}
    public SpaceStation existing(String id){return stations.get(id);}
    public Map<String,SpaceStation> stations(){return Collections.unmodifiableMap(stations);}
    public StationWarehouse warehouse(){return warehouse;}
    /** Creating a station consumes exactly one purchased frame; reading an NPC contact never creates a station. */
    public String create(String name){
        String clean=cleanName(name);if(clean==null || warehouse.frames()<1)return null;
        SpaceStation station=SpaceStation.starter();station.rename(clean);
        if(!warehouse.consumeFrame())return null;String id=UUID.randomUUID().toString();stations.put(id,station);changed.run();return id;
    }
    public boolean rename(String id,String name){SpaceStation station=stations.get(id);String clean=cleanName(name);if(station==null || clean==null)return false;station.rename(clean);changed.run();return true;}
    private static String cleanName(String name){if(name==null)return null;String value=name.strip();return value.isEmpty() || value.length()>40 || value.codePoints().anyMatch(Character::isISOControl)?null:value;}
    public void changed(){changed.run();}
    public void tick(long tick){for(SpaceStation s:stations.values()){int day=s.day();s.tick(tick);if(s.day()!=day)changed.run();}}
    @Override public void setPersistenceListener(Runnable listener){changed=listener==null?()->{}:listener;}
    /** Summary sent to the terminal contains names and the shared warehouse, not every station's full simulation. */
    public CompoundTag summary(){CompoundTag n=new CompoundTag(),names=new CompoundTag();stations.forEach((id,s)->names.putString(id,s.name()));n.put("stations",names);n.put("warehouse",warehouse.save());return n;}
    public CompoundTag save(){CompoundTag n=new CompoundTag(),saved=new CompoundTag();stations.forEach((id,s)->saved.put(id,s.save()));n.put("stations",saved);n.put("warehouse",warehouse.save());return n;}
    public static TeamStations load(CompoundTag n){
        TeamStations data=new TeamStations();boolean legacy=!n.contains("stations");CompoundTag saved=legacy?n:n.getCompound("stations");
        for(String old:saved.getAllKeys()){
            SpaceStation station=SpaceStation.load(saved.getCompound(old));String id=old;
            // Preserve earlier development saves as owned stations without retaining an editable NPC identifier.
            if(legacy){id=UUID.nameUUIDFromBytes(("legacy-station:"+old).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();station.rename("Legacy "+old);}
            data.stations.put(id,station);
        }
        data.warehouse=StationWarehouse.load(n.getCompound("warehouse"));return data;
    }
}
