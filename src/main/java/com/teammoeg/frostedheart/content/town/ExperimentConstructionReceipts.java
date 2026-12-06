package com.teammoeg.frostedheart.content.town;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.FHMain;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.level.ChunkDataEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** The sparse application receipt lives in the same chunk save as its placed blocks. */
@Mod.EventBusSubscriber(modid = FHMain.MODID)
public final class ExperimentConstructionReceipts {
    private static final String KEY = "FrostedHeartExperimentConstruction";
    private record Receipt(UUID team, BitSet cells) {}

    private static final Map<LevelChunk, Map<UUID, Receipt>> RECEIPTS = new WeakHashMap<>();

    private ExperimentConstructionReceipts() {}

    static synchronized boolean has(LevelChunk chunk, UUID batch, int index) {
        var batches = RECEIPTS.get(chunk);
        var receipt = batches == null ? null : batches.get(batch);
        return receipt != null && receipt.cells().get(index);
    }

    static synchronized void set(LevelChunk chunk, UUID team, UUID batch, int index) {
        RECEIPTS.computeIfAbsent(chunk, ignored -> new HashMap<>())
                .computeIfAbsent(batch, ignored -> new Receipt(team, new BitSet())).cells().set(index);
        chunk.setUnsaved(true);
    }

    /** A retired batch's receipt can be removed after the owning team's retirement reaches disk. */
    @SubscribeEvent
    public static synchronized void discardRetired(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || !(event.getChunk() instanceof LevelChunk chunk)) return;
        var batches = RECEIPTS.get(chunk);
        var teams = CTeamDataManager.INSTANCE;
        if (batches == null || teams == null) return;
        boolean changed = batches.entrySet().removeIf(entry -> {
            var owner = teams.findByHolderId(entry.getValue().team());
            if (owner == null || !owner.isServerBound() || owner.recordState().isDirty()) return false;
            var workshop = ExperimentWorkshop.of(owner);
            return workshop == null || !workshop.retainsReceipt(entry.getKey());
        });
        if (!changed) return;
        if (batches.isEmpty()) RECEIPTS.remove(chunk);
        chunk.setUnsaved(true);
    }

    @SubscribeEvent
    public static synchronized void load(ChunkDataEvent.Load event) {
        if (!(event.getChunk() instanceof LevelChunk chunk)) return;
        var saved = event.getData().getCompound(KEY);
        if (saved.isEmpty()) return;
        var batches = new HashMap<UUID, Receipt>();
        for (String key : saved.getAllKeys()) {
            var value = saved.getCompound(key);
            if (value.hasUUID("team")) {
                batches.put(UUID.fromString(key), new Receipt(value.getUUID("team"), BitSet.valueOf(value.getLongArray("cells"))));
            }
        }
        if (!batches.isEmpty()) RECEIPTS.put(chunk, batches);
    }

    @SubscribeEvent
    public static synchronized void save(ChunkDataEvent.Save event) {
        if (!(event.getChunk() instanceof LevelChunk chunk)) return;
        var batches = RECEIPTS.get(chunk);
        if (batches == null) return;
        var saved = new CompoundTag();
        batches.forEach((batch, receipt) -> {
            var value = new CompoundTag();
            value.putUUID("team", receipt.team());
            value.putLongArray("cells", receipt.cells().toLongArray());
            saved.put(batch.toString(), value);
        });
        event.getData().put(KEY, saved);
    }
}
