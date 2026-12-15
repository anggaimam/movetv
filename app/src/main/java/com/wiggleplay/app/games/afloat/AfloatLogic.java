package com.wiggleplay.app.games.afloat;

import com.wiggleplay.app.games.fruit.HandTrack;

import java.util.ArrayList;
import java.util.Random;

/**
 * The rules of Keepy Uppy ("Keep It Afloat") for one player. Plain Java, no android imports, so it is tested on a
 * laptop.
 *
 * <p>A small boat on the water line tosses things that really sink (a shell, a starfish, a pearl, a coin, an old boot,
 * a treasure chest, an anchor). They splash in and sink at their own speed: easy 1 thing at a time, medium 2, hard 3,
 * always of different weights. A hand (a little fish) that touches one pushes it up and away from the touch point,
 * never downwards, with a small random sideways kick so it never bounces on the same spot twice. Points come from
 * time afloat (about 1 per 2 s per thing, streak bonuses at 10, 20 and 30 s for each thing). A touch is worth a
 * point (times the alternating-hand combo) only when that thing has sunk for 0.8 s since it was last touched, so
 * holding a hand still earns nothing. A thing that touches the sea floor costs points (10, 15, 20, never below 0),
 * a crab walks in and shoves it off the screen (a child can still save it before the crab reaches it), and the boat
 * tosses a new one. A glowing whirlpool now and then pulls things toward it; one that reaches its middle earns 5 and is
 * spat out again. Stars: share of the item-seconds afloat: 1 always, 2 from 40%, 3 from 70%.
 */
public final class AfloatLogic {

    /** Things, light to heavy: scallop shell, starfish, pearl, gold coin, old boot, treasure chest, anchor. */
    public static final int SHELL = 0, STARFISH = 1, PEARL = 2, COIN = 3, BOOT = 4, CHEST = 5, ANCHOR = 6, KINDS = 7;
    /** Radius of each thing's body (its touch area is this plus the fish's reach). */
    public static final float[] RADIUS = {78f, 80f, 58f, 52f, 76f, 86f, 82f};
    /** How fast each thing settles when sinking (px/s). */
    public static final float[] SINK = {105f, 115f, 135f, 160f, 190f, 245f, 315f};
    /** Sideways flutter while sinking (px/s2): light things sway. */
    static final float[] SWAY = {150f, 100f, 0f, 50f, 25f, 0f, 0f};
    private static final int[] LIGHT = {SHELL, STARFISH}, MEDIUM = {PEARL, COIN, BOOT}, HEAVY = {CHEST, ANCHOR};
    private static final int[] EASY_POOL = {SHELL, STARFISH, PEARL};

    /** Item states. */
    public static final int AIR = 0, WATER = 1, FLOOR = 2, SHOVED = 3;
    /** Boat phases. */
    public static final int IDLE = 0, MOVE = 1, WINDUP = 2, RECOVER = 3;
    /** Crab states. */
    public static final int WAIT = 0, WALK = 1, PUSH = 2, LEAVE = 3;

    /** Stage width, the water line (below it is water, above it the sky and the boat) and the sand. */
    public static final float STAGE_W = 1920f, WATER_Y = 200f, FLOOR_Y = 985f;
    /** Reach of a fish (px added to a thing's radius). */
    public static final float HAND_R = 50f;
    /** Points for a thing that reaches the middle of the whirlpool. */
    public static final int WHIRL_POINTS = 5;
    /** Seconds afloat that earn a streak bonus, per thing. */
    public static final float[] STREAK_AT = {10f, 20f, 30f};
    /** The streak bonuses. */
    public static final int[] STREAK_BONUS = {5, 10, 20};
    /** Points lost when a thing touches the sea floor, by level 1..3. */
    public static final int[] PENALTY = {0, 10, 15, 20};
    /** Seconds the boat spends winding up and recovering. */
    public static final float WINDUP_T = 0.45f, RECOVER_T = 0.35f;

