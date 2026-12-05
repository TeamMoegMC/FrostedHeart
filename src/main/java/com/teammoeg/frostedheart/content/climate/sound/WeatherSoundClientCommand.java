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

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.render.sky.LightPillarSources;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.Locale;

import static com.teammoeg.frostedheart.infrastructure.command.CommandHelper.literal;
import static com.teammoeg.frostedheart.infrastructure.command.CommandHelper.registerCommand;

/**
 * Client command /weatherSound for inspecting OpenAL capabilities and streaming telemetry,
 * toggling or tuning WeatherSound settings live, and playing spatial calibration tones.
 */
@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class WeatherSoundClientCommand {
    private static final double SPOT_ANCHOR_DISTANCE = 3.0;

    private WeatherSoundClientCommand() {
    }

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> set = literal("set");
        for (WeatherSoundSetting setting : WeatherSoundSetting.values()) {
            set.then(settingSubcommand(setting));
        }

        LiteralArgumentBuilder<CommandSourceStack> tone = literal("tone")
                .then(toneSubcommand(StormAudioProducer.CalibrationToneMode.NORTH))
                .then(toneSubcommand(StormAudioProducer.CalibrationToneMode.SOUTH))
                .then(toneSubcommand(StormAudioProducer.CalibrationToneMode.EAST))
                .then(toneSubcommand(StormAudioProducer.CalibrationToneMode.WEST))
                .then(toneSubcommand(StormAudioProducer.CalibrationToneMode.UP))
                .then(toneSubcommand(StormAudioProducer.CalibrationToneMode.DOWN))
                .then(toneSubcommand(StormAudioProducer.CalibrationToneMode.DIFFUSE))
                .then(literal("spot")
                        .executes(context -> startSpotTone(context, 1.0F))
                        .then(Commands.argument("radius",
                                DoubleArgumentType.doubleArg(AcousticFrame.MIN_SPOT_RADIUS,
                                        AcousticFrame.MAX_SPOT_RADIUS))
                                .executes(context -> startSpotTone(context,
                                        (float) DoubleArgumentType.getDouble(context, "radius")))))
                .then(toneSubcommand(StormAudioProducer.CalibrationToneMode.OFF));

        LiteralArgumentBuilder<CommandSourceStack> command = literal("weatherSound")
                .executes(WeatherSoundClientCommand::status)
                .then(literal("on").executes(context -> setEnabled(context, true)))
                .then(literal("off").executes(context -> setEnabled(context, false)))
                .then(literal("reset").executes(WeatherSoundClientCommand::reset))
                .then(set)
                .then(tone);

        registerCommand(event.getDispatcher(), command);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> settingSubcommand(WeatherSoundSetting setting) {
        if (setting.isSwitch()) {
            return literal(setting.key())
                    .then(Commands.argument("value", BoolArgumentType.bool())
                            .executes(context -> setSetting(context, setting,
                                    BoolArgumentType.getBool(context, "value") ? 1.0 : 0.0)));
        }
        return literal(setting.key())
                .then(Commands.argument("value", DoubleArgumentType.doubleArg(setting.minimum(), setting.maximum()))
                        .executes(context -> setSetting(context, setting,
                                DoubleArgumentType.getDouble(context, "value"))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> toneSubcommand(
            StormAudioProducer.CalibrationToneMode mode) {
        return literal(mode.commandName()).executes(context -> setTone(context, mode));
    }

    private static int setEnabled(CommandContext<CommandSourceStack> context, boolean enabled) {
        WeatherSoundSetting.ENABLED.set(enabled ? 1.0 : 0.0);
        WeatherSoundSetting.ENABLED.save();
        if (enabled) {
            StormOpenAlOutput.INSTANCE.clearQuarantine();
        }
        return status(context);
    }

    private static int setSetting(CommandContext<CommandSourceStack> context, WeatherSoundSetting setting,
            double value) {
        setting.set(value);
        setting.save();
        if (setting == WeatherSoundSetting.ENABLED && value != 0.0) {
            StormOpenAlOutput.INSTANCE.clearQuarantine();
        }
        return status(context);
    }

    private static int reset(CommandContext<CommandSourceStack> context) {
        WeatherSoundSetting.resetAll();
        StormOpenAlOutput.INSTANCE.setToneMode(StormAudioProducer.CalibrationToneMode.OFF);
        StormOpenAlOutput.INSTANCE.clearQuarantine();
        send(context, "WeatherSound settings reset to defaults");
        return status(context);
    }

    private static int setTone(CommandContext<CommandSourceStack> context,
            StormAudioProducer.CalibrationToneMode mode) {
        StormOpenAlOutput.INSTANCE.setToneMode(mode);
        if (mode == StormAudioProducer.CalibrationToneMode.OFF) {
            send(context, "WeatherSound calibration tone: off");
        } else if (!StormOpenAlOutput.INSTANCE.isFeatureEnabled()) {
            send(context, "WeatherSound calibration tone set to " + mode.commandName()
                    + " (currently muted: enable Weather.windSounds and /weatherSound on)");
        } else {
            send(context, "WeatherSound calibration tone: " + mode.commandName()
                    + " (" + (StormOpenAlOutput.INSTANCE.isUsingFoaMode() ? "FOA ACN/SN3D" : "Stereo fallback") + ")");
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int startSpotTone(CommandContext<CommandSourceStack> context, float radius) {
        Minecraft minecraft = Minecraft.getInstance();
        Camera camera = minecraft.gameRenderer.getMainCamera();
        double anchorX = 0.0;
        double anchorY = 0.0;
        double anchorZ = -SPOT_ANCHOR_DISTANCE;
        if (camera.isInitialized()) {
            Vec3 pos = camera.getPosition();
            Vector3f look = camera.getLookVector();
            anchorX = pos.x + look.x() * SPOT_ANCHOR_DISTANCE;
            anchorY = pos.y + look.y() * SPOT_ANCHOR_DISTANCE;
            anchorZ = pos.z + look.z() * SPOT_ANCHOR_DISTANCE;
        }
        StormOpenAlOutput.INSTANCE.setToneSpotAnchor(anchorX, anchorY, anchorZ, radius);
        StormOpenAlOutput.INSTANCE.setToneMode(StormAudioProducer.CalibrationToneMode.SPOT);
        send(context, String.format(Locale.ROOT,
                "WeatherSound spot tone anchored at (%.2f, %.2f, %.2f) radius=%.2f",
                anchorX, anchorY, anchorZ, radius));
        return Command.SINGLE_SUCCESS;
    }

    private static int status(CommandContext<CommandSourceStack> context) {
        StormOpenAlOutput output = StormOpenAlOutput.INSTANCE;
        Options options = Minecraft.getInstance().options;
        boolean windSounds = FHConfig.CLIENT.windSounds.get();
        boolean enabled = WeatherSoundSetting.ENABLED.isOn();
        boolean directionalAudio = options.directionalAudio().get();
        float masterVolume = options.getSoundSourceVolume(SoundSource.MASTER);
        float weatherVolume = options.getSoundSourceVolume(SoundSource.WEATHER);

        String modeLabel = output.isUsingFoaMode() ? "FOA (ACN/SN3D)" : "Stereo fallback";
        String stateLabel;
        if (output.isQuarantined()) {
            stateLabel = "QUARANTINED (" + output.lastError() + ")";
        } else if (!output.isEngineLoaded()) {
            stateLabel = "unloaded";
        } else if (output.isPaused()) {
            stateLabel = "paused";
        } else if (!enabled || !windSounds) {
            stateLabel = "disabled";
        } else {
            stateLabel = "ready";
        }

        send(context, String.format(Locale.ROOT,
                "WeatherSound: %s | mode=%s | enabled=%s windSounds=%s | tone=%s",
                stateLabel, modeLabel, enabled, windSounds, output.toneMode().commandName()));

        send(context, String.format(Locale.ROOT,
                "OpenAL: AL_EXT_BFORMAT=%s AL_SOFT_bformat_ex=%s AL_EXT_SOURCE_RADIUS=%s | DirectionalAudio=%s",
                output.hasExtBformat(), output.hasSoftBformatEx(), output.hasExtSourceRadius(), directionalAudio));

        send(context, String.format(Locale.ROOT,
                "Gain: Master=%.0f%% Weather=%.0f%% masterGain=%.2f spotGain=%.2f | queued=%d/%d spotQ=%d underruns=%d alErr=%d",
                masterVolume * 100.0F, weatherVolume * 100.0F,
                WeatherSoundSetting.MASTER_GAIN.cachedDouble(),
                WeatherSoundSetting.SPOT_GAIN.cachedDouble(),
                output.queuedMainBuffers(), AudioRingBuffer.TARGET_QUEUED_BUFFERS,
                output.queuedSpotBuffers(), output.underrunCount(), output.openAlErrorCount()));

        String synthAllocText = LightPillarSources.countsAllocations()
                ? output.lastSecondSynthAllocatedBytes() + " B"
                : "unsupported";
        send(context, String.format(Locale.ROOT,
                "Synth (1s): blocks=%d avg=%.3f ms max=%.3f ms alloc=%s",
                output.lastSecondSynthBlocks(),
                output.lastSecondSynthAvgMillis(),
                output.lastSecondSynthMaxMillis(),
                synthAllocText));

        String probeAllocText = LightPillarSources.countsAllocations()
                ? ClientWeatherSound.lastSecondProbeAllocatedBytes() + " B"
                : "unsupported";
        send(context, String.format(Locale.ROOT,
                "Probe (1s): ticks=%d avg=%.1f us max=%.1f us alloc=%s | streamActive=%s",
                ClientWeatherSound.lastSecondProbeTicks(),
                ClientWeatherSound.lastSecondProbeAvgMicros(),
                ClientWeatherSound.lastSecondProbeMaxMicros(),
                probeAllocText,
                ClientWeatherSound.isStreamActive()));

        if (ClientWeatherSound.hasPublishedFrame()) {
            AcousticFrame frame = ClientWeatherSound.lastFrame();
            AcousticProbe probe = ClientWeatherSound.probe();
            float sumLow = 0.0F;
            float sumMid = 0.0F;
            float sumHigh = 0.0F;
            for (int i = 0; i < AcousticFrame.OCT_FACE_COUNT; i++) {
                sumLow += frame.octLow[i];
                sumMid += frame.octMid[i];
                sumHigh += frame.octHigh[i];
            }

            send(context, String.format(Locale.ROOT,
                    "Weather: windNorm=%.2f dir=(%.2f,%.2f) snow=%.2f storm=%.2f blow=%.2f cold=%s underwater=%s",
                    frame.windNorm, frame.windDirX, frame.windDirZ,
                    frame.snowfallIntensity, frame.stormIntensity, frame.blowingAmount,
                    frame.coldEnoughToSnow, frame.underwater));

            send(context, String.format(Locale.ROOT,
                    "Probe: open=%.2f (%d/%d) lee=%.2f edge=%.2f foliage=%.2f skyDepth=%.1f | room L=%.1f enc=%.2f alpha=%.2f",
                    probe.lastDirectOpenShare(), probe.lastOpenRayCount(), AcousticProbe.RAY_COUNT,
                    frame.leeFactor, frame.edgeFactor, frame.foliageGain, probe.lastSkyDepth(),
                    frame.meanFreePath, frame.enclosure, frame.meanAbsorption));

            send(context, String.format(Locale.ROOT,
                    "Oct sum: L=%.2f M=%.2f H=%.2f | M[E=%.2f W=%.2f U=%.2f D=%.2f S=%.2f N=%.2f]",
                    sumLow, sumMid, sumHigh,
                    frame.octMid[AcousticFrame.FACE_EAST], frame.octMid[AcousticFrame.FACE_WEST],
                    frame.octMid[AcousticFrame.FACE_UP], frame.octMid[AcousticFrame.FACE_DOWN],
                    frame.octMid[AcousticFrame.FACE_SOUTH], frame.octMid[AcousticFrame.FACE_NORTH]));

            send(context, String.format(Locale.ROOT,
                    "Portal: dir=(%.2f,%.2f,%.2f) gain=%.2f fc=%.0fHz narrow=%.2f winHiss=%.2f | BFS: ran=%s found=%s vis=%d len=%.1f delta=%.2f",
                    frame.portalDirX, frame.portalDirY, frame.portalDirZ,
                    frame.portalGain, frame.portalCutoffHz, frame.apertureNarrowness, frame.windowHissGain,
                    probe.lastBfsRan(), probe.lastBfsFound(), probe.lastBfsVisitedCount(),
                    probe.lastBfsPathLength(), probe.lastBfsDelta()));

            send(context, String.format(Locale.ROOT,
                    "Spot: w=%.2f mid=%.2f high=%.2f hiss=%.2f r=%.2f pos=(%.1f,%.1f,%.1f) active=%s",
                    frame.spotWeight, frame.spotMid, frame.spotHigh, frame.spotHiss, frame.spotRadius,
                    frame.spotX, frame.spotY, frame.spotZ, output.isSpotCurrentlyActive()));
        }

        if (output.toneMode() == StormAudioProducer.CalibrationToneMode.SPOT) {
            send(context, String.format(Locale.ROOT,
                    "Spot anchor: (%.2f, %.2f, %.2f) radius=%.2f active=%s",
                    output.toneSpotX(), output.toneSpotY(), output.toneSpotZ(),
                    output.toneSpotRadius(), output.isSpotCurrentlyActive()));
        }

        return Command.SINGLE_SUCCESS;
    }

    private static void send(CommandContext<CommandSourceStack> context, String message) {
        context.getSource().sendSuccess(() -> Component.literal(message), false);
    }
}
