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

    /** Reads the signed shore distance (water negative). */
    public interface Shore {
        /**
         * @param x east
         * @param z south
         * @return metres, water negative
         */
        float dist(float x, float z);
    }

    /** Where the eye stands along the boat: +1 bow, -1 stern, 0 not chosen yet. Sticky so that a turning hull does not flip the view. */
    private int end;
    private float endSpotX = 1e9f, endSpotZ = 1e9f;
    /** The eye is this far from the middle of the 8.5 m hull: beyond the cabin, at the bow or the stern. */
    public static final float END_DIST = 3.7f;
    /** The high eye over the boat: this far behind the middle (towards the stern of the view) and this high above the water line. */
    public static final float BACK_DIST = 3.2f, EYE_UP = 6.8f;

    /**
     * Looks over the bow or the stern of the anchored boat at open water: towards the school when the water lies that way, else the way
     * with the most water (never at the shore).
     * @param bx boat east
     * @param by boat height
     * @param bz boat south
     * @param boatYaw heading
     * @param spotX where the school is, east
     * @param spotZ where the school is, south
     * @param shore the shore field, or null to look straight at the school
     */
    public void forBoat(float bx, float by, float bz, float boatYaw, float spotX, float spotZ, Shore shore) {
        float dx = spotX - bx, dz = spotZ - bz, l = (float) Math.sqrt(dx * dx + dz * dz);
        float look = l < 1f ? boatYaw : (float) Math.atan2(dx, dz);
        if (shore != null) {
            float best = look, bestScore = -1e9f;
            for (int k = 0; k < 24; k++) {
                float ang = look + (k % 2 == 0 ? 1 : -1) * ((k + 1) / 2) * (float) (Math.PI / 12.0);
                float sc = 1e9f;
                for (float t = 8f; t <= 44f; t += 12f) {
                    sc = Math.min(sc, -shore.dist(spotX + (float) Math.sin(ang) * t, spotZ + (float) Math.cos(ang) * t));
                }
                sc = Math.min(sc, 12f) - Math.abs(wrap(ang - look)) * 1.5f;   // water first, then as close to the school as possible
                if (sc > bestScore) {
                    bestScore = sc;
                    best = ang;
                }
            }
            look = best;
        }
        float lx = (float) Math.sin(look), lz = (float) Math.cos(look);
        float ax = (float) Math.sin(boatYaw), az = (float) Math.cos(boatYaw);
        float dot = lx * ax + lz * az;
        if (end == 0 || Math.abs(spotX - endSpotX) + Math.abs(spotZ - endSpotZ) > 1f || Math.abs(dot) > 0.35f) {
            end = dot >= 0f ? 1 : -1;
            endSpotX = spotX;
            endSpotZ = spotZ;
        }
        // from above and behind: the eye hangs over the stern side, higher than the cabin roof and the mast, so the whole boat stays in the picture
        eyeX = bx - ax * BACK_DIST * end;
        eyeY = by + EYE_UP;
        eyeZ = bz - az * BACK_DIST * end;
        yaw = look;
        targetX = eyeX + lx * 30f;
        targetY = -2.5f;   // tilted down so the bow and the deck are at the bottom of the picture
        targetZ = eyeZ + lz * 30f;
        if (shore == null) {
            targetX = spotX;
            targetZ = spotZ;
            yaw = (float) Math.atan2(spotX - eyeX, spotZ - eyeZ);
        }
    }

    /** @return +1 when the eye stands at the bow, -1 at the stern */
    public int end() {
        return end >= 0 ? 1 : -1;
    }

    private static float wrap(float a) {
        return (float) (a - 2.0 * Math.PI * Math.floor((a + Math.PI) / (2.0 * Math.PI)));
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