    static final float AIR_G = 1500f, TOSS_T = 0.85f, DRAG = 1.1f, IMPULSE = 420f, AFLOAT_MARGIN = 70f;
    static final float TOUCH_GAP = 0.8f, HIT_COOLDOWN = 0.3f, COMBO_TIMEOUT = 3.5f, SECONDS_PER_POINT = 2f;
    static final float BOAT_SPEED = 420f, CRAB_WALK = 650f, CRAB_PUSH = 420f, CRAB_DELAY = 0.3f, FALLBACK_RESPAWN = 6f;
    static final float WHIRL_PULL_R = 300f, WHIRL_CORE = 55f, WHIRL_LIFE = 10f, WHIRL_CLOSE = 0.6f;
    static final int MAX_DEBRIS = 6;

    /** Tells the scene what happened. */
    public interface Listener {
        /**
         * A fish pushed a thing.
         * @param hand 0 left, 1 right
         * @param combo the combo after this hit (0 when the hit did not count)
         * @param points points scored (0 when the thing was touched again too soon)
         * @param x touch point x
         * @param y touch point y
         */
        void onHit(int hand, int combo, int points, float x, float y);

        /**
         * A tossed thing splashed into the water.
         * @param x where
         */
        void onSplash(float x);

        /**
         * The crew let go of a thing.
         * @param x where the boat is
         */
        void onToss(float x);

        /**
         * A thing touched the sea floor.
         * @param it the thing
         * @param lost points taken off (can be 0 when the score was 0)
         */
        void onFloor(Item it, int lost);

        /**
         * A child pushed a thing off the floor before the crab got to it.
         * @param it the thing
         */
        void onRescue(Item it);

        /**
         * A thing has been afloat long enough for a streak bonus.
         * @param it the thing
         * @param seconds 10, 20 or 30
         * @param bonus points scored
         */
        void onStreak(Item it, int seconds, int bonus);

        /**
         * A thing reached the middle of the whirlpool.
         * @param x where
         * @param y where
         * @param bonus points scored
         */
        void onWhirl(float x, float y, int bonus);

        /** The whirlpool closed without catching anything (costs nothing). */
        void onWhirlFade();
    }

    /** One thing in the water. */
    public static final class Item {
        /** What it is ({@link #SHELL}..{@link #ANCHOR}), its state, its slot. */
        public int kind, state, slot;
        /** Position, speed, radius, turn, spin, seconds afloat in a row. */
        public float x, y, vx, vy, r, rot, spin, streak;
        float since, phase;
        int streakStage;
        Crab crab;
    }

    /** A crab that cleans the sea floor. */
    public static final class Crab {
        /** Position of its middle (x) and the way it pushes (+1 right, -1 left). */
        public float x, dir;
        /** {@link #WAIT}, {@link #WALK}, {@link #PUSH}, {@link #LEAVE}. */
        public int state;
        /** Seconds in this state. */
        public float t;
        Item target;
    }

    /** The glowing whirlpool. */
    public static final class Whirl {
        /** Centre, seconds open, seconds it stays, seconds closing. */
        public float x, y, age, life, closeT;
        /** 0 none, 1 open, 2 closing. */
        public int state;
    }

    private final int level, slots;
    private final Random rnd;
    private final Listener listener;
    private final float upBias;
    private final int comboCap;
    private final Item[] active = new Item[3];
    private final float[] respawn = new float[3];
    private final int[] lastKind = {-1, -1, -1};
    private final ArrayList<Item> debris = new ArrayList<>();
    private final ArrayList<Crab> crabs = new ArrayList<>();
    private final Whirl whirl = new Whirl();

    private float anchorX = STAGE_W / 2f;
    private float clock, roundTime, scoreAcc, afloatItemTime, possibleItemTime, whirlIn = 5f, lastHitAt = -99f;
    private int score, combo, lastHand = -1, hits;
    private final float[] cool = new float[2];
    private float touchX, touchY;
    // the boat
    private float boatX = 500f, boatT, boatLaunchX, boatTargetX;
    private int boatPhase = IDLE, boatDir = 1, boatSlot = -1, boatKind;
    private int lost, floors, whirls, rescues;

    /**
     * Creates the rules.
     * @param level 1..3 (Easy 1 thing, Medium 2, Hard 3)
     * @param seed random seed (tests use a fixed one)
     * @param listener receives events
     */
    public AfloatLogic(int level, long seed, Listener listener) {
        this.level = Math.max(1, Math.min(3, level));
        this.slots = this.level;
        this.rnd = new Random(seed);
        this.listener = listener;
        this.upBias = this.level == 1 ? 0.8f : (this.level == 2 ? 0.65f : 0.5f);
        this.comboCap = this.level == 1 ? 1 : (this.level == 2 ? 3 : 4);
        for (int i = 0; i < slots; i++) respawn[i] = 0.3f + 0.4f * i;
    }

