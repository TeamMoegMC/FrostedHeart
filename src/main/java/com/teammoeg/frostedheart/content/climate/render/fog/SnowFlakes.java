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
 * The math of the snowflakes near the eye, which snow_flakes.glsl, snow_flake_update.fsh and snow_flakes_draw.glsl
 * repeat on the GPU, so that GameTests can check it.
 * A flake lives in a periodic box of a given side: its position from 0 up to the side stands for its copies at every
 * multiple of the side, and the draw takes the copy nearest the camera. So the box follows the camera without
 * respawning flakes, and every position stays a small number.
 * A flake's own values come from hashes of its index, which is its texel in the state texture, row by row.
 * How many flakes draw follows the fog: the flakes cover a set share of the fog's extinction at the eye, so they thin
 * and thicken with the snowfall, the storm and the height, as the fog does.
 * A flake draws as one of the shapes of FlakeShapeGenerator once it is a few pixels wide, on a tile sized so the shape
 * blocks as much light as a disc of the flake's width, and as a round dot below that.
 * A flake collides with the shapes of SnowShapeVolume. It is tested every SUBSTEP_BLOCKS of its move, and where it hits
 * a shape it stops and leaves a splat on the face it entered. A stopped flake moves on unseen until it leaves the box
 * seen from the camera and comes in at the opposite face as a new flake, which keeps the flakes evenly spread.
 */
public final class SnowFlakes {
    public static final int STATE_WIDTH = 512;
    public static final int STATE_HEIGHT = 256;
    /**
     * The most flakes the state texture holds.
     */
    public static final int CAPACITY = STATE_WIDTH * STATE_HEIGHT;
    /**
     * Consecutive state texels tested per compaction point in snow_flakes_compact.glsl, dividing STATE_WIDTH evenly.
     */
    public static final int COMPACT_GROUP_SIZE = 32;
    /**
     * OpenGL 4.3+ near-field compute fast-path workgroup size, SoA state layout, SSBO capacities, indirect control
     * buffer offsets and bit-packing constants shared by snow_flake_update.comp, snow_flake_look.comp and
     * snow_flakes_draw_indirect.glsl.
     */
    public static final int COMPUTE_GROUP_SIZE = 64;
    public static final int COMPUTE_DISPATCH_GROUPS = CAPACITY / COMPUTE_GROUP_SIZE;
    public static final int COMPUTE_STATE_OFFSET = 0;
    public static final int COMPUTE_SPLAT_OFFSET = CAPACITY;
    public static final int COMPUTE_VELOCITY_OFFSET = 2 * CAPACITY;
    public static final int COMPUTE_STATE_VEC4S = 3 * CAPACITY;
    public static final int COMPUTE_STATE_VEC4_BYTES = 16;
    public static final int COMPUTE_DOT_CAPACITY = CAPACITY;
    public static final int COMPUTE_SHAPE_CAPACITY = CAPACITY;
    public static final int COMPUTE_SPLAT_CAPACITY = CAPACITY;
    public static final int COMPUTE_DOT_RECORD_BYTES = 32;
    public static final int COMPUTE_SHAPE_RECORD_BYTES = 48;
    public static final int COMPUTE_SPLAT_RECORD_BYTES = 64;
    public static final int COMPUTE_BEHIND_DOT_OFFSET = 0;
    public static final int COMPUTE_BEHIND_SHAPE_OFFSET = CAPACITY;
    public static final int COMPUTE_BEHIND_SPLAT_OFFSET = 2 * CAPACITY;
    public static final int COMPUTE_BEHIND_INDEX_ENTRIES = 3 * CAPACITY;
    public static final int COMPUTE_QUAD_VERTICES = 6;
    public static final int COMPUTE_CONTROL_INTS = 32;
    public static final long COMPUTE_DOT_DRAW_OFFSET = 0L;
    public static final long COMPUTE_SHAPE_DRAW_OFFSET = 16L;
    public static final long COMPUTE_SPLAT_DRAW_OFFSET = 32L;
    public static final long COMPUTE_BEHIND_DOT_DRAW_OFFSET = 48L;
    public static final long COMPUTE_BEHIND_SHAPE_DRAW_OFFSET = 64L;
    public static final long COMPUTE_BEHIND_SPLAT_DRAW_OFFSET = 80L;
    public static final int COMPUTE_SHAPE_WEIGHT_MAX = 1023;
    public static final int COMPUTE_SHAPE_WEIGHT_SHIFT = 16;
    public static final int COMPUTE_SHAPE_INDEX_SHIFT = 26;
    public static final int COMPUTE_SHAPE_INDEX_MASK = 0x3F;
    public static final double COMPUTE_MIN_SHAPE_WEIGHT = 0.5 / COMPUTE_SHAPE_WEIGHT_MAX;
    public static final int COMPUTE_TURN_STEPS = 65536;
    public static final int COMPUTE_TURN_MASK = COMPUTE_TURN_STEPS - 1;
    public static final int COMPUTE_TURN_SHIFT = 16;
    /**
     * The flakes over which the last drawn ones fade as the drawn count changes.
     */
    public static final double COUNT_FADE_FLAKES = 1024.0;
    public static final int SALT_LEE = 0;
    public static final int SALT_POSITION_X = 1;
    public static final int SALT_POSITION_Y = 2;
    public static final int SALT_POSITION_Z = 3;
    public static final int SALT_FLUTTER_PHASE = 4;
    public static final int SALT_FALL = 5;
    public static final int SALT_SIZE = 6;
    public static final int SALT_FLUTTER_PERIOD = 7;
    public static final int SALT_FLUTTER_TURN = 8;
    public static final int SALT_FLUTTER_RADIUS = 9;
    public static final int SALT_BRIGHTNESS = 10;
    public static final int SALT_SHELTER = 11;
    public static final int SALT_SHAPE = 12;
    public static final int SALT_TURN = 13;
    public static final int SALT_TILT = 14;
    public static final int SALT_LEAVES = 15;
    /**
     * What the angle of a flake's flutter circle in its state is raised by while the flake is stopped, which is more
     * than a full circle.
     */
    public static final double STOPPED_PHASE = 8.0;
    /**
     * The step between packed (visibility, face) codes in the w of a splat, which holds the seconds since the hit below
     * it, so it must exceed the longest snowSplatSeconds.
     */
    public static final double SPLAT_FACE_STRIDE = 16.0;
    public static final int SPLAT_FACE_COUNT = 6;
    public static final int SPLAT_VISIBILITY_STEPS = 31;
    /**
     * The longest move between two collision tests, in blocks.
     */
    public static final double SUBSTEP_BLOCKS = 0.25;
    public static final int MOST_SUBSTEPS = 16;
    /**
     * The halvings that narrow a hit down from a sub-step to a sixty-fourth of a block.
     */
    public static final int HIT_REFINEMENTS = 4;
    /**
     * Maximum 3D DDA block steps through SnowShapeVolume (Zone 1) during backward entry occlusion.
     */
    public static final int ENTRY_OCCLUSION_ZONE1_MAX_STEPS = 96;
    /**
     * Maximum steps through SnowField (Zone 2, 32 to 64 blocks) during backward entry occlusion.
     */
    public static final int ENTRY_OCCLUSION_ZONE2_MAX_STEPS = 80;
    /**
     * Maximum per-axis block advance per Zone 2 step so a 1-block roof or wall can never be skipped even with hill lift.
     */
    public static final double ENTRY_OCCLUSION_ZONE2_STEP = 0.95;
    /**
     * Horizontal-to-vertical ratio below which a backward entry ray counts as near-vertical for SnowField's exact
     * distance-zero open-sky shortcut.
     */
    public static final double ENTRY_OCCLUSION_VERTICAL_RATIO = 0.05;
    /**
     * What findHit gives when the flake passes, and when it starts inside a shape, which stops it without a splat.
     */
    public static final int NO_HIT = -1;
    public static final int STARTS_INSIDE = -2;
    public static final double SLOWEST_FALL_SHARE = 2.0 / 3.0;
    public static final double FASTEST_FALL_SHARE = 4.0 / 3.0;
    public static final double SMALLEST_SIZE_SHARE = 0.5;
    public static final double LARGEST_SIZE_SHARE = 2.5;
    /**
     * The power of the unit that spreads the size share from the smallest to the largest, so most flakes are small and
     * a few are large clumps, with a mean share of 1.
     */
    public static final double SIZE_SKEW = 3.0;
    public static final double SHORTEST_FLUTTER_PERIOD = 1.2;
    public static final double LONGEST_FLUTTER_PERIOD = 3.0;
    public static final double SMALLEST_FLUTTER_RADIUS_SHARE = 0.5;
    public static final double LARGEST_FLUTTER_RADIUS_SHARE = 1.5;
    /**
     * The cascades of the lamp light field that the look pass reads, as LAMP_READ_CASCADES in lamp_light.glsl with
     * LAMP_NEAR_CASCADES_ONLY defined. Every flake and splat of the near box lies inside the last of them before its
     * blend band.
     */
    public static final int LOOK_LAMP_CASCADES = 2;
    public static final double DIMMEST_BRIGHTNESS_SHARE = 0.85;
    public static final double BRIGHTEST_BRIGHTNESS_SHARE = 1.15;
    /**
     * The width of the snow share over which a flake fades out under cover.
     */
    public static final double SHELTER_SOFTNESS = 0.25;
    /**
     * The mean of the square of a flake's size share, for a size share of SMALLEST_SIZE_SHARE plus the spread times an
     * even unit raised to SIZE_SKEW.
     */
    public static final double MEAN_SQUARED_SIZE_SHARE = SMALLEST_SIZE_SHARE * SMALLEST_SIZE_SHARE
            + 2.0 * SMALLEST_SIZE_SHARE * (LARGEST_SIZE_SHARE - SMALLEST_SIZE_SHARE) / (SIZE_SKEW + 1.0)
            + (LARGEST_SIZE_SHARE - SMALLEST_SIZE_SHARE) * (LARGEST_SIZE_SHARE - SMALLEST_SIZE_SHARE)
            / (2.0 * SIZE_SKEW + 1.0);
    /**
     * The shapes that flakes take, as FlakeShapeGenerator makes them, and the side of each shape's tile in texels.
     */
    public static final int CATEGORY_COUNT = SnowCrystalMix.TYPE_COUNT;
    public static final int SHAPES_PER_CATEGORY = FlakeShapeGenerator.SHAPES_PER_CATEGORY;
    public static final int SHAPE_COUNT = FlakeShapeGenerator.DEFAULT_COUNT;
    public static final int SHAPE_SIZE = FlakeShapeGenerator.DEFAULT_SIZE;
    /**
     * Stride used to pack a flake's chosen shape index above its flutter phase (0..2*pi) inside flakeDrawPos.w.
     */
    public static final double DRAW_SHAPE_STRIDE = 8.0;
    /**
     * Standard gravity in meters per second squared matching SnowCrystalMix.GRAVITY.
     */
    public static final double GRAVITY = SnowCrystalMix.GRAVITY;
    /**
     * Maximum path length in blocks that one update moves a flake including its flutter offset so MOST_SUBSTEPS of
     * SUBSTEP_BLOCKS still cover the collision segment during frame stalls or gusts.
     */
    public static final double MAX_STEP_BLOCKS = 3.5;
    /**
     * Floor in blocks on the allowed center displacement per update even when flutter radius is configured very large.
     */
    public static final double MINIMUM_CENTER_STEP_BLOCKS = 0.25;
    /**
     * Factor 2 / pi in the Gaussian expected-inflow flux formula 0.5 * (m + sqrt(m^2 + (2 / pi) * s^2)).
     */
    public static final double INFLOW_TURBULENCE_FACTOR = 2.0 / Math.PI;
    /**
     * Crystal category ordinal used for near-ground blowing snow grains.
     */
    public static final int CATEGORY_FRAGMENT = FlakeShapeSet.ShapeCategory.FRAGMENT.ordinal();
    /**
     * Offset added to the category stored in velocity.w to mark a blowing grain so role switches trigger immediate
     * placement in the low blowing layer.
     */
    public static final double BLOWING_CATEGORY_OFFSET = 8.0;
    /**
     * Multiples of blowingHeightScale above local noLeavesHeights over which blowing grains enter (1 - e^-3 ~ 95%).
     */
    public static final double BLOWING_ENTRY_HEIGHT_MULTIPLES = 3.0;
    /**
     * Multiples of blowingHeightScale above local noLeavesHeights where lofted blowing grains fade out and recycle.
     */
    public static final double BLOWING_LAYER_TOP_MULTIPLES = 4.0;
    /**
     * Effective height in multiples of blowingHeightScale used to balance open-ground updraft entrainment against side
     * box inflow across the mixed turbulent blowing layer.
     */
    public static final double BLOWING_GROUND_FLUX_HEIGHT_MULTIPLES = 2.0;
    /**
     * Exact integer horizontal spatial repeat of the periodic turbulence tiles for near-ground blowing grains so
     * boundary-layer eddies stay half as wide as high-altitude falling-snow eddies with zero tile wrap seams.
     */
    public static final double BLOWING_TURBULENCE_HORIZONTAL_REPEAT = 2.0;
    /**
     * Vertical aspect ratio alpha per block of blowingHeightScale for divergence-free boundary-layer turbulence
     * squashing (u_y = alpha * v_y(x, y / alpha, z)), keeping div(u) identically zero while preventing tall downdrafts
     * from stripping shallow drift layers bare.
     */
    public static final double BLOWING_TURBULENCE_VERTICAL_ASPECT_PER_SCALE = 0.12;
    public static final double BLOWING_TURBULENCE_MIN_VERTICAL_ASPECT = 0.06;
    public static final double BLOWING_TURBULENCE_MAX_VERTICAL_ASPECT = 0.40;
    /**
     * Clearance in blocks above noLeavesHeights when placing or re-entering a blowing grain.
     */
    public static final double BLOWING_GRAIN_GROUND_CLEARANCE = 0.08;
    /**
     * Maximum height in blocks above local ground over which ground-launched blowing grains fade in smoothly.
     */
    public static final double BLOWING_GROUND_FADE_HEIGHT = 0.2;
    /**
     * Minimum mean width in blocks of a blowing grain so grains stay visible when snowFlakeSize is set small.
     */
    public static final double BLOWING_GRAIN_MINIMUM_SIZE = 0.03;
    /**
     * Minimum per-grain drawn diameter in blocks so blowing grains stay above the sub-pixel drawing floor.
     */
    public static final double BLOWING_GRAIN_MINIMUM_DIAMETER = 0.02;
    /**
     * How far a flake's quad reaches from its middle as a share of its tile's half side, which holds every pixel of a
     * shape, since a shape's bounding box can reach a little past the half side at its corners.
     */
    public static final double SHAPE_REACH = 1.1;
    /**
     * The longest streak of a flake that shows its full shape, in flake radii, so the shape stays readable in wind.
     */
    public static final double LONGEST_SHAPE_STREAK = 1.0;
    /**
     * Discrete box-side scales used when adaptive box shrinking keeps fine cold snow and blizzards dense without
     * exceeding CAPACITY.
     */
    public static final double[] BOX_TIER_SCALES = {1.0, 0.7, 0.5};
    /**
     * Smallest box side allowed for shrunk tiers, matching twice the minimum snowNearRadius setting.
     */
    public static final double MINIMUM_BOX_SIDE = 16.0;
    /**
     * Share of CAPACITY below which an adaptive box tier steps back up to a larger box, avoiding pops near the limit.
     */
    public static final double BOX_TIER_GROW_SHARE = 0.75;
    /**
     * Share of the box side that bounds the fade band before the box faces on smaller adaptive boxes.
     */
    public static final double BOX_FADE_SHARE = 0.15;
    private static final double UNIT_SCALE = 1.0 / 16777216.0;

