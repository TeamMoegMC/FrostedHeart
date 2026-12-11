package com.teammoeg.frostedresearch.knowledge.definition;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** A transient link material's presentation; it grants no permanent knowledge or technology access. */
public record InspirationDefinition(String title, String body, boolean enabled) {
    public static final Codec<InspirationDefinition> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("title").forGetter(InspirationDefinition::title),
            Codec.STRING.optionalFieldOf("body", "").forGetter(InspirationDefinition::body),
            Codec.BOOL.optionalFieldOf("enabled", true).forGetter(InspirationDefinition::enabled)
    ).apply(i, InspirationDefinition::new));
}
