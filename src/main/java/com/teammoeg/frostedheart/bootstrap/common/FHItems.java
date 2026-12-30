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

package com.teammoeg.frostedheart.bootstrap.common;

import com.simibubi.create.content.processing.sequenced.SequencedAssemblyItem;
import com.simibubi.create.foundation.item.ItemDescription;
import com.teammoeg.caupona.CPTags;
import com.teammoeg.chorda.CompatModule;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.client.FHTabs;
import com.teammoeg.frostedheart.bootstrap.reference.FHArmorMaterial;
import com.teammoeg.frostedheart.bootstrap.reference.FHFoodProperties;
import com.teammoeg.frostedheart.bootstrap.reference.FHTags;
import com.teammoeg.frostedheart.content.agriculture.Fertilizer;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponPrototypes;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponItem;
import com.teammoeg.frostedheart.content.handheld.firearms.MagazineItem;
import com.teammoeg.frostedheart.content.climate.block.stove.CassetteStoveBlockEntity;
import com.teammoeg.frostedheart.content.health.food.CannedFoodItem;
import com.teammoeg.frostedheart.content.health.food.FHSoupItem;
import com.teammoeg.frostedheart.content.steamenergy.debug.HeatDebugItem;
import com.teammoeg.frostedheart.content.handheld.stratadrill.StrataDrillItem;
import com.teammoeg.frostedheart.content.handheld.stratadrill.TetraStrataDrillItem;
import com.teammoeg.frostedheart.content.town.transport.device.FreightRouteCardItem;
import com.teammoeg.frostedheart.content.utility.*;
import com.teammoeg.frostedheart.content.utility.handstoves.CoalHandStove;
import com.teammoeg.frostedheart.content.utility.heatervest.HeaterVestItem;
import com.teammoeg.frostedheart.content.utility.oredetect.CoreSpade;
import com.teammoeg.frostedheart.content.utility.oredetect.GeologistsHammer;
import com.teammoeg.frostedheart.content.utility.oredetect.ProspectorPick;
import com.teammoeg.frostedheart.content.utility.seld.SledItem;
import com.teammoeg.frostedheart.content.utility.transportation.PowderedSnowWalkable;
import com.teammoeg.frostedheart.content.water.item.FluidBottleItem;
import com.teammoeg.frostedheart.content.water.item.IronBottleItem;
import com.teammoeg.frostedheart.content.water.item.LeatherWaterBagItem;
import com.teammoeg.frostedheart.content.water.item.WoodenCupItem;
import com.teammoeg.frostedheart.content.world.item.FHSnowballItem;
import com.teammoeg.frostedheart.infrastructure.gen.FHBlockStateGen;
import com.teammoeg.frostedheart.item.DyedItemList;
import com.teammoeg.frostedheart.item.FHBaseArmorItem;
import com.teammoeg.frostedheart.item.FHBaseItem;
import com.teammoeg.frostedheart.item.FHToolMaterials;
import com.teammoeg.frostedheart.item.HammerItem;
import com.teammoeg.frostedheart.item.LiningItem;
import com.teammoeg.frostedheart.item.SnowBreakerItem;
import com.teammoeg.frostedheart.item.snowsack.SnowSackItem;
import com.teammoeg.frostedheart.item.townmanager.TownManagerItem;
import com.tterrag.registrate.util.entry.ItemEntry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.food.Foods;
import net.minecraft.world.item.ArmorItem.Type;
import net.minecraft.world.item.*;
import net.minecraft.world.item.Item.Properties;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Function;

import com.teammoeg.frostedheart.content.utility.vawt.VAWTItem;

import static com.teammoeg.frostedheart.FHMain.REGISTRATE;
import static com.teammoeg.frostedheart.bootstrap.reference.FHTags.forgeItemTag;

/**
 * All items.
 */
