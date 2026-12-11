package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.reference.FHSoundEvents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import java.util.UUID;
import java.util.ArrayDeque;
import java.util.HashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Server-thread owner of held sessions and the single virtual payment-to-hit path. The per-server
 * set contains only timer commits in progress: no player or inventory traversal on an idle tick.
 */
@Mod.EventBusSubscriber(modid = FHMain.MODID)
public final class GreyboxActions {
    static final int CYCLE_TICKS = 32;
    static final int REPLENISH_TICKS = 36;
    static final int CHARGE_TICKS = 8;

    public enum Phase { READY, NEEDS_CYCLE, CYCLING, CHARGING, REPLENISHING, UNBOUND, LOW_READY }

    @FunctionalInterface
    interface Sink {
        /** A null viewer means the actor and current tracking clients. */
        void emit(ServerPlayer actor, @Nullable ServerPlayer viewer, GreyboxDisplay message);
    }

    record Counts(long shots, long visitedBlocks, long entityCandidates, long timerVisits, long reloadSlots, long messages,
                  long snapshots) {}

    private static final Map<MinecraftServer, GreyboxActions> SERVERS = new IdentityHashMap<>();

    private final class Session implements WeaponTrigger.Context {
        final ServerPlayer player;
        final ServerLevel level;
        final int slot;
        final ItemStack stack;
        final GreyboxItem item;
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
        @Nullable ArrayDeque<GreyboxInput> deferredInputs;
        long stepStart;
        int reloadId, stepIndex, committedMarkers;
        @Nullable ReloadMechanism.Action pendingReload;
        long lastRefusal = Long.MIN_VALUE;

