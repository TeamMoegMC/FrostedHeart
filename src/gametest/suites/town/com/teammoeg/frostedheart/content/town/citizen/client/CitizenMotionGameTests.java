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

    /** Limbs keep swinging through packets that arrive early, late or bunched together. */
    @GameTest(template="phase0a_empty")
    public static void walkPhaseIsContinuousAcrossPackets(GameTestHelper h) {
        var resident = new ClientCitizen(1, 512, 64 * SCALE, 512, WALK, (byte) 2, "Walker", 0);
        int z = 512;
        for (double now : new double[]{0.2, 0.35, 0.6, 0.6, 0.62, 1.1, 2.9, 3.0}) {
            z += 700;
            float before = resident.networkWalkPhaseAt(now);
            resident.update(512, 64 * SCALE, z, WALK, now, false);
            h.assertTrue(Math.abs(phaseDelta(before, resident.networkWalkPhaseAt(now))) < 1e-4,
                    "a packet at " + now + " does not move the limbs");
        }
        h.succeed();
    }

    /** Entering, chaining and leaving road presentation never moves the drawn body or its gait. */
    @GameTest(template="phase0a_empty")
    public static void roadPresentationHandoffsAreSeamless(GameTestHelper h) {
        double tick = ClientCitizen.TICK_SECONDS;
        var resident = new ClientCitizen(1, 512, 64 * SCALE, 512, WALK, (byte) 2, "Walker", 0);
        resident.update(512, 64 * SCALE, 512 + 800, WALK, 0.2);
        resident.update(512, 64 * SCALE, 512 + 1600, WALK, 0.4);
        double t = 0.45;
        double[] drawn = resident.presentationPos(t).clone();
        float gait = resident.networkWalkPhaseAt(t);
        resident.updateRoadPose(drawn[0] + 0.3, drawn[1], drawn[2] + 0.1, -1, t);
        h.assertTrue(same(drawn, resident.presentationPos(t)) && Math.abs(phaseDelta(gait, resident.roadWalkPhaseAt(t))) < 1e-4,
                "road presentation starts where the resident is drawn, mid-stride");
        t += tick;
        drawn = resident.presentationPos(t).clone();
        gait = resident.roadWalkPhaseAt(t);
        resident.updateRoadPose(drawn[0], drawn[1], drawn[2] + 0.2, -1, t);
        h.assertTrue(same(drawn, resident.presentationPos(t)) && Math.abs(phaseDelta(gait, resident.roadWalkPhaseAt(t))) < 1e-4,
                "each one-tick road segment starts where the previous one ended");
        t += tick;
        double[] plain = resident.renderPos(t + tick).clone();
        resident.updateRoadPose(plain[0], plain[1], plain[2], -1, t);
        t += tick;
        drawn = resident.presentationPos(t).clone();
        gait = resident.roadWalkPhaseAt(t);
        resident.endRoadPose(t);
        h.assertTrue(!resident.hasRoadPresentation() && same(drawn, resident.presentationPos(t)),
                "with the lane back at zero, leaving the road keeps the position");
        h.assertTrue(Math.abs(phaseDelta(gait, resident.networkWalkPhaseAt(t))) < 1e-4, "and the gait");
        h.succeed();
    }

    /** A lane widens slowly and narrows fast, one bounded step per client tick. */
    @GameTest(template="phase0a_empty")
    public static void laneChangesAreRateLimited(GameTestHelper h) {
        double tick = ClientCitizen.TICK_SECONDS;
        double lane = 0;
        for (int i = 0; i < 40; i++) {
            double next = CitizenRoadPresentation.approachLane(lane, 0.9);
            h.assertTrue(next >= lane && next - lane <= CitizenRoadPresentation.LANE_WIDEN_RATE * tick + 1e-9,
                    "widening moves at most the widening rate per tick");
            lane = next;
        }
        h.assertTrue(lane == 0.9, "the lane reaches its target");
        double narrowed = CitizenRoadPresentation.approachLane(lane, 0);
        h.assertTrue(Math.abs(lane - narrowed - CitizenRoadPresentation.LANE_NARROW_RATE * tick) < 1e-9,
                "narrowing toward the road centre is faster");
        h.assertTrue(CitizenRoadPresentation.approachLane(0.05, 0) == 0, "a small remainder snaps to the target");
        h.succeed();
    }

    /** Detailed proxies store the position one tick ahead, which vanilla's partial-tick lerp then shows on time. */
    @GameTest(template="phase0a_empty")
    public static void detailedTargetLeadsByOneTick(GameTestHelper h) {
        var resident = new ClientCitizen(1, 512, 64 * SCALE, 512, WALK, (byte) 2, "Walker", 0);
        resident.update(512, 64 * SCALE, 512 + 800, WALK, 0.2);
        resident.update(512, 64 * SCALE, 512 + 1600, WALK, 0.4);
        double t = 0.45;
        double[] expected = resident.renderPos(t + ClientCitizen.TICK_SECONDS).clone();
        h.assertTrue(same(expected, resident.tickTargetPos(t)), "plain interpolation: one tick ahead");
        resident.updateRoadPose(1, 64, 2, -1, t);
        double[] target = resident.tickTargetPos(t);
        h.assertTrue(target[0] == 1 && target[1] == 64 && target[2] == 2, "road presentation: this tick's target");
        h.succeed();
    }

    private static boolean same(double[] a, double[] b) {
        return Math.abs(a[0] - b[0]) < 1e-9 && Math.abs(a[1] - b[1]) < 1e-9 && Math.abs(a[2] - b[2]) < 1e-9;
    }

    private static float phaseDelta(float a, float b) {
        float period = (float) (Math.PI * 2);
        float d = (a - b) % period;
        if (d > period / 2) d -= period;
        if (d < -period / 2) d += period;
        return d;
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
