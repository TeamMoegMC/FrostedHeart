package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import com.google.gson.JsonObject;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Owns removable-magazine transfers. Every step commits the event named in its animation contract. */
final class MagazineExchange implements ReloadMechanism.Action {
    private static final String REMOVED = "magazineRemoved", INSERTED = "magazineInserted",
            EXCHANGED = "magazineExchanged", CHAMBERED = "chambered";

    /** One route can supply a common clip or separate clips for the starting chamber state. */
    private enum Route {
        STOW("stow", REMOVED), INSERT("insert", INSERTED), SWAP("swap", EXCHANGED),
        DROP("drop", REMOVED, INSERTED), RETAIN("retain", REMOVED, INSERTED);

        final String name;
        final List<String> events;

        Route(String name, String... events) {
            this.name = name;
            this.events = List.of(events);
        }

        boolean removes() { return this == STOW || this == RETAIN || this == DROP; }
    }

    record Timing(Map<String, ReloadMechanism.Step> steps) {
        static Timing read(JsonObject json) {
            if (json == null) return new Timing(Map.of());
            Map<String, ReloadMechanism.Step> steps = new HashMap<>();
            for (var route : Route.values()) {
                readStep(json, steps, route, route.name);
                readStep(json, steps, route, route.name + ".empty");
                readStep(json, steps, route, route.name + ".loaded");
            }
            return new Timing(Map.copyOf(steps));
        }

        private static void readStep(JsonObject table, Map<String, ReloadMechanism.Step> steps, Route route, String key) {
            if (!table.has(key)) return;
            JsonObject json = table.getAsJsonObject(key);
            var events = new ArrayList<>(route.events);
            if (route != Route.STOW && json.has(CHAMBERED)) events.add(CHAMBERED);
            int[] ticks = new int[events.size()];
            for (int i = 0; i < ticks.length; i++) ticks[i] = GsonHelper.getAsInt(json, events.get(i));
            steps.put(key, new ReloadMechanism.Step(GsonHelper.getAsInt(json, "ticks"), "reload.magazine." + key, events, ticks));
        }

        @Nullable ReloadMechanism.Step select(Route route, boolean loaded) {
            var variant = steps.get(route.name + (loaded ? ".loaded" : ".empty"));
            return variant == null ? steps.get(route.name) : variant;
        }
    }

    private final Timing timing;
    private final ItemStack selected;
    private final int slot;
    private final boolean loaded;
    private Route route;
    private ReloadMechanism.Step step;
    private boolean stowBlocked;

    private MagazineExchange(Timing timing, ItemStack selected, int slot, boolean loaded, Route route, ReloadMechanism.Step step) {
        this.timing = timing;
        this.selected = selected;
        this.slot = slot;
        this.loaded = loaded;
        this.route = route;
        this.step = step;
    }

    /** Prefer the fullest compatible magazine. Equal amounts retain main-inventory order. */
    static @Nullable MagazineExchange start(ReloadMechanism.Context context) {
        if (context.model().storeFor(context.item()) != WeaponDefinitions.Store.DETACHABLE) return null;
        var inventory = context.player().getInventory();
        int slot = -1, best = 0;
        for (int i = 0; i < inventory.items.size(); ++i) {
            ItemStack stack = inventory.items.get(i);
            if (!(stack.getItem() instanceof MagazineItem) || stack.getCount() != 1 || stack.getTag() == null
                    || !context.model().magazines().accepts(stack.getItem())) continue;
            int rounds = MagazineItem.rounds(stack.getTag());
            if (rounds > best) { best = rounds; slot = i; }
        }
        if (slot < 0) return null;
        var timing = context.model().magazineTiming();
        boolean loaded = context.item().chambered(context.stack());
        Route route = Route.INSERT;
        if (MagazineStore.hasMagazine(context.stack())) {
            if (context.player().isShiftKeyDown() && timing.select(Route.DROP, loaded) != null) route = Route.DROP;
            else if (inventory.getFreeSlot() < 0) route = Route.SWAP;
            else if (timing.select(Route.RETAIN, loaded) != null) route = Route.RETAIN;
            else if (timing.select(Route.INSERT, loaded) != null && timing.select(Route.STOW, loaded) != null) route = Route.STOW;
            else route = Route.SWAP;
        }
        var step = timing.select(route, loaded);
        return step == null ? null : new MagazineExchange(timing, inventory.items.get(slot), slot, loaded, route, step);
    }

    @Override public ReloadMechanism.Step step() { return step; }

    @Override public boolean commit(ReloadMechanism.Context context, int marker) {
        String event = step.markerNames().get(marker);
        ItemStack gun = context.stack();
        if (event.equals(CHAMBERED)) {
            context.item().closeAction(gun);
            return context.item().chambered(gun);
        }
        Inventory inventory = context.player().getInventory();
        if (inventory.items.get(slot) != selected || selected.isEmpty() || selected.getTag() == null
                || MagazineItem.rounds(selected.getTag()) == 0) return false;
        boolean hasMagazine = MagazineStore.hasMagazine(gun);
        if (event.equals(INSERTED)) {
            if (hasMagazine) return false;
            MagazineStore.install(gun, selected);
            inventory.setItem(slot, ItemStack.EMPTY);
        } else {
            if (!hasMagazine) return false;
            ItemStack old = MagazineStore.magazineCopy(gun);
            if (event.equals(EXCHANGED)) {
                MagazineStore.install(gun, selected);
                inventory.setItem(slot, old);
            } else if (route.removes()) {
                if (route == Route.DROP) {
                    var player = context.player();
                    var dropped = new ItemEntity(player.serverLevel(), player.getX(), player.getY(), player.getZ(), old);
                    dropped.setDefaultPickUpDelay();
                    if (!player.serverLevel().addFreshEntity(dropped)) return false;
                } else {
                    int free = inventory.getFreeSlot();
                    if (free < 0) {
                        stowBlocked = true;
                        return false;
                    }
                    inventory.setItem(free, old);
                }
                MagazineStore.install(gun, ItemStack.EMPTY);
            } else return false;
        }
        inventory.setChanged();
        return true;
    }

    @Override public ReloadMechanism.Exit exit(ReloadMechanism.ExitReason reason, int committed, boolean atStepEnd) {
        if (reason == ReloadMechanism.ExitReason.COMMIT_FAILED && stowBlocked) {
            var swap = timing.select(Route.SWAP, loaded);
            if (swap != null) {
                stowBlocked = false;
                route = Route.SWAP;
                step = swap;
                return ReloadMechanism.Exit.RECOVER;
            }
        }
        return ReloadMechanism.Exit.IMMEDIATE;
    }

    @Override public boolean advance(ReloadMechanism.Context context) {
        if (route == Route.STOW) {
            route = Route.INSERT;
            step = timing.select(route, loaded);
            return true;
        }
        if (context.model().cycleFor(context.item()) == WeaponDefinitions.Cycle.AUTOMATIC) {
            context.item().closeAction(context.stack());
        }
        return false;
    }
}
