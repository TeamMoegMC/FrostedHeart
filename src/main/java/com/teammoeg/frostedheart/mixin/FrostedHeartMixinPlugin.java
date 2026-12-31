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

package com.teammoeg.frostedheart.mixin;

import com.lowdragmc.lowdraglib.core.mixins.MixinPluginShared;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

public class FrostedHeartMixinPlugin implements IMixinConfigPlugin, MixinPluginShared {

    @Override
    public void onLoad(String mixinPackage) {

    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.contains("com.teammoeg.frostedheart.mixin.oculus")) {
            return IS_OCULUS_LOAD;
        }
        if (mixinClassName.contains("com.teammoeg.frostedheart.mixin.ftb")) {
            return classPresent("dev.ftb.mods.ftbteams.data.ClientTeamManagerImpl");
        }
        if (mixinClassName.contains("com.teammoeg.frostedheart.mixin.client.curios")) {
            return classPresent("top.theillusivec4.curios.common.network.server.sync.SPacketSyncStack");
        }
        if (mixinClassName.contains(".client.jei.")) {
            return net.minecraftforge.fml.loading.FMLLoader.getLoadingModList().getModFileById("jei") != null;
        }
        if (mixinClassName.contains(".charcoalpit.")) return net.minecraftforge.fml.loading.FMLLoader.getLoadingModList().getModFileById("charcoal_pit") != null;
        return true;
    }

    private static boolean classPresent(String name) {
        try {
            Class.forName(name, false, FrostedHeartMixinPlugin.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError ignored) {
            return false;
        }
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {

    }

    @Override
    public List<String> getMixins() {
        return List.of();
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {

    }
}
