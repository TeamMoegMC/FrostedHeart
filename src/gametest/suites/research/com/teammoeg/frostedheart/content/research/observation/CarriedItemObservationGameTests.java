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
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** What an inspection writes down about a carried item: the steam left in a real vest, and the animal in a saved cage. */
@GameTestHolder("frostedheart_knowledge_views")
@PrefixGameTestTemplate(false)
public final class CarriedItemObservationGameTests {
    private CarriedItemObservationGameTests() {
    }

    @GameTest(template = "empty", batch = "kv_observation_carried")
    public static void vestTellsWhetherItHoldsSteam(GameTestHelper helper) {
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        var vest = FHItems.heater_vest.asStack();
        helper.assertTrue("empty".equals(steam(ItemRetrieval.observe(player, vest).observation().orElseThrow().values().get("item.steam_charge"))),
                "a new vest is empty");
        FHCapabilities.ITEM_HEAT.getCapability(vest).orElseThrow(IllegalStateException::new).receiveEnergy(5, false);
        helper.assertTrue("filled".equals(steam(ItemRetrieval.observe(player, vest).observation().orElseThrow().values().get("item.steam_charge"))),
                "a little steam is enough");
        FHCapabilities.ITEM_HEAT.getCapability(vest).orElseThrow(IllegalStateException::new).extractEnergy(5, false);
        helper.assertTrue("empty".equals(CarriedItemObservationFields.steamCharge(vest)), "and it is empty again after the last bit");
        helper.assertTrue(!ItemRetrieval.observe(player, new ItemStack(Items.PAPER)).observation().orElseThrow().values().containsKey("item.steam_charge"),
                "other items have no such entry");
        helper.succeed();
    }

    /** The cage's mod is missing from this server, so its saved form is written by hand. */
    @GameTest(template = "empty", batch = "kv_observation_carried")
    public static void cageNamesTheAnimalInside(GameTestHelper helper) {
        var cage = new ItemStack(Items.PAPER);
        helper.assertTrue("none".equals(CarriedItemObservationFields.cagedAnimal(cage)), "a new cage is empty");
        var animal = new CompoundTag();
        animal.putString("id", "stone_age:fowl");
        var holder = new CompoundTag();
        holder.put("EntityData", animal);
        var entity = new CompoundTag();
        entity.put("MobHolder", holder);
        cage.getOrCreateTag().put("BlockEntityTag", entity);
        helper.assertTrue("stone_age:fowl".equals(CarriedItemObservationFields.cagedAnimal(cage)), "a full one names its guest");
        cage.getOrCreateTag().put("BlockEntityTag", new CompoundTag());
        helper.assertTrue("none".equals(CarriedItemObservationFields.cagedAnimal(cage)), "a cage that let it out is empty");
        helper.succeed();
    }

    private static String steam(ObservationValue value) {
        return value == null ? null : value.text().orElse(null);
    }
}
