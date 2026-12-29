package com.teammoeg.frostedheart.content.scenario.client;

import java.util.Map;

import org.lwjgl.glfw.GLFW;

import com.teammoeg.chorda.client.ClientUtils;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.scenario.network.C2SLinkClickedPacket;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.util.Mth;

/** A pending scenario choice can be dismissed and resumed from chat. */
@Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT)
public final class ChoiceScreen extends Screen {
    private static final String REOPEN = "fh$scenario$choice:";
    private static ChoiceScreen pending;
    private final Map<String, String> rows;
    private int first;
    private int visible;

    private ChoiceScreen(Map<String, String> rows) {
        super(Component.empty());
        this.rows = rows;
    }

    /** Publish each option once, even when the player later reopens the screen. */
    static void show(Map<String, String> rows) {
        var mc = ClientUtils.getMc();
        if (mc.screen instanceof ChoiceScreen) mc.popGuiLayer();
        pending = new ChoiceScreen(rows);
        for (int i = 1; i <= rows.size() / 2; i++) {
            var click = new ClickEvent(ClickEvent.Action.RUN_COMMAND, REOPEN + rows.get("link" + i));
            mc.gui.getChat().addMessage(Component.literal("[" + i + "] " + rows.get("text" + i))
                    .withStyle(style -> style.withColor(0x8adbd6).withUnderlined(true).withClickEvent(click)));
        }
        if (mc.screen == null) mc.setScreen(pending);
        else mc.pushGuiLayer(pending);
    }

    /** Only links belonging to the current prompt may reopen it. */
    static boolean reopen(ClickEvent click) {
        if (!click.getValue().startsWith(REOPEN)) return false;
        if (pending != null) {
            String link = click.getValue().substring(REOPEN.length());
            for (int i = 1; i <= pending.rows.size() / 2; i++) {
                if (link.equals(pending.rows.get("link" + i))) {
                    pending.first = i - 1;
                    ClientUtils.getMc().setScreen(pending);
                    break;
                }
            }
        }
        return true;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        pending = null;
    }

    @Override public void onClose() { minecraft.popGuiLayer(); }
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
        if (minecraft.screen != this || pending != this) return;
        pending = null;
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
