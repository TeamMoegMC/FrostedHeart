package com.teammoeg.frostedresearch.knowledge.item;

import com.teammoeg.frostedresearch.knowledge.client.experiment.ExperimentNotebookScreen;
import com.teammoeg.frostedresearch.item.FRBaseItem;
import com.teammoeg.frostedresearch.knowledge.experiment.FieldExperiments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/** A portable selector. All equipment and readings are owned by the team, never by this stack. */
public final class ExperimentNotebookItem extends FRBaseItem {
    public ExperimentNotebookItem() { super(new Properties().stacksTo(1)); }

    @Override
    public void appendHoverText(ItemStack stack, @javax.annotation.Nullable Level level, java.util.List<Component> lines,
                                TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.frostedresearch.experiment_notebook")
                .withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide)
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ExperimentNotebookScreen.open(hand));
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    /** Run before the block's normal action so marking a lever never operates it. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player)
            FieldExperiments.register(player, stack, context.getClickedPos());
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
}
