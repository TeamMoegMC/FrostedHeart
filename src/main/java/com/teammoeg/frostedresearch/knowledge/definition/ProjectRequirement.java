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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.definition;

import com.teammoeg.frostedresearch.gui.drawdesk.game.GenerateInfo;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.frostedresearch.knowledge.link.FieldCondition;
import com.teammoeg.frostedresearch.knowledge.link.LinkRule;
import com.teammoeg.frostedresearch.knowledge.link.SlotPattern;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.ObservationFields;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/**
 * 研究项目的一项需求；id 在项目内唯一，作为进度身份。证据复用联络规则的槽位与跨条件语言；实验在实验台上进行。
 * 演算可以写理论推导人力 {@code labor}，由城镇研究所的研究员完成；实验改用场地中的 {@code researchers}（实验操作岗位），
 * 旧定义里实验的 {@code labor} 在读取时舍去。
 * One project requirement; its id is the progress identity. Evidence reuses the link slot and cross-condition language;
 * experiments run on an experiment table. Calculations may ask for theory {@code labor} from town researchers;
 * experiments ask for {@code researchers} in their space instead, and an old experiment's {@code labor} is dropped.
 */
public record ProjectRequirement(String id, Type type, String title, int level, int count,
                                 List<LinkRule.Slot> inputs, List<LinkRule.CrossCondition> conditions,
                                 List<Distinct> distinct, int duration, List<Material> materials, Space space,
                                 Optional<Sample> sample, Optional<ResourceLocation> game,
                                 Optional<ObservationTask> observation, List<Result> results, Optional<Labor> labor, Optional<Measurement> measurement, Optional<Apparatus> apparatus) {
    public ProjectRequirement(String id, Type type, String title, int level, int count,
                                 List<LinkRule.Slot> inputs, List<LinkRule.CrossCondition> conditions,
                                 List<Distinct> distinct, int duration, List<Material> materials, Space space,
                                 Optional<Sample> sample, Optional<ResourceLocation> game,
                                 Optional<ObservationTask> observation, List<Result> results, Optional<Labor> labor, Optional<Measurement> measurement) {
        this(id, type, title, level, count, inputs, conditions, distinct, duration, materials, space, sample, game,
                observation, results, labor, measurement, Optional.empty());
    }

    public enum Type {EVIDENCE, CALCULATION, EXPERIMENT, SAMPLE, MINIGAME, OBSERVATION}

    public static final int MAX_EVIDENCE_SLOTS = 8;
    public static final int MAX_EVIDENCE_CONDITIONS = 10;
    public static final int MAX_CALCULATION_LEVEL = GenerateInfo.MAX_LEVEL;
    public static final int MAX_CALCULATION_COUNT = 16;
    /** Experiment table material slots. */
    /**
     * Materials and products an experiment lists, and the benches it may ask for at most.
     */
    public static final int MAX_MATERIALS = 16, MAX_PRODUCTS = 16, MAX_BENCHES = 32;
    /**
     * The experiment bench, which the space counts on its own rather than as a block.
     */
    public static final ResourceLocation EXPERIMENT_BENCH = new ResourceLocation("frostedresearch", "experiment_bench");
    public static final int MIN_DURATION = 20;
    public static final int MAX_DURATION = 72_000;
    /** Largest room the experiment table scans, in passable blocks. */
    public static final int MAX_VOLUME = 4096;
    public static final int MAX_SPACE_BLOCKS = 8;
    public static final int MAX_SPACE_ENTITIES = 4;
    /**
     * Site box side and height limits; the side is odd so the table sits in the middle.
     */
    public static final int MIN_SITE_SIZE = 5, MAX_SITE_SIZE = 15, MIN_SITE_HEIGHT = 5, MAX_SITE_HEIGHT = 12;
    /**
     * Tallest room an enclosed site may ask about, the world's full height.
     */
    public static final int MAX_ROOM_HEIGHT = 384;
    /**
     * Share of passable cells a site needs when the definition does not say.
     */
    public static final double DEFAULT_OPENNESS = 0.5;
    public static final int MAX_RESEARCHERS = 8;
    /**
     * Longest requirement id; the experiment table's packets carry it.
     */
    public static final int MAX_ID_LENGTH = 64;
    public static final int MAX_LABOR_WORKERS = 32;
    public static final int MAX_LABOR_DAYS = 100;
    /** Highest resident education level. */
    public static final int MAX_EDUCATION = 5;
    public static final int MAX_LABOR_ITEMS = 4;

    /** The fixed cells of a research rig, rotated as a unit around the experiment table. */
    public record Placement(String role, net.minecraft.core.BlockPos offset, ResourceLocation item, BlockState state) {
        public static final Codec<Placement> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("role").forGetter(Placement::role),
                net.minecraft.core.BlockPos.CODEC.fieldOf("offset").forGetter(Placement::offset),
                ResourceLocation.CODEC.fieldOf("item").forGetter(Placement::item),
                BlockState.CODEC.fieldOf("state").forGetter(Placement::state)).apply(i, Placement::new));
    }

    /** A controlled firing uses the same recipe, temperature and fueled ticks as the physical furnace. */
    public record Firing(ResourceLocation recipe, int temperature, int ticks) {
        static final Codec<Firing> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("recipe").forGetter(Firing::recipe),
                Codec.intRange(400, 1400).fieldOf("temperature").forGetter(Firing::temperature),
                Codec.intRange(1, 1728000).fieldOf("ticks").forGetter(Firing::ticks)).apply(i, Firing::new));
    }

    /** Optional warehouse input. Count is the maximum number of full buckets to charge to this run. */
    public record Supply(String waterBucketTo, int count) {
        static final Codec<Supply> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("water_bucket_to").forGetter(Supply::waterBucketTo),
                Codec.intRange(1, 1_000_000).fieldOf("count").forGetter(Supply::count)).apply(i, Supply::new));
    }

    public record Apparatus(List<Placement> placements, Optional<Firing> firing, List<RigStep> steps, Optional<Supply> supply) {
        public Apparatus { placements = List.copyOf(placements); steps = List.copyOf(steps); }
        public static final Codec<Apparatus> CODEC = RecordCodecBuilder.create(i -> i.group(
                Placement.CODEC.listOf().fieldOf("placements").forGetter(Apparatus::placements),
                KnowledgeKey.strictOptionalField(Firing.CODEC, "firing").forGetter(Apparatus::firing),
                KnowledgeKey.strictOptionalField(RigStep.CODEC.listOf(), "steps").xmap(s -> s.orElse(List.of()),
                        (List<RigStep> s) -> s.isEmpty() ? Optional.empty() : Optional.of(s)).forGetter(Apparatus::steps),
                KnowledgeKey.strictOptionalField(Supply.CODEC, "supply").forGetter(Apparatus::supply)).apply(i, Apparatus::new));

        /** Translate existing formal definitions once at rig creation. */
        public List<RigStep> operations(Optional<Measurement> measurement) {
            if (!steps.isEmpty()) return steps;
            if (firing.isPresent()) return List.of(new RigStep.Fire("firing", "furnace", firing.get()));
            Measurement water = measurement.orElseThrow();
            return List.of(new RigStep.Pump("pumping", "pump", "crank", "source", "receiver", water.targetMb, water.researcherTicksPerBucket));
        }

        /** Expected duration of this configured layout, using the chosen shell for a blast trial. */
        public long staffedTicks(Optional<Measurement> measurement) {
            if (steps.size() == 1 && steps.get(0) instanceof RigStep.BlastTrial blast)
                return placements.stream().filter(part -> part.role().equals(blast.device()))
                        .map(Placement::state).map(BlockState::getBlock)
                        .filter(com.teammoeg.frostedresearch.knowledge.experiment.BlastTrialBlock.class::isInstance)
                        .map(com.teammoeg.frostedresearch.knowledge.experiment.BlastTrialBlock.class::cast)
                        .mapToLong(com.teammoeg.frostedresearch.knowledge.experiment.BlastTrialBlock::duration).findFirst().orElse(0);
            return operations(measurement).stream().mapToLong(RigStep::staffedTicks).sum();
        }

        /** Warehouse item chosen before preparation starts. */
        public Optional<ResourceLocation> blastPrototypeItem() {
            if (steps.size() != 1 || !(steps.get(0) instanceof RigStep.BlastTrial blast)) return Optional.empty();
            return placements.stream().filter(part -> part.role().equals(blast.device())).map(Placement::item).findFirst();
        }
    }



    /** Named workflows obtain their evidence through the batch that owns the devices. */
    public boolean requiresRigEvidence() { return apparatus.isPresent() && !apparatus.get().steps.isEmpty(); }

    /** Only researchers use a table layout for these tasks. Hand-built devices use notebook registration. */
    public boolean usesNotebook() {
        if (circuit().isPresent() || basinTrial().isPresent()) return true;
        if (measurement.isPresent()) return apparatus.map(layout -> layout.steps.size() <= 1).orElse(true);
        return apparatus.filter(layout -> layout.steps.size() == 1 && layout.steps.get(0) instanceof RigStep.SteamHeat).isPresent();
    }

    /** A basin trial runs on the registered machine without a researcher table layout. */
    public Optional<ResourceLocation> basinTrial() {
        return observation.filter(o -> o.teamCurrentRun()).flatMap(o -> o.experiment())
                .filter(com.teammoeg.frostedresearch.knowledge.experiment.BasinHeatTrial::supports);
    }

    /** The three logic questions have a shared record of lever changes. */
    public Optional<RigStep.Redstone> circuit() {
        return apparatus.filter(rig -> rig.steps.size() == 1).map(rig -> rig.steps.get(0))
                .filter(RigStep.Redstone.class::isInstance).map(RigStep.Redstone.class::cast);
    }

    /** Resolves the shell for a new blast trial. A started batch keeps its selected shell. */
    public Optional<ProjectRequirement> forExperimentPlanning(java.util.function.Predicate<KnowledgeKey> active) {
        var layout = apparatus.orElse(null);
        if (layout == null || layout.steps().size() != 1 || !(layout.steps().get(0) instanceof RigStep.BlastTrial blast))
            return Optional.of(this);
        var prototype = com.teammoeg.frostedresearch.knowledge.experiment.BlastTrialBlock.prototype(active);
        if (prototype == null) return Optional.empty();
        var placements = layout.placements().stream().map(part -> part.role().equals(blast.device())
                ? new Placement(part.role(), part.offset(), net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(prototype.asItem()),
                        prototype.defaultBlockState())
                : part).toList();
        var selected = new Apparatus(placements, layout.firing(), layout.steps(), layout.supply());
        return Optional.of(new ProjectRequirement(id, type, title, level, count, inputs, conditions, distinct, duration,
                materials, space, sample, game, observation, results, labor, measurement, Optional.of(selected)));
    }

    /** An unspecified calculation historically generated a four-number board. */
    private static int defaultLevel(Type type) {
        return type == Type.CALCULATION ? 4 : 0;
    }

    private record Extras(Optional<Labor> labor, Optional<Measurement> measurement, Optional<Apparatus> apparatus) {
        private static final MapCodec<Extras> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                KnowledgeKey.strictOptionalField(Labor.CODEC, "labor").forGetter(Extras::labor),
                KnowledgeKey.strictOptionalField(Measurement.CODEC, "measurement").forGetter(Extras::measurement),
                KnowledgeKey.strictOptionalField(Apparatus.CODEC, "apparatus").forGetter(Extras::apparatus)
        ).apply(i, Extras::new));
    }

    public static final Codec<ProjectRequirement> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("id").forGetter(ProjectRequirement::id),
            KnowledgeKey.enumCodec(Type.class).fieldOf("type").forGetter(ProjectRequirement::type),
            field(Codec.STRING, "title", "").forGetter(ProjectRequirement::title),
            KnowledgeKey.strictOptionalField(Codec.INT, "level").forGetter(r ->
                    r.level == defaultLevel(r.type) ? Optional.empty() : Optional.of(r.level)),
            field(Codec.INT, "count", 1).forGetter(ProjectRequirement::count),
            field(LinkRule.Slot.CODEC.listOf(), "inputs", List.of()).forGetter(ProjectRequirement::inputs),
            field(LinkRule.CrossCondition.CODEC.listOf(), "conditions", List.of()).forGetter(ProjectRequirement::conditions),
            field(Distinct.CODEC.listOf(), "distinct", List.of()).forGetter(ProjectRequirement::distinct),
            field(Codec.INT, "duration", 0).forGetter(ProjectRequirement::duration),
            field(Material.CODEC.listOf(), "materials", List.of()).forGetter(ProjectRequirement::materials),
            field(Space.CODEC, "space", Space.NONE).forGetter(ProjectRequirement::space),
            KnowledgeKey.strictOptionalField(Sample.CODEC, "sample").forGetter(ProjectRequirement::sample),
            KnowledgeKey.strictOptionalField(ResourceLocation.CODEC,"game").forGetter(ProjectRequirement::game),
            KnowledgeKey.strictOptionalField(ObservationTask.CODEC, "observation").forGetter(ProjectRequirement::observation),
            field(Result.LIST_CODEC, "result", List.of()).forGetter(ProjectRequirement::results),
            Extras.CODEC.forGetter(r -> new Extras(r.labor(), r.measurement(), r.apparatus()))
    ).apply(i, (id, type, title, level, count, inputs, conditions, distinct, duration, materials, space,
                sample, game, observation, results, extras) -> new ProjectRequirement(id, type, title, level.orElseGet(() -> defaultLevel(type)), count,
                inputs, conditions, distinct, duration, materials, space, sample, game, observation, results,
                extras.labor(), extras.measurement(), extras.apparatus())));

    /**
     * 列出的槽位在该字段上两两不同。 / The listed slots differ pairwise in this field.
     */
    public record Distinct(String field, List<String> slots) {
        public static final Codec<Distinct> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("field").forGetter(Distinct::field),
                Codec.STRING.listOf().fieldOf("slots").forGetter(Distinct::slots)
        ).apply(i, Distinct::new));

        public Distinct {
            slots = List.copyOf(slots);
        }
    }

    /**
     * 实验开始时一次投入的材料：物品或物品标签（两者都写时都要满足）。 / Material consumed when an experiment starts.
     */
    public record Material(Optional<ResourceLocation> item, Optional<ResourceLocation> tag, int count,
                           boolean returnOnComplete, Optional<String> toolAction) {
        public Material(Optional<ResourceLocation> item, Optional<ResourceLocation> tag, int count, boolean returnOnComplete) {
            this(item, tag, count, returnOnComplete, Optional.empty());
        }

        public Material(Optional<ResourceLocation> item, Optional<ResourceLocation> tag, int count) {
            this(item, tag, count, false);
        }

        public static final Codec<Material> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.optionalFieldOf("item").forGetter(Material::item),
                ResourceLocation.CODEC.optionalFieldOf("tag").forGetter(Material::tag),
                field(Codec.INT, "count", 1).forGetter(Material::count),
                field(Codec.BOOL, "return_on_complete", false).forGetter(Material::returnOnComplete),
                KnowledgeKey.strictOptionalField(Codec.STRING, "tool_action").forGetter(Material::toolAction)
        ).apply(i, Material::new));

        public boolean matches(ItemStack stack) {
            return !stack.isEmpty() && item.map(id -> id.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))).orElse(true)
                    && tag.map(id -> stack.is(TagKey.create(Registries.ITEM, id))).orElse(true)
                    && toolAction.map(action -> stack.canPerformAction(net.minecraftforge.common.ToolAction.get(action))).orElse(true);
        }
    }

    /**
     * 空间中需要的方块：方块或方块标签与数量。 / Blocks the experiment space must contain.
     */
    public record BlockCount(Optional<ResourceLocation> block, Optional<ResourceLocation> tag, int count) {
        public static final Codec<BlockCount> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.optionalFieldOf("block").forGetter(BlockCount::block),
                ResourceLocation.CODEC.optionalFieldOf("tag").forGetter(BlockCount::tag),
                field(Codec.INT, "count", 1).forGetter(BlockCount::count)
        ).apply(i, BlockCount::new));

        public boolean matches(BlockState state) {
            return block.map(id -> id.equals(ForgeRegistries.BLOCKS.getKey(state.getBlock()))).orElse(true)
                    && tag.map(id -> state.is(TagKey.create(Registries.BLOCK, id))).orElse(true);
        }
    }

    /**
     * 实验场地方框：以实验台为中心的正方形，边长为奇数，底面是实验台脚下那一层，高度从实验台所在层向上数。
     * The experiment site box: a square centred on the table with an odd side, standing on the layer under the table
     * and reaching {@code height} layers up from the table's own layer.
     */
    public record Site(int size, int height) {
        public static final Site DEFAULT = new Site(MIN_SITE_SIZE, MIN_SITE_HEIGHT);
        public static final Codec<Site> CODEC = RecordCodecBuilder.create(i -> i.group(
                field(Codec.INT, "size", MIN_SITE_SIZE).forGetter(Site::size),
                field(Codec.INT, "height", MIN_SITE_HEIGHT).forGetter(Site::height)
        ).apply(i, Site::new));

        /**
         * Floor cells under the box.
         */
        public int area() {
            return size * size;
        }

        /**
         * Cells from the table to the box edge.
         */
        public int radius() {
            return size / 2;
        }
    }

    /**
     * 场地对天空的要求：不限、封闭房间或露天。 / What the site must be to the sky: anything, an enclosed room or open air.
     */
    public enum Exposure {ANY, ENCLOSED, OPEN_AIR}

    /**
     * 封闭场地所在房间的上限：地面面积、高度与可通行格体积。 / Limits on the room around an enclosed site.
     */
    public record Room(int maxArea, int maxHeight, int minVolume, int maxVolume) {
        public static final Room ANY = new Room(MAX_VOLUME, MAX_ROOM_HEIGHT, 1, MAX_VOLUME);
        public static final Codec<Room> CODEC = RecordCodecBuilder.create(i -> i.group(
                field(Codec.INT, "max_area", MAX_VOLUME).forGetter(Room::maxArea),
                field(Codec.INT, "max_height", MAX_ROOM_HEIGHT).forGetter(Room::maxHeight),
                field(Codec.INT, "min_volume", 1).forGetter(Room::minVolume),
                field(Codec.INT, "max_volume", MAX_VOLUME).forGetter(Room::maxVolume)
        ).apply(i, Room::new));
    }

    /**
     * 闭区间；缺省一端表示该端不限。 / A closed range; a missing end is unbounded.
     */
    public record Bounds(Optional<Double> min, Optional<Double> max) {
        public static final Bounds ANY = new Bounds(Optional.empty(), Optional.empty());
        public static final Codec<Bounds> CODEC = RecordCodecBuilder.create(i -> i.group(
                KnowledgeKey.strictOptionalField(Codec.DOUBLE, "min").forGetter(Bounds::min),
                KnowledgeKey.strictOptionalField(Codec.DOUBLE, "max").forGetter(Bounds::max)
        ).apply(i, Bounds::new));

        public boolean any() {
            return min.isEmpty() && max.isEmpty();
        }

        public boolean contains(double value) {
            return Double.isFinite(value) && min.map(m -> value >= m).orElse(true) && max.map(m -> value <= m).orElse(true);
        }

        private Bounds or(Bounds fallback) {
            return new Bounds(min.or(fallback::min), max.or(fallback::max));
        }
    }

    /**
     * 场地内需要的生物：实体类型或实体类型标签与数量。 / Living entities the site must hold.
     */
    public record EntityCount(Optional<ResourceLocation> entity, Optional<ResourceLocation> tag, int count) {
        public static final Codec<EntityCount> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.optionalFieldOf("entity").forGetter(EntityCount::entity),
                ResourceLocation.CODEC.optionalFieldOf("tag").forGetter(EntityCount::tag),
                field(Codec.INT, "count", 1).forGetter(EntityCount::count)
        ).apply(i, EntityCount::new));

        public boolean matches(net.minecraft.world.entity.EntityType<?> type) {
            return entity.map(id -> id.equals(ForgeRegistries.ENTITY_TYPES.getKey(type))).orElse(true)
                    && tag.map(id -> type.is(TagKey.create(Registries.ENTITY_TYPE, id))).orElse(true);
        }
    }

    /**
     * 实验操作岗位：需要研究所安排的研究员人数与最低教育等级。研究员在上工时间进入场地。
     * The experiment post: how many institute researchers of at least {@code education} must work at the site.
     */
    public record Researchers(int count, int education) {
        public static final Codec<Researchers> CODEC = RecordCodecBuilder.create(i -> i.group(
                field(Codec.INT, "count", 1).forGetter(Researchers::count),
                field(Codec.INT, "education", 0).forGetter(Researchers::education)
        ).apply(i, Researchers::new));
    }

    /**
     * 实验空间。写了 {@code site} 时，以实验台为中心的方框必须地面平整、足够空旷（基本需求），其余条件是特殊需求；
     * 没写场地时温度、光照、群系和海拔在实验台处读取。省略整个对象表示不要求空间。
     * <p>
     * 旧格式（{@code enclosed}、{@code min_volume}、{@code max_volume}、{@code min_temperature}、
     * {@code max_temperature}，以及没写场地的 {@code blocks}）照常读取：封闭或方块要求补上默认 5×5×5 场地。
     * <p>
     * The experiment space. With a {@code site}, the box centred on the table must have a sturdy floor and enough
     * passable room (the base requirements); everything else is a special requirement. Without a site, temperature,
     * light, biome and altitude are read at the table. Omitting the object requires no space. The old format still
     * decodes; an enclosed room or a block list without a site gets the default 5×5×5 site.
     */
    public record Space(Optional<Site> site, double minOpenness, Exposure exposure, Room room, Bounds temperature,
                        List<String> biomes, Bounds altitude, Bounds light, List<BlockCount> blocks,
                        List<EntityCount> entities, Optional<Researchers> researchers) {
        public static final Space NONE = new Space(Optional.empty(), DEFAULT_OPENNESS, Exposure.ANY, Room.ANY, Bounds.ANY,
                List.of(), Bounds.ANY, Bounds.ANY, List.of(), List.of(), Optional.empty());

        /**
         * Every key as written, new and old, before the old format is translated.
         */
        private record Written(Optional<Site> site, Optional<Double> minOpenness, Optional<Exposure> exposure,
                               Optional<Room> room, Optional<Bounds> temperature, Optional<List<String>> biomes,
                               Optional<Bounds> altitude, Optional<Bounds> light, Optional<List<BlockCount>> blocks,
                               Optional<List<EntityCount>> entities, Optional<Researchers> researchers,
                               Optional<Boolean> enclosed, Optional<Integer> minVolume, Optional<Integer> maxVolume,
                               Optional<Double> minTemperature, Optional<Double> maxTemperature) {
            private static final Codec<Written> CODEC = RecordCodecBuilder.create(i -> i.group(
                    KnowledgeKey.strictOptionalField(Site.CODEC, "site").forGetter(Written::site),
                    KnowledgeKey.strictOptionalField(Codec.DOUBLE, "min_openness").forGetter(Written::minOpenness),
                    KnowledgeKey.strictOptionalField(KnowledgeKey.enumCodec(Exposure.class), "exposure").forGetter(Written::exposure),
                    KnowledgeKey.strictOptionalField(Room.CODEC, "room").forGetter(Written::room),
                    KnowledgeKey.strictOptionalField(Bounds.CODEC, "temperature").forGetter(Written::temperature),
                    KnowledgeKey.strictOptionalField(Codec.STRING.listOf(), "biomes").forGetter(Written::biomes),
                    KnowledgeKey.strictOptionalField(Bounds.CODEC, "altitude").forGetter(Written::altitude),
                    KnowledgeKey.strictOptionalField(Bounds.CODEC, "light").forGetter(Written::light),
                    KnowledgeKey.strictOptionalField(BlockCount.CODEC.listOf(), "blocks").forGetter(Written::blocks),
                    KnowledgeKey.strictOptionalField(EntityCount.CODEC.listOf(), "entities").forGetter(Written::entities),
                    KnowledgeKey.strictOptionalField(Researchers.CODEC, "researchers").forGetter(Written::researchers),
                    KnowledgeKey.strictOptionalField(Codec.BOOL, "enclosed").forGetter(Written::enclosed),
                    KnowledgeKey.strictOptionalField(Codec.INT, "min_volume").forGetter(Written::minVolume),
                    KnowledgeKey.strictOptionalField(Codec.INT, "max_volume").forGetter(Written::maxVolume),
                    KnowledgeKey.strictOptionalField(Codec.DOUBLE, "min_temperature").forGetter(Written::minTemperature),
                    KnowledgeKey.strictOptionalField(Codec.DOUBLE, "max_temperature").forGetter(Written::maxTemperature)
            ).apply(i, Written::new));

            private boolean legacy() {
                return enclosed.isPresent() || minVolume.isPresent() || maxVolume.isPresent() || minTemperature.isPresent()
                        || maxTemperature.isPresent() || blocks.filter(list -> !list.isEmpty()).isPresent() && site.isEmpty() && exposure.isEmpty();
            }

            private Space read() {
                Bounds temperatureRange = temperature.orElse(Bounds.ANY);
                if (!legacy())
                    return new Space(site, minOpenness.orElse(DEFAULT_OPENNESS), exposure.orElse(Exposure.ANY), room.orElse(Room.ANY),
                            temperatureRange, biomes.orElse(List.of()), altitude.orElse(Bounds.ANY), light.orElse(Bounds.ANY),
                            blocks.orElse(List.of()), entities.orElse(List.of()), researchers);
                // The old codec defaulted to an enclosed room; its block counts and volume both belonged to that room.
                Exposure legacyExposure = exposure.orElse(enclosed.orElse(true) ? Exposure.ENCLOSED : Exposure.ANY);
                List<BlockCount> legacyBlocks = blocks.orElse(List.of());
                Optional<Site> legacySite = site.or(() -> legacyExposure != Exposure.ANY || !legacyBlocks.isEmpty()
                        ? Optional.of(Site.DEFAULT) : Optional.empty());
                Room legacyRoom = room.orElse(legacyExposure == Exposure.ENCLOSED
                        ? new Room(MAX_VOLUME, MAX_ROOM_HEIGHT, minVolume.orElse(1), maxVolume.orElse(MAX_VOLUME)) : Room.ANY);
                com.teammoeg.frostedresearch.FRMain.LOGGER.warn("experiment space uses the old format; read as site {}, exposure {}",
                        legacySite.map(Site::size).map(Object::toString).orElse("none"), legacyExposure);
                return new Space(legacySite, minOpenness.orElse(DEFAULT_OPENNESS), legacyExposure, legacyRoom,
                        temperatureRange.or(new Bounds(minTemperature, maxTemperature)), biomes.orElse(List.of()),
                        altitude.orElse(Bounds.ANY), light.orElse(Bounds.ANY), legacyBlocks, entities.orElse(List.of()), researchers);
            }

            private static Written of(Space space) {
                return new Written(space.site(), space.minOpenness() == DEFAULT_OPENNESS ? Optional.empty() : Optional.of(space.minOpenness()),
                        space.exposure() == Exposure.ANY ? Optional.empty() : Optional.of(space.exposure()),
                        space.room().equals(Room.ANY) ? Optional.empty() : Optional.of(space.room()),
                        space.temperature().any() ? Optional.empty() : Optional.of(space.temperature()),
                        space.biomes().isEmpty() ? Optional.empty() : Optional.of(space.biomes()),
                        space.altitude().any() ? Optional.empty() : Optional.of(space.altitude()),
                        space.light().any() ? Optional.empty() : Optional.of(space.light()),
                        space.blocks().isEmpty() ? Optional.empty() : Optional.of(space.blocks()),
                        space.entities().isEmpty() ? Optional.empty() : Optional.of(space.entities()), space.researchers(),
                        Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
            }
        }

        public static final Codec<Space> CODEC = Written.CODEC.xmap(Written::read, Written::of);

        public Space {
            biomes = List.copyOf(biomes);
            blocks = List.copyOf(blocks);
            entities = List.copyOf(entities);
        }

        /**
         * A site box centred on the table, with its default for spaces that only read the weather.
         */
        public static Space site(Site site, Exposure exposure, List<BlockCount> blocks) {
            return new Space(Optional.of(site), DEFAULT_OPENNESS, exposure, Room.ANY, Bounds.ANY, List.of(), Bounds.ANY,
                    Bounds.ANY, blocks, List.of(), Optional.empty());
        }

        public Space withSite(Site site) {
            return new Space(Optional.of(site), minOpenness, exposure, room, temperature, biomes, altitude, light, blocks, entities, researchers);
        }

        public Space withRoom(Room room) {
            return new Space(site, minOpenness, exposure, room, temperature, biomes, altitude, light, blocks, entities, researchers);
        }

        public Space withTemperature(Bounds temperature) {
            return new Space(site, minOpenness, exposure, room, temperature, biomes, altitude, light, blocks, entities, researchers);
        }

        public Space withResearchers(Researchers researchers) {
            return new Space(site, minOpenness, exposure, room, temperature, biomes, altitude, light, blocks, entities, Optional.of(researchers));
        }

        /**
         * Whether any condition must be read in the world.
         */
        public boolean any() {
            return !equals(NONE);
        }

        /**
         * Whether the biome holder matches one of the listed ids or {@code #tags}; an empty list matches every biome.
         */
        public boolean biomeMatches(net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome) {
            if (biomes.isEmpty()) return true;
            for (String entry : biomes) {
                ResourceLocation id = ResourceLocation.tryParse(entry.startsWith("#") ? entry.substring(1) : entry);
                if (id == null) continue;
                if (entry.startsWith("#") ? biome.is(TagKey.create(Registries.BIOME, id)) : biome.is(id)) return true;
            }
            return false;
        }
    }

    public record ObservationTask(KnowledgeCondition condition, Optional<ResourceLocation> experiment,
                                  boolean teamCurrentRun, boolean acceptRecorded) {
        public static final Codec<ObservationTask> CODEC=RecordCodecBuilder.create(i -> i.group(
            KnowledgeCondition.CODEC.fieldOf("condition").forGetter(ObservationTask::condition),
            KnowledgeKey.strictOptionalField(ResourceLocation.CODEC,"experiment").forGetter(ObservationTask::experiment),
            field(Codec.BOOL,"team_current_run",false).forGetter(ObservationTask::teamCurrentRun),
            field(Codec.BOOL, "accept_recorded", false).forGetter(ObservationTask::acceptRecorded)
        ).apply(i,ObservationTask::new));
    }
    public ProjectRequirement(String id,Type type,String title,int level,int count,List<LinkRule.Slot> inputs,
            List<LinkRule.CrossCondition> conditions,List<Distinct> distinct,int duration,List<Material> materials,Space space,Optional<Sample> sample) {
        this(id,type,title,level,count,inputs,conditions,distinct,duration,materials,space,sample,Optional.empty(),Optional.empty());
    }
    public record Result(ResourceLocation item, int count) {
        public static final Codec<Result> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("item").forGetter(Result::item),
                field(Codec.INT, "count", 1).forGetter(Result::count)
        ).apply(i, Result::new));
        /**
         * One product as an object, or several as a list; one product is written back as an object.
         */
        public static final Codec<List<Result>> LIST_CODEC = Codec.either(CODEC, CODEC.listOf()).xmap(
                either -> either.map(List::of, list -> list),
                list -> list.size() == 1 ? com.mojang.datafixers.util.Either.left(list.get(0)) : com.mojang.datafixers.util.Either.right(list));

        public ItemStack stack() {
            return new ItemStack(ForgeRegistries.ITEMS.getValue(item), count);
        }
    }

    public ProjectRequirement(String id, Type type, String title, int level, int count, List<LinkRule.Slot> inputs,
            List<LinkRule.CrossCondition> conditions, List<Distinct> distinct, int duration, List<Material> materials,
                              Space space, Optional<Sample> sample, Optional<ResourceLocation> game, Optional<ObservationTask> observation) {
        this(id, type, title, level, count, inputs, conditions, distinct, duration, materials, space, sample, game, observation, List.of());
    }

    public ProjectRequirement(String id, Type type, String title, int level, int count,
                              List<LinkRule.Slot> inputs, List<LinkRule.CrossCondition> conditions, List<Distinct> distinct,
            int duration, List<Material> materials, Space space, Optional<Sample> sample,
                              Optional<ResourceLocation> game, Optional<ObservationTask> observation, List<Result> results) {
        this(id, type, title, level, count, inputs, conditions, distinct, duration, materials, space,
                sample, game, observation, results, Optional.empty());
    }

    /** Amount actually delivered to the experiment receiver by a powered pump, in millibuckets. */
    public record Measurement(Type type, int targetMb, int researcherTicksPerBucket) {
        public Measurement(Type type, int targetMb) { this(type, targetMb, 0); }
        public enum Type { PUMP_DELIVERY }

        public static final Codec<Measurement> CODEC = RecordCodecBuilder.create(i -> i.group(
                KnowledgeKey.enumCodec(Type.class).fieldOf("type").forGetter(Measurement::type),
                Codec.intRange(1, 1_000_000).fieldOf("target_mb").forGetter(Measurement::targetMb),
                Codec.intRange(1, 1_000_000).optionalFieldOf("researcher_ticks_per_bucket", 0).forGetter(Measurement::researcherTicksPerBucket)
        ).apply(i, Measurement::new));
    }

    public ProjectRequirement(String id, Type type, String title, int level, int count, List<LinkRule.Slot> inputs,
                              List<LinkRule.CrossCondition> conditions, List<Distinct> distinct, int duration,
                              List<Material> materials, Space space, Optional<Sample> sample, Optional<ResourceLocation> game,
                              Optional<ObservationTask> observation, List<Result> results, Optional<Labor> labor) {
        this(id, type, title, level, count, inputs, conditions, distinct, duration, materials, space,
                sample, game, observation, results, labor, Optional.empty());
    }

    public record Sample(ResourceLocation experiment, ResourceLocation item) {
        public static final Codec<Sample> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("experiment").forGetter(Sample::experiment),
            ResourceLocation.CODEC.fieldOf("item").forGetter(Sample::item)
        ).apply(i, Sample::new));
    }
    public ProjectRequirement(String id, Type type, String title, int level, int count, List<LinkRule.Slot> inputs,
            List<LinkRule.CrossCondition> conditions, List<Distinct> distinct, int duration, List<Material> materials, Space space) {
        this(id, type, title, level, count, inputs, conditions, distinct, duration, materials, space, Optional.empty());
    }
    public static ProjectRequirement sample(String id, String title, ResourceLocation experiment, ResourceLocation item) {
        return new ProjectRequirement(id, Type.SAMPLE, title, 0, 1, List.of(), List.of(), List.of(), 0, List.of(), Space.NONE, Optional.of(new Sample(experiment, item)));
    }

    /**
     * 人力协作：每天至多投入 {@code workers} 名标准研究员，教育等级不低于 {@code education}；一份协作需要
     * {@code workers × days} 人·天，物品按投入比例每天从城镇仓库扣除。{@code required} 为假时每份协作抵一次玩家的演算或实验，
     * 为真时玩家的次数与协作都要完成。
     * Labor from town researchers. Each day at most {@code workers} standard researchers of at least {@code education}
     * work on it; one share takes {@code workers × days} worker-days and the daily {@code items} are drawn from the town
     * warehouse in proportion to the labor given. When not {@code required} each share stands in for one of the
     * player's games or experiments; when required both the player's count and one share must be done.
     */
    public record Labor(boolean required, int workers, int days, int education, List<Material> items) {
        public static final Codec<Labor> CODEC = RecordCodecBuilder.create(i -> i.group(
                field(Codec.BOOL, "required", false).forGetter(Labor::required),
                field(Codec.INT, "workers", 1).forGetter(Labor::workers),
                field(Codec.INT, "days", 1).forGetter(Labor::days),
                field(Codec.INT, "education", 0).forGetter(Labor::education),
                field(Material.CODEC.listOf(), "items", List.of()).forGetter(Labor::items)
        ).apply(i, Labor::new));

        public Labor {
            items = List.copyOf(items);
        }

        /** Worker-days one share of this labor takes. */
        public double share() {
            return (double) workers * days;
        }
    }

    public ProjectRequirement {
        if (measurement.isEmpty() && apparatus.isPresent() && !apparatus.get().steps.isEmpty()) {
            var steps = apparatus.get().steps;
            if (steps.get(steps.size() - 1) instanceof RigStep.Pump end)
                measurement = Optional.of(new Measurement(Measurement.Type.PUMP_DELIVERY, end.target(), end.rate()));
        }
        inputs = List.copyOf(inputs);
        conditions = List.copyOf(conditions);
        distinct = List.copyOf(distinct);
        materials = List.copyOf(materials);
        results = results == null ? List.of() : List.copyOf(results);
        labor = labor == null ? Optional.empty() : labor;
        space = space == null ? Space.NONE : space;
        if (type == Type.EXPERIMENT && labor.isPresent()) {
            // Experiments are worked at the table by researchers on an experiment post, not by pooled worker-days.
            com.teammoeg.frostedresearch.FRMain.LOGGER.warn("experiment {} lists labor, which experiments no longer take; use space.researchers", id);
            labor = Optional.empty();
        }
        if (type == Type.EXPERIMENT && count > 0 && space.site().isEmpty() && (!materials.isEmpty() || !results.isEmpty())) {
            // Materials and products stand on experiment benches, and benches only count inside a site.
            com.teammoeg.frostedresearch.FRMain.LOGGER.warn("experiment {} has materials or products but no site; it gets the default {}x{}x{} site",
                    id, Site.DEFAULT.size(), Site.DEFAULT.size(), Site.DEFAULT.height());
            space = space.withSite(Site.DEFAULT);
        }
    }

    public static ProjectRequirement calculation(String id, String title, int level, int count) {
        return new ProjectRequirement(id, Type.CALCULATION, title, level, count, List.of(), List.of(), List.of(), 0, List.of(), Space.NONE, Optional.empty());
    }

    public static ProjectRequirement evidence(String id, String title, List<LinkRule.Slot> inputs,
                                              List<LinkRule.CrossCondition> conditions, List<Distinct> distinct) {
        return new ProjectRequirement(id, Type.EVIDENCE, title, 0, 1, inputs, conditions, distinct, 0, List.of(), Space.NONE, Optional.empty());
    }

    public static ProjectRequirement experiment(String id, String title, int count, int duration, List<Material> materials, Space space) {
        return new ProjectRequirement(id, Type.EXPERIMENT, title, 0, count, List.of(), List.of(), List.of(), duration, materials, space, Optional.empty());
    }

    /** The same requirement asking for this labor. */
    public ProjectRequirement withLabor(Labor labor) {
        return new ProjectRequirement(id, type, title, level, count, inputs, conditions, distinct, duration, materials, space,
                sample, game, observation, results, Optional.of(labor), measurement, apparatus);
    }

    /**
     * The same experiment making these products.
     */
    public ProjectRequirement withResults(List<Result> results) {
        return new ProjectRequirement(id, type, title, level, count, inputs, conditions, distinct, duration, materials, space,
                sample, game, observation, results, labor, measurement, apparatus);
    }

    /** Whether residents must also work on this requirement. */
    public boolean laborRequired() {
        return labor.map(Labor::required).orElse(false);
    }

    /**
     * An optional field whose present value must decode, so an authoring mistake is reported instead of defaulted.
     */
    static <A> MapCodec<A> field(Codec<A> codec, String name, A fallback) {
        return KnowledgeKey.strictOptionalField(codec, name).xmap(value -> value.orElse(fallback), Optional::of);
    }

    /**
     * Evidence slots and conditions, with each distinct group expanded into pairwise inequality.
     */
    public SlotPattern pattern() {
        List<LinkRule.CrossCondition> all = new ArrayList<>(conditions);
        for (Distinct group : distinct)
            for (int a = 0; a < group.slots().size(); a++)
                for (int b = a + 1; b < group.slots().size(); b++)
                    all.add(new LinkRule.CrossCondition(LinkRule.CrossCondition.Kind.COMPARE, group.slots().get(a), group.field(),
                            group.slots().get(b), "", FieldCondition.Operator.NE, Optional.empty()));
        return new SlotPattern(inputs, all);
    }

    public void validate(List<String> errors) {
        if (id.isBlank()) errors.add("Requirement id must not be blank");
        if (id.length() > MAX_ID_LENGTH) errors.add(id + ": requirement ids are at most " + MAX_ID_LENGTH + " characters");
        if (type != Type.EXPERIMENT && (duration != 0 || !materials.isEmpty() || (apparatus.isEmpty() && !space.equals(Space.NONE))))
            errors.add(id + ": only experiments take duration, materials or space");
        apparatus.ifPresent(rig -> {
            boolean pump = type == Type.EXPERIMENT && measurement.isPresent() && rig.firing.isEmpty();
            boolean kiln = type == Type.OBSERVATION && (rig.firing.isPresent() || (!rig.steps.isEmpty() && rig.steps.get(rig.steps.size()-1) instanceof RigStep.Fire)) && observation.filter(o -> !o.teamCurrentRun() && !o.acceptRecorded()).isPresent();
            boolean blast = type == Type.OBSERVATION && rig.steps.size() == 1 && rig.steps.get(0) instanceof RigStep.BlastTrial
                    && rig.placements.size() == 1 && rig.placements.get(0).state().getBlock() instanceof com.teammoeg.frostedresearch.knowledge.experiment.BlastTrialBlock
                    && observation.filter(o -> o.teamCurrentRun() && o.experiment().filter(
                        com.teammoeg.frostedresearch.knowledge.experiment.BlastTrialBlock.TRIAL::equals).isPresent()).isPresent();
            boolean steam = type == Type.OBSERVATION && rig.steps.size() == 1 && rig.steps.get(0) instanceof RigStep.Steam
                    && observation.filter(o -> o.teamCurrentRun() && o.experiment().filter(
                        com.teammoeg.frostedresearch.knowledge.experiment.SteamTrial.ID::equals).isPresent()).isPresent();
            boolean heat = type == Type.OBSERVATION && rig.steps.size() == 1 && rig.steps.get(0) instanceof RigStep.SteamHeat
                    && observation.filter(o -> o.teamCurrentRun() && o.experiment().filter(
                        com.teammoeg.frostedresearch.knowledge.experiment.SteamHeatTrial.ID::equals).isPresent()).isPresent();
            boolean circuit = type == Type.OBSERVATION && circuit().filter(step -> step.deadlines().size() == 3).isPresent()
                    && space.site.filter(site -> site.size() >= 9).isPresent() && rig.placements.isEmpty()
                    && observation.filter(o -> o.teamCurrentRun() && o.experiment().filter(
                        com.teammoeg.frostedresearch.knowledge.experiment.CircuitQuestion.ID::equals).isPresent()).isPresent();
            if ((!pump && !kiln && !blast && !steam && !heat && !circuit) || space.site.isEmpty()) errors.add(id + ": a rig requires a site and a supported device task");
            if (kiln || blast || steam || heat || circuit) validate(space, errors);
            if (pump && measurement.filter(m -> m.researcherTicksPerBucket > 0 && (long)m.targetMb * m.researcherTicksPerBucket <= (long)Integer.MAX_VALUE * 1000).isEmpty())
                errors.add(id + ": a staffed pump needs positive researcher_ticks_per_bucket and a representable duration");
            Set<String> roles = new HashSet<>();
            Set<net.minecraft.core.BlockPos> cells = new HashSet<>();
            for (var part : rig.placements) {
                var pos = part.offset;
                if (part.role.isBlank() || Set.of("upper", "construction", "bench").contains(part.role) || !roles.add(part.role) || !cells.add(pos) || pos.equals(net.minecraft.core.BlockPos.ZERO) || !ForgeRegistries.ITEMS.containsKey(part.item)
                        || space.site.filter(site -> pos.getX() >= -site.size / 2 && pos.getX() <= site.size / 2 && pos.getZ() >= -site.size / 2
                        && pos.getZ() <= site.size / 2 && pos.getY() >= 0 && pos.getY() < site.height).isEmpty()) errors.add(id + ": invalid rig cell " + part.role);
            }
            if (!rig.steps.isEmpty()) {
                if (rig.firing.isPresent()) errors.add(id + ": put firing parameters in the named step");
                var names = new HashSet<String>();
                var used = new HashSet<String>();
                for (var step : rig.steps) {
                    if (step instanceof RigStep.Pump p && ((long)p.target()*p.rate()+999)/1000 > Integer.MAX_VALUE)
                        errors.add(id + ": pumping duration exceeds the run clock");
                    if (step.id().isBlank() || !names.add(step.id()) || !roles.containsAll(step.positions())
                            || new HashSet<>(step.positions()).size() != step.positions().size()) errors.add(id + ": invalid rig step " + step.id());
                    used.addAll(step.positions());
                }
                if (!used.equals(roles)) errors.add(id + ": unreferenced rig position");
                if (rig.supply.isPresent() && rig.steps.stream().noneMatch(step -> step instanceof RigStep.Pump p && p.from().equals(rig.supply.get().waterBucketTo())))
                    errors.add(id + ": supply needs a source tank");
                var end = rig.steps.get(rig.steps.size()-1);
                if (end instanceof RigStep.Pump p && (!pump || measurement.get().targetMb != p.target() || measurement.get().researcherTicksPerBucket != p.rate())
                        || end instanceof RigStep.Fire && !kiln || end instanceof RigStep.BlastTrial && !blast
                        || rig.steps.stream().anyMatch(RigStep.BlastTrial.class::isInstance) && !blast
                        || rig.steps.stream().anyMatch(RigStep.Steam.class::isInstance) && !steam
                        || rig.steps.stream().anyMatch(RigStep.SteamHeat.class::isInstance) && !heat
                        || rig.steps.stream().anyMatch(RigStep.Redstone.class::isInstance) && !circuit)
                    errors.add(id + ": terminal step must match task evidence");
            } else if ((pump || kiln) && !roles.equals(Set.copyOf(rig.operations(measurement).get(0).positions()))) {
                errors.add(id + ": missing or unexpected rig roles");
            }
        });
        if (type != Type.EXPERIMENT && !results.isEmpty()) errors.add(id + ": result only applies to experiments");
        if (measurement.isPresent() && (type != Type.EXPERIMENT || count != 1 || duration != 0
                || !materials.isEmpty() || !results.isEmpty()))
            errors.add(id + ": a measurement needs one experiment run without timer, bench inputs or products");
        if (type != Type.SAMPLE && sample.isPresent()) errors.add(id + ": sample only applies to sample tasks");
        if (type != Type.MINIGAME && game.isPresent()) errors.add(id + ": game only applies to minigame");
        if (type != Type.OBSERVATION && observation.isPresent())
            errors.add(id + ": observation only applies to observation tasks");
        // Required labor may carry a whole calculation, so the player's own count may then be zero. An experiment
        // read from an old labor-only definition keeps its zero count and is simply already met.
        int minimumCount = laborRequired() || type == Type.EXPERIMENT ? 0 : 1;
        if (labor.isPresent() && type != Type.CALCULATION)
            errors.add(id + ": only calculations take labor");
        labor.ifPresent(value -> validate(value, errors));
        switch (type) {
            case MINIGAME, OBSERVATION -> {
                boolean foldline = type == Type.MINIGAME && game.filter(com.teammoeg.frostedresearch.knowledge.game.FoldlineGame.ID::equals).isPresent();
                if ((foldline ? level < 0 || level > com.teammoeg.frostedresearch.knowledge.game.FoldlineGame.HEAT : level != 0) || count!=1 || !inputs.isEmpty() || !conditions.isEmpty() || !distinct.isEmpty()) errors.add(id+": task takes one fresh success");
                if (type==Type.MINIGAME && !foldline && game.filter(g -> g.equals(com.teammoeg.frostedresearch.knowledge.game.AirflowGame.ID)
                        || g.equals(com.teammoeg.frostedresearch.knowledge.game.CylinderGame.ID)
                        || g.equals(com.teammoeg.frostedresearch.knowledge.game.NestingGame.PACK)
                        || com.teammoeg.frostedresearch.knowledge.game.DraftingSheet.matches(g)
                        || g.equals(com.teammoeg.frostedresearch.knowledge.game.NestingGame.FILL)).isEmpty()) errors.add(id+": unsupported minigame");
                if (type==Type.OBSERVATION) {
                    if (observation.isEmpty()) errors.add(id+": observation definition required");
                    else {
                        observation.get().condition().validate(errors);
                        if (observation.get().condition().kind()!=KnowledgeKey.Kind.OBSERVATION) errors.add(id+": observation predicate required");
                        if (observation.get().teamCurrentRun()!=observation.get().experiment().isPresent()) errors.add(id+": experiment requires team_current_run");
                        if (observation.get().acceptRecorded() && observation.get().teamCurrentRun())
                            errors.add(id + ": accept_recorded cannot be used for an observation bound to the current run");
                    }
                }
            }
            case SAMPLE -> {
                if (title.isBlank() || sample.isEmpty()) errors.add(id + ": sample needs title and sample definition");
                if (level != 0 || count != 1 || !inputs.isEmpty() || !conditions.isEmpty() || !distinct.isEmpty()) errors.add(id + ": sample consumes one bound item, no slots/level/count override");
                sample.ifPresent(value -> { if (!ForgeRegistries.ITEMS.containsKey(value.item())) errors.add(id + ": unknown sample item " + value.item()); });
            }
            case CALCULATION -> {
                if (level < 0 || level > MAX_CALCULATION_LEVEL)
                    errors.add(id + ": calculation level must be 0 to " + MAX_CALCULATION_LEVEL);
                if (count < minimumCount || count > MAX_CALCULATION_COUNT)
                    errors.add(id + ": calculation count must be " + minimumCount + " to " + MAX_CALCULATION_COUNT);
                if (!inputs.isEmpty() || !conditions.isEmpty() || !distinct.isEmpty())
                    errors.add(id + ": calculation requirements read no observations");
            }
            case EVIDENCE -> {
                if (title.isBlank()) errors.add(id + ": evidence needs an author-written title");
                if (level != 0 || count != 1)
                    errors.add(id + ": evidence takes one slot per record; repeat a slot instead of level/count");
                if (inputs.isEmpty() || inputs.size() > MAX_EVIDENCE_SLOTS)
                    errors.add(id + ": evidence requires 1 to " + MAX_EVIDENCE_SLOTS + " slots");
                if (conditions.size() > MAX_EVIDENCE_CONDITIONS)
                    errors.add(id + ": evidence allows at most " + MAX_EVIDENCE_CONDITIONS + " cross conditions");
                List<String> local = new ArrayList<>();
                Map<String, LinkRule.Slot> slots = LinkRule.validateBindings(inputs, conditions, local);
                for (LinkRule.Slot slot : inputs)
                    if (slot.kind() != KnowledgeKey.Kind.OBSERVATION) local.add("Evidence slots must be observations: " + slot.name());
                for (Distinct group : distinct) validate(group, slots, local);
                local.forEach(error -> errors.add(id + ": " + error));
            }
            case EXPERIMENT -> {
                if (title.isBlank()) errors.add(id + ": experiments need an author-written title");
                if (level != 0) errors.add(id + ": experiments take no level");
                if (count < minimumCount || count > MAX_CALCULATION_COUNT)
                    errors.add(id + ": experiment count must be " + minimumCount + " to " + MAX_CALCULATION_COUNT);
                if (!inputs.isEmpty() || !conditions.isEmpty() || !distinct.isEmpty())
                    errors.add(id + ": experiments read no observations");
                if (count == 0) {
                    // Nothing runs on a table; old labor-only experiments read this way and count as met.
                    if (duration != 0 || !materials.isEmpty() || !space.equals(Space.NONE))
                        errors.add(id + ": an experiment with no runs takes no duration, materials or space");
                } else if (measurement.isEmpty() && (duration < MIN_DURATION || duration > MAX_DURATION))
                    errors.add(id + ": experiment duration must be " + MIN_DURATION + " to " + MAX_DURATION + " ticks");
                if (materials.size() > MAX_MATERIALS) errors.add(id + ": experiments take at most " + MAX_MATERIALS + " materials");
                if (results.size() > MAX_PRODUCTS) errors.add(id + ": experiments make at most " + MAX_PRODUCTS + " products");
                for (Material material : materials) {
                    if (material.item().isEmpty() && material.tag().isEmpty() && material.toolAction().isEmpty())
                        errors.add(id + ": a material needs an item, tag or tool action");
                    if (material.toolAction().filter(String::isBlank).isPresent())
                        errors.add(id + ": a material tool action cannot be blank");
                    material.item().filter(item -> !ForgeRegistries.ITEMS.containsKey(item))
                            .ifPresent(item -> errors.add(id + ": unknown material item " + item));
                    if (material.count() < 1 || material.count() > 64)
                        errors.add(id + ": material count must be 1 to 64");
                }
                for (Result output : results)
                    if (!ForgeRegistries.ITEMS.containsKey(output.item()) || output.count() < 1 || output.count() > 64 || output.stack().isEmpty())
                        errors.add(id + ": product " + output.item() + " must be a registered item, 1 to 64 of it");
                // Tags read as full stacks here: their members are not bound yet while definitions load.
                int benches = com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenches.atLeast(this);
                if (benches > MAX_BENCHES)
                    errors.add(id + ": an experiment asks for at most " + MAX_BENCHES + " experiment benches, this one for " + benches);
                validate(space, errors);
            }
        }
    }

    private void validate(Labor labor, List<String> errors) {
        if (labor.workers() < 1 || labor.workers() > MAX_LABOR_WORKERS)
            errors.add(id + ": labor workers must be 1 to " + MAX_LABOR_WORKERS);
        if (labor.days() < 1 || labor.days() > MAX_LABOR_DAYS)
            errors.add(id + ": labor days must be 1 to " + MAX_LABOR_DAYS);
        if (labor.education() < 0 || labor.education() > MAX_EDUCATION)
            errors.add(id + ": labor education must be 0 to " + MAX_EDUCATION);
        if (labor.items().size() > MAX_LABOR_ITEMS) errors.add(id + ": labor takes at most " + MAX_LABOR_ITEMS + " daily items");
        for (Material item : labor.items()) {
            if (item.item().isEmpty() && item.tag().isEmpty()) errors.add(id + ": a labor item needs an item or a tag");
            item.item().filter(name -> !ForgeRegistries.ITEMS.containsKey(name))
                    .ifPresent(name -> errors.add(id + ": unknown labor item " + name));
            if (item.count() < 1 || item.count() > 64) errors.add(id + ": labor item count must be 1 to 64");
        }
    }

    private void validate(Space space, List<String> errors) {
        validate(space.temperature(), "temperature", Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, errors);
        validate(space.altitude(), "altitude", -2048, 2048, errors);
        validate(space.light(), "light", 0, 15, errors);
        for (String biome : space.biomes())
            if (ResourceLocation.tryParse(biome.startsWith("#") ? biome.substring(1) : biome) == null)
                errors.add(id + ": biome " + biome + " is neither an id nor a #tag");
        if (space.site().isEmpty()) {
            // Without a box only the weather at the table can be read.
            if (space.exposure() != Exposure.ANY || !space.room().equals(Room.ANY) || !space.blocks().isEmpty()
                    || !space.entities().isEmpty() || space.researchers().isPresent() || space.minOpenness() != DEFAULT_OPENNESS)
                errors.add(id + ": exposure, room, openness, blocks, entities and researchers need a site");
            return;
        }
        Site site = space.site().get();
        if (site.size() < MIN_SITE_SIZE || site.size() > MAX_SITE_SIZE || site.size() % 2 == 0)
            errors.add(id + ": site size must be an odd number from " + MIN_SITE_SIZE + " to " + MAX_SITE_SIZE);
        if (site.height() < MIN_SITE_HEIGHT || site.height() > MAX_SITE_HEIGHT)
            errors.add(id + ": site height must be " + MIN_SITE_HEIGHT + " to " + MAX_SITE_HEIGHT);
        if (!(space.minOpenness() >= 0 && space.minOpenness() <= 1)) errors.add(id + ": min_openness must be 0 to 1");
        Room room = space.room();
        if (!room.equals(Room.ANY) && space.exposure() != Exposure.ENCLOSED)
            errors.add(id + ": room limits need an enclosed site");
        if (room.minVolume() < 1 || room.maxVolume() > MAX_VOLUME || room.minVolume() > room.maxVolume())
            errors.add(id + ": room volume must lie within 1 to " + MAX_VOLUME);
        if (room.maxArea() < site.area() || room.maxArea() > MAX_VOLUME)
            errors.add(id + ": room max_area must be at least the site's " + site.area() + " cells and at most " + MAX_VOLUME);
        if (room.maxHeight() < site.height() || room.maxHeight() > MAX_ROOM_HEIGHT)
            errors.add(id + ": room max_height must be " + site.height() + " to " + MAX_ROOM_HEIGHT);
        if (space.blocks().size() > MAX_SPACE_BLOCKS) errors.add(id + ": a space lists at most " + MAX_SPACE_BLOCKS + " blocks");
        for (BlockCount block : space.blocks()) {
            if (block.block().isEmpty() && block.tag().isEmpty())
                errors.add(id + ": a space block needs a block or a tag");
            if (block.block().filter(EXPERIMENT_BENCH::equals).isPresent())
                errors.add(id + ": experiment benches are counted from the materials and products, not as space blocks");
            block.block().filter(name -> !ForgeRegistries.BLOCKS.containsKey(name))
                    .ifPresent(name -> errors.add(id + ": unknown space block " + name));
            if (block.count() < 1 || block.count() > 64) errors.add(id + ": space block count must be 1 to 64");
        }
        if (space.entities().size() > MAX_SPACE_ENTITIES)
            errors.add(id + ": a space lists at most " + MAX_SPACE_ENTITIES + " entities");
        for (EntityCount entity : space.entities()) {
            if (entity.entity().isEmpty() && entity.tag().isEmpty())
                errors.add(id + ": a space entity needs an entity or a tag");
            entity.entity().filter(name -> !ForgeRegistries.ENTITY_TYPES.containsKey(name))
                    .ifPresent(name -> errors.add(id + ": unknown space entity " + name));
            if (entity.count() < 1 || entity.count() > 16) errors.add(id + ": space entity count must be 1 to 16");
        }
        space.researchers().ifPresent(researchers -> {
            if (researchers.count() < 1 || researchers.count() > MAX_RESEARCHERS)
                errors.add(id + ": researchers count must be 1 to " + MAX_RESEARCHERS);
            if (researchers.education() < 0 || researchers.education() > MAX_EDUCATION)
                errors.add(id + ": researchers education must be 0 to " + MAX_EDUCATION);
        });
    }

    private void validate(Bounds bounds, String name, double lowest, double highest, List<String> errors) {
        if (bounds.min().filter(value -> !(value >= lowest && value <= highest)).isPresent()
                || bounds.max().filter(value -> !(value >= lowest && value <= highest)).isPresent())
            errors.add(id + ": " + name + " must lie within " + lowest + " to " + highest);
        if (bounds.min().isPresent() && bounds.max().isPresent() && bounds.min().get() > bounds.max().get())
            errors.add(id + ": minimum " + name + " exceeds maximum " + name);
    }

    private static void validate(Distinct group, Map<String, LinkRule.Slot> slots, List<String> errors) {
        if (ObservationFields.type(group.field()).isEmpty()) errors.add("Distinct reads an unknown field " + group.field());
        if (group.slots().size() < 2 || new HashSet<>(group.slots()).size() != group.slots().size())
            errors.add("Distinct needs at least two different slots");
        for (String name : group.slots()) {
            LinkRule.Slot slot = slots.get(name);
            if (slot == null) errors.add("Distinct references an unknown slot " + name);
            else if (slot.observationType().filter(t -> !ObservationFields.applies(group.field(), t)).isPresent())
                errors.add("Distinct reads a field that does not apply to slot " + name);
        }
    }
}
