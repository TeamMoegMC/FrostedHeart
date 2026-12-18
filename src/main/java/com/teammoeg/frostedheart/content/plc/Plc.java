package com.teammoeg.frostedheart.content.plc;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import com.simibubi.create.foundation.utility.Couple;
import com.teammoeg.chorda.kscript.*;
import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

/** One Create endpoint per configured pair. Outputs latch across scans. */
public class Plc extends BlockEntity implements ScriptEnvironment {
    CompoundTag config = new CompoundTag();
    String error = "";
    private final Link[] links = new Link[32];
    private final CompoundTag globals = new CompoundTag();
    private final BitSet pending = new BitSet();
    private ScriptProgram program;
    private ScriptProgram.Continuation resume;
    private boolean connected;

    public Plc(BlockPos pos, BlockState state) { super(FHBlockEntityTypes.PLC.get(), pos, state); }
    static int limit() { return FHConfig.SERVER.plcMaxInstructions.get() / 8 * 8; }
    public CompoundTag getExecutionData() { return globals; }

    private class Link implements IRedstoneLinkable {
        final Couple<Frequency> key;
        int input, output;
        Link(ItemStack first, ItemStack second) {
            key = Couple.create(Frequency.of(first), Frequency.of(second));
        }
        public int getTransmittedStrength() { return output; }
        public void setReceivedStrength(int value) { input = value; }
        public boolean isListening() { return true; }
        public boolean isAlive() { return !isRemoved() && connected; }
        public Couple<Frequency> getNetworkKey() { return key; }
        public BlockPos getLocation() { return worldPosition; }
    }

    private void disconnect() {
        if (!connected) return;
        for (Link link : links) if (link != null) Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, link);
        Arrays.fill(links, null);
        connected = false;
    }
    public void setRemoved() { disconnect(); super.setRemoved(); }
    public void onChunkUnloaded() { disconnect(); super.onChunkUnloaded(); }

    void apply(CompoundTag data) {
        String source = data.getString("code");
        if (source.length() > 16000) throw new IllegalArgumentException("代码超过 16000 字符");
        ScriptProgram next = source.isBlank() ? null : ScriptProgram.compile(source);
        disconnect();
        config = new CompoundTag();
        config.putString("code", source);
        config.putInt("budget", Math.max(8, Math.min(limit(), data.getInt("budget") / 8 * 8)));
        for (int i = 0; i < 64; i++) {
            ItemStack stack = ItemStack.of(data.getCompound("s" + i));
            if (!stack.isEmpty()) config.put("s" + i, stack.copyWithCount(1).save(new CompoundTag()));
        }
        error = "";
        program = next;
        resume = null;
        pending.clear();
        globals.getAllKeys().clear();
        globals.put("PIN", new ListTag());
        sync();
    }

    private void sync() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    private void sample(int index, int value) {
        ScriptExpression.assign(globals.get("PIN"), List.of(Integer.toString(index)), IntTag.valueOf(value));
    }

    private void write(String path, Tag value) {
        if (!path.equals("PIN") && !path.startsWith("PIN[")) {
            ScriptExpression.assign(this, path, value);
            return;
        }
        var keys = ScriptExpression.path(this, path);
        if (keys.size() != 2) throw new IllegalArgumentException("PIN[index]");
        int index = Integer.parseInt(keys.get(1));
        if (index < 0 || index >= 32) throw new IllegalArgumentException("PIN 0..31");
        sample(index, Math.max(0, Math.min(15, (int) ScriptValues.number(value))));
        pending.set(index);
    }

    public Tag callMethod(Tag receiver, String name, List<Tag> args) {
        if (receiver == globals.get("PIN")) throw new IllegalArgumentException("请用 PIN[index] 读写");
        return ScriptEnvironment.super.callMethod(receiver, name, args);
    }

    /** Refresh clean pins each tick. Budget exhaustion keeps the dirty overlay. */
    void step() {
        if (!connected) {
            connected = true;
            for (int i = 0; i < 32; i++) {
                ItemStack a = ItemStack.of(config.getCompound("s" + (2*i)));
                ItemStack b = ItemStack.of(config.getCompound("s" + (2*i+1)));
                if (!a.isEmpty() || !b.isEmpty())
                    Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, links[i] = new Link(a,b));
            }
        }
        if (program == null) return;
        try {
            for (int i = 0; i < 32; i++)
                if (!pending.get(i)) sample(i, links[i] == null ? 0 : links[i].input);
            var result = program.run(this, Math.min(limit(), config.getInt("budget")), resume, this::write);
            resume = result.finished() ? null : result.continuation();
            if (result.status() == ScriptProgram.Status.EXHAUSTED) return;
            for (int i = pending.nextSetBit(0); i >= 0; i = pending.nextSetBit(i+1)) {
                Link link = links[i];
                if (link == null) continue;
                int out = (int) ScriptValues.number(property(globals.get("PIN"), Integer.toString(i)));
                if (out == link.output) continue;
                link.output = out;
                Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, link);
            }
            pending.clear();
        } catch (RuntimeException ex) {
            program = null;
            error = ex.toString();
            sync();
        }
    }

    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("plc", config.copy());
        tag.putString("error", error);
    }
    public CompoundTag getUpdateTag() { return saveWithoutMetadata(); }
    public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    public void load(CompoundTag tag) {
        super.load(tag);
        config = tag.getCompound("plc");
        error = tag.getString("error");
        if (level != null && level.isClientSide) return;
        globals.put("PIN", new ListTag());
        String code = config.getString("code");
        try { program = code.isBlank() ? null : ScriptProgram.compile(code); }
        catch (RuntimeException ex) { error = ex.toString(); }
    }
}
