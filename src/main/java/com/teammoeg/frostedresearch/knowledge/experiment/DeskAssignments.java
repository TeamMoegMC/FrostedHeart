package com.teammoeg.frostedresearch.knowledge.experiment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.FRSpecialDataTypes;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.game.DeskWork;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A drawing desk borrows real institute posts from the same planner as experiment tables. Each on-duty
 * researcher contributes one worker-tick per game tick. Work belongs to the team even with the desk unloaded.
 */
public final class DeskAssignments {
    private static final ExperimentTableIndex.ActiveTables ACTIVE = new ExperimentTableIndex.ActiveTables();

    private DeskAssignments() {}

    /**
     * A single paper or paid card round. The order fixes its staffing and duration when accepted. Card wins
     * distinguish a superseded round from a second round of the same requirement. Only work already done
     * persists. The live shift, pause reason and client clock are recalculated after loading.
     */
    public record Job(ResourceKey<Level> dimension, BlockPos pos, UUID run, String stage, String task,
                      @Nullable ResourceLocation game, int difficulty, DeskWork work, int wins,
                      int progress, long syncTime, int working, String reason) {
        static final Codec<Job> CODEC = RecordCodecBuilder.create(i -> i.group(
                Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Job::dimension),
                BlockPos.CODEC.fieldOf("pos").forGetter(Job::pos),
                UUIDUtil.CODEC.fieldOf("run").forGetter(Job::run),
                Codec.STRING.fieldOf("stage").forGetter(Job::stage),
                Codec.STRING.fieldOf("task").forGetter(Job::task),
                ResourceLocation.CODEC.optionalFieldOf("game").forGetter(job -> Optional.ofNullable(job.game)),
                Codec.INT.fieldOf("difficulty").forGetter(Job::difficulty),
                DeskWork.CODEC.fieldOf("work").forGetter(Job::work),
                Codec.INT.fieldOf("wins").forGetter(Job::wins),
                Codec.INT.fieldOf("progress").forGetter(Job::progress)
        ).apply(i, (dimension, pos, run, stage, task, game, difficulty, work, wins, progress) ->
                new Job(dimension, pos, run, stage, task, game.orElse(null), difficulty, work, wins,
                        progress, 0, 0, "")));

        ExperimentTableIndex.Key key() { return new ExperimentTableIndex.Key(dimension, pos); }

        /** Required person-time, invariant under changes in actual staffing. */
        public int total() { return work.duration() * work.researchers().count(); }

        ExperimentTableIndex.Entry post() {
            return new ExperimentTableIndex.Entry(dimension, pos, run, task, ExperimentTableBlockEntity.Status.RUNNING,
                    progress, total(), reason, Optional.empty(), Optional.of(work.researchers()), syncTime);
        }

        private boolean stillNeeded(KnowledgeService service) {
            var history = service.state().research().get(run);
            if (history == null || !stage.equals(history.stageState().current())) return false;
            if (game == null) return service.calculationLevel(run, task).orElse(-1) == difficulty
                    && history.calculations().getOrDefault(task, List.of()).size() == wins;
            return !history.stageState().completedTasks().contains(task)
                    && service.minigameLevel(run, task, game).orElse(-1) == difficulty;
        }

        private boolean matches(TeamDataHolder team, DrawingDeskTileEntity desk) {
            return team.getId().equals(IOwnerTile.getOwner(desk)) && (game != null
                    || desk.isCalculating(run, task) && !desk.getGame().isEmpty() && desk.getGame().getLvl() == difficulty);
        }

