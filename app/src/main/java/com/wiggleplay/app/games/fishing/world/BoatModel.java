package com.wiggleplay.app.games.fishing.world;

/**
 * The arcade boat: not a simulation. The game keeps it cruising and the child steers (-1..1). Heading convention as in
 * {@link LakeMap}: (sin yaw, cos yaw) in (x, z). Roll is positive when the boat leans towards +yaw side of the turn
 * (outside of a left turn); pitch is positive bow up; heave is metres of the hull centre above the lake level.
 * Allocation free after construction.
 */
public final class BoatModel {
    /** Cruise speed on Medium and Hard, m/s. */
    public static final float CRUISE = 10f;
    /** Cruise speed on Easy, m/s. */
    public static final float CRUISE_EASY = 9f;
    private static final float ACCEL = 2.5f, MAX_TURN_DEG = 38f, YAW_TAU = 0.35f, PUSH_DEG = 25f;
    private static final float LOOK = 12f, SLOW = 0.3f, MIN_DEPTH = 0.8f;
    private static final float HALF_LEN = 2.5f, HALF_WID = 1.2f;

    private final WorldData wd;
    private final WaveField waves;
    private final float[] tmp = new float[2];

    private float x, z, yaw, speed, roll, pitch, heave, turnRate;
    private float cruise = CRUISE;
    private boolean anchored, holding;
    private float stopRate, time;

    /**
     * Creates a boat.
     * @param wd the world
     * @param waves the wave field (for roll, pitch and heave)
     * @param x start east
     * @param z start south
     * @param yawDeg start heading, degrees
     */
    public BoatModel(WorldData wd, WaveField waves, float x, float z, float yawDeg) {
        this.wd = wd;
        this.waves = waves;
        this.x = x;
        this.z = z;
        this.yaw = (float) Math.toRadians(yawDeg);
        this.speed = cruise;
    }

    /**
     * Sets the cruise speed for the difficulty.
     * @param easy true for 9 m/s, false for 10 m/s
     */
    public void setEasy(boolean easy) {
        cruise = easy ? CRUISE_EASY : CRUISE;
    }

    private float speedScale = 1f;
    private boolean brake;

    /**
     * Brakes the boat to a stop while true (the child holds both hands up); it sails on again when released.
     * @param on true to brake
     */
    public void setBrake(boolean on) {
        brake = on;
    }


    /**
     * Scales the cruise speed (the approach to a fishing spot slows the boat to about half; 1 is full cruise).
     * @param scale 0.3 to 1
     */
    public void setSpeedScale(float scale) {
        speedScale = Math.max(0.3f, Math.min(1f, scale));
    }

    /** Stops the boat in 1.5 seconds and ignores steering until {@link #resume()}. */
    public void anchor() {
        anchored = true;
        holding = false;
        stopRate = speed / 1.5f;
    }

    /** Keeps the position with a gentle bob (like {@link #anchor()}, plus the bob). */
    public void hold() {
        anchor();
        holding = true;
    }

    /** Cruises again after an anchor or hold. */
    public void resume() {
        anchored = false;
        holding = false;
    }

    /** @return whether the boat is anchored or holding */
    public boolean isAnchored() {
        return anchored;
    }

    /** The drawn ship is 8.5 m long: the boat's middle keeps this far from the land so that the bow and stern never reach the shore (F-07). */
    private static final float STANDOFF = 3.5f;
    private float blockedT;

    private boolean ok(float px, float pz) {
        return shoreD(px, pz) < -STANDOFF && wd.depthAt(px, pz) >= MIN_DEPTH && !wd.pierBlocked(px, pz);
    }

    /** Shore distance with an invisible shore all round the play circle: the far land and sky past the data are never reached. */
    private float shoreD(float px, float pz) {
        float sd = wd.shoreDist(px, pz);
        float r = (float) Math.hypot(px, pz), edge = WorldData.PLAY_R - 140f;
        return r > edge - 60f ? Math.max(sd, (r - edge) * 0.5f - STANDOFF) : sd;
    }

    private float shoreAhead(float yawRad, float dist) {
        return shoreD(x + (float) Math.sin(yawRad) * dist, z + (float) Math.cos(yawRad) * dist);
    }

