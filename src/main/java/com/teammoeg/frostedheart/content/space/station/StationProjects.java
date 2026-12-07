package com.teammoeg.frostedheart.content.space.station;

import java.util.*;
import com.google.gson.*;
import com.teammoeg.frostedheart.FHMain;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Datapack projects in data/<namespace>/station_projects/<id>.json. */
@Mod.EventBusSubscriber(modid=FHMain.MODID)
public final class StationProjects extends SimpleJsonResourceReloadListener {
    private static Map<String,StationProject> projects=Map.of();
    public StationProjects(){super(new Gson(),"station_projects");}
    @SubscribeEvent public static void register(AddReloadListenerEvent event){event.addListener(new StationProjects());}
    public static Collection<StationProject> all(){return projects.values();}
    public static StationProject get(String key){return projects.get(key);}
    @Override protected void apply(Map<ResourceLocation,JsonElement> files,ResourceManager resources,ProfilerFiller profiler){
        Map<String,StationProject> result=new TreeMap<>();files.forEach((id,j)->{try{int tier=0;for(JsonElement level:j.getAsJsonObject().getAsJsonArray("levels")){StationProject p=StationProject.parse(id,level.getAsJsonObject());if(p.tier()!=++tier)throw new IllegalArgumentException("Nonconsecutive tiers");result.put(p.key(),p);}}
            catch(RuntimeException ex){result.entrySet().removeIf(e->e.getValue().id().equals(id));FHMain.LOGGER.error("Cannot load station project {}",id,ex);}});projects=Collections.unmodifiableMap(result);
    }
}
