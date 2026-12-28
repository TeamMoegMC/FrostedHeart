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

package com.teammoeg.frostedheart;

import java.util.function.ObjIntConsumer;
import net.minecraftforge.fml.InterModComms;
import com.teammoeg.frostedheart.content.health.energy.PlayerEnergy;
import com.teammoeg.caupona.CPMain;
import com.teammoeg.chorda.util.CRegistryHelper;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.chorda.ChordaMetaEvents;
import com.teammoeg.caupona.blocks.pot.StewPotBlockEntity;
import com.teammoeg.chorda.CompatModule;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationContributors;
import net.minecraft.world.level.material.Fluids;
import com.teammoeg.frostedheart.bootstrap.client.FHTabs;
import com.teammoeg.frostedheart.bootstrap.common.FHAttributes;
import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import com.teammoeg.frostedheart.bootstrap.common.FHEntityTypes;
import com.teammoeg.frostedheart.bootstrap.common.FHFluids;
import com.teammoeg.frostedheart.bootstrap.common.FHGameRules;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.bootstrap.common.FHLoot;
import com.teammoeg.frostedheart.bootstrap.common.FHMenuTypes;
import com.teammoeg.frostedheart.bootstrap.common.FHMobEffects;
import com.teammoeg.frostedheart.bootstrap.common.FHMultiblocks;
import com.teammoeg.frostedheart.bootstrap.common.FHPredicates;
import com.teammoeg.frostedheart.bootstrap.common.FHRecipes;
import com.teammoeg.frostedheart.bootstrap.reference.FHParticleTypes;
import com.teammoeg.frostedheart.bootstrap.reference.FHProps;
import com.teammoeg.frostedheart.bootstrap.reference.FHSoundEvents;
import com.teammoeg.frostedheart.bootstrap.reference.FHTags;
import com.teammoeg.frostedheart.compat.caupona.NutritionEvents;
import com.teammoeg.frostedheart.compat.create.CreateCompat;
import com.teammoeg.frostedheart.compat.curios.CuriosCompat;
import com.teammoeg.frostedheart.compat.ftbq.FHRewardTypes;
import com.teammoeg.frostedheart.content.robotics.MachineTypes;
import com.teammoeg.frostedheart.content.handheld.stratadrill.TetraStrataDrillItem;
import com.teammoeg.frostedheart.content.town.provider.ITownProviderSerializable;
import com.teammoeg.frostedheart.infrastructure.gen.FHRegistrate;
import com.teammoeg.frostedheart.restarter.TssapProtocolHandler;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedheart.content.world.FHBiomeModifiers;
import com.teammoeg.frostedheart.content.world.FHBiomes;
import com.teammoeg.frostedheart.content.world.FHFeatures;
import com.teammoeg.frostedheart.util.FHRemote;
import com.teammoeg.frostedheart.util.FHVersion;

import com.yanny.age.stone.subscribers.ItemSubscriber;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameRules.IntegerValue;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;
import net.minecraftforge.fml.event.lifecycle.InterModProcessEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.MarkerManager;

import java.io.File;

@Mod(FHMain.MODID)
public class FHMain {

	// CConstants
	public static final String MODID = "frostedheart";
	public static final String ALIAS = "fh";
	public static final String TWRID = "twr";
	public static final String MODNAME = "Frosted Heart";
	public static final String MODPACK = "The Winter Rescue";

    /** World-local approval requirement for custom town seals. */
    public static final GameRules.Key<GameRules.BooleanValue> TOWN_SEAL_REVIEW = GameRules.register(
            "fhTownSealReview", GameRules.Category.MISC, GameRules.BooleanValue.create(false));

	// Logger
	public static final Logger LOGGER = LogManager.getLogger(MODNAME + " (" + MODPACK + ")");
	public static final Marker VERSION_CHECK = MarkerManager.getMarker("Version Check");
	public static final Marker INIT = MarkerManager.getMarker("Init");
	public static final Marker SETUP = MarkerManager.getMarker("Setup");
	public static final Marker COMMON_INIT = MarkerManager.getMarker("Common").addParents(INIT);
	public static final Marker CLIENT_INIT = MarkerManager.getMarker("Client").addParents(INIT);
	public static final Marker COMMON_SETUP = MarkerManager.getMarker("Common").addParents(SETUP);
	public static final Marker CLIENT_SETUP = MarkerManager.getMarker("Client").addParents(SETUP);

