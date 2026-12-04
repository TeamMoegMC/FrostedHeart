package com.teammoeg.frostedheart.content.space.airdrop;

import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Executes the actual registered command, including console coordinates and the player-relative default. */
@GameTestHolder("frostedheart_airdrop_debug")
@PrefixGameTestTemplate(false)
public final class AirdropCommandGameTests {
    @GameTest(template="empty",timeoutTicks=100)
    public static void directCommandSpawnsExpectedCargo(GameTestHelper h) {
        var server=h.getLevel().getServer();
        Vec3 position=Vec3.atCenterOf(h.absolutePos(new BlockPos(1,8,1)));
        var source=server.createCommandSourceStack().withLevel(h.getLevel()).withPosition(position).withPermission(2).withSuppressedOutput();
        h.assertTrue(server.getCommands().performPrefixedCommand(source,"fh debug airdrop ~ ~ ~")==1,"Coordinate command failed");
        var drops=h.getLevel().getEntitiesOfClass(SupplyAirdropEntity.class,new AABB(position,position).inflate(1));
        h.assertTrue(drops.size()==1,"Command did not spawn exactly one drop");
        var cargo=drops.get(0).cargo();
        h.assertTrue(cargo.size()==3 && cargo.stream().anyMatch(stack->stack.is(Items.BREAD) && stack.getCount()==8)
            && cargo.stream().anyMatch(stack->stack.is(Items.TORCH) && stack.getCount()==16)
            && cargo.stream().anyMatch(stack->stack.is(Items.IRON_INGOT) && stack.getCount()==12),"Test cargo incorrect");
        h.assertTrue(!drops.get(0).isLanded(),"Drop already landed");drops.get(0).discard();
        var player=new ServerPlayer(server,h.getLevel(),new GameProfile(UUID.randomUUID(),"airdrop-command"));
        player.moveTo(position.x,position.y,position.z,0,0);
        var playerSource=player.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        h.assertTrue(server.getCommands().performPrefixedCommand(playerSource,"fh debug airdrop")==1,"Player default command failed");
        Vec3 expected=new Vec3(position.x,AirdropDispatcher.releaseHeight(h.getLevel()),position.z+8);
        var defaultDrop=h.getLevel().getEntitiesOfClass(SupplyAirdropEntity.class,new AABB(expected,expected).inflate(1));
        h.assertTrue(defaultDrop.size()==1 && defaultDrop.get(0).position().distanceTo(expected)<0.01,"Default drop is not 8 forward at release height");
        h.assertTrue(defaultDrop.get(0).getY()==h.getLevel().getMaxBuildHeight()+32,"Drop is not above the building ceiling");
        double initialY=defaultDrop.get(0).getY();defaultDrop.get(0).tick();
        h.assertTrue(defaultDrop.get(0).getY()<initialY && !defaultDrop.get(0).isRemoved(),"Drop cannot descend above the ceiling");
        defaultDrop.get(0).discard();h.succeed();
    }
}