public class FHItems {

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, FHMain.MODID);
    public static final RegistryObject<Item> TOWN_PATTERN = ITEMS.register("town_pattern", com.teammoeg.frostedheart.content.town.pattern.PatternItem::new);
    public static final RegistryObject<Item> ALKANE_CANISTER = ITEMS.register("alkane_canister",
            () -> new Item(new Item.Properties().durability(CassetteStoveBlockEntity.FULL_CANISTER_TICKS)
                    .setNoRepair()) {
                // Reuse the stack's stored amount and bar, not tool repair or XP mending.
                @Override public boolean isDamageable(ItemStack stack) { return false; }
                @Override public boolean isBarVisible(ItemStack stack) { return stack.getDamageValue() > 0; }
            });

    @Deprecated
    protected static RegistryObject<Item> register(String name) {
        return register(name, n -> new FHBaseItem(createProps()));
    }

    @Deprecated
    protected static <T extends Item> RegistryObject<T> register(String name, Function<String, T> supplier) {
        return ITEMS.register(name, () -> supplier.apply(name));
    }

    protected static Properties createProps() {
        return new Item.Properties();
    }

    public static void init() {
        if (WeaponPrototypes.CHARGE_PROTOTYPE) {
            ITEMS.register("firearm_greybox_charge", () -> new WeaponItem(createProps(), WeaponItem.Defaults.ENERGY));
            ITEMS.register("firearm_greybox_dual_cell", () -> new com.teammoeg.frostedheart.content.handheld.firearms.DualCellItem(createProps()));
            ITEMS.register("firearm_greybox_field_rifle", () -> new WeaponItem(createProps()));
            ITEMS.register("firearm_greybox_magazine", () -> new MagazineItem(createProps()));
            ITEMS.register("firearm_greybox_short_magazine", () -> new MagazineItem(createProps()));
            ITEMS.register("firearm_greybox_carbine", () -> new WeaponItem(createProps()));
        }
        ITEMS.register(StrataDrillItem.ID, () -> CompatModule.isTetraLoaded()
                ? TetraDrillFactory.create() : new StrataDrillItem());
    }

    /** Keep the Tetra subtype out of verifier/linker paths on the ordinary item. */
    private static final class TetraDrillFactory {
        private static StrataDrillItem create() {
            return new TetraStrataDrillItem();
        }
    }

    private static ItemEntry<Item> ingredient(String name) {
        return REGISTRATE.item(name, Item::new)
                .register();
    }

    private static ItemEntry<SequencedAssemblyItem> sequencedIngredient(String name) {
        return REGISTRATE.item(name, SequencedAssemblyItem::new)
                .register();
    }

    @SafeVarargs
    private static ItemEntry<Item> taggedIngredient(String name, TagKey<Item>... tags) {
        return REGISTRATE.item(name, Item::new)
                .tag(tags)
                .register();
    }

    // REGISTRATE STYLE REGISTRY - USE THIS!

    static {
        REGISTRATE.setCreativeTab(FHTabs.MISC);
    }

    // Spawn Eggs
    // Well, you MUST use ForgeSpawnEggItem, to take in the RegistryObject Supplier, instead of the EntityType itself,
    // because ITEMS always register before ENTITY_TYPES. I wasted 2 hours on this.
    public static final ItemEntry<DebugItem> debug_item = REGISTRATE
            .item("debug_item", DebugItem::new)
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<HeatDebugItem> heat_debugger = REGISTRATE
            .item("heat_debugger", p -> new HeatDebugItem())
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<ForgeSpawnEggItem> CURIOSITY_SPAWN_EGG =
            REGISTRATE.item("curiosity_spawn_egg", p -> new ForgeSpawnEggItem(FHEntityTypes.CURIOSITY, 0xfffeff, 0xafbdc0, createProps()))
                    .lang("Curiosity of Deep Frostland Spawn Egg")
                    .model(FHBlockStateGen.existingItemModel())
                    .register();
    public static final ItemEntry<ForgeSpawnEggItem> WANDERING_REFUGEE_SPAWN_EGG =
            REGISTRATE.item("wandering_refugee_spawn_egg", p -> new ForgeSpawnEggItem(FHEntityTypes.WANDERING_REFUGEE, 0xfffeff, 0x11374f, createProps()))
                    .lang("Wandering Refugee Spawn Egg")
                    .model(FHBlockStateGen.existingItemModel())
                    .register();

    public static final ItemEntry<Fertilizer> BASIC_INCREASING_FERTILIZER = REGISTRATE
            .item("basic_increasing_fertilizer", (p)-> new Fertilizer(new Properties(), Fertilizer.FertilizerType.INCREASING, Fertilizer.FertilizerGrade.BASIC))
            .lang("Basic Yield Booster")
            .register();
    public static final ItemEntry<Fertilizer> BASIC_ACCELERATED_FERTILIZER = REGISTRATE
            .item("basic_accelerated_fertilizer", (p)-> new Fertilizer(new Properties(), Fertilizer.FertilizerType.ACCELERATED, Fertilizer.FertilizerGrade.BASIC))
            .lang("Basic Growth Accelerater")
            .register();
    public static final ItemEntry<Fertilizer> BASIC_PRESERVED_FERTILIZER = REGISTRATE
            .item("basic_preserved_fertilizer", (p)-> new Fertilizer(new Properties(), Fertilizer.FertilizerType.PRESERVED, Fertilizer.FertilizerGrade.BASIC))
            .lang("Straw Mulch")
            .register();
    public static final ItemEntry<Fertilizer> ADVANCED_INCREASING_FERTILIZER = REGISTRATE
            .item("advanced_increasing_fertilizer", (p)-> new Fertilizer(new Properties(), Fertilizer.FertilizerType.INCREASING, Fertilizer.FertilizerGrade.ADVANCED))
            .lang("Advanced Yield Booster")
            .register();
    public static final ItemEntry<Fertilizer> ADVANCED_ACCELERATED_FERTILIZER = REGISTRATE
            .item("advanced_accelerated_fertilizer", (p)-> new Fertilizer(new Properties(), Fertilizer.FertilizerType.ACCELERATED, Fertilizer.FertilizerGrade.ADVANCED))
            .lang("Advanced Growth Accelerater")
            .register();
    public static final ItemEntry<Fertilizer> ADVANCED_PRESERVED_FERTILIZER = REGISTRATE
            .item("advanced_preserved_fertilizer", (p)-> new Fertilizer(new Properties(), Fertilizer.FertilizerType.PRESERVED, Fertilizer.FertilizerGrade.ADVANCED))
            .lang("Rubber Mulch")
            .register();
    public static final ItemEntry<Fertilizer> ULTIMATE_INCREASING_FERTILIZER = REGISTRATE
            .item("ultimate_increasing_fertilizer", (p)-> new Fertilizer(new Properties(), Fertilizer.FertilizerType.INCREASING, Fertilizer.FertilizerGrade.ULTIMATE))
            .lang("Ultimate Yield Booster")
            .register();
    public static final ItemEntry<Fertilizer> ULTIMATE_ACCELERATED_FERTILIZER = REGISTRATE
            .item("ultimate_accelerated_fertilizer", (p)-> new Fertilizer(new Properties(), Fertilizer.FertilizerType.ACCELERATED, Fertilizer.FertilizerGrade.ULTIMATE))
            .lang("Ultimate Growth Accelerater")
            .register();
    public static final ItemEntry<Fertilizer> ULTIMATE_PRESERVED_FERTILIZER = REGISTRATE
            .item("ultimate_preserved_fertilizer", (p)-> new Fertilizer(new Properties(), Fertilizer.FertilizerType.PRESERVED, Fertilizer.FertilizerGrade.ULTIMATE))
            .lang("Ultimate Mulch")
            .register();
    /*
    antifreeze.png
cable.png
deflection_coil.png
engine_oil.png
ferrocerium_fire_starter.png
insulator.png
iron_fence_remains.png
iron_parts.png
iron_plating.png
iron_truss_remains.png
lead_acid_battery.png
moly_lubricant.png
rust_remover.png
silicone_grease.png
stator.png
thinner.png
     */
    // add these as simple taggedIngredient, with the tag FHTags.GARBAGE.tag
    public static final ItemEntry<Item> ANTIFREEZE =
            taggedIngredient("antifreeze",
                    FHTags.Items.GARBAGE.tag);
    public static final ItemEntry<Item> CABLE =
            taggedIngredient("cable",
                    FHTags.Items.GARBAGE.tag,
                    FHTags.Items.IGNITION_METAL.tag);
    public static final ItemEntry<Item> DEFLECTION_COIL =
            taggedIngredient("deflection_coil",
                    FHTags.Items.GARBAGE.tag,
                    FHTags.Items.IGNITION_METAL.tag);
    public static final ItemEntry<Item> ENGINE_OIL =
            taggedIngredient("engine_oil",
                    FHTags.Items.GARBAGE.tag);
    public static final ItemEntry<Item> FERROCERIUM_FIRE_STARTER =
            taggedIngredient("ferrocerium_fire_starter",
                    FHTags.Items.GARBAGE.tag,
                    FHTags.Items.IGNITION_METAL.tag);
    public static final ItemEntry<Item> INSULATOR =
            taggedIngredient("insulator",
                    FHTags.Items.GARBAGE.tag,
                    FHTags.Items.IGNITION_METAL.tag);
    public static final ItemEntry<Item> IRON_FENCE_REMAINS =
            taggedIngredient("iron_fence_remains",
                    FHTags.Items.GARBAGE.tag,
                    FHTags.Items.IGNITION_METAL.tag);
    public static final ItemEntry<Item> IRON_PARTS =
            taggedIngredient("iron_parts",
                    FHTags.Items.GARBAGE.tag,
                    FHTags.Items.IGNITION_METAL.tag);
    public static final ItemEntry<Item> IRON_PLATING =
            taggedIngredient("iron_plating",
                    FHTags.Items.GARBAGE.tag,
                    FHTags.Items.IGNITION_METAL.tag);
    public static final ItemEntry<Item> IRON_TRUSS_REMAINS =
            taggedIngredient("iron_truss_remains",
                    FHTags.Items.GARBAGE.tag,
                    FHTags.Items.IGNITION_METAL.tag);
    public static final ItemEntry<Item> LEAD_ACID_BATTERY =
            taggedIngredient("lead_acid_battery", FHTags.Items.GARBAGE.tag);
    public static final ItemEntry<Item> MOLY_LUBRICANT =
            taggedIngredient("moly_lubricant", FHTags.Items.GARBAGE.tag);
    public static final ItemEntry<Item> RUST_REMOVER =
            taggedIngredient("rust_remover", FHTags.Items.GARBAGE.tag);
    public static final ItemEntry<Item> SILICONE_GREASE =
            taggedIngredient("silicone_grease", FHTags.Items.GARBAGE.tag);
    public static final ItemEntry<Item> STATOR =
            taggedIngredient("stator", FHTags.Items.GARBAGE.tag);
    public static final ItemEntry<Item> THINNER =
            taggedIngredient("thinner", FHTags.Items.GARBAGE.tag);

    static {
        REGISTRATE.setCreativeTab(FHTabs.INGREDIENTS);
    }

    // ice_chips
    public static final ItemEntry<FHSnowballItem> ICE_CHIP =
            REGISTRATE.item("ice_chip", FHSnowballItem::new)
                    .tag(forgeItemTag("raw_materials/ice"))
                    .register();
    // Soil drops
    public static final ItemEntry<Item> PEAT =
            taggedIngredient("peat",
                    forgeItemTag("raw_materials"),
                    forgeItemTag("raw_materials/peat"),
                    ItemTags.create(new ResourceLocation("caupona","fuel/fossil")));
    public static final ItemEntry<Item> KAOLIN =
            taggedIngredient("kaolin",
                    forgeItemTag("raw_materials"),
                    forgeItemTag("raw_materials/kaolin"));
    public static final ItemEntry<Item> BAUXITE =
            taggedIngredient("bauxite",
                    forgeItemTag("raw_materials"),
                    forgeItemTag("raw_materials/bauxite")
            );
    public static final ItemEntry<Item> ROTTEN_WOOD =
            ingredient("rotten_wood");
    public static final ItemEntry<Item> CRUSHED_RAW_BAUXITE =
            taggedIngredient("crushed_raw_bauxite",
                    forgeItemTag("crushed_raw_materials"),
                    forgeItemTag("crushed_raw_materials/bauxite"),
                    FHTags.Items.CRUSHED_RAW_MATERIALS.tag);
    public static final ItemEntry<Item> CRUSHED_RAW_KAOLIN =
            taggedIngredient("crushed_raw_kaolin",
                    forgeItemTag("crushed_raw_materials"),
                    forgeItemTag("crushed_raw_materials/kaolin"),
                    FHTags.Items.CRUSHED_RAW_MATERIALS.tag);
    public static final ItemEntry<Item> KAOLIN_DUST =
            taggedIngredient("kaolin_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/kaolin"));
    public static final ItemEntry<Item> BAUXITE_DUST =
            taggedIngredient("bauxite_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/bauxite"));

    // Redo condensed balls
    public static final ItemEntry<FHSnowballItem> CONDENSED_BALL_IRON_ORE =
            REGISTRATE.item("condensed_ball_iron_ore", FHSnowballItem::new)
                    .tag(FHTags.Items.CONDENSED_BALLS.tag)
                    .lang("Iron Aeroslit Ball")
                    .register();
    public static final ItemEntry<FHSnowballItem> CONDENSED_BALL_COPPER_ORE =
            REGISTRATE.item("condensed_ball_copper_ore", FHSnowballItem::new)
                    .tag(FHTags.Items.CONDENSED_BALLS.tag)
                    .lang("Copper Aeroslit Ball")
                    .register();
    public static final ItemEntry<FHSnowballItem> CONDENSED_BALL_GOLD_ORE =
            REGISTRATE.item("condensed_ball_gold_ore", FHSnowballItem::new)
                    .tag(FHTags.Items.CONDENSED_BALLS.tag)
                    .lang("Gold Aeroslit Ball")
                    .register();
    public static final ItemEntry<FHSnowballItem> CONDENSED_BALL_ZINC_ORE =
            REGISTRATE.item("condensed_ball_zinc_ore", FHSnowballItem::new)
                    .tag(FHTags.Items.CONDENSED_BALLS.tag)
                    .lang("Zinc Aeroslit Ball")
                    .register();
    public static final ItemEntry<FHSnowballItem> CONDENSED_BALL_SILVER_ORE =
            REGISTRATE.item("condensed_ball_silver_ore", FHSnowballItem::new)
                    .tag(FHTags.Items.CONDENSED_BALLS.tag)
                    .lang("Silver Aeroslit Ball")
                    .register();
    public static final ItemEntry<FHSnowballItem> CONDENSED_BALL_TIN_ORE =
            REGISTRATE.item("condensed_ball_tin_ore", FHSnowballItem::new)
                    .tag(FHTags.Items.CONDENSED_BALLS.tag)
                    .lang("Tin Aeroslit Ball")
                    .register();
    public static final ItemEntry<FHSnowballItem> CONDENSED_BALL_PYRITE_ORE =
            REGISTRATE.item("condensed_ball_pyrite_ore", FHSnowballItem::new)
                    .tag(FHTags.Items.CONDENSED_BALLS.tag)
                    .lang("Pyrite Aeroslit Ball")
                    .register();
    public static final ItemEntry<FHSnowballItem> CONDENSED_BALL_NICKEL_ORE =
            REGISTRATE.item("condensed_ball_nickel_ore", FHSnowballItem::new)
                    .tag(FHTags.Items.CONDENSED_BALLS.tag)
                    .lang("Nickel Aeroslit Ball")
                    .register();
    public static final ItemEntry<FHSnowballItem> CONDENSED_BALL_LEAD_ORE =
            REGISTRATE.item("condensed_ball_lead_ore", FHSnowballItem::new)
                    .tag(FHTags.Items.CONDENSED_BALLS.tag)
                    .lang("Lead Aeroslit Ball")
                    .register();

    // Slurry
    public static final ItemEntry<Item> IRON_SLURRY =
            taggedIngredient("iron_slurry", FHTags.Items.SLURRY.tag);
    public static final ItemEntry<Item> COPPER_SLURRY =
            taggedIngredient("copper_slurry", FHTags.Items.SLURRY.tag);
    public static final ItemEntry<Item> GOLD_SLURRY =
            taggedIngredient("gold_slurry", FHTags.Items.SLURRY.tag);
    public static final ItemEntry<Item> ZINC_SLURRY =
            taggedIngredient("zinc_slurry", FHTags.Items.SLURRY.tag);
    public static final ItemEntry<Item> SILVER_SLURRY =
            taggedIngredient("silver_slurry", FHTags.Items.SLURRY.tag);
    public static final ItemEntry<Item> TIN_SLURRY =
            taggedIngredient("tin_slurry", FHTags.Items.SLURRY.tag);
    public static final ItemEntry<Item> PYRITE_SLURRY =
            taggedIngredient("pyrite_slurry", FHTags.Items.SLURRY.tag);
    public static final ItemEntry<Item> NICKEL_SLURRY =
            taggedIngredient("nickel_slurry", FHTags.Items.SLURRY.tag);
    public static final ItemEntry<Item> LEAD_SLURRY =
            taggedIngredient("lead_slurry", FHTags.Items.SLURRY.tag);

    public static final ItemEntry<Item> SALTPETER_DUST = taggedIngredient("saltpeter_dust", forgeItemTag("dusts/saltpeter"), forgeItemTag("dusts"));
    public static final ItemEntry<Item> SALTPETER_SOIL = taggedIngredient("saltpeter_soil");

    // Crushed ores
    public static final ItemEntry<Item> CRUSHED_RAW_TIN =
            taggedIngredient("crushed_raw_tin",
                    forgeItemTag("crushed_raw_materials"),
                    forgeItemTag("crushed_raw_materials/tin"),
                    FHTags.Items.CRUSHED_RAW_MATERIALS.tag);
    public static final ItemEntry<Item> CRUSHED_RAW_PYRITE =
            taggedIngredient("crushed_raw_pyrite",
                    forgeItemTag("crushed_raw_materials"),
                    forgeItemTag("crushed_raw_materials/pyrite"),
                    FHTags.Items.CRUSHED_RAW_MATERIALS.tag);
    public static final ItemEntry<Item> CRUSHED_RAW_HALITE =
            taggedIngredient("crushed_raw_halite",
                    forgeItemTag("crushed_raw_materials"),
                    forgeItemTag("crushed_raw_materials/halite"),
                    FHTags.Items.CRUSHED_RAW_MATERIALS.tag);
    public static final ItemEntry<Item> CRUSHED_RAW_SYLVITE =
            taggedIngredient("crushed_raw_sylvite",
                    forgeItemTag("crushed_raw_materials"),
                    forgeItemTag("crushed_raw_materials/sylvite"),
                    FHTags.Items.CRUSHED_RAW_MATERIALS.tag);
    public static final ItemEntry<Item> CRUSHED_RAW_MAGNESITE =
            taggedIngredient("crushed_raw_magnesite",
                    forgeItemTag("crushed_raw_materials"),
                    forgeItemTag("crushed_raw_materials/magnesite"),
                    FHTags.Items.CRUSHED_RAW_MATERIALS.tag);

    // Raw ores
    public static final ItemEntry<Item> RAW_TIN =
            taggedIngredient("raw_tin",
                    forgeItemTag("raw_materials/tin"),
                    forgeItemTag("raw_materials"));
    public static final ItemEntry<Item> RAW_PYRITE =
            taggedIngredient("raw_pyrite",
                    forgeItemTag("raw_materials/pyrite"),
                    forgeItemTag("raw_materials"),
                    FHTags.Items.IGNITION_METAL.tag);
    public static final ItemEntry<Item> RAW_HALITE =
            taggedIngredient("raw_halite",
                    forgeItemTag("raw_materials/halite"),
                    forgeItemTag("raw_materials/salt"),
                    forgeItemTag("raw_materials"));
    public static final ItemEntry<Item> RAW_SYLVITE =
            taggedIngredient("raw_sylvite",
                    forgeItemTag("raw_materials/sylvite"),
                    forgeItemTag("raw_materials/potash"),
                    forgeItemTag("raw_materials"));
    public static final ItemEntry<Item> RAW_MAGNESITE =
            taggedIngredient("raw_magnesite",
                    forgeItemTag("raw_materials/magnesite"),
                    forgeItemTag("raw_materials/magnesium"),
                    forgeItemTag("raw_materials"));
    public static final ItemEntry<Item> RAW_PYROLUSITE = REGISTRATE.item("raw_pyrolusite", Item::new)
            .tag(forgeItemTag("raw_materials/pyrolusite"), forgeItemTag("raw_materials"))
            .model(FHBlockStateGen.existingItemModel())
            .lang("Raw Pyrolusite")
            .register();

    public static final ItemEntry<Item> GLOWSTONE_SHARD = REGISTRATE.item("glowstone_shard", Item::new)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Glowstone Crystal Shard")
            .register();

    // MATERIALS

    /*
    copper
    aluminum
    steel
    electrum
    constantan
    iron
    cast_iron
    brass
    duralumin
    gold
    silver
    nickel
    lead
    titanium
    bronze
    invar
    tungsten_steel
    zinc
    tin
    magnesium
    tungsten
     */

    // Dusts
    public static final ItemEntry<Item> COPPER_DUST =
            taggedIngredient("copper_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/copper")
            );
    public static final ItemEntry<Item> ALUMINUM_DUST =
            taggedIngredient("aluminum_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/aluminum")
            );
