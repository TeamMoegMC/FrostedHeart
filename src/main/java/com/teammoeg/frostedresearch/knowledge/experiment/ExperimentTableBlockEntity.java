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

import com.teammoeg.chorda.block.entity.CBlockEntity;
import com.teammoeg.chorda.block.entity.CTickableBlockEntity;
import com.teammoeg.chorda.client.popup.DisplayPopupPacket;
import com.teammoeg.chorda.ChordaNetwork;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Tier;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.function.Supplier;

/**
 * 实验台：为队伍某次研究的一项实验需求准备场地并持续运行。材料和产物都在实验空间里的实验桌上，实验台本身不放物品。
 * <ul>
 *   <li>选用后处于准备中；场地、研究员与实验桌全部满足时可以开始。开始时锁定用到的实验桌，物品这时不扣。开始前区块必须加载。</li>
 *   <li>开工后写入队伍的运行记录（{@link ExperimentRun}），由 {@link ExperimentRunClock} 按时间推进，区块卸载也照常计时。
 *   实验台在场时只检查世界有没有被改动（方块、生物、实验桌），改动了就让实验暂停，恢复后继续；光照和温度只在开始时检查。</li>
 *   <li>完成时才用掉要消耗的材料，工具留在桌上，产物放到空出的或空着的实验桌上；离开期间完成的，等实验台下次加载时补做。
 *   停止、改选、研究结束、别处先完成或拆掉实验台，都不消耗任何东西，只是进度清零。</li>
 *   <li>一个实验空间里的实验已经开始时，别的实验台不能开始一项空间与它重叠的实验，不分队伍。</li>
 *   <li>打开界面或预览场地的玩家会收到场地的实时检查，用于逐项显示与在世界里画出方框和实验桌。</li>
 * </ul>
 * An experiment table prepares a site and runs one experiment requirement of a team's research. Materials and products
 * stand on experiment benches in the space; the table holds no items. A chosen experiment is prepared; it can start
 * once the site, researchers and benches all hold, which locks the benches it uses without taking anything, and only
 * while the chunk is loaded. A started run is kept in the team's records ({@link ExperimentRun}) and advanced with time
 * by {@link ExperimentRunClock}, loaded or not; the loaded table only checks whether the world was changed, its blocks,
 * creatures and benches, which pauses the run until it is put right. Light and temperature are judged at the start.
 * Only completion uses up the materials it consumes; tools stay on their benches and products appear on emptied or
 * empty benches, once the table loads if it finished unloaded. Stopping, switching, the research ending, another table
 * finishing first or breaking the table use up nothing and only lose the progress.
 * Once an experiment has started in a space, no other table of any team can start one whose space overlaps it.
 * Players with the screen open or the site previewed receive live checks for the checklist and the box drawn in the
 * world.
 */
public class ExperimentTableBlockEntity extends CBlockEntity implements CTickableBlockEntity, MenuProvider {
    /**
     * Ticks between checks of a chosen experiment; progress advances by the same step.
     */
    public static final int CHECK_INTERVAL = 20;
    /** The whole site is checked every fifth check; weather and researchers on every check. */
    public static final int SCAN_EVERY = 5;
    /**
     * Ticks between checks sent to watching players.
     */
    public static final int WATCH_INTERVAL = 10;
    /**
     * A site preview ends by itself after ten minutes.
     */
    public static final int PREVIEW_TICKS = 20 * 60 * 10;
    /**
     * A running table syncs every fifth check; status changes sync at once.
     */
    public static final int SYNC_EVERY = 5;
    /**
     * Teammates within this many blocks hear about pauses on their action bar.
     */
    public static final double NOTICE_RANGE = 32;

    public enum Status {
        /**
         * No experiment chosen.
         */
        IDLE,
        /**
         * An experiment is chosen and its site, researchers and materials are being prepared.
         */
        PREPARING,
        RUNNING,
        PAUSED
    }

    private record Watch(UUID run, String requirement, boolean preview, long since) {
    }

    /**
     * This run's id, new at each start; the benches it locks carry it, so a later run cannot inherit them.
     */
    private UUID session;
    private UUID selection;

    /** Identifies the current selection for a single authorized batch, including repeated requirements. */
    public UUID selection() { return started() ? session : selection; }
    /**
     * The benches the started run holds: what each supplies, and which product it takes when the run finishes.
     */
    private List<ExperimentBenches.Use> holds = new ArrayList<>();
    /** Items an old save kept in the table's slots, handed back to the next teammate who uses the table. */
    private List<ItemStack> legacy = new ArrayList<>();

    private UUID run;
    private String requirement = "";
    private Status status = Status.IDLE;
    /** Key of the line holding a run back or keeping it from starting, or {@code standby}; empty when none. */
    private String reason = "";
    private int progress, duration, checks, completed;
    private int deliveredMb, targetMb;
    private String rigStep = "", rigFault = "";
    private boolean playerOperating, deviceSelected;
    public boolean deviceSelected() { return deviceSelected; }
    public String rigStep() { return rigStep; }
    public String rigFault() { return rigFault; }
    public boolean playerOperating() { return playerOperating; }
    public int deliveredMb() { return deliveredMb; }
    public int targetMb() { return targetMb; }
    /** Game time {@link #progress} was taken at, so clients can advance it between syncs. */
    private long syncTime;
    private ExperimentReport report = ExperimentReport.EMPTY;
    private ExperimentReport.Tone tone = ExperimentReport.Tone.GOOD;
    /** Last table message. A failed trial carries its review objective's translation key after REVIEW_PREFIX. */
    static final String REVIEW_PREFIX = "review:";
    private String message = "";

    /** The last failed trial's explanation, available on reopening the idle table. */
    public static Optional<Component> reviewMessage(String message) {
        return message.startsWith(REVIEW_PREFIX)
                ? Optional.of(Component.translatable(message.substring(REVIEW_PREFIX.length()))) : Optional.empty();
    }

    private ExperimentSite.Scan site = ExperimentSite.Scan.NONE;
    /**
     * Live-check subscriptions, one per player for the screen and one for a preview; both may run at once.
     */
    private final Map<UUID, Watch> screens = new HashMap<>(), previews = new HashMap<>();
    private final Map<UUID, ExperimentSite.Scan> sentScreens = new HashMap<>(), sentPreviews = new HashMap<>();
    private boolean needsPublish = true;
    /** The first tick after loading takes the run's state from the team's records. */
    private boolean needsResume = true;
    /** Mirrors of the run since the last sync to watching clients. */
    private int mirrored;
    /** A bench in or near the space changed; watchers see it on the next tick instead of the next round. */
    private boolean benchesMoved;
    /**
     * 研究员布置实验空间的进度，从队伍的布置记录同步来，供界面和方块上方的状态用；没有布置时总数为 0。
     * The institute's preparation of the site, mirrored from the team's record for the screen and the label; a total of
     * 0 means none.
     */
    private int prepDone, prepTotal;
    /** Why the preparation is held up, a researcher state, {@code standby} or {@code landing}; empty while it goes on. */
    private String prepReason = "";
    /** What the researchers could not get or put down so far. */
    private List<Line> prepShort = List.of();
    /** Whether researchers could come now, for the screen: empty when they can, otherwise why not. */
    private String prepAvailability = ExperimentSiteSupply.NO_INSTITUTE;

    public ExperimentTableBlockEntity(BlockPos pos, BlockState state) {
        super(FRContents.BlockEntityTypes.EXPERIMENT_TABLE.get(), pos, state);
    }

    /**
     * The benches the started run holds.
     */
    public List<ExperimentBenches.Use> held() {
        return List.copyOf(holds);
    }

    /**
     * The started run's id, or null.
     */
    public UUID session() {
        return session;
    }

    /** Items from an old save still waiting to be handed back. */
    public List<ItemStack> legacyItems() {
        return List.copyOf(legacy);
    }

    private UUID tableId;

