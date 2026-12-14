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

package com.teammoeg.frostedheart.content.climate.render.cloud;

/**
 * Pure-Java double-buffered cycle scheduler for amortized volumetric cloud cubemap updates. Locks one immutable
 * snapshot per cycle into the back buffer, steps 1 slice/frame normally or 2 slices/frame during fast travel, swaps
 * atomically when a cycle finishes, triggers synchronous 1-frame flushes on discontinuities, and computes continuous
 * horizontal ray reprojection against the active front snapshot. Allocates nothing per frame.
 */
public final class CloudCycleScheduler {
    public static final double TELEPORT_DISTANCE_BLOCKS = 128.0;
    public static final double TELEPORT_DISTANCE_SQUARED = TELEPORT_DISTANCE_BLOCKS * TELEPORT_DISTANCE_BLOCKS;
    public static final double SUN_JUMP_DEGREES = 1.0;
    public static final double SUN_JUMP_COSINE = Math.cos(Math.toRadians(SUN_JUMP_DEGREES));
    public static final double FAST_TRAVEL_SPEED_THRESHOLD = 15.0;
    public static final double PAUSE_FLUSH_SECONDS = 1.0;
    public static final double WEATHER_JUMP_THRESHOLD = 0.15;
    private static final double SPEED_ATTACK_TAU = 0.08;
    private static final double SPEED_DECAY_TAU = 0.35;
    private static final double MAX_SPEED_STEP_SECONDS = 0.25;
    private static final double MAX_PAUSE_TRACKED_SECONDS = 10.0;
    private static final double SCREENSHOT_POSITION_TOLERANCE = 0.05;
    private static final double SCREENSHOT_MORPH_TOLERANCE = 1.0e-4;
    private static final double SCREENSHOT_SUN_COSINE = 0.999999;
    private static final double SCREENSHOT_WEATHER_TOLERANCE = 1.0e-3;
    private static final double SCREENSHOT_LIGHT_TOLERANCE = 1.0e-3;

    public static final String FLUSH_NONE = "none";
    public static final String FLUSH_INITIAL = "initial";
    public static final String FLUSH_REQUESTED = "requested";
    public static final String FLUSH_PAUSE_RESUME = "pause_resume";
    public static final String FLUSH_TELEPORT = "teleport";
    public static final String FLUSH_SUN_JUMP = "sun_jump";
    public static final String FLUSH_SETTINGS = "settings";
    public static final String FLUSH_WEATHER_JUMP = "weather_jump";
    public static final String FLUSH_SCREENSHOT = "screenshot";

    /**
     * Reusable snapshot of every uniform needed to march one coherent cubemap cycle and reproject against it.
     */
    public static final class Snapshot {
        public boolean valid;
        public double cameraX;
        public double cameraY;
        public double cameraZ;
        public double scrollX;
        public double scrollZ;
        public double morphPhase;
        public double windDirectionX;
        public double windDirectionZ;
        public double baseAltitude;
        public double thickness;
        public double curvatureRadius;
        public double parallaxScale;
        public double sunDirectionX;
        public double sunDirectionY;
        public double sunDirectionZ;
        public double coverage;
        public double cloudType;
        public double densityScale;
        public final double[] directLight = new double[CloudLighting.CHANNELS];
        public final double[] skyTopLight = new double[CloudLighting.CHANNELS];
        public final double[] skyHorizonLight = new double[CloudLighting.CHANNELS];
        public final double[] groundBounceLight = new double[CloudLighting.CHANNELS];
        public float forwardScatter;
        public float backScatter;
        public float backScatterWeight;
        public float powderStrength;
        public float groundBounceWeight;
        public int faceSize;
        public int sliceCount;
        public int viewSteps;
        public int lightSteps;
        public final float[] aerialParams = new float[4];

        public void clear() {
            valid = false;
            aerialParams[0] = 0.0F;
            aerialParams[1] = 0.0F;
            aerialParams[2] = 0.0F;
            aerialParams[3] = 0.0F;
        }

        public void computeAerialParams() {
            double observerRadius = curvatureRadius + cameraY;
            double deltaEnter = baseAltitude - cameraY;
            double deltaMid = deltaEnter + 0.5 * thickness;
            double deltaExit = deltaEnter + thickness;
            double maxHorizonDistance = Math.sqrt(deltaExit * (2.0 * observerRadius + deltaExit));
            aerialParams[0] = (float) observerRadius;
            aerialParams[1] = (float) deltaMid;
            aerialParams[2] = (float) deltaEnter;
            aerialParams[3] = (float) maxHorizonDistance;
        }

