package com.teammoeg.frostedheart.content.scenario.objectives;

import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.scenario.trigger.PlayerTriggers;
import com.teammoeg.frostedheart.content.scenario.trigger.PlayerTriggers.Condition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.fml.loading.FMLPaths;
import static net.minecraft.util.GsonHelper.*;

/** One immutable graph per objective, replaced atomically after each resource reload. */
public final class ObjectiveRegistry extends SimpleJsonResourceReloadListener {
    static final Set<String> DESTINATIONS = Set.of("$resume", "$complete", "$fail", "$reset");
    public record Definition(String id, String name, String description, String hint, String category, String icon,
                             Condition visible, String initial, Map<String, Stage> stages, boolean team,
                             String ftbQuest, String fallback, String participantFlag, boolean forceFocus,
                             ObjectiveRewards rewards) {}
    public record Stage(String description, List<Edge> edges) {}
    public record Edge(String id, String name, String progress, String icon, boolean visible, boolean once, int priority,
                       Condition condition, String script, String next, ObjectiveRewards rewards) {}
    private static Map<String, Definition> definitions = Map.of();
    private static boolean hasTeams;
    public static boolean hasTeams() { return hasTeams; }
    public static Map<String, Definition> all() { return definitions; }

    public ObjectiveRegistry() { super(new Gson(), "scenario/objectives"); }

    @Override protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        var result = new TreeMap<String, Definition>();
        files.forEach((id, json) -> add(result, id.toString(), json));
        Path root = FMLPaths.CONFIGDIR.get().resolve("fhscenario/objectives");
        if (Files.isDirectory(root)) {
            try (var paths = Files.walk(root)) {
                for (Path file : paths.filter(Files::isRegularFile).filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                    try (var reader = Files.newBufferedReader(file)) {
                        String path = root.relativize(file).toString().replace(java.io.File.separatorChar, '/');
                        String key = path.substring(0, path.length() - 5);
                        String id = key.contains("/") ? key.replaceFirst("/", ":") : FHMain.MODID + ":" + key;
                        add(result, new ResourceLocation(id).toString(), JsonParser.parseReader(reader));
                    } catch (Exception ex) { FHMain.LOGGER.error("Invalid objective file {}", file, ex); }
                }
            } catch (Exception ex) { FHMain.LOGGER.error("Cannot read objectives {}", root, ex); }
        }
        hasTeams = result.values().stream().anyMatch(Definition::team);
        definitions = Collections.unmodifiableMap(result);
    }

    private static void add(Map<String, Definition> result, String id, JsonElement json) {
        try { result.put(id, parse(id, json.getAsJsonObject())); }
        catch (RuntimeException ex) { FHMain.LOGGER.error("Invalid objective {}", id, ex); }
    }

    private static Condition condition(JsonObject data, String quest) {
        if (data.has("trigger")) {
            if (data.has("type") || data.has("condition"))
                throw new JsonParseException("Choose one of trigger, condition or type");
            return PlayerTriggers.get(new ResourceLocation(getAsString(data, "trigger"))).condition();
        }
        if (data.has("condition")) {
            if (data.has("type")) throw new JsonParseException("Choose condition or type");
            return condition(getAsJsonObject(data, "condition"), quest);
        }
        return PlayerTriggers.parse(data, child -> condition(child, quest), quest);
    }

    public static Definition parse(String id, JsonObject json) {
        String initial = getAsString(json, "initial");
        String quest = getAsString(json, "ftb_quest", "");
        var rewards = ObjectiveRewards.parse(json, null);
        var stages = new LinkedHashMap<String, Stage>();
        var table = getAsJsonObject(json, "stages");
        if (!table.has(initial)) throw new JsonParseException("Missing initial stage " + initial);
        table.entrySet().forEach(entry -> {
            var stage = entry.getValue().getAsJsonObject();
            var edges = new ArrayList<Edge>();
            Set<String> ids = new HashSet<>();
            for (var item : getAsJsonArray(stage, "triggers")) {
                var data = item.getAsJsonObject();
                String key = getAsString(data, "id");
                if (key.isBlank() || !ids.add(key)) throw new JsonParseException("Invalid transition ID " + key);
                var ref = data.has("trigger") ? PlayerTriggers.get(new ResourceLocation(getAsString(data, "trigger"))) : null;
                var condition = condition(data, quest);
                String mode = getAsString(data, "mode", "branch");
                if (!Set.of("event", "branch").contains(mode)) throw new JsonParseException("Unknown mode " + mode);
                String next = getAsString(data, "next", mode.equals("event") ? "$resume" : "$complete");
                if (!table.has(next) && !DESTINATIONS.contains(next))
                    throw new JsonParseException("Unknown destination " + next);
                String name = getAsString(data, "name", ref == null ? key : ref.name());
                String progress = getAsString(data, "progress", ref == null ? "" : ref.progress().orElse(""));
                edges.add(new Edge(key, name, progress, getAsString(data, "icon", ""), getAsBoolean(data, "visible", true),
                        getAsBoolean(data, "once", true), getAsInt(data, "priority", 0), condition,
                        getAsString(data, "script", ""), next, ObjectiveRewards.parse(data, rewards)));
            }
            if (edges.isEmpty()) throw new JsonParseException("No transitions for " + entry.getKey());
            edges.sort(Comparator.comparingInt(Edge::priority).reversed());
            stages.put(entry.getKey(), new Stage(getAsString(stage, "description", ""), List.copyOf(edges)));
        });
        Condition visible = json.has("visible_when") ? condition(getAsJsonObject(json, "visible_when"), quest) : sample -> true;
        return new Definition(id, getAsString(json,"name",id), getAsString(json,"description",""),
                getAsString(json,"hint",""), getAsString(json,"category",""), getAsString(json,"icon","minecraft:book"),
                visible, initial, Map.copyOf(stages), getAsBoolean(json, "team", false),
                quest, getAsString(json, "fallback", ""), getAsString(json, "participant_flag", ""),
                getAsBoolean(json, "force_focus", false), rewards);
    }
}
