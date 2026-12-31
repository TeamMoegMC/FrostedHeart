package com.teammoeg.frostedresearch.knowledge.client.ui;

import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeClientState;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData;
import com.teammoeg.frostedresearch.knowledge.client.ui.ResearchDossierPage.Button;
import com.teammoeg.frostedresearch.knowledge.experiment.CircuitQuestion;
import com.teammoeg.frostedresearch.knowledge.network.FieldActionPacket;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

import static com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme.*;

/**
 * The notebook and drawing desk read the same current assignment. Only the drawing desk
 * offers hints, evidence and a reset. The only local state is which sections the reader opened.
 */
public final class FieldTrialPage {
    private final Runnable refresh;
    private String identity = "";
    private boolean showTable, showHistory, earlier;
    private int hint;
    private long selectedTick = -1, confirmSerial = -1;

    public FieldTrialPage(Runnable refresh) {
        this.refresh = refresh;
    }

    /** Labels shared by the two pages and the markers above the physical blocks. */
    public static Component text(String key, Object... args) {
        return Component.translatable("field.frostedresearch." + key, args);
    }

    /** The first lever keeps its identity when the second is added. */
    public static Component role(int question, String role) {
        return text("role." + (question == 1 && role.equals("a") ? "single" : role));
    }

    /** Including the question in the scroll anchor reveals the new assignment after a teammate completes one. */
    public int question(KnowledgeJournalData.Run run) {
        return KnowledgeClientState.fieldTrials().getCompound(run.id()).getInt("question");
    }

    /** The whole read-only assignment, also used verbatim by the notebook. */
    public static void step(ResearchDossierPage page, CompoundTag trial) {
        String kind = trial.getString("kind");
        if (!kind.isEmpty()) {
            page.paragraph(text(kind + ".objective"), INK);
            boolean staff = trial.getBoolean("staffed");
            int current = trial.getInt("progress"), target = trial.getInt("target");
            if (staff) page.paragraph(text(trial.getBoolean("operator") ? "operating" : "staffed"), ACCENT);
            else page.paragraph(text(kind + ".method"), MUTED);
            if (kind.equals("basin_fire")) {
                page.paragraph(text("message.basin_progress", current), PINE);
            } else if (kind.equals("water")) {
                page.paragraph(text("message.water_progress", current, target), PINE);
            } else if (kind.equals("heat")) {
                page.paragraph(current < 100 ? text("message.heat_progress", current / 20)
                        : text("message.heat_warm", (current - 100) / 20), PINE);
                if (trial.contains("temperature")) page.paragraph(text("heat.temperatures", trial.getString("temperature")), INK);
            }
            page.progress(1, target > 0 ? (float)current / target : 0, Component.empty(), PINE);
            String reason = trial.getString("reason");
            if (!staff && !reason.isEmpty()) page.paragraph(text("message." + reason), ACCENT);
            return;
        }
        int q = trial.getInt("question");
        if (q < 1 || q > 3) return;
        int total = CircuitQuestion.of(q).combinations();
        int verified = Integer.bitCount(trial.getInt("verified"));
        page.paragraph(text("question", q, text("q" + q + ".title")), ACCENT);
        page.paragraph(text("q" + q + ".objective"), INK);
        page.paragraph(text("q" + q + ".method"), MUTED);
        page.paragraph(text("deadline", trial.getInt("deadline")), BRASS_DARK);
        page.paragraph(text("progress", verified, total), PINE);
        page.progress(total, verified / (float) total, Component.empty(), PINE);
        if (trial.getBoolean("staffed")) page.paragraph(text("staffed"), ACCENT);
    }

    /** Replaces the generic observation prompt only for the matching active requirement. */
    public boolean append(ResearchDossierPage page, KnowledgeJournalData.Run run,
                          KnowledgeJournalData.Requirement requirement, boolean editable) {
        var trial = KnowledgeClientState.fieldTrials().getCompound(run.id());
        if (!requirement.id().equals(trial.getString("requirement"))) return false;
        if (trial.contains("kind")) {
            step(page, trial);
            return true;
        }
        if (!requirement.type().equals("observation")) return false;
        int q = trial.getInt("question");
        if (q < 1) return false;
        enter(run.id(), q);
        if (q > 3 || requirement.satisfied()) {
            page.paragraph(text("complete"), PINE);
            history(page, trial, true);
            return true;
        }
        step(page, trial);
        page.buttons(List.of(toggle(showTable ? "hide_table" : "table", () -> showTable = !showTable),
                toggle(showHistory ? "hide_readings" : "readings", () -> showHistory = !showHistory)));
        if (showTable) {
            page.block(new Expected(q, trial.getInt("verified")));
            page.paragraph(text("continuous"), MUTED);
        }
        history(page, trial, false);
        page.buttons(List.of(toggle("hint." + hint, () -> hint = (hint + 1) % 4)));
        if (hint > 0) {
            page.beginNote();
            for (int i = 1; i <= hint; i++) page.paragraph(text("q" + q + ".hint" + i), i == 1 ? ACCENT : INK);
            page.endNote();
            if (hint == 3) {
                page.block(new Wiring(q));
                page.paragraph(text("orientation"), MUTED);
            }
        }
        if (editable && !trial.getBoolean("staffed") && trial.getInt("verified") != 0) {
            boolean confirming = confirmSerial == KnowledgeClientState.serial();
            page.buttons(List.of(new Button(text(confirming ? "retry_confirm" : "retry"), null, false, true,
                    List.of(text("retry_help")), () -> {
                if (confirming) {
                    FRNetwork.INSTANCE.sendToServer(new FieldActionPacket(FieldActionPacket.Action.RETRY,
                            run.id(), "", InteractionHand.MAIN_HAND, q));
                    confirmSerial = -1;
                } else confirmSerial = KnowledgeClientState.serial();
                refresh.run();
            })));
        }
        return true;
    }

