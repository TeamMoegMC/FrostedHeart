package com.teammoeg.frostedheart.content.scenario.trigger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import com.teammoeg.frostedheart.content.scenario.npc.NpcActionRegistry;
import com.teammoeg.frostedheart.content.scenario.npc.NpcOrigin;
import com.teammoeg.frostedheart.content.scenario.objectives.ObjectiveRegistry;
import com.teammoeg.frostedheart.content.scenario.objectives.TeamObjectives;
import net.minecraftforge.fml.loading.FMLPaths;
import java.util.function.Consumer;
import com.google.gson.*;
import com.teammoeg.chorda.CompatModule;
import com.teammoeg.frostedheart.FHMain;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Datapack conditions scoped to a player session. Callbacks must not retain the player. */
@Mod.EventBusSubscriber(modid = FHMain.MODID)
public final class PlayerTriggers extends SimpleJsonResourceReloadListener {
    public record Definition(ResourceLocation id, Condition condition, String scene, String label,
                             String name, Optional<String> progress, String flag) {
        public Definition(ResourceLocation id, Condition condition, String scene, String label,
                          String name, Optional<String> progress) {
            this(id, condition, scene, label, name, progress, id.toString());
        }
        public Display display(ServerPlayer player, Vec3 origin, int ticks) {
            return new Display(id, name, progress.map(text -> {
                String result = text.replace("{ticks}", Integer.toString(ticks))
                        .replace("{seconds}", Integer.toString(ticks / 20));
                if (result.contains("{distance}"))
                    result = result.replace("{distance}", String.format(Locale.ROOT, "%.1f", player.position().distanceTo(origin)));
                return result;
            }));
        }
    }

    /** Read-only snapshot for objective lists. Rendering never evaluates a condition. */
    public record Display(ResourceLocation id, String name, Optional<String> progress) {}
    public record Sample(ServerPlayer player, Vec3 origin, int elapsed, boolean interacted,
                         CompoundTag flags, boolean actionsEnabled, TeamObjectives team, boolean teamTask,
                         List<NpcOrigin> blockHits) {
        public Sample(ServerPlayer player, Vec3 origin, int elapsed, boolean interacted, CompoundTag flags,
                      boolean actionsEnabled, TeamObjectives team, boolean teamTask) {
            this(player, origin, elapsed, interacted, flags, actionsEnabled, team, teamTask, List.of());
        }
        public Sample(ServerPlayer player, Vec3 origin, int elapsed, boolean interacted, CompoundTag flags, boolean actionsEnabled) {
            this(player, origin, elapsed, interacted, flags, actionsEnabled, null, false);
        }
        public Sample(ServerPlayer player, Vec3 origin, int elapsed, boolean interacted, CompoundTag flags) {
            this(player, origin, elapsed, interacted, flags, true);
        }
        public Sample(ServerPlayer player, Vec3 origin, int elapsed, boolean interacted) {
            this(player, origin, elapsed, interacted, null);
        }
    }
    @FunctionalInterface
    public interface Condition {
        boolean matches(Sample sample);

        /** Allocate mutable progress only for a live subscription, never in a shared definition. */
        default Condition bind() { return bind(new CompoundTag()); }
        default Condition bind(CompoundTag state) { return this; }
    }

    public record Described(Condition test, String type, String caption, String icon, String target) implements Condition {
        public boolean matches(Sample sample) { return test.matches(sample); }
        public Condition bind(CompoundTag state) { return test.bind(state); }
    }

    /** Delay measured in active ticks of the current trigger registration. */
    public record Delay(int ticks) implements Condition {
        @Override public boolean matches(Sample sample) { return sample.elapsed() >= ticks; }
    }

    /** Straight-line displacement in blocks. The journal uses the same threshold as the condition. */
    public record Move(double distance) implements Condition {
        @Override public boolean matches(Sample sample) {
            return sample.actionsEnabled() && sample.player().position().distanceToSqr(sample.origin()) > distance * distance;
        }
    }

