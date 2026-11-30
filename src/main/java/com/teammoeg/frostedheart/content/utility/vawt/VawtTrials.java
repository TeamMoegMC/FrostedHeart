package com.teammoeg.frostedheart.content.utility.vawt;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.ui.tips.ServerTipHelper;
import com.teammoeg.frostedresearch.api.KnowledgeDataAPI;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.experiment.PendingResearchProofs;
import com.teammoeg.frostedresearch.knowledge.experiment.ResearchSampleBinding;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Connects the real VAWT kinetic output to the two stages of the wind research. */
final class VawtTrials {
    private static final ResourceLocation FIRST = new ResourceLocation("the_winter_rescue", "vawt_trial_one");
    private static final ResourceLocation SECOND = new ResourceLocation("the_winter_rescue", "vawt_trial_two");

    private VawtTrials() {}

    static boolean isPrototype(BlockState state) {
        return state.is(FHBlocks.VAWT_PROTOTYPE_ONE.get()) || state.is(FHBlocks.VAWT_PROTOTYPE_TWO.get());
    }

    /** Show the corresponding once-only tutorial and bind an unambiguous research record. */
    static void placed(VAWTBlockEntity turbine, ServerPlayer player, BlockState state) {
        boolean first = state.is(FHBlocks.VAWT_PROTOTYPE_ONE.get());
        ServerTipHelper.sendGeneral(first ? "vawt_prototype_one" : "vawt_prototype_two", player);
        var candidates = candidates(KnowledgeService.forPlayer(player), first);
        if (candidates.size() == 1) {
            turbine.setTrial(candidates.get(0));
        } else {
            player.displayClientMessage(Component.translatable(candidates.isEmpty()
                    ? "message.frostedheart.vawt_trial.no_task" : "message.frostedheart.vawt_trial.select"), true);
        }
    }

    /** Lets a player choose between active records after placement. */
    static void select(VAWTBlockEntity turbine, ServerPlayer player, BlockState state) {
        var candidates = candidates(KnowledgeService.forPlayer(player), state.is(FHBlocks.VAWT_PROTOTYPE_ONE.get()));
        if (candidates.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.frostedheart.vawt_trial.no_task"), true);
            return;
        }
        int current = turbine.trial() == null ? -1 : candidates.indexOf(turbine.trial());
        int next = (current + 1) % candidates.size();
        turbine.setTrial(candidates.get(next));
        player.displayClientMessage(Component.translatable("message.frostedheart.vawt_trial.selected", next + 1, candidates.size()), true);
    }

    private static List<ResearchSampleBinding> candidates(KnowledgeService service, boolean first) {
        if (!first) return service.observationTargets(SECOND);
        var candidates = service.observationTargets(FIRST);
        // The first recipe stays usable after its trial, so a lost repair input can be replaced.
        return candidates.isEmpty() ? service.observationTargets(SECOND) : candidates;
    }

    /** Called after the turbine updates its output. A turning shaft must receive power from this block. */
    static void tryRun(ServerLevel level, VAWTBlockEntity turbine) {
        var pos = turbine.getBlockPos();
        var shaftPos = pos.below();
        if (turbine.getGeneratedSpeed() == 0 || turbine.getSpeed() == 0 || turbine.hasSource()
                || !level.hasChunkAt(shaftPos) || !level.getBlockState(shaftPos).is(AllBlocks.SHAFT.get())
                || !(level.getBlockEntity(shaftPos) instanceof KineticBlockEntity shaft)
                || !pos.equals(shaft.source) || shaft.getSpeed() == 0) {
            return;
        }
        var binding = turbine.trial();
        var team = KnowledgeDataAPI.getData(binding.team()).orElse(null);
        if (team == null) return;
        var service = KnowledgeService.forTeam(team.team(), level.getGameTime());
        if (!service.observationTargets(binding.experiment()).contains(binding)) return;

        var state = turbine.getBlockState();
        if (state.is(FHBlocks.VAWT_PROTOTYPE_ONE.get())) {
            if (level.setBlockAndUpdate(pos, state.setValue(VAWTBlock.DAMAGED, true))) {
                turbine.setDamage(turbine.getDamage() + turbine.getDurability());
                turbine.setTrial(null);
                turbine.updateGeneratedRotation();
                if (binding.experiment().equals(FIRST)) service.recordObservationTask(binding.run(), binding.requirement());
            }
        } else if (state.is(FHBlocks.VAWT_PROTOTYPE_TWO.get()) && binding.experiment().equals(SECOND)
                && !PendingResearchProofs.hasBinding(level, binding)
                && level.setBlockAndUpdate(pos, FHBlocks.FABRIC_VAWT.getDefaultState())) {
            PendingResearchProofs.put(level, pos, binding);
        }
    }
}
