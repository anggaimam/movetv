package com.wiggleplay.app.games.fishing;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.Log;
import android.view.KeyEvent;

import com.wiggleplay.app.core.GameView;
import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.common.Hud;
import com.wiggleplay.app.games.fishing.world.BoatModel;
import com.wiggleplay.app.games.fishing.world.WaveField;
import com.wiggleplay.app.games.fishing.world.WorldData;
import com.wiggleplay.app.games.fishing.dress.Birds;
import com.wiggleplay.app.games.fishing.dress.Pier;
import com.wiggleplay.app.games.fishing.fish.FishCard;
import com.wiggleplay.app.games.fishing.logic.Catch;
import com.wiggleplay.app.games.fishing.logic.Difficulty;
import com.wiggleplay.app.games.fishing.logic.FishingEvents;
import com.wiggleplay.app.games.fishing.logic.Lure;
import com.wiggleplay.app.games.fishing.logic.Rod;
import com.wiggleplay.app.games.fishing.logic.Scoring;
import com.wiggleplay.app.games.fishing.logic.Species;
import com.wiggleplay.app.games.fishing.logic.WorldDataProbe;
import com.wiggleplay.app.games.fishing.ui.TackleScreen;
import com.wiggleplay.app.games.fishing.world.LakeMap;
import com.wiggleplay.app.games.fishing.world.SpotCatalog;
import com.wiggleplay.app.games.fishing.dress.TimeOfDay;
import com.wiggleplay.app.gl.fishing.FishFrame;
import com.wiggleplay.app.gl.fishing.FishGlView;
import com.wiggleplay.app.input.BodyLean;
import com.wiggleplay.app.ui.HowToFigure;
import com.wiggleplay.app.ui.HowToPose;
import com.wiggleplay.app.ui.Theme;
import com.wiggleplay.app.ui.TileMenu;

import java.io.IOException;
import java.util.List;
import java.util.Random;

/**
 * F-07: the boat and sailing scene. The child leans to steer the cartoon fishing ship across Waterton Lake; a chase camera follows
 * ({@link BoatCamera}); the ship is drawn by {@link BoatView}. {@link FishingScene} (F-14) will hold one of these as its state; until then it also runs
 * alone as the debug tile {@code fishsail} (keys: Left/Right steer when no body is seen, Up lamp, Down anchor / sail on, OK High / Low).
 * When the world is ready it runs a scripted shore test once (20 headings at the shore, no camera pictures needed) and shows and logs the result
 * ("FISHSAIL" in logcat).
 */
public final class SailScene implements Scene {
    private static final String TAG = "WigglePlayGL";
    /** How close the boat must be to a fishing spot for the distance finder (pin and arrow) to show, and the least seconds of the load screen. */
    /** A fished spot opens again when the boat is this far from it. */
    private static final float REVISIT_M = 120f;
    private static final float FINDER_M = 250f, LOAD_MIN_S = 2.5f;
    private static final float ROUND_S = 480f;
    private static final int SHORE_RUNS = 20;

    private final TileMenu.Env env;
    private final FishGlView gl;
    private final Context ctx;
    private final Hud hud;
    private final BodyLean lean = new BodyLean();
    private final BoatCamera cam = new BoatCamera();
    private final BoatView view = new BoatView();
    private final FishFrame frame = new FishFrame();
    private final TimeOfDay day = new TimeOfDay();
    private final Birds birds = new Birds();
    private final SpotView spotView = new SpotView();
    private final Pov pov = new Pov();
    private final Random rnd = new Random(11);
    private SpotPlanner planner;
    private SpotPlanner.Plan plan;
    private ClueSystem clues;
    private ApproachController approach;
    private ChartOverlay chart;
    private List<Pier> piers;
    private boolean pierPov;
    /** The four gull flocks (the bird system's limit): each is sent to one of the nearest spots that are in gull range. */
    private final int[] flockId = new int[4], flockSpot = {-1, -1, -1, -1};
    /** Where this round starts (random, see {@link #chooseStart}) and the seconds of loading shown so far. */
    private float startX, startZ, startYaw, loadT;
    private final Random startRnd = new Random(System.nanoTime());
    private com.wiggleplay.app.games.fishing.world.SpotCatalog catalog;
    private int roundNo;
    private boolean hardLabels;
    private float fishT;
    private final WaveField waves = new WaveField(40f, 1f);
    private final HowToFigure figure = new HowToFigure();
    private final HowToPose pose = new HowToPose();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final StringBuilder sb = new StringBuilder(160);

    private WorldData world;
    private volatile WorldData loaded;
    private volatile String error;
    private BoatModel boat;
    // F-14: the game around the sailing (null tackle = the plain debug tile "fishsail")
    private final boolean game;
    private final TackleScreen tackle;
    private final com.wiggleplay.app.games.fishing.ui.CatchScreen catchScr;
    private final float[] bestKg = new float[Species.values().length];
    private boolean catchOn;
    private final FishingFlow flow = new FishingFlow(ROUND_S);
    private FishingSession session;
    private final FishLog log = new FishLog();
    private final FishingHud fhud = new FishingHud();
    private Difficulty difficulty = Difficulty.MEDIUM;
    private int level = 2;
    /** F-17C: free cruise, no clock and no score. */
    private boolean explore;
    private final WeatherFx weather = new WeatherFx();
    private float exploreT;
    private static final float EXPLORE_REPLAN_S = 300f, EXPLORE_SKY = 0.3f;
    private boolean inTackle, rulesPending, visitOn;
    private float visitEndT, lastDt, rippleT;
    private final float[] bProj = new float[16], bView = new float[16], bVp = new float[16], bEye = new float[3], bTgt = new float[3], bUp = {0f, 1f, 0f};
    private final int[] caught = new int[Species.values().length];
    private int newMask;
    private final FishCard cardArt = new FishCard();
    private boolean attached, started, low, anchored, leaned, shoreDone;
    private float clock, lamp, nearShore, lastBump = -9f, introT;
    private float steerShown, fps, keyHold;
    private String shoreResult = "shore test: waiting";
    // speed bench (Play/Pause key): the boat stands still and each phase switches one part of the picture off for 5 s
    private static final String[] BENCH = {"everything", "no trees", "no buildings", "no dressing at all", "no far ring", "no trees, buildings, far", "water lite", "water flat", "terrain only"};
    private static final float BENCH_PHASE_S = 5f;
    private final float[] benchFps = new float[BENCH.length];
    private boolean benchOn, benchDone;
    /** Both hands up: how long they have been up, whether the last action still waits for them to come down, and whether the child ever used it. */
    private float handsT, brakeHint, leaveT;
    private static final float LEAVE_S = 1.6f;
    private boolean handsLatch, braked;
    private float benchT, benchSum;
    private int benchN;
    private final BoatCamera.Floor floor = new BoatCamera.Floor() {
        @Override
        public float top(float x, float z) {
            float d = world.depthAt(x, z);
            float h = world.heightAt(x, z);
            float w = d > 0f ? waves.height(x, z, clock, d) : 0f;
            return Math.max(h, w);
        }
    };

    /**
     * Creates the scene.
     * @param env what the menus share
     * @param gl the fishing GL view
     * @param ctx a context, for the assets
     */
    public SailScene(TileMenu.Env env, FishGlView gl, Context ctx) {
        this(env, gl, ctx, null);
    }

