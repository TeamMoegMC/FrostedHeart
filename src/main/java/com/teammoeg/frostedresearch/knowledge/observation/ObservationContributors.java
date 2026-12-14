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
package com.teammoeg.frostedresearch.knowledge.observation;

import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 方块与实体观察的字段扩展点：其他系统（多方块、城镇建筑等）登记贡献者，采样时追加 {@code context.<id>} 文本与
 * {@code field.<id>} 数值字段。贡献者在服务器线程运行，方块交互触发也会采样，所以只应做方块实体判断之类的轻量查询；
 * 单个贡献者失败只丢掉它自己的字段并记一次日志。
 * <p>
 * Extension point for block and entity observation fields. Other systems (multiblocks, town buildings, ...) register
 * contributors that add {@code context.<id>} text and {@code field.<id>} number values while a record is sampled.
 * Contributors run on the server thread, also for block interaction triggers, so they should only do cheap lookups such
 * as block entity checks. A failing contributor loses only its own fields and is logged once.
 */
public final class ObservationContributors {
    /** Adds fields for an observed block. {@code blockEntity} is the existing one at {@code pos}, if any. */
    @FunctionalInterface
    public interface BlockContributor {
        void contribute(ServerPlayer observer, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity, FieldSink fields);
    }

    /** Adds fields for an observed entity. */
    @FunctionalInterface
    public interface EntityContributor {
        void contribute(ServerPlayer observer, Entity target, FieldSink fields);
    }

    /**
     * 写入扩展字段：{@code text("multiblock", v)} 记为 {@code context.multiblock}，{@code number("radius", v)} 记为
     * {@code field.radius}；空值和非有限数值记为未知。
     * <p>
     * Writes extension fields: {@code text(id, v)} becomes {@code context.<id>} and {@code number(id, v)} becomes
     * {@code field.<id>}. A null text or a non-finite number is recorded as unknown.
     */
    public interface FieldSink {
        void text(String id, @Nullable String value);

        void number(String id, double value);
    }

    private static volatile Map<ResourceLocation, BlockContributor> blocks = Map.of();
    private static volatile Map<ResourceLocation, EntityContributor> entities = Map.of();
    private static final Set<ResourceLocation> FAILURES_LOGGED = ConcurrentHashMap.newKeySet();

    private ObservationContributors() {
    }

    /** Registers or replaces the block contributor with this id. */
    public static synchronized void registerBlock(ResourceLocation id, BlockContributor contributor) {
        Map<ResourceLocation, BlockContributor> next = new LinkedHashMap<>(blocks);
        next.put(id, contributor);
        blocks = Collections.unmodifiableMap(next);
    }

    /** Registers or replaces the entity contributor with this id. */
    public static synchronized void registerEntity(ResourceLocation id, EntityContributor contributor) {
        Map<ResourceLocation, EntityContributor> next = new LinkedHashMap<>(entities);
        next.put(id, contributor);
        entities = Collections.unmodifiableMap(next);
    }

    public static synchronized void unregister(ResourceLocation id) {
        if (blocks.containsKey(id)) {
            Map<ResourceLocation, BlockContributor> next = new LinkedHashMap<>(blocks);
            next.remove(id);
            blocks = Collections.unmodifiableMap(next);
        }
        if (entities.containsKey(id)) {
            Map<ResourceLocation, EntityContributor> next = new LinkedHashMap<>(entities);
            next.remove(id);
            entities = Collections.unmodifiableMap(next);
        }
    }

    /** Runs every block contributor for one sample and merges the fields each successful contributor wrote. */
    static void contributeBlock(ServerPlayer observer, BlockPos pos, BlockState state, Map<String, ObservationValue> values) {
        Map<ResourceLocation, BlockContributor> current = blocks;
        if (current.isEmpty()) return;
        BlockEntity blockEntity = state.hasBlockEntity() ? observer.level().getBlockEntity(pos) : null;
        for (var entry : current.entrySet()) {
            Sink sink = new Sink();
            try {
                entry.getValue().contribute(observer, pos, state, blockEntity, sink);
            } catch (RuntimeException failure) {
                logOnce(entry.getKey(), failure);
                continue;
            }
            values.putAll(sink.values);
        }
    }

    /** Runs every entity contributor for one sample and merges the fields each successful contributor wrote. */
    static void contributeEntity(ServerPlayer observer, Entity target, Map<String, ObservationValue> values) {
        Map<ResourceLocation, EntityContributor> current = entities;
        if (current.isEmpty()) return;
        for (var entry : current.entrySet()) {
            Sink sink = new Sink();
            try {
                entry.getValue().contribute(observer, target, sink);
            } catch (RuntimeException failure) {
                logOnce(entry.getKey(), failure);
                continue;
            }
            values.putAll(sink.values);
        }
    }

    private static void logOnce(ResourceLocation id, RuntimeException failure) {
        if (FAILURES_LOGGED.add(id))
            FRMain.LOGGER.error("Observation contributor {} failed; its fields are left out", id, failure);
    }

    /** Collects one contributor's fields so a failure halfway leaves no partial values. */
    private static final class Sink implements FieldSink {
        private final Map<String, ObservationValue> values = new LinkedHashMap<>();

        @Override
        public void text(String id, @Nullable String value) {
            values.put("context." + checked(id), value == null
                    ? ObservationValue.unknown(ObservationValue.ValueType.STRING) : ObservationValue.known(value));
        }

        @Override
        public void number(String id, double value) {
            values.put("field." + checked(id), Double.isFinite(value)
                    ? ObservationValue.known(value) : ObservationValue.unknown(ObservationValue.ValueType.NUMBER));
        }

        private static String checked(String id) {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("Observation field id must not be blank");
            return id;
        }
    }
}