        private Job worked(long now, int crew, String pause) {
            // No work while paused, before the first staffed check, or for elapsed time outside this interval.
            long elapsed = Math.min(ExperimentTableBlockEntity.CHECK_INTERVAL, Math.max(0, now - syncTime));
            int done = (int) Math.min(total(), progress + elapsed * Math.min(working, crew));
            return new Job(dimension, pos, run, stage, task, game, difficulty, work, wins, done, now, crew, pause);
        }
    }

    private static TeamExperimentData data(TeamDataHolder team) {
        return team.getData(FRSpecialDataTypes.EXPERIMENTS);
    }

    /** For the planner and knowledge snapshot. Do not create a team component just to list its posts. */
    public static List<Job> jobs(UUID teamId) {
        if (teamId == null || ACTIVE.isEmpty() || CTeamDataManager.INSTANCE == null) return List.of();
        var team = CTeamDataManager.INSTANCE.findByHolderId(teamId);
        return team == null ? List.of() : team.getOptional(FRSpecialDataTypes.EXPERIMENTS)
                .map(data -> List.copyOf(data.deskJobs.values())).orElse(List.of());
    }

    public static Optional<Job> find(TeamDataHolder team, UUID run, String task) {
        return team.getOptional(FRSpecialDataTypes.EXPERIMENTS).flatMap(data -> data.deskJobs.values().stream()
                .filter(job -> job.run.equals(run) && job.task.equals(task)).findFirst());
    }

    public static Optional<Job> find(TeamDataHolder team, ServerLevel level, BlockPos pos) {
        return team.getOptional(FRSpecialDataTypes.EXPERIMENTS)
                .map(data -> data.deskJobs.get(new ExperimentTableIndex.Key(level.dimension(), pos)));
    }

    /** Reserve one post per board and one board per open task, even when waiting for a qualified researcher. */
    public static boolean start(TeamDataHolder team, ServerLevel level, BlockPos pos, UUID run, String task,
                                @Nullable ResourceLocation game, int difficulty, DeskWork work) {
        var service = KnowledgeService.forTeam(team, level.getGameTime());
        var history = service.state().research().get(run);
        if (history == null || difficulty < 0 || find(team, run, task).isPresent()) return false;
        var job = new Job(level.dimension(), pos.immutable(), run, history.stageState().current(), task, game,
                difficulty, work, history.calculations().getOrDefault(task, List.of()).size(), 0,
                level.getGameTime(), 0, "");
        var key = job.key();
        if (ACTIVE.contains(key) || !job.stillNeeded(service) || !level.hasChunkAt(pos)
                || !(level.getBlockEntity(pos) instanceof DrawingDeskTileEntity desk) || !job.matches(team, desk))
            return false;
        var data = data(team);
        data.deskJobs.put(key, job);
        ACTIVE.put(key, team.getId());
        if (job.game == null) desk.reserveCalculation(job.wins);
        MinecraftForge.EVENT_BUS.post(new ExperimentTableIndex.PostChanged(team.getId(), key, Optional.of(job.post())));
        var crew = status(team, level, job);
        data.deskJobs.put(key, job.worked(level.getGameTime(), crew.working() ? crew.assigned() : 0, crew.reason()));
        data.changed();
        TeamResearchService.sync(team);
        return true;
    }

    /** Cancel only the named assignment. A stale request must leave a desk's next order intact. */
    public static boolean cancel(TeamDataHolder team, ServerLevel level, BlockPos pos, UUID run, String task) {
        var job = find(team, level, pos).orElse(null);
        if (job == null || !job.run.equals(run) || !job.task.equals(task)) return false;
        finish(team, level, KnowledgeService.forTeam(team, level.getGameTime()), job, false);
        return true;
    }

    /**
     * Ask for a one-person minimum to detect a partial crew's real shift. The planner still receives the
     * full post from {@link Job#post()}, and callers see both the headcount and the requested crew.
     */
    public static ExperimentStaffing.Status status(TeamDataHolder team, ServerLevel level, Job job) {
        var need = job.work.researchers();
        var world = level.getServer().getLevel(job.dimension);
        if (world == null) return ExperimentStaffing.Status.noInstitute(need);
        var minimum = new ProjectRequirement.Researchers(1, need.education());
        var crew = ExperimentStaffing.status(team, world, job.pos, minimum, false);
        return new ExperimentStaffing.Status(crew.state(), Math.min(crew.assigned(), need.count()),
                need.count(), need.education(), crew.names(), crew.shiftStart());
    }

    static void clearIndex() { ACTIVE.clear(); }

    static void restore(TeamDataHolder team, TeamExperimentData data) {
        data.deskJobs.keySet().forEach(key -> ACTIVE.put(key, team.getId()));
    }

    /** Share experiment-table cadence and phase spreading without forcing a chunk to load. */
    static void tick(MinecraftServer server) {
        if (ACTIVE.isEmpty() || CTeamDataManager.INSTANCE == null) return;
        for (var entry : ACTIVE.entries()) {
            var key = entry.getKey();
            var level = server.getLevel(key.dimension());
            if (level == null || (level.getGameTime() + ExperimentRunClock.phase(key.pos()))
                    % ExperimentTableBlockEntity.CHECK_INTERVAL != 0) continue;
            var team = CTeamDataManager.INSTANCE.get(entry.getValue());
            var job = team == null ? null : data(team).deskJobs.get(key);
            if (job == null) ACTIVE.remove(key);
            else step(team, level, job);
        }
    }

    private static void step(TeamDataHolder team, ServerLevel level, Job job) {
        long now = level.getGameTime();
        var service = KnowledgeService.forTeam(team, now);
        boolean standby = service.standby(job.run);
        if ((!standby && !job.stillNeeded(service)) || level.hasChunkAt(job.pos)
                && (!(level.getBlockEntity(job.pos) instanceof DrawingDeskTileEntity desk)
                    || !job.matches(team, desk) || job.game == null && !desk.isTownCalculating())) {
            finish(team, level, service, job, false);
            return;
        }
        var crew = status(team, level, job);
        String reason = standby ? "standby" : crew.reason();
        int working = reason.isEmpty() ? crew.assigned() : 0;
        boolean changed = working != job.working || !reason.equals(job.reason);
        if (!changed && working == 0) return;
        var next = job.worked(now, working, reason);
        if (next.progress >= next.total()) {
            boolean won = job.game == null
                    ? service.recordCalculation(job.run, job.task, job.difficulty).succeeded()
                    : service.recordMinigameWin(job.run, job.task, job.game).succeeded();
            finish(team, level, service, job, won);
            return;
        }
        data(team).deskJobs.put(job.key(), next);
        if (next.progress != job.progress) data(team).changed();
        if (changed) TeamResearchService.sync(team);
    }

    private static void finish(TeamDataHolder team, ServerLevel level, KnowledgeService service, Job job, boolean won) {
        var key = job.key();
        var data = data(team);
        data.deskJobs.remove(key);
        data.changed();
        ACTIVE.remove(key);
        MinecraftForge.EVENT_BUS.post(new ExperimentTableIndex.PostChanged(team.getId(), key, Optional.empty()));
        if (level.hasChunkAt(job.pos) && level.getBlockEntity(job.pos) instanceof DrawingDeskTileEntity desk
                && team.getId().equals(IOwnerTile.getOwner(desk)))
            desk.finishTownWork(service, job.run, job.task, won);
        TeamResearchService.sync(team);
    }
}
