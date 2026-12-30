package com.teammoeg.frostedheart.content.town.block.blockscanner;

import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_section_cache")
@PrefixGameTestTemplate(false)
public final class SectionSnapshotCacheGameTests {
    private static byte[] bytes(int value){byte[] data=new byte[4096];Arrays.fill(data,(byte)value);return data;}
    private static SectionSnapshotCache.Snapshot seed(SectionSnapshotCache cache,long key){var f=cache.request(key);cache.service(0,2,k->bytes((int)k));return f.join();}
    @GameTest(template="phase0a_empty")
    public static void freshHitsKeepTheDeadlineAndStaleHitsRefreshOnce(GameTestHelper helper) {
        var cache = new SectionSnapshotCache();
        var original = seed(cache, 1);
        cache.advance(99);
        helper.assertTrue(cache.request(1).join() == original && original.expiresAt() == 100
                        && cache.statistics().pending() == 0,
                "fresh hits keep the snapshot and expiry without queuing a refresh");
        cache.advance(100);
        for (int i = 0; i < 50; i++) {
            var hit = cache.request(1);
            helper.assertTrue(hit.isDone() && hit.join() == original, "stale readers must not wait");
        }
        helper.assertTrue(cache.statistics().pending() == 1 && original.removeAt() == 140,
                "the grace period permits exactly one queued refresh and keeps the removal deadline");
        cache.service(101, 2, key -> bytes(9));
        var updated = cache.request(1).join();
        helper.assertTrue(updated != original && updated.valueAt(0) == 9 && original.valueAt(0) == 1
                        && original.retired() && updated.expiresAt() == 201,
                "the refresh publishes a fresh snapshot without mutating old bytes");
        helper.succeed();
    }

    @GameTest(template="phase0a_empty")
    public static void graceEndRemovesReadAndUnreadSnapshots(GameTestHelper helper) {
        var cache = new SectionSnapshotCache();
        var read = cache.request(1);
        var unread = cache.request(2);
        cache.service(0, 2, key -> bytes((int) key));
        var readSnapshot = read.join();
        var unreadSnapshot = unread.join();
        cache.service(100, 2, key -> { throw new AssertionError("expiry alone must not enqueue work"); });
        helper.assertTrue(cache.statistics().entries() == 2 && cache.statistics().pending() == 0,
                "unread stale entries remain through grace without scheduling work");
        cache.advance(139);
        helper.assertTrue(cache.request(1).join() == readSnapshot, "the last grace tick is still readable");
        cache.advance(140);
        helper.assertTrue(cache.statistics().entries() == 0 && cache.statistics().pending() == 0
                        && readSnapshot.retired() && unreadSnapshot.retired(),
                "hard expiry removes both stale entries and the obsolete queued refresh");
        var fresh = cache.request(1);
        helper.assertTrue(!fresh.isDone(), "after grace a reader must wait for new bytes");
        cache.service(140, 1, key -> bytes(7));
        helper.assertTrue(fresh.join().valueAt(0) == 7, "a new load completes the cold miss");
        helper.succeed();
    }

