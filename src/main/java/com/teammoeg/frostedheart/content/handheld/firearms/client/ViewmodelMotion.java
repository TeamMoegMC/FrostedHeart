package com.teammoeg.frostedheart.content.handheld.firearms.client;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/** Mutable local view weights. Only client ticks advance them, rendering can sample in any order. */
final class ViewmodelMotion {
    private float aim, previousAim;
    private float lowering, previousLowering;
    private long recoverySession;
    private int recoveryStart;
    private float recoveryTicks;

    void tick(FirstPersonDisplay.Response response, Player player, boolean firstPerson, boolean aiming, boolean lowered) {
        float target = 0;
        if (firstPerson) {
            target = lowered || player.isSprinting() ? 1 : response.wall().weight(player, player.level());
        }
        advance(response, aiming, target);
    }

    /** Keep both underlying weights continuous when aim and obstruction change on the same tick. */
    void advance(FirstPersonDisplay.Response response, boolean aiming, float target) {
        previousAim = aim;
        previousLowering = lowering;
        aim = Mth.clamp(aim + (aiming ? response.aimIn() : -response.aimOut()), 0, 1);
        lowering += Mth.clamp(target - lowering, -response.raise(), response.lower());
    }

    float aimWeight(float partialTick) {
        return Mth.lerp(partialTick, previousAim, aim) * (1 - loweringWeight(partialTick));
    }

    float loweringWeight(float partialTick) {
        return Mth.lerp(partialTick, previousLowering, lowering);
    }

    /** Capture the current duration so a resource reload cannot rewind an active return. */
    void recover(long session, int tick, float duration) {
        recoverySession = session;
        recoveryStart = tick;
        recoveryTicks = duration;
    }

    float recovery(long session, int tick, float partialTick) {
        if (recoverySession == 0 || recoverySession != session) return -1;
        float elapsed = tick - recoveryStart + partialTick;
        return elapsed >= 0 && elapsed < recoveryTicks ? elapsed / recoveryTicks : -1;
    }

    void reset() {
        aim = previousAim = lowering = previousLowering = 0;
        recoverySession = 0;
    }
}