    /**
     * Creates the scene as the fishing game.
     * @param env what the menus share
     * @param gl the fishing GL view
     * @param ctx a context
     * @param tackle the tackle screen the game embeds (null = the plain sailing debug tile)
     */
    public SailScene(TileMenu.Env env, FishGlView gl, Context ctx, TackleScreen tackle) {
        this.tackle = tackle;
        this.game = tackle != null;
        this.catchScr = game ? new com.wiggleplay.app.games.fishing.ui.CatchScreen(env, gl) : null;
        this.env = env;
        this.gl = gl;
        this.ctx = ctx.getApplicationContext();
        com.wiggleplay.app.games.fishing.fish.FishIcons.init(this.ctx.getAssets());
        this.hud = new Hud(env, ROUND_S, "sky");
        text.setTypeface(Theme.FONT);
        text.setTextSize(26f);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override
    public void enter(SceneArgs args) {
        env.leaveMenus();
        if (game) {
            level = Math.max(1, Math.min(3, args.getInt("level", 2)));
            difficulty = Difficulty.values()[level - 1];
            explore = args.getInt("explore", 0) == 1;
            exploreT = 0f;
            hud.setUnlimited(explore);
            weather.reset(explore);
            flow.setUnlimited(explore);
            rulesPending = !explore && env.profile != null && !env.profile.fishRulesSeen(level);
            hud.setRules(rules);
            inTackle = false;
            visitOn = false;
        }
        low = GameView.quality == GameView.LOW;
        started = false;
        attached = false;
        if (loaded == null) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        loaded = WorldData.load(ctx.getAssets());
                    } catch (IOException e) {
                        error = String.valueOf(e.getMessage());
                    }
                }
            }, "fish-sail-load").start();
        }
    }

    @Override
    public void exit() {
        if (inTackle) tackle.exit();
        inTackle = false;
        gl.hide();
        attached = false;
        if (game) {
            // free everything the lake holds: the GL buffers, the world, the plan and the sprites of the menus
            gl.release();
            loaded = null;
            world = null;
            planner = null;
            plan = null;
            piers = null;
            session = null;
            com.wiggleplay.app.core.SpriteCache.shared().removePrefix("fish_");
            com.wiggleplay.app.core.SpriteCache.shared().removePrefix("tile_");
            com.wiggleplay.app.core.SpriteCache.shared().removePrefix("tileicon_");
        }
        if (env.sfx != null) {
            env.sfx.stopLoop("fish_engine");
            env.sfx.stopLoop("fish_wash");
        }
    }

    private void newRound() {
        ensurePlanner();
        chooseStart();
        boat = new BoatModel(world, waves, startX, startZ, startYaw);
        anchored = false;
        leaned = false;
        introT = 0f;
        view.reset();
        lean.reset();
        cam.reset(boat.x(), boat.heave(), boat.z(), boat.yaw(), floor);
        hud.start(1, game && rulesPending);
        planSpots();
        placeBirds();
        if (game) {
            flow.start();
            weather.reset(explore);
            if (session == null) {
                session = new FishingSession(new WorldDataProbe(world));
                session.setListener(sessionListener);
                session.setLog(log);
            }
            session.logic().scoring().reset();
            java.util.Arrays.fill(caught, 0);
            java.util.Arrays.fill(bestKg, 0f);
            catchOn = false;
            newMask = 0;
            inTackle = false;
            visitOn = false;
        }
    }

    private final Hud.RulesPainter rules = new Hud.RulesPainter() {
        private final HowToFigure fig = new HowToFigure();
        private final HowToPose ps = new HowToPose();

        @Override
        public void draw(Canvas c) {
            float t = (System.nanoTime() / 1e9f) % 1000f;
            String[] cap = {"Lean to sail", "Swing to cast", "Pump your hand", "Circle to reel", "Pull at the !"};
            for (int i = 0; i < 5; i++) {
                float cx = 205f + i * 378f;
                ps.set(HowToPose.STAND);
                boolean bang = false;
                switch (i) {
                    case 0: ps.lerp(HowToPose.LEAN_LEFT, HowToPose.LEAN_RIGHT, 0.5f + 0.5f * (float) Math.sin(t * 2.4f)); break;
                    case 1: {
                        // one arm: up, point, then a swing down
                        float u = (t % 2.6f) / 2.6f;
                        float a;
                        float e;
                        if (u < 0.30f) { a = 20f + 145f * ease(u / 0.30f); e = 10f; }
                        else if (u < 0.55f) { a = 165f; e = 0f; }
                        else if (u < 0.70f) { float k = ease((u - 0.55f) / 0.15f); a = 165f - 140f * k; e = 35f * k; }
                        else { a = 25f; e = 35f * (1f - ease((u - 0.70f) / 0.30f)); }
                        ps.shR = a;
                        ps.elR = e;
                        break;
                    }
                    case 2:
                        // the hand pumps up and down, big or small
                        ps.shR = 65f + 40f * (float) Math.sin(t * 5.5f);
                        ps.elR = 45f + 30f * (float) Math.sin(t * 5.5f + 1f);
                        break;
                    case 3:
                        // the elbow stays, the hand goes round it
                        ps.shR = 50f;
                        ps.elR = (t * 330f) % 360f;
                        break;
                    default: {
                        // wait, the ! shows, the arm snaps up
                        float u = (t % 2.4f) / 2.4f;
                        float a = 25f;
                        float e = 40f;
                        if (u > 0.40f) bang = true;
                        if (u >= 0.45f && u < 0.55f) { float k = ease((u - 0.45f) / 0.10f); a = 25f + 130f * k; e = 40f - 30f * k; }
                        else if (u >= 0.55f && u < 0.85f) { a = 155f; e = 10f; }
                        else if (u >= 0.85f) { float k = ease((u - 0.85f) / 0.15f); a = 155f - 130f * k; e = 10f + 30f * k; }
                        ps.shR = a;
                        ps.elR = e;
                        ps.reachR = 0f;
                        break;
                    }
                }
                fig.draw(c, ps, cx, 880f, 380f, HowToFigure.BLUE);
                if (bang) Theme.drawBanner(c, "!", cx - 110f, 560f, 64f, 0xFFFFD54F, Theme.INK);
                Theme.drawBanner(c, cap[i], cx, 960f, 32f, 0xE6F3EBDD, Theme.INK);
            }
        }

        private float ease(float k) {
            k = Math.max(0f, Math.min(1f, k));
            return k * k * (3f - 2f * k);
        }

        @Override
        public String speech() {
            return "Lean to sail. Swing one arm up, point, and down to cast. Pump one hand up and down to work the lure, or circle it around your elbow to reel. Pull your arm up when you see the exclamation mark!";
        }
    };

    private final FishingSession.Listener sessionListener = new FishingSession.Listener() {
        @Override
        public void onHooked() {
            flow.setFighting(true);
            env.sfx("select");
        }

        @Override
        public void onCaught(Catch c) {
            flow.recordCatch();
            caught[c.species.ordinal()]++;
            bestKg[c.species.ordinal()] = Math.max(bestKg[c.species.ordinal()], c.weightKg);
            if (env.profile != null) {
                com.wiggleplay.app.games.fishing.logic.FishBook book =
                        com.wiggleplay.app.games.fishing.logic.FishBook.parse(env.profile.fishBookData(), env.profile.fishBook());
                com.wiggleplay.app.games.fishing.logic.Lure used = session != null ? session.logic().lure() : null;
                if (book.record(c.species, c.weightKg, used)) newMask |= 1 << c.species.ordinal();
                env.profile.setFishBook(book.serialise(), book.mask());
            }
            env.sfx("star");
        }

        @Override
        public void onLost(FishingEvents.Miss why) {
            flow.recordMiss();
            env.sfx("boing");
        }
    };

    private java.util.Set<Species> bookSet() {
        java.util.Set<Species> b = java.util.EnumSet.noneOf(Species.class);
        int mask = env.profile != null ? env.profile.fishBook() : 0;
        for (Species sp : Species.values()) if ((mask & (1 << sp.ordinal())) != 0) b.add(sp);
        return b;
    }

    private void beginVisit() {
        SpotPlanner.Spot here = plan.spots.get(approach.active());
        flow.arrive();
        log.event("spot", "id " + here.id + " " + here.species[0] + "/" + here.species[1] + " dist " + Math.round(Math.hypot(here.x - boat.x(), here.z - boat.z())) + "m");
        visitOn = false;
        visitEndT = 0f;
        inTackle = true;
        tackle.embed(world);
        tackle.setSpot(here.species, difficulty, bookSet(), new TackleScreen.Listener() {
            @Override
            public void onGo(Rod rod, Lure lure) {
                startFishing(rod, lure);
            }
        });
        tackle.enter(SceneArgs.EMPTY);
    }

    private void startFishing(Rod rod, Lure lure) {
        if (inTackle) tackle.exit();
        inTackle = false;
        flow.tackleDone();
        SpotPlanner.Spot here = plan.spots.get(approach.active());
        placeSchool(here, rod);
        session.begin(difficulty, here, pov, rod, lure);
        log.event("tackle", rod + " " + lure);
        visitOn = true;
    }

    /** Moves the school to open water straight ahead of the child, inside the cast reach of the rod, so it is always in the picture. */
    private void placeSchool(SpotPlanner.Spot sp, Rod rod) {
        float dx = pov.targetX - pov.eyeX, dz = pov.targetZ - pov.eyeZ;
        float len = (float) Math.sqrt(dx * dx + dz * dz);
        if (len < 0.01f) return;
        dx /= len;
        dz /= len;
        float want = rod.range * 0.65f;
        float[] tries = {want, want * 0.8f, want * 0.6f, 11f, 8f};
        for (float k : tries) {
            float x = pov.eyeX + dx * k, z = pov.eyeZ + dz * k;
            if (world.shoreDist(x, z) < -6f && world.depthAt(x, z) > 1.2f) {
                sp.x = x;
                sp.z = z;
                return;
            }
        }
    }

    private void endVisit() {
        visitOn = false;
        flow.leave();
        approach.finishFishing();
        cam.setSideView(false, 1f);
    }

    private void finishRound() {
        if (inTackle) tackle.exit();
        inTackle = false;
        visitOn = false;
        flow.finish();
        if (approach.phase() == ApproachController.Phase.FISH) {
            approach.finishFishing();
            cam.setSideView(false, 1f);
        }
        Scoring sc = session.logic().scoring();
        int stars = sc.stars(difficulty);
        if (env.profile != null) env.profile.recordStars("fishing", level, stars);
        hud.finish(stars, 0, sc.score(), 0);
        java.io.File logDir = ctx.getExternalFilesDir(null);
        String sum = log.endRound(sc.score(), stars, logDir != null ? logDir : ctx.getFilesDir());
        if (!sum.isEmpty()) Log.i(TAG, "FISHLOG " + sum);
        catchScr.show(caught, bestKg, newMask);
        catchScr.setScore(sc.score());
        Log.i(TAG, "FISHGAME catch screen: score " + sc.score() + " fish " + sc.fishCount() + " counted " + java.util.Arrays.toString(caught));
        catchOn = true;
        Log.i(TAG, "FISHGAME round over level " + level + " score " + sc.score() + " offered " + sc.offered() + " stars " + stars + " fish " + sc.fishCount());
    }

    /** The round's rules, run every frame while the clock moves. */
    private void gameStep(float dt) {
        if (approach.timerRunning()) {
            flow.tick(dt);
            log.tick(dt);
        }
        if (approach.phase() == ApproachController.Phase.FISH && flow.phase() == FishingFlow.Phase.SAILING) beginVisit();
        if (inTackle && flow.tackleTimeUp()) {
            int last = env.profile != null ? env.profile.fishLastTackle() : 10;
            startFishing(Rod.values()[Math.min(Rod.values().length - 1, last / 10)], Lure.values()[Math.min(Lure.values().length - 1, last % 10)]);
        }
        fhud.leaveMsg = flow.phase() == FishingFlow.Phase.FISHING ? flow.overReason() : "";
        if (hud.phase() == Hud.ENDING && flow.roundOver()) finishRound();
    }

    private void ensurePlanner() {
        if (planner == null) {
            LakeMap map = new LakeMap(world);
            catalog = new SpotCatalog(world.spotsJson, world);
            planner = new SpotPlanner(map, catalog, world.startX, world.startZ);
            chart = new ChartOverlay(world);
            piers = Pier.parse(world.piersJson);
        }
    }

    /**
     * A random start for the round: the old harbour start, or open water about 130 m from one of the fishing spots of the lake (the boat
     * faces the spot), so every part of the lake gets visited over the rounds.
     */
    private void chooseStart() {
        startX = world.startX;
        startZ = world.startZ;
        startYaw = world.startYawDeg;
        java.util.List<SpotCatalog.Spot> all = catalog.spots();
        int pick = startRnd.nextInt(all.size() + 1);
        if (pick >= all.size()) return;   // the harbour
        SpotCatalog.Spot sp = all.get(pick);
        float[] dists = {130f, 80f, 190f};
        float a0 = startRnd.nextFloat() * 6.2831855f;
        for (float d : dists) {
            for (int k = 0; k < 16; k++) {
                float a = a0 + k * 0.3926991f;
                float x = sp.x + (float) Math.cos(a) * d, z = sp.z + (float) Math.sin(a) * d;
                if (world.depthAt(x, z) > 4f && world.shoreDist(x, z) < -45f) {
                    startX = x;
                    startZ = z;
                    startYaw = (float) Math.toDegrees(Math.atan2(sp.x - x, sp.z - z));
                    return;
                }
            }
        }
    }

    /** Plans the round: every fishing spot of the lake is there (the finder only shows the ones within range) and sets up the clues and the arrival. */
    private float roundU() {
        return explore ? EXPLORE_SKY : Math.min(1f, hud.elapsed() / ROUND_S);
    }

    private void planSpots() {
        roundNo++;
        long seed = (System.currentTimeMillis() / 86400000L) * 10L + roundNo;
        plan = planner.planAll(seed);
        clues = new ClueSystem(plan.spots, seed);
        spotView.resetSchools(plan.spots, seed);
        approach = new ApproachController(plan.spots);
        boat.setSpeedScale(1f);
        Log.i(TAG, "FISHSAIL plan seed " + seed + " relaxed " + plan.relaxed + " route " + Math.round(plan.routeMeters) + " m: " + describePlan());
    }

    private String describePlan() {
        StringBuilder b = new StringBuilder();
        for (SpotPlanner.Spot sp : plan.spots) {
            b.append(sp.type).append('#').append(sp.id).append(' ').append(sp.species[0].label).append('/').append(sp.species[1].label).append(" school ").append(sp.school).append("; ");
        }
        return b.toString();
    }

    private Pier nearestPier(SpotPlanner.Spot sp) {
        Pier best = null;
        float bd = 1e9f;
        for (Pier p : piers) {
            float d = p.distance(sp.x, sp.z);
            if (d < bd) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    /** Four gull flocks (the most the bird system has); they are sent to the nearest spots in range every update. Two loons on quiet water. */
    private void placeBirds() {
        birds.clear();
        for (int i = 0; i < flockId.length; i++) {
            SpotPlanner.Spot sp = plan.spots.get(Math.min(i, plan.spots.size() - 1));
            flockId[i] = birds.spawnFlock(sp.x, sp.z, 32f, 3);
            birds.setFlockShown(flockId[i], 0f);
            flockSpot[i] = -1;
        }
        float[] lx = new float[2], lz = new float[2];
        int found = 0;
        for (int k = 0; k < 36 && found < 2; k++) {
            float a = k * 0.6981f, r = 140f + (k % 3) * 70f;
            float x = startX + (float) Math.cos(a) * r, z = startZ + (float) Math.sin(a) * r;
            if (world.depthAt(x, z) > 3f && world.shoreDist(x, z) < -40f) {
                lx[found] = x;
                lz[found] = z;
                found++;
            }
        }
        if (found == 2) birds.placeLoons(lx[0], lz[0], lx[1], lz[1]);
    }

    @Override
    public void update(float dt, Frame f) {
        lastDt = dt;
        if (world == null && loaded != null) world = loaded;
        if (world != null && !attached) {
            gl.setWorld(world);
            gl.setLow(low);
            gl.show();
            gl.resetWaterLadder();
            // the view keeps the last picture it was given (the tackle screen's lures, say) until a new one comes: give it an empty one at once
            frame.terrain = frame.far = frame.water = frame.dress = frame.boat = false;
            frame.foamN = frame.partN = frame.birdN = frame.fishN = frame.pN = frame.rN = 0;
            frame.propName = null;
            gl.submit(frame);
            attached = true;
            newRound();
            if (!shoreDone) runShoreTest();
        }
        if (!attached) return;
        if (!started) loadT += dt;
        boolean ready = gl.terrainReady() && loadT > LOAD_MIN_S;
        if (ready && !started) {
            started = true;   // the round was built before the load screen (same start); the countdown only starts once the lake is drawn
            hud.start(1, game && rulesPending);
            if (game) {
                flow.start();
                log.setEnabled(env.profile != null && env.profile.fishLog());
                log.beginRound(difficulty.name(), startX, startZ);
            }
        }
        String act = !started || catchOn ? null : hud.update(approach == null || (approach.timerRunning() && !inTackle) ? dt : 0f, f);
        if ("back".equals(act) || "home".equals(act)) {
            env.go("gameselect", SceneArgs.EMPTY);
            return;
        }
        if ("again".equals(act)) {
            rulesPending = false;
            started = false;   // a new random start: show the load screen while the lake there is drawn
            loadT = 0f;
            newRound();
            return;
        }
        if ("rules".equals(act)) hud.openRules();
        if ("go".equals(act)) {
            if (env.profile != null && game) env.profile.setFishRulesSeen(level);
            rulesPending = false;
            hud.start(1, false);
        }
        if (game && started && hud.running() && hud.phase() == Hud.PLAYING) weather.update(dt);
        if (explore && started && flow.phase() == FishingFlow.Phase.SAILING && !visitOn && !inTackle && !anchored
                && approach != null && approach.phase() == ApproachController.Phase.SAIL && hud.phase() == Hud.PLAYING) {
            exploreT += dt;
            if (exploreT >= EXPLORE_REPLAN_S) {   // new fish, new spots (the book stays)
                exploreT = 0f;
                planSpots();
                placeBirds();
            }
        }
        updateHands(dt, f);
        updateLeave(dt, f);
        boolean ok = !game && (f.input.pressed(KeyEvent.KEYCODE_DPAD_CENTER) || f.input.pressed(KeyEvent.KEYCODE_ENTER));
        if (ok && approach.phase() == ApproachController.Phase.FISH && fishT > 0.8f) {
            approach.finishFishing();   // the placeholder for the fishing of F-14
            cam.setSideView(false, 1f);
        } else if (ok && !game) {
            low = !low;
            gl.setLow(low);
            gl.resetWaterLadder();
        }
        if (!game && (f.input.pressed(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) || f.input.pressed(KeyEvent.KEYCODE_MEDIA_PLAY)) && boat != null) {
            benchOn = !benchOn;
            benchDone = false;
            benchT = 0f;
            benchSum = 0f;
            benchN = 0;
            if (benchOn) boat.anchor();
            else boat.resume();
        }
        if (!game && f.input.pressed(KeyEvent.KEYCODE_DPAD_UP)) lamp = lamp > 0.5f ? 0f : 1f;
        if (!game && f.input.pressed(KeyEvent.KEYCODE_DPAD_DOWN) && approach.phase() == ApproachController.Phase.SAIL) {
            anchored = !anchored;
            if (anchored) boat.anchor();
            else boat.resume();
            cam.setSideView(anchored, 1f);
        }

        // steering: the lean of the shoulders; the keys do the same when nobody is seen
        boolean test = "test".equals(f.pose.source);
        lean.update(test ? null : f.pose.players[0], f.pose.timeMs, dt);
        float s = lean.steer();
        // the remote's Left key arrives as one tap (long press is the fps view), so a tap steers for half a second
        if (f.input.pressed(KeyEvent.KEYCODE_DPAD_LEFT) || f.input.pressed(KeyEvent.KEYCODE_MEDIA_REWIND)) keyHold = -0.5f;
        if (f.input.pressed(KeyEvent.KEYCODE_DPAD_RIGHT) || f.input.pressed(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)) keyHold = 0.5f;
        if (f.input.held(KeyEvent.KEYCODE_DPAD_RIGHT)) keyHold = 0.5f;
        if (keyHold != 0f) {
            s = keyHold < 0f ? -1f : 1f;
            keyHold -= Math.signum(keyHold) * dt;
            if (Math.abs(keyHold) < dt) keyHold = 0f;
        }
        steerShown = s;
        if (Math.abs(s) > 0.5f) leaned = true;

        boolean sail = started && hud.running();
        clock += dt;
        if (sail) updateSpots(dt);
        if (game && sail) gameStep(dt);
        if (sail) {
            boat.update(dt, -s, clock);
            if (hud.phase() == Hud.PLAYING) introT += dt;
        } else if (boat != null) {
            boat.update(dt, 0f, clock);   // keeps the waves moving the hull while the countdown runs
        }
        float sd = world.shoreDist(boat.x(), boat.z());
        nearShore = Math.max(0f, Math.min(1f, (8f + sd) / 8f));
        float ahead = world.shoreDist(boat.x() + (float) Math.sin(boat.yaw()) * 12f, boat.z() + (float) Math.cos(boat.yaw()) * 12f);
        if (sail && ahead > -3f && clock - lastBump > 2.5f && boat.speed() > 2f) {
            lastBump = clock;
            env.sfx("bonk", 0.6f);
        }
        cam.update(dt, boat.x(), boat.heave(), boat.z(), boat.yaw(), boat.roll(), floor);

        frame.terrain = frame.far = frame.water = true;
        frame.waterMode = 0;
        frame.eyeX = cam.eyeX;
        frame.eyeY = cam.eyeY;
        frame.eyeZ = cam.eyeZ;
        frame.targetX = cam.targetX;
        frame.targetY = cam.targetY;
        frame.targetZ = cam.targetZ;
        frame.fovY = cam.fov;
        frame.camRoll = cam.roll;
        frame.time = clock;
        pierPov = false;
        if (plan != null && approach.firstPerson()) {
            SpotPlanner.Spot here = plan.spots.get(approach.active());
            Pier pier = here.isPier() ? nearestPier(here) : null;
            pierPov = pier != null;
            if (pier != null) pov.forPier(pier, here.x, here.z);
            else pov.forBoat(boat.x(), boat.heave(), boat.z(), boat.yaw(), here.x, here.z, world::shoreDist);
            frame.eyeX = pov.eyeX;
            frame.eyeY = pov.eyeY;
            frame.eyeZ = pov.eyeZ;
            frame.targetX = pov.targetX;
            frame.targetY = pov.targetY;
            frame.targetZ = pov.targetZ;
            frame.fovY = 60f;
            frame.camRoll = 0f;
            if (game && visitOn && sail) {
                session.update(dt, f, pov);
                rippleT -= dt;
                if (rippleT <= 0f) {
                    rippleT = 0.7f + rnd.nextFloat() * 0.9f;
                    SpotPlanner.Spot sp = plan.spots.get(approach.active());
                    gl.ripple(sp.x + (rnd.nextFloat() - 0.5f) * 8f, sp.z + (rnd.nextFloat() - 0.5f) * 8f);
                    if (rnd.nextInt(3) == 0) gl.splash(sp.x + (rnd.nextFloat() - 0.5f) * 6f, sp.z + (rnd.nextFloat() - 0.5f) * 6f, 0.35f);
                }
            }
        }
        frame.pN = 0;
        frame.rN = 0;
        if (plan != null) {
            spotView.setCamera(frame);
            spotView.setLow(low);
            spotView.fillShadows(frame, plan.spots, clues, clock, dt);
            if (game && visitOn && approach.firstPerson()) session.fill(frame);
        }
        float progress = explore ? EXPLORE_SKY : hud.phase() == Hud.PLAYING ? roundU() : (hud.phase() == Hud.ENDING ? 1f : 0f);
        day.set(progress);
        birds.update(dt, 0f);
        frame.dress = true;
        System.arraycopy(day.top, 0, frame.skyTop, 0, 3);
        System.arraycopy(day.horizon, 0, frame.skyHorizon, 0, 3);
        System.arraycopy(day.toSun, 0, frame.sunDir, 0, 3);
        System.arraycopy(day.tint, 0, frame.tint, 0, 3);
        frame.birdN = Math.min(birds.count(), FishFrame.BIRDS);
        System.arraycopy(birds.data, 0, frame.bird, 0, frame.birdN * FishFrame.BIRD_F);
        view.update(dt, boat, clock, Math.max(lamp, day.lamp), nearShore, frame);
        if (pierPov && plan != null && approach.firstPerson()) {
            // fishing from a pier: the boat is moored well behind the child, not in the view of the water
            frame.shipX = pov.eyeX - (float) Math.sin(pov.yaw) * 40f;
            frame.shipZ = pov.eyeZ - (float) Math.cos(pov.yaw) * 40f;
        }
        frame.dressMask = 7;
        frame.boatCut = 0f;   // the boat is never cut: the camera is above it instead
        frame.boatEnd = pov.end();
        if (benchOn) {
            int ph = Math.min(BENCH.length - 1, (int) (benchT / BENCH_PHASE_S));
            float into = benchT - ph * BENCH_PHASE_S;
            if (into >= 2f) {
                benchSum += gl.stats().fps();
                benchN++;
            }
            switch (ph) {
                case 1: frame.dressMask = 6; break;
                case 2: frame.dressMask = 5; break;
                case 3: frame.dress = false; break;
                case 4: frame.far = false; break;
                case 5: frame.dressMask = 4; frame.far = false; break;
                case 6: frame.waterMode = 1; break;
                case 7: frame.waterMode = 2; break;
                case 8: frame.dress = false; frame.far = false; frame.water = false; break;
                default: break;
            }
            benchT += dt;
            int next = Math.min(BENCH.length, (int) (benchT / BENCH_PHASE_S));
            if (next != ph) {
                benchFps[ph] = benchN > 0 ? benchSum / benchN : 0f;
                Log.i(TAG, "FISHBENCH " + BENCH[ph] + " " + Math.round(benchFps[ph] * 10f) / 10f + " fps");
                benchSum = 0f;
                benchN = 0;
                if (next >= BENCH.length) {
                    benchOn = false;
                    benchDone = true;
                    boat.resume();
                }
            }
        }
        if (game && catchOn) {
            if (catchScr.update(dt, f)) catchOn = false;
        } else if (game && inTackle) {
            if (hud.running()) tackle.update(dt, f);
        } else {
            gl.submit(frame);
        }
        fps = gl.stats().fps();

        if (env.sfx != null) {
            float v = Math.max(0f, boat.speed() / BoatModel.CRUISE);
            if (sail && v > 0.05f) {
                env.sfx.loop("fish_engine", 0.8f + 0.5f * v, 0.22f);
                env.sfx.loop("fish_wash", 0.9f + 0.2f * v, 0.25f * Math.min(1f, v));
            } else {
                env.sfx.stopLoop("fish_engine");
                env.sfx.stopLoop("fish_wash");
            }
        }
    }

    /** Both hands above the shoulders: slow down while held, stop and anchor after 1.4 s, hands up again to sail on. */
    private void updateHands(float dt, Frame f) {
        if (boat == null || approach == null || approach.phase() != ApproachController.Phase.SAIL || !hud.running()) {
            handsT = 0f;
            if (braked && boat != null) boat.setBrake(false);
            braked = false;
            return;
        }
        boolean up = !"test".equals(f.pose.source) && handsUp(f.pose.players[0]);
        if (f.input.held(KeyEvent.KEYCODE_DPAD_UP) && f.input.held(KeyEvent.KEYCODE_DPAD_DOWN)) up = true;   // the remote, for testing
        handsT = up ? handsT + dt : 0f;
        if (!up) handsLatch = false;
        if (anchored) {
            if (handsT > 0.8f && !handsLatch) {
                handsLatch = true;
                anchored = false;
                boat.resume();
                cam.setSideView(false, 1f);
                env.sfx("bonk", 0.4f);
            }
            return;
        }
        braked = up && handsT > 0.3f && !handsLatch;
        boat.setBrake(braked);
        if (braked) brakeHint = 99f;
        if (braked && handsT > 1.4f) {
            handsLatch = true;
            braked = false;
            boat.setBrake(false);
            anchored = true;
            boat.anchor();
            cam.setSideView(true, 1f);
            env.sfx("bonk", 0.5f);
        }
    }

    /**
     * Leaving a spot is always the child's choice: both hands above the shoulders for 1.6 s (or Up and Down held together on the remote)
     * while nothing is going on (no cast in the air, no bite, no fight). One arm up is a cast, so the two cannot be mixed up.
     */
    private void updateLeave(float dt, Frame f) {
        if (!game || !visitOn || flow.phase() != FishingFlow.Phase.FISHING || session == null) {
            leaveT = 0f;
            fhud.leaveProg = 0f;
            return;
        }
        com.wiggleplay.app.games.fishing.logic.FishingState st = session.logic().state();
        boolean calm = st == com.wiggleplay.app.games.fishing.logic.FishingState.READY || st == com.wiggleplay.app.games.fishing.logic.FishingState.CHARGING
                || st == com.wiggleplay.app.games.fishing.logic.FishingState.MISSED;
        boolean up = !"test".equals(f.pose.source) && handsUp(f.pose.players[0]);
        if (f.input.held(KeyEvent.KEYCODE_DPAD_UP) && f.input.held(KeyEvent.KEYCODE_DPAD_DOWN)) up = true;
        leaveT = up && calm ? leaveT + dt : Math.max(0f, leaveT - 2f * dt);
        fhud.leaveProg = Math.min(1f, leaveT / LEAVE_S);
        if (leaveT >= LEAVE_S) {
            leaveT = 0f;
            fhud.leaveProg = 0f;
            endVisit();
        }
    }

    private static boolean handsUp(com.wiggleplay.app.pose.PlayerPose p) {
        if (p == null || !p.present) return false;
        com.wiggleplay.app.pose.Keypoint lw = p.kps[com.wiggleplay.app.pose.Kp.L_WRIST], rw = p.kps[com.wiggleplay.app.pose.Kp.R_WRIST];
        com.wiggleplay.app.pose.Keypoint ls = p.kps[com.wiggleplay.app.pose.Kp.L_SHOULDER], rs = p.kps[com.wiggleplay.app.pose.Kp.R_SHOULDER];
        if (lw.s < 0.3f || rw.s < 0.3f || ls.s < 0.3f || rs.s < 0.3f) return false;
        float line = Math.min(ls.y, rs.y);
        return lw.y < line && rw.y < line;
    }

    /** Spots: the slow zone, the clues, the ring and the arrival (everything between sailing and the first-person view). */
    private void updateSpots(float dt) {
        ApproachController.Phase before = approach.phase();
        float near = 1e9f;
        for (SpotPlanner.Spot sp : plan.spots) {
            if (!sp.visited) near = Math.min(near, (float) Math.hypot(sp.x - boat.x(), sp.z - boat.z()));
        }
        // a fished spot opens again once the boat has sailed away from it, so it can be fished again later
        if (before == ApproachController.Phase.SAIL) {
            for (SpotPlanner.Spot sp : plan.spots) {
                if (sp.visited && Math.hypot(sp.homeX - boat.x(), sp.homeZ - boat.z()) > REVISIT_M) {
                    sp.visited = false;
                    sp.x = sp.homeX;
                    sp.z = sp.homeZ;
                }
            }
        }
        if (before == ApproachController.Phase.SAIL) boat.setSpeedScale(near < 45f ? 0.5f : 1f);
        approach.update(dt, boat.x(), boat.z(), boat.speed());
        clues.update(dt, boat.x(), boat.z());
        assignFlocks();
        for (int i = 0; i < plan.spots.size(); i++) {
            if (clues.takeRipple(i)) {
                SpotPlanner.Spot sp = plan.spots.get(i);
                gl.ripple(sp.x + (rnd.nextFloat() - 0.5f) * 10f, sp.z + (rnd.nextFloat() - 0.5f) * 10f);
            }
        }
        if (approach.takeAnchorEvent()) {
            boat.anchor();
            cam.setSideView(true, 1f);
            gl.splash(boat.x() + (float) Math.sin(boat.yaw()) * 3.5f, boat.z() + (float) Math.cos(boat.yaw()) * 3.5f, 0.8f);
            env.sfx("bonk", 0.5f);
        }
        if (approach.takeCutEvent()) fishT = 0f;
        if (approach.phase() == ApproachController.Phase.FISH) fishT += dt;
        if (approach.takeLiftedEvent()) {
            boat.resume();
            boat.setSpeedScale(1f);
            cam.setSideView(false, 1f);
        }
    }

    /** Keeps the four flocks over the nearest unvisited spots inside gull range (a flock leaves only after its gulls have faded out). */
    private void assignFlocks() {
        int n = plan.spots.size();
        for (int k = 0; k < flockId.length; k++) {
            int i = flockSpot[k];
            if (i >= 0) {
                SpotPlanner.Spot cur = plan.spots.get(i);
                if (cur.visited || clues.gull(i) <= 0f && Math.hypot(cur.x - boat.x(), cur.z - boat.z()) > ClueSystem.GULL_R) {
                    birds.setFlockShown(flockId[k], 0f);
                    flockSpot[k] = i = -1;
                }
            }
            if (i < 0) {
                int best = -1;
                float bd = ClueSystem.GULL_R;
                for (int j = 0; j < n; j++) {
                    SpotPlanner.Spot sp = plan.spots.get(j);
                    if (sp.visited) continue;
                    boolean taken = false;
                    for (int q = 0; q < flockSpot.length; q++) taken |= flockSpot[q] == j;
                    if (taken) continue;
                    float d = (float) Math.hypot(sp.x - boat.x(), sp.z - boat.z());
                    if (d < bd) {
                        bd = d;
                        best = j;
                    }
                }
                if (best >= 0) {
                    flockSpot[k] = i = best;
                    birds.moveFlock(flockId[k], plan.spots.get(best).x, plan.spots.get(best).z);
                }
            }
            if (i >= 0) birds.setFlockShown(flockId[k], clues.gull(i));
        }
    }

    /** 20 headings at the shore: boat, camera and rules only (no drawing). Logs one line per run. */
    private void runShoreTest() {
        shoreDone = true;
        int ok = 0;
        float worstClear = 1e9f;
        float t0 = clock;
        StringBuilder res = new StringBuilder();
        for (int k = 0; k < SHORE_RUNS; k++) {
            float hdg = (float) Math.toRadians(k * 18f + 7f);
            float sx = (float) Math.sin(hdg), cz = (float) Math.cos(hdg);
            float d = 0f;
            while (d < 1400f && world.shoreDist(world.startX + sx * d, world.startZ + cz * d) < -3f && world.depthAt(world.startX + sx * d, world.startZ + cz * d) > 1.5f) d += 5f;
            float back = Math.max(0f, d - 60f);
            float px = world.startX + sx * back, pz = world.startZ + cz * back;
            BoatModel b = new BoatModel(world, waves, px, pz, (float) Math.toDegrees(hdg));
            BoatCamera c = new BoatCamera();
            float time = 100f + k * 20f;
            clock = time;
            c.reset(b.x(), b.heave(), b.z(), b.yaw(), floor);
            float clear = 1e9f, mx = 0f, mz = 0f;
            boolean inside = true;
            for (int i = 0; i < 600; i++) {
                float st = (k % 3 == 0) ? 0f : (k % 3 == 1 ? (i < 240 ? 1f : 0f) : (i < 240 ? -1f : 0f));
                time += 1f / 60f;
                clock = time;
                b.update(1f / 60f, st, time);
                c.update(1f / 60f, b.x(), b.heave(), b.z(), b.yaw(), b.roll(), floor);
                clear = Math.min(clear, c.eyeY - floor.top(c.eyeX, c.eyeZ));
                if (world.shoreDist(b.x(), b.z()) >= 0f || world.depthAt(b.x(), b.z()) < 0.8f) inside = false;
                if (i == 420) {
                    mx = b.x();
                    mz = b.z();
                }
            }
            float moved = (float) Math.sqrt((b.x() - mx) * (b.x() - mx) + (b.z() - mz) * (b.z() - mz));
            boolean good = inside && moved > 3f && clear >= BoatCamera.CLEARANCE - 0.01f;
            if (good) ok++;
            worstClear = Math.min(worstClear, clear);
            Log.i(TAG, "FISHSAIL shore " + k + " heading " + Math.round(Math.toDegrees(hdg)) + " start " + Math.round(back) + " m: inWater " + inside
                    + " movedLast3s " + Math.round(moved * 10f) / 10f + " minEyeClear " + Math.round(clear * 100f) / 100f + (good ? " OK" : " FAIL"));
        }
        clock = t0;
        shoreResult = "shore test: " + ok + "/" + SHORE_RUNS + " ok, least eye clearance " + Math.round(worstClear * 100f) / 100f + " m";
        Log.i(TAG, "FISHSAIL " + shoreResult);
    }

    /** Everything the game draws on top of the lake (the sailing parts are the same as the debug tile's). */
    private void drawGame(Canvas c) {
        if (hud.phase() == Hud.RULES) return;
        if (hud.phase() == Hud.END) return;   // the catch has its own screen before the stars
        boolean live = hud.phase() == Hud.PLAYING || hud.phase() == Hud.ENDING;
        if (plan == null || !live) return;
        if (inTackle) {
            tackle.draw(c);
            int left = (int) Math.ceil(flow.tackleLeft());
            fill.setColor(left <= 10 ? 0xFFE0452F : Theme.INK);
            c.drawCircle(Stage.W - 100f, Stage.H - 100f, 70f, fill);
            String t = left >= 60 ? (left / 60) + ":" + (left % 60 < 10 ? "0" : "") + (left % 60) : Integer.toString(left);
            Theme.drawCentered(c, t, Stage.W - 100f, Stage.H - 78f, left >= 60 ? 52f : 64f, 0xFFFFFFFF);
            return;
        }
        if (approach.firstPerson() && visitOn) {
            fhud.draw(c, session, difficulty == Difficulty.EASY, difficulty == Difficulty.MEDIUM || (difficulty == Difficulty.HARD && env.profile != null && env.profile.fishBook() != 0), difficulty != Difficulty.HARD, lastDt);
            spotView.drawWipe(c, approach.wipe());
            drawSun(c);
            return;
        }
        if (approach.firstPerson()) {
            spotView.drawWipe(c, approach.wipe());
            return;
        }
        spotView.drawLabels(c, plan.spots, clues, !hardLabels);
        if (approach.phase() == ApproachController.Phase.SAIL) drawBeacons(c);
        if (approach.phase() == ApproachController.Phase.SAIL && approach.ringSpot() >= 0) {
            spotView.drawRing(c, plan.spots.get(approach.ringSpot()), approach.ringProgress(), clock);
        }
        chart.draw(c, Stage.W - 130f, Stage.H - 270f, boat.x(), boat.z(), boat.yaw(), startX, startZ, plan.spots);
        spotView.drawWipe(c, approach.wipe());
        drawSun(c);
        if (anchored && hud.phase() == Hud.PLAYING && approach.phase() == ApproachController.Phase.SAIL) {
            Theme.drawBanner(c, "Hands up to sail on", Stage.W / 2f, 880f, 64f, 0xE6F3EBDD, Theme.INK);
            figure.draw(c, HowToPose.ARMS_UP, 230f, 1040f, 250f, HowToFigure.BLUE);
        } else if (leaned && brakeHint < 50f && introT > 8f && introT < 40f && approach.phase() == ApproachController.Phase.SAIL) {
            Theme.drawBanner(c, "Hands up to slow down. Keep them up to stop!", Stage.W / 2f + 100f, 880f, 56f, 0xE6F3EBDD, Theme.INK);
            figure.draw(c, HowToPose.ARMS_UP, 230f, 1040f, 250f, HowToFigure.BLUE);
        } else if (introT > 2f && introT < 9f && !leaned) {
            Theme.drawBanner(c, "Lean to steer", Stage.W / 2f, 880f, 64f, 0xE6F3EBDD, Theme.INK);
            float k = 0.5f + 0.5f * (float) Math.sin(introT * 2.4f);
            pose.lerp(HowToPose.LEAN_LEFT, HowToPose.LEAN_RIGHT, k);
            figure.draw(c, pose, 230f, 1040f, 250f, HowToFigure.BLUE);
        }
    }

    /** A pin over every spot not fished yet (an arrow at the screen edge when it is off to the side), with its distance. Easy always, Medium within 450 m, Hard within 220 m. */
    private void drawBeacons(Canvas c) {
        float range = FINDER_M;   // the distance finder wakes up only this close to a spot (all levels)
        bEye[0] = frame.eyeX;
        bEye[1] = frame.eyeY;
        bEye[2] = frame.eyeZ;
        bTgt[0] = frame.targetX;
        bTgt[1] = frame.targetY;
        bTgt[2] = frame.targetZ;
        com.wiggleplay.app.gl.Mat4.perspective(bProj, frame.fovY, Stage.W / Stage.H, 0.5f, 3000f);
        com.wiggleplay.app.gl.Mat4.lookAt(bView, bEye, bTgt, bUp);
        com.wiggleplay.app.gl.Mat4.multiply(bVp, bProj, bView);
        int nearest = -1;
        float nd = 1e9f;
        for (int i = 0; i < plan.spots.size(); i++) {
            SpotPlanner.Spot sp = plan.spots.get(i);
            if (sp.visited) continue;
            float d = (float) Math.hypot(sp.x - boat.x(), sp.z - boat.z());
            if (d < nd) {
                nd = d;
                nearest = i;
            }
        }
        int placed = 0;
        for (int pass = 0; pass < 2; pass++)
        for (int i = 0; i < plan.spots.size(); i++) {
            if ((i == nearest) != (pass == 1)) continue; // the nearest pin is drawn last, on top
            SpotPlanner.Spot sp = plan.spots.get(i);
            if (sp.visited) continue;
            float d = (float) Math.hypot(sp.x - boat.x(), sp.z - boat.z());
            if (d > range || d < 40f) continue;
            float wx = sp.x, wy = 6f, wz = sp.z;
            float cx = bVp[0] * wx + bVp[4] * wy + bVp[8] * wz + bVp[12];
            float cy = bVp[1] * wx + bVp[5] * wy + bVp[9] * wz + bVp[13];
            float cw = bVp[3] * wx + bVp[7] * wy + bVp[11] * wz + bVp[15];
            boolean behind = cw < 0.05f;
            float nx = behind ? -cx : cx / cw, ny = behind ? -cy : cy / cw;
            float m = Math.max(Math.abs(nx), Math.abs(ny));
            boolean edge = behind || m > 0.86f;
            if (edge) {
                float k = m < 0.001f ? 0f : 0.86f / m;
                nx *= k;
                ny *= k;
            }
            float sx = Stage.W / 2f + nx * (Stage.W / 2f - 110f), sy = Stage.H / 2f - ny * (Stage.H / 2f - 190f);
            sy = Math.max(190f, Math.min(Stage.H - 200f, sy));
            // pins that would sit on top of each other (and hide the distance) are nudged up
            for (int tries = 0; tries < 4; tries++) {
                boolean hit = false;
                for (int q = 0; q < placed; q++) {
                    if (Math.abs(pinX[q] - sx) < 170f && Math.abs(pinY[q] - sy) < 190f) {
                        sy = pinY[q] - 200f;
                        if (sy < 190f) sy = pinY[q] + 200f;
                        hit = true;
                    }
                }
                if (!hit) break;
            }
            if (placed < pinX.length) {
                pinX[placed] = sx;
                pinY[placed++] = sy;
            }
            float bob = 6f * (float) Math.sin(clock * 3f + i);
            float big = i == nearest ? 1f : 0.75f;
            fill.setColor(0xE6FFFFFF);
            c.drawCircle(sx, sy + bob, 54f * big, fill);
            fill.setColor(i == nearest ? 0xFFFFB02E : 0xFF4F9DDE);
            c.drawCircle(sx, sy + bob, 46f * big, fill);
            android.graphics.Bitmap icon = com.wiggleplay.app.games.fishing.fish.FishIcons.get(sp.species[0]);
            if (icon != null) {
                rect.set(sx - 40f * big, sy + bob - 20f * big, sx + 40f * big, sy + bob + 20f * big);
                c.drawBitmap(icon, null, rect, null);
            }
            if (!edge) {
                path.reset();
                path.moveTo(sx - 20f * big, sy + bob + 50f * big);
                path.lineTo(sx + 20f * big, sy + bob + 50f * big);
                path.lineTo(sx, sy + bob + 80f * big);
                path.close();
                fill.setColor(0xE6FFFFFF);
                c.drawPath(path, fill);
            }
            float ly = sy + bob + (edge ? 100f : 125f) * big;
            rect.set(sx - 62f, ly - 32f, sx + 62f, ly + 14f);
            fill.setColor(0xCC10303F);
            c.drawRoundRect(rect, 23f, 23f, fill);
            Theme.drawCentered(c, Math.round(d) + " m", sx, ly, 34f, 0xFFFFFFFF);
        }
    }

    private final android.graphics.Path path = new android.graphics.Path();
    private final float[] pinX = new float[16], pinY = new float[16];

    private void drawSun(Canvas c) {
        float cx = Stage.W - 150f, cy = 235f, r = 70f;
        line.setStrokeWidth(8f);
        line.setColor(0x66FFFFFF);
        rect.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(rect, 180f, 180f, false, line);
        float u = roundU();
        float ang = (float) Math.PI * (1f - u);
        fill.setColor(0xFFFFD54F);
        c.drawCircle(cx + (float) Math.cos(ang) * r, cy - (float) Math.sin(ang) * r, 15f, fill);
    }

    private static final String[] LOAD_WORDS = {"Filling the lake", "Waking the fish", "Tying the hooks", "Counting the pine trees", "Polishing the boat", "Finding the fishing spots"};
    private final Rect srcR = new Rect();
    private final RectF dstR = new RectF();

    /**
     * The loading screen: an opaque backdrop (it covers the 3D view until the lake is drawn, so nothing glitchy shows), the title, a fish
     * that wiggles, a changing word, and the how-to strip. The round itself is built behind it and starts when it is gone.
     */
    private void drawLoading(Canvas c) {
        float t = (System.nanoTime() / 1000000L % 1000000L) / 1000f;
        fill.setColor(0xFF0F5E7A);
        c.drawRect(0f, 0f, Stage.W, Stage.H, fill);
        fill.setColor(0xFF1B7C9C);
        c.drawRect(0f, 0f, Stage.W, 470f, fill);
        Theme.drawCentered(c, "Gone Fishing", Stage.W / 2f, 130f, 96f, 0xFFFFFFFF);
        com.wiggleplay.app.games.fishing.logic.Species[] all = com.wiggleplay.app.games.fishing.logic.Species.values();
        Bitmap b = com.wiggleplay.app.games.fishing.fish.FishIcons.get(all[(int) (t / 2.4f) % all.length]);
        if (b != null) {
            float h = 190f, w = h * b.getWidth() / b.getHeight();
            if (w > 420f) {
                w = 420f;
                h = w * b.getHeight() / b.getWidth();
            }
            int strips = 24;
            float x0 = Stage.W / 2f - w / 2f, y0 = 165f;
            for (int i = 0; i < strips; i++) {
                float u = i / (float) (strips - 1);
                float dy = (float) Math.sin(t * 9f - u * 5.5f) * 9f * (0.35f + u);   // the tail swings most
                srcR.set(b.getWidth() * i / strips, 0, b.getWidth() * (i + 1) / strips + 1, b.getHeight());
                dstR.set(x0 + w * i / strips, y0 + dy, x0 + w * (i + 1) / strips + 1f, y0 + dy + h);
                c.drawBitmap(b, srcR, dstR, null);
            }
        }
        if (error != null) {
            Theme.drawCentered(c, "World load failed: " + error, Stage.W / 2f, 440f, 44f, 0xFFFFD54F);
        } else {
            int dots = (int) (t * 2.5f) % 4;
            String w = LOAD_WORDS[(int) (t / 1.3f) % LOAD_WORDS.length] + "...".substring(0, dots);
            Theme.drawCentered(c, w, Stage.W / 2f, 440f, 50f, 0xFFFFFFFF);
        }
        rules.draw(c);
    }

    @Override
    public void draw(Canvas c) {
        if (!attached || !started) {
            drawLoading(c);
            return;
        }
        if (game && catchOn) {
            catchScr.draw(c);
            return;
        }
        if (game && (hud.phase() == Hud.PLAYING || hud.phase() == Hud.COUNTDOWN)) weather.draw(c, roundU(), low);
        if (explore && hud.phase() == Hud.PLAYING) {
            int have = env.profile != null ? Integer.bitCount(env.profile.fishBook()) : 0;
            Theme.drawBanner(c, "Explore - Fish Book " + have + " of 8", Stage.W / 2f, 84f, 46f, 0xCCF3EBDD, Theme.INK);
        }
        hud.draw(c, game && session != null ? session.logic().scoring().score() : 0, 0);
        if (game) {
            drawGame(c);
            return;
        }
        if (plan != null && (hud.phase() == Hud.PLAYING || hud.phase() == Hud.ENDING)) {
            if (approach.firstPerson()) {
                SpotPlanner.Spot act = plan.spots.get(approach.active());
                spotView.drawCard(c, act, !hardLabels);
                Theme.drawBanner(c, "Fishing here (stand-in: press OK to sail on)", Stage.W / 2f, 850f, 44f, 0xE6F3EBDD, Theme.INK);
            } else {
                spotView.drawLabels(c, plan.spots, clues, !hardLabels);
                if (approach.phase() == ApproachController.Phase.SAIL && approach.ringSpot() >= 0) {
                    spotView.drawRing(c, plan.spots.get(approach.ringSpot()), approach.ringProgress(), clock);
                }
            }
            chart.draw(c, Stage.W - 130f, Stage.H - 270f, boat.x(), boat.z(), boat.yaw(), startX, startZ, plan.spots);
            spotView.drawWipe(c, approach.wipe());
        }
        if (hud.phase() == Hud.PLAYING || hud.phase() == Hud.ENDING) {
            // sun arc: a small half circle with the sun at the share of the round used up
            float cx = Stage.W - 150f, cy = 235f, r = 70f;
            line.setStrokeWidth(8f);
            line.setColor(0x66FFFFFF);
            rect.set(cx - r, cy - r, cx + r, cy + r);
            c.drawArc(rect, 180f, 180f, false, line);
            float u = roundU();
            float ang = (float) Math.PI * (1f - u);
            fill.setColor(0xFFFFD54F);
            c.drawCircle(cx + (float) Math.cos(ang) * r, cy - (float) Math.sin(ang) * r, 15f, fill);
            if (anchored && hud.phase() == Hud.PLAYING && approach.phase() == ApproachController.Phase.SAIL) {
                Theme.drawBanner(c, "Hands up to sail on", Stage.W / 2f, 880f, 64f, 0xE6F3EBDD, Theme.INK);
                figure.draw(c, HowToPose.ARMS_UP, 230f, 1040f, 250f, HowToFigure.BLUE);
            } else if (leaned && brakeHint < 50f && introT > 8f && introT < 40f && approach.phase() == ApproachController.Phase.SAIL) {
                Theme.drawBanner(c, "Hands up to slow down. Keep them up to stop!", Stage.W / 2f, 880f, 56f, 0xE6F3EBDD, Theme.INK);
                figure.draw(c, HowToPose.ARMS_UP, 230f, 1040f, 250f, HowToFigure.BLUE);
            } else if (introT > 2f && introT < 9f && !leaned) {
                Theme.drawBanner(c, "Lean to steer", Stage.W / 2f, 880f, 64f, 0xE6F3EBDD, Theme.INK);
                float k = 0.5f + 0.5f * (float) Math.sin(introT * 2.4f);
                pose.lerp(HowToPose.LEAN_LEFT, HowToPose.LEAN_RIGHT, k);
                figure.draw(c, pose, Stage.W / 2f - 420f, 1040f, 250f, HowToFigure.BLUE);
            }
        }
        // debug overlay
        sb.setLength(0);
        float d = boat == null ? 0f : world.depthAt(boat.x(), boat.z());
        sb.append("speed ").append(Math.round(boat.speed() * 10f) / 10f).append(" m/s   yaw ").append(Math.round(Math.toDegrees(boat.yaw())))
                .append("   depth ").append(Math.round(d * 10f) / 10f).append(" m   steer ").append(Math.round(steerShown * 100f) / 100f)
                .append("   cam ").append(Math.round(BoatCamera.DIST)).append("/").append(Math.round(BoatCamera.HEIGHT)).append(" m   fps ").append(Math.round(fps)).append(low ? "  LOW" : "  HIGH").append(anchored ? "  ANCHORED" : "");
        fill.setColor(0x99000000);
        c.drawRect(20f, Stage.H - 150f, 1460f, Stage.H - 20f, fill);
        text.setColor(0xFFFFFFFF);
        c.drawText(sb.toString(), 36f, Stage.H - 70f, text);
        c.drawText(shoreResult, 36f, Stage.H - 36f, text);
        if (benchOn || benchDone) {
            fill.setColor(0xCC000000);
            c.drawRect(1480f, 40f, 1900f, 100f + BENCH.length * 38f, fill);
            text.setColor(0xFFFFFFFF);
            text.setTextSize(26f);
            int cur = Math.min(BENCH.length - 1, (int) (benchT / BENCH_PHASE_S));
            for (int i = 0; i < BENCH.length; i++) {
                boolean shown = benchDone || i < cur;
                String row = BENCH[i] + (shown ? "  " + Math.round(benchFps[i] * 10f) / 10f : (i == cur ? "  ..." : ""));
                c.drawText(row, 1496f, 76f + i * 38f, text);
            }
            text.setTextSize(26f);
        }
        c.drawText("dress " + gl.stats().dressTris + " tris  " + gl.stats().dressCalls + " calls  " + Math.round(gl.stats().dressMs * 10f) / 10f + " ms", 36f, Stage.H - 110f, text);
    }
}
