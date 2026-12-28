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
package com.teammoeg.frostedresearch.knowledge.network;

import java.util.List;
import java.util.function.Supplier;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.gui.drawdesk.DrawDeskContainer;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.KnowledgeDiscussion;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService.OperationResult;
import com.teammoeg.frostedresearch.knowledge.experiment.BlastTrialBlock;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.item.ResearchNotes;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/**
 * Drawing desk commands resolve selected identities against current server state.
 */
public final class KnowledgeWorkbenchActionPacket implements CMessage {
    public enum Action {
        REFRESH, LEARN, DELETE, PREVIEW_LINK, LINK, CANCEL_LINK, RETRIEVE, TAKE_APART, EXPORT, DREAM_TOPIC, DISCUSS, PONDER,
        START_RESEARCH, SUBMIT_EVIDENCE, CALCULATE, STOP_CALCULATION, COMPLETE_RESEARCH, ABANDON_RESEARCH, SUBMIT_SAMPLE, ADVANCE_STAGE, START_AIRFLOW, ROTATE_AIRFLOW, RESET_AIRFLOW, DIG_AIRFLOW,
        START_FOLDLINE, EDIT_FOLDLINE, STAMP_FOLDLINE, REROLL_FOLDLINE,
        START_NESTING, EDIT_NESTING, STAMP_NESTING, REROLL_NESTING,
        OPEN_DRAFT, EDIT_DRAFT, CHECK_DRAFT, TIMER_DRAFT,
        CREATIVE_START_RESEARCH, CREATIVE_COMPLETE_RESEARCH, AUTO_START, AUTO_CANCEL, AUTO_FINISH, SKIP_EXPERIMENT, CYLINDER,
        AUTO_TOWN_STATUS, AUTO_TOWN_START, AUTO_TOWN_CANCEL
    }

    public static final int REQUIREMENT_LIMIT = 64;

    private final BlockPos pos;
    private final java.util.UUID requestId;
    private final Action action;
    private final List<KnowledgeKey> keys;
    private final List<ResourceLocation> inspirations;
    /**
     * Rule ID for LINK, partner name for DISCUSS, project ID for START_RESEARCH, run UUID for other research actions.
     */
    private final String rule;
    private final String title;
    private final String remarks;
    private final String requirement;

    public KnowledgeWorkbenchActionPacket(BlockPos pos, Action action, List<KnowledgeKey> keys,
                                          String rule, String title, String remarks) {
        this(pos, action, keys, rule, title, remarks, "");
    }

    public KnowledgeWorkbenchActionPacket(BlockPos pos, Action action, List<KnowledgeKey> keys,
                                          String rule, String title, String remarks, String requirement) {
        this(pos, action, keys, rule, title, remarks, requirement, List.of());
    }

    public KnowledgeWorkbenchActionPacket(BlockPos pos, Action action, List<KnowledgeKey> keys,
            String rule, String title, String remarks, String requirement, List<ResourceLocation> inspirations) {
        this.inspirations = List.copyOf(inspirations);
        this.pos = pos;
        this.requestId = java.util.UUID.randomUUID();
        this.action = action;
        this.keys = List.copyOf(keys);
        this.rule = rule;
        this.title = title;
        this.remarks = remarks;
        this.requirement = requirement;
    }

