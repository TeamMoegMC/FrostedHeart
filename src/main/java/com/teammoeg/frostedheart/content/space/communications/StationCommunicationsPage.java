package com.teammoeg.frostedheart.content.space.communications;

import java.util.List;
import net.minecraft.Util;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.chorda.client.cui.widgets.TextButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Station portrait browser. Side-view artwork is independent of the communications directory. */
public final class StationCommunicationsPage implements TabletPage {
    private static final ResourceLocation BACKDROP = new ResourceLocation("frostedheart", "textures/gui/radio/orbit-panorama.png");
    private final List<StationContact> contacts;
    /** GUI pixels; 85% of the original 310 by 155 portrait, with its centre preserved. */
    private static final int PORTRAIT_WIDTH = 264;
    private static final int PORTRAIT_HEIGHT = 132;
    private static final long FLOAT_PERIOD_MS = 6000L;
    private static final float FLOAT_AMPLITUDE = 3.0F;
    private final long animationStart = Util.getMillis();
    private int selected;
    private int actionPage;
    private final List<StationAction> actions;
    public StationCommunicationsPage(List<StationContact> contacts) { this(contacts, List.of()); }
    /** Supplies operations without coupling the tablet shell to individual station features. */
    public StationCommunicationsPage(List<StationContact> contacts, List<StationAction> actions) {
        this.contacts = List.copyOf(contacts);
        this.actions = List.copyOf(actions);
    }
    @Override public String id() { return "station_communications"; }
    @Override public UILayer createContent(RadioTabletScreen shell) { return new Content(shell); }

