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

package com.teammoeg.frostedresearch.knowledge.client;

import com.teammoeg.frostedresearch.knowledge.LockedAccessHints.Need;
import net.minecraft.network.chat.Component;

/**
 * 研究锁提示里“需要什么”这一行的统一写法，物品提示和 Tip 共用。
 * <p>
 * The one wording of a locked target's requirement, shared by item tooltips and tips.
 */
public final class LockedAccessText {
    private LockedAccessText() {
    }

    public static Component need(Need need) {
        return switch (need.kind()) {
            case RESULT ->
                    Component.translatable("gui.frostedresearch.locked.need.result", KnowledgePresentation.text(need.title()));
            case STAGE ->
                    Component.translatable("gui.frostedresearch.locked.need.stage", KnowledgePresentation.text(need.title()));
            case UNKNOWN -> Component.translatable("gui.frostedresearch.locked.need.unknown");
        };
    }
}
