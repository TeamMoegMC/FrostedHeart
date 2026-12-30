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

package com.teammoeg.chorda.client.cui.contentpanel;

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.client.cui.theme.Coloring;
import com.teammoeg.chorda.client.cui.theme.UIColors;
import com.teammoeg.chorda.client.cui.widgets.Button;
import com.teammoeg.chorda.client.icon.FlatIcon;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * 扁平图标按钮，使用FlatIcon矢量图标作为显示内容的紧凑按钮。
 * 常用于内容面板中文本行的行内操作按钮。
 * <p>
 * Flat icon button using FlatIcon vector icons as compact button display content.
 * Commonly used as inline action buttons within text lines in content panels.
 */
@Getter
@Setter
public class FlatIconButton extends Button {
    protected Consumer<MouseButton> clickAction;
    protected FlatIcon fIcon;
    protected float scale = 1;
    protected Coloring textColor=UIColors.BUTTON_TEXT;
    public FlatIconButton(UIElement panel, Component t, FlatIcon icon, Consumer<MouseButton> clickAction) {
        super(panel, t, icon.toCIcon());
        this.clickAction = clickAction;
        this.fIcon = icon;
        setSize(icon.size.width + 2, icon.size.height + 2);
    }

    @Override
    public void onClicked(MouseButton button) {
        clickAction.accept(button);
    }

    @Override
    public void render(GuiGraphics graphics, int x, int y, int w, int h, RenderingHint hint) {
        hint.theme(this).drawButton(graphics, x, y, w, h, isMouseOver(), isEnabled());
        fIcon.render(graphics.pose(), x+1, y+1, textColor.getColorARGB(this, x, y, hint));
//        icon.draw(graphics, x+1, y+1, fIcon.size.width, fIcon.size.height);
    }

    public FlatIconButton scale(float scale) {
        int w = Math.round(this.width / this.scale);
        int h = Math.round(this.height / this.scale);
        this.scale = scale;
        setSize(w, h);
        refresh();
        return this;
    }
}