    private final class Content extends UILayer {
        private int creditRefreshTicks;
        Content(RadioTabletScreen shell) { super(shell); }
        @Override public void tick() {
            super.tick();
            // Resolve team changes while viewing; no requests when the terminal is closed.
            if (!contacts.isEmpty() && creditRefreshTicks--<=0) { StationCreditClient.request(); creditRefreshTicks=19; }
        }
        @Override public void alignWidgets() {}
        private void select(int index) {
            selected = Math.floorMod(index, contacts.size());
            actionPage = 0;
            getLayerHolder().refreshElements();
        }
        private TextButton button(int x, int y, int w, Component title, boolean active, Runnable action) {
            TextButton b = new RadioButton(this,title,active,action);
            b.setPosAndSize(x,y,w,22); add(b); return b;
        }
        @Override public void addUIElements() {
            int start = Math.max(0, selected-3);
            for(int i=start; i<Math.min(contacts.size(),start+8); i++) {
                final int index=i;
                button(0,30+(i-start)*25,104,Component.literal(contacts.get(i).name()),i==selected,()->select(index));
            }
            button(0,226,104,Component.translatable("space_station.ui.my_stations"),false,()->((RadioTabletScreen)getLayerHolder()).showPage(new StationOwnedPage(StationCommunicationsPage.this)));
            if(!contacts.isEmpty()) {
                button(120,226,38,Component.literal("<"),false,()->select(selected-1));
                button(392,226,38,Component.literal(">"),false,()->select(selected+1));
                StationContact contact = contacts.get(selected);
                java.util.ArrayList<StationAction> menu=new java.util.ArrayList<>();
                menu.add(new StationAction(Component.translatable("gui.frostedheart.radio.buy_supplies"),StationContact::reachable,
                    current->((RadioTabletScreen)getLayerHolder()).showPage(new StationSupplyPage(current,StationCommunicationsPage.this))));
                menu.add(new StationAction(Component.translatable("space_station.ui.npc_plan_denied"),current->false,current->{}));
                menu.addAll(actions);
                for (int i=actionPage*2; i<Math.min(menu.size(), actionPage*2+2); i++) {
                    StationAction entry = menu.get(i);
                    TextButton operation = button(449,184+(i%2)*23,108,entry.title(),false,()-> {
                        StationContact current = contacts.get(selected);
                        if (entry.available().test(current)) entry.execute().accept(current);
                    });
                    operation.setEnabled(entry.available().test(contact));
                }
                if (menu.size()>2) {
                    button(449,230,30,Component.literal("<"),false,()->turnActions(-1));
                    button(527,230,30,Component.literal(">"),false,()->turnActions(1));
                }
            }
        }
        private void turnActions(int delta) {
            actionPage = Math.floorMod(actionPage+delta, (actions.size()+3)/2);
            getLayerHolder().refreshElements();
        }
        @Override public void drawBackground(GuiGraphics g,int x,int y,int w,int h,RenderingHint hint) {
            // Full display backdrop extends through the page padding to the device's inner bezel.
            g.blit(BACKDROP,x-4,y-4,568,264,0,0,1136,528,1136,528);
            if (!contacts.isEmpty()) {
                StationContact portrait = contacts.get(selected);
                // Smooth subpixel translation keeps the slow drift independent of render frame rate.
                double phase = (Util.getMillis()-animationStart) % FLOAT_PERIOD_MS * (2.0*Math.PI/FLOAT_PERIOD_MS);
                float drift = (float)Math.sin(phase)*FLOAT_AMPLITUDE;
                g.pose().pushPose();
                try {
                    g.pose().translate(x+275.0F-PORTRAIT_WIDTH/2.0F,
                        y+114.5F-PORTRAIT_HEIGHT/2.0F+drift,0);
                    g.blit(portrait.texture(),0,0,PORTRAIT_WIDTH,PORTRAIT_HEIGHT,0,0,620,310,620,310);
                } finally {
                    g.pose().popPose();
                }
            }
            floatingPanel(g,x-1,y,108,250);
            floatingPanel(g,x+444,y,116,250);
            text(g,"contacts",x+2,y+5);
            text(g,"information",x+449,y+5);
            if(contacts.isEmpty()) { text(g,"empty",x+220,y+110); return; }
            StationContact c=contacts.get(selected);
            g.drawString(getFont(),c.name().toUpperCase(java.util.Locale.ROOT),x+130,y+30,0xffc1d7df,false);
            g.drawString(getFont(),c.name(),x+449,y+32,0xffe3f8ff,false);
            g.fill(x+449,y+50,x+558,y+51,0xff29414d);
            var descriptionLines=getFont().split(Component.translatable("gui.frostedheart.radio.description."+c.description()),108);
            for(int i=0;i<Math.min(3,descriptionLines.size());i++)
                g.drawString(getFont(),descriptionLines.get(i),x+449,y+65+i*10,0xff9bb1bc,false);
            text(g,"credits",x+449,y+102);
            Long credits=StationCreditClient.balance(c.id());
            String creditText=credits==null?"—":Long.toString(credits);
            g.drawString(getFont(),creditText,x+449,y+116,0xffd6e5b0,false);
            g.fill(x+449,y+135,x+452,y+138,c.reachable()?0xff73dacc:0xffc57a70);
            text(g,c.reachable()?"reachable":"unreachable",x+458,y+132);
            g.fill(x+449,y+157,x+558,y+158,0xff29414d);
            text(g,"operations",x+449,y+169);
            String count=String.format(java.util.Locale.ROOT,"%02d  /  %02d",selected+1,contacts.size());
            g.drawString(getFont(),count,x+275-getFont().width(count)/2,y+233,0xff8eaebc,false);
        }
        /** Translucent overlay card, drawn after the scene so Earth and stars continue behind it. */
        private void floatingPanel(GuiGraphics g,int x,int y,int w,int h) {
            g.fill(x+2,y+3,x+w+2,y+h+3,0x50000000);
            g.fill(x,y,x+w,y+h,0xb5091722);
            g.fill(x,y,x+w,y+1,0x80608090);
            g.fill(x,y+1,x+1,y+h,0x403d6172);
            g.fill(x+w-1,y+1,x+w,y+h,0x403d6172);
            g.fill(x,y+h-1,x+w,y+h,0x60456678);
        }
        private void text(GuiGraphics g,String key,int x,int y) {
            g.drawString(getFont(),Component.translatable("gui.frostedheart.radio."+key),x,y,0xff8bb0bd,false);
        }
    }
}
