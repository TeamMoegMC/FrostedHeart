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

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 队伍已开工的实验，每张实验台最多一条。只负责保存；推进见 {@link ExperimentRunClock}，查询走 {@link ExperimentTableIndex}。
 * 知识状态的修订号供多处缓存比对，不适合放每秒都在变的进度，所以单独成一个队伍组件。
 * <p>
 * A team's started experiment runs, at most one per table. It only keeps them: {@link ExperimentRunClock} advances them
 * and {@link ExperimentTableIndex} answers queries. It is a component of its own because the knowledge state's
 * revision is compared by several caches and should not change every second with a run's progress.
 */
public final class TeamExperimentData implements PersistentComponent {
    public static final Codec<TeamExperimentData> CODEC = ExperimentRun.CODEC.listOf().optionalFieldOf("runs", List.of()).codec()
            .xmap(TeamExperimentData::new, data -> List.copyOf(data.runs.values()));

    private final Map<ExperimentTableIndex.Key, ExperimentRun> runs = new LinkedHashMap<>();
    private transient Runnable listener = () -> {
    };

    public TeamExperimentData() {
    }

    private TeamExperimentData(List<ExperimentRun> saved) {
        for (ExperimentRun run : saved) runs.put(run.key(), run);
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
