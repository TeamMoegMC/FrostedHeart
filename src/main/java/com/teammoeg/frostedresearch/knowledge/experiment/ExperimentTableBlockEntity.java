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
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.ItemStackHandler;

import java.util.*;

/**
 * 实验台：为队伍某次研究的一项实验需求投入材料并持续运行。条件不满足时暂停，不清进度、不退材料；
 * 运行不需要玩家在场，只需要区块保持加载。
 * An experiment table runs one experiment requirement of a team's research. A failing condition pauses it without
 * losing progress or returning materials; it needs no player nearby, only a loaded chunk.
 */
public class ExperimentTableBlockEntity extends CBlockEntity implements CTickableBlockEntity, MenuProvider {
    public static final int MATERIAL_SLOTS = ProjectRequirement.MAX_MATERIALS;
    /** Ticks between condition checks while running; progress advances by the same step. */
    public static final int CHECK_INTERVAL = 20;
    /** Room scans happen on every fifth check; temperature is read on every check. */
    public static final int SCAN_EVERY = 5;

    public enum Status {IDLE, RUNNING, PAUSED}

    private final ItemStackHandler inventory = new ItemStackHandler(MATERIAL_SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    public static final int OUTPUT_SLOTS = MATERIAL_SLOTS + 1;
    private final ItemStackHandler outputs = new ItemStackHandler(OUTPUT_SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    // Only the additional items for each reserved output slot, independent of earlier items players may take.
    private ItemStackHandler pending = new ItemStackHandler(OUTPUT_SLOTS);

    public ItemStackHandler getOutputs() {
        return outputs;
    }

    private UUID run;
    private String requirement = "";
    private Status status = Status.IDLE;
    private int progress, duration, checks, completed;
    private ExperimentReport report = ExperimentReport.EMPTY;
    private List<ExperimentReport.Line> spaceLines = List.of();
    /** Last notable outcome for the screen, such as a finished run; a suffix of gui.frostedresearch.experiment.message. */
    private String message = "";

    public ExperimentTableBlockEntity(BlockPos pos, BlockState state) {
        super(FRContents.BlockEntityTypes.EXPERIMENT_TABLE.get(), pos, state);
    }

    public ItemStackHandler getInventory() {
        return inventory;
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

    public int progress() {
        return progress;
    }

    public int duration() {
        return duration;
    }

    public ExperimentReport report() {
        return report;
    }

    public String message() {
        return message;
    }

    /**
     * Experiments this table has finished, for display only.
     */
    public int completed() {
        return completed;
    }

    private Optional<KnowledgeService> service() {
        UUID owner = IOwnerTile.getOwner(this);
        TeamDataHolder team = owner == null || level == null || CTeamDataManager.INSTANCE == null ? null : CTeamDataManager.INSTANCE.get(owner);
        return team == null ? Optional.empty() : Optional.of(KnowledgeService.forTeam(team, level.getGameTime()));
    }

    private Optional<ProjectRequirement> target(KnowledgeService service) {
        return run == null ? Optional.empty() : service.experimentRequirement(run, requirement);
    }

    /**
     * Points the table at one experiment requirement and checks it. A running experiment is abandoned.
     */
    public boolean select(ServerPlayer player, UUID run, String requirement) {
        var definition = KnowledgeService.forPlayer(player).experimentRequirement(run, requirement);
        if (definition.isEmpty()) {
            message = "unavailable";
            return false;
        }
        pending = new ItemStackHandler(OUTPUT_SLOTS);
        this.run = run;
        this.requirement = requirement;
        status = Status.IDLE;
        progress = 0;
        duration = definition.get().duration();
        message = "";
        refresh(definition.get(), true);
        return true;
    }

    public void check(ServerPlayer player) {
        if(KnowledgeService.forPlayer(player).standby(run)){message="standby";return;}
        var definition = target(KnowledgeService.forPlayer(player));
        if (definition.isEmpty()) {
            clearTarget("unavailable");
            return;
        }
        message = "";
        refresh(definition.get(), true);
    }

    /** Opens an eligible single-experiment project from the laboratory and reuses a teammate's open run. */
    public boolean selectAssembly(ServerPlayer player, ResourceLocation project, String task) {
        var definition = KnowledgeDefinitions.current().projects().get(project);
        if (definition == null || !definition.labAssembly() || definition.requirement(task).isEmpty()) return false;
        var service = KnowledgeService.forPlayer(player);
        return service.openRun(project).map(history -> history.id()).or(() -> service.startResearch(project))
                .filter(id -> select(player, id, task)).isPresent();
    }

    /**
     * Starts when every condition and material is present, consuming the materials.
     */
    public boolean start(ServerPlayer player) {
        if(KnowledgeService.forPlayer(player).standby(run)){message="standby";return false;}
        var definition = target(KnowledgeService.forPlayer(player));
        if (definition.isEmpty()) {
            clearTarget("unavailable");
            return false;
        }
        if (status != Status.IDLE) return false;
        var allocation = refresh(definition.get(), true);
        if (!report.ok()) {
            message = "not_ready";
            return false;
        }
        var reserved = reserveOutputs(definition.get(), allocation);
        if (reserved == null) {
            message = "output_full";
            return false;
        }
        pending = reserved;
        allocation.consume(inventory);
        status = Status.RUNNING;
        progress = 0;
        duration = definition.get().duration();
        checks = 0;
        message = "started";
        refresh(definition.get(), false);
        return true;
    }

    /**
     * Stops a running experiment. Its materials are already spent and are not returned.
     */
    public void stop() {
        if (status == Status.IDLE) return;
        status = Status.IDLE;
        progress = 0;
        pending = new ItemStackHandler(OUTPUT_SLOTS);
        message = "stopped";
    }

    private void clearTarget(String reason) {
        pending = new ItemStackHandler(OUTPUT_SLOTS);
        run = null;
        requirement = "";
        status = Status.IDLE;
        progress = 0;
        duration = 0;
        report = ExperimentReport.EMPTY;
        spaceLines = List.of();
        message = reason;
    }

    /**
     * Rebuilds the report. Before a run starts it lists the materials the slots can supply; while running the
     * materials are already in the experiment. The room is scanned only when {@code scan} asks for it.
     */
    private ExperimentConditions.Materials refresh(ProjectRequirement definition, boolean scan) {
        if (scan || spaceLines.isEmpty() && definition.space().enclosed())
            spaceLines = ExperimentConditions.space(level, worldPosition, definition.space());
        List<ExperimentReport.Line> lines = new ArrayList<>(spaceLines);
        ExperimentConditions.temperature(level, worldPosition, definition.space()).ifPresent(lines::add);
        ExperimentConditions.Materials allocation = null;
        if (status == Status.IDLE) {
            allocation = ExperimentConditions.allocate(inventory, definition.materials());
            lines.addAll(allocation.checks());
            definition.result().ifPresent(result -> lines.add(new ExperimentReport.Line("result",
                    List.of(ExperimentReport.Arg.key(result.stack().getDescriptionId()), ExperimentReport.Arg.text(result.count())), true)));
        }
        report = new ExperimentReport(lines);
        return allocation;
    }

    private ItemStackHandler reserveOutputs(ProjectRequirement definition, ExperimentConditions.Materials allocation) {
        ItemStackHandler simulated = new ItemStackHandler(OUTPUT_SLOTS);
        for (int slot = 0; slot < OUTPUT_SLOTS; slot++)
            simulated.setStackInSlot(slot, outputs.getStackInSlot(slot).copy());
        List<ItemStack> products = new ArrayList<>(allocation.returns());
        definition.result().ifPresent(result -> products.add(result.stack()));
        for (ItemStack product : products)
            if (!ItemHandlerHelper.insertItemStacked(simulated, product, false).isEmpty()) return null;

        ItemStackHandler reserved = new ItemStackHandler(OUTPUT_SLOTS);
        for (int slot = 0; slot < OUTPUT_SLOTS; slot++) {
            ItemStack after = simulated.getStackInSlot(slot);
            int added = after.getCount() - outputs.getStackInSlot(slot).getCount();
            if (added > 0) reserved.setStackInSlot(slot, after.copyWithCount(added));
        }
        return reserved;
    }

    @Override
    public void tick() {
        if (level == null || level.isClientSide || run == null || level.getGameTime() % CHECK_INTERVAL != 0) return;
        var service = service();
        // Without the owner team's data there is nothing to judge against; keep the run and look again next check.
        if (service.isEmpty()) return;
        if(service.get().standby(run)) {
            if(status!=Status.IDLE && (status!=Status.PAUSED || !message.equals("standby"))) {
                status=Status.PAUSED;message="standby";setChanged();syncData();
            }
            return;
        }
        if(message.equals("standby"))message="";
        var definition = target(service.get());
        var history = service.get().state().research().get(run);
        var project = history == null ? null : KnowledgeDefinitions.current().projects().get(history.project());
        // Two tables may already have paid for the same assembly when the first one finishes.
        boolean alreadyAssembled = definition.isEmpty() && status != Status.IDLE && history != null
                && history.completed() && project != null && project.labAssembly();
        if (alreadyAssembled) definition = project.requirement(requirement);
        if (definition.isEmpty()) {
            // The previous mixer trial reserved the participant's whisk for return when they started it.
            if (status != Status.IDLE && project != null && project.labAssembly()
                    && history.project().toString().equals("the_winter_rescue:material_mixing") && requirement.equals("test_material_mixing"))
                deliverPending();
            clearTarget("unavailable");
            setChanged();
            syncData();
            return;
        }
        if (status == Status.IDLE) {
            // Materials and temperature follow the slots and the weather; the room is rescanned only on request.
            // Reading the slots here also covers changes the item handler is not told about, such as merged stacks.
            ExperimentReport before = report;
            refresh(definition.get(), false);
            if (!report.equals(before)) syncData();
            return;
        }
        refresh(definition.get(), ++checks % SCAN_EVERY == 0);
        // A failing condition only pauses; progress and spent materials stay with the experiment.
        status = report.ok() ? Status.RUNNING : Status.PAUSED;
        if (status == Status.RUNNING) progress += CHECK_INTERVAL;
        if (progress >= duration) {
            boolean counted = alreadyAssembled || service.get().recordExperiment(run, requirement).succeeded();
            if (counted) {
                deliverPending();
                completed++;
            }
            pending = new ItemStackHandler(OUTPUT_SLOTS);
            status = Status.IDLE;
            progress = 0;
            message = counted ? "completed" : "unavailable";
            // The next experiment for the same requirement starts from a fresh check; a satisfied one clears the target.
            if (service.get().experimentRequirement(run, requirement).isEmpty()) clearTarget(message);
            else refresh(definition.get(), true);
        }
        setChanged();
        syncData();
    }

    private void deliverPending() {
        for (int slot = 0; slot < OUTPUT_SLOTS; slot++)
            outputs.insertItem(slot, pending.getStackInSlot(slot), false);
    }

    @Override
    public void readCustomNBT(CompoundTag nbt, boolean descPacket) {
        if (!descPacket) {
            loadSlots(inventory, nbt.getCompound("inventory"), MATERIAL_SLOTS);
            loadSlots(outputs, nbt.getCompound("outputs"), OUTPUT_SLOTS);
            loadSlots(pending, nbt.getCompound("pending"), OUTPUT_SLOTS);
        }
        run = nbt.hasUUID("run") ? nbt.getUUID("run") : null;
        requirement = nbt.getString("requirement");
        try {
            status = Status.valueOf(nbt.getString("status"));
        } catch (IllegalArgumentException unknown) {
            status = Status.IDLE;
        }
        progress = nbt.getInt("progress");
        duration = nbt.getInt("duration");
        completed = nbt.getInt("completed");
        message = nbt.getString("message");
        report = ExperimentReport.read(nbt.getCompound("report"));
        spaceLines = List.of();
    }

    /** Forge restores the serialized handler size; expand older tables without moving any stacks. */
    private static void loadSlots(ItemStackHandler handler, CompoundTag saved, int size) {
        var tag = saved.copy();
        tag.putInt("Size", size);
        handler.deserializeNBT(tag);
    }

    @Override
    public void writeCustomNBT(CompoundTag nbt, boolean descPacket) {
        if (!descPacket) {
            nbt.put("inventory", inventory.serializeNBT());
            nbt.put("outputs", outputs.serializeNBT());
            nbt.put("pending", pending.serializeNBT());
        }
        if (run != null) nbt.putUUID("run", run);
        nbt.putString("requirement", requirement);
        nbt.putString("status", status.name());
        nbt.putInt("progress", progress);
        nbt.putInt("duration", duration);
        nbt.putInt("completed", completed);
        nbt.putString("message", message);
        nbt.put("report", report.write());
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
