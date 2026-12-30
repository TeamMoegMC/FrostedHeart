package com.teammoeg.frostedheart.infrastructure.command;

import java.util.List;
import java.util.UUID;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHEntityTypes;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import com.teammoeg.frostedheart.content.space.airdrop.AirdropDispatcher;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Operator-only direct test drop under the existing debug aliases; no credits, stock or queue mutations. */
@Mod.EventBusSubscriber(modid=FHMain.MODID)
public final class AirdropCommand {
    private AirdropCommand() {}
    @SubscribeEvent public static void register(RegisterCommandsEvent event) {
        for(String root:new String[]{FHMain.MODID,FHMain.ALIAS,FHMain.TWRID})
            event.getDispatcher().register(Commands.literal(root).requires(source->source.hasPermission(2))
                .then(Commands.literal("debug").then(Commands.literal("airdrop")
                    .executes(context->spawn(context.getSource(),defaultPosition(context.getSource())))
                    .then(Commands.argument("position",Vec3Argument.vec3())
                        .executes(context->spawn(context.getSource(),Vec3Argument.getVec3(context,"position")))))));
    }
    private static Vec3 defaultPosition(CommandSourceStack source) throws CommandSyntaxException {
        var player=source.getPlayerOrException();
        double yaw=Math.toRadians(player.getYRot());
        Vec3 base=source.getPosition();
        double y=AirdropDispatcher.releaseHeight(source.getLevel());
        return new Vec3(base.x-Math.sin(yaw)*8,y,base.z+Math.cos(yaw)*8);
    }
    private static int spawn(CommandSourceStack source,Vec3 position) {
        var level=source.getLevel();
        var entity=FHEntityTypes.SUPPLY_AIRDROP.get().create(level);
        if(entity==null)return 0;
        entity.setCargo(UUID.randomUUID(),List.of(new ItemStack(Items.BREAD,8),new ItemStack(Items.TORCH,16),new ItemStack(Items.IRON_INGOT,12)));
        entity.moveTo(position.x,position.y,position.z,0,0);
        if(!level.addFreshEntity(entity)) {
            source.sendFailure(Component.translatable("commands.frostedheart.airdrop.failed"));return 0;
        }
        source.sendSuccess(()->Component.translatable("commands.frostedheart.airdrop.spawned",(int)Math.floor(position.x),(int)Math.floor(position.y),(int)Math.floor(position.z)),false);
        return 1;
    }
}
