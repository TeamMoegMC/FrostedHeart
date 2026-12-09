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

package com.teammoeg.frostedheart.content.climate.render.fog;

/**
 * The math and shared constants of the snowfall smoothed terrain and lee map, which snow_smooth_build.fsh,
 * snow_lee_build.fsh, snow_lee.glsl and snow_flake_update.fsh repeat on the GPU, so that GameTests can check them
 * without an OpenGL context.
 * <p>
 * The no-leaves heights H of FarHeights are first smoothed on a coarser 512 by 512 grid (2 blocks per texel) with a
 * normalized separable Gaussian of sigma = 16 blocks over known columns, yielding a macro terrain surface S that the
 * wind follows. The wind-aligned 1024 by 1024 scan then runs in two channels up to REACH = 256 blocks upwind at slope
 * c = fallSpeed / windSpeed + snowLeeFill: raw height h_raw = max(H(q) - c * t) and relief
 * e_rel = max((H(q) - S(q)) - c * t). The final pass applies the 3-texel across-wind minimum to both channels, writes
 * the combined lee surface h = min(h_raw, S + e_rel) to R, and writes the terrain-following slope
 * clamp(w . grad S, -1, 1) to G. Rounded hills cast almost no lee onto the plain behind them, walls, houses and cliff
 * rims keep their lees, and the min with h_raw prevents a false lee at the upwind foot of a cliff.
 * <p>
 * Active flakes gain the terrain-following vertical velocity (w . grad S) * windSpeed fading linearly to 0 over 32
 * blocks above S, and over a lee column sink at least as fast as (c + max(0, -w . grad S)) * windSpeed, fading smoothly
 * back over the lee's depth above h. The flat-ground bypass (h <= H gives full snow) applies only at or above H - 1 so
 * flakes beneath an overhang under h are hidden.
 */
public final class SnowLee {
    /**
     * Texels along each axis of the wind-aligned lee map, matching FarHeights.SIZE.
     */
    public static final int MAP_SIZE = FarHeights.SIZE;
    /**
     * Half of MAP_SIZE, the texel coordinate of the world anchor at the center of the map.
     */
    public static final int HALF_SIZE = MAP_SIZE / 2;
    /**
     * Blocks per coarse texel of the smoothed macro terrain surface S.
     */
    public static final int SMOOTH_SCALE = 2;
    /**
     * Texels along each axis of the smoothed macro terrain surface S (512 by 512).
     */
    public static final int SMOOTH_SIZE = FarHeights.SIZE / SMOOTH_SCALE;
    /**
     * Gaussian standard deviation of the smoothed terrain surface in blocks.
     */
    public static final double SMOOTH_SIGMA_BLOCKS = 16.0;
    /**
     * Gaussian standard deviation of the smoothed terrain surface in coarse texels.
     */
    public static final double SMOOTH_SIGMA_TEXELS = SMOOTH_SIGMA_BLOCKS / SMOOTH_SCALE;
    /**
     * Half-width of each 1D Gaussian pass in coarse texels (3 * sigma = 24 coarse texels = 48 blocks).
     */
    public static final int SMOOTH_KERNEL_RADIUS = 24;
    /**
     * Number of GPU passes to build S: 2x2 downsample, horizontal Gaussian, vertical Gaussian.
     */
    public static final int SMOOTH_PASSES = 3;
    /**
     * Half-span in blocks along the wind for the central difference that evaluates w . grad S.
     */
    public static final double SMOOTH_GRADIENT_STEP = 2.0;
    /**
     * Height in blocks above the smoothed terrain S over which the terrain-following vertical velocity fades to 0.
     */
    public static final double TERRAIN_FOLLOW_HEIGHT = 32.0;
    /**
     * Depth in blocks below a column's top within which the flat-ground shortcut still applies, preserving snow layers,
     * carpets, slabs and stairs while catching flakes strictly under an overhang.
     */
    public static final double OVERHANG_MARGIN = 1.0;
    /**
     * Maximum distance in blocks below the lee surface over which open-sky snow visibility fades smoothly to 0,
     * making the ground-level transition C1-continuous across leeDepth == 0.
     */
    public static final double OPEN_SKY_BELOW_BAND = 1.25;
    /**
     * Positive relief threshold in blocks up to which H - S passes unmodified into the relief wake channel.
     */
    public static final double RELIEF_CAP_KNEE = 10.0;
    /**
     * Exponential tail width in blocks above RELIEF_CAP_KNEE, giving a soft asymptote of RELIEF_CAP_KNEE +
     * RELIEF_CAP_TAIL = 14.0 blocks so tall mountains do not cast unbounded wakes across open plains.
     */
    public static final double RELIEF_CAP_TAIL = 4.0;
    /**
     * Minimum descent slope of the steep bluff wake channel so sheer tall cliffs stay anchored at the rim while
     * reattaching near the cliff foot.
     */
    public static final double BLUFF_WAKE_SLOPE = 1.5;
    /**
     * Half-width in texels of the across-wind Gaussian smoothing pass after morphological opening.
     */
    public static final int ACROSS_SMOOTH_RADIUS = 4;
    /**
     * Standard deviation in texels of the across-wind Gaussian smoothing pass.
     */
    public static final double ACROSS_SMOOTH_SIGMA = 1.8;
    /**
     * Upwind reach in blocks covered by the scan passes (1 + sum of PASS_STRIDES).
     */
    public static final int REACH = 256;
    /**
     * Number of doubling scan passes after the initial resample pass.
     */
    public static final int SCAN_PASSES = 8;
    /**
     * Pass index of the across-wind morphological dilation and Gaussian smoothing publish pass.
     */
    public static final int SMOOTH_ACROSS_PASS = SCAN_PASSES + 1;
    /**
     * Total passes of one full lee rebuild: resample, SCAN_PASSES scan passes, and the across-wind smooth pass.
     */
    public static final int TOTAL_PASSES = SCAN_PASSES + 2;
    /**
     * Sentinel height for columns outside the window or with no obstacle, matching FarHeights.UNKNOWN.
     */
    public static final double NO_HEIGHT = FarHeights.UNKNOWN;
    /**
     * Any height at or below this threshold counts as no obstacle.
     */
    public static final double NO_HEIGHT_THRESHOLD = -30000.0;
    /**
     * Minimum normalized Gaussian weight sum treated as valid when building S.
     */
    public static final double SMOOTH_MINIMUM_WEIGHT = 1.0e-6;
    /**
     * Wind speed in blocks per second at or below which the air is calm and casts no lee.
     */
    public static final double MINIMUM_WIND_SPEED = 0.01;
    /**
     * Half-step along the wind in blocks for the two-tap resample in pass 0.
     */
    public static final double SAMPLE_OFFSET = 0.25;
    /**
     * Minimum wind turn in radians that triggers a rebuild of the lee map (0.25 degrees).
     */
    public static final double DIRECTION_REBUILD_RADIANS = Math.toRadians(0.25);
    /**
     * Minimum relative change in wind speed that triggers a rebuild of the lee map (2%).
     */
    public static final double SPEED_REBUILD_SHARE = 0.02;
    /**
     * Distance in blocks along either horizontal axis beyond which a published map is discarded immediately after a
     * jump instead of waiting for the next rebuild to finish.
     */
    public static final int MAX_ANCHOR_DRIFT_BLOCKS = 256;
    /**
     * Size in texels of the cavity enclosure map read for ravine wind braking, matching FogCavity.MAP_SIZE.
     */
    public static final int CAVITY_MAP_SIZE = FogCavity.MAP_SIZE;
    /**
     * Maximum terrain height difference in blocks allowed during height-matched 2x2 cavity sampling.
     */
    public static final double CAVITY_BILINEAR_HEIGHT_TOLERANCE = FogCavity.BLUR_HEIGHT_TOLERANCE;
    /**
     * Minimum interpolated cavity lift in blocks treated as an active cavity surface, matching FogCavity.MINIMUM_LIFT.
     */
    public static final double CAVITY_MINIMUM_LIFT = FogCavity.MINIMUM_LIFT;
    /**
     * Minimum horizontal wind speed multiplier deep inside a narrow ravine so flakes settle nearly straight down.
     */
    public static final double CAVITY_WIND_FLOOR = 0.01;
    /**
     * Distance in blocks upwind of a braked flake at which the flow ceiling is read for the slope of the braking
     * ceiling along the wind.
     */
    public static final double CAVITY_SLOPE_DISTANCE = 2.0;
    /**
     * Steepest rise of the braking ceiling along the wind, in blocks per block, that sinks braked flakes.
     */
    public static final double CAVITY_SLOPE_LIMIT = 1.0;
    /**
     * Candidate count for resampled importance sampling when turbulence is active on blowing-snow re-entry and legacy
     * turbulent box re-entry.
     */
    public static final int REENTRY_RIS_CANDIDATES = 8;
    /**
     * Stratified candidate samples per box face whose mean or cavity-braked velocity can enter the box during
     * volumetric six-face re-entry.
     */
    public static final int REENTRY_INFLOW_FACE_SAMPLES = 4;
    /**
     * Stratified candidate samples per turbulence-only box face whose mean velocity points outward during volumetric
     * six-face re-entry.
     */
    public static final int REENTRY_TURB_FACE_SAMPLES = 2;
    /**
     * Inward offset in blocks applied to box-face probes during volumetric re-entry so boundary samples resolve inside
     * the box rather than straddling a wall plane.
     */
    public static final double REENTRY_FACE_INSET = 1.0e-3;

    private static final int CHUNK_WIDTH = 16;
    private static final int[] PASS_STRIDES = {1, 2, 4, 8, 16, 32, 64, 128};
    private static final double UNIT_SCALE = 1.0 / 16777216.0;

    /**
     * Lookup of no-leaves column heights for the CPU scan twin.
     */
    public interface HeightLookup {
        short heightAt(int x, int z);
    }

    /**
     * Evaluates the flake's relative displacement step (targetVelocity * dt - cameraStep) at a box-relative offset for
     * turbulent six-face re-entry in GameTests without allocating.
     */
    @FunctionalInterface
    public interface RelativeStepLookup {
        void relativeStepAt(double offsetX, double offsetY, double offsetZ, double[] stepOut);
    }

    private SnowLee() {
    }

    /**
     * The upwind stride in texels of scan pass 1 to SCAN_PASSES.
     * @param pass the pass index from 1 to SCAN_PASSES
     */
    public static int passStride(int pass) {
        if (pass < 1 || pass > SCAN_PASSES) {
            throw new IllegalArgumentException("Lee scan pass " + pass + " is outside 1 to " + SCAN_PASSES);
        }
        return PASS_STRIDES[pass - 1];
    }

    /**
     * A copy of the scan strides for tests.
     */
    public static int[] passStrides() {
        return PASS_STRIDES.clone();
    }

    /**
     * Whether the wind is too calm to cast a lee.
     */
    public static boolean isCalm(double windSpeed) {
        return !(windSpeed > MINIMUM_WIND_SPEED) || !Double.isFinite(windSpeed);
    }

    /**
     * The world block coordinate of the center of a FarHeights window along one axis.
     * @param originChunk FarHeights.originChunkX or originChunkZ
     */
    public static int anchorCoordinate(int originChunk) {
        return (originChunk + FarHeights.CHUNKS / 2) * CHUNK_WIDTH;
    }

    /**
     * The lowest world block coordinate of a FarHeights window along one axis, which is also the origin of the
     * smoothed terrain surface S.
     * @param originChunk FarHeights.originChunkX or originChunkZ
     */
    public static int smoothMinCoordinate(int originChunk) {
        return originChunk * CHUNK_WIDTH;
    }

    /**
     * The lee surface downward slope c = fallSpeed / windSpeed + max(0, leeFill) in blocks dropped per block
     * downwind, or Double.POSITIVE_INFINITY when calm or invalid.
     */
    public static double slope(double fallSpeed, double windSpeed, double leeFill) {
        if (isCalm(windSpeed) || !(fallSpeed > 0.0) || !Double.isFinite(fallSpeed)) {
            return Double.POSITIVE_INFINITY;
        }
        double fill = Double.isFinite(leeFill) && leeFill > 0.0 ? leeFill : 0.0;
        return fallSpeed / windSpeed + fill;
    }

    /**
     * The downward speed c * windSpeed in blocks per second along the lee surface, or 0 when calm or invalid.
     */
    public static double leeFallSpeed(double slope, double windSpeed) {
        if (isCalm(windSpeed) || !(slope > 0.0) || !Double.isFinite(slope)) {
            return 0.0;
        }
        return slope * windSpeed;
    }

    /**
     * Shortest unsigned angle in radians between two directions, in [0, pi].
     */
    public static double angleDifference(double firstRadians, double secondRadians) {
        double delta = firstRadians - secondRadians;
        return Math.abs(Math.atan2(Math.sin(delta), Math.cos(delta)));
    }

    /**
     * Whether the smoothed terrain surface S needs a rebuild. S depends only on the FarHeights window and its
     * no-leaves heights, never on wind direction or speed.
     */
    public static boolean needsSmoothRebuild(boolean hasPublished, int minX, int minZ, long heightsVersion,
            int builtMinX, int builtMinZ, long builtHeightsVersion) {
        if (!hasPublished) {
            return true;
        }
        return minX != builtMinX || minZ != builtMinZ || heightsVersion != builtHeightsVersion;
    }

