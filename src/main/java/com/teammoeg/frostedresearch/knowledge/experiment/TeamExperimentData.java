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
import com.teammoeg.chorda.dataholders.PersistentComponent;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 队伍已开工的实验，每张实验台最多一条。只负责保存；推进见 {@link ExperimentRunClock}，查询走 {@link ExperimentTableIndex}。
 * 知识状态的修订号供多处缓存比对，不适合放每秒都在变的进度，所以单独成一个队伍组件。
 * <p>
 * A team's started experiment runs, at most one per table. It only keeps them: {@link ExperimentRunClock} advances them
 * and {@link ExperimentTableIndex} answers queries. It is a component of its own because the knowledge state's
 * revision is compared by several caches and should not change every second with a run's progress.
 */
public final class TeamExperimentData implements PersistentComponent {
    public static final Codec<TeamExperimentData> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
            ExperimentRun.CODEC.listOf().optionalFieldOf("runs", List.of()).forGetter(data -> List.copyOf(data.runs.values())),
            ExperimentPreparation.CODEC.listOf().optionalFieldOf("preparations", List.of())
                    .forGetter(data -> List.copyOf(data.preparations.values())),
            ItemStack.CODEC.listOf().optionalFieldOf("returns", List.of()).forGetter(data -> List.copyOf(data.returns)),
            ExperimentPreparation.NOTICE_CODEC.listOf().optionalFieldOf("notices", List.of()).forGetter(data -> List.copyOf(data.notices)),
            CircuitTrial.CODEC.listOf().optionalFieldOf("circuits", List.of()).forGetter(data -> List.copyOf(data.circuits.values())),
            FieldMeasurement.CODEC.listOf().optionalFieldOf("measurements", List.of()).forGetter(data -> List.copyOf(data.measurements.values())),
            DeskAssignments.Job.CODEC.listOf().optionalFieldOf("desk_jobs", List.of()).forGetter(data -> List.copyOf(data.deskJobs.values()))
    ).apply(i, TeamExperimentData::new));

    private final Map<ExperimentTableIndex.Key, ExperimentRun> runs = new LinkedHashMap<>();
    /** One commissioned paper or calculation per drawing desk, independent of chunk and player presence. */
    final Map<ExperimentTableIndex.Key, DeskAssignments.Job> deskJobs = new LinkedHashMap<>();
    /** Field notes stay with the run when a teammate, a new book or a researcher takes over. */
    final Map<UUID, CircuitTrial> circuits = new LinkedHashMap<>();
    final Map<UUID, FieldMeasurement> measurements = new LinkedHashMap<>();

    /** A delegated rig takes precedence over field sampling, including while a player takes over that rig. */
    ExperimentRun rigFor(ResearchSampleBinding binding) {
        for (var run : runs.values())
            if (run.outcome == ExperimentRun.Outcome.NONE && run.run.equals(binding.run())
                    && run.requirement.equals(binding.requirement()) && run.rig.isPresent()) return run;
        return null;
    }
    /** Site preparations researchers are working on, one per table. */
    private final Map<ExperimentTableIndex.Key, ExperimentPreparation> preparations = new LinkedHashMap<>();
    /** Stock a preparation gave back that the warehouse had no room for, for the next teammate at a table. */
    private final List<ItemStack> returns = new ArrayList<>();
    /** Word of finished preparations for players who were offline. */
    private final List<ExperimentPreparation.Notice> notices = new ArrayList<>();
    private transient Runnable listener = () -> {
    };

    public TeamExperimentData() {
    }

    private TeamExperimentData(List<ExperimentRun> saved, List<ExperimentPreparation> prepared, List<ItemStack> returned,
                               List<ExperimentPreparation.Notice> noticed, List<CircuitTrial> trials,
                               List<FieldMeasurement> readings, List<DeskAssignments.Job> assignments) {
        for (var job : assignments) deskJobs.put(job.key(), job);
        for (var trial : readings) measurements.put(trial.binding.run(), trial);
        for (var trial : trials) circuits.put(trial.binding.run(), trial);
        for (ExperimentRun run : saved) runs.put(run.key(), run);
        for (ExperimentPreparation preparation : prepared) preparations.put(preparation.key(), preparation);
        for (ItemStack stack : returned) if (!stack.isEmpty()) returns.add(stack.copy());
        notices.addAll(noticed);
    }

    List<ItemStack> returns() {
        return List.copyOf(returns);
    }

    void addReturn(ItemStack stack) {
        if (stack.isEmpty()) return;
        returns.add(stack.copy());
        changed();
    }

    /** Hands over everything waiting to be returned. */
    List<ItemStack> takeReturns() {
        if (returns.isEmpty()) return List.of();
        List<ItemStack> taken = List.copyOf(returns);
        returns.clear();
        changed();
        return taken;
    }

    public List<ExperimentPreparation.Notice> notices() {
        return List.copyOf(notices);
    }

    void addNotice(ExperimentPreparation.Notice notice) {
        notices.add(notice);
        changed();
    }

    /** Removes and returns the notices for one player. */
    List<ExperimentPreparation.Notice> takeNotices(java.util.UUID player) {
        List<ExperimentPreparation.Notice> taken = new ArrayList<>();
        notices.removeIf(notice -> {
            if (!notice.player().equals(player)) return false;
            taken.add(notice);
            return true;
        });
        if (!taken.isEmpty()) changed();
        return taken;
    }

    public Optional<ExperimentPreparation> preparation(ExperimentTableIndex.Key table) {
        return Optional.ofNullable(preparations.get(table));
    }

    public Collection<ExperimentPreparation> preparations() {
        return List.copyOf(preparations.values());
    }

    void putPreparation(ExperimentPreparation preparation) {
        preparations.put(preparation.key(), preparation);
        changed();
    }

    Optional<ExperimentPreparation> removePreparation(ExperimentTableIndex.Key table) {
        ExperimentPreparation removed = preparations.remove(table);
        if (removed != null) changed();
        return Optional.ofNullable(removed);
    }

    @Override
    public void setPersistenceListener(Runnable listener) {
        this.listener = listener == null ? () -> {
        } : listener;
    }

    /** Marks the component for the next team checkpoint; called after any run changed in place. */
    void changed() {
        listener.run();
    }

    public Optional<ExperimentRun> get(ExperimentTableIndex.Key table) {
        return Optional.ofNullable(runs.get(table));
    }

    public Collection<ExperimentRun> runs() {
        return List.copyOf(runs.values());
    }

    /** Transfer the actual paid batch without an intermediate persistence notification. */
    boolean startPrepared(ExperimentPreparation prep, ExperimentRun run) {
        var key = run.key();
        if (!run.session().equals(prep.authorization) || preparations.get(key) != prep || runs.containsKey(key)) return false;
        preparations.remove(key);
        runs.put(key, run);
        changed();
        return true;
    }

    void put(ExperimentRun run) {
        runs.put(run.key(), run);
        changed();
    }

    Optional<ExperimentRun> remove(ExperimentTableIndex.Key table) {
        ExperimentRun removed = runs.remove(table);
        if (removed != null) changed();
        return Optional.ofNullable(removed);
    }
}
