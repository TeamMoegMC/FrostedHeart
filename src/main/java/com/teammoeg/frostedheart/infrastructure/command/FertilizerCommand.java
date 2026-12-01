package com.teammoeg.frostedheart.infrastructure.command;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.agriculture.CropFertilization;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Read-only inspection of fertilizer soil using the production crop resolver. */
@Mod.EventBusSubscriber(modid = FHMain.MODID)
public final class FertilizerCommand {
    private FertilizerCommand() {}

    /** Registers fertilizer inspection under the standard operator command aliases. */
    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        for (String root : new String[] {FHMain.MODID, FHMain.ALIAS, FHMain.TWRID}) {
            event.getDispatcher().register(Commands.literal(root).requires(source -> source.hasPermission(2))
                .then(Commands.literal("fertilizer").then(Commands.literal("inspect")
                    .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(context -> {
                        var source = context.getSource();
                        var pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
                        var level = source.getLevel();
                        var target = level.getBlockState(pos);
                        var soil = CropFertilization.fertilized(target) ? pos : CropFertilization.soil(level, pos);
                        if (!level.hasChunkAt(soil)) {
                            source.sendFailure(Component.literal("Soil chunk is not loaded"));
                            return 0;
                        }
                        var state = level.getBlockState(soil);
                        source.sendSuccess(() -> Component.literal("Target " + pos.toShortString() + ": " + target
                            + "\nSoil " + soil.toShortString() + ": " + state
                            + "\nFertilized: " + CropFertilization.fertilized(state)), false);
                        return 1;
                    })))));
        }
    }
}
