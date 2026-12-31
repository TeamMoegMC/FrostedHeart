/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */
/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 脉络图的排版：把大小不一的方块按先后分成几列，再给它们之间的连线找路。只算坐标，不碰游戏类型；同样的输入总得到同样的结果。
 * <p>
 * 步骤：拆成互不相连的几组；每个方块按来源定列；列内反复调整次序，减少交叉；算出高度，让连线尽量平直；两列之间每段竖线各占一道，跨列的线从
 * 方块之间穿过；最后把各组按画布的比例拼在一起，没有连线的方块排在最下面。
 * <p>
 * The layout of the relations graph: boxes of different sizes fall into columns by what comes before what, and the lines
 * between them find their way. It only computes coordinates, without game types, and the same input always gives the same
 * result.
 * <p>
 * Steps: split into groups that share no line; give each box a column by its sources; reorder the columns to cut
 * crossings; choose heights that keep lines straight; give every upright stretch between two columns a lane of its own,
 * while longer lines pass between the boxes; then put the groups together in the proportions of the canvas, boxes without
 * lines at the bottom.
 */
public final class KnowledgeGraphLayout {
    /** @param left room kept free before the box's left edge, where the lines into it are joined */
    public record Box(int width, int height, int left) {
    }

    /** A line from one box's right edge to another's left edge, at heights measured from each box's top. */
    public record Line(int from, int exitY, int to, int entryY) {
    }

    /** Where a line leaves; lines leaving from the same place share their way until they part. */
    private record Exit(int box, int y) {
    }

    /** Free space between two boxes, between a box and a passing line, and between two passing lines. */
    private static final int BOX_GAP = 18, PASS_GAP = 9, LINE_GAP = 6;
    private static final int PASS_HEIGHT = 4;
    /** Between two columns: from the boxes to the first lane, what is free besides the lanes, and the width of a lane. */
    private static final int LANE_START = 8, COLUMN_GAP = 16, LANE_WIDTH = 6;
    /** How far apart upright stretches in the same lane stay. */
    private static final int LANE_CLEARANCE = 3;
    private static final int GROUP_GAP_X = 20, GROUP_GAP_Y = 30;
    /** The canvas is about this much wider than high. */
    private static final double PROPORTION = 1.7;
    private static final int ORDER_SWEEPS = 60, HEIGHT_SWEEPS = 21;
    /** How much a line pulls at a box: on the side a sweep comes from, on the other, and what holds a box without lines. */
    private static final int LEADING = 30, TRAILING = 10, IDLE = 1;

    /** The top left corner of every box. */
    public final int[] x, y;
    /** The corners of every line as x, y pairs; empty for a line that {@link #closing} names. */
    public final List<int[]> routes;
    public final int width, height;

    private final List<Box> boxes;
    private final List<Line> lines;

    public KnowledgeGraphLayout(List<Box> boxes, List<Line> lines) {
        this.boxes = boxes;
        this.lines = lines;
        x = new int[boxes.size()];
        y = new int[boxes.size()];
        int[][] corners = new int[lines.size()][0];
        boolean[] closing = closing(boxes.size(), lines);
        int[] columns = columns(closing);
        List<Group> groups = new ArrayList<>(), alone = new ArrayList<>();
        for (List<Integer> members : together()) (members.size() == 1 ? alone : groups).add(new Group(members, columns, closing));
        // The largest first, on shelves about as wide as the canvas is in proportion.
        groups.sort(Comparator.comparingInt((Group group) -> group.members.size()).reversed());
        double area = Stream.concat(groups.stream(), alone.stream())
                .mapToDouble(group -> (double) (group.width + GROUP_GAP_X) * (group.height + GROUP_GAP_Y)).sum();
        int shelf = Math.max(groups.isEmpty() ? 0 : groups.get(0).width, (int) Math.sqrt(PROPORTION * area));
        int left = 0, top = 0, right = 0, bottom = 0;
        for (Group group : groups) {
            if (left > 0 && left + group.width > shelf) {
                left = 0;
                top = bottom + GROUP_GAP_Y;
            }
            group.place(left, top, corners);
            right = Math.max(right, left + group.width);
            bottom = Math.max(bottom, top + group.height);
            left += group.width + GROUP_GAP_X;
        }
        // Boxes no line reaches fill columns below the others, each going where the column is shortest.
        int step = alone.stream().mapToInt(group -> group.width).max().orElse(0) + GROUP_GAP_X;
        int[] tops = new int[Math.max(1, (shelf + GROUP_GAP_X) / step)];
        Arrays.fill(tops, groups.isEmpty() ? 0 : bottom + GROUP_GAP_Y);
        for (Group group : alone) {
            int column = 0;
            for (int c = 1; c < tops.length; c++) if (tops[c] < tops[column]) column = c;
            group.place(column * step, tops[column], corners);
            right = Math.max(right, column * step + group.width);
            bottom = Math.max(bottom, tops[column] + group.height);
            tops[column] += group.height + BOX_GAP;
        }
        routes = List.of(corners);
        width = right;
        height = bottom;
    }

