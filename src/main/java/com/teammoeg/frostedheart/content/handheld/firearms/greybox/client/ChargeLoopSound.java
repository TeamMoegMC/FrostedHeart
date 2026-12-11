package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxMotion.Playback;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;

/** One positional loop for the currently held channel pair, including a late observer. */
final class ChargeLoopSound extends AbstractTickableSoundInstance {
    private final Entity actor;
    private final Playback playback;
    private final int generation;

    ChargeLoopSound(Entity actor, Playback playback) {
        super(SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, RandomSource.create());
        this.actor = actor;
        this.playback = playback;
        this.generation = playback.channelGeneration();
        looping = true;
        volume = .22F;
        tick();
    }

    @Override public void tick() {
        if (actor.isRemoved() || !playback.hasActiveChannel() || playback.channelGeneration() != generation) stop();
        else {
            x = actor.getX();
            y = actor.getY();
            z = actor.getZ();
        }
    }
}
