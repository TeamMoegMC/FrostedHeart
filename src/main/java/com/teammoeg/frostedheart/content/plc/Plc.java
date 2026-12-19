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
import com.teammoeg.chorda.block.entity.CBlockEntity;
import net.minecraft.world.item.ItemStack;
import com.teammoeg.chorda.block.entity.CTickableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

/** One Create endpoint per configured pair. Outputs latch across scans. */
public class Plc extends CBlockEntity implements CTickableBlockEntity, ScriptEnvironment {
    CompoundTag config = new CompoundTag();
    String error = "";
    private final Link[] links = new Link[32];
    private final CompoundTag globals = new CompoundTag();
    final PlcFaces faces = new PlcFaces();
    private final BitSet pending = new BitSet();
    private ScriptProgram program;
    private ScriptProgram.Continuation resume;
    private boolean connected;
    private boolean paused;
    private int requestedSteps;
    int lastLine;
    int completedSteps;
    enum Stop { NONE, BUDGET, STEP, YIELD, RETURN, END, ERROR }
    Stop stop = Stop.NONE;

    boolean paused() { return paused; }
    boolean hasProgram() { return program != null; }

    /** Consume individual steps on server ticks so yield always ends a tick. */
    void control(int action) {
        switch (action) {
            case PlcMenu.RUN, PlcMenu.PAUSE -> {
                paused = action == PlcMenu.PAUSE;
                requestedSteps = 0;
                setChanged();
            }
            case PlcMenu.STEP -> {
                if (program == null) return;
                paused = true;
                requestedSteps++;
                setChanged();
            }
            case PlcMenu.RESET -> {
                paused = true;
                try {
                    apply(config);
                } catch (RuntimeException e) {
                    error = PlcSource.message(e.toString());
                    setChanged();
                }
            }
        }
    }

    public Plc(BlockPos pos, BlockState state) { super(FHBlockEntityTypes.PLC.get(), pos, state); }
    static int codeLimit() { return FHConfig.SERVER.plcMaxCodeLength.get(); }

    static void checkLength(String source) {
        if (source.length() > codeLimit()) throw new IllegalArgumentException("代码超过 " + codeLimit() + " 字符");
    }

    static int limit() { return FHConfig.SERVER.plcMaxInstructions.get() / 8 * 8; }
    @Override public int variableMemoryLimit() { return FHConfig.SERVER.plcVariableMemoryKiB.get() * 1024; }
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

    /** Current Create receiver and latched transmitter, four bits each. Excludes pending script writes. */
    int signal(int pin) {
        Link link = links[pin];
        return link == null ? 0 : link.input | (link.output << 4);
    }

    private void disconnect() {
        if (!connected) return;
        for (Link link : links) if (link != null) Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, link);
        Arrays.fill(links, null);
        connected = false;
    }
    @Override public void onRemoved() { disconnect(); }
    @Override public void onUnloaded() { disconnect(); }

    static ScriptProgram compile(String code) {
        try {
            return code.isBlank() ? null : ScriptProgram.compile(code);
        } catch (StackOverflowError tooDeep) {
            throw new IllegalArgumentException("PLC 脚本嵌套过深");
        }
    }

    void apply(CompoundTag data) {
        String source = data.getString("code");
        checkLength(source);
        PlcSource.channels(data);
        var candidate = new CompoundTag();
        candidate.putString("code", source);
        candidate.putInt("budget", Math.max(8, Math.min(limit(), data.getInt("budget") / 8 * 8)));
        for (int i = 0; i < 64; i++) {
            ItemStack stack = ItemStack.of(data.getCompound("s" + i));
            if (!stack.isEmpty()) candidate.put("s" + i, stack.copyWithCount(1).save(new CompoundTag()));
        }
        PlcSource.channels(candidate);
        ScriptProgram next = compile(source);
        disconnect();
        config = candidate;
        faces.reset();
        error = "";
        requestedSteps = 0;
        lastLine = 0;
        stop = Stop.NONE;
        paused = true;
        program = next;
        resume = null;
        pending.clear();
        globals.getAllKeys().clear();
        globals.put("PIN", new ListTag());
        setChanged();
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

    @Override public Tag call(String name, List<Tag> args) {
        return switch (name) {
            case "read", "write" ->
                    faces.call(name, args, level.getGameTime(), face -> PlcDisplay.adjacent(this, face));
            default -> ScriptEnvironment.super.call(name, args);
        };
    }

    public Tag callMethod(Tag receiver, String name, List<Tag> args) {
        if (receiver == globals.get("PIN")) throw new IllegalArgumentException("请用 PIN[index] 读写");
        return ScriptEnvironment.super.callMethod(receiver, name, args);
    }

    /** Refresh clean pins each tick. Budget exhaustion keeps the dirty overlay. */
    @Override public void tick() {
        if (level.isClientSide) return;
        if (!connected) {
            connected = true;
            for (int i = 0; i < 32; i++) {
                ItemStack a = ItemStack.of(config.getCompound("s" + (2*i)));
                ItemStack b = ItemStack.of(config.getCompound("s" + (2*i+1)));
                if (!a.isEmpty() || !b.isEmpty())
                    Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, links[i] = new Link(a,b));
            }
        }
        if (program == null || (paused && requestedSteps == 0)) return;
        if (paused) requestedSteps--;
        try {
            for (int i = 0; i < 32; i++)
                if (!pending.get(i)) sample(i, links[i] == null ? 0 : links[i].input);
            var result = program.run(this, paused ? 1 : Math.min(limit(), config.getInt("budget")), resume, this::write, line -> lastLine = line);
            stop = switch (result.status()) {
                case EXHAUSTED -> paused ? Stop.STEP : Stop.BUDGET;
                case YIELDED -> Stop.YIELD;
                case RETURNED -> Stop.RETURN;
                case FINISHED -> Stop.END;
            };
            resume = result.finished() ? null : result.continuation();
            if (result.status() == ScriptProgram.Status.EXHAUSTED) return;
            faces.commit(level.getGameTime());
            for (int i = pending.nextSetBit(0); i >= 0; i = pending.nextSetBit(i+1)) {
                Link link = links[i];
                if (link == null) continue;
                int out = (int) ScriptValues.number(property(globals.get("PIN"), Integer.toString(i)));
                if (out == link.output) continue;
                link.output = out;
                Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, link);
            }
            pending.clear();
        } catch (RuntimeException | StackOverflowError ex) {
            faces.discard();
            stop = Stop.ERROR;
            paused = true;
            requestedSteps = 0;
            resume = null;
            globals.getAllKeys().clear();
            pending.clear();
            program = null;
            error = PlcSource.message(ex.toString());
            setChanged();
        } finally {
            // Also signal steps ending in yield, return, a runtime error or the same source line.
            if (paused) completedSteps++;
        }
    }

    /** Only disk persistence includes the program. Tracking the chunk requires no PLC data. */
    @Override public void writeCustomNBT(CompoundTag tag, boolean descPacket) {
        if (descPacket) return;
        tag.putBoolean("paused", paused);
        tag.put("plc", PlcSource.pack(config));
        tag.putString("error", error);
    }
    @Override public void readCustomNBT(CompoundTag tag, boolean descPacket) {
        if (descPacket) return;
        paused = tag.getBoolean("paused");
        config = PlcSource.unpack(tag.getCompound("plc"));
        error = PlcSource.message(tag.getString("error"));
        if (level != null && level.isClientSide) return;
        globals.put("PIN", new ListTag());
        String code = config.getString("code");
        try { checkLength(code); program = compile(code); }
        catch (RuntimeException ex) { error = PlcSource.message(ex.toString()); }
    }
}