    private SnowFlakes() {
    }

    /**
     * The 32-bit mix of a value, the same bits as the GLSL snowHash on an unsigned int.
     */
    public static int hash(int value) {
        int mixed = value;
        mixed ^= mixed >>> 16;
        mixed *= 0x7feb352d;
        mixed ^= mixed >>> 15;
        mixed *= 0x846ca68b;
        mixed ^= mixed >>> 16;
        return mixed;
    }

    /**
     * A number from 0 to just below 1 that only the flake and the salt decide.
     */
    public static double unit(int flake, int salt) {
        return (hash(flake * 16 + salt) >>> 8) * UNIT_SCALE;
    }

    /**
     * The flake's fall speed as a share of the median fall speed.
     */
    public static double fallShare(int flake) {
        return mix(SLOWEST_FALL_SHARE, FASTEST_FALL_SHARE, unit(flake, SALT_FALL));
    }

    /**
     * The median flake fall speed in blocks per second for the current storm intensity, keeping plain snowfall at
     * snowFallSpeed when stormIntensity is 0 and blending to blizzardFallSpeed at stormIntensity 1.
     */
    public static double fallSpeed(double snowFallSpeed, double blizzardFallSpeed, double stormIntensity) {
        double snow = Double.isFinite(snowFallSpeed) && snowFallSpeed > 0.0 ? snowFallSpeed : 0.0;
        double blizzard = Double.isFinite(blizzardFallSpeed) && blizzardFallSpeed > 0.0 ? blizzardFallSpeed : snow;
        double storm = Double.isFinite(stormIntensity) ? clamp(stormIntensity) : 0.0;
        return snow + (blizzard - snow) * storm;
    }

    /**
     * The horizontal wind speed in blocks per second that snowflakes and the lee map follow, while the fog keeps the
     * full wind speed.
     */
    public static double windSpeed(double fogWindSpeed, double windShare) {
        if (!(fogWindSpeed > 0.0) || !Double.isFinite(fogWindSpeed) || !(windShare > 0.0)
                || !Double.isFinite(windShare)) {
            return 0.0;
        }
        return fogWindSpeed * clamp(windShare);
    }

    /**
     * The drift cap in blocks sideways per block of base fall for the current storm intensity, keeping plain snowfall
     * at snowMaxDrift when stormIntensity is 0 and blending toward blizzardMaxDrift at stormIntensity 1.
     */
    public static double maxDrift(double snowMaxDrift, double blizzardMaxDrift, double stormIntensity) {
        double snow = Double.isFinite(snowMaxDrift) && snowMaxDrift > 0.0 ? snowMaxDrift : 0.0;
        double blizzard = Double.isFinite(blizzardMaxDrift) && blizzardMaxDrift >= 0.0 ? blizzardMaxDrift : snow;
        double storm = Double.isFinite(stormIntensity) ? clamp(stormIntensity) : 0.0;
        return snow + (blizzard - snow) * storm;
    }

    /**
     * The horizontal speed in blocks per second at which snowflakes drift, approaching maxDrift times fallSpeed
     * smoothly along windSpeed / (1 + windSpeed / limit) so wind rises visibly across light and strong winds without
     * turning ordinary snowfall horizontal. A maxDrift of 0 makes flakes fall straight.
     * @param maxDrift the most blocks a flake drifts sideways for each block of base fall
     */
    public static double driftSpeed(double windSpeed, double fallSpeed, double maxDrift) {
        double limit = maxDrift * fallSpeed;
        if (!(windSpeed > 0.0) || !Double.isFinite(windSpeed) || !(limit > 0.0)) {
            return 0.0;
        }
        if (Double.isInfinite(limit)) {
            return windSpeed;
        }
        return windSpeed / (1.0 + windSpeed / limit);
    }

    /**
     * The flake's width as a share of the mean width.
     */
    public static double sizeShare(int flake) {
        return mix(SMALLEST_SIZE_SHARE, LARGEST_SIZE_SHARE, Math.pow(unit(flake, SALT_SIZE), SIZE_SKEW));
    }

    /**
     * The shape the flake takes, from 0 to SHAPE_COUNT - 1.
     */
    public static int shapeIndex(int flake) {
        return Integer.remainderUnsigned(hash(flake * 16 + SALT_SHAPE), SHAPE_COUNT);
    }

    /**
     * The shape layer in the contiguous category atlas for a flake of the given ShapeCategory ordinal, matching
     * snowFlakeShapeForCategory in snow_flakes.glsl.
     */
    public static int shapeIndexForCategory(int flake, int category) {
        int clampedCategory = Math.max(0, Math.min(CATEGORY_COUNT - 1, category));
        return clampedCategory * SHAPES_PER_CATEGORY
                + Integer.remainderUnsigned(hash(flake * 16 + SALT_SHAPE), SHAPES_PER_CATEGORY);
    }

    /**
     * The clump shape layer used for splats, derived solely from the flake index so a splat on a wall never changes
     * shape when its flake re-enters as another category, matching snowSplatShapeIndex in snow_flakes.glsl.
     */
    public static int splatShapeIndex(int flake) {
        return shapeIndexForCategory(flake, FlakeShapeSet.ShapeCategory.AGGREGATE.ordinal());
    }

    /**
     * Independent uniform hash in [0, 1) used to pick a flake's crystal category when it enters the box on fill or
     * re-entry, matching snowEntryCategoryUnit in snow_flakes.glsl.
     */
    public static double entryCategoryUnit(int flake, int frameCounter) {
        int reseed = hash(flake ^ (frameCounter * 0x9e3779b9));
        return (hash(reseed + 5) >>> 8) * UNIT_SCALE;
    }

    /**
     * Exact aerodynamic response time tau in seconds for a flake of the given category under snowInertia. Zero or
     * negative snowInertia disables inertia.
     */
    public static double responseTimeSeconds(int category, double inertiaSetting) {
        if (!(inertiaSetting > 0.0) || !Double.isFinite(inertiaSetting)) {
            return 0.0;
        }
        return SnowCrystalMix.typeResponseSeconds(category) * inertiaSetting;
    }

