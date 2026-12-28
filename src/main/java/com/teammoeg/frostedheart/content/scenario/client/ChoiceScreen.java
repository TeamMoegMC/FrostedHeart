package com.teammoeg.frostedheart.content.scenario.client;

import java.util.Map;

import org.lwjgl.glfw.GLFW;

import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.scenario.network.C2SLinkClickedPacket;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** Mandatory single-selection layer shared by HUD and full-screen dialogue. */
final class ChoiceScreen extends Screen {
    private final Map<String, String> rows;
    private int first;
    private int visible;

    ChoiceScreen(Map<String, String> rows) {
        super(Component.empty());
        this.rows = rows;
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        minecraft.mouseHandler.releaseMouse();
        int count = rows.size() / 2;
        float scale = Mth.clamp(Math.min(width / 420f, height / 260f), 1f, 1.35f);
        int buttonHeight = Math.round(24 * scale) - 3;
        int gap = 8;
        int step = buttonHeight + gap;
        visible = Math.min(count, Math.max(1, (height - 52) / step));
        first = Mth.clamp(first, 0, count - visible);
        int w = Math.min(width - 24, Mth.clamp(width * 2 / 3, 220, 440));
        int x = (width - w) / 2;
        int listHeight = visible * step - gap;
        int y = (height - listHeight) / 2;
        if (first > 0) arrow(y - 20 - gap, "▲", -1);
        if (first + visible < count) arrow(y + listHeight + gap, "▼", 1);
        for (int j = 0; j < visible; j++) {
            int index = first + j + 1;
            String prefix = j < 10 ? "[" + ((j + 1) % 10) + "]  " : "";
            row(x, y + j * step, w, buttonHeight, prefix + rows.get("text" + index), scale,
                    () -> select(index));
        }
    }

    private void select(int index) {
        if (minecraft.screen != this) return;
        minecraft.popGuiLayer();
        FHNetwork.INSTANCE.sendToServer(new C2SLinkClickedPacket(rows.get("link" + index)));
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        int digit = key >= GLFW.GLFW_KEY_KP_0 && key <= GLFW.GLFW_KEY_KP_9
                ? key - GLFW.GLFW_KEY_KP_0 : key - GLFW.GLFW_KEY_0;
        if (digit < 0 || digit > 9) return super.keyPressed(key, scan, modifiers);
        int slot = digit == 0 ? 10 : digit;
        if (slot <= visible) select(first + slot);
        return true;
    }

    private void arrow(int y, String symbol, int direction) {
        row(width / 2 - 22, y, 44, 20, symbol, 1, () -> scroll(direction));
    }

    /** Match the journal list colors and keep long choices on one line. */
    private void row(int left, int top, int w, int h, String text, float scale, Runnable action) {
        float size = Math.min(scale, (w - 16f) / Math.max(1, font.width(text)));
        addRenderableWidget(new Button(left, top, w, h, Component.literal(text), b -> action.run(), supplier -> supplier.get()) {
            @Override
            public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
                int x = getX(), y = getY();
                boolean focus = isHoveredOrFocused();
                g.fill(x, y, x + w, y + h, focus ? 0xff34515e : 0xff263944);
                if (focus) g.fill(x, y, x + 2, y + h, 0xffffce83);
                var pose = g.pose();
                pose.pushPose();
                pose.translate(x + w / 2f, y + h / 2f, 0);
                pose.scale(size, size, 1);
                g.drawCenteredString(font, getMessage(), 0, -font.lineHeight / 2, focus ? 0xffffce83 : 0xffe9ece4);
                pose.popPose();
            }
        });
    }

    private void scroll(int direction) {
        first += direction;
        rebuildWidgets();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        scroll(delta > 0 ? -1 : 1);
        return true;
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, float partialTick) {
        graphics.fill(0, 0, width, height, 0x99000000);
        super.render(graphics, x, y, partialTick);
    }
}
