package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Server-thread owner of held sessions and the single virtual payment-to-hit path. The per-server
 * set contains only timer commits in progress: no player or inventory traversal on an idle tick.
 */
@Mod.EventBusSubscriber(modid = FHMain.MODID)
public final class GreyboxActions {
    static final int CYCLE_TICKS = 7;
    static final int REPLENISH_TICKS = 10;
    static final int CHARGE_TICKS = 8;

    public enum Phase { READY, NEEDS_CYCLE, CYCLING, CHARGING, REPLENISHING, UNBOUND }

    /** Fixed presentation lengths for transient phases; only the server completes an action. */
    public static int displayDuration(Phase phase) {
        return switch (phase) {
            case CYCLING -> CYCLE_TICKS;
            case CHARGING -> CHARGE_TICKS;
            case REPLENISHING -> REPLENISH_TICKS;
            default -> 0;
        };
    }

    @FunctionalInterface
    interface Sink {
        /** A null viewer means the actor and current tracking clients. */
        void emit(ServerPlayer actor, @Nullable ServerPlayer viewer, GreyboxDisplay message);
    }

    record Counts(long shots, long visitedBlocks, long entityCandidates, long timerVisits, long reloadSlots, long messages,
                  long snapshots) {}

    private static final Map<MinecraftServer, GreyboxActions> SERVERS = new IdentityHashMap<>();

    private static final class Session {
        final ServerPlayer player;
        final ServerLevel level;
        final int slot;
        final ItemStack stack;
        final GreyboxItem item;
        final long id;
        int sequence;
        Phase phase = Phase.READY;
        long deadline;
        long lastRefusal = Long.MIN_VALUE;

        Session(ServerPlayer player, ItemStack stack, GreyboxItem item, long id) {
            this.player = player;
            this.level = player.serverLevel();
            this.slot = player.getInventory().selected;
            this.stack = stack;
            this.item = item;
            this.id = id;
        }

        boolean stillHeld() {
            return eligible(player) && player.serverLevel() == level && player.getInventory().selected == slot
                    && player.getMainHandItem() == stack && !stack.isEmpty();
        }

        Phase displayPhase() {
            if (phase == Phase.READY && item.needsCycle(stack)) return Phase.NEEDS_CYCLE;
            return phase;
        }

        int remaining(long now) {
            return phase == Phase.READY ? 0 : (int) Math.max(0, deadline - now);
        }
    }

    private final Map<ServerPlayer, Session> sessions = new IdentityHashMap<>();
    private final Set<Session> timers = new HashSet<>();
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
        if (input.number() <= s.sequence) return;
        s.sequence = input.number();
        switch (input.op()) {
            case GreyboxInput.PRIMARY_DOWN -> primaryDown(s, now);
            case GreyboxInput.PRIMARY_UP -> primaryUp(s, now);
            case GreyboxInput.REPLENISH -> {
                if (s.phase == Phase.READY && s.item.profile == GreyboxItem.Profile.MANUAL
                        && s.item.units(s.stack) < s.item.capacity()) {
                    begin(s, Phase.REPLENISHING, now, REPLENISH_TICKS);
                }
            }
            case GreyboxInput.CANCEL -> invalidate(player);
            default -> { }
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
        emit(s, player, GreyboxDisplay.bound(player.getId(), s.id, input.token(), item.bindIdentity(stack),
                s.displayPhase(), s.remaining(now)));
    }

    private void primaryDown(Session s, long now) {
        if (s.phase != Phase.READY) return;
        if (s.item.profile == GreyboxItem.Profile.CHARGE) {
            if (s.item.units(s.stack) >= s.item.profile.cost) begin(s, Phase.CHARGING, now, CHARGE_TICKS);
            else refused(s, now);
        } else if (s.item.needsCycle(s.stack)) {
            begin(s, Phase.CYCLING, now, CYCLE_TICKS);
        } else if (!shoot(s, now)) {
            refused(s, now);
        }
    }

    private void primaryUp(Session s, long now) {
        if (s.phase != Phase.CHARGING) return;
        s.phase = Phase.READY;
        if (now >= s.deadline && shoot(s, now)) return;
        state(s, now);
    }

    private void begin(Session s, Phase phase, long now, int ticks) {
        s.phase = phase;
        s.deadline = now + ticks;
        if (phase == Phase.CYCLING || phase == Phase.REPLENISHING) timers.add(s);
        state(s, now);
    }