        public void copyFrom(Snapshot source) {
            this.valid = source.valid;
            this.cameraX = source.cameraX;
            this.cameraY = source.cameraY;
            this.cameraZ = source.cameraZ;
            this.scrollX = source.scrollX;
            this.scrollZ = source.scrollZ;
            this.morphPhase = source.morphPhase;
            this.windDirectionX = source.windDirectionX;
            this.windDirectionZ = source.windDirectionZ;
            this.baseAltitude = source.baseAltitude;
            this.thickness = source.thickness;
            this.curvatureRadius = source.curvatureRadius;
            this.parallaxScale = source.parallaxScale;
            this.sunDirectionX = source.sunDirectionX;
            this.sunDirectionY = source.sunDirectionY;
            this.sunDirectionZ = source.sunDirectionZ;
            this.coverage = source.coverage;
            this.cloudType = source.cloudType;
            this.densityScale = source.densityScale;
            for (int channel = 0; channel < CloudLighting.CHANNELS; channel++) {
                this.directLight[channel] = source.directLight[channel];
                this.skyTopLight[channel] = source.skyTopLight[channel];
                this.skyHorizonLight[channel] = source.skyHorizonLight[channel];
                this.groundBounceLight[channel] = source.groundBounceLight[channel];
            }
            this.forwardScatter = source.forwardScatter;
            this.backScatter = source.backScatter;
            this.backScatterWeight = source.backScatterWeight;
            this.powderStrength = source.powderStrength;
            this.groundBounceWeight = source.groundBounceWeight;
            this.faceSize = source.faceSize;
            this.sliceCount = source.sliceCount;
            this.viewSteps = source.viewSteps;
            this.lightSteps = source.lightSteps;
            for (int index = 0; index < 4; index++) {
                this.aerialParams[index] = source.aerialParams[index];
            }
        }

        public boolean matchesConfigAndQuality(Snapshot other) {
            return faceSize == other.faceSize
                    && sliceCount == other.sliceCount
                    && viewSteps == other.viewSteps
                    && lightSteps == other.lightSteps
                    && Double.compare(baseAltitude, other.baseAltitude) == 0
                    && Double.compare(thickness, other.thickness) == 0
                    && Double.compare(curvatureRadius, other.curvatureRadius) == 0
                    && Double.compare(parallaxScale, other.parallaxScale) == 0
                    && Float.compare(forwardScatter, other.forwardScatter) == 0
                    && Float.compare(backScatter, other.backScatter) == 0
                    && Float.compare(backScatterWeight, other.backScatterWeight) == 0
                    && Float.compare(powderStrength, other.powderStrength) == 0
                    && Float.compare(groundBounceWeight, other.groundBounceWeight) == 0;
        }

