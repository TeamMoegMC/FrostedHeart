package com.teammoeg.frostedresearch.knowledge.game;

import net.minecraft.resources.ResourceLocation;

/** Time in game seconds (20 ticks) and personal energy for one supported drawing desk task. */
public enum DeskCompletion {
    PUZZLE(10, 5_000), MIRROR_0(10, 5_000), MIRROR_1(15, 8_000), MIRROR_2(20, 10_000), DRAFT(30, 25_000);

    public final int seconds;
    public final int cost;

    DeskCompletion(int seconds, int cost) {
        this.seconds = seconds;
        this.cost = cost;
    }

    public static DeskCompletion forGame(ResourceLocation game, int level) {
        if (NestingGame.FILL.equals(game) || NestingGame.PACK.equals(game)) return PUZZLE;
        if (DraftingSheet.matches(game)) return DRAFT;
        if (FoldlineGame.ID.equals(game)) return switch (level) {
            case 0 -> MIRROR_0;
            case 1 -> MIRROR_1;
            case 2, FoldlineGame.HEAT -> MIRROR_2;
            default -> null;
        };
        return null;
    }
}
