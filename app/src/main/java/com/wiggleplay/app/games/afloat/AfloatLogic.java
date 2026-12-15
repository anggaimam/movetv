package com.wiggleplay.app.games.afloat;

import com.wiggleplay.app.games.fruit.HandTrack;

import java.util.Random;

/**
 * The rules of Keepy Uppy ("Keep It Afloat") for one player. Plain Java, no android imports, so it is tested on a
 * laptop. One floaty object slowly sinks; a hand (a little fish) that touches it pushes it up and away from the touch
 * point, like a balloon, and the water slows it down. The push never points downwards. Nothing is ever taken away:
 * on the sea floor nothing is scored and the streak starts again, and after one second a friendly bubble lifts the
 * object so the round never ends.
 *
 * <p>Hooks: (1) rise to the light, reaching the surface is a splash worth 10 and a new object; (2) alternating hands
 * build a combo that multiplies the points of a hit (the same hand twice starts again); (3) glowing rings are worth 5
 * when the object floats through one. About one point per two seconds afloat, with streak bonuses at 10, 20 and 30
 * seconds afloat. Stars come from the share of the round the object was afloat: 1 always, 2 from 40%, 3 from 70%.
 */
public final class AfloatLogic {

    /** Object kinds: pearl, toy boat, starfish, rubber duck, treasure chest. */
    public static final int PEARL = 0, BOAT = 1, STARFISH = 2, DUCK = 3, CHEST = 4, KINDS = 5;

    /** Stage width and the water: where the light is (top) and where the sand is (bottom of a resting object). */
    public static final float STAGE_W = 1920f, SURFACE_Y = 200f, FLOOR_Y = 985f;
    /** Reach of a fish (px added to the object's radius). */
    public static final float HAND_R = 50f;
    /** Points: surface splash, ring, and the streak bonuses at 10, 20, 30 seconds afloat. */
    public static final int SURFACE_POINTS = 10, RING_POINTS = 5;
    /** Seconds afloat that earn a streak bonus, and the bonus. */
    public static final float[] STREAK_AT = {10f, 20f, 30f};
    /** The streak bonuses. */
    public static final int[] STREAK_BONUS = {5, 10, 20};

    static final float FLOOR_WAIT = 1.0f, FLOOR_LIFT = 140f, AFLOAT_MARGIN = 70f;
    static final float COMBO_TIMEOUT = 3.5f, HIT_COOLDOWN = 0.3f, SECONDS_PER_POINT = 2f;
    static final float RING_RADIUS = 95f, RING_LIFE = 9f;

    /** Tells the scene what happened. */
    public interface Listener {
        /**
         * A fish pushed the object.
         * @param hand 0 left, 1 right
         * @param combo combo after this hit (1..cap)
         * @param points points scored (0 when the object was lying on the floor)
         * @param x touch point x
         * @param y touch point y
         */
        void onHit(int hand, int combo, int points, float x, float y);

        /**
         * The object reached the light: a splash, then a new object appears.
         * @param x where it reached the surface
         * @param bonus points scored
         */
        void onSurface(float x, int bonus);

        /**
         * The object floated through a ring.
         * @param ring the ring (still holds its position)
         * @param bonus points scored
         */
        void onRing(Ring ring, int bonus);

        /**
         * A ring faded away unused (costs nothing).
         * @param ring the ring
         */
        void onRingFade(Ring ring);

        /**
         * The object has been afloat long enough for a streak bonus.
         * @param seconds 10, 20 or 30
         * @param bonus points scored
         */
        void onStreak(int seconds, int bonus);

        /**
         * The object touched the sea floor (the streak starts again).
         * @param x where
         */
        void onFloor(float x);

        /**
         * A friendly bubble lifted the object off the floor.
         * @param x where
         */
        void onFloorBubble(float x);
    }

    /** One glowing ring to float through. */
    public static final class Ring {
        public float x, y, r, age, life;
        boolean live;
    }

