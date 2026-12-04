package com.teammoeg.frostedheart.infrastructure.command;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.space.communications.StationCreditService;
import com.teammoeg.frostedheart.content.space.communications.StationDirectory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Operator currency controls; a target selects its current team, never an individual wallet. */
@Mod.EventBusSubscriber(modid=FHMain.MODID)
public final class StationCreditCommand {
    private StationCreditCommand() {}
    @SubscribeEvent public static void register(RegisterCommandsEvent event) {
        for(String root:new String[]{FHMain.MODID,FHMain.ALIAS,FHMain.TWRID})
            event.getDispatcher().register(Commands.literal(root).requires(source->source.hasPermission(2))
                .then(Commands.literal("station").then(Commands.literal("credits")
                    .then(operation("set",true)).then(operation("add",false)))));
    }
    private static LiteralArgumentBuilder<CommandSourceStack> operation(String name,boolean set) {
        return Commands.literal(name).then(Commands.argument("station",StringArgumentType.word())
            .suggests((context,builder)->SharedSuggestionProvider.suggest(StationDirectory.initialContacts().stream().map(contact->contact.id()),builder))
            .then(Commands.argument("amount",LongArgumentType.longArg(set?0:1))
                .executes(context->apply(context,context.getSource().getPlayerOrException(),set))
                .then(Commands.argument("player",EntityArgument.player())
                    .executes(context->apply(context,EntityArgument.getPlayer(context,"player"),set)))));
    }
    private static int apply(CommandContext<CommandSourceStack> context,ServerPlayer player,boolean set) {
        var source=context.getSource();String station=StringArgumentType.getString(context,"station");
        long amount=LongArgumentType.getLong(context,"amount");
        if(StationDirectory.find(station).isEmpty()) {
            source.sendFailure(Component.translatable("commands.frostedheart.credits.unknown_station",station));return 0;
        }
        var previous=StationCreditService.balance(player,station);
        if(previous.isEmpty()) {
            source.sendFailure(Component.translatable("commands.frostedheart.credits.unavailable"));return 0;
        }
        if(!set && amount>Long.MAX_VALUE-previous.getAsLong()) {
            source.sendFailure(Component.translatable("commands.frostedheart.credits.overflow"));return 0;
        }
        boolean applied=set?StationCreditService.set(player,station,amount):StationCreditService.deposit(player,station,amount);
        if(!applied) { source.sendFailure(Component.translatable("commands.frostedheart.credits.unavailable"));return 0; }
        long balance=set?amount:previous.getAsLong()+amount;
        source.sendSuccess(()->Component.translatable(set?"commands.frostedheart.credits.set":"commands.frostedheart.credits.add",
            player.getDisplayName(),station,amount,balance),false);
        return 1;
    }
}
