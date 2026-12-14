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
package com.teammoeg.frostedresearch.knowledge.model;

import java.util.Optional;
import java.util.Set;

import static com.teammoeg.frostedresearch.knowledge.model.ObservationValue.ValueType;

/**
 * 字段类型及适用性。context.* 是离散字符串，field.* 是带自定义标识的数值快照。
 */
public final class ObservationFields {
    private static final Set<String> NUMBERS = Set.of("x", "y", "z", "time", "year", "month", "day", "hour", "temperature",
            "climate_level", "climate_event_start", "source_position.x", "source_position.y", "source_position.z");
    private static final Set<String> STRINGS = Set.of("object", "block_object", "type", "record_id", "dimension", "biome", "climate",
            "climate_event", "temperature_type", "time_period", "entity_instance", "item_block", "source_kind", "original_observer",
            "organization", "source_dimension");
    private static final Set<String> UNIVERSAL = Set.of("object", "type", "record_id", "source_kind", "original_observer", "organization", "source_dimension");

    private ObservationFields() {
    }

    public static Optional<ValueType> type(String field) {
        if (NUMBERS.contains(field) || extension(field, "field.")) return Optional.of(ValueType.NUMBER);
        if (STRINGS.contains(field) || extension(field, "context.") || extension(field, "block_state.") || extension(field, "item."))
            return Optional.of(ValueType.STRING);
        return Optional.empty();
    }

    private static boolean extension(String field, String prefix) {
        return field.startsWith(prefix) && field.length() > prefix.length();
    }

    public static boolean applies(String field, Observation.Type type) {
        if (UNIVERSAL.contains(field) || field.startsWith("source_position.")) return true;
        if (field.equals("entity_instance")) return type == Observation.Type.ENTITY;
        if (field.equals("block_object")) return type == Observation.Type.BLOCK || type == Observation.Type.ITEM;
        if (field.startsWith("block_state.")) return type == Observation.Type.BLOCK;
        if (isItemField(field)) return type == Observation.Type.ITEM;
        return type(field).isPresent();
    }

    static boolean isItemField(String field) {
        return field.equals("item_block") || field.startsWith("item.");
    }
}