        Session(ServerPlayer player, ItemStack stack, GreyboxItem item, long id) {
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
        @Override public GreyboxItem item() { return item; }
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
            if (ticks > 0 && item.units(stack) >= item.profile.cost && GreyboxHit.canFire(player)) {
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

        WeaponTrigger trigger() { return model.trigger() == null ? item.trigger : model.trigger(); }

        boolean stillHeld() {
            return eligible(player) && player.serverLevel() == level && player.getInventory().selected == slot
                    && player.getMainHandItem() == stack && !stack.isEmpty();
        }

        Phase displayPhase() {
            if (phase == Phase.READY && item.needsCycle(stack)) return Phase.NEEDS_CYCLE;
            return phase;
        }

        GreyboxDisplay.ReloadView reloadView() {
            return pendingReload == null ? GreyboxDisplay.ReloadView.IDLE
                    : new GreyboxDisplay.ReloadView(reloadId, stepIndex, committedMarkers, pendingReload.step().slot(),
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

    GreyboxActions(Sink sink) {
        this.sink = sink;
    }

    static void receive(ServerPlayer player, GreyboxInput message) {
        MinecraftServer server = player.serverLevel().getServer();
        GreyboxActions actions = SERVERS.get(server);
        if (actions == null) {
            if (message.op() != GreyboxInput.BIND) return;
            actions = new GreyboxActions(GreyboxActions::send);
            SERVERS.put(server, actions);
        }
        actions.accept(player, message, server.getTickCount());
    }

    private static void send(ServerPlayer actor, @Nullable ServerPlayer viewer, GreyboxDisplay message) {
        if (viewer != null) FHNetwork.INSTANCE.sendPlayer(viewer, message);
        else FHNetwork.INSTANCE.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> actor), message);
    }

    private static boolean eligible(ServerPlayer player) {
        return player.isAlive() && !player.isRemoved() && !player.isSpectator() && !player.isUsingItem() && !player.isSleeping()
                && player.containerMenu == player.inventoryMenu;
    }

    void accept(ServerPlayer player, GreyboxInput input, long now) {
        if (input.op() == GreyboxInput.BIND) {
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
        if (s.controls != null) {
            HeldMechanism.Result result = s.controls.input(s, input.op());
            if (result != HeldMechanism.Result.PASS) {
                if (result == HeldMechanism.Result.CHANGED && s.stillHeld() && sessions.get(player) == s) state(s, now);
                return;
            }
        }
        switch (input.op()) {
            case GreyboxInput.PRIMARY_DOWN -> {
                if (s.phase == Phase.REPLENISHING && s.pendingReload != null) {
                    s.queuedPrimary = s.model.interruption() != ReloadMechanism.Interruption.REJECT;
                } else press(s);
            }
            case GreyboxInput.PRIMARY_UP -> {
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
            case GreyboxInput.REPLENISH -> {
                if (s.phase != Phase.READY || s.heldTrigger != null || (s.controls != null && s.controls.active())) return;
                s.model = WeaponDefinitions.forItem(s.item);
                if (!s.item.applyDefinition(s.stack, s.model)) {
                    refused(s, now);
                    return;
                }
                s.capacityAtStart = s.capacity();
                var rule = s.model.reload() == null ? s.item.reloadMechanism : s.model.reload();
                s.pendingReload = rule.start(s);
                if (s.pendingReload != null) {
                    s.reloadId = input.number();
                    s.stepIndex = 0;
                    s.phase = Phase.REPLENISHING;
                    startReloadStep(s, now, now);
                    if (s.pendingReload != null && s.pendingReload.step().duration() == 0) tickReload(s, now);
                } else refused(s, now);
            }
            case GreyboxInput.TOGGLE_LOW_READY -> {
                if (s.item.profile == GreyboxItem.Profile.MANUAL && (s.phase == Phase.READY || s.phase == Phase.LOW_READY)) {
                    s.phase = s.phase == Phase.READY ? Phase.LOW_READY : Phase.READY;
                    state(s, now);
                }
            }
            case GreyboxInput.CANCEL -> invalidate(player);
            default -> { }
        }
    }

    private void press(Session s) {
        if (!s.ready() || s.heldTrigger != null) return;
        s.model = WeaponDefinitions.forItem(s.item);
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
        var timing = s.model.cycleTiming();
        var step = s.item.units(s.stack) > 0 ? timing.feed() : timing.empty();
        if (step == null) {
            int duration = s.model.cycleTicks();
            begin(s, Phase.CYCLING, s.inputTick, duration > 0 ? duration : CYCLE_TICKS);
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

    private void bind(ServerPlayer player, GreyboxInput input, long now) {
        ItemStack stack = player.getMainHandItem();
        if (input.token() <= 0 || !eligible(player) || input.number() != player.getInventory().selected
                || !(stack.getItem() instanceof GreyboxItem item) || item.profileCode() != input.profile()) {
            return;
        }
        Session s = sessions.get(player);
        if (s == null || !s.stillHeld()) {
            if (s != null) invalidate(player);
            s = new Session(player, stack, item, ++nextSession);
            sessions.put(player, s);
        }
        var bound = GreyboxDisplay.bound(player.getId(), s.id, input.token(), s.stackId,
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
        if (s.item.units(s.stack) < s.item.profile.cost || !GreyboxHit.canFire(s.player) || !s.item.spend(s.stack)) return false;
        if (s.model.cycleFor(s.item) == WeaponDefinitions.Cycle.AUTOMATIC) s.item.closeAction(s.stack);
        ++shots;
        SoundEvent shotSound = s.model.useSound();
        if (shotSound == null) shotSound = FHSoundEvents.RIFLE_SHOT.get();
        play(s, shotSound, .95F);
        GreyboxHit.Result hit = GreyboxHit.resolve(s.player, s.model.range(), s.model.damage());
        visitedBlocks += hit.blocksVisited();
        entityCandidates += hit.entityCandidates();
        // A mod damage event may move, replace or drop the item synchronously.
        if (!s.stillHeld()) observeHand(s.player);
        if (s.player.isRemoved() || s.player.serverLevel() != s.level) return true;
        Phase next = sessions.get(s.player) == s ? s.displayPhase() : Phase.UNBOUND;
        emit(s, null, GreyboxDisplay.shot(s.player.getId(), s.id, s.stackId, next, hit.outcome(), hit.end()), now);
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
                playCycleSound(s);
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
                boolean interrupt = s.queuedPrimary && s.model.interruption() == ReloadMechanism.Interruption.AT_MARKER;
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
        press(s);
    }

    private void finishReload(Session s, long now, boolean failed) {
        var reload = s.pendingReload;
        timers.remove(s);
        boolean cycled = s.phase == Phase.CYCLING;
        s.pendingReload = null;
        s.queuedPrimary = false;
        s.phase = Phase.READY;
        if (cycled && !failed) playCycleSound(s);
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

    private static void playCycleSound(Session s) {
        var sound = s.model.cycleSound();
        play(s, sound == null ? FHSoundEvents.RIFLE_CYCLE.get() : sound, .42F);
    }

    private static void play(Session session, SoundEvent sound, float volume) {
        session.level.playSound(null, session.player.getX(), session.player.getY(), session.player.getZ(),
                sound, SoundSource.PLAYERS, volume, 1);
    }

    /** Stops as soon as this request's budget is covered. Called only on a reload input. */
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
        if (s.model.storeFor(s.item) != WeaponDefinitions.Store.FIXED) return 0;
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
        emit(s, s.player, GreyboxDisplay.refused(s.player.getId(), s.id, s.sequence, s.displayPhase(), s.remaining(now), s.actionDuration(), s.reloadView()), now);
    }

    private void state(Session s, long now) {
        emit(s, null, snapshot(s, now), now);
    }

    private GreyboxDisplay snapshot(Session s, long now) {
        return GreyboxDisplay.state(s.player.getId(), s.id, s.stackId, s.displayPhase(), s.remaining(now), s.actionDuration(), s.reloadView());
    }

    private void emit(Session s, @Nullable ServerPlayer viewer, GreyboxDisplay message, long now) {
        ++messages;
        var trigger = s.trigger();
        boolean active = message.phase() != Phase.UNBOUND.ordinal() && s.controls != null;
        sink.emit(s.player, viewer, message.envelope(++s.revision, s.controls != null || trigger.usesRelease(),
                active ? s.controls.snapshot(now) : null));
    }

    void observeHand(ServerPlayer player) {
        Session s = sessions.get(player);
        if (s != null && !s.stillHeld()) invalidate(player);
    }

    private void invalidate(ServerPlayer player) {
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
            emit(s, null, GreyboxDisplay.state(player.getId(), s.id, s.stackId, Phase.UNBOUND, 0, 0, GreyboxDisplay.ReloadView.IDLE), s.inputTick);
        }
    }

    void track(ServerPlayer actor, ServerPlayer viewer, long now) {
        Session s = sessions.get(actor);
        if (s != null && s.stillHeld()) {
            ++snapshots;
            emit(s, viewer, snapshot(s, now).tracking(), now);
        }
    }

    /** Current lease identity for bounded native lifecycle fixture and diagnostics; no mutation. */
    static long heldSessionId(ServerPlayer p) {
        GreyboxActions runtime = SERVERS.get(p.serverLevel().getServer());
        Session held = runtime == null ? null : runtime.sessions.get(p);
        return held == null ? 0 : held.id;
    }

    Counts counts() {
        return new Counts(shots, visitedBlocks, entityCandidates, timerVisits, reloadSlots, messages, snapshots);
    }

    /** Called after vanilla applies the selection or hand/inventory mutation, not from a client promise. */
    public static void onHeldMutation(ServerPlayer player) {
        GreyboxActions a = SERVERS.get(player.serverLevel().getServer());
        if (a != null) a.observeHand(player);
    }

    private static void clear(ServerPlayer player) {
        GreyboxActions a = SERVERS.get(player.serverLevel().getServer());
        if (a != null) a.invalidate(player);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        GreyboxActions a = SERVERS.get(event.getServer());
        if (a != null) a.tick(event.getServer().getTickCount());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        SERVERS.remove(event.getServer());
    }

    @SubscribeEvent
    public static void onTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer actor
                && event.getEntity() instanceof ServerPlayer viewer) {
            MinecraftServer server = actor.serverLevel().getServer();
            GreyboxActions a = SERVERS.get(server);
            if (a != null) a.track(actor, viewer, server.getTickCount());
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) clear(p);
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) clear(p);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) clear(p);
    }

    @SubscribeEvent
    public static void onContainer(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer p) clear(p);
    }
}
