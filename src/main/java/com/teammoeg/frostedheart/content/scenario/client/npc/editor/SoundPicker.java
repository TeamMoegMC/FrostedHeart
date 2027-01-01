package com.teammoeg.frostedheart.content.scenario.client.npc.editor;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Client sound-event browser. Only confirmation writes the chosen ID into the parent draft. */
final class SoundPicker extends Screen {
    private static final int ROW = 16, PAPER = 0xffe6edf0, MUTED = 0xff9eb5c3, GOLD = 0xffffc469, TEAL = 0xff92e5d6;
    private final Screen parent;
    private final Consumer<String> apply;
    private final ActionAudio audio = new ActionAudio();
    private final List<String> sounds = ForgeRegistries.SOUND_EVENTS.getKeys().stream().map(Object::toString).sorted().toList();
    private List<String> results = sounds;
    private EditBox search;
    private String query = "";
    private Button preview, confirm;
    private int left, right, listTop, listEnd, rows, first, selected;
    private boolean draggingBar;

    SoundPicker(Screen parent, String current, Consumer<String> apply) {
        super(tr("sound_title"));
        this.parent = parent;
        this.apply = apply;
        selected = current == null || current.isEmpty() ? 0 : results.indexOf(current);
    }

    private static Component tr(String key) {
        return Component.translatable("gui.frostedheart.npc_editor." + key);
    }

    @Override protected void init() {
        int w = Math.min(width - 12, 480);
        left = (width - w) / 2;
        right = left + w;
        rows = Mth.clamp((height - 120) / ROW, 1, 17);
        listTop = (height - 108 - rows * ROW) / 2 + 48;
        listEnd = listTop + rows * ROW;
        search = addRenderableWidget(new EditBox(font, left + 9, listTop - 24, w - 18, 18, tr("sound_search")));
        search.setMaxLength(512);
        search.setValue(query);
        search.setSuggestion(query.isEmpty() ? tr("sound_search").getString() : null);
        search.setResponder(this::filter);
        setInitialFocus(search);
        int bw = (w - 24) / 3;
        preview = button(left + 8, bw, tr("sound_preview"), this::audition);
        button((left + right - bw) / 2, bw, CommonComponents.GUI_CANCEL, this::onClose);
        confirm = button(right - 8 - bw, bw, CommonComponents.GUI_DONE, this::accept);
        select(selected);
    }

