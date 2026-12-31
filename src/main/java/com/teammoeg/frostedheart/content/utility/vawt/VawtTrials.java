package com.teammoeg.frostedheart.content.utility.vawt;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.ui.tips.ServerTipHelper;
import com.teammoeg.frostedresearch.api.KnowledgeDataAPI;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.ResearchRuns;
import com.teammoeg.frostedresearch.knowledge.ResearchStages;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.experiment.ResearchSampleBinding;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Connects shaft output and on-site prototype repairs to the wind study. */
final class VawtTrials {
    static final String DIRECT_TRIAL = "WindDirectTrial";
    static final String REPAIR_STRIKES = "WindRepairStrikes";
    static final String FIRST_TRIAL_PENDING = "WindFirstTrialPending";
    static final int REQUIRED_STRIKES = 2;
    private static final ResourceLocation FIRST = new ResourceLocation("the_winter_rescue", "vawt_trial_one");
    private static final ResourceLocation IMPROVED = new ResourceLocation("the_winter_rescue", "vawt_trial_improved");
    private static final ResourceLocation DIRECT = new ResourceLocation("the_winter_rescue", "vawt_trial_direct");
    private static final Set<ResourceLocation> PROTOTYPE_TRIALS = Set.of(FIRST, IMPROVED);
    private static final Set<ResourceLocation> IMPROVED_TRIALS = Set.of(IMPROVED);
    private static final Set<ResourceLocation> DIRECT_TRIALS = Set.of(DIRECT);

    private VawtTrials() {}

    static boolean isPrototype(BlockState state) {
        return state.is(FHBlocks.MECHANICAL_PROTOTYPE.get());
    }

    /** Restores a moved machine's study and allows new trial devices to choose a live record. */
    static void placed(VAWTBlockEntity turbine, ServerPlayer player, ItemStack stack) {
        boolean prototype = isPrototype(turbine.getBlockState());
        boolean direct = turbine.getBlockState().is(FHBlocks.FABRIC_VAWT.get()) && stack.getTag() != null
                && stack.getTag().getBoolean(DIRECT_TRIAL);
        if (!prototype && !direct && !turbine.getBlockState().is(FHBlocks.FABRIC_VAWT.get())) return;

        var binding = ResearchSampleBinding.read(stack).filter(sample -> prototype
                ? PROTOTYPE_TRIALS.contains(sample.experiment())
                : (direct ? DIRECT : IMPROVED).equals(sample.experiment()));
        if (!prototype && !direct && binding.isEmpty()) return;
        turbine.setTrial(binding.orElse(null), direct);
        if (prototype && turbine.isDamaged() && stack.getTag() != null) {
            turbine.setRepairStrikes(stack.getTag().getInt(REPAIR_STRIKES));
            turbine.setFirstTrialPending(stack.getTag().getBoolean(FIRST_TRIAL_PENDING));
        }
        if (prototype || direct) {
            if (!turbine.isDamaged()) {
                ServerTipHelper.sendGeneral(prototype ? "vawt_prototype_one" : "vawt_direct_trial", player);
                if (prototype) turbine.notifyAfterPlacement(player.getUUID());
            }
            if (binding.isEmpty()) select(turbine, player);
        }
    }

    /** Selects another candidate from the same team, before a prototype is repaired. */
    static void select(VAWTBlockEntity turbine, ServerPlayer player) {
        var service = KnowledgeService.forPlayer(player);
        boolean prototype = isPrototype(turbine.getBlockState());
        var current = turbine.trial();
        if (current != null && (!current.team().equals(service.teamId()) || prototype && turbine.isDamaged())) return;

        var experiments = prototype ? (turbine.isDamaged() ? IMPROVED_TRIALS : PROTOTYPE_TRIALS) : DIRECT_TRIALS;
        var candidates = targets(service, experiments);
        if (candidates.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.frostedheart.vawt_trial.no_task"), true);
            return;
        }
        int next = current == null ? 0 : (candidates.indexOf(current) + 1) % candidates.size();
        turbine.setTrial(candidates.get(next), turbine.directTrial());
        if (candidates.size() > 1) {
            player.displayClientMessage(Component.translatable("message.frostedheart.vawt_trial.selected",
                    service.targetLabel(candidates.get(next))), true);
        }
    }

    /**
     * Once a drawing is complete, its devices may already be placed while the next stage still
     * awaits a click at the desk. Find its task without advancing the run.
     */
    private static List<ResearchSampleBinding> targets(KnowledgeService service, Set<ResourceLocation> experiments) {
        var bindings = new LinkedHashSet<>(service.observationTargets(experiments));
        for (var run : ResearchRuns.sorted(service.state())) {
            if (!service.runActive(run) || !ResearchStages.available(run)
                    || !run.stageState().visits().get(run.stageState().current()).ready()) continue;
            ResearchStages.next(service, run).ifPresent(next -> {
                for (var task : ResearchStages.tasks(run.withStages(next))) {
                    var requirement = task.requirement();
                    if (requirement.type() != ProjectRequirement.Type.OBSERVATION) continue;
                    requirement.observation().filter(observation -> observation.teamCurrentRun())
                            .flatMap(observation -> observation.experiment()).filter(experiments::contains)
                            .ifPresent(experiment -> bindings.add(new ResearchSampleBinding(
                                    service.teamId(), run.id(), requirement.id(), experiment)));
                }
            });
        }
        return List.copyOf(bindings);
    }

