package com.wiggleplay.app.input;

import com.wiggleplay.app.pose.Kp;
import com.wiggleplay.app.pose.Keypoint;
import com.wiggleplay.app.pose.PlayerPose;
import com.wiggleplay.app.pose.PoseFrame;

/**
 * The aim while fighting a fish: where the child points the rod while cranking. Plain Java, no Android, no allocation
 * per frame.
 *
 * <p>{@link #aim()} = the centre of the cranking circles ({@link CycleDetect#centreX()}), smoothed over 0.2 s and
 * lead-compensated against the camera delay: smoothed + {@value #LEAD_S} s x the smoothed velocity, the correction clamped
 * to +/-0.25. In <b>two-hand mode</b> ({@link #setTwoHandMode}) the x of the hand that is <em>not</em> cranking is
 * used when both wrists are above the hips (a two-handed rod hold); otherwise the circle centre is used. Both modes
 * are implemented; the gesture lab (F-02) picks the default.
 */
public final class AimFollow {

    static final float LEAD_S = 0.8f;
    /** The directly measured other hand needs only the camera-delay lead (a bigger one amplifies its noise). */
    static final float LEAD_TWO_S = 0.15f;
    static final float SMOOTH_S = 0.2f;
    private static final float MAX_LEAD = 0.25f, AIM_DIV = 0.9f;

    private final ActiveWrist aw;
    private final CycleDetect cycle;
    private final boolean owns;
    private boolean twoHand;
    /** Lowest wrist confidence to point with (lower than for the winding hand: a ring that flickers is worse than a rough one). */
    private static final float POINT_CONF = 0.15f, HOLD_S = 0.6f, STAGE_MID = 960f, STRIP_HALF = 500f;
    private float smooth, vel, aim, other, otherX, otherY, lostT;
    private boolean haveOther, init;

    /** Creates a detector with its own {@link ActiveWrist} and {@link CycleDetect}. */
    public AimFollow() {
        aw = new ActiveWrist();
        cycle = new CycleDetect(aw);
        owns = true;
    }

    /**
     * Creates a detector that reads shared trackers; their owner updates them first.
     * @param shared the wrist tracker
     * @param cycleDetect the crank detector built on that tracker
     */
    public AimFollow(ActiveWrist shared, CycleDetect cycleDetect) {
        aw = shared;
        cycle = cycleDetect;
        owns = false;
    }

    /**
     * Chooses the aim source.
     * @param on true to aim with the hand that is not cranking
     */
    public void setTwoHandMode(boolean on) {
        twoHand = on;
    }

    /** Forgets the smoothing. */
    public void reset() {
        init = false;
        smooth = vel = aim = 0f;
        haveOther = false;
    }

    /**
     * Feeds the newest pose.
     * @param p the pose
     * @param tMs when the pose was measured
     * @param dt seconds since the last call
     */
    public void update(PlayerPose p, long tMs, float dt) {
        if (owns) {
            aw.update(p, tMs, dt);
            cycle.update(p, tMs, dt);
        }
        if (twoHand && aw.newPicture() && p != null && p.present) pickOther(p, dt);
        float raw = cycle.centreX();
        if (twoHand && haveOther) raw = other;
        else if (!twoHand && cycle.rate() < 0.15f && aw.valid()) raw = Math.max(-1f, Math.min(1f, aw.relX() / AIM_DIV));   // not winding: the wrist itself points
        if (!init) {
            init = true;
            smooth = raw;
            vel = 0f;
        } else {
            float a = 1f - (float) Math.exp(-dt / (twoHand && haveOther ? 0.06f : SMOOTH_S));   // the pointer follows the ring almost at once
            float prev = smooth;
            smooth += (raw - smooth) * a;
            vel += ((smooth - prev) / Math.max(dt, 1e-4f) - vel) * (1f - (float) Math.exp(-dt / 0.25f));
        }
        float lead = twoHand && haveOther ? 0f : Math.max(-MAX_LEAD, Math.min(MAX_LEAD, (twoHand ? LEAD_TWO_S : LEAD_S) * vel));   // the triangle stays on the ring
        aim = Math.max(-1f, Math.min(1f, smooth + lead));
    }

    private void pickOther(PlayerPose p, float dt) {
        Keypoint a = p.kps[Kp.L_WRIST], b = p.kps[Kp.R_WRIST];
        boolean okA = PoseFrame.ok(a, POINT_CONF), okB = PoseFrame.ok(b, POINT_CONF);
        Keypoint o = null;
        if (okA) {
            o = a;   // the left wrist points (the right one cranks); only when it is not seen does the other wrist stand in below
        } else if (okA && okB) {
            // the wrist that is not cranking: the one further from the cranking wrist, so it stays right when the hands come close or cross
            o = !aw.valid() ? (a.x < b.x ? a : b)
                    : (Math.hypot(a.x - aw.rawX(), a.y - aw.rawY()) > Math.hypot(b.x - aw.rawX(), b.y - aw.rawY()) ? a : b);
        } else if (okB) {
            Keypoint one = b;
            // a single wrist seen: it points unless it is the cranking one
            if (!aw.valid() || Math.hypot(one.x - aw.rawX(), one.y - aw.rawY()) > 0.5f * aw.sw()) o = one;
        }
        if (o != null) {
            // directly: the triangle sits right above the ring (the strip is 500 px either side of the stage middle)
            other = Math.max(-1f, Math.min(1f, (o.x - STAGE_MID) / STRIP_HALF));
            otherX = o.x;
            otherY = o.y;
            haveOther = true;
            lostT = 0f;
        } else {
            lostT += dt;
            if (lostT > HOLD_S) haveOther = false;   // brief dropouts keep the last point
        }
    }

    /** @return true while a pointing wrist is known (it is drawn with a ring) */
    public boolean hasPoint() { return twoHand && haveOther; }
    /** @return stage x of the pointing wrist */
    public float pointX() { return otherX; }
    /** @return stage y of the pointing wrist */
    public float pointY() { return otherY; }

    /** @return the aim, -1 (left on the screen) to +1, ready to compare with the fish position on the same scale */
    public float aim() { return aim; }
    /** @return the crank detector */
    public CycleDetect cycle() { return cycle; }
}
