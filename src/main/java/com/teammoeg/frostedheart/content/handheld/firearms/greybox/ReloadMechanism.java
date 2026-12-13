package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** An item-level Java reload rule. Each accepted request owns one short-lived action on the server. */
@FunctionalInterface
public interface ReloadMechanism {
    /** Returns the initial action, or null when the given item and inventory cannot begin the reload. */
    @Nullable Action start(Context context);

    /** Primary press while a reload owns the hands. An equipment change always cancels the pending press. */
    enum Interruption { REJECT, AT_MARKER, AFTER_STEP }

    /** Reasons a gesture can end while its item is still held. */
    enum ExitReason { COMMIT_FAILED, PRIMARY }

    /** Use the ordinary exit, continue this step, or run the selected recovery step. */
    enum Exit { IMMEDIATE, COMPLETE_STEP, RECOVER }

    /** Server-owned inputs and inventory operations for a bound, currently held item. */
    interface Context {
        ServerPlayer player();
        GreyboxItem item();
        ItemStack stack();
        default WeaponDefinitions.Model model() { return WeaponDefinitions.forItem(item()); }
        default int capacity() { return item().capacity(stack(), model()); }
        /** Counts matching inventory units up to the supplied limit. */
        int available(ItemSelection type, int limit);
        /** Moves up to the requested number of compatible units into the item's internal store. */
        int feed(ItemSelection type, int limit);
    }

    /** Immutable server-tick schedule. A visual clip can cover several distinct ownership transfers. */
    final class Step {
        private final int duration;
        private final String slot;
        private final java.util.List<Integer> markers;
        private final java.util.List<String> names;

        /** One semantic event repeated at the supplied ticks, including equal ticks. */
        public Step(int duration, String slot, String event, int... ticks) {
            this(duration, slot, java.util.Collections.nCopies(ticks.length, event), ticks);
        }

        /** Events of different kinds are paired with their server ticks in the declared order. */
        public Step(int duration, String slot, java.util.List<String> names, int... ticks) {
            if (duration < 0 || slot == null || slot.length() > 128 || names.size() != ticks.length) {
                throw new IllegalArgumentException("Invalid reload step");
            }
            this.duration = duration;
            this.slot = slot;
            this.markers = java.util.Arrays.stream(ticks).boxed().toList();
            this.names = java.util.List.copyOf(names);
            int previous = 0;
            for (int tick : ticks) {
                if (tick < previous || tick > duration) throw new IllegalArgumentException("Marker outside step " + slot);
                previous = tick;
            }
        }

        public java.util.List<String> markerNames() { return names; }
        public int duration() { return duration; }
        public String slot() { return slot; }
        public java.util.List<Integer> markerTicks() { return markers; }
        public int markerCount() { return markers.size(); }
        public int markerTick(int index) { return markers.get(index); }
    }

    /** The scheduler owns timing. Implementations own their inventory results and next-step decisions. */
    interface Action {
        Step step();
        /** Called once at the server marker. False abandons the remaining markers in this step. */
        boolean commit(Context context, int marker);
        /** Selects the next step after the current one finishes. False completes this action. */
        boolean advance(Context context);
        /** Selects a recovery step at a marker or step boundary. COMPLETE_STEP allows normal advancement. */
        default Exit exit(ExitReason reason, int committedMarkers, boolean atStepEnd) { return Exit.IMMEDIATE; }
        /** Actual incoming supply for this action. Internal moves and returning an owned prop contribute zero. */
        default int transferred() { return 0; }
        /** Called once after an interruption. Previously committed transfers remain owned by their destination. */
        default void cancel(Context context) {}
    }
}
