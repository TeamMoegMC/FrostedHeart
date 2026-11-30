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

package com.teammoeg.frostedheart.content.utility.vawt;

import com.teammoeg.frostedresearch.knowledge.experiment.ResearchSampleBinding;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import com.simibubi.create.foundation.item.TooltipHelper;
import com.simibubi.create.foundation.utility.Lang;
import com.teammoeg.chorda.math.CMath;
import com.teammoeg.chorda.math.Colors;
import com.teammoeg.chorda.text.CFormatHelper;
import com.teammoeg.frostedheart.compat.create.IHaveOutlines;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import lombok.Getter;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.Tags;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

public class VAWTBlockEntity extends GeneratingKineticBlockEntity implements IHaveGoggleInformation, IHaveOutlines {

    enum ModifierType {SPEED, DAMAGE}
    record Modifier(ModifierType modifierType, String reason, float value) {}
    private final List<Modifier> modifiers = new ArrayList<>();

    @Getter
    private boolean generatable = false;
    @Getter
    private boolean damaged = false;
    private BlockPos wrongPos = getBlockPos();

    @Getter
    private float speedEffect = 0;
    @Getter
    private float damageEffect = 0;

    @Getter
    private String reason = "";
    @Getter
    private long damage = 0; // ms

    private ResearchSampleBinding trial;

    ResearchSampleBinding trial() {
        return trial;
    }

    void setTrial(ResearchSampleBinding binding) {
        trial = binding;
        setChanged();
    }

