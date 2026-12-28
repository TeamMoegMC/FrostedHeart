package com.teammoeg.frostedresearch.gui.drawdesk;

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalButton;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalDraw;
import com.teammoeg.frostedresearch.knowledge.game.CylinderGame;
import com.teammoeg.frostedresearch.knowledge.game.DeskCompletion;
import com.teammoeg.frostedresearch.knowledge.game.CylinderGame.Phase;
import com.teammoeg.frostedresearch.knowledge.game.CylinderGame.Tool;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;

import static com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t;
import static com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme.INK;
import static com.teammoeg.frostedresearch.knowledge.game.CylinderGame.*;

/** The inlet and valve are clickable parts of the drawing. The return stroke follows the mouse. */
public final class CylinderDeskPanel extends TimedDeskPanel {
    private static final int CELL = 13, STEP = 8;
    private final Canvas canvas = new Canvas();
    private CylinderGame board = new CylinderGame();
    private UUID lastRequest;
    private boolean loaded;
    private Tool selected = Tool.WALL;
    private int ticks, pause;
    private Chamber chamber;

    public CylinderDeskPanel(DrawDeskLayer parent, DrawDeskScreen desk, String run, String task, Component title) {
        super(parent, desk, run, task, title);
        setPosAndSize(165, 25, 218, 164);
    }

    @Override protected DeskCompletion offer() { return loaded ? DeskCompletion.CYLINDER : null; }
    @Override public String statusKey() { return "research.cylinder_hint"; }
    @Override public void start() { send("", -1, 0); }

    public void receive(CompoundTag payload) {
        if (!payload.getUUID("request").equals(lastRequest)) return;
        var data = payload.getCompound("cylinder");
        if (data.isEmpty()) return;
        board = CylinderGame.load(data);
        done = board.phase() == Phase.DONE;
        if (done) pause = 0;
        loaded = true;
        chamber = null;
    }

    private void send(String action, int cell, int distance) {
        if (loaded) board.apply(action, cell, distance);
        var packet = new KnowledgeWorkbenchActionPacket(desk.getTile().getBlockPos(),
                KnowledgeWorkbenchActionPacket.Action.CYLINDER, List.of(), run, action, cell + "," + distance, task);
        lastRequest = packet.requestId();
        FRNetwork.INSTANCE.sendToServer(packet);
        chamber = null;
    }

    @Override public void tick() {
        super.tick();
        ticks++;
        if (pause > 0 && --pause % STEP == 0) chamber = null;
    }

    @Override public void addUIElements() {
        canvas.setPosAndSize(0, 0, 218, 137);
        add(canvas);
        var reset = new JournalButton(this, t("research.cylinder_reset"), false, () -> {
            if (loaded && board.phase() != Phase.DONE) {
                pause = 0;
                send(board.phase() == Phase.EDIT ? "clear" : "edit", -1, 0);
            }
        });
        reset.setPosAndSize(1, 140, 60, 20);
        add(reset);
        addAutoButton(64, 140, 73, 20);
        var back = new JournalButton(this, t("research.airflow_back"), false, desk::closeDeskGame);
        back.setPosAndSize(140, 140, 69, 20);
        add(back);
    }
    @Override public void alignWidgets() {}

    private final class Canvas extends UIElement {
        /** {@code TAB} is the step between the part tabs; all four end where the paper does. */
        private static final int LEFT = 17, TOP = 22, TAB = 53;
        private Tool brush;
        private int grabbed = -1, last = -1;
        private double dx, dy;

        Canvas() { super(CylinderDeskPanel.this); }

        private int cell(double x, double y) {
            int col = (int)Math.floor((x - LEFT) / CELL);
            int row = (int)Math.floor((y - TOP) / CELL);
            return col < 0 || col >= WIDTH || row < 0 || row >= HEIGHT ? -1 : col + row * WIDTH;
        }

        private void paint(int i) {
            if (i == last || i < 0) return;
            if (last >= 0 && last / WIDTH == i / WIDTH) {
                int step = Integer.signum(i - last);
                for (int j = last + step; j != i; j += step) send(brush.name(), j, 0);
            }
            send(brush.name(), i, 0);
            last = i;
        }

        @Override public boolean onMousePressed(MouseButton button) {
            if (!loaded || !isMouseOver() || pause > 0 || board.phase() == Phase.DONE) return false;
            dx = getMouseX();
            dy = getMouseY();
            int i = cell(dx, dy);
            if (board.phase() == Phase.EDIT && dy < 19) {
                int slot = (int)dx / TAB;
                if (slot < Tool.values().length) selected = Tool.values()[slot];
                return true;
            }
            if (button == MouseButton.LEFT && board.phase() == Phase.EXTENDED && i == board.valve()) {
                send("click", i, 0);
                pause = 12;
            } else if (button == MouseButton.LEFT && board.phase() == Phase.RETURN && covers(board.piston(), i)) {
                grabbed = i;
                dx = 0;
            } else if (board.phase() == Phase.EDIT && i >= 0) {
                if (i == SOURCE && button == MouseButton.LEFT) {
                    send("click", i, 0);
                    pause = board.travel() * STEP;
                } else {
                    brush = button == MouseButton.RIGHT ? Tool.ERASE : selected;
                    last = -1;
                    paint(i);
                }
            } else return false;
            return true;
        }

