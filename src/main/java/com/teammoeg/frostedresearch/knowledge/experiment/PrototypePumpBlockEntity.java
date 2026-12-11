package com.teammoeg.frostedresearch.knowledge.experiment;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import com.teammoeg.frostedresearch.knowledge.state.ResearchHistory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.UUID;

/** Measures water accepted by the receiver across actual powered ticks. */
public final class PrototypePumpBlockEntity extends KineticBlockEntity {
    public static final int RATE_MB = 10;
    private ResearchSampleBinding trial;
    private ResearchSampleBinding receiverProof;
    private UUID batch;
    private Direction trialFacing;
    private int bufferMb;
    private UUID staffedSession, staffedTeam;
    private BlockPos staffedTable;
    boolean availableForWork(UUID team, UUID run, String requirement) {
        return staffedSession == null && bufferMb == 0 && (trial == null || trial.team().equals(team) && trial.run().equals(run)
                && trial.requirement().equals(requirement) && level instanceof ServerLevel server && sameRig(server));
    }
    UUID fieldBatch() { return trial == null ? null : batch; }
    int fieldDelivery() { return trial == null ? 0 : deliveredMb; }
    boolean owned(UUID session) { return session.equals(staffedSession); }
    void reserve(UUID team, BlockPos table, UUID session) {
        if (trial != null && level instanceof ServerLevel server) clearTrial(server);
        staffedTeam = team;
        staffedTable = table;
        staffedSession = session;
        setChanged();
    }
    void release(UUID session) { if (owned(session)) { staffedSession = null; setChanged(); } }
    private int deliveredMb;
    private int targetMb;
    private KnowledgeState cachedKnowledge;
    private long knowledgeRevision = -1;
    private long definitionRevision = -1;

    public PrototypePumpBlockEntity(BlockPos pos, BlockState state) {
        super(FRContents.BlockEntityTypes.PROTOTYPE_PUMP.get(), pos, state);
    }

    @Override public void destroy() {
        if (level instanceof ServerLevel server && trial != null) clearTrial(server);
        super.destroy();
    }

    @Override public float calculateStressApplied() { return lastStressApplied = 2; }

    /** An empty-hand use starts the current measured experiment for this team's pump. */
    void interact(ServerPlayer player) {
        if (staffedSession != null) {
            player.displayClientMessage(Component.translatable("message.frostedresearch.experiment.use_table"), true);
            return;
        }
        var service = KnowledgeService.forPlayer(player);
        if (trial != null && (!sameRig(player.serverLevel()) || !refreshTrial(player.serverLevel()))) clearTrial(player.serverLevel());
        if (trial != null && !trial.team().equals(service.teamId())) {
            player.displayClientMessage(Component.translatable("message.frostedresearch.pump.other_team"), true);
            return;
        }
        if (trial != null) {
            player.displayClientMessage(Component.translatable("message.frostedresearch.pump.progress", deliveredMb, targetMb), true);
            return;
        }
        for (var run : service.state().research().values()) {
            if (!run.open() || service.standby(run.id())) continue;
            for (var requirement : service.requirements(run)) {
                if (requirement.requiresRigEvidence() || requirement.measurement().map(ProjectRequirement.Measurement::type).orElse(null)
                        != ProjectRequirement.Measurement.Type.PUMP_DELIVERY
                        || service.experimentRequirement(run.id(), requirement.id()).isEmpty()) continue;
                if (handler(player.serverLevel(), worldPosition.relative(facing()), facing().getOpposite()) == null) {
                    player.displayClientMessage(Component.translatable("message.frostedresearch.pump.no_receiver"), true);
                    return;
                }
                var binding = new ResearchSampleBinding(service.teamId(), run.id(), requirement.id(), run.project());
                if (PendingResearchProofs.hasBinding(player.serverLevel(), binding)) {
                    player.displayClientMessage(Component.translatable("message.frostedresearch.pump.already_running"), true);
                    return;
                }
                BlockPos outlet = worldPosition.relative(facing());
                var proofs = PendingResearchProofs.get(player.serverLevel());
                if (proofs.at(outlet).isPresent()) {
                    player.displayClientMessage(Component.translatable("message.frostedresearch.pump.already_running"), true);
                    return;
                }
                trial = binding;
                receiverProof = receiverProof(binding);
                PendingResearchProofs.put(player.serverLevel(), worldPosition, trial);
                PendingResearchProofs.put(player.serverLevel(), outlet, receiverProof);
                bufferMb = 0;
                cachedKnowledge = service.state();
                knowledgeRevision = cachedKnowledge.mutationRevision();
                definitionRevision = KnowledgeDefinitions.current().revision();
                batch = UUID.randomUUID();
                trialFacing = facing();
                targetMb = requirement.measurement().orElseThrow().targetMb();
                deliveredMb = 0;
                setChanged();
                player.displayClientMessage(Component.translatable("message.frostedresearch.pump.progress", 0, targetMb), true);
                return;
            }
        }
        player.displayClientMessage(Component.translatable("message.frostedresearch.pump.no_trial"), true);
    }

