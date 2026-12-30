package com.teammoeg.frostedheart.content.handheld.firearms;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.teammoeg.frostedheart.FHMain;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;

/** Server-only overrides indexed by registered item. A reload captures one immutable definition. */
@Mod.EventBusSubscriber(modid = FHMain.MODID)
public final class WeaponDefinitions extends SimpleJsonResourceReloadListener {
    public enum Store { FIXED, DETACHABLE, ENERGY }
    public enum Cycle { MANUAL, AUTOMATIC, NONE }

    /** All values here are resolved on data reload and shared by every stack of the same item. */
    public record Model(TriggerSettings input, Storage storage, ReloadSettings reload, Feedback feedback) {}

    /** The rule is shared. Mutable gesture state is allocated by WeaponTrigger.activate. */
    public record TriggerSettings(WeaponTrigger rule, int repeatTicks, int burstCount, boolean finishBurst) {}

    /** Storage layout, capacity and cycle schedule form a single immutable choice. */
    public record Storage(Store store, int capacity, Cycle cycle, int cycleTicks, CycleTiming timing) {}

    /** One mechanism owns a request. Only that mechanism interprets its specific settings. */
    public record ReloadSettings(ReloadMechanism rule, ReloadMechanism.Interruption interruption,
                                 LooseSettings loose, ItemSelection magazines, MagazineExchange.Timing magazineTiming) {}

    /** A zero feedTicks preserves the authored cadence. */
    public record LooseSettings(int totalTicks, int feedTicks, int roundsPerStep, ItemSelection supplyItem,
                                boolean splitMarkers, boolean partialBatch, ReloadTiming empty, ReloadTiming loaded) {}

    /** Server-side hit parameters. Presentation is resolved by each client. */
    public record Feedback(int range, float damage) {}

    /** Optional marker-based manual cycles. Without an authored entry, a cycle closes at its deadline. */
    public record CycleTiming(ReloadMechanism.Step feed, ReloadMechanism.Step empty) {
        static final CycleTiming NONE = new CycleTiming(null, null);

        static CycleTiming read(JsonObject table) {
            return table == null ? NONE : new CycleTiming(readStep(table, "feed"), readStep(table, "empty"));
        }

        private static ReloadMechanism.Step readStep(JsonObject table, String name) {
            if (!table.has(name)) return null;
            var json = table.getAsJsonObject(name);
            int duration = Math.max(1, setting(json, "ticks", 1, 1200));
            int contact = setting(json, "chambered", 0, duration);
            return contact >= 0 ? new ReloadMechanism.Step(duration, "cycle." + name, "chambered", contact)
                    : new ReloadMechanism.Step(duration, "cycle." + name, java.util.List.of());
        }
    }

    /** Authored default cadence in server ticks. Preparation and finish run once per request. */
    public record ReloadTiming(int prepareTicks, int insertTicks, int finishTicks, int contactTicks) {
        static ReloadTiming read(JsonObject json, String opening) {
            if (json == null || !json.has(opening)) return null;
            var phase = json.getAsJsonObject(opening);
            int insert = Math.max(1, setting(phase, "insertTicks", 1, 1200));
            int contact = setting(phase, "contactTicks", 1, insert);
            return new ReloadTiming(Math.max(0, setting(phase, "prepareTicks", 0, 1200)), insert,
                    Math.max(0, setting(phase, "finishTicks", 0, 1200)), contact > 0 ? contact : insert);
        }
    }

    static final ReloadMechanism LOOSE = LooseRoundReload::start;
    static final ReloadMechanism EXCHANGE = MagazineExchange::start;
    static final ReloadMechanism NO_RELOAD = context -> null;