    /**
     * Whether the lee map needs a new rebuild given the current world, smooth terrain version and wind state and the
     * state that built the published map.
     */
    public static boolean needsRebuild(boolean hasPublished, int anchorX, int anchorZ, long smoothVersion,
            double direction, double windSpeed, double fallSpeed, double leeFill, int builtAnchorX, int builtAnchorZ,
            long builtSmoothVersion, double builtDirection, double builtWindSpeed, double builtFallSpeed,
            double builtLeeFill) {
        if (!hasPublished) {
            return true;
        }
        if (anchorX != builtAnchorX || anchorZ != builtAnchorZ || smoothVersion != builtSmoothVersion) {
            return true;
        }
        if (Double.compare(leeFill, builtLeeFill) != 0) {
            return true;
        }
        double fallScale = Math.max(builtFallSpeed, MINIMUM_WIND_SPEED);
        if (Math.abs(fallSpeed - builtFallSpeed) >= SPEED_REBUILD_SHARE * fallScale) {
            return true;
        }
        if (angleDifference(direction, builtDirection) >= DIRECTION_REBUILD_RADIANS) {
            return true;
        }
        double speedScale = Math.max(builtWindSpeed, MINIMUM_WIND_SPEED);
        return Math.abs(windSpeed - builtWindSpeed) >= SPEED_REBUILD_SHARE * speedScale;
    }

    /**
     * The height below which flakes brake horizontally over an open-sky cavity column, which is the lower lip of the
     * two walls that define the cavity, or NO_HEIGHT outside a cavity.
     */
    public static double cavityBrakeHeight(double cavityHeight, double cavityLip, double columnHeight) {
        if (!(cavityHeight > NO_HEIGHT_THRESHOLD) || !(columnHeight > NO_HEIGHT_THRESHOLD)) {
            return NO_HEIGHT;
        }
        if (!(cavityHeight > columnHeight)) {
            return NO_HEIGHT;
        }
        return cavityLip > NO_HEIGHT_THRESHOLD ? Math.max(cavityHeight, cavityLip) : cavityHeight;
    }

    /**
     * The height below which the wind carries no full flake flux over a column, which is the braking ceiling over an
     * open-sky cavity column and the terrain elsewhere, matching snowCavityFlowCeilingAt in snow_lee.glsl.
     */
    public static double cavityFlowCeiling(double cavityHeight, double cavityLip, double columnHeight) {
        double brakeHeight = cavityBrakeHeight(cavityHeight, cavityLip, columnHeight);
        if (brakeHeight > NO_HEIGHT_THRESHOLD) {
            return brakeHeight;
        }
        return columnHeight > NO_HEIGHT_THRESHOLD ? columnHeight : NO_HEIGHT;
    }

    /**
     * The extra vertical velocity in blocks per second (negative downward) of a braked flake under brakeHeight where
     * the flow ceiling upwindCeiling CAVITY_SLOPE_DISTANCE blocks upwind is lower, so the flakes that the braking
     * slows sink toward the floor instead of crowding, matching snowCavitySinkVelocityFor in snow_lee.glsl.
     * @param windSpeed the flake wind speed before braking
     * @param windScale the braking wind multiplier at the flake
     */
    public static double cavitySinkVelocity(double brakeHeight, double upwindCeiling, double windSpeed,
            double windScale) {
        if (!(brakeHeight > NO_HEIGHT_THRESHOLD) || !(upwindCeiling > NO_HEIGHT_THRESHOLD)
                || !(windSpeed > MINIMUM_WIND_SPEED) || !Double.isFinite(windSpeed)) {
            return 0.0;
        }
        double rise = Math.max(0.0, Math.min(CAVITY_SLOPE_LIMIT,
                (brakeHeight - upwindCeiling) / CAVITY_SLOPE_DISTANCE));
        return -windSpeed * rise * (1.0 - clamp(windScale));
    }

    /**
     * The extra vertical velocity in blocks per second (negative downward) of a flake braked below a cavity's ceiling,
     * where a share of the wind that the braking removes pulls it down, matching snowCavityDowndraftVelocity in
     * snow_lee.glsl.
     * @param windSpeed the flake wind speed before braking
     * @param windScale the braking wind multiplier at the flake
     * @param downdraft the share of the removed wind that pulls down, snowCavityDowndraft
     */
    public static double cavityDowndraftVelocity(double windSpeed, double windScale, double downdraft) {
        if (!(windSpeed > MINIMUM_WIND_SPEED) || !Double.isFinite(windSpeed) || !(downdraft > 0.0)) {
            return 0.0;
        }
        return -windSpeed * Math.min(1.0, downdraft) * (1.0 - clamp(windScale));
    }

    /**
     * The radius in blocks of a flake's flutter circle, which grows by swirl blocks below a braking ceiling so braked
     * flakes swirl, matching snowCavityCircleRadius in snow_lee.glsl.
     * @param radiusShare the flake's own share of the mean radius, SnowFlakes.flutterRadiusShare
     */
    public static double cavityCircleRadius(double flutterRadius, double swirl, double cavityOpenFactor,
            double radiusShare) {
        double open = Double.isFinite(cavityOpenFactor) ? clamp(cavityOpenFactor) : 1.0;
        return (flutterRadius + Math.max(0.0, swirl) * (1.0 - open)) * radiusShare;
    }

    /**
     * Cavity openness factor in [0, 1] at world height y under a precomputed braking ceiling brakeHeight and transition
     * depth brakeLength in blocks, matching snowBrakeOpenFactorAt in snow_lee.glsl. Equals 1.0 outside cavities or
     * at/above brakeHeight, and eases smoothly down to 0.0 over brakeLength blocks below it.
     */
    public static double brakeOpenFactorAt(double y, double brakeHeight, double brakeLength) {
        if (!(brakeHeight > NO_HEIGHT_THRESHOLD)) {
            return 1.0;
        }
        double depth = brakeHeight - y;
        if (!(depth > 0.0)) {
            return 1.0;
        }
        if (!(brakeLength > 0.0) || !Double.isFinite(brakeLength)) {
            return 0.0;
        }
        double share = clamp(depth / brakeLength);
        return 1.0 - share * share * (3.0 - 2.0 * share);
    }

    /**
     * Depth-only cavity openness factor in [0, 1] for falling flakes at height y over transition depth brakeLength in
     * blocks, matching snowCavityOpenFactor in snow_lee.glsl.
     */
    public static double cavityOpenFactor(double y, double cavityHeight, double cavityLip, double columnHeight,
            double brakeLength) {
        double brakeHeight = cavityBrakeHeight(cavityHeight, cavityLip, columnHeight);
        return brakeOpenFactorAt(y, brakeHeight, brakeLength);
    }

    /**
     * Horizontal flake wind multiplier in [CAVITY_WIND_FLOOR, 1.0] for a cavity openness factor, matching
     * snowCavityWindScale in snow_lee.glsl.
     */
    public static double cavityWindScale(double cavityOpenFactor) {
        double open = Double.isFinite(cavityOpenFactor) ? clamp(cavityOpenFactor) : 1.0;
        return CAVITY_WIND_FLOOR + (1.0 - CAVITY_WIND_FLOOR) * open;
    }

    /**
     * Horizontal wind multiplier in [CAVITY_WIND_FLOOR, 1.0] at world height y under a precomputed braking ceiling
     * brakeHeight and transition depth brakeLength in blocks, matching snowBrakeWindScaleAt in snow_lee.glsl.
     */
    public static double brakeWindScaleAt(double y, double brakeHeight, double brakeLength) {
        return cavityWindScale(brakeOpenFactorAt(y, brakeHeight, brakeLength));
    }

    /**
     * The visibility share from 0 to 1 of falling snow at height y outside any cavity.
     */
    public static double leeShare(double y, double leeHeight, double columnHeight, double smoothHeight,
            double leeBand) {
        return leeShare(y, leeHeight, columnHeight, smoothHeight, 1.0, leeBand);
    }

    /**
     * The visibility share from 0 to 1 of falling snow at height y over a column with lee surface height leeHeight,
     * no-leaves terrain height columnHeight, smoothed macro surface height smoothHeight, and cavity openness
     * cavityOpenFactor in (0, 1].
     * <p>
     * Strictly below an overhang (y < columnHeight - OVERHANG_MARGIN), the flat-ground shortcut and cavity release do
     * not apply, keeping overhangs dry. On open-sky columns (y >= columnHeight - OVERHANG_MARGIN), a deep cavity
     * (cavityOpenFactor < 1) releases the lee smoothly toward 1 so snow settles visibly onto ravine floors.
     */
    public static double leeShare(double y, double leeHeight, double columnHeight, double smoothHeight,
            double cavityOpenFactor, double leeBand) {
        if (!(leeHeight > NO_HEIGHT_THRESHOLD) || !(columnHeight > NO_HEIGHT_THRESHOLD)) {
            return 1.0;
        }
        if (y < columnHeight - OVERHANG_MARGIN) {
            if (y < leeHeight) {
                return 0.0;
            }
            double groundFloor = smoothHeight > NO_HEIGHT_THRESHOLD
                    ? Math.min(columnHeight, smoothHeight) : leeHeight;
            double leeDepth = leeHeight - groundFloor;
            if (!(leeDepth > 0.0) || !(leeBand > 0.0)) {
                return 1.0;
            }
            double effectiveBand = Math.min(leeBand, leeDepth);
            return clamp((y - leeHeight) / effectiveBand);
        }
        double open = Double.isFinite(cavityOpenFactor) ? clamp(cavityOpenFactor) : 1.0;
        double leeDepth = leeHeight - columnHeight;
        double share;
        if (!(leeDepth > 0.0)) {
            share = 1.0;
        } else if (!(leeBand > 0.0)) {
            share = y >= leeHeight ? 1.0 : 0.0;
        } else {
            double low = leeHeight - Math.min(leeBand, OPEN_SKY_BELOW_BAND);
            double high = leeHeight + Math.min(leeBand, leeDepth);
            double t = clamp((y - low) / Math.max(high - low, 1.0e-5));
            share = t * t * (3.0 - 2.0 * t);
        }
        return share + (1.0 - share) * (1.0 - open);
    }

    /**
     * Whether near-box collision decides what snow reaches height y under an overhang so the lee map leaves it alone,
     * matching snowCollisionOwnsOverhang in snow_lee.glsl.
     */
    public static boolean collisionOwnsOverhang(double y, double columnHeight, boolean flakesCollide) {
        return flakesCollide && columnHeight > NO_HEIGHT_THRESHOLD && y < columnHeight - OVERHANG_MARGIN;
    }

    /**
     * The near-field lee visibility share from 0 to 1 at height y. When flakes collide, overhangs are left to collision
     * and return 1; otherwise this matches leeShare.
     */
    public static double nearLeeShare(double y, double leeHeight, double columnHeight, double smoothHeight,
            double cavityOpenFactor, double leeBand, boolean flakesCollide) {
        if (collisionOwnsOverhang(y, columnHeight, flakesCollide)) {
            return 1.0;
        }
        return leeShare(y, leeHeight, columnHeight, smoothHeight, cavityOpenFactor, leeBand);
    }

    /**
     * The per-flake opacity weight for a lee share, using SALT_LEE independently of the shelter salt, with the same
     * softness band as SnowFlakes.shelterWeight.
     */
    public static double leeWeight(int flake, double leeShare) {
        double threshold = SnowFlakes.unit(flake, SnowFlakes.SALT_LEE) * (1.0 - SnowFlakes.SHELTER_SOFTNESS);
        return clamp((leeShare - threshold) / SnowFlakes.SHELTER_SOFTNESS);
    }

    /**
     * Linear fade in [0, 1] of the terrain-following vertical velocity over TERRAIN_FOLLOW_HEIGHT blocks above S.
     * Linear decay minimizes the peak vertical velocity gradient over the fade band.
     */
    public static double terrainFollowHeightFade(double y, double smoothHeight) {
        if (!(smoothHeight > NO_HEIGHT_THRESHOLD)) {
            return 0.0;
        }
        return 1.0 - clamp((y - smoothHeight) / TERRAIN_FOLLOW_HEIGHT);
    }

    /**
     * The vertical velocity in blocks per second (positive upward, negative downward) of an active flake at height y,
     * combining its own fall speed, the terrain-following wind component (w . grad S) * windSpeed fading over
     * TERRAIN_FOLLOW_HEIGHT blocks above S, and the downward sinking over a lee column at least as fast as
     * (c + max(0, -terrainSlope)) * windSpeed fading smoothly over the lee's depth above leeHeight.
     */
    public static double verticalVelocity(double y, double leeHeight, double columnHeight, double smoothHeight,
            double terrainSlope, double ownFallSpeed, double windSpeed, double leeFallSpeed) {
        double velocityY = -ownFallSpeed;
        boolean hasSmooth = smoothHeight > NO_HEIGHT_THRESHOLD;
        if (hasSmooth && windSpeed > MINIMUM_WIND_SPEED && Double.isFinite(terrainSlope)) {
            double clampedSlope = Math.max(-1.0, Math.min(1.0, terrainSlope));
            velocityY += clampedSlope * windSpeed * terrainFollowHeightFade(y, smoothHeight);
        }
        if (!(leeHeight > NO_HEIGHT_THRESHOLD) || !(columnHeight > NO_HEIGHT_THRESHOLD)) {
            return velocityY;
        }
        double groundFloor = y < columnHeight - OVERHANG_MARGIN && hasSmooth
                ? Math.min(columnHeight, smoothHeight) : columnHeight;
        double leeDepth = leeHeight - groundFloor;
        if (!(leeDepth > 0.0)) {
            return velocityY;
        }
        double extraSlopeDown = hasSmooth && windSpeed > MINIMUM_WIND_SPEED && Double.isFinite(terrainSlope)
                && terrainSlope < 0.0 ? -Math.max(-1.0, terrainSlope) * windSpeed : 0.0;
        double leeTargetVelocityY = -(leeFallSpeed + extraSlopeDown);
        if (!(leeTargetVelocityY < velocityY)) {
            return velocityY;
        }
        double above = clamp((y - leeHeight) / leeDepth);
        double weight = 1.0 - above * above * (3.0 - 2.0 * above);
        return velocityY + (leeTargetVelocityY - velocityY) * weight;
    }