	// Remote
	public static FHRemote remote;
	public static FHRemote local;


	// Update
	public static File lastbkf;
	public static File lastServerConfig;
	public static boolean saveNeedUpdate;

	// Registrate
	public static final FHRegistrate REGISTRATE = FHRegistrate.create(MODID);
	static {
	/*	REGISTRATE.setTooltipModifierFactory(item -> {
			return new ItemDescription.Modifier(item, TooltipHelper.Palette.STANDARD_CREATE)
				.andThen(new FoodTempStats(item))
				.andThen(TooltipModifier.mapNull(FoodNutritionStats.create(item)))
				.andThen(TooltipModifier.mapNull(PlantTempStats.create(item)))
				.andThen(TooltipModifier.mapNull(EquipmentTempStats.create(item)))
				.andThen(TooltipModifier.mapNull(KineticStats.create(item)));
		});
		FHTooltips.registerTooltipModifiers();*/
	}

	public static ResourceLocation rl(String path) {
		return new ResourceLocation(MODID, path);
	}

	/**
	 * Do all initialization that does not require deferred registers to be filled.
	 */
	public FHMain() {
		IEventBus mod = FMLJavaModLoadingContext.get().getModEventBus();
		IEventBus forge = MinecraftForge.EVENT_BUS;
		CompatModule.enableCompatModule();

		// Config
		LOGGER.info(COMMON_INIT, "Loading Config");
		FHConfig.register();
		mod.addListener(FHConfig::onConfigLoading);
		mod.addListener(FHConfig::onConfigReloading);

		// FH Remote Version Check
		LOGGER.info(VERSION_CHECK, "Checking for updates");
		TssapProtocolHandler.init();
		local = new FHRemote.FHLocal();
		remote = new FHRemote();
		
		LOGGER.info(VERSION_CHECK, "Check completes. Running on version " + local.fetchVersion().resolve().orElse(FHVersion.empty).getOriginal());

		// Registrate
		LOGGER.info(COMMON_INIT, "Registering Registrate");
		REGISTRATE.registerEventListeners(mod);

		// Init
		LOGGER.info(COMMON_INIT, "Initializing " + MODNAME);
		FHTags.init();
		FHItems.init();
		FHProps.init();
		FHBlocks.init();
		FHBlockEntityTypes.init();
		FHBiomes.init();
		FHPredicates.init();
		MachineTypes.init();
		ChordaMetaEvents.IE_REGISTRY.addListener(() -> FHMultiblocks::registerMultiblocks);
		// Compat init
		LOGGER.info(COMMON_INIT, "Initializing Mod Compatibilities");

		FHSpecialDataTypes.init();
		if (CompatModule.isCreateLoaded())
			CreateCompat.init();
		//if (CompatModule.isTetraLoaded())
		//	TetraCompat.init();
		if (CompatModule.isFTBQLoaded()) {
			FHRewardTypes.init();
            com.teammoeg.frostedheart.content.scenario.trigger.QuestConditions.register();
        }
		//if (CompatModule.isFTBTLoaded())
		//	FTBTeamsEvents.init();
		if (CompatModule.isCauponaLoaded())
			forge.addListener(NutritionEvents::gatherNutritionFromSoup);
		// Deferred Registration
		// Order doesn't matter here, as that's why we use deferred registers
		// See ForgeRegistries for more info
		LOGGER.info(COMMON_INIT, "Registering Deferred Registers");
		FHEntityTypes.ENTITY_TYPES.register(mod);
		FHFluids.FLUIDS.register(mod);
		FHFluids.FLUID_TYPES.register(mod);
		FHMobEffects.EFFECTS.register(mod);
		FHParticleTypes.REGISTER.register(mod);
		FHBlockEntityTypes.REGISTER.register(mod);
		FHMenuTypes.CONTAINERS.register(mod);
		FHTabs.TABS.register(mod);
		FHItems.ITEMS.register(mod);
		FHBlocks.BLOCKS.register(mod);
		FHSoundEvents.SOUNDS.register(mod);
		FHRecipes.RECIPE_SERIALIZERS.register(mod);
		FHRecipes.RECIPE_TYPES.register(mod);
		FHRecipes.CRECIPE_SERIALIZERS.register(mod);
		FHRecipes.CRECIPE_TYPES.register(mod);
		FHFeatures.FEATURES.register(mod);
		FHFeatures.FHFoliagePlacerTypes.REGISTER.register(mod);
		FHBiomes.BIOME_REGISTER.register(mod);
		FHBiomeModifiers.BIOME_MODIFIERS.register(mod);
		FHAttributes.REGISTER.register(mod);
		FHLoot.LC_REGISTRY.register(mod);
		FHLoot.LM_REGISTRY.register(mod);
		FHCapabilities.setup();
		// Forge bus
		LOGGER.info(COMMON_INIT, "Registering Forge Event Listeners");
		// forge.register(new FHRecipeReloadListener(null));

		// Mod bus
		LOGGER.info(COMMON_INIT, "Registering Mod Event Listeners");
		mod.addListener(this::setup);
		mod.addListener(this::processIMC);
		mod.addListener(this::enqueueIMC);
		mod.addListener(this::loadComplete);

		// Client setup
		LOGGER.info(COMMON_INIT, "Proceeding to Client Initialization");
		if (FMLEnvironment.dist == Dist.CLIENT) {
			FHClient.init();
		}
	}

