/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.item.townmanager;

import static com.teammoeg.frostedheart.content.town.TeamTownData.SEAL_BITS;
import static com.teammoeg.frostedheart.content.town.TeamTownData.SEAL_SIZE;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.client.cui.base.UILayer;
import com.teammoeg.chorda.client.cui.theme.Coloring;
import com.teammoeg.chorda.client.cui.widgets.TextBox;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.town.TeamTownData;
import com.teammoeg.frostedheart.content.town.client.board.BoardDraw;
import com.teammoeg.frostedheart.content.town.client.board.HitArea;
import com.teammoeg.frostedheart.content.town.client.board.NoticeBoardTheme;
import com.teammoeg.frostedheart.content.town.network.TownSealPacket;
import com.teammoeg.frostedheart.item.townmanager.view.TownHallPresenter;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** A local seal draft. The dialog and its canvas survive periodic rebuilds of the town board. */
final class TownSealDialog extends UILayer {
    private static final int MAX_BRUSH = 12;
    private final TownManagerScreen screen;
    private final String name;
    private final BitSet original;
    private final boolean pending, requireReview;
    private BitSet draft;
    private final Deque<BitSet> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private final Canvas canvas = new Canvas();
    private int brushSize = 1;
    private boolean lineTool;
    private boolean choosing;
    private TextBox imagePath;
    private BufferedImage image;
    private BitSet imported;
    private int threshold;
    private boolean invert;
    private Component notice;
    private long noticeUntil;

    TownSealDialog(TownManagerScreen screen, TeamTownData town, String name, TownSealPacket.Editor editor) {
        super(screen);
        this.screen = screen;
        this.name = name;
        requireReview = editor.requireReview();
        pending = !editor.pending().isEmpty();
        original = pending ? editor.pending() : town.getSeal();
        draft = (BitSet) original.clone();
        setScissorEnabled(false);
    }

    private static Component label(String key, Object... args) {
        return Component.translatable(TownHallPresenter.KEY + "seal." + key, args);
    }

    @Override
    public void addUIElements() {
        int cell = Math.min((screen.getHeight() - 44) / SEAL_SIZE, (screen.getWidth() - 136) / SEAL_SIZE);
        int side = cell * SEAL_SIZE;
        setSize(side + 124, Math.max(196, side + 38));
        if (imagePath != null) {
            int center = getWidth() / 2, mid = getHeight() / 2;
            button("browse", center - 112, mid + 12, 72, () -> true, () -> chooseImage(null));
            button("preview", center - 36, mid + 12, 72, () -> !imagePath.getText().isBlank(),
                    () -> chooseImage(imagePath.getText()));
            button("cancel", center + 40, mid + 12, 72, () -> true, () -> finishImport(false));
            imagePath.setPosAndSize(16, mid - 13, getWidth() - 32, 18);
            add(imagePath);
            return;
        }
        canvas.setPosAndSize(10, 20, side, side);
        add(canvas);
        int x = side + 22, y = getHeight() - 70;
        if (imported != null) {
            button("-", x, 28, 18, () -> threshold > 1, () -> adjustThreshold(-1));
            button("+", x + 74, 28, 18, () -> threshold < 255, () -> adjustThreshold(1));
            button("invert", x, 50, 92, () -> true, () -> {
                invert = !invert;
                adjustThreshold(0);
            });
            button("cancel", x, y + 43, 44, () -> true, () -> finishImport(false));
            button("apply", x + 48, y + 43, 44, () -> true, () -> finishImport(true));
            return;
        }
        button("brush", x, 9, 44, () -> true, () -> lineTool = false);
        button("line", x + 48, 9, 44, () -> true, () -> lineTool = true);
        button("-", x, 30, 18, () -> brushSize > 1, () -> brushSize--);
        button("+", x + 74, 30, 18, () -> brushSize < MAX_BRUSH, () -> brushSize++);
        button("frame", x, 51, 44, () -> true, () -> commit(TownSealPixels.framed(draft)))
                .tooltip(List.of(label("frame_help")));
        button("import", x + 48, 51, 44, () -> true, this::startImport).tooltip(List.of(label("import_help")));
        button("noise", x, 72, 92, () -> !draft.isEmpty(), this::addNoise)
                .tooltip(List.of(label("noise_help")));
        button("undo", x, y, 44, () -> !undo.isEmpty(), () -> restore(undo, redo));
        button("redo", x + 48, y, 44, () -> !redo.isEmpty(), () -> restore(redo, undo));
        button("invert_canvas", x, y + 20, 44, () -> true, () -> {
            BitSet inverted = (BitSet) draft.clone();
            inverted.flip(0, SEAL_BITS);
            commit(inverted);
        });
        button("clear", x + 48, y + 20, 44, () -> !draft.isEmpty(), () -> commit(new BitSet()));
        button("cancel", x, y + 43, 44, () -> true, () -> screen.closeDialog(true));
        HitArea save = button("save", x + 48, y + 43, 44, () -> !draft.equals(original) && screen.canEditSeal(), () -> {
            FHNetwork.INSTANCE.sendToServer(new TownSealPacket(draft));
            screen.closeDialog(true);
        });
        if (requireReview) save.tooltip(List.of(label("review_help")));
    }

