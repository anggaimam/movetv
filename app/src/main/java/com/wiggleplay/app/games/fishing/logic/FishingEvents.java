package com.wiggleplay.app.games.fishing.logic;

/** What happens during a visit, for the view (F-11), the Hud and sound (F-14). All methods are optional. */
public interface FishingEvents {
    /** Why a fish was lost. */
    enum Miss { NO_PULL, SNAP, STALL, SNAG_CUT }

    /** Does nothing; used until a listener is set. */
    FishingEvents NONE = new FishingEvents() { };

    /** @param from old state @param to new state */
    default void onState(FishingState from, FishingState to) { }

    /**
     * A cast was released.
     * @param x landing east, metres
     * @param z landing south, metres
     * @param power 0.05 to 1
     * @param flightS seconds until the splash
     */
    default void onCast(float x, float z, float power, float flightS) { }

    /** The lure touched the water. */
    default void onSplash(float x, float z) { }

    /** A small dip. */
    default void onNibble() { }

    /** @param windowS seconds the pull window stays open (arm the pull detector for this long) */
    default void onBite(float windowS) { }

    /** The child pulled before the bite: a quiet tick. */
    default void onTooSoon() { }

    /** The fish is hooked. @param c species and weight (points not final) */
    default void onHooked(Catch c) { }

    /** The line snapped. */
    default void onSnap() { }

    /** A fish got away. @param why the reason */
    default void onMissed(Miss why) { }

    /** The fish is at the surface, the landing animation starts. @param c the fish */
    default void onLanding(Catch c) { }

    /** The catch is logged. @param c the fish with its points */
    default void onCatch(Catch c) { }

    /** The lure is snagged: wiggle to free it. */
    default void onSnagged() { }

    /** The snag was freed. */
    default void onSnagFreed() { }

    /** Nothing here likes this lure (after 8 s). */
    default void onNotInterested() { }

    /** The child stopped luring for too long; the school is kept. */
    default void onLureGaveUp() { }
}
