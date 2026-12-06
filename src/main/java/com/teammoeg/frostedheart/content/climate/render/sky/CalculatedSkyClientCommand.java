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

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.render.cloud.CloudQuality;
import com.teammoeg.frostedheart.content.climate.render.cloud.CloudRenderer;
import com.teammoeg.frostedheart.content.climate.render.cloud.CloudWeatherLaw;
import com.teammoeg.frostedheart.content.climate.render.fog.ClientLampLight;
import com.teammoeg.frostedheart.content.climate.render.fog.ClimateWeather;
import com.teammoeg.frostedheart.content.climate.render.fog.ClientSnowField;
import com.teammoeg.frostedheart.content.climate.render.fog.FogQuality;
import com.teammoeg.frostedheart.content.climate.render.fog.LampFogPass;
import com.teammoeg.frostedheart.content.climate.render.fog.LampLightDebugView;
import com.teammoeg.frostedheart.content.climate.render.fog.LampLightField;
import com.teammoeg.frostedheart.content.climate.render.fog.LampLightTextures;
import com.teammoeg.frostedheart.content.climate.render.fog.SnowDebugView;
import com.teammoeg.frostedheart.content.climate.render.fog.SnowFieldTextures;
import com.teammoeg.frostedheart.content.climate.render.fog.SnowQuality;
import com.teammoeg.frostedheart.content.climate.render.fog.SnowfallRenderer;
import com.teammoeg.frostedheart.content.climate.render.fog.WeatherFogRenderer;
import com.teammoeg.frostedheart.content.climate.render.fog.WeatherLaw;
import com.teammoeg.frostedheart.content.climate.render.fog.WeatherTimingSummary;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.StringJoiner;

import static com.teammoeg.frostedheart.infrastructure.command.CommandHelper.literal;
import static com.teammoeg.frostedheart.infrastructure.command.CommandHelper.registerCommand;

/**
 * Client command that turns the calculated sky on and off, changes its settings in the client config, and records and
 * takes screenshot sets through CalculatedSkyScreenshots.
 */
