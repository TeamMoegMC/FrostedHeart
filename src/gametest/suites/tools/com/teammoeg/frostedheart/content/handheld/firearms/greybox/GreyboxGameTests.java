/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import com.mojang.authlib.GameProfile;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.bootstrap.client.FHTabs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraftforge.registries.ForgeRegistries;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Uses a native Forge world and production settlement methods; the sink records rather than transmits packets. */
@GameTestHolder("frostedheart_firearm_greybox")
@PrefixGameTestTemplate(false)
public final class GreyboxGameTests {
    private GreyboxGameTests() {}

    private record Fixture(FakePlayer player, GreyboxItem item, ItemStack stack, GreyboxActions actions,
                           List<GreyboxDisplay> events, BlockPos eye) {
        GreyboxDisplay lastEvent() {
            return events.get(events.size() - 1);
        }
        long bind(long tick) {
            actions.accept(player, GreyboxInput.bind(1, player.getInventory().selected, item.profileCode()), tick);
            return lastEvent().session();
        }
        void act(int op, long session, int seq, long tick) {
            actions.accept(player, GreyboxInput.action(op, session, seq), tick);
        }
        void expect(GameTestHelper h, GreyboxHit.Outcome outcome) {
            GreyboxDisplay edge = null;
            for (GreyboxDisplay e : events) if (e.kind() == GreyboxDisplay.SHOT) edge = e;
            h.assertTrue(edge != null && edge.result() == outcome.ordinal(), "Expected " + outcome + ", got " + edge);
        }
    }

