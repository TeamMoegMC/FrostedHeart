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

package com.teammoeg.frostedheart.content.town.buildings.institute;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.ai_town.AITownManager;
import com.teammoeg.frostedheart.content.town.citizen.sim.BehaviorSystem;
import com.teammoeg.frostedheart.content.town.citizen.sim.TownSimData;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.experiment.DeskAssignments;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentPreparations;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSite;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSiteSupply;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentStaffing;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.*;

/**
 * 研究所的研究岗位安排。研究员始终是研究所的人，城镇的人员分配不变；研究所把自己的研究员分到两种岗位：
 * <ul>
 *   <li>实验操作：实验台选用了需要研究员的实验后挂出岗位，研究所立即按教育等级补齐，人员在实验运行且上工时出现在实验场地里；</li>
 *   <li>理论推导：其余研究员，产出演算协作人力并参与联想。</li>
 * </ul>
 * 已在岗且仍合格的人留任；缺口先用离实验台最近的研究所，再用满足条件的最低教育等级，同级按 UUID。研究所暂停的岗位不派人。
 * 岗位在收到岗位变化事件时立即重排，每天清晨结算前再重排一次。
 * <p>
 * Research posts in the town's institutes. Researchers stay institute staff and the town's staffing does not change;
 * the institutes split their researchers between experiment posts, posted by experiment tables and filled at once by
 * education, whose holders stand in the site while the experiment runs during work hours, and theory work for
 * everyone else. Holders who still qualify stay; gaps take the nearest institute first, then the lowest qualifying
 * education, then UUID. Paused posts get nobody. Posts are re-staffed on every post change and before each morning
 * settlement.
 */
public final class ResearchPostPlanner implements ExperimentStaffing.Provider {
    private static final net.minecraft.resources.ResourceLocation ID = FHMain.rl("research_institute");
    /**
     * Residents each team currently has standing in a site, to take them off when their post ends.
     */
    private static final Map<UUID, Set<UUID>> ON_SITE = new HashMap<>();

    private ResearchPostPlanner() {
    }

    /**
     * Hooks the planner into the knowledge system's staffing point and the event bus; called once at common setup.
     */
    public static void register() {
        ExperimentStaffing.register(ID, new ResearchPostPlanner());
        ExperimentSiteSupply.register(ID, new ExperimentSiteSupplier());
        MinecraftForge.EVENT_BUS.register(ResearchPostPlanner.class);
    }

    static Optional<TeamTown> town(TeamDataHolder team) {
        return team == null ? Optional.empty() : team.getOptional(FHSpecialDataTypes.TOWN_DATA).map(TeamTown::create);
    }

    private static Optional<TeamDataHolder> holder(UUID team) {
        return CTeamDataManager.INSTANCE == null ? Optional.empty() : Optional.ofNullable(CTeamDataManager.INSTANCE.get(team));
    }

    static List<ResearchInstituteBuilding> institutes(TeamTown town) {
        List<ResearchInstituteBuilding> institutes = new ArrayList<>();
        for (var building : town.getTownBuildings().values())
            if (building instanceof ResearchInstituteBuilding institute) institutes.add(institute);
        institutes.sort(Comparator.comparing(ResearchInstituteBuilding::getPos));
        return institutes;
    }

    /**
     * A post is paused for the team when any of its institutes paused it; the screen pauses it in all of them.
     */
    static Set<ResearchInstituteBuilding.PostRef> paused(List<ResearchInstituteBuilding> institutes) {
        Set<ResearchInstituteBuilding.PostRef> paused = new HashSet<>();
        for (var institute : institutes) paused.addAll(institute.getPosts().paused());
        return paused;
    }

    private static ResearchInstituteBuilding.PostRef ref(ExperimentTableIndex.Entry entry) {
        return new ResearchInstituteBuilding.PostRef(entry.dimension(), entry.pos());
    }