    @GameTest(template="phase0a_empty")
    public static void dirtyTtlShortensWithoutSliding(GameTestHelper h){
        var c=new SectionSnapshotCache();var s=seed(c,1);c.markDirty(1,10);h.assertTrue(s.expiresAt()==30,"dirty TTL is twenty ticks from first write");
        c.markDirty(1,20);c.markDirty(1,29);h.assertTrue(s.expiresAt()==30,"continuous writes cannot keep pushing expiry back");
        c.advance(30);c.request(1);c.markDirty(1,35);h.assertTrue(s.removeAt()==70,"dirty during grace does not restart grace");
        c.advance(70);h.assertTrue(c.statistics().entries()==0,"dirty hard deadline honored");h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void refreshQueueIsFifoAndBudgeted(GameTestHelper h){
        var c=new SectionSnapshotCache();seed(c,1);c.advance(100);
        var cold=c.request(2);c.request(1);for(int i=0;i<20;i++)c.request(1);c.request(3);
        List<Long> order=new ArrayList<>();c.service(100,2,k->{order.add(k);return bytes((int)k);});
        h.assertTrue(order.equals(List.of(2L,1L))&&cold.isDone()&&c.statistics().pending()==1,"stale work is appended once; never jumps ahead of existing work; two-load budget");h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void concurrentColdReadersShareOneRequest(GameTestHelper h){
        var c=new SectionSnapshotCache();List<CompletableFuture<SectionSnapshotCache.Snapshot>> readers=new ArrayList<>();
        for(int i=0;i<20;i++)readers.add(CompletableFuture.supplyAsync(()->c.request(42)).join());
        h.assertTrue(readers.stream().allMatch(f->f==readers.get(0))&&c.statistics().pending()==1,"deduplicate worker requests for the same section");
        c.service(0,2,k->bytes(3));h.assertTrue(readers.stream().allMatch(f->f.join()==readers.get(0).join())&&c.statistics().loads()==1,"one copy serves every waiter");h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void lruCapacityRetiresSnapshots(GameTestHelper h){
        var c=new SectionSnapshotCache(100,20,40,2);seed(c,1);var second=seed(c,2);c.request(1);
        var third=c.request(3);c.service(0,2,k->bytes(3));h.assertTrue(third.isDone()&&c.statistics().entries()==2&&second.retired(),"bounded cache evicts least recently accessed snapshot");
        h.assertTrue(!c.request(2).isDone(),"evicted data cannot be returned as a cache hit");h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void unloadedMasksAreNotCached(GameTestHelper h){
        var c=new SectionSnapshotCache();var missing=c.request(1);c.service(0,2,k->null);
        h.assertTrue(missing.join().missing()&&missing.join().valueAt(0)==AbstractWorld.BlockType.WALL.ordinal()&&c.statistics().entries()==0,"unloaded mask must not poison the cache");
        var loaded=c.request(1);h.assertTrue(!loaded.isDone(),"a later loaded chunk is immediately eligible to load");c.service(1,2,k->bytes(9));h.assertTrue(loaded.join().valueAt(0)==9,"new terrain replaces mask");h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void invalidationDuringLoadCannotRepublish(GameTestHelper h){
        var c=new SectionSnapshotCache();var future=c.request(1);c.service(0,2,k->{c.invalidateAll();return bytes(1);});
        h.assertTrue(future.isCompletedExceptionally()&&c.statistics().entries()==0,"late loader result cannot resurrect invalidated data");
        c.close();h.assertTrue(c.request(1).isCompletedExceptionally(),"shutdown releases blocked callers");h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void clockRollbackAndLoaderFailureRecover(GameTestHelper h){
        var c=new SectionSnapshotCache();seed(c,1);c.advance(90);c.advance(20);h.assertTrue(c.statistics().entries()==0,"clock rollback clears stale lifetimes");
        var failed=c.request(2);c.service(20,1,k->{throw new IllegalStateException("test loader failure");});
        h.assertTrue(failed.isCompletedExceptionally()&&c.statistics().pending()==0,"failed load releases the request slot");
        var retry=c.request(2);c.service(21,1,k->bytes(2));h.assertTrue(retry.join().valueAt(0)==2,"later requests retry normally");h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void blockEditRefreshesBothSidesOfASectionEdge(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(5, 3, 5));
        int chunkX = origin.getX() >> 4, chunkZ = origin.getZ() >> 4;
        BlockPos pos = new BlockPos((chunkX << 4) + 15, level.getMaxBuildHeight() - 8, (chunkZ << 4) + 8);
        for (int x = chunkX - 1; x <= chunkX + 2; x++) {
            for (int z = chunkZ - 1; z <= chunkZ + 1; z++) level.getChunk(x, z);
        }
        level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
        long section = SectionPos.asLong(pos);
        long neighbor = SectionPos.asLong(pos.east());
        int cell = ((pos.getY() & 15) << 8) | ((pos.getZ() & 15) << 4) | (pos.getX() & 15);
        var cache = TownSectionSnapshots.get(level);
        cache.invalidateMatching(key -> key == section || key == neighbor);
        var left = cache.request(section);
        var right = cache.request(neighbor);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(left.isDone() && right.isDone(),
                "server END loads both sections from the shared budget without a town worker"))
                .thenExecute(() -> {
                    var old = left.join();
                    helper.assertTrue(old.valueAt(cell) == AbstractWorld.BlockType.WALL.ordinal(), "real stone is classified as a wall");
                    long before = old.expiresAt(), rightBefore = right.join().expiresAt();
                    long limit = level.getGameTime() + SectionSnapshotCache.DIRTY_TTL_TICKS;
                    helper.assertTrue(level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2), "the boundary write actually removes the stone");
                    helper.assertTrue(old.expiresAt() == Math.min(before, limit) && right.join().expiresAt() == Math.min(rightBefore, limit)
                                    && (before > limit || rightBefore > limit),
                            "the write applies the dirty deadline to both sides without extending an already dirty entry");
                }).thenIdle(25).thenExecute(() -> {
                    var stale = cache.request(section);
                    helper.assertTrue(stale.isDone() && stale.join().valueAt(cell) == AbstractWorld.BlockType.WALL.ordinal(),
                            "dirty grace returns the previously published bytes immediately");
                }).thenWaitUntil(() -> {
                    var updated = cache.request(section);
                    helper.assertTrue(updated.isDone() && updated.join().valueAt(cell) == AbstractWorld.BlockType.AIR.ordinal(),
                            "the budgeted refresh reads the actual air");
                }).thenSucceed();
    }

}
