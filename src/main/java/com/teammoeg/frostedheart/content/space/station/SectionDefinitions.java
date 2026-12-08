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

/** Reloadable room catalogue at data/<namespace>/station_sections/<type>.json. */
@Mod.EventBusSubscriber(modid=FHMain.MODID)
public final class SectionDefinitions extends SimpleJsonResourceReloadListener {
    private static Map<String,SectionDefinition> definitions=Map.of();
    public SectionDefinitions(){super(new Gson(),"station_sections");}
    @SubscribeEvent public static void register(AddReloadListenerEvent event){event.addListener(new SectionDefinitions());}
    public static Collection<SectionDefinition> all(){return definitions.values();}
    public static SectionDefinition get(String key){return definitions.get(key);}
    @Override protected void apply(Map<ResourceLocation,JsonElement> files,ResourceManager manager,ProfilerFiller profiler){
        Map<String,SectionDefinition> result=new TreeMap<>();
        files.forEach((id,element)->{
            try{
                int slots=-1,previous=0;
                for(JsonElement level:element.getAsJsonObject().getAsJsonArray("levels")){
                    SectionDefinition d=SectionDefinition.parse(id,level.getAsJsonObject());
                    if(d.tier()!=previous+1 || slots!=-1 && slots!=d.slots())throw new IllegalArgumentException("Levels must be consecutive with identical footprints");
                    previous=d.tier();slots=d.slots();result.put(d.key(),d);
                }
            }catch(RuntimeException ex){result.entrySet().removeIf(e->e.getValue().id().equals(id));FHMain.LOGGER.error("Cannot load station section {}",id,ex);}
        });
        definitions=Collections.unmodifiableMap(result);
    }
}
