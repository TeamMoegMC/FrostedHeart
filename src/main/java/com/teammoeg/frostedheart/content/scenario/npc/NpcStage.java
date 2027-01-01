package com.teammoeg.frostedheart.content.scenario.npc;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.scenario.FHScenario;
import com.teammoeg.frostedheart.content.scenario.runner.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

import static com.teammoeg.frostedheart.content.scenario.npc.NpcBlock.required;
import static com.teammoeg.frostedheart.content.scenario.npc.NpcBlock.ticks;

/** Server-side performance owned by exactly one act. No actors or transient waits are saved. */
public final class NpcStage {
    private static final Set<String> SKINS = Set.of("steve", "alex", "ari", "efe", "kai", "makena", "noor", "sunny", "zuri");
    private record Cast(String skin, String hand, String offhand, String spawn, String face) {}

    private final UUID scene = UUID.randomUUID();
    private final Act act;
    private final ScenarioContext context;
    private final ServerPlayer player;
    private final NpcSite site;
    private final net.minecraft.world.level.Level level;
    private final String fail, skip;
    private final Map<String, Cast> cast = new LinkedHashMap<>();
    private final Map<String, Vec3> positions = new HashMap<>();
    private final Set<String> points = new HashSet<>();
    private NpcBlock block;
    private final Map<String, NpcAction> catalog = NpcActionRegistry.snapshot();
    private Map<String, String> hands = new HashMap<>();
    private Set<String> raised = Set.of();
    private int sequence, blockId;
    private NpcFlight flight;
    private boolean asynchronous, waiting;

    public static void register() {
        for (String name : List.of("npcbegin", "npcpoint", "npccast", "npcblock", "npcplay", "npcwait", "npcend"))
            bind(name);
        for (String name : NpcBlock.ACTIONS) bind(name);
    }

    private static void bind(String name) {
        FHScenario.registerCommand(name, (runner, args) -> {
            if (!(runner.thread() instanceof Act act) || act.scene().isSlient()) return;
            if (name.equals("npcend")) {
                act.closeNpc(ticks(args, "fade", 0));
                return;
            }
            if (name.equals("npcbegin")) {
                act.closeNpc(0);
                act.startNpc(new NpcStage(runner.context(), act, args));
                return;
            }
            var stage = act.npcStage();
            if (stage == null) throw new IllegalArgumentException("Missing @npcBegin before " + name);
            try {
                stage.command(name, args);
            } catch (IllegalArgumentException | IllegalStateException | ArithmeticException ex) {
                stage.unavailable(ex.getMessage());
            }
        });
    }

    private NpcStage(ScenarioContext context, Act act, Map<String, String> args) {
        this.context = context;
        this.act = act;
        this.player = (ServerPlayer) context.player();
        level = player.level();
        fail = args.get("fail");
        skip = args.getOrDefault("skip", fail);
        site = new NpcSite(player, act.npcOrigin());
    }

    private void command(String name, Map<String, String> args) {
        switch (name) {
            case "npcpoint" -> {
                String id = required(args, "id");
                if (sequence > 0 || cast.containsKey(id) || !points.add(id))
                    throw new IllegalArgumentException("Invalid point " + id);
                site.point(args);
            }
            case "npccast" -> {
                String id = required(args, "id");
                if (sequence > 0 || points.contains(id) || cast.containsKey(id))
                    throw new IllegalArgumentException("Invalid actor " + id);
                String hand = equipment(id, args.getOrDefault("hand", ""), ".right_arm");
                String offhand = equipment(id, args.getOrDefault("offhand", ""), ".left_arm");
                String skin = args.getOrDefault("skin", "steve");
                if (!SKINS.contains(skin)) throw new IllegalArgumentException("Unknown skin " + skin);
                cast.put(id, new Cast(skin, hand, offhand, required(args, "spawn"), required(args, "face")));
            }
            case "npcblock" -> {
                if (block != null || asynchronous || flight != null) throw new IllegalStateException("Unfinished NPC block");
                block = new NpcBlock(catalog);
            }
            case "npcplay" -> play(args);
            case "npcwait" -> {
                if (!asynchronous) throw new IllegalStateException("No asynchronous block");
                asynchronous = false;
                if (flight != null) await();
            }
            default -> {
                if (block == null) throw new IllegalStateException("Missing @npcBlock");
                if (name.equals("npcsound")) {
                    var sound = ResourceLocation.tryParse(required(args, "n"));
                    if (sound == null || !ForgeRegistries.SOUND_EVENTS.containsKey(sound))
                        throw new IllegalArgumentException("Unknown sound " + args.get("n"));
                }
                block.add(name, args);
            }
        }
    }

