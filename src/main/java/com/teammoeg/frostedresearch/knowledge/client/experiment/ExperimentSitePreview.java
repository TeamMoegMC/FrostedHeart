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
package com.teammoeg.frostedresearch.knowledge.client.experiment;

import com.simibubi.create.AllSpecialTextures;
import com.simibubi.create.CreateClient;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenchBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenches;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSite;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSitePacket;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableActionPacket;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 客户端的场地检查：实验台界面看到的实时检查，以及「构建实验空间」在世界里的预览。预览期间每刻用 Create 的描边画出方框、
 * 不平的地面、被遮挡的列、漏风点和已找到的方块，颜色随场地总色变化；检查有变化时给出提示音。
 * <p>
 * Site checks on the client: the live check behind the table screen and the world preview started by "build the
 * experiment space". While previewing, Create's outliner draws the box, uneven floor, covered columns, leaks and
 * found blocks every tick in the site's colour, and changes in the check are heard.
 */
@Mod.EventBusSubscriber(modid = FRMain.MODID, value = Dist.CLIENT)
public final class ExperimentSitePreview {
    /**
     * Colours of the box by site tone, and of the problem and found cells.
     */
    public static final int GOOD = 0x5FD16A, WARN = 0xF0A030, BAD = 0xE0483C, FOUND = 0x7FE08A;
    /**
     * Colours of the benches: supplying, kept for a product, spare, not needed, held by another table.
     */
    public static final int SUPPLY = 0x5FD16A, PRODUCT = 0x4A9CF0, SPARE = 0xA0A0A0, UNUSED = 0xF0A030, HELD = 0xB466E8;
    private static final String BOX = "frostedresearch_experiment_box", FLOOR = "frostedresearch_experiment_floor",
            COVERED = "frostedresearch_experiment_covered", LEAKS = "frostedresearch_experiment_leaks",
            FOUND_CELLS = "frostedresearch_experiment_found", BENCH = "frostedresearch_experiment_bench_",
            OCCUPIED = "frostedresearch_experiment_occupied_";
    /**
     * The bench and occupied-box outlines drawn last tick, removed when the preview ends.
     */
    private static final java.util.Set<String> SHOWN = new java.util.HashSet<>();
    /**
     * How far the player can look at a previewed bench to read its label, beyond the usual reach.
     */
    public static final double LABEL_RANGE = 12;
    /**
     * The previewed bench the player looks at, or null.
     */
    private static BlockPos targeted;

    /**
     * 一项实验场地的最新检查。 / The latest check of one experiment's site.
     *
     * @param received 收到时的游戏刻，尚未收到为 -1 / game time it arrived, -1 before the first check
     */
    public record Watched(ResourceKey<Level> dimension, BlockPos table, UUID run, String requirement,
                          ExperimentSite.Scan scan, long received) {
        public boolean is(BlockPos table, UUID run, String requirement) {
            return this.table.equals(table) && Objects.equals(this.run, run) && this.requirement.equals(requirement);
        }
    }

    private static Watched screen, preview;
    private static String previewTitle = "";

    private ExperimentSitePreview() {
    }

    /**
     * The open screen's live check of one experiment, once the server has sent it.
     */
    public static Optional<Watched> screen(BlockPos table, UUID run, String requirement) {
        return screen != null && screen.is(table, run, requirement) && screen.received() >= 0 ? Optional.of(screen) : Optional.empty();
    }

    /**
     * The site being previewed in the world.
     */
    public static Optional<Watched> preview() {
        return Optional.ofNullable(preview);
    }

    public static String previewTitle() {
        return previewTitle;
    }

    /**
     * What a previewed bench is for, for the line above it.
     */
    public static Optional<ExperimentBenches.Mark> mark(BlockPos bench) {
        if (preview == null) return Optional.empty();
        for (var mark : preview.scan().benches()) if (mark.pos().equals(bench)) return Optional.of(mark);
        return Optional.empty();
    }

    /**
     * The previewed bench under the crosshair, within {@link #LABEL_RANGE}; null when there is none.
     */
    public static BlockPos targeted() {
        return targeted;
    }

    /**
     * A bench's colour by its part in the previewed experiment.
     */
    public static int color(ExperimentBenches.Role role) {
        return switch (role) {
            case MATERIAL -> SUPPLY;
            case PRODUCT -> PRODUCT;
            case SPARE -> SPARE;
            case UNUSED -> UNUSED;
            case HELD -> HELD;
            case OUTSIDE, BLOCKED, MISSING -> BAD;
        };
    }

    public static boolean previewing(BlockPos table, UUID run, String requirement) {
        return preview != null && preview.is(table, run, requirement);
    }

    /**
     * Subscribes the open screen to one experiment's live checks.
     */
    public static void watchScreen(BlockPos table, UUID run, String requirement) {
        if (run == null || screen != null && screen.is(table, run, requirement)) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        screen = new Watched(level.dimension(), table, run, requirement, ExperimentSite.Scan.NONE, -1);
        FRNetwork.INSTANCE.sendToServer(new ExperimentTableActionPacket(table, ExperimentTableActionPacket.Action.WATCH, run.toString(), requirement));
    }