    private HitArea button(String key, int x, int y, int width, BooleanSupplier enabled, Runnable action) {
        Component text = key.equals("+") || key.equals("-") ? Component.literal(key) : label(key);
        HitArea button = new HitArea(this, x, y, width, 17);
        button.painter((g, left, top, w, h) -> {
            boolean active = (!choosing || key.equals("cancel")) && enabled.getAsBoolean();
            boolean selected = key.equals("invert") ? invert : lineTool ? key.equals("line") : key.equals("brush");
            NoticeBoardTheme.INSTANCE.drawButton(g, left, top, w, h, button.isMouseOver(), active && !selected);
            if (selected) g.fill(left + 3, top + h - 3, left + w - 3, top + h - 2, NoticeBoardTheme.RED);
            int ink = selected || key.equals("save") || key.equals("apply") ? NoticeBoardTheme.RED_DARK : NoticeBoardTheme.INK;
            Component caption = requireReview && key.equals("save") && !draft.isEmpty() ? label("submit") : text;
            BoardDraw.textCentered(g, caption, left + w / 2, top + 5, active ? ink : NoticeBoardTheme.FAINT);
        }).onClick(() -> {
            if ((!choosing || key.equals("cancel")) && canvas.stroke == null && enabled.getAsBoolean()) {
                notice = null;
                action.run();
            }
        });
        add(button);
        return button;
    }

    private void addNoise() {
        int before = draft.cardinality();
        commit(TownSealPixels.weathered(draft, 256));
        notifyPlayer(label("removed", before - draft.cardinality()));
    }

    private void notifyPlayer(Component text) {
        notice = text;
        noticeUntil = Util.getMillis() + 2500;
    }

    private void startImport() {
        imagePath = new TextBox(this) {
            @Override public void onEnterPressed() {
                if (!getText().isBlank() && !choosing) chooseImage(getText());
            }
        };
        imagePath.textColor = Coloring.argb(NoticeBoardTheme.INK);
        imagePath.ghostText = label("path").getString();
        imagePath.showGhostWhenFocused = true;
        imagePath.setFocused(true);
        screen.refreshElements();
    }

    /** Run the native picker and decoding off the render thread. Only the fitted image reaches the editor. */
    private void chooseImage(String input) {
        TextBox request = imagePath;
        notice = null;
        choosing = true;
        String title = label("import_help").getString();
        CompletableFuture.supplyAsync(() -> {
            String path = input;
            if (path == null) {
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    var filters = stack.pointers(stack.UTF8("*.png"), stack.UTF8("*.jpg"), stack.UTF8("*.jpeg"), stack.UTF8("*.bmp"));
                    path = TinyFileDialogs.tinyfd_openFileDialog(title, "", filters, "PNG, JPEG, BMP", false);
                }
                if (path == null) return null;
            } else {
                path = path.strip();
                if (path.length() >= 2 && path.startsWith("\"") && path.endsWith("\""))
                    path = path.substring(1, path.length() - 1);
            }
            try (var stream = Files.newInputStream(Path.of(path))) {
                return TownSealPixels.fit(stream);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }, Util.ioPool()).whenCompleteAsync((result, failure) -> {
            if (screen.getDialog() != this || imagePath != request) return;
            choosing = false;
            if (failure != null) {
                FHMain.LOGGER.warn("Could not import a town seal image", failure);
                notifyPlayer(label("import_error"));
            } else if (result != null) {
                imagePath = null;
                image = result.image();
                invert = false;
                threshold = result.initialThreshold();
                adjustThreshold(0);
                screen.refreshElements();
            }
        }, Minecraft.getInstance());
    }