        @Override public boolean onMouseDragged(MouseButton button, double moveX, double moveY) {
            dx += moveX;
            dy += moveY;
            if (grabbed >= 0 && board.phase() == Phase.RETURN) {
                int steps = Math.min(board.travel(), (int)(-dx / CELL));
                if (steps > 0) {
                    send("drag", grabbed, steps);
                    grabbed -= steps;
                    dx += steps * CELL;
                }
                return true;
            }
            if (brush != Tool.WALL && brush != Tool.ERASE) return false;
            paint(cell(dx, dy));
            return true;
        }

        @Override public void onMouseReleased(MouseButton button) {
            grabbed = -1;
            brush = null;
        }

        @Override public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
            if (!loaded) return;
            boolean edit = board.phase() == Phase.EDIT;
            int travel = Math.max(0, board.travel() - (board.open() ? 0 : (pause + STEP - 1) / STEP));
            int piston = board.piston() - board.travel() + travel;
            if (edit) {
                Component[] labels = {t("research.cylinder_wall", board.remaining()),
                        t("research.cylinder_piston", piston < 0 ? 1 : 0),
                        t("research.cylinder_valve", board.valve() < 0 ? 1 : 0), t("research.cylinder_erase")};
                for (int i = 0; i < labels.length; i++) {
                    boolean active = selected.ordinal() == i;
                    g.fill(x + i*TAB, y, x + i*TAB + 50, y + 17, active ? 0xFF325D56 : 0x44725437);
                    g.drawString(getFont(), labels[i], x + i*TAB + (50 - getFont().width(labels[i])) / 2,
                            y + 4, active ? 0xFFFFFAD8 : INK, false);
                }
            } else {
                g.drawString(getFont(), t("research.cylinder_travel", travel), x + LEFT, y + 4, INK, false);
            }
            if (!edit && chamber == null) chamber = board.chamber(piston, board.open());
            int left = x + LEFT, top = y + TOP;
            g.fill(left - 1, top - 1, left + CELL * WIDTH, top + CELL * HEIGHT, 0xFF94896B);
            boolean flash = ticks % 20 < 12 && pause == 0;
            for (int i = 0; i < SIZE; i++) {
                int a = left + i % WIDTH * CELL, b = top + i / WIDTH * CELL;
                int color = 0xFFEDE5CD;
                if (!edit && chamber.gas().get(i) && (!board.open() || pause > 0))
                    color = board.open() ? 0xFFABCED2 : 0xFFEFB366;
                if (board.wall(i)) color = 0xFF718E7B;
                if (i == SOURCE) color = 0xFF924727;
                if (i == board.valve()) color = 0xFF306866;
                g.fill(a, b, a+12, b+12, color);
                if (i == SOURCE || i == board.valve()) {
                    String icon = i == SOURCE ? "→" : board.open() ? "↕" : "⊖";
                    g.drawString(getFont(), icon, a + (12-getFont().width(icon))/2, b+2, 0xFFFFE9B3, false);
                    if (flash && (i == SOURCE && edit && piston >= 0 && board.valve() >= 0
                            || i == board.valve() && board.phase() == Phase.EXTENDED))
                        g.renderOutline(a-1,b-1,14,14,0xFFFFED64);
                } else if (!edit && chamber.path().get(i) && (board.open() || pause == 0)) {
                    g.fill(a+4,b+4,a+8,b+8,board.open() ? 0xFF2273A5 : 0xFFBC3227);
                }
            }
            if (piston >= 0) {
                int a = left + piston % WIDTH * CELL, b = top + piston / WIDTH * CELL;
                g.fill(a,b,a+25,b+38,0xFFBF9253);
                g.fill(a+3,b,a+5,b+38,0xFF6F4723);
                g.fill(a+9,b+17,a+24,b+21,0xFF585846);
                g.renderOutline(a,b,25,38,INK);
                if (board.phase() == Phase.RETURN && flash) {
                    g.renderOutline(a-1,b-1,27,40,0xFFFFED64);
                    g.drawString(getFont(),"←",a+9,b+7,0xFFFFFFFF,true);
                }
            }
            int hovered = cell(getMouseX(), getMouseY());
            if (edit && hovered >= 0) {
                boolean ram = selected == Tool.PISTON;
                int a = left + hovered % WIDTH * CELL, b = top + hovered / WIDTH * CELL;
                boolean fits = !ram || board.fits(hovered);
                g.renderOutline(a,b,ram && fits ? 25 : 12,ram && fits ? 38 : 12,fits ? INK : 0xFFB3422F);
            }
            var message = t(pause > 0 ? board.open() ? "research.cylinder_vent" : "research.cylinder_push" : board.message());
            int lineY = y+116;
            for (var line : JournalDraw.wrap(getFont(), message, 207)) {
                g.drawString(getFont(), line, x+1, lineY, board.phase() == Phase.FAILED ? 0xFF912E1A : INK, false);
                lineY += 10;
            }
        }
    }
}
