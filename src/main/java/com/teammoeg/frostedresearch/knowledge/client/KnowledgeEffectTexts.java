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
package com.teammoeg.frostedresearch.knowledge.client;

import com.teammoeg.chorda.text.CFormatHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * 成果里视野与数值编号的图标和说明。这些编号由别的模组定义，本模块不认识，所以由那些模组在客户端启动时登记；没人登记的编号原样显示。
 * <p>
 * The icon and words for the view and modifier ids that results list. The ids belong to mods this module does not know,
 * so each mod registers its own while the client starts; an id nobody registered is shown as it is.
 */
public final class KnowledgeEffectTexts {
    /** @param icon an item standing for the effect, or empty */
    public record Text(ItemStack icon, Component name) {
    }

    private record Modifier(Component name, boolean percent) {
    }

    private static final List<Function<ResourceLocation, Text>> VIEWS = new CopyOnWriteArrayList<>();
    private static final Map<ResourceLocation, Modifier> MODIFIERS = new HashMap<>();

    private KnowledgeEffectTexts() {
    }

    /** @param describe the text for one of the mod's views, or null for ids that are not its own */
    public static void registerViews(Function<ResourceLocation, Text> describe) {
        VIEWS.add(describe);
    }

    /** @param percent whether the amount is a fraction shown as a percentage */
    public static void registerModifier(ResourceLocation id, Component name, boolean percent) {
        MODIFIERS.put(id, new Modifier(name, percent));
    }

    public static Text view(ResourceLocation id) {
        return VIEWS.stream().map(describe -> describe.apply(id)).filter(Objects::nonNull).findFirst()
                .orElseGet(() -> new Text(ItemStack.EMPTY, Component.literal(id.toString())));
    }

    /** The modifier's name and signed amount, such as "Generator Fuel Efficiency +10%". */
    public static Component modifier(ResourceLocation id, double amount) {
        var modifier = MODIFIERS.get(id);
        String value = (amount > 0 ? "+" : "") + (modifier != null && modifier.percent()
                ? CFormatHelper.formatNumber(amount * 100) + "%" : CFormatHelper.formatNumber(amount));
        return Component.empty().append(modifier == null ? Component.literal(id.toString()) : modifier.name()).append(" " + value);
    }
}