    /**
     * Evaluates (1 - exp(-ratio)) / ratio cleanly for all non-negative ratios, using a five-term Taylor series below
     * 0.05 to avoid cancellation in single precision. Matches snowDragPhi1 in snow_flake_update.fsh.
     */
    public static double dragPhi1(double ratio) {
        if (!(ratio > 0.0) || !Double.isFinite(ratio)) {
            return 1.0;
        }
        if (ratio < 0.05) {
            return 1.0 - ratio * (0.5 - ratio * (1.0 / 6.0 - ratio * (1.0 / 24.0 - ratio * (1.0 / 120.0))));
        }
        return (1.0 - Math.exp(-ratio)) / ratio;
    }

    /**
     * Integrates a flake's velocity and displacement over stepSeconds under exponential drag toward target velocity
     * with response time tauSeconds, matching snowDragStep in snow_flake_update.fsh. When tauSeconds is 0, sets
     * velocity directly to target and steps by target * stepSeconds.
     */
    public static void dragStep(double velocityX, double velocityY, double velocityZ, double targetX, double targetY,
            double targetZ, double stepSeconds, double tauSeconds, double[] nextVelocityOut, double[] displacementOut) {
        if (!(stepSeconds > 0.0) || !Double.isFinite(stepSeconds)) {
            nextVelocityOut[0] = velocityX;
            nextVelocityOut[1] = velocityY;
            nextVelocityOut[2] = velocityZ;
            displacementOut[0] = 0.0;
            displacementOut[1] = 0.0;
            displacementOut[2] = 0.0;
            return;
        }
        if (!(tauSeconds > 0.0) || !Double.isFinite(tauSeconds)) {
            nextVelocityOut[0] = targetX;
            nextVelocityOut[1] = targetY;
            nextVelocityOut[2] = targetZ;
            displacementOut[0] = targetX * stepSeconds;
            displacementOut[1] = targetY * stepSeconds;
            displacementOut[2] = targetZ * stepSeconds;
            return;
        }
        double ratio = stepSeconds / tauSeconds;
        double decay = Math.exp(-ratio);
        double phi1 = dragPhi1(ratio);
        double deltaX = velocityX - targetX;
        double deltaY = velocityY - targetY;
        double deltaZ = velocityZ - targetZ;
        nextVelocityOut[0] = targetX + deltaX * decay;
        nextVelocityOut[1] = targetY + deltaY * decay;
        nextVelocityOut[2] = targetZ + deltaZ * decay;
        displacementOut[0] = (targetX + deltaX * phi1) * stepSeconds;
        displacementOut[1] = (targetY + deltaY * phi1) * stepSeconds;
        displacementOut[2] = (targetZ + deltaZ * phi1) * stepSeconds;
    }

    /**
     * Caps a center displacement vector so the total drawn move including flutterMoveBlocks stays within
     * MAX_STEP_BLOCKS, matching snow_flake_update.fsh.
     */
    public static void clampStepWithFlutter(double[] displacement, double flutterMoveBlocks) {
        double flutter = Double.isFinite(flutterMoveBlocks) && flutterMoveBlocks > 0.0 ? flutterMoveBlocks : 0.0;
        double maxCenterStep = Math.max(MINIMUM_CENTER_STEP_BLOCKS, MAX_STEP_BLOCKS - flutter);
        double length = Math.sqrt(displacement[0] * displacement[0] + displacement[1] * displacement[1]
                + displacement[2] * displacement[2]);
        if (length > maxCenterStep) {
            double scale = maxCenterStep / length;
            displacement[0] *= scale;
            displacement[1] *= scale;
            displacement[2] *= scale;
        }
    }

    /**
     * Expected inward flux across a box face for mean inward step meanInwardStep and turbulent RMS step
     * turbulenceRmsStep: 0.5 * (m + sqrt(m^2 + (2 / pi) * s^2)). Exact for s = 0 and satisfies
     * inflowFlux(m, s) - inflowFlux(-m, s) = m for all m and s. Matches snowInflowFlux in snow_flake_update.fsh.
     */
    public static double inflowFlux(double meanInwardStep, double turbulenceRmsStep) {
        if (!(turbulenceRmsStep > 0.0) || !Double.isFinite(turbulenceRmsStep)) {
            return Math.max(0.0, meanInwardStep);
        }
        return 0.5 * (meanInwardStep + Math.sqrt(meanInwardStep * meanInwardStep
                + INFLOW_TURBULENCE_FACTOR * turbulenceRmsStep * turbulenceRmsStep));
    }

    /**
     * The half side in flake radii of the tile a shape is drawn on, at which the shape blocks as much light as an
     * opaque disc of the flake's radius, or 0 for a shape that covers nothing.
     * @param coverage the share of its tile that the shape covers
     */
    public static double shapeTileScale(double coverage) {
        if (!(coverage > 0.0) || !Double.isFinite(coverage)) {
            return 0.0;
        }
        return Math.sqrt(Math.PI / (4.0 * coverage));
    }

    /**
     * The length of a flake's streak, which is at most LONGEST_SHAPE_STREAK of its radius when its full shape shows
     * and not capped while it draws as a round dot.
     * @param shapeWeight how much of the flake's shape shows instead of a round dot, from 0 to 1
     */
    public static double cappedStreakLength(double streakLength, double radius, double shapeWeight) {
        double longest = streakLength + (LONGEST_SHAPE_STREAK * radius - streakLength) * clamp(shapeWeight);
        return Math.min(streakLength, longest);
    }

    /**
     * The radians per second at which the flake circles while it falls, negative for a flake that turns the other way.
     */
    public static double flutterRate(int flake) {
        double period = mix(SHORTEST_FLUTTER_PERIOD, LONGEST_FLUTTER_PERIOD, unit(flake, SALT_FLUTTER_PERIOD));
        double turn = unit(flake, SALT_FLUTTER_TURN) < 0.5 ? -1.0 : 1.0;
        return turn * 2.0 * Math.PI / period;
    }

    /**
     * The radius of the flake's circle as a share of the flutter setting.
     */
    public static double flutterRadiusShare(int flake) {
        return mix(SMALLEST_FLUTTER_RADIUS_SHARE, LARGEST_FLUTTER_RADIUS_SHARE, unit(flake, SALT_FLUTTER_RADIUS));
    }

    public static double brightnessShare(int flake) {
        return mix(DIMMEST_BRIGHTNESS_SHARE, BRIGHTEST_BRIGHTNESS_SHARE, unit(flake, SALT_BRIGHTNESS));
    }

    /**
     * The snow share below which the flake is hidden under cover, from 0 to 1 - SHELTER_SOFTNESS.
     */
    public static double shelterThreshold(int flake) {
        return unit(flake, SALT_SHELTER) * (1.0 - SHELTER_SOFTNESS);
    }

    /**
     * How much of the flake shows at a snow share, which falls from 1 to 0 as the share drops through the flake's
     * threshold.
     */
    public static double shelterWeight(int flake, double share) {
        return clamp((share - shelterThreshold(flake)) / SHELTER_SOFTNESS);
    }

    /**
     * A position wrapped into the box of the given side, from 0 up to the side.
     */
    public static double wrap(double position, double side) {
        return position - side * Math.floor(position / side);
    }

    /**
     * The offset from the camera of the copy of a flake that is nearest the camera along one axis, from minus half the
     * side to half the side.
     * @param position the flake's position in the box
     * @param cameraInBox the camera's position wrapped into the box
     */
    public static double nearestCopyOffset(double position, double cameraInBox, double side) {
        double offset = position - cameraInBox;
        return offset - side * Math.floor(offset / side + 0.5);
    }

    /**
     * The flake's position after one step along one axis, wrapped into the box.
     */
    public static double step(double position, double velocity, double seconds, double side) {
        return wrap(position + velocity * seconds, side);
    }

    /**
     * The mean area in square blocks that a flake covers, for flakes whose mean width is the given size.
     */
    public static double meanArea(double flakeSize) {
        return 0.25 * Math.PI * flakeSize * flakeSize * MEAN_SQUARED_SIZE_SHARE;
    }

    /**
     * The number of flakes in the box at which their number per block times their mean area is the share of the fog's
     * extinction, which may be more than CAPACITY. A value that is not finite or not positive gives 0.
     * @param extinction the fog's extinction per block at the eye
     * @param flakeShare the share of that extinction that the flakes cover
     */
    public static double askedCount(double extinction, double flakeShare, double flakeSize, double boxSide) {
        double area = meanArea(flakeSize);
        double count = flakeShare * extinction * boxSide * boxSide * boxSide / area;
        if (!(count > 0.0) || !(area > 0.0) || Double.isInfinite(count)) {
            return 0.0;
        }
        return count;
    }

    /**
     * Clamps an active near-flake slot cap to [0, CAPACITY].
     */
    public static int clampCapacity(int maxFlakes) {
        return Math.max(0, Math.min(CAPACITY, maxFlakes));
    }

    /**
     * The number of flakes to draw, which is askedCount capped at CAPACITY. It may end in a fraction, which fades the
     * last flake.
     */
    public static double drawnCount(double extinction, double flakeShare, double flakeSize, double boxSide) {
        return drawnCount(extinction, flakeShare, flakeSize, boxSide, CAPACITY);
    }

    /**
     * The number of flakes to draw, which is askedCount capped at the active maxFlakes limit (at most CAPACITY).
     */
    public static double drawnCount(double extinction, double flakeShare, double flakeSize, double boxSide,
            int maxFlakes) {
        return Math.min(askedCount(extinction, flakeShare, flakeSize, boxSide), clampCapacity(maxFlakes));
    }

    /**
     * The side in blocks of the periodic box at an adaptive tier index, floored at MINIMUM_BOX_SIDE for shrunk tiers
     * and never larger than baseBoxSide.
     */
    public static double boxSideForTier(double baseBoxSide, int tier) {
        int clamped = Math.max(0, Math.min(BOX_TIER_SCALES.length - 1, tier));
        if (clamped == 0 || !(baseBoxSide > 0.0) || !Double.isFinite(baseBoxSide)) {
            return baseBoxSide;
        }
        return Math.min(baseBoxSide, Math.max(MINIMUM_BOX_SIDE, baseBoxSide * BOX_TIER_SCALES[clamped]));
    }

    /**
     * Chooses the adaptive box tier for this frame with hysteresis: steps down to a smaller box when askedCount at the
     * current box exceeds CAPACITY, and steps back up only when askedCount at the next larger box falls below
     * BOX_TIER_GROW_SHARE of CAPACITY.
     */
    public static int chooseBoxTier(int currentTier, double extinction, double flakeShare, double flakeSize,
            double baseBoxSide) {
        return chooseBoxTier(currentTier, extinction, flakeShare, flakeSize, baseBoxSide, CAPACITY);
    }

