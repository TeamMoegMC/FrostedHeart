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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.client.observation;

import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation;
import com.teammoeg.frostedresearch.knowledge.experiment.TrialKilnBlock;
import com.teammoeg.frostedresearch.knowledge.experiment.TrialKilnVariant;
import com.teammoeg.frostedresearch.knowledge.model.*;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

import static com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t;

/**
 * 观察札记的可读正文，后面接精确的测量。 / A readable field note, followed by its precise measurements.
 */
public final class ObservationPresentation {
    private ObservationPresentation() {
    }

    public static Component title(Observation observation) {
        return KnowledgePresentation.object(observation);
    }

    public static List<Component> summary(Observation o) {
        List<Component> lines = new ArrayList<>();
        if (o.type() == Observation.Type.ITEM) {
            lines.add(t("observation.item"));
            TrialKilnBlock.VARIANT.getValue(string(o, "item.trial_kiln_variant")).ifPresent(ratio ->
                describeKiln(lines, ratio, true));
            if ("true".equals(string(o, "item.filled_container"))) lines.add(t("observation.container_filled"));
            String steam = string(o, "item.steam_charge"), animal = string(o, "item.caged_animal");
            if (!steam.isEmpty()) lines.add(t(steam.equals("filled") ? "observation.steam_left" : "observation.steam_gone"));
            if (!animal.isEmpty()) lines.add(animal.equals("none") ? t("observation.cage_empty")
                    : t("observation.caged", KnowledgePresentation.object(Observation.Type.ENTITY, new ResourceLocation(animal))));
        } else if (o.object().equals(FRContents.Blocks.FIRING_PROTOTYPE.getId())) {
            var phase = TrialKilnBlock.PHASE.getValue(string(o, "block_state.phase")).orElse(TrialKilnBlock.Phase.RAW);
            TrialKilnBlock.VARIANT.getValue(string(o, "block_state.variant")).ifPresent(ratio ->
                describeKiln(lines, ratio, phase == TrialKilnBlock.Phase.FINISHED));
            if (phase.firing()) lines.add(t("observation.lit"));
        }
        String word = string(o, "context.refugee_word");
        if (!word.isEmpty()) lines.add(t("observation.refugee." + word));
        String biome = string(o, "biome"), dimension = string(o, "dimension");
        if (!biome.isEmpty() || !dimension.isEmpty())
            lines.add(t("observation.place", KnowledgePresentation.place(biome, false), KnowledgePresentation.place(dimension, true)));
        if (knownNumber(o, "year") && knownNumber(o, "month") && knownNumber(o, "day")) {
            Component date = t("observation.date", integer(o, "year"), integer(o, "month"), integer(o, "day"));
            String period = string(o, "time_period");
            if (!period.isEmpty()) date = date.copy().append("  ").append(named("period", period));
            lines.add(date);
        } else if (o.type() != Observation.Type.ITEM || !dimension.isEmpty()) lines.add(t("observation.date_unknown"));
        String climate = string(o, "climate"), temperature = string(o, "temperature_type");
        if (!climate.isEmpty() && !climate.equals("none")) lines.add(named("climate", climate));
        String climateEvent = string(o, "climate_event");
        if (climateEvent.equals("cold_wave") || climateEvent.equals("warm_current")) lines.add(named("climate_event", climateEvent));
        String lit = string(o, "block_state.lit"), open = string(o, "block_state.open");
        // A town building core is lit while steam heats it, not while a fire burns in it.
        boolean building = !string(o, "context.town_building").isEmpty(), heated = building && lit.equals("true");
        // The air reading leaves out the building's own steam: next to "warm inside" it would only contradict.
        if (!temperature.isEmpty() && !heated) lines.add(named("temperature", temperature));
        if (!lit.isEmpty()) lines.add(building ? t(heated ? "observation.heated" : "observation.unheated")
                : litLine(o.object(), lit.equals("true")));
        if (open.equals("true")) lines.add(t("observation.open"));
        if (string(o, "block_state.state").equals("extended") || string(o, "block_state.extended").equals("true"))
            lines.add(t("observation.extended"));
        String heating = string(o, "context.heating");
        if (!heating.isEmpty()) lines.add(t(heating.equals("active") ? "observation.heater_hot" : "observation.heater_cold"));
        if (knownNumber(o, "field.machine_runs")) lines.add(integer(o, "field.machine_runs").equals("0")
                ? t("observation.machine_new") : t("observation.machine_runs", integer(o, "field.machine_runs")));
        if ("boiling_water".equals(string(o, "context.stew_pot"))) lines.add(t("observation.boiling_water"));
        return List.copyOf(lines);
    }

