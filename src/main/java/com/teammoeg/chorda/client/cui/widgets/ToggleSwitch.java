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

package com.teammoeg.chorda.client.cui.widgets;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import com.teammoeg.chorda.Chorda;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.client.icon.CIcons;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** A two-state switch. The owner supplies the current value and handles change requests. */
public class ToggleSwitch extends Button {
    private static final CIcons.CTextureIcon ON = texture("on");
    private static final CIcons.CTextureIcon OFF = texture("off");
    private final BooleanSupplier value;
    private final Consumer<Boolean> onChange;
    private Component turnOn, turnOff;

    private static CIcons.CTextureIcon texture(String state) {
        return CIcons.getIcon(new ResourceLocation(Chorda.MODID, "textures/gui/switch_" + state + ".png"));
    }

    public ToggleSwitch(UIElement parent, BooleanSupplier value, Consumer<Boolean> onChange) {
        super(parent);
        this.value = value;
        this.onChange = onChange;
        setSize(24, 12);
    }

    /** Labels describe the action available in each state. */
    public ToggleSwitch tooltips(Component turnOn, Component turnOff) {
        this.turnOn = turnOn;
        this.turnOff = turnOff;
        return this;
    }

    @Override public void getTooltip(TooltipBuilder tip) {
        Component label = value.getAsBoolean() ? turnOff : turnOn;
        if (label != null && isEnabled()) tip.accept(label);
    }

    @Override public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        (value.getAsBoolean() ? ON : OFF).draw(g, x, y, w, h);
        if (!isEnabled()) g.fill(x, y, x + w, y + h, 0x66000000);
        else if (isMouseOver()) g.fill(x + 2, y + 1, x + w - 2, y + h - 1, 0x30FFFFFF);
    }

    @Override public void onClicked(MouseButton mouse) {
        if (mouse == MouseButton.LEFT && isEnabled()) onChange.accept(!value.getAsBoolean());
    }
}
