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
package com.teammoeg.frostedresearch.knowledge.experiment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import java.util.Optional;
import java.util.UUID;

/**
 * 一张实验台上已开工的一次实验，存在队伍数据里。开工后由 {@link ExperimentRunClock} 按时间推进，区块卸载也照常计时；
 * 实验台在场时只把「世界被改动」写进 {@link #hold()}，并在加载后落地 {@link #outcome()}。
 * <p>
 * One started run on an experiment table, kept in the team's data. Once started, {@link ExperimentRunClock} advances it
 * with time whether or not its chunk is loaded. The table, while loaded, only reports changes to the world through
 * {@link #hold()} and carries out the {@link #outcome()} once it is loaded.
 * <p>
 * A run exists from the start until its table settles it, stops it or is broken; the clock never removes one.
 */
public final class ExperimentRun {
    /**
     * 到点后的结果，等实验台落地。 / What the finished run leaves for its table to carry out.
     */
    public enum Outcome {
        /** Still running or paused. */
        NONE,
        /** Counted for the research: the table uses up its materials and puts out its products. */
        SETTLE,
        /** Not counted: the table only unlocks its benches. */
        RELEASE
    }

    /**
     * The requirement codecs build one another: initialising {@link ProjectRequirement.Researchers} before
     * {@link ProjectRequirement} would leave the space codec with a null researchers codec, so the requirement class
     * goes first. Read before {@link #CODEC} below, in field order.
     */
    @SuppressWarnings("unused")
    private static final Codec<ProjectRequirement> REQUIREMENT_CODECS_FIRST = ProjectRequirement.CODEC;