    // ---- what the scene reads ----

    /** @return how many things are in play at once (1, 2 or 3) */
    public int slots() { return slots; }

    /** @return the thing in a slot, or null while the boat is bringing the next one */
    public Item item(int slot) { return active[slot]; }

    /** @return how many things lie on or are shoved along the sea floor */
    public int debrisCount() { return debris.size(); }

    /** @return a thing on the sea floor */
    public Item debris(int i) { return debris.get(i); }

    /** @return how many crabs are on the sea floor */
    public int crabCount() { return crabs.size(); }

    /** @return a crab */
    public Crab crab(int i) { return crabs.get(i); }

    /** @return the whirlpool (check its state) */
    public Whirl whirl() { return whirl; }

    /** @return boat x */
    public float boatX() { return boatX; }

    /** @return +1 when the boat faces right, -1 left */
    public int boatDir() { return boatDir; }

    /** @return {@link #IDLE}, {@link #MOVE}, {@link #WINDUP}, {@link #RECOVER} */
    public int boatPhase() { return boatPhase; }

    /** @return seconds in the boat's phase */
    public float boatT() { return boatT; }

    /** @return the kind the crew is about to toss (valid in WINDUP) */
    public int boatKind() { return boatKind; }

    /** @return score so far */
    public int score() { return score; }

    /** @return the current combo (0 when none) */
    public int combo() { return combo; }

    /** @return the most the combo can reach on this level (1 means no combo) */
    public int comboCap() { return comboCap; }

    /** @return how many pushes were made */
    public int hits() { return hits; }

    /** @return how many times a thing touched the sea floor */
    public int floors() { return floors; }

    /** @return points taken off so far */
    public int pointsLost() { return lost; }

    /** @return how many things the whirlpool caught */
    public int whirls() { return whirls; }

    /** @return how many things were saved from the floor */
    public int rescues() { return rescues; }

    /** @return seconds of the round played so far */
    public float roundSeconds() { return roundTime; }

    /** @return share of the possible item-seconds afloat, 0..1 */
    public float afloatShare() { return possibleItemTime <= 0f ? 0f : Math.min(1f, afloatItemTime / possibleItemTime); }

    /** @return item-seconds afloat (all things added up) */
    public float afloatItemSeconds() { return afloatItemTime; }

    /**
     * Whether a thing counts as afloat (in the water and clear of the sand).
     * @param it the thing
     * @return true when afloat
     */
    public static boolean isAfloat(Item it) {
        return it != null && it.state == WATER && it.y + it.r < FLOOR_Y - AFLOAT_MARGIN;
    }

    /**
     * Where the boat tosses things (around the player's middle).
     * @param cx stage x
     */
    public void setAnchor(float cx) {
        anchorX = Math.max(500f, Math.min(STAGE_W - 500f, cx));
    }

    /**
     * Stars for a finished round: 1 always, 2 from 40% afloat, 3 from 70%.
     * @param afloat item-seconds afloat
     * @param possible item-seconds possible
     * @return 1..3
     */
    public static int stars(float afloat, float possible) {
        if (possible <= 0f) return 1;
        float f = afloat / possible;
        return f >= 0.70f ? 3 : (f >= 0.40f ? 2 : 1);
    }

    /** @return the stars for this round so far */
    public int stars() {
        return stars(afloatItemTime, possibleItemTime);
    }

    // ---- the rules ----

    /**
     * Advances the rules.
     * @param dt seconds
     * @param nowMs clock in ms
     * @param left tracker of the left wrist
     * @param right tracker of the right wrist
     * @param playing false while the round is ending: things still move but nothing is scored or tossed
     */
    public void update(float dt, long nowMs, HandTrack left, HandTrack right, boolean playing) {
        clock += dt;
        cool[0] -= dt;
        cool[1] -= dt;
        if (playing) boat(dt);
        for (int s = 0; s < slots; s++) {
            Item it = active[s];
            if (it == null) continue;
            if (it.state == AIR) stepAir(it, dt); else stepWater(it, dt, playing);
        }
        separate();
        for (int i = debris.size() - 1; i >= 0; i--) {
            Item d = debris.get(i);
            if (d.state == FLOOR) d.since += dt;
        }
        if (cool[0] <= 0f) tryHit(0, left, nowMs, playing);
        if (cool[1] <= 0f) tryHit(1, right, nowMs, playing);
        if (combo > 0 && clock - lastHitAt > COMBO_TIMEOUT) { combo = 0; lastHand = -1; }
        crabs(dt);
        if (playing) scoreTime(dt);
        whirl(dt, playing);
    }

