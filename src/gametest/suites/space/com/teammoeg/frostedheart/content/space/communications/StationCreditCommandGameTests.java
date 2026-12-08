package com.teammoeg.frostedheart.content.space.communications;

import java.util.UUID;
import com.mojang.authlib.GameProfile;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.*;

/** Actual command routing for a real online player's team, preserving station balances and purchase counts. */
@GameTestHolder("frostedheart_station_credit_commands")
@PrefixGameTestTemplate(false)
public final class StationCreditCommandGameTests {
    @GameTest(template="empty",timeoutTicks=200)
    public static void setAddTargetAndBounds(GameTestHelper h) {
        var server=h.getLevel().getServer();var commands=server.getCommands();
        var player=new ServerPlayer(server,h.getLevel(),new GameProfile(UUID.randomUUID(),"credit-command"));
        var connection=new Connection(PacketFlow.SERVERBOUND);var channel=new EmbeddedChannel(connection);
        connection.setProtocol(ConnectionProtocol.PLAY);
        Runnable cleanup=()-> { if(server.getPlayerList().getPlayers().contains(player))server.getPlayerList().remove(player);channel.finishAndReleaseAll(); };
        try {
            server.getPlayerList().placeNewPlayer(connection,player);
            var team=CTeamDataManager.get(player);team.getData(FHSpecialDataTypes.STATION_CREDITS);
            h.runAfterDelay(40,()-> {
                try {
                    var source=player.createCommandSourceStack().withPermission(2).withSuppressedOutput();
                    var wallet=team.getData(FHSpecialDataTypes.STATION_CREDITS);wallet.deposit("other",900);
                    h.assertTrue(commands.performPrefixedCommand(source,"fh station credits set columbiat 100")==1,"Self set command failed");
                    h.assertTrue(wallet.balance("columbiat")==100 && wallet.balance("other")==900,"Wrong station modified");
                    wallet.purchase("columbiat","test-pack",5,3);
                    h.assertTrue(commands.performPrefixedCommand(source,"fh station credits set columbiat 100")==1 && wallet.remaining("columbiat","test-pack",3)==2,"Set reset purchase records");
                    h.assertTrue(commands.performPrefixedCommand(source,"fh station credits add columbiat 25")==1 && wallet.balance("columbiat")==125,"Add failed");
                    var console=server.createCommandSourceStack().withLevel(h.getLevel()).withPermission(2).withSuppressedOutput();
                    h.assertTrue(commands.performPrefixedCommand(console,"fh station credits set columbiat 1000 credit-command")==1 && wallet.balance("columbiat")==1000,"Explicit target failed");
                    h.assertTrue(commands.performPrefixedCommand(source,"fh station credits set columbiat 0")==1 && wallet.balance("columbiat")==0,"Cannot clear balance");
                    h.assertTrue(commands.performPrefixedCommand(source,"fh station credits set columbiat 9223372036854775807")==1,"Cannot set long maximum");
                    h.assertTrue(commands.performPrefixedCommand(source,"fh station credits add columbiat 1")==0 && wallet.balance("columbiat")==Long.MAX_VALUE,"Overflow changed funds");
                    h.assertTrue(commands.performPrefixedCommand(source,"fh station credits set missing-station 5")==0,"Unknown station accepted");
                    h.assertTrue(commands.performPrefixedCommand(source.withPermission(0),"fh station credits set columbiat 5")==0,"Permission check missing");
                    h.assertTrue(commands.performPrefixedCommand(source,"fh station credits add columbiat -1")==0 && wallet.balance("columbiat")==Long.MAX_VALUE,"Negative add changed funds");
                    h.succeed();
                } finally { cleanup.run(); }
            });
        } catch(RuntimeException failure) { cleanup.run();throw failure; }
    }
}