    /** A filtered interaction only consumes an actual block click. Bind the hit to this condition's progress. */
    public record Interaction(ResourceLocation block) implements Condition {
        private boolean match(Sample sample, CompoundTag progress) {
            if (!sample.actionsEnabled() || !sample.interacted()) return false;
            for (var hit : sample.blockHits()) {
                if (block != null && !block.equals(hit.block())) continue;
                if (progress != null) hit.save(progress);
                return true;
            }
            if (progress != null) progress.remove(NpcOrigin.KEY);
            return block == null;
        }
        @Override public boolean matches(Sample sample) { return match(sample, null); }
        @Override public Condition bind(CompoundTag state) { return sample -> match(sample, state); }
    }

    public record Group(List<Condition> children, int required, boolean accumulate) implements Condition {
        @Override public boolean matches(Sample sample) {
            return evaluate(children, sample, null, null);
        }

        @Override public Condition bind(CompoundTag state) {
            List<Condition> bound = new ArrayList<>();
            for (int i = 0; i < children.size(); i++) {
                String key = "child" + i;
                CompoundTag nested = state.getCompound(key);
                state.put(key, nested);
                bound.add(children.get(i).bind(nested));
            }
            BitSet completed = accumulate ? BitSet.valueOf(state.getLongArray("done")) : null;
            return sample -> {
                int before = completed == null ? 0 : completed.cardinality();
                boolean matched = evaluate(bound, sample, completed, state);
                if (completed != null && before != completed.cardinality()) state.putLongArray("done", completed.toLongArray());
                state.putInt("required", required);
                return matched;
            };
        }

        private boolean evaluate(List<Condition> conditions, Sample sample, BitSet completed, CompoundTag state) {
            int count = 0;
            if (state != null) state.remove(NpcOrigin.KEY);
            for (int i = 0; i < conditions.size(); i++) {
                boolean hit = (completed != null && completed.get(i)) || conditions.get(i).matches(sample);
                if (state != null) {
                    var child = state.getCompound("child" + i);
                    child.putBoolean("hit", hit);
                    if (hit && child.contains(NpcOrigin.KEY) && !state.contains(NpcOrigin.KEY))
                        state.put(NpcOrigin.KEY, child.getCompound(NpcOrigin.KEY).copy());
                }
                if (hit) {
                    if (completed != null) completed.set(i);
                    count++;
                }
            }
            if (state != null) state.putInt("count", count);
            return count >= required;
        }
    }

    private static final Map<String, List<Definition>> listeners = new HashMap<>();
    private static Map<ResourceLocation, Definition> definitions = Map.of();
    private static final Map<ServerPlayer, Session> sessions = new WeakHashMap<>();

    private PlayerTriggers() { super(new Gson(), "player_triggers"); }

    @SubscribeEvent
    public static void register(AddReloadListenerEvent event) {
        event.addListener(new PlayerTriggers());
        event.addListener(new NpcActionRegistry());
        event.addListener(new ObjectiveRegistry());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources, ProfilerFiller profiler) {
        definitions = load(files, FMLPaths.CONFIGDIR.get().resolve("fhscenario"));
        listeners.clear();
        definitions.values().stream().sorted(Comparator.comparing(d -> d.id.toString())).forEach(d ->
                listeners.computeIfAbsent(d.flag, ignored -> new ArrayList<>()).add(d));
    }

    /** Build a fresh registry each reload. Script overrides are applied only after successful parsing. */
    static Map<ResourceLocation, Definition> load(Map<ResourceLocation, JsonElement> files, Path scripts) {
        Map<ResourceLocation, Definition> next = new HashMap<>();
        files.forEach((id, json) -> {
            try {
                next.put(id, definition(id, json.getAsJsonObject()));
            } catch (RuntimeException error) {
                FHMain.LOGGER.error("Invalid datapack trigger {}", id, error);
            }
        });
        readScripts(next, scripts, false);
        readScripts(next, scripts.resolve("player_triggers"), true);
        return Map.copyOf(next);
    }

