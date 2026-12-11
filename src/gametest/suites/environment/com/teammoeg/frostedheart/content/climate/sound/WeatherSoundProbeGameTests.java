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

package com.teammoeg.frostedheart.content.climate.sound;

import com.sun.management.ThreadMXBean;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.render.fog.SnowFaces;
import com.teammoeg.frostedheart.content.climate.render.fog.SnowFieldReader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import javax.annotation.Nullable;
import java.lang.management.ManagementFactory;
import java.util.Locale;

/**
 * Stage 3 GameTests for {@link AcousticMaterial}, {@link AcousticBlockReader}, {@link ClientAcousticBlockReader}, and
 * {@link AcousticProbe}: open-plain normalization, upwind lee and ravine contrast, spruce foliage without sky muting,
 * open vs closed 1x1 trapdoor with spot energy conservation, straight 45-degree diagonal cave with zero Maekawa excess,
 * 20-block 3x3 bent stone cave within the 2048-cell BFS cap, glass vs wood vs thick stone bunker, fences and iron bars,
 * BFS throttling and live chunk reading, and zero per-probe heap allocation.
 * Measured values are logged with the tag WEATHER_SOUND_PROBE.
 */
@GameTestHolder("frostedheart_weather_sound")
@PrefixGameTestTemplate(false)
public final class WeatherSoundProbeGameTests {
    private static final ThreadMXBean ALLOCATION_COUNTER = findAllocationCounter();

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void flatOpenPlainExactNormalizationAndZeroEnclosure(GameTestHelper helper) {
        AcousticBlockReader.Grid plain = new AcousticBlockReader.Grid(-24, -4, -24, 49, 28, 49,
                0, AcousticMaterial.SNOW_WOOL);
        AcousticProbe probe = new AcousticProbe();
        AcousticFrame frame = new AcousticFrame();

        probe.probe(plain, 0.5, 1.6, 0.5, 1.0F, 0.0F, frame);
        frame.sanitize();

        float lowSum = bandSum(frame.octLow);
        float midSum = bandSum(frame.octMid);
        float highSum = bandSum(frame.octHigh);
        FHMain.LOGGER.info("WEATHER_SOUND_PROBE plain norm={} low={} mid={} high={} lee={} edge={} encl={} alpha={}",
                AcousticProbe.OPEN_PLAIN_NORM, lowSum, midSum, highSum,
                frame.leeFactor, frame.edgeFactor, frame.enclosure, frame.meanAbsorption);

        helper.assertTrue(Math.abs(lowSum - 1.0F) < 1.0E-4F, "plain octLow sum must be 1.0, got " + lowSum);
        helper.assertTrue(Math.abs(midSum - 1.0F) < 1.0E-4F, "plain octMid sum must be 1.0, got " + midSum);
        helper.assertTrue(Math.abs(highSum - 1.0F) < 1.0E-4F, "plain octHigh sum must be 1.0, got " + highSum);
        helper.assertTrue(frame.leeFactor > 0.99F, "plain leeFactor must be 1.0, got " + frame.leeFactor);
        helper.assertTrue(frame.edgeFactor < 0.01F, "plain edgeFactor must be ~0, got " + frame.edgeFactor);
        helper.assertTrue(frame.enclosure < 0.01F, "plain enclosure must be 0, got " + frame.enclosure);
        helper.assertTrue(Math.abs(frame.meanAbsorption - 0.78F) < 0.02F,
                "plain snow absorption must be 0.78, got " + frame.meanAbsorption);
        helper.assertTrue(frame.portalCutoffHz == AcousticFrame.MAX_PORTAL_CUTOFF_HZ,
                "outdoors portalCutoffHz must stay at max, got " + frame.portalCutoffHz);
        helper.assertTrue(frame.spotWeight == 0.0F && frame.spotMid == 0.0F && frame.spotHigh == 0.0F,
                "plain must have zero spot emitter");
        helper.assertTrue(!probe.lastBfsRan(), "BFS must be skipped outdoors");

        // Flying high above the plain must never push any band sum above 1.0
        probe.probe(plain, 0.5, 40.0, 0.5, 1.0F, 0.0F, frame);
        frame.sanitize();
        helper.assertTrue(bandSum(frame.octLow) <= 1.0001F && bandSum(frame.octHigh) <= 1.0001F,
                "high-altitude band sum must clamp <= 1.0");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void outdoorLeeAndDeepRavineContrast(GameTestHelper helper) {
        // Wall along Z at x = -3, height y = 1..5; wind blows toward +X (so upwind is -X, right into the wall).
        AcousticBlockReader.Grid wallScene = new AcousticBlockReader.Grid(-28, -2, -24, 57, 24, 49,
                0, AcousticMaterial.SNOW_WOOL);
        wallScene.fillBox(-4, 1, -6, -3, 5, 6, AcousticMaterial.STONE_BRICK);

        AcousticProbe probe = new AcousticProbe();
        AcousticFrame leeFrame = new AcousticFrame();
        AcousticFrame exposedFrame = new AcousticFrame();
        probe.probe(wallScene, 0.5, 1.6, 0.5, 1.0F, 0.0F, leeFrame);
        probe.probe(wallScene, -8.5, 1.6, 0.5, 1.0F, 0.0F, exposedFrame);

        // Deep ravine: 6 blocks wide along X (-2..3), 12 blocks deep (walls at y = 1..12)
        AcousticBlockReader.Grid ravine = new AcousticBlockReader.Grid(-24, -2, -24, 49, 24, 49,
                0, AcousticMaterial.STONE_BRICK);
        ravine.fillBox(-24, 1, -24, -3, 12, 24, AcousticMaterial.STONE_BRICK);
        ravine.fillBox(4, 1, -24, 24, 12, 24, AcousticMaterial.STONE_BRICK);
        ravine.fillBox(-2, 1, -24, 3, 12, -8, AcousticMaterial.STONE_BRICK);
        ravine.fillBox(-2, 1, 8, 3, 12, 24, AcousticMaterial.STONE_BRICK);

        AcousticFrame ravineFrame = new AcousticFrame();
        probe.probe(ravine, 0.5, 1.6, 0.5, 1.0F, 0.0F, ravineFrame);

        float ravineHorizHigh = ravineFrame.octHigh[AcousticFrame.FACE_EAST]
                + ravineFrame.octHigh[AcousticFrame.FACE_WEST]
                + ravineFrame.octHigh[AcousticFrame.FACE_NORTH]
                + ravineFrame.octHigh[AcousticFrame.FACE_SOUTH];
        FHMain.LOGGER.info("WEATHER_SOUND_PROBE lee={} exposedLee={} wallEdge={} ravineLee={} ravineUpHigh={} "
                        + "ravineHorizHigh={} ravineSpot={}",
                leeFrame.leeFactor, exposedFrame.leeFactor, leeFrame.edgeFactor,
                ravineFrame.leeFactor, ravineFrame.octHigh[AcousticFrame.FACE_UP],
                ravineHorizHigh, ravineFrame.spotWeight);

        helper.assertTrue(leeFrame.leeFactor < 0.15F, "behind upwind wall leeFactor must drop, got " + leeFrame.leeFactor);
        helper.assertTrue(exposedFrame.leeFactor > 0.85F, "upwind of wall must stay exposed, got " + exposedFrame.leeFactor);
        helper.assertTrue(leeFrame.edgeFactor > 0.15F, "near wall edgeFactor must be active, got " + leeFrame.edgeFactor);
        helper.assertTrue(bandSum(leeFrame.octLow) > 0.45F, "storm must still roar around/over lee wall");

        helper.assertTrue(ravineFrame.leeFactor < 0.10F, "ravine floor must be calm, got lee " + ravineFrame.leeFactor);
        helper.assertTrue(ravineFrame.octHigh[AcousticFrame.FACE_UP] > ravineHorizHigh,
                "ravine storm must dominate overhead (+Y), up=" + ravineFrame.octHigh[AcousticFrame.FACE_UP]
                        + " horiz=" + ravineHorizHigh);
        helper.assertTrue(ravineFrame.spotWeight == 0.0F,
                "open-sky ravine should render overhead in FOA without a low mono spot, got " + ravineFrame.spotWeight);

        // Isolated 1x1 spruce trunks directly upwind at 3, 6, 12, 18, 24 blocks must not switch off outdoor leeFactor.
        AcousticBlockReader.Grid trunksScene = new AcousticBlockReader.Grid(-28, -2, -16, 40, 16, 33,
                0, AcousticMaterial.SNOW_WOOL);
        int[] trunkDistances = {3, 6, 12, 18, 24};
        for (int dist : trunkDistances) {
            trunksScene.fillBox(-dist, 1, 0, -dist, 10, 0, AcousticMaterial.WOOD);
        }
        AcousticFrame trunksFrame = new AcousticFrame();
        probe.reset();
        probe.probe(trunksScene, 0.5, 1.6, 0.5, 1.0F, 0.0F, trunksFrame);
        FHMain.LOGGER.info("WEATHER_SOUND_PROBE isolatedTrunksLee={}", trunksFrame.leeFactor);
        helper.assertTrue(trunksFrame.leeFactor > 0.90F,
                "isolated 1x1 upwind tree trunks must not mute outdoor leeFactor, got " + trunksFrame.leeFactor);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void spruceLeafCanopyFoliageWithoutMutingSky(GameTestHelper helper) {
        SnowFaces faces = new SnowFaces(SnowFaces.DEFAULT_LEAF_POROSITY);
        AcousticMaterial.Cache materials = new AcousticMaterial.Cache();
        AcousticBlockReader.Grid forest = new AcousticBlockReader.Grid(-16, -2, -16, 33, 20, 33,
                0, AcousticMaterial.SNOW_WOOL, faces, materials);

        BlockState spruceLeaves = Blocks.SPRUCE_LEAVES.defaultBlockState();
        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                for (int y = 4; y <= 6; y++) {
                    forest.setBlockState(x, y, z, spruceLeaves);
                }
            }
        }

        AcousticProbe probe = new AcousticProbe();
        AcousticFrame frame = new AcousticFrame();
        probe.probe(forest, 0.5, 1.6, 0.5, 1.0F, 0.0F, frame);
        frame.sanitize();

        float lowSum = bandSum(frame.octLow);
        float highSum = bandSum(frame.octHigh);
        FHMain.LOGGER.info("WEATHER_SOUND_PROBE forest foliageGain={} dirY={} directOpen={} encl={} low={} high={}",
                frame.foliageGain, frame.foliageDirY, probe.lastDirectOpenShare(),
                frame.enclosure, lowSum, highSum);

        helper.assertTrue(frame.foliageGain > 0.45F, "spruce canopy must drive foliageGain, got " + frame.foliageGain);
        helper.assertTrue(frame.foliageDirY > 0.55F, "overhead canopy must point upward, got " + frame.foliageDirY);
        helper.assertTrue(probe.lastDirectOpenShare() > 0.75F,
                "leaves must not muffle sky openness, got " + probe.lastDirectOpenShare());
        helper.assertTrue(frame.enclosure < 0.25F, "leaves must not trigger indoor enclosure, got " + frame.enclosure);
        helper.assertTrue(lowSum > 0.75F && highSum < lowSum,
                "leaves must pass storm low energy while slightly softening highs: low=" + lowSum + " high=" + highSum);
        helper.assertTrue(!probe.lastBfsRan(), "under leaves must stay outdoors without running BFS");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void openVsClosedOneByOneTrapdoorWindowAndSpotConservation(GameTestHelper helper) {
        SnowFaces faces = new SnowFaces(SnowFaces.DEFAULT_LEAF_POROSITY);
        AcousticMaterial.Cache materials = new AcousticMaterial.Cache();
        AcousticBlockReader.Grid cabin = new AcousticBlockReader.Grid(-12, -2, -12, 25, 14, 25,
                0, AcousticMaterial.SNOW_WOOL, faces, materials);

        BlockState planks = Blocks.OAK_PLANKS.defaultBlockState();
        // 7x5x7 outer wooden cabin (interior x in [-2..2], y in [1..3], z in [-2..2], walls at +-3, roof at y=4)
        buildHollowCabin(cabin, -3, 0, -3, 3, 4, 3, planks);

        // Vertical trapdoor at (3, 2, 0) blocks the east window (open=true stands vertically flush against wall).
        BlockState closedShutter = Blocks.OAK_TRAPDOOR.defaultBlockState()
                .setValue(TrapDoorBlock.FACING, Direction.EAST)
                .setValue(TrapDoorBlock.OPEN, true)
                .setValue(TrapDoorBlock.HALF, Half.BOTTOM);
        // Horizontal trapdoor at (3, 2, 0) leaves ~75% of the 1x1 window open horizontally.
        BlockState openShutter = closedShutter.setValue(TrapDoorBlock.OPEN, false);

        AcousticProbe probe = new AcousticProbe();
        AcousticFrame closedFrame = new AcousticFrame();
        AcousticFrame openFrame = new AcousticFrame();

        cabin.setBlockState(3, 2, 0, closedShutter);
        probe.probe(cabin, 0.5, 2.5, 0.5, 1.0F, 0.0F, closedFrame);
        closedFrame.sanitize();
        boolean closedBfsFound = probe.lastBfsFound();

        cabin.setBlockState(3, 2, 0, openShutter);
        probe.probe(cabin, 0.5, 2.5, 0.5, 1.0F, 0.0F, openFrame);
        openFrame.sanitize();
        boolean openBfsFound = probe.lastBfsFound();
        float openDelta = probe.lastBfsDelta();

        float openEastMidTotal = openFrame.octMid[AcousticFrame.FACE_EAST] + openFrame.spotMid;
        float openEastHighTotal = openFrame.octHigh[AcousticFrame.FACE_EAST] + openFrame.spotHigh;
        float expectedSpotHiss = openFrame.portalGain * openFrame.spotShare();

        FHMain.LOGGER.info("WEATHER_SOUND_PROBE trapdoor closedEastHigh={} openEastHighTotal={} spotWeight={} "
                        + "spotMid={} spotHigh={} spotHiss={} spotX={} spotRadius={} portalDirX={} delta={}",
                closedFrame.octHigh[AcousticFrame.FACE_EAST], openEastHighTotal, openFrame.spotWeight,
                openFrame.spotMid, openFrame.spotHigh, openFrame.spotHiss,
                openFrame.spotX, openFrame.spotRadius, openFrame.portalDirX, openDelta);

        // Closed shutter checks
        helper.assertTrue(!closedBfsFound, "closed vertical trapdoor must block BFS");
        helper.assertTrue(closedFrame.spotWeight == 0.0F && closedFrame.spotMid == 0.0F && closedFrame.spotHigh == 0.0F,
                "closed trapdoor must have zero spot emitter");
        helper.assertTrue(bandSum(closedFrame.octLow) > bandSum(closedFrame.octMid)
                        && bandSum(closedFrame.octMid) > bandSum(closedFrame.octHigh),
                "closed wooden cabin must be bass-warm");

        // Open shutter checks
        helper.assertTrue(openBfsFound, "open 1x1 trapdoor must be found by BFS");
        helper.assertTrue(openDelta < 1.0E-4F, "straight 1x1 trapdoor must have zero diffraction excess, got " + openDelta);
        helper.assertTrue(openFrame.portalCutoffHz == AcousticFrame.MAX_PORTAL_CUTOFF_HZ,
                "open straight trapdoor must stay unmuffled at max cutoff, got " + openFrame.portalCutoffHz);
        helper.assertTrue(openFrame.portalDirX > 0.85F,
                "portalDir must point toward +X trapdoor, got " + openFrame.portalDirX);
        helper.assertTrue(openEastMidTotal > closedFrame.octMid[AcousticFrame.FACE_EAST] * 2.0F,
                "opening trapdoor must strongly boost +X mid energy");
        helper.assertTrue(openEastHighTotal > closedFrame.octHigh[AcousticFrame.FACE_EAST] * 4.0F,
                "opening trapdoor must strongly boost +X high energy");
        helper.assertTrue(openFrame.spotWeight > 0.5F,
                "narrow 1x1 open trapdoor must engage spot emitter, got " + openFrame.spotWeight);
        helper.assertTrue(openFrame.spotMid > 0.0F && openFrame.spotHigh > 0.0F,
                "spot emitter must receive non-zero mid and high energy");
        helper.assertTrue(Math.abs(openFrame.spotHiss - expectedSpotHiss) < 1.0E-5F,
                "spotHiss must equal portalGain * spotShare()");
        helper.assertTrue(openFrame.spotX > 2.0 && openFrame.spotX < 5.0,
                "spotX must anchor near the x=3 trapdoor, got " + openFrame.spotX);
        helper.assertTrue(openFrame.spotRadius >= AcousticFrame.MIN_SPOT_RADIUS
                        && openFrame.spotRadius <= AcousticFrame.MAX_SPOT_RADIUS,
                "spotRadius out of range: " + openFrame.spotRadius);

        // Energy conservation check: spotMid equals exact transferred share of the opening's mid energy.
        float spotShare = openFrame.spotShare();
        float expectedOctEastMidRatio = (1.0F - spotShare) / spotShare;
        float actualMidRatio = openFrame.octMid[AcousticFrame.FACE_EAST] / openFrame.spotMid;
        // octMid[FACE_EAST] >= (1 - spotShare) * apertureMid because wood wall transmission on +X stays in FOA.
        helper.assertTrue(actualMidRatio >= expectedOctEastMidRatio - 0.05F,
                "spot transfer must not double-count or over-subtract FOA mid energy, ratio=" + actualMidRatio);
        helper.assertTrue(bandSum(openFrame.octMid) + openFrame.spotMid <= 1.0001F
                        && bandSum(openFrame.octHigh) + openFrame.spotHigh <= 1.0001F,
                "combined FOA + spot band energy must remain conserved <= 1.0");

        // Opposite open windows (+X and -X) must keep both lobes separated without a biased spot emitter.
        AcousticBlockReader.Grid dualCabin = new AcousticBlockReader.Grid(-12, -2, -12, 25, 14, 25,
                0, AcousticMaterial.SNOW_WOOL, faces, materials);
        buildHollowCabin(dualCabin, -3, 0, -3, 3, 4, 3, planks);
        for (int z = -1; z <= 1; z++) {
            for (int y = 2; y <= 3; y++) {
                dualCabin.setSolid(3, y, z, AcousticMaterial.AIR_POROUS);
                dualCabin.setSolid(-3, y, z, AcousticMaterial.AIR_POROUS);
            }
        }
        AcousticFrame dualFrame = new AcousticFrame();
        probe.reset();
        probe.probe(dualCabin, 0.0, 2.5, 0.5, 1.0F, 0.0F, dualFrame);
        helper.assertTrue(dualFrame.spotWeight < 0.05F,
                "opposite windows (+X and -X) should cancel directional concentration and keep spotWeight ~0, got "
                        + dualFrame.spotWeight);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void straightDiagonalCaveMouthHasZeroDelta(GameTestHelper helper) {
        // Solid stone massif from (-6..16, 0..10, -6..16) with open sky where x + z >= 16.
        AcousticBlockReader.Grid massif = new AcousticBlockReader.Grid(-8, -2, -8, 28, 14, 28,
                0, AcousticMaterial.STONE_BRICK);
        massif.fillBox(-6, 1, -6, 16, 8, 16, AcousticMaterial.STONE_BRICK);
        // Carve outside cliff face for x + z >= 16
        for (int x = -6; x <= 16; x++) {
            for (int z = -6; z <= 16; z++) {
                if (x + z >= 16) {
                    for (int y = 1; y <= 8; y++) {
                        massif.setSolid(x, y, z, AcousticMaterial.AIR_POROUS);
                    }
                }
            }
        }
        // Carve a straight 3-wide 45-degree diagonal tunnel along x == z (|x - z| <= 1, y in 1..3)
        for (int x = -1; x <= 10; x++) {
            for (int z = -1; z <= 10; z++) {
                if (Math.abs(x - z) <= 1 && x + z >= -1) {
                    for (int y = 1; y <= 3; y++) {
                        massif.setSolid(x, y, z, AcousticMaterial.AIR_POROUS);
                    }
                }
            }
        }

        AcousticProbe probe = new AcousticProbe();
        AcousticFrame frame = new AcousticFrame();
        probe.probe(massif, 0.5, 2.5, 0.5, 1.0F, 0.0F, frame);
        frame.sanitize();

        FHMain.LOGGER.info("WEATHER_SOUND_PROBE diagonalCave found={} visited={} pathLen={} delta={} cutoff={} "
                        + "portalDir=({},{},{})",
                probe.lastBfsFound(), probe.lastBfsVisitedCount(), probe.lastBfsPathLength(),
                probe.lastBfsDelta(), frame.portalCutoffHz,
                frame.portalDirX, frame.portalDirY, frame.portalDirZ);

        helper.assertTrue(probe.lastBfsFound(), "straight diagonal cave mouth must be found by BFS");
        helper.assertTrue(probe.lastBfsDelta() < 1.0E-4F,
                "straight 45-degree diagonal cave mouth must have delta == 0.0, got " + probe.lastBfsDelta());
        helper.assertTrue(frame.portalCutoffHz == AcousticFrame.MAX_PORTAL_CUTOFF_HZ,
                "straight diagonal cave mouth must stay at max cutoff, got " + frame.portalCutoffHz);
        helper.assertTrue(frame.portalDirX > 0.55F && frame.portalDirZ > 0.55F,
                "diagonal cave portalDir must point along (+X, +Z), got ("
                        + frame.portalDirX + ", " + frame.portalDirZ + ")");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void bentTwentyBlockStoneCaveTunnelAndDeepSilence(GameTestHelper helper) {
        // 3x3 L-shaped stone tunnel:
        // Leg 1: x in [0..10], y in [1..3], z in [-1..1] (10 blocks East)
        // Leg 2: x in [8..10], y in [1..3], z in [1..11] (10 blocks South), opening to sky at z >= 12.
        AcousticBlockReader.Grid cave = new AcousticBlockReader.Grid(-6, -2, -6, 26, 14, 26,
                0, AcousticMaterial.STONE_BRICK);
        cave.fillBox(-5, 1, -5, 15, 8, 11, AcousticMaterial.STONE_BRICK);
        // Carve Leg 1
        cave.fillBox(-1, 1, -1, 10, 3, 1, AcousticMaterial.AIR_POROUS);
        // Carve Leg 2 out to sky at z = 12
        cave.fillBox(8, 1, 1, 10, 3, 12, AcousticMaterial.AIR_POROUS);

        AcousticProbe probe = new AcousticProbe();
        AcousticFrame bentFrame = new AcousticFrame();
        probe.probe(cave, 0.5, 2.5, 0.5, 1.0F, 0.0F, bentFrame);
        bentFrame.sanitize();

        FHMain.LOGGER.info("WEATHER_SOUND_PROBE bentCave found={} visited={} pathLen={} delta={} cutoff={} "
                        + "portalDir=({},{},{}) eastLow={} eastHigh={} alpha={}",
                probe.lastBfsFound(), probe.lastBfsVisitedCount(), probe.lastBfsPathLength(),
                probe.lastBfsDelta(), bentFrame.portalCutoffHz,
                bentFrame.portalDirX, bentFrame.portalDirY, bentFrame.portalDirZ,
                bentFrame.octLow[AcousticFrame.FACE_EAST], bentFrame.octHigh[AcousticFrame.FACE_EAST],
                bentFrame.meanAbsorption);

        helper.assertTrue(probe.lastBfsFound(), "20-block 3x3 bent cave must reach mouth via BFS");
        helper.assertTrue(probe.lastBfsVisitedCount() < AcousticProbe.BFS_MAX_VISITED,
                "20-block 3x3 bent cave must not hit 2048-cell BFS cap, visited=" + probe.lastBfsVisitedCount());
        helper.assertTrue(probe.lastBfsDelta() > 2.0F,
                "90-degree bent cave must have significant Euclidean excess delta > 2, got " + probe.lastBfsDelta());
        helper.assertTrue(bentFrame.portalCutoffHz < 400.0F,
                "90-degree bent cave must be heavily low-passed (< 400 Hz), got " + bentFrame.portalCutoffHz);
        helper.assertTrue(bentFrame.portalDirX > 0.75F,
                "bent cave portalDir must point down tunnel toward bend (+X), not through rock, got x="
                        + bentFrame.portalDirX + " z=" + bentFrame.portalDirZ);
        helper.assertTrue(bentFrame.octLow[AcousticFrame.FACE_EAST] > 0.01F
                        && bentFrame.octLow[AcousticFrame.FACE_EAST] > bentFrame.octHigh[AcousticFrame.FACE_EAST] * 10.0F,
                "bent cave must leak diffracted low rumble without highs");
        helper.assertTrue(bentFrame.meanAbsorption < 0.12F,
                "stone cave absorption must stay low (~0.06), got " + bentFrame.meanAbsorption);

        // Medium-depth sealed stone cavern (~20 blocks below surface) keeps palpable muffled volumetric low rumble.
        AcousticBlockReader.Grid midCave = new AcousticBlockReader.Grid(-26, -2, -26, 53, 28, 53,
                22, AcousticMaterial.STONE_BRICK);
        midCave.fillBox(-2, 1, -2, 2, 4, 2, AcousticMaterial.AIR_POROUS);
        AcousticFrame midFrame = new AcousticFrame();
        probe.reset();
        probe.probe(midCave, 0.5, 2.5, 0.5, 1.0F, 0.0F, midFrame);
        midFrame.sanitize();
        float midLow = bandSum(midFrame.octLow);
        float midHigh = bandSum(midFrame.octHigh);
        FHMain.LOGGER.info("WEATHER_SOUND_PROBE midDeepCave skyDepth={} low={} mid={} high={}",
                probe.lastSkyDepth(), midLow, bandSum(midFrame.octMid), midHigh);
        helper.assertTrue(!probe.lastBfsFound(), "sealed mid-depth cave must not find sky via BFS");
        helper.assertTrue(midLow > 0.03F && midLow < 0.16F,
                "20-block deep cave must keep muffled low rumble, got " + midLow);
        helper.assertTrue(midHigh == 0.0F, "20-block deep cave must have zero high energy, got " + midHigh);

        // Very deep sealed stone cavern (~48 blocks below surface) must fade smoothly to exact silence.
        AcousticBlockReader.Grid deepCave = new AcousticBlockReader.Grid(-26, -2, -26, 53, 56, 53,
                50, AcousticMaterial.STONE_BRICK);
        deepCave.fillBox(-2, 1, -2, 2, 4, 2, AcousticMaterial.AIR_POROUS);
        AcousticFrame deepFrame = new AcousticFrame();
        probe.reset();
        probe.probe(deepCave, 0.5, 2.5, 0.5, 1.0F, 0.0F, deepFrame);
        deepFrame.sanitize();
        FHMain.LOGGER.info("WEATHER_SOUND_PROBE veryDeepCave skyDepth={} low={} mid={} high={}",
                probe.lastSkyDepth(), bandSum(deepFrame.octLow), bandSum(deepFrame.octMid),
                bandSum(deepFrame.octHigh));
        helper.assertTrue(!probe.lastBfsFound(), "sealed very deep cave must not find sky");
        helper.assertTrue(bandSum(deepFrame.octLow) == 0.0F && bandSum(deepFrame.octMid) == 0.0F
                        && bandSum(deepFrame.octHigh) == 0.0F,
                "sealed 48-block deep cave must fade to exact silence");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void glassWindowVsWoodCabinVsThickStoneBunker(GameTestHelper helper) {
        SnowFaces faces = new SnowFaces(SnowFaces.DEFAULT_LEAF_POROSITY);
        AcousticMaterial.Cache materials = new AcousticMaterial.Cache();
        BlockState planks = Blocks.OAK_PLANKS.defaultBlockState();
        // Connected north-south glass pane forms a closed pane wall across the +X opening.
        BlockState glassPane = Blocks.GLASS_PANE.defaultBlockState()
                .setValue(CrossCollisionBlock.NORTH, true)
                .setValue(CrossCollisionBlock.SOUTH, true);

        // 1. Sealed 1-block wooden cabin
        AcousticBlockReader.Grid woodCabin = new AcousticBlockReader.Grid(-10, -2, -10, 21, 12, 21,
                0, AcousticMaterial.SNOW_WOOL, faces, materials);
        buildHollowCabin(woodCabin, -3, 0, -3, 3, 4, 3, planks);

        // 2. Wooden cabin with a 3x2 glass pane window on the +X wall
        AcousticBlockReader.Grid glassCabin = new AcousticBlockReader.Grid(-10, -2, -10, 21, 12, 21,
                0, AcousticMaterial.SNOW_WOOL, faces, materials);
        buildHollowCabin(glassCabin, -3, 0, -3, 3, 4, 3, planks);
        for (int z = -1; z <= 1; z++) {
            for (int y = 2; y <= 3; y++) {
                glassCabin.setBlockState(3, y, z, glassPane);
            }
        }

        // 3. 3-block-thick stone bunker
        AcousticBlockReader.Grid stoneBunker = new AcousticBlockReader.Grid(-12, -2, -12, 25, 14, 25,
                0, AcousticMaterial.SNOW_WOOL, faces, materials);
        stoneBunker.fillBox(-6, 0, -6, 6, 7, 6, AcousticMaterial.STONE_BRICK);
        stoneBunker.fillBox(-2, 1, -2, 2, 3, 2, AcousticMaterial.AIR_POROUS);

        AcousticProbe probe = new AcousticProbe();
        AcousticFrame woodFrame = new AcousticFrame();
        AcousticFrame glassFrame = new AcousticFrame();
        AcousticFrame bunkerFrame = new AcousticFrame();

        probe.probe(woodCabin, 0.5, 2.5, 0.5, 1.0F, 0.0F, woodFrame);
        probe.probe(glassCabin, 0.5, 2.5, 0.5, 1.0F, 0.0F, glassFrame);
        probe.probe(stoneBunker, 0.5, 2.5, 0.5, 1.0F, 0.0F, bunkerFrame);

        FHMain.LOGGER.info("WEATHER_SOUND_PROBE materials woodLow={} woodEastHigh={} glassEastHigh={} "
                        + "windowHiss={} windowDirX={} bunkerLow={}",
                bandSum(woodFrame.octLow), woodFrame.octHigh[AcousticFrame.FACE_EAST],
                glassFrame.octHigh[AcousticFrame.FACE_EAST], glassFrame.windowHissGain,
                glassFrame.windowHissDirX, bandSum(bunkerFrame.octLow));

        helper.assertTrue(bandSum(woodFrame.octLow) > 0.20F, "wood cabin must keep warm bass transmission");
        helper.assertTrue(woodFrame.windowHissGain == 0.0F, "wood cabin without glass must have zero windowHiss");

        helper.assertTrue(glassFrame.octHigh[AcousticFrame.FACE_EAST] > woodFrame.octHigh[AcousticFrame.FACE_EAST] * 2.0F,
                "glass window must transmit distinctly brighter highs than wood");
        helper.assertTrue(glassFrame.windowHissGain > 0.15F && glassFrame.windowHissDirX > 0.6F,
                "glass window must localize windowHiss toward +X, gain=" + glassFrame.windowHissGain
                        + " dirX=" + glassFrame.windowHissDirX);

        float woodLow = bandSum(woodFrame.octLow);
        float bunkerLow = bandSum(bunkerFrame.octLow);
        float bunkerHigh = bandSum(bunkerFrame.octHigh);
        helper.assertTrue(bunkerLow > 0.08F && bunkerLow < woodLow,
                "surface stone bunker must keep muffled volumetric low rumble quieter than wood: bunker="
                        + bunkerLow + " wood=" + woodLow);
        helper.assertTrue(bunkerHigh < 0.005F,
                "3-block-thick stone bunker must block high frequencies, got " + bunkerHigh);
        helper.assertTrue(bunkerFrame.enclosure > 0.99F && bunkerFrame.meanAbsorption < 0.10F,
                "stone bunker must report full enclosure and low stone absorption");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void fencesAndIronBarsAllowPorousPassage(GameTestHelper helper) {
        SnowFaces faces = new SnowFaces(SnowFaces.DEFAULT_LEAF_POROSITY);
        AcousticMaterial.Cache materials = new AcousticMaterial.Cache();
        BlockState planks = Blocks.OAK_PLANKS.defaultBlockState();
        BlockState fence = Blocks.OAK_FENCE.defaultBlockState()
                .setValue(CrossCollisionBlock.NORTH, true)
                .setValue(CrossCollisionBlock.SOUTH, true);
        BlockState bars = Blocks.IRON_BARS.defaultBlockState()
                .setValue(CrossCollisionBlock.NORTH, true)
                .setValue(CrossCollisionBlock.SOUTH, true);

        AcousticBlockReader.Grid solidCabin = new AcousticBlockReader.Grid(-10, -2, -10, 21, 12, 21,
                0, AcousticMaterial.SNOW_WOOL, faces, materials);
        buildHollowCabin(solidCabin, -3, 0, -3, 3, 4, 3, planks);

        AcousticBlockReader.Grid fenceCabin = new AcousticBlockReader.Grid(-10, -2, -10, 21, 12, 21,
                0, AcousticMaterial.SNOW_WOOL, faces, materials);
        buildHollowCabin(fenceCabin, -3, 0, -3, 3, 4, 3, planks);
        for (int z = -1; z <= 1; z++) {
            for (int y = 2; y <= 3; y++) {
                fenceCabin.setBlockState(3, y, z, fence);
            }
        }

        AcousticBlockReader.Grid barsCabin = new AcousticBlockReader.Grid(-10, -2, -10, 21, 12, 21,
                0, AcousticMaterial.SNOW_WOOL, faces, materials);
        buildHollowCabin(barsCabin, -3, 0, -3, 3, 4, 3, planks);
        for (int z = -1; z <= 1; z++) {
            for (int y = 2; y <= 3; y++) {
                barsCabin.setBlockState(3, y, z, bars);
            }
        }

        AcousticProbe probe = new AcousticProbe();
        AcousticFrame solidFrame = new AcousticFrame();
        AcousticFrame fenceFrame = new AcousticFrame();
        AcousticFrame barsFrame = new AcousticFrame();

        probe.probe(solidCabin, 0.5, 2.5, 0.5, 1.0F, 0.0F, solidFrame);
        probe.probe(fenceCabin, 0.5, 2.5, 0.5, 1.0F, 0.0F, fenceFrame);
        probe.probe(barsCabin, 0.5, 2.5, 0.5, 1.0F, 0.0F, barsFrame);

        float solidEastHigh = solidFrame.octHigh[AcousticFrame.FACE_EAST];
        float fenceEastHigh = fenceFrame.octHigh[AcousticFrame.FACE_EAST] + fenceFrame.spotHigh;
        float barsEastHigh = barsFrame.octHigh[AcousticFrame.FACE_EAST] + barsFrame.spotHigh;
        FHMain.LOGGER.info("WEATHER_SOUND_PROBE porous solidEastHigh={} fenceEastHigh={} barsEastHigh={}",
                solidEastHigh, fenceEastHigh, barsEastHigh);

        helper.assertTrue(fenceEastHigh > solidEastHigh * 4.0F,
                "fence window must pass porous storm highs, got " + fenceEastHigh + " vs solid " + solidEastHigh);
        helper.assertTrue(barsEastHigh > solidEastHigh * 4.0F,
                "iron bars window must pass porous storm highs, got " + barsEastHigh + " vs solid " + solidEastHigh);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void bfsThrottlingAndClientReaderOnRealLevel(GameTestHelper helper) {
        // 1. Verify material classification covers every category cleanly
        AcousticMaterial.Cache cache = new AcousticMaterial.Cache();
        helper.assertTrue(cache.materialOf(Blocks.AIR.defaultBlockState()) == AcousticMaterial.AIR_POROUS, "air");
        helper.assertTrue(cache.materialOf(Blocks.SPRUCE_LEAVES.defaultBlockState()) == AcousticMaterial.LEAVES, "leaves");
        helper.assertTrue(cache.materialOf(Blocks.GLASS_PANE.defaultBlockState()) == AcousticMaterial.GLASS_ICE, "glass pane");
        helper.assertTrue(cache.materialOf(Blocks.ICE.defaultBlockState()) == AcousticMaterial.GLASS_ICE, "ice");
        helper.assertTrue(cache.materialOf(Blocks.OAK_PLANKS.defaultBlockState()) == AcousticMaterial.WOOD, "wood");
        helper.assertTrue(cache.materialOf(Blocks.STONE.defaultBlockState()) == AcousticMaterial.STONE_BRICK, "stone");
        helper.assertTrue(cache.materialOf(Blocks.SNOW_BLOCK.defaultBlockState()) == AcousticMaterial.SNOW_WOOL, "snow");
        helper.assertTrue(cache.materialOf(Blocks.WHITE_WOOL.defaultBlockState()) == AcousticMaterial.SNOW_WOOL, "wool");
        helper.assertTrue(cache.materialOf(Blocks.DIRT.defaultBlockState()) == AcousticMaterial.DIRT, "dirt");
        helper.assertTrue(cache.materialOf(Blocks.WATER.defaultBlockState()) == AcousticMaterial.WATER, "water");

        // 2. Verify BFS 5 Hz throttling & immediate triggers
        AcousticBlockReader.Grid cabin = new AcousticBlockReader.Grid(-10, -2, -10, 21, 12, 21,
                0, AcousticMaterial.SNOW_WOOL);
        cabin.fillBox(-3, 0, -3, 3, 4, 3, AcousticMaterial.WOOD);
        cabin.fillBox(-2, 1, -2, 2, 3, 2, AcousticMaterial.AIR_POROUS);
        cabin.setSolid(3, 2, 0, AcousticMaterial.AIR_POROUS);

        AcousticProbe probe = new AcousticProbe();
        AcousticFrame frame = new AcousticFrame();
        probe.probe(cabin, 0.5, 2.5, 0.5, 1.0F, 0.0F, 10, false, frame);
        helper.assertTrue(probe.lastBfsRan(), "initial sheltered probe must run BFS");
        probe.probe(cabin, 0.6, 2.5, 0.5, 1.0F, 0.0F, 11, false, frame);
        helper.assertTrue(!probe.lastBfsRan(), "same-voxel probe 1 tick later must reuse cached BFS");
        probe.probe(cabin, 0.6, 2.5, 0.5, 1.0F, 0.0F, 12, true, frame);
        helper.assertTrue(probe.lastBfsRan(), "forceImmediate must re-run BFS immediately");
        probe.probe(cabin, 1.4, 2.5, 0.5, 1.0F, 0.0F, 13, false, frame);
        helper.assertTrue(probe.lastBfsRan(), "voxel jump must re-run BFS immediately");
        probe.probe(cabin, 1.4, 2.5, 0.5, 1.0F, 0.0F, 17, false, frame);
        helper.assertTrue(probe.lastBfsRan(), "4 ticks elapsed must re-run throttled BFS");

        // 3. Verify ClientAcousticBlockReader on real GameTest ServerLevel chunks above the world surface
        BlockPos base = helper.absolutePos(new BlockPos(2, 2, 2));
        int surfaceY = helper.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, base.getX(), base.getZ());
        int testY = Math.max(base.getY(), surfaceY + 1);
        BlockPos origin = new BlockPos(base.getX(), testY, base.getZ());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                helper.getLevel().setBlock(origin.offset(dx, 3, dz), Blocks.SPRUCE_LEAVES.defaultBlockState(), 3);
            }
        }
        ClientAcousticBlockReader liveReader = new ClientAcousticBlockReader();
        liveReader.beginProbe(helper.getLevel(), origin.getX(), origin.getZ());
        try {
            LevelChunk centerChunk = helper.getLevel().getChunk(origin.getX() >> 4, origin.getZ() >> 4);
            int serverHeight = liveReader.noLeavesHeightAt(origin.getX(), origin.getZ());
            int clientFallbackHeight = liveReader.noLeavesHeightFromMotionBlocking(
                    centerChunk, origin.getX() & 15, origin.getZ() & 15);
            helper.assertTrue(clientFallbackHeight == serverHeight,
                    "client MOTION_BLOCKING leaf-peeling fallback must match MOTION_BLOCKING_NO_LEAVES: fallback="
                            + clientFallbackHeight + " server=" + serverHeight);

            probe.reset();
            probe.probe(liveReader, origin.getX() + 0.5, origin.getY() + 0.6, origin.getZ() + 0.5,
                    1.0F, 0.0F, frame);
            frame.sanitize();
            helper.assertTrue(frame.foliageGain > 0.05F,
                    "live reader must detect placed spruce leaves, got foliageGain=" + frame.foliageGain);
            helper.assertTrue(probe.lastDirectOpenShare() > 0.5F,
                    "live reader must keep sky open beneath spruce leaves, got " + probe.lastDirectOpenShare());
        } finally {
            liveReader.endProbe();
        }

        // Verify a solid roof with leaves above it reports the roof top (not leaves, and not minBuildHeight).
        int roofX = origin.getX() + 6;
        int roofZ = origin.getZ();
        int roofSurfaceY = helper.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, roofX, roofZ);
        BlockPos roofCenter = new BlockPos(roofX, Math.max(origin.getY(), roofSurfaceY + 1), roofZ);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                helper.getLevel().setBlock(roofCenter.offset(dx, 2, dz), Blocks.OAK_PLANKS.defaultBlockState(), 3);
                helper.getLevel().setBlock(roofCenter.offset(dx, 4, dz), Blocks.SPRUCE_LEAVES.defaultBlockState(), 3);
            }
        }
        liveReader.beginProbe(helper.getLevel(), roofCenter.getX(), roofCenter.getZ());
        try {
            int roofHeight = liveReader.noLeavesHeightAt(roofCenter.getX(), roofCenter.getZ());
            int expectedRoofHeight = roofCenter.getY() + 3;
            helper.assertTrue(roofHeight == expectedRoofHeight,
                    "live reader must peel leaves down to solid oak roof top " + expectedRoofHeight
                            + ", got " + roofHeight);
            // Second read in the same probe must hit the 51x51 per-probe height cache identically.
            helper.assertTrue(liveReader.noLeavesHeightAt(roofCenter.getX(), roofCenter.getZ()) == expectedRoofHeight,
                    "cached height lookup must match initial value");
        } finally {
            liveReader.endProbe();
            liveReader.clearStateCaches();
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void doorwayTransitionFadesPortalSmoothlyAcrossThreshold(GameTestHelper helper) {
        // Cabin with an open 2-wide, 3-tall doorway on +X (x = 3, y = 1..3, z = -1..0).
        AcousticBlockReader.Grid cabin = new AcousticBlockReader.Grid(-12, -2, -12, 28, 12, 25,
                0, AcousticMaterial.SNOW_WOOL);
        cabin.fillBox(-3, 0, -3, 3, 4, 3, AcousticMaterial.WOOD);
        cabin.fillBox(-2, 1, -2, 2, 3, 2, AcousticMaterial.AIR_POROUS);
        cabin.fillBox(3, 1, -1, 3, 3, 0, AcousticMaterial.AIR_POROUS);

        AcousticProbe probe = new AcousticProbe();
        AcousticFrame frame = new AcousticFrame();

        float previousPortalGain = -1.0F;
        float maxThresholdJump = 0.0F;
        boolean sawBelowThreshold = false;
        boolean sawAboveThreshold = false;
        float maxPortalNearThreshold = 0.0F;

        for (int step = 0; step <= 24; step++) {
            double eyeX = 0.5 + step * 0.25;
            probe.probe(cabin, eyeX, 2.2, 0.0, 1.0F, 0.0F, step, true, frame);
            frame.sanitize();
            float openShare = probe.lastDirectOpenShare();
            if (openShare < AcousticProbe.BFS_TRIGGER_OPEN_SHARE) {
                sawBelowThreshold = true;
                if (openShare >= 0.30F) {
                    maxPortalNearThreshold = Math.max(maxPortalNearThreshold, frame.portalGain);
                }
            } else {
                sawAboveThreshold = true;
                helper.assertTrue(frame.portalGain == 0.0F,
                        "outdoors (openShare=" + openShare + ") must have portalGain == 0, got " + frame.portalGain);
                helper.assertTrue(frame.portalCutoffHz == AcousticFrame.MAX_PORTAL_CUTOFF_HZ,
                        "outdoors must keep portalCutoffHz at max, got " + frame.portalCutoffHz);
            }
            if (previousPortalGain >= 0.0F && openShare >= 0.22F && openShare <= 0.45F) {
                maxThresholdJump = Math.max(maxThresholdJump, Math.abs(frame.portalGain - previousPortalGain));
            }
            previousPortalGain = frame.portalGain;
        }

        FHMain.LOGGER.info("WEATHER_SOUND_PROBE doorwayWalk maxThresholdJump={} maxPortalNearThreshold={}",
                maxThresholdJump, maxPortalNearThreshold);
        helper.assertTrue(sawBelowThreshold && sawAboveThreshold,
                "doorway walk must cross the 0.35 indoor/outdoor threshold");
        helper.assertTrue(maxPortalNearThreshold < 0.12F,
                "portalGain near 0.30..0.35 must already be faded near 0, got " + maxPortalNearThreshold);
        helper.assertTrue(maxThresholdJump < 0.15F,
                "portalGain must not jump abruptly across doorway threshold, maxJump=" + maxThresholdJump);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void probeZeroAllocationAndTimingBudget(GameTestHelper helper) {
        // Bent stone cave exercises both 32-ray DDA and 2048-cell BFS with string-pulling.
        AcousticBlockReader.Grid cave = new AcousticBlockReader.Grid(-6, -2, -6, 26, 14, 26,
                0, AcousticMaterial.STONE_BRICK);
        cave.fillBox(-5, 1, -5, 15, 8, 11, AcousticMaterial.STONE_BRICK);
        cave.fillBox(-1, 1, -1, 10, 3, 1, AcousticMaterial.AIR_POROUS);
        cave.fillBox(8, 1, 1, 10, 3, 12, AcousticMaterial.AIR_POROUS);

        AcousticProbe probe = new AcousticProbe();
        AcousticFrame frame = new AcousticFrame();

        // Warmup JIT and caches
        for (int i = 0; i < 40; i++) {
            probe.probe(cave, 0.5, 2.5, 0.5, 1.0F, 0.0F, i, true, frame);
            frame.sanitize();
        }

        int iterations = 200;
        long beforeBytes = allocatedBytes();
        long startNanos = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            probe.probe(cave, 0.5, 2.5, 0.5, 1.0F, 0.0F, i, true, frame);
            frame.sanitize();
        }
        long elapsedNanos = System.nanoTime() - startNanos;
        long afterBytes = allocatedBytes();
        long allocated = beforeBytes >= 0L && afterBytes >= 0L ? (afterBytes - beforeBytes) : -1L;
        double avgMicros = (elapsedNanos / (double) iterations) / 1000.0;

        // Also check ClientAcousticBlockReader on real LevelChunks using a pre-cached ChunkLookup so
        // ServerChunkCache.getChunkNow's server-only allocation does not mask reader allocations.
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        CachedGridChunkLookup cachedLookup = new CachedGridChunkLookup(
                helper.getLevel(), origin.getX() >> 4, origin.getZ() >> 4);
        ClientAcousticBlockReader liveReader = new ClientAcousticBlockReader();
        runLiveProbes(liveReader, cachedLookup, probe, frame, origin.getX(), origin.getY(), origin.getZ(), 100);
        for (int r = 0; r < 8; r++) {
            allocatedBytes();
        }
        long liveBefore = allocatedBytes();
        runLiveProbes(liveReader, cachedLookup, probe, frame, origin.getX(), origin.getY(), origin.getZ(), 100);
        long liveAfter = allocatedBytes();
        long liveAllocated = liveBefore >= 0L && liveAfter >= 0L ? (liveAfter - liveBefore) : -1L;

        FHMain.LOGGER.info("WEATHER_SOUND_PROBE perf bentCaveAvgUs={} bentCaveAllocB={} liveReaderAllocB={}",
                String.format(Locale.ROOT, "%.1f", avgMicros), allocated, liveAllocated);

        if (allocated >= 0L) {
            helper.assertTrue(allocated == 0L,
                    "AcousticProbe must allocate 0 B per probe (forced BFS), got " + allocated + " B");
        }
        if (liveAllocated >= 0L) {
            helper.assertTrue(liveAllocated == 0L,
                    "ClientAcousticBlockReader + AcousticProbe must allocate 0 B per probe, got "
                            + liveAllocated + " B");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void largeExpandingTunnelTransitionsSmoothlyWithoutBfsOrRayCliffs(GameTestHelper helper) {
        AcousticBlockReader.Grid tunnel = new AcousticBlockReader.Grid(-60, -2, -26, 80, 38, 53,
                0, AcousticMaterial.SNOW_WOOL);
        // Stone hillside starting at x = 0 toward -X with a 17-wide x 10-tall bore carved through it.
        tunnel.fillBox(-60, 1, -26, 0, 30, 26, AcousticMaterial.STONE_BRICK);
        tunnel.fillBox(-55, 1, -8, 0, 10, 8, AcousticMaterial.AIR_POROUS);

        AcousticProbe probe = new AcousticProbe();
        AcousticFrame frame = new AcousticFrame();
        float prevLow = 0.0F;
        float prevTotalMid = 0.0F;
        float prevSpotWeight = 0.0F;
        float maxStepLow = 0.0F;
        float maxStepTotalMid = 0.0F;
        float maxDeepStepLow = 0.0F;
        float maxDeepStepTotalMid = 0.0F;
        float maxDeepStepSpot = 0.0F;
        float mouthMid = 0.0F;
        float deepLow = 0.0F;
        float deepMid = 0.0F;
        boolean hasPrev = false;

        for (int x = -4; x >= -32; x--) {
            probe.probe(tunnel, x + 0.5, 2.62, 0.5, 1.0F, 0.0F, frame);
            frame.sanitize();
            float low = bandSum(frame.octLow);
            float totalMid = bandSum(frame.octMid) + frame.spotMid;
            if (x == -4) {
                mouthMid = totalMid;
            }
            if (x == -30) {
                deepLow = low;
                deepMid = totalMid;
            }
            if (hasPrev) {
                float dLow = Math.abs(low - prevLow);
                float dMid = Math.abs(totalMid - prevTotalMid);
                float dSpot = Math.abs(frame.spotWeight - prevSpotWeight);
                maxStepLow = Math.max(maxStepLow, dLow);
                maxStepTotalMid = Math.max(maxStepTotalMid, dMid);
                if (x <= -9) {
                    maxDeepStepLow = Math.max(maxDeepStepLow, dLow);
                    maxDeepStepTotalMid = Math.max(maxDeepStepTotalMid, dMid);
                    maxDeepStepSpot = Math.max(maxDeepStepSpot, dSpot);
                }
            }
            prevLow = low;
            prevTotalMid = totalMid;
            prevSpotWeight = frame.spotWeight;
            hasPrev = true;
        }

        FHMain.LOGGER.info("WEATHER_SOUND_PROBE largeTunnel mouthMid={} deepLow={} deepMid={} "
                        + "maxStepLow={} maxStepTotalMid={} deepMaxStepLow={} deepMaxStepMid={} deepMaxStepSpot={}",
                mouthMid, deepLow, deepMid, maxStepLow, maxStepTotalMid,
                maxDeepStepLow, maxDeepStepTotalMid, maxDeepStepSpot);

        helper.assertTrue(mouthMid > 0.15F, "near large tunnel mouth must remain windy, got mouthMid=" + mouthMid);
        helper.assertTrue(deepMid < 0.02F && deepLow > 0.01F,
                "deep inside large tunnel must transition to muffled low rumble, deepLow=" + deepLow
                        + " deepMid=" + deepMid);
        helper.assertTrue(maxStepLow < 0.12F, "large tunnel 1-block octLow step too abrupt: " + maxStepLow);
        helper.assertTrue(maxStepTotalMid < 0.12F,
                "large tunnel 1-block totalMid step too abrupt: " + maxStepTotalMid);
        helper.assertTrue(maxDeepStepLow < 0.10F,
                "deep large tunnel BFS/ray handoff octLow step too abrupt: " + maxDeepStepLow);
        helper.assertTrue(maxDeepStepTotalMid < 0.06F,
                "deep large tunnel BFS/ray handoff totalMid step too abrupt: " + maxDeepStepTotalMid);
        helper.assertTrue(maxDeepStepSpot < 0.25F,
                "deep large tunnel BFS/ray handoff spotWeight step too abrupt: " + maxDeepStepSpot);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 20)
    public static void cabinHoleGlassAndBunkerFoliageContinuity(GameTestHelper helper) {
        SnowFaces faces = new SnowFaces(SnowFaces.DEFAULT_LEAF_POROSITY);
        AcousticMaterial.Cache materials = new AcousticMaterial.Cache();
        AcousticBlockReader.Grid grid = new AcousticBlockReader.Grid(-16, -2, -16, 33, 18, 33,
                0, AcousticMaterial.SNOW_WOOL, faces, materials);

        BlockState spruceLeaves = Blocks.SPRUCE_LEAVES.defaultBlockState();
        for (int x = 6; x <= 10; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = 2; y <= 7; y++) {
                    grid.setBlockState(x, y, z, spruceLeaves);
                }
            }
        }

        buildHollowCabin(grid, -3, 0, -4, 3, 4, 4, Blocks.OAK_PLANKS.defaultBlockState());
        grid.setSolid(3, 1, 0, AcousticMaterial.AIR_POROUS);
        grid.setSolid(3, 2, 0, AcousticMaterial.AIR_POROUS);

        AcousticProbe probe = new AcousticProbe();
        AcousticFrame frame = new AcousticFrame();

        probe.probe(grid, 1.5, 1.6, 0.5, 1.0F, 0.0F, frame);
        frame.sanitize();
        float woodFront = frame.foliageGain;

        probe.probe(grid, 1.5, 1.6, 1.5, 1.0F, 0.0F, frame);
        frame.sanitize();
        float woodSide = frame.foliageGain;

        grid.setBlockState(3, 1, 0, Blocks.GLASS.defaultBlockState());
        grid.setBlockState(3, 2, 0, Blocks.GLASS.defaultBlockState());
        probe.reset();
        probe.probe(grid, 1.5, 1.6, 0.5, 1.0F, 0.0F, frame);
        frame.sanitize();
        float glassFront = frame.foliageGain;

        AcousticBlockReader.Grid bunker = new AcousticBlockReader.Grid(-16, -2, -16, 33, 18, 33,
                0, AcousticMaterial.SNOW_WOOL, faces, materials);
        for (int x = 6; x <= 10; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = 2; y <= 7; y++) {
                    bunker.setBlockState(x, y, z, spruceLeaves);
                }
            }
        }
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (int x = -4; x <= 3; x++) {
            for (int y = 0; y <= 5; y++) {
                for (int z = -5; z <= 5; z++) {
                    boolean interior = x >= -2 && x <= 1 && y >= 1 && y <= 3 && z >= -3 && z <= 3;
                    if (interior) {
                        bunker.setSolid(x, y, z, AcousticMaterial.AIR_POROUS);
                    } else {
                        bunker.setBlockState(x, y, z, stone);
                    }
                }
            }
        }
        bunker.setSolid(2, 1, 0, AcousticMaterial.AIR_POROUS);
        bunker.setSolid(2, 2, 0, AcousticMaterial.AIR_POROUS);
        bunker.setSolid(3, 1, 0, AcousticMaterial.AIR_POROUS);
        bunker.setSolid(3, 2, 0, AcousticMaterial.AIR_POROUS);

        probe.reset();
        probe.probe(bunker, 0.5, 1.6, 1.5, 1.0F, 0.0F, frame);
        frame.sanitize();
        float stoneHoleSide = frame.foliageGain;

        probe.probe(bunker, 0.5, 1.6, 2.5, 1.0F, 0.0F, frame);
        frame.sanitize();
        float stoneHoleFarSide = frame.foliageGain;

        bunker.setBlockState(2, 1, 0, stone);
        bunker.setBlockState(2, 2, 0, stone);
        bunker.setBlockState(3, 1, 0, stone);
        bunker.setBlockState(3, 2, 0, stone);
        probe.reset();
        probe.probe(bunker, 0.5, 1.6, 1.5, 1.0F, 0.0F, frame);
        frame.sanitize();
        float stoneSealed = frame.foliageGain;

        FHMain.LOGGER.info("WEATHER_SOUND_PROBE foliageContinuity woodFront={} woodSide={} glassFront={} "
                        + "stoneHoleSide={} stoneHoleFarSide={} stoneSealed={}",
                woodFront, woodSide, glassFront, stoneHoleSide, stoneHoleFarSide, stoneSealed);

        helper.assertTrue(woodFront > 0.08F,
                "facing open cabin hole toward tree must produce foliageGain, got " + woodFront);
        helper.assertTrue(woodSide > 0.04F && woodSide < woodFront,
                "stepping 1 block sideways from cabin hole must soften rather than drop foliage to zero: "
                        + "woodFront=" + woodFront + " woodSide=" + woodSide);
        helper.assertTrue(glassFront > 0.04F && glassFront < woodFront,
                "glass window facing tree must transmit softened foliage: glassFront=" + glassFront
                        + " woodFront=" + woodFront);
        helper.assertTrue(stoneHoleSide > 0.02F && stoneHoleFarSide < stoneHoleSide,
                "stepping sideways from open hole in thick stone wall must diffract and fade smoothly: "
                        + "side=" + stoneHoleSide + " farSide=" + stoneHoleFarSide);
        helper.assertTrue(stoneSealed == 0.0F,
                "sealed thick stone bunker must block exterior foliage completely, got " + stoneSealed);
        helper.succeed();
    }