    private static final Map<ResourceLocation, WeaponTrigger> TRIGGERS = new HashMap<>();
    private static final Map<ResourceLocation, ReloadMechanism> RELOADS = new HashMap<>();
    private static volatile Map<Item, Model> models = Map.of();
    static {
        registerTrigger(new ResourceLocation(FHMain.MODID, "semi"), WeaponTrigger.SEMI);
        registerTrigger(new ResourceLocation(FHMain.MODID, "charged"), WeaponTrigger.CHARGED);
        registerTrigger(new ResourceLocation(FHMain.MODID, "repeating"), WeaponTrigger.REPEATING);
        registerTrigger(new ResourceLocation(FHMain.MODID, "burst"), WeaponTrigger.BURST);
        registerReload(new ResourceLocation(FHMain.MODID, "loose"), LOOSE);
        registerReload(new ResourceLocation(FHMain.MODID, "magazine_exchange"), EXCHANGE);
    }

    /** Per-magazine capacity and compatible loose items from its registered ID's definition. */
    public record Magazine(int capacity, ItemSelection ammo) {
        private static final Magazine EMPTY = new Magazine(0, ItemSelection.NONE);
    }
    private static volatile Map<Item, Magazine> magazines = Map.of();
    static Magazine magazine(MagazineItem item) { return magazines.getOrDefault(item, Magazine.EMPTY); }

    WeaponDefinitions() { super(new Gson(), "firearms/models"); }

    /** Register once during mod setup. JSON refers to the namespaced ID. */
    public static synchronized void registerTrigger(ResourceLocation id, WeaponTrigger rule) { TRIGGERS.put(id, rule); }
    /** Register once during mod setup. Every accepted request gets its own Action. */
    public static synchronized void registerReload(ResourceLocation id, ReloadMechanism rule) { RELOADS.put(id, rule); }
    public static Model forItem(WeaponItem item) { return models.getOrDefault(item, item.defaults); }

    @SubscribeEvent public static void register(AddReloadListenerEvent event) { event.addListener(new WeaponDefinitions()); }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { models = Map.of(); magazines = Map.of(); }

