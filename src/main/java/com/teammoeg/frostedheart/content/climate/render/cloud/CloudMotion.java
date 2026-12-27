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
 * Pure-Java cloud drift and 3D evolution state. Anchors each world to a deterministic SplitMix64 origin from its
 * synced biome zoom seed, drifts along the weather wind, catches up across large dayTime skips, pauses cleanly when
 * the game is paused or frozen, and supports deterministic held positions for reproducible screenshots.
 */
public final class CloudMotion {
    public static final double BASE_DRIFT_SPEED = 4.0;
    public static final double DEFAULT_WIND_SPEED_SCALE = 2.5;
    public static final double MAXIMUM_STEP_SECONDS = 0.25;
    public static final double DAY_TIME_JUMP_THRESHOLD = 100.0;
    public static final double TICKS_PER_SECOND = 20.0;
    public static final double MORPH_RATE_PER_SECOND = 0.004;
    /**
     * Horizontal wrap period in blocks, chosen as an exact multiple of all shader tile sizes (32768, 16384, 2048, 512)
     * so GPU float coordinates stay small and wrap seamlessly.
     */
    public static final double SCROLL_WRAP_METERS = 65536.0;
    /**
     * Vertical 3D evolution wrap period in tile units (exact integer multiple of 1.0).
     */
    public static final double MORPH_WRAP = 64.0;

    private long worldSeed;
    private double originX;
    private double originZ;
    private double scrollX;
    private double scrollZ;
    private double morphPhase;
    private double heldScrollX;
    private double heldScrollZ;
    private double heldMorphPhase;
    private boolean usingHeldState;
    private boolean initialized;
    private double lastDayTicks;
    private double windDirectionX = 1.0;
    private double windDirectionZ;
    private double currentSpeed = BASE_DRIFT_SPEED;
    private boolean frozen;

    public CloudMotion() {
        reset(0L);
    }

    /**
     * Resets motion for a new world seed, deriving a deterministic wrap-safe origin via SplitMix64.
     */
    public void reset(long seed) {
        this.worldSeed = seed;
        long hashX = splitMix64(seed ^ 0x243F6A8885A308D3L);
        long hashZ = splitMix64(hashX ^ 0x13198A2E03707344L);
        this.originX = unitDouble(hashX) * SCROLL_WRAP_METERS;
        this.originZ = unitDouble(hashZ) * SCROLL_WRAP_METERS;
        this.scrollX = originX;
        this.scrollZ = originZ;
        this.morphPhase = 0.0;
        this.heldScrollX = originX;
        this.heldScrollZ = originZ;
        this.heldMorphPhase = 0.0;
        this.usingHeldState = false;
        this.initialized = false;
        this.lastDayTicks = 0.0;
        this.windDirectionX = 1.0;
        this.windDirectionZ = 0.0;
        this.currentSpeed = BASE_DRIFT_SPEED;
    }

