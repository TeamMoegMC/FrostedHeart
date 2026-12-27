package com.teammoeg.frostedresearch.knowledge.game;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayDeque;
import java.util.BitSet;

/** One single-acting stroke. Only the air reachable from the inlet is under pressure. */
public final class CylinderGame {
    public static final ResourceLocation ID = new ResourceLocation("frostedresearch:steam_cylinder");
    public static final int WIDTH = 14, HEIGHT = 7, SIZE = WIDTH * HEIGHT;
    public static final int SOURCE = 3 * WIDTH, INLET = SOURCE + 1, LIMIT = 20, TRAVEL = 5;
    public enum Tool { WALL, PISTON, VALVE, ERASE }
    public enum Phase { EDIT, FAILED, EXTENDED, RETURN, DONE }

    private final BitSet walls = new BitSet(SIZE);
    private int home = -1;
    private int valve = -1;
    private int travel;
    private Phase phase = Phase.EDIT;
    private String message = "edit";
    private boolean open;

    public int remaining() { return LIMIT - walls.cardinality(); }
    public boolean wall(int cell) { return walls.get(cell); }
    public int valve() { return valve; }
    public int piston() { return home < 0 ? -1 : home + travel; }
    public int travel() { return travel; }
    public Phase phase() { return phase; }
    public boolean open() { return open; }
    public String message() { return "research.cylinder_" + message; }

    public static boolean covers(int anchor, int cell) {
        if (anchor < 0 || cell < 0) return false;
        int dx = cell % WIDTH - anchor % WIDTH;
        int dy = cell / WIDTH - anchor / WIDTH;
        return dx >= 0 && dx < 2 && dy >= 0 && dy < 3;
    }

    public boolean fits(int cell) {
        if (cell < 0 || cell % WIDTH + 2 > WIDTH || cell / WIDTH + 3 > HEIGHT) return false;
        for (int y = cell; y <= cell + 2 * WIDTH; y += WIDTH)
            if (solid(y) || solid(y + 1)) return false;
        return true;
    }

    private boolean solid(int cell) {
        return cell == SOURCE || cell == valve || walls.get(cell);
    }

    public void place(Tool tool, int cell) {
        if (phase != Phase.EDIT || cell < 0 || cell >= SIZE || cell == SOURCE) return;
        message = "edit";
        boolean occupied = covers(home, cell);
        switch (tool) {
            case WALL -> {
                if (occupied || solid(cell)) return;
                if (remaining() == 0) message = "limit";
                else walls.set(cell);
            }
            case VALVE -> {
                if (occupied) return;
                walls.clear(cell);
                valve = cell;
            }
            case PISTON -> {
                if (fits(cell)) home = cell;
                else message = "space";
            }
            case ERASE -> {
                walls.clear(cell);
                if (valve == cell) valve = -1;
                if (occupied) home = -1;
            }
        }
    }

    /** A shortest path to the rim identifies the actual leak or exhaust route. */
    public record Chamber(BitSet gas, BitSet path) {
        boolean escapes() { return !path.isEmpty(); }
    }

    public Chamber chamber(int position, boolean vent) {
        return flood(INLET, position, vent);
    }

    private Chamber flood(int seed, int position, boolean vent) {
        BitSet gas = new BitSet(SIZE);
        BitSet path = new BitSet(SIZE);
        if (solid(seed) || covers(position, seed)) return new Chamber(gas, path);
        int[] parent = new int[SIZE];
        var queue = new ArrayDeque<Integer>();
        queue.add(seed);
        parent[seed] = -1;
        gas.set(seed);
        while (!queue.isEmpty()) {
            int i = queue.remove();
            if (i % WIDTH == 0 || i % WIDTH == WIDTH - 1 || i < WIDTH || i >= SIZE - WIDTH) {
                if (path.isEmpty())
                    for (int node = i; node >= 0; node = parent[node]) path.set(node);
            }
            for (int next : new int[]{i - 1, i + 1, i - WIDTH, i + WIDTH}) {
                if (next < 0 || next >= SIZE || gas.get(next) || Math.abs(i % WIDTH - next % WIDTH) > 1) continue;
                if (covers(position, next) || solid(next) && !(vent && next == valve)) continue;
                parent[next] = i;
                queue.add(next);
                gas.set(next);
            }
        }
        return new Chamber(gas, path);
    }

