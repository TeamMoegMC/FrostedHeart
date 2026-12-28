package com.teammoeg.frostedresearch.gui.drawdesk;

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.UILayer;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalButton;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalDraw;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import static com.teammoeg.frostedresearch.gui.drawdesk.DeskCompletionTimer.text;
import static com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme.*;

/** One sheet above the desk so the same controls fit every board, including the smaller drafting toolbar. */
final class DeskCompletionChoices extends UILayer {
    private final JournalButton energy, town;
    private DeskCompletionTimer target;
    private boolean cancelling;

    DeskCompletionChoices(DrawDeskScreen desk) {
        super(desk);
        setPosAndSize(143, 20, 242, 164);
        setZIndex(400);
        energy = new JournalButton(this, text("energy"), false, () -> {
            target.spendEnergy();
            close();
        });
        town = new JournalButton(this, text("town"), false, () -> {
            target.changeDelegation(cancelling);
            close();
        });
        close();
    }

    @Override public void addUIElements() {
        var dismiss = new JournalButton(this, Component.literal("×"), true, this::close);
        dismiss.setPosAndSize(202, 11, 20, 15);
        add(dismiss);
        energy.setPosAndSize(14, 34, 90, 18);
        town.setPosAndSize(14, 83, 90, 18);
        add(energy);
        add(town);
    }

    @Override public void alignWidgets() {}

    void open(DeskCompletionTimer timer) {
        target = timer;
        setVisible(true);
        setEnabled(true);
        tick();
    }

    boolean showing(DeskCompletionTimer timer) { return target == timer; }
    void close(DeskCompletionTimer timer) { if (showing(timer)) close(); }

    void close() {
        target = null;
        setVisible(false);
        setEnabled(false);
    }

    @Override public void tick() {
        energy.setEnabled(target.canSpend());
        energy.tooltip(target.energyTip());
        if (cancelling != target.active()) {
            cancelling = target.active();
            town.label(text(cancelling ? "town_cancel" : "town"));
            town.style(cancelling ? JournalButton.Style.DANGER : JournalButton.Style.PRIMARY);
        }
        town.setEnabled(target.canDelegate());
        town.tooltip(target.townTip());
    }

    @Override public boolean onMousePressed(MouseButton button) {
        if (!isMouseOver() || button == MouseButton.RIGHT) close();
        else super.onMousePressed(button);
        // Clicking outside or on a disabled option cannot place a piece or turn a card underneath.
        return true;
    }

    @Override public boolean onMouseScrolled(double scroll) { return true; }
    @Override public boolean onMouseDragged(MouseButton button, double dx, double dy) { return true; }

    @Override public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        drawPaper(g, x, y, w, h);
        g.drawString(getFont(), target.title(), x + 15, y + 14, INK, false);
        rule(g, x + 14, y + 28, w - 28);
        g.drawString(getFont(), target.energyCost(), x + 111, y + 39, INK, false);
        g.drawString(getFont(), target.energyStatus(), x + 15, y + 57, target.canSpend() ? MUTED : RED, false);
        rule(g, x + 14, y + 75, w - 28);
        g.drawString(getFont(), target.workTime(), x + 111, y + 88, INK, false);
        g.drawString(getFont(), target.townCost(), x + 15, y + 106, INK, false);
        g.drawString(getFont(), target.townStatus(), x + 15, y + 119, ACCENT, false);
        int lineY = y + 132;
        for (var line : JournalDraw.wrap(getFont(), target.townHint(), w - 30)) {
            g.drawString(getFont(), line, x + 15, lineY, target.active() ? RED : MUTED, false);
            lineY += 10;
        }
    }
}
