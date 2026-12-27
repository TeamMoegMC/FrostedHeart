package com.teammoeg.frostedheart.content.handheld.firearms;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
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

import java.util.IdentityHashMap;
import java.util.Map;

/** Connects Forge lifecycle events and network traffic to one action scheduler per server. */
@Mod.EventBusSubscriber(modid = FHMain.MODID)
public final class WeaponServer {
    private static final Map<MinecraftServer, WeaponActions> SERVERS = new IdentityHashMap<>();

    private WeaponServer() {}

    static void receive(ServerPlayer player, WeaponInput message) {
        MinecraftServer server = player.serverLevel().getServer();
        WeaponActions actions = SERVERS.get(server);
        if (actions == null) {
            if (message.op() != WeaponInput.BIND) return;
            actions = new WeaponActions(WeaponServer::send);
            SERVERS.put(server, actions);
        }
        actions.accept(player, message, server.getTickCount());
    }

    private static void send(ServerPlayer actor, @Nullable ServerPlayer viewer, WeaponSnapshot message) {
        if (viewer != null) FHNetwork.INSTANCE.sendPlayer(viewer, message);
        else FHNetwork.INSTANCE.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> actor), message);
    }

    /** Current lease for lifecycle diagnostics without creating a session. */
    static long heldSessionId(ServerPlayer player) {
        var actions = SERVERS.get(player.serverLevel().getServer());
        return actions == null ? 0 : actions.heldSessionId(player);
    }

    /** Called after vanilla applies the selection or hand/inventory mutation, not from a client promise. */
    public static void onHeldMutation(ServerPlayer player) {
        WeaponActions a = SERVERS.get(player.serverLevel().getServer());
        if (a != null) a.observeHand(player);
    }

    private static void clear(ServerPlayer player) {
        WeaponActions a = SERVERS.get(player.serverLevel().getServer());
        if (a != null) a.invalidate(player);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        WeaponActions a = SERVERS.get(event.getServer());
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
            WeaponActions a = SERVERS.get(server);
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