    /**
     * The near-field vertical velocity in blocks per second (positive upward) at height y. When flakes collide under an
     * overhang, the lee sink is omitted while terrain-following remains active.
     */
    public static double nearVerticalVelocity(double y, double leeHeight, double columnHeight, double smoothHeight,
            double terrainSlope, double ownFallSpeed, double windSpeed, double leeFallSpeed, boolean flakesCollide) {
        double effectiveLeeHeight = collisionOwnsOverhang(y, columnHeight, flakesCollide) ? NO_HEIGHT : leeHeight;
        return verticalVelocity(y, effectiveLeeHeight, columnHeight, smoothHeight, terrainSlope, ownFallSpeed,
                windSpeed, leeFallSpeed);
    }

    /**
     * Places a flake that just left the camera's periodic box onto one of the box's inflow faces with uniform
     * horizontal wind (outside any cavity), matching snowReenterBoxOffset when centerBrakeHeight is NO_HEIGHT.
     */
    public static void reenterBoxOffset(int flake, int frameCounter, double relStepX, double relStepTopY,
            double relStepBottomY, double relStepZ, double boxSide, double[] offsetOut) {
        reenterBoxOffset(flake, frameCounter, relStepX, 0.0, relStepTopY, relStepBottomY, relStepZ, 0.0, 0.0,
                NO_HEIGHT, 0.0, boxSide, offsetOut);
    }

    /**
     * Places a flake that just left the camera's periodic box onto one of the box's inflow faces weighted by the
     * height-profiled horizontal side-face flux (full wind above centerBrakeHeight, easing smoothly down to
     * CAVITY_WIND_FLOOR over brakeLength blocks below it) and the top/bottom vertical fluxes, placing side-face entries
     * by height in proportion to that local flux. Matches snowReenterBoxOffset in snow_flake_update.fsh with zero
     * turbulence.
     */
    public static void reenterBoxOffset(int flake, int frameCounter, double windStepX, double cameraStepX,
            double relStepTopY, double relStepBottomY, double windStepZ, double cameraStepZ, double cameraWorldY,
            double centerBrakeHeight, double brakeLength, double boxSide, double[] offsetOut) {
        reenterBoxOffset(flake, frameCounter, windStepX, cameraStepX, relStepTopY, relStepBottomY, windStepZ,
                cameraStepZ, cameraWorldY, centerBrakeHeight, brakeLength, 0.0, boxSide, offsetOut);
    }

    /**
     * Places a flake that just left the camera's periodic box onto one of the six box faces weighted by expected local
     * inflow (combining mean drift, camera motion, height-profiled cavity braking, and turbulent RMS step). With
     * turbulenceStep equal to 0, reduces identically to the non-turbulent four-inflow-face rule. Matches
     * snowReenterBoxOffset in snow_flake_update.fsh.
     */
    public static void reenterBoxOffset(int flake, int frameCounter, double windStepX, double cameraStepX,
            double relStepTopY, double relStepBottomY, double windStepZ, double cameraStepZ, double cameraWorldY,
            double centerBrakeHeight, double brakeLength, double turbulenceStep, double boxSide, double[] offsetOut) {
        int reseed = SnowFlakes.hash(flake ^ (frameCounter * 0x9e3779b9));
        double pickUnit = ((SnowFlakes.hash(reseed + 1) >>> 8) + 0.5) * UNIT_SCALE;
        double depthUnit = ((SnowFlakes.hash(reseed + 2) >>> 8) + 0.5) * UNIT_SCALE;
        double firstUnit = ((SnowFlakes.hash(reseed + 3) >>> 8) + 0.5) * UNIT_SCALE;
        double secondUnit = ((SnowFlakes.hash(reseed + 4) >>> 8) + 0.5) * UNIT_SCALE;
        double halfSide = 0.5 * boxSide;
        double yMin = cameraWorldY - halfSide;
        double yMax = cameraWorldY + halfSide;
        double safeBrakeLength = Double.isFinite(brakeLength) && brakeLength > 0.0 ? brakeLength : 0.0;
        double safeTurb = Double.isFinite(turbulenceStep) && turbulenceStep > 0.0 ? turbulenceStep : 0.0;
        boolean profiled = centerBrakeHeight > NO_HEIGHT_THRESHOLD && centerBrakeHeight > yMin;

        if (!(safeTurb > 0.0)) {
            double fluxX = profiled
                    ? sideFluxArea(yMin, yMax, windStepX, cameraStepX, centerBrakeHeight, safeBrakeLength) / boxSide
                    : Math.abs(windStepX - cameraStepX);
            double fluxTop = Math.max(0.0, -relStepTopY);
            double fluxBottom = Math.max(0.0, relStepBottomY);
            double fluxZ = profiled
                    ? sideFluxArea(yMin, yMax, windStepZ, cameraStepZ, centerBrakeHeight, safeBrakeLength) / boxSide
                    : Math.abs(windStepZ - cameraStepZ);
            double totalFlux = fluxX + fluxTop + fluxBottom + fluxZ;
            if (!(totalFlux > 1.0e-6) || Math.max(Math.max(fluxX, fluxZ), Math.max(fluxTop, fluxBottom)) >= boxSide) {
                offsetOut[0] = (depthUnit - 0.5) * boxSide;
                offsetOut[1] = (firstUnit - 0.5) * boxSide;
                offsetOut[2] = (secondUnit - 0.5) * boxSide;
                return;
            }
            double pick = pickUnit * totalFlux;
            if (pick < fluxX) {
                if (!profiled) {
                    double relStepX = windStepX - cameraStepX;
                    offsetOut[0] = (relStepX > 0.0 ? -1.0 : 1.0) * (halfSide - depthUnit * fluxX);
                    offsetOut[1] = (firstUnit - 0.5) * boxSide;
                } else {
                    double worldY = sampleSideHeight(yMin, yMax, windStepX, cameraStepX, centerBrakeHeight,
                            safeBrakeLength, firstUnit);
                    double localStep = windStepX * brakeWindScaleAt(worldY, centerBrakeHeight, safeBrakeLength)
                            - cameraStepX;
                    double clampedStep = Math.min(Math.abs(localStep), boxSide);
                    offsetOut[0] = (localStep > 0.0 ? -1.0 : 1.0) * (halfSide - depthUnit * clampedStep);
                    offsetOut[1] = Math.max(-halfSide, Math.min(halfSide, worldY - cameraWorldY));
                }
                offsetOut[2] = (secondUnit - 0.5) * boxSide;
            } else if (pick < fluxX + fluxTop) {
                offsetOut[0] = (firstUnit - 0.5) * boxSide;
                offsetOut[1] = halfSide - depthUnit * fluxTop;
                offsetOut[2] = (secondUnit - 0.5) * boxSide;
            } else if (pick < fluxX + fluxTop + fluxBottom) {
                offsetOut[0] = (firstUnit - 0.5) * boxSide;
                offsetOut[1] = -halfSide + depthUnit * fluxBottom;
                offsetOut[2] = (secondUnit - 0.5) * boxSide;
            } else {
                offsetOut[0] = (firstUnit - 0.5) * boxSide;
                if (!profiled) {
                    double relStepZ = windStepZ - cameraStepZ;
                    offsetOut[1] = (secondUnit - 0.5) * boxSide;
                    offsetOut[2] = (relStepZ > 0.0 ? -1.0 : 1.0) * (halfSide - depthUnit * fluxZ);
                } else {
                    double worldY = sampleSideHeight(yMin, yMax, windStepZ, cameraStepZ, centerBrakeHeight,
                            safeBrakeLength, secondUnit);
                    double localStep = windStepZ * brakeWindScaleAt(worldY, centerBrakeHeight, safeBrakeLength)
                            - cameraStepZ;
                    double clampedStep = Math.min(Math.abs(localStep), boxSide);
                    offsetOut[1] = Math.max(-halfSide, Math.min(halfSide, worldY - cameraWorldY));
                    offsetOut[2] = (localStep > 0.0 ? -1.0 : 1.0) * (halfSide - depthUnit * clampedStep);
                }
            }
            return;
        }

        double fluxNegX;
        double fluxPosX;
        double fluxTop;
        double fluxBottom;
        double fluxNegZ;
        double fluxPosZ;
        if (!profiled) {
            double relStepX = windStepX - cameraStepX;
            double relStepZ = windStepZ - cameraStepZ;
            fluxNegX = SnowFlakes.inflowFlux(relStepX, safeTurb);
            fluxPosX = SnowFlakes.inflowFlux(-relStepX, safeTurb);
            fluxTop = SnowFlakes.inflowFlux(-relStepTopY, safeTurb);
            fluxBottom = SnowFlakes.inflowFlux(relStepBottomY, safeTurb);
            fluxNegZ = SnowFlakes.inflowFlux(relStepZ, safeTurb);
            fluxPosZ = SnowFlakes.inflowFlux(-relStepZ, safeTurb);
        } else {
            double topTurb = safeTurb * brakeWindScaleAt(yMax, centerBrakeHeight, safeBrakeLength);
            double bottomTurb = safeTurb * brakeWindScaleAt(yMin, centerBrakeHeight, safeBrakeLength);
            fluxNegX = turbulentSideFluxArea(yMin, yMax, windStepX, cameraStepX, safeTurb, centerBrakeHeight,
                    safeBrakeLength, 1.0) / boxSide;
            fluxPosX = turbulentSideFluxArea(yMin, yMax, windStepX, cameraStepX, safeTurb, centerBrakeHeight,
                    safeBrakeLength, -1.0) / boxSide;
            fluxTop = SnowFlakes.inflowFlux(-relStepTopY, topTurb);
            fluxBottom = SnowFlakes.inflowFlux(relStepBottomY, bottomTurb);
            fluxNegZ = turbulentSideFluxArea(yMin, yMax, windStepZ, cameraStepZ, safeTurb, centerBrakeHeight,
                    safeBrakeLength, 1.0) / boxSide;
            fluxPosZ = turbulentSideFluxArea(yMin, yMax, windStepZ, cameraStepZ, safeTurb, centerBrakeHeight,
                    safeBrakeLength, -1.0) / boxSide;
        }
        double totalFlux = fluxNegX + fluxPosX + fluxTop + fluxBottom + fluxNegZ + fluxPosZ;
        double maxFlux = Math.max(Math.max(fluxNegX, fluxPosX),
                Math.max(Math.max(fluxTop, fluxBottom), Math.max(fluxNegZ, fluxPosZ)));
        if (!(totalFlux > 1.0e-6) || maxFlux >= boxSide) {
            offsetOut[0] = (depthUnit - 0.5) * boxSide;
            offsetOut[1] = (firstUnit - 0.5) * boxSide;
            offsetOut[2] = (secondUnit - 0.5) * boxSide;
            return;
        }
        double pick = pickUnit * totalFlux;
        if (pick < fluxNegX) {
            if (!profiled) {
                offsetOut[0] = -halfSide + depthUnit * Math.min(fluxNegX, boxSide);
                offsetOut[1] = (firstUnit - 0.5) * boxSide;
            } else {
                double worldY = sampleTurbulentSideHeight(yMin, yMax, windStepX, cameraStepX, safeTurb,
                        centerBrakeHeight, safeBrakeLength, 1.0, firstUnit);
                double localScale = brakeWindScaleAt(worldY, centerBrakeHeight, safeBrakeLength);
                double localInflow = SnowFlakes.inflowFlux(windStepX * localScale - cameraStepX,
                        safeTurb * localScale);
                offsetOut[0] = -halfSide + depthUnit * Math.min(localInflow, boxSide);
                offsetOut[1] = Math.max(-halfSide, Math.min(halfSide, worldY - cameraWorldY));
            }
            offsetOut[2] = (secondUnit - 0.5) * boxSide;
        } else if (pick < fluxNegX + fluxPosX) {
            if (!profiled) {
                offsetOut[0] = halfSide - depthUnit * Math.min(fluxPosX, boxSide);
                offsetOut[1] = (firstUnit - 0.5) * boxSide;
            } else {
                double worldY = sampleTurbulentSideHeight(yMin, yMax, windStepX, cameraStepX, safeTurb,
                        centerBrakeHeight, safeBrakeLength, -1.0, firstUnit);
                double localScale = brakeWindScaleAt(worldY, centerBrakeHeight, safeBrakeLength);
                double localInflow = SnowFlakes.inflowFlux(-(windStepX * localScale - cameraStepX),
                        safeTurb * localScale);
                offsetOut[0] = halfSide - depthUnit * Math.min(localInflow, boxSide);
                offsetOut[1] = Math.max(-halfSide, Math.min(halfSide, worldY - cameraWorldY));
            }
            offsetOut[2] = (secondUnit - 0.5) * boxSide;
        } else if (pick < fluxNegX + fluxPosX + fluxTop) {
            offsetOut[0] = (firstUnit - 0.5) * boxSide;
            offsetOut[1] = halfSide - depthUnit * Math.min(fluxTop, boxSide);
            offsetOut[2] = (secondUnit - 0.5) * boxSide;
        } else if (pick < fluxNegX + fluxPosX + fluxTop + fluxBottom) {
            offsetOut[0] = (firstUnit - 0.5) * boxSide;
            offsetOut[1] = -halfSide + depthUnit * Math.min(fluxBottom, boxSide);
            offsetOut[2] = (secondUnit - 0.5) * boxSide;
        } else if (pick < fluxNegX + fluxPosX + fluxTop + fluxBottom + fluxNegZ) {
            offsetOut[0] = (firstUnit - 0.5) * boxSide;
            if (!profiled) {
                offsetOut[1] = (secondUnit - 0.5) * boxSide;
                offsetOut[2] = -halfSide + depthUnit * Math.min(fluxNegZ, boxSide);
            } else {
                double worldY = sampleTurbulentSideHeight(yMin, yMax, windStepZ, cameraStepZ, safeTurb,
                        centerBrakeHeight, safeBrakeLength, 1.0, secondUnit);
                double localScale = brakeWindScaleAt(worldY, centerBrakeHeight, safeBrakeLength);
                double localInflow = SnowFlakes.inflowFlux(windStepZ * localScale - cameraStepZ,
                        safeTurb * localScale);
                offsetOut[1] = Math.max(-halfSide, Math.min(halfSide, worldY - cameraWorldY));
                offsetOut[2] = -halfSide + depthUnit * Math.min(localInflow, boxSide);
            }
        } else {
            offsetOut[0] = (firstUnit - 0.5) * boxSide;
            if (!profiled) {
                offsetOut[1] = (secondUnit - 0.5) * boxSide;
                offsetOut[2] = halfSide - depthUnit * Math.min(fluxPosZ, boxSide);
            } else {
                double worldY = sampleTurbulentSideHeight(yMin, yMax, windStepZ, cameraStepZ, safeTurb,
                        centerBrakeHeight, safeBrakeLength, -1.0, secondUnit);
                double localScale = brakeWindScaleAt(worldY, centerBrakeHeight, safeBrakeLength);
                double localInflow = SnowFlakes.inflowFlux(-(windStepZ * localScale - cameraStepZ),
                        safeTurb * localScale);
                offsetOut[1] = Math.max(-halfSide, Math.min(halfSide, worldY - cameraWorldY));
                offsetOut[2] = halfSide - depthUnit * Math.min(localInflow, boxSide);
            }
        }
    }

