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

import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Tier;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 实验操作岗位的人员状态扩展点。实验台只在 {@link ExperimentTableIndex} 挂出岗位需求，再从这里读取研究所的安排；
 * 它不分配人员，也不引用城镇类型。城镇研究所注册一个提供者，没有提供者时研究员一项显示「需要研究所」。
 * <p>
 * Extension point for how an experiment post is staffed. A table only posts its need in
 * {@link ExperimentTableIndex} and reads the institute's arrangement here; it assigns nobody and knows no town types.
 * The town research institute registers a provider; without one the researcher line asks for an institute.
 */
public final class ExperimentStaffing {
    private static final Map<ResourceLocation, Provider> PROVIDERS = new LinkedHashMap<>();
    private static volatile List<Provider> orderedProviders = List.of();

    private ExperimentStaffing() {
    }

    /**
     * 研究所对一个岗位的安排。 / How the institute staffs one post.
     *
     * @param assigned   已安排的研究员人数 / researchers holding the post
     * @param names      已安排研究员的名字 / their names, for the table and the institute screens
     * @param shiftStart 下次上工的游戏内时刻（0–23999），只在下班时有意义 / day time of the next shift, used off shift
     */
    public record Status(State state, int assigned, int required, int education, List<String> names, int shiftStart) {
        public enum State {
            NO_INSTITUTE, PAUSED, SHORT, OFF_SHIFT, ON_POST;

            final String key = "researchers." + name().toLowerCase(java.util.Locale.ROOT);
        }

        /** Clock-facing pause reason, also used by the report line. */
        public String reason() { return working() ? "" : state.key; }

        public Status {
            names = List.copyOf(names);
        }

        public static Status noInstitute(ProjectRequirement.Researchers need) {
            return new Status(State.NO_INSTITUTE, 0, need.count(), need.education(), List.of(), 0);
        }

        /**
         * Whether the post is filled and its researchers are at work now.
         */
        public boolean working() {
            return state == State.ON_POST;
        }

        /**
         * The researcher line of the table's check.
         */
        public Line line() {
            List<Arg> args = new ArrayList<>(List.of(Arg.text(assigned), Arg.text(required), Arg.education(education)));
            if (state == State.OFF_SHIFT) args.add(Arg.text(clock(shiftStart)));
            return new Line(state.key, args, working(), Tier.CREW);
        }

        /**
         * A Minecraft day time as a wall clock, where day time 0 is 6:00.
         */
        public static String clock(int dayTime) {
            int minutes = (int) Math.floorMod((long) (dayTime + 6000) * 60 / 1000, 24 * 60);
            return String.format(java.util.Locale.ROOT, "%d:%02d", minutes / 60, minutes % 60);
        }
    }

    /**
     * 提供者：返回空表示这个队伍不归它管，交给下一个提供者。
     * A provider; an empty result leaves the team to the next provider.
     */
    public interface Provider {
        Optional<Status> status(TeamDataHolder team, ServerLevel level, BlockPos table, ProjectRequirement.Researchers need);

        /** Clock and report callers can omit names. Existing providers still supply their full result. */
        default Optional<Status> status(TeamDataHolder team, ServerLevel level, BlockPos table, ProjectRequirement.Researchers need, boolean includeNames) {
            return status(team, level, table, need);
        }
    }

    public static synchronized void register(ResourceLocation id, Provider provider) {
        PROVIDERS.put(id, provider);
        orderedProviders = List.copyOf(PROVIDERS.values());
    }

    public static synchronized void unregister(ResourceLocation id) {
        PROVIDERS.remove(id);
        orderedProviders = List.copyOf(PROVIDERS.values());
    }

    public static Status status(TeamDataHolder team, ServerLevel level, BlockPos table, ProjectRequirement.Researchers need) {
        return status(team, level, table, need, true);
    }

    /** Fetch staffing and optionally the UUID-ordered display names. */
    static Status status(TeamDataHolder team, ServerLevel level, BlockPos table, ProjectRequirement.Researchers need, boolean includeNames) {
        for (Provider provider : orderedProviders) {
            Optional<Status> status = provider.status(team, level, table, need, includeNames);
            if (status.isPresent()) return status.get();
        }
        return Status.noInstitute(need);
    }
}
