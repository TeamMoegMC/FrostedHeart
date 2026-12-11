package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxActions.Phase;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxMotion.Playback;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxItem;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Version history follows the observer's actor. The item index points only to the current holder. */
final class TrackedWeapons {
    private static final class Holder {
        final Playback motion = new Playback();
        @Nullable UUID item;
        long lease;
        boolean ended;
    }

    private final Int2ObjectOpenHashMap<Holder> byActor = new Int2ObjectOpenHashMap<>();
    private final Map<UUID, Holder> byItem = new HashMap<>();

    @Nullable Playback get(UUID item) {
        var holder = byItem.get(item);
        return holder == null ? null : holder.motion;
    }

    /** A hand change and its playback snapshot may arrive in either order. */
    @Nullable Playback getHeld(int actor, ItemStack stack) {
        var holder = byActor.get(actor);
        return holder != null && holder.motion.isBound() && holder.item != null && GreyboxItem.hasIdentity(stack, holder.item)
                ? holder.motion : null;
    }

    @Nullable Playback accept(int actor, UUID item, long session, int revision, Phase phase, int tick) {
        var holder = byActor.computeIfAbsent(actor, ignored -> new Holder());
        if ((holder.ended && session == holder.lease) || !holder.motion.acceptRevision(session, revision)) return null;
        if (holder.lease != session || phase == Phase.UNBOUND) detach(holder, tick);
        holder.lease = session;
        if (phase == Phase.UNBOUND) return null;
        var prior = byItem.get(item);
        if (prior != null && prior != holder) {
            if (prior.lease >= session) return null;
            detach(prior, tick);
        }
        holder.ended = false;
        holder.item = item;
        byItem.put(item, holder);
        return holder.motion;
    }

    private void detach(Holder holder, int tick) {
        if (holder.item != null) byItem.remove(holder.item, holder);
        holder.item = null;
        holder.ended = true;
        holder.motion.update(holder.lease, Phase.UNBOUND, 0, 0, tick);
    }

    void leave(int actor, int tick) {
        var holder = byActor.remove(actor);
        if (holder != null) detach(holder, tick);
    }

    void clear() {
        byActor.values().forEach(holder -> detach(holder, 0));
        byActor.clear();
    }
}