    private final int level;
    private final Random rnd;
    private final Listener listener;
    private final float radius, gravity, drag, impulse, upBias, floorBounce;
    private final int comboCap;
    private final Ring ring = new Ring();

    private float x, y, vx, vy, r;
    private int kind, spawned;
    private float anchorX = STAGE_W / 2f;
    private float clock, roundTime, afloatTime, scoreAcc, streak, floorTime, ringIn = 4f, lastHitAt = -99f, spawnAge;
    private int score, combo, lastHand = -1, streakStage, surfaces, hits;
    private boolean onFloor;
    private final float[] cool = new float[2];
    private float touchX, touchY;

    /**
     * Creates the rules.
     * @param level 1..3 (Easy, Medium, Hard)
     * @param seed random seed (tests use a fixed one)
     * @param listener receives events
     */
    public AfloatLogic(int level, long seed, Listener listener) {
        this.level = Math.max(1, Math.min(3, level));
        this.rnd = new Random(seed);
        this.listener = listener;
        // Easy: big, very light, slow sink, generous hits, soft floor bounce, no combo (rings only).
        // Medium: smaller and a bit denser, combo up to x3. Hard: denser, sinks fast, combo up to x4.
        this.radius = this.level == 1 ? 110f : (this.level == 2 ? 85f : 70f);
        this.gravity = this.level == 1 ? 100f : (this.level == 2 ? 200f : 330f);
        this.drag = 1.1f;
        this.impulse = 420f;
        this.upBias = this.level == 1 ? 0.8f : (this.level == 2 ? 0.65f : 0.5f);
        this.comboCap = this.level == 1 ? 1 : (this.level == 2 ? 3 : 4);
        this.floorBounce = this.level == 1 ? 0.45f : 0.15f;
        this.r = radius;
        this.kind = PEARL;
        this.x = STAGE_W / 2f;
        this.y = 440f;
    }

    // ---- what the scene reads ----

    /** @return object centre x */
    public float x() { return x; }

    /** @return object centre y */
    public float y() { return y; }

    /** @return object radius */
    public float r() { return r; }

    /** @return object sideways speed (px/s) */
    public float vx() { return vx; }

    /** @return object vertical speed (px/s, negative is up) */
    public float vy() { return vy; }

    /** @return {@link #PEARL}..{@link #CHEST} */
    public int kind() { return kind; }

    /** @return seconds since the current object appeared (for a little pop-in) */
    public float spawnAge() { return spawnAge; }

    /** @return score so far */
    public int score() { return score; }

    /** @return the current combo (0 when none) */
    public int combo() { return combo; }

    /** @return the most the combo can reach on this level (1 means no combo) */
    public int comboCap() { return comboCap; }

    /** @return seconds the object has been afloat in a row */
    public float streakSeconds() { return streak; }

    /** @return how many times the object reached the light */
    public int surfaces() { return surfaces; }

    /** @return how many pushes were made */
    public int hits() { return hits; }

    /** @return true while the object lies on the sea floor */
    public boolean onFloor() { return onFloor; }

    /** @return seconds the object has lain on the floor (the bubble comes at 1) */
    public float floorSeconds() { return floorTime; }

    /** @return seconds of the round played so far */
    public float roundSeconds() { return roundTime; }

    /** @return seconds of the round the object was afloat */
    public float afloatSeconds() { return afloatTime; }

    /** @return share of the round afloat so far, 0..1 */
    public float afloatShare() { return roundTime <= 0f ? 0f : Math.min(1f, afloatTime / roundTime); }

    /** @return the ring, or null when none is showing */
    public Ring ring() { return ring.live ? ring : null; }

    /** @return 0 on the floor .. 1 at the light (for the height meter) */
    public float height() {
        float span = FLOOR_Y - SURFACE_Y - 2f * r;
        return span <= 0f ? 0f : Math.max(0f, Math.min(1f, (FLOOR_Y - r - y) / span));
    }