    /**
     * 实验台身份：区块卸载后不变，换一张实验台就变。运行记录据此认出它的实验台。
     * The table's identity: it survives chunk unloads and changes when the table is replaced. A run record knows its
     * table by it.
     */
    public UUID tableId() {
        if (tableId == null) {
            tableId = UUID.randomUUID();
            setChanged();
        }
        return tableId;
    }

    /** This table's place in the index and the team's run records. */
    private ExperimentTableIndex.Key key() {
        return new ExperimentTableIndex.Key(level.dimension(), worldPosition);
    }

    /** Whether the record is of this table's own started run. */
    boolean owns(ExperimentRun record) {
        return started() && record.tableId().equals(tableId()) && Objects.equals(record.session(), session);
    }

    /** Whether every bench the run holds is loaded, so settling can reach them. */
    boolean benchesLoaded() {
        for (var use : holds) if (!level.isLoaded(use.pos())) return false;
        return true;
    }

    public UUID run() {
        return run;
    }

    public String requirement() {
        return requirement;
    }

    public Status status() {
        return status;
    }

    public String reason() {
        return reason;
    }

    public int progress() {
        return progress;
    }

    public int duration() {
        return duration;
    }

    public ExperimentReport report() {
        return report;
    }

    public ExperimentReport.Tone tone() {
        return tone;
    }

    public String message() {
        return message;
    }

    /**
     * Experiments this table has finished.
     */
    public int completed() {
        return completed;
    }

    /** Whether the institute's researchers are preparing this table's site. */
    public boolean preparing() {
        // A chunk can be accessible before its first block-entity tick. The team already knows about cancellations.
        if (level instanceof ServerLevel && run != null)
            return team().flatMap(holder -> ExperimentPreparations.find(holder, key())).filter(this::preparing).isPresent();
        return prepTotal > 0 || !prepReason.isEmpty();
    }

    public int preparationDone() {
        return prepDone;
    }

    public int preparationTotal() {
        return prepTotal;
    }

    public String preparationReason() {
        return prepReason;
    }

    public List<Line> preparationShort() {
        return prepShort;
    }

    /** An empty string when researchers could come to prepare the site now, otherwise why not. */
    public String preparationAvailability() {
        return prepAvailability;
    }

    /** Whether the record is a preparation of this table and of the experiment it has chosen. */
    boolean preparing(ExperimentPreparation record) {
        return !started() && run != null && record.tableId().equals(tableId()) && run.equals(record.run())
                && requirement.equals(record.requirement());
    }

    /**
     * 本台这次实验是否仍持有这张实验桌；桌子据此判断锁是否有效。
     * Whether this table's started run, under {@code session}, still holds the bench; a bench drops a lock this denies.
     */
    public boolean holds(BlockPos bench, UUID session) {
        if (!started() && level instanceof ServerLevel && session.equals(selection)) {
            return team().flatMap(team -> ExperimentRunClock.find(team, key())).filter(record -> record.staffed && record.tableId.equals(tableId())
                    && session.equals(record.session)).stream().flatMap(record -> record.authorizedBenches.stream()).anyMatch(use -> use.pos().equals(bench));
        }
        if (!started() || !session.equals(this.session)) return false;
        for (var use : holds) if (use.pos().equals(bench)) return true;
        return false;
    }

    /**
     * Called when a bench in or near this table's space changes, so whoever watches sees it at once.
     */
    public void benchesChanged() {
        benchesMoved = true;
    }

    /**
     * Whether a run has started and holds its benches.
     */
    public boolean started() {
        return status == Status.RUNNING || status == Status.PAUSED;
    }

    /**
     * 客户端在两次同步之间推算的进度。 / Progress a client estimates between syncs.
     */
    public int progressAt(long gameTime) {
        if (status != Status.RUNNING) return progress;
        return (int) Math.min(duration, progress + Math.max(0, gameTime - syncTime));
    }

    private Optional<TeamDataHolder> team() {
        UUID owner = IOwnerTile.getOwner(this);
        return owner == null || level == null || CTeamDataManager.INSTANCE == null ? Optional.empty() : Optional.ofNullable(CTeamDataManager.INSTANCE.get(owner));
    }

    private Optional<KnowledgeService> service() {
        return team().map(team -> KnowledgeService.forTeam(team, level.getGameTime()));
    }

    private Optional<ProjectRequirement> target(KnowledgeService service) {
        return run == null ? Optional.empty() : service.experimentRequirement(run, requirement);
    }

    /** Spreads the tables' checks over the second so they do not all scan on one tick. */
    private int phase() {
        return Math.floorMod(worldPosition.hashCode(), CHECK_INTERVAL);
    }

    /**
     * 选用一项实验。正在运行另一项时视为停止：实验桌上的东西都留着，进度清零。
     * Chooses one experiment requirement. Switching away from a running one stops it: the benches keep everything.
     */
    public boolean select(ServerPlayer player, UUID run, String requirement) {
        var service = service().orElse(null);
        var definition = service == null ? Optional.<ProjectRequirement>empty() : service.experimentRequirement(run, requirement);
        if (definition.isEmpty()) {
            message = "unavailable";
            return false;
        }
        if (level instanceof ServerLevel && team().flatMap(t -> ExperimentRunClock.find(t,key()))
                .filter(r -> r.outcome != ExperimentRun.Outcome.NONE && r.rig.isPresent() && !r.rig.get().deliveredAll()).isPresent()) {
            message = "settling";
            return false;
        }
        if (Objects.equals(this.run, run) && this.requirement.equals(requirement)) return true;
        stopPreparation("switched");
        resetRun();
        if (team().flatMap(t -> ExperimentRunClock.find(t,key())).isPresent()) { message = "settling"; return false; }
        this.run = run;
        this.requirement = requirement;
        selection = UUID.randomUUID();
        status = Status.PREPARING;
        deviceSelected = definition.get().apparatus().isPresent();
        reason = "";
        duration = definition.get().duration();
        message = "";
        site = ExperimentSite.Scan.NONE;
        // Post first, so the institute has staffed it before the first check reads the staffing.
        publish(definition);
        refresh(definition.get(), true);
        publish(definition);
        return true;
    }

    /**
     * 场地、研究员与实验桌全部满足时开始，并锁定用到的实验桌；物品要到完成时才用掉。
     * Starts when everything holds, locking the benches the run uses; nothing is used up before it finishes.
     */
    public boolean start(ServerPlayer player) {
        var definition = service().flatMap(this::target);
        if (definition.filter(ProjectRequirement::usesNotebook).isPresent()) {
            player.displayClientMessage(Component.translatable("field.frostedresearch.message.select"), true);
            return false;
        }
        if (definition.isPresent() && definition.get().apparatus().isPresent() && level instanceof ServerLevel server)
            return startDevice(player, server, definition.get());
        return startBatch(null);
    }

    /** Snapshot only the tasks that could start here. Looking ahead never selects a task or locks a bench. */
    Set<ExperimentTableMenu.Target> readyAtOpen(ServerPlayer player) {
        var service = service().orElse(null);
        if (service == null || !(level instanceof ServerLevel server)) return Set.of();
        Set<ExperimentTableMenu.Target> ready = new HashSet<>();
        for (var study : service.state().research().values()) {
            if (!service.runActive(study) || service.standby(study.id())) continue;
            for (var task : service.requirements(study)) {
                if (task.type() != ProjectRequirement.Type.EXPERIMENT && task.apparatus().isEmpty()) continue;
                var definition = service.experimentRequirement(study.id(), task.id()).orElse(null);
                if (definition == null || definition.usesNotebook()) continue;
                if (definition.apparatus().isPresent()) {
                    var facing = ExperimentPreparation.facing(worldPosition, player.position());
                    var plan = ExperimentSitePlan.plan(server, worldPosition, definition, facing);
                    var box = ExperimentSite.Box.of(worldPosition, definition.space().site().orElseThrow());
                    if (!deviceSiteReady(server, plan, box)) continue;
                } else {
                    if (definition.measurement().isPresent()) continue;
                    var crew = staffing(definition, true);
                    if (crew.isPresent() && !crew.get().ok()) continue;
                    if (!look(definition, crew).lines().stream().allMatch(Line::ok)) continue;
                }
                ready.add(new ExperimentTableMenu.Target(study.id(), task.id()));
            }
        }
        return ready;
    }

