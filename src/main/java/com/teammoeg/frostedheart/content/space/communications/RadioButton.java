package com.teammoeg.frostedheart.content.space.communications;

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.widgets.TextButton;
import com.teammoeg.chorda.client.icon.CIcons;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Shared dark terminal control, built on the existing CUI button lifecycle and input handling. */
final class RadioButton extends TextButton {
    private final boolean active;
    private final Runnable action;
    RadioButton(UIElement parent,Component title,boolean active,Runnable action) {
        super(parent,title,CIcons.nop());this.active=active;this.action=action;
    }
    @Override public void onClicked(MouseButton mouse) { if(isEnabled() && mouse==MouseButton.LEFT)action.run(); }
    @Override public void render(GuiGraphics g,int x,int y,int w,int h,RenderingHint hint) {
        g.fill(x,y,x+w,y+h,isMouseOver() && isEnabled()?0xff173441:active?0xff102a36:0xff091923);
        if(active)g.fill(x,y,x+2,y+h,0xff73dacc);
        g.fill(x+3,y+h-1,x+w,y+h,0xff25434e);
        g.drawString(getFont(),getFont().plainSubstrByWidth(getTitle().getString(),w-12),x+7,y+6,
            !isEnabled()?0xff425866:active||isMouseOver()?0xffd7f4ef:0xff7f9ca7,false);
    }
}
