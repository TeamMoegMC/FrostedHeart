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

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockBEHelper;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockBE;
import blusunrize.immersiveengineering.common.blocks.multiblocks.IETemplateMultiblock;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.multiblock.CMultiblockHelper;
import com.teammoeg.chorda.multiblock.components.IOwnerState;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.block.generator.GeneratorData;
import com.teammoeg.frostedheart.content.climate.block.generator.GeneratorState;
import com.teammoeg.frostedheart.content.climate.block.generator.HeatingState;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationContributors;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 观察成形多方块的扩展字段：瞄准多方块任一部件即记录它是哪个多方块（IE 唯一名，如
 * {@code frostedheart:multiblocks/generator}）、归谁所有；能量塔另记运行状态与等级，其他供暖结构只记有没有在供暖，加工机器另记成形后跑完了几次。
 * <p>
 * Extension fields for observing a formed multiblock from any of its parts: which multiblock it is (its IE unique name,
 * such as {@code frostedheart:multiblocks/generator}) and who owns it; heat towers also record their running state and
 * levels, other heating structures only whether they are heating, and processing machines how many recipes they finished.
 *
 * <ul>
 *   <li>{@code context.multiblock}: unique name, the same id formation checks and Construction results use.</li>
 *   <li>{@code context.multiblock_owner}: {@code own}, {@code other} or {@code none}, relative to the observer's team.</li>
 *   <li>{@code context.generator}: {@code burning}, {@code idle}, {@code broken} or {@code overdrive}.</li>
 *   <li>{@code context.heating}: {@code active} or {@code idle}, for heating structures that are not towers, such as the
 *       steam heater.</li>
 *   <li>{@code field.generator_temperature_level}, {@code field.generator_range_level}, {@code field.generator_radius}.</li>
 *   <li>{@code field.machine_runs}: recipes a processing machine has finished since it was formed; absent for machines that
 *       do not count them ({@link MachineRunCounter}).</li>
 * </ul>
 */
public final class MultiblockObservationFields {
    public static final ResourceLocation ID = FHMain.rl("multiblock");
    private static volatile Map<Block, ResourceLocation> uniqueNames;

    private MultiblockObservationFields() {
    }

    public static void register() {
        ObservationContributors.registerBlock(ID, MultiblockObservationFields::contribute);
    }

    static void contribute(ServerPlayer observer, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity,
                           ObservationContributors.FieldSink fields) {
        if (!(blockEntity instanceof IMultiblockBE<?> part)) return;
        ResourceLocation name = uniqueName(state.getBlock());
        if (name != null) fields.text("multiblock", name.toString());
        IMultiblockBEHelper<?> helper = part.getHelper();
        Object multiblockState = helper.getState();
        if (multiblockState instanceof IOwnerState<?> owned) fields.text("multiblock_owner", relation(observer, owned.getOwner()));
        if (multiblockState instanceof MachineRunCounter machine) fields.number("machine_runs", machine.frost$finishedRuns());
        if (multiblockState instanceof GeneratorState generator) {
            BlockPos master = CMultiblockHelper.getAbsoluteMaster(helper.getContext());
            Optional<GeneratorData> data = generator.getData(master);
            String running = generator.isActive() ? "burning" : "idle";
            fields.text("generator", data.map(d -> d.isBroken ? "broken" : d.isOverdrive ? "overdrive" : running).orElse(running));
            fields.number("generator_temperature_level", generator.getTempLevel());
            fields.number("generator_range_level", generator.getRangeLevel());
            fields.number("generator_radius", generator.getRadius());
        } else if (multiblockState instanceof HeatingState heater) {
            fields.text("heating", heater.isActive() ? "active" : "idle");
        }
    }

    /** The observer's relation to a team-owned structure: {@code own}, {@code other} or {@code none} when unowned. */
    public static String relation(ServerPlayer observer, @Nullable UUID ownerTeam) {
        if (ownerTeam == null) return "none";
        TeamDataHolder team = CTeamDataManager.get(observer);
        return team != null && ownerTeam.equals(team.getId()) ? "own" : "other";
    }

    /** The IE unique name of the multiblock whose formed parts use {@code block}; null when no template uses it. */
    @Nullable
    public static ResourceLocation uniqueName(Block block) {
        Map<Block, ResourceLocation> names = uniqueNames;
        if (names == null) {
            names = new HashMap<>();
            for (MultiblockHandler.IMultiblock multiblock : MultiblockHandler.getMultiblocks())
                if (multiblock instanceof IETemplateMultiblock template) names.putIfAbsent(template.getBlock(), multiblock.getUniqueName());
            if (!names.isEmpty()) uniqueNames = names;
        }
        return names.get(block);
    }
}
