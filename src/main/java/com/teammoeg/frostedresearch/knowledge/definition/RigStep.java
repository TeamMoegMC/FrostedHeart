package com.teammoeg.frostedresearch.knowledge.definition;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import java.util.List;

/** An operation on named positions in the layout. IDs identify work within one batch. */
public sealed interface RigStep {
    String id();
    String device();
    List<String> positions();
    Kind kind();


    /** Expected staff time with all supplies available; physical operators use actual output. */
    default long staffedTicks() {
        if (this instanceof Pump p) return ((long)p.target * p.rate + 999) / 1000;
        if (this instanceof Fire fire) return fire.firing.ticks();
        throw new IllegalStateException("Blast trial duration depends on the selected shell");
    }
    enum Kind { PUMP, FIRE, BLAST_TRIAL, STEAM, STEAM_HEAT, REDSTONE }

    /** The three successive lamp tests. The public reference drawings also specify the staffed layout. */
    record Redstone(String id, List<Integer> deadlines) implements RigStep {
        public Redstone { deadlines = List.copyOf(deadlines); }
        static final Codec<Redstone> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(Redstone::id),
                Codec.intRange(1, 100).listOf().fieldOf("deadlines").forGetter(Redstone::deadlines))
                .apply(i, Redstone::new));
        public String device() { return "lamp"; }
        public List<String> positions() { return List.of(); }
        public Kind kind() { return Kind.REDSTONE; }
        public long staffedTicks() { return 10 * 20; }
    }

    /** Volumes use millibuckets and rates use effective staffed ticks per bucket. */
    record Pump(String id, String device, String crank, String cog, String inputPipe, String outputPipe,
                String from, String to, int target, int rate) implements RigStep {
        Pump(String id, String device, String crank, String from, String to, int target, int rate) {
            this(id, device, crank, "cog", "input_pipe", "output_pipe", from, to, target, rate);
        }

        static final Codec<Pump> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(Pump::id), Codec.STRING.fieldOf("pump").forGetter(Pump::device),
                Codec.STRING.fieldOf("crank").forGetter(Pump::crank),
                Codec.STRING.optionalFieldOf("cog", "cog").forGetter(Pump::cog),
                Codec.STRING.optionalFieldOf("input_pipe", "input_pipe").forGetter(Pump::inputPipe),
                Codec.STRING.optionalFieldOf("output_pipe", "output_pipe").forGetter(Pump::outputPipe),
                Codec.STRING.fieldOf("from").forGetter(Pump::from),
                Codec.STRING.fieldOf("to").forGetter(Pump::to), Codec.intRange(1, 1_000_000).fieldOf("target_mb").forGetter(Pump::target),
                Codec.intRange(1, 1_000_000).fieldOf("researcher_ticks_per_bucket").forGetter(Pump::rate)).apply(i, Pump::new));
        public List<String> positions() { return List.of(device, crank, cog, inputPipe, outputPipe, from, to); }
        public Kind kind() { return Kind.PUMP; }
    }

    /** Controlled firing reuses the physical oven recipe, temperature and fueled duration. */
    record Fire(String id, String device, ProjectRequirement.Firing firing) implements RigStep {
        static final Codec<Fire> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(Fire::id), Codec.STRING.fieldOf("furnace").forGetter(Fire::device),
                ProjectRequirement.Firing.CODEC.fieldOf("firing").forGetter(Fire::firing)).apply(i, Fire::new));
        public List<String> positions() { return List.of(device); }
        public Kind kind() { return Kind.FIRE; }
    }

    /** A real running engine is the only completion signal, regardless of operator. */
    record Steam(String id) implements RigStep {
        static final Codec<Steam> CODEC = Codec.STRING.fieldOf("id").xmap(Steam::new, Steam::id).codec();
        public String device() { return "engine"; }
        public List<String> positions() { return List.of("engine", "wheel", "boiler", "burner"); }
        public Kind kind() { return Kind.STEAM; }
        public long staffedTicks() { return 1; }
    }

    /** One physical line with a valve on the heated inlet and a sensor above the outlet. */
    record SteamHeat(String id) implements RigStep {
        static final Codec<SteamHeat> CODEC = Codec.STRING.fieldOf("id").xmap(SteamHeat::new, SteamHeat::id).codec();
        public String device() { return "inlet"; }
        public List<String> positions() {
            return List.of("burner", "boiler", "fire", "inlet", "pipe1", "pipe2", "pipe3", "pipe4", "outlet", "sensor");
        }
        public Kind kind() { return Kind.STEAM_HEAT; }
        public long staffedTicks() { return 300; }
    }

    /** One charge in the current team's eligible blast-furnace prototype. */
    record BlastTrial(String id, String device) implements RigStep {
        static final Codec<BlastTrial> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(BlastTrial::id),
                Codec.STRING.fieldOf("furnace").forGetter(BlastTrial::device)).apply(i, BlastTrial::new));
        public List<String> positions() { return List.of(device); }
        public Kind kind() { return Kind.BLAST_TRIAL; }
    }

    Codec<RigStep> CODEC = KnowledgeKey.enumCodec(Kind.class).dispatch("type", RigStep::kind,
            kind -> switch (kind) {
                case PUMP -> Pump.CODEC;
                case FIRE -> Fire.CODEC;
                case BLAST_TRIAL -> BlastTrial.CODEC;
                case STEAM -> Steam.CODEC;
                case STEAM_HEAT -> SteamHeat.CODEC;
                case REDSTONE -> Redstone.CODEC;
            });
}