//    public static final ItemEntry<Item> STEEL_DUST =
//            taggedIngredient("steel_dust",
//                    forgeItemTag("dusts"),
//                    forgeItemTag("dusts/steel")
//            );
//    public static final ItemEntry<Item> ELECTRUM_DUST =
//            taggedIngredient("electrum_dust",
//                    forgeItemTag("dusts"),
//                    forgeItemTag("dusts/electrum")
//            );
//    public static final ItemEntry<Item> CONSTANTAN_DUST =
//            taggedIngredient("constantan_dust",
//                    forgeItemTag("dusts"),
//                    forgeItemTag("dusts/constantan")
//            );
//    public static final ItemEntry<Item> IRON_DUST =
//            taggedIngredient("iron_dust",
//                    forgeItemTag("dusts"),
//                    forgeItemTag("dusts/iron")
//            );
//    public static final ItemEntry<Item> CAST_IRON_DUST =
//            taggedIngredient("cast_iron_dust",
//                    forgeItemTag("dusts"),
//                    forgeItemTag("dusts/cast_iron")
//            );
//    public static final ItemEntry<Item> BRASS_DUST =
//            taggedIngredient("brass_dust",
//                    forgeItemTag("dusts"),
//                    forgeItemTag("dusts/brass")
//            );
    public static final ItemEntry<Item> DURALUMIN_DUST =
            taggedIngredient("duralumin_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/duralumin")
            );
    public static final ItemEntry<Item> GOLD_DUST =
            taggedIngredient("gold_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/gold")
            );
    public static final ItemEntry<Item> SILVER_DUST =
            taggedIngredient("silver_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/silver")
            );
    public static final ItemEntry<Item> NICKEL_DUST =
            taggedIngredient("nickel_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/nickel")
            );
    public static final ItemEntry<Item> LEAD_DUST =
            taggedIngredient("lead_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/lead")
            );
    public static final ItemEntry<Item> TITANIUM_DUST =
            taggedIngredient("titanium_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/titanium")
            );
//    public static final ItemEntry<Item> BRONZE_DUST =
//            taggedIngredient("bronze_dust",
//                    forgeItemTag("dusts"),
//                    forgeItemTag("dusts/bronze")
//            );
//    public static final ItemEntry<Item> INVAR_DUST =
//            taggedIngredient("invar_dust",
//                    forgeItemTag("dusts"),
//                    forgeItemTag("dusts/invar")
//            );
//    public static final ItemEntry<Item> TUNGSTEN_STEEL_DUST =
//            taggedIngredient("tungsten_steel_dust",
//                    forgeItemTag("dusts"),
//                    forgeItemTag("dusts/tungsten_steel")
//            );
    public static final ItemEntry<Item> ZINC_DUST =
            taggedIngredient("zinc_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/zinc")
            );
    public static final ItemEntry<Item> TIN_DUST =
            taggedIngredient("tin_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/tin")
            );
    public static final ItemEntry<Item> MAGNESIUM_DUST =
            taggedIngredient("magnesium_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/magnesium")
            );
    public static final ItemEntry<Item> TUNGSTEN_DUST =
            taggedIngredient("tungsten_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/tungsten")
            );

    // Ingots
//    public static final ItemEntry<Item> COPPER_INGOT =
//            taggedIngredient("copper_ingot",
//                    forgeItemTag("ingots"),
//                    forgeItemTag("ingots/copper")
//            );
    public static final ItemEntry<Item> ALUMINUM_INGOT =
            taggedIngredient("aluminum_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/aluminum")
            );
    public static final ItemEntry<Item> STEEL_INGOT =
            taggedIngredient("steel_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/steel"),
                    FHTags.Items.IGNITION_METAL.tag
            );
    public static final ItemEntry<Item> ELECTRUM_INGOT =
            taggedIngredient("electrum_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/electrum")
            );
    public static final ItemEntry<Item> CONSTANTAN_INGOT =
            taggedIngredient("constantan_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/constantan")
            );
//    public static final ItemEntry<Item> IRON_INGOT =
//            taggedIngredient("iron_ingot",
//                    forgeItemTag("ingots"),
//                    forgeItemTag("ingots/iron")
//            );
    public static final ItemEntry<Item> CAST_IRON_INGOT =
            taggedIngredient("cast_iron_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/cast_iron"),
                    FHTags.Items.IGNITION_METAL.tag
            );
//    public static final ItemEntry<Item> BRASS_INGOT =
//            taggedIngredient("brass_ingot",
//                    forgeItemTag("ingots"),
//                    forgeItemTag("ingots/brass")
//            );
    public static final ItemEntry<Item> DURALUMIN_INGOT =
            taggedIngredient("duralumin_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/duralumin"),
                    FHTags.Items.IGNITION_METAL.tag
            );
//    public static final ItemEntry<Item> GOLD_INGOT =
//            taggedIngredient("gold_ingot",
//                    forgeItemTag("ingots"),
//                    forgeItemTag("ingots/gold")
//            );
    public static final ItemEntry<Item> SILVER_INGOT =
            taggedIngredient("silver_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/silver")
            );
    public static final ItemEntry<Item> NICKEL_INGOT =
            taggedIngredient("nickel_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/nickel")
            );
    public static final ItemEntry<Item> LEAD_INGOT =
            taggedIngredient("lead_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/lead"),
                    forgeItemTag("ingots/battery_alloy")
            );
    public static final ItemEntry<Item> TITANIUM_INGOT =
            taggedIngredient("titanium_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/titanium")
            );
    public static final ItemEntry<Item> BRONZE_INGOT =
            taggedIngredient("bronze_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/bronze")
            );
    public static final ItemEntry<Item> INVAR_INGOT =
            taggedIngredient("invar_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/invar")
            );
    public static final ItemEntry<Item> TUNGSTEN_STEEL_INGOT =
            taggedIngredient("tungsten_steel_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/tungsten_steel")
            );
//    public static final ItemEntry<Item> ZINC_INGOT =
//            taggedIngredient("zinc_ingot",
//                    forgeItemTag("ingots"),
//                    forgeItemTag("ingots/zinc")
//            );
    public static final ItemEntry<Item> TIN_INGOT =
            taggedIngredient("tin_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/tin")
            );
    public static final ItemEntry<Item> MAGNESIUM_INGOT =
            taggedIngredient("magnesium_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/magnesium"),
                    FHTags.Items.IGNITION_METAL.tag
            );
    public static final ItemEntry<Item> TUNGSTEN_INGOT =
            taggedIngredient("tungsten_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/tungsten")
            );

    // Nuggets
//    public static final ItemEntry<Item> COPPER_NUGGET =
//            taggedIngredient("copper_nugget",
//                    forgeItemTag("nuggets"),
//                    forgeItemTag("nuggets/copper")
//            );
    public static final ItemEntry<Item> ALUMINUM_NUGGET =
            taggedIngredient("aluminum_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/aluminum")
            );
    public static final ItemEntry<Item> STEEL_NUGGET =
            taggedIngredient("steel_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/steel"),
                    FHTags.Items.IGNITION_METAL.tag
            );
    public static final ItemEntry<Item> ELECTRUM_NUGGET =
            taggedIngredient("electrum_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/electrum")
            );
    public static final ItemEntry<Item> CONSTANTAN_NUGGET =
            taggedIngredient("constantan_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/constantan")
            );
//    public static final ItemEntry<Item> IRON_NUGGET =
//            taggedIngredient("iron_nugget",
//                    forgeItemTag("nuggets"),
//                    forgeItemTag("nuggets/iron")
//            );
    public static final ItemEntry<Item> CAST_IRON_NUGGET =
            taggedIngredient("cast_iron_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/cast_iron"),
                    FHTags.Items.IGNITION_METAL.tag
            );
//    public static final ItemEntry<Item> BRASS_NUGGET =
//            taggedIngredient("brass_nugget",
//                    forgeItemTag("nuggets"),
//                    forgeItemTag("nuggets/brass")
//            );
    public static final ItemEntry<Item> DURALUMIN_NUGGET =
            taggedIngredient("duralumin_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/duralumin"),
                    FHTags.Items.IGNITION_METAL.tag
            );
//    public static final ItemEntry<Item> GOLD_NUGGET =
//            taggedIngredient("gold_nugget",
//                    forgeItemTag("nuggets"),
//                    forgeItemTag("nuggets/gold")
//            );
    public static final ItemEntry<Item> SILVER_NUGGET =
            taggedIngredient("silver_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/silver")
            );
    public static final ItemEntry<Item> NICKEL_NUGGET =
            taggedIngredient("nickel_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/nickel")
            );
    public static final ItemEntry<Item> LEAD_NUGGET =
            taggedIngredient("lead_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/lead")
            );
    public static final ItemEntry<Item> TITANIUM_NUGGET =
            taggedIngredient("titanium_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/titanium")
            );
    public static final ItemEntry<Item> BRONZE_NUGGET =
            taggedIngredient("bronze_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/bronze")
            );
    public static final ItemEntry<Item> INVAR_NUGGET =
            taggedIngredient("invar_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/invar")
            );
    public static final ItemEntry<Item> TUNGSTEN_STEEL_NUGGET =
            taggedIngredient("tungsten_steel_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/tungsten_steel")
            );
//    public static final ItemEntry<Item> ZINC_NUGGET =
//            taggedIngredient("zinc_nugget",
//                    forgeItemTag("nuggets"),
//                    forgeItemTag("nuggets/zinc")
//            );
    public static final ItemEntry<Item> TIN_NUGGET =
            taggedIngredient("tin_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/tin")
            );
    public static final ItemEntry<Item> MAGNESIUM_NUGGET =
            taggedIngredient("magnesium_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/magnesium"),
                    FHTags.Items.IGNITION_METAL.tag
            );
    public static final ItemEntry<Item> TUNGSTEN_NUGGET =
            taggedIngredient("tungsten_nugget",
                    forgeItemTag("nuggets"),
                    forgeItemTag("nuggets/tungsten")
            );

    // Sheets
