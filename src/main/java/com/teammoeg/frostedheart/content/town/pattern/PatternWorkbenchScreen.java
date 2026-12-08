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
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Town notice-board presentation using the existing shared board and paper artwork. */
public class PatternWorkbenchScreen extends AbstractContainerScreen<PatternWorkbenchMenu> {
    private Button mode;
    public PatternWorkbenchScreen(PatternWorkbenchMenu menu, Inventory inv, Component title) {
        super(menu, inv, title); imageHeight = 188; inventoryLabelY = 94;
    }
    @Override protected void init() {
        super.init();
        mode = addRenderableWidget(new Button(leftPos + 139, topPos + 21, 22, 22,
                modeName(), b -> send(0), narration -> narration.get()) {
            @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
                NoticeBoardTheme.INSTANCE.drawButton(g, getX(), getY(), getWidth(), getHeight(), isHoveredOrFocused(), active);
                g.renderItem(modeIcon(), getX() + 3, getY() + 3);
            }
        });
        mode.setTooltip(Tooltip.create(modeName()));
        addRenderableWidget(Button.builder(Component.translatable("pattern.frostedheart.encode"), b -> send(1)).bounds(leftPos + 103, topPos + 70, 65, 20).build());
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
    private void send(int id) { minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id); }
    @Override protected void containerTick() {
        super.containerTick();
        Component name = modeName();
        if (!mode.getMessage().equals(name)) {
            mode.setMessage(name);
            mode.setTooltip(Tooltip.create(name));
        }
    }
    @Override protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        NoticeBoardTheme.drawBoard(g, leftPos, topPos, imageWidth, imageHeight);
        NoticeBoardTheme.INSTANCE.drawPanel(g, leftPos + 4, topPos + 18, 168, 74);
        NoticeBoardTheme.INSTANCE.drawPanel(g, leftPos + 4, topPos + 102, 168, 82);
        for (var slot : menu.slots) if (slot.isActive()) NoticeBoardTheme.INSTANCE.drawSlot(g, leftPos + slot.x, topPos + slot.y, 16, 16);
    }
    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY, NoticeBoardTheme.ON_WOOD, false);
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
        renderTooltip(g, x, y);
        if (hoveredSlot != null && hoveredSlot.index < 9) menu.selectedTag(hoveredSlot.index)
            .ifPresent(tag -> g.renderTooltip(font, Component.literal("#" + tag), x, y));
    }
}