    public static void unwatchScreen(BlockPos table) {
        if (screen == null || !screen.table().equals(table)) return;
        FRNetwork.INSTANCE.sendToServer(new ExperimentTableActionPacket(table, ExperimentTableActionPacket.Action.UNWATCH, "", ""));
        screen = null;
    }

    /**
     * 开始在世界里预览一项实验的场地；同一时间只预览一处。 / Starts previewing one experiment's site; one at a time.
     */
    public static void startPreview(BlockPos table, UUID run, String requirement, String title) {
        var level = Minecraft.getInstance().level;
        if (level == null || run == null) return;
        if (preview != null && !preview.table().equals(table)) endPreview(true);
        preview = new Watched(level.dimension(), table, run, requirement,
                screen != null && screen.is(table, run, requirement) ? screen.scan() : ExperimentSite.Scan.NONE, -1);
        previewTitle = title;
        FRNetwork.INSTANCE.sendToServer(new ExperimentTableActionPacket(table, ExperimentTableActionPacket.Action.PREVIEW, run.toString(), requirement));
    }

    public static void endPreview(boolean tellServer) {
        if (preview == null) return;
        if (tellServer)
            FRNetwork.INSTANCE.sendToServer(new ExperimentTableActionPacket(preview.table(), ExperimentTableActionPacket.Action.END_PREVIEW, "", ""));
        preview = null;
        previewTitle = "";
        targeted = null;
        clearOutlines();
    }

