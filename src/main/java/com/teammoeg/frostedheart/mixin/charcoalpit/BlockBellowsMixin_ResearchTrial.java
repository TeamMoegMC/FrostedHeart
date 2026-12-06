package com.teammoeg.frostedheart.mixin.charcoalpit;

import charcoalPit.block.BlockBellows;
import charcoalPit.core.ModBlockRegistry;
import com.teammoeg.frostedresearch.knowledge.IdeaAcquisitionService;
import com.teammoeg.frostedresearch.knowledge.experiment.TuyereTrials;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bridges a manual press to Charcoal Pit's delayed delivery and lets bellows operate a research tuyere. */
@Mixin(BlockBellows.class)
public class BlockBellowsMixin_ResearchTrial {
    @Unique
    private final Map<ServerLevel, Map<BlockPos, ManualPress>> frost$presses = new WeakHashMap<>();

    private record ManualPress(UUID player, long tick) {}

    // Delegate the original call and remember the player only when it schedules a fresh stroke.
    @Redirect(method = "use", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;scheduleTick(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Block;I)V"))
    private void scheduleManualPress(Level receiver, BlockPos scheduledPos, Block block, int delay,
            BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(receiver instanceof ServerLevel server) || !(player instanceof ServerPlayer)
                || block != ModBlockRegistry.Bellows || server.getBlockTicks().hasScheduledTick(scheduledPos, block)) {
            receiver.scheduleTick(scheduledPos, block, delay);
            return;
        }
        receiver.scheduleTick(scheduledPos, block, delay);
        if (!server.getBlockTicks().hasScheduledTick(scheduledPos, block)) return;

        long now = server.getGameTime();
        var presses = frost$presses.computeIfAbsent(server, ignored -> new HashMap<>());
        // Empty blows leave records that expire before they can be credited.
        presses.values().removeIf(press -> press.tick() < now);
        presses.put(scheduledPos.immutable(), new ManualPress(player.getUUID(), now + delay));
    }

    @Inject(method = "blow", remap = false, at = @At(value = "INVOKE",
        target = "LcharcoalPit/tile/TileBloomery;blow(I)V", shift = At.Shift.AFTER, remap = false))
    private void onManualAirDelivery(Level level, BlockPos pos, BlockState state, CallbackInfo ci) {
        if (!(level instanceof ServerLevel server) || !state.is(ModBlockRegistry.Bellows)) return;
        var presses = frost$presses.get(server);
        var press = presses == null ? null : presses.remove(pos);
        if (press == null || press.tick() != server.getGameTime()) return;
        ServerPlayer player = server.getServer().getPlayerList().getPlayer(press.player());
        if (player != null && player.serverLevel() == server) {
            IdeaAcquisitionService.emit(player, TuyereTrials.MANUAL_BLOW, Optional.empty());
        }
    }

    @Inject(method = "blow", at = @At("HEAD"), cancellable = true, remap = false)
    private void researchTrial(Level level, BlockPos pos, BlockState state, CallbackInfo ci) {
        if (level instanceof ServerLevel server && TuyereTrials.tryBlow(server, pos, state)) {
            var presses = frost$presses.get(server);
            if (presses != null) presses.remove(pos);
            ci.cancel();
        }
    }
}