    private boolean shoot(Session s, long now) {
        // Persist the commit before invoking the Minecraft damage callbacks. A miss, an occluded
        // result or a Forge-triggered refusal does not refund a valid attempt.
        int units = s.item.units(s.stack);
        if (units < s.item.profile.cost) return false;
        s.item.writeUnits(s.stack, units - s.item.profile.cost);
        if (s.item.profile == GreyboxItem.Profile.MANUAL) s.item.writeCycle(s.stack, true);
        ++shots;
        GreyboxHit.Result hit = GreyboxHit.resolve(s.player);
        visitedBlocks += hit.blocksVisited();
        entityCandidates += hit.entityCandidates();
        // A mod damage event may move, replace or drop the item synchronously.
        if (!s.stillHeld()) observeHand(s.player);
        if (s.player.isRemoved() || s.player.serverLevel() != s.level) return true;
        Phase next = sessions.get(s.player) == s ? s.displayPhase() : Phase.UNBOUND;
        emit(s, null, GreyboxDisplay.shot(s.player.getId(), s.id, next, hit.outcome(), hit.end()));
        return true;
    }

    void tick(long now) {
        if (timers.isEmpty()) return;
        Iterator<Session> i = timers.iterator();
        while (i.hasNext()) {
            Session s = i.next();
            ++timerVisits;
            if (!s.stillHeld()) {
                i.remove();
                invalidate(s.player);
                continue;
            }
            if (now < s.deadline) continue;
            i.remove();
            boolean dry = false;
            if (s.phase == Phase.CYCLING) s.item.writeCycle(s.stack, false);
            else if (s.phase == Phase.REPLENISHING) dry = !replenish(s);
            s.phase = Phase.READY;
            if (dry) refused(s, now);
            else state(s, now);
        }
    }

    private boolean replenish(Session s) {
        // Only on the commit, only the main inventory, and only up to the small item's room.
        Inventory inventory = s.player.getInventory();
        int old = s.item.units(s.stack);
        int room = s.item.capacity() - old;
        int moved = 0;
        for (int slot = 0; moved < room && slot < inventory.items.size(); ++slot) {
            ++reloadSlots;
            ItemStack stack = inventory.items.get(slot);
            if (!stack.is(Items.IRON_NUGGET)) continue;
            int amount = Math.min(room - moved, stack.getCount());
            stack.shrink(amount);
            moved += amount;
        }
        if (moved > 0) {
            inventory.setChanged();
            s.item.writeUnits(s.stack, old + moved);
        }
        return moved > 0;
    }

    private void refused(Session s, long now) {
        if (s.lastRefusal == now) return;
        s.lastRefusal = now;
        emit(s, s.player, GreyboxDisplay.refused(s.player.getId(), s.id, s.displayPhase(), s.remaining(now)));
    }

    private void state(Session s, long now) {
        emit(s, null, GreyboxDisplay.state(s.player.getId(), s.id, s.displayPhase(), s.remaining(now)));
    }

    private void emit(Session s, @Nullable ServerPlayer viewer, GreyboxDisplay message) {
        ++messages;
        sink.emit(s.player, viewer, message);
    }

    void observeHand(ServerPlayer player) {
        Session s = sessions.get(player);
        if (s != null && !s.stillHeld()) invalidate(player);
    }

    private void invalidate(ServerPlayer player) {
        Session s = sessions.remove(player);
        if (s != null) {
            timers.remove(s);
            emit(s, null, GreyboxDisplay.state(player.getId(), s.id, Phase.UNBOUND, 0));
        }
    }

    void track(ServerPlayer actor, ServerPlayer viewer, long now) {
        Session s = sessions.get(actor);
        if (s != null && s.stillHeld() && s.phase != Phase.READY) {
            ++snapshots;
            emit(s, viewer, GreyboxDisplay.state(actor.getId(), s.id, s.displayPhase(), s.remaining(now)));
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
        if (!GreyboxFeature.ENABLED || event.phase != TickEvent.Phase.END) return;
        GreyboxActions a = SERVERS.get(event.getServer());
        if (a != null) a.tick(event.getServer().getTickCount());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        SERVERS.remove(event.getServer());
    }

    @SubscribeEvent
    public static void onTracking(PlayerEvent.StartTracking event) {
        if (GreyboxFeature.ENABLED && event.getTarget() instanceof ServerPlayer actor
                && event.getEntity() instanceof ServerPlayer viewer) {
            MinecraftServer server = actor.serverLevel().getServer();
            GreyboxActions a = SERVERS.get(server);
            if (a != null) a.track(actor, viewer, server.getTickCount());
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (GreyboxFeature.ENABLED && event.getEntity() instanceof ServerPlayer p) clear(p);
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (GreyboxFeature.ENABLED && event.getEntity() instanceof ServerPlayer p) clear(p);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (GreyboxFeature.ENABLED && event.getEntity() instanceof ServerPlayer p) clear(p);
    }

    @SubscribeEvent
    public static void onContainer(PlayerContainerEvent.Open event) {
        if (GreyboxFeature.ENABLED && event.getEntity() instanceof ServerPlayer p) clear(p);
    }
}
