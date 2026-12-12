package com.teammoeg.frostedheart.content.handheld.firearms;

import com.teammoeg.frostedheart.FHMain;
import java.util.UUID;
import java.util.ArrayDeque;
import java.util.HashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Server-thread owner of held sessions and the single virtual payment-to-hit path. The per-server
 * set contains only timer commits in progress: no player or inventory traversal on an idle tick.
 */
public final class WeaponActions {
    static final int CYCLE_TICKS = 32;
    static final int REPLENISH_TICKS = 36;
    static final int CHARGE_TICKS = 8;

    public enum Phase { READY, NEEDS_CYCLE, CYCLING, CHARGING, REPLENISHING, UNBOUND, LOW_READY }

    @FunctionalInterface
    interface Sink {
        /** A null viewer means the actor and current tracking clients. */
        void emit(ServerPlayer actor, @Nullable ServerPlayer viewer, WeaponSnapshot message);
    }

    record Counts(long shots, long visitedBlocks, long entityCandidates, long timerVisits, long reloadSlots, long messages,
                  long snapshots) {}

    private final class Session implements WeaponTrigger.Context {
        final ServerPlayer player;
        final ServerLevel level;
        final int slot;
        final ItemStack stack;
        final WeaponItem item;
        final long id;
        final UUID stackId;
        final @Nullable HeldMechanism controls;
        int sequence, revision;
        Phase phase = Phase.READY;
        long inputTick;
        long deadline;
        int duration;
        int capacityAtStart;
        WeaponDefinitions.Model model;
        @Nullable WeaponTrigger heldTrigger;
        long triggerWake = -1;
        boolean queuedPrimary;
        boolean committing;
        @Nullable ArrayDeque<WeaponInput> deferredInputs;
        long stepStart;
        int reloadId, stepIndex, committedMarkers;
        @Nullable ReloadMechanism.Action pendingReload;
        long lastRefusal = Long.MIN_VALUE;

        Session(ServerPlayer player, ItemStack stack, WeaponItem item, long id) {
            this.player = player;
            this.level = player.serverLevel();
            this.slot = player.getInventory().selected;
            this.stack = stack;
            this.item = item;
            this.id = id;
            this.model = WeaponDefinitions.forItem(item);
            UUID candidate = item.bindIdentity(stack, model);
            this.stackId = owners.containsKey(candidate) ? item.renewIdentity(stack) : candidate;
            owners.put(stackId, this);
            this.controls = item.createHeldMechanism();
        }

        @Override public ServerPlayer player() { return player; }
        @Override public ItemStack stack() { return stack; }
        @Override public WeaponItem item() { return item; }
        @Override public int available(ItemSelection type, int limit) { return availableSupply(player.getInventory(), type, limit); }
        @Override public int feed(ItemSelection type, int limit) { return replenish(this, type, limit); }

        @Override public WeaponDefinitions.Model model() { return model; }
        @Override public int capacity() { return pendingReload == null ? WeaponTrigger.Context.super.capacity() : capacityAtStart; }
        @Override public long tick() { return inputTick; }
        @Override public boolean ready() { return phase == Phase.READY; }
        @Override public boolean charging() { return phase == Phase.CHARGING; }
        @Override public boolean chargeComplete() { return charging() && inputTick >= deadline; }
        @Override public void wakeAfter(int ticks) {
            if (heldTrigger != null && sessions.get(player) == this) {
                triggerWake = inputTick + Math.max(1, ticks);
                timers.add(this);
            }
        }
        @Override public void beginCharge(int ticks) {
            if (!ready()) return;
            if (ticks > 0 && item.units(stack) >= item.registration.cost() && WeaponHit.canFire(player)) {
                begin(this, Phase.CHARGING, inputTick, ticks);
            } else refused(this, inputTick);
        }
        @Override public void endCharge() {
            if (charging()) {
                phase = Phase.READY;
                state(this, inputTick);
            }
        }
        @Override public boolean use() {
            if (!ready()) return false;
            if (shoot(this, inputTick)) return true;
            refused(this, inputTick);
            return false;
        }

        WeaponTrigger trigger() { return model.input().rule(); }

        boolean stillHeld() {
            return eligible(player) && player.serverLevel() == level && player.getInventory().selected == slot
                    && player.getMainHandItem() == stack && !stack.isEmpty();
        }

        Phase displayPhase() {
            if (phase == Phase.READY && item.needsCycle(stack)) return Phase.NEEDS_CYCLE;
            return phase;
        }