    /**
     * What the {@code lit} state of a block meant. A block that glows without a fire brings its own pair of lines,
     * {@code observation.lit.<namespace>.<path>} and {@code observation.unlit.<namespace>.<path>}; any other block had
     * a fire in it.
     */
    private static Component litLine(ResourceLocation block, boolean lit) {
        String key = lit ? "observation.lit" : "observation.unlit", own = key + "." + block.toLanguageKey();
        return t(Language.getInstance().has("gui.frostedresearch.journal." + own) ? own : key);
    }

    /** Put the material ratio and the visible effect of firing before the general weather notes. */
    private static void describeKiln(List<Component> lines, TrialKilnVariant ratio, boolean finished) {
        lines.add(Component.translatable("tooltip.frostedresearch.trial_kiln." + ratio.id()));
        if (finished) lines.add(Component.translatable(ratio.outcomeKey()));
    }

    public static List<Component> details(Observation o) {
        List<Component> lines = new ArrayList<>();
        if (knownNumber(o, "x") && knownNumber(o, "y") && knownNumber(o, "z"))
            lines.add(t("observation.position", integer(o, "x"), integer(o, "y"), integer(o, "z")));
        // A town building brings its indoor temperature as a field of its own.
        if (knownNumber(o, "temperature") && !knownNumber(o, "field.town_temperature"))
            lines.add(t("observation.measured_temperature", String.format(Locale.ROOT, "%.1f", o.value("temperature").number().orElseThrow())));
        lines.add(t("observation.author", KnowledgePresentation.observer(o.source().originalObserver())));
        for (var entry : o.values().entrySet()) {
            String key = "knowledge.frostedresearch.field." + entry.getKey();
            if (!(entry.getKey().startsWith("context.") || entry.getKey().startsWith("field.") || entry.getKey().startsWith("item.")) || !Language.getInstance().has(key) || !entry.getValue().known())
                continue;
            ObservationValue value = entry.getValue();
            Component shown = value.number().isPresent() ? Component.literal(number(value.number().get()))
                    : valueText(key, value.text().orElse(""));
            lines.add(t("observation.detail", Component.translatable(key), shown));
        }
        return List.copyOf(lines);
    }

    /** A text value under its own label when one exists ({@code <field key>.<value>}), else the value itself. */
    private static Component valueText(String fieldKey, String text) {
        String key = fieldKey + "." + text;
        return Language.getInstance().has(key) ? Component.translatable(key) : KnowledgePresentation.text(text);
    }

    /** Whole numbers without a decimal; other readings to one decimal. */
    private static String number(double value) {
        return value == Math.rint(value) && Math.abs(value) < 1e15 ? Long.toString((long) value)
                : String.format(Locale.ROOT, "%.1f", value);
    }

    public static List<Component> describe(Observation o) {
        List<Component> result = new ArrayList<>(summary(o));
        result.addAll(details(o));
        return List.copyOf(result);
    }

    private static Component named(String kind, String token) {
        String key = "gui.frostedresearch.journal." + kind + "." + token;
        return Language.getInstance().has(key) ? Component.translatable(key) : t("observation.unrecorded");
    }

    private static String string(Observation o, String field) {
        var v = o.value(field);
        return v.known() ? v.text().orElse("") : "";
    }

    private static boolean knownNumber(Observation o, String field) {
        var v = o.value(field);
        return v.known() && v.number().isPresent();
    }

    private static String integer(Observation o, String field) {
        return String.format(Locale.ROOT, "%.0f", o.value(field).number().orElse(0d));
    }
}
