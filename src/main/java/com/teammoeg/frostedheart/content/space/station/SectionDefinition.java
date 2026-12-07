package com.teammoeg.frostedheart.content.space.station;

import java.util.*;
import com.google.gson.*;
import net.minecraft.resources.ResourceLocation;

/** Immutable datapack specification. Rates are units per station day, effects are interpreted by the shared simulation. */
public record SectionDefinition(ResourceLocation id, SectionType role, int tier, int slots, String ring,
        int days, int workers, long research, Map<SpaceResource,Long> capacity,
        Map<SpaceResource,Long> inputs, Map<SpaceResource,Long> outputs, Map<SpaceResource,Long> materials,
        Set<String> tags, List<String> requires, Map<String,Double> effects, String json) {
    /** Parses one tier; the source JSON is also retained in saves so removed datapacks do not destroy built rooms. */
    public static SectionDefinition parse(ResourceLocation id, JsonObject j) {
        int tier=integer(j,"tier",1), slots=integer(j,"slots",1), days=integer(j,"days",1), workers=integer(j,"workers",0);
        String ring=j.has("ring")?j.get("ring").getAsString():"any";
        if(tier<1 || slots<1 || days<1 || workers<0 || !Set.of("any","inner","outer").contains(ring))
            throw new IllegalArgumentException("Invalid tier, footprint, construction time, workers or ring: "+id);
        Map<String,Double> effects=new TreeMap<>();
        if(j.has("effects"))j.getAsJsonObject("effects").entrySet().forEach(e->{double v=e.getValue().getAsDouble();if(!Double.isFinite(v))throw new IllegalArgumentException("Nonfinite effect");effects.put(e.getKey(),v);});
        long research=j.has("research")?j.get("research").getAsLong():0;
        if(research<0)throw new IllegalArgumentException("Negative research");
        return new SectionDefinition(id,SectionType.valueOf(j.get("role").getAsString().toUpperCase(Locale.ROOT)),tier,slots,ring,
            days,workers,research,resources(j,"capacity"),resources(j,"inputs"),resources(j,"outputs"),resources(j,"materials"),
            Set.copyOf(strings(j,"tags")),List.copyOf(strings(j,"requires")),Map.copyOf(effects),j.toString());
    }
    private static int integer(JsonObject j,String key,int fallback){return j.has(key)?j.get(key).getAsInt():fallback;}
    private static List<String> strings(JsonObject j,String key){List<String> result=new ArrayList<>();if(j.has(key))j.getAsJsonArray(key).forEach(e->result.add(e.getAsString()));return result;}
    private static Map<SpaceResource,Long> resources(JsonObject j,String key){
        Map<SpaceResource,Long> result=new EnumMap<>(SpaceResource.class);
        if(j.has(key))j.getAsJsonObject(key).entrySet().forEach(e->{long n=e.getValue().getAsLong();if(n<0)throw new IllegalArgumentException("Negative resource: "+key);result.put(SpaceResource.valueOf(e.getKey().toUpperCase(Locale.ROOT)),n);});
        return Map.copyOf(result);
    }
    public double effect(String key){return effects.getOrDefault(key,0D);}
    public String key(){return id+"@"+tier;}
    public String translationKey(){return "space_station.room."+id.getPath();}
}
