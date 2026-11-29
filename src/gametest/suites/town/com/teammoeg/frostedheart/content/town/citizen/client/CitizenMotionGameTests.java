package com.teammoeg.frostedheart.content.town.citizen.client;

import com.teammoeg.frostedheart.content.town.citizen.sim.CitizenState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Replays client cache math with controlled arrival times, without a graphics context. */
@GameTestHolder("frostedheart_citizen_roads")
@PrefixGameTestTemplate(false)
public final class CitizenMotionGameTests {
    private static final byte WALK = CitizenState.packStateDir(CitizenState.WORK, CitizenState.dirFromVector(0, 1));
    private static final byte HALTED = (byte) (WALK | CitizenState.HALT_BIT);
    private static final int SCALE = CitizenState.FIXED_SCALE;

    @GameTest(template="phase0a_empty")
    public static void normalRoadUpdatesStayContinuousAtAllTiers(GameTestHelper h) {
        for (int serverTps : new int[]{20, 10}) {
            for (int tier : new int[]{4, 8, 20}) {
                var resident = new ClientCitizen(1, 512, 64 * SCALE, 512, HALTED, (byte) 2, "Walker", 0);
                int z = 512, waypoint = z + SCALE;
                for (int tick = 1; tick <= 3 * tier; tick++) {
                    z += Math.min(CitizenState.SPEED[CitizenState.WORK], waypoint - z);
                    if (z == waypoint) waypoint += SCALE;
                    if (tick % tier != 0) continue;
                    double now = (double) tick / serverTps;
                    double before = resident.renderPos(now)[2];
                    int wireZ = (z >> 6) << 6;
                    resident.update(512, 64 * SCALE, wireZ, WALK, now, false);
                    h.assertTrue(before == resident.renderPos(now)[2], "ordinary snapshots are continuous at " + tier + " ticks");
                    double gap = (double) tier / serverTps;
                    double mid = resident.renderPos(now + gap / 2)[2];
                    h.assertTrue(Math.abs(mid - (before + wireZ / (double) SCALE) / 2) < 1e-6,
                            "sample the whole actual interval, including the far tier at 10 TPS");
                }
            }
        }
        h.succeed();
    }

    @GameTest(template="phase0a_empty")
    public static void localPresentationTimeSurvivesTimeSyncAndPause(GameTestHelper h) {
        var clock = new ClientCitizen.PresentationClock();
        int localTick = 2000;
        var resident = new ClientCitizen(1, 512, 0, 512, WALK, (byte) 2, "Walker", clock.sample(localTick, 0, false));
        // 10 server TPS, 20 local ticks/s. A vanilla world time packet at tick 20 would rewind 20 local ticks.
        for (int serverTick = 4; serverTick < 20; serverTick += 4)
            resident.update(512, 0, 512 + serverTick * 200, WALK, clock.sample(localTick + serverTick * 2, 0, false));
        double t = clock.sample(localTick + 40, .75f, false);
        double z = resident.renderPos(t)[2];
        h.assertTrue(clock.sample(localTick + 40, 0, false) == t && resident.renderPos(t)[2] == z,
                "local partial-tick rollover does not reverse presentation");
        h.assertTrue(clock.sample(localTick + 40, .9f, true) == t && clock.sample(localTick + 41, 0, false) > t,
                "pause freezes the clock and resume advances it");
        h.assertTrue(resident.renderPos(resident.snapshotStartSeconds() - 1)[2] == resident.z0,
                "an early sample stays at the segment start");
        h.succeed();
    }