    /** Device selection and manual start use the same orientation and site occupancy rules. */
    private boolean deviceSiteReady(ServerLevel server, ExperimentSitePlan.Plan plan, ExperimentSite.Box box) {
        return plan.units().isEmpty() && plan.manual().isEmpty()
                && ExperimentTableIndex.occupying(server.dimension(), box, worldPosition).isEmpty();
    }

    /** Claim a complete physical layout for hand operation, with its actual water and the player's specimen. */
    private boolean startDevice(ServerPlayer player, ServerLevel server, ProjectRequirement definition) {
        var holder = team().orElse(null);
        if (holder == null || status != Status.PREPARING || preparing() || service().orElseThrow().standby(run)
                || ExperimentRunClock.find(holder, key()).isPresent()) return false;
        var facing = ExperimentPreparation.facing(worldPosition, player.position());
        var plan = ExperimentSitePlan.plan(server, worldPosition, definition, facing);
        var box = ExperimentSite.Box.of(worldPosition, definition.space().site().orElseThrow());
        if (!deviceSiteReady(server, plan, box)) {
            message = "not_ready";
            return false;
        }
        var prep = ExperimentPreparation.start(server.dimension(),worldPosition,tableId(),run,requirement,player.getUUID(),definition,plan);
        prep.orientation = facing;
        prep.authorization = UUID.randomUUID();
        var rig = ResearchRig.prepare(server,holder,prep,definition);
        if (rig == null) { message = "not_ready"; return false; }
        session = prep.authorization;
        selection = null;
        var record = new ExperimentRun(server.dimension(),worldPosition,tableId(),run,requirement,session,Optional.of(box),Optional.empty(),
                0,rig.duration(),"",Status.PAUSED,"rig_wait_player",ExperimentRun.Outcome.NONE,"",server.getGameTime());
        record.rig = Optional.of(rig);
        ExperimentRunClock.begin(holder,record);
        mirror(record,false);
        ExperimentRunClock.setManual(player,worldPosition,session,true);
        return true;
    }

    /** Starts the selected run from a checked site, retaining its authorization and staffed post. */
    boolean startBatch(@javax.annotation.Nullable UUID authorizedSession) {
        boolean staffed = authorizedSession != null;
        var service = service().orElse(null);
        if (service == null) return false;
        if (service.standby(run)) {
            message = "standby";
            return false;
        }
        var definition = target(service);
        if (definition.isEmpty()) {
            clearTarget("unavailable");
            return false;
        }
        if (status != Status.PREPARING) return false;
        if (staffed && !java.util.Objects.equals(selection, authorizedSession)) return false;
        if (definition.get().measurement().isPresent() || definition.get().apparatus().isPresent()) {
            message = definition.get().measurement().isPresent() ? "pump_start_at_device" : "furnace_start_at_device";
            return false;
        }
        var plan = refresh(definition.get(), true);
        if (!report.ok() || !plan.ready()) {
            message = "not_ready";
            return false;
        }
        var team = team().orElse(null);
        if (team == null) return false;
        // Researchers still preparing leave the site to the run; what they put down stays.
        stopPreparation("started");
        session = staffed ? authorizedSession : UUID.randomUUID();
        holds = new ArrayList<>(plan.held());
        lockHolds();
        status = Status.RUNNING;
        selection = null;
        progress = 0;
        checks = 0;
        reason = "";
        duration = definition.get().duration();
        syncTime = level.getGameTime();
        message = "started";
        refresh(definition.get(), false);
        // From here on the run keeps time in the team's records, whether or not this chunk stays loaded.
        var record = new ExperimentRun(level.dimension(), worldPosition, tableId(), run, requirement, session,
                site.box(), staffed ? Optional.of(ExperimentPreparation.crew(definition.get())) : definition.get().space().researchers(),
                0, duration, "", Status.RUNNING, "", ExperimentRun.Outcome.NONE, "", syncTime);
        record.staffed = staffed;
        if (staffed) record.authorizedBenches = List.copyOf(holds);
        ExperimentRunClock.begin(team, record);
        sound(FRContents.Sounds.EXPERIMENT_START);
        particles(ParticleTypes.CLOUD, 6);
        return true;
    }

    /**
     * 玩家停止运行：实验桌解锁，桌上的东西都留着，进度清零，保留选用。
     * The player stops the run: its benches are unlocked with everything still on them, the progress is lost and the
     * experiment stays chosen.
     */
    public void stop(ServerPlayer player) {
        if (!started()) return;
        resetRun();
        status = Status.PREPARING;
        message = "stopped";
        service().flatMap(this::target).ifPresentOrElse(definition -> {
            refresh(definition, true);
            publish(Optional.of(definition));
        }, () -> clearTarget("unavailable"));
    }

    /**
     * 订阅一项实验的实时检查：界面打开时（{@code preview} 为假）或在世界里预览场地时。实验台没有选用时，预览顺带选用它。
     * Subscribes a player to live checks of one experiment, for the open screen or a site preview; previewing on a
     * table with nothing chosen also chooses it.
     */
    public void watch(ServerPlayer player, UUID run, String requirement, boolean preview) {
        if (run == null || !(level instanceof ServerLevel server)) return;
        if (preview && this.run == null) select(player, run, requirement);
        Watch watch = new Watch(run, requirement, preview, server.getGameTime());
        (preview ? previews : screens).put(player.getUUID(), watch);
        (preview ? sentPreviews : sentScreens).remove(player.getUUID());
        refreshWatched();
        if (!preview) updateAvailability();
        serve(server, Map.of(player.getUUID(), watch), preview);
    }

    /**
     * 有人在看本台选用的实验时，按观看节奏检查整个场地，方块上方的状态、界面和预览因此一致。
     * While someone watches this table's own experiment, the whole site is checked at the watching pace, so the label
     * above the table, the screen and the preview agree.
     */
    private void refreshWatched() {
        if (run == null || !watched(run, requirement)) return;
        var definition = service().flatMap(this::target).orElse(null);
        if (definition == null) return;
        ExperimentReport before = report;
        String reasonBefore = reason;
        refresh(definition, true);
        if (status == Status.PREPARING && !reason.equals(reasonBefore)) publish(Optional.of(definition));
        if (!report.equals(before)) syncData();
    }

    private boolean watched(UUID run, String requirement) {
        for (Watch watch : screens.values())
            if (watch.run().equals(run) && watch.requirement().equals(requirement)) return true;
        for (Watch watch : previews.values())
            if (watch.run().equals(run) && watch.requirement().equals(requirement)) return true;
        return false;
    }

    /**
     * 退订：界面关闭时只撤界面订阅，结束预览时只撤预览，二者互不影响。 / Unsubscribes the screen or the preview.
     */
    public void unwatch(ServerPlayer player, boolean preview) {
        (preview ? previews : screens).remove(player.getUUID());
        (preview ? sentPreviews : sentScreens).remove(player.getUUID());
    }

    /**
     * Clears a run's progress and frees its benches with everything still on them; a started run leaves the team's
     * records.
     */
    private void resetRun() {
        boolean held = session != null;
        deliveredMb = targetMb = 0;
        rigStep = rigFault = "";
        playerOperating = false;
        if (held) selection = UUID.randomUUID();
        release();
        progress = 0;
        checks = 0;
        if (held && level instanceof ServerLevel server) team().ifPresent(team -> {
            var record = ExperimentRunClock.find(team, key()).orElse(null);
            if (record != null && record.rig.isPresent()) {
                var rig = record.rig.get();
                if (record.outcome == ExperimentRun.Outcome.NONE) {
                    rig.cancel(server, team, record);
                    record.outcome = ExperimentRun.Outcome.RELEASE;
                    record.reason = "settling";
                    ExperimentRunClock.changed(team);
                }
                if (!rig.land(server, team, record)) return;
            }
            ExperimentRunClock.end(team, key());
        });
    }

