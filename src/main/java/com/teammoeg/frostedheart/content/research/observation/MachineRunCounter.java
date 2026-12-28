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

package com.teammoeg.frostedheart.content.research.observation;

/**
 * State of a formed machine that counts the recipes it has finished since it was formed. Trials ask for one finished run,
 * because a product found next to the machine does not show that the machine made it.
 */
public interface MachineRunCounter {
    /** Recipes finished since the machine was formed. */
    int frost$finishedRuns();

    /** Called when the machine has handed out the products of one recipe. */
    void frost$countRun();
}
