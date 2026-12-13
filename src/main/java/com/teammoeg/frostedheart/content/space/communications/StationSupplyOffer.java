package com.teammoeg.frostedheart.content.space.communications;

import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Server-owned purchase preview including non-item warehouse cargo. */
public record StationSupplyOffer(ResourceLocation id,long price,int remaining,List<ItemStack> contents,Map<String,Integer> prefabs,int population,int stationFrames) {
    public StationSupplyOffer(ResourceLocation id,long price,int remaining,List<ItemStack> contents){this(id,price,remaining,contents,Map.of(),0,0);}
    public StationSupplyOffer {contents=contents.stream().map(ItemStack::copy).toList();prefabs=Map.copyOf(prefabs);}
}
