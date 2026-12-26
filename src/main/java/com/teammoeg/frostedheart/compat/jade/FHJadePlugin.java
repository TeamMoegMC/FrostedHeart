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

package com.teammoeg.frostedheart.compat.jade;

import com.teammoeg.frostedheart.content.scenario.objectives.ObjectiveScreen;
import net.minecraft.client.renderer.Rect2i;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/** Moves Jade's tooltip out of the way when it would cover the objective tracker. Loaded by Jade only. */
@WailaPlugin
public class FHJadePlugin implements IWailaPlugin {

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.addBeforeRenderCallback((tooltip, rect, graphics, accessor, color) -> {
            Rect2i tracker = ObjectiveScreen.hudArea();
            if (tracker != null) TooltipPlacement.avoid(rect, tracker, graphics.guiWidth(), graphics.guiHeight());
            return false;
        });
    }
}
