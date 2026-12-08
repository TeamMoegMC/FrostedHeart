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

package com.teammoeg.frostedheart.content.town.buildings.warehouse;

import java.util.List;
import java.util.function.Supplier;

import com.mojang.blaze3d.systems.RenderSystem;
import com.teammoeg.chorda.client.ClientUtils;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.town.network.WarehouseInteractPacket;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

public class VirtualItemGridElement extends UIElement{
    private final Supplier<List<VirtualItemStack>> itemSource; // 数据源
    private double scrollRow;
    private boolean isScrolling = false;

    private final int cols;
    private final int rows;
    private final int slotSize = 18;

    private final int scrollBarWidth = 12;

    public VirtualItemGridElement(UIElement parent, int x, int y, Supplier<List<VirtualItemStack>> itemSource) {
        this(parent, x, y, 9, 5, itemSource);
    }

    /** A grid of {@code cols} × {@code rows} cells; slots and the scroll bar are drawn by the screen's theme. */
    public VirtualItemGridElement(UIElement parent, int x, int y, int cols, int rows, Supplier<List<VirtualItemStack>> itemSource) {
        super(parent);
        this.itemSource = itemSource;
        this.cols = Math.max(1, cols);
        this.rows = Math.max(1, rows);
        this.setPos(x, y);
        this.setSize(this.cols * slotSize + 2 + scrollBarWidth, this.rows * slotSize);
    }

    /** Width of a grid with {@code cols} columns, scroll bar included. */
    public static int widthFor(int cols) {
        return cols * 18 + 2 + 12;
    }

    private static final int MIN_RULED_ROWS = 3;
    private boolean compactRows;

    /** Draws cells only for the rows in use plus a spare one, instead of the whole grid. */
    public VirtualItemGridElement compactRows() {
        compactRows = true;
        return this;
    }

    /** Scrolls back to the top, e.g. when the search changes. */
    public void resetScroll() {
        scrollRow = 0;
    }

    /** Captures the scroll position in item slots so it can survive a change of column count. */
    double getScrollItemOffset() {
        int overflowRows = Math.max(0, totalRows(itemSource.get()) - rows);
        return Math.min(scrollRow, overflowRows) * cols;
    }