    /** Applies one hammer strike after the repair drawing has been accepted by the desk. */
    static void strike(ServerLevel level, VAWTBlockEntity turbine, ServerPlayer player) {
        var service = KnowledgeService.forPlayer(player);
        var current = turbine.trial();
        var confirmation = current == null || !current.team().equals(service.teamId()) ? null :
                targets(service, IMPROVED_TRIALS).stream().filter(target -> target.run().equals(current.run()))
                        .findFirst().orElse(null);
        if (confirmation == null) {
            player.displayClientMessage(Component.translatable("message.frostedheart.vawt_trial.repair_locked"), true);
            return;
        }

        var pos = turbine.getBlockPos();
        var oldState = turbine.getBlockState();
        int strikes = turbine.repairStrikes() + 1;
        if (strikes < REQUIRED_STRIKES) {
            turbine.setRepairStrikes(strikes);
        } else if (level.setBlockAndUpdate(pos, FHBlocks.FABRIC_VAWT.getDefaultState())
                && level.getBlockEntity(pos) instanceof VAWTBlockEntity improved) {
            improved.setTrial(confirmation, false);
        } else {
            return;
        }

        level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.55F, 1.2F);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, oldState),
                pos.getX() + 0.5D, pos.getY() + 0.75D, pos.getZ() + 0.5D, 12, 0.3D, 0.25D, 0.3D, 0.1D);
        var message = strikes == REQUIRED_STRIKES
                ? Component.translatable("message.frostedheart.vawt_trial.repaired", strikes, REQUIRED_STRIKES)
                : Component.translatable("message.frostedheart.vawt_trial.strike", strikes, REQUIRED_STRIKES);
        player.displayClientMessage(message, true);
    }

    /** Play the failure once, when a working rotor breaks, even if its study is recorded later. */
    private static void showFailure(ServerLevel level, VAWTBlockEntity turbine) {
        var pos = turbine.getBlockPos();
        level.playSound(null, pos, SoundEvents.ITEM_BREAK, SoundSource.BLOCKS, 1.2F, 0.85F);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, turbine.getBlockState()),
                pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 36, 0.42, 0.35, 0.42, 0.15);
        var trial = turbine.trial();
        if (trial == null) return;
        var data = KnowledgeDataAPI.getData(trial.team()).orElse(null);
        if (data == null) return;
        var notice = Component.translatable(FIRST.equals(trial.experiment())
                ? "message.frostedheart.vawt_trial.broken" : "message.frostedheart.vawt_trial.replacement_broken");
        for (var player : data.team().getOnlineMembers()) {
            if (player.level() == level && pos.closerToCenterThan(player.position(), 24))
                player.displayClientMessage(notice, true);
        }
    }

    /** Explain the same failed check that kept this turbine from completing the trial. */
    static void explainStall(VAWTBlockEntity turbine, ServerPlayer player) {
        String reason = stallReason(turbine);
        if (reason != null) player.displayClientMessage(Component.translatable("message.frostedheart.vawt.state." + reason), true);
    }

    /** Returns null only when this rotor is the source of the shaft directly below it. */
    @javax.annotation.Nullable
    static String stallReason(VAWTBlockEntity turbine) {
        if (turbine.isDamaged()) return "damaged";
        if (!turbine.getReason().isEmpty()) return turbine.getReason();
        if (turbine.getGeneratedSpeed() == 0) return "detecting";
        var level = turbine.getLevel();
        var pos = turbine.getBlockPos();
        var below = pos.below();
        if (!level.hasChunkAt(below)) return "detecting";
        var state = level.getBlockState(below);
        if (!state.is(AllBlocks.SHAFT.get()) || state.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y)
            return "shaft";
        if (turbine.getSpeed() == 0 || turbine.hasSource()
                || !(level.getBlockEntity(below) instanceof KineticBlockEntity shaft)
                || !pos.equals(shaft.source) || shaft.getSpeed() == 0) return "drive";
        return null;
    }

    /** A working experiment requires the vertical shaft below to take its output from this turbine. */
    static void tryRun(ServerLevel level, VAWTBlockEntity turbine) {
        var state = turbine.getBlockState();
        boolean prototype = isPrototype(state);
        var binding = turbine.trial();
        if (!prototype && binding == null) return;

        if (!turbine.isDamaged()) {
            var pos = turbine.getBlockPos();
            if (stallReason(turbine) != null) return;

            // The structural defect belongs to the machine, even with no active study.
            if (prototype) {
                level.setBlockAndUpdate(pos, state.setValue(VAWTBlock.DAMAGED, true));
                turbine.setDamage(((VAWTBlock) state.getBlock()).type.getDurability());
                turbine.setFirstTrialPending(binding != null && FIRST.equals(binding.experiment()));
                turbine.updateGeneratedRotation();
                showFailure(level, turbine);
            }
        } else if (!prototype || !turbine.firstTrialPending()) {
            return;
        }

        if (binding == null || prototype != FIRST.equals(binding.experiment())) return;
        var team = KnowledgeDataAPI.getData(binding.team()).orElse(null);
        if (team == null) return;
        var service = KnowledgeService.forTeam(team.team(), level.getGameTime());
        var run = service.state().research().get(binding.run());
        if (run == null || !run.open()) {
            if (prototype) turbine.setFirstTrialPending(false);
            else turbine.setTrial(null, false);
            return;
        }
        if (service.observationTargets(binding.experiment()).contains(binding)
                && service.recordObservationTask(binding.run(), binding.requirement()).succeeded()) {
            if (prototype) turbine.setFirstTrialPending(false);
            else turbine.setTrial(null, false);
        }
    }
}
