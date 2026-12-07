package com.teammoeg.frostedheart.content.space.communications;

import java.util.*;
import java.util.function.Consumer;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.frostedheart.content.space.station.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Team-shared purchased inventory. Selecting a prefab returns to an owned station's plan for placement. */
public final class StationWarehousePage implements TabletPage {
    private final String stationId;private final TabletPage previous;private final Consumer<StationWarehouse.Batch> choose;
    private int page,refresh;private long revision=-1;
    public StationWarehousePage(String stationId,TabletPage previous,Consumer<StationWarehouse.Batch> choose){this.stationId=stationId;this.previous=previous;this.choose=choose;}
    @Override public String id(){return "station_warehouse";}
    @Override public UILayer createContent(RadioTabletScreen shell){return new Content(shell);}
    private final class Content extends UILayer {
        private final RadioTabletScreen shell;Content(RadioTabletScreen shell){super(shell);this.shell=shell;}
        @Override public void alignWidgets(){}
        @Override public void tick(){super.tick();if(refresh--<=0){StationPlanClient.action(stationId==null?"":stationId,stationId==null?"list":"view","",0,0);refresh=39;}if(revision!=StationPlanClient.revision()){revision=StationPlanClient.revision();shell.refreshElements();}}
        private RadioButton button(int x,int y,int w,Component label,Runnable run){RadioButton b=new RadioButton(this,label,false,run);b.setPosAndSize(x,y,w,22);add(b);return b;}
        @Override public void addUIElements(){
            button(0,0,40,Component.literal("<"),()->shell.showPage(previous));var batches=StationPlanClient.warehouse().batches();page=Math.min(page,Math.max(0,(batches.size()-1)/6));
            for(int i=page*6;i<Math.min(batches.size(),page*6+6);i++){
                var batch=batches.get(i);button(0,39+(i%6)*28,380,Component.translatable(batch.definition().translationKey()).append(" T"+batch.definition().tier()+" ×"+batch.count()),()->choose.accept(batch)).setEnabled(stationId!=null && StationPlanClient.names().containsKey(stationId));
            }
            if(batches.size()>6){button(0,220,40,Component.literal("<"),()->{page=Math.max(0,page-1);shell.refreshElements();});button(340,220,40,Component.literal(">"),()->{page++;shell.refreshElements();});}
            for(int i=0;i<2;i++){int count=i==0?1:4;button(397,116+i*29,161,Component.translatable("space_station.ui.deploy_people",count),()->StationPlanClient.action(stationId,"deploy_people","",0,count)).setEnabled(stationId!=null && StationPlanClient.warehouse().people()>=count);}
        }
        @Override public void drawBackground(GuiGraphics g,int x,int y,int w,int h,RenderingHint hint){
            g.fill(x-4,y-4,x+564,y+256,0xff07131e);g.fill(x+390,y+35,x+560,y+217,0xff0b1b27);
            g.drawString(getFont(),Component.translatable("space_station.ui.prefab_warehouse"),x+55,y+7,0xffc7e9e4,false);
            g.drawString(getFont(),Component.translatable("space_station.ui.frame_count",StationPlanClient.warehouse().frames()),x+398,y+45,0xff9fbec8,false);
            g.drawString(getFont(),Component.translatable("space_station.ui.people_count",StationPlanClient.warehouse().people()),x+398,y+65,0xff9fbec8,false);
            if(stationId!=null)g.drawString(getFont(),getFont().plainSubstrByWidth(StationPlanClient.names().getOrDefault(stationId,""),155),x+398,y+91,0xffd5e5bb,false);
            else g.drawString(getFont(),Component.translatable("space_station.ui.select_destination"),x+398,y+91,0xffd5b19c,false);
            var lines=getFont().split(Component.translatable("space_station.ui.warehouse_hint"),154);for(int i=0;i<lines.size();i++)g.drawString(getFont(),lines.get(i),x+398,y+181+i*10,0xff819fac,false);
            if(StationPlanClient.warehouse().batches().isEmpty())g.drawString(getFont(),Component.translatable("space_station.ui.no_prefabs"),x+5,y+50,0xff819fac,false);
            if(!StationPlanClient.feedback().equals("ok"))g.drawString(getFont(),Component.translatable("space_station.ui.reason."+StationPlanClient.feedback()),x+5,y+243,0xffdf9e7d,false);
        }
    }
}