    /**
     * Places a flake leaving the box onto one of the six faces weighted by exact local inward velocity
     * max(0, (v_target(p) - v_camera) . n_in) via streaming weighted reservoir sampling over REENTRY_RIS_CANDIDATES
     * draws from the six-face flux proposal, matching snowReenterBoxTurbulent in snow_flake_update.fsh.
     * Falls back to reenterBoxOffset when turbulenceStep is 0.
     */
    public static void reenterBoxTurbulent(int flake, int frameCounter, double windStepX, double cameraStepX,
            double relStepTopY, double relStepBottomY, double windStepZ, double cameraStepZ, double cameraWorldY,
            double centerBrakeHeight, double brakeLength, double turbulenceStep, double boxSide,
            RelativeStepLookup stepLookup, double[] stepScratch, double[] offsetOut) {
        double safeTurb = Double.isFinite(turbulenceStep) && turbulenceStep > 0.0 ? turbulenceStep : 0.0;
        if (!(safeTurb > 0.0)) {
            reenterBoxOffset(flake, frameCounter, windStepX, cameraStepX, relStepTopY, relStepBottomY, windStepZ,
                    cameraStepZ, cameraWorldY, centerBrakeHeight, brakeLength, 0.0, boxSide, offsetOut);
            return;
        }
        double halfSide = 0.5 * boxSide;
        double yMin = cameraWorldY - halfSide;
        double yMax = cameraWorldY + halfSide;
        double safeBrakeLength = Double.isFinite(brakeLength) && brakeLength > 0.0 ? brakeLength : 0.0;
        boolean profiled = centerBrakeHeight > NO_HEIGHT_THRESHOLD && centerBrakeHeight > yMin;

        double fluxNegX;
        double fluxPosX;
        double fluxTop;
        double fluxBottom;
        double fluxNegZ;
        double fluxPosZ;
        if (!profiled) {
            double relStepX = windStepX - cameraStepX;
            double relStepZ = windStepZ - cameraStepZ;
            fluxNegX = SnowFlakes.inflowFlux(relStepX, safeTurb);
            fluxPosX = SnowFlakes.inflowFlux(-relStepX, safeTurb);
            fluxTop = SnowFlakes.inflowFlux(-relStepTopY, safeTurb);
            fluxBottom = SnowFlakes.inflowFlux(relStepBottomY, safeTurb);
            fluxNegZ = SnowFlakes.inflowFlux(relStepZ, safeTurb);
            fluxPosZ = SnowFlakes.inflowFlux(-relStepZ, safeTurb);
        } else {
            double topTurb = safeTurb * brakeWindScaleAt(yMax, centerBrakeHeight, safeBrakeLength);
            double bottomTurb = safeTurb * brakeWindScaleAt(yMin, centerBrakeHeight, safeBrakeLength);
            fluxNegX = turbulentSideFluxArea(yMin, yMax, windStepX, cameraStepX, safeTurb, centerBrakeHeight,
                    safeBrakeLength, 1.0) / boxSide;
            fluxPosX = turbulentSideFluxArea(yMin, yMax, windStepX, cameraStepX, safeTurb, centerBrakeHeight,
                    safeBrakeLength, -1.0) / boxSide;
            fluxTop = SnowFlakes.inflowFlux(-relStepTopY, topTurb);
            fluxBottom = SnowFlakes.inflowFlux(relStepBottomY, bottomTurb);
            fluxNegZ = turbulentSideFluxArea(yMin, yMax, windStepZ, cameraStepZ, safeTurb, centerBrakeHeight,
                    safeBrakeLength, 1.0) / boxSide;
            fluxPosZ = turbulentSideFluxArea(yMin, yMax, windStepZ, cameraStepZ, safeTurb, centerBrakeHeight,
                    safeBrakeLength, -1.0) / boxSide;
        }
        double totalFlux = fluxNegX + fluxPosX + fluxTop + fluxBottom + fluxNegZ + fluxPosZ;
        double maxFlux = Math.max(Math.max(fluxNegX, fluxPosX),
                Math.max(Math.max(fluxTop, fluxBottom), Math.max(fluxNegZ, fluxPosZ)));
        if (!(totalFlux > 1.0e-6) || maxFlux >= boxSide) {
            int reseed = SnowFlakes.hash(flake ^ (frameCounter * 0x9e3779b9));
            double depthUnit = ((SnowFlakes.hash(reseed + 2) >>> 8) + 0.5) / 16777216.0;
            double firstUnit = ((SnowFlakes.hash(reseed + 3) >>> 8) + 0.5) / 16777216.0;
            double secondUnit = ((SnowFlakes.hash(reseed + 4) >>> 8) + 0.5) / 16777216.0;
            offsetOut[0] = (depthUnit - 0.5) * boxSide;
            offsetOut[1] = (firstUnit - 0.5) * boxSide;
            offsetOut[2] = (secondUnit - 0.5) * boxSide;
            return;
        }

        double weightSum = 0.0;
        boolean found = false;
        double bestX = 0.0;
        double bestY = 0.0;
        double bestZ = 0.0;
        double bestNormalX = 0.0;
        double bestNormalY = 0.0;
        double bestNormalZ = 0.0;
        double bestInward = 0.0;
        double bestDepthUnit = 0.5;
        double fallbackX = 0.0;
        double fallbackY = 0.0;
        double fallbackZ = 0.0;

        for (int candidate = 0; candidate < REENTRY_RIS_CANDIDATES; candidate++) {
            int reseed = SnowFlakes.hash(flake ^ (frameCounter * 0x9e3779b9) ^ (candidate * 0x85ebca6b));
            double pickUnit = ((SnowFlakes.hash(reseed + 1) >>> 8) + 0.5) / 16777216.0;
            double depthUnit = ((SnowFlakes.hash(reseed + 2) >>> 8) + 0.5) / 16777216.0;
            double firstUnit = ((SnowFlakes.hash(reseed + 3) >>> 8) + 0.5) / 16777216.0;
            double secondUnit = ((SnowFlakes.hash(reseed + 4) >>> 8) + 0.5) / 16777216.0;
            double selectUnit = ((SnowFlakes.hash(reseed + 6) >>> 8) + 0.5) / 16777216.0;
            double pick = pickUnit * totalFlux;

            double faceX;
            double faceY;
            double faceZ;
            double normalX = 0.0;
            double normalY = 0.0;
            double normalZ = 0.0;
            double proposalFlux;
            if (pick < fluxNegX) {
                faceX = -halfSide;
                normalX = 1.0;
                if (!profiled) {
                    faceY = (firstUnit - 0.5) * boxSide;
                    proposalFlux = fluxNegX;
                } else {
                    double worldY = sampleTurbulentSideHeight(yMin, yMax, windStepX, cameraStepX, safeTurb,
                            centerBrakeHeight, safeBrakeLength, 1.0, firstUnit);
                    double localScale = brakeWindScaleAt(worldY, centerBrakeHeight, safeBrakeLength);
                    faceY = Math.max(-halfSide, Math.min(halfSide, worldY - cameraWorldY));
                    proposalFlux = SnowFlakes.inflowFlux(windStepX * localScale - cameraStepX, safeTurb * localScale);
                }
                faceZ = (secondUnit - 0.5) * boxSide;
            } else if (pick < fluxNegX + fluxPosX) {
                faceX = halfSide;
                normalX = -1.0;
                if (!profiled) {
                    faceY = (firstUnit - 0.5) * boxSide;
                    proposalFlux = fluxPosX;
                } else {
                    double worldY = sampleTurbulentSideHeight(yMin, yMax, windStepX, cameraStepX, safeTurb,
                            centerBrakeHeight, safeBrakeLength, -1.0, firstUnit);
                    double localScale = brakeWindScaleAt(worldY, centerBrakeHeight, safeBrakeLength);
                    faceY = Math.max(-halfSide, Math.min(halfSide, worldY - cameraWorldY));
                    proposalFlux = SnowFlakes.inflowFlux(-(windStepX * localScale - cameraStepX),
                            safeTurb * localScale);
                }
                faceZ = (secondUnit - 0.5) * boxSide;
            } else if (pick < fluxNegX + fluxPosX + fluxTop) {
                faceX = (firstUnit - 0.5) * boxSide;
                faceY = halfSide;
                faceZ = (secondUnit - 0.5) * boxSide;
                normalY = -1.0;
                proposalFlux = fluxTop;
            } else if (pick < fluxNegX + fluxPosX + fluxTop + fluxBottom) {
                faceX = (firstUnit - 0.5) * boxSide;
                faceY = -halfSide;
                faceZ = (secondUnit - 0.5) * boxSide;
                normalY = 1.0;
                proposalFlux = fluxBottom;
            } else if (pick < fluxNegX + fluxPosX + fluxTop + fluxBottom + fluxNegZ) {
                faceX = (firstUnit - 0.5) * boxSide;
                faceZ = -halfSide;
                normalZ = 1.0;
                if (!profiled) {
                    faceY = (secondUnit - 0.5) * boxSide;
                    proposalFlux = fluxNegZ;
                } else {
                    double worldY = sampleTurbulentSideHeight(yMin, yMax, windStepZ, cameraStepZ, safeTurb,
                            centerBrakeHeight, safeBrakeLength, 1.0, secondUnit);
                    double localScale = brakeWindScaleAt(worldY, centerBrakeHeight, safeBrakeLength);
                    faceY = Math.max(-halfSide, Math.min(halfSide, worldY - cameraWorldY));
                    proposalFlux = SnowFlakes.inflowFlux(windStepZ * localScale - cameraStepZ, safeTurb * localScale);
                }
            } else {
                faceX = (firstUnit - 0.5) * boxSide;
                faceZ = halfSide;
                normalZ = -1.0;
                if (!profiled) {
                    faceY = (secondUnit - 0.5) * boxSide;
                    proposalFlux = fluxPosZ;
                } else {
                    double worldY = sampleTurbulentSideHeight(yMin, yMax, windStepZ, cameraStepZ, safeTurb,
                            centerBrakeHeight, safeBrakeLength, -1.0, secondUnit);
                    double localScale = brakeWindScaleAt(worldY, centerBrakeHeight, safeBrakeLength);
                    faceY = Math.max(-halfSide, Math.min(halfSide, worldY - cameraWorldY));
                    proposalFlux = SnowFlakes.inflowFlux(-(windStepZ * localScale - cameraStepZ),
                            safeTurb * localScale);
                }
            }

            if (candidate == 0) {
                double fallbackDepth = depthUnit * Math.min(proposalFlux, boxSide);
                fallbackX = faceX + normalX * fallbackDepth;
                fallbackY = faceY + normalY * fallbackDepth;
                fallbackZ = faceZ + normalZ * fallbackDepth;
            }

            stepLookup.relativeStepAt(faceX, faceY, faceZ, stepScratch);
            double localInward = stepScratch[0] * normalX + stepScratch[1] * normalY + stepScratch[2] * normalZ;
            if (proposalFlux > 1.0e-7 && localInward > 0.0) {
                double weight = localInward / proposalFlux;
                weightSum += weight;
                if (!found || selectUnit * weightSum < weight) {
                    bestX = faceX;
                    bestY = faceY;
                    bestZ = faceZ;
                    bestNormalX = normalX;
                    bestNormalY = normalY;
                    bestNormalZ = normalZ;
                    bestInward = localInward;
                    bestDepthUnit = depthUnit;
                    found = true;
                }
            }
        }

        if (found) {
            double depth = bestDepthUnit * Math.min(bestInward, boxSide);
            offsetOut[0] = Math.max(-halfSide, Math.min(halfSide, bestX + bestNormalX * depth));
            offsetOut[1] = Math.max(-halfSide, Math.min(halfSide, bestY + bestNormalY * depth));
            offsetOut[2] = Math.max(-halfSide, Math.min(halfSide, bestZ + bestNormalZ * depth));
        } else {
            offsetOut[0] = fallbackX;
            offsetOut[1] = fallbackY;
            offsetOut[2] = fallbackZ;
        }
    }

