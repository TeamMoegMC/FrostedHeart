package com.teammoeg.frostedresearch.knowledge.experiment;

import net.minecraft.resources.ResourceLocation;
import java.util.List;

/**
 * Truth tables and the optional illustrated circuits. Bit 0 of an input is the first
 * lever, bit 1 the second. A player's build is judged solely by its endpoints.
 */
public enum CircuitQuestion {
    INVERT(0b0001, "astd....", "...ddddl", "........"),
    EITHER(0b1110, "asdd....", "...ddddl", "bsdd...."),
    BOTH  (0b1000, "astd....", "...ddstl", "bstd....");

    public static final ResourceLocation ID = new ResourceLocation("frostedresearch", "redstone");
    private static final List<CircuitQuestion> QUESTIONS = List.of(values());
    private final int outputs;
    private final String[] layout;

    CircuitQuestion(int outputs, String... layout) {
        this.outputs = outputs;
        this.layout = layout;
    }

    /** Numbering starts at one, as in the notebook. */
    public static CircuitQuestion of(int question) { return QUESTIONS.get(question - 1); }

    public int combinations() { return this == INVERT ? 2 : 4; }

    public boolean lit(int input) { return (outputs & (1 << input)) != 0; }

    /**
     * Suggest one switch from the actual input, without prescribing a test order.
     * Prefer a new reading. On a tie, walk the cycle 00 → 01 → 11 → 10 → 00,
     * including when reaching the last missing state requires an intermediate step.
     */
    public String nextLever(int input, int verified) {
        if (this == INVERT) return "a";
        boolean needA = (verified & (1 << (input ^ 1))) == 0;
        boolean needB = (verified & (1 << (input ^ 2))) == 0;
        if (needA != needB) return needA ? "a" : "b";
        return input == 0 || input == 3 ? "a" : "b";
    }

    /** Reference plan viewed from above, with x in 0..7 and z in 0..2. */
    public String cell(int x, int z) {
        return switch (layout[z].charAt(x)) {
            case 'a' -> "a";
            case 'b' -> "b";
            case 'l' -> "lamp";
            case 's' -> "stone";
            case 't' -> "torch";
            case 'd' -> "dust";
            default -> "";
        };
    }
}