        WeaponSnapshot.ReloadView reloadView() {
            return pendingReload == null ? WeaponSnapshot.ReloadView.IDLE
                    : new WeaponSnapshot.ReloadView(reloadId, stepIndex, committedMarkers, pendingReload.step().slot(),
                            pendingReload.step().markerTicks(), pendingReload.step().markerNames(), pendingReload.transferred());
        }

        int actionDuration() {
            return switch (phase) {
                case CYCLING, CHARGING, REPLENISHING -> duration;
                default -> 0;
            };
        }

        int remaining(long now) {
            return actionDuration() == 0 ? 0 : (int) Math.max(0, deadline - now);
        }
    }

    private final Map<ServerPlayer, Session> sessions = new IdentityHashMap<>();
    private final Map<UUID, Session> owners = new HashMap<>();
    private final Set<Session> timers = new LinkedHashSet<>();
    // Callbacks may invalidate this or another session. Reuse a stable pass buffer on active ticks.
    private Session[] scheduled = new Session[4];
    private final Sink sink;
    private long nextSession;
    private long shots;
    private long visitedBlocks;
    private long entityCandidates;
    private long timerVisits;
    private long reloadSlots;
    private long messages;
    private long snapshots;

    WeaponActions(Sink sink) {
        this.sink = sink;
    }

    private static boolean eligible(ServerPlayer player) {
        return player.isAlive() && !player.isRemoved() && !player.isSpectator() && !player.isUsingItem() && !player.isSleeping()
                && player.containerMenu == player.inventoryMenu;
    }

    void accept(ServerPlayer player, WeaponInput input, long now) {
        if (input.op() == WeaponInput.BIND) {
            bind(player, input, now);
            return;
        }
        Session s = sessions.get(player);
        if (s == null || s.id != input.token()) return;
        if (!s.stillHeld()) {
            invalidate(player);
            return;
        }
        if (s.committing) {
            if (s.deferredInputs == null) s.deferredInputs = new ArrayDeque<>();
            s.deferredInputs.addLast(input);
            return;
        }
        if (input.number() <= s.sequence) return;
        s.sequence = input.number();
        s.inputTick = now;
        // The equipment lease always owns cancellation, including custom controls.
        if (input.op() == WeaponInput.CANCEL) {
            invalidate(player);
            return;
        }
        if (s.controls != null) {
            HeldMechanism.Result result = s.controls.input(s, input.op());
            if (result != HeldMechanism.Result.PASS) {
                if (result == HeldMechanism.Result.CHANGED && s.stillHeld() && sessions.get(player) == s) state(s, now);
                return;
            }
        }
        switch (input.op()) {
            case WeaponInput.PRIMARY_DOWN -> {
                if (s.phase == Phase.REPLENISHING && s.pendingReload != null) {
                    s.queuedPrimary = s.model.reload().interruption() != ReloadMechanism.Interruption.REJECT;
                } else press(s, WeaponDefinitions.forItem(s.item));
            }
            case WeaponInput.PRIMARY_UP -> {
                if (s.pendingReload != null && s.trigger().usesRelease()) s.queuedPrimary = false;
                if (s.heldTrigger != null) {
                    var trigger = s.heldTrigger;
                    if (trigger.finishAfterRelease()) { trigger.release(s); return; }
                    s.heldTrigger = null;
                    s.triggerWake = -1;
                    if (s.pendingReload == null && s.phase != Phase.CYCLING) timers.remove(s);
                    trigger.release(s);
                }
            }
            case WeaponInput.REPLENISH -> {
                if (s.phase != Phase.READY || s.heldTrigger != null || (s.controls != null && s.controls.active())) return;
                s.model = WeaponDefinitions.forItem(s.item);
                if (!s.item.applyDefinition(s.stack, s.model)) {
                    refused(s, now);
                    return;
                }
                s.capacityAtStart = s.capacity();
                var rule = s.model.reload().rule();
                s.pendingReload = rule.start(s);
                if (s.pendingReload != null) {
                    s.reloadId = input.number();
                    s.stepIndex = 0;
                    s.phase = Phase.REPLENISHING;
                    startReloadStep(s, now, now);
                    if (s.pendingReload != null && s.pendingReload.step().duration() == 0) tickReload(s, now);
                } else refused(s, now);
            }
            case WeaponInput.TOGGLE_LOW_READY -> {
                if (s.item.supportsLowReady() && (s.phase == Phase.READY || s.phase == Phase.LOW_READY)) {
                    s.phase = s.phase == Phase.READY ? Phase.LOW_READY : Phase.READY;
                    state(s, now);
                }
            }
            default -> { }
        }
    }

