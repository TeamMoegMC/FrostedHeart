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
package com.teammoeg.frostedresearch.knowledge;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Read model for acquired findings, declared finding views and the numbers that acquired prototypes raise. Orphan result IDs
 * are intentionally absent.
 *
 * <p>Views follow the same default-open contract as technology access: any view not declared by an enabled
 * {@link ResearchResult.Finding} is unmanaged and therefore allowed by default.</p>
 */
public final class KnowledgeProjection {
    private static final Codec<KnowledgeProjection> OBJECT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            FindingEntry.CODEC.listOf().optionalFieldOf("findings", List.of())
                    .forGetter(projection -> new ArrayList<>(projection.findings.values())),
            ResourceLocation.CODEC.listOf().optionalFieldOf("managed_views", List.of())
                    .forGetter(projection -> new ArrayList<>(projection.managedViews)),
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.DOUBLE).optionalFieldOf("modifiers", Map.of())
                    .forGetter(projection -> projection.modifiers)
    ).apply(instance, KnowledgeProjection::new));

    public static final Codec<KnowledgeProjection> CODEC = Codec.either(OBJECT_CODEC, FindingEntry.CODEC.listOf()).xmap(
            either -> either.map(projection -> projection, KnowledgeProjection::new),
            Either::left);

    /** Manages no view, so all are allowed, as they are for a player in the {@link KnowledgeEditMode edit mode}. */
    public static final KnowledgeProjection EMPTY = new KnowledgeProjection(List.of(), Set.of());

    private final Map<ResourceLocation, FindingEntry> findings;
    private final Set<ResourceLocation> managedViews;
    private final Set<ResourceLocation> acquiredViews;
    private final Map<ResourceLocation, Double> modifiers;

    public KnowledgeProjection(List<FindingEntry> findings) {
        this(findings, Set.of());
    }

    public KnowledgeProjection(List<FindingEntry> findings, Collection<ResourceLocation> managedViews) {
        this(findings, managedViews, Map.of());
    }

    public KnowledgeProjection(List<FindingEntry> findings, Collection<ResourceLocation> managedViews,
            Map<ResourceLocation, Double> modifiers) {
        Map<ResourceLocation, FindingEntry> byId = new LinkedHashMap<>();
        Set<ResourceLocation> acquired = new LinkedHashSet<>();
        for (FindingEntry entry : findings) {
            byId.put(entry.findingId(), entry);
            acquired.addAll(entry.views());
        }
        this.findings = Collections.unmodifiableMap(byId);
        this.managedViews = Collections.unmodifiableSet(new LinkedHashSet<>(managedViews));
        this.acquiredViews = Collections.unmodifiableSet(acquired);
        this.modifiers = Map.copyOf(modifiers);
    }

    /** What this team's acquired {@link ResearchResult.Prototype prototypes} add to {@code key} together, 0 for none. */
    public double modifier(ResourceLocation key) {
        return modifiers.getOrDefault(key, 0D);
    }

    public boolean hasFinding(ResourceLocation id) {
        return findings.containsKey(id);
    }

    public FindingEntry finding(ResourceLocation id) {
        return findings.get(id);
    }

    public Map<ResourceLocation, FindingEntry> findings() {
        return findings;
    }

    public int findingCount() {
        return findings.size();
    }

    /** All view IDs declared by currently enabled {@link ResearchResult.Finding} definitions. */
    public Set<ResourceLocation> managedViews() {
        return managedViews;
    }

    /** All view IDs granted by this team's acquired findings. */
    public Set<ResourceLocation> acquiredViews() {
        return acquiredViews;
    }

    /** Returns whether at least one enabled Finding declares {@code viewId}. */
    public boolean isViewManaged(ResourceLocation viewId) {
        return managedViews.contains(viewId);
    }

    /** Returns whether this team has acquired a Finding granting {@code viewId}. */
    public boolean hasView(ResourceLocation viewId) {
        return acquiredViews.contains(viewId);
    }

    /** Returns {@code true} when {@code viewId} is either unmanaged or granted by an acquired Finding. */
    public boolean isViewAllowed(ResourceLocation viewId) {
        return !managedViews.contains(viewId) || acquiredViews.contains(viewId);
    }

    /** Returns whether any managed view uses {@code namespace} and starts with {@code pathPrefix}. */
    public boolean hasAnyManagedView(String namespace, String pathPrefix) {
        for (ResourceLocation view : managedViews) {
            if (view.getNamespace().equals(namespace) && view.getPath().startsWith(pathPrefix)) return true;
        }
        return false;
    }

    /** Returns all managed views matching {@code namespace} and {@code pathPrefix}. */
    public Set<ResourceLocation> managedViewsWithPrefix(String namespace, String pathPrefix) {
        return filterPrefix(managedViews, namespace, pathPrefix);
    }

    /** Returns all acquired views matching {@code namespace} and {@code pathPrefix}. */
    public Set<ResourceLocation> acquiredViewsWithPrefix(String namespace, String pathPrefix) {
        return filterPrefix(acquiredViews, namespace, pathPrefix);
    }

    private static Set<ResourceLocation> filterPrefix(Set<ResourceLocation> source, String namespace, String pathPrefix) {
        if (source.isEmpty()) return Set.of();
        Set<ResourceLocation> out = new LinkedHashSet<>();
        for (ResourceLocation view : source) {
            if (view.getNamespace().equals(namespace) && view.getPath().startsWith(pathPrefix)) out.add(view);
        }
        return out.isEmpty() ? Set.of() : Collections.unmodifiableSet(out);
    }

    public record FindingEntry(ResourceLocation findingId, List<ResourceLocation> views,
            AccessSource.ResultSource source) {
        static final Codec<FindingEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("finding").forGetter(FindingEntry::findingId),
                ResourceLocation.CODEC.listOf().fieldOf("views").forGetter(FindingEntry::views),
                AccessSource.ResultSource.CODEC.fieldOf("source").forGetter(FindingEntry::source)
        ).apply(instance, FindingEntry::new));

        public FindingEntry {
            views = List.copyOf(views);
        }
    }
}
