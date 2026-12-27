package com.teammoeg.frostedheart.content.space.station;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import com.google.gson.JsonParser;

/** Team-wide unplaced station frames, prefab batches and passengers. Room specifications freeze at purchase. */
public final class StationWarehouse {
    public record Batch(UUID id,SectionDefinition definition,int count) {}
    private final Map<UUID,Batch> batches=new LinkedHashMap<>();
    private int frames,people;
    public int frames(){return frames;}
    public int people(){return people;}
    public List<Batch> batches(){return List.copyOf(batches.values());}
    public Batch batch(UUID id){return batches.get(id);}
    public boolean canReceive(Map<String,Integer> prefabs,int frames,int people){
        if(frames<0 || people<0 || frames>Integer.MAX_VALUE-this.frames || people>Integer.MAX_VALUE-this.people)return false;
        for(var e:prefabs.entrySet()){
            SectionDefinition d=SectionDefinitions.get(e.getKey());if(d==null || e.getValue()<1)return false;
            for(Batch b:batches.values())if(b.definition().key().equals(d.key()) && b.definition().json().equals(d.json()) && e.getValue()>Integer.MAX_VALUE-b.count())return false;
        }return true;
    }
    /** Called after all transaction preconditions have been checked on the server thread. */
    public void receive(Map<String,Integer> prefabs,int frames,int people){
        if(!canReceive(prefabs,frames,people))throw new IllegalArgumentException("Unavailable prefab shipment");
        this.frames+=frames;this.people+=people;
        prefabs.forEach((key,quantity)->{SectionDefinition d=SectionDefinitions.get(key);Batch previous=batches.values().stream().filter(b->b.definition().key().equals(key) && b.definition().json().equals(d.json())).findFirst().orElse(null);
            UUID id=previous==null?UUID.randomUUID():previous.id();batches.put(id,new Batch(id,d,quantity+(previous==null?0:previous.count())));});
    }
    boolean consumeFrame(){if(frames<=0)return false;frames--;return true;}
    public String deploy(SpaceStation station,UUID id,StationSlot slot){
        Batch b=batches.get(id);if(b==null)return "prefab_missing";
        String reason=station.canDeploy(b.definition(),slot);if(!reason.equals("ok"))return reason;
        if(!station.place(new StationSection(b.definition(),slot)))return "occupied";
        if(b.count()==1)batches.remove(id);else batches.put(id,new Batch(id,b.definition(),b.count()-1));return "ok";
    }
    public String deployPeople(SpaceStation station,int count){
        if(count<1 || people<count)return "people_missing";
        String reason=station.receivePeople(count);if(!reason.equals("ok"))return reason;people-=count;return "ok";
    }
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putInt("frames",frames);n.putInt("people",people);ListTag list=new ListTag();
        batches.values().forEach(b->{CompoundTag row=new CompoundTag();row.putUUID("batch",b.id());row.putString("id",b.definition().id().toString());row.putString("definition",b.definition().json());row.putInt("count",b.count());list.add(row);});n.put("batches",list);return n;
    }
    public static StationWarehouse load(CompoundTag n){
        StationWarehouse w=new StationWarehouse();w.frames=n.getInt("frames");w.people=n.getInt("people");ListTag rows=n.getList("batches",Tag.TAG_COMPOUND);
        for(int i=0;i<rows.size();i++){CompoundTag row=rows.getCompound(i);Batch b=new Batch(row.getUUID("batch"),SectionDefinition.parse(new ResourceLocation(row.getString("id")),JsonParser.parseString(row.getString("definition")).getAsJsonObject()),row.getInt("count"));w.batches.put(b.id(),b);}return w;
    }
}