    @Override public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel server)) return;
        if (staffedSession != null && getSpeed() != 0 && !isOverStressed()) {
            var manager = CTeamDataManager.INSTANCE;
            var team = manager == null ? null : manager.get(staffedTeam);
            if (team != null) ExperimentRunClock.find(team, new ExperimentTableIndex.Key(level.dimension(), staffedTable))
                    .filter(run -> owned(run.session)).ifPresent(run -> run.rig.ifPresent(rig -> rig.pump(server, team, run, worldPosition, RATE_MB)));
            return;
        }
        if (trial == null) return;
        if (!sameRig(server)) {
            clearTrial(server);
            return;
        }
        if (getSpeed() == 0 || isOverStressed()) return;
        if (!refreshTrial(server)) return;
        if (deliveredMb >= targetMb) {
            submit(server);
            return;
        }
        int delivered = transferWater(server, Math.min(RATE_MB, targetMb - deliveredMb));
        if (delivered == 0) return;
        deliveredMb += delivered;
        setChanged();
        if (deliveredMb >= targetMb) submit(server);
    }

    private boolean refreshTrial(ServerLevel server) {
        long definitions = KnowledgeDefinitions.current().revision();
        if (cachedKnowledge != null && cachedKnowledge.mutationRevision() == knowledgeRevision
                && definitionRevision == definitions) return true;
        var service = service(server);
        if (service == null) return false;
        var requirement = service.experimentRequirement(trial.run(), trial.requirement()).orElse(null);
        if (requirement == null || requirement.requiresRigEvidence() || requirement.measurement().isEmpty()) {
            clearTrial(server);
            return false;
        }
        cachedKnowledge = service.state();
        knowledgeRevision = cachedKnowledge.mutationRevision();
        definitionRevision = definitions;
        targetMb = requirement.measurement().get().targetMb();
        return true;
    }

    private KnowledgeService service(ServerLevel server) {
        var manager = CTeamDataManager.INSTANCE;
        var holder = manager == null ? null : manager.get(trial.team());
        return holder == null ? null : KnowledgeService.forTeam(holder, server.getGameTime());
    }

    private void submit(ServerLevel server) {
        var service = service(server);
        if (service == null) return;
        service.recordPumpDelivery(trial.run(), trial.requirement(), new ResearchHistory.PumpReport(batch, deliveredMb, true));
        clearTrial(server);
    }

    private boolean sameRig(ServerLevel server) {
        if (trialFacing != facing()) return false;
        var proofs = PendingResearchProofs.get(server);
        return proofs.matches(worldPosition, trial) && proofs.matches(worldPosition.relative(trialFacing), receiverProof);
    }

    private static ResearchSampleBinding receiverProof(ResearchSampleBinding pump) {
        return new ResearchSampleBinding(pump.team(), pump.run(), pump.requirement(), FRMain.rl("pump_receiver"));
    }

    private void clearTrial(ServerLevel server) {
        if (trial == null) return;
        var proofs = PendingResearchProofs.get(server);
        proofs.removeAt(worldPosition, trial);
        proofs.removeAt(worldPosition.relative(trialFacing), receiverProof);
        trial = null;
        receiverProof = null;
        cachedKnowledge = null;
        setChanged();
    }

    /** Transfers at most the allowance and returns the receiver's accepted amount. */
    int transferWater(ServerLevel server, int allowance) {
        if (allowance <= 0) return 0;
        Direction outlet = facing();
        BlockPos input = worldPosition.relative(outlet.getOpposite());
        BlockPos output = worldPosition.relative(outlet);
        if (!server.hasChunkAt(input) || !server.hasChunkAt(output)) return 0;
        var receiver = handler(server, output, outlet.getOpposite());
        if (receiver == null) return 0;
        int room = receiver.fill(new FluidStack(Fluids.WATER, allowance), FluidAction.SIMULATE);
        if (room <= 0) return 0;
        if (bufferMb < room) collect(server, input, outlet, room - bufferMb);
        if (bufferMb == 0) return 0;
        int sent = receiver.fill(new FluidStack(Fluids.WATER, Math.min(bufferMb, room)), FluidAction.EXECUTE);
        if (sent > 0) { bufferMb -= sent; setChanged(); }
        return sent;
    }

    private void collect(ServerLevel server, BlockPos input, Direction outlet, int amount) {
        var source = handler(server, input, outlet);
        if (source != null) {
            bufferMb += source.drain(new FluidStack(Fluids.WATER, amount), FluidAction.EXECUTE).getAmount();
        } else if (bufferMb == 0) {
            var state = server.getBlockState(input);
            if (state.is(Blocks.WATER) && state.getFluidState().isSource() && state.getBlock() instanceof BucketPickup pickup
                    && pickup.pickupBlock(server, input, state).is(Items.WATER_BUCKET)) bufferMb = FluidType.BUCKET_VOLUME;
        }
        if (bufferMb != 0) setChanged();
    }

    private static IFluidHandler handler(ServerLevel level, BlockPos pos, Direction side) {
        if (!level.hasChunkAt(pos)) return null;
        var entity = level.getBlockEntity(pos);
        return entity == null ? null : entity.getCapability(ForgeCapabilities.FLUID_HANDLER, side).orElse(null);
    }

    private Direction facing() { return getBlockState().getValue(PrototypeTuyereBlock.FACING); }

    @Override protected void write(CompoundTag tag, boolean clientPacket) {
        super.write(tag, clientPacket);
        if (staffedSession != null) {
            tag.putUUID("staffed_session", staffedSession);
            tag.putUUID("staffed_team", staffedTeam);
            tag.putLong("staffed_table", staffedTable.asLong());
        }
        if (clientPacket) return;
        tag.putInt("water", bufferMb);
        if (trial != null) {
            ResearchSampleBinding.CODEC.encodeStart(NbtOps.INSTANCE, trial).result().ifPresent(data -> tag.put("trial", data));
            tag.putUUID("batch", batch);
            tag.putString("trial_facing", trialFacing.getSerializedName());
            tag.putInt("delivered_mb", deliveredMb);
            tag.putInt("target_mb", targetMb);
        }
    }

    @Override protected void read(CompoundTag tag, boolean clientPacket) {
        super.read(tag, clientPacket);
        staffedSession = tag.hasUUID("staffed_session") && tag.hasUUID("staffed_team") ? tag.getUUID("staffed_session") : null;
        if (staffedSession != null) {
            staffedTeam = tag.getUUID("staffed_team");
            staffedTable = BlockPos.of(tag.getLong("staffed_table"));
        }
        if (clientPacket) return;
        bufferMb = Math.max(0, Math.min(FluidType.BUCKET_VOLUME, tag.getInt("water")));
        trial = tag.contains("trial") && tag.hasUUID("batch")
                ? ResearchSampleBinding.CODEC.parse(NbtOps.INSTANCE, tag.get("trial")).result().orElse(null) : null;
        if (trial == null) return;
        receiverProof = receiverProof(trial);
        batch = tag.getUUID("batch");
        trialFacing = Direction.byName(tag.getString("trial_facing"));
        targetMb = Math.max(1, tag.getInt("target_mb"));
        deliveredMb = Math.max(0, Math.min(targetMb, tag.getInt("delivered_mb")));
        if (trialFacing == null || !trialFacing.getAxis().isHorizontal()) trial = null;
    }
}
