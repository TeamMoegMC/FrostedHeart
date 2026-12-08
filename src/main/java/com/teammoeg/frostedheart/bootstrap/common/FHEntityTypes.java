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

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.town.citizen.FakeCitizenEntity;
import com.teammoeg.frostedheart.content.town.citizen.sim.CitizenState;
import com.teammoeg.frostedheart.content.town.resident.WanderingRefugee;
import com.teammoeg.frostedheart.content.utility.gunpowderbarrel.GunpowderBarrelEntity;
import com.teammoeg.frostedheart.content.utility.seld.ContainerHolderEntity;
import com.teammoeg.frostedheart.content.utility.seld.SledEntity;
import com.teammoeg.frostedheart.content.world.entities.CuriosityEntity;
import com.teammoeg.frostedheart.content.world.entities.CuriosityMoundEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class FHEntityTypes {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, FHMain.MODID);

    public static final RegistryObject<EntityType<com.teammoeg.frostedheart.content.space.airdrop.SupplyAirdropEntity>> SUPPLY_AIRDROP = ENTITY_TYPES.register("supply_airdrop",
        () -> EntityType.Builder.<com.teammoeg.frostedheart.content.space.airdrop.SupplyAirdropEntity>of(com.teammoeg.frostedheart.content.space.airdrop.SupplyAirdropEntity::new,MobCategory.MISC)
            .sized(1.0F,1.0F).fireImmune().clientTrackingRange(8).updateInterval(2).build("frostedheart:supply_airdrop"));

    public static final RegistryObject<EntityType<WanderingRefugee>> WANDERING_REFUGEE = ENTITY_TYPES.register("wandering_refugee",
            () -> EntityType.Builder.<WanderingRefugee>of(WanderingRefugee::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.95F).clientTrackingRange(10)
                    .build(new ResourceLocation(FHMain.MODID, "wandering_refugee").toString()));

    public static final RegistryObject<EntityType<CuriosityEntity>> CURIOSITY = ENTITY_TYPES.register("curiosity_entity",
            () -> EntityType.Builder.<CuriosityEntity>of(CuriosityEntity::new, MobCategory.CREATURE)
                    .sized(1.0f, 1.0f)
                    .build(new ResourceLocation(FHMain.MODID, "curiosity_entity").toString())
    );
    // 追踪者地表隆起表现实体：不存档 / surface mound visual, never saved
    public static final RegistryObject<EntityType<CuriosityMoundEntity>> CURIOSITY_MOUND = ENTITY_TYPES.register("curiosity_mound",
            () -> EntityType.Builder.<CuriosityMoundEntity>of(CuriosityMoundEntity::new, MobCategory.MISC)
                    .sized(1.2f, 0.8f).noSave()
                    .build(new ResourceLocation(FHMain.MODID, "curiosity_mound").toString())
    );
    public static final RegistryObject<EntityType<SledEntity>> SLED = ENTITY_TYPES.register("sled_entity",
            () -> EntityType.Builder.<SledEntity>of(SledEntity::new, MobCategory.MISC)
                    .sized(1.375F, 0.5625F).clientTrackingRange(10)
                    .build(new ResourceLocation(FHMain.MODID, "sled_entity").toString())
    );
    public static final RegistryObject<EntityType<ContainerHolderEntity>> CONTAINER_ENTITY = ENTITY_TYPES.register("container_entity",
            () -> EntityType.Builder.<ContainerHolderEntity>of(ContainerHolderEntity::new, MobCategory.MISC)
                    .sized(0.75f, 0.75f).clientTrackingRange(8)
                    .build(new ResourceLocation(FHMain.MODID, "container_entity").toString())
    );
    public static final RegistryObject<EntityType<GunpowderBarrelEntity>> GUNPOWDER_BARREL_ENTITY = ENTITY_TYPES.register("gunpowder_barrel_entity",
            () -> EntityType.Builder.<GunpowderBarrelEntity>of(GunpowderBarrelEntity::new, MobCategory.MISC)
                    .sized(1f, 1f).clientTrackingRange(10)
                    .build(new ResourceLocation(FHMain.MODID, "gunpowder_barrel_entity").toString())
    );
    // 居民模拟的近距代理实体：仅客户端手动生成，绝不存档/同步 / Near-range proxy for the citizen sim: client-manual only, never saved/synced
    public static final RegistryObject<EntityType<FakeCitizenEntity>> FAKE_CITIZEN = ENTITY_TYPES.register("fake_citizen",
            () -> EntityType.Builder.<FakeCitizenEntity>of(FakeCitizenEntity::new, MobCategory.MISC)
                    .sized(CitizenState.BODY_WIDTH, 1.95F).noSave()
                    .build(new ResourceLocation(FHMain.MODID, "fake_citizen").toString())
    );
}
