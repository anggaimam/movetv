package com.wiggleplay.app.games.fishing;

/**
 * F-07: the chase camera of the fishing boat. Plain Java, allocation free.
 *
 * <p>It sits {@link #DIST} m behind and {@link #HEIGHT} m above the boat and looks {@link #AHEAD} m in front of it. Its heading follows
 * the boat's with a lag (time constant {@link #LAG_S}); it banks with 30% of the boat's roll; it never goes under the water or the ground
 * (it is lifted, and pulled in when a hill is in the way). For the spot approach (F-09) it can swing round to a side view over 1 s.
 * Heading convention as in BoatModel: (sin yaw, cos yaw) in (x, z).
 */
public final class BoatCamera {
    /** Distance behind the boat, height above the lake level of the boat, look-ahead, all metres. */
    public static final float DIST = 11f, HEIGHT = 5f, AHEAD = 6f;
    /** Vertical field of view, degrees. */
    public static final float FOV = 62f;
    /** Heading lag, seconds (time constant). */
    public static final float LAG_S = 0.6f;
    /** Share of the boat's roll the camera takes. */
    public static final float ROLL_SHARE = 0.3f;
    /** Least height of the eye above the water or ground, metres. */
    public static final float CLEARANCE = 1.2f;
    /** Seconds for the swing into the side view. */
    public static final float SWING_S = 1f;

    /** The highest of water surface and ground at a point. */
    public interface Floor {
        /**
         * @param x east
         * @param z south
         * @return height in metres
         */
        float top(float x, float z);
    }

    /** The eye, the point looked at, the bank angle (radians, same sign as the boat roll) and the field of view. */
    public float eyeX, eyeY, eyeZ, targetX, targetY, targetZ, roll, fov = FOV;

    private float yaw, swing, swingTarget, side = 1f;

    /**
     * Puts the camera straight behind a boat.
     * @param x boat east
     * @param y boat height
     * @param z boat south
     * @param yawRad boat heading
     * @param floor ground and water
     */
    public void reset(float x, float y, float z, float yawRad, Floor floor) {
        yaw = yawRad;
        swing = swingTarget = 0f;
        compute(x, y, z, 0f, floor);
    }

    /**
     * Asks for the side view (or the chase view again).
     * @param on true to swing to the side
     * @param sideSign +1 looks at the boat from its left (+x when it heads +z), -1 from its right
     */
    public void setSideView(boolean on, float sideSign) {
        swingTarget = on ? 1f : 0f;
        if (on) side = sideSign >= 0f ? 1f : -1f;
    }

    /** @return 0 chase view .. 1 side view */
    public float swing() {
        return swing;
    }

    /** @return the camera's own heading, radians */
    public float yaw() {
        return yaw;
    }

    /**
     * Advances the camera.
     * @param dt seconds
     * @param x boat east
     * @param y boat height (heave)
     * @param z boat south
     * @param yawRad boat heading
     * @param boatRoll boat roll, radians
     * @param floor ground and water
     */
    public void update(float dt, float x, float y, float z, float yawRad, float boatRoll, Floor floor) {
        float d = yawRad - yaw;
        d = (float) (d - 2.0 * Math.PI * Math.floor((d + Math.PI) / (2.0 * Math.PI)));
        yaw += d * (1f - (float) Math.exp(-dt / LAG_S));
        float step = dt / SWING_S;
        if (swing < swingTarget) swing = Math.min(swingTarget, swing + step);
        else if (swing > swingTarget) swing = Math.max(swingTarget, swing - step);
        compute(x, y, z, boatRoll, floor);
    }

    private void compute(float x, float y, float z, float boatRoll, Floor floor) {
        float k = swing * swing * (3f - 2f * swing);
        float a = yaw + side * k * (float) (Math.PI * 0.5);
        float sy = (float) Math.sin(a), cy = (float) Math.cos(a);
        float dist = DIST * (1f - 0.25f * k);
        float h = y + HEIGHT * (1f - 0.35f * k);
        float tx = x + (float) Math.sin(yaw) * AHEAD * (1f - k), tz = z + (float) Math.cos(yaw) * AHEAD * (1f - k);
        float ex = x - sy * dist, ez = z - cy * dist, ey = h;
        // pull in while a hill sits between the boat and the eye (not closer than 4 m), then lift above whatever is left
        float cur = dist;
        for (int tries = 0; tries < 6; tries++) {
            boolean blocked = false;
            for (int i = 1; i <= 6; i++) {
                float f = i / 6f;
                float px = x + (ex - x) * f, pz = z + (ez - z) * f;
                float lineY = y + 1.5f + (ey - y - 1.5f) * f;
                if (floor.top(px, pz) + CLEARANCE > lineY && f > 0.34f) {
                    blocked = true;
                    break;
                }
            }
            if (!blocked || cur <= 4f) break;
            cur = Math.max(4f, cur - 2f);
            ex = x - sy * cur;
            ez = z - cy * cur;
        }
        float min = floor.top(ex, ez) + CLEARANCE;
        if (ey < min) ey = min;
        eyeX = ex;
        eyeY = ey;
        eyeZ = ez;
        targetX = tx;
        targetZ = tz;
        targetY = y + 1.5f;
        roll = boatRoll * ROLL_SHARE;
    }
}
