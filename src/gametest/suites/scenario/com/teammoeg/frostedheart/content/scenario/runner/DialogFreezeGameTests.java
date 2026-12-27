package com.teammoeg.frostedheart.content.scenario.runner;

import com.mojang.authlib.GameProfile;
import com.teammoeg.frostedheart.content.scenario.DialogFreeze;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;

@GameTestHolder("frostedheart_scenario")
@PrefixGameTestTemplate(false)
public class DialogFreezeGameTests {
    @GameTest(template = "phase0a_empty")
    public static void freezeAndRestore(GameTestHelper helper) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "DialogTest"));
        player.setInvulnerable(false);
        var start = player.position();
        var token = DialogFreeze.open(player);
        player.move(MoverType.SELF, new Vec3(1, 0, 0));
        helper.assertTrue(player.position().equals(start) && player.isInvulnerable(), "not frozen");
        var nbt = player.saveWithoutId(new CompoundTag());
        helper.assertTrue(!nbt.getBoolean("Invulnerable"), "temporary invulnerability persisted");
        var second = DialogFreeze.open(player);
        DialogFreeze.response(player, token, false);
        helper.assertTrue(DialogFreeze.active(player), "stale close");
        DialogFreeze.response(player, second, false);
        helper.assertTrue(!player.isInvulnerable() && !DialogFreeze.active(player), "ordinary close");
        player.setInvulnerable(true);
        player.getAbilities().invulnerable = true;
        DialogFreeze.open(player);
        DialogFreeze.logout(new PlayerEvent.PlayerLoggedOutEvent(player));
        helper.assertTrue(player.isInvulnerable() && player.getAbilities().invulnerable
                && !DialogFreeze.active(player), "lost existing protection");
        player.setInvulnerable(false);
        player.getAbilities().invulnerable = false;
        DialogFreeze.open(player);
        DialogFreeze.login(new PlayerEvent.PlayerLoggedInEvent(player));
        helper.assertTrue(!player.isInvulnerable() && !DialogFreeze.active(player), "relogin");
        helper.succeed();
    }
}