    private static void readScripts(Map<ResourceLocation, Definition> next, Path root, boolean nested) {
        if (!Files.isDirectory(root)) return;
        try (var paths = Files.walk(root, nested ? Integer.MAX_VALUE : 1)) {
            for (Path path : paths.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                try (var reader = Files.newBufferedReader(path)) {
                    JsonElement json = JsonParser.parseReader(reader);
                    if (!nested && (!json.isJsonObject() || !json.getAsJsonObject().has("condition"))) continue;
                    String relative = root.relativize(path).toString().replace(java.io.File.separatorChar, '/');
                    String key = relative.substring(0, relative.length() - 5);
                    int slash = key.indexOf('/');
                    ResourceLocation id = slash < 0 ? new ResourceLocation(FHMain.MODID, key)
                            : new ResourceLocation(key.substring(0, slash), key.substring(slash + 1));
                    next.put(id, definition(id, json.getAsJsonObject()));
                } catch (IOException | RuntimeException error) {
                    FHMain.LOGGER.error("Invalid script trigger {}", path, error);
                }
            }
        } catch (IOException | java.io.UncheckedIOException error) {
            FHMain.LOGGER.error("Cannot enumerate script triggers in {}", root, error);
        }
    }

    private static Definition definition(ResourceLocation id, JsonObject obj) {
        String name = GsonHelper.getAsString(obj, "name", id.toString());
        Optional<String> progress = Optional.ofNullable(GsonHelper.getAsString(obj, "progress", null))
                .filter(text -> !text.isBlank());
        return new Definition(id, parse(GsonHelper.getAsJsonObject(obj, "condition")),
                GsonHelper.getAsString(obj, "scene", null), GsonHelper.getAsString(obj, "label", null),
                name.isBlank() ? id.toString() : name, progress, GsonHelper.getAsString(obj, "flag", id.toString()));
    }

    public static Definition get(ResourceLocation id) {
        Definition definition = definitions.get(id);
        if (definition == null) throw new IllegalArgumentException("Unknown player trigger " + id);
        return definition;
    }

    /** Compile conditions once on reload. Groups may retain per-subscription progress. */
    public static Condition parse(JsonObject obj) {
        return parse(obj, PlayerTriggers::parse);
    }

    /** Objective references resolve only after the player trigger registry has been loaded. */
    public static Condition parse(JsonObject obj, java.util.function.Function<JsonObject, Condition> parseChild) {
        return parse(obj, parseChild, "");
    }