    /**
     * 按当前岗位需求重排这个城镇各研究所的实验操作岗位。纯粹改写研究所的岗位数据，不动城镇人员分配。
     * Re-staffs the town's experiment posts from the given needs, rewriting only the institutes' posts.
     */
    public static void plan(TeamTown town, Collection<ExperimentTableIndex.Entry> posts) {
        List<ResearchInstituteBuilding> institutes = institutes(town);
        if (institutes.isEmpty()) return;
        Set<ResearchInstituteBuilding.PostRef> paused = paused(institutes);
        Map<ResearchInstituteBuilding.PostRef, ExperimentTableIndex.Entry> wanted = new LinkedHashMap<>();
        posts.stream().filter(entry -> entry.researchers().isPresent())
                .sorted(Comparator.comparing((ExperimentTableIndex.Entry entry) -> entry.dimension().location().toString())
                        .thenComparing(ExperimentTableIndex.Entry::pos))
                .forEach(entry -> wanted.put(ref(entry), entry));

        record Candidate(Resident resident, ResearchInstituteBuilding institute) {
        }
        Map<UUID, Candidate> candidates = new LinkedHashMap<>();
        for (var institute : institutes) {
            if (!institute.isBuildingWorkable()) continue;
            for (Resident resident : institute.eligibleResearchers(town))
                candidates.putIfAbsent(resident.getUUID(), new Candidate(resident, institute));
        }

        Map<UUID, ResearchInstituteBuilding.PostRef> assigned = new HashMap<>();
        Map<ResearchInstituteBuilding.PostRef, Integer> filled = new HashMap<>();
        // Holders who still qualify keep their post, in UUID order.
        List<Map.Entry<UUID, ResearchInstituteBuilding.PostRef>> holders = new ArrayList<>();
        for (var institute : institutes) holders.addAll(institute.getPosts().experiment().entrySet());
        holders.sort(Map.Entry.comparingByKey());
        for (var holder : holders) {
            var post = wanted.get(holder.getValue());
            Candidate candidate = candidates.get(holder.getKey());
            if (post == null || paused.contains(holder.getValue()) || candidate == null) continue;
            var need = post.researchers().get();
            if (candidate.resident().getEducationLevel() < need.education() || filled.getOrDefault(holder.getValue(), 0) >= need.count())
                continue;
            assigned.put(holder.getKey(), holder.getValue());
            filled.merge(holder.getValue(), 1, Integer::sum);
        }
        // Gaps take the nearest institute, then the lowest qualifying education, then UUID.
        for (var post : wanted.entrySet()) {
            if (paused.contains(post.getKey())) continue;
            ProjectRequirement.Researchers need = post.getValue().researchers().get();
            int missing = need.count() - filled.getOrDefault(post.getKey(), 0);
            if (missing <= 0) continue;
            BlockPos table = post.getKey().table();
            List<Candidate> free = candidates.values().stream()
                    .filter(candidate -> !assigned.containsKey(candidate.resident().getUUID()))
                    .filter(candidate -> candidate.resident().getEducationLevel() >= need.education())
                    .sorted(Comparator.comparingDouble((Candidate candidate) -> candidate.institute().getPos().distSqr(table))
                            .thenComparingInt(candidate -> candidate.resident().getEducationLevel())
                            .thenComparing(candidate -> candidate.resident().getUUID()))
                    .limit(missing).toList();
            for (Candidate candidate : free) {
                assigned.put(candidate.resident().getUUID(), post.getKey());
                filled.merge(post.getKey(), 1, Integer::sum);
            }
        }
        for (var institute : institutes) {
            Map<UUID, ResearchInstituteBuilding.PostRef> own = new HashMap<>();
            for (var entry : assigned.entrySet())
                if (candidates.get(entry.getKey()).institute() == institute) own.put(entry.getKey(), entry.getValue());
            // Paused posts whose table is gone are forgotten, so the list does not grow without end.
            List<ResearchInstituteBuilding.PostRef> keptPaused = institute.getPosts().paused().stream().filter(wanted::containsKey).toList();
            institute.setPosts(new ResearchInstituteBuilding.Posts(own, keptPaused));
        }
    }

    /**
     * 暂停或恢复一个实验岗位：写入本队全部研究所，随后重排。 / Pauses or resumes a post in every institute, then re-staffs.
     */
    public static void setPaused(TeamTown town, Collection<ExperimentTableIndex.Entry> posts, ResearchInstituteBuilding.PostRef post, boolean pause) {
        for (var institute : institutes(town)) {
            List<ResearchInstituteBuilding.PostRef> list = new ArrayList<>(institute.getPosts().paused());
            list.remove(post);
            if (pause) list.add(post);
            institute.setPosts(new ResearchInstituteBuilding.Posts(institute.getPosts().experiment(), list));
        }
        plan(town, posts);
    }

    /**
     * The researchers holding a post, in UUID order.
     */
    public static List<Resident> holders(TeamTown town, ResearchInstituteBuilding.PostRef post) {
        List<Resident> holders = new ArrayList<>();
        for (var institute : institutes(town))
            for (var entry : institute.getPosts().experiment().entrySet())
                if (entry.getValue().equals(post)) town.getResident(entry.getKey()).ifPresent(holders::add);
        holders.sort(Comparator.comparing(Resident::getUUID));
        return holders;
    }

    /**
     * 实验台读取的岗位状态。没有城镇或研究所时交给默认的「需要研究所」。
     * The post's staffing as a table reads it; without a town or an institute the default asks for one.
     */
    @Override
    public Optional<ExperimentStaffing.Status> status(TeamDataHolder team, ServerLevel level, BlockPos table, ProjectRequirement.Researchers need) {
        return status(team, level, table, need, true);
    }

