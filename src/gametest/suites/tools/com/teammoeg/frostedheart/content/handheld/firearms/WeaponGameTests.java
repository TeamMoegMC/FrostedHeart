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

package com.teammoeg.frostedheart.content.handheld.firearms;

import com.mojang.authlib.GameProfile;
import com.teammoeg.frostedheart.FHMain;
import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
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
public final class WeaponGameTests {
    private WeaponGameTests() {}

    private record Fixture(FakePlayer player, WeaponItem item, ItemStack stack, WeaponActions actions,
                           List<WeaponSnapshot> events, BlockPos eye) {
        WeaponSnapshot lastEvent() {
            return events.get(events.size() - 1);
        }
        long bind(long tick) {
            actions.accept(player, WeaponInput.bind(1, player.getInventory().selected, item), tick);
            return lastEvent().session();
        }
        void act(int op, long session, int seq, long tick) {
            actions.accept(player, WeaponInput.action(op, session, seq), tick);
        }
        void expect(GameTestHelper h, WeaponHit.Outcome outcome) {
            WeaponSnapshot edge = null;
            for (WeaponSnapshot e : events) if (e.kind() == WeaponSnapshot.SHOT) edge = e;
            h.assertTrue(edge != null && edge.result() == outcome.ordinal(), "Expected " + outcome + ", got " + edge);
            h.assertTrue(edge.hitBlock() == (outcome == WeaponHit.Outcome.BLOCKED)
                            && edge.hitEntity() == (outcome == WeaponHit.Outcome.ENTITY),
                    "Contact effects must respect the authoritative shot result");
        }
    }

    /** Exercises the same data reload path as a pack override and restores the active resource set. */
    private static final class ModelOverride implements AutoCloseable {
        private final net.minecraft.server.packs.resources.ResourceManager resources;
        private final java.util.Map<ResourceLocation, JsonElement> original = new java.util.HashMap<>();
        private final java.util.Map<ResourceLocation, JsonElement> working;
        final JsonObject rifle;

        ModelOverride(GameTestHelper h) {
            resources = h.getLevel().getServer().getResourceManager();
            var paths = net.minecraft.resources.FileToIdConverter.json("firearms/models");
            paths.listMatchingResources(resources).forEach((path, resource) -> {
                try (var reader = resource.openAsReader()) {
                    original.put(paths.fileToId(path), JsonParser.parseReader(reader));
                } catch (java.io.IOException error) { throw new java.io.UncheckedIOException(error); }
            });
            working = new java.util.HashMap<>(original);
            var id = new ResourceLocation(FHMain.MODID, "bolt_action_rifle");
            rifle = original.get(id).getAsJsonObject().deepCopy();
            working.put(id, rifle);
        }

        JsonObject edit(String name) {
            var id = new ResourceLocation(FHMain.MODID, name);
            var model = working.get(id).getAsJsonObject().deepCopy();
            working.put(id, model);
            return model;
        }

        void apply() { reload(working); }
        @Override public void close() { reload(original); }
        private void reload(java.util.Map<ResourceLocation, JsonElement> data) {
            new WeaponDefinitions().apply(data, resources, net.minecraft.util.profiling.InactiveProfiler.INSTANCE);
        }
    }

    private static Fixture setup(GameTestHelper h, int units) {
        return setup(h, FHItems.BOLT_ACTION_RIFLE.get(), units);
    }