    /**
     * Places a flake leaving the box onto one of the six faces weighted by its own local inward velocity
     * max(0, (v_target(p) - v_camera) . n_in) via stratified per-face weighted reservoir sampling without reading the
     * camera column. Active inflow faces draw REENTRY_INFLOW_FACE_SAMPLES uniform points each and turbulence-only faces
     * draw REENTRY_TURB_FACE_SAMPLES points each, weighted by effective inward step divided by face sample count, so
     * uniform moving-camera flows stay exact and horizontal entries cannot step across a braking boundary into a
     * sheltered shaft. Matches snowReenterBoxVolumetric in snow_flake_update.fsh.
     */
    public static void reenterBoxVolumetric(int flake, int frameCounter, double windStepX, double cameraStepX,
            double ownFallStep, double cameraStepY, double windStepZ, double cameraStepZ, double windSpeed,
            double cavityDowndraft, double leeFallSpeed, double stepSeconds, double turbulenceStep,
            boolean hasCavity, boolean hasLee, double boxSide, RelativeStepLookup stepLookup, double[] stepScratch,
            double[] offsetOut) {
        double halfSide = 0.5 * boxSide;
        double safeTurb = Double.isFinite(turbulenceStep) && turbulenceStep > 0.0 ? turbulenceStep : 0.0;
        double safeWindSpeed = Double.isFinite(windSpeed) && windSpeed > 0.0 ? windSpeed : 0.0;
        double safeDt = Double.isFinite(stepSeconds) && stepSeconds > 0.0 ? stepSeconds : 0.0;
        double safeDowndraft = Double.isFinite(cavityDowndraft) && cavityDowndraft > 0.0
                ? Math.min(1.0, cavityDowndraft) : 0.0;
        double cavityDownStep = hasCavity ? safeWindSpeed * (safeDowndraft + CAVITY_SLOPE_LIMIT) * safeDt : 0.0;
        double safeLeeFall = Double.isFinite(leeFallSpeed) && leeFallSpeed > 0.0 ? leeFallSpeed : 0.0;
        double leeDownStep = hasLee ? Math.max(0.0, safeLeeFall * safeDt - ownFallStep) + safeWindSpeed * safeDt : 0.0;
        double leeUpStep = hasLee ? safeWindSpeed * safeDt : 0.0;

        double maxNegX = windStepX - cameraStepX;
        double maxPosX = -(windStepX - cameraStepX);
        double maxNegZ = windStepZ - cameraStepZ;
        double maxPosZ = -(windStepZ - cameraStepZ);
        if (hasCavity) {
            maxNegX = Math.max(maxNegX, windStepX * CAVITY_WIND_FLOOR - cameraStepX);
            maxPosX = Math.max(maxPosX, -(windStepX * CAVITY_WIND_FLOOR - cameraStepX));
            maxNegZ = Math.max(maxNegZ, windStepZ * CAVITY_WIND_FLOOR - cameraStepZ);
            maxPosZ = Math.max(maxPosZ, -(windStepZ * CAVITY_WIND_FLOOR - cameraStepZ));
        }
        double maxTop = ownFallStep + cavityDownStep + leeDownStep + cameraStepY;
        double maxBottom = -ownFallStep + leeUpStep - cameraStepY;

        int samples0 = reentryFaceSampleCount(maxNegX, safeTurb);
        int samples1 = reentryFaceSampleCount(maxPosX, safeTurb);
        int samples2 = reentryFaceSampleCount(maxTop, safeTurb);
        int samples3 = reentryFaceSampleCount(maxBottom, safeTurb);
        int samples4 = reentryFaceSampleCount(maxNegZ, safeTurb);
        int samples5 = reentryFaceSampleCount(maxPosZ, safeTurb);
        int totalSamples = samples0 + samples1 + samples2 + samples3 + samples4 + samples5;
        double maxEnvelope = Math.max(Math.max(Math.max(0.0, maxNegX), Math.max(0.0, maxPosX)),
                Math.max(Math.max(Math.max(0.0, maxTop), Math.max(0.0, maxBottom)),
                        Math.max(Math.max(0.0, maxNegZ), Math.max(0.0, maxPosZ)))) + safeTurb;
        if (totalSamples <= 0 || maxEnvelope >= boxSide) {
            int reseed = SnowFlakes.hash(flake ^ (frameCounter * 0x9e3779b9));
            double depthUnit = ((SnowFlakes.hash(reseed + 2) >>> 8) + 0.5) * UNIT_SCALE;
            double firstUnit = ((SnowFlakes.hash(reseed + 3) >>> 8) + 0.5) * UNIT_SCALE;
            double secondUnit = ((SnowFlakes.hash(reseed + 4) >>> 8) + 0.5) * UNIT_SCALE;
            offsetOut[0] = (depthUnit - 0.5) * boxSide;
            offsetOut[1] = (firstUnit - 0.5) * boxSide;
            offsetOut[2] = (secondUnit - 0.5) * boxSide;
            return;
        }

        int[] faceSamples = {samples0, samples1, samples2, samples3, samples4, samples5};
        double weightSum = 0.0;
        boolean found = false;
        double bestX = 0.0;
        double bestY = 0.0;
        double bestZ = 0.0;
        boolean hasFallback = false;
        double fallbackX = 0.0;
        double fallbackY = 0.0;
        double fallbackZ = 0.0;
        double fallbackInward = -Double.MAX_VALUE;
        int candidateIndex = 0;
        boolean checkInteriorHorizontal = hasCavity || safeTurb > 0.0;

        for (int face = 0; face < 6; face++) {
            int sampleCount = faceSamples[face];
            if (sampleCount <= 0) {
                continue;
            }
            double invCount = 1.0 / sampleCount;
            int axis = face < 2 ? 0 : (face < 4 ? 1 : 2);
            double inwardSign = (face == 0 || face == 3 || face == 4) ? 1.0 : -1.0;
            double normalX = axis == 0 ? inwardSign : 0.0;
            double normalY = axis == 1 ? inwardSign : 0.0;
            double normalZ = axis == 2 ? inwardSign : 0.0;
            boolean checkInterior = axis != 1 && checkInteriorHorizontal;
            for (int sampleIndex = 0; sampleIndex < sampleCount; sampleIndex++) {
                int reseed = SnowFlakes.hash(flake ^ (frameCounter * 0x9e3779b9) ^ (candidateIndex * 0x85ebca6b));
                candidateIndex++;
                double depthUnit = ((SnowFlakes.hash(reseed + 2) >>> 8) + 0.5) * UNIT_SCALE;
                double firstUnit = ((SnowFlakes.hash(reseed + 3) >>> 8) + 0.5) * UNIT_SCALE;
                double secondUnit = ((SnowFlakes.hash(reseed + 4) >>> 8) + 0.5) * UNIT_SCALE;
                double selectUnit = ((SnowFlakes.hash(reseed + 6) >>> 8) + 0.5) * UNIT_SCALE;
                double faceX;
                double faceY;
                double faceZ;
                if (axis == 0) {
                    faceX = -inwardSign * halfSide;
                    faceY = (firstUnit - 0.5) * boxSide;
                    faceZ = (secondUnit - 0.5) * boxSide;
                } else if (axis == 1) {
                    faceX = (firstUnit - 0.5) * boxSide;
                    faceY = -inwardSign * halfSide;
                    faceZ = (secondUnit - 0.5) * boxSide;
                } else {
                    faceX = (firstUnit - 0.5) * boxSide;
                    faceY = (secondUnit - 0.5) * boxSide;
                    faceZ = -inwardSign * halfSide;
                }
                double probeX = faceX + normalX * REENTRY_FACE_INSET;
                double probeY = faceY + normalY * REENTRY_FACE_INSET;
                double probeZ = faceZ + normalZ * REENTRY_FACE_INSET;
                stepLookup.relativeStepAt(probeX, probeY, probeZ, stepScratch);
                double localInward = stepScratch[0] * normalX + stepScratch[1] * normalY + stepScratch[2] * normalZ;
                if (!hasFallback || localInward > fallbackInward) {
                    double fallbackDepth = depthUnit * Math.min(Math.max(0.0, localInward), boxSide);
                    fallbackX = Math.max(-halfSide, Math.min(halfSide, faceX + normalX * fallbackDepth));
                    fallbackY = Math.max(-halfSide, Math.min(halfSide, faceY + normalY * fallbackDepth));
                    fallbackZ = Math.max(-halfSide, Math.min(halfSide, faceZ + normalZ * fallbackDepth));
                    fallbackInward = localInward;
                    hasFallback = true;
                }
                if (localInward > 0.0) {
                    double effectiveInward = localInward;
                    double depth = depthUnit * Math.min(localInward, boxSide);
                    double candX = Math.max(-halfSide, Math.min(halfSide, faceX + normalX * depth));
                    double candY = Math.max(-halfSide, Math.min(halfSide, faceY + normalY * depth));
                    double candZ = Math.max(-halfSide, Math.min(halfSide, faceZ + normalZ * depth));
                    if (checkInterior) {
                        stepLookup.relativeStepAt(candX, candY, candZ, stepScratch);
                        double interiorInward = stepScratch[0] * normalX + stepScratch[1] * normalY
                                + stepScratch[2] * normalZ;
                        effectiveInward = Math.min(localInward, Math.max(0.0, interiorInward));
                        if (effectiveInward > 0.0) {
                            depth = depthUnit * Math.min(effectiveInward, boxSide);
                            candX = Math.max(-halfSide, Math.min(halfSide, faceX + normalX * depth));
                            candY = Math.max(-halfSide, Math.min(halfSide, faceY + normalY * depth));
                            candZ = Math.max(-halfSide, Math.min(halfSide, faceZ + normalZ * depth));
                        }
                    }
                    if (effectiveInward > 0.0) {
                        double weight = effectiveInward * invCount;
                        weightSum += weight;
                        if (!found || selectUnit * weightSum < weight) {
                            bestX = candX;
                            bestY = candY;
                            bestZ = candZ;
                            found = true;
                        }
                    }
                }
            }
        }

        if (found) {
            offsetOut[0] = bestX;
            offsetOut[1] = bestY;
            offsetOut[2] = bestZ;
        } else {
            offsetOut[0] = fallbackX;
            offsetOut[1] = fallbackY;
            offsetOut[2] = fallbackZ;
        }
    }

    private static int reentryFaceSampleCount(double maxMeanInward, double turbulenceStep) {
        if (maxMeanInward > 1.0e-7) {
            return REENTRY_INFLOW_FACE_SAMPLES;
        }
        if (turbulenceStep > 0.0) {
            return REENTRY_TURB_FACE_SAMPLES;
        }
        return 0;
    }

    /**
     * Computes a stopped falling flake's drift velocity using its own column's cavity braking height, downdraft, and
     * local divergence-free turbulence so stopped flakes obey the same boundary flux as box-face re-entry without
     * piling up on crosswind walls or depressing live snow density. Matches snowStoppedVelocity in
     * snow_flake_update.fsh.
     */
    public static void stoppedVelocity(double worldY, double flakeBrakeHeight, double brakeLength, double windX,
            double windZ, double ownFall, double cavityDowndraft, double turbX, double turbY, double turbZ,
            double[] velocityOut) {
        double windScale = brakeWindScaleAt(worldY, flakeBrakeHeight, brakeLength);
        double windSpeed = Math.hypot(windX, windZ);
        double downdraft = cavityDowndraftVelocity(windSpeed, windScale, cavityDowndraft);
        velocityOut[0] = (windX + turbX) * windScale;
        velocityOut[1] = -ownFall + downdraft + turbY * windScale;
        velocityOut[2] = (windZ + turbZ) * windScale;
    }

    private static double turbulentSideFluxArea(double yMin, double yMax, double windStep, double cameraStep,
            double turbStep, double brakeHeight, double brakeLength, double inwardSign) {
        double yBot = Math.max(yMin, Math.min(yMax, brakeHeight - brakeLength));
        double yTop = Math.max(yMin, Math.min(yMax, brakeHeight));
        double area = SnowFlakes.inflowFlux(inwardSign * (windStep * CAVITY_WIND_FLOOR - cameraStep),
                turbStep * CAVITY_WIND_FLOOR) * Math.max(0.0, yBot - yMin);
        double rampSpan = yTop - yBot;
        if (rampSpan > 0.0) {
            double binWidth = rampSpan * 0.25;
            for (int bin = 0; bin < 4; bin++) {
                double midY = yBot + (bin + 0.5) * binWidth;
                double scale = brakeWindScaleAt(midY, brakeHeight, brakeLength);
                area += SnowFlakes.inflowFlux(inwardSign * (windStep * scale - cameraStep), turbStep * scale)
                        * binWidth;
            }
        }
        area += SnowFlakes.inflowFlux(inwardSign * (windStep - cameraStep), turbStep) * Math.max(0.0, yMax - yTop);
        return area;
    }

