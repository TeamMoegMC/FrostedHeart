package com.teammoeg.frostedheart.content.space.communications;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** A frozen shop row with server-owned price and remaining stock. */
public record StationSupplyOffer(ResourceLocation id,long price,int remaining,List<ItemStack> contents) {
    public StationSupplyOffer { contents=contents.stream().map(ItemStack::copy).toList(); }
}
