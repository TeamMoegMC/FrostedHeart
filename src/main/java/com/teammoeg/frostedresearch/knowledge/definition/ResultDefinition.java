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
package com.teammoeg.frostedresearch.knowledge.definition;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;

import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/**
 * 成果独立定义，复用已有五类 ResearchResult 效果。{@code icon} 是成果在档案、研究页与脉络里显示的物品，数据包里的成果必须写；
 * 代码里构造、没写图标的成果按效果推断（见 {@code ResultIcons}）。
 * <p>
 * A standalone result definition reusing the five ResearchResult effects. {@code icon} is the item shown for the result
 * in the archive, on the research page and in the graph; datapack results must give one, while results built in code
 * without one fall back to what their effect makes (see {@code ResultIcons}).
 */
public record ResultDefinition(ResearchResult result, String title, String body, List<KnowledgeKey> understanding,
                               boolean enabled, Optional<ResourceLocation> icon) {
    public static final Codec<ResultDefinition> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResearchResult.CODEC.fieldOf("result").forGetter(ResultDefinition::result),
            Codec.STRING.fieldOf("title").forGetter(ResultDefinition::title),
            Codec.STRING.optionalFieldOf("body", "").forGetter(ResultDefinition::body),
            KnowledgeKey.CODEC.listOf().optionalFieldOf("understanding", List.of()).forGetter(ResultDefinition::understanding),
            Codec.BOOL.optionalFieldOf("enabled", true).forGetter(ResultDefinition::enabled),
            ResourceLocation.CODEC.optionalFieldOf("icon").forGetter(ResultDefinition::icon)
    ).apply(i, ResultDefinition::new));

    public ResultDefinition {
        understanding = List.copyOf(understanding);
    }

    public ResultDefinition(ResearchResult result, String title, String body, List<KnowledgeKey> understanding, boolean enabled) {
        this(result, title, body, understanding, enabled, Optional.empty());
    }
}
