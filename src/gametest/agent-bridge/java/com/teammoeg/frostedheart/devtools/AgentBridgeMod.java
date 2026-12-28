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

package com.teammoeg.frostedheart.devtools;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Entry point of the bridge jar that {@code Scripts/pack_client.py} puts next to the ordinary mod jar in a full modpack.
 * The development run compiles the bridge into the main mod instead and does not include this class.
 */
@Mod("frostedheart_agent_bridge")
public final class AgentBridgeMod {
    public AgentBridgeMod() {
        if (FMLEnvironment.dist.isClient()) MinecraftForge.EVENT_BUS.register(AgentClientBridge.class);
    }
}