    private static double sampleTurbulentSideHeight(double yMin, double yMax, double windStep, double cameraStep,
            double turbStep, double brakeHeight, double brakeLength, double inwardSign, double unit) {
        double yBot = Math.max(yMin, Math.min(yMax, brakeHeight - brakeLength));
        double yTop = Math.max(yMin, Math.min(yMax, brakeHeight));
        double areaFloor = SnowFlakes.inflowFlux(inwardSign * (windStep * CAVITY_WIND_FLOOR - cameraStep),
                turbStep * CAVITY_WIND_FLOOR) * Math.max(0.0, yBot - yMin);
        double rampSpan = yTop - yBot;
        double binWidth = rampSpan > 0.0 ? rampSpan * 0.25 : 0.0;
        double binArea0 = 0.0;
        double binArea1 = 0.0;
        double binArea2 = 0.0;
        double binArea3 = 0.0;
        if (rampSpan > 0.0) {
            double scale0 = brakeWindScaleAt(yBot + 0.5 * binWidth, brakeHeight, brakeLength);
            double scale1 = brakeWindScaleAt(yBot + 1.5 * binWidth, brakeHeight, brakeLength);
            double scale2 = brakeWindScaleAt(yBot + 2.5 * binWidth, brakeHeight, brakeLength);
            double scale3 = brakeWindScaleAt(yBot + 3.5 * binWidth, brakeHeight, brakeLength);
            binArea0 = SnowFlakes.inflowFlux(inwardSign * (windStep * scale0 - cameraStep), turbStep * scale0)
                    * binWidth;
            binArea1 = SnowFlakes.inflowFlux(inwardSign * (windStep * scale1 - cameraStep), turbStep * scale1)
                    * binWidth;
            binArea2 = SnowFlakes.inflowFlux(inwardSign * (windStep * scale2 - cameraStep), turbStep * scale2)
                    * binWidth;
            binArea3 = SnowFlakes.inflowFlux(inwardSign * (windStep * scale3 - cameraStep), turbStep * scale3)
                    * binWidth;
        }
        double areaAbove = SnowFlakes.inflowFlux(inwardSign * (windStep - cameraStep), turbStep)
                * Math.max(0.0, yMax - yTop);
        double totalArea = areaFloor + binArea0 + binArea1 + binArea2 + binArea3 + areaAbove;
        if (!(totalArea > 0.0)) {
            return yMin + unit * (yMax - yMin);
        }
        double target = unit * totalArea;
        if (target < areaFloor) {
            return yMin + clamp(target / areaFloor) * (yBot - yMin);
        }
        target -= areaFloor;
        if (target < binArea0) {
            return yBot + clamp(target / binArea0) * binWidth;
        }
        target -= binArea0;
        if (target < binArea1) {
            return yBot + binWidth + clamp(target / binArea1) * binWidth;
        }
        target -= binArea1;
        if (target < binArea2) {
            return yBot + 2.0 * binWidth + clamp(target / binArea2) * binWidth;
        }
        target -= binArea2;
        if (target < binArea3) {
            return yBot + 3.0 * binWidth + clamp(target / binArea3) * binWidth;
        }
        target -= binArea3;
        if (areaAbove > 0.0) {
            return yTop + clamp(target / areaAbove) * (yMax - yTop);
        }
        return yTop;
    }

    private static double sideRampIntegral(double a, double b, double windStep, double cameraStep, double brakeHeight,
            double brakeLength) {
        double span = b - a;
        if (!(span > 0.0) || !(brakeLength > 0.0)) {
            return 0.0;
        }
        double rampStart = brakeHeight - brakeLength;
        double ta = clamp((a - rampStart) / brakeLength);
        double tb = clamp((b - rampStart) / brakeLength);
        double polyA = ta * ta * ta * (1.0 - 0.5 * ta);
        double polyB = tb * tb * tb * (1.0 - 0.5 * tb);
        return (windStep * CAVITY_WIND_FLOOR - cameraStep) * span
                + windStep * (1.0 - CAVITY_WIND_FLOOR) * brakeLength * (polyB - polyA);
    }

    private static double sideSignSplit(double yBot, double yTop, double windStep, double cameraStep,
            double brakeHeight, double brakeLength) {
        if (!(yTop > yBot) || !(brakeLength > 0.0) || !(Math.abs(windStep) > 1.0e-9)) {
            return yTop;
        }
        double targetScale = cameraStep / windStep;
        double botScale = brakeWindScaleAt(yBot, brakeHeight, brakeLength);
        double topScale = brakeWindScaleAt(yTop, brakeHeight, brakeLength);
        if (targetScale > botScale && targetScale < topScale && targetScale > CAVITY_WIND_FLOOR
                && targetScale < 1.0) {
            double share = (targetScale - CAVITY_WIND_FLOOR) / (1.0 - CAVITY_WIND_FLOOR);
            double sineArg = Math.max(-1.0, Math.min(1.0, 1.0 - 2.0 * share));
            double tRoot = 0.5 - Math.sin(Math.asin(sineArg) / 3.0);
            double root = brakeHeight - brakeLength + brakeLength * tRoot;
            return Math.max(yBot, Math.min(yTop, root));
        }
        return yTop;
    }

    private static double sideFluxArea(double yMin, double yMax, double windStep, double cameraStep,
            double brakeHeight, double brakeLength) {
        double yBot = Math.max(yMin, Math.min(yMax, brakeHeight - brakeLength));
        double yTop = Math.max(yMin, Math.min(yMax, brakeHeight));
        double areaFloor = Math.abs(windStep * CAVITY_WIND_FLOOR - cameraStep) * Math.max(0.0, yBot - yMin);
        double split = sideSignSplit(yBot, yTop, windStep, cameraStep, brakeHeight, brakeLength);
        double areaRamp1 = Math.abs(sideRampIntegral(yBot, split, windStep, cameraStep, brakeHeight, brakeLength));
        double areaRamp2 = Math.abs(sideRampIntegral(split, yTop, windStep, cameraStep, brakeHeight, brakeLength));
        double areaAbove = Math.abs(windStep - cameraStep) * Math.max(0.0, yMax - yTop);
        return areaFloor + areaRamp1 + areaRamp2 + areaAbove;
    }

    private static double sampleSideHeight(double yMin, double yMax, double windStep, double cameraStep,
            double brakeHeight, double brakeLength, double unit) {
        double yBot = Math.max(yMin, Math.min(yMax, brakeHeight - brakeLength));
        double yTop = Math.max(yMin, Math.min(yMax, brakeHeight));
        double areaFloor = Math.abs(windStep * CAVITY_WIND_FLOOR - cameraStep) * Math.max(0.0, yBot - yMin);
        double split = sideSignSplit(yBot, yTop, windStep, cameraStep, brakeHeight, brakeLength);
        double areaRamp1 = Math.abs(sideRampIntegral(yBot, split, windStep, cameraStep, brakeHeight, brakeLength));
        double areaRamp2 = Math.abs(sideRampIntegral(split, yTop, windStep, cameraStep, brakeHeight, brakeLength));
        double areaAbove = Math.abs(windStep - cameraStep) * Math.max(0.0, yMax - yTop);
        double totalArea = areaFloor + areaRamp1 + areaRamp2 + areaAbove;
        if (!(totalArea > 0.0)) {
            return yMin + unit * (yMax - yMin);
        }
        double target = unit * totalArea;
        if (target < areaFloor) {
            return yMin + clamp(target / areaFloor) * (yBot - yMin);
        }
        target -= areaFloor;
        if (target < areaRamp1) {
            return solveSideRampHeight(yBot, split, target, windStep, cameraStep, brakeHeight, brakeLength);
        }
        target -= areaRamp1;
        if (target < areaRamp2) {
            return solveSideRampHeight(split, yTop, target, windStep, cameraStep, brakeHeight, brakeLength);
        }
        target -= areaRamp2;
        if (areaAbove > 0.0) {
            return yTop + clamp(target / areaAbove) * (yMax - yTop);
        }
        return yTop;
    }

    private static double solveSideRampHeight(double a, double b, double targetArea, double windStep,
            double cameraStep, double brakeHeight, double brakeLength) {
        double lo = a;
        double hi = b;
        double y = 0.5 * (lo + hi);
        for (int iter = 0; iter < 8; iter++) {
            double fVal = Math.abs(sideRampIntegral(a, y, windStep, cameraStep, brakeHeight, brakeLength))
                    - targetArea;
            if (fVal < 0.0) {
                lo = y;
            } else {
                hi = y;
            }
            double deriv = Math.abs(windStep * brakeWindScaleAt(y, brakeHeight, brakeLength) - cameraStep);
            double next = deriv > 1.0e-7 ? y - fVal / deriv : 0.5 * (lo + hi);
            if (!(next > lo && next < hi)) {
                next = 0.5 * (lo + hi);
            }
            y = next;
        }
        return y;
    }

    /**
     * Runs the exact 3-pass GPU smoothed terrain algorithm (valid-only 2x2 downsample plus separable normalized
     * Gaussian) on the CPU in single precision, matching snow_smooth_build.fsh.
     * @param windowSize the fine window size in blocks (a multiple of SMOOTH_SCALE)
     * @param output receives smoothSize by smoothSize heights (z outer, x inner)
     * @param scratchA working array of at least 2 * smoothSize * smoothSize floats
     * @param scratchB working array of at least 2 * smoothSize * smoothSize floats
     */
    public static void buildSmoothHeights(int windowSize, HeightLookup heights, int windowMinX, int windowMinZ,
            float[] output, float[] scratchA, float[] scratchB) {
        int smoothSize = windowSize / SMOOTH_SCALE;
        float sigmaTexels = (float) SMOOTH_SIGMA_TEXELS;
        float minWeight = (float) SMOOTH_MINIMUM_WEIGHT;
        float noHeight = (float) NO_HEIGHT;

        // Pass 0: valid-only 2x2 downsample into scratchA as (weightedSum, weight):
        for (int tz = 0; tz < smoothSize; tz++) {
            int rowBase = tz * smoothSize;
            int worldBaseZ = windowMinZ + tz * SMOOTH_SCALE;
            for (int tx = 0; tx < smoothSize; tx++) {
                int worldBaseX = windowMinX + tx * SMOOTH_SCALE;
                float sum = 0.0F;
                float count = 0.0F;
                for (int oz = 0; oz < SMOOTH_SCALE; oz++) {
                    for (int ox = 0; ox < SMOOTH_SCALE; ox++) {
                        short height = heights.heightAt(worldBaseX + ox, worldBaseZ + oz);
                        if (height > FarHeights.UNKNOWN) {
                            sum += height;
                            count += 1.0F;
                        }
                    }
                }
                int pair = (rowBase + tx) * 2;
                scratchA[pair] = sum * 0.25F;
                scratchA[pair + 1] = count * 0.25F;
            }
        }

        // Precompute 1D Gaussian weights matching exp(-0.5 * (offset / sigma)^2):
        float[] weights = new float[2 * SMOOTH_KERNEL_RADIUS + 1];
        for (int offset = -SMOOTH_KERNEL_RADIUS; offset <= SMOOTH_KERNEL_RADIUS; offset++) {
            float scaled = offset / sigmaTexels;
            weights[offset + SMOOTH_KERNEL_RADIUS] = (float) Math.exp(-0.5 * scaled * scaled);
        }

        // Pass 1: horizontal Gaussian along x from scratchA into scratchB:
        for (int tz = 0; tz < smoothSize; tz++) {
            int rowBase = tz * smoothSize;
            for (int tx = 0; tx < smoothSize; tx++) {
                float accValue = 0.0F;
                float accWeight = 0.0F;
                for (int offset = -SMOOTH_KERNEL_RADIUS; offset <= SMOOTH_KERNEL_RADIUS; offset++) {
                    int sampleX = tx + offset;
                    if (sampleX >= 0 && sampleX < smoothSize) {
                        float weight = weights[offset + SMOOTH_KERNEL_RADIUS];
                        int pair = (rowBase + sampleX) * 2;
                        accValue += weight * scratchA[pair];
                        accWeight += weight * scratchA[pair + 1];
                    }
                }
                int dest = (rowBase + tx) * 2;
                scratchB[dest] = accValue;
                scratchB[dest + 1] = accWeight;
            }
        }

        // Pass 2: vertical Gaussian along z from scratchB into output, normalized by weight sum:
        for (int tz = 0; tz < smoothSize; tz++) {
            int rowBase = tz * smoothSize;
            for (int tx = 0; tx < smoothSize; tx++) {
                float accValue = 0.0F;
                float accWeight = 0.0F;
                for (int offset = -SMOOTH_KERNEL_RADIUS; offset <= SMOOTH_KERNEL_RADIUS; offset++) {
                    int sampleZ = tz + offset;
                    if (sampleZ >= 0 && sampleZ < smoothSize) {
                        float weight = weights[offset + SMOOTH_KERNEL_RADIUS];
                        int pair = (sampleZ * smoothSize + tx) * 2;
                        accValue += weight * scratchB[pair];
                        accWeight += weight * scratchB[pair + 1];
                    }
                }
                output[rowBase + tx] = accWeight > minWeight ? accValue / accWeight : noHeight;
            }
        }
    }

