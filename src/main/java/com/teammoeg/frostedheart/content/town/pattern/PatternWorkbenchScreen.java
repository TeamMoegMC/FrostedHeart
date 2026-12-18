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

package com.teammoeg.frostedheart.content.town.pattern;

import com.teammoeg.frostedheart.content.town.client.board.NoticeBoardTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Town notice-board presentation using the existing shared board and paper artwork. */
public class PatternWorkbenchScreen extends AbstractContainerScreen<PatternWorkbenchMenu> {
    private static final ResourceLocation GHOST = new ResourceLocation("frostedheart", "textures/item/town_pattern.png");
    private Button mode, record, clear;
    private int lastPaint = -1;
    private static Component label(String key) { return Component.translatable("pattern.frostedheart." + key); }
    public PatternWorkbenchScreen(PatternWorkbenchMenu menu, Inventory inv, Component title) {
        super(menu, inv, title); imageHeight = 202; inventoryLabelY = 107;
    }
    @Override protected void init() {
        super.init();
        mode = addRenderableWidget(new Button(leftPos + 139, topPos + 29, 22, 22,
                modeName(), b -> send(0), narration -> narration.get()) {
            @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
                NoticeBoardTheme.INSTANCE.drawButton(g, getX(), getY(), getWidth(), getHeight(), isHoveredOrFocused(), active);
                g.renderItem(modeIcon(), getX() + 3, getY() + 3);
            }
        });
        mode.setTooltip(Tooltip.create(modeName()));
        clear = actionButton("erase", 143, 2, NoticeBoardTheme.RED_DARK);
        clear.setTooltip(Tooltip.create(label("erase").copy().append(" — ").append(label("erase_tip"))));
        record = actionButton("encode", 96, 1, NoticeBoardTheme.GREEN);
        record.setTooltip(Tooltip.create(label("encode_tip")));
        updateActions();
    }

    private Button actionButton(String key, int x, int action, int ink) {
        return addRenderableWidget(new Button(leftPos + x, topPos + 63, 22, 22,
                label(key), b -> send(action), narration -> narration.get()) {
            @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
                NoticeBoardTheme.INSTANCE.drawButton(g, getX(), getY(), getWidth(), getHeight(), isHoveredOrFocused(), active);
                int color = active ? ink : NoticeBoardTheme.FAINT;
                int x = getX() + 5, y = getY() + 5;
                if (action == 1) {
                    g.fill(x, y + 5, x + 7, y + 7, color);
                    for (int i = 0; i < 6; i++)
                        g.fill(x + 6 + i, y + i, x + 7 + i, y + 12 - i, color);
                } else {
                    for (int i = 0; i < 10; i++) {
                        g.fill(x + i, y + i, x + i + 2, y + i + 2, color);
                        g.fill(x + i, y + 9 - i, x + i + 2, y + 11 - i, color);
                    }
                }
            }
        });
    }

    private Component modeName() { return Component.translatable("pattern.frostedheart.type." + menu.selectedType().getPath()); }
    /** Reuse vanilla machine item models; unknown extension types retain a neutral work-order icon. */
    private ItemStack modeIcon() {
        return new ItemStack(switch (menu.selectedType().toString()) {
            case "minecraft:crafting" -> Items.CRAFTING_TABLE;
            case "minecraft:smelting" -> Items.FURNACE;
            case "minecraft:blasting" -> Items.BLAST_FURNACE;
            default -> Items.PAPER;
        });
    }
    private void updateActions() {
        var output = menu.getSlot(10).getItem();
        var source = output.isEmpty() ? menu.getSlot(9).getItem() : output;
        record.active = !source.isEmpty() && source.getTagElement(PatternItem.DATA) == null;
        clear.active = output.getTagElement(PatternItem.DATA) != null;
    }

    private int cell(double x, double y) {
        for (int i = 0; i < menu.visibleInputSlots(); i++) {
            var slot = menu.getSlot(i);
            if (isHovering(slot.x, slot.y, 16, 16, x, y)) return i;
        }
        return -1;
    }
    private void paint(int slot) {
        if (slot < 0 || slot == lastPaint) return;
        lastPaint = slot;
        minecraft.gameMode.handleInventoryMouseClick(menu.containerId, slot, 1,
                net.minecraft.world.inventory.ClickType.PICKUP, minecraft.player);
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 1 && cell(x, y) >= 0) {
            paint(cell(x, y));
            return true;
        }
        return super.mouseClicked(x, y, button);
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != 1 || lastPaint < 0) return super.mouseDragged(x, y, button, dx, dy);
        int samples = Math.max(1, (int)Math.ceil(Math.max(Math.abs(dx), Math.abs(dy)) / 6));
        for (int i = 1; i <= samples; i++) paint(cell(x - dx + dx * i / samples, y - dy + dy * i / samples));
        return true;
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 1 && lastPaint >= 0) {
            lastPaint = -1;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }
    private void send(int id) { minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id); }
    @Override protected void containerTick() {
        super.containerTick();
        updateActions();
        Component name = modeName();
        if (!mode.getMessage().equals(name)) {
            mode.setMessage(name);
            mode.setTooltip(Tooltip.create(name));
        }
    }
    @Override protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        NoticeBoardTheme.drawBoard(g, leftPos, topPos, imageWidth, imageHeight);
        NoticeBoardTheme.INSTANCE.drawPanel(g, leftPos + 4, topPos + 18, 168, 86);
        NoticeBoardTheme.INSTANCE.drawPanel(g, leftPos + 4, topPos + 116, 168, 82);
        int x = leftPos + 72, y = topPos + 39;
        g.fill(x, y - 2, x + 16, y + 2, NoticeBoardTheme.INK);
        for (int i = 0; i < 6; i++) {
            g.fill(x + 16 + i, y - 6 + i, x + 17 + i, y + 6 - i, NoticeBoardTheme.INK);
        }
        for (var slot : menu.slots) if (slot.isActive()) NoticeBoardTheme.INSTANCE.drawSlot(g, leftPos + slot.x, topPos + slot.y, 16, 16);
        RenderSystem.enableBlend();
        g.setColor(1, 1, 1, 0.35f);
        for (int i = 9; i <= 10; i++) {
            var slot = menu.getSlot(i);
            if (!slot.hasItem()) g.blit(GHOST, leftPos + slot.x, topPos + slot.y, 16, 16, 0, 0, 32, 32, 32, 32);
        }
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
    }
    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY, NoticeBoardTheme.ON_WOOD, false);
        g.drawString(font, label("materials"), 12, 21, NoticeBoardTheme.INK, false);
        g.drawString(font, label("result"), 88, 21, NoticeBoardTheme.INK, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, NoticeBoardTheme.ON_WOOD, false);
    }
    @Override public void render(GuiGraphics g, int x, int y, float partial) {
        renderBackground(g); super.render(g, x, y, partial);
        for (int i = 0; i < menu.visibleInputSlots(); i++) {
            if (menu.selectedTag(i).isPresent()) {
                var slot = menu.getSlot(i);
                g.pose().pushPose(); g.pose().translate(0, 0, 300);
                g.drawString(font, "#", leftPos + slot.x + 10, topPos + slot.y + 9, NoticeBoardTheme.AMBER, false);
                g.pose().popPose();
            }
        }
        if (hoveredSlot != null && hoveredSlot.index < 9) {
            var lines = new java.util.ArrayList<Component>();
            if (hoveredSlot.hasItem()) lines.add(hoveredSlot.getItem().getHoverName());
            menu.selectedTag(hoveredSlot.index).ifPresent(tag -> lines.add(Component.literal("#" + tag)));
            String hint = menu.getCarried().isEmpty() && hoveredSlot.hasItem() ? "hint" : "drag";
            lines.add(label(hint).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            if ("hint".equals(hint)) lines.add(label("hint_clear").copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            g.renderComponentTooltip(font, lines, x, y);
            return;
        }
        renderTooltip(g, x, y);
    }
}