    /**
     * Chooses the adaptive box tier for this frame with hysteresis against the active maxFlakes limit (at most
     * CAPACITY).
     */
    public static int chooseBoxTier(int currentTier, double extinction, double flakeShare, double flakeSize,
            double baseBoxSide, int maxFlakes) {
        int effectiveCapacity = clampCapacity(maxFlakes);
        int tier = Math.max(0, Math.min(BOX_TIER_SCALES.length - 1, currentTier));
        while (tier + 1 < BOX_TIER_SCALES.length) {
            double currentSide = boxSideForTier(baseBoxSide, tier);
            double smallerSide = boxSideForTier(baseBoxSide, tier + 1);
            if (!(smallerSide < currentSide)
                    || !(askedCount(extinction, flakeShare, flakeSize, currentSide) > effectiveCapacity)) {
                break;
            }
            tier++;
        }
        while (tier > 0) {
            double largerSide = boxSideForTier(baseBoxSide, tier - 1);
            if (!(askedCount(extinction, flakeShare, flakeSize, largerSide)
                    < BOX_TIER_GROW_SHARE * effectiveCapacity)) {
                break;
            }
            tier--;
        }
        return tier;
    }

    /**
     * The fade width in blocks before the box faces, shrinking proportionally on compact adaptive boxes so flakes stay
     * opaque across the inner core of the box.
     */
    public static double boxFadeWidth(double boxSide, double maxFadeWidth) {
        if (!(boxSide > 0.0) || !Double.isFinite(boxSide) || !(maxFadeWidth > 0.0)) {
            return 0.0;
        }
        return Math.min(maxFadeWidth, BOX_FADE_SHARE * boxSide);
    }

    /**
     * How much of the flake draws at a drawn count, which fades the last COUNT_FADE_FLAKES flakes below the count.
     */
    public static double countWeight(int flake, double drawnCount) {
        return clamp((drawnCount - flake) / COUNT_FADE_FLAKES);
    }

    /**
     * Mean width in blocks of a blowing snow grain: the FRAGMENT crystal size at baseFlakeSize, floored at
     * BLOWING_GRAIN_MINIMUM_SIZE so grains stay above the drawing floor even when snowFlakeSize is small.
     */
    public static double blowingGrainSize(double baseFlakeSize) {
        double safeBase = Double.isFinite(baseFlakeSize) && baseFlakeSize > 0.0 ? baseFlakeSize : 0.0;
        return Math.max(safeBase * SnowCrystalMix.typeSizeShare(CATEGORY_FRAGMENT), BLOWING_GRAIN_MINIMUM_SIZE);
    }

    /**
     * Drawn diameter in blocks of one blowing grain, floored at BLOWING_GRAIN_MINIMUM_DIAMETER to stay above the
     * sub-pixel drawing floor, matching snow_flake_look.fsh.
     */
    public static double blowingGrainDiameter(double baseFlakeSize, int flake) {
        return Math.max(blowingGrainSize(baseFlakeSize) * sizeShare(flake), BLOWING_GRAIN_MINIMUM_DIAMETER);
    }

    /**
     * Blowing grains requested inside the box's horizontal footprint by integrating BlowingSnowLaw's exponential ground
     * layer vertically (blowingExtinction * blowingHeightScale * boxSide^2 * flakeShare / meanArea(grainSize)).
     */
    public static double blowingGrainAskedCount(double blowingExtinction, double blowingHeightScale, double flakeShare,
            double grainSize, double boxSide) {
        double area = meanArea(grainSize);
        if (!(blowingExtinction > 0.0) || !Double.isFinite(blowingExtinction) || !(blowingHeightScale > 0.0)
                || !Double.isFinite(blowingHeightScale) || !(flakeShare > 0.0) || !Double.isFinite(flakeShare)
                || !(boxSide > 0.0) || !Double.isFinite(boxSide) || !(area > 0.0)) {
            return 0.0;
        }
        double count = flakeShare * blowingExtinction * blowingHeightScale * boxSide * boxSide / area;
        if (!(count > 0.0) || Double.isInfinite(count)) {
            return 0.0;
        }
        return count;
    }

    /**
     * Blowing grains to draw inside the shared CAPACITY after counting falling flakes first.
     */
    public static double blowingGrainDrawnCount(double fallingDrawnCount, double blowingExtinction,
            double blowingHeightScale, double flakeShare, double grainSize, double boxSide) {
        return blowingGrainDrawnCount(fallingDrawnCount, blowingExtinction, blowingHeightScale, flakeShare, grainSize,
                boxSide, CAPACITY);
    }

    /**
     * Blowing grains to draw inside the active maxFlakes cap (at most CAPACITY) after counting falling flakes first.
     */
    public static double blowingGrainDrawnCount(double fallingDrawnCount, double blowingExtinction,
            double blowingHeightScale, double flakeShare, double grainSize, double boxSide, int maxFlakes) {
        int effectiveCapacity = clampCapacity(maxFlakes);
        double falling = Double.isFinite(fallingDrawnCount) && fallingDrawnCount > 0.0 ? fallingDrawnCount : 0.0;
        double remaining = Math.max(0.0, effectiveCapacity - falling);
        if (!(remaining > 0.0)) {
            return 0.0;
        }
        return Math.min(blowingGrainAskedCount(blowingExtinction, blowingHeightScale, flakeShare, grainSize, boxSide),
                remaining);
    }

    /**
     * First texel index allocated to blowing grains (counting down from CAPACITY - 1), or CAPACITY when none draw.
     * Always greater than or equal to the falling instance count so falling and blowing index ranges never overlap.
     */
    public static int blowingGrainStartIndex(double fallingDrawnCount, double blowingDrawnCount) {
        return blowingGrainStartIndex(fallingDrawnCount, blowingDrawnCount, CAPACITY);
    }

    /**
     * First slot index allocated to blowing grains counting down from effectiveCapacity - 1, or effectiveCapacity when
     * none draw. Always greater than or equal to the falling instance count so ranges stay disjoint.
     */
    public static int blowingGrainStartIndex(double fallingDrawnCount, double blowingDrawnCount, int maxFlakes) {
        int effectiveCapacity = clampCapacity(maxFlakes);
        double falling = Double.isFinite(fallingDrawnCount) && fallingDrawnCount > 0.0 ? fallingDrawnCount : 0.0;
        double blowing = Double.isFinite(blowingDrawnCount) && blowingDrawnCount > 0.0 ? blowingDrawnCount : 0.0;
        int fallingInstances = Math.min(effectiveCapacity, (int) Math.ceil(falling));
        int blowingInstances = Math.min(effectiveCapacity - fallingInstances, (int) Math.ceil(blowing));
        return effectiveCapacity - blowingInstances;
    }

    /**
     * Count fade weight for a blowing grain at texel index flake, counting down from CAPACITY - 1.
     */
    public static double blowingGrainCountWeight(int flake, double blowingDrawnCount) {
        return blowingGrainCountWeight(flake, blowingDrawnCount, CAPACITY);
    }

    /**
     * Count fade weight for a blowing grain at slot index flake, counting down from effectiveCapacity - 1.
     */
    public static double blowingGrainCountWeight(int flake, double blowingDrawnCount, int maxFlakes) {
        int effectiveCapacity = clampCapacity(maxFlakes);
        if (flake < 0 || flake >= effectiveCapacity) {
            return 0.0;
        }
        int grainIndex = (effectiveCapacity - 1) - flake;
        return countWeight(grainIndex, blowingDrawnCount);
    }

    /**
     * Vertical aspect ratio alpha for divergence-free blowing-layer turbulence squashing at the given height scale,
     * matching snowBlowingTurbulenceVerticalAspect in snow_flakes.glsl.
     */
    public static double blowingTurbulenceVerticalAspect(double blowingHeightScale) {
        double safeScale = Double.isFinite(blowingHeightScale) && blowingHeightScale > 0.5 ? blowingHeightScale : 0.5;
        return Math.max(BLOWING_TURBULENCE_MIN_VERTICAL_ASPECT,
                Math.min(BLOWING_TURBULENCE_MAX_VERTICAL_ASPECT,
                        BLOWING_TURBULENCE_VERTICAL_ASPECT_PER_SCALE * safeScale));
    }

    /**
     * Entry height in blocks above local ground drawn from the truncated exponential profile exp(-h / Hb) over
     * [0, BLOWING_ENTRY_HEIGHT_MULTIPLES * Hb], matching snowBlowingGrainEntryHeight in snow_flakes.glsl.
     */
    public static double blowingGrainEntryHeight(double unit, double blowingHeightScale) {
        if (!(blowingHeightScale > 0.0) || !Double.isFinite(blowingHeightScale)) {
            return 0.0;
        }
        double clampedUnit = Double.isFinite(unit) ? clamp(unit) : 0.0;
        double factor = 1.0 - Math.exp(-BLOWING_ENTRY_HEIGHT_MULTIPLES);
        double inside = Math.max(1.0e-7, 1.0 - clampedUnit * factor);
        return -blowingHeightScale * Math.log(inside);
    }