    // ---- the boat and the tosses ----

    private int[] poolFor(int slot) {
        if (level == 1) return EASY_POOL;
        return slot == 0 ? LIGHT : (slot == 1 ? MEDIUM : HEAVY);
    }

    private int pickKind(int slot) {
        int[] pool = poolFor(slot);
        int k;
        int tries = 0;
        do {
            k = pool[rnd.nextInt(pool.length)];
            tries++;
        } while (k == lastKind[slot] && pool.length > 1 && tries < 20);
        return k;
    }

    private void boat(float dt) {
        for (int s = 0; s < slots; s++) {
            if (active[s] == null && boatSlot != s) respawn[s] -= dt;
        }
        boatT += dt;
        switch (boatPhase) {
            case IDLE:
                for (int s = 0; s < slots; s++) {
                    if (active[s] == null && respawn[s] <= 0f) {
                        startToss(s);
                        break;
                    }
                }
                break;
            case MOVE:
                float d = boatLaunchX - boatX;
                float step = BOAT_SPEED * dt;
                if (Math.abs(d) <= step) {
                    boatX = boatLaunchX;
                    boatPhase = WINDUP;
                    boatT = 0f;
                } else {
                    boatX += Math.signum(d) * step;
                }
                break;
            case WINDUP:
                if (boatT >= WINDUP_T) {
                    release();
                    boatPhase = RECOVER;
                    boatT = 0f;
                }
                break;
            default:
                if (boatT >= RECOVER_T) {
                    boatPhase = IDLE;
                    boatT = 0f;
                }
                break;
        }
    }

    private void startToss(int slot) {
        boatSlot = slot;
        boatKind = pickKind(slot);
        boatTargetX = Math.max(300f, Math.min(STAGE_W - 300f, anchorX + (rnd.nextFloat() * 2f - 1f) * 650f));
        float side = rnd.nextBoolean() ? 1f : -1f;
        boatLaunchX = Math.max(150f, Math.min(STAGE_W - 150f, boatTargetX - side * 300f));
        boatDir = boatTargetX >= boatLaunchX ? 1 : -1;
        boatPhase = MOVE;
        boatT = 0f;
    }

    /** The crew's hand lets go: the thing flies in an arc to land at the target on the water line. */
    private void release() {
        Item it = new Item();
        it.kind = boatKind;
        it.slot = boatSlot;
        it.r = RADIUS[it.kind];
        it.state = AIR;
        float sx = boatX + boatDir * 55f, sy = WATER_Y - 105f;
        it.x = sx;
        it.y = sy;
        it.vx = (boatTargetX - sx) / TOSS_T;
        it.vy = (WATER_Y - sy - 0.5f * AIR_G * TOSS_T * TOSS_T) / TOSS_T;
        it.spin = (rnd.nextFloat() * 2f - 1f) * 6f;
        it.phase = rnd.nextFloat() * 6.28f;
        active[boatSlot] = it;
        lastKind[boatSlot] = it.kind;
        listener.onToss(boatX);
        boatSlot = -1;
    }

    // ---- movement ----

    private void stepAir(Item it, float dt) {
        it.vy += AIR_G * dt;
        it.x += it.vx * dt;
        it.y += it.vy * dt;
        it.rot += it.spin * dt;
        if (it.vy > 0f && it.y >= WATER_Y) {
            it.y = WATER_Y;
            it.state = WATER;
            it.vy *= 0.35f;
            it.vx *= 0.4f;
            it.since = 0f;
            it.streak = 0f;
            it.streakStage = 0;
            listener.onSplash(it.x);
        }
    }

