package com.teammoeg.frostedheart.item.townmanager;

import net.minecraft.resources.ResourceLocation;
import java.util.*;
import static com.teammoeg.frostedheart.item.townmanager.TownDemandDraft.Mode.*;

public final class TownDemandDraftTest {
    public static void main(String[] args) {
        var draft = new TownDemandDraft();
        var a = new ResourceLocation("minecraft:apple");
        var b = new ResourceLocation("minecraft:bread");
        var c = new ResourceLocation("minecraft:carrot");
        assert !draft.dirty() && draft.value().isEmpty();
        draft.sync(Optional.of(List.of(a,b,c)));
        assert draft.mode == CUSTOM && !draft.dirty();
        draft.insert(a, 3);
        assert draft.order.equals(List.of(b,c,a));
        draft.insert(c, 0);
        assert draft.order.equals(List.of(c,b,a));
        draft.sync(Optional.of(List.of(b)));
        assert draft.dirty() && draft.order.equals(List.of(c,b,a));
        draft.sync(draft.value());
        assert !draft.dirty();
        draft.sync(Optional.of(List.of()));
        assert draft.mode == AUTO && draft.value().isEmpty() && !draft.dirty();
        draft.mode = CUSTOM;
        try {
            draft.value();
            throw new AssertionError();
        } catch (IllegalStateException expected) { }
        draft.mode = AUTO;
        draft.sync(Optional.empty());
        assert !draft.dirty();
        System.out.println("Town demand draft checks passed");
    }
}