    /**
     * Places a re-entering blowing grain across the four vertical box faces weighted by horizontal inflow flux, then
     * measures its entry height from noLeavesHeights at the chosen entry (x, z) column rather than the camera's ground.
     * Matching snowBlowingGrainReenterOffset in snow_flake_update.fsh.
     * @return whether the entry column has a known ground height and the entry height lies inside the box vertically
     */
    public static boolean blowingGrainReenterOffset(int flake, int frameCounter, double windStepX, double cameraStepX,
            double windStepZ, double cameraStepZ, double turbulenceStep, double cameraWorldX, double cameraWorldY,
            double cameraWorldZ, double blowingHeightScale, double boxSide, SnowLee.HeightLookup noLeavesHeights,
            double[] offsetOut) {
        int reseed = hash(flake ^ (frameCounter * 0x9e3779b9));
        double pickUnit = ((hash(reseed + 1) >>> 8) + 0.5) * UNIT_SCALE;
        double depthUnit = ((hash(reseed + 2) >>> 8) + 0.5) * UNIT_SCALE;
        double alongUnit = ((hash(reseed + 3) >>> 8) + 0.5) * UNIT_SCALE;
        double heightUnit = ((hash(reseed + 4) >>> 8) + 0.5) * UNIT_SCALE;
        double halfSide = 0.5 * boxSide;
        double safeTurb = Double.isFinite(turbulenceStep) && turbulenceStep > 0.0 ? turbulenceStep : 0.0;
        double relStepX = windStepX - cameraStepX;
        double relStepZ = windStepZ - cameraStepZ;
        double fluxNegX = inflowFlux(relStepX, safeTurb);
        double fluxPosX = inflowFlux(-relStepX, safeTurb);
        double fluxNegZ = inflowFlux(relStepZ, safeTurb);
        double fluxPosZ = inflowFlux(-relStepZ, safeTurb);
        double totalFlux = fluxNegX + fluxPosX + fluxNegZ + fluxPosZ;
        double maxFlux = Math.max(Math.max(fluxNegX, fluxPosX), Math.max(fluxNegZ, fluxPosZ));

        double entryX;
        double entryZ;
        if (!(totalFlux > 1.0e-6) || maxFlux >= boxSide) {
            entryX = (depthUnit - 0.5) * boxSide;
            entryZ = (alongUnit - 0.5) * boxSide;
        } else {
            double pick = pickUnit * totalFlux;
            if (pick < fluxNegX) {
                entryX = -halfSide + depthUnit * Math.min(fluxNegX, boxSide);
                entryZ = (alongUnit - 0.5) * boxSide;
            } else if (pick < fluxNegX + fluxPosX) {
                entryX = halfSide - depthUnit * Math.min(fluxPosX, boxSide);
                entryZ = (alongUnit - 0.5) * boxSide;
            } else if (pick < fluxNegX + fluxPosX + fluxNegZ) {
                entryX = (alongUnit - 0.5) * boxSide;
                entryZ = -halfSide + depthUnit * Math.min(fluxNegZ, boxSide);
            } else {
                entryX = (alongUnit - 0.5) * boxSide;
                entryZ = halfSide - depthUnit * Math.min(fluxPosZ, boxSide);
            }
        }

        int colX = (int) Math.floor(cameraWorldX + entryX);
        int colZ = (int) Math.floor(cameraWorldZ + entryZ);
        double groundHeight = noLeavesHeights != null ? noLeavesHeights.heightAt(colX, colZ) : SnowLee.NO_HEIGHT;
        if (!(groundHeight > SnowLee.NO_HEIGHT_THRESHOLD)) {
            offsetOut[0] = entryX;
            offsetOut[1] = 0.0;
            offsetOut[2] = entryZ;
            return false;
        }
        double worldY = groundHeight + BLOWING_GRAIN_GROUND_CLEARANCE
                + blowingGrainEntryHeight(heightUnit, blowingHeightScale);
        double offsetY = worldY - cameraWorldY;
        boolean valid = Math.abs(offsetY) < halfSide;
        offsetOut[0] = entryX;
        offsetOut[1] = Math.max(-halfSide + 0.01, Math.min(halfSide - 0.01, offsetY));
        offsetOut[2] = entryZ;
        return valid;
    }

    /**
     * Evaluates the cavity openness factor (0 deep in a sheltered pit, 1 in open wind) at a world position, for the
     * turbulent blowing-grain re-entry twin.
     */
    @FunctionalInterface
    public interface CavityOpenLookup {
        double cavityOpenAt(double worldX, double worldY, double worldZ, double groundHeight);
    }

    /**
     * Turbulent blowing-grain re-entry over both the four vertical box faces and open-air ground updrafts using
     * streaming weighted reservoir sampling (SnowLee.REENTRY_RIS_CANDIDATES draws), matching
     * snowBlowingGrainEntryOffset in snow_flake_update.fsh. Sheltered cavities (cavityOpen < 0.5) never launch grains
     * off the floor. Falls back to blowingGrainReenterOffset when turbulenceStep is 0.
     */
    public static boolean blowingGrainReenterTurbulent(int flake, int frameCounter, double windStepX,
            double cameraStepX, double windStepZ, double cameraStepZ, double turbulenceStep, double cameraWorldX,
            double cameraWorldY, double cameraWorldZ, double blowingHeightScale, double boxSide,
            SnowLee.HeightLookup noLeavesHeights, CavityOpenLookup cavityLookup,
            SnowLee.RelativeStepLookup turbulenceStepLookup, double[] turbScratch, double[] offsetOut) {
        double safeTurb = Double.isFinite(turbulenceStep) && turbulenceStep > 0.0 ? turbulenceStep : 0.0;
        if (!(safeTurb > 0.0)) {
            return blowingGrainReenterOffset(flake, frameCounter, windStepX, cameraStepX, windStepZ, cameraStepZ, 0.0,
                    cameraWorldX, cameraWorldY, cameraWorldZ, blowingHeightScale, boxSide, noLeavesHeights, offsetOut);
        }
        double halfSide = 0.5 * boxSide;
        double safeScale = Math.max(0.5, blowingHeightScale);
        double layerHeight = BLOWING_ENTRY_HEIGHT_MULTIPLES * safeScale;
        double verticalAspect = blowingTurbulenceVerticalAspect(blowingHeightScale);
        double relStepX = windStepX - cameraStepX;
        double relStepZ = windStepZ - cameraStepZ;
        double fluxNegX = inflowFlux(relStepX, safeTurb);
        double fluxPosX = inflowFlux(-relStepX, safeTurb);
        double fluxNegZ = inflowFlux(relStepZ, safeTurb);
        double fluxPosZ = inflowFlux(-relStepZ, safeTurb);
        double sideFluxSum = fluxNegX + fluxPosX + fluxNegZ + fluxPosZ;
        double groundProposalFlux = inflowFlux(0.0, verticalAspect * safeTurb);
        double groundFluxHeight = BLOWING_GROUND_FLUX_HEIGHT_MULTIPLES * safeScale;
        double groundWeight = groundFluxHeight > 0.0 ? groundProposalFlux * (boxSide / groundFluxHeight) : 0.0;
        double totalWeight = sideFluxSum + groundWeight;
        double maxSideFlux = Math.max(Math.max(fluxNegX, fluxPosX), Math.max(fluxNegZ, fluxPosZ));
        if (!(totalWeight > 1.0e-6) || maxSideFlux >= boxSide) {
            return blowingGrainReenterOffset(flake, frameCounter, windStepX, cameraStepX, windStepZ, cameraStepZ, 0.0,
                    cameraWorldX, cameraWorldY, cameraWorldZ, blowingHeightScale, boxSide, noLeavesHeights, offsetOut);
        }

        double weightSum = 0.0;
        boolean found = false;
        double bestX = 0.0;
        double bestWorldY = cameraWorldY;
        double bestZ = 0.0;
        double bestGround = SnowLee.NO_HEIGHT;
        double bestCavityOpen = 1.0;
        double fallbackX = 0.0;
        double fallbackWorldY = cameraWorldY;
        double fallbackZ = 0.0;
        double fallbackGround = SnowLee.NO_HEIGHT;
        double fallbackCavityOpen = 1.0;

        for (int candidate = 0; candidate < SnowLee.REENTRY_RIS_CANDIDATES; candidate++) {
            int reseed = hash(flake ^ (frameCounter * 0x9e3779b9) ^ (candidate * 0x85ebca6b));
            double pickUnit = ((hash(reseed + 1) >>> 8) + 0.5) * UNIT_SCALE;
            double depthUnit = ((hash(reseed + 2) >>> 8) + 0.5) * UNIT_SCALE;
            double alongUnit = ((hash(reseed + 3) >>> 8) + 0.5) * UNIT_SCALE;
            double heightUnit = ((hash(reseed + 4) >>> 8) + 0.5) * UNIT_SCALE;
            double selectUnit = ((hash(reseed + 6) >>> 8) + 0.5) * UNIT_SCALE;
            double pick = pickUnit * totalWeight;

            double candX;
            double candZ;
            double candGround;
            double candWorldY;
            double candCavityOpen = 1.0;
            double weight = 0.0;
            if (pick < sideFluxSum) {
                double faceX;
                double faceZ;
                double normalX = 0.0;
                double normalZ = 0.0;
                double proposalFlux;
                if (pick < fluxNegX) {
                    faceX = -halfSide;
                    faceZ = (alongUnit - 0.5) * boxSide;
                    normalX = 1.0;
                    proposalFlux = fluxNegX;
                } else if (pick < fluxNegX + fluxPosX) {
                    faceX = halfSide;
                    faceZ = (alongUnit - 0.5) * boxSide;
                    normalX = -1.0;
                    proposalFlux = fluxPosX;
                } else if (pick < fluxNegX + fluxPosX + fluxNegZ) {
                    faceX = (alongUnit - 0.5) * boxSide;
                    faceZ = -halfSide;
                    normalZ = 1.0;
                    proposalFlux = fluxNegZ;
                } else {
                    faceX = (alongUnit - 0.5) * boxSide;
                    faceZ = halfSide;
                    normalZ = -1.0;
                    proposalFlux = fluxPosZ;
                }
                int colX = (int) Math.floor(cameraWorldX + faceX);
                int colZ = (int) Math.floor(cameraWorldZ + faceZ);
                candGround = noLeavesHeights != null ? noLeavesHeights.heightAt(colX, colZ) : SnowLee.NO_HEIGHT;
                double sampleOffsetY = candGround > SnowLee.NO_HEIGHT_THRESHOLD
                        ? (candGround + BLOWING_GRAIN_GROUND_CLEARANCE
                                + blowingGrainEntryHeight(heightUnit, blowingHeightScale)) - cameraWorldY
                        : 0.0;
                turbulenceStepLookup.relativeStepAt(faceX, sampleOffsetY, faceZ, turbScratch);
                double localInward = (relStepX + turbScratch[0]) * normalX + (relStepZ + turbScratch[2]) * normalZ;
                double depth = depthUnit * Math.min(Math.max(0.0, localInward), boxSide);
                candX = Math.max(-halfSide, Math.min(halfSide, faceX + normalX * depth));
                candZ = Math.max(-halfSide, Math.min(halfSide, faceZ + normalZ * depth));
                int entryColX = (int) Math.floor(cameraWorldX + candX);
                int entryColZ = (int) Math.floor(cameraWorldZ + candZ);
                candGround = noLeavesHeights != null ? noLeavesHeights.heightAt(entryColX, entryColZ)
                        : SnowLee.NO_HEIGHT;
                candWorldY = candGround > SnowLee.NO_HEIGHT_THRESHOLD
                        ? candGround + BLOWING_GRAIN_GROUND_CLEARANCE
                                + blowingGrainEntryHeight(heightUnit, blowingHeightScale)
                        : cameraWorldY;
                if (cavityLookup != null && candGround > SnowLee.NO_HEIGHT_THRESHOLD) {
                    candCavityOpen = cavityLookup.cavityOpenAt(cameraWorldX + candX, candWorldY, cameraWorldZ + candZ,
                            candGround);
                }
                if (proposalFlux > 1.0e-7 && localInward > 0.0) {
                    weight = localInward / proposalFlux;
                }
            } else {
                candX = (alongUnit - 0.5) * boxSide;
                candZ = (heightUnit - 0.5) * boxSide;
                int colX = (int) Math.floor(cameraWorldX + candX);
                int colZ = (int) Math.floor(cameraWorldZ + candZ);
                candGround = noLeavesHeights != null ? noLeavesHeights.heightAt(colX, colZ) : SnowLee.NO_HEIGHT;
                candWorldY = candGround + BLOWING_GRAIN_GROUND_CLEARANCE;
                if (candGround > SnowLee.NO_HEIGHT_THRESHOLD) {
                    if (cavityLookup != null) {
                        candCavityOpen = cavityLookup.cavityOpenAt(cameraWorldX + candX, candGround + 0.25,
                                cameraWorldZ + candZ, candGround);
                    }
                    if (candCavityOpen >= 0.5) {
                        turbulenceStepLookup.relativeStepAt(candX, candWorldY - cameraWorldY, candZ, turbScratch);
                        double localUp = turbScratch[1];
                        if (groundProposalFlux > 1.0e-7 && localUp > 0.0) {
                            weight = localUp / groundProposalFlux;
                            candWorldY += depthUnit * Math.min(localUp, layerHeight);
                        }
                    }
                }
            }

            if (candidate == 0) {
                fallbackX = candX;
                fallbackWorldY = candWorldY;
                fallbackZ = candZ;
                fallbackGround = candGround;
                fallbackCavityOpen = candCavityOpen;
            }
            if (weight > 0.0) {
                weightSum += weight;
                if (!found || selectUnit * weightSum < weight) {
                    bestX = candX;
                    bestWorldY = candWorldY;
                    bestZ = candZ;
                    bestGround = candGround;
                    bestCavityOpen = candCavityOpen;
                    found = true;
                }
            }
        }

        double chosenX = found ? bestX : fallbackX;
        double chosenWorldY = found ? bestWorldY : fallbackWorldY;
        double chosenZ = found ? bestZ : fallbackZ;
        double chosenGround = found ? bestGround : fallbackGround;
        double chosenCavityOpen = found ? bestCavityOpen : fallbackCavityOpen;
        if (!(chosenGround > SnowLee.NO_HEIGHT_THRESHOLD)) {
            offsetOut[0] = chosenX;
            offsetOut[1] = 0.0;
            offsetOut[2] = chosenZ;
            return false;
        }
        double offsetY = chosenWorldY - cameraWorldY;
        boolean valid = Math.abs(offsetY) < halfSide && chosenCavityOpen >= 0.25;
        offsetOut[0] = chosenX;
        offsetOut[1] = Math.max(-halfSide + 0.01, Math.min(halfSide - 0.01, offsetY));
        offsetOut[2] = chosenZ;
        return valid;
    }

