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


import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.text.Components;

import lombok.Getter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** Discrete selector. The cyan tick follows the actual level, the brass frame follows the request. */
@Getter
public class LevelSpinLayer extends UIElement {
    private static final int END = 13;
    private final int scrollBarSize;
    private int min, max, value, ghostValue;

    public LevelSpinLayer(UIElement parent, int size) {
        super(parent);
        scrollBarSize = Math.max(10, size);
        setHeight(18);
        setMaxValue(10);
    }

    public void setValue(int actual) {
        value = Mth.clamp(actual, min, max);
    }

    public void setMinValue(int lower) {
        min = lower;
        setMaxValue(max);
    }

    public void setMaxValue(int upper) {
        max = Math.max(min, upper);
        setWidth(2 * END + (max - min + 1) * scrollBarSize + 21);
        setValue(value);
        setGhostValue(ghostValue);
    }

    @Override
    public boolean onMousePressed(MouseButton button) {
        if (!isMouseOver()) return false;
        int x = Mth.floor(getMouseX());
        int right = END + (max - min + 1) * scrollBarSize;
        if (x >= right + END) return false;
        setGhostValue(x < END ? ghostValue - 1 : x >= right ? ghostValue + 1 : min + (x - END) / scrollBarSize);
        return true;
    }

	/** {@inheritDoc} */
	@Override
	public void getTooltip(TooltipBuilder list) {
		if (showValueTooltip()) {
			Component t = getTitle();
			list.accept(Components.str(Components.isEmpty(t) ? (Double.toString(getValue())) : (t + ": " + getValue())));
		}
	}

	/**
	 * 是否在悬停时显示当前值的提示框。默认返回false。
	 * <p>
	 * Whether to show the current value tooltip on hover. Returns false by default.
	 *
	 * @return 是否显示值提示框 / Whether to show value tooltip
	 */
	public boolean showValueTooltip() {
		return false;
	}

    @Override
    public void render(GuiGraphics graphics, int x, int y, int width, int height, RenderingHint hint) {
        paint(graphics, x, y, scrollBarSize, min, max, value, ghostValue, isMouseOver() ? Mth.floor(getMouseX()) : -1);
    }

    private static final int INK = 0xff111c24, CYAN = 0xff80e6df, GOLD = 0xffffcf78, RED = 0xffff947c;
    private static final int[] DIGITS = {0x7b6f, 0x2c97, 0x73e7, 0x73cf, 0x5bc9, 0x79cf, 0x79ef, 0x7249, 0x7bef, 0x7bcf};

    /** Three by five pixel numerals keep the readout legible at native GUI scale. */
    private static void number(GuiGraphics g, int center, int y, String text, int color) {
        int x = center - text.length() * 2 + 1;
        for (int k = 0; k < text.length(); k++, x += 4) {
            char c = text.charAt(k);
            int bits = switch (c) {
                case '+' -> 0x5d0;
                case '-' -> 0x1c0;
                case '/' -> 0b001_001_010_100_100;
                default -> c >= '0' && c <= '9' ? DIGITS[c - '0'] : 0;
            };
            for (int i = 0; i < 15; i++) {
                if ((bits & (1 << (14 - i))) == 0) continue;
                int px = x + i % 3, py = y + i / 3;
                g.fill(px, py, px + 1, py + 1, color);
            }
        }
    }

    private static void paint(GuiGraphics g, int x, int y, int pitch, int min, int max, int actual, int target, int mouse) {
        int right = END + (max - min + 1) * pitch;
        int end = x + right + END;
        g.fill(x, y + 1, end + 21, y + 17, INK);
        g.fill(x + 1, y, end + 20, y + 1, 0xff556876);
        g.fill(x + 1, y + 17, end + 20, y + 18, 0xff081119);
        for (int side = 0; side < 2; side++) {
            int offset = side == 0 ? 0 : right;
            int left = x + offset;
            boolean enabled = side == 0 ? target > min : target < max;
            boolean hover = enabled && mouse >= offset && mouse < offset + END;
            g.fill(left + 1, y + 2, left + 12, y + 16, hover ? 0xff586f7d : 0xff304351);
            g.fill(left + 1, y + 2, left + 12, y + 3, hover ? GOLD : 0xff607785);
            number(g, left + 6, y + 6, side == 0 ? "-" : "+", enabled ? 0xfff3eddb : 0xff607481);
        }
        for (int level = min; level <= max; level++) {
            int offset = END + (level - min) * pitch;
            int left = x + offset, mid = left + pitch / 2;
            boolean selected = level == target;
            boolean hover = mouse >= offset && mouse < offset + pitch;
            int face = selected ? GOLD : hover ? 0xff526875 : level == actual ? 0xff22545d : 0xff243440;
            g.fill(left, y + 3, left + pitch - 1, y + 13, face);
            if (selected || hover) g.fill(left, y + 3, left + pitch - 1, y + 4, 0xfffff2cc);
            number(g, mid - 1, y + 6, Integer.toString(level), selected ? INK : level == actual ? CYAN : 0xffc2d0d8);
            if (level < max && level >= Math.min(actual, target) && level < Math.max(actual, target))
                g.fill(mid - 1, y + 14, mid + pitch - 1, y + 15, target > actual ? GOLD : RED);
        }
        int tick = x + END + (actual - min) * pitch + pitch / 2 - 1;
        g.fill(tick - 2, y + 13, tick + 3, y + 15, CYAN);
        g.fill(tick - 1, y + 15, tick + 2, y + 16, CYAN);
        String current = Integer.toString(actual);
        String requested = "/" + target;
        int split = end + 10 + 2 * (current.length() - requested.length());
        g.fill(end, y + 3, end + 1, y + 15, 0xff435765);
        number(g, split - 2 * current.length(), y + 6, current, actual < target ? RED : CYAN);
        number(g, split + 2 * requested.length(), y + 6, requested, CYAN);
    }

	/**
	 * 滚动值改变时的回调方法。子类可重写以响应值变化。
	 * <p>
	 * Callback method when the scroll value changes. Subclasses can override to respond to value changes.
	 */
	public void onValueChanged() {
	}

	/**
	 * 设置滚动值，会限制在最小值和最大值之间。
	 * <p>
	 * Sets the scroll value, clamped between minimum and maximum values.
	 *
	 * @param v 新的滚动值 / New scroll value
	 */
	public void setGhostValue(int v) {
		v = Mth.clamp(v, getMin(), getMax());

		if (ghostValue != v) {
			ghostValue = v;
			onValueChanged();
		}
	}
}