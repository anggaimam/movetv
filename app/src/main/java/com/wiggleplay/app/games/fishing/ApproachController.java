package com.wiggleplay.app.games.fishing;

import java.util.List;

/**
 * The arrival at a spot (plain Java): the green ring, 1.2 s inside it, the boat eases to a stop (1.5 s), the anchor drops, the camera
 * swings to the side (1 s), a 0.6 s wipe cuts to the first-person view; after fishing the anchor lifts (0.8 s) and the chase view returns.
 * The timer of the round pauses while the arrival plays (not while fishing).
 */
public final class ApproachController {
    public static final float RING_HOLD_S = 1.2f, EASE_S = 1.5f, SIDE_S = 1f, WIPE_S = 0.6f, LIFT_S = 0.8f;
    public static final float MAX_SPEED = 6f;

    /** The states, in the order of one visit. */
    public enum Phase { SAIL, EASE, SIDE, WIPE_OUT, FISH, LIFT }

    private final List<SpotPlanner.Spot> spots;
    private Phase phase = Phase.SAIL;
    private float t, ring;
    private int ringSpot = -1, active = -1;
    private boolean anchorEvent, cutEvent, liftedEvent;

    public ApproachController(List<SpotPlanner.Spot> spots) {
        this.spots = spots;
    }

    /**
     * @param dt seconds
     * @param boatX boat east
     * @param boatZ boat south
     * @param speed boat speed, m/s
     */
    public void update(float dt, float boatX, float boatZ, float speed) {
        switch (phase) {
            case SAIL:
                int in = -1;
                for (int i = 0; i < spots.size() && in < 0; i++) {
                    SpotPlanner.Spot s = spots.get(i);
                    if (!s.visited && Math.hypot(s.x - boatX, s.z - boatZ) <= s.radius) in = i;
                }
                if (in >= 0 && speed < MAX_SPEED) {
                    if (in != ringSpot) ring = 0f;
                    ringSpot = in;
                    ring += dt;
                    if (ring >= RING_HOLD_S) {
                        active = in;
                        phase = Phase.EASE;
                        t = 0f;
                        anchorEvent = true;
                    }
                } else {
                    ring = Math.max(0f, ring - 2f * dt);
                    if (ring <= 0f) ringSpot = -1;
                }
                break;
            case EASE:
                t += dt;
                if (t >= EASE_S) next(Phase.SIDE);
                break;
            case SIDE:
                t += dt;
                if (t >= SIDE_S) next(Phase.WIPE_OUT);
                break;
            case WIPE_OUT:
                t += dt;
                if (!cutEvent && t >= WIPE_S * 0.5f && phase == Phase.WIPE_OUT && !cutDone) {
                    cutEvent = true;
                    cutDone = true;
                }
                if (t >= WIPE_S) next(Phase.FISH);
                break;
            case LIFT:
                t += dt;
                if (t >= LIFT_S) {
                    next(Phase.SAIL);
                    liftedEvent = true;
                    active = -1;
                    ring = 0f;
                    ringSpot = -1;
                }
                break;
            default:
                break;
        }
    }

    private boolean cutDone;

    private void next(Phase p) {
        phase = p;
        t = 0f;
        if (p == Phase.WIPE_OUT) cutDone = false;
    }

    /** Called when the fishing at the active spot is over: marks it visited and lifts the anchor. */
    public void finishFishing() {
        if (phase != Phase.FISH) return;
        if (active >= 0) {
            spots.get(active).visited = true;
            spots.get(active).fished = true;
        }
        next(Phase.LIFT);
    }

    public Phase phase() {
        return phase;
    }

    /** @return the spot being fished or approached, or -1 */
    public int active() {
        return active;
    }

    /** @return the spot whose ring is showing, or -1 */
    public int ringSpot() {
        return ringSpot;
    }

    /** @return 0..1 how far the 1.2 s inside the ring has got */
    public float ringProgress() {
        return Math.min(1f, ring / RING_HOLD_S);
    }

    /** @return true while the boat holds still for the anchor (the boat is anchored from the start of EASE until the lift ends) */
    public boolean anchored() {
        return phase == Phase.EASE || phase == Phase.SIDE || phase == Phase.WIPE_OUT || phase == Phase.FISH || phase == Phase.LIFT && t < LIFT_S;
    }

    /** @return true while the camera should be at the side of the boat */
    public boolean sideView() {
        return phase == Phase.SIDE || phase == Phase.WIPE_OUT && t < WIPE_S * 0.5f;
    }

    /** @return true when the view is the first-person one (after the cut, while fishing) */
    public boolean firstPerson() {
        return phase == Phase.FISH || phase == Phase.WIPE_OUT && t >= WIPE_S * 0.5f;
    }

    /** @return the water-coloured wipe, 0 clear .. 1 covers the screen (peaks at the cut) */
    public float wipe() {
        if (phase != Phase.WIPE_OUT) return 0f;
        float u = t / WIPE_S;
        return u < 0.5f ? u * 2f : (1f - u) * 2f;
    }

    /** @return false only while the arrival plays: the round timer waits then */
    public boolean timerRunning() {
        return phase == Phase.SAIL || phase == Phase.FISH;
    }

    /** @return true once, when the anchor drops (play the chain sound and a splash) */
    public boolean takeAnchorEvent() {
        boolean e = anchorEvent;
        anchorEvent = false;
        return e;
    }

    /** @return true once, at the moment of the cut */
    public boolean takeCutEvent() {
        boolean e = cutEvent;
        cutEvent = false;
        return e;
    }

    /** @return true once, when the chase view is back */
    public boolean takeLiftedEvent() {
        boolean e = liftedEvent;
        liftedEvent = false;
        return e;
    }
}