    private String checkStroke() {
        if (solid(INLET)) return "blocked";
        Chamber chamber = chamber(piston(), false);
        if (chamber.escapes()) return "leak";
        if (piston() % WIDTH + 2 >= WIDTH) return "obstruction";
        boolean pushed = false;
        for (int i = piston(); i <= piston() + 2 * WIDTH; i += WIDTH) {
            if (i == INLET || i % WIDTH > 0 && chamber.gas.get(i - 1)) pushed = true;
            if (solid(i + 2)) return "obstruction";
            if (chamber.gas.get(i + 2)) return "bypass";
        }
        if (!pushed) return "unreached";
        if (!flood(piston() + 2, piston(), false).escapes()) return "sealed";
        return "";
    }

    public void click(int cell) {
        if (phase == Phase.EDIT && cell == SOURCE) {
            if (home < 0 || valve < 0) {
                message = "missing";
                return;
            }
            for (travel = 0; travel <= TRAVEL; travel++) {
                message = checkStroke();
                if (!message.isEmpty()) {
                    phase = Phase.FAILED;
                    return;
                }
            }
            travel = TRAVEL;
            phase = Phase.EXTENDED;
            message = "extended";
        } else if (phase == Phase.EXTENDED && cell == valve) {
            open = true;
            if (!canVent()) return;
            phase = Phase.RETURN;
            message = "return";
        }
    }

    private boolean canVent() {
        if (chamber(piston(), true).path.get(valve)) return true;
        phase = Phase.FAILED;
        message = "no_vent";
        return false;
    }

    /** Check the vent again at every cell, including when the player drags several cells at once. */
    public void drag(int from, int steps) {
        if (phase != Phase.RETURN || !covers(piston(), from)) return;
        while (steps-- > 0 && travel > 0) {
            if (!canVent()) return;
            travel--;
        }
        if (travel == 0) {
            phase = Phase.DONE;
            message = "done";
        }
    }

    public void edit(boolean clear) {
        if (phase == Phase.DONE) return;
        phase = Phase.EDIT;
        travel = 0;
        open = false;
        message = "edit";
        if (clear) {
            walls.clear();
            home = valve = -1;
        }
    }

    /** Try the current assembly first. If it cannot cycle, build a straight cylinder with a rear vent. */
    public boolean completeCycle() {
        if (phase == Phase.DONE || runCycle()) return true;
        edit(true);
        for (int x = 1; x <= TRAVEL + 2; x++) {
            place(Tool.WALL, WIDTH + x);
            place(Tool.WALL, 5 * WIDTH + x);
        }
        place(Tool.VALVE, SOURCE - WIDTH);
        place(Tool.WALL, SOURCE + WIDTH);
        place(Tool.PISTON, INLET - WIDTH);
        return runCycle();
    }

    private boolean runCycle() {
        edit(false);
        click(SOURCE);
        if (phase != Phase.EXTENDED) return false;
        click(valve);
        drag(piston(), TRAVEL);
        return phase == Phase.DONE;
    }

    /** Commands contain player gestures only. Both the preview and the desk replay the same moves. */
    public void apply(String gesture, int cell, int steps) {
        switch (gesture) {
            case "click" -> click(cell);
            case "drag" -> drag(cell, steps);
            case "edit" -> edit(false);
            case "clear" -> edit(true);
            default -> {
                for (var tool : Tool.values())
                    if (gesture.equals(tool.name())) place(tool, cell);
            }
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLongArray("walls", walls.toLongArray());
        tag.putInt("home", home);
        tag.putInt("valve", valve);
        tag.putInt("travel", travel);
        tag.putBoolean("open", open);
        tag.putString("phase", phase.name());
        tag.putString("message", message);
        return tag;
    }

    public static CylinderGame load(CompoundTag tag) {
        var game = new CylinderGame();
        if (tag.isEmpty()) return game;
        game.walls.or(BitSet.valueOf(tag.getLongArray("walls")));
        game.home = tag.getInt("home");
        game.valve = tag.getInt("valve");
        game.travel = tag.getInt("travel");
        game.open = tag.getBoolean("open");
        game.phase = Phase.valueOf(tag.getString("phase"));
        game.message = tag.getString("message");
        return game;
    }
}
