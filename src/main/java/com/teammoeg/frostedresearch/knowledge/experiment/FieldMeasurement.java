package com.teammoeg.frostedresearch.knowledge.experiment;

import com.mojang.serialization.Codec;
import com.simibubi.create.content.fluids.pump.PumpBlockEntity;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.RigStep;
import com.teammoeg.frostedresearch.knowledge.state.ResearchHistory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.Rotation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One notebook measurement of a pump, a heat line or a working mixer.
 * Positions and finished work belong to the team. Consecutive samples never span a gap in loaded time.
 */
final class FieldMeasurement {
    static final Codec<FieldMeasurement> CODEC = CompoundTag.CODEC.xmap(FieldMeasurement::read, FieldMeasurement::write);
    static final ResourceLocation WATER = FRMain.rl("pump_delivery");
    final ResearchSampleBinding binding;
    final Map<String, BlockPos> devices = new LinkedHashMap<>();
    ResourceKey<Level> dimension;
    private UUID session = UUID.randomUUID();
    private final Map<String, BlockPos> line = new LinkedHashMap<>();
    private Rotation rotation;
    private SteamHeatTrial heat;
    final BasinHeatTrial basin;
    private int delivered;
    private int beforeFrom = -1, beforeTo;
    private BlockPos fromStorage, toStorage;
    private long lastSample = -1;
    /** The pump was turning at the last reading, or water was still running out of it. */
    private boolean flowing;
    private int lastStaffProgress = -1;

    /** Staff work advances in the table clock, which normally syncs only a change of status. */
    boolean staffChanged(ExperimentRun run) {
        int reading = water() ? run.rig.orElseThrow().deliveredMb() : run.progress;
        if (reading == lastStaffProgress) return false;
        lastStaffProgress = reading;
        return true;
    }
    private String reason = "";
    private BlockPos fault;

    FieldMeasurement(ResearchSampleBinding binding) {
        this.binding = binding;
        basin = BasinHeatTrial.supports(binding.experiment()) ? new BasinHeatTrial(binding.experiment()) : null;
        if (SteamHeatTrial.ID.equals(binding.experiment())) heat = new SteamHeatTrial();
    }

    /** Match the declared experiment, including definitions that use the implicit single pump operation. */
    static ResourceLocation type(ProjectRequirement task) {
        if (!task.usesNotebook()) return null;
        if (task.basinTrial().isPresent()) return task.basinTrial().orElseThrow();
        if (task.measurement().isPresent())
            return WATER;
        return task.apparatus().filter(r -> r.steps().size() == 1 && r.steps().get(0) instanceof RigStep.SteamHeat)
                .map(r -> SteamHeatTrial.ID).orElse(null);
    }

    boolean water() { return WATER.equals(binding.experiment()); }
    String kind() { return basin != null ? basin.kind() : water() ? "water" : "heat"; }
    List<String> roles() { return basin != null ? FieldExperiments.BASIN_ROLES : water() ? FieldExperiments.WATER_ROLES : FieldExperiments.HEAT_ROLES; }
    boolean ready() { return devices.size() == roles().size(); }
    String nextRole() {
        for (String role : roles()) if (!devices.containsKey(role)) return role;
        return "";
    }

    /** A removed device can leave a gap anywhere in the normal registration order. */
    String setupMessage() {
        return kind() + "_" + (ready() ? "ready" : nextRole());
    }

    int progress() { return basin != null ? basin.progress() : water() ? delivered : heat.progress(); }
    String reason() { return reason; }
    BlockPos fault() { return fault; }

    /** A new endpoint starts a new batch. An unavailable chunk only invalidates the previous reading. */
    void reset(ServerLevel level) {
        interrupt(level);
        if (heat != null) heat = new SteamHeatTrial();
        delivered = 0;
        session = UUID.randomUUID();
        if (!devices.containsKey("inlet")) rotation = null;
        line.clear();
        reason = "";
        fault = null;
    }

    void interrupt(ServerLevel level) {
        if (basin != null) basin.interrupt();
        if (heat != null) heat.stop(level, session);
        beforeFrom = -1;
        lastSample = -1;
        fromStorage = toStorage = null;
    }

