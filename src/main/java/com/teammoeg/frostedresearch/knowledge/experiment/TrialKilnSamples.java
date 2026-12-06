package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.Arrays;
import java.util.List;

/** The recipe identity survives collecting either of the two cracked kiln samples. */
public final class TrialKilnSamples {
    public static final String TAG = "TrialKilnVariant";
    public static final List<String> VARIANTS = Arrays.stream(TrialKilnVariant.values()).map(TrialKilnVariant::id).toList();

    private TrialKilnSamples() {}

    public static String variant(ItemStack stack) {
        String value = stack.hasTag() ? stack.getTag().getString(TAG) : "";
        return VARIANTS.contains(value) ? value : "unknown";
    }

    public static ResourceLocation experiment(String variant) {
        return new ResourceLocation("frostedresearch", "trial_kiln/" + variant);
    }

    public static void registerObservationFields() {
        for (String item : List.of("fired_trial_kiln", "cracked_trial_kiln"))
            ItemRetrieval.registerField(new ResourceLocation("frostedresearch", item), "trial_kiln_variant", TrialKilnSamples::variant);
    }
}