    /**
     * Where new objects appear sideways (the player's middle).
     * @param cx stage x
     */
    public void setAnchor(float cx) {
        anchorX = Math.max(300f, Math.min(STAGE_W - 300f, cx));
    }

    /**
     * Stars for a finished round: 1 always, 2 from 40% afloat, 3 from 70%.
     * @param afloatSeconds seconds the object was afloat
     * @param roundSeconds seconds played
     * @return 1..3
     */
    public static int stars(float afloatSeconds, float roundSeconds) {
        if (roundSeconds <= 0f) return 1;
        float f = afloatSeconds / roundSeconds;
        return f >= 0.70f ? 3 : (f >= 0.40f ? 2 : 1);
    }

    /** @return the stars for this round so far */
    public int stars() {
        return stars(afloatTime, roundTime);
    }

    // ---- the rules ----

    /**
     * Advances the rules.
     * @param dt seconds
     * @param nowMs clock in ms
     * @param left tracker of the left wrist
     * @param right tracker of the right wrist
     * @param playing false while the round is ending: the object still floats but nothing is scored
     */
    public void update(float dt, long nowMs, HandTrack left, HandTrack right, boolean playing) {
        clock += dt;
        spawnAge += dt;
        cool[0] -= dt;
        cool[1] -= dt;
        // water: sinking, drag
        vy += gravity * dt;
        float damp = (float) Math.exp(-drag * dt);
        vx *= damp;
        vy *= damp;
        x += vx * dt;
        y += vy * dt;
        if (x < r) { x = r; vx = Math.abs(vx) * 0.5f; }
        if (x > STAGE_W - r) { x = STAGE_W - r; vx = -Math.abs(vx) * 0.5f; }
        // fish
        if (cool[0] <= 0f && touching(left, nowMs)) push(0, playing);
        if (cool[1] <= 0f && touching(right, nowMs)) push(1, playing);
        if (combo > 0 && clock - lastHitAt > COMBO_TIMEOUT) { combo = 0; lastHand = -1; }
        // the light
        if (y - r <= SURFACE_Y) {
            if (playing) surface(); else { y = SURFACE_Y + r; vy = Math.max(vy, 0f); }
        }
        // the sea floor
        floor(dt, playing);
        if (playing) scoreTime(dt);
        rings(dt, playing);
    }

    private boolean touching(HandTrack h, long nowMs) {
        if (h == null || !h.valid()) return false;
        float reach = r + HAND_R;
        if (Math.hypot(h.x() - x, h.y() - y) <= reach) {
            touchX = h.x();
            touchY = h.y();
            return true;
        }
        for (int i = 0; i < h.samples(); i++) {
            if (nowMs - h.sampleMs(i) > HandTrack.LOOK_BACK_MS) break;
            if (Math.hypot(h.sampleX(i) - x, h.sampleY(i) - y) <= r + 25f) {
                touchX = h.sampleX(i);
                touchY = h.sampleY(i);
                return true;
            }
        }
        return false;
    }

    /** Pushes the object away from the touch point, always a little upwards, never downwards. */
    private void push(int hand, boolean playing) {
        float dx = x - touchX, dy = y - touchY;
        float len = (float) Math.hypot(dx, dy);
        float nx = len < 1e-3f ? 0f : dx / len, ny = len < 1e-3f ? -1f : dy / len;
        float ux = nx, uy = Math.min(ny * 0.5f - upBias, -0.05f);   // never downwards
        float ul = (float) Math.hypot(ux, uy);
        vx = ux / ul * impulse;
        vy = uy / ul * impulse;
        cool[hand] = HIT_COOLDOWN;
        hits++;
        int points = 0;
        if (!onFloor) {
            if (lastHand == hand) combo = 1; else combo = Math.min(comboCap, combo + 1);
            if (combo < 1) combo = 1;
            points = playing ? combo : 0;
            score += points;
            lastHand = hand;
            lastHitAt = clock;
        }
        listener.onHit(hand, combo, points, touchX, touchY);
    }

