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
package com.teammoeg.frostedresearch.knowledge;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import net.minecraft.nbt.CompoundTag;

/**
 * Atomic visible state sent after login, team changes, grants and catalogue reloads. The persisted team state stays on
 * the server; {@code archive_view} carries everything the client displays.
 */
public record KnowledgeSyncSnapshot(long catalogRevision, KnowledgeProjection knowledge,
                                    TechnologyAccessProjection technology, CompoundTag archiveView,
                                    KnowledgeInfoLocks.Mode infoLockMode, boolean infoLocksEnabled) {
    public static final Codec<KnowledgeSyncSnapshot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("catalog_revision").forGetter(KnowledgeSyncSnapshot::catalogRevision),
            KnowledgeProjection.CODEC.fieldOf("knowledge").forGetter(KnowledgeSyncSnapshot::knowledge),
            TechnologyAccessProjection.CODEC.fieldOf("technology").forGetter(KnowledgeSyncSnapshot::technology),
            CompoundTag.CODEC.fieldOf("archive_view").forGetter(KnowledgeSyncSnapshot::archiveView),
            KnowledgeInfoLocks.Mode.CODEC.optionalFieldOf("info_lock_mode", KnowledgeInfoLocks.Mode.AUTO)
                    .forGetter(KnowledgeSyncSnapshot::infoLockMode),
            Codec.BOOL.optionalFieldOf("info_locks_enabled", true)
                    .forGetter(KnowledgeSyncSnapshot::infoLocksEnabled)
    ).apply(instance, KnowledgeSyncSnapshot::new));

    public KnowledgeSyncSnapshot(long catalogRevision, KnowledgeProjection knowledge,
                                 TechnologyAccessProjection technology, CompoundTag archiveView) {
        this(catalogRevision, knowledge, technology, archiveView, KnowledgeInfoLocks.Mode.AUTO, true);
    }

    public static KnowledgeSyncSnapshot create(TeamDataHolder team) {
        return create(team, false, KnowledgeInfoLocks.Mode.AUTO, false);
    }

    public static KnowledgeSyncSnapshot create(TeamDataHolder team, boolean creative) {
        return create(team, creative, KnowledgeInfoLocks.Mode.AUTO, false);
    }

    /**
     * @param creative whether to add the creative catalogue of studies
     * @param editing  whether to add every definition and lift every research lock, for a recipient in {@link KnowledgeEditMode}
     */
    public static KnowledgeSyncSnapshot create(TeamDataHolder team, boolean creative,
                                               KnowledgeInfoLocks.Mode infoLockMode, boolean editing) {
        return new KnowledgeSyncSnapshot(ResearchResultCatalog.current().revision(),
                editing ? KnowledgeProjection.EMPTY : TechnologyAccessResolver.projectKnowledge(team),
                editing ? TechnologyAccessProjection.EMPTY : TechnologyAccessResolver.project(team),
                KnowledgeView.create(KnowledgeService.forTeam(team, 0), creative, editing),
                infoLockMode == null ? KnowledgeInfoLocks.Mode.AUTO : infoLockMode,
                KnowledgeInfoLocks.enabledInConfig());
    }
}
