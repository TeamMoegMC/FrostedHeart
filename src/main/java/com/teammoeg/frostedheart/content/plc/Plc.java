package com.teammoeg.frostedheart.content.plc;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import com.simibubi.create.foundation.utility.Couple;
import com.teammoeg.chorda.kscript.*;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraft.nbt.*;
import com.teammoeg.chorda.block.entity.CBlockEntity;
import net.minecraft.world.item.ItemStack;
import com.teammoeg.chorda.block.entity.CTickableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

/** One Create endpoint per configured pair. Outputs latch across scans. */
public class Plc extends CBlockEntity implements CTickableBlockEntity, ScriptEnvironment {
    private static final Direction[] SIDES = Direction.values();
    private static final int FREE_INSTRUCTIONS = 8;
    private static final int INSTRUCTIONS_PER_FE = 16;
    private int executed;
    private final Buffer buffer = new Buffer();
    private LazyOptional<IEnergyStorage> energyCap = LazyOptional.of(() -> buffer);

    /** External FE is input only. Only adjacent PLCs can draw from this buffer. */
    private final class Buffer extends EnergyStorage {
        /** Unspent sixteenths from the last whole FE withdrawn. */
        private int credit;

        int affordable() {
            return FREE_INSTRUCTIONS + credit + energy * INSTRUCTIONS_PER_FE;
        }

        void charge(int instructions) {
            if (instructions <= FREE_INSTRUCTIONS) return;
            int remaining = affordable() - instructions;
            energy = remaining / INSTRUCTIONS_PER_FE;
            credit = remaining % INSTRUCTIONS_PER_FE;
        }

        Buffer() { super(200, 200, 0); }

        @Override public int receiveEnergy(int amount, boolean simulate) {
            int received = super.receiveEnergy(Math.max(0, amount), simulate);
            if (!simulate && received > 0) setChanged();
            return received;
        }

        void restore(int stored) {
            energy = Math.max(0, Math.min(capacity, stored));
        }

