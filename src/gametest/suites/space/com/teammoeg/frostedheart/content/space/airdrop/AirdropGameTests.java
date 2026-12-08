package com.teammoeg.frostedheart.content.space.airdrop;

import java.util.List;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.bootstrap.common.FHEntityTypes;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.*;

/** Dispatch planning, saved FIFO/cooldown, physical descent and exactly-once melee collection. */
@GameTestHolder("frostedheart_station_supplies")
@PrefixGameTestTemplate(false)
public final class AirdropGameTests {
    @GameTest(template="empty",timeoutTicks=100)
    public static void radiusAndClaimOwnership(GameTestHelper h) {
        UUID own=UUID.randomUUID(),enemy=UUID.randomUUID();
        h.assertTrue(AirdropDispatcher.ownerAllowed(null,own) && AirdropDispatcher.ownerAllowed(own,own) && !AirdropDispatcher.ownerAllowed(enemy,own),"Claim ownership classification");
        ChunkPos centre=new ChunkPos(5,-7);
        var all=AirdropDispatcher.candidates(centre,RandomSource.create(9),p->true);
        h.assertTrue(all.size()==29 && all.stream().allMatch(p->{int dx=p.x-centre.x,dz=p.z-centre.z;return dx*dx+dz*dz<=9;}),"Radius exceeds 3 chunks");
        h.assertTrue(AirdropDispatcher.candidates(centre,RandomSource.create(9),p->false).isEmpty(),"Blocked territory selected");
        var one=AirdropDispatcher.candidates(centre,RandomSource.create(3),p->p.x==centre.x+1 && p.z==centre.z);
        h.assertTrue(one.size()==1 && one.get(0).x==centre.x+1,"Allowed territory skipped");h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void queuePersistsCargoCooldownAndBlockedHead(GameTestHelper h) {
        var holder=new TeamDataHolder(UUID.randomUUID(),null);var queue=holder.getData(FHSpecialDataTypes.AIRDROP_QUEUE);
        UUID buyer=UUID.randomUUID();queue.enqueue(buyer,"columbiat",List.of(new ItemStack(Items.BREAD,8)));
        queue.enqueue(buyer,"columbiat",List.of(new ItemStack(Items.IRON_INGOT,12)));
        var first=queue.first();h.assertTrue(queue.shouldNotifyBlocked() && !queue.shouldNotifyBlocked(),"Blocked notices spam");
        h.assertTrue(queue.size()==2 && queue.first().id().equals(first.id()),"Blocked head removed");
        queue.dispatched(100);h.assertTrue(!queue.canDispatch(499) && queue.canDispatch(500),"20-second cooldown incorrect");
        CompoundTag saved=new CompoundTag();holder.save(saved,false);
        var restored=new TeamDataHolder(holder.getId(),null);restored.load(saved,false);var pending=restored.getData(FHSpecialDataTypes.AIRDROP_QUEUE);
        h.assertTrue(pending.size()==1 && pending.first().contents().get(0).is(Items.IRON_INGOT),"FIFO cargo lost on save");
        h.assertTrue(!pending.canDispatch(499) && pending.canDispatch(500),"Saved cooldown reset");h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=220)
    public static void parachuteDescentLandingSaveAndCollection(GameTestHelper h) {
        BlockPos floor=h.absolutePos(new BlockPos(1,2,1));h.getLevel().setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var entity=FHEntityTypes.SUPPLY_AIRDROP.get().create(h.getLevel());
        var tagged=new ItemStack(Items.BREAD,8);tagged.getOrCreateTag().putString("supply","landed");
        entity.setCargo(UUID.randomUUID(),List.of(tagged,new ItemStack(Items.TORCH,16)));
        entity.moveTo(floor.getX()+0.5,floor.getY()+8,floor.getZ()+0.5,0,0);h.getLevel().addFreshEntity(entity);
        ServerPlayer player=new ServerPlayer(h.getLevel().getServer(),h.getLevel(),new GameProfile(UUID.randomUUID(),"airdrop-hit"));
        h.assertTrue(!entity.hurt(h.getLevel().damageSources().playerAttack(player),1),"Airborne crate opened");
        h.runAfterDelay(80,()-> {
            h.assertTrue(entity.isLanded() && entity.getY()>=floor.getY()+0.99,"Crate did not land");
            CompoundTag save=new CompoundTag();entity.saveWithoutId(save);
            var restored=FHEntityTypes.SUPPLY_AIRDROP.get().create(h.getLevel());restored.load(save);
            h.assertTrue(restored.isLanded() && restored.cargo().get(0).hasTag(),"Entity NBT lost landing/cargo");
            h.assertTrue(entity.hurt(h.getLevel().damageSources().playerAttack(player),1),"Melee collection rejected");
            h.assertTrue(!entity.hurt(h.getLevel().damageSources().playerAttack(player),1),"Second collection accepted");
            var loot=h.getLevel().getEntitiesOfClass(ItemEntity.class,entity.getBoundingBox().inflate(1));
            h.assertTrue(loot.stream().filter(item->item.getItem().is(Items.BREAD)).mapToInt(item->item.getItem().getCount()).sum()==8,"Bread lost or duplicated");
            h.assertTrue(loot.stream().filter(item->item.getItem().is(Items.TORCH)).mapToInt(item->item.getItem().getCount()).sum()==16,"Torches lost or duplicated");
            h.succeed();
        });
    }
}
