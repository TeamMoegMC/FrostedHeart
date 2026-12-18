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

package com.teammoeg.frostedheart.content.scenario.runner;

import com.teammoeg.chorda.kscript.ScriptEnvironment;
import com.teammoeg.chorda.kscript.ScriptValues;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public interface IScenarioVaribles extends ScriptEnvironment {
    @Override default Tag resolve(String name) {
        return name.equals("global") ? global().getExecutionData() : evalPath(name);
    }

    @Override default Tag call(String name, java.util.List<Tag> args) {
        if (name.equals("flagCount") && args.size() == 1)
            return net.minecraft.nbt.IntTag.valueOf(this instanceof ObjectiveVariables task
                    ? task.flagCount(ScriptValues.text(args.get(0))) : 0);
        return ScriptEnvironment.super.call(name, args);
    }


    /** Ordinary scenes already execute against the player's global store. */
    default IScenarioVaribles global() { return this; }

	CompoundTag save();

	void load(CompoundTag data);

	void restoreSnapshot();

	boolean containsPath(String path);

	Tag evalPath(String path);

	Double evalPathDouble(String path);

	String evalPathString(String path);

	CompoundTag getExecutionData();

	void setPath(String path, Tag val);

	void setPathNumber(String path, Number val);

	void setPathString(String path, String val);

	void takeSnapshot();

	double get(String key);

	Double getOptional(String key);

	void set(String key, double v);

	CompoundTag getExtraData();

	void remove(String path);

}