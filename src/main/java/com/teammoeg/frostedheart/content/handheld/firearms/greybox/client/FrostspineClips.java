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

package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose.ClipSet;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose.Cue;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose.Key;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;

/** Reloads the first-person grip pose snapshot, never reading assets while drawing a frame. */
@Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class FrostspineClips extends SimplePreparableReloadListener<ClipSet> {
    private static final ResourceLocation RESOURCE = new ResourceLocation(FHMain.MODID,
            "animations/handheld/woodtrim_view.json");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile ClipSet current = ClipSet.IDENTITY;

    private FrostspineClips() {}

    /** The validated snapshot or a deterministic all-neutral fallback. */
    public static ClipSet current() {
        return current;
    }

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new FrostspineClips());
    }

    @Override
    protected ClipSet prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
        try {
            var resource = resourceManager.getResource(RESOURCE);
            if (resource.isEmpty()) return ClipSet.IDENTITY;
            try (var reader = resource.get().openAsReader()) {
                JsonObject document = JsonParser.parseReader(reader).getAsJsonObject();
                var tracks = new EnumMap<Cue, List<Key>>(Cue.class);
                for (Cue cue : Cue.values()) {
                    String name = cue.name().toLowerCase(Locale.ROOT);
                    if (cue == Cue.CYCLE_AIM && !document.has(name)) continue;
                    var track = GsonHelper.getAsJsonArray(document, name);
                    var keys = new ArrayList<Key>(track.size());
                    for (var entry : track) {
                        JsonObject k = entry.getAsJsonObject();
                        keys.add(new Key(GsonHelper.getAsFloat(k, "t"),
                                GsonHelper.getAsFloat(k, "x", 0), GsonHelper.getAsFloat(k, "y", 0),
                                GsonHelper.getAsFloat(k, "z", 0), GsonHelper.getAsFloat(k, "pitch", 0),
                                GsonHelper.getAsFloat(k, "yaw", 0), GsonHelper.getAsFloat(k, "roll", 0),
                                GsonHelper.getAsFloat(k, "support", 0), GsonHelper.getAsFloat(k, "accent", 0)));
                    }
                    tracks.put(cue, keys);
                }
                return new ClipSet(tracks);
            }
        } catch (IOException | RuntimeException invalid) {
            LOGGER.warn("Could not load view pose clips {}; using neutral poses", RESOURCE, invalid);
            return ClipSet.IDENTITY;
        }
    }

    @Override
    protected void apply(ClipSet clips, ResourceManager resourceManager, ProfilerFiller profiler) {
        current = clips;
    }
}