    /**
     * The opacity of a flake's sprite stretched over a streak, as a share of its opacity at rest, which spreads the
     * flake's area over the area of the streak.
     * @param radiusPixels the drawn radius of the sprite
     * @param lengthPixels the length of the streak, not counting the sprite's radius at either end
     */
    public static double streakShare(double radiusPixels, double lengthPixels) {
        return Math.PI * radiusPixels / (2.0 * lengthPixels + Math.PI * radiusPixels);
    }

    /**
     * Whether a flake leaves the box seen from the camera in an update along one axis, after which it comes in at the
     * opposite face as a new flake.
     * @param offsetBefore the offset from the camera at the last update of the flake's nearest copy
     * @param step the flake's move in this update
     * @param cameraStep the camera's move since the last update
     */
    public static boolean leavesBox(double offsetBefore, double step, double cameraStep, double side) {
        return Math.abs(offsetBefore - cameraStep + step) >= 0.5 * side;
    }

    /**
     * The collision tests of a move of the given length in blocks, one every SUBSTEP_BLOCKS and from 1 to
     * MOST_SUBSTEPS.
     */
    public static int substepCount(double blocks) {
        double count = Math.ceil(blocks / SUBSTEP_BLOCKS);
        if (!(count >= 1.0)) {
            return 1;
        }
        return (int) Math.min(count, MOST_SUBSTEPS);
    }

    /**
     * A number from 0 to just below 1 that only the flake and the block decide, below the leaf porosity when the flake
     * passes through the leaves of that block.
     */
    public static double leafPassUnit(int flake, int x, int y, int z) {
        int blockKey = hash(x * 73856093 ^ y * 19349663 ^ z * 83492791);
        return (hash((flake * 16 + SALT_LEAVES) ^ blockKey) >>> 8) * UNIT_SCALE;
    }

    /**
     * The id of the shape that a world point lies in, or 0 when the flake passes the point, which it does outside the
     * volume, in an empty cell, in leaves that let it through, and in a voxel that the shape leaves open.
     */
    public static int hitIdAt(SnowShapeVolume volume, int flake, double leafPorosity, double[] point) {
        int blockX = (int) Math.floor(point[0]);
        int blockY = (int) Math.floor(point[1]);
        int blockZ = (int) Math.floor(point[2]);
        int id = volume.idAt(blockX, blockY, blockZ);
        int shape = SnowShapes.shapeIndex(id);
        if (shape == SnowShapes.EMPTY_SHAPE) {
            return 0;
        }
        if (SnowShapes.isLeaves(id) && leafPassUnit(flake, blockX, blockY, blockZ) < leafPorosity) {
            return 0;
        }
        if (shape != SnowShapes.FULL_SHAPE) {
            int voxelX = Math.min((int) ((point[0] - blockX) * SnowShapes.SIDE), SnowShapes.SIDE - 1);
            int voxelY = Math.min((int) ((point[1] - blockY) * SnowShapes.SIDE), SnowShapes.SIDE - 1);
            int voxelZ = Math.min((int) ((point[2] - blockZ) * SnowShapes.SIDE), SnowShapes.SIDE - 1);
            if (!volume.shapes().isFilled(shape, voxelX, voxelY, voxelZ)) {
                return 0;
            }
        }
        return id;
    }

    /**
     * Follows a straight move of a flake in world coordinates in sub-steps, as the update does for a flake that does
     * not flutter. Allocates.
     * @param hitPoint receives the point on the face where the flake hits, when it hits
     * @return the face it hits, numbered as Direction.get3DDataValue, or NO_HIT, or STARTS_INSIDE
     */
    public static int findHit(SnowShapeVolume volume, int flake, double leafPorosity, double[] start, double[] end,
            double[] hitPoint) {
        double length = Math.sqrt((end[0] - start[0]) * (end[0] - start[0]) + (end[1] - start[1]) * (end[1] - start[1])
                + (end[2] - start[2]) * (end[2] - start[2]));
        int substeps = substepCount(length);
        double[] previous = start.clone();
        double[] point = new double[3];
        for (int substep = 1; substep <= substeps; substep++) {
            double share = (double) substep / substeps;
            for (int axis = 0; axis < 3; axis++) {
                point[axis] = start[axis] + (end[axis] - start[axis]) * share;
            }
            if (hitIdAt(volume, flake, leafPorosity, point) != 0) {
                if (substep == 1 && hitIdAt(volume, flake, leafPorosity, previous) != 0) {
                    return STARTS_INSIDE;
                }
                return hitFace(volume, flake, leafPorosity, previous, point, hitPoint);
            }
            System.arraycopy(point, 0, previous, 0, 3);
        }
        return NO_HIT;
    }

    /**
     * Narrows a hit between a point the flake passes and a point inside a shape, and returns the face of the shape that
     * the flake enters, which is the face across the axis on which the two narrowed points lie in different voxels, the
     * one the flake moved along most when several. Allocates.
     * @param hitPoint receives the narrowed point inside, moved onto the face
     * @return the face, numbered as Direction.get3DDataValue
     */
    public static int hitFace(SnowShapeVolume volume, int flake, double leafPorosity, double[] passedPoint,
            double[] insidePoint, double[] hitPoint) {
        double[] passed = passedPoint.clone();
        double[] inside = insidePoint.clone();
        double[] middle = new double[3];
        for (int refinement = 0; refinement < HIT_REFINEMENTS; refinement++) {
            for (int axis = 0; axis < 3; axis++) {
                middle[axis] = 0.5 * (passed[axis] + inside[axis]);
            }
            if (hitIdAt(volume, flake, leafPorosity, middle) != 0) {
                System.arraycopy(middle, 0, inside, 0, 3);
            } else {
                System.arraycopy(middle, 0, passed, 0, 3);
            }
        }
        double[] reach = new double[3];
        int[] passedVoxel = new int[3];
        int[] insideVoxel = new int[3];
        double largestReach = 0.0;
        for (int axis = 0; axis < 3; axis++) {
            passedVoxel[axis] = (int) Math.floor(passed[axis] * SnowShapes.SIDE);
            insideVoxel[axis] = (int) Math.floor(inside[axis] * SnowShapes.SIDE);
            reach[axis] = passedVoxel[axis] != insideVoxel[axis] ? Math.abs(inside[axis] - passed[axis]) : 0.0;
            largestReach = Math.max(largestReach, reach[axis]);
        }
        if (!(largestReach > 0.0)) {
            for (int axis = 0; axis < 3; axis++) {
                reach[axis] = Math.abs(inside[axis] - passed[axis]);
            }
        }
        int axis = reach[0] >= reach[1] && reach[0] >= reach[2] ? 0 : (reach[1] >= reach[2] ? 1 : 2);
        System.arraycopy(inside, 0, hitPoint, 0, 3);
        hitPoint[axis] = Math.max(passedVoxel[axis], insideVoxel[axis]) / (double) SnowShapes.SIDE;
        boolean positive = inside[axis] - passed[axis] > 0.0;
        if (axis == 0) {
            return positive ? 4 : 5;
        }
        if (axis == 1) {
            return positive ? 0 : 1;
        }
        return positive ? 2 : 3;
    }

    /**
     * Lookup of raw SnowField distance bytes (0..CAP, SnowField.SHELTERED, or SnowField.UNREAD outside the shown box)
     * for the CPU entry-occlusion twin.
     */
    @FunctionalInterface
    public interface FieldDistanceLookup {
        int distanceAt(int worldX, int worldY, int worldZ);
    }

    /**
     * Lookup of wind-aligned smoothed terrain slope (w . grad S in out[0]) and smoothed terrain height S (in out[1])
     * at a world (x, z) position for the CPU entry-occlusion twin.
     */
    @FunctionalInterface
    public interface TerrainSlopeLookup {
        void slopeAndSmoothAt(double worldX, double worldZ, double[] slopeAndSmoothOut);
    }

    /**
     * Tests whether a world point inside the given block lies in a filled voxel of a non-full SnowShapes shape.
     */
    private static boolean isBlockVoxelFilled(SnowShapes shapes, int shape, double worldX, double worldY,
            double worldZ, int blockX, int blockY, int blockZ) {
        int voxelX = Math.max(0, Math.min(SnowShapes.SIDE - 1,
                (int) Math.floor((worldX - blockX) * SnowShapes.SIDE)));
        int voxelY = Math.max(0, Math.min(SnowShapes.SIDE - 1,
                (int) Math.floor((worldY - blockY) * SnowShapes.SIDE)));
        int voxelZ = Math.max(0, Math.min(SnowShapes.SIDE - 1,
                (int) Math.floor((worldZ - blockZ) * SnowShapes.SIDE)));
        return shapes.isFilled(shape, voxelX, voxelY, voxelZ);
    }

