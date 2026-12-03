package com.wiggleplay.app.gl.fishing;

/** What the GL thread needs to draw one frame; filled by the scene on the main thread. */
public final class FishFrame {
    /** Camera position and look-at point, metres (x east, y up, z south). */
    public float eyeX, eyeY, eyeZ, targetX, targetY, targetZ;
    /** Vertical field of view, degrees. */
    public float fovY = 60f;
    /** Water clock in seconds (the same clock the boat uses for the waves). */
    public float time;
    /** Boat position and speed for the wake. */
    public float boatX, boatZ, boatSpeed;
    /** Camera bank, radians (positive tilts the up vector towards the camera's left, like the boat roll). */
    public float camRoll;
    /** Foam ribbons behind the boat: left arm, right arm, stern churn. Per point x, y, z, half width, alpha, distance along (m). */
    public static final int RIBBONS = 3, RIB_PTS = 30, RIB_F = 6;
    public final float[] rib = new float[RIBBONS * RIB_PTS * RIB_F];
    public final int[] ribN = new int[RIBBONS];
    /** Foam grains on the water (the wake): x, y, z, size (half width, m), alpha, seed per grain. */
    public static final int FOAM = 1100;
    public final float[] foam = new float[FOAM * 6];
    public int foamN;
    /** The ship: draw it, where (hull origin at the water line), heading, pitch (bow up), roll, lamp 0..1. */
    public boolean boat;
    /** When above 0 the ship is drawn only below this height (ship-local metres): first person shows the rim but not the mast. */
    public float boatCut;
    public float shipX, shipY, shipZ, shipYaw, shipPitch, shipRoll, lamp;
    /** Boat particles (spray, foam): x, y, z, size, alpha per particle. */
    public static final int PARTICLES = 80;
    public final float[] part = new float[PARTICLES * 5];
    public int partN;
    /** Draw the terrain, the far ring and the water. */
    public boolean terrain = true, far = true, water = true;
    /** Lake dressing: draw it, the sky and light of the moment, the birds (x, y, z, yaw, flap phase, kind per bird). */
    public boolean dress;
    /** Which parts of the dressing to draw (for the speed test): 1 trees, 2 buildings, piers and hotel, 4 birds and waterfalls. */
    public int dressMask = 7;
    public final float[] skyTop = {0.30f, 0.55f, 0.88f}, skyHorizon = {0.78f, 0.88f, 0.96f}, sunDir = {0.387f, 0.773f, 0.435f}, tint = {1f, 1f, 1f};
    public static final int BIRDS = 14, BIRD_F = 6;
    public final float[] bird = new float[BIRDS * BIRD_F];
    public int birdN;
    /**
     * Fish (catches and school shadows), per fish: species (the {@code Species} ordinal), level (0 near, 1 mid, 2 far, -1 by distance), x, y, z,
     * heading (radians), pitch (nose up), length (m), bend amplitude (degrees, 0 = still), phase of the wobble (radians), shadow strength
     * (0 = real colours, 1 = a dark silhouette), seed of the colour jitter.
     */
    public static final int FISH = 16, FISH_F = 12;
    public final float[] fish = new float[FISH * FISH_F];
    public int fishN;
    /** One prop (a lure on its platform) drawn with the palette texture: mesh file stem (null = none), position, heading, scale. */
    public String propName;
    public float propX, propY, propZ, propYaw, propPitch, propScale = 1f;
    /** Draw 10 markers at the CPU wave height ahead of the camera (the CPU/GPU agreement check). */
    public boolean markers;
    /** Water fragment shader: 0 full, 1 lite, 2 flat colour (speed test). */
    public int waterMode;
    /** Water speed-test switches: 1 no frame, 2 no rings, 4 no vertex upload, 8 no blending, 16 no sines, 32 no CPU grid update, 64 depth test off, 128/256/512 only ring 0/1/2. */
    public int waterDebug;

    /**
     * Copies another frame.
     * @param o the source
     */
    public void set(FishFrame o) {
        eyeX = o.eyeX;
        eyeY = o.eyeY;
        eyeZ = o.eyeZ;
        targetX = o.targetX;
        targetY = o.targetY;
        targetZ = o.targetZ;
        fovY = o.fovY;
        time = o.time;
        boatX = o.boatX;
        boatZ = o.boatZ;
        boatSpeed = o.boatSpeed;
        camRoll = o.camRoll;
        System.arraycopy(o.rib, 0, rib, 0, rib.length);
        System.arraycopy(o.ribN, 0, ribN, 0, RIBBONS);
        foamN = o.foamN;
        System.arraycopy(o.foam, 0, foam, 0, foamN * 6);
        boat = o.boat;
        boatCut = o.boatCut;
        shipX = o.shipX;
        shipY = o.shipY;
        shipZ = o.shipZ;
        shipYaw = o.shipYaw;
        shipPitch = o.shipPitch;
        shipRoll = o.shipRoll;
        lamp = o.lamp;
        partN = o.partN;
        System.arraycopy(o.part, 0, part, 0, partN * 5);
        dress = o.dress;
        dressMask = o.dressMask;
        System.arraycopy(o.skyTop, 0, skyTop, 0, 3);
        System.arraycopy(o.skyHorizon, 0, skyHorizon, 0, 3);
        System.arraycopy(o.sunDir, 0, sunDir, 0, 3);
        System.arraycopy(o.tint, 0, tint, 0, 3);
        birdN = o.birdN;
        fishN = o.fishN;
        System.arraycopy(o.fish, 0, fish, 0, fishN * FISH_F);
        propName = o.propName;
        propX = o.propX;
        propY = o.propY;
        propZ = o.propZ;
        propYaw = o.propYaw;
        propPitch = o.propPitch;
        propScale = o.propScale;
        System.arraycopy(o.bird, 0, bird, 0, birdN * BIRD_F);
        terrain = o.terrain;
        far = o.far;
        water = o.water;
        markers = o.markers;
        waterMode = o.waterMode;
        waterDebug = o.waterDebug;
    }
}
