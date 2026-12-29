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

package com.teammoeg.frostedheart.content.town.buildings.mine;

import java.util.HashMap;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.world.OreSeam;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.terrainresource.TerrainResourceType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ItemLike;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import static com.teammoeg.frostedheart.content.town.building.BuildingRecordsCodec.strict;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.chorda.util.CDistHelper;
import com.teammoeg.chorda.util.CUtils;
import com.teammoeg.frostedheart.content.town.ITownWithBuildings;
import com.teammoeg.frostedheart.content.town.block.OccupiedZoneInfo;
import com.teammoeg.frostedheart.content.town.building.AbstractTownBuilding;

import lombok.Getter;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

public class MineBuilding extends AbstractTownBuilding {

	public static final MapCodec<MineBuilding> MAP_CODEC = AbstractTownBuilding.named(RecordCodecBuilder.mapCodec(t -> t.group(
                    strict(BlockPos.CODEC).optionalFieldOf("pos",BlockPos.ZERO).forGetter(o -> o.pos),
                    strict(Codec.BOOL).optionalFieldOf("initialized", false).forGetter(o -> o.isInitialized()),
                    strict(Codec.BOOL).optionalFieldOf("isStructureValid",false).forGetter(o -> o.isStructureValid()),
                    strict(OccupiedZoneInfo.CODEC).optionalFieldOf("occupiedVolume",OccupiedZoneInfo.EMPTY).forGetter(o -> o.getOccupiedVolume()),
					strict(Codec.DOUBLE).optionalFieldOf("rating",0D).forGetter(o -> o.getRating()),
					strict(Codec.STRING).optionalFieldOf("biomePath","minecraft:plains")
                            .forGetter(o -> o.getBiomePath().toString()),
                    strict(Codec.unboundedMap(Codec.STRING, Codec.LONG)).optionalFieldOf("seamCells", Map.of())
                            .forGetter(o -> o.seamCells)
					)
			.apply(t, MineBuilding::new)));
        public static final Codec<MineBuilding> CODEC = MAP_CODEC.codec();


	private static final Map<ResourceLocation, Map<Item,  Integer>> BIOME_RESOURCES = new HashMap<>();
    private Map<String, Long> seamCells = Map.of();

    /** Read POI sections only. Multiple markers of one seam do not increase its share. */
    public void refreshSeams(ServerLevel level) {
        Map<String, Long> found = new HashMap<>();
        if (level.dimension() == Level.OVERWORLD) {
            ChunkPos center = new ChunkPos(getPos());
            var manager = level.getPoiManager();
            var ids = FHBlocks.ORE_SEAMS.stream()
                    .map(seam -> new ResourceLocation(FHMain.MODID, seam.id())).toList();
            ChunkPos.rangeClosed(center, 2)
                    .flatMap(chunk -> manager.getInChunk(type -> ids.stream().anyMatch(type::is),
                            chunk, PoiManager.Occupancy.ANY))
                    .forEach(poi -> {
                        String id = poi.getPoiType().unwrapKey().orElseThrow().location().getPath();
                        found.putIfAbsent(id, OreSeam.reserveKey(poi.getPos()).toLong());
                    });
        }
        if (!seamCells.equals(found)) {
            seamCells = Map.copyOf(found);
            fireChange();
        }
    }

    /** Ordinary reserves belong to chunks. Seam reserves belong to generation cells. */
    public record Deposit(TerrainResourceType type, ChunkPos key) {
        public double remaining(TeamTown town) {
            return town == null ? type.getResourcePerSq() : town.getRemainingTerrainResource(type, key);
        }
    }

    public boolean hasSeam() {
        return !seamCells.isEmpty();
    }

    /** One key per shared reserve, regardless of the number of markers in range. */
    public java.util.Set<Deposit> deposits() {
        var keys = new java.util.HashSet<Deposit>();
        keys.add(new Deposit(TerrainResourceType.ORE, new ChunkPos(getPos())));
        for (long cell : seamCells.values())
            keys.add(new Deposit(TerrainResourceType.ORE_SEAM, new ChunkPos(cell)));
        return keys;
    }

    public double capacity() {
        return deposits().stream().mapToDouble(source -> source.type().getResourcePerSq()).sum();
    }

    public double remaining(TeamTown town) {
        return deposits().stream().mapToDouble(source -> source.remaining(town)).sum();
    }

    /** A biome recipe supplies an item directly. A seam supplies a block to mine at this site. */
    public record MiningInput(ItemLike material, BlockPos origin) {}