    /**
     * Independent brute-force 2D normalized Gaussian over the coarse 2x2 blocks around (texelX, texelZ), for verifying
     * buildSmoothHeights in GameTests.
     */
    public static float bruteForceSmoothTexel(int windowSize, HeightLookup heights, int windowMinX, int windowMinZ,
            int texelX, int texelZ) {
        int smoothSize = windowSize / SMOOTH_SCALE;
        double accValue = 0.0;
        double accWeight = 0.0;
        for (int dz = -SMOOTH_KERNEL_RADIUS; dz <= SMOOTH_KERNEL_RADIUS; dz++) {
            int sampleZ = texelZ + dz;
            if (sampleZ < 0 || sampleZ >= smoothSize) {
                continue;
            }
            double wz = Math.exp(-0.5 * (dz / SMOOTH_SIGMA_TEXELS) * (dz / SMOOTH_SIGMA_TEXELS));
            int worldBaseZ = windowMinZ + sampleZ * SMOOTH_SCALE;
            for (int dx = -SMOOTH_KERNEL_RADIUS; dx <= SMOOTH_KERNEL_RADIUS; dx++) {
                int sampleX = texelX + dx;
                if (sampleX < 0 || sampleX >= smoothSize) {
                    continue;
                }
                double wx = Math.exp(-0.5 * (dx / SMOOTH_SIGMA_TEXELS) * (dx / SMOOTH_SIGMA_TEXELS));
                double weight = wx * wz;
                int worldBaseX = windowMinX + sampleX * SMOOTH_SCALE;
                double sum = 0.0;
                double count = 0.0;
                for (int oz = 0; oz < SMOOTH_SCALE; oz++) {
                    for (int ox = 0; ox < SMOOTH_SCALE; ox++) {
                        short height = heights.heightAt(worldBaseX + ox, worldBaseZ + oz);
                        if (height > FarHeights.UNKNOWN) {
                            sum += height;
                            count += 1.0;
                        }
                    }
                }
                accValue += weight * (sum * 0.25);
                accWeight += weight * (count * 0.25);
            }
        }
        return accWeight > SMOOTH_MINIMUM_WEIGHT ? (float) (accValue / accWeight) : (float) NO_HEIGHT;
    }

    /**
     * Valid-only bilinear sample of the coarse smoothed terrain surface S at a horizontal offset in blocks from
     * (smoothMinX, smoothMinZ), ignoring any NO_HEIGHT neighbor texels so sentinel values never bleed in. Matches
     * snowSmoothHeightAt in snow_lee.glsl and snow_lee_build.fsh.
     */
    public static float sampleSmoothBilinear(float[] smoothMap, int smoothSize, double fromSmoothMinX,
            double fromSmoothMinZ) {
        double windowSpan = smoothSize * (double) SMOOTH_SCALE;
        if (fromSmoothMinX < 0.0 || fromSmoothMinX >= windowSpan
                || fromSmoothMinZ < 0.0 || fromSmoothMinZ >= windowSpan) {
            return (float) NO_HEIGHT;
        }
        double fx = fromSmoothMinX / SMOOTH_SCALE - 0.5;
        double fz = fromSmoothMinZ / SMOOTH_SCALE - 0.5;
        int x0 = (int) Math.floor(fx);
        int z0 = (int) Math.floor(fz);
        double tx = clamp(fx - x0);
        double tz = clamp(fz - z0);
        int cx0 = Math.max(0, Math.min(smoothSize - 1, x0));
        int cz0 = Math.max(0, Math.min(smoothSize - 1, z0));
        int cx1 = Math.max(0, Math.min(smoothSize - 1, x0 + 1));
        int cz1 = Math.max(0, Math.min(smoothSize - 1, z0 + 1));
        float s00 = smoothMap[cz0 * smoothSize + cx0];
        float s10 = smoothMap[cz0 * smoothSize + cx1];
        float s01 = smoothMap[cz1 * smoothSize + cx0];
        float s11 = smoothMap[cz1 * smoothSize + cx1];
        double w00 = (1.0 - tx) * (1.0 - tz);
        double w10 = tx * (1.0 - tz);
        double w01 = (1.0 - tx) * tz;
        double w11 = tx * tz;
        double sum = 0.0;
        double weightSum = 0.0;
        if (s00 > NO_HEIGHT_THRESHOLD) {
            sum += s00 * w00;
            weightSum += w00;
        }
        if (s10 > NO_HEIGHT_THRESHOLD) {
            sum += s10 * w10;
            weightSum += w10;
        }
        if (s01 > NO_HEIGHT_THRESHOLD) {
            sum += s01 * w01;
            weightSum += w01;
        }
        if (s11 > NO_HEIGHT_THRESHOLD) {
            sum += s11 * w11;
            weightSum += w11;
        }
        if (!(weightSum > 0.0)) {
            return (float) NO_HEIGHT;
        }
        return (float) (sum / weightSum);
    }

    private static final float[] ACROSS_SMOOTH_WEIGHTS = buildAcrossSmoothWeights();

    private static float[] buildAcrossSmoothWeights() {
        float[] weights = new float[2 * ACROSS_SMOOTH_RADIUS + 1];
        float sigma = (float) ACROSS_SMOOTH_SIGMA;
        for (int offset = -ACROSS_SMOOTH_RADIUS; offset <= ACROSS_SMOOTH_RADIUS; offset++) {
            float scaled = offset / sigma;
            weights[offset + ACROSS_SMOOTH_RADIUS] = (float) Math.exp(-0.5 * scaled * scaled);
        }
        return weights;
    }

    /**
     * Soft-caps positive macro relief H - S above RELIEF_CAP_KNEE with an exponential tail approaching
     * RELIEF_CAP_KNEE + RELIEF_CAP_TAIL, matching softCapRelief in snow_lee_build.fsh.
     */
    public static float softCapRelief(float relief) {
        float knee = (float) RELIEF_CAP_KNEE;
        if (!(relief > knee)) {
            return relief;
        }
        float tail = (float) RELIEF_CAP_TAIL;
        return knee + tail * (1.0F - (float) Math.exp(-(relief - knee) / tail));
    }

    /**
     * Runs the exact GPU 3-channel resample, doubling scan, across-wind minimum, relief/bluff wake combination
     * h = min(raw, max(S + rel, bluff)), across-wind opening and Gaussian smoothing, and terrain-following slope
     * clamp(w . grad S, -1, 1) on the CPU in single precision, matching snow_lee_build.fsh.
     */
    public static void scan(int mapSize, int[] strides, HeightLookup heights, float[] smoothMap, int smoothSize,
            int smoothMinX, int smoothMinZ, int anchorX, int anchorZ, int windowMinX, int windowMinZ, int windowSize,
            double dirX, double dirZ, double slope, boolean applyAcrossMin, float[] leeOutput, float[] slopeOutput,
            float[] rawScratchA, float[] rawScratchB, float[] relScratchA, float[] relScratchB) {
        float halfSize = mapSize * 0.5F;
        float floatDirX = (float) dirX;
        float floatDirZ = (float) dirZ;
        float floatSlope = (float) slope;
        float bluffSlope = Math.max(floatSlope, (float) BLUFF_WAKE_SLOPE);
        float noHeight = (float) NO_HEIGHT;
        float threshold = (float) NO_HEIGHT_THRESHOLD;
        float sampleOffset = (float) SAMPLE_OFFSET;
        float gradientStep = (float) SMOOTH_GRADIENT_STEP;
        float anchorFromSmoothX = anchorX - smoothMinX;
        float anchorFromSmoothZ = anchorZ - smoothMinZ;

        int texelCount = mapSize * mapSize;
        float[] rawSource = rawScratchA;
        float[] rawTarget = rawScratchB;
        float[] relSource = relScratchA;
        float[] relTarget = relScratchB;
        float[] bluffSource = new float[texelCount];
        float[] bluffTarget = new float[texelCount];
        float[] pass8Lee = applyAcrossMin ? new float[texelCount] : leeOutput;

        // Pass 0: two-tap along-wind resample at t = 1 for raw height H, soft-capped relief, and steep bluff wake:
        for (int iy = 0; iy < mapSize; iy++) {
            float s = iy - halfSize + 0.5F;
            int row = iy * mapSize;
            for (int ix = 0; ix < mapSize; ix++) {
                float upwindU = ix - halfSize + 0.5F - 1.0F;
                float first = sampleWorldHeight(heights, anchorX, anchorZ, windowMinX, windowMinZ, windowSize,
                        upwindU - sampleOffset, s, floatDirX, floatDirZ);
                float second = sampleWorldHeight(heights, anchorX, anchorZ, windowMinX, windowMinZ, windowSize,
                        upwindU + sampleOffset, s, floatDirX, floatDirZ);
                float height = Math.max(first, second);
                if (height > threshold) {
                    rawSource[row + ix] = height - floatSlope;
                    float smoothUpwind = sampleSmoothWind(smoothMap, smoothSize, anchorFromSmoothX, anchorFromSmoothZ,
                            upwindU, s, floatDirX, floatDirZ);
                    relSource[row + ix] = smoothUpwind > threshold
                            ? softCapRelief(height - smoothUpwind) - floatSlope : noHeight;
                    bluffSource[row + ix] = height - bluffSlope;
                } else {
                    rawSource[row + ix] = noHeight;
                    relSource[row + ix] = noHeight;
                    bluffSource[row + ix] = noHeight;
                }
            }
        }

        // Passes 1 to strides.length: doubling max-plus scan on all three channels; final scan combines with S:
        for (int pass = 0; pass < strides.length; pass++) {
            int stride = strides[pass];
            boolean finalPass = pass == strides.length - 1;
            float stepDrop = floatSlope * stride;
            float bluffStepDrop = bluffSlope * stride;
            for (int iy = 0; iy < mapSize; iy++) {
                int row = iy * mapSize;
                int minusRow = Math.max(iy - 1, 0) * mapSize;
                int plusRow = Math.min(iy + 1, mapSize - 1) * mapSize;
                float s = iy - halfSize + 0.5F;
                for (int ix = 0; ix < mapSize; ix++) {
                    if (!finalPass) {
                        rawTarget[row + ix] = scanTexel(rawSource, row, ix, stride, stepDrop, threshold);
                        relTarget[row + ix] = scanTexel(relSource, row, ix, stride, stepDrop, threshold);
                        bluffTarget[row + ix] = scanTexel(bluffSource, row, ix, stride, bluffStepDrop, threshold);
                        continue;
                    }
                    float rawValue = scanTexel(rawSource, row, ix, stride, stepDrop, threshold);
                    float relValue = scanTexel(relSource, row, ix, stride, stepDrop, threshold);
                    float bluffValue = scanTexel(bluffSource, row, ix, stride, bluffStepDrop, threshold);
                    if (applyAcrossMin) {
                        float rawMinus = scanTexel(rawSource, minusRow, ix, stride, stepDrop, threshold);
                        float rawPlus = scanTexel(rawSource, plusRow, ix, stride, stepDrop, threshold);
                        rawValue = Math.min(rawValue, Math.min(rawMinus, rawPlus));
                        float relMinus = scanTexel(relSource, minusRow, ix, stride, stepDrop, threshold);
                        float relPlus = scanTexel(relSource, plusRow, ix, stride, stepDrop, threshold);
                        relValue = Math.min(relValue, Math.min(relMinus, relPlus));
                        float bluffMinus = scanTexel(bluffSource, minusRow, ix, stride, bluffStepDrop, threshold);
                        float bluffPlus = scanTexel(bluffSource, plusRow, ix, stride, bluffStepDrop, threshold);
                        bluffValue = Math.min(bluffValue, Math.min(bluffMinus, bluffPlus));
                    }
                    float u = ix - halfSize + 0.5F;
                    float smoothHere = sampleSmoothWind(smoothMap, smoothSize, anchorFromSmoothX, anchorFromSmoothZ,
                            u, s, floatDirX, floatDirZ);
                    float leeHeight;
                    if (!(rawValue > threshold)) {
                        leeHeight = noHeight;
                    } else if (relValue > threshold && smoothHere > threshold) {
                        float wake = smoothHere + relValue;
                        if (bluffValue > threshold) {
                            wake = Math.max(wake, bluffValue);
                        }
                        leeHeight = Math.min(rawValue, wake);
                    } else {
                        leeHeight = rawValue;
                    }
                    pass8Lee[row + ix] = leeHeight;

                    float smoothForward = sampleSmoothWind(smoothMap, smoothSize, anchorFromSmoothX, anchorFromSmoothZ,
                            u + gradientStep, s, floatDirX, floatDirZ);
                    float smoothBackward = sampleSmoothWind(smoothMap, smoothSize, anchorFromSmoothX, anchorFromSmoothZ,
                            u - gradientStep, s, floatDirX, floatDirZ);
                    float terrainSlope = 0.0F;
                    if (smoothForward > threshold && smoothBackward > threshold) {
                        terrainSlope = Math.max(-1.0F, Math.min(1.0F,
                                (smoothForward - smoothBackward) / (2.0F * gradientStep)));
                    }
                    slopeOutput[row + ix] = terrainSlope;
                }
            }
            if (!finalPass) {
                float[] swapRaw = rawSource;
                rawSource = rawTarget;
                rawTarget = swapRaw;
                float[] swapRel = relSource;
                relSource = relTarget;
                relTarget = swapRel;
                float[] swapBluff = bluffSource;
                bluffSource = bluffTarget;
                bluffTarget = swapBluff;
            }
        }

        // Pass 9: 3-texel across-wind max dilation (completing morphological opening) + across-wind Gaussian:
        if (applyAcrossMin) {
            int centerIdx = ACROSS_SMOOTH_RADIUS + 1;
            int tapCount = 2 * ACROSS_SMOOTH_RADIUS + 3;
            float[] window = new float[tapCount];
            for (int iy = 0; iy < mapSize; iy++) {
                int row = iy * mapSize;
                for (int ix = 0; ix < mapSize; ix++) {
                    for (int k = 0; k < tapCount; k++) {
                        int sampleY = Math.max(0, Math.min(mapSize - 1, iy + k - centerIdx));
                        window[k] = pass8Lee[sampleY * mapSize + ix];
                    }
                    float centerDilated = Math.max(window[centerIdx - 1],
                            Math.max(window[centerIdx], window[centerIdx + 1]));
                    if (!(centerDilated > threshold)) {
                        leeOutput[row + ix] = noHeight;
                        continue;
                    }
                    float acc = 0.0F;
                    float weightSum = 0.0F;
                    for (int offset = -ACROSS_SMOOTH_RADIUS; offset <= ACROSS_SMOOTH_RADIUS; offset++) {
                        int idx = offset + centerIdx;
                        float dilated = Math.max(window[idx - 1], Math.max(window[idx], window[idx + 1]));
                        if (dilated > threshold) {
                            float weight = ACROSS_SMOOTH_WEIGHTS[offset + ACROSS_SMOOTH_RADIUS];
                            acc += weight * dilated;
                            weightSum += weight;
                        }
                    }
                    leeOutput[row + ix] = weightSum > 0.0F ? acc / weightSum : noHeight;
                }
            }
        }
    }

