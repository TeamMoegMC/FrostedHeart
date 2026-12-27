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

import com.teammoeg.chorda.client.icon.CIcons;
import com.teammoeg.frostedheart.FHMain;
import java.util.EnumMap;
import java.util.Locale;
import net.minecraft.resources.ResourceLocation;

/** Shared texture handles for the pattern strip in both workshops. */
final class WorkshopStatusIcon {
    private static final EnumMap<WorkshopRecipe.State, CIcons.CTextureIcon> ICONS =
            new EnumMap<>(WorkshopRecipe.State.class);

    static {
        for (var state : WorkshopRecipe.State.values()) {
            var path = "textures/gui/workshop/status/" + state.name().toLowerCase(Locale.ROOT) + ".png";
            ICONS.put(state, CIcons.getIcon(new ResourceLocation(FHMain.MODID, path)));
        }
    }

    static CIcons.CTextureIcon get(WorkshopRecipe.State state) {
        return ICONS.get(state);
    }
}
