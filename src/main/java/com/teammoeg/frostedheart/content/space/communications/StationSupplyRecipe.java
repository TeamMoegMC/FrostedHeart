package com.teammoeg.frostedheart.content.space.communications;

import java.util.*;
import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.chorda.io.CodecUtil;
import com.teammoeg.chorda.recipe.CodecRecipeSerializer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.RegistryObject;

/** A supply bundle can contain physical items, frozen room prefabs, founding frames and waiting passengers. */
public record StationSupplyRecipe(String station,long price,int stock,List<ItemStack> contents,Map<String,Integer> prefabs,int population,int stationFrames) {
    public static RegistryObject<CodecRecipeSerializer<StationSupplyRecipe>> TYPE;
    private static final Codec<List<ItemStack>> CONTENTS=CodecUtil.ITEMSTACK_STRING_CODEC.listOf().flatXmap(
        items->items.stream().anyMatch(ItemStack::isEmpty)?DataResult.error(()->"Empty item stack"):DataResult.success(items),DataResult::success);
    public static final Codec<StationSupplyRecipe> CODEC=RecordCodecBuilder.<StationSupplyRecipe>create(i->i.group(
        Codec.STRING.fieldOf("station").forGetter(StationSupplyRecipe::station),
        StationCredits.NONNEGATIVE_LONG.fieldOf("price").forGetter(StationSupplyRecipe::price),
        Codec.intRange(0,Integer.MAX_VALUE).fieldOf("stock").forGetter(StationSupplyRecipe::stock),
        CONTENTS.optionalFieldOf("contents",List.of()).forGetter(StationSupplyRecipe::contents),
        Codec.unboundedMap(Codec.STRING,Codec.intRange(1,Integer.MAX_VALUE)).optionalFieldOf("prefabs",Map.of()).forGetter(StationSupplyRecipe::prefabs),
        Codec.intRange(0,Integer.MAX_VALUE).optionalFieldOf("population",0).forGetter(StationSupplyRecipe::population),
        Codec.intRange(0,Integer.MAX_VALUE).optionalFieldOf("station_frames",0).forGetter(StationSupplyRecipe::stationFrames)).apply(i,StationSupplyRecipe::new))
        .flatXmap(r->r.contents.isEmpty() && r.prefabs.isEmpty() && r.population==0 && r.stationFrames==0?DataResult.error(()->"Empty supply bundle"):DataResult.success(r),DataResult::success);
    public StationSupplyRecipe(String station,long price,int stock,List<ItemStack> contents){this(station,price,stock,contents,Map.of(),0,0);}
    public StationSupplyRecipe {contents=contents.stream().map(ItemStack::copy).toList();prefabs=Map.copyOf(prefabs);}
    @Override public List<ItemStack> contents(){return contents.stream().map(ItemStack::copy).toList();}
    public boolean hasWarehouseCargo(){return !prefabs.isEmpty() || population>0 || stationFrames>0;}
}