	/**
	 * Setup stuff that requires deferred registers to be filled.
	 * 
	 * @param event The event
	 */
	private void setup(final FMLCommonSetupEvent event) {
        event.enqueueWork(com.teammoeg.frostedheart.content.plc.PlcDisplay::register);
		if (CompatModule.isTetraLoaded()) event.enqueueWork(TetraStrataDrillItem::registerHeadModule);

        event.enqueueWork(() -> com.teammoeg.chorda.dataholders.team.CTeamDataManager.registerExtension(
                com.teammoeg.frostedheart.content.town.persistence.TownPersistenceAdapter::new));

		FHNetwork.INSTANCE.register();
		
		// modify default value
		GameRules.GAME_RULE_TYPES.put(GameRules.RULE_SPAWN_RADIUS, IntegerValue.create(0));
		event.enqueueWork(FHGameRules::init);

		//town stuff
		ITownProviderSerializable.registerAll();
		// Research institutes grant their teams knowledge capacity.
		com.teammoeg.frostedheart.content.town.buildings.institute.InstituteKnowledgeCapacity.register();
        com.teammoeg.frostedheart.content.town.buildings.institute.ResearchPostPlanner.register();
		// Only the boiling-water observation is shared with research, never the full contents of the pot.
		if (CompatModule.isCauponaLoaded()) {
			ObservationContributors.registerBlock(rl("stew_pot"), (observer, pos, state, entity, fields) -> {
				if (entity instanceof StewPotBlockEntity pot && pot.working && pot.proctype == StewPotBlockEntity.BOILING
						&& pot.getTank().getFluid().getFluid() == Fluids.WATER)
					fields.text("stew_pot", "boiling_water");
			});
		}
		// Observations of formed multiblocks and town building cores carry their state.
		com.teammoeg.frostedheart.content.research.observation.MultiblockObservationFields.register();
		com.teammoeg.frostedheart.content.research.observation.TownBuildingObservationFields.register();
		// Observations of a Heater Vest or a cage tell what is inside.
		com.teammoeg.frostedheart.content.research.observation.CarriedItemObservationFields.register();
		// Refugees and villagers name what the observer holds up.
		com.teammoeg.frostedheart.content.research.observation.RefugeeObservationFields.register();

		// stupid vanilla
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHBlocks.RYE_BLOCK.asItem(), 0.3f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHBlocks.WHITE_TURNIP_BLOCK.asItem(), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.dried_wolfberries.asItem(), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.rye.asItem(), 0.5f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.INULIN.asItem(), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.frozen_seeds.asItem(), 0.3f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.rye_flour.asItem(), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.raw_rye_bread.asItem(), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.rye_bread.asItem(), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.black_bread.asItem(), 0.1f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.vegetable_sawdust_soup.asItem(), 0.1f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.rye_sawdust_porridge.asItem(), 0.1f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.rye_porridge.asItem(), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.vegetable_soup.asItem(), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.military_rations.asItem(), 0.5f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.compressed_biscuits_pack.asItem(), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.compressed_biscuits.asItem(), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.packed_nuts.asItem(), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.dried_vegetables.asItem(), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.chocolate.asItem(), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.RAW_WHALE_MEAT.asItem(), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.COOKED_WHALE_MEAT.asItem(), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.SQUID_TENTACLES.asItem(), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.COOKED_SQUID_TENTACLES.asItem(), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.FOX_MEAT.asItem(), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.COOKED_FOX_MEAT.asItem(), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.WOLF_MEAT.asItem(), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.COOKED_WOLF_MEAT.asItem(), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.POLAR_BEAR_MEAT.asItem(), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.COOKED_POLAR_BEAR_MEAT.asItem(), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(FHItems.COOKED_POLAR_BEAR_MEAT.asItem(), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.BEEF, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.PORKCHOP, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.CHICKEN, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.COD, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.MUTTON, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.RABBIT, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.SALMON, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.COOKED_BEEF, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.COOKED_PORKCHOP, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.COOKED_CHICKEN, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.COOKED_COD, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.COOKED_MUTTON, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.COOKED_RABBIT, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.COOKED_SALMON, 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(Items.ROTTEN_FLESH, 0.6f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(CRegistryHelper.getItem(CPMain.rl("walnut_sapling")), 0.3f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(CRegistryHelper.getItem(CPMain.rl("fig_sapling")), 0.3f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(CRegistryHelper.getItem(CPMain.rl("wolfberry_sapling")), 0.3f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(CRegistryHelper.getItem(CPMain.rl("walnut_leaves")), 0.3f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(CRegistryHelper.getItem(CPMain.rl("fig_leaves")), 0.3f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(CRegistryHelper.getItem(CPMain.rl("wolfberry_leaves")), 0.3f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(CRegistryHelper.getItem(CPMain.rl("snail")), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(CRegistryHelper.getItem(CPMain.rl("plump_snail")), 0.8f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(CRegistryHelper.getItem(CPMain.rl("fig")), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(CRegistryHelper.getItem(CPMain.rl("walnut")), 0.65f);
		ComposterBlock.COMPOSTABLES.putIfAbsent(CRegistryHelper.getItem(CPMain.rl("wolfberries")), 0.65f);
		if(CompatModule.isStoneAgeLoaded()) {
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.cooked_auroch_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.cooked_fat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.cooked_boar_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.cooked_fowl_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.cooked_mammoth_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.cooked_mouflon_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.cooked_rhino_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.cooked_tiger_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.cooked_venison, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.auroch_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.fat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.boar_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.fowl_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.mammoth_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.mouflon_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.rhino_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.tiger_meat, 0.8f);
			ComposterBlock.COMPOSTABLES.putIfAbsent(ItemSubscriber.venison, 0.8f);
		}
	}

	/**
	 * Enqueue Inter-Mod Communication
	 * 
	 * @param event The event
	 */
	private void enqueueIMC(final InterModEnqueueEvent event) {
		CuriosCompat.sendIMCS();
        InterModComms.sendTo("dailykitchen", "wanted_food_reward",
                () -> (ObjIntConsumer<net.minecraft.server.level.ServerPlayer>) PlayerEnergy::rewardWantedFood);
	}

	/**
	 * Process Inter-Mod Communication
	 * 
	 * @param event The event
	 */
	private void processIMC(final InterModProcessEvent event) {

	}

	/**
	 * Stuff that needs to be done after everything is loaded. In general, not used.
	 * 
	 * @param event The event
	 */
	private void loadComplete(FMLLoadCompleteEvent event) {

	}
}
