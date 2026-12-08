package com.teammoeg.frostedheart.content.space.station;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Settles already-created stations even while every terminal is closed. */
@Mod.EventBusSubscriber(modid=FHMain.MODID)
public final class StationRuntime {
    private StationRuntime(){}
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END || CTeamDataManager.INSTANCE==null)return;
        long now=CTeamDataManager.INSTANCE.server().overworld().getGameTime();if(now%20!=0)return;
        CTeamDataManager.INSTANCE.forAllData(FHSpecialDataTypes.STATIONS,(data,team)->{
            data.tick(now);
            data.stations().forEach((id,station)->{
                if(station.statistic("observation")>0 && station.day()>0 && station.day()%5==0 && station.surveyDay()!=station.day()){
                    var level=CTeamDataManager.INSTANCE.server().overworld();
                    station.recordSurvey(level.isThundering()?"thunder":level.isRaining()?"rain":"clear");data.changed();
                }
                // Expose durable team intelligence to existing scenario variables for every online member.
                team.forEachOnline(player->{
                    var conductor=com.teammoeg.frostedheart.content.scenario.FHScenario.getNullable(player);
                    if(conductor!=null){var vars=conductor.getContext().getVarData();String root="station."+id+".";
                        vars.setPathNumber(root+"surveyed_region",station.surveyedRegion());vars.setPathNumber(root+"intelligence",station.stock(SpaceResource.INTELLIGENCE));
                        vars.setPathNumber(root+"intel_range",station.statistic("intel_range"));vars.setPathString(root+"weather",station.observedWeather());}
                });
            });
        });
    }
}