    /**
     * Advances the boat.
     * @param dt seconds (at most 0.05)
     * @param steer Lean, -1..1 (positive turns towards +yaw)
     * @param t the water clock in seconds (same as the shader)
     */
    public void update(float dt, float steer, float t) {
        time = t;
        steer = Math.max(-1f, Math.min(1f, steer));
        float pushDeg = 0f;
        if (anchored) {
            speed = Math.max(0f, speed - stopRate * dt);
            steer = 0f;
        } else {
            float target = brake ? 0f : cruise * speedScale;
            float sh = shoreAhead(yaw, LOOK);
            float depth = wd.depthAt(x + (float) Math.sin(yaw) * LOOK, z + (float) Math.cos(yaw) * LOOK);
            if (sh > -4f || depth < 1.5f) {
                target = cruise * SLOW;
            }
            float near = depth < 1.5f ? 1f : Math.max(0f, Math.min(1f, (sh + 12f) / 8f));
            if (near > 0f) {
                // turn away only while the heading still points towards the land; stop when it runs along the shore
                float gx = shoreD(x + 4f, z) - shoreD(x - 4f, z), gz = shoreD(x, z + 4f) - shoreD(x, z - 4f);
                float gl = (float) Math.sqrt(gx * gx + gz * gz);
                if (gl > 1e-3f) {
                    gx /= gl;
                    gz /= gl;
                    float sy0 = (float) Math.sin(yaw), cy0 = (float) Math.cos(yaw);
                    float into = sy0 * gx + cy0 * gz;
                    float deriv = cy0 * gx - sy0 * gz;
                    float amount = Math.max(0f, Math.min(1f, (into + 0.1f) / 0.5f));
                    pushDeg = (deriv > 0f ? -1f : 1f) * PUSH_DEG * near * amount;
                }
            }
            if (speed < target) speed = Math.min(target, speed + ACCEL * dt);
            else speed = Math.max(target, speed - ACCEL * dt);
        }
        float want = steer * MAX_TURN_DEG * Math.min(1f, speed / cruise);
        turnRate += (want - turnRate) * (1f - (float) Math.exp(-dt / YAW_TAU));
        float totalDeg = turnRate + pushDeg;
        if (blockedT > 0.25f && !anchored) {
            // jammed against the shore or a shoal: turn towards the most open water until the bow is free (F-07: never trapped)
            float best = yaw, bestScore = -1e9f;
            for (int k = 0; k < 12; k++) {
                float ang = k * (float) (Math.PI / 6.0);
                float px = x + (float) Math.sin(ang) * 10f, pz = z + (float) Math.cos(ang) * 10f;
                float sc = Math.min(-shoreD(px, pz) - STANDOFF, wd.depthAt(px, pz) - MIN_DEPTH);
                if (wd.pierBlocked(px, pz)) sc = -50f;
                if (sc > bestScore) {
                    bestScore = sc;
                    best = ang;
                }
            }
            float dy = best - yaw;
            dy = (float) (dy - 2.0 * Math.PI * Math.floor((dy + Math.PI) / (2.0 * Math.PI)));
            float lim = (float) Math.toRadians(70.0) * dt;
            yaw += Math.max(-lim, Math.min(lim, dy));
        } else {
            yaw += (float) Math.toRadians(totalDeg) * dt;
        }

        float sy = (float) Math.sin(yaw), cy = (float) Math.cos(yaw);
        float nx = x + sy * speed * dt, nz = z + cy * speed * dt;
        if (!ok(nx, nz)) {
            // project the move along the shore tangent
            float gx = shoreD(x + 4f, z) - shoreD(x - 4f, z), gz = shoreD(x, z + 4f) - shoreD(x, z - 4f);
            float gl = (float) Math.sqrt(gx * gx + gz * gz);
            float dx = nx - x, dz = nz - z;
            if (gl > 1e-4f) {
                gx /= gl;
                gz /= gl;
                float into = dx * gx + dz * gz;
                if (into > 0f) {
                    dx -= gx * into;
                    dz -= gz * into;
                }
                // also nudge a little back towards the water so the boat does not creep into the shallows
                dx -= gx * 0.05f * speed * dt;
                dz -= gz * 0.05f * speed * dt;
            }
            nx = x + dx;
            nz = z + dz;
            if (!ok(nx, nz)) {
                nx = x;
                nz = z;
            }
        }
        float moved = (nx - x) * (nx - x) + (nz - z) * (nz - z);
        blockedT = (!anchored && speed > 0.5f && moved < 1e-6f) ? blockedT + dt : 0f;
        x = nx;
        z = nz;

        // attitude from the waves: bow, stern, two sides
        float bx = x + sy * HALF_LEN, bz = z + cy * HALF_LEN, sx = x - sy * HALF_LEN, sz = z - cy * HALF_LEN;
        float lx = x - cy * HALF_WID, lz = z + sy * HALF_WID, rx = x + cy * HALF_WID, rz = z - sy * HALF_WID;
        float hb = wave(bx, bz), hs = wave(sx, sz), hl = wave(lx, lz), hr = wave(rx, rz);
        float targetPitch = (float) Math.atan2(hb - hs, 2f * HALF_LEN);
        float waveRoll = (float) Math.atan2(hl - hr, 2f * HALF_WID);
        float lean = Math.max(-9f, Math.min(9f, -totalDeg * 0.35f));
        float targetRoll = (float) Math.toRadians(lean) + waveRoll;
        float f = 1f - (float) Math.exp(-dt / 0.25f);
        roll += (targetRoll - roll) * f;
        pitch += (targetPitch - pitch) * f;
        heave = (hb + hs + hl + hr) * 0.25f + (holding ? 0.03f * (float) Math.sin(time * 1.3f) : 0f);
    }

    private float wave(float px, float pz) {
        return waves.height(px, pz, time, wd.depthAt(px, pz));
    }

    /** @return east, metres */
    public float x() { return x; }

    /** @return south, metres */
    public float z() { return z; }

    /** @return heading, radians */
    public float yaw() { return yaw; }

    /** @return speed, m/s */
    public float speed() { return speed; }

    /** @return roll, radians */
    public float roll() { return roll; }

    /** @return pitch, radians */
    public float pitch() { return pitch; }

    /** @return heave, metres */
    public float heave() { return heave; }

    /** @return current turn rate without the shore push, degrees per second */
    public float turnRateDeg() { return turnRate; }
}