    @Override protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
        var next = new HashMap<Item, Model>();
        var nextMagazines = new HashMap<Item, Magazine>();
        files.forEach((id, value) -> {
            var item = ForgeRegistries.ITEMS.getValue(id);
            if (item instanceof MagazineItem magazine) {
                try {
                    var json = value.getAsJsonObject();
                    int capacity = setting(json, "capacity", 1, 64);
                    if (capacity < 1) throw new IllegalArgumentException("Missing magazine capacity");
                    nextMagazines.put(item, new Magazine(capacity, ItemSelection.read(json.get("supplyItem"))));
                } catch (RuntimeException invalid) {
                    FHMain.LOGGER.warn("Invalid magazine {}: {}", id, invalid.getMessage());
                    nextMagazines.put(item, magazine(magazine));
                }
                return;
            }
            if (!(item instanceof WeaponItem gun)) return;
            try {
                next.put(gun, readModel(id, value.getAsJsonObject(), gun.registration));
            } catch (RuntimeException ex) {
                FHMain.LOGGER.warn("Invalid weapon definition {} using previous settings: {}", id, ex.getMessage());
                next.put(gun, forItem(gun));
            }
        });
        magazines = Map.copyOf(nextMagazines);
        models = Map.copyOf(next);
    }

    /** Registration runs before registry IDs are assigned. Empty defaults have no resource references. */
    static Model defaultsFor(WeaponItem.Defaults defaults) {
        return readModel(null, new JsonObject(), defaults);
    }

    /** Compile the flat authoring keys once. Missing fields inherit the registered item defaults. */
    static Model readModel(ResourceLocation id, JsonObject json, WeaponItem.Defaults defaults) {
        Store store = choice(Store.class, json, "store", defaults.store());
        Cycle cycle = choice(Cycle.class, json, "cycle", switch (store) {
            case FIXED -> Cycle.MANUAL;
            case DETACHABLE -> Cycle.AUTOMATIC;
            case ENERGY -> Cycle.NONE;
        });
        boolean energy = store == Store.ENERGY;
        if (energy != (defaults.store() == Store.ENERGY) || energy != (cycle == Cycle.NONE)) {
            throw new IllegalArgumentException("store=energy requires an energy item and cycle=none");
        }
        var storage = new Storage(store, setting(json, "capacity", 1, 64, defaults.capacity()), cycle,
                setting(json, "cycleTicks", 1, 1200, WeaponActions.CYCLE_TICKS),
                CycleTiming.read(json.getAsJsonObject("cycleTiming")));
        var input = new TriggerSettings(rule(TRIGGERS, json, "trigger", defaults.trigger()),
                positive(json, "repeatTicks", 6), positive(json, "burstCount", 3),
                GsonHelper.getAsBoolean(json, "finishBurst", true));
        var reload = readReload(json, store, defaults);
        int range = setting(json, "range", 1, 128, WeaponHit.MAX_BLOCKS);
        float damage = GsonHelper.getAsFloat(json, "damage", (float) WeaponHit.DAMAGE);
        if (!Float.isFinite(damage) || damage < 0 || damage > 2048)
            throw new IllegalArgumentException("damage outside 0..2048");
        var feedback = new Feedback(range, damage);
        return new Model(input, storage, reload, feedback);
    }

    private static ReloadSettings readReload(JsonObject json, Store store, WeaponItem.Defaults defaults) {
        ReloadMechanism inherited = store == defaults.store() ? defaults.reload()
                : store == Store.DETACHABLE ? EXCHANGE : LOOSE;
        var rule = rule(RELOADS, json, "reload", inherited);
        if ((rule == LOOSE && store != Store.FIXED) || (rule == EXCHANGE && store != Store.DETACHABLE)) {
            throw new IllegalArgumentException("reload=" + json.get("reload") + " conflicts with store=" + store);
        }
        var cadence = json.getAsJsonObject("reloadCadence");
        var loose = new LooseSettings(setting(json, "reloadTicks", 1, 1200, WeaponActions.REPLENISH_TICKS),
                setting(json, "feedTicks", 0, 1200, 0), setting(json, "roundsPerStep", 0, 64, 1),
                ItemSelection.read(json.get("supplyItem")), GsonHelper.getAsBoolean(json, "splitMarkers", false),
                GsonHelper.getAsBoolean(json, "partialBatch", true), ReloadTiming.read(cadence, "empty"),
                ReloadTiming.read(cadence, "loaded"));
        return new ReloadSettings(rule, choice(ReloadMechanism.Interruption.class, json, "interruption",
                ReloadMechanism.Interruption.REJECT), loose, ItemSelection.read(json.get("magazines")),
                MagazineExchange.Timing.read(json.getAsJsonObject("magazineTiming")));
    }

    private static int positive(JsonObject json, String name, int fallback) {
        int value = GsonHelper.getAsInt(json, name, fallback);
        if (value <= 0) throw new IllegalArgumentException("Expected positive " + name);
        return value;
    }

    private static int setting(JsonObject json, String name, int min, int max) {
        if (!json.has(name)) return -1;
        int value = GsonHelper.getAsInt(json, name);
        if (value < min || value > max) throw new IllegalArgumentException(name + " outside " + min + ".." + max);
        return value;
    }

    private static int setting(JsonObject json, String name, int min, int max, int fallback) {
        return json.has(name) ? setting(json, name, min, max) : fallback;
    }

    private static <E extends Enum<E>> E choice(Class<E> type, JsonObject json, String key, E fallback) {
        if (!json.has(key)) return fallback;
        return Enum.valueOf(type, GsonHelper.getAsString(json, key).toUpperCase(java.util.Locale.ROOT));
    }

    private static <T> T rule(Map<ResourceLocation, T> registry, JsonObject json, String key, T fallback) {
        if (!json.has(key)) return fallback;
        var id = new ResourceLocation(GsonHelper.getAsString(json, key));
        var rule = registry.get(id);
        if (rule == null) throw new IllegalArgumentException("Unknown " + key + " " + id);
        return rule;
    }
}