    private void stepWater(Item it, float dt, boolean playing) {
        float g = SINK[it.kind] * DRAG;
        it.vy += g * dt;
        it.vx += (float) Math.sin(clock * 2.2f + it.phase) * SWAY[it.kind] * dt;
        pull(it, dt);
        float damp = (float) Math.exp(-DRAG * dt);
        it.vx *= damp;
        it.vy *= damp;
        it.x += it.vx * dt;
        it.y += it.vy * dt;
        it.rot += it.spin * dt;
        it.spin *= (float) Math.exp(-2f * dt);
        it.since += dt;
        if (it.x < it.r) { it.x = it.r; it.vx = Math.abs(it.vx) * 0.5f; }
        if (it.x > STAGE_W - it.r) { it.x = STAGE_W - it.r; it.vx = -Math.abs(it.vx) * 0.5f; }
        if (it.y < WATER_Y + 6f) { it.y = WATER_Y + 6f; if (it.vy < 0f) it.vy = 0f; }   // cannot leave the water
        if (it.y + it.r >= FLOOR_Y) land(it, playing);
    }

    /** Keeps two things from lying on top of each other: they slide apart. */
    private void separate() {
        for (int a = 0; a < slots; a++) {
            Item p = active[a];
            if (p == null || p.state != WATER) continue;
            for (int b = a + 1; b < slots; b++) {
                Item q = active[b];
                if (q == null || q.state != WATER) continue;
                float dx = q.x - p.x, dy = q.y - p.y;
                float min = (p.r + q.r) * 0.85f;
                float d = (float) Math.hypot(dx, dy);
                if (d >= min) continue;
                float nx = d < 1e-3f ? 1f : dx / d, ny = d < 1e-3f ? 0f : dy / d;
                float push = (min - d) * 0.5f;
                p.x -= nx * push;
                p.y -= ny * push;
                q.x += nx * push;
                q.y += ny * push;
                p.vx -= nx * 30f;
                q.vx += nx * 30f;
            }
        }
    }

    // ---- the sea floor and the crab ----

    private void land(Item it, boolean playing) {
        it.y = FLOOR_Y - it.r;
        it.vx = 0f;
        it.vy = 0f;
        it.state = FLOOR;
        it.since = 0f;
        active[it.slot] = null;
        respawn[it.slot] = FALLBACK_RESPAWN;
        int take = 0;
        if (playing) {
            take = Math.min(score, PENALTY[level]);
            score -= take;
            lost += take;
        }
        floors++;
        combo = 0;
        lastHand = -1;
        if (debris.size() >= MAX_DEBRIS) removeDebris(debris.get(0));
        debris.add(it);
        Crab c = new Crab();
        c.dir = it.x >= STAGE_W / 2f ? 1f : -1f;            // pushes toward the nearer edge, coming in from the far one
        c.x = c.dir > 0f ? -100f : STAGE_W + 100f;
        c.state = WAIT;
        c.t = 0f;
        c.target = it;
        it.crab = c;
        crabs.add(c);
        listener.onFloor(it, take);
    }

    private void removeDebris(Item d) {
        debris.remove(d);
        if (d.crab != null) {
            d.crab.target = null;
            if (d.crab.state < PUSH) { d.crab.state = LEAVE; d.crab.t = 0f; }
            d.crab = null;
        }
    }

    private void crabs(float dt) {
        for (int i = crabs.size() - 1; i >= 0; i--) {
            Crab c = crabs.get(i);
            c.t += dt;
            Item t = c.target;
            switch (c.state) {
                case WAIT:
                    if (t == null) { crabs.remove(i); break; }
                    if (c.t >= CRAB_DELAY) { c.state = WALK; c.t = 0f; }
                    break;
                case WALK:
                    if (t == null) { c.state = LEAVE; c.t = 0f; break; }
                    float contact = t.x - c.dir * (t.r + 55f);
                    c.x += c.dir * CRAB_WALK * dt;
                    if (c.dir * (c.x - contact) >= 0f) {
                        c.x = contact;
                        c.state = PUSH;
                        c.t = 0f;
                        t.state = SHOVED;
                        if (active[t.slot] == null) respawn[t.slot] = Math.min(respawn[t.slot], 1.5f);
                    }
                    break;
                case PUSH:
                    if (t == null) { crabs.remove(i); break; }
                    c.x += c.dir * CRAB_PUSH * dt;
                    t.x = c.x + c.dir * (t.r + 55f);
                    t.rot += c.dir * CRAB_PUSH / t.r * dt;
                    if (c.dir > 0f ? t.x - t.r > STAGE_W + 40f : t.x + t.r < -40f) {
                        debris.remove(t);
                        t.crab = null;
                        crabs.remove(i);
                    }
                    break;
                default:   // LEAVE: back the way it came
                    c.x -= c.dir * CRAB_WALK * dt;
                    if (c.x < -140f || c.x > STAGE_W + 140f) crabs.remove(i);
                    break;
            }
        }
    }