    /** Deferred input belongs to the same rules that decided whether to queue its release. */
    private void press(Session s, WeaponDefinitions.Model model) {
        if (!s.ready() || s.heldTrigger != null) return;
        s.model = model;
        s.item.applyDefinition(s.stack, s.model);
        if (s.item.needsCycle(s.stack)) {
            beginManualCycle(s);
            return;
        }
        var trigger = s.trigger().activate(s);
        if (trigger.usesRelease()) s.heldTrigger = trigger;
        trigger.press(s);
        if (trigger.finished()) s.heldTrigger = null;
    }

    private void beginManualCycle(Session s) {
        var timing = s.model.storage().timing();
        var step = s.item.units(s.stack) > 0 ? timing.feed() : timing.empty();
        if (step == null) {
            begin(s, Phase.CYCLING, s.inputTick, s.model.storage().cycleTicks());
            return;
        }
        s.pendingReload = new ManualCycle(step);
        s.reloadId = s.sequence;
        s.stepIndex = 0;
        s.phase = Phase.CYCLING;
        startReloadStep(s, s.inputTick, s.inputTick);
    }

    /** Use the existing action clock and commit cursor for authored manual chambering. */
    private record ManualCycle(ReloadMechanism.Step step) implements ReloadMechanism.Action {
        @Override public boolean commit(ReloadMechanism.Context context, int marker) {
            context.item().closeAction(context.stack());
            return true;
        }

        @Override public boolean advance(ReloadMechanism.Context context) {
            if (step.markerCount() == 0) context.item().closeAction(context.stack());
            return false;
        }
    }

    private void bind(ServerPlayer player, WeaponInput input, long now) {
        ItemStack stack = player.getMainHandItem();
        if (input.token() <= 0 || !eligible(player) || input.number() != player.getInventory().selected
                || !(stack.getItem() instanceof WeaponItem item) || net.minecraft.world.item.Item.getId(item) != input.itemId()) {
            return;
        }
        Session s = sessions.get(player);
        if (s == null || !s.stillHeld()) {
            if (s != null) invalidate(player);
            s = new Session(player, stack, item, ++nextSession);
            sessions.put(player, s);
        }
        var bound = WeaponSnapshot.bound(player.getId(), s.id, input.token(), s.stackId,
                s.displayPhase(), s.remaining(now), s.actionDuration(), s.reloadView());
        emit(s, player, bound, now);
    }

    /** Starts a new occurrence on the scheduled boundary and sends its remaining time. */
    private void startReloadStep(Session s, long start, long now) {
        int duration = s.pendingReload.step().duration();
        s.stepIndex++;
        s.committedMarkers = 0;
        s.stepStart = start;
        s.duration = duration;
        s.deadline = start + duration;
        timers.add(s);
        if (duration > 0 || s.pendingReload.step().markerCount() > 0) state(s, now);
    }

    private void begin(Session s, Phase phase, long now, int ticks) {
        s.phase = phase;
        s.deadline = now + ticks;
        s.duration = ticks;
        if (phase == Phase.CYCLING || phase == Phase.REPLENISHING) timers.add(s);
        state(s, now);
    }

    private boolean shoot(Session s, long now) {
        // Persist the commit before invoking the Minecraft damage callbacks. A miss, an occluded
        // result or a Forge-triggered refusal does not refund a valid attempt.
        if (s.item.units(s.stack) < s.item.registration.cost() || !WeaponHit.canFire(s.player)
                || !s.item.spend(s.stack)) return false;
        if (s.model.storage().cycle() == WeaponDefinitions.Cycle.AUTOMATIC) s.item.closeAction(s.stack);
        ++shots;
        var feedback = s.model.feedback();
        WeaponHit.Result hit = WeaponHit.resolve(s.player, feedback.range(), feedback.damage());
        visitedBlocks += hit.blocksVisited();
        entityCandidates += hit.entityCandidates();
        // A mod damage event may move, replace or drop the item synchronously.
        if (!s.stillHeld()) observeHand(s.player);
        if (s.player.isRemoved() || s.player.serverLevel() != s.level) return true;
        Phase next = sessions.get(s.player) == s ? s.displayPhase() : Phase.UNBOUND;
        emit(s, null, WeaponSnapshot.shot(s.player.getId(), s.id, s.stackId, next, hit.outcome(), hit.end()), now);
        return true;
    }

