package com.teammoeg.frostedheart.content.space.airdrop;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import com.teammoeg.chorda.compat.ftb.FTBChunks;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHEntityTypes;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/** One attempt per second per online team, limited to friendly or unclaimed chunks within a three-chunk radius. */
@Mod.EventBusSubscriber(modid=FHMain.MODID)
public final class AirdropDispatcher {
    public static final int RADIUS_CHUNKS=3;
    /** Start above every buildable block, including rooftops at the world ceiling. */
    public static int releaseHeight(net.minecraft.world.level.LevelHeightAccessor level) {
        return level.getMaxBuildHeight()+32;
    }
    private AirdropDispatcher() {}
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if(event.phase!=TickEvent.Phase.END || CTeamDataManager.INSTANCE==null)return;
        MinecraftServer server=CTeamDataManager.INSTANCE.server();
        if(server.overworld().getGameTime()%20!=0)return;
        CTeamDataManager.INSTANCE.forAllData(FHSpecialDataTypes.AIRDROP_QUEUE,(queue,team)->dispatch(server,team,queue));
    }
    static boolean ownerAllowed(UUID claimant,UUID team) { return claimant==null || claimant.equals(team); }
    /** Randomized candidate order with a true circular chunk radius, including the player's chunk. */
    static List<ChunkPos> candidates(ChunkPos centre,RandomSource random,Predicate<ChunkPos> allowed) {
        List<ChunkPos> chunks=new ArrayList<>();
        for(int dx=-RADIUS_CHUNKS;dx<=RADIUS_CHUNKS;dx++)for(int dz=-RADIUS_CHUNKS;dz<=RADIUS_CHUNKS;dz++)
            if(dx*dx+dz*dz<=RADIUS_CHUNKS*RADIUS_CHUNKS) {
                ChunkPos pos=new ChunkPos(centre.x+dx,centre.z+dz);if(allowed.test(pos))chunks.add(pos);
            }
        for(int i=chunks.size()-1;i>0;i--)java.util.Collections.swap(chunks,i,random.nextInt(i+1));
        return chunks;
    }
    static boolean friendly(ServerLevel level,ChunkPos chunk,UUID team) {
        if(!ModList.get().isLoaded("ftbchunks"))return true;
        var claim=FTBChunks.getClaimedChunk(level,chunk.getMiddleBlockPosition(0));
        return ownerAllowed(claim==null?null:claim.getTeamData().getTeamId(),team);
    }
    static void dispatch(MinecraftServer server,TeamDataHolder team,StationAirdropQueue queue) {
        long now=server.overworld().getGameTime();
        if(!queue.canDispatch(now))return;
        List<ServerPlayer> online=new ArrayList<>(team.getOnlineMembers());
        if(online.isEmpty())return;
        var order=queue.first();
        ServerPlayer target=online.stream().filter(p->p.getUUID().equals(order.buyer())).findFirst().orElse(online.get(0));
        ServerLevel level=target.serverLevel();
        var chunks=candidates(target.chunkPosition(),level.random,pos->friendly(level,pos,team.getExternalTeamId()));
        for(ChunkPos chunk:chunks) {
            int x=chunk.getMinBlockX()+4+level.random.nextInt(8),z=chunk.getMinBlockZ()+4+level.random.nextInt(8);
            BlockPos horizontal=new BlockPos(x,level.getMinBuildHeight(),z);
            if(!level.getWorldBorder().isWithinBounds(horizontal))continue;
            int ground=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
            if(ground<=level.getMinBuildHeight())continue;
            int top=releaseHeight(level);
            SupplyAirdropEntity entity=FHEntityTypes.SUPPLY_AIRDROP.get().create(level);
            if(entity==null)continue;
            entity.setCargo(order.id(),order.contents());entity.moveTo(x+0.5,top,z+0.5,0,0);
            if(!level.addFreshEntity(entity))continue;
            queue.dispatched(now);
            team.forEachOnline(player->player.sendSystemMessage(Component.translatable("gui.frostedheart.radio.airdrop.dispatched",chunk.x,chunk.z)));
            return;
        }
        if(queue.shouldNotifyBlocked())team.forEachOnline(player->player.sendSystemMessage(Component.translatable("gui.frostedheart.radio.airdrop.blocked")));
    }
}
