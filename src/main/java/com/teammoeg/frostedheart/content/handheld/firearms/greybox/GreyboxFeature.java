package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

/** Opt-in for the experimental charge item. The bolt-action rifle is always available. */
public final class GreyboxFeature {
    public static final String PROPERTY = "frostedheart.firearmGreybox";
    public static final boolean CHARGE_PROTOTYPE = Boolean.getBoolean(PROPERTY);

    private GreyboxFeature() {}
}
