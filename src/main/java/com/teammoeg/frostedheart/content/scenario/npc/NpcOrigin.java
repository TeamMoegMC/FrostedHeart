package com.teammoeg.frostedheart.content.scenario.npc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;

/** The input that selected a story. Only the original foot and hit are saved, never a scanned room. */
public record NpcOrigin(ResourceKey<Level> dimension, @Nullable BlockPos pos, @Nullable ResourceLocation block,
                        @Nullable Direction face, @Nullable Vec3 hit, BlockPos foot, String orientation) {
    public static final String KEY = "npcOrigin";

    public static NpcOrigin atPlayer(ServerPlayer player) {
        return new NpcOrigin(player.level().dimension(), null, null, null, null, player.blockPosition().immutable(), "");
    }

    /** Snapshot the click before the block changes state. The hit is relative to the clicked block. */
    public static NpcOrigin capture(ServerPlayer player, PlayerInteractEvent.RightClickBlock event) {
        var pos = event.getPos().immutable();
        var state = player.level().getBlockState(pos);
        var hit = event.getHitVec();
        return new NpcOrigin(player.level().dimension(), pos, BuiltInRegistries.BLOCK.getKey(state.getBlock()),
                hit.getDirection(), hit.getLocation().subtract(Vec3.atLowerCornerOf(pos)),
                player.blockPosition().immutable(), NpcSite.orientation(state));
    }

    public void save(CompoundTag progress) {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", dimension.location().toString());
        tag.putLong("foot", foot.asLong());
        if (pos != null) {
            tag.putLong("pos", pos.asLong());
            tag.putString("block", block.toString());
            tag.putString("orientation", orientation);
            tag.putString("face", face.getName());
            tag.putDouble("x", hit.x);
            tag.putDouble("y", hit.y);
            tag.putDouble("z", hit.z);
        }
        progress.put(KEY, tag);
    }

    @Nullable
    public static NpcOrigin load(CompoundTag progress) {
        if (!progress.contains(KEY)) return null;
        CompoundTag tag = progress.getCompound(KEY);
        var dimension = ResourceKey.create(Registries.DIMENSION, new ResourceLocation(tag.getString("dimension")));
        var foot = BlockPos.of(tag.getLong("foot"));
        if (!tag.contains("pos")) return new NpcOrigin(dimension, null, null, null, null, foot, "");
        return new NpcOrigin(dimension, BlockPos.of(tag.getLong("pos")), new ResourceLocation(tag.getString("block")),
                Direction.byName(tag.getString("face")), new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z")),
                foot, tag.getString("orientation"));
    }
}
