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

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.FRSpecialDataTypes;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentPreparation.Notice;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentPreparation.Pending;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Tier;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSitePlan.Kind;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSitePlan.Unit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * 研究员布置实验空间的进行：发起、计时、领料与放置、离开期间的领料与回来后的落地、结束与 Tip。
 * <ul>
 *   <li>每条布置记录每 {@link ExperimentTableBlockEntity#CHECK_INTERVAL} 刻推进一次，与实验台区块是否加载无关。研究员在岗
 *   （上工时间、岗位上有人、岗位没有暂停）时才计时，每 {@link ExperimentSitePlan#UNIT_TICKS} 刻做完一个单元。</li>
 *   <li>场地加载时当场放下；格子已经符合就不扣料，被别的方块占着就跳过。场地没加载时先从镇仓领料，记为已领未放，
 *   场地加载后每台每刻最多尝试 {@link #LAND_PER_TICK} 个待放单元。领不到的记为缺口。</li>
 *   <li>单元都做完、已领的都放下后结束：重查场地，给发起的玩家发 Tip，玩家不在线就等他登录。</li>
 *   <li>需求失效或实验台不在了时停止并退料；玩家取消、改选、开工或拆台时由实验台停止，同样退料。已放下的都留着。</li>
 * </ul>
 * <p>
 * Researchers preparing experiment sites: asking, timing, taking stock and putting it down, taking stock while the site
 * is away and putting it down once it loads, and the tip at the end. Each preparation advances every
 * {@link ExperimentTableBlockEntity#CHECK_INTERVAL} ticks whether or not its table is loaded, and only while a researcher
 * of its post is at work, one unit per {@link ExperimentSitePlan#UNIT_TICKS} ticks. A loaded site gets each unit at
 * once, nothing taken for a cell already right and a cell held by another block skipped; an unloaded one has the stock
 * taken now and put down, a few units a tick, once it loads, after the same look at the cell. Stock not to be had is a
 * shortfall. Once every unit is worked through and nothing waits to be put down, the site is checked again and the
 * player who asked gets a tip, at their next login if they are away. A requirement no longer needed or a table gone
 * stops it and gives the stock back; the table stops it the same way when the player cancels, switches, starts or
 * breaks it. What was put down stays.
 */
@Mod.EventBusSubscriber(modid = FRMain.MODID)
public final class ExperimentPreparations {
    /** Units put down per tick at most once a site that was away loads. */
    public static final int LAND_PER_TICK = 8;
    /** What a preparation needs to go on: one researcher of its post at work. */
    public static final ProjectRequirement.Researchers HANDS = new ProjectRequirement.Researchers(1, 0);
    /** Ticks a unit waits for whoever stands in its cell before it is given up. */
    static final int STALL_TICKS = 20 * 30;
    /** Ticks after logging in before waiting tips go out, so they do not drop behind the loading screen. */
    private static final int LOGIN_DELAY = 60;

    /** Tables being prepared, across teams, and the team holder each belongs to. */
    private static final ExperimentTableIndex.ActiveTables ACTIVE = new ExperimentTableIndex.ActiveTables();
    /** Players who logged in, and the server tick their waiting tips go out. */
    private static final Map<UUID, Integer> LOGINS = new HashMap<>();

    private ExperimentPreparations() {
    }

    private static TeamExperimentData data(TeamDataHolder team) {
        return team.getData(FRSpecialDataTypes.EXPERIMENTS);
    }

    /** The team's preparation of a table, if researchers are on it. */
    public static Optional<ExperimentPreparation> find(TeamDataHolder team, ExperimentTableIndex.Key table) {
        return data(team).preparation(table);
    }

    /** The team's preparations, for commands and tests. */
    public static Collection<ExperimentPreparation> all(TeamDataHolder team) {
        return data(team).preparations();
    }

    /** Tips the team keeps for players who were away, for commands and tests. */
    public static List<Notice> notices(TeamDataHolder team) {
        return data(team).notices();
    }

    /**
     * 正在布置的实验台上还要放方块的格子：研究所给研究员找站位时避开。
     * The cells still to get a block at a table being prepared, which the institute keeps its researchers out of.
     */
    public static Set<BlockPos> ahead(UUID team, ExperimentTableIndex.Key table) {
        if (CTeamDataManager.INSTANCE == null) return Set.of();
        TeamDataHolder holder = CTeamDataManager.INSTANCE.get(team);
        return holder == null ? Set.of() : find(holder, table).map(ExperimentPreparation::ahead).orElse(Set.of());
    }

    // ---- Asking and stopping ------------------------------------------------------------------------------------------

    /**
     * 请研究员布置的结果：实验台显示的消息，以及是否已经开始。 / What asking for a preparation came to: the table's message,
     * and whether researchers are on their way.
     */
    record Request(boolean started, String message) {
    }

    /**
     * 实验台请研究所布置它选用的实验：研究所能派人时算出施工单并开始，告诉发起的玩家要做多少、大约多久。
     * The table asks the institute to prepare its chosen experiment. When researchers can come, the work list is drawn
     * up and the preparation starts, and the player who asked hears how much there is and about how long it takes.
     */
    static Request request(TeamDataHolder team, ServerLevel level, ExperimentTableBlockEntity table, ProjectRequirement definition,
                           ServerPlayer player, @Nullable UUID authorization) {
        BlockPos pos = table.getBlockPos();
        var key = new ExperimentTableIndex.Key(level.dimension(), pos);
        if (find(team, key).isPresent() || ExperimentRunClock.find(team, key).isPresent()) return new Request(false, "");
        String available = ExperimentSiteSupply.availability(team, level, pos);
        if (authorization == null && !available.isEmpty()) return new Request(false, "prepare.unavailable." + available);
        var plan = ExperimentSitePlan.plan(level, pos, definition, ExperimentPreparation.facing(pos, player.position()));
        if (authorization == null && plan.units().isEmpty()) return new Request(false, "prepare.nothing");
        if (authorization != null && definition.space().site().isPresent() && !ExperimentTableIndex.occupying(level.dimension(),
                ExperimentSite.Box.of(pos, definition.space().site().get()), pos).isEmpty()) return new Request(false, "site.occupied");
        var preparation = ExperimentPreparation.start(level.dimension(), pos, table.tableId(), table.run(), table.requirement(),
                player.getUUID(), definition, plan);
        preparation.authorization = authorization;
        preparation.surveyed = plan.manual().isEmpty();
        preparation.orientation = ExperimentPreparation.facing(pos, player.position());
        if (authorization != null && plan.units().isEmpty()) preparation.reason = "preparing";
        data(team).putPreparation(preparation);
        ACTIVE.put(key, team.getId());
        publish(team, preparation);
        if (authorization != null && plan.units().isEmpty() && plan.manual().isEmpty() && preparation.siteLoaded(level)) {
            if (definition.apparatus().isPresent() ? beginRig(level, team, preparation, definition)
                    : ExperimentStaffing.status(team, level, pos, preparation.crew, false).working() && table.startBatch(authorization))
                return new Request(true, "started");
        }
        player.displayClientMessage(Component.translatable("message.frostedresearch.experiment.prepare.started",
                plan.units().size(), duration(plan.units().size() * ExperimentSitePlan.UNIT_TICKS)), true);
        return new Request(true, "prepare.started");
    }

    /** Ways a preparation can stop that the player who asked did not choose, so they get a tip about it. */
    private static final Set<String> TOLD = Set.of("unavailable", "table_gone");

    /**
     * 结束一张实验台的布置：已领未放的退回镇仓，放不下的留给下一个用实验台的队友；已放下的留在世界里。
     * {@code fromTable} 为真时由实验台随后登记自己的状态；否则这里通知加载着的实验台，没加载的从索引里撤下。
     * <p>
     * Ends a table's preparation. Stock taken and not put down goes back to the warehouse, and what does not fit waits
     * for the next teammate at a table; what was put down stays. With {@code fromTable} the table records its own state
     * afterwards; otherwise a loaded table is told and an unloaded one leaves the index.
     */
    static void stop(TeamDataHolder team, ServerLevel level, ExperimentTableIndex.Key table, String why, boolean fromTable) {
        ExperimentPreparation preparation = data(team).removePreparation(table).orElse(null);
        ACTIVE.remove(table);
        if (preparation == null) return;
        for (Pending item : preparation.pending) giveBack(team, level, preparation.pos, item.stack());
        preparation.pending.clear();
        if (TOLD.contains(why))
            deliver(level.getServer(), team, new Notice(preparation.requester, "stopped." + why, preparation.title, preparation.pos, List.of()));
        if (!fromTable) release(level, team, preparation);
        TeamResearchService.sync(team);
    }

    /** The table takes its own state back, or leaves the index while it is away. */
    private static void release(ServerLevel level, TeamDataHolder team, ExperimentPreparation preparation) {
        var table = tableAt(level, preparation.pos);
        if (table.isPresent()) table.get().preparationEnded();
        else ExperimentTableIndex.remove(team.getId(), preparation.key());
    }

    /**
     * 管理命令：停止队伍的布置（{@code only} 为空时全部），退回已领未放的物品。
     * For the administration command: stops the team's preparations, or the one on {@code only}, giving back their
     * stock. Returns how many stopped.
     */
    public static int clear(MinecraftServer server, TeamDataHolder team, Optional<ExperimentTableIndex.Key> only) {
        int stopped = 0;
        for (ExperimentPreparation preparation : data(team).preparations()) {
            if (only.isPresent() && !only.get().equals(preparation.key())) continue;
            ServerLevel level = server.getLevel(preparation.dimension);
            if (level == null) {
                data(team).removePreparation(preparation.key());
                ACTIVE.remove(preparation.key());
                ExperimentTableIndex.remove(team.getId(), preparation.key());
            } else stop(team, level, preparation.key(), "cleared", false);
            stopped++;
        }
        return stopped;
    }

    /**
     * 镇仓放不下而退给队伍的物品，交给使用实验台的队友；背包满了掉在脚边。
     * Hands the stock the warehouse had no room for to a teammate using a table; what does not fit drops at their feet.
     */
    static void handReturns(TeamDataHolder team, ServerPlayer player) {
        List<ItemStack> returned = data(team).takeReturns();
        if (returned.isEmpty()) return;
        for (ItemStack stack : returned) player.getInventory().placeItemBackInInventory(stack.copy());
        player.displayClientMessage(Component.translatable("message.frostedresearch.experiment.prepare.returned"), false);
    }

    static void giveBack(TeamDataHolder team, ServerLevel level, BlockPos table, ItemStack stack) {
        if (stack.isEmpty()) return;
        ItemStack left = ExperimentSiteSupply.give(team, stack.copy());
        if (left.isEmpty()) return;
        if (level.isLoaded(table))
            Containers.dropItemStack(level, table.getX() + 0.5, table.getY() + 1.1, table.getZ() + 0.5, left);
        else data(team).addReturn(left);
    }

    // ---- The clock ----------------------------------------------------------------------------------------------------

    /** Called once per server tick, before the knowledge snapshots go out. */
    public static void tick(MinecraftServer server) {
        if (!LOGINS.isEmpty()) greet(server);
        if (ACTIVE.isEmpty() || CTeamDataManager.INSTANCE == null) return;
        for (var entry : ACTIVE.entries()) {
            var key = entry.getKey();
            TeamDataHolder team = CTeamDataManager.INSTANCE.get(entry.getValue());
            ExperimentPreparation preparation = team == null ? null : data(team).preparation(key).orElse(null);
            if (preparation == null) {
                ACTIVE.remove(key);
                continue;
            }
            ServerLevel level = server.getLevel(key.dimension());
            if (level == null) continue;
            // What was taken while the site was away goes down as soon as it is there, a few units a tick.
            if (!preparation.pending.isEmpty() && preparation.siteLoaded(level)) {
                land(level, team, preparation);
                if (data(team).preparation(key).orElse(null) != preparation) continue;
            }
            if ((level.getGameTime() + ExperimentRunClock.phase(key.pos())) % ExperimentTableBlockEntity.CHECK_INTERVAL == 0)
                step(level, team, preparation);
        }
    }

    private static void step(ServerLevel level, TeamDataHolder team, ExperimentPreparation preparation) {
        KnowledgeService service = KnowledgeService.forTeam(team, level.getGameTime());
        ProjectRequirement definition = null;
        String reason;
        if (service.standby(preparation.run)) reason = "standby";
        else {
            definition = service.experimentRequirement(preparation.run, preparation.requirement).orElse(null);
            if (definition == null) {
                stop(team, level, preparation.key(), "unavailable", false);
                return;
            }
            if (!preparation.matchesPrototype(definition)) {
                stop(team, level, preparation.key(), "blast_material", false);
                return;
            }
            if (level.isLoaded(preparation.pos) && table(level, preparation).isEmpty()) {
                stop(team, level, preparation.key(), "table_gone", false);
                return;
            }
            if (preparation.finished && !preparation.pending.isEmpty() && preparation.authorization != null
                    && beginRig(level, team, preparation, definition)) return;
            if (preparation.finished) reason = preparation.pending.isEmpty() ? "" : "landing";
            else {
                var staffing = ExperimentStaffing.status(team, level, preparation.pos, preparation.authorization == null ? HANDS : preparation.crew, false);
                reason = staffing.reason();
            }
        }
        if (definition != null && preparation.finished && preparation.pending.isEmpty()) {
            conclude(level, team, preparation, definition);
            return;
        }
        if (!reason.isEmpty() && reason.equals(preparation.reason)) return;
        preparation.reason = reason;
        if (reason.isEmpty() && !preparation.finished) {
            preparation.work = Math.min(ExperimentSitePlan.UNIT_TICKS, preparation.work + ExperimentTableBlockEntity.CHECK_INTERVAL);
            if (preparation.work >= ExperimentSitePlan.UNIT_TICKS && preparation.cursor < preparation.units.size()) {
                preparation.work -= ExperimentSitePlan.UNIT_TICKS;
                work(level, team, preparation, definition);
            }
            if (preparation.cursor >= preparation.units.size()) {
                preparation.finished = true;
                preparation.work = 0;
                if (!preparation.pending.isEmpty()) preparation.reason = "landing";
            }
        }
        data(team).changed();
        if (definition != null && preparation.finished && preparation.pending.isEmpty()) {
            conclude(level, team, preparation, definition);
            return;
        }
        publish(team, preparation);
        mirror(level, preparation, definition);
    }

    /**
     * 做完游标处的单元：场地加载时当场放下；场地不在、有人站在格子里或它的实验桌还没放好时先领料，之后再放。
     * Works through the unit at the cursor. A loaded site gets it at once; when the site is away, someone stands in the
     * cell or its bench is still to come, the stock is taken now and put down later.
     */
    private static void work(ServerLevel level, TeamDataHolder team, ExperimentPreparation preparation, ProjectRequirement definition) {
        int index = preparation.cursor;
        Unit unit = preparation.units.get(index);
        boolean staffed = preparation.authorization != null;
        if (staffed) preparation.shortfalls.clear();
        boolean loaded = preparation.siteLoaded(level);
        if (staffed && !loaded && unit.kind() == Kind.ITEM) {
            var last = preparation.pending.isEmpty() ? null : preparation.pending.get(preparation.pending.size() - 1);
            ItemStack held = last != null && last.unit() == index ? last.stack() : ItemStack.EMPTY;
            int missing = unit.count() - held.getCount();
            var more = ExperimentSiteSupply.take(team, held.isEmpty() ? accepts(unit, definition) : s -> ItemStack.isSameItemSameTags(s, held), missing);
            if (!more.isEmpty()) {
                if (held.isEmpty()) preparation.pending.add(new Pending(index, more));
                else held.grow(more.getCount());
            }
            missing -= more.getCount();
            if (missing > 0) {
                shortfall(preparation, unit, definition, missing);
                preparation.reason = "rig_stock";
                return;
            }
            preparation.cursor++;
            preparation.done++;
            return;
        }
        Put put = loaded ? put(level, team, preparation, unit, definition, ItemStack.EMPTY) : Put.LATER;
        if (put.result() == Result.WAIT || put.result() == Result.LATER) {
            ItemStack stock = take(team, preparation, unit, definition);
            if (stock.isEmpty()) {
                shortfall(preparation, unit, definition, unit.count());
                if (staffed) { preparation.reason = "rig_stock"; return; }
            }
            else {
                preparation.pending.add(new Pending(index, stock));
                if (unit.kind() == Kind.ITEM && stock.getCount() < unit.count())
                    shortfall(preparation, unit, definition, unit.count() - stock.getCount());
            }
        } else {
            record(preparation, unit, definition, put);
            if (staffed && put.result() == Result.PLACED && put.missing() > 0) {
                preparation.reason = "rig_stock";
                return;
            }
            if (staffed && put.result() != Result.PLACED && put.result() != Result.ALREADY) {
                preparation.reason = put.result() == Result.SHORT ? "rig_stock" : "rig_obstructed";
                return;
            }
        }
        preparation.cursor++;
        preparation.done++;
    }

    /**
     * 把已领未放的放下，每刻有上限；有人站在格子里的先留着，等太久就放弃。都放下、单元也都做完时结束。
     * Puts down what was taken while away, a few units a tick. A unit whose cell someone stands in waits, and is given
     * up after a while. Once nothing waits and every unit is worked through, the preparation concludes.
     */
    private static void land(ServerLevel level, TeamDataHolder team, ExperimentPreparation preparation) {
        KnowledgeService service = KnowledgeService.forTeam(team, level.getGameTime());
        // Without the requirement the next check stops the preparation and gives the stock back.
        ProjectRequirement definition = service.experimentRequirement(preparation.run, preparation.requirement).orElse(null);
        if (definition == null || !preparation.matchesPrototype(definition)
                || level.isLoaded(preparation.pos) && table(level, preparation).isEmpty()) return;
        if (landPending(level, team, preparation, definition) == 0) return;
        if (preparation.finished && preparation.pending.isEmpty()) {
            conclude(level, team, preparation, definition);
            return;
        }
        data(team).changed();
        mirror(level, preparation, definition);
    }

    /** Try one bounded pass over paid deliveries, returning how many units left the queue. */
    static int landPending(ServerLevel level, TeamDataHolder team, ExperimentPreparation preparation, ProjectRequirement definition) {
        int handled = 0;
        int i = preparation.landingCursor;
        for (int attempts = 0; attempts < LAND_PER_TICK && i < preparation.pending.size(); attempts++) {
            Pending item = preparation.pending.get(i);
            Unit unit = preparation.units.get(item.unit());
            Put put = put(level, team, preparation, unit, definition, item.stack());
            if (put.result() == Result.WAIT || put.result() == Result.LATER) {
                preparation.passWaited |= put.result() == Result.WAIT;
                i++;
            } else {
                preparation.pending.remove(i);
                record(preparation, unit, definition, put);
                handled++;
            }
        }
        boolean endOfPass = i >= preparation.pending.size();
        preparation.landingCursor = endOfPass ? 0 : i;
        if (handled > 0 || (endOfPass && !preparation.passWaited)) preparation.stalled = 0;
        else if (preparation.passWaited || preparation.stalled > 0) preparation.stalled++;
        if (endOfPass) preparation.passWaited = false;
        return handled;
    }

    // ---- Putting things down ------------------------------------------------------------------------------------------

    private enum Result {
        /** Put down. */
        PLACED,
        /** Already right: nothing taken, any stock given back. */
        ALREADY,
        /** Another block holds the cell, or the block cannot stand there. */
        BLOCKED,
        /** The warehouse has none. */
        SHORT,
        /** Someone stands in the cell. */
        WAIT,
        /** Not yet: the site is away, or the bench it goes on is still to come. */
        LATER,
        /** No empty bench for an item, and none to come. */
        NO_BENCH
    }

    /** @param missing 物品单元还差的数量 / for an item, how many are still short */
    private record Put(Result result, int missing) {
        static final Put PLACED = new Put(Result.PLACED, 0), ALREADY = new Put(Result.ALREADY, 0), BLOCKED = new Put(Result.BLOCKED, 0),
                SHORT = new Put(Result.SHORT, 0), WAIT = new Put(Result.WAIT, 0), LATER = new Put(Result.LATER, 0);
    }

    /** Writes what a unit came to into the shortfalls. */
    private static void record(ExperimentPreparation preparation, Unit unit, ProjectRequirement definition, Put put) {
        switch (put.result()) {
            case SHORT -> shortfall(preparation, unit, definition, unit.kind() == Kind.ITEM ? put.missing() : unit.count());
            case BLOCKED -> preparation.shortOf("blocked", -1, 1);
            case NO_BENCH -> preparation.shortOf("no_bench", unit.index(), put.missing());
            case PLACED -> {
                if (put.missing() > 0) shortfall(preparation, unit, definition, put.missing());
            }
            default -> {
            }
        }
    }

    private static void shortfall(ExperimentPreparation preparation, Unit unit, ProjectRequirement definition, int count) {
        switch (unit.kind()) {
            case FLOOR, WALL -> preparation.shortOf("building_block", -1, count);
            case DOOR -> preparation.shortOf("door", -1, count);
            case BENCH -> preparation.shortOf("bench", -1, count);
            case APPARATUS -> preparation.shortOf("apparatus", unit.index(), count);
            case BLOCK -> preparation.shortOf("block", unit.index(), count);
            case ITEM -> preparation.shortOf("item", unit.index(), count);
        }
    }

    /** What a unit takes from the warehouse. */
    private static Predicate<ItemStack> accepts(Unit unit, ProjectRequirement definition) {
        return switch (unit.kind()) {
            case FLOOR, WALL -> stack -> ExperimentSitePlan.buildingBlock(stack, definition);
            case DOOR -> ExperimentSitePlan::handDoor;
            case BENCH -> ExperimentSitePlan::bench;
            case APPARATUS -> stack -> definition.apparatus().filter(rig -> unit.index() >= 0 && unit.index() < rig.placements().size())
                    .map(rig -> net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem()).equals(rig.placements().get(unit.index()).item())).orElse(false);
            case BLOCK -> {
                var wanted = unit.index() >= 0 && unit.index() < definition.space().blocks().size()
                        ? definition.space().blocks().get(unit.index()) : null;
                yield stack -> wanted != null && ExperimentSitePlan.spaceBlock(stack, wanted);
            }
            case ITEM -> {
                var material = unit.index() >= 0 && unit.index() < definition.materials().size() ? definition.materials().get(unit.index()) : null;
                yield stack -> material != null && material.matches(stack);
            }
        };
    }

    /**
     * 一个单元从镇仓领的料。地板和墙先接着用上一块建材，仓库里没有了才另挑库存最多的一种：按块挑库存最多的会在两种
     * 一样多的建材之间来回换，墙就成了花的。
     * The stock a unit takes from the warehouse. Floors and walls keep to the building block used last and pick the kind
     * held most only when it runs out: picking the largest pile block by block would switch between two equal piles and
     * leave a patchwork wall.
     */
    private static ItemStack take(TeamDataHolder team, ExperimentPreparation preparation, Unit unit, ProjectRequirement definition) {
        if (unit.kind() == Kind.FLOOR || unit.kind() == Kind.WALL) {
            ItemStack last = preparation.building;
            if (!last.isEmpty()) {
                ItemStack same = ExperimentSiteSupply.take(team, stack -> ItemStack.isSameItemSameTags(stack, last), 1);
                if (!same.isEmpty()) return same;
            }
            ItemStack taken = ExperimentSiteSupply.take(team, accepts(unit, definition), 1);
            if (!taken.isEmpty()) preparation.building = taken.copyWithCount(1);
            return taken;
        }
        var filter = accepts(unit, definition);
        if (unit.kind() == Kind.APPARATUS)
            filter = filter.and(stack -> SteamTrial.usable(stack, team.getId(), preparation.run));
        return ExperimentSiteSupply.take(team, filter, unit.kind() == Kind.ITEM ? unit.count() : 1);
    }

    /**
     * 放下一个单元。{@code taken} 是离开期间已领的物品，为空时从镇仓现领。除非结果是稍后再放（{@code WAIT}、{@code LATER}），
     * 没用上的都退回镇仓。
     * Puts one unit down, with {@code taken} the stock taken while away or, when empty, stock taken now. Unless the
     * unit is to be put down later ({@code WAIT}, {@code LATER}), whatever it does not use goes back.
     */
    private static Put put(ServerLevel level, TeamDataHolder team, ExperimentPreparation preparation, Unit unit,
                           ProjectRequirement definition, ItemStack taken) {
        BlockPos pos = unit.pos();
        return switch (unit.kind()) {
            case FLOOR -> block(level, team, preparation, unit, definition, taken, ExperimentSitePlan.floorSatisfied(level, pos));
            case WALL -> block(level, team, preparation, unit, definition, taken, ExperimentSitePlan.wallSatisfied(level, pos));
            case DOOR -> door(level, team, preparation, unit, taken);
            case APPARATUS -> {
                var rig = definition.apparatus().orElse(null);
                if (rig == null || unit.index() < 0 || unit.index() >= rig.placements().size()) yield unused(level, team, preparation, taken, Put.BLOCKED);
                var state = rig.placements().get(unit.index()).state().rotate(ExperimentSitePlan.rotation(unit.facing()));
                if (ResearchRig.matchesDevice(state, level.getBlockState(pos))) yield unused(level, team, preparation, taken, Put.ALREADY);
                if (!level.isEmptyBlock(pos) || !state.canSurvive(level, pos)) yield unused(level, team, preparation, taken, Put.BLOCKED);
                if (occupied(level, pos)) yield Put.WAIT;
                var stock = taken.isEmpty() ? take(team, preparation, unit, definition) : taken;
                if (stock.isEmpty()) yield Put.SHORT;
                if (!accepts(unit, definition).test(stock) || !level.setBlock(pos, state, Block.UPDATE_ALL)) yield unused(level, team, preparation, stock, Put.BLOCKED);
                SteamTrial.install(level.getBlockEntity(pos), stock);
                placed(level, pos, state);
                yield Put.PLACED;
            }
            case BENCH -> {
                var box = preparation.box.orElse(null);
                if (box == null || ExperimentSitePlan.benchesShort(level, box, definition) <= 0)
                    yield unused(level, team, preparation, taken, Put.ALREADY);
                // A bench counts only with nothing on top of it.
                if (!level.getBlockState(pos.above()).isAir()) yield unused(level, team, preparation, taken, Put.BLOCKED);
                yield block(level, team, preparation, unit, definition, taken, false);
            }
            case BLOCK -> {
                var box = preparation.box.orElse(null);
                var blocks = definition.space().blocks();
                if (box == null || unit.index() < 0 || unit.index() >= blocks.size())
                    yield unused(level, team, preparation, taken, Put.ALREADY);
                var wanted = blocks.get(unit.index());
                yield block(level, team, preparation, unit, definition, taken, ExperimentSitePlan.count(level, box, wanted) >= wanted.count());
            }
            case ITEM -> item(level, team, preparation, unit, definition, taken);
        };
    }

    /** Gives back stock a unit will not use and passes its outcome on. */
    private static Put unused(ServerLevel level, TeamDataHolder team, ExperimentPreparation preparation, ItemStack taken, Put put) {
        giveBack(team, level, preparation.pos, taken);
        return put;
    }

    /** A floor, wall, bench or space block: into air or what is replaced anyway, never onto someone. */
    private static Put block(ServerLevel level, TeamDataHolder team, ExperimentPreparation preparation, Unit unit,
                             ProjectRequirement definition, ItemStack taken, boolean done) {
        BlockPos pos = unit.pos();
        if (done) return unused(level, team, preparation, taken, Put.ALREADY);
        if (!ExperimentSitePlan.replaceable(level, pos)) return unused(level, team, preparation, taken, Put.BLOCKED);
        if (occupied(level, pos))
            return preparation.stalled >= STALL_TICKS ? unused(level, team, preparation, taken, Put.BLOCKED) : Put.WAIT;
        ItemStack stock = taken.isEmpty() ? take(team, preparation, unit, definition) : taken;
        if (stock.isEmpty()) return Put.SHORT;
        if (!(stock.getItem() instanceof BlockItem item)) return unused(level, team, preparation, stock, Put.SHORT);
        BlockState state = item.getBlock().defaultBlockState();
        if (!state.canSurvive(level, pos)) return unused(level, team, preparation, stock, Put.BLOCKED);
        level.setBlock(pos, state, Block.UPDATE_ALL);
        placed(level, pos, state);
        if (stock.getCount() > 1) giveBack(team, level, preparation.pos, stock.copyWithCount(stock.getCount() - 1));
        return Put.PLACED;
    }

    /** A door that opens by hand, both halves at once, as if hung by someone outside facing the table. */
    private static Put door(ServerLevel level, TeamDataHolder team, ExperimentPreparation preparation, Unit unit, ItemStack taken) {
        BlockPos lower = unit.pos(), upper = lower.above();
        if (!ExperimentSite.passable(level, lower) && !ExperimentSite.passable(level, upper))
            return unused(level, team, preparation, taken, Put.ALREADY);
        if (!ExperimentSitePlan.replaceable(level, lower) || !ExperimentSitePlan.replaceable(level, upper))
            return unused(level, team, preparation, taken, Put.BLOCKED);
        if (occupied(level, lower) || occupied(level, upper))
            return preparation.stalled >= STALL_TICKS ? unused(level, team, preparation, taken, Put.BLOCKED) : Put.WAIT;
        ItemStack stock = taken.isEmpty() ? ExperimentSiteSupply.take(team, ExperimentSitePlan::handDoor, 1) : taken;
        if (stock.isEmpty()) return Put.SHORT;
        if (!(stock.getItem() instanceof BlockItem item) || !(item.getBlock() instanceof DoorBlock door))
            return unused(level, team, preparation, stock, Put.SHORT);
        BlockState bottom = door.defaultBlockState().setValue(DoorBlock.FACING, unit.facing().getOpposite())
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        if (!bottom.canSurvive(level, lower)) return unused(level, team, preparation, stock, Put.BLOCKED);
        level.setBlock(lower, bottom, Block.UPDATE_CLIENTS);
        level.setBlock(upper, bottom.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
        level.updateNeighborsAt(lower, door);
        level.updateNeighborsAt(upper, door);
        placed(level, lower, bottom);
        if (stock.getCount() > 1) giveBack(team, level, preparation.pos, stock.copyWithCount(stock.getCount() - 1));
        return Put.PLACED;
    }

    /** One material's load onto the nearest empty bench, as much as is still short. */
    private static Put item(ServerLevel level, TeamDataHolder team, ExperimentPreparation preparation, Unit unit,
                            ProjectRequirement definition, ItemStack taken) {
        var box = preparation.box.orElse(null);
        if (box == null || unit.index() < 0 || unit.index() >= definition.materials().size())
            return unused(level, team, preparation, taken, Put.ALREADY);
        var material = definition.materials().get(unit.index());
        var found = ExperimentBenches.find(level, box);
        int supplied = 0;
        for (var use : ExperimentBenches.plan(definition, found).uses())
            if (use.role() == ExperimentBenches.Role.MATERIAL && use.material() == unit.index()) supplied += use.supply();
        int wanted = Math.min(unit.count(), material.count() - supplied);
        if (wanted <= 0) return unused(level, team, preparation, taken, Put.ALREADY);
        ExperimentBenchBlockEntity bench = null;
        for (var candidate : found)
            if (candidate.problem() == ExperimentBenches.Problem.NONE && candidate.stack().isEmpty()
                    && level.getBlockEntity(candidate.pos()) instanceof ExperimentBenchBlockEntity entity) {
                bench = entity;
                break;
            }
        if (bench == null && preparation.authorization != null) {
            for (var candidate : found) {
                var existing = candidate.stack();
                if (candidate.problem() == ExperimentBenches.Problem.NONE && material.matches(existing) && existing.getCount() < existing.getMaxStackSize()
                        && (taken.isEmpty() || ItemStack.isSameItemSameTags(existing, taken))
                        && level.getBlockEntity(candidate.pos()) instanceof ExperimentBenchBlockEntity entity) {
                    bench = entity;
                    wanted = Math.min(wanted, existing.getMaxStackSize() - existing.getCount());
                    break;
                }
            }
        }
        if (bench == null)
            return preparation.benchAhead() ? Put.LATER : unused(level, team, preparation, taken, new Put(Result.NO_BENCH, wanted));
        ItemStack stock;
        if (taken.isEmpty()) {
            var existing = bench.stack();
            stock = ExperimentSiteSupply.take(team, existing.isEmpty() ? accepts(unit, definition) : s -> ItemStack.isSameItemSameTags(s, existing), wanted);
        }
        else {
            stock = taken.copy();
            if (stock.getCount() > wanted) giveBack(team, level, preparation.pos, stock.split(stock.getCount() - wanted));
        }
        if (stock.isEmpty()) return new Put(Result.SHORT, wanted);
        if (!material.matches(stock) || !bench.supply(stock)) return unused(level, team, preparation, stock, new Put(Result.NO_BENCH, wanted));
        BlockPos at = bench.getBlockPos();
        level.playSound(null, at, FRContents.Sounds.EXPERIMENT_BENCH_PUT.get(), SoundSource.BLOCKS, 0.8F, 1.0F);
        level.sendParticles(ParticleTypes.CLOUD, at.getX() + 0.5, at.getY() + 1.15, at.getZ() + 0.5, 3, 0.2, 0.05, 0.2, 0.01);
        return new Put(Result.PLACED, Math.max(0, wanted - stock.getCount()));
    }

    private static boolean occupied(ServerLevel level, BlockPos pos) {
        return !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), entity -> entity.isAlive() && !entity.isSpectator()).isEmpty();
    }

    private static void placed(ServerLevel level, BlockPos pos, BlockState state) {
        SoundType sound = state.getSoundType(level, pos, null);
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
        level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0.01);
    }

    // ---- The end ------------------------------------------------------------------------------------------------------

    /** Transfer one surveyed, paid site to its existing staffed clock on the server thread. */
    private static boolean beginRig(ServerLevel level, TeamDataHolder team, ExperimentPreparation prep, ProjectRequirement definition) {
        if (!prep.surveyed || !prep.shortfalls.isEmpty() || !ExperimentStaffing.status(team, level, prep.pos, prep.crew, false).working()) return false;
        boolean loaded = prep.siteLoaded(level);
        if (loaded && (definition.apparatus().isEmpty() || !check(level, prep.pos, definition).isEmpty())) return false;
        var rig = ResearchRig.prepare(level, team, prep, definition);
        if (rig == null) return false;
        var run = new ExperimentRun(prep.dimension, prep.pos, prep.tableId, prep.run, prep.requirement, prep.authorization,
                prep.box, Optional.of(prep.crew), 0, rig.duration(), "", ExperimentTableBlockEntity.Status.RUNNING, "",
                ExperimentRun.Outcome.NONE, "", level.getGameTime());
        run.staffed = true;
        run.rig = Optional.of(rig);
        run.authorizedBenches = rig.benchHolds;
        if (!data(team).startPrepared(prep, run)) return false;
        ACTIVE.remove(prep.key());
        ExperimentRunClock.activate(team, run);
        tableAt(level, prep.pos).filter(table -> table.tableId().equals(prep.tableId)).ifPresent(table -> table.resume());
        return true;
    }

    private static void conclude(ServerLevel level, TeamDataHolder team, ExperimentPreparation preparation, ProjectRequirement definition) {
        if (preparation.authorization != null) {
            if ((definition.apparatus().isPresent() || !preparation.siteLoaded(level)) && beginRig(level, team, preparation, definition)) return;
            // The table locks the checked benches before the run clock takes ownership of this batch.
            if (preparation.siteLoaded(level)) {
                var table = table(level, preparation).orElse(null);
                if (table != null && definition.apparatus().isEmpty() && ExperimentStaffing.status(team, level, preparation.pos, preparation.crew, false).working()
                        && table.startBatch(preparation.authorization)) return;
                if (table != null) {
                    var plan = ExperimentSitePlan.plan(level, preparation.pos, definition, preparation.orientation);
                    if (!plan.units().isEmpty() || !preparation.surveyed && plan.manual().isEmpty()) {
                        var next = ExperimentPreparation.start(preparation.dimension, preparation.pos, preparation.tableId,
                                preparation.run, preparation.requirement, preparation.requester, definition, plan);
                        next.authorization = preparation.authorization;
                        next.surveyed = plan.manual().isEmpty();
                        next.orientation = preparation.orientation;
                        next.departedDevices.putAll(preparation.departedDevices);
                        data(team).putPreparation(next);
                        publish(team, next);
                        return;
                    }
                }
            }
            return;
        }
        data(team).removePreparation(preparation.key());
        ACTIVE.remove(preparation.key());
        List<Line> left = new ArrayList<>(preparation.shortfallLines(definition));
        boolean ready;
        if (preparation.siteLoaded(level)) {
            List<Line> failing = check(level, preparation.pos, definition);
            ready = failing.isEmpty();
            for (Line line : failing) if (!left.contains(line)) left.add(line);
        } else {
            for (Line line : preparation.manual.lines()) if (!left.contains(line)) left.add(line);
            ready = left.isEmpty();
        }
        if (ready) left.clear();
        deliver(level.getServer(), team, new Notice(preparation.requester, ready ? "ready" : "partial", preparation.title, preparation.pos, left));
        var table = tableAt(level, preparation.pos);
        if (table.isPresent()) {
            table.get().preparationEnded();
            level.playSound(null, preparation.pos, (ready ? FRContents.Sounds.EXPERIMENT_READY : FRContents.Sounds.EXPERIMENT_CHECK).get(),
                    SoundSource.BLOCKS, 0.8F, 1.0F);
        } else ExperimentTableIndex.remove(team.getId(), preparation.key());
        TeamResearchService.sync(team);
    }

    /**
     * 场地现在还有哪些不满足：场地、实验桌与空间占用，不含研究员一项。
     * What the site still fails now: the site, the benches and whether another experiment holds the space, without the
     * researchers.
     */
    static List<Line> check(ServerLevel level, BlockPos table, ProjectRequirement definition) {
        var scan = ExperimentSite.scan(level, table, definition.space(), Optional.empty());
        List<Line> lines = new ArrayList<>(scan.lines());
        scan.box().ifPresent(box -> {
            lines.addAll(ExperimentBenches.plan(definition, ExperimentBenches.find(level, box)).lines());
            var others = ExperimentTableIndex.occupying(level.dimension(), box, table);
            if (!others.isEmpty()) {
                BlockPos at = others.get(0).pos();
                lines.add(new Line("site.occupied", List.of(Arg.text(at.getX() + ", " + at.getY() + ", " + at.getZ())), false, Tier.BASE));
            }
        });
        return lines.stream().filter(line -> !line.ok() && line.tier() != Tier.CREW).toList();
    }

    /** Sends the tip to its player if they are online, otherwise keeps it for their next login. */
    static void deliver(@Nullable MinecraftServer server, TeamDataHolder team, Notice notice) {
        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(notice.player());
        if (player != null && ExperimentSiteTipPacket.send(player, notice)) return;
        data(team).addNotice(notice);
    }

    private static void greet(MinecraftServer server) {
        if (CTeamDataManager.INSTANCE == null) {
            LOGINS.clear();
            return;
        }
        int now = server.getTickCount();
        for (var entry : List.copyOf(LOGINS.entrySet())) {
            if (entry.getValue() > now) continue;
            LOGINS.remove(entry.getKey());
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) continue;
            CTeamDataManager.INSTANCE.forAllData(FRSpecialDataTypes.EXPERIMENTS, (data, holder) -> {
                for (Notice notice : data.takeNotices(player.getUUID()))
                    if (!ExperimentSiteTipPacket.send(player, notice)) data.addNotice(notice);
            });
        }
    }

    // ---- The index and the table --------------------------------------------------------------------------------------

    /** Puts the preparation in the index, and tells the team's journal when its state changed or a few more units are done. */
    static void publish(TeamDataHolder team, ExperimentPreparation preparation) {
        var before = ExperimentTableIndex.table(team.getId(), preparation.key()).orElse(null);
        var entry = preparation.entry();
        ExperimentTableIndex.update(team.getId(), entry);
        if (before != null && before.preparing() && before.status() == entry.status() && before.reason().equals(entry.reason())
                && before.run().equals(entry.run()) && before.requirement().equals(entry.requirement())
                && before.progress() / 5 == entry.progress() / 5) return;
        TeamResearchService.sync(team);
    }

    private static void mirror(ServerLevel level, ExperimentPreparation preparation, @Nullable ProjectRequirement definition) {
        table(level, preparation).ifPresent(table -> table.mirrorPreparation(preparation,
                definition == null ? List.of() : preparation.shortfallLines(definition)));
    }

    /** The loaded table at a place, whatever it is doing. */
    static Optional<ExperimentTableBlockEntity> tableAt(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof ExperimentTableBlockEntity table)) return Optional.empty();
        return Optional.of(table);
    }

    /** The preparation's table when it is loaded and still the one the preparation is for. */
    static Optional<ExperimentTableBlockEntity> table(ServerLevel level, ExperimentPreparation preparation) {
        return tableAt(level, preparation.pos).filter(table -> table.preparing(preparation));
    }

    /** Work time as minutes and seconds. */
    static String duration(int ticks) {
        int seconds = (Math.max(0, ticks) + 19) / 20;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    /** Snapshot only already installed devices, using the departing chunk before its block entities are saved. */
    @SubscribeEvent
    public static void chunkLeaving(net.minecraftforge.event.level.ChunkEvent.Unload event) {
        if (ACTIVE.isEmpty() || CTeamDataManager.INSTANCE == null || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk chunk)) return;
        var at = chunk.getPos();
        for (var entry : ACTIVE.entries()) {
            var key = entry.getKey();
            if (key.dimension() != level.dimension()) continue;
            var team = CTeamDataManager.INSTANCE.get(entry.getValue());
            var prep = team == null ? null : data(team).preparation(key).orElse(null);
            if (prep == null || prep.authorization == null || prep.box.isEmpty()) continue;
            var box = prep.box.get();
            if (at.x < box.minX() >> 4 || at.x > box.maxX() >> 4 || at.z < box.minZ() >> 4 || at.z > box.maxZ() >> 4) continue;
            var requirement = KnowledgeService.forTeam(team, level.getGameTime()).experimentRequirement(prep.run,prep.requirement);
            requirement.filter(definition -> definition.apparatus().isPresent()).ifPresent(definition -> {
                if (ResearchRig.survey(chunk, team, prep, definition)) data(team).changed();
            });
        }
    }

    /** Every team's preparations come back with the saved team data, before any table ticks. */
    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        ACTIVE.clear();
        LOGINS.clear();
        if (CTeamDataManager.INSTANCE == null) return;
        CTeamDataManager.INSTANCE.forAllData(FRSpecialDataTypes.EXPERIMENTS, (data, holder) -> {
            for (ExperimentPreparation preparation : data.preparations()) {
                ACTIVE.put(preparation.key(), holder.getId());
                ExperimentTableIndex.restore(holder.getId(), preparation.entry());
            }
        });
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        ACTIVE.clear();
        LOGINS.clear();
    }

    /** Tips kept for a player who was away go out shortly after they log in. */
    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getServer() != null)
            LOGINS.put(player.getUUID(), player.getServer().getTickCount() + LOGIN_DELAY);
    }
}