    private static void runLiveProbes(ClientAcousticBlockReader reader, SnowFieldReader.ChunkLookup lookup,
            AcousticProbe probe, AcousticFrame frame, int originX, int originY, int originZ, int iterations) {
        double eyeX = originX + 0.5;
        double eyeY = originY + 1.6;
        double eyeZ = originZ + 0.5;
        for (int i = 0; i < iterations; i++) {
            reader.beginProbe(lookup, originX, originZ);
            probe.probe(reader, eyeX, eyeY, eyeZ, 1.0F, 0.0F, i, true, frame);
            reader.endProbe();
        }
    }

    private static void buildHollowCabin(AcousticBlockReader.Grid grid,
            int x0, int y0, int z0, int x1, int y1, int z1, BlockState wallState) {
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    boolean shell = x == x0 || x == x1 || y == y0 || y == y1 || z == z0 || z == z1;
                    if (shell) {
                        grid.setBlockState(x, y, z, wallState);
                    } else {
                        grid.setSolid(x, y, z, AcousticMaterial.AIR_POROUS);
                    }
                }
            }
        }
    }

    private static float bandSum(float[] band) {
        float sum = 0.0F;
        for (int face = 0; face < AcousticFrame.OCT_FACE_COUNT; face++) {
            sum += band[face];
        }
        return sum;
    }

    private static ThreadMXBean findAllocationCounter() {
        java.lang.management.ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        if (bean instanceof ThreadMXBean sunBean && sunBean.isThreadAllocatedMemorySupported()) {
            sunBean.setThreadAllocatedMemoryEnabled(true);
            return sunBean;
        }
        return null;
    }

    private static long allocatedBytes() {
        return ALLOCATION_COUNTER != null ? ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() : -1L;
    }

    /**
     * Zero-allocation pre-cached 5x5 chunk lookup over a live {@link Level}, matching {@code SnowFieldReaderGameTests}.
     */
    private static final class CachedGridChunkLookup implements SnowFieldReader.ChunkLookup {
        private static final int RADIUS = 2;
        private static final int DIAMETER = RADIUS * 2 + 1;

        private final int originX;
        private final int originZ;
        private final int minY;
        private final int maxY;
        private final LevelChunk[] chunks = new LevelChunk[DIAMETER * DIAMETER];

        private CachedGridChunkLookup(Level level, int centerChunkX, int centerChunkZ) {
            this.originX = centerChunkX - RADIUS;
            this.originZ = centerChunkZ - RADIUS;
            this.minY = level.getMinBuildHeight();
            this.maxY = level.getMaxBuildHeight();
            for (int dz = 0; dz < DIAMETER; dz++) {
                for (int dx = 0; dx < DIAMETER; dx++) {
                    chunks[dz * DIAMETER + dx] = level.getChunkSource().getChunkNow(originX + dx, originZ + dz);
                }
            }
        }

        @Nullable
        @Override
        public LevelChunk loadedChunk(int chunkX, int chunkZ) {
            int dx = chunkX - originX;
            int dz = chunkZ - originZ;
            if (dx >= 0 && dx < DIAMETER && dz >= 0 && dz < DIAMETER) {
                return chunks[dz * DIAMETER + dx];
            }
            return null;
        }

        @Override
        public int minBuildHeight() {
            return minY;
        }

        @Override
        public int maxBuildHeight() {
            return maxY;
        }
    }
}
