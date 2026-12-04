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
import java.util.function.IntConsumer;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.client.cui.base.Verifier;
import com.teammoeg.chorda.client.cui.widgets.TextBox;

/** Existing Chorda text box specialized for nonnegative limits and the -1/∞ sentinel. */
public class WorkshopLimitBox extends TextBox {
    private final IntConsumer submitted;
    public WorkshopLimitBox(UIElement parent, IntConsumer submitted) {
        super(parent); this.submitted = submitted; allowInput();
        setFilter(Verifier.successOrTranslatable(text -> parseLimit(text).isPresent(), "workshop.frostedheart.invalid_limit"));
        setLimit(-1);
    }
    public static OptionalInt parseLimit(String text) { return WorkshopLimit.parse(text); }
    public void setLimit(int value) { setText(WorkshopLimit.format(value), false); }
    @Override public void onTextChanged() {
        if ("-1".equals(getText().trim())) setText("∞", false);
    }
    public void submit() { parseLimit(getText()).ifPresent(submitted); }
    @Override public void onEnterPressed() { submit(); }
}