    /** Restores a saved item-slot position and bounds it to the current viewport. */
    void restoreScrollItemOffset(double itemOffset) {
        int overflowRows = Math.max(0, totalRows(itemSource.get()) - rows);
        scrollRow = Mth.clamp(itemOffset / cols, 0, overflowRows);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int x, int y, int w, int h, RenderingHint hint) {
        //参数x, y 是屏幕绝对坐标
        //槽位背景绘制
        List<VirtualItemStack> itemList = itemSource.get();
        // Rule only the rows in use and one spare, like entries in a ledger; the rest of the page stays blank.
        int usedRows = totalRows(itemList);
        int ruled = compactRows ? Math.min(rows, Math.max(MIN_RULED_ROWS, usedRows + 1)) : rows;
        var theme = hint.theme(this);
        guiGraphics.drawManaged(() -> {
            for (int row = 0; row < ruled; row++) {
                for (int col = 0; col < cols; col++) {
                    theme.drawSlot(guiGraphics, x + col * slotSize + 1, y + row * slotSize + 1, 16, 16);
                }
            }
        });

        if (itemList == null) return;

        //计算滚动索引（列表缩短时钳制，避免保留的滚动位置越界导致空白网格）
        int overflowRows = Math.max(0, usedRows - rows);
        scrollRow = Math.min(scrollRow, overflowRows);
        int startIndex = (int) scrollRow * cols;


        int visibleCount = Math.min(rows * cols, itemList.size() - startIndex);
        Minecraft mc = ClientUtils.getMc();
        for (int slot = 0; slot < visibleCount; slot++) {
            ItemStack display = itemList.get(startIndex + slot).getDisplayStack();
            int sx = x + slot % cols * slotSize + 1;
            int sy = y + slot / cols * slotSize + 1;
            guiGraphics.renderItem(display, sx, sy);
            guiGraphics.renderItemDecorations(mc.font, display, sx, sy);
        }

        // Draw all stock counts above the finished item models with one buffer submission.
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(0, 0, 200);
        for (int slot = 0; slot < visibleCount; slot++) {
            var label = itemList.get(startIndex + slot).getAmountLabel().getVisualOrderText();
            int labelWidth = mc.font.width(label);
            // Match request-chest counts, fitting unusually long labels inside the slot.
            float countScale = labelWidth > 16 ? Math.min(0.8F, 16F / labelWidth) : 1F;
            float sx = x + slot % cols * slotSize + 17 - labelWidth * countScale;
            float sy = y + slot / cols * slotSize + 9 + mc.font.lineHeight * (1F - countScale);
            guiGraphics.pose().pushPose();
            guiGraphics.pose().translate(sx, sy, 0);
            guiGraphics.pose().scale(countScale, countScale, 1F);
            mc.font.drawInBatch8xOutline(label, 0, 0, 0xFFFFFFFF, 0xFF2C2C2A,
                    guiGraphics.pose().last().pose(),
                    guiGraphics.bufferSource(), net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
            guiGraphics.pose().popPose();
        }
        guiGraphics.flush();
        guiGraphics.pose().popPose();

        if (isMouseOver() && getMouseX() >= 0 && getMouseY() >= 0) {
            int col = (int) getMouseX() / slotSize;
            int row = (int) getMouseY() / slotSize;
            if (col < cols && row * cols + col < visibleCount) {
                int sx = x + col * slotSize + 1;
                int sy = y + row * slotSize + 1;
                RenderSystem.disableDepthTest();
                guiGraphics.fill(sx, sy, sx + 16, sy + 16, 0x80FFFFFF);
                RenderSystem.enableDepthTest();
            }
        }

        //渲染滑块
        renderScrollBar(guiGraphics, x, y, h, hint, usedRows);
    }

    private void renderScrollBar(GuiGraphics guiGraphics, int x, int y, int h, RenderingHint hint, int totalRows) {
        int barX = x + getScrollBarXRelative(); // 屏幕绝对X
        hint.theme(this).drawSliderBackground(guiGraphics, barX, y, scrollBarWidth, h, false);
        int overflowRows = totalRows - rows;
        if (overflowRows <= 0) return;

        int thumbHeight = thumbHeight(totalRows, h);
        int thumbY = y + (int) (scrollRow / overflowRows * (h - thumbHeight));
        hint.theme(this).drawSliderBar(guiGraphics, barX + 1, thumbY, scrollBarWidth - 2, thumbHeight, isScrolling);
    }

    @Override
    public void getTooltip(TooltipBuilder tooltip) {
        if (!isMouseOver()) return;

        // 计算鼠标指向的槽位
        int col = (int) (getMouseX() / slotSize);
        int row = (int) (getMouseY() / slotSize);

        if (col >= 0 && col < cols && row >= 0 && row < rows) {
            int index = getIndexAt(row, col);
            List<VirtualItemStack> list = itemSource.get();
            if (list != null && index >= 0 && index < list.size()) {
                VirtualItemStack vStack = list.get(index);
                List<Component> itemTooltip = Screen.getTooltipFromItem(Minecraft.getInstance(), vStack.getDisplayStack());
                for (Component c : itemTooltip) {
                    tooltip.accept(c);
                }
                if (vStack.getAmount() >= 1000)
                    tooltip.accept(Component.translatable("gui.frostedheart.warehouse.exact_amount", vStack.getAmount())
                            .withStyle(net.minecraft.ChatFormatting.GRAY));
            }
        }
    }

    @Override
    public boolean onMousePressed(MouseButton button) {
        //鼠标相对坐标
        if (!isMouseOver()) return false;
        double mx = getMouseX();
        double my = getMouseY();

        //滚动条点击检测
        int barX = getScrollBarXRelative();
        if (mx >= barX && mx <= barX + scrollBarWidth && my >= 0 && my <= getHeight()) {
            this.isScrolling = true;
            return true;
        }

        //物品点击检测
        if (mx >= 0 && mx < cols * slotSize && my >= 0 && my < rows * slotSize) {
            int col = (int) (mx / slotSize);
            int row = (int) (my / slotSize);

            int btnId = button.ordinal();

            ItemStack carried = ItemStack.EMPTY;
            if (Minecraft.getInstance().player != null) {
                carried = Minecraft.getInstance().player.containerMenu.getCarried();
            }
            boolean shiftDown = Screen.hasShiftDown();

            if (!carried.isEmpty()) {
                // 存入逻辑(INSERT)
                FHNetwork.INSTANCE.sendToServer(new WarehouseInteractPacket(WarehouseInteractPacket.Action.INSERT, shiftDown, btnId, ItemStack.EMPTY));
                playClickSound();
                return true;
            } else {
                // 取出逻辑(EXTRACT)
                int index = getIndexAt(row, col);
                List<VirtualItemStack> list = itemSource.get();
                if (list != null && index >= 0 && index < list.size()) {
                    VirtualItemStack clickedVStack = list.get(index);
                    FHNetwork.INSTANCE.sendToServer(new WarehouseInteractPacket(WarehouseInteractPacket.Action.EXTRACT, shiftDown, btnId, clickedVStack.getDisplayStack()));
                    playClickSound();
                    return true;
                }
            }
        }

        return super.onMousePressed(button);
    }

    @Override
    public void onMouseReleased(MouseButton button) {
        this.isScrolling = false;
        super.onMouseReleased(button);
    }

    @Override
    public boolean onMouseDragged(MouseButton button, double dragX, double dragY) {
        //鼠标相对坐标
        if (this.isScrolling) {
            double my = getMouseY();

            int totalRows = totalRows(itemSource.get());
            int overflowRows = totalRows - rows;
            if (overflowRows <= 0) return false;

            int trackHeight = getHeight();
            int thumbHeight = thumbHeight(totalRows, trackHeight);
            int range = trackHeight - thumbHeight;
            if (range > 0) {
                double relativeY = my - (thumbHeight / 2.0);
                scrollRow = Mth.clamp(relativeY / range, 0, 1) * overflowRows;
            }
            return true;
        }
        return super.onMouseDragged(button, dragX, dragY);
    }

    @Override
    public boolean onMouseScrolled(double scroll) {
        if (isMouseOver()) {
            int overflowRows = totalRows(itemSource.get()) - rows;
            if (overflowRows <= 0) return false;

            scrollRow = Mth.clamp(Math.min(scrollRow, overflowRows) - scroll, 0, overflowRows);
            return true;
        }
        return false;
    }

    private int getIndexAt(int row, int col) {
        List<VirtualItemStack> list = itemSource.get();
        if (list == null) return -1;
        int overflowRows = Math.max(0, totalRows(list) - rows);
        int startRow = (int) Math.min(scrollRow, overflowRows);
        return (startRow + row) * cols + col;
    }

    private int getScrollBarXRelative() {
        return (cols * slotSize) + 2;
    }

    private int totalRows(List<VirtualItemStack> items) {
        return items == null ? 0 : (int) Math.ceil((double) items.size() / cols);
    }

    private int thumbHeight(int totalRows, int trackHeight) {
        return Math.max((int) ((float) rows / totalRows * trackHeight), 10);
    }

    private void playClickSound() {
         Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

}