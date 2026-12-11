package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxDisplay.ReloadView;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose.Cue;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose.Track;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxItem;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxMotion.Playback;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Resolves authored clip names at bake time. Per-frame lookup uses existing slot names and clip references. */
final class WeaponClipBindings {
    private record Binding(String name, String source, WoodTrimRig.Clip clip, float[] anchors, java.util.List<String> events) {
        boolean matches(ReloadView step) { return events.equals(step.markerNames()); }
    }
    private final EnumMap<Cue, Binding> base = new EnumMap<>(Cue.class);
    private final Map<String, Binding> named = new HashMap<>();
    private final Binding[] prefixes;
    private final Binding cycleFeed;
    private final boolean hasIdleVariants;

    WeaponClipBindings(WoodTrimRig rig, JsonObject slots) {
        for (var entry : slots.entrySet()) {
            String name = entry.getKey();
            try {
                named.put(name, bind(rig, name, entry.getValue()));
            } catch (RuntimeException invalid) {
                com.mojang.logging.LogUtils.getLogger().warn("Unable to bind animation {}: {}", name, invalid.toString());
            }
        }
        cycleFeed = named.get("cycle.feed");
        hasIdleVariants = named.keySet().stream().anyMatch(key -> key.startsWith("idle."));
        for (Cue cue : Cue.values()) {
            String name = cue == Cue.REFILL ? "reload" : cue.name().toLowerCase(Locale.ROOT);
            base.put(cue, named.get(name));
        }
        prefixes = named.values().stream().sorted(java.util.Comparator.comparingInt((Binding b) -> b.name.length()).reversed())
                .toArray(Binding[]::new);
    }

    private static Binding bind(WoodTrimRig rig, String key, JsonElement value) {
        if (value.isJsonPrimitive()) {
            String source = value.getAsString();
            return new Binding(key, source, required(rig, source), null, java.util.List.of());
        }
        var json = value.getAsJsonObject();
        String source = json.get("clip").getAsString();
        var clip = required(rig, source);
        if (json.has("requires")) {
            for (var channel : json.getAsJsonArray("requires")) {
                String name = channel.getAsString();
                if (!clip.animates(rig.channelIndex(name))) {
                    throw new IllegalArgumentException("Missing required contact channel " + name + " in " + key);
                }
            }
        }
        if (json.has("window")) {
            var window = json.getAsJsonArray("window");
            float from = window.get(0).getAsFloat(), to = window.get(1).getAsFloat();
            if (!(from >= 0 && from <= to && to <= clip.sourceSeconds() + .00001F)) throw new IllegalArgumentException("Invalid window for " + key);
            clip = new WoodTrimRig.Clip(clip.sourceSeconds(), from, to - from, clip.tracks(), clip.visibility(), clip.view());
        }
        float[] points = null;
        var events = new java.util.ArrayList<String>();
        if (json.has("markers")) {
            var array = json.getAsJsonArray("markers");
            points = new float[array.size()];
            float previous = clip.startSeconds();
            for (int i = 0; i < points.length; i++) {
                var anchor = array.get(i).getAsJsonObject();
                points[i] = anchor.get("seconds").getAsFloat();
                events.add(anchor.get("event").getAsString());
                if (!(points[i] >= previous && points[i] <= clip.timeAt(1))) {
                    throw new IllegalArgumentException("Marker outside its clip window or out of order in " + key);
                }
                previous = points[i];
            }
        }
        return new Binding(key, source, clip, points, java.util.List.copyOf(events));
    }

    /** Maps elapsed gameplay ticks directly to authored seconds, touching exact keys at contacts. */
    private static float sourceTime(Binding binding, ReloadView step, int duration, float tick) {
        WoodTrimRig.Clip clip = binding.clip;
        if (duration <= 0) return clip.startSeconds();
        if (binding.anchors == null) return clip.timeAt(tick / duration);
        int start = 0;
        float from = clip.startSeconds();
        for (int i = 0; i < binding.anchors.length; i++) {
            int end = step.markerTicks().get(i);
            float to = binding.anchors[i];
            if (i >= step.markers()) {
                // A delayed acknowledgement may hold the gesture just before the stepped visibility key.
                float beforeContact = Math.max(clip.startSeconds(), Math.nextDown(to));
                if (tick >= end) return beforeContact;
                return Math.min(beforeContact, Mth.lerp((tick - start) / (end - start), from, to));
            }
            if (tick < end) return Mth.lerp((tick - start) / (end - start), from, to);
            start = end;
            from = to;
        }
        return duration == start ? from : Mth.lerp((tick - start) / (duration - start), from, clip.timeAt(1));
    }

    /** Reusable frame selection shared by the mesh, hands, props and held view. */
    static final class Sample {
        private WoodTrimRig.Clip clip;
        private String slot = "", source = "", fallback = "";
        private float seconds, cueProgress;
        private boolean useEmbeddedView, restingView;

        WoodTrimRig.Clip clip() { return clip; }
        String slot() { return slot; }
        String source() { return source; }
        String fallback() { return fallback; }
        float seconds() { return seconds; }
        float cueProgress() { return cueProgress; }
        boolean restingView() { return restingView; }

        /** An idle pose borrowed by another cue carries geometry and props, but no view override. */
        Track view() {
            return useEmbeddedView && clip != null ? clip.view() : null;
        }

