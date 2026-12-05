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

import com.teammoeg.frostedheart.FHMain;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

/**
 * Typed client settings for procedural spatial winter storm audio in the WeatherSound config group.
 * Mirrors SkySetting while maintaining volatile cached primitives so the synthesis thread and pure-Java
 * GameTests can read values with zero allocations and without requiring a loaded client config file.
 */
public enum WeatherSoundSetting {
    ENABLED("enabled",
            "Enables procedural spatial winter storm audio in the Overworld when Weather.windSounds is also enabled.",
            true),
    MASTER_GAIN("masterGain",
            "Master gain multiplier for procedural weather sound, applied alongside Minecraft's Weather volume slider.",
            1.0, 0.0, 2.0),
    BED_GAIN("bedGain",
            "Gain multiplier for the 6-lobe octahedral broadband wind turbulence bed.",
            1.0, 0.0, 2.0),
    AERO_GAIN("aeroGain",
            "Gain multiplier for geometry-gated Aeolian edge howls and cavity draft moan.",
            1.0, 0.0, 2.0),
    SNOW_HISS_GAIN("snowHissGain",
            "Gain multiplier for blowing and saltating snow grain hiss.",
            1.0, 0.0, 2.0),
    FOLIAGE_GAIN("foliageGain",
            "Gain multiplier for procedural conifer and leaf canopy wind rustle.",
            1.0, 0.0, 2.0),
    REVERB_WET("reverbWet",
            "Wet level multiplier for the 4-line Hadamard FDN interior and cave coloration.",
            1.0, 0.0, 2.0),
    BUFFET_GAIN("buffetGain",
            "Gain multiplier for headwind ear buffeting when facing into exposed wind.",
            1.0, 0.0, 2.0),
    SPOT_GAIN("spotGain",
            "Gain multiplier for the narrow-aperture mono spot emitter.",
            1.0, 0.0, 2.0),
    FORCE_STEREO_FALLBACK("forceStereoFallback",
            "Forces the stereo fallback decoder even when OpenAL B-Format extensions are available.",
            false);

    private final String key;
    private final String comment;
    private final boolean isSwitch;
    private final double defaultValue;
    private final double minimum;
    private final double maximum;
    private ForgeConfigSpec.DoubleValue numberValue;
    private ForgeConfigSpec.BooleanValue switchValue;
    private volatile double cachedValue;

    WeatherSoundSetting(String key, String comment, double defaultValue, double minimum, double maximum) {
        this.key = key;
        this.comment = comment;
        this.isSwitch = false;
        this.defaultValue = defaultValue;
        this.minimum = minimum;
        this.maximum = maximum;
        this.cachedValue = defaultValue;
    }

    WeatherSoundSetting(String key, String comment, boolean defaultOn) {
        this.key = key;
        this.comment = comment;
        this.isSwitch = true;
        this.defaultValue = defaultOn ? 1.0 : 0.0;
        this.minimum = 0.0;
        this.maximum = 1.0;
        this.cachedValue = this.defaultValue;
    }

    /**
     * Defines all WeatherSound settings in the client config spec in declaration order.
     */
    public static void define(ForgeConfigSpec.Builder builder) {
        for (WeatherSoundSetting setting : values()) {
            builder.comment(setting.comment);
            if (setting.isSwitch) {
                setting.switchValue = builder.define(setting.key, setting.defaultValue != 0.0);
            } else {
                setting.numberValue = builder.defineInRange(setting.key, setting.defaultValue, setting.minimum,
                        setting.maximum);
            }
        }
    }

    /**
     * Refreshes all cached primitive values from the loaded Forge config spec.
     */
    public static void refreshAllFromConfig() {
        for (WeatherSoundSetting setting : values()) {
            setting.refreshFromConfig();
        }
    }

    /**
     * Resets every setting to its default value and saves the client config if loaded.
     */
    public static void resetAll() {
        for (WeatherSoundSetting setting : values()) {
            setting.set(setting.defaultValue);
        }
        ENABLED.save();
    }

    /**
     * Refreshes this setting's cached primitive value from Forge config when loaded.
     */
    public void refreshFromConfig() {
        try {
            if (isSwitch) {
                if (switchValue != null) {
                    cachedValue = switchValue.get() ? 1.0 : 0.0;
                }
            } else if (numberValue != null) {
                cachedValue = clamp(numberValue.get());
            }
        } catch (IllegalStateException ignored) {
            // Client config is not loaded on dedicated server or during early startup.
        }
    }

    /**
     * Returns the current value, reading from Forge config when loaded and falling back to the cached value.
     */
    public double get() {
        refreshFromConfig();
        return cachedValue;
    }

    /**
     * Zero-allocation cached read safe to call from the synthesis daemon thread and pure-Java GameTests.
     */
    public double cachedDouble() {
        return cachedValue;
    }

    /**
     * Zero-allocation cached float read safe to call from the synthesis daemon thread.
     */
    public float cachedFloat() {
        return (float) cachedValue;
    }

    /**
     * Zero-allocation cached boolean read safe to call from the synthesis daemon thread.
     */
    public boolean cachedBoolean() {
        return cachedValue != 0.0;
    }

    /**
     * Whether this switch is enabled in the client config.
     */
    public boolean isOn() {
        return get() != 0.0;
    }

    /**
     * Updates both the cached value and the backing Forge config value without saving to disk.
     */
    public void set(double value) {
        double clamped = isSwitch ? (value != 0.0 ? 1.0 : 0.0) : clamp(value);
        cachedValue = clamped;
        try {
            if (isSwitch) {
                if (switchValue != null) {
                    switchValue.set(clamped != 0.0);
                }
            } else if (numberValue != null) {
                numberValue.set(clamped);
            }
        } catch (IllegalStateException ignored) {
            // Client config not loaded.
        }
    }

    /**
     * Saves the client config file when loaded.
     */
    public void save() {
        try {
            if (isSwitch) {
                if (switchValue != null) {
                    switchValue.save();
                }
            } else if (numberValue != null) {
                numberValue.save();
            }
        } catch (IllegalStateException ignored) {
            // Client config not loaded.
        }
    }

    public String key() {
        return key;
    }

    public boolean isSwitch() {
        return isSwitch;
    }

    public double defaultValue() {
        return defaultValue;
    }

    public double minimum() {
        return minimum;
    }

    public double maximum() {
        return maximum;
    }

    private double clamp(double value) {
        if (!Double.isFinite(value)) {
            return defaultValue;
        }
        if (value < minimum) {
            return minimum;
        }
        if (value > maximum) {
            return maximum;
        }
        return value;
    }

    /**
     * Keeps cached values synchronized whenever Forge loads or reloads the client config file.
     */
    @Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ConfigSyncListener {
        private ConfigSyncListener() {
        }

        @SubscribeEvent
        public static void onConfigLoading(ModConfigEvent.Loading event) {
            refreshAllFromConfig();
        }

        @SubscribeEvent
        public static void onConfigReloading(ModConfigEvent.Reloading event) {
            refreshAllFromConfig();
        }
    }
}