    /**
     * Unlocks the benches the run holds; a bench in an unloaded chunk drops its lock once it finds the run gone.
     */
    private void release() {
        if (session != null && level != null)
            for (var use : holds)
                if (level.isLoaded(use.pos()) && level.getBlockEntity(use.pos()) instanceof ExperimentBenchBlockEntity bench)
                    bench.unlock(worldPosition, session);
        holds = new ArrayList<>();
        session = null;
    }

    private void lockHolds() {
        for (var use : holds)
            if (level.getBlockEntity(use.pos()) instanceof ExperimentBenchBlockEntity bench) {
                bench.lock(worldPosition, session, use.role() == ExperimentBenches.Role.MATERIAL
                        ? ExperimentBenchBlockEntity.Kind.SUPPLY : ExperimentBenchBlockEntity.Kind.PRODUCT);
                benchParticles(use.pos(), ParticleTypes.CLOUD, 2);
            }
    }

    /**
     * Locks the held benches again without a show, for a run loaded from a save or benches that lost their lock.
     */
    private void relock() {
        for (var use : holds)
            if (level.getBlockEntity(use.pos()) instanceof ExperimentBenchBlockEntity bench)
                bench.lock(worldPosition, session, use.role() == ExperimentBenches.Role.MATERIAL
                        ? ExperimentBenchBlockEntity.Kind.SUPPLY : ExperimentBenchBlockEntity.Kind.PRODUCT);
    }

    /**
     * Moves the run to other benches of the box, keeping its id.
     */
    private void moveHolds(List<ExperimentBenches.Use> next) {
        Set<BlockPos> keep = new HashSet<>();
        for (var use : next) keep.add(use.pos());
        for (var use : holds)
            if (!keep.contains(use.pos()) && level.isLoaded(use.pos()) && level.getBlockEntity(use.pos()) instanceof ExperimentBenchBlockEntity bench)
                bench.unlock(worldPosition, session);
        holds = new ArrayList<>(next);
        lockHolds();
        setChanged();
    }

    /** The table loses its experiment; a started run frees its benches with everything still on them. */
    private void clearTarget(String reason) {
        stopPreparation("unavailable");
        resetRun();
        run = null;
        requirement = "";
        status = Status.IDLE;
        this.reason = "";
        duration = 0;
        report = ExperimentReport.EMPTY;
        tone = ExperimentReport.Tone.GOOD;
        site = ExperimentSite.Scan.NONE;
        message = reason;
        publish(Optional.empty());
    }

    /**
     * 重建检查结果：场地、研究员、实验桌，以及实验空间是否被别处进行中的实验占用。运行中核对持有的实验桌，缺了能换就换。
     * {@code full} 为真时检查整个场地，否则只重读天气与研究员；实验桌每次都看。
     * <p>
     * Rebuilds the report: the site, the researchers, the benches, and whether a running experiment elsewhere holds the
     * space. A running table checks the benches it holds and moves to others when that works out. A full check reads
     * the whole site, otherwise only weather and researchers are read again; the benches are looked at every time.
     */
    private ExperimentBenches.Plan refresh(ProjectRequirement definition, boolean full) {
        Optional<Line> crew = staffing(definition, true);
        ExperimentSite.Scan scanned = full || site == ExperimentSite.Scan.NONE
                ? ExperimentSite.scan(level, worldPosition, definition.space(), crew)
                : ExperimentSite.refreshWeather(level, worldPosition, definition.space(), site, crew);
        List<ExperimentBenches.Found> found = scanned.box().map(box -> ExperimentBenches.find(level, box)).orElse(List.of());
        ExperimentBenches.Plan plan;
        if (started()) {
            var held = ExperimentBenches.hold(definition, holds, found, level::isLoaded);
            if (held.holds() != holds) {
                moveHolds(held.holds());
                team().flatMap(team -> ExperimentRunClock.find(team, key())).filter(record -> record.staffed && owns(record))
                        .ifPresent(record -> record.authorizedBenches = List.copyOf(holds));
            }
            else if (held.plan().ready()) relock();
            plan = held.plan();
        } else plan = ExperimentBenches.plan(definition, found);
        site = occupancy(scanned, started()).withBenches(plan.lines(), plan.marks(definition));
        report = new ExperimentReport(site.lines());
        tone = site.tone();
        if (status == Status.PREPARING) reason = firstFailing(site.lines());
        return plan;
    }

    /**
     * 一项实验的空间是否被别处已开始的实验占用。本台已开始的实验占着它自己的空间，不再查。
     * Whether started experiments elsewhere, of any team, hold the space; a started run of this table keeps its own.
     */
    private ExperimentSite.Scan occupancy(ExperimentSite.Scan scanned, boolean running) {
        if (running || scanned.box().isEmpty() || level == null)
            return scanned.withOccupied(List.of(), Optional.empty());
        var others = ExperimentTableIndex.occupying(level.dimension(), scanned.box().get(), worldPosition);
        if (others.isEmpty()) return scanned.withOccupied(List.of(), Optional.empty());
        BlockPos at = others.get(0).pos();
        return scanned.withOccupied(others.stream().map(entry -> entry.box().orElseThrow()).toList(), Optional.of(new Line("site.occupied",
                List.of(Arg.text(at.getX() + ", " + at.getY() + ", " + at.getZ())), false, Tier.BASE)));
    }

    /**
     * A look at an experiment this table has not chosen: its site, its benches and whether the space is taken.
     */
    private ExperimentSite.Scan look(ProjectRequirement definition, Optional<Line> crew) {
        ExperimentSite.Scan scanned = ExperimentSite.scan(level, worldPosition, definition.space(), crew);
        var plan = scanned.box().map(box -> ExperimentBenches.plan(definition, ExperimentBenches.find(level, box))).orElse(ExperimentBenches.Plan.NONE);
        return occupancy(scanned, false).withBenches(plan.lines(), plan.marks(definition));
    }

    /**
     * 研究员一项。{@code bound} 为假表示玩家只是在看一项还没选用的实验：岗位尚未挂出，这一行只作说明、不算未满足。
     * The researcher line. For an experiment the table has not chosen, no post is up yet, so the line only explains.
     */
    private Optional<Line> staffing(ProjectRequirement definition, boolean bound) {
        return definition.space().researchers().map(need -> {
            if (!bound)
                return new Line("researchers.pending", List.of(Arg.text(need.count()), Arg.education(need.education())), true, Tier.CREW);
            var team = team().orElse(null);
            return (team == null || !(level instanceof ServerLevel server) ? ExperimentStaffing.Status.noInstitute(need)
                    : ExperimentStaffing.status(team, server, worldPosition, need, false)).line();
        });
    }

    private static String firstFailing(List<Line> lines) {
        for (Tier tier : List.of(Tier.BASE, Tier.SPECIAL, Tier.CREW, Tier.BENCH))
            for (Line line : lines)
                if (!line.ok() && line.tier() == tier) return line.key();
        return "";
    }