    private String equipment(String actor, String id, String slot) {
        if (id.isEmpty()) return "";
        var item = ResourceLocation.tryParse(id);
        if (item == null || !ForgeRegistries.ITEMS.containsKey(item))
            throw new IllegalArgumentException("Unknown item " + id);
        hands.put(actor + slot, item.toString());
        return item.toString();
    }

    /** Bind the whole cast before exposing any actor. A missing entrance may share the destination. */
    private void play(Map<String, String> args) {
        if (block == null || cast.isEmpty()) throw new IllegalStateException("Missing block or cast");
        boolean first = sequence == 0;
        if (first) {
            for (var step : block.steps()) {
                if (step.kind().equals("move") && cast.containsKey(step.who()))
                    site.limit(cast.get(step.who()).spawn(), step.speed() * step.time() / 20);
            }
            site.resolve();
            cast.forEach((id, actor) -> positions.put(id, site.position(actor.spawn())));
            if (new HashSet<>(positions.values()).size() != cast.size())
                throw new IllegalStateException("Actors share a spawn point");
        } else site.validate();

        var routes = new HashMap<Integer, List<Vec3>>();
        var next = new HashMap<>(positions);
        for (int i = 0; i < block.steps().size(); i++) {
            var step = block.steps().get(i);
            if (!step.kind().equals("move")) continue;
            var actor = cast.get(step.who());
            if (actor == null) throw new IllegalArgumentException("Unknown actor " + step.who());
            var start = next.get(step.who());
            var goal = site.position(step.target());
            double limit = step.speed() * step.time() / 20;
            var route = start.equals(goal) ? List.of(start) : site.route(start, goal, limit);
            if (route.isEmpty() && first && start.equals(positions.get(step.who()))) {
                site.fallback(actor.spawn());
                start = site.position(actor.spawn());
                positions.put(step.who(), start);
                route = start.equals(goal) ? List.of(start) : site.route(start, goal, limit);
            }
            routes.put(i, route);
            next.put(step.who(), goal);
        }

        var actors = new ArrayList<NpcFrame.Actor>();
        if (first) cast.forEach((id, actor) -> {
            var facing = positions.containsKey(actor.face()) ? positions.get(actor.face()).add(0, 1.62, 0) : site.position(actor.face());
            actors.add(new NpcFrame.Actor(id, actor.skin(), actor.hand(), actor.offhand(), positions.get(id), facing));
        });
        flight = new NpcFlight(block, ticks(args, "min", 0), cast.keySet(), site, routes, positions, raised);
        ++blockId;
        block = null;
        positions.putAll(next);
        asynchronous = ticks(args, "wait", 1) == 0;
        publish(actors);
        if (!asynchronous) await();
    }

    private void publish(List<NpcFrame.Actor> actors) {
        FHNetwork.INSTANCE.sendPlayer(player, flight.frame(scene, ++sequence, blockId, actors, hands));
    }

    private void await() {
        waiting = true;
        act.setStatus(RunStatus.WAITNETWORK);
    }

    /** A late completion cannot dismiss the active dialogue or a subsequent movement. */
    public void respond(NpcFrame.Response response) {
        if (!scene.equals(response.scene())) return;
        if (response.skip()) {
            finish(skip);
        } else if (response.sequence() == sequence && flight != null) {
            hands = flight.finalHands();
            raised = flight.finalPoses();
            flight = null;
            if (waiting) {
                waiting = false;
                act.setStatusIf(RunStatus.WAITNETWORK, RunStatus.RUNNING);
            }
        }
    }

    public void tick() {
        if (level != player.level() || player != context.player() || player.isRemoved()) {
            finish(fail);
            return;
        }
        try {
            boolean changed = sequence != 0 && player.tickCount % (flight == null ? 10 : 3) == 0 && site.validate();
            if (flight != null && flight.tick(changed)) publish(List.of());
        } catch (IllegalArgumentException | IllegalStateException | ArithmeticException ex) {
            unavailable(ex.getMessage());
        }
    }

    private void unavailable(String reason) {
        FHMain.LOGGER.debug("NPC scene {} block {} unavailable: {}", scene, blockId, reason);
        finish(fail);
    }

    private void finish(String label) {
        act.closeNpc(0);
        act.scene().forcedClear(context, act, RunStatus.RUNNING);
        if (label != null) act.jump(context, null, label);
        else act.stop();
    }

    /** Withdraw all queued motion and sound even if the script never reaches its explicit end. */
    public void close(int fade) {
        if (sequence != 0 && !player.hasDisconnected())
            FHNetwork.INSTANCE.sendPlayer(player, new NpcFrame(scene, -1, 0, fade, List.of(), List.of()));
    }
}
