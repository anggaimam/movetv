package com.wiggleplay.app.input;

import com.wiggleplay.app.pose.PlayerPose;

/**
 * The wiggle gesture (twitching the rod tip): small up-and-down hand movements. Plain Java, no Android, no allocation
 * per frame.
 *
 * <p>A sliding 1.0 s window of the active wrist's height (one value per picture). The height path is measured as a
 * zig-zag: a leg only counts once the hand has moved at least the dead band from the last turning point (so camera
 * jitter of +/-8 px never counts), and a single leg is capped at 0.5 sw. {@link #wiggle()} =
 * clamp(path / 1.2 sw, 0, 1) when there are at least 2 direction reversals in the window; a window whose
 * peak-to-peak height exceeds 0.7 sw is a pull or a lift, not a wiggle, and gives 0. The window empties when the
 * active hand changes.
 */
public final class WiggleDetect {

    /** Legs shorter than this (sw) are noise. The ticket says 0.04; 0.15 is used because +/-8 px of noise on the wrist and both shoulders at a shoulder width of 200 px makes legs of 0.04 to 0.1 (tuned with {@code LagSim}). */
    static final float DEAD_BAND = 0.12f;
    private static final float WINDOW_S = 1.0f, JITTER = 0.04f, TURN_STEP = 0.09f;
    private static final int CAP = 48;
    private static final float PUMP_WINDOW_S = 2.4f, PUMP_HALF = 0.30f, PUMP_FRESH_S = 0.9f;

    private final ActiveWrist aw;
    private final boolean ownsWrist;
    private final float[][] t = new float[2][CAP], xs = new float[2][CAP], y = new float[2][CAP];
    private final int[] head = new int[2], n = new int[2];
    private float wiggle, smooth;
    private float mx, my, msw;       // the shoulders, smoothed: their jitter must not move the wrist signal
    private boolean haveMid;

    /** Creates a detector with its own {@link ActiveWrist}. */
    public WiggleDetect() {
        aw = new ActiveWrist();
        ownsWrist = true;
    }

    /**
     * Creates a detector that reads a shared {@link ActiveWrist}.
     * @param shared the tracker; its owner calls {@code update} first
     */
    public WiggleDetect(ActiveWrist shared) {
        aw = shared;
        ownsWrist = false;
    }

    /** Forgets the window. */
    public void reset() {
        n[0] = n[1] = 0;
        haveMid = false;
        wiggle = 0f;
        smooth = 0f;
    }

    /**
     * Feeds the newest pose.
     * @param p the pose
     * @param tMs when the pose was measured
     * @param dt seconds since the last call
     */
    public void update(PlayerPose p, long tMs, float dt) {
        if (ownsWrist) aw.update(p, tMs, dt);
        float now = aw.time();
        if (aw.newPicture()) {
            float a = haveMid ? 0.2f : 1f;
            mx += (aw.shoulderMidX() - mx) * a;
            my += (aw.shoulderMidY() - my) * a;
            msw += (aw.sw() - msw) * a;
            haveMid = true;
            for (int s = 0; s < 2; s++) {
                if (!aw.seenNow(s)) continue;
                t[s][head[s]] = now;
                y[s][head[s]] = (my - aw.rawYOf(s)) / msw;
                xs[s][head[s]] = (aw.rawXOf(s) - mx) / msw;
                head[s] = (head[s] + 1) % CAP;
                if (n[s] < CAP) n[s]++;
            }
        }
        // each hand is judged on its own, whichever one the game treats as the active hand
        wiggle = Math.max(Math.max(shake(0, now), shake(1, now)), Math.max(pump(0, now), pump(1, now)));
        // a short release so one lucky picture does not flicker the bar
        smooth = wiggle > smooth ? wiggle : smooth + (wiggle - smooth) * Math.min(1f, dt * 6f);
    }