    /** A resident already in motion when first seen must not walk backwards between two forward snapshots. */
    @GameTest(template="phase0a_empty")
    public static void movingOnSpawnStaysForwardBetweenPackets(GameTestHelper h) {
        for (int serverTps : new int[]{20, 10}) {
            var resident = new ClientCitizen(1, 512, 64 * SCALE, 512, WALK, (byte) 2, "Walker", 0);
            int z = 512, waypoint = z + SCALE;
            double previous = resident.renderPos(0)[2];
            for (int tick = 1; tick <= 80; tick++) {
                z += Math.min(CitizenState.SPEED[CitizenState.WORK], waypoint - z);
                if (z == waypoint) waypoint += SCALE;
                for (int frame = 1; frame <= 3; frame++) {
                    double now = (tick - 1 + frame / 3.0) / serverTps;
                    if (frame == 3 && tick % 20 == 0)
                        resident.update(512, 64 * SCALE, z >> 6 << 6, WALK, now);
                    double displayed = resident.renderPos(now)[2];
                    h.assertTrue(displayed >= previous, "walking forward through a packet must stay forward between frames");
                    previous = displayed;
                }
            }
            h.assertTrue(previous > 8 && resident.extrapolationSpeedPerTick() > 0, "confirmed movement drives interpolation and prediction");
            double time = 80.0 / serverTps;
            resident.update(0, 64 * SCALE, 0, WALK, time, true);
            h.assertTrue(resident.renderPos(time + 0.25)[2] == 0, "a door transfer starts with the new position alone");
            resident.update(0, 64 * SCALE, 0, WALK, time + 1);
            h.assertTrue(resident.renderPos(time + 3)[2] == 0, "a repeated position does not establish a walking speed");
            resident.update(0, 64 * SCALE, -SCALE, CitizenState.packStateDir(CitizenState.WORK,
                    CitizenState.dirFromVector(0, -1)), time + 3);
            h.assertTrue(resident.renderPos(time + 4)[2] < 0, "a genuine reversal is respected");
        }
        h.succeed();
    }

    /** Delayed packets can be delivered together or on successive client ticks. Both must converge on the last position. */
    @GameTest(template="phase0a_empty")
    public static void queuedUpdatesCatchUpOverMultipleFrames(GameTestHelper h) {
        for (double separation : new double[]{0, 0.025, 0.05}) {
            var resident = new ClientCitizen(1, 0, 64 * SCALE, 0, HALTED, (byte) 2, "Walker", 0);
            resident.update(0, 64 * SCALE, 3456, WALK, 1);
            resident.update(0, 64 * SCALE, 6912, WALK, 3);
            double now = 3 + separation;
            double previous = resident.renderPos(now)[2];
            resident.update(0, 64 * SCALE, 10240, HALTED, now);
            h.assertTrue(resident.renderPos(now)[2] == previous, "the shared arrival tick preserves the displayed pose");
            for (int tick = 1; tick <= 40; tick++) {
                double displayed = resident.renderPos(now + tick / 20.0)[2];
                h.assertTrue(displayed >= previous && displayed - previous <= 2.0 * CitizenState.SPEED[CitizenState.WORK] / SCALE + 1e-6,
                        "queued snapshots must not create a multi-block single-tick leap");
                previous = displayed;
            }
            h.assertTrue(previous == 10, "a queued stop must reach the last authoritative position");
        }
        h.succeed();
    }

    @GameTest(template="phase0a_empty")
    public static void explicitTransfersAndSleepResetThePose(GameTestHelper h) {
        var citizen = new ClientCitizen(1, 0, 0, 0, WALK, (byte) 2, "Walker", 0);
        citizen.updateRoadPose(0.5, 0, 0, 0, 0.1);
        citizen.update(16 * SCALE, 0, 0, WALK, 0.2, true);
        h.assertTrue(!citizen.hasRoadPresentation() && !citizen.isRoadClimbing() && citizen.resetDetailedPosition
                && citizen.presentationPos(0.2)[0] == 16, "even a coalesced moving transfer resets every pose");
        citizen.update(17 * SCALE, 0, 0, WALK, 0.4, true);
        h.assertTrue(citizen.renderPos(0.4)[0] == 17, "a short real transfer is also discrete");
        citizen.update(18 * SCALE, 0, 0, CitizenState.packStateDir(CitizenState.SLEEP, 0), 0.5);
        h.assertTrue(citizen.renderPos(0.5)[0] == 18, "bed entry aligns with the bed");
        citizen.update(19 * SCALE, 0, 0, WALK, 0.6);
        h.assertTrue(citizen.renderPos(0.6)[0] == 19, "waking aligns with the exit");
        h.succeed();
    }
}
