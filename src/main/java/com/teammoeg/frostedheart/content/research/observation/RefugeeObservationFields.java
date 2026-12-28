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

package com.teammoeg.frostedheart.content.research.observation;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.reference.FHTags;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import com.teammoeg.frostedheart.content.town.resident.WanderingRefugee;
import com.teammoeg.frostedheart.content.water.item.DrinkContainerItem;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationContributors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.fluids.FluidUtil;

/**
 * 检视难民或村民时，记下他看见玩家手里的东西后说了哪个词：{@code context.refugee_word} 为 {@code bread}、{@code water}、
 * {@code fire}，认不出时为 {@code none}，还不会说话的孩子为 {@code too_young}。主手优先于副手。
 * <p>
 * What a refugee or villager calls the thing the observer holds up. {@code context.refugee_word} is {@code bread},
 * {@code water} or {@code fire}, {@code none} when they see none of these, and {@code too_young} for a child that cannot
 * talk yet. The main hand goes before the off hand.
 */
public final class RefugeeObservationFields {
    public static final ResourceLocation ID = FHMain.rl("refugee");
    private static final String NONE = "none";

    private RefugeeObservationFields() {
    }

    /** Called once during common setup. */
    public static void register() {
        ObservationContributors.registerEntity(ID, RefugeeObservationFields::contribute);
    }

    private static void contribute(ServerPlayer observer, Entity target, ObservationContributors.FieldSink fields) {
        if (target instanceof AbstractVillager villager) fields.text("refugee_word", word(observer, villager));
    }

    static String word(ServerPlayer observer, AbstractVillager villager) {
        if (villager.isBaby() || villager instanceof WanderingRefugee refugee && refugee.getAgeGroup() == Resident.AGE_INFANT)
            return "too_young";
        String word = word(observer.getItemInHand(InteractionHand.MAIN_HAND));
        return word.equals(NONE) ? word(observer.getItemInHand(InteractionHand.OFF_HAND)) : word;
    }

    private static String word(ItemStack stack) {
        if (stack.isEmpty()) return NONE;
        if (stack.getItem() instanceof PotionItem || FluidUtil.getFluidContained(stack)
                .filter(fluid -> fluid.getFluid().is(FHTags.Fluids.DRINK.tag)).isPresent()) return "water";
        // An empty flask counts as edible for the game, but nobody would call it food.
        if (stack.isEdible() && !(stack.getItem() instanceof DrinkContainerItem)) return "bread";
        return ForgeHooks.getBurnTime(stack, null) > 0 ? "fire" : NONE;
    }
}
