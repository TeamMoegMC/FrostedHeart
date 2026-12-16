package com.teammoeg.frostedresearch.knowledge.game;

import com.google.gson.Gson;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntArrays;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;
import java.util.Random;

/** Five by five drafting grid inside a ring of labelled ports. Empty mounts transmit straight through. */
public final class FoldlineGame implements DeskDrawing {
    public static final ResourceLocation ID = new ResourceLocation("frostedresearch", "foldline");
    /** Fixed U-tube drawing with one bottom inlet and one top outlet. */
    public static final int HEAT = 3;
    public static final int STRIDE = 7;
    private static final int[] STEP = {-STRIDE, 1, STRIDE, -1};
    /** Explicit sources select fixed grid cells. Other patterns use the original randomized 3x3 template. */
    private record Pattern(int[] pads, int[] entries, int[] exits, String draft, String solution,
                           Source[] sources, int budget, Pipe pipe) {}
    private static final Pattern[][] PATTERNS = loadPatterns();

    /** Direction follows STEP. A bidirectional source emits along both ends of the same axis. */
    public record Source(int cell, int direction, boolean bidirectional) {
        private static Source inlet(int cell) {
            int direction = cell / STRIDE == 0 ? 2 : cell % STRIDE == STRIDE - 1 ? 3
                    : cell / STRIDE == STRIDE - 1 ? 0 : 1;
            return new Source(cell, direction, false);
        }
    }

    /** Each heated section occupies one grid cell, aligned with the sources and mirror mounts. */
    public record Pipe(int left, int right, int top, int rows, int goal) {
        public int cell(int arm, int row) { return (top + row) * STRIDE + (arm == 0 ? left : right); }

        public int section(int cell) {
            int row = cell / STRIDE - top;
            if (row < 0 || row >= rows) return 0;
            int col = cell % STRIDE;
            return col == left ? 1 << row : col == right ? 1 << (rows + row) : 0;
        }
    }

    /** One continuous stroke per source, from end to end for a bidirectional source. */
    public record Route(int[] cells, int heated) {
        public int end() { return cells[cells.length - 1]; }
    }

    /** The client keeps this result until the next edit. Stamping recomputes it on the server. */
    public record Drawing(Route[] routes, int used, int heated, boolean solved) {}

    public final int level, budget;
    public final Pipe pipe;
    public final long seed;
    public final int[] pads, exits;
    public final Source[] sources;
    public final String draft, solution;
    private final int[] mount = new int[STRIDE * STRIDE];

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
        if (base.sources != null) {
            pads = base.pads.clone();
            sources = base.sources.clone();
            exits = base.exits.clone();
            draft = base.draft;
            solution = base.solution;
        } else {
            int[] x = axis(random), y = axis(random);
            boolean transpose = random.nextBoolean();
            boolean flipMirror = (x[0] > x[2]) != (y[0] > y[2]);
            draft = orient(base.draft, flipMirror);
            solution = orient(base.solution, flipMirror);
            pads = Arrays.stream(base.pads).map(p -> cell(x[p % 3], y[p / 3], transpose)).toArray();
            sources = Arrays.stream(base.entries).mapToObj(p -> Source.inlet(port(p, x, y, transpose))).toArray(Source[]::new);
            exits = Arrays.stream(base.exits).map(p -> port(p, x, y, transpose)).toArray();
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

    private Route trace(String mirrors, Source source) {
        var cells = new IntArrayList();
        cells.add(source.cell);
        int heated = 0;
        if (source.bidirectional) {
            heated = extend(mirrors, source.cell, source.direction ^ 2, cells);
            // The opposite half now ends at the source, ready to continue from the same cell.
            IntArrays.reverse(cells.elements(), 0, cells.size());
        }
        heated |= extend(mirrors, source.cell, source.direction, cells);
        return new Route(cells.toIntArray(), heated);
    }

    /** Follow one emission until it reaches the boundary or returns to the source. */
    private int extend(String mirrors, int origin, int direction, IntArrayList cells) {
        int position = origin, heated = 0;
        do {
            position += STEP[direction];
            cells.add(position);
            if (pipe != null) heated |= pipe.section(position);
            if (position == origin) break;
            int i = mount[position];
            if (i >= 0) {
                char mirror = mirrors.charAt(i);
                if (mirror == '1') direction ^= 1;
                if (mirror == '2') direction ^= 3;
            }
        } while (position % STRIDE != 0 && position % STRIDE != 6 && position / STRIDE != 0 && position / STRIDE != 6);
        return heated;
    }

    /** Trace each ray once. A pipe section shared by several rays contributes only once. */
    public Drawing evaluate(String mirrors) {
        int used = (int) mirrors.chars().filter(c -> c != '0').count();
        var routes = new Route[sources.length];
        int heated = 0;
        boolean solved = used <= budget;
        for (int ray = 0; ray < routes.length; ray++) {
            Route route = routes[ray] = trace(mirrors, sources[ray]);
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
