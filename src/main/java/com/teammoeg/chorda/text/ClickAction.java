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

package com.teammoeg.chorda.text;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.chorda.Chorda;
import net.minecraft.resources.ResourceLocation;

/** Serializable action data shared by both sides. Only the client resolves and executes actions. */
public record ClickAction(ResourceLocation action, String content) {
    public static final ClickAction NO_ACTION = new ClickAction(Chorda.rl("empty"), "");

    public static final Codec<ClickAction> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("clickAction").forGetter(ClickAction::action),
            Codec.STRING.fieldOf("clickActionContent").forGetter(ClickAction::content)
    ).apply(i, ClickAction::new));
}