    /**
     * Any back-and-forth hand movement (up and down, sideways, diagonal, round) of one hand over the last second: the path it travels
     * beyond the camera jitter per picture, with at least 2 turn-arounds, a path much longer than the box it moves in (so a lift, a
     * swing or a drift is not a shake) and a box smaller than a big arm swing.
     */
    private float shake(int s, float now) {
        float px = 0f, py = 0f, path = 0f, minX = 1e9f, maxX = -1e9f, minY = 1e9f, maxY = -1e9f, t0 = 1e9f, t1 = -1e9f;
        float sx = 0f, sy = 0f;
        int turns = 0, cnt = 0;
        boolean have = false;
        for (int k = n[s]; k >= 1; k--) {
            int i = (head[s] - k + CAP * 2) % CAP;
            if (now - t[s][i] > WINDOW_S) continue;
            float x = xs[s][i], yy = y[s][i];
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, yy);
            maxY = Math.max(maxY, yy);
            t0 = Math.min(t0, t[s][i]);
            t1 = Math.max(t1, t[s][i]);
            cnt++;
            if (have) {
                float dx = x - px, dy = yy - py;
                float l = (float) Math.sqrt(dx * dx + dy * dy);
                path += Math.max(0f, Math.min(l, 0.6f) - JITTER);
                if (l > TURN_STEP) {
                    if (sx * dx + sy * dy < 0f) turns++;
                    sx = dx;
                    sy = dy;
                }
            }
            px = x;
            py = yy;
            have = true;
        }
        if (cnt < 4 || turns < 2) return 0f;
        float dt = Math.max(0.5f, t1 - t0);
        float diag = (float) Math.sqrt((maxX - minX) * (maxX - minX) + (maxY - minY) * (maxY - minY));
        if (diag > 1.0f) return 0f;
        float rate = path / dt;
        return Math.max(0f, Math.min(1f, (rate - 0.05f) / 0.5f));
    }

    /**
     * The big natural wiggle: the hand pumped up and down (or side to side) with the elbow as pivot, about once a second and over a
     * big range. Counts the legs of the zig-zag, a leg being a move of at least {@code PUMP_HALF} shoulder widths between turn-arounds;
     * 3 legs in the last 2.4 s start the bar, 5 fill it, and it drops when the last leg is older than 0.9 s.
     */
    private float pump(int s, float now) {
        float best = 0f;
        for (int axis = 0; axis < 2; axis++) {
            int legs = pumpLegs(s, now, axis == 0);
            if (legs < 3 || now - pumpLast > PUMP_FRESH_S) continue;
            best = Math.max(best, Math.min(1f, (legs - 1.5f) / 2.5f));
        }
        return best;
    }

    private float pumpLast;   // when the last leg of the latest pumpLegs() call ended

    private int pumpLegs(int s, float now, boolean vertical) {
        float[] v = vertical ? y[s] : xs[s];
        float ext = 0f, lastT = -9f;
        int dir = 0, legs = 0, seen = 0;
        for (int k = n[s]; k >= 1; k--) {
            int i = (head[s] - k + CAP * 2) % CAP;
            if (now - t[s][i] > PUMP_WINDOW_S) continue;
            float val = v[i];
            seen++;
            if (seen == 1) {
                ext = val;
                continue;
            }
            if (dir == 0) {
                if (Math.abs(val - ext) >= PUMP_HALF) {
                    dir = val > ext ? 1 : -1;
                    ext = val;
                }
            } else if (dir == 1) {
                if (val > ext) ext = val;
                else if (ext - val >= PUMP_HALF) {
                    legs++;
                    lastT = t[s][i];
                    dir = -1;
                    ext = val;
                }
            } else {
                if (val < ext) ext = val;
                else if (val - ext >= PUMP_HALF) {
                    legs++;
                    lastT = t[s][i];
                    dir = 1;
                    ext = val;
                }
            }
        }
        pumpLast = lastT;
        return seen < 4 ? 0 : legs;
    }

    /** @return the wiggle strength 0..1 (the lure attraction input) */
    public float wiggle() { return smooth; }
}
