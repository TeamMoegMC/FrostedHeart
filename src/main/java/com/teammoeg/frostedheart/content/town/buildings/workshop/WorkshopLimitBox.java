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

package com.teammoeg.frostedheart.content.town.buildings.workshop;

import java.util.OptionalInt;
import com.teammoeg.chorda.client.CInputHelper;
import com.teammoeg.chorda.client.ScrollTracker;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.chorda.client.cui.widgets.AbstractFilterGhostSlot;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.client.cui.base.Verifier;
import com.teammoeg.chorda.client.cui.widgets.TextBox;

/** Existing Chorda text box specialized for nonnegative limits and the -1/∞ sentinel. */
public class WorkshopLimitBox extends TextBox {
    private final ScrollTracker tracker = new ScrollTracker();

    @Override public boolean onMouseScrolled(double amount) {
        if (!isMouseOver() || !isVisible()) return false;
        tracker.addScroll(amount);
        int steps = tracker.getScroll();
        if (steps != 0) {
            setLimit(WorkshopLimit.adjust(parseLimit(getText()).orElse(-1), steps,
                    CInputHelper.isShiftKeyDown(), CInputHelper.isCtrlKeyDown()));
            onTextChanged();
            setFocused(false);
        }
        return true;
    }

    @Override public void getTooltip(TooltipBuilder tooltip) {
        super.getTooltip(tooltip);
        AbstractFilterGhostSlot.addAdjustmentTooltip(tooltip,
                WorkshopLimit.increment(CInputHelper.isShiftKeyDown(), CInputHelper.isCtrlKeyDown()));
    }

    public WorkshopLimitBox(UIElement parent) {
        super(parent); allowInput();
        setFilter(Verifier.successOrTranslatable(text -> parseLimit(text).isPresent(), "workshop.frostedheart.invalid_limit"));
        setLimit(-1);
    }
    public static OptionalInt parseLimit(String text) { return WorkshopLimit.parse(text); }
    public void setLimit(int value) { setText(WorkshopLimit.format(value), false); }
    @Override public void onTextChanged() {
        if ("-1".equals(getText().trim())) setText("∞", false);
    }
    @Override public void onEnterPressed() { setFocused(false); }
}
