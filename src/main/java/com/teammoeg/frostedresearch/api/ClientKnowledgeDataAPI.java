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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.api;

import com.teammoeg.frostedresearch.knowledge.KnowledgeInfoLocks;
import com.teammoeg.frostedresearch.knowledge.KnowledgeProjection;
import com.teammoeg.frostedresearch.knowledge.TechnologyAccessProjection;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import javax.annotation.Nullable;

/** Client projections installed atomically from the knowledge snapshot; the team state itself stays on the server. */
@OnlyIn(Dist.CLIENT)
public final class ClientKnowledgeDataAPI {
    private static volatile long catalogRevision;
    private static volatile KnowledgeProjection knowledgeProjection = KnowledgeProjection.EMPTY;
    private static volatile TechnologyAccessProjection technologyProjection = TechnologyAccessProjection.EMPTY;
    private static volatile KnowledgeInfoLocks.Mode infoLockMode = KnowledgeInfoLocks.Mode.AUTO;
    private static volatile boolean infoLocksEnabled = true;

    private ClientKnowledgeDataAPI() {
    }

    public static void install(long revision, KnowledgeProjection knowledge,
            TechnologyAccessProjection technology) {
        install(revision, knowledge, technology, KnowledgeInfoLocks.Mode.AUTO, true);
    }

    public static void install(long revision, KnowledgeProjection knowledge,
            TechnologyAccessProjection technology, KnowledgeInfoLocks.Mode mode, boolean locksEnabled) {
        catalogRevision = revision;
        knowledgeProjection = knowledge;
        technologyProjection = technology;
        infoLockMode = mode == null ? KnowledgeInfoLocks.Mode.AUTO : mode;
        infoLocksEnabled = locksEnabled;
    }

    public static long catalogRevision() {
        return catalogRevision;
    }

    public static KnowledgeProjection knowledgeProjection() {
        return knowledgeProjection;
    }

    public static TechnologyAccessProjection technologyProjection() {
        return technologyProjection;
    }

    public static KnowledgeInfoLocks.Mode infoLockMode() {
        return infoLockMode;
    }

    public static boolean infoLocksEnabled() {
        return infoLocksEnabled && KnowledgeInfoLocks.enabledInConfig();
    }

    public static boolean bypassesInfoLocks(@Nullable Player player) {
        return KnowledgeInfoLocks.bypasses(player, infoLockMode, infoLocksEnabled());
    }
}