    @Override
    public Optional<ExperimentStaffing.Status> status(TeamDataHolder team, ServerLevel level, BlockPos table, ProjectRequirement.Researchers need, boolean includeNames) {
        TeamTown town = town(team).orElse(null);
        if (town == null) return Optional.empty();
        var post = new ResearchInstituteBuilding.PostRef(level.dimension(), table);
        boolean desk = DeskAssignments.find(team, level, table).isPresent();
        List<Resident> named = includeNames ? new ArrayList<>() : List.of();
        int assigned = 0;
        boolean found = false, paused = false;
        for (var building : town.getTownBuildings().values()) {
            if (!(building instanceof ResearchInstituteBuilding institute)) continue;
            found = true;
            var posts = institute.getPosts();
            paused |= posts.paused().contains(post);
            if (desk && !institute.isBuildingWorkable()) continue;
            for (var entry : posts.experiment().entrySet()) {
                if (!post.equals(entry.getValue())) continue;
                Resident resident = town.getResident(entry.getKey()).orElse(null);
                if (resident == null) continue;
                // Desks count eligible hands each work interval. Experiment posts keep their daily roster.
                if (desk && (!institute.getResidentsID().contains(entry.getKey())
                        || resident.getEducationLevel() < need.education() || !institute.canResidentWork(resident))) continue;
                assigned++;
                if (includeNames) named.add(resident);
            }
        }
        if (!found) return Optional.empty();
        List<String> names = named.isEmpty() ? List.of() : named.stream().sorted(Comparator.comparing(Resident::getUUID))
                .map(resident -> resident.getFirstName() + " " + resident.getLastName()).toList();
        ExperimentStaffing.Status.State state;
        if (paused) state = ExperimentStaffing.Status.State.PAUSED;
        else if (assigned < need.count()) state = ExperimentStaffing.Status.State.SHORT;
        else if (!BehaviorSystem.isWorkTime(level)) state = ExperimentStaffing.Status.State.OFF_SHIFT;
        else state = ExperimentStaffing.Status.State.ON_POST;
        return Optional.of(new ExperimentStaffing.Status(state, assigned, need.count(), need.education(), names, (int) BehaviorSystem.WORK_START));
    }

    @SubscribeEvent
    public static void postChanged(ExperimentTableIndex.PostChanged event) {
        holder(event.team()).ifPresent(team -> town(team).ifPresent(town -> {
            plan(town, ExperimentTableIndex.posts(event.team()));
            place(event.team(), town);
        }));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.getTickCount() % 20 != 7) return;
        Set<UUID> teams = new HashSet<>(ExperimentTableIndex.teams());
        teams.addAll(ON_SITE.keySet());
        for (UUID team : teams) holder(team).flatMap(ResearchPostPlanner::town).ifPresent(town -> place(team, town));
    }

    /**
     * 让岗位上的研究员在实验运行且上工时站进场地，其余时间离开；研究员布置场地期间只派一人进场，避开还要放方块的格子。
     * 研究员是否在场只影响画面，不影响实验判定。
     * Puts post holders into the site while the experiment runs in work hours and takes them off otherwise; while the
     * site is prepared, one of them goes in and keeps out of the cells blocks are still to go into. Being on site is
     * only shown; the experiment judges the post itself.
     */
    static void place(UUID team, TeamTown town) {
        TownSimData sim = AITownManager.peekPlayerSim(team);
        Set<UUID> before = ON_SITE.getOrDefault(team, Set.of());
        Set<UUID> now = new HashSet<>();
        ServerLevel level = sim == null ? null : sim.activeLevel();
        if (level != null) {
            boolean workTime = BehaviorSystem.isWorkTime(level);
            for (var entry : ExperimentTableIndex.posts(team)) {
                if (!entry.onSite() || !workTime || entry.box().isEmpty() || !entry.dimension().equals(level.dimension()))
                    continue;
                var post = ref(entry);
                List<Resident> holders = holders(town, post);
                if (holders.isEmpty() || !level.isLoaded(entry.pos())) continue;
                List<BlockPos> cells = ExperimentSite.standingCells(level, entry.box().get());
                if (!entry.started()) {
                    // A site being prepared: one researcher works it, out of the cells blocks are still to go into.
                    holders = holders.subList(0, 1);
                    var ahead = ExperimentPreparations.ahead(team, entry.key());
                    List<BlockPos> clear = cells.stream().filter(cell -> !ahead.contains(cell)).toList();
                    if (!clear.isEmpty()) cells = clear;
                }
                if (cells.isEmpty()) continue;
                for (Resident resident : holders)
                    if (sim.assignSite(resident.getUUID(), cells)) now.add(resident.getUUID());
            }
        }
        if (sim != null)
            for (UUID resident : before)
                if (!now.contains(resident)) sim.clearSite(resident);
        if (now.isEmpty()) ON_SITE.remove(team);
        else ON_SITE.put(team, now);
    }

    /**
     * Forgets who stands where when the server stops; the sim's site cells are transient too.
     */
    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        ON_SITE.clear();
    }
}
