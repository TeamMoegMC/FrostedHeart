package com.teammoeg.frostedheart.content.space.communications;
import java.util.Objects;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.PrimaryLayer;
import com.teammoeg.chorda.client.cui.base.HidesSidebarButtons;
import net.minecraft.client.gui.GuiGraphics;
/** Landscape device shell hosting replaceable non-inventory CUI pages. */
public final class RadioTabletScreen extends PrimaryLayer implements HidesSidebarButtons {
    private TabletPage page;
    public RadioTabletScreen(TabletPage page) { this.page = Objects.requireNonNull(page); setSize(600, 304); }
    public void showPage(TabletPage next) { page = Objects.requireNonNull(next); refreshElements(); }
    @Override public void alignWidgets() { setSize(600, 304); }
    @Override public void addChildUIElements() {
        var content = page.createContent(this);
        content.setPosAndSize(20, 26, 560, 252);
        add(content);
    }
    @Override public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        g.fill(x, y, x+w, y+h, 0xff101820);
        g.fill(x+4, y+4, x+w-4, y+h-4, 0xff344754);
        g.fill(x+16, y+22, x+w-16, y+h-18, 0xff05121b);
        g.drawString(getFont(), "ORBIT / RADIO TELEGRAPH", x+22, y+10, 0xff83dce9, false);
        g.fill(x+7, y+100, x+10, y+144, 0xff070c10);
        g.fill(x+w-11, y+116, x+w-7, y+124, 0xff65e5c1);
        g.drawString(getFont(), "FH  /  COMMS TERMINAL", x+22, y+h-12, 0xffa3bac5, false);
    }
}
