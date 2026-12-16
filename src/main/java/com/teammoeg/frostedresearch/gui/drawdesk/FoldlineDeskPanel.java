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
        for (int i = 0; i < drawing.routes().length; i++) {
            var route = drawing.routes()[i];
            String letter = String.valueOf((char) ('A' + i));
            Component status = game.pipe != null
                    ? t("research.heat_route", letter, Integer.bitCount(route.heated()))
                    : t(route.end() == game.exits[i] ? "research.foldline_connected" : "research.foldline_open", letter);
            g.drawString(getFont(), status, x + 130, line, COLORS[i], false);
            line += 11;
        }
        if (game.pipe != null) {
            int count = Integer.bitCount(drawing.heated());
            g.drawString(getFont(), t("research.heat_count", count, game.pipe.rows() * 2), x + 130, line,
                    count >= game.pipe.goal() ? COLORS[1] : INK, false);
            g.drawString(getFont(), t("research.heat_goal", game.pipe.goal()), x + 130, line + 11, INK, false);
        }
        if (done) g.drawString(getFont(), t("research.foldline_won"), x+3,y+132,INK,false);
    }
    private final class Grid extends UIElement {
        Grid() { super(FoldlineDeskPanel.this); }
        @Override public boolean onMousePressed(MouseButton button) {
            if (!isMouseOver() || game==null || (button!=MouseButton.LEFT && button!=MouseButton.RIGHT)) return false;
            int mx = (int) getMouseX(), my = (int) getMouseY();
            int cell = mx / CELL + STRIDE * (my / CELL);
            for (int i = 0; i < game.entries.length; i++) {
                boolean source = game.pipe == null ? cell == game.entries[i]
                        : Math.abs(mx - sourceX(0, i)) <= 6 && Math.abs(my - cy(0, game.entries[i])) <= 6;
                if (source || (i < game.exits.length && cell == game.exits[i])) {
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
        /** Two letters share the central cell. Draw and hit-test them at the same offsets. */
        private int sourceX(int x, int ray) {
            int center = cx(x, game.entries[ray]);
            return game.pipe == null ? center : center + (ray == 0 ? -7 : 7);
        }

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
            for (int i = 0; i < game.entries.length; i++)
                port(g, sourceX(x, i), cy(y, game.entries[i]), i, true);
            for (int i = 0; i < game.exits.length; i++)
                port(g, cx(x, game.exits[i]), cy(y, game.exits[i]), i, false);
        }

        /** Pipe targets sit between mirror columns. A filled window carries the ink of its crossing ray. */
        private void drawPipe(GuiGraphics g, int x, int y, FoldlineGame.Pipe pipe) {
            int left = x + pipe.left() * CELL, right = x + pipe.right() * CELL;
            int top = y + (pipe.top() - 1) * CELL + CELL / 2;
            int bottom = top + (pipe.rows() + 1) * CELL;
            int edge = 0xFF806D51;
            g.fill(left - 1, bottom - 1, right + 1, bottom + 1, edge);
            for (int arm = 0; arm < 2; arm++) {
                int px = arm == 0 ? left : right;
                g.fill(px - 1, top, px + 1, bottom, edge);
                g.fill(px - 3, top - 1, px + 3, top + 1, edge);
                for (int row = 0; row < pipe.rows(); row++) {
                    int py = top + (row + 1) * CELL;
                    int bit = pipe.bit(arm, row);
                    boolean a = focus != 1 && (drawing.routes()[0].heated() & bit) != 0;
                    boolean b = focus != 0 && (drawing.routes()[1].heated() & bit) != 0;
                    if (!a && !b) {
                        g.fill(px - 2, py - 6, px + 2, py + 7, 0xFFECE0C3);
                        g.renderOutline(px - 2, py - 6, 4, 13, edge);
                    } else {
                        if (a) g.fill(px - 2, py - 6, px + 2, b ? py : py + 7, COLORS[0]);
                        if (b) g.fill(px - 2, a ? py : py - 6, px + 2, py + 7, COLORS[1]);
                    }
                }
            }
        }

        private void port(GuiGraphics g, int xx, int yy, int ray, boolean source) {
            int color = COLORS[ray];
            if (source) g.fill(xx - 6, yy - 6, xx + 7, yy + 7, color);
            else g.renderOutline(xx - 6, yy - 6, 13, 13, color);
            g.drawString(getFont(), String.valueOf((char) ('A' + ray)), xx - 3, yy - 4,
                    source ? 0xFFFFF1D3 : color, false);
        }
    }
}