    /**
     * 把实验台的现状登记到队伍索引；研究所据此安排岗位。 / Records the table in the team index the institute staffs from.
     */
    private void publish(Optional<ProjectRequirement> definition) {
        UUID team = IOwnerTile.getOwner(this);
        if (team == null || level == null || level.isClientSide) return;
        if (started()) {
            // A started run is published from its record, which the clock keeps up while the chunk is unloaded too.
            team().ifPresent(holder -> ExperimentRunClock.find(holder, key()).filter(this::owns)
                    .ifPresent(record -> ExperimentRunClock.publish(holder, record)));
            return;
        }
        // So is a preparation: its researchers' post stands while the chunk is unloaded.
        var holder = team().orElse(null);
        var preparation = holder == null ? null : ExperimentPreparations.find(holder, key()).filter(this::preparing).orElse(null);
        if (preparation != null) {
            ExperimentPreparations.publish(holder, preparation);
            return;
        }
        var key = new ExperimentTableIndex.Key(level.dimension(), worldPosition);
        var before = ExperimentTableIndex.table(team, key).orElse(null);
        if (run == null || definition.isEmpty()) {
            ExperimentTableIndex.remove(team, key);
            if (before == null) return;
        } else {
            var space = definition.get().space();
            var entry = new ExperimentTableIndex.Entry(level.dimension(), worldPosition, run, requirement, status,
                    progress, duration, reason, space.site().map(value -> ExperimentSite.Box.of(worldPosition, value)), space.researchers(),
                    level.getGameTime());
            ExperimentTableIndex.update(team, entry);
            if (entry.sameJournalState(before)) return;
        }
        team().ifPresent(com.teammoeg.frostedresearch.api.TeamResearchService::sync);
    }

    @Override
    public void tick() {
        if (!(level instanceof ServerLevel server)) return;
        if (needsResume) {
            needsResume = false;
            resume();
            if (run != null && !started() && selection == null) {
                selection = UUID.randomUUID();
                syncData();
            }
        }
        long time = server.getGameTime() + phase();
        if ((time % WATCH_INTERVAL == 0 || benchesMoved) && (!screens.isEmpty() || !previews.isEmpty())) {
            benchesMoved = false;
            refreshWatched();
            if (!screens.isEmpty()) updateAvailability();
            if (!screens.isEmpty()) serve(server, Map.copyOf(screens), false);
            if (!previews.isEmpty()) serve(server, Map.copyOf(previews), true);
        }
        if (run == null || time % CHECK_INTERVAL != 0) return;
        var service = service().orElse(null);
        // Without the owner team's data there is nothing to judge against; keep the run and look again next check.
        if (service == null) return;
        if (started()) {
            tickStarted(server, service);
            return;
        }
        // A preparation that ended while the chunk was going away: a chunk wanted again before it finished unloading
        // keeps its block entities without loading them again, so this table never heard.
        if ((prepTotal > 0 || !prepReason.isEmpty()) && !preparing())
            preparationEnded();
        if (service.standby(run)) return;
        if (message.equals("standby")) message = "";
        var definition = target(service);
        if (definition.isEmpty()) {
            clearTarget("unavailable");
            syncData();
            return;
        }
        if (needsPublish) {
            needsPublish = false;
            publish(definition);
        }
        ExperimentReport before = report;
        String reasonBefore = reason;
        refresh(definition.get(), ++checks % SCAN_EVERY == 0);
        if (!reason.equals(reasonBefore)) publish(definition);
        if (!report.equals(before)) syncData();
    }

    /**
     * 开工后的在场检查：先落地离开期间的结果；需求失效时取消；否则重查场地和实验桌，只把世界被改动的那一行交给运行记录。
     * 暂停、恢复与进度由运行计时器决定，再经 {@link #mirror} 回到这里。
     * <p>
     * The loaded table's check of a started run. A result left while it was away is carried out first, a requirement
     * no longer needed cancels the run, and otherwise the site and benches are checked again and only a change to the
     * world goes to the run's record. The run's clock decides pausing, resuming and progress, which come back through
     * {@link #mirror}.
     */
    private void tickStarted(ServerLevel server, KnowledgeService service) {
        var team = team().orElse(null);
        if (team == null) return;
        var record = ExperimentRunClock.find(team, key()).filter(this::owns).orElse(null);
        if (record != null && record.outcome() != ExperimentRun.Outcome.NONE) {
            if (benchesLoaded()) applyOutcome(record);
            return;
        }
        // A standby run keeps its progress and benches; its requirement is not open meanwhile, so nothing is checked.
        if (service.standby(run)) return;
        if (message.equals("standby")) message = "";
        var definition = record == null ? target(service) : service.experimentBatchRequirement(run, requirement);
        if (definition.isEmpty()) {
            clearTarget("unavailable");
            notifyTeam(Component.translatable("message.frostedresearch.experiment.cancelled", position()), false);
            syncData();
            return;
        }
        if (record == null && definition.get().apparatus().isPresent()) {
            clearTarget("unavailable");
            return;
        }
        if (record == null) record = adopt(team, definition.get());
        // On adoption a paid off-site bench may still be appearing. The run owns that installation.
        if (record.rig.isPresent() && !record.rig.get().readyToCheck()) return;
        if (needsPublish) {
            needsPublish = false;
            publish(definition);
        }
        refresh(definition.get(), ++checks % SCAN_EVERY == 0);
        // Only a change to the world holds a started run here; light, temperature and researchers are not the table's.
        String hold = report.lines().stream().filter(line -> line.pausesStarted() && !line.ok()).findFirst().map(Line::key).orElse("");
        if (!hold.equals(record.hold)) {
            record.hold = hold;
            ExperimentRunClock.changed(team);
        }
        setChanged();
        if (status == Status.RUNNING && server.random.nextInt(3) == 0) particles(ParticleTypes.CLOUD, 1);
    }

    /**
     * 本台自己的运行没有记录（运行记录之前的存档，或记录已被清除）：按本台的字段补建，进度沿用。
     * Records this table's own run when it has none, as in a save from before run records or after the records were
     * cleared: the run goes on from the table's own progress.
     */
    private ExperimentRun adopt(TeamDataHolder team, ProjectRequirement definition) {
        var record = new ExperimentRun(level.dimension(), worldPosition, tableId(), run, requirement, session,
                definition.space().site().map(value -> ExperimentSite.Box.of(worldPosition, value)), definition.space().researchers(),
                progress, definition.duration(), "", status, reason, ExperimentRun.Outcome.NONE, "", level.getGameTime());
        ExperimentRunClock.begin(team, record);
        return record;
    }

    /**
     * 加载后的第一刻：从运行记录取回进度和状态，落地离开期间的结果；本台没有在运行时，丢掉这个位置上的旧记录。
     * The first tick after loading: the run's progress and state come back from its record and a result left while
     * away is carried out. A table without a started run drops an old record of its place, so nothing is settled twice.
     */
    void resume() {
        var team = team().orElse(null);
        if (team == null) return;
        resumePreparation(team);
        var record = ExperimentRunClock.find(team, key()).orElse(null);
        if (record == null) return;
        if (!started() && record.staffed && record.tableId.equals(tableId()) && (run == null || record.run.equals(run) && record.requirement.equals(requirement))
                && (selection == null || record.session.equals(selection))) {
            run = record.run;
            requirement = record.requirement;
            session = record.session;
            selection = null;
            holds = new ArrayList<>(record.authorizedBenches);
            clearPreparation();
            mirror(record, false);
        }
        if (!started()) {
            if (record.rig.isPresent()) {
                if (record.outcome == ExperimentRun.Outcome.NONE) {
                    record.rig.get().cancel((ServerLevel) level, team, record);
                    record.outcome = ExperimentRun.Outcome.RELEASE;
                    ExperimentRunClock.changed(team);
                }
                if (!record.rig.get().land((ServerLevel)level, team, record)) return;
            }
            ExperimentRunClock.end(team, key());
            if (run == null) ExperimentTableIndex.remove(team.getId(), key());
            return;
        }
        // Someone else's record of this place is replaced at the next check, when this table records its own run.
        if (!owns(record)) return;
        if (record.outcome() != ExperimentRun.Outcome.NONE) {
            if (benchesLoaded()) applyOutcome(record);
            return;
        }
        mirror(record, false);
    }