    /** Validates a registration without using a block or loading another chunk. */
    String check(ServerLevel level, ProjectRequirement task, String role, BlockPos pos) {
        if (devices.containsValue(pos)) return "duplicate";
        if (basin != null) return level.getBlockEntity(pos) instanceof BasinBlockEntity
                ? "" : "basin_missing";
        if (water()) {
            if (role.equals("pump")) return level.getBlockEntity(pos) instanceof PumpBlockEntity ? "" : "water_pump";
            var next = WaterMeasurement.endpoint(level, pos);
            if (next == null) return "water_container";
            var other = devices.get(role.equals("source") ? "receiver" : "source");
            if (other != null) {
                var existing = WaterMeasurement.endpoint(level, other);
                if (existing != null && existing.same(next)) return "same_storage";
            }
            return "";
        }
        if (role.equals("sensor")) {
            if (rotation == null) return "heat_inlet";
            return pos.equals(heatLine(task).get("sensor")) && level.getBlockState(pos).is(FHBlocks.TEMPERATURE_SENSOR.get())
                    ? "" : "heat_sensor";
        }
        if (!(level.getBlockState(pos).getBlock() instanceof TrialExchangerBlock)
                || !(level.getBlockState(pos.below()).getBlock() instanceof CampfireBlock)) return "heat_inlet";
        return orientation(level, task, pos) == null ? "heat_boiler" : "";
    }

    /** The valve is the origin. Rotate the same ten-part layout used by researchers around that origin. */
    private static Rotation orientation(ServerLevel level, ProjectRequirement task, BlockPos inlet) {
        var layout = task.apparatus().orElseThrow().placements();
        var anchor = layout.stream().filter(p -> p.role().equals("inlet")).findFirst().orElseThrow();
        var boiler = layout.stream().filter(p -> p.role().equals("boiler")).findFirst().orElseThrow();
        for (Rotation r : Rotation.values()) {
            var candidate = inlet.offset(boiler.offset().subtract(anchor.offset()).rotate(r));
            if (level.hasChunkAt(candidate) && level.getBlockState(candidate).is(boiler.state().getBlock())) return r;
        }
        return null;
    }

    /** Derive the sensor position and the rest of the line from the same rotated apparatus definition. */
    private Map<String, BlockPos> heatLine(ProjectRequirement task) {
        if (line.isEmpty()) {
            var parts = task.apparatus().orElseThrow().placements();
            var anchor = parts.stream().filter(p -> p.role().equals("inlet")).findFirst().orElseThrow();
            for (var part : parts)
                line.put(part.role(), devices.get("inlet").offset(part.offset().subtract(anchor.offset()).rotate(rotation)));
        }
        return line;
    }

    void registered(ServerLevel level, ProjectRequirement task, String role, BlockPos pos) {
        reset(level);
        dimension = level.dimension();
        devices.put(role, pos.immutable());
        if (basin != null) return;
        if (water()) {
            if (ready()) sampleWater(level, task.measurement().orElseThrow().targetMb());
        } else {
            if (role.equals("inlet")) {
                rotation = orientation(level, task, pos);
                // Moving the inlet to a different line also releases its old sensor.
                if (!heatLine(task).get("sensor").equals(devices.get("sensor"))) devices.remove("sensor");
            }
            if (ready()) {
                reason = "heat_reference";
                lastSample = level.getGameTime();
            }
        }
    }

    /** Return true on completion. The caller batches feedback independently from the sampling frequency. */
    boolean sample(ServerLevel level, TeamDataHolder team, KnowledgeService service, ProjectRequirement task) {
        if (water()) {
            int target = task.measurement().orElseThrow().targetMb();
            sampleWater(level, target);
            return delivered >= target && service.recordPumpDelivery(binding.run(), binding.requirement(),
                    new ResearchHistory.PumpReport(session, delivered, true)).succeeded();
        }
        if (basin != null) {
            reason = basin.sample(level, devices.get("basin"));
            return basin.progress() >= basin.target()
                    && service.recordObservationTask(binding.run(), binding.requirement()).succeeded();
        }
        measureHeat(level, team, task);
        return heat.progress() >= SteamHeatTrial.DURATION
                && service.recordObservationTask(binding.run(), binding.requirement()).succeeded();
    }

    private void sampleWater(ServerLevel level, int target) {
        var pos = devices.get("pump");
        if (!level.isPositionEntityTicking(pos) || !(level.getBlockEntity(pos) instanceof PumpBlockEntity pump)) {
            interrupt(level);
            reason = "unloaded";
            return;
        }
        var from = WaterMeasurement.endpoint(level, devices.get("source"));
        var to = WaterMeasurement.endpoint(level, devices.get("receiver"));
        if (from == null || to == null || from.same(to)) {
            interrupt(level);
            reason = from == null || to == null ? "unloaded" : "same_storage";
            return;
        }
        int a = WaterMeasurement.amount(from.handler()), b = WaterMeasurement.amount(to.handler());
        long now = level.getGameTime();
        boolean running = pump.getSpeed() != 0;
        int moved = beforeFrom >= 0 && now == lastSample + 1 && from.storage().equals(fromStorage) && to.storage().equals(toStorage)
                ? WaterMeasurement.paired(beforeFrom, beforeTo, a, b) : 0;
        // The pipes still push water in the tick or two in which the pump comes to rest. It counts too:
        // one full bucket has to be enough however often the crank is let go.
        if (running || flowing) delivered += Math.min(target - delivered, moved);
        flowing = running || flowing && moved > 0;
        // Keep sampling while stopped so that restarting cannot credit water moved during the pause.
        lastSample = now;
        beforeFrom = a;
        beforeTo = b;
        fromStorage = from.storage();
        toStorage = to.storage();
        reason = a == 0 ? "water_empty" : running ? "" : "water_idle";
    }