        /** An embedded view uses the absolute clip position, even for a trimmed window. */
        float viewProgress() {
            return clip == null || clip.sourceSeconds() == 0 ? 0 : seconds / clip.sourceSeconds();
        }

        /** Keeps independent view playback available when no rigid clip is bound. */
        void clear(String slot, float cueProgress) {
            set(null, slot, 0, Mth.clamp(cueProgress, 0, 1), false);
            fallback = "missing_rig";
        }

        private void set(Binding binding, String slot, float seconds, float cueProgress, boolean useEmbeddedView) {
            this.clip = WeaponClipBindings.clip(binding);
            this.source = binding == null ? "" : binding.source();
            this.fallback = "";
            this.slot = slot;
            this.seconds = seconds;
            this.cueProgress = cueProgress;
            this.useEmbeddedView = useEmbeddedView;
            this.restingView = false;
        }
    }

    /** Resolves the active action once, before any render channel starts sampling. */
    void sample(Cue cue, ItemStack stack, Playback playback, int tick, float partialTick, float cueProgress, Sample output) {
        if ((cue == Cue.REFILL || cue == Cue.CYCLE) && playback != null && playback.reload().action() != 0) {
            ReloadView step = playback.reload();
            Binding binding = select(cue, step.slot());
            if (binding == null || !binding.matches(step)) {
                // Missing or incompatible phases settle onto the item's current holding pose.
                var idle = selectHeld(Cue.REST, "", stack);
                output.set(idle, "", timeAt(clip(idle), 0), 0, false);
                output.fallback = binding == null ? "missing_action_slot" : "marker_mismatch";
                output.restingView = true;
                return;
            }
            WoodTrimRig.Clip clip = binding.clip;
            float elapsed = playback.elapsedTicks(tick, partialTick);
            float seconds = sourceTime(binding, step, playback.duration(), elapsed);
            float progress = clip.progressAt(seconds);
            output.set(binding, step.slot(), seconds, progress, true);
            if (!binding.name().equals(step.slot())) output.fallback = "inherited_action_slot";
            return;
        }

        double now = tick + (double) partialTick;
        String actionSlot = playback == null ? "" : playback.actionSlot();
        if (!actionSlot.isEmpty()) {
            float progress = Mth.clamp(playback.actionProgress(now), 0, 1);
            var binding = select(cue, actionSlot);
            output.set(binding, actionSlot, timeAt(clip(binding), progress), progress, true);
            return;
        }

        String slot = cue == Cue.INSPECT && stack.getItem() instanceof GreyboxItem item ? item.inspection(stack).slot : "";
        var binding = selectHeld(cue, slot, stack);
        WoodTrimRig.Clip clip = clip(binding);
        boolean idleClock = slot.isEmpty() && usesIdleClock(cue);
        float progress = Mth.clamp(cueProgress, 0, 1);
        float seconds = timeAt(clip, progress);
        if (clip != null && idleClock && clip.playbackSeconds() > 0) {
            seconds = clip.startSeconds() + (float) (now * .05 % clip.playbackSeconds());
        }
        boolean inheritedIdle = idleClock && cue != Cue.REST && base.get(cue) == null;
        output.set(binding, slot, seconds, progress, !inheritedIdle);
    }

    private static float timeAt(WoodTrimRig.Clip clip, float progress) {
        return clip == null ? 0 : clip.timeAt(progress);
    }

    private static WoodTrimRig.Clip required(WoodTrimRig rig, String name) {
        var clip = rig.clips.get(name);
        if (clip == null) throw new IllegalArgumentException("Unknown animation clip " + name);
        return clip;
    }

    WoodTrimRig.Clip resolve(Cue cue, String slot) {
        return clip(select(cue, slot));
    }

    private static WoodTrimRig.Clip clip(Binding binding) {
        return binding == null ? null : binding.clip;
    }

    /** Resolves item-dependent cycle and idle variants only when no explicit slot owns the pose. */
    WoodTrimRig.Clip resolveHeld(Cue cue, String slot, ItemStack stack) {
        return clip(selectHeld(cue, slot, stack));
    }

    private Binding selectHeld(Cue cue, String slot, ItemStack stack) {
        if (slot.isEmpty() && stack.getItem() instanceof GreyboxItem item) {
            if (cue == Cue.CYCLE && cycleFeed != null && item.units(stack) > 0) return cycleFeed;
            if (hasIdleVariants && usesIdleClock(cue)) slot = item.idleSlot(stack);
        }
        return select(cue, slot);
    }

    /** Keeps inherited idle poses on the idle clock while the view pose changes. */
    boolean usesIdleClock(Cue cue) {
        return switch (cue) {
            case REST, NEEDS_CYCLE -> true;
            case AIM, RECOVER, REFUSED -> hasIdleVariants && base.get(cue) == null;
            default -> false;
        };
    }

    private Binding select(Cue cue, String slot) {
        if (!slot.isEmpty()) {
            Binding exact = named.get(slot);
            if (exact != null) return exact;
            for (Binding parent : prefixes) {
                int length = parent.name.length();
                if (slot.length() > length && slot.charAt(length) == '.' && slot.startsWith(parent.name)) return parent;
            }
        }
        return base.get(cue);
    }
}