    public KnowledgeWorkbenchActionPacket(FriendlyByteBuf buffer) {
        inspirations = buffer.readList(FriendlyByteBuf::readResourceLocation);
        pos = buffer.readBlockPos();
        requestId = buffer.readUUID();
        action = buffer.readEnum(Action.class);
        keys = buffer.readList(buf -> new KnowledgeKey(buf.readEnum(KnowledgeKey.Kind.class), buf.readUtf()));
        rule = buffer.readUtf();
        title = buffer.readUtf(ResearchNotes.TITLE_LIMIT);
        remarks = buffer.readUtf(action == Action.EDIT_DRAFT ? 32767 : ResearchNotes.REMARKS_LIMIT);
        requirement = buffer.readUtf(REQUIREMENT_LIMIT);
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeCollection(inspirations, FriendlyByteBuf::writeResourceLocation);
        buffer.writeBlockPos(pos);
        buffer.writeUUID(requestId);
        buffer.writeEnum(action);
        buffer.writeCollection(keys, (buf, key) -> {
            buf.writeEnum(key.kind());
            buf.writeUtf(key.id());
        });
        buffer.writeUtf(rule);
        buffer.writeUtf(title, ResearchNotes.TITLE_LIMIT);
        buffer.writeUtf(remarks, action == Action.EDIT_DRAFT ? 32767 : ResearchNotes.REMARKS_LIMIT);
        buffer.writeUtf(requirement, REQUIREMENT_LIMIT);
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> {
            ServerPlayer player = context.get().getSender();
            if (player == null) return;
            CompoundTag response = new CompoundTag();
            response.putUUID("request", requestId);
            response.putString("action", action.name());
            DrawingDeskTileEntity desk = desk(player);
            if (desk == null) {
                response.putString("message", "desk.unavailable");
                FRNetwork.INSTANCE.sendPlayer(player, new KnowledgeWorkbenchReplyPacket(response));
                return;
            }
            KnowledgeService service = KnowledgeService.forPlayer(player);
            ListTag results = new ListTag();
            switch (action) {
                case REFRESH -> {
                    service.ensureGuidance();
                    TeamResearchService.send(player, CTeamDataManager.get(player));
                    com.teammoeg.frostedresearch.knowledge.KnowledgeLinkSessions.send(player,
                        com.teammoeg.frostedresearch.knowledge.KnowledgeLinkSessions.check(player.getUUID(), service));
                }
                case LEARN ->
                        service.learnInbox(keys.stream().distinct().toList()).forEach(result -> addResult(results, result, service));
                case DELETE ->
                        service.deleteInbox(keys.stream().distinct().toList()).forEach(result -> addResult(results, result, service));
                case PREVIEW_LINK -> {
                    ListTag candidates = new ListTag();
                    for (var match : com.teammoeg.frostedresearch.knowledge.InspirationLinks.preview(service, keys, inspirations)) {
                        CompoundTag candidate = new CompoundTag();
                        candidate.putString("rule", match.id().toString());
                        candidate.putString("output", match.rule().output().toString());
                        candidate.putBoolean("inspiration", match.rule().inspirationOutput());
                        candidate.putString("title", com.teammoeg.frostedresearch.knowledge.InspirationLinks.title(match.rule()));
                        candidate.putString("body", com.teammoeg.frostedresearch.knowledge.InspirationLinks.body(match.rule()));
                        candidate.putInt("missing", com.teammoeg.frostedresearch.knowledge.KnowledgeLinkSessions.missingOptional(service, match.rule()));
                        candidate.putInt("numbers", com.teammoeg.frostedresearch.knowledge.KnowledgeLinkSessions.numbers(service, match.rule()));
                        candidates.add(candidate);
                    }
                    response.put("candidates", candidates);
                }
                case LINK -> {
                    ResourceLocation chosen = ResourceLocation.tryParse(rule);
                    if (chosen != null) {
                        var status = com.teammoeg.frostedresearch.knowledge.KnowledgeLinkSessions.start(player.getUUID(), player.containerMenu.containerId,
                            desk.getBlockPos(), service, chosen, keys, inspirations);
                        addResult(results, new OperationResult(status, null), service);
                        com.teammoeg.frostedresearch.knowledge.KnowledgeLinkSessions.send(player,
                            com.teammoeg.frostedresearch.knowledge.KnowledgeLinkSessions.check(player.getUUID(), service));
                    }
                }
                case CANCEL_LINK -> {
                    boolean cancelled = com.teammoeg.frostedresearch.knowledge.KnowledgeLinkSessions.cancel(player.getUUID());
                    response.putString("link_state", cancelled ? "cancelled" : "idle");
                }
                case RETRIEVE -> retrieve(player, desk, service, results, response);
                case TAKE_APART -> desk.takeApart(player).ifPresentOrElse(hint -> {
                    response.putString("message", hint.succeeded() ? "take_apart.hint" : "take_apart.done");
                    if (hint.succeeded()) response.putString("hint", Component.Serializer.toJson(hint.hintMessage()));
                }, () -> response.putString("message", "retrieve.empty"));
                case EXPORT -> export(desk, service, results, response);
                case DREAM_TOPIC -> {
                    if (keys.size() == 1)
                        addResult(results, service.setDreamTopic(player.getUUID(), keys.get(0)), service);
                }
                case DISCUSS -> {
                    ServerPlayer partner = player.getServer().getPlayerList().getPlayerByName(rule);
                    KnowledgeKey topic = keys.size() == 1 ? keys.get(0) : null;
                    boolean invited = partner != null && KnowledgeDiscussion.invite(player, partner, topic);
                    response.putString("message", invited ? "discussion.invited" : "discussion.unavailable");
                }
                case PONDER -> {
                    KnowledgeKey topic = keys.size() == 1 ? keys.get(0) : null;
                    long day = com.teammoeg.frostedresearch.knowledge.KnowledgeRuntime.day(player);
                    var res = service.ponderDetailed(player, topic, day);
                    addResult(results, new OperationResult(res.status(), res.idea()), service);
                    if (res.succeeded()) {
                        response.putString("message", res.outcome() == com.teammoeg.frostedresearch.knowledge.KnowledgeGuidance.Outcome.HINT_DEEPENED
                                ? "ponder.deepened" : "ponder.hint");
                        if (res.source() != null) response.putString("hint_source", res.source().toString());
                    } else if (res.status() == KnowledgeService.Status.INSUFFICIENT_ENERGY) {
                        response.putString("message", "ponder.low_energy");
                    } else if (res.status() == KnowledgeService.Status.DAILY_LIMIT) {
                        response.putString("message", "ponder.daily_limit");
                    } else {
                        response.putString("message", "ponder.none");
                    }
                }
                case START_AIRFLOW, ROTATE_AIRFLOW, RESET_AIRFLOW, DIG_AIRFLOW -> {
                    boolean accepted;
                    if(action==Action.START_AIRFLOW) accepted=desk.startAirflow(player,run(),requirement);
                    else {
                        var strokes=new java.util.ArrayList<com.teammoeg.frostedresearch.knowledge.game.AirflowGame.Stroke>();
                        if(action==Action.DIG_AIRFLOW) for(String segment:remarks.split(";",33)) {
                            String[] ends=segment.split(":",2);
                            if(ends.length==2) try { strokes.add(new com.teammoeg.frostedresearch.knowledge.game.AirflowGame.Stroke(Integer.parseInt(ends[0]),Integer.parseInt(ends[1]))); }
                            catch(NumberFormatException ignored) {}
                            if(strokes.size()==32) break;
                        }
                        accepted=action!=Action.ROTATE_AIRFLOW && desk.editAirflow(player,run(),requirement,strokes,action==Action.RESET_AIRFLOW);
                    }
                    response.put("airflow",desk.airflowView());
                    response.putString("message",accepted ? "research.airflow_updated" : "research.unchanged");
                }
                case START_FOLDLINE, EDIT_FOLDLINE, STAMP_FOLDLINE, REROLL_FOLDLINE -> {
                    var view = desk.foldlineAction(player, run(), requirement, action, title, remarks);
                    response.put("foldline", view);
                }
                case CYLINDER -> response.put("cylinder", desk.cylinderAction(player, run(), requirement, title, remarks));
                case START_NESTING, EDIT_NESTING, STAMP_NESTING, REROLL_NESTING ->
                        response.put("nesting", desk.nestingAction(player, run(), requirement, action, title, remarks));
                case AUTO_START, AUTO_CANCEL, AUTO_FINISH ->
                    ((DrawDeskContainer) player.containerMenu).autoComplete(player, service, run(), requirement, action, response);
                case AUTO_TOWN_STATUS, AUTO_TOWN_START, AUTO_TOWN_CANCEL ->
                    ((DrawDeskContainer) player.containerMenu).townWork(player, service, run(), requirement, action, title, response);
                case OPEN_DRAFT, EDIT_DRAFT, CHECK_DRAFT ->
                    response.put("draft", desk.draftAction(service, run(), requirement, action, title, remarks));
                case ADVANCE_STAGE -> {
                    var result=service.advanceStage(run(),requirement);addResult(results,result,service);
                    response.putString("message",result.succeeded() ? "research.stage_advanced" : "research.unmet");
                }
                case CREATIVE_START_RESEARCH, CREATIVE_COMPLETE_RESEARCH -> {
                    ResourceLocation project = ResourceLocation.tryParse(rule);
                    if (project != null && player.isCreative()) {
                        if (action == Action.CREATIVE_START_RESEARCH) service.creativeResearchRun(project);
                        else service.completeCreativeResearch(project).forEach(result -> addResult(results, result, service));
                    }
                }
                case START_RESEARCH -> startResearch(service, results, response);
                // Cheat mode only: the timed experiments of this task finish at once.
                case SKIP_EXPERIMENT -> {
                    int skipped = player.hasPermissions(2) ? com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock.skip(
                            player.server, CTeamDataManager.get(player), run(), requirement) : 0;
                    response.putString("message", skipped > 0 ? "research.experiment.skipped" : "research.unchanged");
                }
                case SUBMIT_SAMPLE -> {
                    var result = service.submitSample(run(), requirement, desk.getInventory().getStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT), player.getInventory().items);
                    if (result.succeeded()) {
                        desk.setChanged(); desk.syncData();
                        player.getInventory().setChanged(); player.containerMenu.broadcastChanges();
                    }
                    addResult(results, result, service);
                    response.putString("message", result.succeeded() ? "research.sample_submitted" : result.status() == KnowledgeService.Status.ALREADY_OWNED ? "research.sample_done" : "research.sample_missing");
                }
                case SUBMIT_EVIDENCE -> {
                    OperationResult result = service.submitEvidence(run(), requirement);
                    addResult(results, result, service);
                    response.putString("message", result.succeeded() ? "research.evidence_submitted"
                            : result.status() == KnowledgeService.Status.NO_MATCH ? "research.evidence_missing" : "research.unchanged");
                }
                case CALCULATE -> calculate(player, desk, service, results, response);
                case STOP_CALCULATION -> {
                    if (desk.isTownCalculating()) {
                        response.putString("message", "research.desk_reserved");
                        break;
                    }
                    if (desk.isCalculating(run(), requirement)) {
                        desk.stopCalculation();
                        desk.setChanged();
                        desk.syncData();
                    }
                    response.putString("message", "research.calculation_stopped");
                }
                case COMPLETE_RESEARCH -> {
                    var outcomes = service.finishResearch(run());
                    outcomes.forEach(result -> addResult(results, result, service));
                    boolean unmet = outcomes.stream().anyMatch(r -> r.status() == KnowledgeService.Status.REQUIREMENTS_UNMET);
                    response.putString("message", unmet ? "research.unmet" : outcomes.isEmpty()
                            || outcomes.get(0).status() == KnowledgeService.Status.NOT_FOUND ? "research.unchanged" : "research.completed");
                }
                case ABANDON_RESEARCH -> {
                    OperationResult result = service.abandonResearch(run());
                    addResult(results, result, service);
                    if (result.succeeded() && java.util.Objects.equals(run(), desk.calculationRun())) {
                        desk.stopCalculation();
                        desk.setChanged();
                        desk.syncData();
                    }
                    response.putString("message", result.succeeded() ? "research.abandoned" : "research.unchanged");
                }
            }
            response.put("results", results);
            // The client applies a reply to the view it already has, e.g. RETRIEVE focuses retrieved_key.
            TeamResearchService.flush(CTeamDataManager.get(player));
            FRNetwork.INSTANCE.sendPlayer(player, new KnowledgeWorkbenchReplyPacket(response));
        });
        context.get().setPacketHandled(true);
    }

    public java.util.UUID requestId() {
        return requestId;
    }

    private java.util.UUID run() {
        try {
            return java.util.UUID.fromString(rule);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    /**
     * Starts from the chosen origin idea, or from the first active idea that declares the project.
     */
    private void startResearch(KnowledgeService service, ListTag results, CompoundTag response) {
        ResourceLocation project = ResourceLocation.tryParse(rule);
        if (project == null) {
            response.putString("message", "research.unchanged");
            return;
        }
        var definition = com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.current().projects().get(project);
        KnowledgeService.Status status = service.researchStartStatus(project);
        if (definition != null && definition.stages().isEmpty() && definition.requirements().isEmpty()) status = KnowledgeService.Status.REQUIREMENTS_UNMET;
        if (status == KnowledgeService.Status.LEARNABLE && service.startResearch(project).isPresent())
            status = KnowledgeService.Status.SUCCESS;
        addResult(results, new OperationResult(status, null), service);
        response.putString("message", "research.start." + status.name().toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * Points the desk's card game at this requirement and starts a game when paper and pen allow it.
     */
    private void calculate(ServerPlayer player, DrawingDeskTileEntity desk, KnowledgeService service, ListTag results, CompoundTag response) {
        java.util.UUID run = run();
        if (desk.isTownCalculating()) {
            response.putString("message", "research.desk_reserved");
            return;
        }
        var level = service.calculationLevel(run, requirement);
        if (level.isEmpty()) {
            addResult(results, new OperationResult(KnowledgeService.Status.NOT_FOUND, null), service);
            response.putString("message", "research.unchanged");
            return;
        }
        desk.setCalculation(run, requirement, level.getAsInt());
        boolean started = desk.initGame(player);
        desk.setChanged();
        desk.syncData();
        response.putBoolean("calculate", true);
        response.putString("message", started ? "research.calculation_started" : "research.calculation_prepare");
    }

    private static void retrieve(ServerPlayer player, DrawingDeskTileEntity desk, KnowledgeService service,
                                 ListTag results, CompoundTag response) {
        ItemStack input = desk.getInventory().getStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT);
        if (input.isEmpty()) {
            response.putString("message", "retrieve.empty");
            return;
        }
        OperationResult result;
        if (ResearchNotes.isNote(input)) {
            // Notes contribute their recorded contents; the carrier itself is never observed.
            var content = ResearchNotes.read(input);
            if (content.isEmpty()) {
                response.putString("message", "note.not_observable");
                return;
            }
            AcquisitionSource receipt = AcquisitionSource.of("research_note", player);
            result = service.receive(content.get().element(), receipt,
                    content.get().originalSource().orElseGet(() -> new AcquisitionSource("unknown", java.util.Optional.empty(), -1)));
        } else {
            if (input.is(FRContents.Blocks.CRACKED_BLAST_TRIAL.get().asItem()))
                BlastTrialBlock.discoverBrick(player);
            result = service.receive(ItemRetrieval.observe(player, input, Vec3.atLowerCornerOf(desk.getBlockPos())),
                    AcquisitionSource.of("item_retrieval", player));
        }
        addResult(results, result, service);
        if (result.key() != null && service.entry(result.key()) != null) {
            response.put("retrieved_key", com.teammoeg.frostedresearch.knowledge.state.KnowledgeState.encode(KnowledgeKey.CODEC, result.key()));
        }
        response.putString("message", result.succeeded() ? "retrieve.received"
                : result.status() == KnowledgeService.Status.ALREADY_RECEIVED || result.status() == KnowledgeService.Status.ALREADY_OWNED
                ? "retrieve.already_recorded" : "retrieve.unavailable");
    }

    private void export(DrawingDeskTileEntity desk, KnowledgeService service, ListTag results, CompoundTag response) {
        if (keys.size() != 1) {
            response.putString("message", "note.select_one");
            return;
        }
        KnowledgeKey key = keys.get(0);
        OperationResult allowed = service.canExport(key);
        if (!allowed.succeeded()) {
            addResult(results, allowed, service);
            return;
        }
        ItemStack paper = desk.getInventory().getStackInSlot(DrawingDeskTileEntity.PAPER_SLOT);
        ItemStack output = desk.getInventory().getStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT);
        if (!ResearchNotes.isBlank(paper) || paper.isEmpty()) {
            response.putString("message", "note.blank_required");
            return;
        }
        if (!output.isEmpty()) {
            response.putString("message", "note.output_full");
            return;
        }
        ItemStack written = ResearchNotes.create(service.entry(key), title, remarks);
        if (written.isEmpty()) {
            response.putString("message", "note.not_exportable");
            return;
        }
        paper.shrink(1);
        desk.getInventory().setStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT, written);
        desk.setChanged();
        desk.syncData();
        response.putBoolean("exported", true);
        response.putString("message", "note.exported");
    }

    private static void addResult(ListTag results, OperationResult result, KnowledgeService service) {
        CompoundTag tag = new CompoundTag();
        tag.putString("status", result.status().name());
        if (result.key() != null) tag.putString("label", service.describe(result.key()).title());
        results.add(tag);
    }

    private DrawingDeskTileEntity desk(ServerPlayer player) {
        if (!(player.containerMenu instanceof DrawDeskContainer menu)) return null;
        DrawingDeskTileEntity desk = menu.getBlock();
        if (desk == null || desk.isRemoved() || !pos.equals(desk.getBlockPos())
                || desk.getLevel() != player.serverLevel() || player.serverLevel().getBlockEntity(pos) != desk
                || player.distanceToSqr(Vec3.atCenterOf(pos)) > 64) return null;
        var team = CTeamDataManager.get(player);
        return team != null && team.getId().equals(IOwnerTile.getOwner(desk)) ? desk : null;
    }
}
