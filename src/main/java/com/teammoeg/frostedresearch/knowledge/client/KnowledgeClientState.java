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
package com.teammoeg.frostedresearch.knowledge.client;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;

/**
 * Team-visible knowledge and relations, plus the separate inspection catalogue for creative players.
 */
public final class KnowledgeClientState {
    private static CompoundTag snapshot = new CompoundTag();
    private static long serial;

    public static long serial() {
        return serial;
    }

    private KnowledgeClientState() {
    }

    public static CompoundTag snapshot() {
        return snapshot;
    }

    /** The shared run views used by the drawing desk, the notebook and the labels above real devices. */
    public static CompoundTag fieldTrials() {
        return snapshot.getCompound("field_trials");
    }

    /** A measurement only changes the field views. Leave the rest of the knowledge snapshot in place. */
    public static void fieldUpdate(CompoundTag trials) {
        if (trials.hasUUID("measuring")) {
            // Only the world marker changes. Finish and interruption both replace this temporary flag.
            fieldTrials().getCompound(trials.getUUID("measuring").toString()).putBoolean("measuring", true);
            return;
        }
        snapshot.put("field_trials", trials);
        serial++;
        KnowledgeLayer layer = KnowledgeScreen.current();
        if (layer != null) layer.refreshFieldTrials();
    }

    public static void setSnapshot(CompoundTag value) {
        snapshot = value.copy();
        serial++;
        var minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof com.teammoeg.chorda.client.cui.screenadapter.CUIScreen cui
            && cui.getPrimaryLayer() instanceof com.teammoeg.frostedresearch.gui.drawdesk.DrawDeskScreen desk)
            desk.onResearchProgressChanged(null);
        KnowledgeLayer layer = KnowledgeScreen.current();
        if (layer != null) layer.refreshSnapshot();
    }

    public static void receiveReply(CompoundTag value) {
        value = KnowledgeWorkbenchBatch.accept(value);
        if (value == null) {
            if (KnowledgeScreen.current() != null) KnowledgeScreen.current().batchProgress();
            return;
        }
        var minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof com.teammoeg.chorda.client.cui.screenadapter.CUIScreen cui
            && cui.getPrimaryLayer() instanceof com.teammoeg.frostedresearch.gui.drawdesk.DrawDeskScreen desk
            && (desk.receiveAirflowReply(value) || desk.receiveLinkReply(value))) return;
        if (KnowledgeScreen.current() != null) KnowledgeScreen.current().receiveReply(value);
    }
}