    /**
     * Independent brute-force evaluation of one texel (texelX, texelY) of the combined relief lee map over
     * 1 <= t <= reach, including Pass 9 across-wind opening and Gaussian smoothing when applyAcrossMin is true,
     * for verifying scan in GameTests.
     */
    public static float bruteForceLeeTexel(int mapSize, int reach, HeightLookup heights, float[] smoothMap,
            int smoothSize, int smoothMinX, int smoothMinZ, int anchorX, int anchorZ, int windowMinX, int windowMinZ,
            int windowSize, double dirX, double dirZ, double slope, boolean applyAcrossMin, int texelX, int texelY) {
        if (!applyAcrossMin) {
            return bruteForcePass8Texel(mapSize, reach, heights, smoothMap, smoothSize, smoothMinX, smoothMinZ,
                    anchorX, anchorZ, windowMinX, windowMinZ, windowSize, dirX, dirZ, slope, false, texelX, texelY);
        }
        float threshold = (float) NO_HEIGHT_THRESHOLD;
        float noHeight = (float) NO_HEIGHT;
        int centerIdx = ACROSS_SMOOTH_RADIUS + 1;
        int tapCount = 2 * ACROSS_SMOOTH_RADIUS + 3;
        float[] window = new float[tapCount];
        for (int k = 0; k < tapCount; k++) {
            int sampleY = Math.max(0, Math.min(mapSize - 1, texelY + k - centerIdx));
            window[k] = bruteForcePass8Texel(mapSize, reach, heights, smoothMap, smoothSize, smoothMinX, smoothMinZ,
                    anchorX, anchorZ, windowMinX, windowMinZ, windowSize, dirX, dirZ, slope, true, texelX, sampleY);
        }
        float centerDilated = Math.max(window[centerIdx - 1], Math.max(window[centerIdx], window[centerIdx + 1]));
        if (!(centerDilated > threshold)) {
            return noHeight;
        }
        float acc = 0.0F;
        float weightSum = 0.0F;
        for (int offset = -ACROSS_SMOOTH_RADIUS; offset <= ACROSS_SMOOTH_RADIUS; offset++) {
            int idx = offset + centerIdx;
            float dilated = Math.max(window[idx - 1], Math.max(window[idx], window[idx + 1]));
            if (dilated > threshold) {
                float weight = ACROSS_SMOOTH_WEIGHTS[offset + ACROSS_SMOOTH_RADIUS];
                acc += weight * dilated;
                weightSum += weight;
            }
        }
        return weightSum > 0.0F ? acc / weightSum : noHeight;
    }

    private static float bruteForcePass8Texel(int mapSize, int reach, HeightLookup heights, float[] smoothMap,
            int smoothSize, int smoothMinX, int smoothMinZ, int anchorX, int anchorZ, int windowMinX, int windowMinZ,
            int windowSize, double dirX, double dirZ, double slope, boolean applyAcrossMin, int texelX, int texelY) {
        double bluffSlope = Math.max(slope, BLUFF_WAKE_SLOPE);
        float rawValue = bruteForceRawRay(mapSize, reach, heights, anchorX, anchorZ, windowMinX, windowMinZ,
                windowSize, dirX, dirZ, slope, texelX, texelY);
        float relValue = bruteForceRelRay(mapSize, reach, heights, smoothMap, smoothSize, smoothMinX, smoothMinZ,
                anchorX, anchorZ, windowMinX, windowMinZ, windowSize, dirX, dirZ, slope, texelX, texelY);
        float bluffValue = bruteForceRawRay(mapSize, reach, heights, anchorX, anchorZ, windowMinX, windowMinZ,
                windowSize, dirX, dirZ, bluffSlope, texelX, texelY);
        if (applyAcrossMin) {
            int minusY = Math.max(texelY - 1, 0);
            int plusY = Math.min(texelY + 1, mapSize - 1);
            float rawMinus = bruteForceRawRay(mapSize, reach, heights, anchorX, anchorZ, windowMinX, windowMinZ,
                    windowSize, dirX, dirZ, slope, texelX, minusY);
            float rawPlus = bruteForceRawRay(mapSize, reach, heights, anchorX, anchorZ, windowMinX, windowMinZ,
                    windowSize, dirX, dirZ, slope, texelX, plusY);
            rawValue = Math.min(rawValue, Math.min(rawMinus, rawPlus));
            float relMinus = bruteForceRelRay(mapSize, reach, heights, smoothMap, smoothSize, smoothMinX, smoothMinZ,
                    anchorX, anchorZ, windowMinX, windowMinZ, windowSize, dirX, dirZ, slope, texelX, minusY);
            float relPlus = bruteForceRelRay(mapSize, reach, heights, smoothMap, smoothSize, smoothMinX, smoothMinZ,
                    anchorX, anchorZ, windowMinX, windowMinZ, windowSize, dirX, dirZ, slope, texelX, plusY);
            relValue = Math.min(relValue, Math.min(relMinus, relPlus));
            float bluffMinus = bruteForceRawRay(mapSize, reach, heights, anchorX, anchorZ, windowMinX, windowMinZ,
                    windowSize, dirX, dirZ, bluffSlope, texelX, minusY);
            float bluffPlus = bruteForceRawRay(mapSize, reach, heights, anchorX, anchorZ, windowMinX, windowMinZ,
                    windowSize, dirX, dirZ, bluffSlope, texelX, plusY);
            bluffValue = Math.min(bluffValue, Math.min(bluffMinus, bluffPlus));
        }
        float threshold = (float) NO_HEIGHT_THRESHOLD;
        if (!(rawValue > threshold)) {
            return (float) NO_HEIGHT;
        }
        float halfSize = mapSize * 0.5F;
        float u = texelX - halfSize + 0.5F;
        float s = texelY - halfSize + 0.5F;
        float smoothHere = sampleSmoothWind(smoothMap, smoothSize, anchorX - smoothMinX, anchorZ - smoothMinZ,
                u, s, (float) dirX, (float) dirZ);
        if (relValue > threshold && smoothHere > threshold) {
            float wake = smoothHere + relValue;
            if (bluffValue > threshold) {
                wake = Math.max(wake, bluffValue);
            }
            return Math.min(rawValue, wake);
        }
        return rawValue;
    }

    /**
     * Bilinearly samples a wind-aligned lee map channel at a horizontal offset from the map's anchor, matching
     * snowLeeSampleAt in snow_lee.glsl.
     */
    public static float sampleBilinear(float[] map, int mapSize, double offsetX, double offsetZ, double dirX,
            double dirZ) {
        double halfSize = mapSize * 0.5;
        double u = offsetX * dirX + offsetZ * dirZ;
        double s = -offsetX * dirZ + offsetZ * dirX;
        if (Math.abs(u) >= halfSize - 0.5 || Math.abs(s) >= halfSize - 0.5) {
            return (float) NO_HEIGHT;
        }
        double fx = u + halfSize - 0.5;
        double fy = s + halfSize - 0.5;
        int x0 = Math.max(0, Math.min(mapSize - 1, (int) Math.floor(fx)));
        int y0 = Math.max(0, Math.min(mapSize - 1, (int) Math.floor(fy)));
        int x1 = Math.min(mapSize - 1, x0 + 1);
        int y1 = Math.min(mapSize - 1, y0 + 1);
        double tx = clamp(fx - x0);
        double ty = clamp(fy - y0);
        double low = map[y0 * mapSize + x0] + (map[y0 * mapSize + x1] - map[y0 * mapSize + x0]) * tx;
        double high = map[y1 * mapSize + x0] + (map[y1 * mapSize + x1] - map[y1 * mapSize + x0]) * tx;
        return (float) (low + (high - low) * ty);
    }

    private static float bruteForceRawRay(int mapSize, int reach, HeightLookup heights, int anchorX, int anchorZ,
            int windowMinX, int windowMinZ, int windowSize, double dirX, double dirZ, double slope, int texelX,
            int texelY) {
        float halfSize = mapSize * 0.5F;
        float floatDirX = (float) dirX;
        float floatDirZ = (float) dirZ;
        float floatSlope = (float) slope;
        float noHeight = (float) NO_HEIGHT;
        float threshold = (float) NO_HEIGHT_THRESHOLD;
        float sampleOffset = (float) SAMPLE_OFFSET;
        float s = texelY - halfSize + 0.5F;
        float best = noHeight;
        int maxSteps = Math.min(reach, texelX + 1);
        for (int step = 1; step <= maxSteps; step++) {
            float upwindU = texelX - halfSize + 0.5F - step;
            float first = sampleWorldHeight(heights, anchorX, anchorZ, windowMinX, windowMinZ, windowSize,
                    upwindU - sampleOffset, s, floatDirX, floatDirZ);
            float second = sampleWorldHeight(heights, anchorX, anchorZ, windowMinX, windowMinZ, windowSize,
                    upwindU + sampleOffset, s, floatDirX, floatDirZ);
            float height = Math.max(first, second);
            if (height > threshold) {
                best = Math.max(best, height - floatSlope * step);
            }
        }
        return best;
    }

    private static float bruteForceRelRay(int mapSize, int reach, HeightLookup heights, float[] smoothMap,
            int smoothSize, int smoothMinX, int smoothMinZ, int anchorX, int anchorZ, int windowMinX, int windowMinZ,
            int windowSize, double dirX, double dirZ, double slope, int texelX, int texelY) {
        float halfSize = mapSize * 0.5F;
        float floatDirX = (float) dirX;
        float floatDirZ = (float) dirZ;
        float floatSlope = (float) slope;
        float noHeight = (float) NO_HEIGHT;
        float threshold = (float) NO_HEIGHT_THRESHOLD;
        float sampleOffset = (float) SAMPLE_OFFSET;
        float anchorFromSmoothX = anchorX - smoothMinX;
        float anchorFromSmoothZ = anchorZ - smoothMinZ;
        float s = texelY - halfSize + 0.5F;
        float best = noHeight;
        int maxSteps = Math.min(reach, texelX + 1);
        for (int step = 1; step <= maxSteps; step++) {
            float upwindU = texelX - halfSize + 0.5F - step;
            float first = sampleWorldHeight(heights, anchorX, anchorZ, windowMinX, windowMinZ, windowSize,
                    upwindU - sampleOffset, s, floatDirX, floatDirZ);
            float second = sampleWorldHeight(heights, anchorX, anchorZ, windowMinX, windowMinZ, windowSize,
                    upwindU + sampleOffset, s, floatDirX, floatDirZ);
            float height = Math.max(first, second);
            if (height > threshold) {
                float smoothAt = sampleSmoothWind(smoothMap, smoothSize, anchorFromSmoothX, anchorFromSmoothZ,
                        upwindU, s, floatDirX, floatDirZ);
                if (smoothAt > threshold) {
                    best = Math.max(best, softCapRelief(height - smoothAt) - floatSlope * step);
                }
            }
        }
        return best;
    }

    private static float sampleSmoothWind(float[] smoothMap, int smoothSize, float anchorFromSmoothX,
            float anchorFromSmoothZ, float u, float s, float dirX, float dirZ) {
        float dx = u * dirX - s * dirZ;
        float dz = u * dirZ + s * dirX;
        return sampleSmoothBilinear(smoothMap, smoothSize, anchorFromSmoothX + dx, anchorFromSmoothZ + dz);
    }

    private static float scanTexel(float[] source, int row, int ix, int stride, float stepDrop, float threshold) {
        float value = source[row + ix];
        if (ix >= stride) {
            float upwind = source[row + ix - stride];
            if (upwind > threshold) {
                value = Math.max(value, upwind - stepDrop);
            }
        }
        return value;
    }

    private static float sampleWorldHeight(HeightLookup heights, int anchorX, int anchorZ, int windowMinX,
            int windowMinZ, int windowSize, float u, float s, float dirX, float dirZ) {
        float dx = u * dirX - s * dirZ;
        float dz = u * dirZ + s * dirX;
        int columnX = anchorX + (int) Math.floor(dx);
        int columnZ = anchorZ + (int) Math.floor(dz);
        if (columnX < windowMinX || columnX >= windowMinX + windowSize || columnZ < windowMinZ
                || columnZ >= windowMinZ + windowSize) {
            return (float) NO_HEIGHT;
        }
        short height = heights.heightAt(columnX, columnZ);
        if (height <= FarHeights.UNKNOWN) {
            return (float) NO_HEIGHT;
        }
        return height;
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