    /**
     * 运行记录推进或暂停后同步到本台：界面、方块上方的状态和附近队友的提示都看这里。
     * Takes a run's progress and state from its record, for the screen, the label above the table and nearby
     * teammates; a change of state is announced when {@code announce} is set.
     */
    void mirror(ExperimentRun record, boolean announce) {
        Status was = status;
        String reasonWas = reason;
        progress = record.progress();
        duration = record.duration();
        int measured = record.rig.map(ResearchRig::deliveredMb).orElse(0);
        var rig = record.rig.orElse(null);
        String step = rig == null || record.outcome != ExperimentRun.Outcome.NONE ? "" : rig.stepLabel();
        String fault = rig == null ? "" : rig.fault();
        boolean operating = rig != null && rig.manual();
        boolean waterChanged = measured != deliveredMb || !step.equals(rigStep) || !fault.equals(rigFault) || operating != playerOperating;
        rigStep = step;
        rigFault = fault;
        playerOperating = operating;
        deliveredMb = measured;
        targetMb = record.rig.map(ResearchRig::targetMb).orElse(0);
        syncTime = record.syncTime();
        status = record.status();
        reason = record.reason();
        if (status != was || !reason.equals(reasonWas)) {
            if (announce) announce(was, reasonText());
            syncData();
        } else if (waterChanged || ++mirrored % SYNC_EVERY == 0) syncData();
        else setChanged();
    }

    /** The full line behind the reason a run is paused, for the teammates told about it. */
    private Component reasonText() {
        if (reason.equals("standby")) return Component.translatable("gui.frostedresearch.experiment.message.standby");
        for (Line line : report.lines()) if (line.key().equals(reason)) return line.component();
        return Component.translatableWithFallback("gui.frostedresearch.experiment.reason." + reason, reason);
    }

    /**
     * 落地一次已结算的实验：计入的用掉材料、放出产物，不计入的只解锁。知识已由运行计时器结算并通知了全队。之后同一需求还要做
     * 就回到准备中，否则清掉选用。
     * <p>
     * Carries out a settled run: a counted one uses up its materials and puts out its products, one not counted only
     * unlocks its benches. The run's clock has already settled the knowledge and told the team. The table then
     * prepares the same requirement again if it needs more runs, or lets it go.
     */
    void applyOutcome(ExperimentRun record) {
        if (record.rig.isPresent() && !record.rig.get().land((ServerLevel) level, team().orElseThrow(), record)) return;
        if (record.outcome() == ExperimentRun.Outcome.SETTLE) {
            boolean dropped = settle(record.box);
            completed++;
            if (record.message().startsWith(REVIEW_PREFIX)) sound(FRContents.Sounds.EXPERIMENT_PAUSE);
            else {
                sound(FRContents.Sounds.EXPERIMENT_COMPLETE);
                particles(ParticleTypes.HAPPY_VILLAGER, 12);
            }
            if (dropped) notifyNearby(Component.translatable("message.frostedresearch.experiment.products_dropped"));
        }
        String outcome = record.message().isEmpty() ? "unavailable" : record.message();
        resetRun();
        status = Status.PREPARING;
        reason = "";
        selection = UUID.randomUUID();
        message = outcome;
        // The next experiment for the same requirement starts from a fresh check; a satisfied one clears the target.
        var next = service().flatMap(service -> service.experimentRequirement(run, requirement));
        if (next.isEmpty()) clearTarget(message);
        else {
            refresh(next.get(), true);
            publish(next);
        }
        syncData();
    }

