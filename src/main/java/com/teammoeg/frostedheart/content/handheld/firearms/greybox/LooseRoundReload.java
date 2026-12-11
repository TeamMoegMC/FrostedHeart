package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import java.util.Collections;
import java.util.List;

import com.teammoeg.frostedheart.content.handheld.firearms.greybox.ReloadMechanism.Exit;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.ReloadMechanism.ExitReason;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.ReloadMechanism.Step;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

/** Owns one loose-supply request, including the choice of continuation at each insert boundary. */
final class LooseRoundReload implements ReloadMechanism.Action {
    private enum Phase { START, INSERT, FINISH }

    private final WeaponDefinitions.ReloadSettings settings;
    private final int budget, insertTicks, contactTicks;
    private final boolean split, partial;
    private final String insertSlot;
    private final Step finish, recovery, loadedRecovery;
    private int requested, transferred;
    private Phase phase = Phase.START;
    private Step step;

    static @Nullable LooseRoundReload start(ReloadMechanism.Context context) {
        var model = context.model();
        if (model.storeFor(context.item()) != WeaponDefinitions.Store.FIXED) return null;
        var settings = model.supplySettings();
        int room = context.capacity() - context.item().units(context.stack());
        if (room <= 0) return null;
        int budget = context.available(settings.supplyItem(), room);
        return budget == 0 ? null : new LooseRoundReload(settings, budget, context.item().chambered(context.stack()), model);
    }

    private LooseRoundReload(WeaponDefinitions.ReloadSettings settings, int budget, boolean chambered, WeaponDefinitions.Model model) {
        this.settings = settings;
        this.budget = budget;
        partial = model.partialBatch();
        split = model.splitMarkers() && partial;
        String opening = chambered ? "reload.loaded" : "reload.empty";
        insertSlot = opening + ".insert";
        var timing = chambered ? model.loadedReload() : model.emptyReload();
        int configuredFeed = settings.feedTicks();
        int prepareTicks = 0;
        int finishTicks;
        if (timing == null) {
            insertTicks = Math.min(settings.totalTicks(), configuredFeed > 0 ? configuredFeed : 24);
            contactTicks = insertTicks;
            finishTicks = settings.totalTicks() - insertTicks;
        } else {
            prepareTicks = timing.prepareTicks();
            insertTicks = configuredFeed > 0 ? configuredFeed : timing.insertTicks();
            contactTicks = Math.max(1, Math.round((float) timing.contactTicks() / timing.insertTicks() * insertTicks));
            finishTicks = timing.finishTicks();
        }
        step = new Step(prepareTicks, opening + ".start", List.of());
        finish = new Step(finishTicks, opening + ".finish", List.of());
        recovery = new Step(finishTicks, opening + ".abort", List.of());
        loadedRecovery = new Step(finishTicks, opening + ".abort.loaded", List.of());
    }

    private void selectInsert(int available) {
        int batch = settings.roundsPerStep();
        int count = batch == 0 ? available : Math.min(batch, available);
        // Consecutive inserts of the same size share their immutable schedule.
        if (phase == Phase.INSERT && requested == count) return;
        requested = count;
        phase = Phase.INSERT;
        int commits = split ? count : 1;
        int[] ticks = new int[commits];
        for (int i = 0; i < commits; i++) ticks[i] = (i + 1) * contactTicks / commits;
        step = new Step(insertTicks, insertSlot, Collections.nCopies(commits, "roundAccepted"), ticks);
    }

    private void selectFinish(boolean normal) {
        phase = Phase.FINISH;
        step = normal ? finish : transferred > 0 ? loadedRecovery : recovery;
    }

    @Override public int transferred() { return transferred; }
    @Override public Step step() { return step; }

    @Override public boolean commit(ReloadMechanism.Context context, int marker) {
        int amount = split ? 1 : requested;
        if (!partial) {
            int room = context.capacity() - context.item().units(context.stack());
            if (room < amount || context.available(settings.supplyItem(), amount) < amount) return false;
        }
        int moved = context.feed(settings.supplyItem(), amount);
        if (moved == 0) return false;
        transferred += moved;
        var player = context.player();
        player.serverLevel().playSound(null, player.blockPosition(), settings.sound(), SoundSource.PLAYERS, .42F, 1);
        return true;
    }

    @Override public boolean advance(ReloadMechanism.Context context) {
        if (phase == Phase.FINISH) {
            if (transferred > 0) context.item().closeAction(context.stack());
            return false;
        }
        int limit = Math.min(budget - transferred, context.capacity() - context.item().units(context.stack()));
        int available = limit > 0 ? context.available(settings.supplyItem(), limit) : 0;
        if (available > 0) selectInsert(available);
        else selectFinish(phase == Phase.INSERT);
        return true;
    }

    @Override public Exit exit(ExitReason reason, int committedMarkers, boolean atStepEnd) {
        if (phase == Phase.FINISH) return Exit.COMPLETE_STEP;
        boolean completedInsert = phase == Phase.INSERT && atStepEnd && committedMarkers == step.markerCount();
        selectFinish(reason == ExitReason.PRIMARY && completedInsert);
        return Exit.RECOVER;
    }
}
