package com.teammoeg.frostedheart.content.space.communications;

import java.util.List;
import java.util.Objects;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.chorda.client.cui.widgets.ItemSlot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Full-display supply catalogue: item previews, price, stock and a purchase button, with contents in tooltips. */
public final class StationSupplyPage implements TabletPage {
    private final StationContact station;
    private final TabletPage previous;
    private int page,category;
    private List<StationSupplyOffer> offers(){return StationSupplyClient.offers(station.id()).stream().filter(o->category==0?!o.contents().isEmpty():category==1?!o.prefabs().isEmpty():o.stationFrames()>0 || o.population()>0).toList();}
    private int untilRequest;
    private long displayedRevision=StationSupplyClient.revision();
    private Long displayedBalance;
    public StationSupplyPage(StationContact station,TabletPage previous) {
        this.station=Objects.requireNonNull(station);this.previous=Objects.requireNonNull(previous);
    }
    @Override public String id() { return "station_supplies"; }
    @Override public UILayer createContent(RadioTabletScreen shell) { return new Content(shell); }
    private final class Content extends UILayer {
        private final RadioTabletScreen shell;
        Content(RadioTabletScreen shell) { super(shell);this.shell=shell; }
        @Override public void alignWidgets() {}
        @Override public void tick() {
            super.tick();
            if(untilRequest--<=0) { StationSupplyClient.request(station.id());untilRequest=19; }
            Long balance=StationCreditClient.balance(station.id());
            if(displayedRevision!=StationSupplyClient.revision() || !Objects.equals(displayedBalance,balance)) {
                displayedRevision=StationSupplyClient.revision();displayedBalance=balance;
                page=Math.min(page,Math.max(0,(offers().size()-1)/6));
                getLayerHolder().refreshElements();
            }
        }
        private RadioButton button(int x,int y,int w,Component label,Runnable action) {
            RadioButton b=new RadioButton(this,label,false,action);b.setPosAndSize(x,y,w,22);add(b);return b;
        }
        @Override public void addUIElements() {
            button(0,0,42,Component.literal("<"),()->shell.showPage(previous));
            List<StationSupplyOffer> offers=offers();
            for(int i=0;i<3;i++){final int tab=i;button(i*188,26,176,Component.translatable("space_station.ui.shop_tab_"+i),()->{category=tab;page=0;getLayerHolder().refreshElements();});}
            for(int i=page*6;i<Math.min(offers.size(),page*6+6);i++) {
                Card card=new Card(this,offers.get(i));int local=i%6;
                card.setPosAndSize((local%3)*188,52+(local/3)*88,176,82);add(card);
            }
            if(offers.size()>6) {
                button(214,228,36,Component.literal("<"),()->turn(-1));
                button(310,228,36,Component.literal(">"),()->turn(1));
            }
        }
        private void turn(int delta) {
            int count=(offers().size()+5)/6;
            page=Math.floorMod(page+delta,count);getLayerHolder().refreshElements();
        }
        @Override public void drawBackground(GuiGraphics g,int x,int y,int w,int h,RenderingHint hint) {
            g.fill(x-4,y-4,x+w+4,y+h+8,0xff07131e);
            g.drawString(getFont(),Component.translatable("gui.frostedheart.radio.buy_supplies"),x+55,y+7,0xffd7f4ef,false);
            Long balance=StationCreditClient.balance(station.id());
            Component credits=Component.translatable("gui.frostedheart.radio.credit_amount",balance==null?"—":balance.toString());
            g.drawString(getFont(),credits,x+558-getFont().width(credits),y+7,0xffd6e5b0,false);
            int size=offers().size();
            if(size>6)g.drawString(getFont(),(page+1)+" / "+((size+5)/6),x+264,y+235,0xff8bb0bd,false);
        }
    }
    private final class Card extends UILayer {
        private final StationSupplyOffer offer;
        Card(UIElement parent,StationSupplyOffer offer) { super(parent);this.offer=offer; }
        @Override public void alignWidgets() {}
        @Override public void addUIElements() {
            List<ItemStack> contents=offer.contents();
            for(int i=0;i<Math.min(4,contents.size());i++) {
                ItemSlot icon=new ItemSlot(this,contents.get(i).copy());icon.setPosAndSize(12+i*38,12,16,16);add(icon);
            }
            RadioButton buy=new RadioButton(this,Component.translatable("gui.frostedheart.radio.buy"),false,
                ()->StationSupplyClient.buy(station.id(),offer.id()));
            buy.setPosAndSize(102,57,64,22);
            Long balance=StationCreditClient.balance(station.id());
            buy.setEnabled(station.reachable() && balance!=null && balance>=offer.price() && offer.remaining()>0);add(buy);
        }
        @Override public void drawBackground(GuiGraphics g,int x,int y,int w,int h,RenderingHint hint) {
            g.fill(x,y,x+w,y+h,isMouseOver()?0xff102432:0xff0c1c28);
            g.fill(x,y,x+w,y+1,0xff294554);g.fill(x,y+h-1,x+w,y+h,0xff1c3543);
            if(offer.contents().isEmpty()){
                Component title=offer.stationFrames()>0?Component.translatable("space_station.ui.station_frame"):offer.population()>0?Component.translatable("space_station.ui.people_count",offer.population()):Component.empty();
                if(!offer.prefabs().isEmpty()){var entry=offer.prefabs().entrySet().iterator().next();title=prefabName(entry.getKey()).append(" ×"+entry.getValue());}
                g.drawString(getFont(),getFont().plainSubstrByWidth(title.getString(),154),x+12,y+13,0xffbddbd4,false);
                g.drawString(getFont(),Component.translatable("space_station.ui.to_shared_warehouse"),x+12,y+27,0xff7e9fac,false);
            }
            g.drawString(getFont(),Component.translatable("gui.frostedheart.radio.price",offer.price()),x+12,y+42,0xffd6e5b0,false);
            g.drawString(getFont(),Component.translatable("gui.frostedheart.radio.stock",offer.remaining()),x+12,y+62,0xff8bb0bd,false);
        }
        private net.minecraft.network.chat.MutableComponent prefabName(String key){try{String[] parts=key.split("@",2);var id=new net.minecraft.resources.ResourceLocation(parts[0]);return Component.translatable("space_station.room."+id.getPath()).append(parts.length>1?" T"+parts[1]:"");}catch(RuntimeException ex){return Component.literal(key);}}
        @Override public void getTooltip(TooltipBuilder tooltip) {
            offer.prefabs().forEach((key,count)->tooltip.accept(prefabName(key).append(" ×"+count)));
            if(offer.stationFrames()>0)tooltip.accept(Component.translatable("space_station.ui.frame_count",offer.stationFrames()));
            if(offer.population()>0)tooltip.accept(Component.translatable("space_station.ui.people_count",offer.population()));
            for(ItemStack item:offer.contents())tooltip.accept(item.getHoverName().copy().append(" × "+item.getCount()));
        }
    }
}