@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CalculatedSkyClientCommand {
    /**
     * Whether /calculatedSky is registered. Without it the sky follows the client config alone, and the screenshot
     * harness never runs.
     */
    public static final boolean ENABLED = true;

    private CalculatedSkyClientCommand() {
    }

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        if (!ENABLED) {
            return;
        }
        LiteralArgumentBuilder<CommandSourceStack> set = literal("set");
        for (SkySetting setting : SkySetting.values()) {
            set.then(setting(setting));
        }
        var command = literal("calculatedSky")
                .executes(CalculatedSkyClientCommand::status)
                .then(literal("on").executes(context -> setEnabled(context, true)))
                .then(literal("off").executes(context -> setEnabled(context, false)))
                .then(literal("reset").executes(CalculatedSkyClientCommand::reset))
                .then(literal("timings").executes(CalculatedSkyClientCommand::timings)
                        .then(literal("reset").executes(CalculatedSkyClientCommand::resetTimings)))
                .then(literal("pillars").executes(CalculatedSkyClientCommand::pillars)
                        .then(literal("fill").executes(CalculatedSkyClientCommand::toggleFillView))
                        .then(literal("debug").then(Commands.argument("mode",
                                IntegerArgumentType.integer(0, LightPillarRenderer.LAST_DEBUG_MODE))
                                .executes(CalculatedSkyClientCommand::setDebugMode))))
                .then(literal("dust").executes(CalculatedSkyClientCommand::dust))
                .then(literal("clouds").executes(CalculatedSkyClientCommand::clouds)
                        .then(literal("pin")
                                .then(literal("off").executes(CalculatedSkyClientCommand::clearCloudPins))
                                .then(literal("coverage")
                                        .then(literal("off").executes(
                                                context -> pinCloudCoverage(context, Double.NaN)))
                                        .then(Commands.argument("value", DoubleArgumentType.doubleArg(0.0, 1.0))
                                                .executes(context -> pinCloudCoverage(context,
                                                        DoubleArgumentType.getDouble(context, "value")))))
                                .then(literal("type")
                                        .then(literal("off").executes(
                                                context -> pinCloudType(context, Double.NaN)))
                                        .then(Commands.argument("value", DoubleArgumentType.doubleArg(0.0, 1.0))
                                                .executes(context -> pinCloudType(context,
                                                        DoubleArgumentType.getDouble(context, "value")))))
                                .then(literal("density")
                                        .then(literal("off").executes(
                                                context -> pinCloudDensity(context, Double.NaN)))
                                        .then(Commands.argument("value", DoubleArgumentType.doubleArg(
                                                CloudWeatherLaw.MINIMUM_DENSITY_SCALE,
                                                CloudWeatherLaw.MAXIMUM_DENSITY_SCALE))
                                                .executes(context -> pinCloudDensity(context,
                                                        DoubleArgumentType.getDouble(context, "value")))))
                                .then(literal("overcast")
                                        .then(literal("off").executes(
                                                context -> pinCloudOvercast(context, Double.NaN)))
                                        .then(Commands.argument("value", DoubleArgumentType.doubleArg(0.0, 1.0))
                                                .executes(context -> pinCloudOvercast(context,
                                                        DoubleArgumentType.getDouble(context, "value"))))))
                        .then(literal("freeze").executes(CalculatedSkyClientCommand::toggleCloudFreeze)
                                .then(literal("on").executes(context -> setCloudFreeze(context, true)))
                                .then(literal("off").executes(context -> setCloudFreeze(context, false))))
                        .then(literal("quality")
                                .then(literal("low").executes(
                                        context -> setCloudQuality(context, CloudQuality.Preset.LOW)))
                                .then(literal("medium").executes(
                                        context -> setCloudQuality(context, CloudQuality.Preset.MEDIUM)))
                                .then(literal("high").executes(
                                        context -> setCloudQuality(context, CloudQuality.Preset.HIGH)))
                                .then(literal("ultra").executes(
                                        context -> setCloudQuality(context, CloudQuality.Preset.ULTRA))))
                        .then(literal("flush").executes(CalculatedSkyClientCommand::flushClouds)))
                .then(literal("snow").executes(CalculatedSkyClientCommand::snow)
                        .then(literal("quality")
                                .then(literal("low").executes(
                                        context -> setSnowQuality(context, SnowQuality.Preset.LOW)))
                                .then(literal("medium").executes(
                                        context -> setSnowQuality(context, SnowQuality.Preset.MEDIUM)))
                                .then(literal("high").executes(
                                        context -> setSnowQuality(context, SnowQuality.Preset.HIGH)))
                                .then(literal("ultra").executes(
                                        context -> setSnowQuality(context, SnowQuality.Preset.ULTRA))))
                        .then(literal("compute").executes(CalculatedSkyClientCommand::snowCompute)
                                .then(literal("auto").executes(
                                        context -> setSnowCompute(context, SnowfallRenderer.FarComputeMode.AUTO)))
                                .then(literal("on").executes(
                                        context -> setSnowCompute(context, SnowfallRenderer.FarComputeMode.ON)))
                                .then(literal("off").executes(
                                        context -> setSnowCompute(context, SnowfallRenderer.FarComputeMode.OFF))))
                        .then(literal("debug")
                                .then(snowDebugMode(SnowDebugView.Mode.OFF))
                                .then(snowDebugMode(SnowDebugView.Mode.FLAKES))
                                .then(snowDebugMode(SnowDebugView.Mode.LEE))
                                .then(snowDebugMode(SnowDebugView.Mode.CAVITY))
                                .then(snowDebugMode(SnowDebugView.Mode.ENTRY))
                                .then(snowDebugMode(SnowDebugView.Mode.SLOPE))))
                .then(literal("lamps").executes(CalculatedSkyClientCommand::lamps)
                        .then(literal("verify").executes(CalculatedSkyClientCommand::verifyLampTextures))
                        .then(literal("selftest").executes(CalculatedSkyClientCommand::selfTestLampMarch))
                        .then(literal("froxels").executes(CalculatedSkyClientCommand::lampFroxels)
                                .then(literal("auto").executes(
                                        context -> setLampFroxels(context, LampFogPass.FroxelMode.AUTO)))
                                .then(literal("compute").executes(
                                        context -> setLampFroxels(context, LampFogPass.FroxelMode.COMPUTE)))
                                .then(literal("fallback").executes(
                                        context -> setLampFroxels(context, LampFogPass.FroxelMode.FALLBACK)))
                                .then(literal("off").executes(
                                        context -> setLampFroxels(context, LampFogPass.FroxelMode.OFF))))
                        .then(literal("debug").then(literal("off").executes(context -> showLampCascade(context,
                                        LampLightDebugView.OFF)))
                                .then(Commands.argument("cascade",
                                        IntegerArgumentType.integer(0, LampLightField.CASCADE_COUNT - 1))
                                        .executes(context -> showLampCascade(context,
                                                IntegerArgumentType.getInteger(context, "cascade"))))))
                .then(literal("fog").executes(CalculatedSkyClientCommand::fog)
                        .then(literal("verify").executes(CalculatedSkyClientCommand::verifyFogTextures))
                        .then(literal("selftest").executes(CalculatedSkyClientCommand::fogSelfTest))
                        .then(literal("passes").executes(CalculatedSkyClientCommand::fogPasses)
                                .then(literal("reset").executes(CalculatedSkyClientCommand::resetFogPasses)))
                        .then(literal("quality")
                                .then(literal("low").executes(
                                        context -> setFogQuality(context, FogQuality.Preset.LOW)))
                                .then(literal("medium").executes(
                                        context -> setFogQuality(context, FogQuality.Preset.MEDIUM)))
                                .then(literal("high").executes(
                                        context -> setFogQuality(context, FogQuality.Preset.HIGH)))
                                .then(literal("ultra").executes(
                                        context -> setFogQuality(context, FogQuality.Preset.ULTRA))))
                        .then(literal("debug").then(fogDebugMode("off")).then(fogDebugMode("field"))
                                .then(fogDebugMode("froxel")).then(fogDebugMode("noregion"))
                                .then(fogDebugMode("nofar")).then(fogDebugMode("analytic"))
                                .then(fogDebugMode("transmittance"))
                                .then(fogDebugMode("structure"))))
                .then(literal("law").executes(CalculatedSkyClientCommand::law)
                        .then(literal("temperature")
                                .then(literal("off").executes(context -> pinLawTemperature(context, Double.NaN)))
                                .then(Commands.argument("celsius", DoubleArgumentType.doubleArg(
                                        WeatherLaw.LOWEST_PINNED_CELSIUS, WeatherLaw.HIGHEST_PINNED_CELSIUS))
                                        .executes(context -> pinLawTemperature(context,
                                                DoubleArgumentType.getDouble(context, "celsius")))))
                        .then(literal("wind")
                                .then(literal("off").executes(context -> pinLawWind(context, Double.NaN)))
                                .then(Commands.argument("level", DoubleArgumentType.doubleArg(0.0,
                                        WeatherLaw.HIGHEST_PINNED_WIND_LEVEL))
                                        .executes(context -> pinLawWind(context,
                                                DoubleArgumentType.getDouble(context, "level")))))
                        .then(literal("hoursSinceSnow")
                                .then(literal("off").executes(context -> pinLawHoursSinceSnow(context, Double.NaN)))
                                .then(Commands.argument("hours", DoubleArgumentType.doubleArg(0.0,
                                        WeatherLaw.HIGHEST_PINNED_HOURS_SINCE_SNOW))
                                        .executes(context -> pinLawHoursSinceSnow(context,
                                                DoubleArgumentType.getDouble(context, "hours")))))
                        .then(literal("humidity")
                                .then(literal("off").executes(context -> pinLawHumidity(context, Double.NaN)))
                                .then(Commands.argument("value", DoubleArgumentType.doubleArg(0.0,
                                        WeatherLaw.HIGHEST_PINNED_HUMIDITY))
                                        .executes(context -> pinLawHumidity(context,
                                                DoubleArgumentType.getDouble(context, "value")))))
                        .then(literal("weather").then(lawWeather("off", null))
                                .then(lawWeather("clear", WeatherLaw.PinnedWeather.CLEAR))
                                .then(lawWeather("snow", WeatherLaw.PinnedWeather.SNOW))
                                .then(lawWeather("blizzard", WeatherLaw.PinnedWeather.BLIZZARD))))
                .then(set);
        CalculatedSkyScreenshots.addCommands(command);
        registerCommand(event.getDispatcher(), command);
    }

    /**
     * The subcommand of set for one setting, which takes true or false for a switch and a number in range otherwise.
     */
    private static LiteralArgumentBuilder<CommandSourceStack> setting(SkySetting setting) {
        if (setting.isSwitch()) {
            return literal(setting.key()).then(Commands.argument("value", BoolArgumentType.bool())
                    .executes(context -> set(context, setting,
                            BoolArgumentType.getBool(context, "value") ? 1.0 : 0.0)));
        }
        return literal(setting.key())
                .then(Commands.argument("value", DoubleArgumentType.doubleArg(setting.minimum(), setting.maximum()))
                        .executes(context -> set(context, setting, DoubleArgumentType.getDouble(context, "value"))));
    }

    private static int set(CommandContext<CommandSourceStack> context, SkySetting setting, double value) {
        setting.set(value);
        setting.save();
        return status(context);
    }

    private static int setEnabled(CommandContext<CommandSourceStack> context, boolean enabled) {
        FHConfig.CLIENT.calculatedSky.set(enabled);
        FHConfig.CLIENT.calculatedSky.save();
        if (enabled) {
            CalculatedSkyRenderer.clearFailure();
            LightPillarSources.clearFailure();
            LightPillarRenderer.clearFailure();
            DustGlitterRenderer.clearFailure();
            WeatherFogRenderer.clearFailure();
            SnowfallRenderer.clearFailure();
            CloudRenderer.clearFailure();
        }
        return status(context);
    }

    private static int reset(CommandContext<CommandSourceStack> context) {
        SkySettings.DEFAULT.applyToConfig();
        // Saving one value writes the whole client config file:
        SkySetting.EXPOSURE.save();
        return status(context);
    }

    private static int timings(CommandContext<CommandSourceStack> context) {
        var level = Minecraft.getInstance().level;
        String[] lines = WeatherTimingSummary.format(
                WeatherFogRenderer.describeQualityPreset(),
                SnowfallRenderer.describeQualityPreset(),
                CloudRenderer.describeQualityPreset(),
                WeatherFogRenderer.timingStateTag(level),
                WeatherFogRenderer.timingTotalGpuMillis(),
                WeatherFogRenderer.timingTotalCpuMillis(),
                WeatherFogRenderer.timingInjectGpuMillis(),
                WeatherFogRenderer.timingIntegrateGpuMillis(),
                WeatherFogRenderer.timingLampGpuMillis(),
                SnowfallRenderer.timingStateTag(level),
                SnowfallRenderer.timingUpdateGpuMillis(),
                SnowfallRenderer.timingBehindGpuMillis(),
                SnowfallRenderer.timingDrawGpuMillis(),
                SnowfallRenderer.timingTotalCpuMillis(),
                CloudRenderer.timingStateTag(level),
                CloudRenderer.timingGpuMillis(level),
                CloudRenderer.timingCpuMillis(level),
                CalculatedSkyRenderer.timingStateTag(level),
                CalculatedSkyRenderer.timingGpuMillis(level));
        for (String line : lines) {
            send(context, line);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int resetTimings(CommandContext<CommandSourceStack> context) {
        WeatherFogRenderer.resetPassTimes();
        SnowfallRenderer.resetTimers();
        CloudRenderer.resetTimer();
        CalculatedSkyRenderer.resetDrawTimer();
        send(context, "Weather and sky timers reset");
        return Command.SINGLE_SUCCESS;
    }

    private static int status(CommandContext<CommandSourceStack> context) {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return 0;
        }
        SkySettings settings = SkySettings.fromConfig();
        double megatons = settings.nanobotOpticalDepth() * SkyParticleOptics.forDistribution(
                settings.nanobotMedianNanometers(), settings.nanobotSpread()).megatonsForUnitOpticalDepth();
        send(context, String.format(Locale.ROOT, "Calculated sky: %s", CalculatedSkyRenderer.describeState(level)));
        StringJoiner values = new StringJoiner(", ");
        for (SkySetting setting : SkySetting.values()) {
            double value = settings.get(setting);
            values.add(setting.key() + " " + (setting.isSwitch() ? Boolean.toString(value != 0.0)
                    : Double.toString(value)));
        }
        send(context, values.toString());
        send(context, String.format(Locale.ROOT, "Nanobots about %.0f Mt, texels drawn at %.3f degrees", megatons,
                settings.actualTexelDegrees()));
        send(context, IceWeatherDepth.describe(Minecraft.getInstance().getFrameTime()));
        send(context, DiamondDustExtinction.describe(Minecraft.getInstance().getFrameTime()));
        send(context, LightPillarSources.describe(level));
        send(context, String.format(Locale.ROOT,
                "Last build: tables %.1f ms, halo profile %.1f ms, halo map %.1f ms, sky view %.1f ms",
                CalculatedSkyRenderer.lastTablesMilliseconds(), CalculatedSkyRenderer.lastHaloProfileMilliseconds(),
                CalculatedSkyRenderer.lastHaloMapMilliseconds(), CalculatedSkyRenderer.lastViewMilliseconds()));
        send(context, "Sky draw: " + CalculatedSkyRenderer.describeDrawTime());
        send(context, "Cloud draw: " + CloudRenderer.describeDrawTime());
        send(context, "Fog draw: " + WeatherFogRenderer.describeDrawTime());
        return Command.SINGLE_SUCCESS;
    }

    private static int pillars(CommandContext<CommandSourceStack> context) {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return 0;
        }
        send(context, LightPillarSources.describe(level));
        send(context, LightPillarWorldChanges.describe());
        send(context, LightPillarWorldChanges.describeBlocks());
        send(context, LightPillarRenderer.describe());
        for (String line : LightPillarSources.describePillars(
                Minecraft.getInstance().gameRenderer.getMainCamera().getPosition())) {
            send(context, line);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int dust(CommandContext<CommandSourceStack> context) {
        send(context, DiamondDustExtinction.describe(Minecraft.getInstance().getFrameTime()));
        send(context, DustGlitterRenderer.describe());
        send(context, DustColumns.describe());
        send(context, ClientLampLight.describe());
        return Command.SINGLE_SUCCESS;
    }

    private static int clouds(CommandContext<CommandSourceStack> context) {
        send(context, CloudRenderer.describe(Minecraft.getInstance().level));
        return Command.SINGLE_SUCCESS;
    }

    private static int pinCloudCoverage(CommandContext<CommandSourceStack> context, double coverage) {
        CloudRenderer.pinCoverage(coverage);
        send(context, Double.isNaN(coverage) ? "Cloud coverage pin cleared"
                : String.format(Locale.ROOT, "Cloud coverage pinned at %.2f", coverage));
        return Command.SINGLE_SUCCESS;
    }

    private static int pinCloudType(CommandContext<CommandSourceStack> context, double cloudType) {
        CloudRenderer.pinCloudType(cloudType);
        send(context, Double.isNaN(cloudType) ? "Cloud type pin cleared"
                : String.format(Locale.ROOT, "Cloud type pinned at %.2f", cloudType));
        return Command.SINGLE_SUCCESS;
    }

    private static int pinCloudDensity(CommandContext<CommandSourceStack> context, double density) {
        CloudRenderer.pinDensityScale(density);
        send(context, Double.isNaN(density) ? "Cloud density pin cleared"
                : String.format(Locale.ROOT, "Cloud density pinned at %.2f", density));
        return Command.SINGLE_SUCCESS;
    }

    private static int pinCloudOvercast(CommandContext<CommandSourceStack> context, double overcast) {
        CloudRenderer.pinOvercast(overcast);
        send(context, Double.isNaN(overcast) ? "Cloud overcast pin cleared"
                : String.format(Locale.ROOT, "Cloud overcast pinned at %.2f", overcast));
        return Command.SINGLE_SUCCESS;
    }

    private static int clearCloudPins(CommandContext<CommandSourceStack> context) {
        CloudRenderer.clearPins();
        send(context, "All cloud pins cleared");
        return Command.SINGLE_SUCCESS;
    }

    private static int toggleCloudFreeze(CommandContext<CommandSourceStack> context) {
        boolean frozen = CloudRenderer.toggleFreeze();
        send(context, frozen ? "Cloud drift frozen" : "Cloud drift resumed");
        return Command.SINGLE_SUCCESS;
    }

    private static int setCloudFreeze(CommandContext<CommandSourceStack> context, boolean frozen) {
        CloudRenderer.setFrozen(frozen);
        send(context, frozen ? "Cloud drift frozen" : "Cloud drift resumed");
        return Command.SINGLE_SUCCESS;
    }

    private static int setCloudQuality(CommandContext<CommandSourceStack> context, CloudQuality.Preset preset) {
        CloudRenderer.applyQualityPreset(preset);
        send(context, String.format(Locale.ROOT,
                "Cloud quality set to %s (cube %dx%d, slices %d, view steps %d, light steps %d)",
                preset.key(), preset.faceSize(), preset.faceSize(), preset.sliceCount(),
                preset.viewSteps(), preset.lightSteps()));
        return Command.SINGLE_SUCCESS;
    }

    private static int flushClouds(CommandContext<CommandSourceStack> context) {
        CloudRenderer.requestFlush();
        send(context, "Cloud cubemap flush scheduled for the next sky frame");
        return Command.SINGLE_SUCCESS;
    }

    private static int snow(CommandContext<CommandSourceStack> context) {
        send(context, SnowfallRenderer.describe());
        return Command.SINGLE_SUCCESS;
    }

    private static int setSnowQuality(CommandContext<CommandSourceStack> context, SnowQuality.Preset preset) {
        SnowfallRenderer.applyQualityPreset(preset);
        send(context, String.format(Locale.ROOT,
                "Snow quality set to %s (maxFlakes %d, nearRadius %.0f, farShells %d, farBudgetScale %.2f)",
                preset.key(), preset.maxFlakes(), preset.nearRadius(), preset.farShells(), preset.farBudgetScale()));
        return Command.SINGLE_SUCCESS;
    }

    private static int snowCompute(CommandContext<CommandSourceStack> context) {
        send(context, SnowfallRenderer.describeFarComputeMode());
        return Command.SINGLE_SUCCESS;
    }

    private static int setSnowCompute(CommandContext<CommandSourceStack> context,
            SnowfallRenderer.FarComputeMode mode) {
        send(context, SnowfallRenderer.setFarComputeMode(mode));
        return Command.SINGLE_SUCCESS;
    }

    private static int lamps(CommandContext<CommandSourceStack> context) {
        send(context, ClientLampLight.describe());
        send(context, LampLightTextures.describe());
        send(context, LampFogPass.describeFroxelMode());
        send(context, LampFogPass.describeFroxelTiming());
        return Command.SINGLE_SUCCESS;
    }

    private static int lampFroxels(CommandContext<CommandSourceStack> context) {
        send(context, LampFogPass.describeFroxelMode());
        send(context, LampFogPass.describeFroxelTiming());
        return Command.SINGLE_SUCCESS;
    }

    private static int setLampFroxels(CommandContext<CommandSourceStack> context, LampFogPass.FroxelMode mode) {
        send(context, LampFogPass.setFroxelMode(mode));
        return Command.SINGLE_SUCCESS;
    }

    private static int verifyLampTextures(CommandContext<CommandSourceStack> context) {
        for (String line : ClientLampLight.verifyTextures()) {
            send(context, line);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int selfTestLampMarch(CommandContext<CommandSourceStack> context) {
        for (String line : LampFogPass.selfTest()) {
            send(context, line);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int showLampCascade(CommandContext<CommandSourceStack> context, int cascade) {
        send(context, LampLightDebugView.show(cascade));
        return Command.SINGLE_SUCCESS;
    }

    private static int fog(CommandContext<CommandSourceStack> context) {
        send(context, WeatherFogRenderer.describe());
        send(context, WeatherFogRenderer.describeBound());
        send(context, ClientSnowField.describe());
        send(context, SnowFieldTextures.describe());
        return Command.SINGLE_SUCCESS;
    }

    private static int verifyFogTextures(CommandContext<CommandSourceStack> context) {
        for (String line : ClientSnowField.verifyTextures()) {
            send(context, line);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> snowDebugMode(SnowDebugView.Mode mode) {
        return literal(mode.key()).executes(context -> setSnowDebugMode(context, mode));
    }

    private static int setSnowDebugMode(CommandContext<CommandSourceStack> context, SnowDebugView.Mode mode) {
        send(context, SnowDebugView.setMode(mode));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * The debug subcommand of fog for one mode, which shows a debug view or leaves one part of the walk out.
     */
    private static LiteralArgumentBuilder<CommandSourceStack> fogDebugMode(String mode) {
        return literal(mode).executes(context -> setFogDebugMode(context, mode));
    }

    private static int setFogDebugMode(CommandContext<CommandSourceStack> context, String mode) {
        send(context, WeatherFogRenderer.setDebugMode(mode));
        return Command.SINGLE_SUCCESS;
    }

    private static int fogSelfTest(CommandContext<CommandSourceStack> context) {
        for (String line : WeatherFogRenderer.selfTest()) {
            send(context, line);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int fogPasses(CommandContext<CommandSourceStack> context) {
        send(context, WeatherFogRenderer.describePasses());
        return Command.SINGLE_SUCCESS;
    }

    private static int resetFogPasses(CommandContext<CommandSourceStack> context) {
        WeatherFogRenderer.resetPassTimes();
        send(context, "Fog pass times reset: the following lines measure only the passes of the frames drawn from "
                + "now on");
        return Command.SINGLE_SUCCESS;
    }

    private static int setFogQuality(CommandContext<CommandSourceStack> context, FogQuality.Preset preset) {
        WeatherFogRenderer.applyQualityPreset(preset);
        send(context, String.format(Locale.ROOT,
                "Fog quality set to %s (froxel div %d, range %.0f, field R %.0f, struct range %.0f, erosion %.1f, "
                        + "lamp div %d, step %d)",
                preset.key(), preset.froxelDivisor(), preset.froxelRange(), preset.fieldRadius(),
                preset.structureRange(), preset.structureErosion(), preset.lampDivisor(), preset.lampStepCells()));
        return Command.SINGLE_SUCCESS;
    }

    private static int law(CommandContext<CommandSourceStack> context) {
        for (String line : ClimateWeather.describe()) {
            send(context, line);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int pinLawTemperature(CommandContext<CommandSourceStack> context, double celsius) {
        ClimateWeather.pinTemperature(celsius);
        send(context, Double.isNaN(celsius) ? "Weather law temperature follows the surface"
                : String.format(Locale.ROOT, "Weather law temperature pinned at %.1f C", celsius));
        return Command.SINGLE_SUCCESS;
    }

    private static int pinLawWind(CommandContext<CommandSourceStack> context, double level) {
        ClimateWeather.pinWindLevel(level);
        send(context, Double.isNaN(level) ? "Weather law wind follows the climate"
                : String.format(Locale.ROOT, "Weather law wind pinned at level %.1f", level));
        return Command.SINGLE_SUCCESS;
    }

    private static int pinLawHoursSinceSnow(CommandContext<CommandSourceStack> context, double hours) {
        ClimateWeather.pinHoursSinceSnow(hours);
        send(context, Double.isNaN(hours) ? "Weather law hours since snow follows the climate"
                : String.format(Locale.ROOT, "Weather law hours since snow pinned at %.1f h", hours));
        return Command.SINGLE_SUCCESS;
    }

    private static int pinLawHumidity(CommandContext<CommandSourceStack> context, double humidity) {
        ClimateWeather.pinHumidity(humidity);
        send(context, Double.isNaN(humidity) ? "Weather law humidity follows the climate"
                : String.format(Locale.ROOT, "Weather law humidity pinned at %.1f", humidity));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * The weather subcommand of law for one weather, where null lets the pin go.
     */
    private static LiteralArgumentBuilder<CommandSourceStack> lawWeather(String key,
            @Nullable WeatherLaw.PinnedWeather weather) {
        return literal(key).executes(context -> {
            ClimateWeather.pinWeather(weather);
            send(context, weather == null ? "Weather law weather follows the client's rain and thunder levels"
                    : "Weather law weather pinned at " + key + " for the sky and the fog");
            return Command.SINGLE_SUCCESS;
        });
    }

    private static int toggleFillView(CommandContext<CommandSourceStack> context) {
        send(context, LightPillarRenderer.toggleFillView()
                ? "Light pillar fill view on: green pixels show light, red ones are computed for nothing, and "
                        + "overlapping ribbons add up"
                : "Light pillar fill view off");
        return Command.SINGLE_SUCCESS;
    }

    private static int setDebugMode(CommandContext<CommandSourceStack> context) {
        int mode = IntegerArgumentType.getInteger(context, "mode");
        String leftOut = LightPillarRenderer.setDebugMode(mode);
        send(context, mode > 0 ? "Light pillar debug mode " + mode + " leaves out " + leftOut
                : "Light pillar debug mode off");
        return Command.SINGLE_SUCCESS;
    }

    private static void send(CommandContext<CommandSourceStack> context, String message) {
        context.getSource().sendSuccess(() -> Component.literal(message), false);
    }
}
