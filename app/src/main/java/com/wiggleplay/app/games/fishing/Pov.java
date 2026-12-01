package com.wiggleplay.app.games.fishing;

import com.wiggleplay.app.games.fishing.dress.Pier;

/** Where the first-person camera stands at a spot (plain Java): at the bow of the anchored boat, or on the deck at the end of a pier. */
public final class Pov {
    /** The pier cast may turn this far (radians) either side of the pier's direction: only the water side is open. */
    public static final float PIER_CAST_HALF = (float) Math.toRadians(75.0);
    /** Eye height above the deck or the bow seat. */
    public static final float EYE_ABOVE = 1.5f;

    /** Camera position, look-at point and heading (radians) of the middle of the cast range. */
    public float eyeX, eyeY, eyeZ, targetX, targetY, targetZ, yaw;

    /**
     * The bow seat of the boat.
     * @param bx boat east
     * @param by boat height
     * @param bz boat south
     * @param boatYaw heading
     * @param spotX where the school is, east
     * @param spotZ where the school is, south
     */
    public void forBoat(float bx, float by, float bz, float boatYaw, float spotX, float spotZ) {
        eyeX = bx + (float) Math.sin(boatYaw) * 2.8f;
        eyeY = by + 2.6f;
        eyeZ = bz + (float) Math.cos(boatYaw) * 2.8f;
        targetX = spotX;
        targetY = 0f;
        targetZ = spotZ;
        yaw = (float) Math.atan2(spotX - eyeX, spotZ - eyeZ);
    }

    /**
     * Standing at the water end of a pier, looking out along it.
     * @param p the pier
     * @param spotX the spot east (picks which end is the water end)
     * @param spotZ the spot south
     */
    public void forPier(Pier p, float spotX, float spotZ) {
        float[] a = p.pts;
        int n = a.length / 2;
        float d0 = (float) Math.hypot(a[0] - spotX, a[1] - spotZ), d1 = (float) Math.hypot(a[(n - 1) * 2] - spotX, a[(n - 1) * 2 + 1] - spotZ);
        int end = d0 < d1 ? 0 : n - 1, prev = d0 < d1 ? 1 : n - 2;
        float ex = a[end * 2], ez = a[end * 2 + 1], dx = ex - a[prev * 2], dz = ez - a[prev * 2 + 1];
        float l = (float) Math.sqrt(dx * dx + dz * dz);
        if (l < 1e-3f) {
            dx = 0f;
            dz = 1f;
            l = 1f;
        }
        dx /= l;
        dz /= l;
        eyeX = ex - dx * 0.8f;
        eyeZ = ez - dz * 0.8f;
        eyeY = p.deckY + EYE_ABOVE;
        targetX = ex + dx * 25f;
        targetZ = ez + dz * 25f;
        targetY = 0f;
        yaw = (float) Math.atan2(dx, dz);
    }

    /**
     * Keeps a cast direction on the water side of the pier.
     * @param castYaw the wanted heading
     * @param centreYaw the pier direction ({@link #yaw})
     * @return the heading limited to the centre plus or minus {@link #PIER_CAST_HALF}
     */
    public static float clampCast(float castYaw, float centreYaw) {
        float d = (float) Math.atan2(Math.sin(castYaw - centreYaw), Math.cos(castYaw - centreYaw));
        d = Math.max(-PIER_CAST_HALF, Math.min(PIER_CAST_HALF, d));
        return centreYaw + d;
    }
}