    /**
     * 完成时：用掉该用掉的材料，工具连耐久和名字原样留在桌上，产物放到留给它的桌上；万一放不下就找方框里别的空桌，
     * 再没有就掉在实验台边。返回是否有产物掉在了地上。
     * <p>
     * Settles a finished run: the used-up materials go, tools stay on their benches as they are, and each product goes
     * onto its bench. A product that cannot go there takes another empty bench of the box, or drops beside the table.
     * Returns whether any product dropped.
     *
     * @param box 本台还没检查过场地时（刚加载）用的方框 / the box to use while this table has not checked its site yet
     */
    private boolean settle(Optional<ExperimentSite.Box> box) {
        for (var use : holds)
            if (use.role() == ExperimentBenches.Role.MATERIAL && use.consumes() && level.getBlockEntity(use.pos()) instanceof ExperimentBenchBlockEntity bench) {
                bench.take(use.supply());
                benchParticles(use.pos(), ParticleTypes.SMOKE, 6);
            }
        List<ItemStack> spill = new ArrayList<>();
        for (var use : holds) {
            if (use.output().isEmpty()) continue;
            if (level.getBlockEntity(use.pos()) instanceof ExperimentBenchBlockEntity bench && bench.receive(use.output()))
                produced(use.pos());
            else spill.add(use.output().copy());
        }
        if (spill.isEmpty()) return false;
        var space = site.box().or(() -> box);
        if (space.isPresent())
            for (var bench : ExperimentBenches.find(level, space.get())) {
                if (spill.isEmpty()) break;
                if (bench.problem() == ExperimentBenches.Problem.NONE && bench.stack().isEmpty()
                        && level.getBlockEntity(bench.pos()) instanceof ExperimentBenchBlockEntity target && target.receive(spill.get(0))) {
                    spill.remove(0);
                    produced(bench.pos());
                }
            }
        for (ItemStack stack : spill)
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5, stack);
        return !spill.isEmpty();
    }

    private void produced(BlockPos bench) {
        benchParticles(bench, ParticleTypes.HAPPY_VILLAGER, 8);
        level.playSound(null, bench, FRContents.Sounds.EXPERIMENT_BENCH_PRODUCT.get(), SoundSource.BLOCKS, 0.8F, 1.0F);
    }

    private void benchParticles(BlockPos bench, ParticleOptions particle, int count) {
        if (level instanceof ServerLevel server)
            server.sendParticles(particle, bench.getX() + 0.5, bench.getY() + 1.15, bench.getZ() + 0.5, count, 0.2, 0.05, 0.2, 0.01);
    }

    /**
     * Sounds and tells nearby teammates when a run pauses or resumes.
     */
    private void announce(Status was, Component why) {
        if (was == status) return;
        if (status == Status.PAUSED) {
            sound(FRContents.Sounds.EXPERIMENT_PAUSE);
            particles(ParticleTypes.SMOKE, 4);
            notifyNearby(Component.translatable("message.frostedresearch.experiment.paused", why));
        } else if (status == Status.RUNNING && was == Status.PAUSED) {
            sound(FRContents.Sounds.EXPERIMENT_RESUME);
            notifyNearby(Component.translatable("message.frostedresearch.experiment.resumed"));
        }
    }

    private Component position() {
        return Component.literal(worldPosition.getX() + ", " + worldPosition.getY() + ", " + worldPosition.getZ());
    }

    private void notifyNearby(Component message) {
        team().ifPresent(team -> {
            for (ServerPlayer player : team.getOnlineMembers())
                if (player.level() == level && player.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= NOTICE_RANGE * NOTICE_RANGE)
                    player.displayClientMessage(message, true);
        });
    }

    /**
     * Pops the message up for every online teammate, and with {@code chat} also leaves it in their chat.
     */
    private void notifyTeam(Component message, boolean chat) {
        team().ifPresent(team -> {
            for (ServerPlayer player : team.getOnlineMembers()) {
                ChordaNetwork.INSTANCE.sendPlayer(player, new DisplayPopupPacket(message, 4000));
                if (chat) player.sendSystemMessage(message);
            }
        });
    }

    private void sound(Supplier<SoundEvent> sound) {
        if (level != null) level.playSound(null, worldPosition, sound.get(), SoundSource.BLOCKS, 0.8F, 1.0F);
    }

    private void particles(ParticleOptions particle, int count) {
        if (level instanceof ServerLevel server)
            server.sendParticles(particle, worldPosition.getX() + 0.5, worldPosition.getY() + 1.05, worldPosition.getZ() + 0.5,
                    count, 0.25, 0.05, 0.25, 0.01);
    }

    /**
     * 给订阅的玩家发送场地检查；离线、离开、换维度、界面已关或预览超时的订阅随之撤销，预览结束会告知客户端。
     * Sends site checks to subscribed players, dropping a subscription whose player left, closed the screen or let
     * the preview run out; an ended preview is told to the client.
     */
    private void serve(ServerLevel server, Map<UUID, Watch> targets, boolean previewing) {
        var service = service().orElse(null);
        Map<UUID, Watch> watchers = previewing ? previews : screens;
        Map<UUID, ExperimentSite.Scan> sent = previewing ? sentPreviews : sentScreens;
        Map<String, ExperimentSite.Scan> scans = new HashMap<>();
        for (var entry : targets.entrySet()) {
            ServerPlayer player = server.getServer().getPlayerList().getPlayer(entry.getKey());
            Watch watch = entry.getValue();
            double range = watch.preview() ? ExperimentTableActionPacket.PREVIEW_RANGE : 10;
            boolean gone = player == null || player.level() != server
                    || player.distanceToSqr(Vec3.atCenterOf(worldPosition)) > range * range
                    || (watch.preview() ? server.getGameTime() - watch.since() > PREVIEW_TICKS
                    : !(player.containerMenu instanceof ExperimentTableMenu menu && menu.getBlock() == this));
            var definition = gone || service == null ? Optional.<ProjectRequirement>empty() : service.experimentRequirement(watch.run(), watch.requirement());
            if (definition.isEmpty()) {
                watchers.remove(entry.getKey());
                sent.remove(entry.getKey());
                if (player != null && watch.preview())
                    FRNetwork.INSTANCE.sendPlayer(player, new ExperimentSitePacket(worldPosition, "", "", ExperimentSite.Scan.NONE));
                continue;
            }
            boolean bound = Objects.equals(run, watch.run()) && requirement.equals(watch.requirement());
            String key = watch.run() + "/" + watch.requirement();
            // The table's own experiment was just checked in full by refreshWatched; others are scanned for the watcher.
            ExperimentSite.Scan scan = scans.computeIfAbsent(key, ignored -> bound && site != ExperimentSite.Scan.NONE
                    ? site : look(definition.get(), staffing(definition.get(), bound)));
            if (scan.equals(sent.get(entry.getKey()))) continue;
            sent.put(entry.getKey(), scan);
            FRNetwork.INSTANCE.sendPlayer(player, new ExperimentSitePacket(worldPosition, watch.run().toString(), watch.requirement(), scan));
        }
    }

    /**
     * The table is broken: its benches are unlocked with everything still on them, and items from an old save drop.
     * A run that already counted, waiting for this table to settle it, uses up its materials and puts out its products
     * first; any other run is lost with its progress.
     */
    public void broken() {
        stopPreparation("broken");
        if (level instanceof ServerLevel) {
            team().flatMap(team -> ExperimentRunClock.find(team, key())).filter(this::owns)
                    .filter(record -> record.outcome() == ExperimentRun.Outcome.SETTLE).ifPresent(record -> {
                        settle(record.box);
                        completed++;
                    });
        }
        if (level == null) return;
        resetRun();
        for (ItemStack stack : legacy)
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
        legacy = new ArrayList<>();
    }

    /**
     * 旧存档里实验台格子中的物品，交给下一个使用它的本队玩家，只交一次；背包满了就掉在脚边。
     * Hands the items an old save kept in the table's slots to a teammate using it, once; what does not fit drops at
     * their feet.
     */
    public void handBack(ServerPlayer player) {
        team().ifPresent(team -> ExperimentPreparations.handReturns(team, player));
        if (legacy.isEmpty()) return;
        for (ItemStack stack : legacy) player.getInventory().placeItemBackInInventory(stack.copy());
        legacy = new ArrayList<>();
        setChanged();
        player.displayClientMessage(Component.translatable("message.frostedresearch.experiment.legacy_returned"), false);
    }

    // ---- Site preparation by the institute -------------------------------------------------------------------------

    /**
     * 请研究所派研究员布置本台选用的实验：研究员能来时开始，否则在界面上写明原因。开工后、正在布置时不受理。
     * Asks the institute to prepare the site of the chosen experiment: researchers start when they can come, otherwise
     * the screen says why not. Not while a run has started or a preparation is under way.
     */
    public void prepare(ServerPlayer player) {
        prepare(player, null);
    }

    /** A matching selection authorizes one staffed run after the site is ready. */
    public void authorize(ServerPlayer player, UUID expected) {
        if (expected != null && expected.equals(selection)) prepare(player, expected);
    }

    private void prepare(ServerPlayer player, UUID authorization) {
        if (!(level instanceof ServerLevel server) || run == null || status != Status.PREPARING || preparing()) return;
        var team = team().orElse(null);
        var service = service().orElse(null);
        if (team == null || service == null) return;
        if (service.standby(run)) {
            message = "standby";
            return;
        }
        var definition = target(service).orElse(null);
        if (definition == null) {
            clearTarget("unavailable");
            return;
        }
        if (authorization != null && definition.measurement().isPresent() && definition.apparatus().isEmpty()) {
            message = "pump_start_at_device";
            return;
        }
        var request = ExperimentPreparations.request(team, server, this, definition, player, authorization);
        if (!request.message().isEmpty()) message = request.message();
        if (request.started()) {
            ExperimentPreparations.find(team, key()).ifPresent(preparation -> mirrorPreparation(preparation, List.of()));
            sound(FRContents.Sounds.EXPERIMENT_START);
            particles(ParticleTypes.CLOUD, 4);
        } else updateAvailability();
    }

    /**
     * 玩家取消布置：已领未放的退回镇仓，已放下的留着。 / The player cancels the preparation: stock taken and not put down goes
     * back, what was put down stays.
     */
    public void cancelPreparation(ServerPlayer player) {
        if (!preparing()) return;
        stopPreparation("cancelled");
        message = "prepare.cancelled";
    }

    /** Ends this table's preparation, if any, and takes back the table's own state. */
    private void stopPreparation(String why) {
        if (!(level instanceof ServerLevel server)) return;
        var team = team().orElse(null);
        if (team == null || ExperimentPreparations.find(team, key()).isEmpty()) {
            if (preparing()) clearPreparation();
            return;
        }
        ExperimentPreparations.stop(team, server, key(), why, true);
        clearPreparation();
        // A cancelled table keeps its experiment and is the institute's post again as itself; switching, starting,
        // losing the experiment and breaking the table publish their own state right after.
        if (why.equals("cancelled")) {
            selection = UUID.randomUUID();
            publish(service().flatMap(this::target));
        }
    }

    private void clearPreparation() {
        prepDone = 0;
        prepTotal = 0;
        prepReason = "";
        prepShort = List.of();
        syncData();
    }

    /**
     * 布置记录推进后同步到本台：进度、暂停原因和缺口，界面和方块上方的状态都看这里。
     * Takes a preparation's progress, reason and shortfalls from its record, for the screen and the label.
     */
    void mirrorPreparation(ExperimentPreparation record, List<Line> shortfalls) {
        boolean changed = prepDone != record.done() || prepTotal != record.total() || !prepReason.equals(record.reason())
                || !prepShort.equals(shortfalls);
        prepDone = record.done();
        prepTotal = record.total();
        prepReason = record.reason();
        prepShort = List.copyOf(shortfalls);
        if (changed) syncData();
    }

    /**
     * 布置结束（做完或被停止）后本台回到自己的状态：重查场地，按自己的需求登记岗位。
     * The preparation is over, finished or stopped: the table checks its site again and posts its own need.
     */
    void preparationEnded() {
        prepDone = 0;
        prepTotal = 0;
        prepReason = "";
        prepShort = List.of();
        var definition = service().flatMap(this::target);
        if (status == Status.PREPARING && definition.isPresent()) refresh(definition.get(), true);
        publish(definition);
        syncData();
    }

    /** The first tick after loading: the preparation's progress comes back, or a record no longer this table's ends. */
    private void resumePreparation(TeamDataHolder team) {
        var record = ExperimentPreparations.find(team, key()).orElse(null);
        if (record == null) {
            if (prepTotal > 0 || !prepReason.isEmpty()) clearPreparation();
            return;
        }
        if (!preparing(record)) {
            ExperimentPreparations.stop(team, (ServerLevel) level, key(), "table_gone", true);
            if (preparing()) clearPreparation();
            return;
        }
        mirrorPreparation(record, service().flatMap(this::target).map(record::shortfallLines).orElse(List.of()));
    }

    /** Whether researchers could come now, for the screen; asked only while someone has it open. */
    private void updateAvailability() {
        if (!(level instanceof ServerLevel server) || run == null || started() || preparing()) return;
        String now = team().map(team -> ExperimentSiteSupply.availability(team, server, worldPosition)).orElse(ExperimentSiteSupply.NO_INSTITUTE);
        if (now.equals(prepAvailability)) return;
        prepAvailability = now;
        syncData();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        needsPublish = true;
        needsResume = true;
    }

    @Override
    public void onRemoved() {
        forget(false);
    }

    @Override
    public void onUnloaded() {
        forget(true);
    }

    /** Leaves the index, except for a started run going on in an unloading chunk, which its record keeps there. */
    private void forget(boolean unloading) {
        UUID team = IOwnerTile.getOwner(this);
        // A started run or a preparation goes on while the chunk is unloaded, so its record keeps the entry.
        boolean goesOn = unloading && (started() || level != null && !level.isClientSide
                && team().flatMap(holder -> ExperimentPreparations.find(holder, key())).isPresent());
        if (team != null && level != null && !level.isClientSide && !goesOn)
            ExperimentTableIndex.remove(team, new ExperimentTableIndex.Key(level.dimension(), worldPosition));
        screens.clear();
        previews.clear();
        sentScreens.clear();
        sentPreviews.clear();
    }

    @Override
    public void readCustomNBT(CompoundTag nbt, boolean descPacket) {
        // Tables saved while the identity served the pump workshop kept it under its old key.
        if (!descPacket) tableId = nbt.hasUUID("table_id") ? nbt.getUUID("table_id")
                : nbt.hasUUID("pump_table_id") ? nbt.getUUID("pump_table_id") : null;
        session = nbt.hasUUID("session") ? nbt.getUUID("session") : null;
        boolean slotted = false;
        if (!descPacket) {

            holds = new ArrayList<>(ExperimentBenches.Use.read(nbt.getList("holds", Tag.TAG_COMPOUND)));
            legacy = new ArrayList<>(items(nbt.getList("legacy_items", Tag.TAG_COMPOUND)));
            // Tables saved before the benches kept materials and products in slots; those items wait to be handed back.
            slotted = nbt.contains("inventory") || nbt.contains("outputs") || nbt.contains("spent");
            if (slotted) {
                legacy.addAll(slots(nbt.getCompound("inventory")));
                legacy.addAll(slots(nbt.getCompound("outputs")));
            }
        }
        run = nbt.hasUUID("run") ? nbt.getUUID("run") : null;
        selection = nbt.hasUUID("selection") ? nbt.getUUID("selection") : null;
        requirement = nbt.getString("requirement");
        try {
            status = Status.valueOf(nbt.getString("status"));
        } catch (IllegalArgumentException unknown) {
            status = Status.IDLE;
        }
        // Tables saved before the rework were idle while holding a chosen experiment.
        if (status == Status.IDLE && run != null) status = Status.PREPARING;
        if (status != Status.IDLE && run == null) status = Status.IDLE;
        reason = nbt.getString("reason");
        progress = nbt.getInt("progress");
        deviceSelected = nbt.getBoolean("device_selected");
        rigStep = nbt.getString("rig_step");
        rigFault = nbt.getString("rig_fault");
        playerOperating = nbt.getBoolean("player_operating");
        deliveredMb = nbt.getInt("delivered_mb");
        targetMb = nbt.getInt("target_mb");
        // An old run had taken its materials at the start; it starts over from the benches, and they come back.
        if (!descPacket && (status == Status.RUNNING || status == Status.PAUSED) && (slotted || session == null)) {
            if (slotted) {
                legacy.addAll(items(nbt.getList("spent", Tag.TAG_COMPOUND)));
                // The slotted assembly table stored the settlement for its already consumed inputs.
                if (!nbt.contains("spent")) legacy.addAll(slots(nbt.getCompound("pending")));
            }
            status = Status.PREPARING;
            reason = "";
            progress = 0;
            session = null;
            holds = new ArrayList<>();
        }
        duration = nbt.getInt("duration");
        completed = nbt.getInt("completed");
        syncTime = nbt.getLong("sync_time");
        message = nbt.getString("message");
        report = ExperimentReport.read(nbt.getCompound("report"));
        try {
            tone = ExperimentReport.Tone.valueOf(nbt.getString("tone"));
        } catch (IllegalArgumentException unknown) {
            tone = report.tone();
        }
        prepDone = nbt.getInt("prep_done");
        prepTotal = nbt.getInt("prep_total");
        prepReason = nbt.getString("prep_reason");
        prepShort = ExperimentReport.read(nbt.getCompound("prep_short")).lines();
        prepAvailability = nbt.contains("prep_availability") ? nbt.getString("prep_availability") : ExperimentSiteSupply.NO_INSTITUTE;
        if (!descPacket) site = ExperimentSite.Scan.NONE;
    }

    @Override
    public void writeCustomNBT(CompoundTag nbt, boolean descPacket) {
        if (!descPacket && tableId != null) nbt.putUUID("table_id", tableId);
        if (session != null) nbt.putUUID("session", session);
        if (!descPacket) {
            if (!holds.isEmpty()) nbt.put("holds", ExperimentBenches.Use.write(holds));
            if (!legacy.isEmpty()) nbt.put("legacy_items", items(legacy));
        }
        if (run != null) nbt.putUUID("run", run);
        if (selection != null) nbt.putUUID("selection", selection);
        nbt.putString("requirement", requirement);
        nbt.putString("status", status.name());
        nbt.putBoolean("device_selected", deviceSelected);
        nbt.putString("reason", reason);
        nbt.putInt("progress", progress);
        if (descPacket) {
            nbt.putString("rig_step", rigStep);
            nbt.putString("rig_fault", rigFault);
            nbt.putBoolean("player_operating", playerOperating);
        }
        if (descPacket && targetMb > 0) {
            nbt.putInt("delivered_mb", deliveredMb);
            nbt.putInt("target_mb", targetMb);
        }
        nbt.putInt("duration", duration);
        nbt.putInt("completed", completed);
        nbt.putLong("sync_time", syncTime);
        nbt.putString("message", message);
        nbt.put("report", report.write());
        nbt.putString("tone", tone.name());
        if (descPacket && (prepTotal > 0 || !prepReason.isEmpty())) {
            nbt.putInt("prep_done", prepDone);
            nbt.putInt("prep_total", prepTotal);
            nbt.putString("prep_reason", prepReason);
            if (!prepShort.isEmpty()) nbt.put("prep_short", new ExperimentReport(prepShort).write());
        }
        nbt.putString("prep_availability", prepAvailability);
    }

    private static ListTag items(List<ItemStack> stacks) {
        ListTag list = new ListTag();
        for (ItemStack stack : stacks) list.add(stack.save(new CompoundTag()));
        return list;
    }

    /**
     * The stacks of a saved item handler, the slot layout an old table saved.
     */
    private static List<ItemStack> slots(CompoundTag handler) {
        return items(handler.getList("Items", Tag.TAG_COMPOUND));
    }

    private static List<ItemStack> items(ListTag list) {
        List<ItemStack> stacks = new ArrayList<>();
        for (Tag tag : list) {
            ItemStack stack = ItemStack.of((CompoundTag) tag);
            if (!stack.isEmpty()) stacks.add(stack);
        }
        return stacks;
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new ExperimentTableMenu(id, inventory, this);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.frostedresearch.experiment_table");
    }
}
