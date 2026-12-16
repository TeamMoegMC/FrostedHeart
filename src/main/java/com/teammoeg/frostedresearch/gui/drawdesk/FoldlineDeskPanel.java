package com.teammoeg.frostedresearch.gui.drawdesk;

import com.teammoeg.frostedresearch.knowledge.game.DeskCompletion;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalButton;
import com.teammoeg.frostedresearch.knowledge.game.FoldlineGame;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.Action;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.List;
import java.util.UUID;

import static com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t;
import static com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme.*;
import static com.teammoeg.frostedresearch.knowledge.game.FoldlineGame.STRIDE;

public final class FoldlineDeskPanel extends TimedDeskPanel {
    private static final int CELL = 17;
    private static final int[] COLORS = {0xFF99471D, 0xFF147381, 0xFF78449A};
    private final ArrayDeque<String> undo = new ArrayDeque<>();
    private UUID pending;
    private FoldlineGame game;
    private FoldlineGame.Drawing drawing;
    private String mirrors = "";
    private boolean unavailable;
    private int focus = -1;
    private JournalButton stamp, revert, reset, reroll;

    public FoldlineDeskPanel(DrawDeskLayer parent, DrawDeskScreen desk, String run, String task, Component title) {
        super(parent, desk, run, task, title);

        setPosAndSize(165, 25, 213, 163);
    }
    @Override protected DeskCompletion offer() { return game == null ? null : DeskCompletion.forGame(FoldlineGame.ID, game.level); }
    public String statusKey() { return game != null && game.pipe != null ? "research.heat_controls" : "research.foldline_controls"; }
    public void start() { send(Action.START_FOLDLINE, ""); }
    private void send(Action action, String value) {
        if (pending != null) return;
        String previous = game == null ? "" : game.seed + "/" + mirrors;
        var packet = new KnowledgeWorkbenchActionPacket(desk.getTile().getBlockPos(), action, List.of(), run, previous, value, task);
        pending = packet.requestId();
        FRNetwork.INSTANCE.sendToServer(packet);
    }
    public void receive(CompoundTag payload) {
        if (!payload.hasUUID("request") || !payload.getUUID("request").equals(pending)) return;
        pending = null;
        var paper = payload.getCompound("foldline");
        unavailable = !paper.contains("seed");
        if (unavailable) { game = null; return; }
        if (game == null || game.seed != paper.getLong("seed") || game.level != paper.getInt("level")) {
            game = new FoldlineGame(paper.getInt("level"), paper.getLong("seed"));
            focus = -1;
            undo.clear();
        }
        mirrors = paper.getString("mirrors");
        drawing = game.evaluate(mirrors);
        done = paper.getBoolean("done");
    }
    private void edit(String next) {
        if (pending != null || done || next.equals(mirrors)) return;
        undo.push(mirrors);
        send(Action.EDIT_FOLDLINE, next);
    }
    private JournalButton button(String key, int x, int y, int width, Runnable action) {
        var b = new JournalButton(this, t("research." + key), false, action);
        b.setPosAndSize(x, y, width, 16); add(b);
        return b;
    }
    @Override public void addUIElements() {
        var grid = new Grid();
        grid.setPosAndSize(2, 15, CELL * STRIDE, CELL * STRIDE); add(grid);
        revert = button("foldline_undo", 129, 64, 79, () -> {
            if (pending == null && !undo.isEmpty()) send(Action.EDIT_FOLDLINE, undo.pop());
        });
        reset = button("foldline_reset", 129, 82, 79, () -> edit(game.draft));
        reroll = button("foldline_reroll", 129, 100, 79, () -> send(Action.REROLL_FOLDLINE, ""));
        addAutoButton(129, 118, 79, 16);
        stamp = button("foldline_stamp", 2, 142, 100, () -> send(Action.STAMP_FOLDLINE, ""));
        button("airflow_back", 108, 142, 100, desk::closeDeskGame);
    }
    @Override public void alignWidgets() {}
    @Override public void tick() {
        super.tick();
        if (stamp == null) return;
        boolean edit = game != null && !done && pending == null;
        stamp.setEnabled(edit && drawing.solved()); revert.setEnabled(edit && !undo.isEmpty());
        reroll.setEnabled(edit && game.canReroll()); reset.setEnabled(edit && !mirrors.equals(game.draft));
    }
    @Override public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint rh) {
        super.render(g,x,y,w,h,rh);
        g.drawString(getFont(), t(game != null && game.pipe != null ? "research.heat_start" : "research.foldline_start"), x+4,y+1, INK,false);
        if (game == null) {
            g.drawString(getFont(), t(unavailable ? "research.unchanged" : "research.foldline_loading"), x+4,y+24,MUTED,false);
            return;
        }
        int used = drawing.used();
        g.drawString(getFont(), t("research.foldline_budget", used, game.budget), x+130,y+4,used>game.budget ? COLORS[0] : INK,false);
        int line = y + 18;
        if (game.pipe != null) {
            int count = Integer.bitCount(drawing.heated());
            g.drawString(getFont(), t("research.heat_count", count, game.pipe.rows() * 2), x + 130, line,
                    count >= game.pipe.goal() ? COLORS[1] : INK, false);
            line += 12;
        }
        for (int i = 0; i < game.exits.length; i++) {
            boolean connected = drawing.routes()[i].end() == game.exits[i];
            Component name = game.pipe != null ? t("research.heat_exit") : Component.literal(String.valueOf((char) ('A' + i)));
            Component status = t(connected ? "research.foldline_connected" : "research.foldline_open", name);
            int color = game.pipe == null ? COLORS[i] : connected ? COLORS[1] : COLORS[0];
            g.drawString(getFont(), status, x + 130, line, color, false);
            line += 11;
        }
        if (done) g.drawString(getFont(), t("research.foldline_won"), x+3,y+132,INK,false);
    }
    private final class Grid extends UIElement {
        Grid() { super(FoldlineDeskPanel.this); }
        @Override public boolean onMousePressed(MouseButton button) {
            if (!isMouseOver() || game==null || (button!=MouseButton.LEFT && button!=MouseButton.RIGHT)) return false;
            int mx = (int) getMouseX(), my = (int) getMouseY();
            int cell = mx / CELL + STRIDE * (my / CELL);
            for (int i = 0; game.sources.length > 1 && i < game.exits.length; i++) {
                if (cell == game.sources[i].cell() || cell == game.exits[i]) {
                    focus = focus == i ? -1 : i;
                    return true;
                }
            }
            if(done || pending!=null) return true;
            for(int i=0;i<game.pads.length;i++) if(cell==game.pads[i]) {
                char[] next=mirrors.toCharArray();
                next[i]=button==MouseButton.RIGHT ? '0' : (char)('0'+(next[i]-'0'+1)%3);
                edit(new String(next)); break;
            }
            return true;
        }
        private int cx(int x,int cell) { return x+CELL*(cell%STRIDE)+CELL/2; }
        private int cy(int y,int cell) { return y+CELL*(cell/STRIDE)+CELL/2; }

        @Override public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint rh) {
            if (game == null) return;
            g.fill(x, y, x + w, y + h, 0xFFECE0C3);
            for (int i = 1; i < STRIDE - 1; i++) {
                int d = i * CELL + CELL / 2;
                g.hLine(x + CELL, x + w - CELL, y + d, 0xFFD3C8AE);
                g.vLine(x + d, y + CELL, y + h - CELL, 0xFFD3C8AE);
            }
            if (game.pipe != null) drawPipe(g, x, y, game.pipe);
            for (int ray = 0; ray < drawing.routes().length; ray++) {
                if (focus >= 0 && focus != ray) continue;
                int[] cells = drawing.routes()[ray].cells();
                for (int i = 1; i < cells.length; i++) {
                    int a = cells[i - 1], b = cells[i];
                    if (a / STRIDE == b / STRIDE) g.hLine(cx(x, a), cx(x, b), cy(y, a), COLORS[ray]);
                    else g.vLine(cx(x, a), cy(y, a), cy(y, b), COLORS[ray]);
                }
            }
            for (int i = 0; i < game.pads.length; i++) {
                int xx = cx(x, game.pads[i]), yy = cy(y, game.pads[i]);
                g.renderOutline(xx - 6, yy - 6, 13, 13, 0xFF9D927C);
                char mirror = mirrors.charAt(i);
                if (mirror != '0') for (int j = -4; j <= 4; j++) {
                    int dy = mirror == '1' ? -j : j;
                    g.fill(xx + j, yy + dy, xx + j + 1, yy + dy + 2, INK);
                }
            }
            for (int i = 0; i < game.sources.length; i++) {
                var source = game.sources[i];
                int xx = cx(x, source.cell()), yy = cy(y, source.cell());
                if (source.bidirectional()) doubleArrow(g, xx, yy, COLORS[i], (source.direction() & 1) == 1);
                else port(g, xx, yy, i, true);
            }
            for (int i = 0; i < game.exits.length; i++)
                port(g, cx(x, game.exits[i]), cy(y, game.exits[i]), i, false);
        }

        /** The same solid square as a lettered inlet, marked with the two directions of emission. */
        private void doubleArrow(GuiGraphics g, int x, int y, int color, boolean horizontal) {
            g.fill(x - 6, y - 6, x + 7, y + 7, color);
            int ink = 0xFFFFF1D3;
            if (horizontal) g.hLine(x - 4, x + 4, y, ink);
            else g.vLine(x, y - 5, y + 5, ink);
            for (int sign = -1; sign <= 1; sign += 2) {
                for (int i = 1; i <= 3; i++) {
                    int tip = sign * (5 - i);
                    if (horizontal) g.vLine(x + tip, y - i - 1, y + i + 1, ink);
                    else g.hLine(x - i, x + i, y + tip, ink);
                }
            }
        }

        /** The pipe follows the same cell centers as the rays and mirror mounts. */
        private void drawPipe(GuiGraphics g, int x, int y, FoldlineGame.Pipe pipe) {
            int left = cx(x, pipe.cell(0, 0)), right = cx(x, pipe.cell(1, 0));
            int top = cy(y, pipe.cell(0, 0)) - CELL;
            int bottom = cy(y, pipe.cell(0, pipe.rows() - 1)) + CELL;
            int edge = 0xFF806D51;
            g.fill(left - 1, bottom - 1, right + 2, bottom + 2, edge);
            for (int arm = 0; arm < 2; arm++) {
                int px = arm == 0 ? left : right;
                g.fill(px - 1, top, px + 2, bottom, edge);
                g.fill(px - 3, top - 1, px + 4, top + 2, edge);
                for (int row = 0; row < pipe.rows(); row++) {
                    int cell = pipe.cell(arm, row);
                    int py = cy(y, cell);
                    boolean hot = (drawing.heated() & pipe.section(cell)) != 0;
                    g.fill(px - 3, py - 6, px + 4, py + 7, hot ? COLORS[0] : 0xFFECE0C3);
                    if (!hot) g.renderOutline(px - 3, py - 6, 7, 13, edge);
                }
            }
        }

        private void port(GuiGraphics g, int xx, int yy, int ray, boolean source) {
            boolean arrow = game.pipe != null;
            int color = arrow && !source && drawing.routes()[ray].end() == game.exits[ray] ? COLORS[1] : COLORS[ray];
            int ink = source ? 0xFFFFF1D3 : color;
            if (source) g.fill(xx - 6, yy - 6, xx + 7, yy + 7, color);
            else {
                if (arrow) g.fill(xx - 6, yy - 6, xx + 7, yy + 7, 0xFFECE0C3);
                g.renderOutline(xx - 6, yy - 6, 13, 13, color);
            }
            if (arrow) {
                g.fill(xx - 1, yy - 1, xx + 2, yy + 5, ink);
                for (int i = 0; i <= 4; i++) g.hLine(xx - i, xx + i, yy - 4 + i, ink);
            } else g.drawString(getFont(), String.valueOf((char) ('A' + ray)), xx - 3, yy - 4, ink, false);
        }
    }
}