//    public static final ItemEntry<Item> COPPER_SHEET =
//            taggedIngredient("copper_sheet",
//                    forgeItemTag("sheets"),
//                    forgeItemTag("plates"),
//                    forgeItemTag("sheets/copper"),
//                    forgeItemTag("plates/copper")
//            );
    public static final ItemEntry<Item> ALUMINUM_SHEET =
            taggedIngredient("aluminum_sheet",
                    forgeItemTag("sheets"),
                    forgeItemTag("plates"),
                    forgeItemTag("sheets/aluminum"),
                    forgeItemTag("plates/aluminum")
            );
    public static final ItemEntry<Item> STEEL_SHEET =
            taggedIngredient("steel_sheet",
                    forgeItemTag("sheets"),
                    forgeItemTag("plates"),
                    forgeItemTag("sheets/steel"),
                    forgeItemTag("plates/steel")
            );
    public static final ItemEntry<Item> ELECTRUM_SHEET =
            taggedIngredient("electrum_sheet",
                    forgeItemTag("sheets"),
                    forgeItemTag("plates"),
                    forgeItemTag("sheets/electrum"),
                    forgeItemTag("plates/electrum")
            );
    public static final ItemEntry<Item> CONSTANTAN_SHEET =
            taggedIngredient("constantan_sheet",
                    forgeItemTag("sheets"),
                    forgeItemTag("plates"),
                    forgeItemTag("sheets/constantan"),
                    forgeItemTag("plates/constantan")
            );
//    public static final ItemEntry<Item> IRON_SHEET =
//            taggedIngredient("iron_sheet",
//                    forgeItemTag("sheets"),
//                    forgeItemTag("plates"),
//                    forgeItemTag("sheets/iron"),
//                    forgeItemTag("plates/iron")
//            );
    public static final ItemEntry<Item> CAST_IRON_SHEET =
            taggedIngredient("cast_iron_sheet",
                    forgeItemTag("sheets"),
                    forgeItemTag("plates"),
                    forgeItemTag("sheets/cast_iron"),
                    forgeItemTag("plates/cast_iron")
            );
//    public static final ItemEntry<Item> BRASS_SHEET =
//            taggedIngredient("brass_sheet",
//                    forgeItemTag("sheets"),
//                    forgeItemTag("plates"),
//                    forgeItemTag("sheets/brass"),
//                    forgeItemTag("plates/brass")
//            );
    public static final ItemEntry<Item> DURALUMIN_SHEET =
            taggedIngredient("duralumin_sheet",
                    forgeItemTag("sheets"),
                    forgeItemTag("plates"),
                    forgeItemTag("sheets/duralumin"),
                    forgeItemTag("plates/duralumin")
            );