    private static Fixture setup(GameTestHelper h, WeaponItem item, int units) {
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "GreyboxFixture"));
        BlockPos eye = h.absolutePos(new BlockPos(2, 3, 3));
        Vec3 p = Vec3.atCenterOf(eye);
        player.setPos(p.x, p.y - player.getEyeHeight(), p.z);
        player.setXRot(0);
        player.setYRot(-90);
        ItemStack stack = new ItemStack(item);
        item.bindIdentity(stack);
        item.addToStore(stack, units - item.units(stack));
        item.closeAction(stack);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        List<WeaponSnapshot> events = new ArrayList<>();
        return new Fixture(player, item, stack, new WeaponActions((actor, viewer, event) -> events.add(event)), events, eye);
    }

    /** Explicit chamber and surplus persist across item serialization. */
    @GameTest(template = "phase0a_empty")
    public static void persistedChamberAndSurplus(GameTestHelper h) {
        WeaponItem rifle = FHItems.BOLT_ACTION_RIFLE.get();
        for (boolean pending : new boolean[]{false, true}) {
            ItemStack gun = new ItemStack(rifle);
            var tag = gun.getOrCreateTagElement(WeaponItem.STATE);
            tag.putInt("units", 7);
            tag.putBoolean("needs_cycle", pending);
            tag.putBoolean(WeaponItem.CHAMBERED, !pending);
            UUID id = rifle.bindIdentity(gun);
            ItemStack saved = ItemStack.of(gun.save(new net.minecraft.nbt.CompoundTag()));
            h.assertTrue(id.equals(rifle.bindIdentity(saved)) && rifle.units(saved) == 7
                    && rifle.chambered(saved) == !pending && rifle.needsCycle(saved) == pending, "Serialization changed a held item");
            rifle.closeAction(saved);
            h.assertTrue(rifle.units(saved) == 7 && rifle.spend(saved) && rifle.units(saved) == 6
                    && rifle.needsCycle(saved) && !rifle.chambered(saved), "Chambering or spending lost the surplus");
        }
        h.succeed();
    }

    /** A step captures its source count, advances once per marker, and keeps committed supply after cancellation. */
    @GameTest(template = "phase0a_empty")
    public static void individualRefillMarkers(GameTestHelper h) {
        Fixture f = setup(h, 1);
        long id = f.bind(10);
        ItemStack stock = new ItemStack(FHItems.CARTRIDGE_762X54R.get(), 2);
        f.player.getInventory().setItem(4, stock);
        f.act(WeaponInput.REPLENISH, id, 1, 11);
        h.assertTrue(f.lastEvent().reload().slot().equals("reload.loaded.start"), "Incorrect opening branch");
        int duration = f.lastEvent().duration();
        f.actions.tick(11 + duration);
        duration += f.lastEvent().duration();
        f.actions.tick(11 + duration);
        h.assertTrue(f.lastEvent().reload().slot().equals("reload.loaded.insert") && f.item.units(f.stack) == 2
                && f.item.chambered(f.stack) && stock.getCount() == 1, "First marker lost the original round");
        f.actions.tick(11 + duration);
        f.act(WeaponInput.CANCEL, id, 2, 12 + duration);
        f.actions.tick(12 + 2L * duration);
        h.assertTrue(stock.getCount() == 1 && f.item.units(f.stack) == 2 && !f.item.needsCycle(f.stack), "Cancel replayed a marker");
        var idle = f.actions.counts();
        for (int i = 0; i < 100; i++) f.actions.tick(200 + i);
        h.assertTrue(f.actions.counts().equals(idle), "Canceled sequence left active work");
        h.succeed();
    }

    /** Continuous reloads advance on the transfer tick and reserve the tail for the closing step. */
    @GameTest(template = "phase0a_empty")
    public static void continuousRifleReloadHasNoHoldBetweenRounds(GameTestHelper h) {
        try (var tuning = new ModelOverride(h)) {
            tuning.rifle.addProperty("capacity", 3);
            tuning.rifle.addProperty("roundsPerStep", 1);
            tuning.rifle.addProperty("reloadTicks", 36);
            for (int initial = 0; initial <= 2; initial++) {
                tuning.rifle.addProperty("feedTicks", initial == 2 ? 19 : 0);
                tuning.apply();
                Fixture f = setup(h, initial);
                int count = 3 - initial;
                ItemStack stock = new ItemStack(FHItems.CARTRIDGE_762X54R.get(), count);
                f.player.getInventory().setItem(4, stock);
                long session = f.bind(100);
                f.act(WeaponInput.REPLENISH, session, 1, 100);
                String opening = initial == 0 ? "reload.empty." : "reload.loaded.";
                int prepare = initial == 0 ? 18 : 37;
                int insert = initial == 2 ? 19 : 13;
                int finish = initial == 0 ? 16 : 15;
                expectReloadStep(h, f, opening + "start", prepare, List.of());
                int start = 100 + prepare;
                f.actions.tick(start);
                for (int i = 0; i < count; i++) {
                    expectReloadStep(h, f, opening + "insert", insert, List.of(insert));
                    int step = f.lastEvent().reload().step();
                    f.actions.tick(start + insert - 1);
                    h.assertTrue(stock.getCount() == count - i, "A transfer must not happen early");
                    int before = f.events.size();
                    start += insert;
                    f.actions.tick(start);
                    h.assertTrue(stock.getCount() == count - i - 1 && f.item.units(f.stack) == initial + i + 1,
                            "One transfer must commit for each step");
                    h.assertTrue(f.events.get(before).reload().markers() == 1 && f.events.get(before).reload().step() == step,
                            "Publish the transfer before the next segment");
                    h.assertTrue(f.lastEvent().reload().step() == step + 1 && f.lastEvent().ticks() == f.lastEvent().duration(),
                            "The next segment must begin on the commit tick");
                }
                expectReloadStep(h, f, opening + "finish", finish, List.of());
                f.actions.tick(start + finish - 1);
                h.assertTrue(f.lastEvent().reload().slot().equals(opening + "finish"), "The closing tail must play to the end");
                f.actions.tick(start + finish);
                h.assertTrue(f.lastEvent().phase() == WeaponActions.Phase.READY.ordinal() && f.item.chambered(f.stack),
                        "The closing step must finish the reload");
            }
        }
        h.succeed();
    }

    private static void expectReloadStep(GameTestHelper h, Fixture f, String slot, int duration, List<Integer> markers) {
        var step = f.lastEvent();
        h.assertTrue(step.reload().slot().equals(slot) && step.duration() == duration
                && step.reload().markerTicks().equals(markers), "Expected " + slot + ", got " + step);
    }

    /** Inventory may disappear on either side of the decision to start another insert. */
    @GameTest(template = "phase0a_empty")
    public static void depletedStockUsesTheCorrectClosingStep(GameTestHelper h) {
        for (int removeAt : new int[]{17, 30, 32}) {
            var f = setup(h, 0);
            var stock = new ItemStack(FHItems.CARTRIDGE_762X54R.get(), 3);
            f.player.getInventory().setItem(4, stock);
            long session = f.bind(0);
            f.act(WeaponInput.REPLENISH, session, 1, 0);
            int recoveryStart = switch (removeAt) { case 17 -> 18; case 30 -> 31; default -> 44; };
            for (int t = 1; t <= recoveryStart; t++) {
                if (t == removeAt) stock.setCount(t == 30 ? 1 : 0);
                f.actions.tick(t);
            }
            String slot = switch (removeAt) {
                case 17 -> "reload.empty.abort";
                case 30 -> "reload.empty.finish";
                default -> "reload.empty.abort.loaded";
            };
            expectReloadStep(h, f, slot, 16, List.of());
            int count = removeAt == 17 ? 0 : 1;
            h.assertTrue(f.item.units(f.stack) == count && !f.item.chambered(f.stack) && stock.isEmpty(),
                    "An abort must not move another unit or chamber before recovery completes");
            f.actions.tick(recoveryStart + 16);
            h.assertTrue(f.lastEvent().reload().action() == 0 && f.item.units(f.stack) == count && f.item.chambered(f.stack) == (count > 0),
                    "Recovery must preserve committed supply and finish according to its outcome");
        }
        h.succeed();
    }

    /** Equal totals can select different next supplies after serialization and installation. */
    @GameTest(template = "phase0a_empty")
    public static void orderedMagazineRetainsNextType(GameTestHelper h) {
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) { h.succeed(); return; }
        var gun = (WeaponItem) ForgeRegistries.ITEMS.getValue(new ResourceLocation(FHMain.MODID, "firearm_greybox_carbine"));
        var mag = (MagazineItem) ForgeRegistries.ITEMS.getValue(new ResourceLocation(FHMain.MODID, "firearm_greybox_magazine"));
        for (boolean reversed : List.of(false, true)) {
            ItemStack contents = new ItemStack(mag);
            var first = reversed ? net.minecraft.world.item.Items.GOLD_NUGGET : net.minecraft.world.item.Items.IRON_NUGGET;
            var second = reversed ? net.minecraft.world.item.Items.IRON_NUGGET : net.minecraft.world.item.Items.GOLD_NUGGET;
            h.assertTrue(mag.add(contents.getOrCreateTag(), first, 1) == 1 && mag.add(contents.getTag(), second, 1) == 1, "Mixed transfer failed");
            ItemStack stack = new ItemStack(gun);
            MagazineStore.install(stack, contents);
            stack = ItemStack.of(stack.save(new net.minecraft.nbt.CompoundTag()));
            gun.closeAction(stack);
            h.assertTrue(gun.units(stack) == 2 && ForgeRegistries.ITEMS.getKey(second).toString().equals(gun.chamberSupply(stack)), "Selected wrong next slot");
            h.assertTrue(gun.spend(stack), "Could not consume the first round");
            gun.closeAction(stack);
            h.assertTrue(gun.units(stack) == 1 && ForgeRegistries.ITEMS.getKey(first).toString().equals(gun.chamberSupply(stack)), "Lost remaining slot type");
        }
        h.succeed();
    }

    /** Both clocks can advance without visiting a server timer. A late viewer receives only current state. */
    @GameTest(template = "phase0a_empty")
    public static void dualCellSession(GameTestHelper h) {
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) { h.succeed(); return; }
        var seed = setup(h, 0);
        var item = (DualCellItem) ForgeRegistries.ITEMS.getValue(new ResourceLocation(FHMain.MODID, "firearm_greybox_dual_cell"));
        var stack = new ItemStack(item);
        seed.player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var f = new Fixture(seed.player, item, stack, seed.actions, seed.events, seed.eye);
        long lease = f.bind(10);
        f.act(WeaponInput.PRIMARY_DOWN, lease, 1, 11);
        f.act(WeaponInput.AUXILIARY_DOWN, lease, 2, 13);
        f.actions.tick(22);
        f.actions.track(f.player, f.player, 22);
        var edge = f.lastEvent();
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            edge.encode(buffer);
            h.assertTrue(new WeaponSnapshot(buffer).equals(edge) && !buffer.isReadable(), "Both clocks must round-trip");
        } finally { buffer.release(); }
        h.assertTrue(edge.fields().getInt(ChargeChannels.PRIMARY_CLOCK) == 8 && edge.fields().getInt(ChargeChannels.AUXILIARY_CLOCK) == 9 && f.actions.counts().timerVisits() == 0,
                "Independent, saturated clocks advance from edges");
        f.act(WeaponInput.AUXILIARY_UP, lease, 3, 30);
        var cells = item.chargeChannels();
        h.assertTrue(cells.primary().units(stack) == 3 && cells.auxiliary().units(stack) == 4
                && f.lastEvent().fields().getInt(ChargeChannels.PRIMARY_CLOCK) == 8 && !f.lastEvent().fields().contains(ChargeChannels.AUXILIARY_CLOCK), "Release charged the wrong cell");
        f.player.getInventory().selected = 1;
        f.actions.observeHand(f.player);
        f.act(WeaponInput.PRIMARY_UP, lease, 4, 40);
        ItemStack restored = ItemStack.of(stack.save(new CompoundTag()));
        h.assertTrue(cells.primary().units(restored) == 3 && cells.auxiliary().units(restored) == 4
                && f.lastEvent().fields() == null, "Late release after slot change must leave stored balances intact");
        h.succeed();
    }

    /** Outcome is independent of which eligible release wins the last point of a shared cell. */
    @GameTest(template = "phase0a_empty")
    public static void contendedChargeRelease(GameTestHelper h) {
        var cell = new ChargeChannels.Cell("shared", 1, 1, 4);
        var channels = new ChargeChannels(cell, cell);
        for (boolean first : new boolean[]{false, true}) {
            var stack = new ItemStack(Items.STICK);
            var held = channels.new Held();
            h.assertTrue(held.press(stack, first, 0) && held.press(stack, !first, 0), "Both inputs can start");
            int[] commits = {0};
            Runnable effect = () -> commits[0]++;
            held.release(stack, first, 4, effect);
            held.release(stack, !first, 4, effect);
            held.release(stack, first, 5, effect);
            h.assertTrue(commits[0] == 1 && cell.units(stack) == 0 && !held.active(), "A single point paid twice");
        }
        h.succeed();
    }

    /** Even with sufficient source stock, a strict two-unit transfer requires two destination slots at commit. */
    @GameTest(template = "phase0a_empty")
    public static void strictGroupRechecksDestination(GameTestHelper h) {
        var f = setup(h, 0);
        var stock = new ItemStack(Items.IRON_NUGGET, 2);
        var rules = WeaponDefinitions.readModel(ForgeRegistries.ITEMS.getKey(f.item), JsonParser.parseString("""
                {"capacity":3, "reloadTicks":20, "feedTicks":10, "roundsPerStep":2,
                 "supplyItem":"minecraft:iron_nugget", "partialBatch":false}
                """).getAsJsonObject(), f.item.registration);
        ReloadMechanism.Context ctx = new ReloadMechanism.Context() {
            public net.minecraft.server.level.ServerPlayer player() { return f.player; }
            public WeaponItem item() { return f.item; }
            public ItemStack stack() { return f.stack; }
            public WeaponDefinitions.Model model() { return rules; }
            public int available(ItemSelection type, int limit) { return Math.min(stock.getCount(), limit); }
            public int feed(ItemSelection type, int limit) {
                int count = Math.min(available(type, limit), capacity() - item().units(stack()));
                stock.shrink(count);
                item().addToStore(stack(), count);
                return count;
            }
        };
        var action = java.util.Objects.requireNonNull(LooseRoundReload.start(ctx));
        h.assertTrue(action.advance(ctx) && action.step().slot().endsWith(".insert"), "Zero preparation must reach insert");
        f.item.addToStore(f.stack, 2);
        boolean committed = action.commit(ctx, 0);
        h.assertTrue(!committed && stock.getCount() == 2 && f.item.units(f.stack) == 2,
                "Strict batch committed partially when the destination shrank");
        h.succeed();
    }

    /** A tag admits both magazine sizes. Capacity and next supply follow the installed item after a save. */
    @GameTest(template = "phase0a_empty")
    public static void differentMagazinesShareOneWell(GameTestHelper h) {
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) { h.succeed(); return; }
        var f = magazineFixture(h);
        var gun = f.item;
        var shortType = (MagazineItem) ForgeRegistries.ITEMS.getValue(new ResourceLocation(FHMain.MODID, "firearm_greybox_short_magazine"));
        var shortMag = new ItemStack(shortType);
        var data = shortMag.getOrCreateTag();
        var ammo = FHItems.CARTRIDGE_762X54R.get();
        var model = WeaponDefinitions.forItem(gun);
        h.assertTrue(shortType.add(data, Items.IRON_NUGGET, 1) == 0 && shortType.add(data, ammo, 9) == 5,
                "Short magazine must use its configured items and capacity");
        h.assertTrue(gun.capacity(f.stack, model) == 13, "Installed standard magazine capacity");
        f.player.getInventory().setItem(4, shortMag);
        long session = f.bind(0);
        f.act(WeaponInput.REPLENISH, session, 1, 1);
        f.actions.tick(9);
        h.assertTrue(!MagazineStore.hasMagazine(f.stack) && gun.capacity(f.stack, model) == 1, "Removed magazine still supplies capacity");
        f.actions.tick(11);
        f.actions.tick(19);
        f.actions.tick(23);
        var saved = ItemStack.of(f.stack.save(new CompoundTag()));
        h.assertTrue(gun.capacity(saved, model) == 6 && gun.units(saved) == 6 && gun.spend(saved), "Short magazine state after serialization");
        gun.closeAction(saved);
        h.assertTrue(gun.chamberSupply(saved).equals("frostedheart:cartridge_762x54r") && gun.units(saved) == 5,
                "Inserted short magazine lost its capacity or type during exchange and save");
        h.succeed();
    }

    /** An exact magazine ID excludes a fuller incompatible item. Author timing controls both ownership boundaries. */
    @GameTest(template = "phase0a_empty")
    public static void magazineFilteringAndAuthoredTicks(GameTestHelper h) {
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) { h.succeed(); return; }
        try (var tuning = new ModelOverride(h)) {
            var model = tuning.edit("firearm_greybox_carbine");
            model.addProperty("magazines", "frostedheart:firearm_greybox_short_magazine");
            model.getAsJsonObject("magazineTiming").getAsJsonObject("drop").addProperty("magazineInserted", 17);
            tuning.apply();
            var f = magazineFixture(h);
            var shortType = (MagazineItem) ForgeRegistries.ITEMS.getValue(new ResourceLocation(FHMain.MODID, "firearm_greybox_short_magazine"));
            var shortMag = new ItemStack(shortType);
            shortType.add(shortMag.getOrCreateTag(), FHItems.CARTRIDGE_762X54R.get(), 2);
            f.player.getInventory().setItem(5, shortMag);
            long id = f.bind(0);
            f.player.setShiftKeyDown(true);
            f.act(WeaponInput.REPLENISH, id, 1, 1);
            expectReloadStep(h, f, "reload.magazine.drop", 18, List.of(4, 17));
            f.actions.tick(5);
            f.actions.tick(17);
            h.assertTrue(!MagazineStore.hasMagazine(f.stack) && !shortMag.isEmpty(), "Installed before the authored tick");
            f.actions.tick(18);
            h.assertTrue(MagazineStore.magazineCopy(f.stack).is(shortType) && f.player.getInventory().getItem(5).isEmpty()
                            && MagazineItem.rounds(f.player.getInventory().getItem(4).getTag()) == 12,
                    "Wrong magazine or ownership at the authored insert tick");
        }
        h.succeed();
    }

    /** Authored IDs select inventory; a definition reload cannot reinterpret rounds already in a store. */
    @GameTest(template = "phase0a_empty")
    public static void looseSupplySurvivesDefinitionChange(GameTestHelper h) {
        var f = setup(h, 0);
        var iron = new ItemStack(Items.IRON_NUGGET, 2);
        f.player.getInventory().setItem(3, iron);
        long id = f.bind(0);
        f.act(WeaponInput.REPLENISH, id, 1, 1);
        h.assertTrue(f.lastEvent().kind() == WeaponSnapshot.REFUSED && iron.getCount() == 2, "Default rifle accepted an iron nugget");
        var cartridge = new ItemStack(FHItems.CARTRIDGE_762X54R.get());
        f.player.getInventory().setItem(4, cartridge);
        f.act(WeaponInput.REPLENISH, id, 2, 2);
        f.actions.tick(20);
        f.actions.tick(33);
        try (var tuning = new ModelOverride(h)) {
            tuning.rifle.addProperty("supplyItem", "minecraft:iron_nugget");
            tuning.apply();
            f.actions.tick(49);
            h.assertTrue(f.item.chambered(f.stack) && f.stack.getTagElement(WeaponItem.STATE).getString("chamber_supply").equals("frostedheart:cartridge_762x54r")
                            && cartridge.isEmpty() && iron.getCount() == 2, "A data reload changed the identity of a committed round");
        }
        h.succeed();
    }

    private static ItemStack magazine(int count, String name) {
        var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(FHMain.MODID, "firearm_greybox_magazine"));
        ItemStack mag = new ItemStack(item);
        mag.setHoverName(net.minecraft.network.chat.Component.literal(name));
        ((MagazineItem) item).add(mag.getOrCreateTag(), Items.IRON_NUGGET, count);
        return mag;
    }

    private static Fixture magazineFixture(GameTestHelper h) {
        var seed = setup(h, 0);
        var gun = (WeaponItem) ForgeRegistries.ITEMS.getValue(new ResourceLocation(FHMain.MODID, "firearm_greybox_carbine"));
        ItemStack stack = new ItemStack(gun);
        gun.bindIdentity(stack);
        MagazineStore.install(stack, magazine(5, "A"));
        gun.closeAction(stack);
        seed.player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        seed.player.getInventory().setItem(4, magazine(12, "B"));
        return new Fixture(seed.player, gun, stack, seed.actions, seed.events, seed.eye);
    }

    /** A released burst may finish; an invalidated equipment lease cannot perform a scheduled use. */
    @GameTest(template = "phase0a_empty")
    public static void burstOwnershipAndClientSettingsIsolation(GameTestHelper h) {
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) { h.succeed(); return; }
        var f = magazineFixture(h);
        try (var tuning = new ModelOverride(h)) {
            tuning.edit("firearm_greybox_carbine").addProperty("sounds", "not_a_server_field");
            tuning.apply();
            var model = WeaponDefinitions.forItem(f.item);
            h.assertTrue(model.input().rule() == WeaponTrigger.BURST && f.item.capacity(f.stack, model) == 13,
                    "Unrelated client keys affected gameplay settings");
        }
        long lease = f.bind(0);
        f.act(WeaponInput.PRIMARY_DOWN, lease, 1, 1);
        f.act(WeaponInput.PRIMARY_UP, lease, 2, 3);
        f.actions.tick(3);
        f.actions.tick(5);
        f.actions.tick(5);
        h.assertTrue(f.actions.counts().shots() == 3 && f.item.units(f.stack) == 2, "Released batch did not settle exactly three uses");
        f.act(WeaponInput.PRIMARY_DOWN, lease, 3, 8);
        f.act(WeaponInput.CANCEL, lease, 4, 10);
        f.actions.tick(10);
        h.assertTrue(f.actions.counts().shots() == 4 && f.item.units(f.stack) == 1, "Expired lease consumed another unit");
        h.succeed();
    }

    /** Re-equipping must not strand a committed unit when the final pose was interrupted. */
    @GameTest(template = "phase0a_empty")
    public static void automaticReloadSurvivesCancel(GameTestHelper h) {
        try (var tuning = new ModelOverride(h)) {
            tuning.rifle.addProperty("cycle", "automatic");
            tuning.apply();
            for (int elapsed : new int[]{30, 31, 46}) {
                var f = setup(h, 0);
                var stock = new ItemStack(FHItems.CARTRIDGE_762X54R.get());
                f.player.getInventory().setItem(4, stock);
                long session = f.bind(0);
                f.act(WeaponInput.REPLENISH, session, 1, 0);
                f.actions.tick(elapsed);
                f.act(WeaponInput.CANCEL, session, 2, elapsed);
                f.bind(elapsed + 1);
                f.actions.tick(150);
                boolean committed = elapsed >= 31;
                h.assertTrue(f.item.units(f.stack) + stock.getCount() == 1 && stock.isEmpty() == committed,
                        "Interrupted transfer changed inventory at " + elapsed);
                h.assertTrue(f.item.chambered(f.stack) == committed && !f.item.needsCycle(f.stack),
                        "Automatic item stranded a committed unit after cancel at " + elapsed);
            }
        }
        h.succeed();
    }

    /** A contradictory built-in pair should keep the previous definition usable. */
    @GameTest(template = "phase0a_empty")
    public static void incompatibleReloadKeepsWorkingDefinition(GameTestHelper h) {
        try (var tuning = new ModelOverride(h)) {
            var gun = FHItems.BOLT_ACTION_RIFLE.get();
            var original = WeaponDefinitions.forItem(gun);
            tuning.rifle.addProperty("reload", "frostedheart:magazine_exchange");
            tuning.apply();
            h.assertTrue(WeaponDefinitions.forItem(gun) == original,
                    "An incompatible built-in reload replaced the previous working definition");
        }
        h.succeed();
    }

    /** A short input across a reload uses the rule that accepted the press, even after another reload. */
    @GameTest(template = "phase0a_empty")
    public static void hotReloadPreservesGestureOwner(GameTestHelper h) {
        var f = setup(h, 2);
        long lease = f.bind(0);
        try (var tuning = new ModelOverride(h)) {
            tuning.rifle.addProperty("trigger", "frostedheart:charged");
            tuning.apply();
            f.act(WeaponInput.PRIMARY_DOWN, lease, 1, 1);
            h.assertTrue(f.lastEvent().phase() == WeaponActions.Phase.CHARGING.ordinal(),
                    "Next gesture did not see the current rule");
        }
        f.act(WeaponInput.PRIMARY_UP, lease, 2, 2);
        h.assertTrue(f.lastEvent().phase() == WeaponActions.Phase.READY.ordinal() && f.item.units(f.stack) == 2,
                "A release must finish the original gesture without a late spend");
        f.act(WeaponInput.PRIMARY_DOWN, lease, 3, 3);
        f.act(WeaponInput.PRIMARY_UP, lease, 4, 4);
        h.assertTrue(f.actions.counts().shots() == 1 && f.item.units(f.stack) == 1,
                "Restored trigger did not own the next press");
        h.succeed();
    }

    /** Two registered items with the same interaction defaults cannot acknowledge each other's bind. */
    @GameTest(template = "phase0a_empty")
    public static void bindChecksActualItem(GameTestHelper h) {
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) { h.succeed(); return; }
        var f = setup(h, 0);
        var other = (WeaponItem) ForgeRegistries.ITEMS.getValue(
                new ResourceLocation(FHMain.MODID, "firearm_greybox_field_rifle"));
        var wrong = WeaponInput.bind(1, f.player.getInventory().selected, other);
        var bytes = new FriendlyByteBuf(Unpooled.buffer());
        try {
            wrong.encode(bytes);
            var decoded = new WeaponInput(bytes);
            h.assertTrue(wrong.equals(decoded) && !bytes.isReadable(), "Equipment bind codec lost the item ID");
            f.actions.accept(f.player, decoded, 0);
            h.assertTrue(f.events.isEmpty(), "Wrong item acknowledged a stale bind");
        } finally {
            bytes.release();
        }
        h.assertTrue(f.bind(1) > 0, "A fresh bind must still work");
        h.succeed();
    }

    /** A tap queued by a single-use rule must not become a held gesture while the action finishes. */
    @GameTest(template = "phase0a_empty")
    public static void queuedTapKeepsItsOriginalRule(GameTestHelper h) {
        try (var tuning = new ModelOverride(h)) {
            tuning.rifle.addProperty("interruption", "after_step");
            tuning.apply();
            var f = setup(h, 0);
            f.player.getInventory().setItem(4, new ItemStack(FHItems.CARTRIDGE_762X54R.get()));
            long lease = f.bind(0);
            f.act(WeaponInput.REPLENISH, lease, 1, 0);
            f.actions.tick(20);
            f.act(WeaponInput.PRIMARY_DOWN, lease, 2, 21);
            f.act(WeaponInput.PRIMARY_UP, lease, 3, 22);
            tuning.rifle.addProperty("trigger", "frostedheart:charged");
            tuning.apply();
            f.actions.tick(47);
            f.actions.tick(100);
            h.assertTrue(f.actions.counts().shots() == 1 && f.item.units(f.stack) == 0,
                    "Reload changed the rule for a queued tap");
        }
        h.succeed();
    }

    /** One press fires once. The automatic cycle selects the next stored item without another input. */
    @GameTest(template = "phase0a_empty")
    public static void semiAutomaticCanUseEitherStore(GameTestHelper h) {
        try (var tuning = new ModelOverride(h)) {
            tuning.rifle.addProperty("trigger", "frostedheart:semi");
            tuning.rifle.addProperty("cycle", "automatic");
            if (WeaponPrototypes.CHARGE_PROTOTYPE) tuning.edit("firearm_greybox_carbine").addProperty("trigger", "frostedheart:semi");
            tuning.apply();
            checkSemiAutomatic(h, setup(h, 2));
            if (WeaponPrototypes.CHARGE_PROTOTYPE) checkSemiAutomatic(h, magazineFixture(h));
        }
        h.succeed();
    }

    private static void checkSemiAutomatic(GameTestHelper h, Fixture f) {
        int start = f.item.units(f.stack);
        long lease = f.bind(0);
        f.act(WeaponInput.PRIMARY_DOWN, lease, 1, 1);
        h.assertTrue(f.item.chambered(f.stack) && !f.item.needsCycle(f.stack) && f.item.units(f.stack) == start - 1,
                "One press should leave the next unit chambered");
        f.actions.tick(100);
        h.assertTrue(f.actions.counts().shots() == 1 && f.actions.counts().timerVisits() == 0,
                "Semi-auto must not schedule a repeat or a manual cycle");
        f.act(WeaponInput.PRIMARY_UP, lease, 2, 101);
        f.act(WeaponInput.PRIMARY_DOWN, lease, 3, 102);
        h.assertTrue(f.actions.counts().shots() == 2 && f.item.units(f.stack) == start - 2, "Second press must fire immediately");
    }

    /** Switching only the cycle rule changes the behavior of the same registered magazine item. */
    @GameTest(template = "phase0a_empty")
    public static void detachableManualCycleUsesAuthoredContact(GameTestHelper h) {
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) { h.succeed(); return; }
        try (var tuning = new ModelOverride(h)) {
            var model = tuning.edit("firearm_greybox_carbine");
            model.addProperty("trigger", "frostedheart:semi");
            model.addProperty("cycle", "manual");
            model.add("cycleTiming", JsonParser.parseString("""
                    {"feed":{"ticks":12,"chambered":7},"empty":{"ticks":5}}"""));
            tuning.apply();
            var f = magazineFixture(h);
            long lease = f.bind(0);
            f.act(WeaponInput.PRIMARY_DOWN, lease, 1, 1);
            h.assertTrue(!f.item.chambered(f.stack) && f.item.needsCycle(f.stack) && f.item.units(f.stack) == 4,
                    "Manual cycle must leave the feed source untouched after a shot");
            f.act(WeaponInput.PRIMARY_DOWN, lease, 2, 2);
            expectReloadStep(h, f, "cycle.feed", 12, List.of(7));
            f.actions.tick(8);
            h.assertTrue(!f.item.chambered(f.stack), "Chambering occurred before the marker");
            f.actions.tick(9);
            h.assertTrue(f.item.chambered(f.stack) && f.item.units(f.stack) == 4 && f.lastEvent().reload().markers() == 1,
                    "The authored marker must chamber exactly one round without changing total supply");
            f.act(WeaponInput.PRIMARY_DOWN, lease, 3, 10);
            h.assertTrue(f.actions.counts().shots() == 1, "Cycle tail still owns the hands");
            f.actions.tick(14);
            f.act(WeaponInput.PRIMARY_DOWN, lease, 4, 15);
            h.assertTrue(f.actions.counts().shots() == 2 && !f.item.chambered(f.stack), "Second shot must require another cycle");
        }
        h.succeed();
    }

    /** A destination occupied mid-gesture selects a new action before changing the installed magazine. */
    @GameTest(template = "phase0a_empty")
    public static void stowFailureStartsSwapAtItsOwnMarker(GameTestHelper h) {
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) { h.succeed(); return; }
        var f = magazineFixture(h);
        long lease = f.bind(0);
        f.act(WeaponInput.REPLENISH, lease, 1, 1);
        expectReloadStep(h, f, "reload.magazine.stow", 10, List.of(8));
        var inventory = f.player.getInventory();
        for (int i = 0; i < inventory.items.size(); ++i) {
            if (inventory.items.get(i).isEmpty()) inventory.setItem(i, new ItemStack(Items.STONE));
        }
        f.actions.tick(9);
        expectReloadStep(h, f, "reload.magazine.swap", 16, List.of(12));
        h.assertTrue(MagazineStore.magazineCopy(f.stack).getHoverName().getString().equals("A"), "Stow mislabeled a paired swap");
        f.actions.tick(20);
        h.assertTrue(inventory.items.get(4).getHoverName().getString().equals("B"), "Swap committed early");
        f.actions.tick(21);
        h.assertTrue(MagazineStore.magazineCopy(f.stack).getHoverName().getString().equals("B")
                && inventory.items.get(4).getHoverName().getString().equals("A"), "Paired ownership was not preserved");
        h.succeed();
    }

    /** Whole-clip tactical and empty variants keep each transfer independently observable. */
    @GameTest(template = "phase0a_empty")
    public static void magazineVariantsKeepChamberAndOwnershipIndependent(GameTestHelper h) {
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) { h.succeed(); return; }
        try (var tuning = new ModelOverride(h)) {
            var model = tuning.edit("firearm_greybox_carbine");
            model.addProperty("trigger", "frostedheart:semi");
            model.addProperty("cycle", "manual");
            model.add("magazineTiming", JsonParser.parseString("""
                    {"retain.loaded":{"ticks":12,"magazineRemoved":3,"magazineInserted":8},
                     "retain.empty":{"ticks":16,"magazineRemoved":4,"magazineInserted":9,"chambered":12},
                     "insert.loaded":{"ticks":9,"magazineInserted":5}}"""));
            tuning.apply();
            var f = magazineFixture(h);
            long lease = f.bind(0);
            f.act(WeaponInput.REPLENISH, lease, 1, 1);
            expectReloadStep(h, f, "reload.magazine.retain.loaded", 12, List.of(3, 8));
            f.actions.tick(4);
            f.act(WeaponInput.CANCEL, lease, 2, 5);
            h.assertTrue(f.item.chambered(f.stack) && !MagazineStore.hasMagazine(f.stack), "Cancel lost the independent chamber");
            lease = f.bind(6);
            f.act(WeaponInput.REPLENISH, lease, 1, 7);
            expectReloadStep(h, f, "reload.magazine.insert.loaded", 9, List.of(5));
            f.actions.tick(16);
            f.act(WeaponInput.PRIMARY_DOWN, lease, 2, 17);
            f.player.getInventory().setItem(4, magazine(6, "C"));
            f.act(WeaponInput.REPLENISH, lease, 3, 18);
            expectReloadStep(h, f, "reload.magazine.retain.empty", 16, List.of(4, 9, 12));
            f.actions.tick(27);
            h.assertTrue(MagazineStore.hasMagazine(f.stack) && !f.item.chambered(f.stack), "Insertion also chambered a round");
            f.actions.tick(30);
            h.assertTrue(f.item.chambered(f.stack) && f.item.units(f.stack) == 6, "Chamber marker failed after insertion");
        }
        h.succeed();
    }

    /** A rejected world entity must leave its source magazine attached with its original contents. */
    @GameTest(template = "phase0a_empty")
    public static void rejectedWorldTransferKeepsSource(GameTestHelper h) {
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) { h.succeed(); return; }
        var f = magazineFixture(h);
        var listener = new Object() {
            @SubscribeEvent public void cancel(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
                if (event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity entity
                        && entity.position().distanceToSqr(f.player.position()) < .01
                        && entity.getItem().getHoverName().getString().equals("A")) event.setCanceled(true);
            }
        };
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(listener);
        try {
            long lease = f.bind(0);
            f.player.setShiftKeyDown(true);
            f.act(WeaponInput.REPLENISH, lease, 1, 10);
            f.actions.tick(14);
            h.assertTrue(MagazineStore.hasMagazine(f.stack) && f.item.units(f.stack) == 5
                    && f.lastEvent().kind() == WeaponSnapshot.REFUSED, "Rejected world transfer changed ownership");
        } finally { net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(listener); }
        h.succeed();
    }

    /** Named partial magazines retain their identity and contents across stow, cancellation and paired swaps. */
    @GameTest(template = "phase0a_empty")
    public static void magazineOwnershipAndFullInventory(GameTestHelper h) {
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) { h.succeed(); return; }
        var f = magazineFixture(h);
        long id = f.bind(0);
        f.act(WeaponInput.REPLENISH, id, 1, 1);
        h.assertTrue(f.lastEvent().reload().slot().equals("reload.magazine.stow"), "Expected separate stow");
        f.actions.tick(9);
        f.act(WeaponInput.CANCEL, id, 2, 10);
        h.assertTrue(!MagazineStore.hasMagazine(f.stack) && f.item.chambered(f.stack) && f.item.units(f.stack) == 1,
                "Cancel after stow lost chamber or reinserted old magazine");
        var old = f.player.getInventory().items.stream().filter(x -> x.hasCustomHoverName() && x.getHoverName().getString().equals("A")).findFirst().orElseThrow();
        h.assertTrue(MagazineItem.rounds(old.getTag()) == 4 && f.player.getInventory().getItem(4).getHoverName().getString().equals("B"), "Stow duplicated or discarded a magazine");
        f = magazineFixture(h);
        for (int i = 0; i < f.player.getInventory().items.size(); i++) {
            if (f.player.getInventory().getItem(i).isEmpty()) f.player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        }
        id = f.bind(0);
        f.act(WeaponInput.REPLENISH, id, 1, 10);
        h.assertTrue(f.lastEvent().reload().slot().equals("reload.magazine.swap"), "Full inventory chose a split exchange");
        f.actions.tick(21);
        h.assertTrue(f.item.units(f.stack) == 5, "Early transfer");
        f.actions.tick(22);
        f.act(WeaponInput.CANCEL, id, 2, 23);
        ItemStack restored = ItemStack.of(f.stack.save(new net.minecraft.nbt.CompoundTag()));
        h.assertTrue(f.item.units(restored) == 13 && MagazineStore.magazineCopy(restored).getHoverName().getString().equals("B")
                && MagazineItem.rounds(f.player.getInventory().getItem(4).getTag()) == 4, "Paired exchange changed contents or the chamber");
        h.succeed();
    }

    /** An external inventory move before commit must retain the old magazine. */
    @GameTest(template = "phase0a_empty")
    public static void magazineSourceMoved(GameTestHelper h) {
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) { h.succeed(); return; }
        var f = magazineFixture(h);
        long id = f.bind(0);
        f.act(WeaponInput.REPLENISH, id, 1, 0);
        var source = f.player.getInventory().removeItemNoUpdate(4);
        f.player.getInventory().setItem(5, source);
        f.actions.tick(8);
        h.assertTrue(f.lastEvent().kind() == WeaponSnapshot.REFUSED && f.item.units(f.stack) == 5
                && f.player.getInventory().getItem(5) == source, "Source move caused a partial transfer");
        h.succeed();
    }

    /** Both markers share one clip. A late observer sees the authoritative cursor rather than replaying the drop. */
    @GameTest(template = "phase0a_empty")
    public static void droppedMagazineAndLateObserver(GameTestHelper h) {
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) { h.succeed(); return; }
        var f = magazineFixture(h);
        long session = f.bind(0);
        f.player.setShiftKeyDown(true);
        f.act(WeaponInput.REPLENISH, session, 1, 10);
        h.assertTrue(f.lastEvent().reload().slot().equals("reload.magazine.drop"), "Wrong disposition");
        f.actions.tick(14);
        f.actions.tick(14);
        f.actions.track(f.player, f.player, 15);
        var snapshot = f.lastEvent();
        h.assertTrue(snapshot.reload().markers() == 1 && snapshot.reload().step() == 1 && snapshot.reload().action() == 1
                && f.item.units(f.stack) == 1 && !MagazineStore.hasMagazine(f.stack), "First marker lost its ownership or cursor");
        var dropped = h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                f.player.getBoundingBox().inflate(2), e -> e.getItem().hasCustomHoverName() && e.getItem().getHoverName().getString().equals("A"));
        h.assertTrue(dropped.size() == 1 && MagazineItem.rounds(dropped.get(0).getItem().getTag()) == 4, "World magazine count differs");
        dropped.get(0).discard();
        f.actions.tick(24);
        h.assertTrue(f.item.units(f.stack) == 13 && f.player.getInventory().getItem(4).isEmpty()
                && f.lastEvent().reload().markers() == 2, "Second marker did not install the selected magazine");
        f.actions.tick(28);
        h.assertTrue(f.lastEvent().reload().action() == 0, "Completed action still owns a slot");
        h.succeed();
    }

    /** New inventory cannot enlarge an accepted request; an interrupted empty opening requires an internal cycle. */
    @GameTest(template = "phase0a_empty")
    public static void feedBudgetAndEmptyInterruption(GameTestHelper h) {
        try (var tuning = new ModelOverride(h)) {
            tuning.rifle.addProperty("roundsPerStep", 1);
            tuning.rifle.addProperty("feedTicks", 4);
            tuning.apply();
            var f = setup(h, 0);
            var stock = new ItemStack(FHItems.CARTRIDGE_762X54R.get(), 1);
            f.player.getInventory().setItem(4, stock);
            long session = f.bind(0);
            f.act(WeaponInput.REPLENISH, session, 1, 0);
            stock.grow(2);
            int prepare = f.lastEvent().duration();
            f.actions.tick(prepare);
            int feed = prepare + f.lastEvent().reload().markerTicks().get(0);
            f.actions.tick(feed);
            f.act(WeaponInput.CANCEL, session, 2, feed + 1);
            h.assertTrue(stock.getCount() == 2 && f.item.units(f.stack) == 1 && !f.item.chambered(f.stack)
                    && f.item.needsCycle(f.stack), "Interruption failed to preserve separate store and chamber");
            session = f.bind(feed + 2);
            int cycleStart = feed + 3;
            f.act(WeaponInput.PRIMARY_DOWN, session, 1, cycleStart);
            f.actions.tick(cycleStart + 32);
            h.assertTrue(f.item.chambered(f.stack) && f.actions.counts().shots() == 0, "First press failed to recover the chamber");
            int begin = cycleStart + 3 + 32;
            stock.setCount(1);
            f.act(WeaponInput.REPLENISH, session, 2, begin);
            stock.grow(1);
            f.actions.tick(begin + 36 * 3L);
            h.assertTrue(f.item.units(f.stack) == 2 && stock.getCount() == 1, "A new round enlarged an in-flight budget");
        }
        h.succeed();
    }

    /** A saved round can live in either position. Inspecting both cases reads only existing item state. */
    @GameTest(template = "phase0a_empty")
    public static void inspectionDistinguishesEqualTotals(GameTestHelper h) {
        var f = setup(h, 1);
        var ready = f.item.inspection(f.stack);
        var state = f.stack.getTag().copy();
        h.assertTrue(ready.slot.equals("inspect.loaded") && ready.stored(f.item.units(f.stack)) == 0 && state.equals(f.stack.getTag()), "Loaded reading changed ownership");
        state.getCompound(WeaponItem.STATE).putBoolean(WeaponItem.CHAMBERED, false);
        var other = f.stack.copy();
        other.setTag(state.copy());
        var empty = f.item.inspection(other);
        h.assertTrue(empty.slot.equals("inspect.empty") && empty.stored(f.item.units(other)) == 1 && state.equals(other.getTag()), "Stored round counted in the chamber");
        if (WeaponPrototypes.CHARGE_PROTOTYPE) {
            var carbine = magazineFixture(h);
            MagazineStore.install(carbine.stack, ItemStack.EMPTY);
            var noMag = carbine.item.inspection(carbine.stack);
            h.assertTrue(noMag == WeaponItem.Inspection.NO_MAG_LOADED && noMag.stored(carbine.item.units(carbine.stack)) == 0,
                    "A removed magazine took the chambered round");
        }
        h.succeed();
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
        var cartridge = FHItems.CARTRIDGE_762X54R.get();
        var cartridgeId = new ResourceLocation(FHMain.MODID, "cartridge_762x54r");
        h.assertTrue(ForgeRegistries.ITEMS.getValue(cartridgeId) == cartridge, "Public cartridge registry ID");
        h.assertTrue(tools.getDisplayItems().stream().anyMatch(stack -> stack.is(cartridge)), "Missing cartridge in FH Tools");
        h.assertTrue(new ItemStack(cartridge).getMaxStackSize() == 64, "Cartridges stack to 64");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void blockedMissDuplicateAndCycle(GameTestHelper h) {
        Fixture f = setup(h, 3);
        h.setBlock(new BlockPos(5, 3, 3), Blocks.STONE);
        var behind = target(h, 7);
        float hp = behind.getHealth();
        long id = f.bind(10);
        f.act(WeaponInput.PRIMARY_DOWN, id, 1, 11);
        f.expect(h, WeaponHit.Outcome.BLOCKED);
        f.act(WeaponInput.PRIMARY_DOWN, id, 1, 11);
        h.assertTrue(behind.getHealth() == hp && f.item.units(f.stack) == 2 && f.actions.counts().shots() == 1,
                "Solid block protects the target; duplicate never spends");
        f.act(WeaponInput.PRIMARY_DOWN, id, 2, 12);
        f.act(WeaponInput.PRIMARY_DOWN, id, 3, 13);
        WeaponSnapshot started = f.lastEvent();
        f.actions.tick(12 + WeaponActions.CYCLE_TICKS);
        WeaponSnapshot finished = f.lastEvent();
        h.assertTrue(!f.item.needsCycle(f.stack) && f.actions.counts().shots() == 1, "Cycle completion does not replay");
        var phases = WeaponActions.Phase.values();
        h.assertTrue(WeaponMotion.completedCycle(phases[started.phase()], phases[finished.phase()], finished.kind())
                        && !WeaponMotion.completedCycle(phases[finished.phase()], phases[finished.phase()], finished.kind())
                        && !WeaponMotion.completedCycle(phases[started.phase()], WeaponActions.Phase.UNBOUND, finished.kind())
                        && !WeaponMotion.completedCycle(phases[started.phase()], phases[finished.phase()], WeaponSnapshot.REFUSED),
                "One confirmed cycle triggers the owner-only cue; a duplicate, invalidation or refusal cannot");
        f.player.setXRot(-90); // Sky in this template's loaded column; no neighboring fixture on the ray.
        f.act(WeaponInput.PRIMARY_DOWN, id, 4, 22);
        f.expect(h, WeaponHit.Outcome.MISS);
        h.assertTrue(f.item.units(f.stack) == 1 && f.actions.counts().shots() == 2, "Miss is still one accepted debit");
        h.succeed();
    }

    /** Use the vanilla server interaction path with a rifle equipped. */
    @GameTest(template = "phase0a_empty")
    public static void equippedRifleCanUseDoorAndChest(GameTestHelper h) {
        Fixture f = setup(h, 3);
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
        Fixture f = setup(h, 2);
        long session = f.bind(10);
        var wall = f.eye.east();
        h.getLevel().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        f.act(WeaponInput.PRIMARY_DOWN, session, 1, 11);
        h.assertTrue(f.lastEvent().kind() == WeaponSnapshot.REFUSED && f.item.units(f.stack) == 2
                && !f.item.needsCycle(f.stack), "A close wall must reject before payment or cycling");
        h.getLevel().setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
        f.player.setSprinting(true);
        f.act(WeaponInput.PRIMARY_DOWN, session, 2, 12);
        f.player.setSprinting(false);
        f.actions.tick(20);
        h.assertTrue(f.actions.counts().shots() == 0 && f.item.units(f.stack) == 2, "Leaving sprint cannot replay a click");
        f.act(WeaponInput.PRIMARY_DOWN, session, 3, 21);
        h.assertTrue(f.actions.counts().shots() == 1 && f.item.units(f.stack) == 1, "A fresh clear click commits once");
        h.succeed();
    }

    /** Low ready belongs to the held session and preserves the pending manual cycle across posture changes. */
    @GameTest(template = "phase0a_empty")
    public static void manualLowReadyPreservesCycle(GameTestHelper h) {
        Fixture f = setup(h, 2);
        long id = f.bind(0);
        f.act(WeaponInput.TOGGLE_LOW_READY, id, 1, 1);
        f.act(WeaponInput.PRIMARY_DOWN, id, 2, 2);
        f.act(WeaponInput.REPLENISH, id, 3, 3);
        h.assertTrue(f.lastEvent().phase() == WeaponActions.Phase.LOW_READY.ordinal()
                && f.item.units(f.stack) == 2 && f.actions.counts().shots() == 0, "Lowered input must preserve supply");
        f.act(WeaponInput.TOGGLE_LOW_READY, id, 4, 4);
        f.act(WeaponInput.PRIMARY_DOWN, id, 5, 5);
        f.act(WeaponInput.TOGGLE_LOW_READY, id, 6, 6);
        f.act(WeaponInput.PRIMARY_DOWN, id, 7, 7);
        f.actions.tick(30);
        f.act(WeaponInput.TOGGLE_LOW_READY, id, 8, 31);
        h.assertTrue(f.lastEvent().phase() == WeaponActions.Phase.NEEDS_CYCLE.ordinal()
                && f.item.units(f.stack) == 1 && f.actions.counts().shots() == 1, "Raising must restore the pending cycle");
        f.act(WeaponInput.PRIMARY_DOWN, id, 9, 32);
        f.act(WeaponInput.TOGGLE_LOW_READY, id, 10, 33);
        h.assertTrue(f.lastEvent().phase() == WeaponActions.Phase.CYCLING.ordinal(), "Busy cycle owns its transition");
        f.actions.tick(32 + WeaponActions.CYCLE_TICKS);
        h.assertTrue(!f.item.needsCycle(f.stack) && f.actions.counts().shots() == 1, "Cycle completes once");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void nearestEntityBehindOpenHalfSlab(GameTestHelper h) {
        Fixture f = setup(h, 2);
        h.setBlock(new BlockPos(4, 3, 3), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        f.player.setPos(f.player.getX(), f.player.getY() - 0.22, f.player.getZ());
        LivingEntity first = target(h, 6), second = target(h, 8);
        float a = first.getHealth(), b = second.getHealth();
        f.act(WeaponInput.PRIMARY_DOWN, f.bind(10), 1, 10);
        f.expect(h, WeaponHit.Outcome.ENTITY);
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
        Fixture f = setup(h, 1);
        LivingEntity front = target(h, 5), behind = target(h, 8);
        float a = front.getHealth(), b = behind.getHealth();
        Refusal listener = new Refusal(front);
        MinecraftForge.EVENT_BUS.register(listener);
        try {
            f.act(WeaponInput.PRIMARY_DOWN, f.bind(10), 1, 10);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(listener);
        }
        f.expect(h, WeaponHit.Outcome.PROTECTED);
        h.assertTrue(listener.count == 1 && front.getHealth() == a && behind.getHealth() == b && f.item.units(f.stack) == 0,
                "Forge refusal stops the query after the first target and does not refund");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void configuredRefillCommitsOnceBeforeRecovery(GameTestHelper h) {
        try (var tuning = new ModelOverride(h)) {
            tuning.rifle.addProperty("roundsPerStep", 0);
            tuning.rifle.addProperty("reloadTicks", 44);
            tuning.rifle.addProperty("feedTicks", 12);
            tuning.rifle.addProperty("capacity", 5);
            tuning.rifle.addProperty("supplyItem", "frostedheart:cartridge_762x54r");
            tuning.apply();
            Fixture f = setup(h, 0);
            ItemStack cartridges = new ItemStack(FHItems.CARTRIDGE_762X54R.get(), 7);
            ItemStack iron = new ItemStack(Items.IRON_NUGGET, 3);
            f.player.getInventory().setItem(4, cartridges);
            f.player.getInventory().setItem(5, iron);
            long token = f.bind(100);
            f.act(WeaponInput.REPLENISH, token, 1, 100);
            expectReloadStep(h, f, "reload.empty.start", 18, List.of());

            tuning.rifle.addProperty("reloadTicks", 30);
            tuning.rifle.addProperty("feedTicks", 30);
            tuning.rifle.addProperty("supplyItem", "minecraft:iron_nugget");
            tuning.apply();
            f.actions.tick(129);
            expectReloadStep(h, f, "reload.empty.insert", 12, List.of(12));
            h.assertTrue(f.lastEvent().ticks() == 1, "A late tick broadcasts elapsed insert time");
            h.assertTrue(f.item.units(f.stack) == 0 && cartridges.getCount() == 7, "Stock is untouched before the captured feed tick");
            f.actions.tick(130);
            h.assertTrue(f.item.units(f.stack) == 5 && cartridges.getCount() == 2 && iron.getCount() == 3,
                    "Feed applies the chosen item and respects the configured capacity");
            var afterFeed = f.actions.counts();
            f.actions.tick(131);
            f.act(WeaponInput.PRIMARY_DOWN, token, 2, 131);
            h.assertTrue(f.actions.counts().shots() == 0 && f.actions.counts().reloadSlots() == afterFeed.reloadSlots(),
                    "Recovery stays locked and does not scan inventory again");
            f.actions.track(f.player, f.player, 133);
            WeaponSnapshot snapshot = f.lastEvent();
            var playback = new WeaponMotion.Playback();
            playback.update(snapshot.session(), WeaponActions.Phase.REPLENISHING, snapshot.ticks(), snapshot.duration(), 50);
            h.assertTrue(snapshot.duration() == 16 && snapshot.ticks() == 13 && playback.elapsedTicks(50, 0) == 3,
                    "A late viewer sees the captured clock");
            f.actions.tick(145);
            h.assertTrue(f.lastEvent() == snapshot, "Total time retains the original deadline after a tuning change");
            f.actions.tick(146);
            h.assertTrue(f.lastEvent().phase() == WeaponActions.Phase.READY.ordinal() && f.lastEvent().duration() == 0
                    && f.item.units(f.stack) == 5, "Finishing recovery releases the tool without a second transfer");

            f.stack.getOrCreateTagElement("frostedheart:firearm_greybox").putInt("units", 0);
            cartridges.setCount(0);
            tuning.rifle.addProperty("reloadTicks", 9);
            tuning.rifle.addProperty("feedTicks", 0);
            tuning.apply();
            f.act(WeaponInput.REPLENISH, token, 3, 150);
            f.actions.tick(180);
            h.assertTrue(iron.getCount() == 3 && f.item.units(f.stack) == 0, "The default insert has not committed early");
            f.actions.tick(181);
            f.actions.tick(197);
            h.assertTrue(iron.isEmpty() && f.item.units(f.stack) == 3 && f.lastEvent().duration() == 0,
                    "The new action uses the authored default cadence");
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void configuredRangeDamageAndCycle(GameTestHelper h) {
        try (var tuning = new ModelOverride(h)) {
            tuning.rifle.addProperty("range", 2);
            tuning.rifle.addProperty("damage", 4.0);
            tuning.rifle.addProperty("cycleTicks", 7);
            tuning.apply();
            Fixture f = setup(h, 2);
            LivingEntity target = target(h, 6);
            float health = target.getHealth();
            long token = f.bind(100);
            f.act(WeaponInput.PRIMARY_DOWN, token, 1, 100);
            f.expect(h, WeaponHit.Outcome.MISS);
            h.assertTrue(target.getHealth() == health, "Short configured range cannot reach the target");
            f.act(WeaponInput.PRIMARY_DOWN, token, 2, 101);
            h.assertTrue(f.lastEvent().ticks() == 7 && f.lastEvent().duration() == 7, "Cycle edge uses its configured duration");
            f.actions.tick(107);
            h.assertTrue(f.item.needsCycle(f.stack), "Cycle remains pending before tick seven");
            f.actions.tick(108);
            tuning.rifle.addProperty("range", 9);
            tuning.apply();
            f.act(WeaponInput.PRIMARY_DOWN, token, 3, 109);
            f.expect(h, WeaponHit.Outcome.ENTITY);
            h.assertTrue(target.getHealth() == health - 4, "A reachable target receives the configured damage");
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void observedSwitchConservationAndStaleSession(GameTestHelper h) {
        Fixture f = setup(h, 0);
        ItemStack stock = new ItemStack(FHItems.CARTRIDGE_762X54R.get(), 2);
        f.player.getInventory().setItem(4, stock);
        long a = f.bind(10);
        f.act(WeaponInput.REPLENISH, a, 1, 10);
        f.player.getInventory().selected = 1;
        f.actions.observeHand(f.player);
        f.player.getInventory().selected = 0;
        f.actions.observeHand(f.player);
        f.actions.tick(20);
        h.assertTrue(stock.getCount() == 2 && f.item.units(f.stack) == 0, "Observed A-B-A does not settle a canceled refill");
        long b = f.bind(21);
        h.assertTrue(a != b, "Instance ID and current held session are distinct");
        var beforeLateIntent = f.actions.counts();
        f.act(WeaponInput.REPLENISH, a, 999, 21);
        f.actions.tick(31);
        h.assertTrue(f.actions.counts().reloadSlots() == beforeLateIntent.reloadSlots(), "Late intent scans no inventory");
        f.act(WeaponInput.REPLENISH, b, 1, 32);
        f.act(WeaponInput.REPLENISH, b, 1, 32);
        f.actions.tick(32 + 2 * WeaponActions.REPLENISH_TICKS);
        f.player.getInventory().selected = 1;
        f.actions.observeHand(f.player);
        ItemStack restored = ItemStack.of(f.stack.save(new CompoundTag()));
        h.assertTrue(stock.isEmpty() && f.item.units(restored) == 2
                && WeaponItem.identity(f.stack).equals(WeaponItem.identity(restored)),
                "Exactly the available stock commits once; later switch and NBT round-trip preserve it");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void chargeReleaseDeadlineAndExhaustion(GameTestHelper h) {
        var id = new ResourceLocation(FHMain.MODID, "firearm_greybox_charge");
        if (!WeaponPrototypes.CHARGE_PROTOTYPE) {
            h.assertTrue(!ForgeRegistries.ITEMS.containsKey(id), "Experimental charge item should require opt-in");
            h.succeed();
            return;
        }
        Fixture f = setup(h, (WeaponItem) ForgeRegistries.ITEMS.getValue(
                new ResourceLocation(FHMain.MODID, "firearm_greybox_charge")), 2);
        long a = f.bind(100);
        f.act(WeaponInput.PRIMARY_DOWN, a, 1, 101);
        f.act(WeaponInput.PRIMARY_UP, a, 2, 108);
        h.assertTrue(f.item.units(f.stack) == 2 && f.actions.counts().shots() == 0, "Early release costs nothing");
        f.act(WeaponInput.PRIMARY_DOWN, a, 3, 120);
        f.act(WeaponInput.CANCEL, a, 4, 121);
        f.act(WeaponInput.PRIMARY_UP, a, 5, 140);
        h.assertTrue(f.item.units(f.stack) == 2 && f.actions.counts().shots() == 0, "Canceled attempt never resolves late");
        long b = f.bind(150);
        f.act(WeaponInput.PRIMARY_DOWN, b, 1, 151);
        f.actions.tick(159);
        h.assertTrue(f.actions.counts().shots() == 0, "No automatic action at charge deadline");
        f.act(WeaponInput.PRIMARY_UP, b, 2, 159);
        f.act(WeaponInput.PRIMARY_UP, b, 2, 159);
        f.act(WeaponInput.PRIMARY_DOWN, b, 3, 170);
        f.act(WeaponInput.PRIMARY_UP, b, 4, 180);
        h.assertTrue(f.item.units(f.stack) == 0 && f.actions.counts().shots() == 1 && f.actions.counts().reloadSlots() == 0,
                "One on-time release pays once; exhaustion does not trace or scan");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void chunkBoundaryNeverTickets(GameTestHelper h) {
        Fixture f = setup(h, 1);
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
        var hit = WeaponHit.resolve(f.player, start, start.add(4, 0, 0));
        h.assertTrue(hit.outcome() == WeaponHit.Outcome.UNLOADED && Math.abs(hit.end().x - (edge + 1) * 16) < 1e-5
                        && cache.hasChunk(edge + 1, z) == hadHolder && cache.getChunkNow(edge + 1, z) == null,
                "Exact unloaded edge; neither a new ticket nor a chunk");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void dryFeedbackDoesNotTrace(GameTestHelper h) {
        Fixture f = setup(h, 0);
        long id = f.bind(0);
        f.act(WeaponInput.PRIMARY_DOWN, id, 1, 1);
        f.act(WeaponInput.PRIMARY_DOWN, id, 1, 1);
        long feedback = f.events.stream().filter(e -> e.kind() == WeaponSnapshot.REFUSED).count();
        h.assertTrue(feedback == 1 && f.actions.counts().shots() == 0 && f.item.units(f.stack) == 0,
                "One visual-only refused edge and no accepted use or geometry");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void idleAndSnapshotAccounting(GameTestHelper h) {
        Fixture f = setup(h, 0);
        FakePlayer viewer = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "GreyboxObserver"));
        long a = f.bind(0);
        var empty = f.actions.counts();
        for (int t = 1; t <= 100; t++) f.actions.tick(t);
        h.assertTrue(f.actions.counts().equals(empty), "100 idle action ticks: no queries, inventory walks, timers or events");
        f.player.getInventory().setItem(4, new ItemStack(FHItems.CARTRIDGE_762X54R.get()));
        f.actions.track(f.player, viewer, 100);
        h.assertTrue(f.actions.counts().snapshots() == 1 && f.lastEvent().phase() == WeaponActions.Phase.READY.ordinal(),
                "A new observer gets one idle baseline");
        f.act(WeaponInput.REPLENISH, a, 1, 100);
        f.actions.track(f.player, viewer, 101);
        WeaponSnapshot snapshot = f.lastEvent();
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            snapshot.encode(buf);
            int bytes = buf.readableBytes();
            h.assertTrue(snapshot.equals(new WeaponSnapshot(buf)) && bytes <= 64 && snapshot.reload().slot().equals("reload.empty.start") && WeaponItem.identity(f.stack).equals(snapshot.stackId()) && !buf.isReadable()
                    && snapshot.ticks() == 17 && f.actions.counts().snapshots() == 2,
                    "One bounded phase snapshot with the authored action time remaining");
            buf.clear();
            WeaponInput intent = WeaponInput.action(WeaponInput.PRIMARY_DOWN, a, 2);
            intent.encode(buf);
            h.assertTrue(intent.equals(new WeaponInput(buf)) && !buf.isReadable(), "Intent codec round-trips");
        } finally {
            buf.release();
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void nativeSelectHandlerAbortsWithinOneTick(GameTestHelper h) {
        Fixture f = setup(h, 0);
        f.player.getInventory().setItem(4, new ItemStack(FHItems.CARTRIDGE_762X54R.get(), 2));
        ServerGamePacketListenerImpl fakeSender = f.player.connection;
        ServerGamePacketListenerImpl vanilla = new ServerGamePacketListenerImpl(h.getLevel().getServer(),
                new Connection(PacketFlow.SERVERBOUND), f.player);
        // Keep publication on Forge's no-op fake sender, but exercise the mixed-in real handler.
        f.player.connection = fakeSender;
        WeaponServer.receive(f.player, WeaponInput.bind(1, 0, f.item));
        long a = WeaponServer.heldSessionId(f.player);
        try {
            h.assertTrue(a != 0, "Session is bound in the runtime used by actual packet hooks");
            WeaponServer.receive(f.player, WeaponInput.action(WeaponInput.REPLENISH, a, 1));
            vanilla.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(1));
            vanilla.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(0));
            h.assertTrue(WeaponServer.heldSessionId(f.player) == 0 && f.player.getInventory().selected == 0
                            && f.item.units(f.stack) == 0 && f.player.getInventory().getItem(4).getCount() == 2,
                    "Real selected-slot handler sees the middle slot even when final slot is unchanged");
        } finally {
            WeaponServer.receive(f.player, WeaponInput.action(WeaponInput.CANCEL, a, 2));
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void visibleCueRecipeSeparatesStatesAndAfterCancel(GameTestHelper h) {
        var playback = new WeaponMotion.Playback();
        playback.update(1, WeaponActions.Phase.READY, 0, 0, 0);
        h.assertTrue(playback.indicatorLight(0, 0, true) == WeaponMotion.Light.READY
                && playback.indicatorLight(0, 0, false) == WeaponMotion.Light.EMPTY, "Indicator follows supply");
        playback.update(1, WeaponActions.Phase.CYCLING, 8, 8, 0);
        h.assertTrue(playback.indicatorLight(4, 0, true) == WeaponMotion.Light.AMBER, "Cycle indicator");
        playback.update(1, WeaponActions.Phase.CHARGING, 8, 8, 0);
        h.assertTrue(playback.indicatorLight(4, 0, true) == WeaponMotion.Light.TEAL
                && playback.indicatorLight(8, 0, true) == WeaponMotion.Light.LIT, "Charge indicator at both ends");
        playback.update(1, WeaponActions.Phase.REPLENISHING, 8, 8, 0);
        h.assertTrue(playback.indicatorLight(4, 0, true) == WeaponMotion.Light.VIOLET, "Reload indicator");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void viewmodelRetractsAgainstBlockShapes(GameTestHelper h) {
        Fixture f = setup(h, 2);
        f.player.setYRot(0);
        f.player.setXRot(0);
        // Position the eyes just above block center and face +Z, half a block from its north face.
        BlockPos eye = f.eye;
        f.player.setPos(eye.getX() + .5, eye.getY() + .70 - f.player.getEyeHeight(), eye.getZ() + .5);
        var level = h.getLevel();
        level.setBlockAndUpdate(eye.south(), Blocks.STONE.defaultBlockState());
        float wall = WeaponMotion.WallProbe.DEFAULT.weight(f.player, level);
        h.assertTrue(wall > .80F && wall < .83F, "Expected graduated response half a block from wall: " + wall);
        h.assertTrue(new WeaponMotion.WallProbe(.45, .1).weight(f.player, level) == 0
                        && WeaponMotion.WallProbe.DEFAULT.weight(f.player, level) == wall,
                "A short visual probe changed the shared gameplay probe");
        level.setBlockAndUpdate(eye.south(), Blocks.SMOOTH_STONE_SLAB.defaultBlockState());
        h.assertTrue(WeaponMotion.WallProbe.DEFAULT.weight(f.player, level) == 0, "Clear space above a bottom slab should leave sight free");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void inspectionGestureTapHoldAndInvalidation(GameTestHelper h) {
        var gesture = new WeaponMotion.InspectionGesture();
        int threshold = WeaponMotion.InspectionGesture.HOLD_MILLIS;
        h.assertTrue(!gesture.release(10), "A release without an eligible press is inert");
        gesture.press(10);
        h.assertTrue(!gesture.isInspecting(10 + threshold - 1) && gesture.release(10 + threshold - 1)
                        && !gesture.release(10 + threshold - 1),
                "A tap is decided only on the first short release");
        gesture.press(20);
        gesture.press(20 + threshold - 1);
        h.assertTrue(gesture.isInspecting(20 + threshold) && gesture.poseWeight(20 + threshold + 50) > 0
                        && !gesture.canRead(20 + threshold + WeaponMotion.InspectionGesture.TURN_MILLIS - 1)
                        && gesture.canRead(20 + threshold + WeaponMotion.InspectionGesture.TURN_MILLIS)
                        && gesture.poseWeight(20 + threshold + WeaponMotion.InspectionGesture.TURN_MILLIS) == 1
                        && !gesture.release(20 + threshold) && !gesture.isTracking() && !gesture.canRead(1000),
                "Repeat cannot extend the threshold; holding opens the view and release never refills");
        long opened = 3020 + threshold + WeaponMotion.InspectionGesture.TURN_MILLIS;
        gesture.press(3020);
        h.assertTrue(!gesture.release(opened) && !gesture.canRead(opened) && gesture.poseWeight(opened) == 1,
                "Releasing a completed inspection keeps the visible pose and hides the readout");
        long returning = opened + WeaponMotion.InspectionGesture.RETURN_MILLIS / 2;
        h.assertTrue(gesture.isPresenting(returning) && gesture.poseWeight(returning) > 0
                        && gesture.poseWeight(returning) < 1 && !gesture.release(returning),
                "Inspect must close smoothly without interpreting a duplicate release as a reload");
        h.assertTrue(!gesture.isPresenting(opened + WeaponMotion.InspectionGesture.RETURN_MILLIS),
                "Inspect return did not finish");
        gesture.clear();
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

        var playback = new WeaponMotion.Playback();
        h.assertTrue(!playback.isIdle(), "An unbound item cannot be inspected");
        playback.update(1, WeaponActions.Phase.NEEDS_CYCLE, 0, 0, 70);
        h.assertTrue(playback.isIdle(), "Waiting for a cycle is distinct from actively cycling");
        playback.update(1, WeaponActions.Phase.CYCLING, WeaponActions.CYCLE_TICKS, WeaponActions.CYCLE_TICKS, 71);
        h.assertTrue(!playback.isIdle(), "A timed cycle blocks inspection");
        playback.update(1, WeaponActions.Phase.REPLENISHING, WeaponActions.REPLENISH_TICKS, WeaponActions.REPLENISH_TICKS, 80);
        h.assertTrue(!playback.isIdle(), "A timed refill blocks inspection");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void a1PoseMixStartsAtAppliedPose(GameTestHelper h) {
        var tracks = new java.util.EnumMap<ViewmodelPose.Cue, List<ViewmodelPose.Key>>(ViewmodelPose.Cue.class);
        for (var cue : ViewmodelPose.Cue.values()) {
            if (cue == ViewmodelPose.Cue.CYCLE_AIM) continue; // This fixture uses legacy view tracks.
            float x = cue == ViewmodelPose.Cue.AIM ? .125F : cue == ViewmodelPose.Cue.REFILL ? -.25F : 0;
            float cycleLift = cue == ViewmodelPose.Cue.CYCLE ? 1 : 0;
            tracks.put(cue, List.of(new ViewmodelPose.Key(0, 0, 0, 0, 0, 0, 0),
                    new ViewmodelPose.Key(.5F, x, cycleLift, 0, 0, 0, 0),
                    new ViewmodelPose.Key(1, x, 0, 0, 0, 0, 0)));
        }
        var authored = new java.util.HashMap<String, ViewmodelPose.Track>();
        tracks.forEach((cue, keys) -> authored.put(cue.name().toLowerCase(java.util.Locale.ROOT),
                new ViewmodelPose.Track(keys, ViewmodelPose.Curve.SMOOTH, 2,
                        cue == ViewmodelPose.Cue.ACCEPTED || cue == ViewmodelPose.Cue.REFUSED, "")));
        var clips = new ViewmodelPose.ClipSet(authored);
        for (var feedback : List.of(ViewmodelPose.Cue.ACCEPTED, ViewmodelPose.Cue.REFUSED)) {
            var aimed = new ViewmodelPose.Mixer();
            aimed.sample(clips, ViewmodelPose.Cue.AIM, 1, 0);
            aimed.sample(clips, ViewmodelPose.Cue.AIM, 1, 3);
            aimed.sample(clips, feedback, .5F, 3, 1);
            h.assertTrue(aimed.sample(clips, feedback, .5F, 5, 1).x() == .125F,
                    "Shot and refusal feedback must preserve the held aim offset");
        }
        var mixer = new ViewmodelPose.Mixer();
        var aim = ViewmodelPose.Cue.AIM;
        var refill = ViewmodelPose.Cue.REFILL;
        var first = mixer.sample(clips, aim, .5F, 100);
        h.assertTrue(first.x() == 0, "A new view starts at identity");
        float interrupted = mixer.sample(clips, aim, .5F, 101).x();
        h.assertTrue(interrupted == .0625F && mixer.sample(clips, refill, .5F, 101) == first
                        && first.x() == interrupted,
                "A cue interrupted mid-blend anchors to the last rendered pose and reuses its result");
        float next = mixer.sample(clips, refill, .5F, 102).x();
        h.assertTrue(next == -.09375F, "The new target mixes continuously from the interrupted pose");
        var fraction = mixer.sample(clips, refill, .25F, 103);
        h.assertTrue(fraction.x() == -.125F,
                "Once blended, cursor fraction interpolates the authored channels");
        var fallback = ViewmodelPose.ClipSet.IDENTITY;
        h.assertTrue(mixer.sample(fallback, refill, .5F, 103).x() == -.125F
                        && mixer.sample(fallback, refill, .5F, 105).x() == 0,
                "Reload eases from the last pose to deterministic identity without retaining old data");
        mixer.sample(clips, aim, 1, 106);
        h.assertTrue(mixer.sample(clips, aim, 1, 108).x() == .125F, "Non-neutral pose has settled");
        mixer.reset();
        h.assertTrue(mixer.sample(clips, aim, 1, 109).x() == 0, "An item or view reset discards the previous pose");

        var cycle = ViewmodelPose.Cue.CYCLE;
        mixer.reset();
        h.assertTrue(mixer.sample(clips, cycle, -1, 110).y() == 0
                        && mixer.sample(clips, cycle, .25F, 112).y() == .5F
                        && mixer.sample(clips, cycle, .5F, 112.5).y() == 1
                        && mixer.sample(clips, cycle, .75F, 113).y() == .5F
                        && mixer.sample(clips, cycle, 2, 114).y() == 0,
                "The authored cycle offset rises and returns to its starting height");
        float lifted = mixer.sample(clips, cycle, .5F, 114.5).y();
        h.assertTrue(lifted == 1 && mixer.sample(clips, aim, 1, 114.5).y() == lifted
                        && mixer.sample(clips, aim, 1, 115.5).y() == .5F
                        && mixer.sample(clips, aim, 1, 116.5).y() == 0,
                "An interruption recovers from the last rendered height to the neutral height");

        for (float invalid : new float[] { -1.125F, 1.125F, Float.NaN }) {
            boolean rejected = false;
            try {
                new ViewmodelPose.Key(invalid, 0, 0, 0, 0, 0, 0);
            } catch (IllegalArgumentException expected) {
                rejected = true;
            }
            h.assertTrue(rejected, "Out-of-range timestamps cannot reach the sampler");
        }
        new ViewmodelPose.Track(tracks.get(cycle), ViewmodelPose.Curve.LINEAR, 0, false, "");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void playbackRecoversFromEarlyReleaseAndClearsOnInvalidation(GameTestHelper h) {
        WeaponMotion.Playback playback = new WeaponMotion.Playback();
        playback.update(7, WeaponActions.Phase.CHARGING, WeaponActions.CHARGE_TICKS, WeaponActions.CHARGE_TICKS, 100);
        h.assertTrue(playback.indicatorLight(104, 0, true) == WeaponMotion.Light.TEAL, "Charging feedback");
        playback.update(7, WeaponActions.Phase.READY, 0, 0, 104);
        h.assertTrue(playback.indicatorLight(104, 0, true) == WeaponMotion.Light.READY, "Release restores the stable colour");
        playback.flash(108, true);
        h.assertTrue(playback.indicatorLight(108, 0, true) == WeaponMotion.Light.RED, "Dry feedback is visible");
        playback.update(7, WeaponActions.Phase.CHARGING, WeaponActions.CHARGE_TICKS, WeaponActions.CHARGE_TICKS, 109);
        h.assertTrue(playback.indicatorLight(109, 0, true) == WeaponMotion.Light.TEAL, "New action clears the old flash");
        playback.update(0, WeaponActions.Phase.UNBOUND, 0, 0, 110);
        playback.update(8, WeaponActions.Phase.READY, 0, 0, 110);
        h.assertTrue(playback.indicatorLight(110, 0, true) == WeaponMotion.Light.READY,
                "A switched-away session cannot resume its old cue after rebinding");
        playback.flash(111.75, false);
        h.assertTrue(playback.shotAge(111, .75F) == 0 && playback.shotAge(112, 0) == .25F
                        && playback.flashWeight(111, .75F) == 1,
                "Light and recoil must start at receipt, including fractional ticks");
        float inRecoil = playback.flashWeight(112, 0);
        playback.flash(112, true);
        h.assertTrue(!playback.didRefuse() && playback.flashWeight(112, 0) == inRecoil,
                "A refusal cannot replace or restart the accepted shot's recoil");
        h.assertTrue(playback.shotAge(112, .5F) == .75F,
                "The muzzle clock belongs to the last accepted shot");
        playback.flash(116, true);
        h.assertTrue(playback.shotAge(116, 0) == 4.25F,
                "A refusal after the recoil window cannot start a muzzle flash");
        playback.update(9, WeaponActions.Phase.READY, 0, 0, 116);
        h.assertTrue(playback.shotAge(116, 0) == Float.POSITIVE_INFINITY,
                "A new equipment session cannot show a previous muzzle flash");
        h.succeed();
    }
}
