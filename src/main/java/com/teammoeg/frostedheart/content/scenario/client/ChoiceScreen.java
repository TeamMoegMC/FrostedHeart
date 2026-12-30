package com.teammoeg.frostedheart.content.scenario.client;

import java.util.Map;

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
        int count = rows.size() / 2;
        float scale = Mth.clamp(Math.min(width / 420f, height / 260f), 1f, 1.35f);
        int step = Math.round(24 * scale);
        visible = Math.min(count, Math.max(1, (height - 52) / step));
        first = Mth.clamp(first, 0, count - visible);
        int w = Math.min(width - 24, Mth.clamp(width * 2 / 3, 220, 440));
        int x = (width - w) / 2;
        int y = (height - visible * step) / 2;
        if (first > 0) arrow(y - 22, "▲", -1);
        if (first + visible < count) arrow(y + visible * step, "▼", 1);
        for (int j = 0; j < visible; j++) {
            int index = first + j + 1;
            Component label = Component.literal(rows.get("text" + index));
            float size = Math.min(scale, (w - 16f) / Math.max(1, font.width(label)));
            addRenderableWidget(new Button(x, y + j * step, w, step - 3, label, button -> {
                minecraft.popGuiLayer();
                FHNetwork.INSTANCE.sendToServer(new C2SLinkClickedPacket(rows.get("link" + index)));
            }, supplier -> supplier.get()) {
                @Override
                public void renderString(GuiGraphics graphics, net.minecraft.client.gui.Font font, int color) {
                    var pose = graphics.pose();
                    pose.pushPose();
                    pose.translate(getX() + getWidth() / 2f, getY() + getHeight() / 2f, 0);
                    pose.scale(size, size, 1);
                    graphics.drawCenteredString(font, getMessage(), 0, -font.lineHeight / 2, color);
                    pose.popPose();
                }
            });
        }
    }

    private void arrow(int y, String symbol, int direction) {
        addRenderableWidget(Button.builder(Component.literal(symbol), b -> scroll(direction))
                .bounds(width / 2 - 22, y, 44, 20).build());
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