//    public static final ItemEntry<Item> GOLD_SHEET =
//            taggedIngredient("gold_sheet",
//                    forgeItemTag("sheets"),
//                    forgeItemTag("plates"),
//                    forgeItemTag("sheets/gold"),
//                    forgeItemTag("plates/gold")
//            );
    public static final ItemEntry<Item> SILVER_SHEET =
            taggedIngredient("silver_sheet",
                    forgeItemTag("sheets"),
                    forgeItemTag("plates"),
                    forgeItemTag("sheets/silver"),
                    forgeItemTag("plates/silver")
            );
    public static final ItemEntry<Item> NICKEL_SHEET =
            taggedIngredient("nickel_sheet",
                    forgeItemTag("sheets"),
                    forgeItemTag("plates"),
                    forgeItemTag("sheets/nickel"),
                    forgeItemTag("plates/nickel")
            );
    public static final ItemEntry<Item> LEAD_SHEET =
            taggedIngredient("lead_sheet",
                    forgeItemTag("sheets"),
                    forgeItemTag("plates"),
                    forgeItemTag("sheets/lead"),
                    forgeItemTag("plates/lead"),
                    forgeItemTag("sheets/battery_alloy"),
                    forgeItemTag("plates/battery_alloy")
            );
    public static final ItemEntry<Item> TITANIUM_SHEET =
            taggedIngredient("titanium_sheet",
                    forgeItemTag("sheets"),
                    forgeItemTag("plates"),
                    forgeItemTag("sheets/titanium"),
                    forgeItemTag("plates/titanium")
            );
    public static final ItemEntry<Item> BRONZE_SHEET =
            taggedIngredient("bronze_sheet",
                    forgeItemTag("sheets"),
                    forgeItemTag("plates"),
                    forgeItemTag("sheets/bronze"),
                    forgeItemTag("plates/bronze")
            );
    public static final ItemEntry<Item> INVAR_SHEET =
            taggedIngredient("invar_sheet",
                    forgeItemTag("sheets"),
                    forgeItemTag("plates"),
                    forgeItemTag("sheets/invar"),
                    forgeItemTag("plates/invar")
            );
    public static final ItemEntry<Item> TUNGSTEN_STEEL_SHEET =
            taggedIngredient("tungsten_steel_sheet",
                    forgeItemTag("sheets"),
                    forgeItemTag("plates"),
                    forgeItemTag("sheets/tungsten_steel"),
                    forgeItemTag("plates/tungsten_steel")
            );

    // Rods
    public static final ItemEntry<Item> COPPER_ROD =
            taggedIngredient("copper_rod",
                    forgeItemTag("rods"),
                    forgeItemTag("rods/copper")
            );
    public static final ItemEntry<Item> ALUMINUM_ROD =
            taggedIngredient("aluminum_rod",
                    forgeItemTag("rods"),
                    forgeItemTag("rods/aluminum")
            );
    public static final ItemEntry<Item> STEEL_ROD =
            taggedIngredient("steel_rod",
                    forgeItemTag("rods"),
                    forgeItemTag("rods/steel"),
                    FHTags.Items.IGNITION_METAL.tag
            );
    public static final ItemEntry<Item> ELECTRUM_ROD =
            taggedIngredient("electrum_rod",
                    forgeItemTag("rods"),
                    forgeItemTag("rods/electrum")
            );
    public static final ItemEntry<Item> CONSTANTAN_ROD =
            taggedIngredient("constantan_rod",
                    forgeItemTag("rods"),
                    forgeItemTag("rods/constantan")
            );
    public static final ItemEntry<Item> IRON_ROD =
            taggedIngredient("iron_rod",
                    forgeItemTag("rods"),
                    forgeItemTag("rods/iron"),
                    FHTags.Items.IGNITION_METAL.tag
            );
    public static final ItemEntry<Item> CAST_IRON_ROD =
            taggedIngredient("cast_iron_rod",
                    forgeItemTag("rods"),
                    forgeItemTag("rods/cast_iron"),
                    FHTags.Items.IGNITION_METAL.tag
            );

    // Wires
    public static final ItemEntry<Item> COPPER_WIRE =
            taggedIngredient("copper_wire",
                    forgeItemTag("wires"),
                    forgeItemTag("wires/copper")
            );
    public static final ItemEntry<Item> ALUMINUM_WIRE =
            taggedIngredient("aluminum_wire",
                    forgeItemTag("wires"),
                    forgeItemTag("wires/aluminum")
            );
    public static final ItemEntry<Item> STEEL_WIRE =
            taggedIngredient("steel_wire",
                    forgeItemTag("wires"),
                    forgeItemTag("wires/steel")
            );
    public static final ItemEntry<Item> ELECTRUM_WIRE =
            taggedIngredient("electrum_wire",
                    forgeItemTag("wires"),
                    forgeItemTag("wires/electrum")
            );
    public static final ItemEntry<Item> CONSTANTAN_WIRE =
            taggedIngredient("constantan_wire",
                    forgeItemTag("wires"),
                    forgeItemTag("wires/constantan")
            );

    // Rusted ingots
    public static final ItemEntry<Item> RUSTED_IRON_INGOT = REGISTRATE
            .item("rusted_iron_ingot", Item::new)
            .tag(forgeItemTag("ingots"), forgeItemTag("ingots/rusted_iron"), FHTags.Items.IGNITION_METAL.tag)
            .onRegisterAfter(Registries.ITEM, v -> ItemDescription.useKey(v, "item.frostedheart.rusted_metal"))
            .register();
    public static final ItemEntry<Item> RUSTED_COPPER_INGOT = REGISTRATE
            .item("rusted_copper_ingot", Item::new)
            .tag(forgeItemTag("ingots"), forgeItemTag("ingots/rusted_copper"))
            .onRegisterAfter(Registries.ITEM, v -> ItemDescription.useKey(v, "item.frostedheart.rusted_metal"))
            .register();
    public static final ItemEntry<Item> GRAY_TIN_INGOT = REGISTRATE
            .item("gray_tin_ingot", Item::new)
            .tag(forgeItemTag("ingots"), forgeItemTag("ingots/gray_tin"))
            .onRegisterAfter(Registries.ITEM, v -> ItemDescription.useKey(v, "item.frostedheart.rusted_metal"))
            .register();

    public static final ItemEntry<Item> RUSTED_IRON_NUGGET = REGISTRATE
            .item("rusted_iron_nugget", Item::new)
            .tag(forgeItemTag("nuggets"), forgeItemTag("nuggets/rusted_iron"))
            .onRegisterAfter(Registries.ITEM, v -> ItemDescription.useKey(v, "item.frostedheart.rusted_metal"))
            .register();
    public static final ItemEntry<Item> RUSTED_COPPER_NUGGET = REGISTRATE
            .item("rusted_copper_nugget", Item::new)
            .tag(forgeItemTag("nuggets"), forgeItemTag("nuggets/rusted_copper"))
            .onRegisterAfter(Registries.ITEM, v -> ItemDescription.useKey(v, "item.frostedheart.rusted_metal"))
            .register();
    public static final ItemEntry<Item> GRAY_TIN_NUGGET = REGISTRATE
            .item("gray_tin_nugget", Item::new)
            .tag(forgeItemTag("nuggets"), forgeItemTag("nuggets/gray_tin"))
            .onRegisterAfter(Registries.ITEM, v -> ItemDescription.useKey(v, "item.frostedheart.rusted_metal"))
            .register();

    // Slags
    public static final ItemEntry<Item> IRON_SLAG =
            taggedIngredient("iron_slag",
                    forgeItemTag("slags"),
                    forgeItemTag("slags/iron")
            );
    public static final ItemEntry<Item> NICKEL_MATTE =
            taggedIngredient("nickel_matte",
                    forgeItemTag("slags"),
                    forgeItemTag("slags/nickel")
            );

    // Chemicals
    public static final ItemEntry<Item> COPPER_OXIDE_DUST =
            taggedIngredient("copper_oxide_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/copper_oxide")
            );
    public static final ItemEntry<Item> ZINC_OXIDE_DUST =
            taggedIngredient("zinc_oxide_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/zinc_oxide")
            );
    public static final ItemEntry<Item> ALUMINA_DUST =
            taggedIngredient("alumina_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/alumina")
            );
    public static final ItemEntry<Item> MAGNESIA_DUST =
            taggedIngredient("magnesia_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/magnesia")
            );
    public static final ItemEntry<Item> LEAD_OXIDE_DUST =
            taggedIngredient("lead_oxide_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/lead_oxide")
            );
    public static final ItemEntry<Item> ALUMINIUM_HYDROXIDE_DUST =
            taggedIngredient("aluminium_hydroxide_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/aluminium_hydroxide"),
                    forgeItemTag("dusts/aluminum_hydroxide")
            );
    public static final ItemEntry<Item> SODIUM_HYDROXIDE_DUST =
            taggedIngredient("sodium_hydroxide_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/sodium_hydroxide")
            );
    public static final ItemEntry<Item> SODIUM_SULFIDE_DUST =
            taggedIngredient("sodium_sulfide_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/sodium_sulfide")
            );
    public static final ItemEntry<Item> SODIUM_CHLORIDE_DUST =
            taggedIngredient("sodium_chloride_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/sodium_chloride")
            );
    public static final ItemEntry<Item> CRYOLITE_DUST =
            taggedIngredient("cryolite_dust",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/cryolite")
            );

    // Misc
    public static final ItemEntry<Item> MORTAR =
            ingredient("mortar");
    public static final ItemEntry<Item> VULCANIZED_RUBBER =
            taggedIngredient("vulcanized_rubber",
                    forgeItemTag("rubber")
            );
    public static final ItemEntry<Item> PULP =
            ingredient("pulp");
    public static final ItemEntry<Item> FIRE_CLAY_BALL =
            ingredient("fire_clay_ball");
    public static final ItemEntry<Item> HIGH_REFRACTORY_BRICK =
            ingredient("high_refractory_brick");
    public static final ItemEntry<Item> LICHEN_POWDER = REGISTRATE
            .item("lichen_powder", Item::new)
            .tag(CPTags.Items.VEGETABLES)
            .properties(p -> p.food(new FoodProperties.Builder().nutrition(2).saturationMod(0.3F)
                    .effect(() -> new MobEffectInstance(MobEffects.HUNGER, 300), 0.8F)
                    .build()))
            .register();
    public static final ItemEntry<Item> RAW_LICHEN_POWDER = REGISTRATE
            .item("raw_lichen_powder", Item::new)
            .tag(CPTags.Items.VEGETABLES)
            .properties(p -> p.food(new FoodProperties.Builder().nutrition(1).saturationMod(0.3F)
                    .effect(() -> new MobEffectInstance(MobEffects.HUNGER, 300), 0.8F)
                    .effect(() -> new MobEffectInstance(MobEffects.POISON, 100), 0.3F)
                    .build()))
            .register();
    public static final ItemEntry<Item> ROASTED_LICHEN_POWDER = REGISTRATE
            .item("roasted_lichen_powder", Item::new)
            .tag(CPTags.Items.VEGETABLES)
            .properties(p -> p.food(new FoodProperties.Builder().nutrition(3).saturationMod(0.3F).build()))
            .register();
    public static final ItemEntry<Item> ROASTED_RAW_LICHEN_POWDER = REGISTRATE
            .item("roasted_raw_lichen_powder", Item::new)
            .tag(CPTags.Items.VEGETABLES)
            .properties(p -> p.food(new FoodProperties.Builder().nutrition(1).saturationMod(0.3F)
                    .effect(() -> new MobEffectInstance(MobEffects.POISON, 100), 0.2F)
                    .build()))
            .register();
    public static final ItemEntry<Item> SAWDUST =
            taggedIngredient("sawdust",
                    forgeItemTag("dusts/wooden"),
                    forgeItemTag("dusts/wood"),
                    CPTags.Items.COOKABLE
            );
    public static final ItemEntry<Item> BIOMASS = REGISTRATE
            .item("biomass", Item::new)
            .register();
    public static final ItemEntry<Item> dung = REGISTRATE
            .item("dung", Item::new)
            .register();
    public static final ItemEntry<Item> night_soil = REGISTRATE
            .item("night_soil", Item::new)
            .register();
    public static final ItemEntry<Item> SYNTHETIC_LEATHER =
            taggedIngredient("synthetic_leather",
                    forgeItemTag("leather")
            );
    public static final ItemEntry<Item> QUICKLIME =
            taggedIngredient("quicklime",
                    forgeItemTag("dusts"),
                    forgeItemTag("dusts/quicklime")
            );
    public static final ItemEntry<Item> SODIUM_INGOT =
            taggedIngredient("sodium_ingot",
                    forgeItemTag("ingots"),
                    forgeItemTag("ingots/sodium")
            );
    public static final ItemEntry<Item> REFRACTORY_BRICK =
            ingredient("refractory_brick");
    public static final ItemEntry<Item> FLUX =
            ingredient("flux");

    public static final ItemEntry<Item> generator_ash = REGISTRATE
            .item("generator_ash", Item::new)
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<Item> raw_hide = REGISTRATE
            .item("raw_hide", Item::new)
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<Item> fox_hide = REGISTRATE
            .item("fox_hide", Item::new)
            .register();
    public static final ItemEntry<Item> wolf_hide = REGISTRATE
            .item("wolf_hide", Item::new)
            .register();
    public static final ItemEntry<Item> polar_bear_hide = REGISTRATE
            .item("polar_bear_hide", Item::new)
            .register();
    public static final ItemEntry<Item> makeshift_core_broken = REGISTRATE
            .item("makeshift_core_broken", Item::new)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Broken Makeshift Core")
            .register();
    public static final ItemEntry<Item> handheld_core = REGISTRATE
            .item("handheld_core", Item::new)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Repaired Makeshift Core")
            .register();
    public static final ItemEntry<Item> energy_core = REGISTRATE
            .item("energy_core", Item::new)
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<Item> temperatureProbe = REGISTRATE
            .item("temperature_probe", Item::new)
            .properties(p -> p.stacksTo(1))
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<Item> coal_stick = REGISTRATE
            .item("coal_stick", Item::new)
            .tag(CPTags.Items.PORTABLE_BRAZIER_FUEL_TYPE)
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<Item> charcoal_stick = REGISTRATE
            .item("charcoal_stick", Item::new)
            .tag(CPTags.Items.PORTABLE_BRAZIER_FUEL_TYPE)
            .model(FHBlockStateGen.existingItemModel())
            .register();


    static {
        REGISTRATE.setCreativeTab(FHTabs.FOODS);
    }

    // Foods and plants
    public static final ItemEntry<Item> dried_wolfberries = REGISTRATE
            .item("dried_wolfberries", Item::new)
            .tag(FHTags.Items.WOLFBERRIES.tag)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.food(FHFoodProperties.DRIED_WOLFBERRIES))
            .register();
    public static final ItemEntry<Item> COTTON_FIBER = REGISTRATE.item("cotton_fiber", Item::new)
            .model(FHBlockStateGen.existingItemModel()).lang("Cotton Fiber").register();
    public static final ItemEntry<net.minecraft.world.item.ItemNameBlockItem> COTTON_SEEDS = REGISTRATE
            .item("cotton_seeds", p -> new net.minecraft.world.item.ItemNameBlockItem(FHBlocks.COTTON.get(), p))
            .model(FHBlockStateGen.existingItemModel()).lang("Cotton Seeds").register();

    public static final ItemEntry<Item> rye = REGISTRATE
            .item("rye", Item::new)
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<Item> INULIN = REGISTRATE
            .item("inulin", Item::new)
            .register();
    public static final ItemEntry<Item> frozen_seeds = REGISTRATE
            .item("frozen_seeds", Item::new)
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<Item> rye_flour = REGISTRATE
            .item("rye_flour", Item::new)
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<Item> raw_rye_bread = REGISTRATE
            .item("raw_rye_bread", Item::new)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Rye Dough")
            .register();
    public static final ItemEntry<Item> random_seeds = REGISTRATE
            .item("random_seeds", Item::new)
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<Item> rye_bread = REGISTRATE
            .item("rye_bread", Item::new)
            .tag(FHTags.Items.REFUGEE_NEEDS.tag)
            .tag(CPTags.Items.BAKED)
            .properties(p -> p.food(FHFoodProperties.RYE_BREAD))
            .register();
    public static final ItemEntry<Item> black_bread = REGISTRATE
            .item("black_bread", Item::new)
            .tag(FHTags.Items.REFUGEE_NEEDS.tag)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.food(FHFoodProperties.BLACK_BREAD))
            .register();
    public static final ItemEntry<FHSoupItem> vegetable_sawdust_soup = REGISTRATE
            .item("vegetable_sawdust_soup", FHSoupItem::new)
            .tag(FHTags.Items.REFUGEE_NEEDS.tag)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.stacksTo(1).food(FHFoodProperties.VEGETABLE_SAWDUST_SOUP))
            .register();
    public static final ItemEntry<FHSoupItem> rye_sawdust_porridge = REGISTRATE
            .item("rye_sawdust_porridge", FHSoupItem::new)
            .tag(FHTags.Items.REFUGEE_NEEDS.tag)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.stacksTo(1).food(FHFoodProperties.RYE_SAWDUST_PORRIDGE))
            .register();
    public static final ItemEntry<FHSoupItem> rye_porridge = REGISTRATE
            .item("rye_porridge", FHSoupItem::new)
            .tag(FHTags.Items.REFUGEE_NEEDS.tag)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.stacksTo(1).food(FHFoodProperties.RYE_SAWDUST_PORRIDGE))
            .register();
    public static final ItemEntry<FHSoupItem> vegetable_soup = REGISTRATE
            .item("vegetable_soup", FHSoupItem::new)
            .tag(FHTags.Items.REFUGEE_NEEDS.tag)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.stacksTo(1).food(FHFoodProperties.VEGETABLE_SAWDUST_SOUP))
            .register();
    public static final ItemEntry<CannedFoodItem> military_rations = REGISTRATE
            .item("military_rations", CannedFoodItem::new)
            .tag(FHTags.Items.REFUGEE_NEEDS.tag)
            .tag(FHTags.Items.INSULATED_FOOD.tag)
            .tag(CPTags.Items.BAKED, CPTags.Items.VEGETABLES, CPTags.Items.MEAT, CPTags.Items.COOKABLE)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.food(new FoodProperties.Builder().nutrition(6).saturationMod(0.6f).build()))
            .register();
    public static final ItemEntry<CannedFoodItem> compressed_biscuits_pack = REGISTRATE
            .item("compressed_biscuits_pack", CannedFoodItem::new)
            .tag(FHTags.Items.REFUGEE_NEEDS.tag)
            .tag(FHTags.Items.DRY_FOOD.tag)
            .tag(CPTags.Items.BAKED)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.food(Foods.BREAD))
            .register();
    public static final ItemEntry<CannedFoodItem> compressed_biscuits = REGISTRATE
            .item("compressed_biscuits", CannedFoodItem::new)
            .tag(FHTags.Items.REFUGEE_NEEDS.tag)
            .tag(FHTags.Items.DRY_FOOD.tag)
            .tag(CPTags.Items.BAKED)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.food(Foods.BREAD))
            .register();
    /**
     * 每块恢复 5 点饱食度，保留压缩饼干的 55% 碳水。按足量进食、倍率 1 计算，
     * 胡萝卜、马铃薯、白萝卜各一份提供 3 × 60% + 1 × 40% + 3 × 30% = 3.1 点蔬果。
     * IE 出汁 (3 + 1 + 3) × 50 = 350 mB。每块用 100 mB，折合 3.1 × 100 / 350 点，
     * 除以饼干的 5 点饱食度得蔬果比例 17.7143%。Create 出汁 280 mB，单位营养相同。
     */
    public static final ItemEntry<CannedFoodItem> vegetable_biscuits = REGISTRATE
            .item("vegetable_biscuits", CannedFoodItem::new)
            .tag(FHTags.Items.REFUGEE_NEEDS.tag)
            .tag(FHTags.Items.DRY_FOOD.tag)
            .tag(CPTags.Items.BAKED)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.food(Foods.BREAD))
            .register();
    /**
     * 500 mB 蔬菜汁按 IE 每点 50 mB 折合原料的 10 点饱食度，成品恢复 8 点。
     * 胡萝卜、马铃薯、白萝卜各一份的蔬果比例为 (3 × 60% + 1 × 40% + 3 × 30%) / 7。
     * 每根保留 10 × 3.1 / 7 ≈ 4.43 点基础蔬果营养，成品蔬果比例为 (10 × 3.1 / 7) / 8 ≈ 55.36%。
     */
    public static final ItemEntry<CannedFoodItem> dried_vegetable_bar = REGISTRATE
            .item("dried_vegetable_bar", CannedFoodItem::new)
            .tag(FHTags.Items.DRY_FOOD.tag, CPTags.Items.VEGETABLES)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.food(new FoodProperties.Builder().nutrition(8).saturationMod(0.5F).build()))
            .register();
    public static final ItemEntry<CannedFoodItem> packed_nuts = REGISTRATE
            .item("packed_nuts", CannedFoodItem::new)
            .tag(FHTags.Items.REFUGEE_NEEDS.tag)
            .tag(FHTags.Items.DRY_FOOD.tag)
            .tag(CPTags.Items.WALNUT, CPTags.Items.COOKABLE)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.food((new FoodProperties.Builder()).nutrition(2).saturationMod(0.8F).build()))
            .register();
    public static final ItemEntry<CannedFoodItem> dried_vegetables = REGISTRATE
            .item("dried_vegetables", CannedFoodItem::new)
            .tag(FHTags.Items.REFUGEE_NEEDS.tag)
            .tag(FHTags.Items.DRY_FOOD.tag)
            .tag(CPTags.Items.VEGETABLES)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.food((new FoodProperties.Builder()).nutrition(4).saturationMod(0.6F).build()))
            .register();
    public static final ItemEntry<Item> chocolate = REGISTRATE
            .item("chocolate", Item::new)
            .tag(FHTags.Items.REFUGEE_NEEDS.tag)
            .tag(FHTags.Items.DRY_FOOD.tag)
            .tag(CPTags.Items.MEATS)
            .model(FHBlockStateGen.existingItemModel())
            .properties(p -> p.food((new FoodProperties.Builder()).nutrition(4).saturationMod(0.8F).meat().fast().build()))
            .register();
    public static final ItemEntry<Item> RAW_WHALE_MEAT = REGISTRATE
            .item("raw_whale_meat", Item::new)
            .tag(CPTags.Items.MEAT)
            .properties(p -> p.food((new FoodProperties.Builder()).nutrition(4).saturationMod(0.8F).meat().fast().build()))
            .register();
    public static final ItemEntry<Item> COOKED_WHALE_MEAT = REGISTRATE
            .item("cooked_whale_meat", Item::new)
            .properties(p -> p.food((new FoodProperties.Builder()).nutrition(8).saturationMod(1.6F).meat().fast().build()))
            .register();
    public static final ItemEntry<Item> SQUID_TENTACLES = REGISTRATE
            .item("squid_tentacles", Item::new)
            .tag(CPTags.Items.MEAT)
            .properties(p -> p.food(FHFoodProperties.SQUID_TENTACLES))
            .register();
    public static final ItemEntry<Item> COOKED_SQUID_TENTACLES = REGISTRATE
            .item("cooked_squid_tentacles", Item::new)
            .properties(p -> p.food(FHFoodProperties.COOKED_SQUID_TENTACLES))
            .register();
    public static final ItemEntry<Item> FOX_MEAT = REGISTRATE
            .item("fox_meat", Item::new)
            .tag(CPTags.Items.MEAT)
            .properties(p -> p.food(FHFoodProperties.FOX_MEAT))
            .register();
    public static final ItemEntry<Item> COOKED_FOX_MEAT = REGISTRATE
            .item("cooked_fox_meat", Item::new)
            .properties(p -> p.food(FHFoodProperties.COOKED_FOX_MEAT))
            .register();
    public static final ItemEntry<Item> WOLF_MEAT = REGISTRATE
            .item("wolf_meat", Item::new)
            .tag(CPTags.Items.MEAT)
            .properties(p -> p.food(FHFoodProperties.WOLF_MEAT))
            .register();
    public static final ItemEntry<Item> COOKED_WOLF_MEAT = REGISTRATE
            .item("cooked_wolf_meat", Item::new)
            .properties(p -> p.food(FHFoodProperties.COOKED_WOLF_MEAT))
            .register();
    public static final ItemEntry<Item> POLAR_BEAR_MEAT = REGISTRATE
            .item("polar_bear_meat", Item::new)
            .tag(CPTags.Items.MEAT)
            .properties(p -> p.food(FHFoodProperties.POLAR_BEAR_MEAT))
            .register();
    public static final ItemEntry<Item> COOKED_POLAR_BEAR_MEAT = REGISTRATE
            .item("cooked_polar_bear_meat", Item::new)
            .properties(p -> p.food(FHFoodProperties.COOKED_POLAR_BEAR_MEAT))
            .register();

    static {
        REGISTRATE.setCreativeTab(FHTabs.TOOLS);
    }

    public static final ItemEntry<WeaponItem> BOLT_ACTION_RIFLE = REGISTRATE
            .item("bolt_action_rifle", WeaponItem::new)
            .lang("Bolt-Action Rifle")
            .model(FHBlockStateGen.existingItemModel())
            .register();

    /** A full 7.62×54R cartridge available from the FH Tools creative tab. */
    public static final ItemEntry<Item> CARTRIDGE_762X54R = REGISTRATE
            .item("cartridge_762x54r", Item::new)
            .lang("7.62×54R Cartridge")
            .model(FHBlockStateGen.existingItemModel())
            .register();

    // Equipment and tools
    public static final ItemEntry<OxygenCandleItem> oxygen_candle = REGISTRATE.item("oxygen_candle", OxygenCandleItem::new)
            .tag(FHTags.Items.CURIOS_BACK.tag)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Oxygen Candle")
            .register();
    public static final ItemEntry<HeatingPadItem> heating_pad = REGISTRATE.item("heating_pad", HeatingPadItem::new)
            .tag(FHTags.Items.CURIOS_BACK.tag, FHTags.Items.CURIOS_CHARM.tag, FHTags.Items.CURIOS_HANDS.tag)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Heating Pad")
            .register();
    public static final ItemEntry<CoalHandStove> hand_stove = REGISTRATE.item("hand_stove", CoalHandStove::new)
            .properties(p -> p.defaultDurability(10))
            .tag(FHTags.Items.CURIOS_HANDS.tag)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Copper Hand Stove")
            .register();
    public static final ItemEntry<ThermometerItem> mercury_body_thermometer = REGISTRATE
            .item("mercury_body_thermometer", ThermometerItem::new)
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<CreativeThermometerItem> creative_thermometer = REGISTRATE
            .item("creative_thermometer", CreativeThermometerItem::new)
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<SteamBottleItem> steam_bottle = REGISTRATE
            .item("steam_bottle", SteamBottleItem::new)
            .tag(FHTags.Items.CURIOS_CHARM.tag)
            .properties(p -> p.stacksTo(1))
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<SnowBreakerItem> snow_shovel = REGISTRATE
            .item("snow_shovel", (properties) -> new SnowBreakerItem(true, properties))
            .tag(FHTags.Items.CURIOS_CHARM.tag)
            .properties(p -> p.stacksTo(1).defaultDurability(1024))
            .model(FHBlockStateGen.existingItemModel())
            .lang("Snow Shovel")
            .register();
    public static final ItemEntry<SnowBreakerItem> snow_broom = REGISTRATE
            .item("snow_broom", (properties) -> new SnowBreakerItem(false, properties))
            .tag(ItemTags.TOOLS)
            .properties(p -> p.stacksTo(1).defaultDurability(1024))
            .model(FHBlockStateGen.existingItemModel())
            .lang("Broom")
            .register();
    public static final ItemEntry<SnowSackItem> snow_sack_small = REGISTRATE
            .item("snow_sack_small", (properties) -> new SnowSackItem(1024, properties))
            .tag(ItemTags.TOOLS)
            .properties(p -> p.stacksTo(1))
            .model(FHBlockStateGen.existingItemModel())
            .lang("Small Snow Sack")
            .register();
    public static final ItemEntry<SnowSackItem> snow_sack_medium = REGISTRATE
            .item("snow_sack_medium", (properties) -> new SnowSackItem(2048, properties))
            .tag(ItemTags.TOOLS)
            .properties(p -> p.stacksTo(1))
            .model(FHBlockStateGen.existingItemModel())
            .lang("Medium Snow Sack")
            .register();
    public static final ItemEntry<SnowSackItem> snow_sack_large = REGISTRATE
            .item("snow_sack_large", (properties) -> new SnowSackItem(4096, properties))
            .tag(ItemTags.TOOLS)
            .properties(p -> p.stacksTo(1))
            .model(FHBlockStateGen.existingItemModel())
            .lang("Large Snow Sack")
            .register();
    public static final ItemEntry<SnowSackItem> snow_sack_huge = REGISTRATE
            .item("snow_sack_huge", (properties) -> new SnowSackItem(8192, properties))
            .tag(ItemTags.TOOLS)
            .properties(p -> p.stacksTo(1))
            .model(FHBlockStateGen.existingItemModel())
            .lang("Huge Snow Sack")
            .register();
    public static final ItemEntry<com.teammoeg.frostedheart.content.space.communications.RadioTelegraphItem> RADIO_TELEGRAPH = REGISTRATE
            .item("radio_telegraph", com.teammoeg.frostedheart.content.space.communications.RadioTelegraphItem::new)
            .properties(p -> p.stacksTo(1))
            .model(FHBlockStateGen.existingItemModel())
            .lang("Radio Telegraph")
            .register();
    public static final ItemEntry<TownManagerItem> town_manager = REGISTRATE
            .item("mayors_seal", TownManagerItem::new)
            .tag(ItemTags.TOOLS)
            .properties(p -> p.stacksTo(1))
            .model(FHBlockStateGen.existingItemModel())
            .lang("Mayor's Seal")
            .register();
    public static final ItemEntry<FreightRouteCardItem> FREIGHT_ROUTE_CARD = REGISTRATE
            .item("freight_route_card", FreightRouteCardItem::new)
            .properties(properties -> properties.stacksTo(1))
            .model(FHBlockStateGen.existingItemModel())
            .lang("Freight Route Card")
            .register();


    public static final ItemEntry<FHBaseItem> buff_coat = REGISTRATE
            .item("buff_coat", p -> new LiningItem(createProps().defaultDurability(72)).setRepairItem(raw_hide.get()))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseItem> gambeson = REGISTRATE
            .item("gambeson", p -> new LiningItem(createProps().defaultDurability(80)).setRepairItem(Items.WHITE_WOOL))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseItem> kelp_lining = REGISTRATE
            .item("kelp_lining", p -> new LiningItem(createProps().defaultDurability(52)).setRepairItem(Items.KELP))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<LiningItem> straw_lining = REGISTRATE
            .item("straw_lining", LiningItem::new)
            .properties(p -> p.defaultDurability(52))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();

    
    public static final ItemEntry<FHBaseArmorItem> hay_boots = REGISTRATE
            .item("hay_boots", p -> new FHBaseArmorItem(FHArmorMaterial.HAY, Type.BOOTS, createProps()))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> hay_hat = REGISTRATE
            .item("hay_hat", p -> new FHBaseArmorItem(FHArmorMaterial.HAY, Type.HELMET, createProps()))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> hay_jacket = REGISTRATE
            .item("hay_jacket", p -> new FHBaseArmorItem(FHArmorMaterial.HAY, Type.CHESTPLATE, createProps()))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> hay_pants = REGISTRATE
            .item("hay_pants", p -> new FHBaseArmorItem(FHArmorMaterial.HAY, Type.LEGGINGS, createProps()))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<LiningItem> hay_gloves = REGISTRATE
            .item("hay_gloves", LiningItem::new)
            .properties(p -> p.defaultDurability(256))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> wool_boots = REGISTRATE
            .item("wool_boots", p -> new FHBaseArmorItem(FHArmorMaterial.WOOL, Type.BOOTS, createProps()))
            .model(FHBlockStateGen.existingItemModel())
            .lang("Wool Socks")
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> wool_hat = REGISTRATE
            .item("wool_hat", p -> new FHBaseArmorItem(FHArmorMaterial.WOOL, Type.HELMET, createProps()))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> wool_jacket = REGISTRATE
            .item("wool_jacket", p -> new FHBaseArmorItem(FHArmorMaterial.WOOL, Type.CHESTPLATE, createProps()))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> wool_pants = REGISTRATE
            .item("wool_pants", p -> new FHBaseArmorItem(FHArmorMaterial.WOOL, Type.LEGGINGS, createProps()))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<LiningItem> wool_gloves = REGISTRATE
            .item("wool_gloves", LiningItem::new)
            .properties(p -> p.defaultDurability(384))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> hide_boots = REGISTRATE
            .item("hide_boots", p -> new FHBaseArmorItem(FHArmorMaterial.HIDE, Type.BOOTS, createProps()))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> hide_hat = REGISTRATE
            .item("hide_hat", p -> new FHBaseArmorItem(FHArmorMaterial.HIDE, Type.HELMET, createProps()))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> hide_jacket = REGISTRATE
            .item("hide_jacket", p -> new FHBaseArmorItem(FHArmorMaterial.HIDE, Type.CHESTPLATE, createProps()))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> hide_pants = REGISTRATE
            .item("hide_pants", p -> new FHBaseArmorItem(FHArmorMaterial.HIDE, Type.LEGGINGS, createProps()))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<LiningItem> hide_gloves = REGISTRATE
            .item("hide_gloves", LiningItem::new)
            .properties(p -> p.defaultDurability(384))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    // Rabbit
    public static final ItemEntry<FHBaseArmorItem> rabbit_fur_socks = REGISTRATE
            .item("rabbit_fur_socks", p -> new FHBaseArmorItem(FHArmorMaterial.RABBIT, Type.BOOTS, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> rabbit_hat = REGISTRATE
            .item("rabbit_fur_hat", p -> new FHBaseArmorItem(FHArmorMaterial.RABBIT, Type.HELMET, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> rabbit_jacket = REGISTRATE
            .item("rabbit_fur_jacket", p -> new FHBaseArmorItem(FHArmorMaterial.RABBIT, Type.CHESTPLATE, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> rabbit_pants = REGISTRATE
            .item("rabbit_fur_pants", p -> new FHBaseArmorItem(FHArmorMaterial.RABBIT, Type.LEGGINGS, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<LiningItem> rabbit_gloves = REGISTRATE
            .item("rabbit_fur_gloves", LiningItem::new)
            .properties(p -> p.defaultDurability(384))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    // Fox
    public static final ItemEntry<FHBaseArmorItem> fox_boots = REGISTRATE
            .item("fox_fur_socks", p -> new FHBaseArmorItem(FHArmorMaterial.FOX, Type.BOOTS, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> fox_hat = REGISTRATE
            .item("fox_fur_hat", p -> new FHBaseArmorItem(FHArmorMaterial.FOX, Type.HELMET, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> fox_jacket = REGISTRATE
            .item("fox_fur_jacket", p -> new FHBaseArmorItem(FHArmorMaterial.FOX, Type.CHESTPLATE, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> fox_pants = REGISTRATE
            .item("fox_fur_pants", p -> new FHBaseArmorItem(FHArmorMaterial.FOX, Type.LEGGINGS, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<LiningItem> fox_gloves = REGISTRATE
            .item("fox_fur_gloves", LiningItem::new)
            .properties(p -> p.defaultDurability(384))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    // Wolf
    public static final ItemEntry<FHBaseArmorItem> wolf_boots = REGISTRATE
            .item("wolf_fur_socks", p -> new FHBaseArmorItem(FHArmorMaterial.WOLF, Type.BOOTS, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> wolf_hat = REGISTRATE
            .item("wolf_fur_hat", p -> new FHBaseArmorItem(FHArmorMaterial.WOLF, Type.HELMET, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> wolf_jacket = REGISTRATE
            .item("wolf_fur_jacket", p -> new FHBaseArmorItem(FHArmorMaterial.WOLF, Type.CHESTPLATE, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> wolf_pants = REGISTRATE
            .item("wolf_fur_pants", p -> new FHBaseArmorItem(FHArmorMaterial.WOLF, Type.LEGGINGS, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<LiningItem> wolf_gloves = REGISTRATE
            .item("wolf_fur_gloves", LiningItem::new)
            .properties(p -> p.defaultDurability(384))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    // Polar Bear
    public static final ItemEntry<FHBaseArmorItem> polar_bear_boots = REGISTRATE
            .item("polar_bear_fur_socks", p -> new FHBaseArmorItem(FHArmorMaterial.POLAR_BEAR, Type.BOOTS, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> polar_bear_hat = REGISTRATE
            .item("polar_bear_fur_hat", p -> new FHBaseArmorItem(FHArmorMaterial.POLAR_BEAR, Type.HELMET, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> polar_bear_jacket = REGISTRATE
            .item("polar_bear_fur_jacket", p -> new FHBaseArmorItem(FHArmorMaterial.POLAR_BEAR, Type.CHESTPLATE, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<FHBaseArmorItem> polar_bear_pants = REGISTRATE
            .item("polar_bear_fur_pants", p -> new FHBaseArmorItem(FHArmorMaterial.POLAR_BEAR, Type.LEGGINGS, createProps()))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();
    public static final ItemEntry<LiningItem> polar_bear_gloves = REGISTRATE
            .item("polar_bear_fur_gloves", LiningItem::new)
            .properties(p -> p.defaultDurability(384))
            .tag(FHTags.Items.INNER_LINNING.tag)
            .register();

    public static final ItemEntry<FHBaseArmorItem> space_boots = REGISTRATE
            .item("spacesuit_boots", p -> new FHBaseArmorItem(FHArmorMaterial.SPACESUIT, Type.BOOTS, createProps()))
            .register();
    public static final ItemEntry<FHBaseArmorItem> space_hat = REGISTRATE
            .item("spacesuit_helmet", p -> new FHBaseArmorItem(FHArmorMaterial.SPACESUIT, Type.HELMET, createProps()))
            .register();
    public static final ItemEntry<FHBaseArmorItem> space_jacket = REGISTRATE
            .item("spacesuit_body", p -> new FHBaseArmorItem(FHArmorMaterial.SPACESUIT, Type.CHESTPLATE, createProps()))
            .register();
    public static final ItemEntry<FHBaseArmorItem> space_pants = REGISTRATE
            .item("spacesuit_leg", p -> new FHBaseArmorItem(FHArmorMaterial.SPACESUIT, Type.LEGGINGS, createProps()))
            .register();
    public static final ItemEntry<HeaterVestItem> heater_vest = REGISTRATE
            .item("heater_vest", HeaterVestItem::new)
            .tag(FHTags.Items.CURIOS_BACK.tag)
            .properties(p -> p.stacksTo(1).setNoRepair())
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<ProspectorPick> copper_pro_pick = REGISTRATE
            .item("copper_pro_pick", p -> new ProspectorPick(1, createProps().defaultDurability(128)))
            .model(FHBlockStateGen.handheld())
            .register();
    public static final ItemEntry<ProspectorPick> iron_pro_pick = REGISTRATE
            .item("iron_pro_pick", p -> new ProspectorPick(2, createProps().defaultDurability(192)))
            .model(FHBlockStateGen.handheld())
            .register();
    public static final ItemEntry<ProspectorPick> steel_pro_pick = REGISTRATE
            .item("steel_pro_pick", p -> new ProspectorPick(3, createProps().defaultDurability(256)))
            .model(FHBlockStateGen.handheld())
            .register();
    public static final ItemEntry<CoreSpade> copper_core_spade = REGISTRATE
            .item("copper_core_spade", p -> new CoreSpade(1, createProps().defaultDurability(96)))
            .model(FHBlockStateGen.handheld())
            .register();
    public static final ItemEntry<CoreSpade> iron_core_spade = REGISTRATE
            .item("iron_core_spade", p -> new CoreSpade(2, createProps().defaultDurability(128)))
            .model(FHBlockStateGen.handheld())
            .register();
    public static final ItemEntry<CoreSpade> steel_core_spade = REGISTRATE
            .item("steel_core_spade", p -> new CoreSpade(3, createProps().defaultDurability(160)))
            .model(FHBlockStateGen.handheld())
            .register();
    public static final ItemEntry<GeologistsHammer> copper_geologists_hammer = REGISTRATE
            .item("copper_geologists_hammer", p -> new GeologistsHammer(1, createProps().defaultDurability(96)))
            .model(FHBlockStateGen.handheld())
            .register();
    public static final ItemEntry<GeologistsHammer> iron_geologists_hammer = REGISTRATE
            .item("iron_geologists_hammer", p -> new GeologistsHammer(2, createProps().defaultDurability(128)))
            .model(FHBlockStateGen.handheld())
            .register();
    public static final ItemEntry<GeologistsHammer> steel_geologists_hammer = REGISTRATE
            .item("steel_geologists_hammer", p -> new GeologistsHammer(3, createProps().defaultDurability(160)))
            .model(FHBlockStateGen.handheld())
            .register();
    public static final ItemEntry<SoilThermometer> soil_thermometer = REGISTRATE
            .item("soil_thermometer", SoilThermometer::new)
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<MushroomBed> red_mushroombed = REGISTRATE
            .item("straw_briquette_red_mushroom", p -> new MushroomBed(Items.RED_MUSHROOM, createProps().defaultDurability(4800)))
            .tag(FHTags.Items.CURIOS_CHARM.tag)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Red Fungus Bed")
            .register();
    public static final ItemEntry<MushroomBed> brown_mushroombed = REGISTRATE
            .item("straw_briquette_brown_mushroom", p -> new MushroomBed(Items.BROWN_MUSHROOM, createProps().defaultDurability(4800)))
            .tag(FHTags.Items.CURIOS_CHARM.tag)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Brown Fungus Bed")
            .register();
    public static final ItemEntry<CeramicBucket> ceramic_bucket = REGISTRATE
            .item("ceramic_bucket", CeramicBucket::new)
            .properties(p -> p.stacksTo(1))
            .model(FHBlockStateGen.existingItemModel())
            .register();

    public static final ItemEntry<FHBaseArmorItem> weatherHelmet = REGISTRATE
            .item("weather_helmet", p -> new FHBaseArmorItem(FHArmorMaterial.WEATHER, Type.HELMET, createProps()))
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<Item> weatherRadar = REGISTRATE
            .item("weather_radar", Item::new)
            .properties(p -> p.stacksTo(1))
            .model(FHBlockStateGen.existingItemModel())
            .register();

    // Thermos
    public static final ItemEntry<ThermosItem> thermos = REGISTRATE
            .item("thermos", p -> new ThermosItem(1500, true))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INSULATED_FOOD.tag)
            .tag(FHTags.Items.THERMOS.tag)
            .tag(CPTags.Items.CONTAINER)
            .lang("Thermos")
            .register();
    public static final ItemEntry<ThermosItem> advanced_thermos = REGISTRATE.item("advanced_thermos", p -> new ThermosItem(3000, true))
            .model(FHBlockStateGen.existingItemModel())
            .tag(FHTags.Items.INSULATED_FOOD.tag)
            .tag(FHTags.Items.THERMOS.tag)
            .tag(CPTags.Items.CONTAINER)
            .onRegisterAfter(Registries.ITEM, v -> ItemDescription.useKey(v, "item.frostedheart.thermos"))
            .lang("Advanced Thermos")
            .register();

    // colour.getName() is all form xxx_xxx
    // make it like Xxx[SPACE]Xxx[SPACE]
    public static String fromIdToDisplay(String color) {
        String[] split = color.split("_");
        StringBuilder sb = new StringBuilder();
        for (String s : split) {
            sb.append(s.substring(0, 1).toUpperCase()).append(s.substring(1)).append(" ");
        }
        return sb.toString();
    }

    public static final DyedItemList<ThermosItem> allthermos = new DyedItemList<>(color -> {
        return REGISTRATE.item(color + "_thermos", p -> new ThermosItem(1500, false))
                .model((ctx, prov) -> prov.generated(ctx, FHMain.rl("item/" + "flask_i/insulated_flask_i_pouch_" + color)))
                .tag(FHTags.Items.INSULATED_FOOD.tag)
                .tag(FHTags.Items.COLORED_THERMOS.tag)
                .tag(FHTags.Items.THERMOS.tag)
                .tag(CPTags.Items.CONTAINER)
                .lang(fromIdToDisplay(color.getName()) + "Thermos")
                .onRegisterAfter(Registries.ITEM, v -> ItemDescription.useKey(v, "item.frostedheart.thermos"))
                .register();
    });

    public static final DyedItemList<ThermosItem> alladvthermos = new DyedItemList<>(color -> {
        return REGISTRATE.item(color + "_advanced_thermos", p -> new ThermosItem(3000, false))
                .model((ctx, prov) -> prov.generated(ctx, FHMain.rl("item/" + "flask_ii/insulated_flask_ii_pouch_" + color)))
                .tag(FHTags.Items.INSULATED_FOOD.tag)
                .tag(FHTags.Items.COLORED_ADVANCED_THERMOS.tag)
                .tag(FHTags.Items.THERMOS.tag)
                .tag(CPTags.Items.CONTAINER)
                .lang(fromIdToDisplay(color.getName()) + "Advanced Thermos")
                .onRegisterAfter(Registries.ITEM, v -> ItemDescription.useKey(v, "item.frostedheart.thermos"))
                .register();
    });

    // Equipment
    public static final ItemEntry<PowderedSnowWalkable> SNOWSHOES =
            REGISTRATE.item("snowshoes", p -> new PowderedSnowWalkable(ArmorMaterials.LEATHER, Type.BOOTS, new Item.Properties().stacksTo(1)))
                    .tag(FHTags.Items.POWDERED_SNOW_WALKABLE.tag)
                    .register();
    public static final ItemEntry<FHBaseArmorItem> ICE_SKATES =
            REGISTRATE.item("ice_skates", p -> new FHBaseArmorItem(ArmorMaterials.LEATHER, Type.BOOTS, new Item.Properties().stacksTo(1)))
                    .register();

    // Clothes
  /*  public static final ItemEntry<FHBaseClothesItem> DEBUG_CLOTH = REGISTRATE
            .item("debug_cloth", n -> new FHBaseClothesItem(new Item.Properties().stacksTo(1), 0.5f, 100.0f, PlayerTemperatureData.BodyPart.TORSO))
            .register();

    public static final ItemEntry<FHBaseClothesItem> REMOVE_ALL = REGISTRATE
            .item("debug_remove_all_cloth", n-> new FHBaseClothesItem(new Item.Properties().stacksTo(1), 0.0f, 0.0f, PlayerTemperatureData.BodyPart.REMOVEALL))
            .register();*/

    /*public static final Map<String, ItemEntry<FHBaseClothesItem>> FH_CLOTHES = new HashMap<>();
    static {
        // Define item properties for each type of clothing material
        // {windproof, insulation}
        Map<String, Float[]> materials = Map.of(
                "hay", new Float[]{0.2f, 200.0f},
                "hide", new Float[]{1.0f, 300.0f},
                "cotton", new Float[]{0.3f, 400.0f},
                "wool", new Float[]{0.5f, 500.0f},
                "down", new Float[]{0.7f, 600.0f}
        );

        // Define body parts
        Map<String, PlayerTemperatureData.BodyPart> bodyParts = Map.of(
                "jacket", PlayerTemperatureData.BodyPart.TORSO,
                "pants", PlayerTemperatureData.BodyPart.LEGS,
                "boots", PlayerTemperatureData.BodyPart.FEET,
                "hat", PlayerTemperatureData.BodyPart.HEAD,
                "glove", PlayerTemperatureData.BodyPart.HANDS
        );

        // Loop through materials and body parts to register items
        materials.forEach((materialName, properties) -> {
            bodyParts.forEach((bodyPartName, bodyPart) -> {
                String itemName = materialName + "_" + bodyPartName;
                FH_CLOTHES.put(itemName, REGISTRATE
                        .item(itemName, n -> new FHBaseClothesItem(
                                new Item.Properties().stacksTo(1),
                                properties[0],
                                properties[1],
                                bodyPart
                        ))
                        .model(FHBlockStateGen.existingItemModel())
                        .register());
            });
        });
    }*/

    // Tools
    public static final ItemEntry<KnifeItem> MAKESHIFT_KNIFE =
            REGISTRATE.item("makeshift_knife", p -> new KnifeItem(FHToolMaterials.FLINT, 1, -1.5F, new Item.Properties()))
                    .tag(ItemTags.SWORDS)
                    .model(FHBlockStateGen.handheld())
                    .register();
    public static final ItemEntry<PickaxeItem> MAKESHIFT_PICKAXE =
            REGISTRATE.item("makeshift_pickaxe", p -> new PickaxeItem(FHToolMaterials.FLINT, 1, -2.8F, new Item.Properties()))
                    .tag(ItemTags.PICKAXES)
                    .model(FHBlockStateGen.handheld())
                    .register();
    public static final ItemEntry<AxeItem> MAKESHIFT_AXE =
            REGISTRATE.item("makeshift_axe", p -> new AxeItem(FHToolMaterials.FLINT, 4.0F, -3.2F, new Item.Properties()))
                    .tag(ItemTags.AXES)
                    .model(FHBlockStateGen.handheld())
                    .register();
    public static final ItemEntry<ShovelItem> MAKESHIFT_SHOVEL =
            REGISTRATE.item("makeshift_shovel", p -> new ShovelItem(FHToolMaterials.FLINT, 1.5F, -3.0F, new Item.Properties()))
                    .tag(ItemTags.SHOVELS)
                    .model(FHBlockStateGen.handheld())
                    .register();
    public static final ItemEntry<HoeItem> MAKESHIFT_HOE =
            REGISTRATE.item("makeshift_hoe", p -> new HoeItem(FHToolMaterials.FLINT, 0, -3.0F, new Item.Properties()))
                    .tag(ItemTags.HOES)
                    .model(FHBlockStateGen.handheld())
                    .register();
    public static final ItemEntry<KnifeItem> BRONZE_KNIFE =
            REGISTRATE.item("bronze_knife", p -> new KnifeItem(FHToolMaterials.BRONZE, 1, -1.5F, new Item.Properties()))
                    .tag(ItemTags.SWORDS, forgeItemTag("knifes"), forgeItemTag("knifes/bronze"))
                    .model(FHBlockStateGen.handheld())
                    .register();
    public static final ItemEntry<PickaxeItem> BRONZE_PICKAXE =
            REGISTRATE.item("bronze_pickaxe", p -> new PickaxeItem(FHToolMaterials.BRONZE, 1, -2.8F, new Item.Properties()))
                    .tag(ItemTags.PICKAXES, forgeItemTag("pickaxes"), forgeItemTag("pickaxes/bronze"))
                    .model(FHBlockStateGen.handheld())
                    .register();
    public static final ItemEntry<AxeItem> BRONZE_AXE =
            REGISTRATE.item("bronze_axe", p -> new AxeItem(FHToolMaterials.BRONZE, 4.0F, -3.2F, new Item.Properties()))
                    .tag(ItemTags.AXES, forgeItemTag("axes"), forgeItemTag("axes/bronze"))
                    .model(FHBlockStateGen.handheld())
                    .register();
    public static final ItemEntry<ShovelItem> BRONZE_SHOVEL =
            REGISTRATE.item("bronze_shovel", p -> new ShovelItem(FHToolMaterials.BRONZE, 1.5F, -3.0F, new Item.Properties()))
                    .tag(ItemTags.SHOVELS, forgeItemTag("shovels"), forgeItemTag("shovels/bronze"))
                    .model(FHBlockStateGen.handheld())
                    .register();
    public static final ItemEntry<HoeItem> BRONZE_HOE =
            REGISTRATE.item("bronze_hoe", p -> new HoeItem(FHToolMaterials.BRONZE, 0, -3.0F, new Item.Properties()))
                    .tag(ItemTags.HOES, forgeItemTag("hoes"), forgeItemTag("hoes/bronze"))
                    .model(FHBlockStateGen.handheld())
                    .register();
    public static final ItemEntry<SwordItem> BRONZE_SWORD =
            REGISTRATE.item("bronze_sword", p -> new SwordItem(FHToolMaterials.BRONZE, 3, -2.4F, new Item.Properties()))
                    .tag(ItemTags.SWORDS, forgeItemTag("swords"), forgeItemTag("swords/bronze"))
                    .model(FHBlockStateGen.handheld())
                    .register();
    public static final ItemEntry<HammerItem> STONE_HAMMER =
            REGISTRATE.item("stone_hammer", p -> new HammerItem(FHToolMaterials.FLINT, 1, -2.8F, new Item.Properties()))
                    .tag(ItemTags.PICKAXES, forgeItemTag("hammers"), forgeItemTag("hammers/stone"))
                    .model(FHBlockStateGen.handheld())
                    .register();
    public static final ItemEntry<HammerItem> BRONZE_HAMMER =
            REGISTRATE.item("bronze_hammer", p -> new HammerItem(FHToolMaterials.BRONZE, 1, -2.8F, new Item.Properties()))
                    .tag(ItemTags.PICKAXES, forgeItemTag("hammers"), forgeItemTag("hammers/bronze"))
                    .model(FHBlockStateGen.handheld())
                    .register();

    public static final ItemEntry<FluidBottleItem> fluid_bottle = REGISTRATE
            .item("fluid_bottle", FluidBottleItem::new)
            .tag(CPTags.Items.CONTAINER)
            .properties(p -> p.stacksTo(16))
            .model(FHBlockStateGen.existingItemModel())
            .register();
    public static final ItemEntry<WoodenCupItem> wooden_cup = REGISTRATE
            .item("wooden_cup", p -> new WoodenCupItem(new Item.Properties(), 250)
            )
            .tag(CPTags.Items.CONTAINER)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Wooden Cup")
            .register();

    public static final ItemEntry<WoodenCupItem> wooden_cup_drink = REGISTRATE
            .item("wooden_cup_drink", p -> new WoodenCupItem(new Item.Properties().stacksTo(1), 250))
            .tag(CPTags.Items.CONTAINER)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Wooden Cup With Drink")
            .removeTab(FHTabs.TOOLS.getKey())
            
            .register();
    public static final ItemEntry<LeatherWaterBagItem> LEATHER_WATER_BAG = REGISTRATE
            .item("leather_water_bag", p -> new LeatherWaterBagItem(new Item.Properties(), 1000))
            .tag(CPTags.Items.CONTAINER)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Leather Water Bag")
            .register();
    public static final ItemEntry<IronBottleItem> IRON_BOTTLE = REGISTRATE
            .item("iron_bottle", p -> new IronBottleItem(new Item.Properties(), 1000))
            .tag(CPTags.Items.CONTAINER)
            .model(FHBlockStateGen.existingItemModel())
            .lang("Iron Bottle")
            .register();

    public static final ItemEntry<VAWTItem> VAWT_PROTOTYPE_ONE = REGISTRATE
            .item("vawt_prototype_one", properties -> {
                var block = FHBlocks.MECHANICAL_PROTOTYPE.get();
                return new VAWTItem(block, properties, block.type);
            })
            .model(FHBlockStateGen.existingItemModel()).lang("Wind Turbine Prototype I").register();

    public static final ItemEntry<SledItem> SLED = REGISTRATE
            .item("sled", SledItem::new)
            .properties(p -> p.stacksTo(1))
            .lang("Sled")
            .register();
}