    /**
     * Advances cloud drift and evolution for one frame.
     *
     * @param stepSeconds elapsed wall seconds since the previous frame
     * @param dayTicks current level dayTime plus partialTick
     * @param weatherWindSpeed current WeatherLaw wind speed in blocks per second
     * @param windDirectionRadians wind direction in radians, or NaN to keep the last direction
     * @param windSpeedScale multiplier on weatherWindSpeed added to BASE_DRIFT_SPEED
     * @param paused whether the client is paused
     * @param deterministicHold whether screenshot mode or held weather requires deterministic (seed, dayTicks) state
     */
    public void update(double stepSeconds, double dayTicks, double weatherWindSpeed, double windDirectionRadians,
            double windSpeedScale, boolean paused, boolean deterministicHold) {
        if (Double.isFinite(windDirectionRadians)) {
            windDirectionX = Math.cos(windDirectionRadians);
            windDirectionZ = Math.sin(windDirectionRadians);
        }
        double clampedWind = Double.isFinite(weatherWindSpeed) && weatherWindSpeed > 0.0 ? weatherWindSpeed : 0.0;
        double clampedScale = Double.isFinite(windSpeedScale) && windSpeedScale > 0.0 ? windSpeedScale : 0.0;
        currentSpeed = BASE_DRIFT_SPEED + clampedScale * clampedWind;

        if (deterministicHold) {
            double safeDayTicks = Double.isFinite(dayTicks) ? dayTicks : 0.0;
            double simulatedSeconds = safeDayTicks / TICKS_PER_SECOND;
            double heldDistance = simulatedSeconds * BASE_DRIFT_SPEED;
            heldScrollX = wrapMod(originX + heldDistance * windDirectionX, SCROLL_WRAP_METERS);
            heldScrollZ = wrapMod(originZ + heldDistance * windDirectionZ, SCROLL_WRAP_METERS);
            heldMorphPhase = wrapMod(simulatedSeconds * MORPH_RATE_PER_SECOND, MORPH_WRAP);
            usingHeldState = true;
            if (Double.isFinite(dayTicks)) {
                lastDayTicks = dayTicks;
                initialized = true;
            }
            return;
        }

        usingHeldState = false;
        if (!initialized) {
            if (Double.isFinite(dayTicks)) {
                lastDayTicks = dayTicks;
                initialized = true;
            }
            return;
        }

        if (paused || frozen) {
            if (Double.isFinite(dayTicks)) {
                lastDayTicks = dayTicks;
            }
            return;
        }

        double deltaSeconds = 0.0;
        if (Double.isFinite(stepSeconds) && stepSeconds > 0.0) {
            deltaSeconds = Math.min(stepSeconds, MAXIMUM_STEP_SECONDS);
        }

        if (Double.isFinite(dayTicks)) {
            double deltaDayTicks = dayTicks - lastDayTicks;
            lastDayTicks = dayTicks;
            if (Math.abs(deltaDayTicks) > DAY_TIME_JUMP_THRESHOLD) {
                deltaSeconds += deltaDayTicks / TICKS_PER_SECOND;
            }
        }

        if (deltaSeconds != 0.0) {
            double distance = currentSpeed * deltaSeconds;
            scrollX = wrapMod(scrollX + distance * windDirectionX, SCROLL_WRAP_METERS);
            scrollZ = wrapMod(scrollZ + distance * windDirectionZ, SCROLL_WRAP_METERS);
            double morphStep = deltaSeconds * MORPH_RATE_PER_SECOND * (1.0 + 0.04 * clampedWind);
            morphPhase = wrapMod(morphPhase + morphStep, MORPH_WRAP);
        }
    }

    public double scrollX() {
        return usingHeldState ? heldScrollX : scrollX;
    }

    public double scrollZ() {
        return usingHeldState ? heldScrollZ : scrollZ;
    }

    public double morphPhase() {
        return usingHeldState ? heldMorphPhase : morphPhase;
    }

    public double windDirectionX() {
        return windDirectionX;
    }

    public double windDirectionZ() {
        return windDirectionZ;
    }

    public double currentSpeed() {
        return currentSpeed;
    }

    public long worldSeed() {
        return worldSeed;
    }

    public double originX() {
        return originX;
    }

    public double originZ() {
        return originZ;
    }

    public boolean isFrozen() {
        return frozen;
    }

    public void setFrozen(boolean frozen) {
        this.frozen = frozen;
    }

    public boolean toggleFrozen() {
        frozen = !frozen;
        return frozen;
    }

    /**
     * SplitMix64 mixing step for deterministic per-world origin hashing.
     */
    public static long splitMix64(long value) {
        long mixed = value + 0x9E3779B97F4A7C15L;
        mixed = (mixed ^ (mixed >>> 30)) * 0xBF58476D1CE4E5B9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94D049BB133111EBL;
        return mixed ^ (mixed >>> 31);
    }

    private static double unitDouble(long bits) {
        return (bits >>> 11) * 0x1.0p-53;
    }

    private static double wrapMod(double value, double period) {
        double wrapped = value - Math.floor(value / period) * period;
        if (wrapped >= period || wrapped < 0.0) {
            return 0.0;
        }
        return wrapped;
    }
}
