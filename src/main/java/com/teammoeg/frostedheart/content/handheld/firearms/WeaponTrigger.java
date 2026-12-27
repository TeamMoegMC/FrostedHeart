package com.teammoeg.frostedheart.content.handheld.firearms;

/** Server-side primary gesture selected at item construction. Rules are shared; per-item state belongs to the stack. */
@FunctionalInterface
public interface WeaponTrigger {
    void press(Context context);

    /** A rule which needs per-press state can return a fresh activation for this gesture. */
    default WeaponTrigger activate(Context context) { return this; }

    /** A fixed-length action may own its scheduled updates beyond the release edge. */
    default boolean finishAfterRelease() { return false; }

    /** Called after an edge or scheduled step to release a completed activation. */
    default boolean finished() { return false; }

    /** Opt in to release input for this gesture. Focus or equipment loss cancels the held session. */
    default boolean usesRelease() { return false; }

    default void release(Context context) {}

    /** Runs only when the held rule requested a wake-up. Schedule again to continue. */
    default void advance(Context context) {}

    /** Release temporary ownership on equipment loss. A canceled gesture never executes its release effect. */
    default void cancel(Context context) {}

    /** Scoped operations on the actual held item. Implementations may also store their own namespaced item data. */
    interface Context extends ReloadMechanism.Context {
        long tick();
        boolean ready();
        boolean charging();
        boolean chargeComplete();
        void beginCharge(int ticks);
        void endCharge();
        boolean use();
        /** Wake this held input after the given number of server ticks. */
        void wakeAfter(int ticks);
    }

    /** One press requests one use. The equipment session owns any pending manual cycle. */
    WeaponTrigger SEMI = Context::use;

    /** Example of a held input with a server-owned repeat interval. */
    WeaponTrigger REPEATING = new WeaponTrigger() {
        @Override public boolean usesRelease() { return true; }
        @Override public void press(Context context) { advance(context); }
        @Override public void advance(Context context) {
            if (context.ready() && context.item().units(context.stack()) > 0) {
                if (context.use() && context.item().units(context.stack()) > 0) context.wakeAfter(context.model().input().repeatTicks());
            }
        }
    };

    /** A fixed-size sequence with a private counter for each accepted press. */
    WeaponTrigger BURST = new WeaponTrigger() {
        @Override public boolean usesRelease() { return true; }
        @Override public void press(Context context) { throw new IllegalStateException("Activate burst before pressing"); }
        @Override public WeaponTrigger activate(Context context) {
            return new WeaponTrigger() {
                private int remaining = context.model().input().burstCount();
                @Override public boolean usesRelease() { return true; }
                @Override public boolean finishAfterRelease() { return context.model().input().finishBurst(); }
                @Override public boolean finished() { return remaining == 0; }
                @Override public void press(Context c) { advance(c); }
                @Override public void advance(Context c) {
                    if (!c.ready() || !c.use()) { remaining = 0; return; }
                    if (--remaining > 0) c.wakeAfter(c.model().input().repeatTicks());
                }
            };
        }
    };

    /** A release at or beyond the captured deadline consumes supply once. */
    WeaponTrigger CHARGED = new WeaponTrigger() {
        @Override public boolean usesRelease() { return true; }
        @Override public void press(Context context) {
            if (context.ready()) context.beginCharge(WeaponActions.CHARGE_TICKS);
        }
        @Override public void release(Context context) {
            if (!context.charging()) return;
            boolean complete = context.chargeComplete();
            context.endCharge();
            if (complete) context.use();
        }
    };
}