        public boolean matchesScreenshotExact(Snapshot other) {
            if (!valid || !matchesConfigAndQuality(other)) {
                return false;
            }
            double dx = cameraX - other.cameraX;
            double dy = cameraY - other.cameraY;
            double dz = cameraZ - other.cameraZ;
            if (dx * dx + dy * dy + dz * dz > SCREENSHOT_POSITION_TOLERANCE * SCREENSHOT_POSITION_TOLERANCE) {
                return false;
            }
            double dsx = CloudGeometry.wrappedDelta(scrollX, other.scrollX, CloudMotion.SCROLL_WRAP_METERS);
            double dsz = CloudGeometry.wrappedDelta(scrollZ, other.scrollZ, CloudMotion.SCROLL_WRAP_METERS);
            if (dsx * dsx + dsz * dsz > SCREENSHOT_POSITION_TOLERANCE * SCREENSHOT_POSITION_TOLERANCE) {
                return false;
            }
            double dm = CloudGeometry.wrappedDelta(morphPhase, other.morphPhase, CloudMotion.MORPH_WRAP);
            if (Math.abs(dm) > SCREENSHOT_MORPH_TOLERANCE) {
                return false;
            }
            double sunDot = sunDirectionX * other.sunDirectionX + sunDirectionY * other.sunDirectionY
                    + sunDirectionZ * other.sunDirectionZ;
            if (sunDot < SCREENSHOT_SUN_COSINE) {
                return false;
            }
            if (Math.abs(coverage - other.coverage) > SCREENSHOT_WEATHER_TOLERANCE
                    || Math.abs(cloudType - other.cloudType) > SCREENSHOT_WEATHER_TOLERANCE
                    || Math.abs(densityScale - other.densityScale) > SCREENSHOT_WEATHER_TOLERANCE) {
                return false;
            }
            for (int channel = 0; channel < CloudLighting.CHANNELS; channel++) {
                if (Math.abs(directLight[channel] - other.directLight[channel]) > SCREENSHOT_LIGHT_TOLERANCE
                        || Math.abs(skyTopLight[channel] - other.skyTopLight[channel]) > SCREENSHOT_LIGHT_TOLERANCE
                        || Math.abs(skyHorizonLight[channel] - other.skyHorizonLight[channel])
                                > SCREENSHOT_LIGHT_TOLERANCE
                        || Math.abs(groundBounceLight[channel] - other.groundBounceLight[channel])
                                > SCREENSHOT_LIGHT_TOLERANCE) {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * Reusable plan returned by planFrame describing what slices to march on this frame.
     */
    public static final class Plan {
        public boolean fullFlush;
        public int targetCubeIndex;
        public int startSlice;
        public int sliceCountToMarch;
        public boolean swapsAfterMarch;
        public String flushReason = FLUSH_NONE;
    }

    private Snapshot frontSnapshot = new Snapshot();
    private Snapshot backSnapshot = new Snapshot();
    private final Plan reusablePlan = new Plan();
    private int frontCubeIndex = 0;
    private int backCubeIndex = 1;
    private boolean backInProgress;
    private int nextSliceIndex;
    private boolean flushRequested;
    private boolean hasLastCamera;
    private double lastCameraX;
    private double lastCameraY;
    private double lastCameraZ;
    private double smoothedCameraSpeed;
    private double pauseDurationSeconds;
    private long completedCycles;
    private int lastSlicesPerFrame = 1;
    private String lastFlushReason = FLUSH_NONE;

    /**
     * Resets all scheduler state (e.g. on level switch or cubemap reallocation), forcing a synchronous flush on the
     * next visible sky frame.
     */
    public void reset() {
        frontSnapshot.clear();
        backSnapshot.clear();
        frontCubeIndex = 0;
        backCubeIndex = 1;
        backInProgress = false;
        nextSliceIndex = 0;
        flushRequested = false;
        hasLastCamera = false;
        smoothedCameraSpeed = 0.0;
        pauseDurationSeconds = 0.0;
        lastSlicesPerFrame = 1;
        lastFlushReason = FLUSH_NONE;
    }

    /**
     * Invalidates only the front cubemap contents (for example after reallocating textures for a new face size),
     * forcing a synchronous 1-frame flush on the next sky frame without resetting cumulative cycle stats.
     */
    public void invalidateFront() {
        frontSnapshot.clear();
        backSnapshot.clear();
        backInProgress = false;
        nextSliceIndex = 0;
    }

    /**
     * Requests a synchronous 1-frame flush on the next active sky frame.
     */
    public void requestFlush() {
        flushRequested = true;
    }

    /**
     * Accumulates wall time spent paused (indoor visibility occlusion or opaque blizzard fog skip). Resets camera
     * velocity history so resuming never misreads movement during the pause as fast travel.
     */
    public void recordPauseTime(double stepSeconds) {
        if (Double.isFinite(stepSeconds) && stepSeconds > 0.0) {
            pauseDurationSeconds = Math.min(MAX_PAUSE_TRACKED_SECONDS, pauseDurationSeconds + stepSeconds);
        }
        hasLastCamera = false;
        smoothedCameraSpeed = 0.0;
    }

    /**
     * Plans the cubemap work for the current active sky frame without allocating. Call commitMarch after the OpenGL
     * draw completes so failed draws never corrupt the front/back buffer state.
     */
    public Plan planFrame(Snapshot current, double stepSeconds, boolean screenshotMode) {
        boolean teleported = updateCameraSpeed(current.cameraX, current.cameraY, current.cameraZ, stepSeconds);
        boolean resumedAfterGap = Double.isFinite(stepSeconds) && stepSeconds >= PAUSE_FLUSH_SECONDS;
        String flushReason = detectFlushReason(current, teleported, resumedAfterGap, screenshotMode);
        flushRequested = false;
        pauseDurationSeconds = 0.0;

        if (flushReason != FLUSH_NONE) {
            frontSnapshot.copyFrom(current);
            frontSnapshot.valid = false;
            backInProgress = false;
            nextSliceIndex = 0;
            reusablePlan.fullFlush = true;
            reusablePlan.targetCubeIndex = frontCubeIndex;
            reusablePlan.startSlice = 0;
            reusablePlan.sliceCountToMarch = current.sliceCount;
            reusablePlan.swapsAfterMarch = false;
            reusablePlan.flushReason = flushReason;
            lastSlicesPerFrame = current.sliceCount;
            return reusablePlan;
        }

        if (screenshotMode && frontSnapshot.matchesScreenshotExact(current)) {
            reusablePlan.fullFlush = false;
            reusablePlan.targetCubeIndex = backCubeIndex;
            reusablePlan.startSlice = 0;
            reusablePlan.sliceCountToMarch = 0;
            reusablePlan.swapsAfterMarch = false;
            reusablePlan.flushReason = FLUSH_NONE;
            lastSlicesPerFrame = 0;
            return reusablePlan;
        }

        if (!backInProgress) {
            backSnapshot.copyFrom(current);
            backSnapshot.valid = true;
            backInProgress = true;
            nextSliceIndex = 0;
        }

        int slicesPerFrame = (backSnapshot.sliceCount > 1 && smoothedCameraSpeed > FAST_TRAVEL_SPEED_THRESHOLD)
                ? 2 : 1;
        int remaining = backSnapshot.sliceCount - nextSliceIndex;
        int count = Math.min(slicesPerFrame, remaining);
        boolean completes = (nextSliceIndex + count) >= backSnapshot.sliceCount;

        reusablePlan.fullFlush = false;
        reusablePlan.targetCubeIndex = backCubeIndex;
        reusablePlan.startSlice = nextSliceIndex;
        reusablePlan.sliceCountToMarch = count;
        reusablePlan.swapsAfterMarch = completes;
        reusablePlan.flushReason = FLUSH_NONE;
        lastSlicesPerFrame = count;
        return reusablePlan;
    }

    /**
     * Commits the result of executing the given Plan on the GPU, advancing the slice cursor or atomically swapping the
     * front and back cubemap buffers on cycle completion.
     */
    public void commitMarch(Plan plan) {
        if (plan.fullFlush) {
            frontSnapshot.valid = true;
            completedCycles++;
            lastFlushReason = plan.flushReason;
            return;
        }
        if (plan.sliceCountToMarch <= 0) {
            return;
        }
        nextSliceIndex += plan.sliceCountToMarch;
        if (plan.swapsAfterMarch) {
            int previousFront = frontCubeIndex;
            frontCubeIndex = backCubeIndex;
            backCubeIndex = previousFront;

            Snapshot previousFrontSnapshot = frontSnapshot;
            frontSnapshot = backSnapshot;
            backSnapshot = previousFrontSnapshot;

            backInProgress = false;
            nextSliceIndex = 0;
            completedCycles++;
        }
    }

    /**
     * Computes the continuous 60-240 FPS ray reprojection parameters (deltaX, deltaZ, cloudMidAltitude,
     * maxHorizonDistance) against the currently bound frontSnapshot without allocating.
     */
    public void computeReprojection(double currentCameraX, double currentCameraZ, double currentScrollX,
            double currentScrollZ, float[] outParams) {
        if (!frontSnapshot.valid || frontSnapshot.aerialParams[3] <= 0.0F) {
            outParams[0] = 0.0F;
            outParams[1] = 0.0F;
            outParams[2] = 0.0F;
            outParams[3] = 0.0F;
            return;
        }
        double deltaCameraX = (currentCameraX - frontSnapshot.cameraX) * frontSnapshot.parallaxScale;
        double deltaCameraZ = (currentCameraZ - frontSnapshot.cameraZ) * frontSnapshot.parallaxScale;
        double deltaScrollX = CloudGeometry.wrappedDelta(currentScrollX, frontSnapshot.scrollX,
                CloudMotion.SCROLL_WRAP_METERS);
        double deltaScrollZ = CloudGeometry.wrappedDelta(currentScrollZ, frontSnapshot.scrollZ,
                CloudMotion.SCROLL_WRAP_METERS);
        outParams[0] = (float) (deltaCameraX - deltaScrollX);
        outParams[1] = (float) (deltaCameraZ - deltaScrollZ);
        outParams[2] = frontSnapshot.aerialParams[1];
        outParams[3] = frontSnapshot.aerialParams[3];
    }

    /**
     * Snapshot currently bound on frontCube.
     */
    public Snapshot frontSnapshot() {
        return frontSnapshot;
    }

    /**
     * Snapshot currently being marched into backCube.
     */
    public Snapshot backSnapshot() {
        return backSnapshot;
    }

    public int frontCubeIndex() {
        return frontCubeIndex;
    }

    public int backCubeIndex() {
        return backCubeIndex;
    }

    public boolean isFrontValid() {
        return frontSnapshot.valid;
    }

    public boolean isBackInProgress() {
        return backInProgress;
    }

    public int nextSliceIndex() {
        return nextSliceIndex;
    }

    public double cameraSpeed() {
        return smoothedCameraSpeed;
    }

    public boolean isFastTravelActive() {
        return smoothedCameraSpeed > FAST_TRAVEL_SPEED_THRESHOLD;
    }

    public int lastSlicesPerFrame() {
        return lastSlicesPerFrame;
    }

    public long completedCycles() {
        return completedCycles;
    }

    public String lastFlushReason() {
        return lastFlushReason;
    }

    private boolean updateCameraSpeed(double cameraX, double cameraY, double cameraZ, double stepSeconds) {
        if (!hasLastCamera) {
            lastCameraX = cameraX;
            lastCameraY = cameraY;
            lastCameraZ = cameraZ;
            hasLastCamera = true;
            smoothedCameraSpeed = 0.0;
            return false;
        }
        double dx = cameraX - lastCameraX;
        double dy = cameraY - lastCameraY;
        double dz = cameraZ - lastCameraZ;
        double distanceSquared = dx * dx + dy * dy + dz * dz;
        lastCameraX = cameraX;
        lastCameraY = cameraY;
        lastCameraZ = cameraZ;
        if (distanceSquared > TELEPORT_DISTANCE_SQUARED) {
            smoothedCameraSpeed = 0.0;
            return true;
        }
        if (Double.isFinite(stepSeconds) && stepSeconds > 1.0e-5) {
            double clampedStep = Math.min(stepSeconds, MAX_SPEED_STEP_SECONDS);
            double instantSpeed = Math.sqrt(distanceSquared) / clampedStep;
            double tau = instantSpeed > smoothedCameraSpeed ? SPEED_ATTACK_TAU : SPEED_DECAY_TAU;
            double blend = 1.0 - Math.exp(-clampedStep / tau);
            smoothedCameraSpeed += (instantSpeed - smoothedCameraSpeed) * blend;
        }
        return false;
    }

    private String detectFlushReason(Snapshot current, boolean teleported, boolean resumedAfterGap,
            boolean screenshotMode) {
        if (!frontSnapshot.valid) {
            return FLUSH_INITIAL;
        }
        if (flushRequested) {
            return FLUSH_REQUESTED;
        }
        if (pauseDurationSeconds >= PAUSE_FLUSH_SECONDS || resumedAfterGap) {
            return FLUSH_PAUSE_RESUME;
        }
        if (teleported) {
            return FLUSH_TELEPORT;
        }
        double dx = current.cameraX - frontSnapshot.cameraX;
        double dy = current.cameraY - frontSnapshot.cameraY;
        double dz = current.cameraZ - frontSnapshot.cameraZ;
        if (dx * dx + dy * dy + dz * dz > TELEPORT_DISTANCE_SQUARED) {
            return FLUSH_TELEPORT;
        }
        double sunDot = current.sunDirectionX * frontSnapshot.sunDirectionX
                + current.sunDirectionY * frontSnapshot.sunDirectionY
                + current.sunDirectionZ * frontSnapshot.sunDirectionZ;
        if (sunDot < SUN_JUMP_COSINE) {
            return FLUSH_SUN_JUMP;
        }
        if (!frontSnapshot.matchesConfigAndQuality(current)) {
            return FLUSH_SETTINGS;
        }
        if (Math.abs(current.coverage - frontSnapshot.coverage) > WEATHER_JUMP_THRESHOLD
                || Math.abs(current.cloudType - frontSnapshot.cloudType) > WEATHER_JUMP_THRESHOLD
                || Math.abs(current.densityScale - frontSnapshot.densityScale) > WEATHER_JUMP_THRESHOLD) {
            return FLUSH_WEATHER_JUMP;
        }
        if (screenshotMode && !frontSnapshot.matchesScreenshotExact(current)) {
            return FLUSH_SCREENSHOT;
        }
        return FLUSH_NONE;
    }
}
