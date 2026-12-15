package com.teammoeg.frostedheart.content.scenario;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.teammoeg.frostedheart.FHMain;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Session-only protection. Never write the entity or abilities invulnerability bits. */
@Mod.EventBusSubscriber(modid = FHMain.MODID)
public final class DialogFreeze {
    private record Lock(UUID token, Vec3 anchor, int expires) {}
    private static final ConcurrentHashMap<Player, Lock> locks = new ConcurrentHashMap<>();

    // Integrated client and server entities may share their numeric Entity ID.
    private static volatile Player local;

    private DialogFreeze() {}

    public static boolean active(Player player) {
        return player instanceof ServerPlayer ? locks.containsKey(player) : player == local;
    }

    public static UUID open(ServerPlayer player) {
        UUID token = UUID.randomUUID();
        lock(player, token);
        return token;
    }

    public static void lock(Player player, UUID token) {
        if (!(player instanceof ServerPlayer)) {
            local = player;
            player.setDeltaMovement(Vec3.ZERO);
            return;
        }
        player.stopRiding();
        player.stopUsingItem();
        player.setSprinting(false);
        player.setDeltaMovement(Vec3.ZERO);
        locks.compute(player, (p, old) -> new Lock(token, old == null ? p.position() : old.anchor, p.tickCount + 200));
    }

    public static void response(ServerPlayer player, UUID token, boolean open) {
        locks.computeIfPresent(player, (p, old) -> {
            if (!old.token.equals(token)) return old;
            return open ? new Lock(token, old.anchor, p.tickCount + 200) : null;
        });
    }

    public static void release(Player player) {
        if (player instanceof ServerPlayer) locks.remove(player);
        else if (local == player) local = null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        Player player = event.player;
        if (!(player instanceof ServerPlayer)) {
            if (local == player) player.setDeltaMovement(Vec3.ZERO);
            return;
        }
        Lock lock = locks.get(player);
        if (lock == null) return;
        if (player instanceof ServerPlayer && player.tickCount >= lock.expires) {
            release(player);
            return;
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        if (player instanceof ServerPlayer server && !player.position().equals(lock.anchor)) {
            server.connection.teleport(lock.anchor.x, lock.anchor.y, lock.anchor.z, player.getYRot(), player.getXRot());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void attack(LivingAttackEvent event) {
        if (event.getEntity() instanceof Player p && active(p)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void interact(PlayerInteractEvent event) {
        if (event.isCancelable() && active(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { release(event.getEntity()); }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) { release(event.getEntity()); }
    @SubscribeEvent public static void clone(PlayerEvent.Clone event) { release(event.getOriginal()); }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { release(event.getEntity()); }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { locks.clear(); }
}
