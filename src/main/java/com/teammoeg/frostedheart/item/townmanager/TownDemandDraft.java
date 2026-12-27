package com.teammoeg.frostedheart.item.townmanager;

import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** One draft per demand. An empty custom list is incomplete, never an implicit ban. */
final class TownDemandDraft {
    enum Mode { AUTO, CUSTOM }
    Mode mode = Mode.AUTO;
    final List<ResourceLocation> order = new ArrayList<>();
    private Optional<List<ResourceLocation>> saved = Optional.empty();

    boolean changedOnServer(Optional<List<ResourceLocation>> current) {
        return !saved.equals(current.filter(items -> !items.isEmpty()));
    }

    void sync(Optional<List<ResourceLocation>> current) {
        current = current.filter(items -> !items.isEmpty());
        if (saved.equals(current)) return;
        boolean editing = dirty();
        saved = current;
        if (editing) return;
        mode = current.isEmpty() ? Mode.AUTO : Mode.CUSTOM;
        order.clear();
        current.ifPresent(order::addAll);
    }

    boolean dirty() {
        return switch (mode) {
            case AUTO -> saved.isPresent();
            case CUSTOM -> order.isEmpty() || saved.isEmpty() || !order.equals(saved.get());
        };
    }

    Optional<List<ResourceLocation>> value() {
        return switch (mode) {
            case AUTO -> Optional.empty();
            case CUSTOM -> {
                if (order.isEmpty()) throw new IllegalStateException("Empty priority list");
                yield Optional.of(List.copyOf(order));
            }
        };
    }

    void insert(ResourceLocation id, int gap) {
        int old = order.indexOf(id);
        if (old >= 0) {
            order.remove(old);
            if (old < gap) gap--;
        }
        order.add(Math.max(0, Math.min(gap, order.size())), id);
        mode = Mode.CUSTOM;
    }
}