    void tick(long now) {
        if (timers.isEmpty()) return;
        int count = timers.size();
        scheduled = timers.toArray(scheduled);
        for (int index = 0; index < count; ++index) {
            Session s = scheduled[index];
            scheduled[index] = null;
            if (!timers.contains(s) || s.committing) continue;
            ++timerVisits;
            if (!s.stillHeld()) {
                invalidate(s.player);
                continue;
            }
            if (s.pendingReload != null) {
                tickReload(s, now);
            } else if (s.phase == Phase.CYCLING && now >= s.deadline) {
                timers.remove(s);
                s.item.closeAction(s.stack);
                s.phase = Phase.READY;
                state(s, now);
            }
            if (s.triggerWake >= 0 && now >= s.triggerWake && sessions.get(s.player) == s) {
                s.triggerWake = -1;
                s.inputTick = now;
                var trigger = s.heldTrigger;
                if (trigger != null) {
                    trigger.advance(s);
                    if (trigger.finished()) s.heldTrigger = null;
                }
                if (s.triggerWake < 0 && s.pendingReload == null && s.phase != Phase.CYCLING) timers.remove(s);
            }
        }
    }

    /** Crossed markers commit in order. Bound immediate transitions while catching up across step deadlines. */
    private void tickReload(Session s, long now) {
        var reload = s.pendingReload;
        int immediateSteps = 0;
        steps: while (reload != null) {
            var step = reload.step();
            if (step.duration() == 0 && ++immediateSteps > 128) {
                FHMain.LOGGER.warn("Instant reload cycle on {} in slot {}", s.item, step.slot());
                finishReload(s, now, true);
                return;
            }
            if (step.duration() > 0) immediateSteps = 0;
            int publishedMarkers = s.committedMarkers;
            while (s.committedMarkers < step.markerCount()
                    && now - s.stepStart >= step.markerTick(s.committedMarkers)) {
                int marker = s.committedMarkers;
                int markerTick = step.markerTick(marker);
                boolean accepted;
                s.committing = true;
                try { accepted = reload.commit(s, marker); }
                finally { s.committing = false; }
                if (accepted) ++s.committedMarkers;
                while (s.deferredInputs != null && !s.deferredInputs.isEmpty()) accept(s.player, s.deferredInputs.removeFirst(), now);
                if (!stillCurrent(s, reload)) return;
                boolean interrupt = s.queuedPrimary && s.model.reload().interruption() == ReloadMechanism.Interruption.AT_MARKER;
                if (!accepted || interrupt) {
                    if (s.committedMarkers > publishedMarkers) state(s, now);
                    publishedMarkers = s.committedMarkers;
                    var reason = accepted ? ReloadMechanism.ExitReason.PRIMARY : ReloadMechanism.ExitReason.COMMIT_FAILED;
                    var exit = reload.exit(reason, s.committedMarkers, markerTick == step.duration());
                    if (exit == ReloadMechanism.Exit.RECOVER) {
                        startReloadStep(s, s.stepStart + markerTick, now);
                        continue steps;
                    }
                    if (!accepted) { finishReload(s, now, true); return; }
                    if (exit == ReloadMechanism.Exit.IMMEDIATE) { resumePrimary(s, now); return; }
                }
            }
            if (s.committedMarkers > publishedMarkers) state(s, now);
            if (now < s.deadline) return;
            if (s.queuedPrimary) {
                var exit = reload.exit(ReloadMechanism.ExitReason.PRIMARY, s.committedMarkers, true);
                if (exit == ReloadMechanism.Exit.RECOVER) {
                    startReloadStep(s, s.deadline, now);
                    continue;
                }
                if (exit == ReloadMechanism.Exit.IMMEDIATE) { resumePrimary(s, now); return; }
            }
            boolean next = reload.advance(s);
            if (!stillCurrent(s, reload)) return;
            if (!next) {
                boolean primary = s.queuedPrimary;
                finishReload(s, now, false);
                if (primary) pressAfterReload(s, now);
                return;
            }
            startReloadStep(s, s.deadline, now);
        }
    }

    private void resumePrimary(Session s, long now) {
        s.queuedPrimary = false;
        var reload = s.pendingReload;
        reload.cancel(s);
        if (!stillCurrent(s, reload)) return;
        finishReload(s, now, false);
        pressAfterReload(s, now);
    }