    /**
     * A check from the server; an empty one ends the preview at that table.
     */
    public static void receive(ExperimentSitePacket packet) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        if (packet.run().isEmpty()) {
            if (preview != null && preview.table().equals(packet.table())) endPreview(false);
            return;
        }
        UUID run;
        try {
            run = UUID.fromString(packet.run());
        } catch (IllegalArgumentException invalid) {
            return;
        }
        Watched arrived = new Watched(level.dimension(), packet.table(), run, packet.requirement(), packet.scan(), level.getGameTime());
        if (screen != null && screen.is(packet.table(), run, packet.requirement())) screen = arrived;
        if (preview != null && preview.is(packet.table(), run, packet.requirement())) {
            boolean started = level.getBlockEntity(packet.table()) instanceof ExperimentTableBlockEntity table && table.started();
            if (preview.received() >= 0) chime(preview.scan(), arrived.scan(), started);
            preview = arrived;
        }
    }

    /**
     * Plays a soft cue when previewed lines start or stop holding, and a chime once everything holds, the benches
     * included; while a run is going the table's own resume sound says that instead.
     */
    private static void chime(ExperimentSite.Scan before, ExperimentSite.Scan after, boolean started) {
        int better = 0, worse = 0;
        List<ExperimentReport.Line> old = before.lines();
        for (ExperimentReport.Line line : after.lines()) {
            if (!line.pauses()) continue;
            for (ExperimentReport.Line was : old)
                if (was.key().equals(line.key()) && was.args().size() == line.args().size() && sameName(was, line)) {
                    if (line.ok() && !was.ok()) better++;
                    else if (!line.ok() && was.ok()) worse++;
                    break;
                }
        }
        if (ready(after) && !ready(before) && !started)
            play(FRContents.Sounds.EXPERIMENT_READY.get(), 1.0F);
        else if (better > 0) play(FRContents.Sounds.EXPERIMENT_CHECK.get(), 1.6F);
        else if (worse > 0) play(FRContents.Sounds.EXPERIMENT_CHECK.get(), 0.7F);
    }

    /**
     * Whether a check has a box and every line of it holds, the benches included.
     */
    private static boolean ready(ExperimentSite.Scan scan) {
        return scan.box().isPresent() && scan.lines().stream().allMatch(ExperimentReport.Line::ok);
    }

    /**
     * Lines with a named subject, such as blocks, entities, materials and products, compare by that name.
     */
    private static boolean sameName(ExperimentReport.Line a, ExperimentReport.Line b) {
        boolean named = a.key().equals("site.block") || a.key().equals("site.entity") || a.key().startsWith("bench.material") || a.key().startsWith("bench.product");
        return a.args().isEmpty() || !named || a.args().get(0).equals(b.args().get(0));
    }

    private static void play(SoundEvent sound, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, 0.6F));
    }

    public static int color(ExperimentReport.Tone tone) {
        return switch (tone) {
            case GOOD -> GOOD;
            case WARN -> WARN;
            case BAD -> BAD;
        };
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || preview == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        var level = minecraft.level;
        if (player == null || level == null || level.dimension() != preview.dimension()
                || player.distanceToSqr(Vec3.atCenterOf(preview.table())) > ExperimentTableActionPacket.PREVIEW_RANGE * ExperimentTableActionPacket.PREVIEW_RANGE
                || !(level.getBlockEntity(preview.table()) instanceof ExperimentTableBlockEntity)) {
            endPreview(player != null && level != null);
            return;
        }
        draw(preview.scan(), level.getGameTime(), level);
        // The player often stands back to see the whole box, further than the usual reach.
        HitResult hit = player.pick(LABEL_RANGE, 1.0F, false);
        targeted = hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK && mark(block.getBlockPos()).isPresent()
                ? block.getBlockPos().immutable() : null;
    }

    /**
     * Draws one tick of the preview with Create's outliner; outlines fade unless drawn again.
     */
    private static void draw(ExperimentSite.Scan scan, long time, Level level) {
        var box = scan.box().orElse(null);
        if (box == null) {
            clearOutlines();
            return;
        }
        int color = color(scan.tone());
        if (scan.tone() == ExperimentReport.Tone.GOOD) {
            // A slow breath on green, so a ready site reads as alive.
            float breath = 0.75F + 0.25F * (float) Math.sin(time / 6.0);
            color = scale(color, breath);
        }
        AABB bounds = new AABB(box.minX(), box.bottom(), box.minZ(), box.maxX() + 1, box.top() + 1, box.maxZ() + 1);
        CreateClient.OUTLINER.showAABB(BOX, bounds).colored(color).lineWidth(1 / 16F).disableLineNormals();
        cluster(FLOOR, cells(box, scan.cells().badFloor(), box.floorY()), BAD, true);
        cluster(COVERED, cells(box, scan.cells().covered(), box.top()), WARN, true);
        cluster(LEAKS, scan.cells().leaks(), BAD, true);
        cluster(FOUND_CELLS, scan.cells().found(), FOUND, false);

        java.util.Set<String> shown = new java.util.HashSet<>();
        for (var mark : scan.benches()) {
            BlockPos pos = mark.pos();
            boolean locked = level.getBlockEntity(pos) instanceof ExperimentBenchBlockEntity bench && bench.lockKind() != null;
            boolean problem = mark.role() == ExperimentBenches.Role.OUTSIDE || mark.role() == ExperimentBenches.Role.BLOCKED
                    || mark.role() == ExperimentBenches.Role.MISSING;
            String slot = BENCH + pos.asLong();
            // A locked bench, part of the running experiment, is drawn bolder.
            var params = CreateClient.OUTLINER.showAABB(slot, new AABB(pos).deflate(0.04)).colored(color(mark.role()))
                    .lineWidth(locked ? 1 / 10F : 1 / 20F).disableLineNormals();
            if (problem) params.withFaceTexture(AllSpecialTextures.CHECKERED);
            shown.add(slot);
            if (mark.role() == ExperimentBenches.Role.BLOCKED) {
                // The cell standing on the bench is what keeps it from counting.
                CreateClient.OUTLINER.showAABB(slot + "_above", new AABB(pos.above()).deflate(0.02)).colored(BAD).lineWidth(1 / 24F)
                        .disableLineNormals().withFaceTexture(AllSpecialTextures.CHECKERED);
                shown.add(slot + "_above");
            }
        }
        int index = 0;
        for (var other : scan.occupied()) {
            String slot = OCCUPIED + index++;
            CreateClient.OUTLINER.showAABB(slot, new AABB(other.minX(), other.bottom(), other.minZ(), other.maxX() + 1, other.top() + 1, other.maxZ() + 1))
                    .colored(HELD).lineWidth(1 / 16F).disableLineNormals();
            shown.add(slot);
        }
        for (String gone : SHOWN) if (!shown.contains(gone)) CreateClient.OUTLINER.remove(gone);
        SHOWN.clear();
        SHOWN.addAll(shown);
    }

    private static void cluster(String slot, List<BlockPos> cells, int color, boolean faces) {
        if (cells.isEmpty()) {
            CreateClient.OUTLINER.remove(slot);
            return;
        }
        var params = CreateClient.OUTLINER.showCluster(slot, cells).colored(color).lineWidth(1 / 24F).disableLineNormals();
        if (faces) params.withFaceTexture(AllSpecialTextures.CHECKERED);
    }

    private static List<BlockPos> cells(ExperimentSite.Box box, java.util.BitSet columns, int y) {
        List<BlockPos> cells = new ArrayList<>();
        for (int index = columns.nextSetBit(0); index >= 0; index = columns.nextSetBit(index + 1))
            cells.add(new BlockPos(box.minX() + index / box.size(), y, box.minZ() + index % box.size()));
        return cells;
    }

    private static int scale(int rgb, float factor) {
        int r = Math.min(255, (int) (((rgb >> 16) & 0xFF) * factor)), g = Math.min(255, (int) (((rgb >> 8) & 0xFF) * factor)),
                b = Math.min(255, (int) ((rgb & 0xFF) * factor));
        return (r << 16) | (g << 8) | b;
    }

    private static void clearOutlines() {
        for (String slot : List.of(BOX, FLOOR, COVERED, LEAKS, FOUND_CELLS)) CreateClient.OUTLINER.remove(slot);
        for (String slot : SHOWN) CreateClient.OUTLINER.remove(slot);
        SHOWN.clear();
    }

    @Mod.EventBusSubscriber(modid = FRMain.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        private Registration() {
        }

        @SubscribeEvent
        public static void overlays(RegisterGuiOverlaysEvent event) {
            event.registerAboveAll("experiment_site", ExperimentSiteHud.OVERLAY);
        }
    }
}
