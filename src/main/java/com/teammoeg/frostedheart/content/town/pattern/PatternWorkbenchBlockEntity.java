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

import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class PatternWorkbenchBlockEntity extends BlockEntity {
    final SimpleContainer patterns = new SimpleContainer(2);
    final SimpleContainer grid = new SimpleContainer(9);
    final ResourceLocation[] tags = new ResourceLocation[9];
    ResourceLocation mode = PatternTypes.ids().get(0);
    int revision;

    public PatternWorkbenchBlockEntity(BlockPos pos, BlockState state) {
        super(FHBlockEntityTypes.PATTERN_WORKBENCH.get(), pos, state);
        patterns.addListener(container -> setChanged());
    }

    void recipeChanged(ResourceLocation type) {
        mode = type;
        revision++;
        setChanged();
    }

    @Override protected void saveAdditional(CompoundTag data) {
        super.saveAdditional(data);
        data.putString("Mode", mode.toString());
        for (int i = 0; i < 2; i++)
            data.put("Pattern" + i, patterns.getItem(i).save(new CompoundTag()));
        for (int i = 0; i < 9; i++) {
            if (!grid.getItem(i).isEmpty()) data.put("Ghost" + i, grid.getItem(i).save(new CompoundTag()));
            if (tags[i] != null) data.putString("Tag" + i, tags[i].toString());
        }
    }

    @Override public void load(CompoundTag data) {
        super.load(data);
        var saved = ResourceLocation.tryParse(data.getString("Mode"));
        mode = saved != null && PatternTypes.ids().contains(saved) ? saved : PatternTypes.ids().get(0);
        for (int i = 0; i < 2; i++)
            patterns.setItem(i, ItemStack.of(data.getCompound("Pattern" + i)));
        for (int i = 0; i < 9; i++) {
            grid.setItem(i, ItemStack.of(data.getCompound("Ghost" + i)));
            tags[i] = data.contains("Tag" + i) ? ResourceLocation.tryParse(data.getString("Tag" + i)) : null;
        }
        revision++;
    }
}