    private void surface() {
        score += SURFACE_POINTS;
        surfaces++;
        listener.onSurface(x, SURFACE_POINTS);
        // a new object floats down from the light
        spawned++;
        kind = (kind + 1) % KINDS;
        x = Math.max(r, Math.min(STAGE_W - r, x));
        y = SURFACE_Y + r + 160f;
        vx = 0f;
        vy = 0f;
        spawnAge = 0f;
    }

    private void floor(float dt, boolean playing) {
        if (y + r >= FLOOR_Y) {
            y = FLOOR_Y - r;
            if (vy > 0f) {
                vy = -vy * floorBounce;
                if (Math.abs(vy) < 40f) vy = 0f;
            }
            vx *= 0.8f;
        }
        boolean down = y + r >= FLOOR_Y - 4f;
        if (down && !onFloor) {
            streak = 0f;
            streakStage = 0;
            scoreAcc = 0f;
            combo = 0;
            lastHand = -1;
            listener.onFloor(x);
        }
        onFloor = down;
        if (onFloor) {
            floorTime += dt;
            if (floorTime >= FLOOR_WAIT) {
                floorTime = 0f;
                vy = -FLOOR_LIFT;
                listener.onFloorBubble(x);
            }
        } else {
            floorTime = 0f;
        }
    }

    private boolean afloatNow() {
        return y + r < FLOOR_Y - AFLOAT_MARGIN;
    }

    private void scoreTime(float dt) {
        roundTime += dt;
        if (!afloatNow()) return;
        afloatTime += dt;
        scoreAcc += dt;
        while (scoreAcc >= SECONDS_PER_POINT) {
            scoreAcc -= SECONDS_PER_POINT;
            score++;
        }
        streak += dt;
        if (streakStage < STREAK_AT.length && streak >= STREAK_AT[streakStage]) {
            int bonus = STREAK_BONUS[streakStage];
            score += bonus;
            listener.onStreak((int) STREAK_AT[streakStage], bonus);
            streakStage++;
        }
    }

    private void rings(float dt, boolean playing) {
        if (!playing) return;
        if (ring.live) {
            ring.age += dt;
            if (Math.hypot(x - ring.x, y - ring.y) <= ring.r * 0.85f) {
                ring.live = false;
                score += RING_POINTS;
                ringIn = 4f + rnd.nextFloat() * 2f;
                listener.onRing(ring, RING_POINTS);
            } else if (ring.age >= ring.life) {
                ring.live = false;
                ringIn = 2f + rnd.nextFloat() * 2f;
                listener.onRingFade(ring);
            }
            return;
        }
        ringIn -= dt;
        if (ringIn > 0f) return;
        for (int tries = 0; tries < 12; tries++) {
            float rx = 260f + rnd.nextFloat() * (STAGE_W - 520f);
            float ry = 330f + rnd.nextFloat() * 400f;
            if (Math.hypot(rx - x, ry - y) < r + RING_RADIUS + 120f) continue;
            startRing(rx, ry);
            return;
        }
        ringIn = 0.5f;
    }

    private void startRing(float rx, float ry) {
        ring.x = rx;
        ring.y = ry;
        ring.r = RING_RADIUS;
        ring.age = 0f;
        ring.life = RING_LIFE;
        ring.live = true;
    }

    // ---- for tests ----

    /** Puts the object somewhere (tests). */
    void place(float px, float py, float pvx, float pvy) {
        x = px;
        y = py;
        vx = pvx;
        vy = pvy;
    }

    /** Shows a ring right now (tests). */
    void spawnRingAt(float rx, float ry) {
        startRing(rx, ry);
    }

    /** @return how many objects have appeared after the first one */
    int spawned() { return spawned; }
}
