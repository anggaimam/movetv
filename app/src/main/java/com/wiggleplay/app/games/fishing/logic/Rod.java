package com.wiggleplay.app.games.fishing.logic;

/** The three rods. Cheap rods are good enough: nothing here blocks the game. */
public enum Rod {
    /** Light: short reach, weak line, wide zone. */
    TWIG("Twig", 0.8f, 0.7f, 14f, 1.1f),
    /** All-round. */
    TRAIL("Trail", 1.0f, 1.0f, 20f, 1.0f),
    /** Heavy: long reach, strong line, narrow zone. */
    MIGHTY("Mighty", 1.3f, 1.4f, 28f, 0.9f);

    /** Display name. */
    public final String label;
    /** Line strength: multiplies the snap time. */
    public final float line;
    /** Tip stiffness (for the bend in F-11; higher bends less). */
    public final float tipStiffness;
    /** Cast range at full power, in metres. */
    public final float range;
    /** Multiplies the fight zone half-width. */
    public final float zoneFactor;

    Rod(String label, float line, float tipStiffness, float range, float zoneFactor) {
        this.label = label;
        this.line = line;
        this.tipStiffness = tipStiffness;
        this.range = range;
        this.zoneFactor = zoneFactor;
    }
}
