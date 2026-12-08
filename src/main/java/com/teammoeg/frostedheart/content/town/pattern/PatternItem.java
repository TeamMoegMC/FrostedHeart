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

package com.teammoeg.frostedheart.content.town.pattern;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

/** A blank town work order becomes a recorded pattern; empty slots preserve recipe geometry. */
public class PatternItem extends Item {
    public static final String DATA = "TownPattern";
    public PatternItem() { super(new Item.Properties().stacksTo(1)); }
    @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        if (stack.getTag() == null || !stack.getTag().contains(DATA)) {
            lines.add(Component.translatable("pattern.frostedheart.blank"));
            return;
        }
        CompoundTag data = stack.getTag().getCompound(DATA);
        lines.add(Component.literal(data.getString("Type")));
        ListTag inputs = data.getList("Inputs", Tag.TAG_COMPOUND);
        for (int i = 0; i < inputs.size(); i++) {
            String tag = inputs.getCompound(i).getString("Tag");
            if (!tag.isEmpty()) lines.add(Component.literal("[" + (i + 1) + "] #" + tag));
        }
        ListTag outputs = data.getList("Outputs", Tag.TAG_COMPOUND);
        for (int i = 0; i < outputs.size(); i++) {
            ItemStack output = ItemStack.of(outputs.getCompound(i));
            lines.add(Component.literal(output.getCount() + " × ").append(output.getHoverName()));
        }
    }
}
