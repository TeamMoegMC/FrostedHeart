package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Exercise disk state independently of configuration import and client sync. */
@GameTestHolder("frostedheart_plc")
@PrefixGameTestTemplate(false)
public final class PlcPersistenceGameTests {
    private static Plc start(GameTestHelper h, BlockPos pos, String code) {
        var level = h.getLevel();
        level.setBlockAndUpdate(pos, FHBlocks.PLC.get().defaultBlockState());
        var plc = (Plc) level.getBlockEntity(pos);
        var config = new CompoundTag();
        config.putString("code", code);
        config.putInt("budget", 8);
        config.put("s0", new ItemStack(Items.COPPER_INGOT).save(new CompoundTag()));
        plc.apply(config);
        plc.control(PlcMenu.RUN);
        return plc;
    }

    @GameTest(template = "phase0a_empty")
    public static void flashCapacityAndLifetime(GameTestHelper h) {
        Plc plc = start(h, h.absolutePos(new BlockPos(2, 2, 2)), """
                blank = flash == null;
                flash = 'x'.repeat(1024);
                flash = 'y'.repeat(1025);
                first = flash;
                flash = '雪'.repeat(341) + 'a';
                flash = '雪'.repeat(342);
                last = flash;
                """);
        plc.tick();
        var data = plc.getExecutionData();
        String text = "雪".repeat(341) + "a";
        h.assertTrue(plc.stop == Plc.Stop.END && data.getBoolean("blank")
                && data.getString("first").equals("x".repeat(1024)) && data.getString("last").equals(text),
                "Flash must accept exactly 1024 UTF-8 bytes and silently reject more: " + plc.error);
        plc.load(plc.saveWithoutMetadata());
        plc.control(PlcMenu.RESET);
        h.assertTrue(text.equals(data.getString("flash")) && !data.contains("first"), "Reset erased flash");
        var code = new CompoundTag();
        plc.apply(code);
        plc.load(plc.saveWithoutMetadata());
        code.putString("code", "previous = flash; flash = null; cleared = flash == null;");
        plc.apply(code);
        plc.control(PlcMenu.RUN);
        plc.tick();
        h.assertTrue(text.equals(data.getString("previous")) && data.getBoolean("cleared")
                && !plc.saveWithoutMetadata().contains("flash"), "Flash lost on recompile or retained after null");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void flashCountsContainerOverhead(GameTestHelper h) {
        // One string field named x costs seven bytes besides its text in an unnamed compound payload.
        Plc plc = start(h, h.absolutePos(new BlockPos(2, 2, 2)), """
                flash = {x: 'a'.repeat(1017)};
                flash.x += 'b';
                flash = {x: 'c'.repeat(1018)};
                size = flash.x.length;
                """);
        plc.tick();
        h.assertTrue(plc.stop == Plc.Stop.END && plc.getExecutionData().getInt("size") == 1017
                && plc.saveWithoutMetadata().getCompound("flash").getString("x").equals("a".repeat(1017)),
                "Expected the last valid 1024-byte object: " + plc.error);
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void flashContainerWritesAreAtomic(GameTestHelper h) {
        Plc plc = start(h, h.absolutePos(new BlockPos(2, 2, 2)), """
                flash = {values: [1], count: 0};
                flash.count++;
                flash.values.push(2);
                flash.values.push('x'.repeat(1024));
                flash.extra = 'x'.repeat(1024);
                flash.values.length = 65535;
                flash = {fn: x => x};
                yield;
                function change(a) { yield; a[0] = 'x'.repeat(1024); a[1]++; }
                change(flash.values);
                result = flash.values.join(',') + '/' + flash.count;
                """);
        plc.tick();
        h.assertTrue(plc.stop == Plc.Stop.YIELD && !plc.getExecutionData().getCompound("flash").contains("extra"),
                "Oversized member write changed flash or interrupted the script: " + plc.error);
        plc.tick();
        h.assertTrue(plc.stop == Plc.Stop.YIELD, "Expected a suspended reference to flash");
        plc.load(plc.saveWithoutMetadata());
        plc.tick();
        h.assertTrue(plc.stop == Plc.Stop.END && plc.getExecutionData().getString("result").equals("1,3/1"),
                "Array or aliased writes bypassed the limit or lost a valid edit: " + plc.error);
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void flashInsideFunctionArguments(GameTestHelper h) {
        Plc plc = start(h, h.absolutePos(new BlockPos(2, 2, 2)), """
                flash = {a: [1]};
                function change(obj, list) {
                    obj.inner.big = 'x'.repeat(1100);
                    flash.big = 'x'.repeat(1100);
                    list.push(2);
                }
                change({inner: flash}, flash.a);
                result = flash.a.join(',');
                """);
        for (int i = 0; i < 3 && plc.stop != Plc.Stop.END; i++) plc.tick();
        h.assertTrue(plc.stop == Plc.Stop.END && !plc.saveWithoutMetadata().getCompound("flash").contains("big")
                && plc.getExecutionData().getString("result").equals("1,2"),
                "A rejected write leaked through a wrapper or detached the original list: " + plc.error);
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void memoryOverflowPausesUntilReset(GameTestHelper h) {
        Plc plc = start(h, h.absolutePos(new BlockPos(2, 2, 2)), """
                flash = 0;
                PIN[0] = 4;
                yield;
                PIN[0] = 13;
                write('east', 'draft');
                data = 'x'.repeat(65535);
                yield;
                """);
        plc.tick();
        plc.tick();
        String error = plc.error;
        h.assertTrue(plc.paused() && plc.stop == Plc.Stop.ERROR && !plc.hasProgram()
                && error.startsWith("gui.frostedheart.plc.error.memory\t")
                && error.endsWith("\t" + plc.variableMemoryLimit() / 1024), "Missing memory error " + error);
        h.assertTrue(plc.signal(0) >> 4 == 4 && plc.faces.output(Direction.EAST,
                h.getLevel().getGameTime() + 1).isEmpty(), "Memory fault published drafts");
        var saved = plc.saveWithoutMetadata();
        saved.putBoolean("paused", false); // Older saves could record RUN after a fault.
        plc.load(saved);
        h.assertTrue(plc.paused() && plc.stop == Plc.Stop.ERROR, "Reload cleared fault pause");
        plc.control(PlcMenu.RUN);
        plc.control(PlcMenu.STEP);
        plc.tick();
        h.assertTrue(plc.paused() && plc.error.equals(error) && !plc.hasProgram(), "Fault resumed");
        plc.control(PlcMenu.RESET);
        h.assertTrue(plc.paused() && plc.error.isEmpty() && plc.hasProgram(), "Reset failed");
        h.assertTrue(plc.getExecutionData().contains("flash") && plc.getExecutionData().getInt("flash") == 0,
                "Fault, reload or reset discarded a zero in flash");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void scriptClock(GameTestHelper h) {
        var plc = start(h, h.absolutePos(new BlockPos(2, 2, 2)), "sample = time(); yield;");
        plc.tick();
        var data = plc.getExecutionData();
        h.assertTrue(data.contains("sample") && data.getLong("sample") == WorldClimate.getSec(h.getLevel()),
                "PLC did not sample the world climate clock");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void unloadInsideLoop(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2)).east(1024);
        int x = pos.getX() >> 4, z = pos.getZ() >> 4;
        level.setChunkForced(x, z, true);
        Plc original = start(h, pos, """
                flash = (flash ?? 0) + 1;
                scans = (scans ?? 0) + 1;
                data = [2, 3];
                function sum() {
                  let n = 0;
                  for (let v of data) { n += v; yield; }
                  return n;
                }
                total = sum();
                """);
        for (int i = 0; i < 6 && original.stop != Plc.Stop.YIELD; i++) original.tick();
        original.control(PlcMenu.PAUSE);
        h.runAfterDelay(5, () -> level.setChunkForced(x, z, false));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(original.isRemoved() && !level.hasChunkAt(pos)
                && level.getChunkSource().getChunkNow(x, z) == null, "Waiting for PLC chunk unload"))
                .thenExecute(() -> {
                    level.setChunkForced(x, z, true);
                    try {
                        Plc fresh = (Plc) level.getBlockEntity(pos);
                        h.assertTrue(fresh != null && fresh != original && fresh.paused()
                                && fresh.stop == Plc.Stop.YIELD && fresh.lastLine == original.lastLine,
                                "Suspended PLC did not reload at yield");
                        h.assertTrue(fresh.getExecutionData().getInt("flash") == 1, "Chunk unload lost flash");
                        fresh.control(PlcMenu.RUN);
                        int yields = 0;
                        for (int i = 0; i < 10 && fresh.stop != Plc.Stop.END; i++) {
                            fresh.tick();
                            if (fresh.stop == Plc.Stop.YIELD) yields++;
                        }
                        h.assertTrue(yields == 1 && fresh.getExecutionData().getInt("total") == 5
                                && fresh.getExecutionData().getInt("scans") == 1, "Loop replayed or lost locals");
                    } finally {
                        level.removeBlock(pos, false);
                        level.setChunkForced(x, z, false);
                    }
                }).thenSucceed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void resumePendingOutputsAndFlushWhilePaused(GameTestHelper h) {
        Plc plc = start(h, h.absolutePos(new BlockPos(2, 2, 2)), """
                PIN[0] = 4;
                write('east', 'first');
                yield;
                PIN[0] = 13;
                write('east', 'second');
                n = 1; n++; n++; n++; n++; n++;
                n++;
                """);
        plc.tick();
        plc.tick();
        h.assertTrue(plc.stop == Plc.Stop.BUDGET, "Expected uncommitted writes");
        plc.faces.receive(Direction.UP, "remote", h.getLevel().getGameTime());
        plc.load(plc.saveWithoutMetadata());
        long next = h.getLevel().getGameTime() + 1;
        h.assertTrue(plc.signal(0) >> 4 == 4 && plc.faces.output(Direction.EAST, next).equals("first"),
                "Reload published drafts");
        plc.tick();
        h.assertTrue(plc.stop == Plc.Stop.END && plc.getExecutionData().getInt("n") == 7
                && plc.faces.output(Direction.EAST, next).equals("second"), "Draft or progress lost");
        plc.control(PlcMenu.PAUSE);
        plc.load(plc.saveWithoutMetadata());
        h.assertTrue(plc.signal(0) >> 4 == 4, "Reload skipped the output interval");
        h.runAfterDelay(6, () -> {
            h.assertTrue(plc.signal(0) >> 4 == 13, "Paused PLC lost its queued update");
            h.assertTrue(plc.call("read", List.of(StringTag.valueOf("up")))
                    .getAsString().equals("remote"), "Last display message lost");
            h.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void executionStateStaysOnServer(GameTestHelper h) {
        Plc plc = start(h, h.absolutePos(new BlockPos(2, 2, 2)),
                "counter = 42; PIN[0] = 12; write('east', 'draft'); yield;");
        plc.getExecutionData().putString("payload", "雪".repeat(24000));
        for (int i = 0; i < 3; i++) {
            plc.control(PlcMenu.STEP);
            plc.tick();
        }
        var disk = plc.saveWithoutMetadata();
        h.assertTrue(disk.getByteArray("state").length > 40000 && disk.contains("ports")
                && disk.getByteArray("pending").length > 0, "Expected suspended VM and draft outputs on disk");
        var update = plc.getUpdatePacket().getTag();
        h.assertTrue(plc.getUpdateTag().isEmpty() && (update == null || update.isEmpty()),
                "Chunk or block update included PLC data");
        var inventory = FakePlayerFactory.getMinecraft(h.getLevel()).getInventory();
        var menu = new PlcMenu(1, inventory, plc);
        h.assertTrue(menu.initialDraft().equals(plc.config) && menu.error().isEmpty()
                && menu.output(0) == 0 && menu.stop() == Plc.Stop.STEP, "Menu exposed more than configuration and status");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void stepAndReapply(GameTestHelper h) {
        Plc plc = start(h, h.absolutePos(new BlockPos(2, 2, 2)), "n = 1; n++; n++;");
        plc.control(PlcMenu.STEP);
        plc.tick();
        plc.load(plc.saveWithoutMetadata());
        h.assertTrue(plc.paused() && plc.stop == Plc.Stop.STEP, "Lost step boundary");
        plc.control(PlcMenu.STEP);
        plc.tick();
        h.assertTrue(plc.getExecutionData().getInt("n") == 2, "Replayed first step");
        plc.apply(plc.config);
        plc.load(plc.saveWithoutMetadata());
        h.assertTrue(plc.paused() && plc.stop == Plc.Stop.NONE && !plc.getExecutionData().contains("n"),
                "Reapplying the same source retained execution state");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void completedScansAndLegacySave(GameTestHelper h) {
        Plc plc = start(h, h.absolutePos(new BlockPos(2, 2, 2)), "let count = (count ?? 0) + 1;");
        plc.tick();
        String text = "雪".repeat(24000);
        plc.getExecutionData().putString("longText", text);
        var disk = plc.saveWithoutMetadata();
        plc.tick();
        plc.load(disk);
        h.assertTrue(!plc.paused() && plc.getExecutionData().getInt("count") == 1
                && text.equals(plc.getExecutionData().getString("longText")), "Globals lost or snapshot mutated");
        plc.tick();
        h.assertTrue(plc.getExecutionData().getInt("count") == 2, "Next scan lost count");
        plc.control(PlcMenu.RESET);
        h.assertTrue(plc.paused() && !plc.getExecutionData().contains("count"), "Reset retained globals");
        var legacy = new CompoundTag();
        legacy.put("plc", disk.getCompound("plc"));
        plc.load(legacy);
        plc.tick();
        h.assertTrue(plc.getExecutionData().getInt("count") == 1, "Legacy PLC did not start normally");
        h.succeed();
    }

    /** Run with the existing persistence test phases, retaining the seed world on the read run. */
    @GameTestHolder("frostedheart_plc_restart")
    @PrefixGameTestTemplate(false)
    public static final class Restart {
        @GameTest(template = "phase0a_empty", timeoutTicks = 200)
        public static void resumeClosureAfterRestart(GameTestHelper h) {
            var pos = new BlockPos(2048, 120, 2048);
            var level = h.getLevel();
            level.getChunkAt(pos);
            if ("seed".equals(System.getProperty("frostedheart.persistenceTestPhase"))) {
                Plc plc = start(h, pos, """
                        runs = (runs ?? 0) + 1;
                        function make(n) { return x => { n += x; yield; return n; }; }
                        callbacks = [make(1)];
                        PIN[0] = 7;
                        total = callbacks[0](2) + callbacks[0](3);
                        """);
                for (int i = 0; i < 6 && plc.stop != Plc.Stop.YIELD; i++) plc.tick();
                plc.control(PlcMenu.PAUSE);
                h.assertTrue(plc.stop == Plc.Stop.YIELD && plc.signal(0) >> 4 == 7, "Seed failed " + plc.error);
            } else {
                Plc plc = (Plc) level.getBlockEntity(pos);
                h.assertTrue(plc != null && plc.paused() && plc.stop == Plc.Stop.YIELD
                        && plc.signal(0) >> 4 == 7, "Missing PLC or output after restart");
                plc.control(PlcMenu.RUN);
                int yields = 0;
                for (int i = 0; i < 8 && plc.stop != Plc.Stop.END; i++) {
                    plc.tick();
                    if (plc.stop == Plc.Stop.YIELD) yields++;
                }
                h.assertTrue(yields == 1 && plc.getExecutionData().getInt("total") == 9
                        && plc.getExecutionData().getInt("runs") == 1, "Lost closure or replayed call " + plc.error);
            }
            h.succeed();
        }
    }
}