    // ---- touches ----

    private boolean touching(HandTrack h, long nowMs, Item it) {
        float reach = it.r + HAND_R;
        if (Math.hypot(h.x() - it.x, h.y() - it.y) <= reach) {
            touchX = h.x();
            touchY = h.y();
            return true;
        }
        for (int i = 0; i < h.samples(); i++) {
            if (nowMs - h.sampleMs(i) > HandTrack.LOOK_BACK_MS) break;
            if (Math.hypot(h.sampleX(i) - it.x, h.sampleY(i) - it.y) <= it.r + 25f) {
                touchX = h.sampleX(i);
                touchY = h.sampleY(i);
                return true;
            }
        }
        return false;
    }

    private void tryHit(int hand, HandTrack h, long nowMs, boolean playing) {
        if (h == null || !h.valid()) return;
        Item best = null;
        float bd = 1e9f;
        for (int s = 0; s < slots; s++) {
            Item it = active[s];
            if (it == null || it.state != WATER) continue;
            if (!touching(h, nowMs, it)) continue;
            float d = (float) Math.hypot(touchX - it.x, touchY - it.y);
            if (d < bd) { bd = d; best = it; }
        }
        if (best != null) {
            touching(h, nowMs, best);        // sets the touch point for the one that was chosen
            push(best, hand, playing);
            return;
        }
        for (int i = 0; i < debris.size(); i++) {      // a thing lying on the floor that the crab has not reached
            Item d = debris.get(i);
            if (d.state != FLOOR || active[d.slot] != null || !touching(h, nowMs, d)) continue;
            rescue(d, hand);
            return;
        }
    }

    /** Pushes a thing away from the touch point: always at least a little upward, with a sideways kick from below. */
    private void kick(Item it) {
        float dx = it.x - touchX, dy = it.y - touchY;
        float len = (float) Math.hypot(dx, dy);
        float nx = len < 1e-3f ? 0f : dx / len, ny = len < 1e-3f ? -1f : dy / len;
        float ux = nx;
        if (Math.abs(ux) < 0.35f) ux = (rnd.nextBoolean() ? 1f : -1f) * (0.35f + 0.25f * rnd.nextFloat());
        float uy = Math.min(ny * 0.5f - upBias, -0.05f);          // never downwards
        float ul = (float) Math.hypot(ux, uy);
        it.vx = ux / ul * IMPULSE;
        it.vy = uy / ul * IMPULSE;
    }

    private void push(Item it, int hand, boolean playing) {
        kick(it);
        cool[hand] = HIT_COOLDOWN;
        hits++;
        boolean counts = it.since >= TOUCH_GAP;
        it.since = 0f;
        int points = 0;
        if (counts) {
            if (lastHand == hand) combo = 1; else combo = Math.min(comboCap, combo + 1);
            if (combo < 1) combo = 1;
            points = playing ? combo : 0;
            score += points;
            lastHand = hand;
            lastHitAt = clock;
        }
        listener.onHit(hand, counts ? combo : 0, points, touchX, touchY);
    }

    private void rescue(Item d, int hand) {
        kick(d);
        cool[hand] = HIT_COOLDOWN;
        debris.remove(d);
        if (d.crab != null) {
            d.crab.target = null;
            d.crab.state = LEAVE;
            d.crab.t = 0f;
            d.crab = null;
        }
        d.state = WATER;
        d.since = 0f;
        d.streak = 0f;
        d.streakStage = 0;
        active[d.slot] = d;
        rescues++;
        listener.onRescue(d);
    }

    // ---- points ----

