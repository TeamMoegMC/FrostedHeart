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

import com.teammoeg.frostedheart.content.town.building.AbstractTownBuilding;
import java.util.ArrayList;
import com.teammoeg.frostedheart.content.town.building.TownOutputBuffer;
import com.teammoeg.frostedheart.content.town.resource.ItemStackResourceKey;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import static com.teammoeg.frostedheart.content.town.building.BuildingRecordsCodec.strict;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.frostedheart.content.town.ITownWithBuildings;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.TownMathFunctions;
import com.teammoeg.frostedheart.content.town.block.OccupiedZoneInfo;
import com.teammoeg.frostedheart.content.town.building.AbstractTownResidentWorkBuilding;
import com.teammoeg.frostedheart.content.town.building.TownProductionReportItem;
import com.teammoeg.frostedheart.content.town.building.TownProductionStopReason;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;

import lombok.Getter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBuilding.MiningInput;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.ItemStack;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBuilding.Deposit;
import java.util.Collections;
import java.util.Collection;

public class MineBaseBuilding extends AbstractTownResidentWorkBuilding {
    public record MiningDailyReport(
            boolean hasData,
            double requested,
            double extracted,
            List<TownProductionReportItem> items,
            TownProductionStopReason stopReason
    ) {
        public static final MiningDailyReport EMPTY =
                new MiningDailyReport(false, 0.0, 0.0, List.of(), TownProductionStopReason.NONE);
        public static final Codec<MiningDailyReport> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                strict(Codec.BOOL).optionalFieldOf("hasData", false).forGetter(MiningDailyReport::hasData),
                strict(Codec.DOUBLE).optionalFieldOf("requested", 0.0).forGetter(MiningDailyReport::requested),
                strict(Codec.DOUBLE).optionalFieldOf("extracted", 0.0).forGetter(MiningDailyReport::extracted),
                strict(TownProductionReportItem.CODEC.listOf()).optionalFieldOf("items", List.of()).forGetter(MiningDailyReport::items),
                strict(TownProductionStopReason.CODEC).optionalFieldOf("stopReason", TownProductionStopReason.NONE)
                        .forGetter(MiningDailyReport::stopReason)
        ).apply(instance, MiningDailyReport::new));

        public MiningDailyReport {
            requested = sanitize(requested);
            extracted = Math.min(requested, sanitize(extracted));
            items = List.copyOf(items);
            stopReason = stopReason == null ? TownProductionStopReason.NONE : stopReason;
        }

        public double produced() {
            return items.stream().mapToDouble(TownProductionReportItem::produced).sum();
        }

        public double stored() {
            return items.stream().mapToDouble(TownProductionReportItem::stored).sum();
        }


        // EMPTY can initialize before the enclosing building's codec during save loading.
        private static double sanitize(double value) {
            return Double.isFinite(value) ? Math.max(0.0, value) : 0.0;
        }
    }

    public record MiningForecast(
            double totalProductivity,
            double requested,
            double extractable,
            TownProductionStopReason stopReason
    ) {}

	public static final MapCodec<MineBaseBuilding> MAP_CODEC = AbstractTownBuilding.named(RecordCodecBuilder.mapCodec(t -> t.group(
                    strict(BlockPos.CODEC).optionalFieldOf("pos",BlockPos.ZERO).forGetter(o -> o.pos),
                    strict(Codec.BOOL).optionalFieldOf("initialized", false).forGetter(o -> o.isInitialized()),
                    strict(Codec.BOOL).optionalFieldOf("isStructureValid",false).forGetter(o -> o.isStructureValid()),
                    strict(OccupiedZoneInfo.CODEC).optionalFieldOf("occupiedVolume",OccupiedZoneInfo.EMPTY).forGetter(o -> o.getOccupiedVolume()),
                    strict(Codec.list(UUIDUtil.CODEC)).optionalFieldOf("residentsID",List.of()).forGetter(o -> new ArrayList<>(o.getResidentsID())),
                    strict(Codec.INT).optionalFieldOf("area",0).forGetter(o -> o.getArea()),
                    strict(Codec.INT).optionalFieldOf("volume",0).forGetter(o -> o.getVolume()),

					strict(Codec.INT).optionalFieldOf("maxResidents",0).forGetter(o -> o.getMaxResidents()),

                    strict(Codec.list(BlockPos.CODEC)).optionalFieldOf("linkedMines", new ArrayList<>())
                            .forGetter(o -> o.getLinkedMines() == null ? new ArrayList<>() : new ArrayList<>(o.getLinkedMines())),
                    strict(MiningDailyReport.CODEC).optionalFieldOf("dailyReport", MiningDailyReport.EMPTY)
                            .forGetter(MineBaseBuilding::getDailyReport),
                    strict(TownOutputBuffer.CODEC).optionalFieldOf("outputBuffer", Map.of())
                            .forGetter(o -> o.outputBuffer.items())
			)
			.apply(t, MineBaseBuilding::new)));
        public static final Codec<MineBaseBuilding> CODEC = MAP_CODEC.codec();


	@Getter
	private int area;
	@Getter
	private int volume;

    private Set<BlockPos> linkedMines = new HashSet<>();
    @Getter
    private MiningDailyReport dailyReport = MiningDailyReport.EMPTY;
    @Getter
    private final TownOutputBuffer outputBuffer = new TownOutputBuffer();

	public void setArea(int area) {
	    if (this.area == area) {
	        return;
	    }
	    this.area = area;
	    fireChange();
	}
	public void setVolume(int volume) {
	    if (this.volume == volume) {
	        return;
	    }
	    this.volume = volume;
	    fireChange();
	}


	public MineBaseBuilding(BlockPos pos) {
		super(pos);
	}

	@Override
	public boolean isBuildingWorkable() {
		return super.isBuildingWorkable();
	}

	/**
	 * Full constructor matching the CODEC definition for serialization/deserialization.
	 * 
	 * @param pos the block position
	 * @param isStructureValid whether the structure is valid
	 * @param occupiedVolume the occupied area
	 * @param residentsID list of resident UUIDs (will be converted to Set)
	 * @param area the area
	 * @param volume the volume
	 * @param maxResidents the maximum residents
	 */
	public MineBaseBuilding(BlockPos pos, boolean initialized,
                            boolean isStructureValid, OccupiedZoneInfo occupiedVolume,
                            java.util.List<UUID> residentsID, int area, int volume,
                            int maxResidents, List<BlockPos> linkedMines,
                            MiningDailyReport dailyReport, Map<ItemStackResourceKey, Double> pending) {
		super(pos);
        this.setInitialized(initialized);
		this.setIsStructureValid(isStructureValid);
		this.internalSetOccupiedVolume(occupiedVolume);
		this.residentsID = new HashSet<>(residentsID);
		this.setArea(area);
		this.setVolume(volume);
        this.setMaxResidents(maxResidents);
        this.linkedMines = new HashSet<>(linkedMines);
        pending.forEach(outputBuffer::add);
        this.dailyReport = dailyReport == null ? MiningDailyReport.EMPTY : dailyReport;
	}

	@Override
	public boolean work(ITownWithBuildings town, ServerLevel world) {

        if (!(town instanceof TeamTown teamTown)) {
            throw new IllegalArgumentException("MineBaseBuilding ERROR: Can't work in non-team town :" + town);
        }

        if (outputBuffer.blocked()) {
            outputBuffer.deliver(teamTown.getResourceHolder());
            if (outputBuffer.blocked()) {
                setDailyReport(new MiningDailyReport(true, 0, 0, List.of(), TownProductionStopReason.OUTPUT_BLOCKED));
                return false;
            }
            fireChange();
        }

        List<Resident> workingResidents = residentsID.stream()
                .map(id -> teamTown.getResident(id).orElse(null))
                .filter(Objects::nonNull)
                .toList();
        // 1. Requested extraction units per town day, before block loot rolls.
        double totalProductivity = 0.0;
        for (Resident r : workingResidents) {
            double productivity = getResidentScore(r);
            if (productivity > 0.0) totalProductivity += productivity;
        }
        double requestedOutputPerDay = MiningDailyModel.requestedOutput(
                totalProductivity,
                FHConfig.SERVER.TOWN.MINING.baseOutputPerStandardWorkerDay.get());
        if (requestedOutputPerDay <= 0.0) {
            setDailyReport(new MiningDailyReport(true, 0.0, 0.0, List.of(),
                    TownProductionStopReason.NO_ELIGIBLE_WORKERS));
            return false;
        }

        var sources = miningSources(teamTown);
        double grandTotal = sources.values().stream().mapToDouble(MineBaseBuilding::weightSum).sum();
        if (grandTotal <= 0.0) {
            setDailyReport(new MiningDailyReport(true, requestedOutputPerDay, 0.0, List.of(),
                    TownProductionStopReason.NO_USABLE_MINES));
            return false;
        }

        // 3. 逐区块开采
        boolean performedWork = false;
        double extractedTotal = 0.0;
        for (var entry : sources.entrySet()) {
            Deposit source = entry.getKey();
            Map<MiningInput, Integer> weights = entry.getValue();
            double weightSum = weightSum(weights);
            double desired = MiningDailyModel.weightedShare(
                    requestedOutputPerDay, weightSum, grandTotal);

            // 使用 TeamTown 的封装方法
            double actual = teamTown.pickTerrainResource(source.type(), source.key(), desired);
            if (actual <= 0.0) continue;
            performedWork = true;
            extractedTotal += actual;

            for (var wEntry : weights.entrySet()) {
                double units = MiningDailyModel.weightedShare(
                        actual, wEntry.getValue(), weightSum);
                collectDrops(world, wEntry.getKey(), units);
            }
        }
        var delivered = outputBuffer.deliver(teamTown.getResourceHolder());
        TownProductionStopReason stopReason =
                performedWork && extractedTotal + 1.0e-9 >= requestedOutputPerDay
                        ? TownProductionStopReason.NONE
                        : TownProductionStopReason.TERRAIN_DEPLETED;
        setDailyReport(new MiningDailyReport(
                true,
                requestedOutputPerDay,
                extractedTotal,
                delivered,
                outputBuffer.blocked() ? TownProductionStopReason.OUTPUT_BLOCKED : stopReason
        ));
        if (performedWork) {
            FHConfig.Server.Town.ResidentProgression progression =
                    FHConfig.SERVER.TOWN.RESIDENT_PROGRESSION;
            for (Resident resident : workingResidents) {
                resident.recordDailyActivity(
                        FHConfig.SERVER.TOWN.MINING.physicalActivity.get(),
                        FHConfig.SERVER.TOWN.MINING.learningActivity.get());
                resident.gainDailyWorkProficiency(
                        MineBaseBuilding.class,
                        progression.proficiencyGrowthAtZeroPerWorkday.get(),
                        progression.minimumProficiencyGrowthPerWorkday.get());
            }
        }
		return performedWork;
	}

    /** Use the live block loot table without breaking blocks or spawning drops in the world. */
    private void collectDrops(ServerLevel world, MiningInput input, double units) {
        if (!(input.material() instanceof Block ore)) {
            outputBuffer.add(new ItemStackResourceKey(input.material().asItem()), units);
            return;
        }
        var state = ore.defaultBlockState();
        var tool = new ItemStack(Items.NETHERITE_PICKAXE);
        if (state.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(state)) return;
        // The town ledger supports fractional work. Roll the last fraction once and scale its stacks.
        for (double left = units; left > 0; left -= 1) {
            double share = Math.min(1, left);
            for (var drop : Block.getDrops(state, world, input.origin(), null, null, tool)) {
                if (!drop.isEmpty()) outputBuffer.add(new ItemStackResourceKey(drop), drop.getCount() * share);
            }
        }
    }

    private static double weightSum(Map<MiningInput, Integer> weights) {
        return weights.values().stream().mapToDouble(Integer::doubleValue).sum();
    }

    private Map<Deposit, Map<MiningInput, Integer>> miningSources(TeamTown town) {
        Map<Deposit, Map<MiningInput, Integer>> sources = new HashMap<>();
        for (BlockPos pos : linkedMines) {
            if (town.getTownBuilding(pos).orElse(null) instanceof MineBuilding mine && mine.isBuildingWorkable())
                mine.collectWeights(town, sources);
        }
        return sources;
    }

    public MiningForecast getForecast(TeamTown town) {
        if (outputBuffer.blocked()) return new MiningForecast(0, 0, 0, TownProductionStopReason.OUTPUT_BLOCKED);
        double totalProductivity = residentsID.stream()
                .map(id -> town.getResident(id).orElse(null))
                .filter(Objects::nonNull)
                .filter(this::canResidentWork)
                .mapToDouble(this::getResidentScore)
                .filter(value -> value > 0.0)
                .sum();
        double requested = MiningDailyModel.requestedOutput(
                totalProductivity,
                FHConfig.SERVER.TOWN.MINING.baseOutputPerStandardWorkerDay.get());
        if (requested <= 0.0) {
            return new MiningForecast(totalProductivity, 0.0, 0.0,
                    TownProductionStopReason.NO_ELIGIBLE_WORKERS);
        }

        var sources = miningSources(town);
        double totalWeight = sources.values().stream().mapToDouble(MineBaseBuilding::weightSum).sum();
        if (totalWeight <= 0.0) {
            return new MiningForecast(totalProductivity, requested, 0.0,
                    TownProductionStopReason.NO_USABLE_MINES);
        }

        double extractable = 0.0;
        for (var entry : sources.entrySet()) {
            double desired = MiningDailyModel.weightedShare(
                    requested, weightSum(entry.getValue()), totalWeight);
            extractable += Math.min(desired,
                    entry.getKey().remaining(town));
        }
        return new MiningForecast(totalProductivity, requested, extractable,
                extractable + 1.0e-9 >= requested
                        ? TownProductionStopReason.NONE
                        : TownProductionStopReason.TERRAIN_DEPLETED);
    }

    private void setDailyReport(MiningDailyReport dailyReport) {
        this.dailyReport = dailyReport == null ? MiningDailyReport.EMPTY : dailyReport;
        fireChange();
    }


    @Override
    public double getResidentScore(Resident resident) {
        FHConfig.Server.Town.Mining config = FHConfig.SERVER.TOWN.MINING;
        return TownMathFunctions.linearResidentProductivity(
                new double[]{
                        resident.getHealth(),
                        resident.getMental(),
                        resident.getStrength(),
                        resident.getIntelligence()
                },
                new double[]{
                        config.healthWeight.get(),
                        config.mentalWeight.get(),
                        config.strengthWeight.get(),
                        config.intelligenceWeight.get()
                },
                resident.getWorkProficiency(MineBaseBuilding.class),
                config.productivityAtAttributeZero.get(),
                config.productivityAtAttributeHundred.get(),
                config.maximumProficiency.get(),
                config.bonusAtMaximumProficiency.get(),
                config.minimumResidentProductivity.get(),
                config.maximumResidentProductivity.get()
        );
    }

    public void replaceLinkedMines(Collection<BlockPos> mines) {
        Set<BlockPos> next = new HashSet<>(mines);
        if (next.equals(linkedMines)) return;
        linkedMines = next;
        fireChange();
    }

    public void clearLinkedMines() {
        if (linkedMines != null && !linkedMines.isEmpty()) {
            linkedMines.clear();
            fireChange();
        }
    }

    public void addLinkedMine(BlockPos pos) {
        if (linkedMines == null) {
            linkedMines = new HashSet<>();
        }
        if (linkedMines.add(pos)) {
            fireChange();
        }
    }

    public void removeLinkedMine(BlockPos pos) {
        if (linkedMines != null && linkedMines.remove(pos)) {
            fireChange();
        }
    }

    public Set<BlockPos> getLinkedMines() {
        return Collections.unmodifiableSet(linkedMines);
    }

    public int getConnectionRadius() {
        return FHConfig.SERVER.TOWN.MINING.connectionRadiusBlocks.get();
    }
}
