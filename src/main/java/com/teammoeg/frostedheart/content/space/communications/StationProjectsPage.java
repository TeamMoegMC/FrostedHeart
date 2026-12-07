package com.teammoeg.frostedheart.content.space.communications;

import java.util.*;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.frostedheart.content.space.station.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Owned-station upgrade catalogue with explicit costs, locked reasons and cancellable project orders. */
public final class StationProjectsPage implements TabletPage {
    private final String stationId;private final TabletPage previous;private int refresh,page;private long revision=-1;
    public StationProjectsPage(String stationId,TabletPage previous){this.stationId=stationId;this.previous=previous;}
    @Override public String id(){return "station_projects";}
    @Override public UILayer createContent(RadioTabletScreen shell){return new Content(shell);}
    private final class Content extends UILayer {
        private final RadioTabletScreen shell;Content(RadioTabletScreen shell){super(shell);this.shell=shell;}
        @Override public void alignWidgets(){}
        @Override public void tick(){super.tick();if(refresh--<=0){StationPlanClient.action(stationId,"view","",0,0);refresh=39;}if(revision!=StationPlanClient.revision()){revision=StationPlanClient.revision();shell.refreshElements();}}
        private RadioButton button(int x,int y,int w,Component label,Runnable run){RadioButton b=new RadioButton(this,label,false,run);b.setPosAndSize(x,y,w,22);add(b);return b;}
        private List<StationProject> next(){SpaceStation s=StationPlanClient.station(stationId);if(s==null)return List.of();return StationPlanClient.projects().stream().filter(p->p.tier()==s.projectTier(p.id().toString())+1).sorted(Comparator.comparing(StationProject::key)).toList();}
        @Override public void addUIElements(){
            button(0,0,40,Component.literal("<"),()->shell.showPage(previous));SpaceStation s=StationPlanClient.station(stationId);if(s==null)return;
            var next=next();page=Math.min(page,Math.max(0,(next.size()-1)/3));
            for(int i=page*3;i<Math.min(next.size(),page*3+3);i++){StationProject project=next.get(i);int row=i%3;
                button(386,43+row*48,170,Component.translatable("space_station.ui.start_project"),()->StationPlanClient.action(stationId,"project",project.key(),0,0)).setEnabled(s.canStartProject(project).equals("ok"));}
            if(next.size()>3){button(2,192,32,Component.literal("<"),()->{page=Math.max(0,page-1);shell.refreshElements();});button(526,192,32,Component.literal(">"),()->{page++;shell.refreshElements();});}
            for(int i=0;i<s.projectQueue().size();i++){var order=s.projectQueue().get(i);button(0,202+i*24,558,Component.translatable(order.project.translationKey()).append(" T"+order.project.tier()+" / "+order.remaining()).append(Component.translatable("space_station.ui.cancel_project")),()->StationPlanClient.action(stationId,"cancel_project",order.id.toString(),0,0));}
        }
        @Override public void drawBackground(GuiGraphics g,int x,int y,int w,int h,RenderingHint hint){
            g.fill(x-4,y-4,x+564,y+256,0xff07131e);SpaceStation s=StationPlanClient.station(stationId);
            g.drawString(getFont(),Component.translatable("space_station.ui.projects"),x+55,y+7,0xffc7e9e4,false);if(s==null)return;
            g.drawString(getFont(),Component.translatable("space_station.ui.rings",s.unlockedLayers(),s.getLayout().layerCount()),x+350,y+7,0xffa0c5bc,false);
            var next=next();for(int i=page*3;i<Math.min(next.size(),page*3+3);i++){var project=next.get(i);int yy=y+37+(i%3)*48;
                g.fill(x,yy,x+560,yy+43,0xff0c202d);g.drawString(getFont(),Component.translatable(project.translationKey()).append(" T"+project.tier()),x+6,yy+4,0xffc7dedc,false);
                StringBuilder costs=new StringBuilder();project.materials().forEach((r,n)->costs.append(Component.translatable("space_station.resource."+r.name().toLowerCase(Locale.ROOT)).getString()).append(' ').append(n).append("  "));
                g.drawString(getFont(),getFont().plainSubstrByWidth(costs.toString(),370),x+6,yy+16,0xff93afb8,false);
                g.drawString(getFont(),Component.translatable("space_station.ui.project_terms",project.research(),project.days()).append(" / ").append(Component.translatable("space_station.ui.reason."+s.canStartProject(project))),x+6,yy+29,0xffa4b999,false);
            }
            if(next.isEmpty())g.drawString(getFont(),Component.translatable("space_station.ui.all_projects_complete"),x+5,y+45,0xffa4b999,false);
            if(!StationPlanClient.feedback().equals("ok"))g.drawString(getFont(),Component.translatable("space_station.ui.reason."+StationPlanClient.feedback()),x+5,y+197,0xffdf9e7d,false);
        }
    }
}