        /** Split the difference without reversing the flow on the next tick. */
        void share() {
            int before = energy;
            for (Direction side : SIDES) {
                if (energy < 2) break;
                BlockPos pos = worldPosition.relative(side);
                if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof Plc other) {
                    int difference = energy - other.buffer.getEnergyStored();
                    if (difference >= 2) energy -= other.buffer.receiveEnergy(difference / 2, false);
                }
            }
            if (energy != before) setChanged();
        }
    }

    @Override public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
        if (cap == ForgeCapabilities.ENERGY && !isRemoved()) return energyCap.cast();
        return super.getCapability(cap, side);
    }

    @Override public void invalidateCaps() {
        super.invalidateCaps();
        energyCap.invalidate();
    }

    @Override public void reviveCaps() {
        super.reviveCaps();
        energyCap = LazyOptional.of(() -> buffer);
    }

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
                if (action == PlcMenu.RUN && program == null) return;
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
                    error = PlcSource.message(e);
                    setChanged();
                }
            }
        }
    }

    public Plc(BlockPos pos, BlockState state) { super(FHBlockEntityTypes.PLC.get(), pos, state); }
    static int codeLimit() { return FHConfig.SERVER.plcMaxCodeLength.get(); }

    static void checkLength(String source) {
        if (source.length() > codeLimit()) throw new ScriptException("code_limit", codeLimit());
    }

    static int limit() { return FHConfig.SERVER.plcMaxInstructions.get() / 8 * 8; }
    @Override public int variableMemoryLimit() { return FHConfig.SERVER.plcVariableMemoryKiB.get() * 1024; }
    public CompoundTag getExecutionData() { return globals; }

    private class Link implements IRedstoneLinkable {
        final Couple<Frequency> key;
        int input, output, target;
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

    /** Chunk unload can precede the final disk write. Detach without dropping output state. */
    private void disconnect() {
        if (!connected) return;
        for (Link link : links) if (link != null) Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, link);
        connected = false;
    }
    @Override public void onRemoved() { disconnect(); }
    @Override public void onUnloaded() { disconnect(); }

    static ScriptProgram compile(String code) {
        try {
            return code.isBlank() ? null : ScriptProgram.compile(code);
        } catch (StackOverflowError tooDeep) {
            throw new ScriptException("script_depth");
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
        error = "";
        paused = true;
        configure(candidate);
        program = next;
        setChanged();
    }

    /** Build endpoints before registration so Create sees restored strengths on first contact. */
    private void configure(CompoundTag data) {
        disconnect();
        config = data;
        faces.reset();
        queued.clear();
        lastUpdate = -1;
        for (int i = 0; i < links.length; i++) {
            ItemStack a = ItemStack.of(config.getCompound("s" + (2*i)));
            ItemStack b = ItemStack.of(config.getCompound("s" + (2*i+1)));
            links[i] = a.isEmpty() && b.isEmpty() ? null : new Link(a, b);
        }
        requestedSteps = 0;
        lastLine = 0;
        stop = Stop.NONE;
        program = null;
        resume = null;
        pending.clear();
        globals.getAllKeys().clear();
        globals.put("PIN", new ListTag());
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
        if (keys.size() != 2) throw new ScriptException("pin_write");
        int index;
        try { index = Integer.parseInt(keys.get(1)); }
        catch (NumberFormatException invalid) { throw new ScriptException("pin_integer"); }
        if (index < 0 || index >= 32) throw new ScriptException("pin_range");
        sample(index, Math.max(0, Math.min(15, (int) ScriptValues.number(value))));
        pending.set(index);
    }

    @Override public Tag call(String name, List<Tag> args) {
        return switch (name) {
            case "time" -> LongTag.valueOf(WorldClimate.getSec(level));
            case "read", "write" ->
                    faces.call(name, args, level.getGameTime(), face -> PlcDisplay.adjacent(this, face));
            default -> ScriptEnvironment.super.call(name, args);
        };
    }

    public Tag callMethod(Tag receiver, String name, List<Tag> args) {
        if (receiver == globals.get("PIN")) throw new ScriptException("pin_access");
        return ScriptEnvironment.super.callMethod(receiver, name, args);
    }

    private final java.util.BitSet queued = new java.util.BitSet(32);
    private long lastUpdate = -1;

    /** Publish committed PIN values together, independently of the next script yield. */
    private boolean flushOutputs() {
        if (queued.isEmpty()) return false;
        long now = level.getGameTime();
        if (lastUpdate >= 0 && now - lastUpdate < FHConfig.SERVER.plcOutputIntervalTicks.get()) return false;
        lastUpdate = now;
        for (int i = queued.nextSetBit(0); i >= 0; i = queued.nextSetBit(i + 1))
            links[i].output = links[i].target;
        for (int i = queued.nextSetBit(0); i >= 0; i = queued.nextSetBit(i + 1))
            Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, links[i]);
        queued.clear();
        return true;
    }

    /** Refresh clean pins each tick. Budget exhaustion keeps the dirty overlay. */
    @Override public void tick() {
        if (level.isClientSide) return;
        faces.refreshLinks(face -> PlcDisplay.refresh(this, face));
        buffer.share();
        if (!connected) {
            connected = true;
            for (Link link : links) if (link != null) Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, link);
        }
        if (program == null || (paused && requestedSteps == 0)) {
            if (flushOutputs()) setChanged();
            return;
        }
        if (paused) requestedSteps--;
        try {
            for (int i = 0; i < 32; i++)
                if (!pending.get(i)) sample(i, links[i] == null ? 0 : links[i].input);
            int budget = paused ? 1 : Math.min(limit(), config.getInt("budget"));
            ScriptProgram.Result result;
            executed = 0;
            try {
                result = program.run(this, Math.min(budget, buffer.affordable()), resume, this::write, line -> {
                    executed++;
                    lastLine = line;
                });
            } finally {
                // The trace also counts instructions before a runtime error.
                buffer.charge(executed);
            }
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
                link.target = out;
                queued.set(i, out != link.output);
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
            error = PlcSource.message(ex);
        } finally {
            // Even the free instructions can advance a continuation or change a global.
            setChanged();
            flushOutputs();
            // Also signal steps ending in yield, return, a runtime error or the same source line.
            if (paused) completedSteps++;
        }
    }

    /** Save the VM and both output stages at the same tick boundary, only on disk. */
    @Override public void writeCustomNBT(CompoundTag tag, boolean descPacket) {
        if (descPacket) return;
        tag.putInt("energyCredit", buffer.credit);
        tag.putInt("energy", buffer.getEnergyStored());
        tag.putBoolean("paused", paused);
        tag.put("plc", PlcSource.pack(config));
        tag.putString("error", error);
        tag.putString("stop", stop.name());
        tag.putInt("line", lastLine);
        tag.putLong("lastUpdate", lastUpdate);
        byte[] outputs = new byte[links.length];
        for (int i = 0; i < links.length; i++) {
            Link link = links[i];
            if (link != null) outputs[i] = (byte) (link.output | (link.target << 4));
        }
        tag.putByteArray("outputs", outputs);
        faces.save(tag);
        if (program != null) {
            try {
                tag.putByteArray("state", program.saveState(this, resume));
                tag.putByteArray("pending", pending.toByteArray());
            } catch (RuntimeException | StackOverflowError ex) {
                FHMain.LOGGER.warn("Cannot save PLC execution at {}", worldPosition, ex);
            }
        }
    }
    @Override public void readCustomNBT(CompoundTag tag, boolean descPacket) {
        if (descPacket) return;
        buffer.credit = Math.max(0, Math.min(INSTRUCTIONS_PER_FE - 1, tag.getInt("energyCredit")));
        buffer.restore(tag.getInt("energy"));
        paused = tag.getBoolean("paused");
        error = PlcSource.message(tag.getString("error"));
        if (level != null && level.isClientSide) return;
        configure(PlcSource.unpack(tag.getCompound("plc")));
        lastUpdate = tag.contains("lastUpdate") ? tag.getLong("lastUpdate") : -1;
        byte[] outputs = tag.getByteArray("outputs");
        for (int i = 0; i < Math.min(outputs.length, links.length); i++) {
            Link link = links[i];
            if (link == null) continue;
            link.output = outputs[i] & 15;
            link.target = (outputs[i] & 255) >> 4;
            queued.set(i, link.output != link.target);
        }
        faces.load(tag);
        for (Stop value : Stop.values()) if (value.name().equals(tag.getString("stop"))) stop = value;
        lastLine = tag.getInt("line");
        if (stop == Stop.ERROR) {
            paused = true;
            return;
        }
        String code = config.getString("code");
        try {
            checkLength(code);
            program = compile(code);
        } catch (RuntimeException ex) {
            error = PlcSource.message(ex);
        }
        if (program != null && tag.contains("state", Tag.TAG_BYTE_ARRAY)) {
            try {
                resume = program.restoreState(tag.getByteArray("state"), this);
                pending.or(BitSet.valueOf(tag.getByteArray("pending")));
                return;
            } catch (RuntimeException | StackOverflowError ex) {
                FHMain.LOGGER.warn("Restarting PLC at {} after unreadable execution state", worldPosition, ex);
            }
        }
        // Legacy saves have no running VM. Never publish drafts without their continuation.
        faces.discard();
        lastLine = 0;
        stop = Stop.NONE;
    }
}
