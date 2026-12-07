package com.teammoeg.frostedheart.content.space.communications;

import java.util.*;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.chorda.client.cui.widgets.TextBox;
import com.teammoeg.frostedheart.content.space.station.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** The player's station list and naming controls, separate from NPC communications. */
public final class StationOwnedPage implements TabletPage {
    private final TabletPage previous;
    private String selected,draft=Component.translatable("space_station.ui.default_name").getString();
    private int page,refresh;private long revision=-1;
    public StationOwnedPage(TabletPage previous){this.previous=previous;}
    @Override public String id(){return "owned_stations";}
    @Override public UILayer createContent(RadioTabletScreen shell){return new Content(shell);}
    private final class Content extends UILayer {
        private final RadioTabletScreen shell;
        private TextBox nameInput;
        Content(RadioTabletScreen shell){super(shell);this.shell=shell;}
        @Override public void alignWidgets(){}
        @Override public void tick(){super.tick();if(refresh--<=0){StationPlanClient.action("","list","",0,0);refresh=39;}if(revision!=StationPlanClient.revision() && (nameInput==null || !nameInput.isFocused())){revision=StationPlanClient.revision();shell.refreshElements();}}
        private RadioButton button(int x,int y,int width,String key,Runnable run){RadioButton b=new RadioButton(this,Component.translatable("space_station.ui."+key),false,run);b.setPosAndSize(x,y,width,22);add(b);return b;}
        @Override public void addUIElements(){
            button(0,0,40,"back",()->shell.showPage(previous));
            button(404,0,156,"prefab_warehouse",()->shell.showPage(new StationWarehousePage(selected,StationOwnedPage.this,batch->{if(selected!=null){var plan=new StationPlanPage(selected,StationOwnedPage.this);plan.selectPrefab(batch);shell.showPage(plan);}})));
            var entries=StationPlanClient.names().entrySet().stream().sorted(Map.Entry.comparingByKey()).toList();page=Math.min(page,Math.max(0,(entries.size()-1)/6));
            for(int i=page*6;i<Math.min(entries.size(),page*6+6);i++){
                var entry=entries.get(i);RadioButton row=new RadioButton(this,Component.literal(entry.getValue()),entry.getKey().equals(selected),()->{selected=entry.getKey();draft=entry.getValue();shell.refreshElements();});row.setPosAndSize(0,38+(i%6)*28,210,24);add(row);
            }
            if(entries.size()>6){button(0,216,42,"previous",()->{page=Math.max(0,page-1);shell.refreshElements();});button(168,216,42,"next",()->{page++;shell.refreshElements();});}
            TextBox input=new TextBox(this){@Override public void onTextChanged(){draft=getText();}};nameInput=input;input.setMaxLength(40);input.setText(draft,false);input.setPosAndSize(232,112,320,22);add(input);
            button(232,156,154,"create_station",()->StationPlanClient.action("","create",draft,0,0)).setEnabled(StationPlanClient.warehouse().frames()>0);
            button(398,156,154,"rename_station",()->StationPlanClient.action(selected,"rename",draft,0,0)).setEnabled(selected!=null && StationPlanClient.names().containsKey(selected));
            button(232,192,320,"open_station",()->shell.showPage(new StationPlanPage(selected,StationOwnedPage.this))).setEnabled(selected!=null && StationPlanClient.names().containsKey(selected));
        }
        @Override public void drawBackground(GuiGraphics g,int x,int y,int w,int h,RenderingHint hint){
            g.fill(x-4,y-4,x+564,y+256,0xff07131e);g.fill(x+222,y+35,x+560,y+227,0xff0b1b27);
            g.drawString(getFont(),Component.translatable("space_station.ui.my_stations"),x+54,y+7,0xffc5e5e4,false);
            g.drawString(getFont(),Component.translatable("space_station.ui.frame_count",StationPlanClient.warehouse().frames()),x+232,y+45,0xffb2d4cb,false);
            var lines=getFont().split(Component.translatable("space_station.ui.creation_hint"),310);for(int i=0;i<lines.size();i++)g.drawString(getFont(),lines.get(i),x+232,y+64+i*11,0xff8babb8,false);
            g.drawString(getFont(),Component.translatable("space_station.ui.station_name"),x+232,y+96,0xff9ebfc7,false);
            if(StationPlanClient.names().isEmpty())g.drawString(getFont(),Component.translatable("space_station.ui.no_owned_stations"),x+5,y+50,0xff8babb8,false);
            if(!StationPlanClient.feedback().equals("ok"))g.drawString(getFont(),Component.translatable("space_station.ui.reason."+StationPlanClient.feedback()),x+232,y+235,0xffdf9e7d,false);
        }
    }
}