    public VAWTBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        /*if (state.getBlock() instanceof VAWTBlock vawt) {
            this.durability = vawt.type.getDurability();
        }*/
        setLazyTickRate(20);
    }

    @Override
    public void tick() {
        
        if (!level.isClientSide) {
            speedEffect = calcEffect(ModifierType.SPEED);
            damageEffect = calcEffect(ModifierType.DAMAGE);
        }
        super.tick();
    }

    @Override
    public void lazyTick() {
        if (level.isClientSide) {
            generatable = reason.isEmpty();
            return;
        }

        damaged = getDurability() <= 0;
        updateModifier();
        speedEffect = calcEffect(ModifierType.SPEED);
        damageEffect = calcEffect(ModifierType.DAMAGE);
        if (!damaged && generatable) {
            damage();
        }
        // Publish only the final state, including exhaustion during this interval.
        this.updateGeneratedRotation();
        if (trial != null && generatable && !damaged && level instanceof ServerLevel server) {
            VawtTrials.tryRun(server, this);
        }
    }

    public void setDamage(long damage) {
        this.damage = Math.max(0L, damage);
        this.damaged = getDurability() <= 0;
        if (damaged) {
            generatable = false;
            reason = "damaged";
        }
        setChanged();
    }

    public long getDurability() {
    	
    	if (getBlockState().getBlock() instanceof VAWTBlock vawt) {
            return Math.max(0L, vawt.type.getDurability()-damage);
    	}
    	return 0;
    }
    private void damage() {
        float dmg = 50 * lazyTickRate * damageEffect;
        damage += CMath.randomValue(level.random, dmg);
        if (getDurability()<=0) {
            damaged = true;
            if (!level.isClientSide)
                level.setBlockAndUpdate(getBlockPos(), getBlockState().setValue(VAWTBlock.DAMAGED, true));
        }
    }

    private int successTime = 0;
    private int superLazyTickRate = 0;
    private int superLazyTickCounter = 0;
    private boolean lastEnvResult = false;
    /**
     * @param immediately if true check the whole area immediately
     * @return is environment valid
     */
    public boolean checkEnvironment(boolean immediately) {
        boolean shouldCheck = false;
        if (successTime == 0 || immediately) {
            shouldCheck = true;
            // 防止全部在同一 tick 更新
            superLazyTickCounter = level.random.nextInt(20);
        } else if (superLazyTickCounter-- <= 0) {
            superLazyTickCounter = superLazyTickRate;
            shouldCheck = true;
        }
        superLazyTickRate = Math.min(successTime, FHConfig.SERVER.VAWT.vawtEmptyAreaMaxDetectCooldown.get());

        if (!shouldCheck) return lastEnvResult;

        collectPos();
        double sc = 0;
        double lambda = -Math.log(0.05) / 8.0;
        float threshold = FHConfig.SERVER.VAWT.vawtEmptyAreaAllowsBlockCount.get();
        var myPos = getBlockPos().getCenter();

        var probablyWrong = getBlockPos(); // 检测时遇到的影响值最大的方块
        double max = 0;
        for (BlockPos pos : collectedPos) {
            if (level.canSeeSky(pos)) continue;

            var pos2 = pos;
            var block = level.getBlockState(pos2);
            while (pos2.getY() <= level.getMaxBuildHeight()) { // 循环直到遇到第一个非空气方块
                if (block.getBlock() instanceof VAWTBlock) {
                    reason = "neighbor"; // 另一个风力涡轮
                    successTime = 0;
                    wrongPos = pos2;
                    return lastEnvResult = false;
                } else if (!block.isAir() && !block.canBeReplaced()) {
                    double distance = Math.max(pos2.getCenter().distanceTo(myPos)-0.5f, 1);
                    double effect = Mth.clamp(threshold * Math.exp(-lambda * distance), 1F, 8F);
                    if (effect > max) {
                        max = effect;
                        probablyWrong = pos2;
                    }
                    sc += effect;
                }
                pos2 = pos2.above();
                block = level.getBlockState(pos2);
            }

            if (sc > threshold) {
                reason = "blocked"; // 总影响值超过阈值
                successTime = 0;
                wrongPos = probablyWrong;
                return lastEnvResult = false;
            }
        }
        wrongPos = getBlockPos();
        successTime++;
        return lastEnvResult = true;
    }

    public static int emptyAreaRange = -1;
    private List<BlockPos> collectedPos;
    private void collectPos() {
        if (collectedPos != null && emptyAreaRange == FHConfig.SERVER.VAWT.vawtEmptyAreaRange.get()) {
            return;
        }
        emptyAreaRange = FHConfig.SERVER.VAWT.vawtEmptyAreaRange.get();
        var pos = getBlockPos();
        collectedPos = BlockPos.betweenClosedStream(
                    getBlockPos().offset(-emptyAreaRange, 0, -emptyAreaRange),
                    getBlockPos().offset(+emptyAreaRange, 0, +emptyAreaRange))
                .filter(p -> !p.equals(pos))
                .map(BlockPos::immutable)
                .collect(Collectors.toList());
    }

    private void updateModifier() {
        modifiers.clear();
        generatable = true;
        reason = "detecting";
        var biome = level.getBiome(getBlockPos());
        boolean canSeeSky = level.canSeeSky(getBlockPos().above());

        if (damaged) {
            reason = "damaged";
            generatable = false;
        } else if (!canSeeSky) {
            reason = "blocked";
            var pos = getBlockPos().above();
            while (pos.getY() < level.getMaxBuildHeight()) {
                if (!level.getBlockState(pos).isAir()) {
                    break;
                }
                pos = pos.above();
            }
            wrongPos = pos;
            generatable = false;
        } else if ((getBlockPos().getY() < level.getSeaLevel()-16 || biome.containsTag(Tags.Biomes.IS_CAVE) || biome.containsTag(BiomeTags.IS_NETHER))) {
            reason = "underground";
            generatable = false;
        } else if (!checkEnvironment(false)) {
            generatable = false;
        }
        if (!generatable) {
            addModifier(ModifierType.SPEED, reason, 0);
            addModifier(ModifierType.DAMAGE, reason, 0);
            return;
        }
        reason = "";

        // Plain  1.25x
        // Ocean  1.35x
        // Other  1x
        if (biome.containsTag(BiomeTags.IS_OCEAN)) {
            addModifier(ModifierType.SPEED, "ocean", 1.35F);
        } else if (biome.containsTag(Tags.Biomes.IS_PLAINS)) {
            addModifier(ModifierType.SPEED, "plain", 1.25F);
        }

        //        Gen   Dmg
        // Clear  1x    1x
        // Cloudy 1.1x  1x
        // Snow   1.5x  2x
        // Storm  2x    4x
        switch (WorldClimate.getClimate(level, getBlockPos())) {
            case SNOW_BLIZZARD, SNOW -> {
                addModifier(ModifierType.SPEED, "raining/snowing", 1.5F);
                addModifier(ModifierType.DAMAGE, "raining/snowing", 2F);
            }
            case BLIZZARD -> {
                addModifier(ModifierType.SPEED, "thundering", 2F);
                addModifier(ModifierType.DAMAGE, "thundering", 4F);
            }
            case CLOUDY -> {
                addModifier(ModifierType.SPEED, "cloudy", 1.1F);
            }
            default -> {}
        }

        if (getBlockState().getBlock() instanceof VAWTBlock v) {
            addModifier(ModifierType.SPEED, "material: " + v.type.name, v.type.weight);
        }
    }

    private void addModifier(ModifierType type, String reason, float value) {
        modifiers.add(new Modifier(type, reason, value));
    }

    private float calcEffect(ModifierType type) {
        float effect = 1;
        for (Modifier modifier : modifiers) {
            if (modifier.modifierType == type) {
                effect *= modifier.value;
            }
        }
        return effect;
    }

    @Override
    public float getGeneratedSpeed() {
        if (damaged || !generatable || getDurability() <= 0) return 0;
        return Math.round(16 * speedEffect);
    }

    public float calculateAddedStressCapacity() {
        return this.lastCapacityProvided = FHConfig.SERVER.VAWT.vawtCapacity.get().floatValue();
    }

    @Override
    public CompoundTag getUpdateTag() {
        return super.getUpdateTag();
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        super.handleUpdateTag(tag);
    }

    @Override
    protected void read(CompoundTag compound, boolean clientPacket) {
        super.read(compound, clientPacket);
        this.damage = Math.max(0L, compound.getLong("damage"));
        if (!clientPacket) {
            trial = compound.contains(ResearchSampleBinding.TAG)
                    ? ResearchSampleBinding.CODEC.parse(NbtOps.INSTANCE, compound.get(ResearchSampleBinding.TAG)).result().orElse(null)
                    : null;
        }
        this.damaged = getDurability() <= 0;
        this.reason = compound.getString("reason");
        this.speedEffect = compound.getFloat("speed_effect");
        this.damageEffect = compound.getFloat("damage_effect");
        this.wrongPos = BlockPos.of(compound.getLong("wrong_pos"));
    }

    @Override
    protected void write(CompoundTag compound, boolean clientPacket) {
        super.write(compound, clientPacket);
        compound.putLong("damage", damage);
        if (!clientPacket && trial != null) {
            ResearchSampleBinding.CODEC.encodeStart(NbtOps.INSTANCE, trial).result()
                    .ifPresent(tag -> compound.put(ResearchSampleBinding.TAG, tag));
        }
        compound.putString("reason", reason);
        compound.putFloat("speed_effect", speedEffect);
        compound.putFloat("damage_effect", damageEffect);
        compound.putLong("wrong_pos", wrongPos.asLong());
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);

        if (reason.isBlank()) {
            float speed = getGeneratedSpeed();
            Lang.translate("gui.speedometer.title")
                    .style(ChatFormatting.GRAY)
                    .forGoggles(tooltip);
            Lang.builder()
                    .text(speed + " RPM ")
                    .style(ChatFormatting.AQUA)
                    .add(Component.literal(" (" + Math.round(speedEffect*100) + "%)").withStyle(speedEffect < 1 ? ChatFormatting.RED : ChatFormatting.GREEN))
                    .forGoggles(tooltip, 1);

            Lang.builder()
                    .add(Component.translatable("gui.frostedheart.durability_left"))
                    .style(ChatFormatting.GRAY)
                    .forGoggles(tooltip);
            Lang.builder()
                .add(CFormatHelper.msToTime(getDurability()))
                .style(ChatFormatting.AQUA)
                .add(Component.literal(" (" + Math.round(damageEffect*100) + "%)").withStyle(damageEffect > 1 ? ChatFormatting.RED : ChatFormatting.GREEN))
                .forGoggles(tooltip, 1);
        } else {
            tooltip.add(Component.empty());
            Lang.builder()
                    .add(Component.translatable("message.frostedheart.vawt.state.cannotwork"))
                    .style(ChatFormatting.GOLD)
                    .forGoggles(tooltip);
            for (Component c : TooltipHelper.cutTextComponent(Component.translatable("message.frostedheart.vawt.state." + reason), TooltipHelper.Palette.GRAY_AND_WHITE)) {
                Lang.builder()
                        .add(c.copy())
                        .forGoggles(tooltip);
            }
        }
        return true;
    }

    @Override
    public Collection<ShapeInfo> getOutlineShapes() {
        var pos = getBlockPos();
        int range = FHConfig.SERVER.VAWT.vawtEmptyAreaRange.get();
        var box = new AABB(pos.getX()-range, pos.getY(), pos.getZ()-range,
                pos.getX()+range+1, level.getMaxBuildHeight(), pos.getZ()+range+1);
        if (wrongPos != null && !wrongPos.equals(pos)) {
            return List.of(ShapeInfo.of("vawt_area", box, Colors.themeColor(), 320),
                    ShapeInfo.fromBlock(level, wrongPos, "vawt_wrong_pos", Colors.RED, 320));
        }
        return List.of(ShapeInfo.of("vawt_area", box));
    }
}
