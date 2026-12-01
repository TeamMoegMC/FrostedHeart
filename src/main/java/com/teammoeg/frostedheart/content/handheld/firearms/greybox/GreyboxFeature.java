package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

/** Explicit opt-in for the development-only Minecraft item, packet and hook registrations. */
public final class GreyboxFeature {
    public static final String PROPERTY = "frostedheart.firearmGreybox";
    public static final boolean ENABLED = Boolean.getBoolean(PROPERTY);

    private GreyboxFeature() {}
}