    private Button button(int x, int w, Component text, Runnable click) {
        int y = listEnd + 20;
        return addRenderableWidget(new Button(x, y, w, 19, text, b -> click.run(), label -> label.get()) {
            @Override public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
                boolean hot = active && isHoveredOrFocused();
                g.fill(x, y, x + w, y + 19, hot ? 0xff43606b : this == confirm ? 0xff315653 : 0xff273b48);
                if (hot || this == confirm) g.fill(x, y + 18, x + w, y + 19, hot ? GOLD : TEAL);
                renderScrollingString(g, font, 3, !active ? 0xff708591 : hot ? GOLD : PAPER);
            }
        });
    }

    private void filter(String value) {
        if (query.equals(value)) return; // EditBox also calls its responder on cursor movements.
        query = value;
        search.setSuggestion(query.isEmpty() ? tr("sound_search").getString() : null);
        String term = query.strip().toLowerCase(Locale.ROOT);
        results = term.isEmpty() ? sounds : sounds.stream().filter(id -> id.contains(term)).toList();
        first = 0;
        select(results.indexOf(term)); // Prefer the pasted full ID even if another namespace also contains it.
    }

    private void select(int index) {
        audio.stop();
        preview.active = confirm.active = !results.isEmpty();
        selected = results.isEmpty() ? -1 : Mth.clamp(index, 0, results.size() - 1);
        scrollTo(Mth.clamp(first, selected - rows + 1, selected));
    }

    private void scrollTo(int row) { first = Mth.clamp(row, 0, Math.max(0, results.size() - rows)); }

    private void audition() {
        if (selected >= 0) audio.audition(results.get(selected));
    }

    private void accept() {
        if (selected < 0) return;
        String sound = results.get(selected);
        minecraft.setScreen(parent);
        apply.accept(sound);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public void removed() { audio.stop(); }
    @Override public void tick() { search.tick(); }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        switch (key) {
            case GLFW.GLFW_KEY_UP -> select(selected - 1);
            case GLFW.GLFW_KEY_DOWN -> select(selected + 1);
            case GLFW.GLFW_KEY_PAGE_UP -> select(selected - rows);
            case GLFW.GLFW_KEY_PAGE_DOWN -> select(selected + rows);
            case GLFW.GLFW_KEY_F5 -> audition();
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                if (getFocused() instanceof Button) return super.keyPressed(key, scan, modifiers);
                accept();
                return true;
            }
            default -> { return super.keyPressed(key, scan, modifiers); }
        }
        setFocused(search);
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double delta) {
        if (x < left || x >= right || y < listTop || y >= listEnd) return super.mouseScrolled(x, y, delta);
        scrollTo(first - (int) Math.signum(delta) * (hasShiftDown() ? rows : 3));
        return true;
    }

    private int thumbHeight() { return Math.max(10, (listEnd - listTop) * rows / results.size()); }

    private void moveBar(double y) {
        int thumb = thumbHeight();
        scrollTo((int) Math.round((y - listTop - thumb * .5) * (results.size() - rows) / (listEnd - listTop - thumb)));
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button != 0 || x < left + 8 || x >= right - 8 || y < listTop || y >= listEnd)
            return super.mouseClicked(x, y, button);
        int index = first + (int) (y - listTop) / ROW;
        if (x >= right - 15 && results.size() > rows) {
            draggingBar = true;
            moveBar(y);
        } else if (index < results.size()) {
            select(index);
            audition();
        }
        setFocused(search);
        return true;
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!draggingBar || results.size() <= rows) return super.mouseDragged(x, y, button, dx, dy);
        moveBar(y);
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        draggingBar = false;
        return super.mouseReleased(x, y, button);
    }

    /** Keep the namespace and the end of long IDs visible together even at the smallest GUI scale. */
    private void drawId(GuiGraphics g, String id, int y, int color) {
        float scale = Math.min(1, (right - left - 34f) / font.width(id));
        g.pose().pushPose();
        g.pose().translate(left + 14, y + (ROW - font.lineHeight * scale) / 2, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, id, 0, 0, color, false);
        g.pose().popPose();
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        int top = listTop - 48, bottom = listEnd + 60;
        g.fill(0, 0, width, height, 0x990b1219);
        g.fill(left - 1, top - 1, right + 1, bottom + 1, 0xff506977);
        g.fill(left, top, right, bottom, 0xff15222d);
        g.fill(left, top, right, top + 20, 0xff203441);
        g.fill(left, top, left + 2, top + 20, GOLD);
        g.drawString(font, title, left + 9, top + 6, GOLD, false);
        String count = selected + 1 + " / " + results.size();
        g.drawString(font, count, right - 9 - font.width(count), top + 6, MUTED, false);
        g.fill(left + 8, listTop, right - 8, listEnd, 0xff101c25);
        int end = Math.min(results.size(), first + rows);
        String hover = null;
        for (int i = first; i < end; i++) {
            int y = listTop + (i - first) * ROW;
            boolean hot = mx >= left + 8 && mx < right - 15 && my >= y && my < y + ROW;
            if (hot) hover = results.get(i);
            if (i == selected || hot) g.fill(left + 8, y, right - 15, y + ROW, hot ? 0xff324c5b : 0xff234748);
            if (i == selected) g.fill(left + 8, y, left + 10, y + ROW, TEAL);
            drawId(g, results.get(i), y, hot ? GOLD : i == selected ? TEAL : PAPER);
        }
        if (results.size() > rows) {
            int thumb = thumbHeight();
            int y = listTop + first * (listEnd - listTop - thumb) / (results.size() - rows);
            g.fill(right - 13, y, right - 9, y + thumb, MUTED);
        }
        if (selected < 0) g.drawCenteredString(font, tr("sound_none"), width / 2, (listTop + listEnd) / 2 - 4, MUTED);
        else drawId(g, results.get(selected), listEnd + 2, TEAL);
        g.drawCenteredString(font, tr("sound_keys"), width / 2, listEnd + 45, MUTED);
        super.render(g, mx, my, partial);
        if (hover != null && font.width(hover) > right - left - 34)
            g.renderTooltip(font, font.split(Component.literal(hover), Math.min(width - 32, 400)), mx, my);
    }
}
