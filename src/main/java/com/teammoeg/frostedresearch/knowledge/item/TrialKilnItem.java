package com.teammoeg.frostedresearch.knowledge.item;

import com.teammoeg.chorda.item.CBlockItem;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.experiment.TrialKilnBlock;
import com.teammoeg.frostedresearch.knowledge.experiment.TrialKilnVariant;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.util.Map;

/** A recipe-specific raw item that places the shared trial kiln block. */
public final class TrialKilnItem extends CBlockItem {
    private final TrialKilnVariant variant;

    public TrialKilnItem(TrialKilnBlock block, TrialKilnVariant variant) {
        super(block, new Item.Properties(), FRContents.Tabs.BLOCK_TAB_TYPE);
        this.variant = variant;
    }

    public TrialKilnVariant variant() {
        return variant;
    }

    @Override
    public String getDescriptionId() {
        return "block.frostedresearch." + variant.itemPath();
    }

    @Override
    public void registerBlocks(Map<Block, Item> blockToItemMap, Item item) {
        if (variant == TrialKilnVariant.BALANCED) super.registerBlocks(blockToItemMap, item);
    }
}