    private static Fixture setup(GameTestHelper h, GreyboxItem.Profile profile, int units) {
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "GreyboxFixture"));
        BlockPos eye = h.absolutePos(new BlockPos(2, 3, 3));
        Vec3 p = Vec3.atCenterOf(eye);
        player.setPos(p.x, p.y - player.getEyeHeight(), p.z);
        player.setXRot(0);
        player.setYRot(-90);
        GreyboxItem item = profile == GreyboxItem.Profile.MANUAL ? FHItems.BOLT_ACTION_RIFLE.get()
                : (GreyboxItem) ForgeRegistries.ITEMS.getValue(new ResourceLocation(FHMain.MODID, "firearm_greybox_charge"));
        ItemStack stack = new ItemStack(item);
        item.bindIdentity(stack);
        item.writeUnits(stack, units);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        List<GreyboxDisplay> events = new ArrayList<>();
        return new Fixture(player, item, stack, new GreyboxActions((actor, viewer, event) -> events.add(event)), events, eye);
    }

    private static LivingEntity target(GameTestHelper h, int x) {
        var mob = h.spawn(EntityType.VILLAGER, new BlockPos(x, 2, 3));
        mob.setNoAi(true);
        mob.setNoGravity(true);
        return mob;
    }

    /** Covers the public item ID, discoverability and an empty stack obtained in a normal world. */
    @GameTest(template = "phase0a_empty")
    public static void rifleAvailableInTools(GameTestHelper h) {
        var rifle = FHItems.BOLT_ACTION_RIFLE.get();
        var id = new ResourceLocation(FHMain.MODID, "bolt_action_rifle");
        h.assertTrue(ForgeRegistries.ITEMS.getValue(id) == rifle, "Public rifle registry ID");
        var tools = FHTabs.TOOLS.get();
        tools.buildContents(new CreativeModeTab.ItemDisplayParameters(h.getLevel().enabledFeatures(), false,
                h.getLevel().registryAccess()));
        h.assertTrue(tools.getDisplayItems().stream().anyMatch(stack -> stack.is(rifle)), "Missing rifle in FH Tools");
        h.assertTrue(rifle.units(new ItemStack(rifle)) == 0, "New rifle starts empty");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void blockedMissDuplicateAndCycle(GameTestHelper h) {
        Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 3);
        h.setBlock(new BlockPos(5, 3, 3), Blocks.STONE);
        var behind = target(h, 7);
        float hp = behind.getHealth();
        long id = f.bind(10);
        f.act(GreyboxInput.PRIMARY_DOWN, id, 1, 11);
        f.expect(h, GreyboxHit.Outcome.BLOCKED);
        f.act(GreyboxInput.PRIMARY_DOWN, id, 1, 11);
        h.assertTrue(behind.getHealth() == hp && f.item.units(f.stack) == 2 && f.actions.counts().shots() == 1,
                "Solid block protects the target; duplicate never spends");
        f.act(GreyboxInput.PRIMARY_DOWN, id, 2, 12);
        f.act(GreyboxInput.PRIMARY_DOWN, id, 3, 13);
        GreyboxDisplay started = f.lastEvent();
        f.actions.tick(12 + GreyboxActions.CYCLE_TICKS);
        GreyboxDisplay finished = f.lastEvent();
        h.assertTrue(!f.item.needsCycle(f.stack) && f.actions.counts().shots() == 1, "Cycle completion does not replay");
        var phases = GreyboxActions.Phase.values();
        h.assertTrue(GreyboxMotion.completedCycle(phases[started.phase()], phases[finished.phase()], finished.kind())
                        && !GreyboxMotion.completedCycle(phases[finished.phase()], phases[finished.phase()], finished.kind())
                        && !GreyboxMotion.completedCycle(phases[started.phase()], GreyboxActions.Phase.UNBOUND, finished.kind())
                        && !GreyboxMotion.completedCycle(phases[started.phase()], phases[finished.phase()], GreyboxDisplay.REFUSED),
                "One confirmed cycle triggers the owner-only cue; a duplicate, invalidation or refusal cannot");
        f.player.setXRot(-90); // Sky in this template's loaded column; no neighboring fixture on the ray.
        f.act(GreyboxInput.PRIMARY_DOWN, id, 4, 22);
        f.expect(h, GreyboxHit.Outcome.MISS);
        h.assertTrue(f.item.units(f.stack) == 1 && f.actions.counts().shots() == 2, "Miss is still one accepted debit");
        h.succeed();
    }

    /** Use the vanilla server interaction path with a rifle equipped. */
    @GameTest(template = "phase0a_empty")
    public static void equippedRifleCanUseDoorAndChest(GameTestHelper h) {
        Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 3);
        var level = h.getLevel();
        BlockPos pos = f.eye.east();
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        var door = Blocks.OAK_DOOR.defaultBlockState();
        level.setBlock(pos, door, 2);
        level.setBlock(pos.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.WEST, pos, false);
        var used = f.player.gameMode.useItemOn(f.player, level, f.stack, InteractionHand.MAIN_HAND, hit);
        h.assertTrue(used.consumesAction() && level.getBlockState(pos).getValue(DoorBlock.OPEN), "Rifle holder opens the door");
        level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        used = f.player.gameMode.useItemOn(f.player, level, f.stack, InteractionHand.MAIN_HAND, hit);
        h.assertTrue(used.consumesAction() && f.player.containerMenu instanceof net.minecraft.world.inventory.ChestMenu,
                "Rifle holder opens the chest menu");
        h.assertTrue(f.item.units(f.stack) == 3, "Block use preserves ammunition");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void loweredRifleRejectsWithoutSpending(GameTestHelper h) {
        Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 2);
        long session = f.bind(10);
        var wall = f.eye.east();
        h.getLevel().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        f.act(GreyboxInput.PRIMARY_DOWN, session, 1, 11);
        h.assertTrue(f.lastEvent().kind() == GreyboxDisplay.REFUSED && f.item.units(f.stack) == 2
                && !f.item.needsCycle(f.stack), "A close wall must reject before payment or cycling");
        h.getLevel().setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
        f.player.setSprinting(true);
        f.act(GreyboxInput.PRIMARY_DOWN, session, 2, 12);
        f.player.setSprinting(false);
        f.actions.tick(20);
        h.assertTrue(f.actions.counts().shots() == 0 && f.item.units(f.stack) == 2, "Leaving sprint cannot replay a click");
        f.act(GreyboxInput.PRIMARY_DOWN, session, 3, 21);
        h.assertTrue(f.actions.counts().shots() == 1 && f.item.units(f.stack) == 1, "A fresh clear click commits once");
        h.succeed();
    }

    /** Low ready belongs to the held session and preserves the pending manual cycle across posture changes. */
    @GameTest(template = "phase0a_empty")
    public static void manualLowReadyPreservesCycle(GameTestHelper h) {
        Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 2);
        long id = f.bind(0);
        f.act(GreyboxInput.TOGGLE_LOW_READY, id, 1, 1);
        f.act(GreyboxInput.PRIMARY_DOWN, id, 2, 2);
        f.act(GreyboxInput.REPLENISH, id, 3, 3);
        h.assertTrue(f.lastEvent().phase() == GreyboxActions.Phase.LOW_READY.ordinal()
                && f.item.units(f.stack) == 2 && f.actions.counts().shots() == 0, "Lowered input must preserve supply");
        f.act(GreyboxInput.TOGGLE_LOW_READY, id, 4, 4);
        f.act(GreyboxInput.PRIMARY_DOWN, id, 5, 5);
        f.act(GreyboxInput.TOGGLE_LOW_READY, id, 6, 6);
        f.act(GreyboxInput.PRIMARY_DOWN, id, 7, 7);
        f.actions.tick(30);
        f.act(GreyboxInput.TOGGLE_LOW_READY, id, 8, 31);
        h.assertTrue(f.lastEvent().phase() == GreyboxActions.Phase.NEEDS_CYCLE.ordinal()
                && f.item.units(f.stack) == 1 && f.actions.counts().shots() == 1, "Raising must restore the pending cycle");
        f.act(GreyboxInput.PRIMARY_DOWN, id, 9, 32);
        f.act(GreyboxInput.TOGGLE_LOW_READY, id, 10, 33);
        h.assertTrue(f.lastEvent().phase() == GreyboxActions.Phase.CYCLING.ordinal(), "Busy cycle owns its transition");
        f.actions.tick(32 + GreyboxActions.CYCLE_TICKS);
        h.assertTrue(!f.item.needsCycle(f.stack) && f.actions.counts().shots() == 1, "Cycle completes once");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void nearestEntityBehindOpenHalfSlab(GameTestHelper h) {
        Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 2);
        h.setBlock(new BlockPos(4, 3, 3), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        f.player.setPos(f.player.getX(), f.player.getY() - 0.22, f.player.getZ());
        LivingEntity first = target(h, 6), second = target(h, 8);
        float a = first.getHealth(), b = second.getHealth();
        f.act(GreyboxInput.PRIMARY_DOWN, f.bind(10), 1, 10);
        f.expect(h, GreyboxHit.Outcome.ENTITY);
        h.assertTrue(first.getHealth() < a && second.getHealth() == b && f.actions.counts().entityCandidates() >= 2,
                "True slab shape and nearest target are respected");
        h.succeed();
    }

    public static final class Refusal {
        private final LivingEntity target;
        int count;
        Refusal(LivingEntity target) { this.target = target; }

        @SubscribeEvent
        public void livingAttack(LivingAttackEvent event) {
            if (event.getEntity() != target) return;
            ++count;
            event.setCanceled(true);
        }
    }

    @GameTest(template = "phase0a_empty")
    public static void refusedTargetStillOccludes(GameTestHelper h) {
        Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 1);
        LivingEntity front = target(h, 5), behind = target(h, 8);
        float a = front.getHealth(), b = behind.getHealth();
        Refusal listener = new Refusal(front);
        MinecraftForge.EVENT_BUS.register(listener);
        try {
            f.act(GreyboxInput.PRIMARY_DOWN, f.bind(10), 1, 10);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(listener);
        }
        f.expect(h, GreyboxHit.Outcome.PROTECTED);
        h.assertTrue(listener.count == 1 && front.getHealth() == a && behind.getHealth() == b && f.item.units(f.stack) == 0,
                "Forge refusal stops the query after the first target and does not refund");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void configuredRefillCommitsOnceBeforeRecovery(GameTestHelper h) {
        var config = FHConfig.SERVER.BOLT_ACTION_RIFLE;
        int originalTotal = config.reloadTicks.get();
        int originalFeed = config.feedTicks.get();
        int originalCapacity = config.capacity.get();
        String originalSupply = config.supplyItem.get();
        try {
            config.reloadTicks.set(44);
            config.feedTicks.set(12);
            config.capacity.set(5);
            config.supplyItem.set("minecraft:gold_nugget");
            Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 0);
            ItemStack gold = new ItemStack(Items.GOLD_NUGGET, 7);
            ItemStack iron = new ItemStack(Items.IRON_NUGGET, 3);
            f.player.getInventory().setItem(4, gold);
            f.player.getInventory().setItem(5, iron);
            long token = f.bind(100);
            f.act(GreyboxInput.REPLENISH, token, 1, 100);
            GreyboxDisplay start = f.lastEvent();
            h.assertTrue(start.duration() == 44 && start.ticks() == 44, "Reload edge uses the configured duration");

            config.reloadTicks.set(30);
            config.feedTicks.set(30);
            config.supplyItem.set("minecraft:iron_nugget");
            f.actions.tick(111);
            h.assertTrue(f.item.units(f.stack) == 0 && gold.getCount() == 7, "Stock is untouched before the captured feed tick");
            f.actions.tick(112);
            h.assertTrue(f.item.units(f.stack) == 5 && gold.getCount() == 2 && iron.getCount() == 3,
                    "Feed applies the chosen item and respects the configured capacity");
            var afterFeed = f.actions.counts();
            f.actions.tick(113);
            f.act(GreyboxInput.PRIMARY_DOWN, token, 2, 113);
            h.assertTrue(f.actions.counts().shots() == 0 && f.actions.counts().reloadSlots() == afterFeed.reloadSlots(),
                    "Recovery stays locked and does not scan inventory again");
            f.actions.track(f.player, f.player, 122);
            GreyboxDisplay snapshot = f.lastEvent();
            var playback = new GreyboxMotion.Playback();
            playback.update(snapshot.session(), GreyboxActions.Phase.REPLENISHING, snapshot.ticks(), snapshot.duration(), 50, true);
            h.assertTrue(snapshot.duration() == 44 && snapshot.ticks() == 22 && playback.progress(50, 0) == .5F,
                    "A late viewer starts halfway through the original duration");
            f.actions.tick(143);
            h.assertTrue(f.lastEvent() == snapshot, "Total time retains the original deadline after a tuning change");
            f.actions.tick(144);
            h.assertTrue(f.lastEvent().phase() == GreyboxActions.Phase.READY.ordinal() && f.lastEvent().duration() == 0
                    && f.item.units(f.stack) == 5, "Finishing recovery releases the tool without a second transfer");

            f.item.writeUnits(f.stack, 0);
            config.reloadTicks.set(9);
            config.feedTicks.set(900);
            f.act(GreyboxInput.REPLENISH, token, 3, 150);
            f.actions.tick(158);
            h.assertTrue(iron.getCount() == 3 && f.item.units(f.stack) == 0, "Feed above total waits until the total tick");
            f.actions.tick(159);
            h.assertTrue(iron.isEmpty() && f.item.units(f.stack) == 3 && f.lastEvent().duration() == 0,
                    "Feed is capped at the total duration and the next action uses the new settings");
        } finally {
            config.reloadTicks.set(originalTotal);
            config.feedTicks.set(originalFeed);
            config.capacity.set(originalCapacity);
            config.supplyItem.set(originalSupply);
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void configuredRangeDamageAndCycle(GameTestHelper h) {
        var config = FHConfig.SERVER.BOLT_ACTION_RIFLE;
        int originalRange = config.range.get();
        double originalDamage = config.damage.get();
        int originalCycle = config.cycleTicks.get();
        try {
            config.range.set(2);
            config.damage.set(4.0);
            config.cycleTicks.set(7);
            Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 2);
            LivingEntity target = target(h, 6);
            float health = target.getHealth();
            long token = f.bind(100);
            f.act(GreyboxInput.PRIMARY_DOWN, token, 1, 100);
            f.expect(h, GreyboxHit.Outcome.MISS);
            h.assertTrue(target.getHealth() == health, "Short configured range cannot reach the target");
            f.act(GreyboxInput.PRIMARY_DOWN, token, 2, 101);
            h.assertTrue(f.lastEvent().ticks() == 7 && f.lastEvent().duration() == 7, "Cycle edge uses its configured duration");
            f.actions.tick(107);
            h.assertTrue(f.item.needsCycle(f.stack), "Cycle remains pending before tick seven");
            f.actions.tick(108);
            config.range.set(9);
            f.act(GreyboxInput.PRIMARY_DOWN, token, 3, 109);
            f.expect(h, GreyboxHit.Outcome.ENTITY);
            h.assertTrue(target.getHealth() == health - 4, "A reachable target receives the configured damage");
        } finally {
            config.range.set(originalRange);
            config.damage.set(originalDamage);
            config.cycleTicks.set(originalCycle);
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void observedSwitchConservationAndStaleSession(GameTestHelper h) {
        Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 0);
        ItemStack stock = new ItemStack(Items.IRON_NUGGET, 2);
        f.player.getInventory().setItem(4, stock);
        long a = f.bind(10);
        f.act(GreyboxInput.REPLENISH, a, 1, 10);
        f.player.getInventory().selected = 1;
        f.actions.observeHand(f.player);
        f.player.getInventory().selected = 0;
        f.actions.observeHand(f.player);
        f.actions.tick(20);
        h.assertTrue(stock.getCount() == 2 && f.item.units(f.stack) == 0, "Observed A-B-A does not settle a canceled refill");
        long b = f.bind(21);
        h.assertTrue(a != b, "Instance ID and current held session are distinct");
        var beforeLateIntent = f.actions.counts();
        f.act(GreyboxInput.REPLENISH, a, 999, 21);
        f.actions.tick(31);
        h.assertTrue(f.actions.counts().reloadSlots() == beforeLateIntent.reloadSlots(), "Late intent scans no inventory");
        f.act(GreyboxInput.REPLENISH, b, 1, 32);
        f.act(GreyboxInput.REPLENISH, b, 1, 32);
        f.actions.tick(32 + GreyboxActions.REPLENISH_TICKS);
        f.player.getInventory().selected = 1;
        f.actions.observeHand(f.player);
        ItemStack restored = ItemStack.of(f.stack.save(new CompoundTag()));
        h.assertTrue(stock.isEmpty() && f.item.units(restored) == 2
                && GreyboxItem.identity(f.stack).equals(GreyboxItem.identity(restored)),
                "Exactly the available stock commits once; later switch and NBT round-trip preserve it");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void chargeReleaseDeadlineAndExhaustion(GameTestHelper h) {
        var id = new ResourceLocation(FHMain.MODID, "firearm_greybox_charge");
        if (!GreyboxFeature.CHARGE_PROTOTYPE) {
            h.assertTrue(!ForgeRegistries.ITEMS.containsKey(id), "Experimental charge item should require opt-in");
            h.succeed();
            return;
        }
        Fixture f = setup(h, GreyboxItem.Profile.CHARGE, 2);
        long a = f.bind(100);
        f.act(GreyboxInput.PRIMARY_DOWN, a, 1, 101);
        f.act(GreyboxInput.PRIMARY_UP, a, 2, 108);
        h.assertTrue(f.item.units(f.stack) == 2 && f.actions.counts().shots() == 0, "Early release costs nothing");
        f.act(GreyboxInput.PRIMARY_DOWN, a, 3, 120);
        f.act(GreyboxInput.CANCEL, a, 4, 121);
        f.act(GreyboxInput.PRIMARY_UP, a, 5, 140);
        h.assertTrue(f.item.units(f.stack) == 2 && f.actions.counts().shots() == 0, "Canceled attempt never resolves late");
        long b = f.bind(150);
        f.act(GreyboxInput.PRIMARY_DOWN, b, 1, 151);
        f.actions.tick(159);
        h.assertTrue(f.actions.counts().shots() == 0, "No automatic action at charge deadline");
        f.act(GreyboxInput.PRIMARY_UP, b, 2, 159);
        f.act(GreyboxInput.PRIMARY_UP, b, 2, 159);
        f.act(GreyboxInput.PRIMARY_DOWN, b, 3, 170);
        f.act(GreyboxInput.PRIMARY_UP, b, 4, 180);
        h.assertTrue(f.item.units(f.stack) == 0 && f.actions.counts().shots() == 1 && f.actions.counts().reloadSlots() == 0,
                "One on-time release pays once; exhaustion does not trace or scan");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void chunkBoundaryNeverTickets(GameTestHelper h) {
        Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 1);
        var level = h.getLevel();
        var cache = level.getChunkSource();
        int x = f.eye.getX() >> 4, z = f.eye.getZ() >> 4, edge = Integer.MIN_VALUE;
        for (int d = 0; d < 90; d++) {
            int cx = x + d;
            if (cache.getChunkNow(cx, z) != null && cache.getChunkNow(cx + 1, z) == null) {
                edge = cx;
                break;
            }
        }
        h.assertTrue(edge != Integer.MIN_VALUE, "Fixture has a loaded column adjacent to an absent one");
        Vec3 start = new Vec3(edge * 16 + 15.5, level.getMaxBuildHeight() - 2.5, z * 16 + 4.5);
        boolean hadHolder = cache.hasChunk(edge + 1, z);
        var hit = GreyboxHit.resolve(f.player, start, start.add(4, 0, 0));
        h.assertTrue(hit.outcome() == GreyboxHit.Outcome.UNLOADED && Math.abs(hit.end().x - (edge + 1) * 16) < 1e-5
                        && cache.hasChunk(edge + 1, z) == hadHolder && cache.getChunkNow(edge + 1, z) == null,
                "Exact unloaded edge; neither a new ticket nor a chunk");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void dryFeedbackDoesNotTrace(GameTestHelper h) {
        Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 0);
        long id = f.bind(0);
        f.act(GreyboxInput.PRIMARY_DOWN, id, 1, 1);
        f.act(GreyboxInput.PRIMARY_DOWN, id, 1, 1);
        long feedback = f.events.stream().filter(e -> e.kind() == GreyboxDisplay.REFUSED).count();
        h.assertTrue(feedback == 1 && f.actions.counts().shots() == 0 && f.item.units(f.stack) == 0,
                "One visual-only refused edge and no accepted use or geometry");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void idleAndSnapshotAccounting(GameTestHelper h) {
        Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 0);
        FakePlayer viewer = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "GreyboxObserver"));
        long a = f.bind(0);
        var empty = f.actions.counts();
        for (int t = 1; t <= 100; t++) f.actions.tick(t);
        f.actions.track(f.player, viewer, 100);
        h.assertTrue(f.actions.counts().equals(empty), "100 idle action ticks: no queries, inventory walks, timers or events");
        f.player.getInventory().setItem(4, new ItemStack(Items.IRON_NUGGET));
        f.act(GreyboxInput.REPLENISH, a, 1, 100);
        f.actions.track(f.player, viewer, 101);
        GreyboxDisplay snapshot = f.lastEvent();
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            snapshot.encode(buf);
            int bytes = buf.readableBytes();
            h.assertTrue(snapshot.equals(new GreyboxDisplay(buf)) && bytes <= 40 && GreyboxItem.identity(f.stack).equals(snapshot.stackId()) && !buf.isReadable()
                    && snapshot.ticks() == GreyboxActions.REPLENISH_TICKS - 1 && f.actions.counts().snapshots() == 1,
                    "One bounded phase snapshot with the authored action time remaining");
            buf.clear();
            GreyboxInput intent = GreyboxInput.action(GreyboxInput.PRIMARY_DOWN, a, 2);
            intent.encode(buf);
            h.assertTrue(intent.equals(new GreyboxInput(buf)) && !buf.isReadable(), "Intent codec round-trips");
        } finally {
            buf.release();
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void nativeSelectHandlerAbortsWithinOneTick(GameTestHelper h) {
        Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 0);
        f.player.getInventory().setItem(4, new ItemStack(Items.IRON_NUGGET, 2));
        ServerGamePacketListenerImpl fakeSender = f.player.connection;
        ServerGamePacketListenerImpl vanilla = new ServerGamePacketListenerImpl(h.getLevel().getServer(),
                new Connection(PacketFlow.SERVERBOUND), f.player);
        // Keep publication on Forge's no-op fake sender, but exercise the mixed-in real handler.
        f.player.connection = fakeSender;
        GreyboxActions.receive(f.player, GreyboxInput.bind(1, 0, f.item.profileCode()));
        long a = GreyboxActions.heldSessionId(f.player);
        try {
            h.assertTrue(a != 0, "Session is bound in the runtime used by actual packet hooks");
            GreyboxActions.receive(f.player, GreyboxInput.action(GreyboxInput.REPLENISH, a, 1));
            vanilla.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(1));
            vanilla.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(0));
            h.assertTrue(GreyboxActions.heldSessionId(f.player) == 0 && f.player.getInventory().selected == 0
                            && f.item.units(f.stack) == 0 && f.player.getInventory().getItem(4).getCount() == 2,
                    "Real selected-slot handler sees the middle slot even when final slot is unchanged");
        } finally {
            GreyboxActions.receive(f.player, GreyboxInput.action(GreyboxInput.CANCEL, a, 2));
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void visibleCueRecipeSeparatesStatesAndAfterCancel(GameTestHelper h) {
        var ready = GreyboxMotion.pose(GreyboxActions.Phase.READY, 0, true, 0, false);
        var cycle = GreyboxMotion.pose(GreyboxActions.Phase.CYCLING, .5F, true, 0, false);
        var charging = GreyboxMotion.pose(GreyboxActions.Phase.CHARGING, .5F, true, 0, false);
        var charged = GreyboxMotion.pose(GreyboxActions.Phase.CHARGING, 1, true, 0, false);
        var refill = GreyboxMotion.pose(GreyboxActions.Phase.REPLENISHING, .5F, true, 0, false);
        var dry = GreyboxMotion.pose(GreyboxActions.Phase.READY, 0, false, 1, true);
        var aborted = GreyboxMotion.pose(GreyboxActions.Phase.UNBOUND, 0, true, 0, false);
        h.assertTrue(cycle.light() == GreyboxMotion.Light.AMBER && cycle.markerHeight() > ready.markerHeight()
                        && cycle.markerSide() == 0 && charging.light() == GreyboxMotion.Light.TEAL
                        && charged.light() == GreyboxMotion.Light.LIT && charged.markerTravel() > charging.markerTravel()
                        && charged.markerSide() == 0 && refill.light() == GreyboxMotion.Light.VIOLET
                        && refill.markerSide() > .25F && refill.roll() < 0
                        && refill.markerHeight() < ready.markerHeight() && dry.light() == GreyboxMotion.Light.RED
                        && aborted.equals(ready), "Cycles lift, replenishes move sideways, charges extend; all cancel to rest");
        for (int i = 0; i <= 16; ++i) {
            var moment = GreyboxMotion.pose(GreyboxActions.Phase.REPLENISHING, i / 16F, true, 0, false);
            h.assertTrue(moment.markerHeight() + GreyboxMotion.MARKER_HEIGHT > GreyboxMotion.SPINE_TOP + .05F,
                    "The replenishing marker never drops fully behind the spine");
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void viewmodelRetractsAgainstBlockShapes(GameTestHelper h) {
        Fixture f = setup(h, GreyboxItem.Profile.MANUAL, 2);
        f.player.setYRot(0);
        f.player.setXRot(0);
        // Position the eyes just above block center and face +Z, half a block from its north face.
        BlockPos eye = f.eye;
        f.player.setPos(eye.getX() + .5, eye.getY() + .70 - f.player.getEyeHeight(), eye.getZ() + .5);
        var level = h.getLevel();
        level.setBlockAndUpdate(eye.south(), Blocks.STONE.defaultBlockState());
        float wall = GreyboxMotion.wallLowering(f.player);
        h.assertTrue(wall > .80F && wall < .83F, "Expected graduated response half a block from wall: " + wall);
        level.setBlockAndUpdate(eye.south(), Blocks.SMOOTH_STONE_SLAB.defaultBlockState());
        h.assertTrue(GreyboxMotion.wallLowering(f.player) == 0, "Clear space above a bottom slab should leave sight free");
        float lowering = 0;
        for (int i = 0; i < 3; i++) lowering = GreyboxMotion.approachLowering(lowering, 1);
        h.assertTrue(lowering == 1 && GreyboxMotion.approachLowering(lowering, 0) == .8F, "Posture entry and return rates");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void inspectionGestureTapHoldAndInvalidation(GameTestHelper h) {
        var gesture = new GreyboxMotion.InspectionGesture();
        int threshold = GreyboxMotion.InspectionGesture.HOLD_MILLIS;
        h.assertTrue(!gesture.release(10), "A release without an eligible press is inert");
        gesture.press(10);
        h.assertTrue(!gesture.isInspecting(10 + threshold - 1) && gesture.release(10 + threshold - 1)
                        && !gesture.release(10 + threshold - 1),
                "A tap is decided only on the first short release");
        gesture.press(20);
        gesture.press(20 + threshold - 1);
        h.assertTrue(gesture.isInspecting(20 + threshold) && gesture.poseWeight(20 + threshold + 50) > 0
                        && !gesture.canRead(20 + threshold + GreyboxMotion.InspectionGesture.TURN_MILLIS - 1)
                        && gesture.canRead(20 + threshold + GreyboxMotion.InspectionGesture.TURN_MILLIS)
                        && gesture.poseWeight(20 + threshold + GreyboxMotion.InspectionGesture.TURN_MILLIS) == 1
                        && !gesture.release(20 + threshold) && !gesture.isTracking() && !gesture.canRead(1000),
                "Repeat cannot extend the threshold; holding opens the view and release never refills");
        gesture.press(40);
        h.assertTrue(!gesture.release(40 + threshold), "A long release cannot become a tap without a rendered frame");
        gesture.press(50);
        gesture.clear(); // Slot, focus, menu, a conflicting edge, or a running server phase.
        h.assertTrue(!gesture.release(51) && gesture.poseWeight(50 + threshold) == 0,
                "Interrupted short input cannot refill, nor can an idle tick start inspection");
        gesture.press(60);
        h.assertTrue(gesture.isInspecting(60 + threshold), "The next real press is independent");
        gesture.clear();
        h.assertTrue(!gesture.isInspecting(60 + threshold) && !gesture.release(60 + threshold + 1),
                "Interrupting inspection hides it immediately and suppresses the late release");

        var playback = new GreyboxMotion.Playback();
        h.assertTrue(!playback.isIdle(), "An unbound item cannot be inspected");
        playback.update(1, GreyboxActions.Phase.NEEDS_CYCLE, 0, 0, 70, false);
        h.assertTrue(playback.isIdle(), "Waiting for a cycle is distinct from actively cycling");
        playback.update(1, GreyboxActions.Phase.CYCLING, GreyboxActions.CYCLE_TICKS, GreyboxActions.CYCLE_TICKS, 71, true);
        h.assertTrue(!playback.isIdle(), "A timed cycle blocks inspection");
        playback.update(1, GreyboxActions.Phase.REPLENISHING, GreyboxActions.REPLENISH_TICKS, GreyboxActions.REPLENISH_TICKS, 80, true);
        h.assertTrue(!playback.isIdle(), "A timed refill blocks inspection");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void a1PoseMixStartsAtAppliedPose(GameTestHelper h) {
        var tracks = new java.util.EnumMap<FrostspinePose.Cue, List<FrostspinePose.Key>>(FrostspinePose.Cue.class);
        for (var cue : FrostspinePose.Cue.values()) {
            if (cue == FrostspinePose.Cue.CYCLE_AIM) continue; // This fixture uses legacy view tracks.
            float x = cue == FrostspinePose.Cue.AIM ? .125F : cue == FrostspinePose.Cue.REFILL ? -.25F : 0;
            float accent = cue == FrostspinePose.Cue.CYCLE ? 1 : 0;
            tracks.put(cue, List.of(new FrostspinePose.Key(0, 0, 0, 0, 0, 0, 0, 0, 0),
                    new FrostspinePose.Key(.5F, x, 0, 0, 0, 0, 0, -2 * x, accent),
                    new FrostspinePose.Key(1, x, 0, 0, 0, 0, 0, -2 * x, 0)));
        }
        var clips = new FrostspinePose.ClipSet(tracks);
        for (var feedback : List.of(FrostspinePose.Cue.ACCEPTED, FrostspinePose.Cue.REFUSED)) {
            var aimed = new FrostspinePose.Mixer();
            aimed.sample(clips, FrostspinePose.Cue.AIM, 1, 0);
            aimed.sample(clips, FrostspinePose.Cue.AIM, 1, 3);
            aimed.sample(clips, feedback, .5F, 3, 1);
            h.assertTrue(aimed.sample(clips, feedback, .5F, 5, 1).x() == .125F,
                    "Shot and refusal feedback must preserve the held aim offset");
        }
        var mixer = new FrostspinePose.Mixer();
        var aim = FrostspinePose.Cue.AIM;
        var refill = FrostspinePose.Cue.REFILL;
        var first = mixer.sample(clips, aim, .5F, 100);
        h.assertTrue(first.x() == 0, "A new view starts at identity");
        float interrupted = mixer.sample(clips, aim, .5F, 101).x();
        h.assertTrue(interrupted == .0625F && mixer.sample(clips, refill, .5F, 101) == first
                        && first.x() == interrupted,
                "A cue interrupted mid-blend anchors to the last rendered pose and reuses its result");
        float next = mixer.sample(clips, refill, .5F, 102).x();
        h.assertTrue(next == -.09375F, "The new target mixes continuously from the interrupted pose");
        var fraction = mixer.sample(clips, refill, .25F, 103);
        h.assertTrue(fraction.x() == -.125F && fraction.support() == .25F,
                "Once blended, cursor fraction interpolates the authored channels");
        var fallback = FrostspinePose.ClipSet.IDENTITY;
        h.assertTrue(mixer.sample(fallback, refill, .5F, 103).x() == -.125F
                        && mixer.sample(fallback, refill, .5F, 105).x() == 0 && first.support() == 0,
                "Reload eases from the last pose to deterministic identity without retaining old data");
        mixer.sample(clips, aim, 1, 106);
        h.assertTrue(mixer.sample(clips, aim, 1, 108).x() == .125F, "Non-neutral pose has settled");
        mixer.reset();
        h.assertTrue(mixer.sample(clips, aim, 1, 109).x() == 0, "An item or view reset discards the previous pose");

        var cycle = FrostspinePose.Cue.CYCLE;
        mixer.reset();
        h.assertTrue(mixer.sample(clips, cycle, -1, 110).accent() == 0
                        && mixer.sample(clips, cycle, .25F, 112).accent() == .5F
                        && mixer.sample(clips, cycle, .5F, 112.5).accent() == 1
                        && mixer.sample(clips, cycle, .75F, 113).accent() == .5F
                        && mixer.sample(clips, cycle, 2, 114).accent() == 0,
                "The decorative cycle accent rises and returns within its normalized bounds");
        float lifted = mixer.sample(clips, cycle, .5F, 114.5).accent();
        h.assertTrue(lifted == 1 && mixer.sample(clips, aim, 1, 114.5).accent() == lifted
                        && mixer.sample(clips, aim, 1, 115.5).accent() == .5F
                        && mixer.sample(clips, aim, 1, 116.5).accent() == 0,
                "An interruption recovers from the last rendered accent to the neutral cue");

        for (float invalid : new float[] { -.125F, 1.125F, Float.NaN }) {
            boolean rejected = false;
            try {
                new FrostspinePose.Key(.5F, 0, 0, 0, 0, 0, 0, 0, invalid);
            } catch (IllegalArgumentException expected) {
                rejected = true;
            }
            h.assertTrue(rejected, "Out-of-range accent keys cannot reach the sampler");
        }
        tracks.put(aim, tracks.get(cycle));
        boolean wrongCueRejected = false;
        try {
            new FrostspinePose.ClipSet(tracks);
        } catch (IllegalArgumentException expected) {
            wrongCueRejected = true;
        }
        h.assertTrue(wrongCueRejected, "Only the cycle cue may author a non-neutral accent");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void playbackRecoversFromEarlyReleaseAndClearsOnInvalidation(GameTestHelper h) {
        GreyboxMotion.Playback playback = new GreyboxMotion.Playback();
        playback.update(7, GreyboxActions.Phase.CHARGING, GreyboxActions.CHARGE_TICKS, GreyboxActions.CHARGE_TICKS, 100, true);
        var before = playback.sample(104, 0, true);
        playback.update(7, GreyboxActions.Phase.READY, 0, 0, 104, true);
        var first = playback.sample(104, 0, true);
        var halfway = playback.sample(106, 0, true);
        var neutral = GreyboxMotion.pose(GreyboxActions.Phase.READY, 0, true, 0, false);
        h.assertTrue(before.markerTravel() == first.markerTravel() && first.light() == neutral.light()
                        && halfway.markerTravel() < first.markerTravel() && halfway.markerTravel() > neutral.markerTravel()
                        && playback.sample(108, 0, true).equals(neutral),
                "Early release uses the new stable light immediately and eases the marker back in four ticks");
        playback.flash(108, true);
        h.assertTrue(playback.sample(108, 0, true).light() == GreyboxMotion.Light.RED, "Dry feedback is visible");
        playback.update(7, GreyboxActions.Phase.CHARGING, GreyboxActions.CHARGE_TICKS, GreyboxActions.CHARGE_TICKS, 109, true);
        h.assertTrue(playback.sample(109, 0, true).light() == GreyboxMotion.Light.TEAL, "New action clears the old flash");
        playback.update(0, GreyboxActions.Phase.UNBOUND, 0, 0, 110, false);
        playback.update(8, GreyboxActions.Phase.READY, 0, 0, 110, false);
        h.assertTrue(playback.sample(110, 0, true).equals(neutral),
                "A switched-away session cannot resume its old cue after rebinding");
        h.succeed();
    }
}
