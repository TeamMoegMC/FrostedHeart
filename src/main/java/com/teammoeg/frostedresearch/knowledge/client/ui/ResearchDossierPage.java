/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedresearch.knowledge.client.ui;

import com.teammoeg.chorda.client.CInputHelper.Cursor;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.client.icon.CIcons.CTextureIcon;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeIcon;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

/**
 * 研究页：像在翻一本研究札记，从上往下是可能的成果、概述、前置与各个步骤，可以滚动。完成的步骤保留当时的内容，当前步骤列出任务、
 * 进度与操作按钮，后面的步骤只写序号。需要突出的东西画成贴在纸上的便签，不画成凸起的卡片。
 * <p>
 * The research page, read like a research notebook: possible results, the overview, prerequisites and the steps, top
 * to bottom, scrolling. Done steps keep what they held; the current step lists its tasks with their progress and
 * buttons; later steps show only their number. What needs to stand out is drawn as a note stuck to the page rather than
 * as a raised card.
 */
public final class ResearchDossierPage extends UIElement {
    private static final int LINE = 11;
    private static final int BAR = 7;
    /** A pale paper note, its adhesive strip and its shadow. */
    private static final int NOTE = 0xFFF5E9B0, NOTE_STRIP = 0xFFE6D27E, NOTE_SHADOW = 0x30281F16;

    /** One task line: its title, progress text, type emblem and whether it is done. */
    public record Task(Component title, Component progress, @Nullable CTextureIcon emblem, boolean done) {
    }

    /** One prerequisite: its icon, whether it is met, hidden or only a reference, and its tooltip. */
    public record Prereq(KnowledgeIcon glyph, boolean met, boolean hidden, boolean reference, List<Component> tooltip) {
    }

    /** One button drawn on the page. */
    public record Button(Component label, @Nullable CTextureIcon icon, boolean primary, boolean enabled,
                         List<Component> tooltip, Runnable onClick) {
    }

    interface Block {
        int height(Font font, int width);

        /** {@code mx}/{@code my} are local to the block, or -1 when the mouse is elsewhere. */
        void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my);

