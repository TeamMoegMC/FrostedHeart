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

package com.teammoeg.frostedheart.content.research;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedresearch.knowledge.IdeaAcquisitionService;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.TechnologyAccessResolver;
import com.teammoeg.frostedresearch.knowledge.definition.IdeaDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.link.LinkRule;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * TWR 知识定义逐字副本的测试工具：从 {@code src/gametest/resources/<root>/} 按目录读想法、成果、项目、联络与初始知识，
 * 组装成定义快照，供加载校验、活性检查和流程测试使用。副本须与 TWR 的
 * {@code kubejs/data/the_winter_rescue/frostedresearch/knowledge} 保持一致。
 * <p>
 * Test helper for byte-identical copies of TWR knowledge definitions under {@code src/gametest/resources/<root>/}: it
 * reads ideas, results, projects, links and initial knowledge by directory and builds a definitions snapshot for load,
 * liveness and flow tests.
 */
public final class TwrKnowledgeFixtures {
    public static final String NS = "the_winter_rescue";
    public static final AcquisitionSource SOURCE = new AcquisitionSource("test", Optional.empty(), 42);

    private final String root;
    private final Map<ResourceLocation, IdeaDefinition> ideas = new LinkedHashMap<>();
    private final Map<ResourceLocation, ResultDefinition> results = new LinkedHashMap<>();
    private final Map<ResourceLocation, ProjectDefinition> projects = new LinkedHashMap<>();
    private final Map<ResourceLocation, LinkRule> links = new LinkedHashMap<>();
    private final List<KnowledgeKey> initial = new ArrayList<>();
    private final List<KnowledgeKey> assumed = new ArrayList<>();

    private TwrKnowledgeFixtures(String root) {
        this.root = root;
    }

    /** Fixtures under {@code src/gametest/resources/<root>/}. */
    public static TwrKnowledgeFixtures in(String root) {
        return new TwrKnowledgeFixtures(root);
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(NS, path);
    }

    public TwrKnowledgeFixtures ideas(String... paths) {
        for (String path : paths) ideas.put(id(path), load("ideas/" + path, IdeaDefinition.CODEC));
        return this;
    }

    public TwrKnowledgeFixtures results(String... paths) {
        for (String path : paths) results.put(id(path), load("results/" + path, ResultDefinition.CODEC));
        return this;
    }

    public TwrKnowledgeFixtures projects(String... paths) {
        for (String path : paths) projects.put(id(path), load("projects/" + path, ProjectDefinition.CODEC));
        return this;
    }

    public TwrKnowledgeFixtures links(String... paths) {
        for (String path : paths) links.put(id(path), load("links/" + path, LinkRule.CODEC));
        return this;
    }

    /** Merges one {@code initial/<file>.json} list of knowledge identities. */
    public TwrKnowledgeFixtures initial(String file) {
        for (KnowledgeKey key : load("initial/" + file, KnowledgeKey.CODEC.listOf()))
            if (!initial.contains(key)) initial.add(key);
        return this;
    }

    /**
     * 把其他研究线产出的前置知识当作已可达，只用于 {@link #livenessSnapshot()}；{@link #snapshot()} 不把它们当作初始知识。
     * <p>
     * Treats prerequisites produced by research outside these fixtures as reachable in {@link #livenessSnapshot()} only;
     * {@link #snapshot()}, the one installed for flow tests, does not grant them as initial knowledge.
     */
    public TwrKnowledgeFixtures assumeKnown(KnowledgeKey... keys) {
        for (KnowledgeKey key : keys) if (!assumed.contains(key)) assumed.add(key);
        return this;
    }

    /** The definitions as a world would load them. */
    public KnowledgeDefinitions.Snapshot snapshot() {
        return snapshot(initial);
    }

    /** The definitions with assumed prerequisites added to the start set, for the liveness check. */
    public KnowledgeDefinitions.Snapshot livenessSnapshot() {
        List<KnowledgeKey> start = new ArrayList<>(initial);
        for (KnowledgeKey key : assumed) if (!start.contains(key)) start.add(key);
        return snapshot(start);
    }

    private KnowledgeDefinitions.Snapshot snapshot(List<KnowledgeKey> start) {
        return new KnowledgeDefinitions.Snapshot(0, Map.copyOf(ideas), Map.copyOf(results), Map.copyOf(links), Map.of(),
                Map.copyOf(projects), List.copyOf(start));
    }

    public <T> T load(String path, Codec<T> codec) {
        String resource = "/" + root + "/" + path + ".json";
        try (var reader = new InputStreamReader(Objects.requireNonNull(TwrKnowledgeFixtures.class.getResourceAsStream(resource), resource),
                StandardCharsets.UTF_8)) {
            return codec.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow(false, error -> {
                throw new IllegalStateException(resource + ": " + error);
            });
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Installs {@code snapshot} for the body and restores the previous definitions and projection cache afterwards. */
    public static void withInstalled(KnowledgeDefinitions.Snapshot snapshot, Runnable body) {
        KnowledgeDefinitions.Snapshot previous = KnowledgeDefinitions.current();
        try {
            KnowledgeDefinitions.install(snapshot);
            TechnologyAccessResolver.invalidateAll();
            body.run();
        } finally {
            KnowledgeDefinitions.install(previous);
            TechnologyAccessResolver.invalidateAll();
        }
    }

    /** A team-less knowledge service over {@code state}. */
    public static KnowledgeService service(KnowledgeState state) {
        return new KnowledgeService(UUID.randomUUID(), state, 42, () -> {
        });
    }

    public static boolean has(KnowledgeService service, KnowledgeKey key) {
        return service.query(key).inArchive();
    }

    /** Learns a result the way a story or command grant does. */
    public static boolean learn(KnowledgeService service, ResourceLocation result) {
        return service.learn(KnowledgeElement.result(result), SOURCE, KnowledgeService.Grant.COMMAND).succeeded();
    }

    /** Fires one completed-observation signal, as a finished player observation does; acquisition chance 1 always passes. */
    public static void observed(KnowledgeService service, KnowledgeElement observation) {
        IdeaAcquisitionService.fire(service, List.of(new IdeaAcquisitionService.Signal(IdeaAcquisitionService.OBSERVATION_COMPLETED,
                observation)), () -> 0.99);
    }

    /** An observation record with the given fields. */
    public static KnowledgeElement observation(Observation.Type type, String object, Map<String, ObservationValue> values) {
        return KnowledgeElement.observation(new Observation(UUID.randomUUID(), type, new ResourceLocation(object), values,
                Observation.Source.command(), Optional.empty()));
    }
}
