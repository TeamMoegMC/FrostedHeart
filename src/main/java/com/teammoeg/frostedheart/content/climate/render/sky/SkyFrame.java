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

package com.teammoeg.frostedheart.content.climate.render.sky;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.render.fog.ClimateWeather;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * What the calculated sky draws from in one frame, which is the light, the ice optical depth, the grid indices they
 * call for, the diamond dust, the day exposure, the night sky floor, and the weather. It is filled at its first use in a frame and reused by the
 * draw, the fog color, the daylight, and CalculatedSkyRenderer.isSettled, so the renderer calls IceWeatherDepth.update
 * and DiamondDustExtinction.update once per frame.
 * A new frame begins with each render tick, and a call with another partial tick fills it again. Render thread only.
 * Blend weights are not part of the frame, because they depend on the state the renderer draws from, and a build that
 * finishes in CalculatedSkyRenderer.render replaces that state after the fog color and the daylight of the same frame.
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class SkyFrame {
    private static final SkyFrame CURRENT = new SkyFrame();
    private static long frameNumber;

    private boolean stale = true;
    private float partialTick;
    private final SkyLight light = new SkyLight();
    private double iceDepth;
    private int haloIndex;
    private int depthIndex;
    private int viewIndex;
    private double dustExtinction;
    private double dayExposure;
    private final double[] nightFloor = new double[SkyAtmosphere.CHANNEL_COUNT];
    private float rainLevel;
    private float thunderLevel;

    private SkyFrame() {
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            CURRENT.stale = true;
            frameNumber++;
        }
    }

    /**
     * A number that changes with every frame.
     */
    public static long frameNumber() {
        return frameNumber;
    }

    /**
     * The frame for the level and partial tick, filled if this is its first use in the frame.
     */
    public static SkyFrame current(ClientLevel level, float partialTick) {
        if (CURRENT.stale || CURRENT.partialTick != partialTick) {
            CURRENT.fill(level, partialTick);
        }
        return CURRENT;
    }

    private void fill(ClientLevel level, float partialTick) {
        this.partialTick = partialTick;
        double timeOfDayAngle = level.getTimeOfDay(partialTick) * Math.PI * 2.0;
        MoonLight.chooseLight(light, timeOfDayAngle, level.getMoonPhase(), SkySetting.MOONLIGHT_SWITCH_DEGREES.get(),
                SkySetting.MOONLIGHT_FADE_DEGREES.get(), SkySetting.MOONLIGHT_BRIGHTNESS.get(),
                SkySetting.MOONLIGHT_BLUE_SHIFT.get());
        iceDepth = IceWeatherDepth.update(partialTick);
        haloIndex = SkyBuilder.haloGridIndex(light.elevationRadians());
        depthIndex = IceDepthGrid.index(iceDepth);
        viewIndex = SkyBuilder.viewGridIndex(light.elevationRadians());
        dustExtinction = DiamondDustExtinction.update(partialTick);
        dayExposure = SkySetting.EXPOSURE.get();
        NightSkyDimming.floorColor(SkySetting.NIGHT_SKY_FLOOR.get(), SkySetting.MOONLIGHT_BLUE_SHIFT.get(), nightFloor);
        ClimateWeather.update(level, partialTick);
        rainLevel = ClimateWeather.law().skyRainLevel();
        thunderLevel = ClimateWeather.law().skyThunderLevel();
        stale = false;
    }

    /**
     * The light the sky is drawn for in this frame, the sun or the moon, as MoonLight.chooseLight sets it.
     */
    public SkyLight light() {
        return light;
    }

    /**
     * The ice optical depth drawn in this frame, as IceWeatherDepth gives it.
     */
    public double iceDepth() {
        return iceDepth;
    }

    /**
     * The index of the halo map grid at or below the light.
     */
    public int haloIndex() {
        return haloIndex;
    }

    /**
     * The index of IceDepthGrid at or below the ice depth.
     */
    public int depthIndex() {
        return depthIndex;
    }

    /**
     * The index of the sky view grid at or below the light.
     */
    public int viewIndex() {
        return viewIndex;
    }

    /**
     * The extinction of the diamond dust near the ground in this frame, per kilometer, as DiamondDustExtinction gives it.
     */
    public double dustExtinction() {
        return dustExtinction;
    }

    /**
     * The exposure by day, the setting exposure. CalculatedSkyRenderer.exposure gives the exposure the frame is drawn
     * with, which adapts to the sky.
     */
    public double dayExposure() {
        return dayExposure;
    }

    /**
     * The floor of the night sky as a linear value per channel, as NightSkyDimming.floorColor gives it. The array is
     * reused by the next frame.
     */
    public double[] nightFloor() {
        return nightFloor;
    }

    /**
     * The rain level the sky is drawn with in this frame, as WeatherLaw.skyRainLevel gives it.
     */
    public float rainLevel() {
        return rainLevel;
    }

    /**
     * The thunder level the sky is drawn with in this frame, as WeatherLaw.skyThunderLevel gives it.
     */
    public float thunderLevel() {
        return thunderLevel;
    }
}
