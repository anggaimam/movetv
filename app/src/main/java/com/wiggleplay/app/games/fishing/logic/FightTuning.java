package com.wiggleplay.app.games.fishing.logic;

/**
 * The numbers of the aim-zone fight in one place. {@link #LAB} is what the owner approved on the TV in the F-02 lab
 * (sticky magnet, zone 40% wider while on target, Hard 0.32/s with small rare darts); {@link #TICKET} is the F-10
 * ticket text (zone 0.22/0.15, Hard 0.55/s, darts every 2 to 4 s, no magnet).
 */
public final class FightTuning {
    /** Zone half-width on Medium / Hard (before the rod factor and the sticky widening). */
    public final float zoneMedium, zoneHard;
    /** The zone grows by this factor while the aim is on the fish (1 = no stickiness). */
    public final float widenOnTarget;
    /** Magnet strength: the fish eases toward the aim when near (0 = off). */
    public final float magnet;
    /** Maximum fish speed in aim units per second. */
    public final float speedMedium, speedHard;
    /** Sweep speed as a fraction of the maximum (the rest is for darts). */
    public final float sweepFrac;
    /** Dart length in seconds, dart speed as a multiple of the sweep speed, gap between darts. */
    public final float dartLenS, dartMul, dartMinS, dartMaxS;
    /** True when Medium fish dart too (the lab: Hard only). */
    public final boolean dartsOnMedium;

    /**
     * Creates a tuning.
     * @param zoneMedium half-width on Medium
     * @param zoneHard half-width on Hard
     * @param widenOnTarget sticky factor
     * @param magnet magnet strength
     * @param speedMedium max speed Medium
     * @param speedHard max speed Hard
     * @param sweepFrac sweep speed fraction
     * @param dartLenS dart length
     * @param dartMul dart speed multiple
     * @param dartMinS shortest gap between darts
     * @param dartMaxS longest gap between darts
     * @param dartsOnMedium whether Medium fish dart
     */
    public FightTuning(float zoneMedium, float zoneHard, float widenOnTarget, float magnet, float speedMedium,
                       float speedHard, float sweepFrac, float dartLenS, float dartMul, float dartMinS, float dartMaxS,
                       boolean dartsOnMedium) {
        this.zoneMedium = zoneMedium;
        this.zoneHard = zoneHard;
        this.widenOnTarget = widenOnTarget;
        this.magnet = magnet;
        this.speedMedium = speedMedium;
        this.speedHard = speedHard;
        this.sweepFrac = sweepFrac;
        this.dartLenS = dartLenS;
        this.dartMul = dartMul;
        this.dartMinS = dartMinS;
        this.dartMaxS = dartMaxS;
        this.dartsOnMedium = dartsOnMedium;
    }

    /** The ticket text, as written. */
    public static final FightTuning TICKET = new FightTuning(0.22f, 0.15f, 1f, 0f, 0.30f, 0.55f, 0.5f, 0.5f, 2f, 2f, 4f, true);

    /** What the TV lab approved: the Follow step as built in the TV lab (since removed). */
    public static final FightTuning LAB = new FightTuning(0.30f, 0.26f, 1.4f, 2.2f, 0.30f, 0.32f, 1f, 0.2f, 1.8f, 3.5f, 6f, false);
}
