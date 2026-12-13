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

package com.teammoeg.frostedheart.content.ui.tips;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.assembly.AssemblyTableBlock;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class TipClientEvents {

    /** A visitor using a table another player built also gets the tutorial. */
    @SubscribeEvent
    public static void onTableUse(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide) return;
        if (event.getItemStack().is(com.teammoeg.frostedheart.bootstrap.common.FHBlocks.ASSEMBLY_TABLE.asItem())
                || event.getLevel().getBlockState(event.getPos()).getBlock() instanceof AssemblyTableBlock) {
            if (TipManager.INSTANCE.hasTip("hand_assembly")) TipManager.display().general("hand_assembly");
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(ClientPlayerNetworkEvent.LoggingIn event) {
        TipManager.display().clearRenderQueue();
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        TipManager.display().clearRenderQueue();
    }
}
