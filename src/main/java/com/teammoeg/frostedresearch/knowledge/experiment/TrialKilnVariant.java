package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.frostedresearch.FRContents;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;

/** Clay-to-sand ratio shared by the raw item, placed kiln and fired sample. */
public enum TrialKilnVariant implements StringRepresentable {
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

    @Override
    public String getSerializedName() {
        return id;
    }

    public String itemPath() {
        return "trial_kiln_" + id;
    }

    /** The same diagnosis is shown on inspection and collection. */
    public String outcomeKey() {
        return "message.frostedresearch.trial_kiln." + switch (this) {
            case CLAY_RICH -> "clay_failed";
            case SAND_RICH -> "sand_failed";
            case BALANCED -> "good";
        };
    }

    public ItemStack rawStack() {
        return switch (this) {
            case CLAY_RICH -> FRContents.Items.TRIAL_KILN_CLAY_RICH.get().getDefaultInstance();
            case SAND_RICH -> FRContents.Items.TRIAL_KILN_SAND_RICH.get().getDefaultInstance();
            case BALANCED -> FRContents.Items.TRIAL_KILN_BALANCED.get().getDefaultInstance();
        };
    }
}