    /** The site box of a run, around its table. */
    private static final Codec<ExperimentSite.Box> BOX_CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("table").forGetter(ExperimentSite.Box::table),
            Codec.INT.fieldOf("radius").forGetter(ExperimentSite.Box::radius),
            Codec.INT.fieldOf("height").forGetter(ExperimentSite.Box::height)
    ).apply(i, ExperimentSite.Box::new));

    private static final Codec<ExperimentTableBlockEntity.Status> STATUS_CODEC = Codec.STRING.xmap(
            name -> name.equals(ExperimentTableBlockEntity.Status.PAUSED.name()) ? ExperimentTableBlockEntity.Status.PAUSED
                    : ExperimentTableBlockEntity.Status.RUNNING, ExperimentTableBlockEntity.Status::name);

    private static final Codec<Outcome> OUTCOME_CODEC = Codec.STRING.xmap(name -> {
        for (Outcome outcome : Outcome.values()) if (outcome.name().equals(name)) return outcome;
        return Outcome.NONE;
    }, Outcome::name);

    /** Groups existing flat clock fields so old saves decode with their original names. */
    private record Timing(long syncTime, boolean staffed, List<ExperimentBenches.Use> benches, Optional<ResearchRig> rig) {
        static final MapCodec<Timing> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.LONG.optionalFieldOf("sync_time", 0L).forGetter(Timing::syncTime),
                Codec.BOOL.optionalFieldOf("staffed", false).forGetter(Timing::staffed),
                CompoundTag.CODEC.listOf().xmap(tags -> tags.stream().map(ExperimentBenches.Use::read).flatMap(Optional::stream).toList(),
                        (List<ExperimentBenches.Use> uses) -> uses.stream().map(ExperimentBenches.Use::write).toList())
                        .optionalFieldOf("authorized_benches", List.of()).forGetter(Timing::benches),
                ResearchRig.CODEC.optionalFieldOf("rig").forGetter(Timing::rig)
        ).apply(i, Timing::new));
    }

    Optional<ResearchRig> rig = Optional.empty();
    boolean staffed;
    List<ExperimentBenches.Use> authorizedBenches = List.of();
    public static final Codec<ExperimentRun> CODEC = RecordCodecBuilder.create(i -> i.group(
            Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(run -> run.dimension),
            BlockPos.CODEC.fieldOf("pos").forGetter(run -> run.pos),
            UUIDUtil.CODEC.fieldOf("table_id").forGetter(run -> run.tableId),
            UUIDUtil.CODEC.fieldOf("run").forGetter(run -> run.run),
            Codec.STRING.fieldOf("requirement").forGetter(run -> run.requirement),
            UUIDUtil.CODEC.fieldOf("session").forGetter(run -> run.session),
            BOX_CODEC.optionalFieldOf("box").forGetter(run -> run.box),
            ProjectRequirement.Researchers.CODEC.optionalFieldOf("researchers").forGetter(run -> run.researchers),
            Codec.INT.optionalFieldOf("progress", 0).forGetter(run -> run.progress),
            Codec.INT.optionalFieldOf("duration", 0).forGetter(run -> run.duration),
            Codec.STRING.optionalFieldOf("hold", "").forGetter(run -> run.hold),
            STATUS_CODEC.optionalFieldOf("status", ExperimentTableBlockEntity.Status.RUNNING).forGetter(run -> run.status),
            Codec.STRING.optionalFieldOf("reason", "").forGetter(run -> run.reason),
            OUTCOME_CODEC.optionalFieldOf("outcome", Outcome.NONE).forGetter(run -> run.outcome),
            Codec.STRING.optionalFieldOf("message", "").forGetter(run -> run.message),
            Timing.CODEC.forGetter(run -> new Timing(run.syncTime, run.staffed, run.authorizedBenches, run.rig))
    ).apply(i, (dimension, pos, table, project, requirement, session, box, crew, progress, duration, hold, status, reason, outcome, message, timing) -> {
        var run = new ExperimentRun(dimension, pos, table, project, requirement, session, box, crew, progress, duration, hold, status, reason, outcome, message, timing.syncTime());
        run.staffed = timing.staffed();
        run.authorizedBenches = timing.benches();
        run.rig = timing.rig();
        return run;
    }));

    final ResourceKey<Level> dimension;
    final BlockPos pos;
    final UUID tableId, run, session;
    final String requirement;
    Optional<ExperimentSite.Box> box;
    /** The researchers the run needs, kept in step with the definition so the institute can staff it unloaded. */
    Optional<ProjectRequirement.Researchers> researchers;
    int progress, duration;
    /** The table's last word on the world: the key of the line a changed site or bench fails, empty when none. */
    String hold;
    ExperimentTableBlockEntity.Status status;
    /** Why the run is paused: {@link #hold}, a researcher state, {@code standby}, or {@code settling}; empty while it runs. */
    String reason;
    Outcome outcome;
    /** The table's message once settled: {@code completed}, {@code review:} and an objective, or {@code unavailable}. */
    String message;
    /** Game time {@link #progress} was taken at, so clients can advance it between syncs. */
    long syncTime;

    ExperimentRun(ResourceKey<Level> dimension, BlockPos pos, UUID tableId, UUID run, String requirement, UUID session,
                  Optional<ExperimentSite.Box> box, Optional<ProjectRequirement.Researchers> researchers, int progress, int duration,
                  String hold, ExperimentTableBlockEntity.Status status, String reason, Outcome outcome, String message, long syncTime) {
        this.dimension = dimension;
        this.pos = pos.immutable();
        this.tableId = tableId;
        this.run = run;
        this.requirement = requirement;
        this.session = session;
        this.box = box;
        this.researchers = researchers;
        this.progress = progress;
        this.duration = duration;
        this.hold = hold;
        this.status = status;
        this.reason = reason;
        this.outcome = outcome;
        this.message = message;
        this.syncTime = syncTime;
    }

    public ExperimentTableIndex.Key key() {
        return new ExperimentTableIndex.Key(dimension, pos);
    }

    public ResourceKey<Level> dimension() {
        return dimension;
    }

    public BlockPos pos() {
        return pos;
    }

    public UUID tableId() {
        return tableId;
    }

    public UUID run() {
        return run;
    }

    public String requirement() {
        return requirement;
    }

    public UUID session() {
        return session;
    }

    public int progress() {
        return progress;
    }

    public int duration() {
        return duration;
    }

    public String hold() {
        return hold;
    }

    public ExperimentTableBlockEntity.Status status() {
        return status;
    }

    public String reason() {
        return reason;
    }

    public Outcome outcome() {
        return outcome;
    }

    public String message() {
        return message;
    }

    public long syncTime() {
        return syncTime;
    }

    public Optional<ExperimentSite.Box> box() {
        return box;
    }

    /**
     * 札记、研究所与空间互斥看到的这次实验。待落地的实验仍占着空间和实验桌，但不再要研究员。
     * The run as the journal, the institute and the space check see it. A run waiting for its table still holds its
     * space and benches, though it no longer asks for researchers.
     */
    public ExperimentTableIndex.Entry entry() {
        return new ExperimentTableIndex.Entry(dimension, pos, run, requirement, status, progress, duration, reason, box,
                outcome == Outcome.NONE ? researchers : Optional.empty(), syncTime);
    }
}