    /** Inline FTB conditions inherit their objective's binding unless they name another quest. */
    public static Condition parse(JsonObject obj, java.util.function.Function<JsonObject, Condition> parseChild,
                                  String boundQuest) {
        String type = GsonHelper.getAsString(obj, "type");
        Condition test = switch (type) {
            case "any", "all", "and", "at_least" -> {
                List<Condition> children = new ArrayList<>();
                for (var child : GsonHelper.getAsJsonArray(obj, "conditions")) children.add(parseChild.apply(child.getAsJsonObject()));
                if (children.isEmpty()) throw new JsonParseException("Empty " + type);
                int required = type.equals("any") ? 1 : children.size();
                if (type.equals("at_least")) {
                    if (!GsonHelper.isNumberValue(obj, "count"))
                        throw new JsonParseException("at_least requires a numeric count");
                    try {
                        required = obj.get("count").getAsBigDecimal().intValueExact();
                    } catch (ArithmeticException badCount) {
                        throw new JsonParseException("count must be an integer", badCount);
                    }
                    if (required < 1 || required > children.size())
                        throw new JsonParseException("count must be between 1 and " + children.size());
                }
                yield new Group(List.copyOf(children), required, GsonHelper.getAsBoolean(obj, "accumulate", false));
            }
            case "flag" -> {
                String name = GsonHelper.getAsString(obj, "name");
                boolean expected = GsonHelper.getAsBoolean(obj, "value", true);
                String scope = GsonHelper.getAsString(obj, "scope", "auto");
                if (!Set.of("auto", "team", "personal", "count").contains(scope))
                    throw new JsonParseException("Unknown flag scope " + scope);
                int min = GsonHelper.getAsInt(obj, "min", 1);
                yield sample -> {
                    CompoundTag flags = sample.flags;
                    TeamObjectives team = sample.team;
                    if (flags == null) {
                        var owner = com.teammoeg.frostedheart.content.scenario.FHScenario.getNullable(sample.player);
                        if (owner == null) return false;
                        flags = owner.getContext().getVarData().getExecutionData().getCompound("flags");
                        if (team == null) team = owner.objectives.teamVariables();
                    }
                    boolean shared = team != null && team.flags().getBoolean(name);
                    boolean actual = switch (scope) {
                        case "team" -> shared;
                        case "personal" -> flags.getBoolean(name);
                        case "count" -> team != null && team.flagCount(sample.player, name) >= min;
                        default -> shared || !sample.teamTask && flags.getBoolean(name);
                    };
                    return actual == expected;
                };
            }
            case "interact" -> new Interaction(obj.has("block") ? new ResourceLocation(GsonHelper.getAsString(obj, "block")) : null);
            case "move" -> {
                double distance = GsonHelper.getAsFloat(obj, "distance", 0.5f);
                if (distance < 0) throw new JsonParseException("Negative distance");
                yield new Move(distance);
            }
            case "delay" -> {
                int ticks = GsonHelper.getAsInt(obj, "ticks");
                if (ticks < 1) throw new JsonParseException("Expected positive ticks");
                yield new Delay(ticks);
            }
            case "advancement" -> {
                ResourceLocation id = new ResourceLocation(GsonHelper.getAsString(obj, "id"));
                yield sample -> {
                    var advancement = sample.player.serverLevel().getServer().getAdvancements().getAdvancement(id);
                    return advancement != null && sample.player.getAdvancements().getOrStartProgress(advancement).isDone();
                };
            }
            case "quest_complete", "quest_start", "quest_ready", "task_complete", "task_team_complete" ->
                quest(type, boundQuest.isBlank() ? GsonHelper.getAsString(obj, "quest")
                        : GsonHelper.getAsString(obj, "quest", boundQuest), GsonHelper.getAsInt(obj, "task", 0));
            default -> throw new JsonParseException("Unknown condition " + type);
        };
        String icon = switch (type) {
            case "delay" -> "clock";
            case "move" -> "leather_boots";
            case "interact" -> "lever";
            case "flag" -> "redstone_torch";
            case "advancement" -> "gold_ingot";
            default -> "writable_book";
        };
        String target = switch (type) {
            case "delay" -> GsonHelper.getAsInt(obj, "ticks") / 20.0 + " s";
            case "move" -> GsonHelper.getAsFloat(obj, "distance", 0.5f) + " m";
            case "advancement" -> GsonHelper.getAsString(obj, "id");
            default -> "";
        };
        return new Described(test, type, GsonHelper.getAsString(obj, "display", ""),
                GsonHelper.getAsString(obj, "icon", "minecraft:" + icon), target);
    }

    public static Condition quest(String type, String quest, int task) {
        if (!CompatModule.isFTBQLoaded()) throw new IllegalStateException("FTB Quests is unavailable");
        return QuestConditions.create(type, quest, task);
    }

    private record Subscription(String flag, ResourceLocation id, TeamObjectives team) {}

    /** Leaving a team must not cancel personal listeners with the same name. */
    public static void clearTeamSubscriptions(ServerPlayer player) {
        var session = sessions.get(player);
        if (session != null) session.entries.keySet().removeIf(key -> key instanceof Subscription s && s.team != null);
    }

    /** Observe a flag change. A rising edge creates at most one wait per JSON definition. */
    public static void flagChanged(ServerPlayer player, String name, boolean enabled, Set<String> completed,
                                   Consumer<Definition> onComplete) {
        flagChanged(player, null, name, enabled, completed, onComplete);
    }

    public static void flagChanged(ServerPlayer player, TeamObjectives team, String name, boolean enabled, Set<String> completed,
                                   Consumer<Definition> onComplete) {
        observe(player, team, name, enabled, completed, listeners.getOrDefault(name, List.of()), onComplete);
    }

    /** Compatibility flag with a per-script target supplied by old wait commands. */
    public static void observe(ServerPlayer player, String name, boolean enabled, Set<String> completed,
                               List<Definition> definitions, Consumer<Definition> onComplete) {
        observe(player, null, name, enabled, completed, definitions, onComplete);
    }

