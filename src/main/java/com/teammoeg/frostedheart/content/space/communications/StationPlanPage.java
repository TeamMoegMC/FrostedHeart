package com.teammoeg.frostedheart.content.space.communications;

import java.util.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.frostedheart.content.space.station.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;

/** Interactive annular room plan embedded in the radio terminal; no block menu or client simulation. */
public final class StationPlanPage implements TabletPage {
    private final String stationId;
    private UUID prefabBatch;
    private final TabletPage previous;
    private StationSlot target;
    private String blueprint;
    private StationSlot selected;
    private boolean menu,information=true,confirmDemolition;
    private int category,queuePage,resourcePage,infoPage,sidebar,menuPage;
    private SpaceResource importResource=SpaceResource.ICE;
    private int refresh;
    private long revision=-1;
    public StationPlanPage(String stationId,TabletPage previous){this.stationId=stationId;this.previous=previous;}
    public void selectPrefab(StationWarehouse.Batch batch){prefabBatch=batch.id();blueprint=batch.definition().key();selected=null;target=null;menu=false;information=true;infoPage=0;}
    @Override public String id(){return "station_plan";}
    @Override public UILayer createContent(RadioTabletScreen shell){return new Content(shell);}
    private static Component tr(String key,Object... args){return Component.translatable("space_station.ui."+key,args);}
    private static String text(String key,Object... args){return tr(key,args).getString();}
    private static String name(SectionDefinition d){return Component.translatable(d.translationKey()).getString();}
    private static String resource(SpaceResource r){return Component.translatable("space_station.resource."+r.name().toLowerCase(Locale.ROOT)).getString();}
    private static int color(SectionType role){return switch(role){case RESIDENTIAL->0xff527b97;case AGRICULTURE->0xff4e956e;case MANUFACTURING->0xffad8650;case REFINING->0xffa46753;case POWER->0xffbba64c;case PORT->0xff5a92a0;case LIFE_SUPPORT->0xff479c98;case STORAGE->0xff7c7c99;case MEDICAL->0xffb16f83;case RESEARCH->0xff8c75b6;};}
    private SpaceStation station(){return StationPlanClient.station(stationId);}
    private SectionDefinition definition(){if(prefabBatch!=null){var b=StationPlanClient.warehouse().batch(prefabBatch);return b==null?null:b.definition();}return blueprint==null?null:StationPlanClient.definition(blueprint);}
    private String placement(SectionDefinition d,StationSlot slot){return prefabBatch==null?station().canBuild(d,slot,false):station().canDeploy(d,slot);}
    private StationSection room(){return selected==null || station()==null?null:station().sectionAt(selected.anchor()).filter(s->s instanceof StationSection).map(s->(StationSection)s).orElse(null);}
    private void request(String action,String key,StationSlot slot){StationPlanClient.action(stationId,action,key,slot==null?0:slot.layer(),slot==null?0:slot.index());refresh=19;}
    private final class Content extends UILayer {
        private final RadioTabletScreen shell;
        Content(RadioTabletScreen shell){super(shell);this.shell=shell;}
        @Override public void alignWidgets(){}
        private void rebuild(){shell.refreshElements();}
        @Override public void tick(){super.tick();if(refresh--<=0){request("view","",null);StationCreditClient.request();refresh=39;}if(revision!=StationPlanClient.revision()){revision=StationPlanClient.revision();rebuild();}}
        private RadioButton button(int x,int y,int w,String label,Runnable action){RadioButton b=new RadioButton(this,Component.literal(label),false,action);b.setPosAndSize(x,y,w,20);add(b);return b;}
        private void action(int x,int y,int w,String key,boolean enabled,Runnable run){button(x,y,w,text(key),run).setEnabled(enabled);}
        @Override public void addUIElements(){
            button(0,0,32,"<",()->shell.showPage(previous));
            action(145,230,88,"build_menu",true,()->{menu=!menu;rebuild();});
            action(237,230,88,"prefab_warehouse",true,()->shell.showPage(new StationWarehousePage(stationId,StationPlanPage.this,batch->{selectPrefab(batch);shell.showPage(StationPlanPage.this);})));
            action(329,230,90,"projects",true,()->shell.showPage(new StationProjectsPage(stationId,StationPlanPage.this)));
            button(426,0,134,text(sidebar==0?"inventory":sidebar==1?"statistics":"journal"),()->{sidebar=(sidebar+1)%3;rebuild();});
            if(station()==null)return;
            Canvas canvas=new Canvas(this);canvas.setPosAndSize(144,27,278,198);add(canvas);
            var queue=station().getConstructions();var projectOrders=station().projectQueue();int totalOrders=queue.size()+projectOrders.size();queuePage=Math.min(queuePage,Math.max(0,(totalOrders-1)/2));
            for(int i=queuePage*2;i<Math.min(queue.size(),queuePage*2+2);i++){
                final int order=i;var site=queue.get(i);
                button(2,47+(i%2)*22,112,name(site.definition)+" · "+site.remaining()+text("day"),()->{target=site.slot;blueprint=null;selected=null;menu=false;rebuild();});
                button(116,47+(i%2)*22,20,"×",()->StationPlanClient.action(stationId,"cancel","",0,order));
            }
            for(int i=Math.max(queue.size(),queuePage*2);i<Math.min(totalOrders,queuePage*2+2);i++){
                var order=projectOrders.get(i-queue.size());int y=47+(i%2)*22;
                button(2,y,112,Component.translatable(order.project.translationKey()).getString()+" · "+order.remaining()+text("day"),()->shell.showPage(new StationProjectsPage(stationId,StationPlanPage.this)));
                button(116,y,20,"×",()->request("cancel_project",order.id.toString(),null));
            }
            if(totalOrders>2){button(90,25,22,"<",()->{queuePage=Math.floorMod(queuePage-1,(totalOrders+1)/2);rebuild();});button(114,25,22,">",()->{queuePage=(queuePage+1)%((totalOrders+1)/2);rebuild();});}
            button(116,96,20,information?"−":"+",()->{information=!information;rebuild();});
            if(information){
                SectionDefinition d=definition();StationSection r=room();
                button(90,119,22,"<",()->{infoPage=Math.max(0,infoPage-1);rebuild();});button(114,119,22,">",()->{infoPage++;rebuild();});
                if(d!=null){
                    String reason=target==null?"select_slot":placement(d,target);
                    action(2,202,134,"construct",reason.equals("ok"),()->request(prefabBatch==null?"build":"deploy",prefabBatch==null?d.key():prefabBatch.toString(),target));
                }else if(r!=null && r.definition()!=null){
                    SectionDefinition next=StationPlanClient.definition(r.definition().id()+"@"+(r.definition().tier()+1));
                    action(2,181,65,"upgrade",next!=null && station().canBuild(next,r.getSlot(),true).equals("ok"),()->request("upgrade",next.key(),r.getSlot()));
                    action(71,181,65,"repair",r.fault()>0 || r.wear()>0,()->request("repair","",r.getSlot()));
                    action(2,204,65,r.enabled()?"disable":"enable",true,()->request("toggle","",r.getSlot()));
                    action(71,204,65,confirmDemolition?"confirm":"demolish",true,()->{if(confirmDemolition){request("demolish","",r.getSlot());selected=null;confirmDemolition=false;}else confirmDemolition=true;rebuild();});
                }
            }
            if(sidebar==0){
                var rs=SpaceResource.values();int pages=(rs.length+8)/9;resourcePage=Math.floorMod(resourcePage,pages);
                for(int i=resourcePage*9;i<Math.min(rs.length,resourcePage*9+9);i++){
                    final var r=rs[i];ResourceRow row=new ResourceRow(this,r);row.setPosAndSize(428,99+(i%9)*10,130,10);add(row);
                }
                button(428,192,24,"<",()->{resourcePage--;rebuild();});button(534,192,24,">",()->{resourcePage++;rebuild();});
                long cost=(long)Math.ceil(StationPlanService.importPrice(importResource)*20*(1-station().discount()));
                button(428,214,130,text("import",resource(importResource),cost),()->request("import",importResource.name(),null)).setEnabled(StationPlanService.importPrice(importResource)>0 && station().canImport(importResource,20).equals("ok"));
            }
            if(menu){
                var role=SectionType.values()[category];List<SectionDefinition> definitions=StationPlanClient.catalogue().stream().filter(d->d.role()==role && d.tier()==1).sorted(Comparator.comparing(d->d.id().toString())).toList();
                // This overlay is added last, so its controls receive clicks before the covered plan.
                MenuPanel panel=new MenuPanel(this);panel.setPosAndSize(144,128,278,98);add(panel);
                button(146,130,26,"<",()->{category=Math.floorMod(category-1,SectionType.values().length);menuPage=0;rebuild();});
                button(394,130,26,">",()->{category=(category+1)%SectionType.values().length;menuPage=0;rebuild();});
                menuPage=Math.min(menuPage,Math.max(0,(definitions.size()-1)/4));
                for(int i=menuPage*4;i<Math.min(definitions.size(),menuPage*4+4);i++){
                    var d=definitions.get(i);button(148+(i%2)*136,155+((i%4)/2)*24,132,name(d),()->{blueprint=d.key();prefabBatch=null;selected=null;information=true;menu=false;infoPage=0;confirmDemolition=false;rebuild();});
                }
            }
        }
        @Override public void drawBackground(GuiGraphics g,int x,int y,int w,int h,RenderingHint hint){
            g.fill(x-4,y-4,x+564,y+256,0xff07131e);
            for(int grid=0;grid<560;grid+=12)g.fill(x+grid,y+26,x+grid+1,y+226,0x102b5665);
            line(g,(station()==null?StationPlanClient.names().getOrDefault(stationId,""):station().name())+" / "+text("room_plan"),x+40,y+6,360,0xffd4f0ed);
            panel(g,x,y+25,138,68);line(g,text("queue"),x+5,y+30,80,0xff9ebec6);
            if(station()==null){line(g,text(StationPlanClient.feedback().equals("no_permission")?"reason.no_permission":"waiting"),x+170,y+120,230,0xff83b6c4);return;}
            if(station().getConstructions().isEmpty() && station().projectQueue().isEmpty())line(g,text("queue_empty"),x+5,y+53,125,0xff567484);
            panel(g,x,y+96,138,130);line(g,text("information"),x+5,y+102,105,0xffa5c5cc);
            if(information)drawInfo(g,x+5,y+122);
            panel(g,x+426,y+25,134,201);
            SpaceStation s=station();
            line(g,text("population",s.population(),s.beds(),s.workers()),x+431,y+30,125,0xffb4d8d5);
            line(g,text("health",Math.round(s.health()),Math.round(s.morale())),x+431,y+43,125,0xff9dc1c5);
            line(g,text("storage",s.inventoryUsed(),s.inventoryCapacity()),x+431,y+56,125,0xff9dc1c5);
            line(g,text("cargo",s.cargoUsed(),s.cargoCapacity()),x+431,y+69,125,0xff9dc1c5);
            Long credits=StationCreditClient.balance(StationPlanService.supplier());line(g,text("credits",credits==null?"—":credits),x+431,y+82,125,0xffd6d2a5);
            if(sidebar==1){
                int row=0;for(var role:SectionType.values())line(g,Component.translatable(role.getTranslationKey()).getString()+"  "+s.count(role),x+432,y+102+row++*10,124,0xff9dc1c5);
                line(g,text("intel",(long)s.statistic("intel_range"),(int)(s.discount()*100)),x+432,y+205,124,0xffa1c4ab);
            }else if(sidebar==2){
                var history=s.events();for(int i=0;i<Math.min(10,history.size());i++)line(g,event(history.get(history.size()-1-i)),x+431,y+101+i*11,125,0xffb0becb);
                if(history.isEmpty())line(g,text("no_events"),x+431,y+104,125,0xff6c8b98);
                if(s.surveyedRegion()>=0)line(g,text("weather."+s.observedWeather()),x+431,y+214,125,0xffa3d2cf);
            }
            line(g,text("day_number",s.day())+" · "+s.unlockedLayers()+"/"+s.getLayout().layerCount(),x+3,y+236,137,0xff7da0aa);
            if(!StationPlanClient.feedback().equals("ok"))line(g,text("reason."+StationPlanClient.feedback()),x+145,y+17,276,0xffdf9e7d);
        }
        private String event(String event){String[] parts=event.split(":",2);String key=parts.length==2?parts[1]:event;if(key.startsWith("weather_region_"))return parts[0]+" "+text("survey",key.substring(14));return parts[0]+" "+text("event."+key);}
        private void drawInfo(GuiGraphics g,int x,int y){
            StationSection r=room();SectionDefinition d=definition()!=null?definition():r==null?null:r.definition();
            if(d==null){line(g,text("select_room"),x,y+9,126,0xff7697a6);return;}
            line(g,name(d)+" T"+d.tier(),x,y,82,0xffd5eeeb);
            List<String> lines=new ArrayList<>();lines.add(text("frame",d.slots(),d.workers(),d.days()));
            if(r!=null)lines.add(text("reason."+r.status())+" / "+text("wear",r.wear(),r.fault()));
            lines.add(text("ring."+d.ring()));lines.add(text("research",d.research()));
            append(lines,"input",d.inputs());append(lines,"output",d.outputs());append(lines,"material",d.materials());
            d.capacity().forEach((key,value)->lines.add(text("capacity",resource(key),value)));
            d.requires().forEach(req->lines.add(text("adjacent",condition(req))));
            d.effects().forEach((key,value)->{if(!key.equals("failure"))lines.add(text("effect."+key)+" "+String.format(Locale.ROOT,"%.2f",value));});
            if(definition()!=null)lines.add(0,text("reason."+(target==null?"select_slot":placement(d,target))));
            int max=r==null?6:4;infoPage=Math.min(infoPage,Math.max(0,(lines.size()-1)/max));
            for(int i=infoPage*max;i<Math.min(lines.size(),infoPage*max+max);i++)line(g,lines.get(i),x,y+14+(i%max)*10,127,0xff96b5bc);
        }
        private String condition(String req){return req.startsWith("role:")?Component.translatable("space_station.section."+req.substring(5)).getString():text("tag."+req);}
        private void append(List<String> lines,String key,Map<SpaceResource,Long> map){map.forEach((r,n)->lines.add(text(key,resource(r),n)));}
        private void panel(GuiGraphics g,int x,int y,int w,int h){g.fill(x,y,x+w,y+h,0xf00b1b27);g.fill(x,y,x+w,y+1,0xff294957);}
        private void line(GuiGraphics g,String value,int x,int y,int width,int color){g.drawString(getFont(),getFont().plainSubstrByWidth(value,width),x,y,color,false);}
        private final class MenuPanel extends UIElement {
            MenuPanel(UIElement p){super(p);}
            @Override public void render(GuiGraphics g,int x,int y,int w,int h,RenderingHint hint){panel(g,x,y,w,h);line(g,Component.translatable(SectionType.values()[category].getTranslationKey()).getString(),x+36,y+8,210,0xffb6d7d7);}
            @Override public boolean onMousePressed(MouseButton button){return isMouseOver();}
            @Override public boolean onMouseScrolled(double delta){if(!isMouseOver())return false;menuPage=Math.max(0,menuPage+(delta<0?1:-1));rebuild();return true;}
        }
        private final class ResourceRow extends UIElement {
            private final SpaceResource r;
            ResourceRow(UIElement p,SpaceResource r){super(p);this.r=r;}
            @Override public void render(GuiGraphics g,int x,int y,int w,int h,RenderingHint hint){if(isMouseOver() || r==importResource)g.fill(x,y,x+w,y+h,0xff173341);long delta=station().lastDelta().getOrDefault(r,0L);line(g,resource(r)+" "+station().stock(r)+(delta==0?"":" "+(delta>0?"+":"")+delta),x+2,y+1,w-3,delta<0?0xffd4a48d:0xffa3c9bd);}
            @Override public boolean onMousePressed(MouseButton button){if(!isMouseOver() || button!=MouseButton.LEFT)return false;importResource=r;rebuild();return true;}
            @Override public void getTooltip(TooltipBuilder tooltip){if(isMouseOver())tooltip.accept(Component.literal(resource(r)+" "+station().stock(r)+" / "+station().capacity(r)));}
        }
        private final class Canvas extends UIElement {
            Canvas(UIElement p){super(p);}
            private StationSlot hovered(){
                double dx=getMouseX()-139,dy=getMouseY()-99,radius=Math.hypot(dx,dy);int layer=(int)((radius-23)/23);
                if(radius<23 || layer<0 || layer>=station().getLayout().layerCount() || radius>23+23*layer+21)return null;
                double angle=Math.atan2(dy,dx)-station().getShape().phaseRadians();angle=(angle%StationShape.TAU+StationShape.TAU)%StationShape.TAU;
                int count=station().getLayout().sectionCount(layer);return station().getLayout().slot(layer,Math.min(count-1,(int)(angle/StationShape.TAU*count)));
            }
            @Override public boolean onMousePressed(MouseButton button){
                if(!isMouseOver())return false;
                if(button==MouseButton.RIGHT){blueprint=null;prefabBatch=null;target=null;rebuild();return true;}
                StationSlot slot=hovered();if(slot==null || button!=MouseButton.LEFT)return false;
                if(blueprint!=null)target=slot;
                else {selected=station().sectionAt(slot.anchor()).map(Section::getSlot).orElse(slot);target=slot;}
                information=true;infoPage=0;confirmDemolition=false;rebuild();return true;
            }
            @Override public boolean onMouseScrolled(double delta){if(!isMouseOver())return false;infoPage=Math.max(0,infoPage+(delta<0?1:-1));rebuild();return true;}
            @Override public void render(GuiGraphics g,int x,int y,int w,int h,RenderingHint hint){
                SpaceStation s=station();StationSlot hover=hovered();StationSlot preview=isMouseOver() && hover!=null?hover:target;
                var d=definition();List<StationSlot> ghost=d!=null && preview!=null?s.getLayout().footprint(preview,d.slots()):List.of();
                int ghostColor=d!=null && preview!=null && placement(d,preview).equals("ok")?0xff5ad2a4:0xffd37166;
                g.flush();RenderSystem.enableBlend();RenderSystem.disableCull();RenderSystem.setShader(GameRenderer::getPositionColorShader);
                BufferBuilder buffer=Tesselator.getInstance().getBuilder();buffer.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);Matrix4f matrix=g.pose().last().pose();
                for(StationSlot slot:s.getLayout().slots()){
                    Section section=s.sectionAt(slot.anchor()).orElse(null);int tint=section==null?(s.layerUnlocked(slot.layer())?0xff132b39:0xff0b141d):color(section.getType());
                    if(section instanceof StationSection r && (r.fault()>0 || !r.enabled()))tint=r.fault()>0?0xffb65052:0xff3b454c;
                    if(section instanceof StationSection r && !r.active() && r.fault()==0 && r.enabled())tint=(tint&0xfffefefe)>>>1|0xff000000;
                    boolean queued=false;for(var site:s.getConstructions())if(s.getLayout().footprint(site.slot,site.definition.slots()).contains(slot)){queued=true;break;}
                    if(queued)tint=0xffbb9353;if(ghost.contains(slot))tint=ghostColor;
                    if(selected!=null && section!=null && section.getSlot().equals(selected))tint=0xff92c9ce;
                    if(slot.equals(hover) && ghost.isEmpty())tint=0xff799ba7;
                    double start=s.getShape().phaseRadians()+StationShape.TAU*slot.index()/slot.layerSectionCount()+.008;
                    double end=s.getShape().phaseRadians()+StationShape.TAU*(slot.index()+1)/slot.layerSectionCount()-.008;
                    wedge(buffer,matrix,x+139,y+99,23+slot.layer()*23,44+slot.layer()*23,start,end,tint);
                }
                BufferUploader.drawWithShader(buffer.end());RenderSystem.enableCull();RenderSystem.disableBlend();
                g.fill(x+127,y+89,x+151,y+109,0xff18303c);line(g,"ORBIT",x+127,y+95,28,0xff85b7be);
                for(Section section:s.sections())if(section instanceof StationSection r && r.definition()!=null){StationSlot slot=r.getSlot();double angle=slot.angleRadians()+StationShape.TAU*(r.getSlotCount()-1)/slot.layerSectionCount()/2;double radius=33+slot.layer()*23;String label=Component.translatable(r.getType().getTranslationKey()).getString();label=label.substring(0,1)+r.definition().tier();int xx=x+139+(int)(Math.cos(angle)*radius),yy=y+99+(int)(Math.sin(angle)*radius);g.drawString(getFont(),label,xx-getFont().width(label)/2,yy-4,0xffe1ece9,false);}
                if(hover!=null)line(g,"L"+(hover.layer()+1)+" / "+(hover.index()+1)+(d==null?"":" · "+text("reason."+placement(d,hover))),x+3,y+187,270,0xff9bbbc3);
            }
            private void wedge(BufferBuilder b,Matrix4f m,int cx,int cy,double inner,double outer,double start,double end,int color){
                int steps=6;for(int i=0;i<steps;i++){double a=start+(end-start)*i/steps,z=start+(end-start)*(i+1)/steps;vertex(b,m,cx,cy,inner,a,color);vertex(b,m,cx,cy,outer,a,color);vertex(b,m,cx,cy,outer,z,color);vertex(b,m,cx,cy,inner,a,color);vertex(b,m,cx,cy,outer,z,color);vertex(b,m,cx,cy,inner,z,color);}
            }
            private void vertex(BufferBuilder b,Matrix4f m,int cx,int cy,double radius,double angle,int color){b.vertex(m,cx+(float)(Math.cos(angle)*radius),cy+(float)(Math.sin(angle)*radius),0).color(color).endVertex();}
            @Override public void getTooltip(TooltipBuilder tooltip){if(!isMouseOver())return;StationSlot slot=hovered();if(slot==null)return;station().sectionAt(slot.anchor()).ifPresent(section->{if(section instanceof StationSection r && r.definition()!=null){tooltip.accept(Component.literal(name(r.definition())+" T"+r.definition().tier()));tooltip.accept(tr("reason."+r.status()));}});}
        }
    }
}
