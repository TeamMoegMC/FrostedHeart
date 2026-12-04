package com.teammoeg.frostedheart.content.space.communications;

import java.util.List;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.chorda.io.CodecUtil;
import com.teammoeg.chorda.recipe.CodecRecipeSerializer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.RegistryObject;

/** Data-only recipe listing an exact bundle, its station, credit price and team purchase quota. */
public record StationSupplyRecipe(String station,long price,int stock,List<ItemStack> contents) {
    public static RegistryObject<CodecRecipeSerializer<StationSupplyRecipe>> TYPE;
    private static final Codec<List<ItemStack>> CONTENTS=CodecUtil.ITEMSTACK_STRING_CODEC.listOf().flatXmap(
        items->items.isEmpty() || items.stream().anyMatch(ItemStack::isEmpty)
            ?DataResult.error(()->"A supply bundle needs nonempty item stacks"):DataResult.success(items),DataResult::success);
    public static final Codec<StationSupplyRecipe> CODEC=RecordCodecBuilder.create(i->i.group(
        Codec.STRING.fieldOf("station").forGetter(StationSupplyRecipe::station),
        StationCredits.NONNEGATIVE_LONG.fieldOf("price").forGetter(StationSupplyRecipe::price),
        Codec.intRange(0,Integer.MAX_VALUE).fieldOf("stock").forGetter(StationSupplyRecipe::stock),
        CONTENTS.fieldOf("contents").forGetter(StationSupplyRecipe::contents)).apply(i,StationSupplyRecipe::new));
    public StationSupplyRecipe { contents=contents.stream().map(ItemStack::copy).toList(); }
    @Override public List<ItemStack> contents() { return contents.stream().map(ItemStack::copy).toList(); }
}