    private static void observe(ServerPlayer player, TeamObjectives team, String name, boolean enabled,
                                Set<String> completed, List<Definition> definitions, Consumer<Definition> onComplete) {
        if (!enabled) {
            if (team == null) {
                var session = sessions.get(player);
                if (session != null) session.cancelFlag(null, name);
            } else sessions.values().forEach(session -> session.cancelFlag(team, name));
            return;
        }
        for (Definition definition : definitions) {
            if (completed.contains(definition.id.toString()) || definition.scene == null && definition.label == null) continue;
            arm(player, new Subscription(name, definition.id, team), definition, ignored -> onComplete.accept(definition));
        }
    }

    private record Entry(Definition definition, Condition condition, Vec3 origin, int start, Consumer<ServerPlayer> callback) {}

    /** Each registration is consumed before dispatch, allowing a callback to re-arm its own key. */
    public static final class Session {
        private final Map<Object, Entry> entries = new LinkedHashMap<>();
        private int clock;
        private boolean interacted;
        private List<NpcOrigin> blockHits = List.of();

        private void cancelFlag(TeamObjectives team, String name) {
            entries.keySet().removeIf(key -> key instanceof Subscription s && s.team == team && s.flag.equals(name));
        }

        public void arm(Object key, Definition definition, Vec3 origin, Consumer<ServerPlayer> callback) {
            entries.put(key, new Entry(definition, definition.condition.bind(), origin, clock, callback));
        }

        public List<Display> displays(ServerPlayer player) {
            return entries.values().stream()
                    .map(e -> e.definition.display(player, e.origin, clock - e.start)).toList();
        }

        public void interact() { interact(null); }
        private void interact(NpcOrigin hit) {
            interacted = true;
            if (hit != null) {
                if (blockHits.isEmpty()) blockHits = new ArrayList<>();
                if (!blockHits.contains(hit)) blockHits.add(hit);
            }
        }

        public void tick(ServerPlayer player) {
            clock++;
            boolean interaction = interacted;
            var hits = blockHits;
            blockHits = List.of();
            interacted = false;
            List<Entry> fired = null;
            for (var it = entries.entrySet().iterator(); it.hasNext();) {
                var subscription = it.next();
                Entry entry = subscription.getValue();
                var team = subscription.getKey() instanceof Subscription s ? s.team : null;
                if (!entry.condition.matches(new Sample(player, entry.origin, clock - entry.start, interaction,
                        null, true, team, team != null, hits))) continue;
                it.remove();
                if (fired == null) fired = new ArrayList<>();
                fired.add(entry);
            }
            if (fired != null) for (Entry entry : fired) entry.callback.accept(player);
        }
    }

    /** Server-thread query. Completed entries are removed before dispatch. */
    public static List<Display> activeDisplays(ServerPlayer player) {
        Session session = sessions.get(player);
        return session == null ? List.of() : session.displays(player);
    }

    private static void arm(ServerPlayer player, Object key, Definition definition, Consumer<ServerPlayer> callback) {
        sessions.computeIfAbsent(player, ignored -> new Session()).arm(key, definition, player.position(), callback);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void interact(PlayerInteractEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            NpcOrigin hit = event instanceof PlayerInteractEvent.RightClickBlock click
                    && click.getUseBlock() != net.minecraftforge.eventbus.api.Event.Result.DENY
                    ? NpcOrigin.capture(player, click) : null;
            Session session = sessions.get(player);
            if (session != null) session.interact(hit);
            var owner = com.teammoeg.frostedheart.content.scenario.FHScenario.getNullable(player);
            if (owner != null) owner.objectives.interact(hit);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        advance(player);
    }

    /** Run pending checks before the normal per-player script scheduler. */
    public static void advance(ServerPlayer player) {
        Session session = sessions.get(player);
        if (session == null) return;
        session.tick(player);
        if (session.entries.isEmpty()) sessions.remove(player);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { sessions.remove(event.getEntity()); }
}
