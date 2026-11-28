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
     * The step between faces in the w of a splat, which holds the seconds since the hit below it, so it must exceed the
     * longest snowSplatSeconds.
     */
    public static final double SPLAT_FACE_STRIDE = 16.0;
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
    public static final int SHAPE_COUNT = FlakeShapeGenerator.DEFAULT_COUNT;
    public static final int SHAPE_SIZE = FlakeShapeGenerator.DEFAULT_SIZE;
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
        double blizzard = Double.isFinite(blizzardMaxDrift) && blizzardMaxDrift > 0.0 ? blizzardMaxDrift : snow;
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
     * The number of flakes to draw, which is askedCount capped at CAPACITY. It may end in a fraction, which fades the
     * last flake.
     */
    public static double drawnCount(double extinction, double flakeShare, double flakeSize, double boxSide) {
        return Math.min(askedCount(extinction, flakeShare, flakeSize, boxSide), CAPACITY);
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
        int tier = Math.max(0, Math.min(BOX_TIER_SCALES.length - 1, currentTier));
        while (tier + 1 < BOX_TIER_SCALES.length) {
            double currentSide = boxSideForTier(baseBoxSide, tier);
            double smallerSide = boxSideForTier(baseBoxSide, tier + 1);
            if (!(smallerSide < currentSide)
                    || !(askedCount(extinction, flakeShare, flakeSize, currentSide) > CAPACITY)) {
                break;
            }
            tier++;
        }
        while (tier > 0) {
            double largerSide = boxSideForTier(baseBoxSide, tier - 1);
            if (!(askedCount(extinction, flakeShare, flakeSize, largerSide) < BOX_TIER_GROW_SHARE * CAPACITY)) {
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