    private void pressAfterReload(Session s, long now) {
        if (sessions.get(s.player) != s || !s.stillHeld()) return;
        s.inputTick = now;
        press(s, s.model);
    }

    private void finishReload(Session s, long now, boolean failed) {
        var reload = s.pendingReload;
        timers.remove(s);
        s.pendingReload = null;
        s.queuedPrimary = false;
        s.phase = Phase.READY;
        if (failed) reload.cancel(s);
        if (sessions.get(s.player) != s) return;
        state(s, now);
        if (failed) refused(s, now);
    }

    private boolean stillCurrent(Session session, ReloadMechanism.Action action) {
        if (sessions.get(session.player) != session || session.pendingReload != action) return false;
        if (session.stillHeld()) return true;
        invalidate(session.player);
        return false;
    }

    /** Stops as soon as this request's budget is covered. Only queried at transfer boundaries. */
    private int availableSupply(Inventory inventory, ItemSelection supplyItem, int room) {
        int count = 0;
        for (int slot = 0; slot < inventory.items.size() && count < room; ++slot) {
            ++reloadSlots;
            ItemStack stack = inventory.items.get(slot);
            if (supplyItem.accepts(stack.getItem())) count += Math.min(room - count, stack.getCount());
        }
        return count;
    }

    private int replenish(Session s, ItemSelection supplyItem, int room) {
        Inventory inventory = s.player.getInventory();
        if (s.model.storage().store() != WeaponDefinitions.Store.FIXED) return 0;
        int moved = 0;
        room = Math.min(room, s.capacityAtStart - s.item.units(s.stack));
        for (int slot = 0; moved < room && slot < inventory.items.size(); ++slot) {
            ++reloadSlots;
            ItemStack stack = inventory.items.get(slot);
            if (!supplyItem.accepts(stack.getItem())) continue;
            int amount = Math.min(room - moved, stack.getCount());
            s.item.addToStore(s.stack, stack.getItem(), amount);
            stack.shrink(amount);
            moved += amount;
        }
        if (moved > 0) {
            inventory.setChanged();
        }
        return moved;
    }

    private void refused(Session s, long now) {
        if (s.lastRefusal == now) return;
        s.lastRefusal = now;
        emit(s, s.player, WeaponSnapshot.refused(s.player.getId(), s.id, s.sequence, s.displayPhase(), s.remaining(now), s.actionDuration(), s.reloadView()), now);
    }

    private void state(Session s, long now) {
        emit(s, null, snapshot(s, now), now);
    }

    private WeaponSnapshot snapshot(Session s, long now) {
        return WeaponSnapshot.state(s.player.getId(), s.id, s.stackId, s.displayPhase(), s.remaining(now), s.actionDuration(), s.reloadView());
    }

    private void emit(Session s, @Nullable ServerPlayer viewer, WeaponSnapshot message, long now) {
        ++messages;
        boolean active = message.phase() != Phase.UNBOUND.ordinal() && s.controls != null;
        sink.emit(s.player, viewer, message.envelope(++s.revision,
                active ? s.controls.snapshot(now) : null));
    }

    void observeHand(ServerPlayer player) {
        Session s = sessions.get(player);
        if (s != null && !s.stillHeld()) invalidate(player);
    }

    void invalidate(ServerPlayer player) {
        Session s = sessions.remove(player);
        if (s != null) {
            owners.remove(s.stackId, s);
            if (s.controls != null) s.controls.cancel(s);
            timers.remove(s);
            if (s.heldTrigger != null) {
                var trigger = s.heldTrigger;
                s.heldTrigger = null;
                trigger.cancel(s);
            }
            if (s.pendingReload != null) {
                var reload = s.pendingReload;
                s.pendingReload = null;
                reload.cancel(s);
            }
            emit(s, null, WeaponSnapshot.state(player.getId(), s.id, s.stackId, Phase.UNBOUND, 0, 0, WeaponSnapshot.ReloadView.IDLE), s.inputTick);
        }
    }

    void track(ServerPlayer actor, ServerPlayer viewer, long now) {
        Session s = sessions.get(actor);
        if (s != null && s.stillHeld()) {
            ++snapshots;
            emit(s, viewer, snapshot(s, now).tracking(), now);
        }
    }

    long heldSessionId(ServerPlayer player) {
        Session held = sessions.get(player);
        return held == null ? 0 : held.id;
    }

    Counts counts() {
        return new Counts(shots, visitedBlocks, entityCandidates, timerVisits, reloadSlots, messages, snapshots);
    }
}
