package com.teammoeg.frostedheart.content.space.station;

import java.util.*;
import com.google.gson.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;

/** One data-defined upgrade tier. Effects replace the previous tier of the same project. */
public record StationProject(ResourceLocation id,int tier,int days,long research,Map<SpaceResource,Long> materials,Map<String,Double> effects,String json) {
    public static StationProject parse(ResourceLocation id,JsonObject json){
        Map<SpaceResource,Long> costs=new EnumMap<>(SpaceResource.class);json.getAsJsonObject("materials").entrySet().forEach(e->costs.put(SpaceResource.valueOf(e.getKey().toUpperCase(Locale.ROOT)),e.getValue().getAsLong()));
        Map<String,Double> effects=new TreeMap<>();json.getAsJsonObject("effects").entrySet().forEach(e->effects.put(e.getKey(),e.getValue().getAsDouble()));
        int tier=json.get("tier").getAsInt(),days=json.get("days").getAsInt();long research=json.get("research").getAsLong();
        if(tier<1 || days<1 || research<0 || costs.values().stream().anyMatch(v->v<0) || effects.values().stream().anyMatch(v->!Double.isFinite(v) || v<0))throw new IllegalArgumentException("Invalid project "+id);
        return new StationProject(id,tier,days,research,Map.copyOf(costs),Map.copyOf(effects),json.toString());
    }
    public String key(){return id+"@"+tier;}
    public double effect(String key){return effects.getOrDefault(key,0D);}
    public String translationKey(){return "space_station.project."+id.getPath();}
    public CompoundTag save(){CompoundTag n=new CompoundTag();n.putString("id",id.toString());n.putString("definition",json);return n;}
    public static StationProject load(CompoundTag n){return parse(new ResourceLocation(n.getString("id")),JsonParser.parseString(n.getString("definition")).getAsJsonObject());}
}