    /** Keep biome and seam outputs separate until their own virtual reserves are charged. */
    public void collectWeights(TeamTown town, Map<Deposit, Map<MiningInput, Integer>> target) {
        Deposit ordinary = new Deposit(TerrainResourceType.ORE, new ChunkPos(getPos()));
        if (!hasSeam() || ordinary.remaining(town) > 0) {
            var weights = target.computeIfAbsent(ordinary, ignored -> new HashMap<>());
            getWeights(biomePath).forEach((item, weight) -> weights.merge(new MiningInput(item, getPos()), weight, Integer::sum));
        }
        if (!hasSeam()) return;
        for (var seam : FHBlocks.ORE_SEAMS) {
            Long cell = seamCells.get(seam.id());
            if (cell == null) continue;
            Deposit source = new Deposit(TerrainResourceType.ORE_SEAM, new ChunkPos(cell));
            if (source.remaining(town) <= 0) continue;
            var weights = target.computeIfAbsent(source, ignored -> new HashMap<>());
            weights.merge(new MiningInput(seam.primary(), getPos()), seam.secondaryRarity() - 1, Integer::sum);
            weights.merge(new MiningInput(seam.secondary(), getPos()), 1, Integer::sum);
        }
    }

    public Map<Item, Integer> extractionWeights(TeamTown town) {
        Map<Deposit, Map<MiningInput, Integer>> sources = new HashMap<>();
        collectWeights(town, sources);
        Map<Item, Integer> result = new HashMap<>();
        sources.values().forEach(weights -> weights.forEach((input, weight) -> result.merge(input.material().asItem(), weight, Integer::sum)));
        return result;
    }

    private static Object loadedRecipeManager;
    public static final Map<Item, Integer> DEFAULT_RESOURCES = Map.of(
            Items.COBBLESTONE, 1,
            Items.COAL, 1
    );

	private ResourceLocation biomePath = new ResourceLocation("minecraft", "plains");

	@Getter
	private double rating;//might be removed

	public void setBiomePath(ResourceLocation biomePath) {
	    if (java.util.Objects.equals(this.biomePath, biomePath)) {
	        return;
	    }
	    this.biomePath = biomePath;
	    fireChange();
	}
	public void setRating(double rating) {
	    if (Double.compare(this.rating, rating) == 0) {
	        return;
	    }
	    this.rating = rating;
	    fireChange();
	}

	/** A mine is a remote dig site taken over by a mine base within reach, so it needs no road of its own. */
	@Override
	public boolean requiresRoad() {
		return false;
	}

	public MineBuilding(BlockPos pos) {
        super(pos);
    }

    /**
     * Full constructor matching the CODEC definition for serialization/deserialization.
     * 
     * @param pos the block position
     * @param isStructureValid whether the structure is valid
     * @param occupiedVolume the occupied area
     * @param rating the building rating
     * @param seamCells nearby seam IDs mapped to packed generation cell keys
     * @param biomePathString the biome path as string
     */
    public MineBuilding(BlockPos pos, boolean initialized, 
                        boolean isStructureValid, OccupiedZoneInfo occupiedVolume,
                        double rating, String biomePathString, Map<String, Long> seamCells) {
        super(pos);
        this.seamCells = Map.copyOf(seamCells);
        this.setInitialized(initialized);
        this.setIsStructureValid(isStructureValid);
        this.internalSetOccupiedVolume(occupiedVolume);
        this.setRating(rating);
        ResourceLocation decodedBiome = ResourceLocation.tryParse(biomePathString);
        this.setBiomePath(decodedBiome == null
                ? new ResourceLocation("minecraft", "plains")
                : decodedBiome);
    }

	private static void loadBiomeResources() {
        var currentManager = CDistHelper.getRecipeManager();
        if (currentManager == loadedRecipeManager) {
            return;
        }
        BIOME_RESOURCES.clear();
		for(BiomeMineResourceRecipe recipe : CUtils.filterRecipes(currentManager, BiomeMineResourceRecipe.TYPE)){
			ResourceLocation biomeID = recipe.biomeID;
			Map<Item, Integer> weights = recipe.weights;
			BIOME_RESOURCES.put(biomeID, Map.copyOf(weights));
		}
        loadedRecipeManager = currentManager;
	}

    // The integrated server and its client share this cache, including reload invalidation.
	public static synchronized Map<Item, Integer> getWeights(ResourceLocation biomeID){
		if(loadedRecipeManager != CDistHelper.getRecipeManager()){
			loadBiomeResources();
		}
		if(BIOME_RESOURCES.containsKey(biomeID)){
			return BIOME_RESOURCES.get(biomeID);
		}
		return DEFAULT_RESOURCES;
	}

    public static synchronized void invalidateRecipeCache() {
        loadedRecipeManager = null;
        BIOME_RESOURCES.clear();
    }

    public static synchronized boolean hasBiomeRecipe(ResourceLocation biomeID) {
        if (loadedRecipeManager != CDistHelper.getRecipeManager()) {
            loadBiomeResources();
        }
        return BIOME_RESOURCES.containsKey(biomeID);
    }

	@Override
	public boolean work(ITownWithBuildings town) {
		return super.work(town);
	}

    public ResourceLocation getBiomePath() {
        return biomePath;
    }

}