        default void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
        }

        default boolean click(int mx, int my, int w) {
            return false;
        }

        default boolean clickable(int mx, int my, int w) {
            return false;
        }
    }

    private final List<Block> blocks = new ArrayList<>();
    private final List<Integer> noteStarts = new ArrayList<>();
    private int[] tops = new int[0], heights = new int[0];
    private int total, laidWidth = -1, laidHeight = -1, anchor = -1;
    private Language language;
    private String identity = "";
    private boolean revealAnchor;
    private int scroll;

    public ResearchDossierPage(UIElement parent) {
        super(parent);
    }

    /** Starts the page again; a new identity (another project or run) scrolls back and later reveals the current step. */
    public void begin(String identity) {
        blocks.clear();
        noteStarts.clear();
        anchor = -1;
        laidWidth = -1;
        if (!identity.equals(this.identity)) {
            this.identity = identity;
            scroll = 0;
            revealAnchor = true;
        }
    }

    public void paragraph(Component text, int color) {
        paragraph(text, color, 0);
    }

    public void paragraph(Component text, int color, int indent) {
        if (!text.getString().isBlank()) blocks.add(new Paragraph(text, color, indent));
    }

    public void heading(Component text, @Nullable CTextureIcon emblem) {
        blocks.add(new Heading(text, emblem));
    }

    /** One line led by a small icon. */
    public void line(Component text, @Nullable CTextureIcon icon, int color) {
        blocks.add(new Line(text, icon, color));
    }

    public void outcomes(List<KnowledgeJournalData.Outcome> outcomes) {
        if (!outcomes.isEmpty()) blocks.add(new Outcomes(List.copyOf(outcomes)));
    }

    public void prereqs(List<Prereq> prereqs) {
        if (!prereqs.isEmpty()) blocks.add(new Prereqs(List.copyOf(prereqs)));
    }

    /**
     * A step's header: its number, title and state (done, current, upcoming, skipped or hidden). The first current step
     * on the page is revealed when the page opens.
     */
    public void step(int number, Component title, String status, Component progress) {
        if (status.equals("current") && anchor < 0) anchor = blocks.size();
        blocks.add(new StepHeader(number, title, status, progress));
    }

    public void task(Task task) {
        blocks.add(new TaskLine(task));
    }

    /** One evidence slot: the record that would fill it, or {@code text} explaining why it is empty. */
    public void slot(int index, KnowledgeJournalData.SlotView view, Component text, int color, List<Component> tooltip) {
        blocks.add(new SlotRow(index, view, text, color, List.copyOf(tooltip)));
    }

    /** A bar of {@code segments} cells, filled to {@code fraction}, with a label on its right. */
    public void progress(int segments, float fraction, Component label, int color) {
        blocks.add(new Progress(Math.max(1, segments), () -> fraction, label, color));
    }

    /** Advance a running job's bar from its last synchronized time without rebuilding the page each tick. */
    public void workProgress(DoubleSupplier fraction, Component label, int color) {
        blocks.add(new Progress(1, fraction, label, color));
    }

    /** A label followed by item icons with their counts, starting where paragraphs of the same indent start. */
    public void items(Component label, List<ItemStack> items, int indent) {
        supplies(label, items.stream().map(stack -> new KnowledgeJournalData.Supply(stack.getCount() > 1
                ? stack.getHoverName().copy().append(" ×" + stack.getCount()) : stack.getHoverName(), List.of(stack))).toList(), indent);
    }

    /** The same row for things that may be any member of a tag: the icon cycles by the second, the name stays the tag's. */
    public void supplies(Component label, List<KnowledgeJournalData.Supply> supplies, int indent) {
        List<KnowledgeJournalData.Supply> drawn = supplies.stream().filter(supply -> !supply.icons().isEmpty()).toList();
        if (!drawn.isEmpty()) blocks.add(new Items(label, drawn, indent));
    }

    public void buttons(List<Button> buttons) {
        if (!buttons.isEmpty()) blocks.add(new Buttons(List.copyOf(buttons)));
    }

    /** Starts a note stuck to the page; the blocks added until {@link #endNote()} go on it. */
    public void beginNote() {
        noteStarts.add(blocks.size());
    }

    public void endNote() {
        if (noteStarts.isEmpty()) return;
        int start = noteStarts.remove(noteStarts.size() - 1);
        List<Block> children = new ArrayList<>(blocks.subList(start, blocks.size()));
        blocks.subList(start, blocks.size()).clear();
        if (!children.isEmpty()) blocks.add(new Note(children));
    }

    public void gap(int height) {
        blocks.add(new Gap(height));
    }

    /** Bespoke records such as measured truth tables share the journal's clipping, scrolling and input. */
    void block(Block block) {
        blocks.add(block);
    }

    private int contentWidth(int w) {
        return Math.max(20, w - BAR);
    }

    private void layout() {
        int w = contentWidth(getWidth());
        if (laidWidth == w && laidHeight == getHeight() && language == Language.getInstance() && tops.length == blocks.size()) return;
        laidWidth = w;
        laidHeight = getHeight();
        language = Language.getInstance();
        tops = new int[blocks.size()];
        heights = new int[blocks.size()];
        int y = 0;
        for (int i = 0; i < blocks.size(); i++) {
            tops[i] = y;
            heights[i] = blocks.get(i).height(getFont(), w);
            y += heights[i];
        }
        total = y;
        int max = Math.max(0, total - getHeight());
        if (revealAnchor && getHeight() > 0) {
            // Open on the work at hand when it would start below the fold.
            if (anchor >= 0 && tops[anchor] + 60 > getHeight()) scroll = tops[anchor] - 2;
            revealAnchor = false;
        }
        scroll = Mth.clamp(scroll, 0, max);
    }

    private int hoveredBlock() {
        if (!isMouseOver()) return -1;
        layout();
        int y = (int) getMouseY() + scroll;
        if ((int) getMouseX() >= contentWidth(getWidth())) return -1;
        for (int i = 0; i < blocks.size(); i++) if (y >= tops[i] && y < tops[i] + heights[i]) return i;
        return -1;
    }

    private int localY(int index) {
        return (int) getMouseY() + scroll - tops[index];
    }

    @Override
    public boolean onMouseScrolled(double delta) {
        if (!isMouseOver()) return false;
        layout();
        int max = Math.max(0, total - getHeight());
        if (max == 0) return false;
        scroll = Mth.clamp(scroll - (int) Math.signum(delta) * 24, 0, max);
        return true;
    }

    @Override
    public boolean onMousePressed(MouseButton button) {
        if (!isMouseOver() || button != MouseButton.LEFT) return false;
        int index = hoveredBlock();
        if (index < 0 || !blocks.get(index).click((int) getMouseX(), localY(index), laidWidth)) return false;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
        return true;
    }

    @Override
    public Cursor getCursor() {
        int index = hoveredBlock();
        return index >= 0 && blocks.get(index).clickable((int) getMouseX(), localY(index), laidWidth) ? Cursor.HAND : super.getCursor();
    }

    @Override
    public void getTooltip(TooltipBuilder tooltip) {
        int index = hoveredBlock();
        if (index >= 0) blocks.get(index).tooltip(tooltip, getFont(), (int) getMouseX(), localY(index), laidWidth);
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        layout();
        int hovered = hoveredBlock();
        int mx = (int) getMouseX();
        g.enableScissor(x, y, x + w, y + h);
        for (int i = 0; i < blocks.size(); i++) {
            int top = tops[i] - scroll;
            if (top + heights[i] < 0) continue;
            if (top > h) break;
            boolean over = i == hovered;
            blocks.get(i).render(g, getFont(), x, y + top, laidWidth, over ? mx : -1, over ? localY(i) : -1);
        }
        g.disableScissor();
        if (total > h) JournalDraw.scrollbar(g, x + w - 4, y + 1, h - 2, scroll, total - h, h / (float) total);
    }

    /** A 9x9 step marker: a check when done, a ring with the accent when current, a hollow ring later, a dash when skipped. */
    public static void node(GuiGraphics g, int x, int y, String status) {
        switch (status) {
            case "done" -> JournalIcons.MINI_CHECK_ON.draw(g, x, y, 9, 9);
            case "skipped" -> g.fill(x + 2, y + 4, x + 7, y + 5, KnowledgeUiTheme.DISABLED);
            case "current" -> {
                ring(g, x, y, KnowledgeUiTheme.ACCENT, KnowledgeUiTheme.ACCENT);
                g.fill(x + 3, y + 3, x + 6, y + 6, KnowledgeUiTheme.ON_DARK);
            }
            default -> ring(g, x, y, KnowledgeUiTheme.RULE, KnowledgeUiTheme.PAPER);
        }
    }

    private static void ring(GuiGraphics g, int x, int y, int rim, int fill) {
        g.fill(x + 2, y, x + 7, y + 9, rim);
        g.fill(x, y + 2, x + 9, y + 7, rim);
        g.fill(x + 1, y + 1, x + 8, y + 8, rim);
        g.fill(x + 2, y + 1, x + 7, y + 8, fill);
        g.fill(x + 1, y + 2, x + 8, y + 7, fill);
    }

    private static final class Paragraph implements Block {
        final Component text;
        final int color, indent;
        List<FormattedCharSequence> lines = List.of();
        int wrapped = -1;

        Paragraph(Component text, int color, int indent) {
            this.text = text;
            this.color = color;
            this.indent = indent;
        }

        void wrap(Font font, int w) {
            if (wrapped == w) return;
            wrapped = w;
            lines = JournalDraw.wrap(font, text, Math.max(10, w - indent));
        }

        @Override
        public int height(Font font, int width) {
            wrap(font, width);
            return lines.size() * LINE + 4;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            wrap(font, w);
            for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x + indent, y + i * LINE, color, false);
        }
    }

    private record Heading(Component text, @Nullable CTextureIcon emblem) implements Block {
        @Override
        public int height(Font font, int width) {
            return 19;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            int tx = x;
            if (emblem != null) {
                emblem.draw(g, x, y + 1, 12, 12);
                tx += 15;
            }
            g.drawString(font, JournalDraw.clip(font, text, w - (tx - x)), tx, y + 3, KnowledgeUiTheme.INK, false);
            g.fill(x, y + 14, x + w, y + 15, KnowledgeUiTheme.RULE);
        }
    }

    private record Line(Component text, @Nullable CTextureIcon icon, int color) implements Block {
        @Override
        public int height(Font font, int width) {
            return 13;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            int tx = x;
            if (icon != null) {
                icon.draw(g, x, y, 9, 9);
                tx += 12;
            }
            g.drawString(font, JournalDraw.clip(font, text, w - (tx - x)), tx, y + 1, color, false);
        }

        @Override
        public void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
            if (font.width(text) > w - 12) tooltip.accept(text);
        }
    }

    private record Outcomes(List<KnowledgeJournalData.Outcome> outcomes) implements Block {
        static final int CELL = 23;

        @Override
        public int height(Font font, int width) {
            int perRow = Math.max(1, (width + 3) / CELL);
            return ((outcomes.size() + perRow - 1) / perRow) * CELL + 3;
        }

        int index(int mx, int my, int w) {
            int perRow = Math.max(1, (w + 3) / CELL);
            int column = mx / CELL, row = my / CELL;
            int index = row * perRow + column;
            return mx % CELL < 20 && my % CELL < 20 && column < perRow && index < outcomes.size() ? index : -1;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            int perRow = Math.max(1, (w + 3) / CELL);
            int hovered = mx < 0 ? -1 : index(mx, my, w);
            for (int i = 0; i < outcomes.size(); i++) {
                int cx = x + (i % perRow) * CELL, cy = y + (i / perRow) * CELL;
                KnowledgeIcons.mounted(g, cx, cy, 20, KnowledgeIcons.of(outcomes.get(i)), i == hovered);
                if (outcomes.get(i).known()) {
                    g.pose().pushPose();
                    g.pose().translate(0, 0, 400);
                    JournalIcons.MINI_CHECK_ON.draw(g, cx - 2, cy - 2, 8, 8);
                    g.pose().popPose();
                }
            }
        }

        @Override
        public void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
            int index = index(mx, my, w);
            if (index >= 0) KnowledgeIcons.tooltip(tooltip, font, outcomes.get(index));
        }
    }

    private record Prereqs(List<Prereq> prereqs) implements Block {
        static final int CELL = 23;

        @Override
        public int height(Font font, int width) {
            int perRow = Math.max(1, (width + 3) / CELL);
            return ((prereqs.size() + perRow - 1) / perRow) * CELL + 3;
        }

        int index(int mx, int my, int w) {
            int perRow = Math.max(1, (w + 3) / CELL);
            int column = mx / CELL, row = my / CELL;
            int index = row * perRow + column;
            return mx % CELL < 20 && my % CELL < 20 && column < perRow && index < prereqs.size() ? index : -1;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            int perRow = Math.max(1, (w + 3) / CELL);
            int hovered = mx < 0 ? -1 : index(mx, my, w);
            for (int i = 0; i < prereqs.size(); i++) {
                var prereq = prereqs.get(i);
                int cx = x + (i % perRow) * CELL, cy = y + (i / perRow) * CELL;
                if (prereq.hidden()) {
                    JournalIcons.SLOT.draw(g, cx, cy, 20, 20);
                    g.drawString(font, "?", cx + 10 - font.width("?") / 2, cy + 6, KnowledgeUiTheme.MUTED, false);
                } else {
                    KnowledgeIcons.mounted(g, cx, cy, 20, prereq.glyph(), i == hovered);
                    if (!prereq.met()) {
                        // Knowledge not yet held is drawn faded, like a pencil note.
                        g.pose().pushPose();
                        g.pose().translate(0, 0, 350);
                        g.fill(cx + 1, cy + 1, cx + 19, cy + 19, 0x88EFE5CC);
                        g.pose().popPose();
                    }
                }
                g.pose().pushPose();
                g.pose().translate(0, 0, 400);
                if (prereq.met()) JournalIcons.MINI_CHECK_ON.draw(g, cx - 2, cy - 2, 8, 8);
                else if (prereq.reference()) g.fill(cx + 1, cy + 18, cx + 19, cy + 19, KnowledgeUiTheme.DISABLED);
                g.pose().popPose();
            }
        }

        @Override
        public void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
            int index = index(mx, my, w);
            if (index >= 0) prereqs.get(index).tooltip().forEach(tooltip);
        }
    }

    private record StepHeader(int number, Component title, String status, Component progress) implements Block {
        @Override
        public int height(Font font, int width) {
            return 17;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            node(g, x + 1, y + 3, status.equals("hidden") ? "upcoming" : status);
            Component label = KnowledgePresentation.t("research.step", number);
            Component text = status.equals("hidden") ? label.copy().append(KnowledgePresentation.t("research.step.hidden"))
                    : label.copy().append(" · ").append(title);
            int color = switch (status) {
                case "current" -> KnowledgeUiTheme.ACCENT;
                case "done" -> KnowledgeUiTheme.INK;
                default -> KnowledgeUiTheme.DISABLED;
            };
            int progressW = progress.getString().isBlank() ? 0 : font.width(progress) + 4;
            g.drawString(font, JournalDraw.clip(font, text, w - 14 - progressW), x + 14, y + 4, color, false);
            if (progressW > 0) g.drawString(font, progress, x + w - progressW + 2, y + 4,
                    status.equals("done") ? KnowledgeUiTheme.PINE : KnowledgeUiTheme.MUTED, false);
            // A pencil underline under the step being worked on; a faint rule under the others.
            g.fill(x + 13, y + 14, x + w, y + 15, status.equals("current") ? 0x902D6C64 : KnowledgeUiTheme.RULE_FAINT);
        }
    }

    private record TaskLine(Task task) implements Block {
        @Override
        public int height(Font font, int width) {
            return 14;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            (task.done() ? JournalIcons.MINI_CHECK_ON : JournalIcons.MINI_CHECK_OFF).draw(g, x + 4, y + 1, 10, 10);
            int tx = x + 17;
            if (task.emblem() != null) {
                task.emblem().draw(g, tx, y + 1, 10, 10);
                tx += 13;
            }
            int progressW = task.progress().getString().isBlank() ? 0 : Math.min(w / 2, font.width(task.progress()) + 4);
            if (progressW > 0) {
                var clipped = JournalDraw.clip(font, task.progress(), progressW - 4);
                g.drawString(font, clipped, x + w - font.width(clipped), y + 2, task.done() ? KnowledgeUiTheme.PINE : KnowledgeUiTheme.MUTED, false);
            }
            g.drawString(font, JournalDraw.clip(font, task.title(), Math.max(12, w - (tx - x) - progressW - 4)), tx, y + 2,
                    task.done() ? KnowledgeUiTheme.MUTED : KnowledgeUiTheme.INK, false);
        }

        @Override
        public void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
            tooltip.accept(task.title());
            if (!task.progress().getString().isBlank()) tooltip.accept(task.progress());
        }
    }

    private static final class SlotRow implements Block {
        static final int INDENT = 17;
        final int index;
        final KnowledgeJournalData.SlotView view;
        final Component text;
        final int color;
        final List<Component> tooltip;
        List<FormattedCharSequence> lines = List.of();
        int wrapped = -1;

        SlotRow(int index, KnowledgeJournalData.SlotView view, Component text, int color, List<Component> tooltip) {
            this.index = index;
            this.view = view;
            this.text = text;
            this.color = color;
            this.tooltip = tooltip;
        }

        void wrap(Font font, int w) {
            if (wrapped == w) return;
            wrapped = w;
            lines = JournalDraw.wrap(font, text, Math.max(10, w - INDENT - 25));
        }

        @Override
        public int height(Font font, int width) {
            if (view.filled()) return 23;
            wrap(font, width);
            return Math.max(23, lines.size() * 10 + 6);
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            int fx = x + INDENT, tx = fx + 25, tw = w - INDENT - 25;
            if (view.filled()) {
                var record = view.record();
                JournalIcons.SLOT.draw(g, fx, y + 1, 20, 20);
                g.renderFakeItem(record.icon(), fx + 2, y + 3);
                g.drawString(font, JournalDraw.clip(font, record.title(), tw), tx, y + 3, KnowledgeUiTheme.INK, false);
                g.drawString(font, JournalDraw.clip(font, record.place(), tw), tx, y + 13, KnowledgeUiTheme.MUTED, false);
                return;
            }
            dashed(g, fx, y + 1, 20, KnowledgeUiTheme.BRASS_DARK);
            String number = String.valueOf(index + 1);
            g.drawString(font, number, fx + 10 - font.width(number) / 2, y + 7, KnowledgeUiTheme.MUTED, false);
            wrap(font, w);
            for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), tx, y + 3 + i * 10, color, false);
        }

        @Override
        public void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
            this.tooltip.forEach(tooltip);
        }

        static void dashed(GuiGraphics g, int x, int y, int size, int color) {
            g.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0x22281F16);
            for (int i = 0; i < size; i += 4) {
                int len = Math.min(2, size - i);
                g.fill(x + i, y, x + i + len, y + 1, color);
                g.fill(x + i, y + size - 1, x + i + len, y + size, color);
                g.fill(x, y + i, x + 1, y + i + len, color);
                g.fill(x + size - 1, y + i, x + size, y + i + len, color);
            }
        }
    }

    private record Progress(int segments, DoubleSupplier fraction, Component label, int color) implements Block {
        @Override
        public int height(Font font, int width) {
            return 14;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            int labelW = label.getString().isBlank() ? 0 : Math.min(w / 2, font.width(label) + 6);
            int barX = x + 4, barW = Math.max(12, w - 4 - labelW);
            int gap = segments > 1 ? 2 : 0;
            int cell = Math.max(3, (barW - gap * (segments - 1)) / segments);
            float filled = Mth.clamp((float) fraction.getAsDouble(), 0f, 1f) * segments;
            for (int i = 0; i < segments; i++) {
                int cx = barX + i * (cell + gap);
                if (cx + cell > barX + barW + 1) break;
                g.fill(cx, y + 3, cx + cell, y + 10, 0xFF6B5C44);
                g.fill(cx + 1, y + 4, cx + cell - 1, y + 9, KnowledgeUiTheme.PAPER_DARK);
                float part = Mth.clamp(filled - i, 0f, 1f);
                if (part > 0) g.fill(cx + 1, y + 4, cx + 1 + Math.round((cell - 2) * part), y + 9, color);
            }
            if (labelW > 0) g.drawString(font, JournalDraw.clip(font, label, labelW - 4), x + w - labelW + 4, y + 3, KnowledgeUiTheme.INK, false);
        }

        @Override
        public void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
            if (!label.getString().isBlank()) tooltip.accept(label);
        }
    }

    private record Items(Component label, List<KnowledgeJournalData.Supply> items, int indent) implements Block {
        @Override
        public int height(Font font, int width) {
            return 19;
        }

        int labelWidth(Font font) {
            return label.getString().isBlank() ? 0 : font.width(label) + 6;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            int lw = labelWidth(font);
            if (lw > 0) g.drawString(font, label, x + indent, y + 5, KnowledgeUiTheme.MUTED, false);
            for (int i = 0; i < items.size() && indent + lw + i * 18 + 16 <= w; i++) {
                int ix = x + indent + lw + i * 18;
                List<ItemStack> icons = items.get(i).icons();
                ItemStack icon = icons.get((int) (System.currentTimeMillis() / 1000 % icons.size()));
                g.renderFakeItem(icon, ix, y + 1);
                g.renderItemDecorations(font, icon, ix, y + 1);
            }
        }

        @Override
        public void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
            int start = indent + labelWidth(font);
            int index = (mx - start) / 18;
            if (mx >= start && index < items.size()) tooltip.accept(items.get(index).name());
        }
    }

    private record Buttons(List<Button> buttons) implements Block {
        @Override
        public int height(Font font, int width) {
            return 24;
        }

        int index(int mx, int my, int w) {
            if (my < 2 || my >= 21) return -1;
            int cell = (w - 4 * (buttons.size() - 1)) / buttons.size();
            int index = mx / (cell + 4);
            return index < buttons.size() && mx - index * (cell + 4) < cell ? index : -1;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            int cell = (w - 4 * (buttons.size() - 1)) / buttons.size();
            int hovered = mx < 0 ? -1 : index(mx, my, w);
            for (int i = 0; i < buttons.size(); i++) {
                var button = buttons.get(i);
                int bx = x + i * (cell + 4), by = y + 2;
                boolean hover = i == hovered && button.enabled();
                if (button.primary()) KnowledgeUiTheme.INSTANCE.drawButton(g, bx, by, cell, 19, hover, button.enabled());
                else KnowledgeUiTheme.drawPaperButton(g, bx, by, cell, 19, hover, button.enabled());
                int color = !button.enabled() ? (button.primary() ? 0xFF6E6659 : KnowledgeUiTheme.DISABLED)
                        : button.primary() ? KnowledgeUiTheme.ON_DARK : KnowledgeUiTheme.INK;
                int iconW = button.icon() == null ? 0 : 13;
                var text = JournalDraw.clip(font, button.label(), cell - 8 - iconW);
                int tw = font.width(text) + iconW;
                int tx = bx + (cell - tw) / 2;
                if (button.icon() != null) button.icon().draw(g, tx, by + 4, 10, 10);
                g.drawString(font, text, tx + iconW, by + 6, color, false);
            }
        }

        @Override
        public boolean click(int mx, int my, int w) {
            int index = index(mx, my, w);
            if (index < 0 || !buttons.get(index).enabled()) return false;
            buttons.get(index).onClick().run();
            return true;
        }

        @Override
        public boolean clickable(int mx, int my, int w) {
            int index = index(mx, my, w);
            return index >= 0 && buttons.get(index).enabled();
        }

        @Override
        public void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
            int index = index(mx, my, w);
            if (index >= 0) buttons.get(index).tooltip().forEach(tooltip);
        }
    }

    /** A note stuck to the page, holding other blocks. */
    private static final class Note implements Block {
        static final int PAD = 5, TOP = 6, INSET = 3;
        final List<Block> children;
        int[] childTops = new int[0];
        int laid = -1, inner;

        Note(List<Block> children) {
            this.children = children;
        }

        int innerWidth(int w) {
            return w - INSET * 2 - PAD * 2;
        }

        void layout(Font font, int w) {
            if (laid == w) return;
            laid = w;
            childTops = new int[children.size()];
            int y = TOP;
            for (int i = 0; i < children.size(); i++) {
                childTops[i] = y;
                y += children.get(i).height(font, innerWidth(w));
            }
            inner = y + PAD - 2;
        }

        @Override
        public int height(Font font, int width) {
            layout(font, width);
            return inner + 6;
        }

        int child(int my) {
            for (int i = 0; i < children.size(); i++) {
                int bottom = i + 1 < children.size() ? childTops[i + 1] : inner;
                if (my >= childTops[i] && my < bottom) return i;
            }
            return -1;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
            layout(font, w);
            int nx = x + INSET, nw = w - INSET * 2, nh = inner;
            g.fill(nx + 2, y + 2, nx + nw + 2, y + nh + 2, NOTE_SHADOW);
            g.fill(nx, y, nx + nw, y + nh, NOTE);
            g.fill(nx + nw / 2 - 12, y - 1, nx + nw / 2 + 12, y + 4, NOTE_STRIP);
            int hovered = mx < 0 ? -1 : child(my);
            for (int i = 0; i < children.size(); i++) {
                int cy = childTops[i];
                children.get(i).render(g, font, nx + PAD, y + cy, innerWidth(w),
                        i == hovered ? mx - INSET - PAD : -1, i == hovered ? my - cy : -1);
            }
        }

        @Override
        public void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
            int index = child(my);
            if (index >= 0) children.get(index).tooltip(tooltip, font, mx - INSET - PAD, my - childTops[index], innerWidth(w));
        }

        @Override
        public boolean click(int mx, int my, int w) {
            int index = child(my);
            return index >= 0 && children.get(index).click(mx - INSET - PAD, my - childTops[index], innerWidth(w));
        }

        @Override
        public boolean clickable(int mx, int my, int w) {
            int index = child(my);
            return index >= 0 && children.get(index).clickable(mx - INSET - PAD, my - childTops[index], innerWidth(w));
        }
    }

    private record Gap(int size) implements Block {
        @Override
        public int height(Font font, int width) {
            return size;
        }

        @Override
        public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
        }
    }
}
