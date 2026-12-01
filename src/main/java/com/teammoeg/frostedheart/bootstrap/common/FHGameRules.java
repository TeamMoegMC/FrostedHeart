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

package com.teammoeg.frostedheart.bootstrap.common;

import net.minecraft.world.level.GameRules;

public class FHGameRules {
    /**
     * 玩家进入世界时是否自动开始剧情（运行 init 剧本，序章由它开启）。以创造模式新建的世界会关掉它。
     * <p>
     * Whether the scenario starts by itself when a player joins (runs the init script, which opens the prologue).
     * Worlds created in creative mode turn it off.
     */
    public static final GameRules.Key<GameRules.BooleanValue> SCENARIO_AUTO_START =
            GameRules.register("fhScenarioAutoStart", GameRules.Category.MISC, GameRules.BooleanValue.create(true));

    /**
     * 加载本类以注册游戏规则。GameRules 实例只含创建时已注册的规则，所以要在任何世界加载前调用。
     * <p>
     * Loads this class so its rules register. A GameRules instance only holds the rules registered when it was
     * made, so call this before any world loads.
     */
    public static void init() {
    }
}
