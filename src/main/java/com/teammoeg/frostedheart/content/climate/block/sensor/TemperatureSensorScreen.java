/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.block.sensor;

import java.util.Locale;
import com.teammoeg.chorda.client.cui.theme.Theme;
import com.teammoeg.chorda.client.cui.theme.VanillaTheme;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public class TemperatureSensorScreen extends AbstractContainerScreen<TemperatureSensorMenu> {
    private static final Theme THEME = VanillaTheme.INSTANCE;
    private final ItemStack thermometer = new ItemStack(FHItems.temperatureProbe.get());
    private static final int BUTTON_X = 148, MODE_Y = 29;
    private static final int LAMP_X = BUTTON_X - 22, LAMP_Y = MODE_Y + 3;
    private EditBox target;
    private Button mode;
    private Button source;
    private final ItemStack blockIcon = new ItemStack(Items.STONE);
    private Boolean displayedSource;
    private Boolean displayedInversion;
    private boolean editingTarget;
    public TemperatureSensorScreen(TemperatureSensorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 180;
        imageHeight = menu.isForecast() ? 134 : 90;
    }
    private Component text(String key) { return Component.translatable("gui.frostedheart.temperature_sensor." + key); }
    @Override protected void init() {
        super.init();
        target = new EditBox(font, leftPos + 64, topPos + 58, 56, 20, text("target"));
        editingTarget = false;
        target.setMaxLength(16);
        target.setValue(Float.toString(menu.getTarget()));
        target.setResponder(value -> editingTarget = true);
        addRenderableWidget(target);
        addRenderableWidget(Button.builder(Component.literal("✓"), button -> {
            try {
                float value = Float.parseFloat(target.getValue());
                if (Float.isFinite(value)) { menu.setTarget(value); target.setTextColor(0xFFFFFF); }
                else target.setTextColor(0xFF5555);
            } catch (NumberFormatException ex) { target.setTextColor(0xFF5555); }
        }).bounds(leftPos + BUTTON_X, topPos + 58, 20, 20)
                .tooltip(Tooltip.create(text("apply"))).build());
        draggingTime = false;
        displayedSource = null;
        if (!menu.isForecast()) source = addRenderableWidget(Button.builder(Component.empty(), button -> menu.toggleSource())
                .bounds(leftPos + 12, topPos + 29, 20, 20).build());
        displayedInversion = null;
        mode = addRenderableWidget(Button.builder(Component.empty(), button -> menu.toggleInverted())
                .bounds(leftPos + BUTTON_X, topPos + MODE_Y, 20, 20).build());
        updateModePresentation();
    }
    @Override protected void containerTick() {
        super.containerTick();
        target.tick();
        if (!editingTarget && !target.isFocused()) {
            target.setValue(Float.toString(menu.getTarget()));
            editingTarget = false;
        }
        updateModePresentation();
    }
    private static final int TRACK_X = 18, TRACK_WIDTH = 144;
    private boolean draggingTime, movingStart;
    private int previewHour;

    private static int handleX(int hour) {
        return TRACK_X + Math.round(hour * TRACK_WIDTH / 48f);
    }

    private int hourAt(double mouseX) {
        return Math.max(0, Math.min(48, (int) Math.round((mouseX - leftPos - TRACK_X) * 48 / TRACK_WIDTH)));
    }

    /** A shared handle splits according to the direction of the first movement. */
    private void previewTime(double mouseX) {
        int hour = hourAt(mouseX);
        int start = menu.hour(true), end = menu.hour(false);
        if (start == end) movingStart = hour < start;
        previewHour = movingStart ? Math.min(hour, end) : Math.max(start, hour);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (menu.isForecast() && button == 0 && isHovering(12, 100, 156, 22, x, y)) {
            setFocused(null);
            draggingTime = true;
            movingStart = 2 * (x - leftPos) <= handleX(menu.hour(true)) + handleX(menu.hour(false));
            previewTime(x);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!draggingTime || button != 0) return super.mouseDragged(x, y, button, dx, dy);
        previewTime(x);
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (!draggingTime || button != 0) return super.mouseReleased(x, y, button);
        previewTime(x);
        draggingTime = false;
        if (previewHour != menu.hour(movingStart)) menu.setHour(movingStart, previewHour);
        return true;
    }

    private void drawTimeline(GuiGraphics g, int color) {
        int start = draggingTime && movingStart ? previewHour : menu.hour(true);
        int end = draggingTime && !movingStart ? previewHour : menu.hour(false);
        int a = handleX(start), b = handleX(end);
        g.drawString(font, text("window"), 12, 87, color, false);
        String range = "+" + start + "h - +" + end + "h";
        g.drawString(font, range, 168 - font.width(range), 87, color, false);
        g.fill(TRACK_X - 2, 107, TRACK_X + TRACK_WIDTH + 3, 115, 0xff252525);
        g.fill(TRACK_X, 109, TRACK_X + TRACK_WIDTH + 1, 113, 0xff686868);
        g.fill(a, 109, b + 1, 113, 0xff5cc9eb);
        for (int h = 0; h <= 48; h += 6) {
            int x = handleX(h);
            g.fill(x, 115, x + 1, h % 12 == 0 ? 120 : 118, color | 0xff000000);
        }
        drawHandle(g, a);
        drawHandle(g, b);
    }

    private void drawHandle(GuiGraphics g, int x) {
        g.fill(x - 4, 103, x + 5, 119, 0xff191919);
        g.fill(x - 3, 104, x + 4, 118, 0xff888888);
        g.fill(x - 3, 104, x + 3, 117, 0xffeeeeee);
        g.fill(x, 107, x + 1, 115, 0xff555555);
    }

    /** Shows how the output changes as temperature rises past the threshold. */
    private void drawInversionIcon(GuiGraphics graphics) {
        int x = BUTTON_X, y = MODE_Y + 5;
        int leftY = menu.isInverted() ? y : y + 8;
        int rightY = menu.isInverted() ? y + 8 : y;
        graphics.fill(x + 9, y, x + 11, y + 10, 0xff421818);
        graphics.fill(x + 3, leftY, x + 11, leftY + 2, 0xff421818);
        graphics.fill(x + 9, rightY, x + 17, rightY + 2, 0xff421818);
        graphics.fill(x + 9, y, x + 10, y + 9, 0xffff4840);
        graphics.fill(x + 3, leftY, x + 10, leftY + 1, 0xffff4840);
        graphics.fill(x + 9, rightY, x + 17, rightY + 1, 0xffff4840);
    }

    private void updateModePresentation() {
        boolean block = menu.measuresBlock();
        if (!menu.isForecast() && (displayedSource == null || displayedSource != block)) {
            displayedSource = block;
            source.setTooltip(Tooltip.create(text(block ? "block_mode" : "air_mode")));
        }
        boolean inverted = menu.isInverted();
        if (displayedInversion != null && displayedInversion == inverted) return;
        displayedInversion = inverted;
        String key = menu.isForecast() ? (inverted ? "minimum" : "maximum")
                : (inverted ? "inverted" : "normal");
        mode.setTooltip(Tooltip.create(text(key)));
    }
    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        THEME.drawUIBackground(graphics, leftPos, topPos, imageWidth, imageHeight);
    }
    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        int color = THEME.UITextColor();
        graphics.drawString(font, title, 12, 13, color, THEME.isUITextShadow());
        if (menu.isForecast()) drawTimeline(graphics, color);
        graphics.renderItem(menu.measuresBlock() ? blockIcon : thermometer, 14, 31);
        graphics.drawString(font, String.format(Locale.ROOT, "%.1f °C", menu.getCurrent()),
                42, 36, color, false);
        graphics.drawString(font, text("target_label"), 12, 64, color, false);
        graphics.drawString(font, "°C", 127, 64, color, false);
        drawInversionIcon(graphics);
        boolean lit = menu.getPower() > 0;
        int x = LAMP_X, y = LAMP_Y;
        graphics.fill(x, y, x + 14, y + 14, 0xff292929);
        graphics.fill(x + 1, y + 1, x + 13, y + 13, lit ? 0xffa52016 : 0xff484848);
        graphics.fill(x + 2, y + 2, x + 12, y + 12, lit ? 0xffff3927 : 0xff636363);
        if (lit) graphics.fill(x + 3, y + 3, x + 7, y + 6, 0xffffd5ad);
    }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (isHovering(12, 58, 108, 20, mouseX, mouseY))
            graphics.renderTooltip(font, text("target"), mouseX, mouseY);
        else if (!menu.isForecast() && isHovering(38, 30, LAMP_X - 40, 19, mouseX, mouseY))
            graphics.renderTooltip(font, Component.translatable("gui.frostedheart.temperature_sensor.current",
                    String.format(Locale.ROOT, "%.1f", menu.getCurrent())), mouseX, mouseY);
        else if (isHovering(LAMP_X, LAMP_Y, 14, 14, mouseX, mouseY))
            graphics.renderTooltip(font, text(menu.getPower() > 0 ? "output_on" : "output_off"), mouseX, mouseY);
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (target.isFocused() && key != 256) return target.keyPressed(key, scan, modifiers);
        return super.keyPressed(key, scan, modifiers);
    }
}