    /**
     * Which lines lead back to something before them; following the others never returns to where it began. They are
     * found depth first, from the boxes nothing leads to and then in the given order.
     */
    public static boolean[] closing(int boxes, List<Line> lines) {
        List<List<Integer>> leaving = lists(boxes);
        boolean[] entered = new boolean[boxes], closing = new boolean[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            leaving.get(lines.get(i).from()).add(i);
            entered[lines.get(i).to()] = true;
        }
        int[] visits = new int[boxes];
        for (int box = 0; box < boxes; box++) if (!entered[box]) visit(box, lines, leaving, visits, closing);
        for (int box = 0; box < boxes; box++) if (visits[box] == 0) visit(box, lines, leaving, visits, closing);
        return closing;
    }

    /** {@code visits} is 1 while a box's lines are being followed and 2 afterwards. */
    private static void visit(int box, List<Line> lines, List<List<Integer>> leaving, int[] visits, boolean[] closing) {
        visits[box] = 1;
        for (int line : leaving.get(box)) {
            int to = lines.get(line).to();
            if (visits[to] == 1) closing[line] = true;
            else if (visits[to] == 0) visit(to, lines, leaving, visits, closing);
        }
        visits[box] = 2;
    }

    /** Every box stands right of all it draws from. */
    private int[] columns(boolean[] closing) {
        int count = boxes.size();
        List<Set<Integer>> before = new ArrayList<>(), after = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            before.add(new LinkedHashSet<>());
            after.add(new LinkedHashSet<>());
        }
        for (int i = 0; i < lines.size(); i++)
            if (!closing[i]) {
                after.get(lines.get(i).from()).add(lines.get(i).to());
                before.get(lines.get(i).to()).add(lines.get(i).from());
            }
        int[] columns = new int[count], waiting = new int[count];
        List<Integer> order = new ArrayList<>();
        for (int box = 0; box < count; box++) {
            waiting[box] = before.get(box).size();
            if (waiting[box] == 0) order.add(box);
        }
        for (int i = 0; i < order.size(); i++)
            for (int next : after.get(order.get(i))) {
                columns[next] = Math.max(columns[next], columns[order.get(i)] + 1);
                if (--waiting[next] == 0) order.add(next);
            }
        // A box that feeds more than it draws from moves up to what it feeds, which leaves fewer long lines.
        for (int i = order.size() - 1; i >= 0; i--) {
            int box = order.get(i);
            if (after.get(box).size() > before.get(box).size())
                columns[box] = after.get(box).stream().mapToInt(next -> columns[next]).min().orElseThrow() - 1;
        }
        return columns;
    }

    /** The boxes that lines hold together, as groups in the order of their first box. */
    private Iterable<List<Integer>> together() {
        int[] root = new int[boxes.size()];
        Arrays.setAll(root, i -> i);
        for (Line line : lines) root[root(root, line.from())] = root(root, line.to());
        Map<Integer, List<Integer>> groups = new LinkedHashMap<>();
        for (int box = 0; box < root.length; box++) groups.computeIfAbsent(root(root, box), ignored -> new ArrayList<>()).add(box);
        return groups.values();
    }

    private static int root(int[] root, int box) {
        while (root[box] != box) box = root[box] = root[root[box]];
        return box;
    }

    private static <T> List<List<T>> lists(int count) {
        List<List<T>> lists = new ArrayList<>();
        for (int i = 0; i < count; i++) lists.add(new ArrayList<>());
        return lists;
    }

    /** What takes up room in a column: a box, or a line on its way further. */
    private static final class Cell {
        final int box, height;
        final List<Piece> in = new ArrayList<>(), out = new ArrayList<>();
        /** Its place in the column, and the place its neighbours would give it. */
        int order;
        double wish;
        int y;
        int left, right;

        Cell(int box, int height) {
            this.box = box;
            this.height = height;
        }

        int gap(Cell below) {
            return box >= 0 && below.box >= 0 ? BOX_GAP : box >= 0 || below.box >= 0 ? PASS_GAP : LINE_GAP;
        }
    }

    /** The part of a line between two neighbouring columns; {@code turn} is where it goes up or down. */
    private static final class Piece {
        final Cell from, to;
        final int fromY, toY;
        int turn;

        Piece(Cell from, int fromY, Cell to, int toY) {
            this.from = from;
            this.fromY = fromY;
            this.to = to;
            this.toY = toY;
            from.out.add(this);
            to.in.add(this);
        }

        int start() {
            return from.y + fromY;
        }

        int end() {
            return to.y + toY;
        }

        int compareStart(Piece other) {
            return from != other.from ? Integer.compare(from.order, other.from.order) : Integer.compare(fromY, other.fromY);
        }

        int compareEnd(Piece other) {
            return to != other.to ? Integer.compare(to.order, other.to.order) : Integer.compare(toY, other.toY);
        }
    }

    /** The upright stretch where the pieces of one line, or of several from the same place, part. */
    private static final class Upright {
        final List<Piece> pieces = new ArrayList<>();
        int top = Integer.MAX_VALUE, bottom = Integer.MIN_VALUE, lane;

        void add(Piece piece) {
            pieces.add(piece);
            top = Math.min(top, Math.min(piece.start(), piece.end()));
            bottom = Math.max(bottom, Math.max(piece.start(), piece.end()));
        }

        int start() {
            return pieces.get(0).start();
        }

        boolean down() {
            return bottom - start() > start() - top;
        }

        /** Whether the other enters a box at the height this one leaves from; turning later, this one would run into it. */
        boolean turnsBefore(Upright other) {
            return other != this && other.pieces.stream().anyMatch(piece -> Math.abs(piece.end() - start()) < 2);
        }
    }

    /** Neighbours in a column that move as one, and how high their lines would have the first of the column. */
    private static final class Block {
        final List<int[]> wishes = new ArrayList<>();
        int cells = 1, y;

        void wish(int y, int weight) {
            wishes.add(new int[]{y, weight});
        }

        void join(Block above) {
            wishes.addAll(above.wishes);
            cells += above.cells;
            settle();
        }

        /** Takes the middle one of the wishes, by weight. */
        void settle() {
            wishes.sort(Comparator.comparingInt(wish -> wish[0]));
            int left = wishes.stream().mapToInt(wish -> wish[1]).sum();
            for (int[] wish : wishes) {
                y = wish[0];
                if ((left -= 2 * wish[1]) <= 0) return;
            }
        }
    }

    /** Boxes held together by lines, laid out on their own. */
    private final class Group {
        final List<Integer> members;
        final int width, height;
        private final List<List<Cell>> columns;
        private final Map<Integer, List<Piece>> paths = new LinkedHashMap<>();

        Group(List<Integer> members, int[] column, boolean[] closing) {
            this.members = members;
            int first = members.stream().mapToInt(box -> column[box]).min().orElseThrow();
            int last = members.stream().mapToInt(box -> column[box]).max().orElseThrow();
            columns = lists(last - first + 1);
            Map<Integer, Cell> cells = new HashMap<>();
            for (int box : members) {
                Cell cell = new Cell(box, boxes.get(box).height());
                cells.put(box, cell);
                columns.get(column[box] - first).add(cell);
            }
            Map<Exit, Map<Integer, Cell>> passing = new HashMap<>();
            for (int i = 0; i < lines.size(); i++) {
                Line line = lines.get(i);
                if (closing[i] || !cells.containsKey(line.from())) continue;
                var onTheWay = passing.computeIfAbsent(new Exit(line.from(), line.exitY()), ignored -> new HashMap<>());
                List<Piece> path = new ArrayList<>();
                Cell at = cells.get(line.from());
                int leaving = line.exitY();
                for (int c = column[line.from()] + 1; c < column[line.to()]; c++) {
                    Cell next = onTheWay.get(c);
                    if (next == null) {
                        next = new Cell(-1, PASS_HEIGHT);
                        onTheWay.put(c, next);
                        columns.get(c - first).add(next);
                        new Piece(at, leaving, next, PASS_HEIGHT / 2);
                    }
                    path.add(next.in.get(0));
                    at = next;
                    leaving = PASS_HEIGHT / 2;
                }
                path.add(new Piece(at, leaving, cells.get(line.to()), line.entryY()));
                paths.put(i, path);
            }
            columns.forEach(Group::number);
            order();
            height = heights();
            width = across();
        }

        private static void number(List<Cell> column) {
            for (int i = 0; i < column.size(); i++) column.get(i).order = i;
        }

        /** Sweeps to and fro, keeping the order with the fewest crossings. */
        private void order() {
            List<List<Cell>> best = List.of();
            int fewest = Integer.MAX_VALUE;
            for (int sweep = 0; sweep < ORDER_SWEEPS && fewest > 0; sweep++) {
                boolean forward = sweep % 2 == 0;
                for (int i = 0; i < columns.size(); i++) follow(columns.get(forward ? i : columns.size() - 1 - i), forward);
                exchange();
                int crossings = crossings();
                if (crossings < fewest) {
                    fewest = crossings;
                    best = columns.stream().map(List::copyOf).toList();
                }
            }
            for (int i = 0; i < columns.size(); i++) {
                columns.set(i, new ArrayList<>(best.get(i)));
                number(columns.get(i));
            }
        }

        /** Puts each cell where the middle one of its neighbours in the column before, or behind, would have it. */
        private void follow(List<Cell> column, boolean forward) {
            List<Cell> led = new ArrayList<>();
            for (Cell cell : column) {
                double[] at = (forward ? cell.in : cell.out).stream()
                        .mapToDouble(piece -> forward ? piece.from.order * 1e6 + piece.fromY : piece.to.order * 1e6 + piece.toY).sorted().toArray();
                if (at.length == 0) continue;
                cell.wish = (at[(at.length - 1) / 2] + at[at.length / 2]) / 2;
                led.add(cell);
            }
            led.sort(Comparator.comparingDouble(cell -> cell.wish));
            // The others stay in their places.
            Iterator<Cell> next = led.iterator();
            column.replaceAll(cell -> (forward ? cell.in : cell.out).isEmpty() ? cell : next.next());
            number(column);
        }

        /** Swaps neighbours in a column while that takes away crossings. */
        private void exchange() {
            boolean changed = true;
            for (int round = 0; changed && round < 5; round++) {
                changed = false;
                for (List<Cell> column : columns)
                    for (int i = 0; i + 1 < column.size(); i++) {
                        Cell upper = column.get(i), lower = column.get(i + 1);
                        int saved = 0;
                        for (Piece a : upper.in) for (Piece b : lower.in) saved += a.compareStart(b);
                        for (Piece a : upper.out) for (Piece b : lower.out) saved += a.compareEnd(b);
                        if (saved <= 0) continue;
                        column.set(i, lower);
                        column.set(i + 1, upper);
                        lower.order = i;
                        upper.order = i + 1;
                        changed = true;
                    }
            }
        }

        private int crossings() {
            int crossings = 0;
            for (List<Cell> column : columns) {
                List<Piece> pieces = column.stream().flatMap(cell -> cell.in.stream()).toList();
                for (int i = 0; i < pieces.size(); i++)
                    for (int j = i + 1; j < pieces.size(); j++)
                        if (pieces.get(i).compareStart(pieces.get(j)) * pieces.get(i).compareEnd(pieces.get(j)) < 0) crossings++;
            }
            return crossings;
        }

        /** Lets every cell move to the height at which its lines run straight, sweeping to and fro. */
        private int heights() {
            for (List<Cell> column : columns)
                for (int i = 1; i < column.size(); i++)
                    column.get(i).y = column.get(i - 1).y + column.get(i - 1).height + column.get(i - 1).gap(column.get(i));
            for (int sweep = 0; sweep < HEIGHT_SWEEPS; sweep++) {
                boolean forward = sweep % 2 == 0;
                for (int i = 0; i < columns.size(); i++) straighten(columns.get(forward ? i : columns.size() - 1 - i), forward);
            }
            int top = columns.stream().flatMap(List::stream).mapToInt(cell -> cell.y).min().orElse(0), bottom = 0;
            for (List<Cell> column : columns)
                for (Cell cell : column) {
                    cell.y -= top;
                    bottom = Math.max(bottom, cell.y + cell.height);
                }
            return bottom;
        }

        /**
         * Puts each cell where the middle one of its lines runs straight, or as near as their order and distances allow;
         * cells that would pass each other move as one. The average instead of the middle would bend a long line a little
         * at every column, not once.
         */
        private static void straighten(List<Cell> column, boolean forward) {
            List<Block> blocks = new ArrayList<>();
            int[] offsets = new int[column.size()];
            for (int i = 0; i < column.size(); i++) {
                Cell cell = column.get(i);
                if (i > 0) offsets[i] = offsets[i - 1] + column.get(i - 1).height + column.get(i - 1).gap(cell);
                Block block = new Block();
                for (Piece piece : cell.in) block.wish(piece.start() - piece.toY - offsets[i], forward ? LEADING : TRAILING);
                for (Piece piece : cell.out) block.wish(piece.end() - piece.fromY - offsets[i], forward ? TRAILING : LEADING);
                if (block.wishes.isEmpty()) block.wish(cell.y - offsets[i], IDLE);
                block.settle();
                while (!blocks.isEmpty() && blocks.get(blocks.size() - 1).y > block.y) block.join(blocks.remove(blocks.size() - 1));
                blocks.add(block);
            }
            int i = 0;
            for (Block block : blocks) for (int n = 0; n < block.cells; n++, i++) column.get(i).y = block.y + offsets[i];
        }

        /** Places the columns side by side, with as many lanes between two as the upright stretches there need. */
        private int across() {
            int x = 0, right = 0;
            for (List<Cell> column : columns) {
                int left = 0, wide = 0;
                for (Cell cell : column)
                    if (cell.box >= 0) {
                        left = Math.max(left, boxes.get(cell.box).left());
                        wide = Math.max(wide, boxes.get(cell.box).width());
                    }
                for (Cell cell : column) {
                    cell.left = cell.box >= 0 ? x + left : x;
                    cell.right = cell.box >= 0 ? cell.left + boxes.get(cell.box).width() : x + left + wide;
                }
                right = x + left + wide;
                List<Upright> uprights = uprights(column);
                int lanes = lanes(uprights);
                for (Upright upright : uprights)
                    for (Piece piece : upright.pieces) piece.turn = right + LANE_START + upright.lane * LANE_WIDTH;
                x = right + COLUMN_GAP + lanes * LANE_WIDTH;
            }
            return right;
        }

        /** Going up, the topmost turns first, and going down the lowest, so that they do not cross each other. */
        private static List<Upright> uprights(List<Cell> column) {
            List<Upright> uprights = new ArrayList<>();
            for (Cell cell : column) {
                Map<Integer, Upright> byHeight = new LinkedHashMap<>();
                for (Piece piece : cell.out) byHeight.computeIfAbsent(piece.fromY, ignored -> new Upright()).add(piece);
                byHeight.values().stream().filter(upright -> upright.bottom > upright.top).forEach(uprights::add);
            }
            uprights.sort(Comparator.comparing(Upright::down).thenComparingInt(upright -> upright.down() ? -upright.start() : upright.start()));
            return uprights;
        }

        private static int lanes(List<Upright> uprights) {
            List<Upright> waiting = new ArrayList<>(uprights), placed = new ArrayList<>();
            int lanes = 0;
            while (!waiting.isEmpty()) {
                Upright next = waiting.stream().filter(upright -> waiting.stream().noneMatch(other -> other.turnsBefore(upright)))
                        .findFirst().orElse(waiting.get(0));
                waiting.remove(next);
                int lane = 0;
                for (Upright other : placed) if (other.turnsBefore(next)) lane = Math.max(lane, other.lane + 1);
                while (taken(placed, next, lane)) lane++;
                next.lane = lane;
                placed.add(next);
                lanes = Math.max(lanes, lane + 1);
            }
            return lanes;
        }

        private static boolean taken(List<Upright> placed, Upright next, int lane) {
            return placed.stream().anyMatch(other -> other.lane == lane
                    && other.bottom + LANE_CLEARANCE > next.top && other.top - LANE_CLEARANCE < next.bottom);
        }

        /** Writes the final coordinates of the group's boxes and lines. */
        void place(int left, int top, int[][] corners) {
            for (List<Cell> column : columns)
                for (Cell cell : column)
                    if (cell.box >= 0) {
                        x[cell.box] = left + cell.left;
                        y[cell.box] = top + cell.y;
                    }
            paths.forEach((line, path) -> {
                Corners way = new Corners();
                way.to(left + path.get(0).from.right, top + path.get(0).start());
                for (Piece piece : path) {
                    if (piece.start() != piece.end()) {
                        way.to(left + piece.turn, top + piece.start());
                        way.to(left + piece.turn, top + piece.end());
                    }
                    way.to(left + piece.to.left, top + piece.end());
                }
                corners[line] = way.points();
            });
        }
    }

    /** A way made of level and upright stretches, written down by its corners only. */
    private static final class Corners {
        private final List<int[]> points = new ArrayList<>();

        void to(int x, int y) {
            int size = points.size();
            if (size > 0 && points.get(size - 1)[0] == x && points.get(size - 1)[1] == y) return;
            if (size > 1) {
                int[] before = points.get(size - 2), last = points.get(size - 1);
                if (before[0] == last[0] && last[0] == x || before[1] == last[1] && last[1] == y) points.remove(size - 1);
            }
            points.add(new int[]{x, y});
        }

        int[] points() {
            return points.stream().flatMapToInt(Arrays::stream).toArray();
        }
    }
}
