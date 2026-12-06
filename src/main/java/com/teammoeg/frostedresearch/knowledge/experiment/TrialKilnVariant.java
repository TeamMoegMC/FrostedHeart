package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.frostedresearch.FRContents;
import net.minecraft.world.item.ItemStack;

/** Clay-to-sand ratio shared by the raw item, placed kiln and fired sample. */
public enum TrialKilnVariant {
    CLAY_RICH("clay_rich"),
    SAND_RICH("sand_rich"),
    BALANCED("balanced");

    private final String id;

    TrialKilnVariant(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String itemPath() {
        return "trial_kiln_" + id;
    }

    public ItemStack rawStack() {
        return switch (this) {
            case CLAY_RICH -> FRContents.Items.TRIAL_KILN_CLAY_RICH.get().getDefaultInstance();
            case SAND_RICH -> FRContents.Items.TRIAL_KILN_SAND_RICH.get().getDefaultInstance();
            case BALANCED -> FRContents.Items.TRIAL_KILN_BALANCED.get().getDefaultInstance();
        };
    }

    /** Absent metadata defaults to the balanced kiln used for direct block placement. */
    public static TrialKilnVariant fromId(String id) {
        return switch (id) {
            case "clay_rich" -> CLAY_RICH;
            case "sand_rich" -> SAND_RICH;
            default -> BALANCED;
        };
    }
}
