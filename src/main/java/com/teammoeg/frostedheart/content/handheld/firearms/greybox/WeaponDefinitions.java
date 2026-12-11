package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.teammoeg.frostedheart.FHMain;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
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
    /** Resolved inputs captured when a loose-round reload starts. */
    record ReloadSettings(int totalTicks, int feedTicks, int roundsPerStep, ItemSelection supplyItem, SoundEvent sound) {}

    /** Storage and action cycling are selected independently of the trigger and reload rules. */
    public enum Store { FIXED, DETACHABLE, ENERGY }
    public enum Cycle { MANUAL, AUTOMATIC, NONE }

    /** Built-in rules can be selected by ID. An omitted rule inherits the Java item's implementation. */
    public record Model(WeaponTrigger trigger, ReloadMechanism reload, int capacity, int cycleTicks,
                        int reloadTicks, int feedTicks, int batch, ReloadMechanism.Interruption interruption,
                        ItemSelection supply, SoundEvent refillSound, SoundEvent cycleSound,
                        SoundEvent useSound, boolean splitMarkers, boolean partialBatch,
                        ReloadTiming emptyReload, ReloadTiming loadedReload,
                        int repeatTicks, int burstCount, boolean finishBurst, ItemSelection magazines, int range, float damage, MagazineExchange.Timing magazineTiming, Store store, Cycle cycle, CycleTiming cycleTiming) {
        static final Model DEFAULT = new Model(null, null, -1, -1, -1, -1, -1, ReloadMechanism.Interruption.REJECT, ItemSelection.NONE, null, null, null, false, true, null, null, 6, 3, true, ItemSelection.NONE, GreyboxHit.MAX_BLOCKS, (float) GreyboxHit.DAMAGE, MagazineExchange.Timing.read(null), null, null, CycleTiming.NONE);

        Store storeFor(GreyboxItem item) {
            return store == null ? item.profile.store : store;
        }

        Cycle cycleFor(GreyboxItem item) {
            return cycle == null ? switch (storeFor(item)) {
                case FIXED -> Cycle.MANUAL;
                case DETACHABLE -> Cycle.AUTOMATIC;
                case ENERGY -> Cycle.NONE;
            } : cycle;
        }

        ReloadSettings supplySettings() {
            return new ReloadSettings(reloadTicks > 0 ? reloadTicks : GreyboxActions.REPLENISH_TICKS,
                    Math.max(0, feedTicks), batch >= 0 ? batch : 1, supply,
                    refillSound == null ? SoundEvents.CROSSBOW_LOADING_END : refillSound);
        }

    }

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

    private static final Map<ResourceLocation, WeaponTrigger> TRIGGERS = new HashMap<>();
    private static final Map<ResourceLocation, ReloadMechanism> RELOADS = new HashMap<>();
    private static volatile Map<Item, Model> models = Map.of();
    static {
        registerTrigger(new ResourceLocation(FHMain.MODID, "semi"), WeaponTrigger.SEMI);
        registerTrigger(new ResourceLocation(FHMain.MODID, "charged"), WeaponTrigger.CHARGED);
        registerTrigger(new ResourceLocation(FHMain.MODID, "repeating"), WeaponTrigger.REPEATING);
        registerTrigger(new ResourceLocation(FHMain.MODID, "burst"), WeaponTrigger.BURST);
        registerReload(new ResourceLocation(FHMain.MODID, "loose"), LooseRoundReload::start);
        registerReload(new ResourceLocation(FHMain.MODID, "magazine_exchange"), MagazineExchange::start);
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
    public static Model forItem(Item item) { return models.getOrDefault(item, Model.DEFAULT); }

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
            if (!(item instanceof GreyboxItem gun)) return;
            try {
                var json = value.getAsJsonObject();
                var cadence = json.getAsJsonObject("reloadCadence");
                var model = new Model(rule(TRIGGERS, json, "trigger"), rule(RELOADS, json, "reload"),
                        setting(json, "capacity", 1, 64), setting(json, "cycleTicks", 1, 1200),
                        setting(json, "reloadTicks", 1, 1200), setting(json, "feedTicks", 0, 1200), setting(json, "roundsPerStep", 0, 64),
                        ReloadMechanism.Interruption.valueOf(GsonHelper.getAsString(json, "interruption", "reject").toUpperCase(java.util.Locale.ROOT)),
                        ItemSelection.read(json.get("supplyItem")), sound(id, json, "refillSound"),
                        sound(id, json, "cycleSound"), sound(id, json, "shotSound"),
                        GsonHelper.getAsBoolean(json, "splitMarkers", false), GsonHelper.getAsBoolean(json, "partialBatch", true),
                        ReloadTiming.read(cadence, "empty"), ReloadTiming.read(cadence, "loaded"),
                        positive(json, "repeatTicks", 6), positive(json, "burstCount", 3), GsonHelper.getAsBoolean(json, "finishBurst", true),
                        ItemSelection.read(json.get("magazines")), positive(json, "range", GreyboxHit.MAX_BLOCKS),
                        GsonHelper.getAsFloat(json, "damage", (float) GreyboxHit.DAMAGE),
                        MagazineExchange.Timing.read(json.getAsJsonObject("magazineTiming")),
                        choice(Store.class, json, "store"), choice(Cycle.class, json, "cycle"),
                        CycleTiming.read(json.getAsJsonObject("cycleTiming")));
                boolean energy = model.storeFor(gun) == Store.ENERGY;
                if (energy != (gun.profile.store == Store.ENERGY) || energy != (model.cycleFor(gun) == Cycle.NONE)) {
                    throw new IllegalArgumentException("Energy weapons use energy storage and no chamber cycle");
                }
                if (model.range() > 128 || !Float.isFinite(model.damage()) || model.damage() < 0 || model.damage() > 2048)
                    throw new IllegalArgumentException("Expected range 1..128 and damage 0..2048");
                next.put(item, model);
            } catch (RuntimeException ex) {
                FHMain.LOGGER.warn("Invalid weapon definition {} using previous settings: {}", id, ex.getMessage());
                next.put(item, forItem(item));
            }
        });
        magazines = Map.copyOf(nextMagazines);
        models = Map.copyOf(next);
    }

    /** Audio is optional. A broken sound binding does not invalidate inventory or timing settings. */
    private static SoundEvent sound(ResourceLocation model, JsonObject json, String key) {
        try {
            return entry(ForgeRegistries.SOUND_EVENTS, json, key);
        } catch (RuntimeException invalid) {
            FHMain.LOGGER.warn("Weapon {} sound {}: {}", model, key, invalid.getMessage());
            return null;
        }
    }

    private static <T> T entry(net.minecraftforge.registries.IForgeRegistry<T> registry, JsonObject json, String key) {
        if (!json.has(key)) return null;
        var id = new ResourceLocation(GsonHelper.getAsString(json, key));
        if (!registry.containsKey(id)) throw new IllegalArgumentException("Unknown " + key + " " + id);
        return registry.getValue(id);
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

    private static <E extends Enum<E>> E choice(Class<E> type, JsonObject json, String key) {
        if (!json.has(key)) return null;
        return Enum.valueOf(type, GsonHelper.getAsString(json, key).toUpperCase(java.util.Locale.ROOT));
    }

    private static <T> T rule(Map<ResourceLocation, T> registry, JsonObject json, String key) {
        if (!json.has(key)) return null;
        var id = new ResourceLocation(GsonHelper.getAsString(json, key));
        var rule = registry.get(id);
        if (rule == null) throw new IllegalArgumentException("Unknown " + key + " " + id);
        return rule;
    }
}