    private void scoreTime(float dt) {
        roundTime += dt;
        possibleItemTime += dt * slots;
        for (int s = 0; s < slots; s++) {
            Item it = active[s];
            if (!isAfloat(it)) continue;
            afloatItemTime += dt;
            scoreAcc += dt;
            it.streak += dt;
            if (it.streakStage < STREAK_AT.length && it.streak >= STREAK_AT[it.streakStage]) {
                int bonus = STREAK_BONUS[it.streakStage];
                score += bonus;
                listener.onStreak(it, (int) STREAK_AT[it.streakStage], bonus);
                it.streakStage++;
            }
        }
        while (scoreAcc >= SECONDS_PER_POINT) {
            scoreAcc -= SECONDS_PER_POINT;
            score++;
        }
    }

    // ---- the whirlpool ----

    /** Pulls a thing toward an open whirlpool and spins it round the middle. */
    private void pull(Item it, float dt) {
        if (whirl.state != 1) return;
        float dx = whirl.x - it.x, dy = whirl.y - it.y;
        float d = (float) Math.hypot(dx, dy);
        if (d >= WHIRL_PULL_R || d < 1e-3f) return;
        float k = 1f - d / WHIRL_PULL_R;
        float nx = dx / d, ny = dy / d;
        float a = 520f * k;
        it.vx += (nx * a - ny * 180f * k) * dt;
        it.vy += (ny * a + nx * 180f * k) * dt - SINK[it.kind] * DRAG * dt * 0.5f * k;
    }

    private void whirl(float dt, boolean playing) {
        if (whirl.state == 2) {
            whirl.closeT += dt;
            if (whirl.closeT >= WHIRL_CLOSE) whirl.state = 0;
            return;
        }
        if (whirl.state == 0) {
            if (!playing) return;
            whirlIn -= dt;
            if (whirlIn > 0f) return;
            for (int tries = 0; tries < 14; tries++) {
                float wx = 330f + rnd.nextFloat() * (STAGE_W - 660f);
                float wy = 430f + rnd.nextFloat() * 330f;
                boolean clear = true;
                for (int s = 0; s < slots; s++) {
                    Item it = active[s];
                    if (it != null && Math.hypot(wx - it.x, wy - it.y) < 300f) clear = false;
                }
                if (!clear) continue;
                openWhirl(wx, wy);
                return;
            }
            whirlIn = 0.5f;
            return;
        }
        whirl.age += dt;
        for (int s = 0; s < slots; s++) {
            Item it = active[s];
            if (it == null || it.state != WATER) continue;
            if (Math.hypot(it.x - whirl.x, it.y - whirl.y) <= WHIRL_CORE) {
                score += WHIRL_POINTS;
                whirls++;
                listener.onWhirl(whirl.x, whirl.y, WHIRL_POINTS);
                it.x = whirl.x;
                it.y = whirl.y;
                it.vx = (rnd.nextFloat() * 2f - 1f) * 170f;      // spat out again, up and sideways
                it.vy = -380f;
                it.spin = (rnd.nextFloat() * 2f - 1f) * 7f;
                it.since = 0f;
                closeWhirl(false);
                whirlIn = 5f + rnd.nextFloat() * 2f;
                return;
            }
        }
        if (whirl.age >= whirl.life) {
            closeWhirl(true);
            whirlIn = 2f + rnd.nextFloat() * 2f;
        }
    }

    private void openWhirl(float wx, float wy) {
        whirl.x = wx;
        whirl.y = wy;
        whirl.age = 0f;
        whirl.life = WHIRL_LIFE;
        whirl.closeT = 0f;
        whirl.state = 1;
    }

    private void closeWhirl(boolean fade) {
        whirl.state = 2;
        whirl.closeT = 0f;
        if (fade) listener.onWhirlFade();
    }

    // ---- for tests ----

    /** Puts a thing of a kind in the water in a slot (tests). */
    Item startItem(int slot, int kind, float px, float py, float pvx, float pvy) {
        Item it = new Item();
        it.kind = kind;
        it.slot = slot;
        it.r = RADIUS[kind];
        it.state = WATER;
        it.x = px;
        it.y = py;
        it.vx = pvx;
        it.vy = pvy;
        it.since = 5f;
        active[slot] = it;
        lastKind[slot] = kind;
        return it;
    }

    /** Opens a whirlpool right now (tests). */
    void openWhirlAt(float wx, float wy) {
        openWhirl(wx, wy);
    }

    /** Stops the whirlpool from opening by itself (tests). */
    void holdWhirl() {
        whirlIn = 1e6f;
    }
}