    private void adjustThreshold(int change) {
        threshold = Mth.clamp(threshold + change, 1, 255);
        imported = TownSealPixels.threshold(image, threshold, invert);
    }

    private void finishImport(boolean apply) {
        if (apply) commit(imported);
        notice = null;
        imagePath = null;
        choosing = false;
        image = null;
        imported = null;
        screen.refreshElements();
    }

    @Override
    public void alignWidgets() {
    }

    @Override
    public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        int left = x - getX(), boardTop = y - getY();
        g.fill(left, boardTop, left + screen.getWidth(), boardTop + screen.getHeight(), 0x88000000);
        NoticeBoardTheme.INSTANCE.drawPanel(g, x, y, w, h);
        if (imagePath != null) {
            int mid = y + h / 2;
            BoardDraw.textCentered(g, label("import_help"), x + w / 2, mid - 34, NoticeBoardTheme.RED_DARK);
            if (choosing || notice != null) BoardDraw.textCentered(g, choosing ? label("loading") : notice,
                    x + w / 2, mid + 40, NoticeBoardTheme.MUTED);
            return;
        }
        int center = x + 10 + canvas.getWidth() / 2;
        BoardDraw.textCentered(g, label(pending ? "pending_title" : "title"), center, y + 7, NoticeBoardTheme.RED_DARK);
        String help = imported != null ? "threshold_hint" : lineTool ? "line_hint" : "hint";
        Component message = notice != null && Util.getMillis() < noticeUntil ? notice : label(help);
        BoardDraw.textCentered(g, message, center, y + h - 13, NoticeBoardTheme.MUTED);
        int cx = x + w - 56;
        if (imported != null) {
            BoardDraw.textCentered(g, label("threshold"), cx, y + 14, NoticeBoardTheme.INK);
            BoardDraw.textCentered(g, Component.literal(String.valueOf(threshold)), cx, y + 33, NoticeBoardTheme.INK);
        } else {
            BoardDraw.textCentered(g, label("size", brushSize), cx, y + 35, NoticeBoardTheme.INK);
        }
        BitSet pixels = canvas.pixels();
        int top = imported == null ? 89 : 67;
        int space = h - top - (imported == null ? 70 : 27);
        boolean showSizes = space >= 115 && !pixels.isEmpty();
        boolean caption = space >= 64;
        int size = Math.min(SEAL_SIZE, space - (caption ? 20 : 8));
        int cy = y + top + (space - (showSizes ? 44 : 0)) / 2 + (caption ? 6 : 0);
        if (caption) BoardDraw.textCentered(g, label(pixels.isEmpty() ? "automatic" : "preview"), cx,
                cy - size / 2 - 13, NoticeBoardTheme.MUTED);
        int half = size / 2;
        g.fill(cx - half - 3, cy - half - 3, cx + half + 3, cy + half + 3, 0x40FFFFFF);
        if (pixels.isEmpty()) BoardDraw.nameSeal(g, name, cx - 11, cy - 11, 22);
        else BoardDraw.pixelSeal(g, pixels, cx - half, cy - half, size);
        if (showSizes) {
            BoardDraw.textCentered(g, label("header"), cx, cy + 33, NoticeBoardTheme.MUTED);
            BoardDraw.pixelSeal(g, pixels, cx - 26, cy + 46, 22);
            BoardDraw.pixelSeal(g, pixels, cx + 6, cy + 48, 18);
        }
    }

    /** Only finished edits enter the history. A click on an unchanged pixel preserves redo. */
    private void commit(BitSet pixels) {
        if (draft.equals(pixels)) return;
        if (undo.size() == 64) undo.removeLast();
        undo.push(draft);
        draft = pixels;
        redo.clear();
    }

    private void restore(Deque<BitSet> from, Deque<BitSet> to) {
        if (from.isEmpty() || canvas.stroke != null) return;
        to.push(draft);
        draft = from.pop();
    }

    @Override
    public boolean onKeyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (imported != null || imagePath != null) finishImport(false);
            else if (canvas.stroke != null) canvas.cancelStroke();
            else screen.closeDialog(true);
            return true;
        }
        if (imagePath != null || imported != null) return true;
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && (key == GLFW.GLFW_KEY_Z || key == GLFW.GLFW_KEY_Y)) {
            if (key == GLFW.GLFW_KEY_Y || (modifiers & GLFW.GLFW_MOD_SHIFT) != 0) restore(redo, undo);
            else restore(undo, redo);
            return true;
        }
        return super.onKeyPressed(key, scanCode, modifiers);
    }

    /** One scratch mask per drag. Lines always start from the unmodified draft and the initial press. */
    private final class Canvas extends UIElement {
        private MouseButton stroke;
        private BitSet preview;
        private int fromX, fromY;

        Canvas() {
            super(TownSealDialog.this);
        }

        private BitSet pixels() {
            if (imported != null) return imported;
            return preview == null ? draft : preview;
        }

        /** Use the same clipped square for the cursor, pen and eraser. Even widths extend down and right. */
        private int start(int position) {
            return Math.max(0, position - (brushSize - 1) / 2);
        }

        private int end(int position) {
            return Math.min(SEAL_SIZE, position + brushSize / 2 + 1);
        }

        @Override
        public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
            int cell = w / SEAL_SIZE;
            g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF9B836A);
            g.fill(x, y, x + w, y + h, 0xFFFFF9E9);
            BoardDraw.pixelSeal(g, pixels(), x, y, w);
            g.drawManaged(() -> {
                for (int i = 1; i < SEAL_SIZE; i++) {
                    int line = i % 8 == 0 ? 0x405A3D25 : 0x155A3D25;
                    int offset = i * cell;
                    g.fill(x + offset, y, x + offset + 1, y + h, line);
                    g.fill(x, y + offset, x + w, y + offset + 1, line);
                }
            });
            if (imported == null && inside()) {
                int col = (int) getMouseX() / cell, row = (int) getMouseY() / cell;
                int left = x + start(col) * cell, top = y + start(row) * cell;
                int right = x + end(col) * cell, bottom = y + end(row) * cell;
                g.fill(left, top, right, bottom, stroke == MouseButton.RIGHT ? 0x77FFF9E9 : 0x45A32D2D);
                g.renderOutline(left, top, right - left, bottom - top, NoticeBoardTheme.INK);
            }
        }

        @Override
        public boolean onMouseScrolled(double scroll) {
            if (!inside() || scroll == 0) return false;
            if (imported != null) adjustThreshold(scroll > 0 ? 5 : -5);
            else if (stroke == null) brushSize = Mth.clamp(brushSize + (scroll > 0 ? 1 : -1), 1, MAX_BRUSH);
            return true;
        }

        @Override
        public boolean onMousePressed(MouseButton button) {
            if (!inside() || (button != MouseButton.LEFT && button != MouseButton.RIGHT)) return false;
            if (imported != null || stroke != null) return true;
            notice = null;
            stroke = button;
            preview = (BitSet) draft.clone();
            fromX = -1;
            paint();
            return true;
        }

        @Override
        public boolean onMouseDragged(MouseButton button, double dragX, double dragY) {
            if (stroke != button) return false;
            paint();
            return true;
        }

        @Override
        public void onMouseReleased(MouseButton button) {
            if (stroke != button) return;
            paint();
            commit(preview);
            cancelStroke();
        }

        private void cancelStroke() {
            stroke = null;
            preview = null;
        }

        private boolean inside() {
            return isMouseOver() && getMouseX() < getWidth() && getMouseY() < getHeight();
        }

        /** Interpolate on the longest axis. Freehand breaks at the edge, straight lines keep their anchor. */
        private void paint() {
            if (!lineTool && !inside()) {
                fromX = -1;
                return;
            }
            int cell = getWidth() / SEAL_SIZE;
            int x = Mth.clamp((int) getMouseX() / cell, 0, SEAL_SIZE - 1);
            int y = Mth.clamp((int) getMouseY() / cell, 0, SEAL_SIZE - 1);
            if (fromX < 0) {
                fromX = x;
                fromY = y;
            } else if (lineTool) {
                preview.clear();
                preview.or(draft);
            }
            int dx = x - fromX, dy = y - fromY;
            int steps = Math.max(Math.abs(dx), Math.abs(dy));
            stamp(fromX, fromY);
            for (int i = 1; i <= steps; i++) {
                int px = fromX + Math.round(dx * i / (float) steps);
                int py = fromY + Math.round(dy * i / (float) steps);
                stamp(px, py);
            }
            if (!lineTool) {
                fromX = x;
                fromY = y;
            }
        }

        private void stamp(int x, int y) {
            int left = start(x), right = end(x), bottom = end(y);
            for (int row = start(y); row < bottom; row++) {
                int offset = row * SEAL_SIZE;
                preview.set(offset + left, offset + right, stroke == MouseButton.LEFT);
            }
        }
    }
}