    /** The accepted measurements stay readable under the completed stage even after work moves to the lab. */
    public void completed(ResearchDossierPage page, KnowledgeJournalData.Run run,
                          List<KnowledgeJournalData.Requirement> requirements) {
        var trial = KnowledgeClientState.fieldTrials().getCompound(run.id());
        if (trial.isEmpty() || trial.contains("kind") || requirements.stream().noneMatch(r -> r.id().equals(trial.getString("requirement")))) return;
        enter(run.id(), trial.getInt("question"));
        history(page, trial, true);
    }

    private void enter(String run, int question) {
        String id = run + "/" + question;
        if (id.equals(identity)) return;
        identity = id;
        showHistory = showTable = earlier = false;
        hint = 0;
        selectedTick = confirmSerial = -1;
    }

    private Button toggle(String key, Runnable action) {
        return new Button(text(key), null, false, true, List.of(text(key)), () -> {
            confirmSerial = -1;
            action.run();
            refresh.run();
        });
    }

    private void history(ResearchDossierPage page, CompoundTag trial, boolean complete) {
        if (complete)
            page.buttons(List.of(toggle(showHistory ? "hide_readings" : "readings", () -> showHistory = !showHistory)));
        if (!showHistory) return;
        var readings = trial.getList("readings", Tag.TAG_COMPOUND);
        int current = trial.getInt("question"), lastQuestion = 0;
        if (!complete && current > 1)
            page.buttons(List.of(toggle(earlier ? "current_only" : "include_earlier", () -> earlier = !earlier)));
        for (int i = readings.size() - 1; i >= 0; i--) {
            var row = readings.getCompound(i);
            int q = row.getInt("question");
            if (!complete && !earlier && q != current) continue;
            if (q != lastQuestion) {
                page.paragraph(text("question", q, text("q" + q + ".title")), SLATE);
                lastQuestion = q;
            }
            long tick = row.getLong("tick");
            boolean expanded = selectedTick == tick;
            var outcome = text("outcome." + row.getString("outcome"));
            var summary = text("summary", row.getInt("round"), inputs(q, row.getInt("after")), outcome);
            page.buttons(List.of(new Button(summary, null, expanded, true, List.of(summary), () -> {
                selectedTick = expanded ? -1 : tick;
                refresh.run();
            })));
            if (expanded) detail(page, row, q, outcome);
        }
        if (lastQuestion == 0) page.paragraph(text("no_readings"), MUTED);
    }

    private static Component inputs(int question, int input) {
        return text(question == 1 ? "input.single." + input : "input.pair." + input);
    }

    private static Component lamp(boolean lit) {
        return text(lit ? "lit" : "dark");
    }

    /** Relative times are redstone ticks and absolute timestamps are game ticks. */
    private static String redstoneTicks(int ticks) {
        return ticks % 2 == 0 ? Integer.toString(ticks / 2) : ticks / 2 + ".5";
    }

    private static void detail(ResearchDossierPage page, CompoundTag row, int q, Component outcome) {
        page.beginNote();
        page.paragraph(outcome, row.getString("outcome").equals("pass") ? PINE : CRIMSON);
        String operator = row.getString("operator");
        page.paragraph(text("operator", operator.isBlank() ? text("researcher") : Component.literal(operator),
                role(q, row.getString("lever"))), INK);
        int before = row.getInt("before");
        page.paragraph(text("inputs", inputs(q, before), inputs(q, row.getInt("after"))), INK);
        boolean from = CircuitQuestion.of(q).lit(before);
        boolean expected = row.getBoolean("expected");
        page.paragraph(text("expected", lamp(from), lamp(expected)), ACCENT);
        boolean state = row.getBoolean("initial");
        var changes = lamp(state).copy();
        for (int at : row.getIntArray("changes")) {
            state = !state;
            changes.append(text("change", redstoneTicks(at), lamp(state)));
        }
        page.paragraph(text("observed", changes, lamp(row.getBoolean("actual"))), INK);
        int response = row.getInt("response");
        Component timing = response >= 0 ? text(response == 0 ? "immediate" : "elapsed", redstoneTicks(response))
                : text(from == expected ? "hold" : "no_response");
        page.paragraph(text("time", timing, redstoneTicks(row.getInt("end"))), MUTED);
        long tick = row.getLong("tick");
        page.paragraph(text("ticks", tick, tick + 2L * row.getInt("deadline")), MUTED);
        page.endNote();
    }

