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

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/** Compiles independent view resources during model baking. Each track owns its diagnostics. */
final class FrostspineClips {
    private FrostspineClips() {}

    @FunctionalInterface
    interface Source { Reader open(ResourceLocation id) throws IOException; }

    static ClipSet read(ResourceManager resources, ResourceLocation manifest) {
        try (var reader = resources.openAsReader(manifest)) {
            return parse(reader, manifest, resources::openAsReader);
        } catch (IOException | RuntimeException invalid) {
            LogUtils.getLogger().warn("Unable to load view manifest {}", manifest, invalid);
            return ClipSet.IDENTITY;
        }
    }

    static ClipSet parse(Reader reader, ResourceLocation manifest, Source source) {
        JsonObject document = JsonParser.parseReader(reader).getAsJsonObject();
        var tracks = new HashMap<String, Track>();
        for (var entry : document.entrySet()) {
            String name = entry.getKey();
            try {
                tracks.put(name, compile(entry.getValue(), source));
            } catch (IOException | RuntimeException invalid) {
                LogUtils.getLogger().warn("View {} track {}: {}", manifest, name, invalid.toString());
            }
        }
        return tracks.isEmpty() ? ClipSet.IDENTITY : new ClipSet(tracks);
    }

    private static Track compile(JsonElement entry, Source source) throws IOException {
        if (entry.isJsonArray()) return linear(entry.getAsJsonArray());
        var binding = entry.getAsJsonObject();
        var curve = Curve.valueOf(GsonHelper.getAsString(binding, "curve", "linear").toUpperCase(Locale.ROOT));
        if (binding.has("keys")) return boundTrack(binding.getAsJsonArray("keys"), binding, curve);
        var file = new ResourceLocation(GsonHelper.getAsString(binding, "file"));
        try (var reader = source.open(file)) {
            return boundTrack(JsonParser.parseReader(reader).getAsJsonArray(), binding, curve);
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException(file + ": " + invalid.getMessage(), invalid);
        }
    }

    private static Track boundTrack(JsonArray array, JsonObject binding, Curve curve) {
        return new Track(keys(array), curve, GsonHelper.getAsFloat(binding, "blendTicks", 2),
                GsonHelper.getAsBoolean(binding, "overlayAim", false), GsonHelper.getAsString(binding, "aimedVariant", ""), beforeKeys(array));
    }

    /** Compiles a view co-authored with a rigid clip. */
    static Track linear(JsonArray array) {
        return linear(array, false, "");
    }

    /** Compiles a held root, retaining whether this action may layer aim. */
    static Track linear(JsonArray array, boolean overlayAim, String aimedVariant) {
        return new Track(keys(array), Curve.LINEAR, 2, overlayAim, aimedVariant, beforeKeys(array));
    }

    private static Key[] beforeKeys(JsonArray array) {
        Key[] before = null;
        for (int i = 0; i < array.size(); i++) {
            var row = array.get(i).getAsJsonObject();
            if (!row.has("before")) continue;
            if (before == null) before = new Key[array.size()];
            before[i] = key(row.getAsJsonObject("before"), GsonHelper.getAsFloat(row, "t"));
        }
        return before;
    }

    private static ArrayList<Key> keys(JsonArray array) {
        var keys = new ArrayList<Key>(array.size());
        for (var entry : array) {
            var row = entry.getAsJsonObject();
            keys.add(key(row, GsonHelper.getAsFloat(row, "t")));
        }
        return keys;
    }

    private static Key key(JsonObject row, float time) {
        return new Key(time, GsonHelper.getAsFloat(row, "x", 0), GsonHelper.getAsFloat(row, "y", 0),
                GsonHelper.getAsFloat(row, "z", 0), GsonHelper.getAsFloat(row, "pitch", 0),
                GsonHelper.getAsFloat(row, "yaw", 0), GsonHelper.getAsFloat(row, "roll", 0),
                GsonHelper.getAsFloat(row, "support", 0));
    }
}