    private void measureHeat(ServerLevel level, TeamDataHolder team, ProjectRequirement task) {
        var layout = task.apparatus().orElseThrow();
        if (!devices.get("sensor").equals(heatLine(task).get("sensor"))) {
            interrupt(level);
            reason = "heat_sensor";
            fault = line.get("sensor");
            return;
        }
        for (var pos : line.values()) {
            if (!level.isPositionEntityTicking(pos)) {
                interrupt(level);
                reason = "unloaded";
                fault = null;
                return;
            }
        }
        long now = level.getGameTime();
        if (lastSample >= 0 && now - lastSample < ExperimentTableBlockEntity.CHECK_INTERVAL) return;
        lastSample = now;
        for (var part : layout.placements()) {
            var pos = line.get(part.role());
            if (!ResearchRig.matchesDevice(part.state().rotate(rotation), level.getBlockState(pos))) {
                heat.stop(level, session);
                fault = pos;
                reason = part.role().startsWith("pipe") ? "heat_line" : "heat_missing";
                return;
            }
        }
        reason = heat.measure(level, session, layout.steps().get(0), line::get, team, null);
        fault = heat.fault();
    }

    CompoundTag view(ProjectRequirement task, ExperimentRun rig) {
        var tag = new CompoundTag();
        tag.putString("run", binding.run().toString());
        tag.putString("requirement", binding.requirement());
        tag.putString("kind", kind());
        tag.putInt("target", basin != null ? basin.target() : water() ? task.measurement().orElseThrow().targetMb() : SteamHeatTrial.DURATION);
        tag.putBoolean("active", true);
        if (rig != null) {
            tag.putBoolean("staffed", true);
            tag.putBoolean("operator", rig.rig.orElseThrow().manual());
            tag.putInt("progress", water() ? rig.rig.orElseThrow().deliveredMb() : rig.progress);
            tag.putString("reason", rig.reason);
        } else {
            writePositions(tag);
            tag.putString("setup", setupMessage());
            tag.putInt("progress", progress());
            tag.putString("reason", reason);
            if (fault != null) tag.putLong("fault", fault.asLong());
            if (heat != null && heat.sampled()) tag.putString("temperature", heat.label());
        }
        return tag;
    }

    private void writePositions(CompoundTag tag) {
        if (dimension != null) tag.putString("dimension", dimension.location().toString());
        devices.forEach((role, pos) -> tag.putLong(role, pos.asLong()));
    }

    private CompoundTag write() {
        var tag = new CompoundTag();
        writePositions(tag);
        tag.put("binding", ResearchSampleBinding.CODEC.encodeStart(NbtOps.INSTANCE, binding).result().orElseThrow());
        tag.putUUID("session", session);
        if (water()) tag.putInt("water", delivered);
        else if (rotation != null) {
            tag.putString("rotation", rotation.name());
            heat.write(tag);
        }
        return tag;
    }

    private static FieldMeasurement read(CompoundTag tag) {
        var binding = ResearchSampleBinding.CODEC.parse(NbtOps.INSTANCE, tag.get("binding")).result().orElseThrow();
        var trial = new FieldMeasurement(binding);
        trial.session = tag.getUUID("session");
        if (tag.contains("dimension")) {
            trial.dimension = ResourceKey.create(Registries.DIMENSION, new ResourceLocation(tag.getString("dimension")));
            for (String role : trial.roles())
                if (tag.contains(role, Tag.TAG_LONG)) trial.devices.put(role, BlockPos.of(tag.getLong(role)));
        }
        if (trial.water()) trial.delivered = tag.getInt("water");
        else if (tag.contains("rotation")) {
            trial.rotation = Rotation.valueOf(tag.getString("rotation"));
            trial.heat.read(tag);
        }
        return trial;
    }

    FieldMeasurement forTeam(UUID team) {
        var copy = write();
        var next = new ResearchSampleBinding(team, binding.run(), binding.requirement(), binding.experiment());
        copy.put("binding", ResearchSampleBinding.CODEC.encodeStart(NbtOps.INSTANCE, next).result().orElseThrow());
        copy.putUUID("session", UUID.randomUUID());
        return read(copy);
    }
}
