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

/** Common limit representation shared by persistence, tests and the existing-text-box specialization. */
public final class WorkshopLimit {
    private WorkshopLimit() {}
    static int increment(boolean shift, boolean ctrl) {
        return shift ? (ctrl ? 576 : 16) : (ctrl ? 64 : 1);
    }

    /** Same steps as a requester chest, with infinity one notch below zero. */
    public static int adjust(int value, int steps, boolean shift, boolean ctrl) {
        int step = increment(shift, ctrl);
        if (steps == 0) return value;
        long target = Math.max(0, value) + (long) step * steps;
        return value <= 0 && steps < 0 ? -1 : (int) Math.max(0, Math.min(Integer.MAX_VALUE, target));
    }

    public static String format(int value) { return value == -1 ? "∞" : Integer.toString(value); }
    public static OptionalInt parse(String text) {
        if ("∞".equals(text.trim())) return OptionalInt.of(-1);
        try { int value = Integer.parseInt(text.trim()); return value >= -1 ? OptionalInt.of(value) : OptionalInt.empty(); }
        catch (NumberFormatException ignored) { return OptionalInt.empty(); }
    }
}