    /**
     * Traces backward from a falling flake's entry point along its mean incoming trajectory (without instantaneous
     * turbulence and always upward) through Zone 1 (SnowShapeVolume 3D DDA), Zone 2 (SnowField with terrain-following
     * hill lift), and Zone 3 (noLeavesHeights) to stop flakes whose path into the box is blocked by a roof or wall
     * outside the near flake box. Matches snowEntryOccluded in snow_flake_update.fsh.
     */
    public static boolean isEntryOccluded(SnowShapeVolume volume, FieldDistanceLookup snowField,
            SnowLee.HeightLookup noLeavesHeights, TerrainSlopeLookup terrainSlope, int flake, double leafPorosity,
            double startX, double startY, double startZ, double meanWindX, double meanWindZ, double meanDownSpeed,
            double highestSurface) {
        if (volume != null && volume.hasPosition()) {
            double[] entryPoint = {startX, startY, startZ};
            if (hitIdAt(volume, flake, leafPorosity, entryPoint) != 0) {
                return true;
            }
        }
        if (startY >= highestSurface) {
            return false;
        }
        double safeDown = Math.max(meanDownSpeed, 1.0e-4);
        double horizWind = Math.hypot(meanWindX, meanWindZ);
        double rawBaseX = -meanWindX;
        double rawBaseY = safeDown;
        double rawBaseZ = -meanWindZ;
        double rawBaseLen = Math.sqrt(rawBaseX * rawBaseX + rawBaseY * rawBaseY + rawBaseZ * rawBaseZ);
        double baseDirX = rawBaseX / rawBaseLen;
        double baseDirY = rawBaseY / rawBaseLen;
        double baseDirZ = rawBaseZ / rawBaseLen;
        double baseHoriz = Math.hypot(baseDirX, baseDirZ);
        boolean nearVertical = baseHoriz <= ENTRY_OCCLUSION_VERTICAL_RATIO * baseDirY;

        double[] slopeScratch = terrainSlope != null ? new double[2] : null;
        double zone1Up = safeDown;
        if (terrainSlope != null && !nearVertical && horizWind > 1.0e-4) {
            terrainSlope.slopeAndSmoothAt(startX, startZ, slopeScratch);
            double localSlope = slopeScratch[0];
            double localSmooth = slopeScratch[1];
            if (localSlope < 0.0 && localSmooth > SnowLee.NO_HEIGHT_THRESHOLD) {
                double heightFade = 1.0 - clamp((startY - localSmooth) / SnowLee.TERRAIN_FOLLOW_HEIGHT);
                zone1Up += (-localSlope) * horizWind * heightFade;
            }
        }
        double rawZ1Len = Math.sqrt(rawBaseX * rawBaseX + zone1Up * zone1Up + rawBaseZ * rawBaseZ);
        double z1DirX = rawBaseX / rawZ1Len;
        double z1DirY = zone1Up / rawZ1Len;
        double z1DirZ = rawBaseZ / rawZ1Len;

        double tEnter = 0.0;
        if (volume != null && volume.hasPosition()) {
            int blockX = (int) Math.floor(startX);
            int blockY = (int) Math.floor(startY);
            int blockZ = (int) Math.floor(startZ);
            int stepX = 0;
            int stepY = 0;
            int stepZ = 0;
            double tMaxX = 1.0e30;
            double tMaxY = 1.0e30;
            double tMaxZ = 1.0e30;
            double tDeltaX = 1.0e30;
            double tDeltaY = 1.0e30;
            double tDeltaZ = 1.0e30;
            if (z1DirX > 1.0e-6) {
                stepX = 1;
                tMaxX = (blockX + 1.0 - startX) / z1DirX;
                tDeltaX = 1.0 / z1DirX;
            } else if (z1DirX < -1.0e-6) {
                stepX = -1;
                tMaxX = (blockX - startX) / z1DirX;
                tDeltaX = -1.0 / z1DirX;
            }
            if (z1DirY > 1.0e-6) {
                stepY = 1;
                tMaxY = (blockY + 1.0 - startY) / z1DirY;
                tDeltaY = 1.0 / z1DirY;
            }
            if (z1DirZ > 1.0e-6) {
                stepZ = 1;
                tMaxZ = (blockZ + 1.0 - startZ) / z1DirZ;
                tDeltaZ = 1.0 / z1DirZ;
            } else if (z1DirZ < -1.0e-6) {
                stepZ = -1;
                tMaxZ = (blockZ - startZ) / z1DirZ;
                tDeltaZ = -1.0 / z1DirZ;
            }
            SnowShapes shapes = volume.shapes();
            for (int stepIndex = 0; stepIndex < ENTRY_OCCLUSION_ZONE1_MAX_STEPS; stepIndex++) {
                if (!volume.contains(blockX, blockY, blockZ)) {
                    break;
                }
                if (blockY >= highestSurface) {
                    return false;
                }
                double tExit = Math.min(tMaxX, Math.min(tMaxY, tMaxZ));
                int id = volume.idAt(blockX, blockY, blockZ);
                int shape = SnowShapes.shapeIndex(id);
                if (shape != SnowShapes.EMPTY_SHAPE) {
                    boolean leafPasses = SnowShapes.isLeaves(id)
                            && leafPassUnit(flake, blockX, blockY, blockZ) < leafPorosity;
                    if (!leafPasses) {
                        if (shape == SnowShapes.FULL_SHAPE) {
                            return true;
                        }
                        double seg = Math.max(0.0, tExit - tEnter);
                        double t25 = tEnter + 0.25 * seg;
                        double t50 = tEnter + 0.5 * seg;
                        double t75 = tEnter + 0.75 * seg;
                        if (isBlockVoxelFilled(shapes, shape, startX + z1DirX * t25, startY + z1DirY * t25,
                                startZ + z1DirZ * t25, blockX, blockY, blockZ)
                                || isBlockVoxelFilled(shapes, shape, startX + z1DirX * t50, startY + z1DirY * t50,
                                        startZ + z1DirZ * t50, blockX, blockY, blockZ)
                                || isBlockVoxelFilled(shapes, shape, startX + z1DirX * t75, startY + z1DirY * t75,
                                        startZ + z1DirZ * t75, blockX, blockY, blockZ)) {
                            return true;
                        }
                    }
                }
                if (tMaxX <= tMaxY && tMaxX <= tMaxZ) {
                    tEnter = tMaxX;
                    tMaxX += tDeltaX;
                    blockX += stepX;
                } else if (tMaxY <= tMaxZ) {
                    tEnter = tMaxY;
                    tMaxY += tDeltaY;
                    blockY += stepY;
                } else {
                    tEnter = tMaxZ;
                    tMaxZ += tDeltaZ;
                    blockZ += stepZ;
                }
            }
        }

        double rayX = startX + z1DirX * tEnter;
        double rayY = startY + z1DirY * tEnter;
        double rayZ = startZ + z1DirZ * tEnter;
        if (snowField != null) {
            for (int stepIndex = 0; stepIndex < ENTRY_OCCLUSION_ZONE2_MAX_STEPS; stepIndex++) {
                int blockX = (int) Math.floor(rayX);
                int blockY = (int) Math.floor(rayY);
                int blockZ = (int) Math.floor(rayZ);
                if (blockY >= highestSurface) {
                    return false;
                }
                int fieldByte = snowField.distanceAt(blockX, blockY, blockZ);
                if (fieldByte == SnowField.UNREAD) {
                    break;
                }
                if (fieldByte >= SnowField.SHELTERED) {
                    return true;
                }
                if (nearVertical && fieldByte == 0) {
                    return false;
                }
                double stepYRate = baseDirY;
                if (terrainSlope != null && !nearVertical) {
                    terrainSlope.slopeAndSmoothAt(rayX, rayZ, slopeScratch);
                    double leeSlope = slopeScratch[0];
                    double smoothHeight = slopeScratch[1];
                    if (leeSlope < 0.0 && smoothHeight > SnowLee.NO_HEIGHT_THRESHOLD) {
                        double heightFade = 1.0 - clamp((rayY - smoothHeight) / SnowLee.TERRAIN_FOLLOW_HEIGHT);
                        stepYRate = baseDirY + (-leeSlope) * baseHoriz * heightFade;
                    }
                }
                double maxComponent = Math.max(Math.max(Math.abs(baseDirX), Math.abs(baseDirZ)), Math.abs(stepYRate));
                double stepSize = ENTRY_OCCLUSION_ZONE2_STEP / Math.max(maxComponent, 1.0e-4);
                rayX += baseDirX * stepSize;
                rayY += stepYRate * stepSize;
                rayZ += baseDirZ * stepSize;
            }
        }

        if (rayY >= highestSurface) {
            return false;
        }
        if (noLeavesHeights != null) {
            int colX = (int) Math.floor(rayX);
            int colZ = (int) Math.floor(rayZ);
            double columnHeight = noLeavesHeights.heightAt(colX, colZ);
            if (columnHeight > SnowLee.NO_HEIGHT_THRESHOLD && rayY < columnHeight) {
                return true;
            }
        }
        return false;
    }

    /**
     * How much of a splat shows at an age in seconds, which fades over the second half of its life.
     */
    public static double splatWeight(double age, double splatSeconds) {
        if (!(age < splatSeconds)) {
            return 0.0;
        }
        double fade = clamp((age - 0.5 * splatSeconds) / (0.5 * splatSeconds));
        return 1.0 - fade * fade * (3.0 - 2.0 * fade);
    }

    /**
     * Encodes a new splat's face (0..5) and visibility in [0, 1] at age 0 into splat.w, matching snowNewSplatW in
     * snow_flakes.glsl.
     */
    public static double newSplatW(int face, double visibility) {
        int level = (int) Math.floor(clamp(visibility) * SPLAT_VISIBILITY_STEPS + 0.5);
        return (level * SPLAT_FACE_COUNT + face) * SPLAT_FACE_STRIDE;
    }

    /**
     * Decodes the packed (visibility, face) code stored above age in splat.w, matching snowSplatCode in
     * snow_flakes.glsl.
     */
    public static int splatCode(double w) {
        return (int) Math.floor(w / SPLAT_FACE_STRIDE);
    }

    /**
     * Decodes the block face (0..5) from a splat code, matching snowSplatFace in snow_flakes.glsl.
     */
    public static int splatFace(int code) {
        return code % SPLAT_FACE_COUNT;
    }

    /**
     * Decodes the quantized visibility in [0, 1] from a splat code, matching snowSplatVisibility in snow_flakes.glsl.
     */
    public static double splatVisibility(int code) {
        return (code / SPLAT_FACE_COUNT) / (double) SPLAT_VISIBILITY_STEPS;
    }

    /**
     * Decodes the age in seconds since the hit from splat.w.
     */
    public static double splatAge(double w) {
        return w - splatCode(w) * SPLAT_FACE_STRIDE;
    }

    /**
     * Whether a splat stored relative to the fixed splat origin lies within half a box of the camera on every axis,
     * hiding splats left behind by fast flight or teleports instead of wrapping them ahead of the camera.
     */
    public static boolean splatVisible(double offsetX, double offsetY, double offsetZ, double boxSide) {
        double halfSide = 0.5 * boxSide;
        return Math.abs(offsetX) <= halfSide && Math.abs(offsetY) <= halfSide && Math.abs(offsetZ) <= halfSide;
    }

