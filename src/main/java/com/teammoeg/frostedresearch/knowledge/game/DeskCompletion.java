package com.teammoeg.frostedresearch.knowledge.game;

import net.minecraft.resources.ResourceLocation;

/** Time in game seconds (20 ticks) and personal energy for one supported drawing desk task. */
public enum DeskCompletion {
    PUZZLE(10, 5_000), MIRROR_0(10, 5_000), MIRROR_1(15, 8_000), MIRROR_2(20, 10_000), DRAFT(30, 25_000),
    AIRFLOW(10, 5_000), CYLINDER(20, 10_000),
    CARDS_0(5, 2_500), CARDS_1(10, 5_000), CARDS_2(15, 10_000), CARDS_3(20, 15_000),
    CARDS_4(25, 20_000), CARDS_5(30, 25_000), CARDS_6(35, 30_000), CARDS_7(40, 35_000);

    private static final DeskCompletion[] CALCULATIONS = {
            CARDS_0, CARDS_1, CARDS_2, CARDS_3, CARDS_4, CARDS_5, CARDS_6, CARDS_7
    };

    public final int seconds;
    public final int cost;

    DeskCompletion(int seconds, int cost) {
        this.seconds = seconds;
        this.cost = cost;
    }

    /** Price of one already started calculation board, indexed by its Roman numeral count. */
    public static DeskCompletion forCalculation(int numbers) {
        return numbers >= 0 && numbers < CALCULATIONS.length ? CALCULATIONS[numbers] : null;
    }

    public static DeskCompletion forGame(ResourceLocation game, int level) {
        if (AirflowGame.ID.equals(game)) return AIRFLOW;
        if (CylinderGame.ID.equals(game)) return CYLINDER;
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
