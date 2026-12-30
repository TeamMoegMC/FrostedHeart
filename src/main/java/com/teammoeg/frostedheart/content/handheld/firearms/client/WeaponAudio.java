package com.teammoeg.frostedheart.content.handheld.firearms.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Display-local event bindings and clip keyframes in original animation seconds. */
final class WeaponAudio {
    record Source(ResourceLocation id, boolean file) {
        static Source read(String value) {
            boolean file = value.endsWith(".ogg");
            return new Source(new ResourceLocation(file ? value.substring(0, value.length() - 4) : value), file);
        }
    }

    record Voice(Source local, Source world, float volume, String subtitle) {
        static Voice read(JsonElement value) {
            if (value.isJsonPrimitive()) return new Voice(null, Source.read(value.getAsString()), 1, null);
            JsonObject json = value.getAsJsonObject();
            float volume = GsonHelper.getAsFloat(json, "volume", 1);
            if (!Float.isFinite(volume) || volume < 0) throw new IllegalArgumentException("invalid volume");
            Source local = json.has("local") ? Source.read(json.get("local").getAsString()) : null;
            Source world = json.has("world") ? Source.read(json.get("world").getAsString()) : null;
            if (local == null && world == null) throw new IllegalArgumentException("missing local and world");
            return new Voice(local, world, volume, GsonHelper.getAsString(json, "subtitle", null));
        }
    }

    record Key(float seconds, String name) {}
    final Map<String, Voice> sounds = new HashMap<>();
    final Map<String, List<Key>> tracks = new HashMap<>();

    /** Skip a broken cue without affecting other sounds, the pose or the gameplay timeline. */
    WeaponAudio(JsonObject events, JsonObject clips) {
        events.entrySet().forEach(entry -> {
            try {
                sounds.put(entry.getKey(), Voice.read(entry.getValue()));
            } catch (RuntimeException ex) {
                LogUtils.getLogger().warn("Ignoring sound {} ({})", entry.getKey(), ex.getMessage());
            }
        });
        clips.entrySet().forEach(entry -> {
            if (!entry.getValue().isJsonArray()) return;
            var keys = new ArrayList<Key>();
            for (var element : entry.getValue().getAsJsonArray()) {
                try {
                    var key = element.getAsJsonObject();
                    float time = GsonHelper.getAsFloat(key, "seconds");
                    String name = GsonHelper.getAsString(key, "sound");
                    if (Float.isFinite(time) && time >= 0 && sounds.containsKey(name)) keys.add(new Key(time, name));
                } catch (RuntimeException ex) {
                    LogUtils.getLogger().warn("Ignoring sound key in {} ({})", entry.getKey(), ex.getMessage());
                }
            }
            keys.sort(Comparator.comparingDouble(Key::seconds));
            if (!keys.isEmpty()) tracks.put(entry.getKey(), List.copyOf(keys));
        });
    }

    /** One cursor per action occurrence. Clock corrections cannot replay a consumed key. */
    static final class Cursor {
        private final List<Key> keys;
        private int next;

        Cursor(List<Key> keys, float from, boolean late) {
            this.keys = keys;
            while (next < keys.size() && (late ? keys.get(next).seconds <= from : keys.get(next).seconds < from)) next++;
        }

        boolean finished() { return next == keys.size(); }

        Key poll(float seconds) {
            if (finished() || keys.get(next).seconds > seconds) return null;
            return keys.get(next++);
        }
    }
}