    /** Columns use full device names and the checked rows correspond to this round's input bit set. */
    private record Expected(int question, int verified) implements ResearchDossierPage.Block {
        private static final int ROW = 14;

        @Override
        public int height(Font font, int width) {
            return (1 + CircuitQuestion.of(question).combinations()) * ROW + 4;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            var circuit = CircuitQuestion.of(question);
            int columns = question == 1 ? 2 : 3;
            int cell = (w - 14) / columns;
            g.fill(x, y, x + w, y + ROW, PAPER_DARK);
            for (int i = 0; i < columns; i++) {
                var label = i == columns - 1 ? text("lamp_header") : role(question, i == 0 ? "a" : "b");
                center(g, font, label, x + 14 + cell * i, y, cell, INK);
            }
            for (int input = 0; input < circuit.combinations(); input++) {
                int top = y + (input + 1) * ROW;
                boolean done = (verified & (1 << input)) != 0;
                if (done || (input & 1) == 0) g.fill(x, top, x + w, top + ROW, done ? SELECT_WASH : RULE_FAINT);
                (done ? JournalIcons.MINI_CHECK_ON : JournalIcons.MINI_CHECK_OFF).draw(g, x + 2, top + 2, 10, 10);
                for (int i = 0; i < columns - 1; i++) {
                    boolean on = (input & (1 << i)) != 0;
                    center(g, font, text(on ? "on" : "off"), x + 14 + cell * i, top, cell, on ? INK : MUTED);
                }
                boolean lit = circuit.lit(input);
                center(g, font, lamp(lit), x + 14 + cell * (columns - 1), top, cell, lit ? BRASS_DARK : INK);
            }
        }

        private static void center(GuiGraphics g, Font font, Component label, int x, int y, int w, int color) {
            g.drawString(font, label, x + (w - font.width(label)) / 2, y + 3, color, false);
        }
    }

    /** The final hint uses the same 8×3 plan as the staffed build. Empty spaces stay visible on the grid. */
    private static final class Wiring implements ResearchDossierPage.Block {
        private final int question;
        private final List<ItemStack> cells = new ArrayList<>(24);

        Wiring(int question) {
            this.question = question;
            var circuit = CircuitQuestion.of(question);
            for (int i = 0; i < 24; i++) {
                cells.add(switch (circuit.cell(i % 8, i / 8)) {
                    case "a", "b" -> new ItemStack(Items.LEVER);
                    case "lamp" -> new ItemStack(Items.REDSTONE_LAMP);
                    case "stone" -> new ItemStack(Items.STONE);
                    case "torch" -> new ItemStack(Items.REDSTONE_TORCH);
                    case "dust" -> new ItemStack(Items.REDSTONE);
                    default -> ItemStack.EMPTY;
                });
            }
        }

        static int cellSize(int width) {
            return Math.min(22, (width - 10) / 8);
        }

        @Override
        public int height(Font font, int width) {
            return 3 * cellSize(width) + 14;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            int size = cellSize(w), left = x + (w - 8 * size) / 2;
            JournalIcons.BLUEPRINT.draw(g, left - 5, y, 8 * size + 10, 3 * size + 10);
            int side = Math.min(16, size - 2);
            for (int i = 0; i < cells.size(); i++) {
                int cx = left + i % 8 * size, cy = y + 5 + i / 8 * size;
                boolean over = mx >= cx - x && mx < cx - x + size && my >= cy - y && my < cy - y + size;
                g.fill(cx, cy, cx + size - 1, cy + size - 1, over ? 0x66FFE1A0 : 0x306CA9CA);
                if (cells.get(i).isEmpty()) continue;
                var pose = g.pose();
                pose.pushPose();
                pose.translate(cx + (size - side) / 2, cy + (size - side) / 2, 0);
                pose.scale(side / 16f, side / 16f, 1);
                g.renderFakeItem(cells.get(i), 0, 0);
                pose.popPose();
            }
        }

        /** The cell with something on it there, or -1. */
        private int index(int mx, int my, int w) {
            int size = cellSize(w), px = mx - (w - 8 * size) / 2, py = my - 5;
            if (px < 0 || px >= size * 8 || py < 0 || py >= size * 3) return -1;
            int index = py / size * 8 + px / size;
            return cells.get(index).isEmpty() ? -1 : index;
        }

        @Override
        public void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
            int index = index(mx, my, w);
            if (index < 0) return;
            String name = CircuitQuestion.of(question).cell(index % 8, index / 8);
            tooltip.accept(name.equals("a") || name.equals("b") ? role(question, name) : cells.get(index).getHoverName());
        }

        @Override
        public Object ingredient(Font font, int mx, int my, int w) {
            int index = index(mx, my, w);
            return index < 0 ? null : cells.get(index);
        }
    }
}
