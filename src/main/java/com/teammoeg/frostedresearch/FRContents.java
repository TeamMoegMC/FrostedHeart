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

package com.teammoeg.frostedresearch;

import java.util.Arrays;
import java.util.Collection;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.google.common.collect.ImmutableSet;
import com.teammoeg.chorda.CompatModule;
import com.teammoeg.chorda.creativeTab.TabType;
import com.teammoeg.chorda.item.CBlockItem;
import com.teammoeg.chorda.util.CFunctionUtils;
import com.teammoeg.frostedresearch.blocks.DrawingDeskBlock;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.blocks.FHBasePen;
import com.teammoeg.frostedresearch.blocks.FHReusablePen;
import com.teammoeg.frostedresearch.blocks.MechCalcBlock;
import com.teammoeg.frostedresearch.blocks.MechCalcTileEntity;
import com.teammoeg.frostedresearch.blocks.RubbingTool;
import com.teammoeg.frostedresearch.gui.drawdesk.DrawDeskContainer;
import com.teammoeg.frostedresearch.item.FRBaseItem;
import com.teammoeg.frostedresearch.item.UpgradePrototypeItem;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlock;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableMenu;
import com.teammoeg.frostedresearch.knowledge.experiment.BlastTrialBlock;
import com.teammoeg.frostedresearch.knowledge.experiment.TrialKilnBlock;
import com.teammoeg.frostedresearch.knowledge.experiment.TrialKilnBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.TrialKilnVariant;
import com.teammoeg.frostedresearch.knowledge.item.ResearchNoteItem;
import com.teammoeg.frostedresearch.knowledge.item.TrialKilnItem;
import com.teammoeg.frostedresearch.knowledge.item.MagnifyingGlassItem;
import com.teammoeg.frostedresearch.recipe.InspireRecipe;
import com.teammoeg.frostedresearch.recipe.ResearchPaperRecipe;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityType.BlockEntitySupplier;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class FRContents {

	public static class Blocks {

		public static final DeferredRegister<Block> REGISTER = DeferredRegister.create(
			ForgeRegistries.BLOCKS, FRMain.MODID);
		        public static final RegistryObject<com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceBlock> CONTROLLED_FURNACE = register("controlled_furnace", () -> new com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceBlock(BlockBehaviour.Properties.of().mapColor(MapColor.CLAY).sound(SoundType.STONE).strength(1.5f)));
		// DRAWING_DESK
		public static final RegistryObject<DrawingDeskBlock> DRAWING_DESK = register("drawing_desk", () -> new DrawingDeskBlock(
			BlockBehaviour.Properties.of()
				.mapColor(MapColor.WOOD)
				.sound(SoundType.WOOD)
				.strength(2, 6)
				.noOcclusion()));
		// EXPERIMENT_TABLE
		public static final RegistryObject<ExperimentTableBlock> EXPERIMENT_TABLE = register("experiment_table", () -> new ExperimentTableBlock(
			BlockBehaviour.Properties.of()
				.mapColor(MapColor.WOOD)
				.sound(SoundType.WOOD)
					.strength(2, 6)
					.noOcclusion()));
        // EXPERIMENT_BENCH: holds one stack inside an experiment space
        public static final RegistryObject<com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenchBlock> EXPERIMENT_BENCH = register("experiment_bench",
                () -> new com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenchBlock(BlockBehaviour.Properties.of()
                        .mapColor(MapColor.WOOD)
                        .sound(SoundType.WOOD)
                        .strength(2, 3)
                        .ignitedByLava()
                        .noOcclusion()),
                blk -> new com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenchBlock.BenchItem(blk, new Item.Properties()));
        public static final RegistryObject<BlastTrialBlock> SANDY_BLAST_TRIAL = register("sandy_blast_trial",
            () -> new BlastTrialBlock(BlockBehaviour.Properties.copy(net.minecraft.world.level.block.Blocks.FURNACE), false));
        public static final RegistryObject<BlastTrialBlock> REFRACTORY_BLAST_TRIAL = register("refractory_blast_trial",
            () -> new BlastTrialBlock(BlockBehaviour.Properties.copy(net.minecraft.world.level.block.Blocks.FURNACE), true));
        public static final RegistryObject<Block> CRACKED_BLAST_TRIAL = register("cracked_blast_trial",
            () -> new Block(BlockBehaviour.Properties.copy(net.minecraft.world.level.block.Blocks.BRICKS)),
            block -> new CBlockItem(block, new Item.Properties(), Tabs.BLOCK_TAB_TYPE) {
                @Override public net.minecraft.world.InteractionResult onItemUseFirst(net.minecraft.world.item.ItemStack stack,
                        net.minecraft.world.item.context.UseOnContext context) {
                    if (!(context.getLevel().getBlockState(context.getClickedPos()).getBlock() instanceof DrawingDeskBlock))
                        return net.minecraft.world.InteractionResult.PASS;
                    if (!context.getLevel().isClientSide
                            && context.getPlayer() instanceof net.minecraft.server.level.ServerPlayer player
                            && BlastTrialBlock.discoverBrick(player)) stack.shrink(1);
                    return net.minecraft.world.InteractionResult.sidedSuccess(context.getLevel().isClientSide);
                }
            });
        public static final RegistryObject<Block> SPENT_BLAST_TRIAL = register("spent_blast_trial",
            () -> new Block(BlockBehaviour.Properties.copy(net.minecraft.world.level.block.Blocks.BRICKS)));
        public static final RegistryObject<TrialKilnBlock> FIRING_PROTOTYPE = REGISTER.register("firing_prototype",
            () -> new TrialKilnBlock(BlockBehaviour.Properties.of()
                .mapColor(MapColor.CLAY).sound(SoundType.GRAVEL).strength(0.7f).noOcclusion()
                .lightLevel(state -> state.getValue(TrialKilnBlock.PHASE) == 1 ? 7 : 0)));
        public static final RegistryObject<com.teammoeg.frostedresearch.knowledge.experiment.PrototypeTuyereBlock> FLUID_PROTOTYPE = register("fluid_prototype", () -> new com.teammoeg.frostedresearch.knowledge.experiment.PrototypeTuyereBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_ORANGE).sound(SoundType.STONE).strength(1.5f).noOcclusion()),
            "prototype_tuyere", blk -> new CBlockItem(blk, new Item.Properties(), Tabs.BLOCK_TAB_TYPE) {
                @Override
                public String getDescriptionId() { return "block.frostedresearch.prototype_tuyere"; }
            });

        public static final RegistryObject<com.teammoeg.frostedresearch.knowledge.experiment.TrialExchangerBlock> TRIAL_EXCHANGER =
                register("trial_exchanger", () -> new com.teammoeg.frostedresearch.knowledge.experiment.TrialExchangerBlock(
                        BlockBehaviour.Properties.of().mapColor(MapColor.METAL).sound(SoundType.METAL).strength(1.5f).noOcclusion()));

        public static final RegistryObject<com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTankBlock> EXPERIMENT_TANK = register("experiment_tank",
            () -> new com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTankBlock(BlockBehaviour.Properties.of()
                .mapColor(MapColor.WOOD).sound(SoundType.WOOD).strength(1.5f).noOcclusion()));

		// MECHANICAL_CALCULATOR
		public static final RegistryObject<MechCalcBlock> MECHANICAL_CALCULATOR = CFunctionUtils.makeIf(CompatModule.isCreateLoaded(), ()->
			register("mechanical_calculator", () -> new MechCalcBlock(
			BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
				.sound(SoundType.METAL)
				.requiresCorrectToolForDrops()
				.strength(2, 10)
				.noOcclusion())));

		protected static <T extends Block> RegistryObject<T> register(String name, Supplier<T> block, String itemName, Function<T, Item> item) {
			RegistryObject<T> blk = REGISTER.register(name, block);
			Items.REGISTER.register(itemName, () -> item.apply(blk.get()));
			return blk;
		}

		protected static <T extends Block> RegistryObject<T> register(String name, Supplier<T> block) {
			return register(name, block, name, blk -> new CBlockItem(blk, new Item.Properties(), Tabs.BLOCK_TAB_TYPE));
		}

		protected static <T extends Block> RegistryObject<T> register(String name, Supplier<T> block, Function<T, Item> item) {
			return register(name, block, name, item);
		}
	}

	public static class Items {

		public static final DeferredRegister<Item> REGISTER = DeferredRegister.create(
			ForgeRegistries.ITEMS, FRMain.MODID);
        public static final RegistryObject<Item> PROTOTYPE_PUMP = REGISTER.register("prototype_pump",
            () -> new CBlockItem(Blocks.FLUID_PROTOTYPE.get(), new Item.Properties(), Tabs.BLOCK_TAB_TYPE) {
                @Override public String getDescriptionId() { return "item.frostedresearch.prototype_pump"; }
                @Override public void registerBlocks(java.util.Map<Block, Item> map, Item item) {
                    // The tuyere stays the canonical block item for the shared block.
                }
            });
		public static final RegistryObject<Item> CRACKED_REFRACTORY_BRICK = REGISTER.register("cracked_refractory_brick", () -> new Item(new Item.Properties()));
		public static RegistryObject<RubbingTool> rubbing_tool = REGISTER
			.register("rubbing_tool", () -> new RubbingTool(new Item.Properties().durability(5).setNoRepair()));
		public static RegistryObject<FHBasePen> charcoal = REGISTER.register("charcoal", () -> new FHBasePen(new Item.Properties().durability(50).setNoRepair()));
		public static RegistryObject<FHReusablePen> quill_and_ink = REGISTER.register("quill_and_ink", () -> new FHReusablePen(new Item.Properties().durability(101).setNoRepair(), 1));
	    public static RegistryObject<FRBaseItem> rubbing_pad = REGISTER
            .register("rubbing_pad",()->new FRBaseItem(new Item.Properties().stacksTo(1)));
		public static RegistryObject<FRBaseItem> intelligence = REGISTER.register("intelligence", () -> new FRBaseItem(new Item.Properties()));
		public static final RegistryObject<ResearchNoteItem> RESEARCH_NOTE = REGISTER.register(
				"research_note", () -> new ResearchNoteItem(new Item.Properties()));
        public static final RegistryObject<com.teammoeg.frostedresearch.knowledge.item.ExperimentNotebookItem> EXPERIMENT_NOTEBOOK =
                REGISTER.register("experiment_notebook", com.teammoeg.frostedresearch.knowledge.item.ExperimentNotebookItem::new);
		public static final RegistryObject<UpgradePrototypeItem> UPGRADE_PROTOTYPE = REGISTER.register(
			"upgrade_prototype", () -> new UpgradePrototypeItem(new Item.Properties().stacksTo(1)));
        public static final RegistryObject<TrialKilnItem> TRIAL_KILN_CLAY_RICH = trialKiln(TrialKilnVariant.CLAY_RICH);
        public static final RegistryObject<TrialKilnItem> TRIAL_KILN_SAND_RICH = trialKiln(TrialKilnVariant.SAND_RICH);
        public static final RegistryObject<TrialKilnItem> TRIAL_KILN_BALANCED = trialKiln(TrialKilnVariant.BALANCED);

        private static RegistryObject<TrialKilnItem> trialKiln(TrialKilnVariant variant) {
            return REGISTER.register(variant.itemPath(), () -> new TrialKilnItem(Blocks.FIRING_PROTOTYPE.get(), variant));
        }

        public static final RegistryObject<Item> FIRED_TRIAL_KILN = REGISTER.register("fired_trial_kiln", () -> new com.teammoeg.frostedresearch.knowledge.item.TrialKilnSampleItem(new Item.Properties().stacksTo(1)));
        public static final RegistryObject<Item> CRACKED_TRIAL_KILN = REGISTER.register("cracked_trial_kiln", () -> new com.teammoeg.frostedresearch.knowledge.item.TrialKilnSampleItem(new Item.Properties().stacksTo(1)));

		public static final RegistryObject<MagnifyingGlassItem> MAGNIFYING_GLASS = REGISTER.register(
			"magnifying_glass", () -> new MagnifyingGlassItem(new Item.Properties().stacksTo(1)));
	}

	public static class BlockEntityTypes {
		public static final DeferredRegister<BlockEntityType<?>> REGISTER = DeferredRegister.create(
			ForgeRegistries.BLOCK_ENTITY_TYPES, FRMain.MODID);
		public static final RegistryObject<BlockEntityType<com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceBlockEntity>> CONTROLLED_FURNACE = REGISTER.register("controlled_furnace", makeType(com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceBlockEntity::new, Blocks.CONTROLLED_FURNACE::get));
		public static final RegistryObject<BlockEntityType<DrawingDeskTileEntity>> DRAWING_DESK = REGISTER.register(
			"drawing_desk", makeType(DrawingDeskTileEntity::new, Blocks.DRAWING_DESK::get));
		public static final RegistryObject<BlockEntityType<ExperimentTableBlockEntity>> EXPERIMENT_TABLE = REGISTER.register(
			"experiment_table", makeType(ExperimentTableBlockEntity::new, Blocks.EXPERIMENT_TABLE::get));
        public static final RegistryObject<BlockEntityType<com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenchBlockEntity>> EXPERIMENT_BENCH = REGISTER.register(
                "experiment_bench", makeType(com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenchBlockEntity::new, Blocks.EXPERIMENT_BENCH::get));
        public static final RegistryObject<BlockEntityType<BlastTrialBlock.Charge>> BLAST_TRIAL = REGISTER.register("blast_trial",
            makeType(BlastTrialBlock.Charge::new, Blocks.SANDY_BLAST_TRIAL::get, Blocks.REFRACTORY_BLAST_TRIAL::get));
        public static final RegistryObject<BlockEntityType<TrialKilnBlockEntity>> TRIAL_KILN = REGISTER.register(
            "trial_kiln", makeType(TrialKilnBlockEntity::new, Blocks.FIRING_PROTOTYPE::get));

        public static final RegistryObject<BlockEntityType<com.teammoeg.frostedresearch.knowledge.experiment.PrototypePumpBlockEntity>> PROTOTYPE_PUMP = REGISTER.register(
            "prototype_pump", makeType(com.teammoeg.frostedresearch.knowledge.experiment.PrototypePumpBlockEntity::new, Blocks.FLUID_PROTOTYPE::get));
        public static final RegistryObject<BlockEntityType<com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTankBlock.Entity>> EXPERIMENT_TANK = REGISTER.register(
            "experiment_tank", makeType(com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTankBlock.Entity::new, Blocks.EXPERIMENT_TANK::get));
        public static final RegistryObject<BlockEntityType<com.teammoeg.frostedresearch.knowledge.experiment.PrototypeTuyereBlockEntity>> PROTOTYPE_TUYERE = REGISTER.register(
            "prototype_tuyere", makeType(com.teammoeg.frostedresearch.knowledge.experiment.PrototypeTuyereBlockEntity::new, Blocks.FLUID_PROTOTYPE::get));
		public static final RegistryObject<BlockEntityType<MechCalcTileEntity>> MECH_CALC = CFunctionUtils.makeIf(CompatModule.isCreateLoaded(),()->REGISTER.register(
			"mechanical_calculator", makeType(MechCalcTileEntity::new, ()->Blocks.MECHANICAL_CALCULATOR.get())));

		private static <T extends BlockEntity> Supplier<BlockEntityType<T>> makeType(BlockEntitySupplier<T> create, Supplier<Block> valid) {
			return makeTypeMultipleBlocks(create, () -> ImmutableSet.of(valid.get()));
		}

		@SafeVarargs
		private static <T extends BlockEntity> Supplier<BlockEntityType<T>> makeType(BlockEntitySupplier<T> create, Supplier<Block>... valid) {
			return makeTypeMultipleBlocks(create, () -> Arrays.stream(valid).map(Supplier::get).collect(Collectors.toList()));
		}

		private static <T extends BlockEntity> Supplier<BlockEntityType<T>> makeTypeMultipleBlocks(BlockEntitySupplier<T> create, Supplier<Collection<Block>> valid) {
			return () -> new BlockEntityType<>(create, ImmutableSet.copyOf(valid.get()), null);
		}

	}

	public static class Tabs {

		public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, FRMain.MODID);
		// Building blocks Tab
		public static final RegistryObject<CreativeModeTab> BUILDING_BLOCKS = TABS.register("main",
			() -> CreativeModeTab
				.builder()
				.withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
				.icon(() -> new ItemStack(Blocks.DRAWING_DESK.get()))
				.title(Lang.translateKey("itemGroup.frostedresearch.main"))
				.build());
		public static final TabType BLOCK_TAB_TYPE = new TabType(BUILDING_BLOCKS);
	}

	public static class MenuTypes {

		@FunctionalInterface
		public interface BEMenuFactory<T extends AbstractContainerMenu, BE extends BlockEntity> {
			T get(int id, Inventory inventoryPlayer, BE tile);
		}

		public static final DeferredRegister<MenuType<?>> CONTAINERS = DeferredRegister.create(ForgeRegistries.MENU_TYPES,
			FRMain.MODID);
		public static final RegistryObject<MenuType<com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceMenu>> CONTROLLED_FURNACE = register(com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceBlockEntity.class,"controlled_furnace",com.teammoeg.frostedresearch.knowledge.furnace.ControlledFurnaceMenu::new);
		public static final RegistryObject<MenuType<DrawDeskContainer>> DRAW_DESK = register(DrawingDeskTileEntity.class, ("draw_desk"), DrawDeskContainer::new);
		public static final RegistryObject<MenuType<ExperimentTableMenu>> EXPERIMENT_TABLE = register(ExperimentTableBlockEntity.class, "experiment_table", ExperimentTableMenu::new);

		@SuppressWarnings("unchecked")
		public static <T extends AbstractContainerMenu, BE extends BlockEntity> RegistryObject<MenuType<T>> register(Class<BE> BEClass, String name, BEMenuFactory<T, BE> factory) {
			return CONTAINERS.register(name, () -> IForgeMenuType.create((id, inv, pb) -> {
				BlockEntity be = inv.player.level().getBlockEntity(pb.readBlockPos());
				if (BEClass.isInstance(be))
					return factory.get(id, inv, (BE) be);
				return null;
			}));
		}

	}

	public static class Recipes {
		public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS = DeferredRegister.create(
			ForgeRegistries.RECIPE_SERIALIZERS, FRMain.MODID);
		public static final DeferredRegister<RecipeType<?>> RECIPE_TYPES = DeferredRegister.create(
			ForgeRegistries.RECIPE_TYPES, FRMain.MODID);
		public static final RegistryObject<RecipeType<com.teammoeg.frostedresearch.knowledge.furnace.ControlledFiringRecipe>> CONTROLLED_FIRING = createRecipeType("controlled_firing");
        public static final RegistryObject<RecipeSerializer<?>> CONTROLLED_FIRING_SERIALIZER = RECIPE_SERIALIZERS.register("controlled_firing",com.teammoeg.frostedresearch.knowledge.furnace.ControlledFiringRecipe.Serializer::new);
		static {
			ResearchPaperRecipe.TYPE = createRecipeType("paper");
			ResearchPaperRecipe.SERIALIZER = RECIPE_SERIALIZERS.register("paper", ResearchPaperRecipe.Serializer::new);
			InspireRecipe.SERIALIZER = RECIPE_SERIALIZERS.register("inspire", InspireRecipe.Serializer::new);
			InspireRecipe.TYPE = createRecipeType("inspire");
		}

		public static <T extends Recipe<?>> RegistryObject<RecipeType<T>> createRecipeType(String name) {
			return RECIPE_TYPES.register(name, () -> RecipeType.simple(new ResourceLocation(FRMain.MODID, name)));
		}
	}
	public static class Sounds{
	    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, FRMain.MODID);
	    public static final RegistryObject<SoundEvent> MC_BELL = makeReference("mc_bell");
	    public static final RegistryObject<SoundEvent> MC_ROLL = makeReference("mc_roll");
        /**
         * Experiment table: a run starts, pauses, resumes or finishes; a previewed site turns green; a check line flips.
         */
        public static final RegistryObject<SoundEvent> EXPERIMENT_START = makeReference("experiment_start");
        public static final RegistryObject<SoundEvent> EXPERIMENT_PAUSE = makeReference("experiment_pause");
        public static final RegistryObject<SoundEvent> EXPERIMENT_RESUME = makeReference("experiment_resume");
        public static final RegistryObject<SoundEvent> EXPERIMENT_COMPLETE = makeReference("experiment_complete");
        public static final RegistryObject<SoundEvent> EXPERIMENT_READY = makeReference("experiment_ready");
        public static final RegistryObject<SoundEvent> EXPERIMENT_CHECK = makeReference("experiment_check");
        /**
         * Experiment bench: an item is put on it or taken off, a locked bench refuses, a product appears.
         */
        public static final RegistryObject<SoundEvent> EXPERIMENT_BENCH_PUT = makeReference("experiment_bench_put");
        public static final RegistryObject<SoundEvent> EXPERIMENT_BENCH_TAKE = makeReference("experiment_bench_take");
        public static final RegistryObject<SoundEvent> EXPERIMENT_BENCH_LOCKED = makeReference("experiment_bench_locked");
        public static final RegistryObject<SoundEvent> EXPERIMENT_BENCH_PRODUCT = makeReference("experiment_bench_product");
	    public static RegistryObject<SoundEvent> makeReference(String name){
	    	return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(FRMain.rl(name)));
	    }
	}
	public FRContents() {

	}
	public static void init(IEventBus mod) {
		Blocks.REGISTER.register(mod);
		Items.REGISTER.register(mod);
		BlockEntityTypes.REGISTER.register(mod);
		Tabs.TABS.register(mod);
		MenuTypes.CONTAINERS.register(mod);
		Recipes.RECIPE_SERIALIZERS.register(mod);
		Recipes.RECIPE_TYPES.register(mod);
		Sounds.SOUNDS.register(mod);
	}

}
