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

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * 想法内容与产生路径相互独立。可选 {@code hints} 为纯行为触发或无独立联络规则的想法提供渐进线索。{@code icon} 是一个或
 * 两个物品：第一个画在左上，第二个叠在右下，表示想法由联络而来；只写一个时右下画想法徽记。数据包里的想法必须写图标。
 * <p>
 * {@code icon} is one or two items: the first drawn at the top left, the second over it at the bottom right, showing an
 * idea as something linked together; with one item the bottom right shows the idea emblem. Datapack ideas must give one.
 */
public record IdeaDefinition(String title, String body, List<KnowledgeKey> understanding,
                             List<ResourceLocation> projects, boolean enabled, IdeaAcquisition acquisition,
                             List<String> hints, List<ResourceLocation> icons) {
    /** One item or a list of items. */
    public static final Codec<List<ResourceLocation>> ICONS = Codec.either(ResourceLocation.CODEC, ResourceLocation.CODEC.listOf()).xmap(
            value -> value.map(List::of, list -> list),
            list -> list.size() == 1 ? Either.left(list.get(0)) : Either.right(list));
    public static final Codec<IdeaDefinition> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("title").forGetter(IdeaDefinition::title),
            Codec.STRING.optionalFieldOf("body", "").forGetter(IdeaDefinition::body),
            KnowledgeKey.CODEC.listOf().optionalFieldOf("understanding", List.of()).forGetter(IdeaDefinition::understanding),
            ResourceLocation.CODEC.listOf().optionalFieldOf("projects", List.of()).forGetter(IdeaDefinition::projects),
            Codec.BOOL.optionalFieldOf("enabled", true).forGetter(IdeaDefinition::enabled),
            ProjectRequirement.field(IdeaAcquisition.CODEC, "acquisition", IdeaAcquisition.NONE).forGetter(IdeaDefinition::acquisition),
            Codec.STRING.listOf().optionalFieldOf("hints", List.of()).forGetter(IdeaDefinition::hints),
            ICONS.optionalFieldOf("icon", List.of()).forGetter(IdeaDefinition::icons)
    ).apply(i, IdeaDefinition::new));

    public IdeaDefinition(String title, String body, List<KnowledgeKey> understanding, List<ResourceLocation> projects, boolean enabled) {
        this(title, body, understanding, projects, enabled, IdeaAcquisition.NONE, List.of());
    }

    public IdeaDefinition(String title, String body, List<KnowledgeKey> understanding, List<ResourceLocation> projects,
                          boolean enabled, IdeaAcquisition acquisition) {
        this(title, body, understanding, projects, enabled, acquisition, List.of());
    }

    public IdeaDefinition(String title, String body, List<KnowledgeKey> understanding, List<ResourceLocation> projects,
                          boolean enabled, IdeaAcquisition acquisition, List<String> hints) {
        this(title, body, understanding, projects, enabled, acquisition, hints, List.of());
    }

    public IdeaDefinition {
        understanding = List.copyOf(understanding);
        projects = List.copyOf(projects);
        hints = List.copyOf(hints);
        icons = List.copyOf(icons);
    }
}