    /**
     * Computes the Euclidean normal lengths of the left, right, bottom and top frustum planes from the 3x3 linear part
     * of a view-projection matrix (row 0, row 1 and row 3). Used with isOutsideFrustum to conservatively cull spheres
     * in clip space before expensive lookups.
     */
    public static void frustumPlaneScales(float m00, float m10, float m20, float m01, float m11, float m21, float m03,
            float m13, float m23, float[] scalesOut) {
        scalesOut[0] = vectorLength(m03 + m00, m13 + m10, m23 + m20);
        scalesOut[1] = vectorLength(m03 - m00, m13 - m10, m23 - m20);
        scalesOut[2] = vectorLength(m03 + m01, m13 + m11, m23 + m21);
        scalesOut[3] = vectorLength(m03 - m01, m13 - m11, m23 - m21);
    }

    /**
     * Whether a sphere of the given world radius around a clip-space center (expanded by a minimum screen pixel margin)
     * lies completely outside the left, right, bottom or top frustum plane, matching isOutsideFrustum in
     * snow_flake_update.fsh.
     */
    public static boolean isOutsideFrustum(float clipX, float clipY, float clipW, float radiusBlocks,
            float[] frustumPlaneScales, float screenWidth, float screenHeight, float minimumRadiusPixels) {
        float positiveW = Math.max(clipW + radiusBlocks, 0.0F);
        float padX = (2.0F * minimumRadiusPixels / Math.max(screenWidth, 1.0F)) * positiveW;
        float padY = (2.0F * minimumRadiusPixels / Math.max(screenHeight, 1.0F)) * positiveW;
        return clipX < -(clipW + radiusBlocks * frustumPlaneScales[0] + padX)
                || clipX > clipW + radiusBlocks * frustumPlaneScales[1] + padX
                || clipY < -(clipW + radiusBlocks * frustumPlaneScales[2] + padY)
                || clipY > clipW + radiusBlocks * frustumPlaneScales[3] + padY;
    }

    public static int packShapeMeta(int lowHalfBits, double shapeWeight, int shapeIndex) {
        int clampedIndex = Math.max(0, Math.min(SHAPE_COUNT - 1, shapeIndex)) & COMPUTE_SHAPE_INDEX_MASK;
        int quantizedWeight = 0;
        if (shapeWeight >= COMPUTE_MIN_SHAPE_WEIGHT) {
            quantizedWeight = (int) Math.max(1L, Math.min(COMPUTE_SHAPE_WEIGHT_MAX,
                    Math.round(clamp(shapeWeight) * COMPUTE_SHAPE_WEIGHT_MAX)));
        }
        return (lowHalfBits & 0xFFFF)
                | (quantizedWeight << COMPUTE_SHAPE_WEIGHT_SHIFT)
                | (clampedIndex << COMPUTE_SHAPE_INDEX_SHIFT);
    }

    public static int unpackShapeLowHalfBits(int packed) {
        return packed & 0xFFFF;
    }

    public static double unpackShapeWeight(int packed) {
        int quantized = (packed >>> COMPUTE_SHAPE_WEIGHT_SHIFT) & COMPUTE_SHAPE_WEIGHT_MAX;
        return quantized / (double) COMPUTE_SHAPE_WEIGHT_MAX;
    }

    public static int unpackShapeIndex(int packed) {
        return (packed >>> COMPUTE_SHAPE_INDEX_SHIFT) & COMPUTE_SHAPE_INDEX_MASK;
    }

    public static int packSplatMipTurn(int mipHalfBits, double turnUnit) {
        double wrapped = turnUnit - Math.floor(turnUnit);
        int quantizedTurn = ((int) Math.floor(wrapped * COMPUTE_TURN_STEPS)) & COMPUTE_TURN_MASK;
        return (mipHalfBits & 0xFFFF) | (quantizedTurn << COMPUTE_TURN_SHIFT);
    }

    public static int unpackSplatMipHalfBits(int packed) {
        return packed & 0xFFFF;
    }

    public static double unpackSplatTurnRadians(int packed) {
        int quantizedTurn = (packed >>> COMPUTE_TURN_SHIFT) & COMPUTE_TURN_MASK;
        return quantizedTurn * (2.0 * Math.PI / COMPUTE_TURN_STEPS);
    }

    public static final class FrameSizing {
        public int boxTier;
        public double boxSide;
        public double askedCount;
        public double drawnCount;
        public int fallingInstances;
        public double blowingGrainSize;
        public boolean blowingGrainsActive;
        public double blowingAskedCount;
        public double blowingDrawnCount;
        public int blowingGrainStart;
        public int blowingInstances;
    }

    public static void computeFrameSizing(int currentTier, boolean radiusChanged, boolean adaptiveBox,
            boolean updateTier, double baseBoxSide, double extinction, double flakeShare, double baseFlakeSize,
            double flakeSize, boolean blowingGrainsEnabled, double blowingExtinction, double blowingHeightScale,
            boolean hasFarHeights, FrameSizing out) {
        computeFrameSizing(currentTier, radiusChanged, adaptiveBox, updateTier, baseBoxSide, extinction, flakeShare,
                baseFlakeSize, flakeSize, blowingGrainsEnabled, blowingExtinction, blowingHeightScale, hasFarHeights,
                CAPACITY, out);
    }

    public static void computeFrameSizing(int currentTier, boolean radiusChanged, boolean adaptiveBox,
            boolean updateTier, double baseBoxSide, double extinction, double flakeShare, double baseFlakeSize,
            double flakeSize, boolean blowingGrainsEnabled, double blowingExtinction, double blowingHeightScale,
            boolean hasFarHeights, int maxFlakes, FrameSizing out) {
        int effectiveCapacity = clampCapacity(maxFlakes);
        int tier = radiusChanged ? 0 : currentTier;
        if (adaptiveBox) {
            if (updateTier) {
                tier = chooseBoxTier(tier, extinction, flakeShare, flakeSize, baseBoxSide, effectiveCapacity);
            }
        } else {
            tier = 0;
        }
        double boxSide = boxSideForTier(baseBoxSide, tier);
        double askedCount = askedCount(extinction, flakeShare, flakeSize, boxSide);
        double drawnCount = drawnCount(extinction, flakeShare, flakeSize, boxSide, effectiveCapacity);
        int fallingInstances = (int) Math.ceil(drawnCount);
        double blowingGrainSize = blowingGrainSize(baseFlakeSize);
        boolean blowingGrainsActive = blowingGrainsEnabled && blowingExtinction > 0.0 && hasFarHeights;
        double blowingAskedCount = blowingGrainsActive
                ? blowingGrainAskedCount(blowingExtinction, blowingHeightScale, flakeShare, blowingGrainSize, boxSide)
                : 0.0;
        double blowingDrawnCount = blowingGrainsActive
                ? blowingGrainDrawnCount(drawnCount, blowingExtinction, blowingHeightScale, flakeShare,
                        blowingGrainSize, boxSide, effectiveCapacity)
                : 0.0;
        int blowingGrainStart = blowingGrainStartIndex(drawnCount, blowingDrawnCount, effectiveCapacity);
        int blowingInstances = effectiveCapacity - blowingGrainStart;
        out.boxTier = tier;
        out.boxSide = boxSide;
        out.askedCount = askedCount;
        out.drawnCount = drawnCount;
        out.fallingInstances = fallingInstances;
        out.blowingGrainSize = blowingGrainSize;
        out.blowingGrainsActive = blowingGrainsActive;
        out.blowingAskedCount = blowingAskedCount;
        out.blowingDrawnCount = blowingDrawnCount;
        out.blowingGrainStart = blowingGrainStart;
        out.blowingInstances = blowingInstances;
    }

    public static double froxelSnowReach(int currentTier, boolean levelOrRadiusChanged, boolean adaptiveBox,
            double baseBoxSide, double extinction, double flakeShare, double baseFlakeSize, double flakeSize,
            boolean blowingGrainsEnabled, double blowingExtinction, double blowingHeightScale, boolean hasFarHeights,
            boolean farFieldEnabled, double froxelRange, boolean eyeSheltered, double flutterRadius,
            double cavitySwirl, FrameSizing scratch) {
        return froxelSnowReach(currentTier, levelOrRadiusChanged, adaptiveBox, baseBoxSide, extinction, flakeShare,
                baseFlakeSize, flakeSize, blowingGrainsEnabled, blowingExtinction, blowingHeightScale, hasFarHeights,
                farFieldEnabled, froxelRange, eyeSheltered, flutterRadius, cavitySwirl, CAPACITY,
                SnowFarField.SHELL_COUNT, scratch);
    }

    public static double froxelSnowReach(int currentTier, boolean levelOrRadiusChanged, boolean adaptiveBox,
            double baseBoxSide, double extinction, double flakeShare, double baseFlakeSize, double flakeSize,
            boolean blowingGrainsEnabled, double blowingExtinction, double blowingHeightScale, boolean hasFarHeights,
            boolean farFieldEnabled, double froxelRange, boolean eyeSheltered, double flutterRadius,
            double cavitySwirl, int maxFlakes, int maxFarShells, FrameSizing scratch) {
        int baseTier = levelOrRadiusChanged ? 0 : currentTier;
        computeFrameSizing(baseTier, false, adaptiveBox, true, baseBoxSide, extinction, flakeShare, baseFlakeSize,
                flakeSize, blowingGrainsEnabled, blowingExtinction, blowingHeightScale, hasFarHeights, maxFlakes,
                scratch);
        int conservativeTier = adaptiveBox ? Math.min(baseTier, scratch.boxTier) : 0;
        if (conservativeTier != scratch.boxTier) {
            computeFrameSizing(conservativeTier, false, adaptiveBox, false, baseBoxSide, extinction, flakeShare,
                    baseFlakeSize, flakeSize, blowingGrainsEnabled, blowingExtinction, blowingHeightScale,
                    hasFarHeights, maxFlakes, scratch);
        }
        if (scratch.fallingInstances + scratch.blowingInstances <= 0 || !(scratch.boxSide > 0.0)) {
            return 0.0;
        }
        double flutterMargin = (Math.max(0.0, flutterRadius) + Math.max(0.0, cavitySwirl))
                * LARGEST_FLUTTER_RADIUS_SHARE;
        double reach = 0.5 * scratch.boxSide + flutterMargin;
        if (farFieldEnabled && scratch.drawnCount > 0.0) {
            double farRange = SnowFarField.maxRange(scratch.boxSide, froxelRange, extinction, eyeSheltered,
                    maxFarShells);
            if (farRange > reach) {
                reach = farRange;
            }
        }
        return reach;
    }

    private static float vectorLength(float x, float y, float z) {
        return (float) Math.sqrt((double) x * x + (double) y * y + (double) z * z);
    }

    private static double mix(double from, double to, double share) {
        return from + (to - from) * share;
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
