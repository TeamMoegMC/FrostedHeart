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

import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.content.steamenergy.capabilities.HeatStorageCapability;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * 检视随身物品时，记下一眼能看出来的内容：加热背心里还有没有蒸汽，笼子里关着哪种动物。
 * <p>
 * What a glance at a carried item tells: whether a Heater Vest still holds steam, and which animal sits in a cage.
 */
public final class CarriedItemObservationFields {
    /** The Supplementaries cage. It is named by id, so that nothing here needs that mod to be present. */
    private static final ResourceLocation CAGE = new ResourceLocation("supplementaries", "cage");

    private CarriedItemObservationFields() {
    }

    /** Called once during common setup. */
    public static void register() {
        ItemRetrieval.registerField(FHItems.heater_vest.getId(), "steam_charge", CarriedItemObservationFields::steamCharge);
        ItemRetrieval.registerField(CAGE, "caged_animal", CarriedItemObservationFields::cagedAnimal);
    }

    /** {@code filled} while the item holds any steam, {@code empty} when it has none left. */
    static String steamCharge(ItemStack stack) {
        float stored = FHCapabilities.ITEM_HEAT.getCapability(stack).map(HeatStorageCapability::getEnergyStored).orElse(0F);
        return stored > 0 ? "filled" : "empty";
    }

    /** The registry id of the animal in the cage, or {@code none}. */
    static String cagedAnimal(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        String id = tag == null ? "" : tag.getCompound("BlockEntityTag").getCompound("MobHolder").getCompound("EntityData").getString("id");
        return id.isEmpty() ? "none" : id;
    }
}
