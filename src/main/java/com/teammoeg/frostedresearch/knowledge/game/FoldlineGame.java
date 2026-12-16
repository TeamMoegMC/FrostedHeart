package com.teammoeg.frostedresearch.knowledge.game;

import com.google.gson.Gson;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;
import java.util.Random;

/** Five by five drafting grid inside a ring of labelled ports. Empty mounts transmit straight through. */
public final class FoldlineGame implements DeskDrawing {
    public static final ResourceLocation ID = new ResourceLocation("frostedresearch", "foldline");
    /** Fixed U-tube drawing. Both rays leave the same central core. */
    public static final int HEAT = 3;
    public static final int STRIDE = 7;
    private static final int[] STEP = {-STRIDE, 1, STRIDE, -1};
    /** Explicit directions select fixed grid cells. Other patterns use the original randomized 3x3 template. */
    private record Pattern(int[] pads, int[] entries, int[] exits, String draft, String solution,
                           int[] directions, int budget, Pipe pipe) {}
    private static final Pattern[][] PATTERNS = loadPatterns();

    /** Each arm lies just before its column. The same row and column boundaries drive drawing and scoring. */
    public record Pipe(int left, int right, int top, int rows, int goal) {
        public int bit(int arm, int row) { return 1 << (arm * rows + row); }

        private int crossing(int from, int to) {
            if (Math.abs(to - from) != 1) return 0;
            int row = from / STRIDE - top;
            if (row < 0 || row >= rows) return 0;
            int col = Math.max(from, to) % STRIDE;
            return col == left ? bit(0, row) : col == right ? bit(1, row) : 0;
        }
    }

    /** A stroke includes its source and final cell, even when reflected back to its source. */
    public record Route(int[] cells, int heated) {
        public int end() { return cells[cells.length - 1]; }
    }

    /** The client keeps this result until the next edit. Stamping recomputes it on the server. */
    public record Drawing(Route[] routes, int used, int heated, boolean solved) {}

    public final int level, budget;
    public final Pipe pipe;
    public final long seed;
    public final int[] pads, entries, exits;
    public final String draft, solution;
    private final int[] mount = new int[STRIDE * STRIDE];
    private final int[] directions;

    private static Pattern[][] loadPatterns() {
        var file = FoldlineGame.class.getResourceAsStream("/data/frostedresearch/foldline/patterns.json");
        try (var reader = new InputStreamReader(Objects.requireNonNull(file), StandardCharsets.UTF_8)) {
            return new Gson().fromJson(reader, Pattern[][].class);
        } catch (java.io.IOException error) {
            throw new java.io.UncheckedIOException(error);
        }
    }

    public FoldlineGame(int level, long seed) {
        this.seed = seed;
        this.level = level;
        Random random = new Random(seed);
        Pattern base = PATTERNS[level][random.nextInt(PATTERNS[level].length)];
        budget = base.budget > 0 ? base.budget : 3 + level;
        pipe = base.pipe;
        if (base.directions != null) {
            pads = base.pads.clone();
            entries = base.entries.clone();
            exits = base.exits.clone();
            directions = base.directions;
            draft = base.draft;
            solution = base.solution;
        } else {
            int[] x = axis(random), y = axis(random);
            boolean transpose = random.nextBoolean();
            boolean flipMirror = (x[0] > x[2]) != (y[0] > y[2]);
            draft = orient(base.draft, flipMirror);
            solution = orient(base.solution, flipMirror);
            pads = Arrays.stream(base.pads).map(p -> cell(x[p % 3], y[p / 3], transpose)).toArray();
            entries = Arrays.stream(base.entries).map(p -> port(p, x, y, transpose)).toArray();
            exits = Arrays.stream(base.exits).map(p -> port(p, x, y, transpose)).toArray();
            directions = Arrays.stream(entries).map(p -> {
                if (p / STRIDE == 0) return 2;
                if (p % STRIDE == 6) return 3;
                return p / STRIDE == 6 ? 0 : 1;
            }).toArray();
        }
        Arrays.fill(mount, -1);
        for (int i = 0; i < pads.length; i++) mount[pads[i]] = i;
    }

    // Choose three distinct lines on each axis. Their order must preserve intersections.
    private static int[] axis(Random random) {
        int[] lines = random.ints(1, 6).distinct().limit(3).sorted().toArray();
        if (random.nextBoolean()) { int swap = lines[0]; lines[0] = lines[2]; lines[2] = swap; }
        return lines;
    }
    private static String orient(String mirrors, boolean flip) {
        return flip ? mirrors.replace('1', 'x').replace('2', '1').replace('x', '2') : mirrors;
    }
    private static int cell(int x, int y, boolean transpose) {
        return transpose ? y + STRIDE * x : x + STRIDE * y;
    }
    private static int port(int port, int[] x, int[] y, boolean transpose) {
        int line = port % 3, left = x[0] < x[2] ? 0 : 6, top = y[0] < y[2] ? 0 : 6;
        return switch (port / 3) {
            case 0 -> cell(x[line], top, transpose);
            case 1 -> cell(6 - left, y[line], transpose);
            case 2 -> cell(x[line], 6 - top, transpose);
            default -> cell(left, y[line], transpose);
        };
    }
    public String initialLayout() { return draft; }
    public boolean valid(String mirrors) {
        return mirrors.length() == pads.length && mirrors.chars().allMatch(c -> c >= '0' && c <= '2');
    }
    @Override public boolean canReroll() { return PATTERNS[level].length > 1; }

    /** Visit each point in order, stopping at the boundary or on returning to the core. */
    private Route trace(String mirrors, int ray) {
        int position = entries[ray], direction = directions[ray], heated = 0;
        var cells = new IntArrayList();
        cells.add(position);
        do {
            int previous = position;
            position += STEP[direction];
            cells.add(position);
            if (pipe != null) heated |= pipe.crossing(previous, position);
            if (position == entries[ray]) break;
            int i = mount[position];
            if (i >= 0) {
                char mirror = mirrors.charAt(i);
                if (mirror == '1') direction ^= 1;
                if (mirror == '2') direction ^= 3;
            }
        } while (position % STRIDE != 0 && position % STRIDE != 6 && position / STRIDE != 0 && position / STRIDE != 6);
        return new Route(cells.toIntArray(), heated);
    }

    /** Trace each ray once. A pipe section shared by several rays contributes only once. */
    public Drawing evaluate(String mirrors) {
        int used = (int) mirrors.chars().filter(c -> c != '0').count();
        var routes = new Route[entries.length];
        int heated = 0;
        boolean solved = used <= budget;
        for (int ray = 0; ray < routes.length; ray++) {
            Route route = routes[ray] = trace(mirrors, ray);
            heated |= route.heated;
            if (ray < exits.length && route.end() != exits[ray]) solved = false;
        }
        if (pipe != null && Integer.bitCount(heated) < pipe.goal) solved = false;
        return new Drawing(routes, used, heated, solved);
    }

    public boolean solved(String mirrors) {
        return valid(mirrors) && evaluate(mirrors).solved;
    }
}
