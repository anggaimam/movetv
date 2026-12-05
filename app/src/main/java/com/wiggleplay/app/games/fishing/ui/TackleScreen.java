package com.wiggleplay.app.games.fishing.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.KeyEvent;

import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.fishing.fish.FishCard;
import com.wiggleplay.app.games.fishing.fish.FishIcons;
import com.wiggleplay.app.games.fishing.logic.Difficulty;
import com.wiggleplay.app.games.fishing.logic.Lure;
import com.wiggleplay.app.games.fishing.logic.Rod;
import com.wiggleplay.app.games.fishing.logic.Species;
import com.wiggleplay.app.games.fishing.world.WorldData;
import com.wiggleplay.app.gl.Mat4;
import com.wiggleplay.app.gl.fishing.FishFrame;
import com.wiggleplay.app.gl.fishing.FishGlView;
import com.wiggleplay.app.games.fishing.FishingRig;
import com.wiggleplay.app.ui.RoundButton;
import com.wiggleplay.app.ui.Theme;
import com.wiggleplay.app.ui.TileMenu;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * F-13: the tackle screen. Left: the three rods; middle: the chosen lure turning on a platform (the only 3D model on the screen, the rest
 * are small drawn pictures) with its name and what the child does with it; bottom: the six lures; top: the fish of the spot. Choose by
 * remote (arrows and OK) or by hovering a hand over a tile; the big GO button starts fishing. Green rings hint the lures that suit the
 * fish of the spot ({@link TackleHints}). Debug tile {@code fishtackle}; the fishing scene calls it with the spot's species.
 */
public final class TackleScreen implements Scene {
    /** Who hears the choice. */
    public interface Listener {
        /**
         * @param rod the rod chosen
         * @param lure the lure chosen
         */
        void onGo(Rod rod, Lure lure);
    }

    private static final String[] LURE_MESH = {"lure_worm", "lure_grub", "lure_paddletail", "lure_hardbait", "lure_spoon", "lure_popper"};
    private static final float[] LURE_SCALE = {11f, 14f, 12f, 11f, 12f, 14f};
    private static final String[] LURE_HOW = {"Wiggle your hand!", "Wiggle your hand!", "Crank in circles!", "Crank in circles!", "Wiggle your hand!", "Wiggle your hand!"};
    private static final String[] ROD_TIP = {"Light rod. Short cast, wide green zone.", "All-round rod. Good for everything.", "Strong rod. Long cast, narrow green zone."};
    private static final int[] ROD_ZONE = {3, 2, 1};
    private static final float SLOT = 2.5f;
    /** The arrows sit at 130 and 1390, so the middle is x=760: 200 px left of the screen centre (about 0.0036 m per px at the item's distance). */
    private static final float CENTRE_SHIFT = 0.73f;
    private static final int INK = 0xFF16283A;
    /** Step 0 chooses the rod, step 1 the lure. */
    private int step;
    /** The carousel position (continuous index) and the crank angle of the rod on show. */
    private float pos, crank;

    private final TileMenu.Env env;
    private final FishGlView gl;
    private final Context ctx;
    private final TileMenu menu;
    private final FishFrame frame = new FishFrame();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float[] eye = {0f, 0.35f, -5.4f}, target = {0f, 0f, 0f}, up = {0f, 1f, 0f};
    private final float[] proj = new float[16], view = new float[16], vp = new float[16];
    private final Card card = new Card();
    private WorldData world;
    private volatile WorldData loaded;
    private volatile String error;
    private boolean attached;
    private float clock;
    private Rod rod = Rod.TRAIL;
    private Lure lure = Lure.WORM;
    private Species[] spot = {Species.RAINBOW_TROUT, Species.SMALLMOUTH_BASS};
    private Difficulty difficulty = Difficulty.MEDIUM;
    private Set<Species> book = EnumSet.noneOf(Species.class);
    private Listener listener;
    private float fps;

    /** The small icon cache for the species row. */
    private static final class Card {
        final FishCard c = new FishCard();
    }

    /**
     * Creates the screen.
     * @param env what the menus share
     * @param gl the fishing GL view
     * @param ctx a context, for the assets
     */
    public TackleScreen(TileMenu.Env env, FishGlView gl, Context ctx) {
        this.env = env;
        this.gl = gl;
        this.ctx = ctx.getApplicationContext();
        this.menu = new TileMenu(env);
        FishIcons.init(this.ctx.getAssets());
        text.setTypeface(Theme.FONT);
        text.setTextAlign(Paint.Align.CENTER);
        line.setStyle(Paint.Style.STROKE);
    }

    /**
     * Sets what the screen is about (call before {@link #enter}).
     * @param species the two species of the spot
     * @param d the level
     * @param caught the Fish Book
     * @param l who hears the choice (null = go back to the game list)
     */
    public void setSpot(Species[] species, Difficulty d, Set<Species> caught, Listener l) {
        spot = species;
        difficulty = d;
        book = caught == null ? EnumSet.noneOf(Species.class) : caught;
        listener = l;
    }

    /**
     * Embeds the screen in the fishing game: it uses the game's world and view, and the game owns Back and the view's show and hide.
     * @param w the loaded world, or null for the stand-alone screen
     */
    public void embed(WorldData w) {
        embedded = w != null;
        if (embedded) world = w;
    }

    private boolean embedded;

    @Override
    public void enter(SceneArgs args) {
        if (!embedded) env.leaveMenus();
        attached = embedded;
        clock = 0f;
        step = 0;
        pos = 0f;
        if (env.profile != null) {
            int last = env.profile.fishLastTackle();
            rod = Rod.values()[Math.min(Rod.values().length - 1, last / 10)];
            lure = Lure.values()[Math.min(Lure.values().length - 1, last % 10)];
            int mask = env.profile.fishBook();
            Set<Species> b = EnumSet.noneOf(Species.class);
            for (Species s : Species.values()) if ((mask & (1 << s.ordinal())) != 0) b.add(s);
            if (listener == null) book = b;
        }
        buildTiles();
        if (!embedded && loaded == null) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        loaded = WorldData.load(ctx.getAssets());
                    } catch (IOException e) {
                        error = String.valueOf(e.getMessage());
                    }
                }
            }, "fish-tackle-load").start();
        }
    }

    @Override
    public void exit() {
        if (!embedded) gl.hide();
        attached = false;
    }

    private int count() {
        return step == 0 ? Rod.values().length : Lure.values().length;
    }

    private int index() {
        return step == 0 ? rod.ordinal() : lure.ordinal();
    }

    private void buildTiles() {
        List<TileMenu.Tile> t = new ArrayList<>();
        t.add(RoundButton.arrow("prevItem", step == 0 ? "Earlier rod" : "Earlier lure", 130f, 560f));
        t.add(RoundButton.arrow("nextItem", step == 0 ? "Next rod" : "Next lure", 1390f, 560f));
        if (step == 0) {
            TileMenu.Tile next = new TileMenu.Tile("forward", "Next", null, 0xFF3FA34D, ArrowIcon::next, 1540f, 330f, 320f, 260f);
            next.holdMs = 1200;
            t.add(next);
            menu.setTiles(t, "forward");
        } else {
            TileMenu.Tile go = new TileMenu.Tile("go", "GO!", null, 0xFF3FA34D, ArrowIcon::play, 1540f, 330f, 320f, 260f);
            go.holdMs = 1500;
            t.add(go);
            TileMenu.Tile rods = new TileMenu.Tile("rods", "Rods", null, 0xFF3E8FD8, ArrowIcon::back, 1540f, 640f, 320f, 190f);
            rods.holdMs = 1000;
            t.add(rods);
            menu.setTiles(t, "go");
        }
    }

    private void cycle(int dir) {
        int n = count();
        if (step == 0) rod = Rod.values()[Math.floorMod(rod.ordinal() + dir, n)];
        else lure = Lure.values()[Math.floorMod(lure.ordinal() + dir, n)];
        env.sfx("select");
    }

    @Override
    public void update(float dt, Frame f) {
        if (!embedded && f.input.pressed(KeyEvent.KEYCODE_BACK)) {
            env.sfx("back");
            env.go("gameselect", SceneArgs.EMPTY);
            return;
        }
        if (!embedded && world == null && loaded != null) world = loaded;
        if (world != null && !attached) {
            gl.setWorld(world);
            gl.setLow(false);
            gl.show();
            attached = true;
        }
        if (!attached) return;
        clock += dt;
        String sel = menu.update(dt, f);
        if (f.input.pressed(KeyEvent.KEYCODE_DPAD_LEFT)) cycle(-1);
        if (f.input.pressed(KeyEvent.KEYCODE_DPAD_RIGHT)) cycle(1);
        if (sel != null) {
            if ("prevItem".equals(sel)) cycle(-1);
            else if ("nextItem".equals(sel)) cycle(1);
            else if ("rods".equals(sel)) {
                step = 0;
                pos = rod.ordinal();
                buildTiles();
            } else if ("forward".equals(sel)) {
                step = 1;
                pos = lure.ordinal();
                buildTiles();
            } else if ("go".equals(sel)) {
                if (env.profile != null) env.profile.setFishLastTackle(rod.ordinal(), lure.ordinal());
                if (listener != null) listener.onGo(rod, lure);
                else env.go("gameselect", SceneArgs.EMPTY);
                return;
            }
        }
        // glide to the chosen item along the shortest way round
        int n = count();
        float target = index();
        float d = target - pos;
        if (d > n / 2f) d -= n;
        if (d < -n / 2f) d += n;
        pos += d * Math.min(1f, dt * 7f);
        pos = ((pos % n) + n) % n;
        crank += dt * 4.5f;
        frame.terrain = false;
        frame.far = false;
        frame.water = false;
        frame.dress = false;
        frame.boat = false;
        frame.foamN = 0;
        frame.partN = 0;
        frame.birdN = 0;
        frame.fishN = 0;
        frame.propName = null;
        frame.rN = 0;
        frame.time = clock;
        frame.eyeX = eye[0];
        frame.eyeY = eye[1];
        frame.eyeZ = eye[2];
        frame.targetX = target0[0];
        frame.targetY = target0[1];
        frame.targetZ = target0[2];
        frame.fovY = 40f;
        frame.screenLight = true;
        int p = 0;
        // the soft yellow glow behind the selected item: a blended disc in the 3D scene put first, so the rod and the lure are drawn over it
        // (about 760 px, 470 px on the stage, 400 px wide, on the plane 6.6 m from the eye; the screen's right is the world's -x)
        Mat4.translate(t1, 0.89f, 0.66f, 1.2f);
        Mat4.scale(t2, 1.78f, 1.78f, 1f);
        Mat4.multiply(t3, t1, t2);
        put(p++, "glow_halo", t3, 0f);
        for (int i = 0; i < n; i++) {
            float di = i - pos;
            if (di > n / 2f) di -= n;
            if (di < -n / 2f) di += n;
            float ad = Math.abs(di);
            if (ad > 1.6f) continue;
            float k = Math.min(1f, ad);
            float x = -di * SLOT + CENTRE_SHIFT;       // the screen's right is the world's -x; the shift puts the middle item between the two arrows, not at the screen centre
            float sc = 1f - 0.42f * k;
            float osc = 0.30f * (float) Math.sin(clock * 0.8f + i);
            if (step == 0) {
                FishingRig.Model m = FishingRig.MODELS[Math.min(FishingRig.MODELS.length - 1, i)];
                Mat4.translate(t1, x, 0.05f * (float) Math.sin(clock * 1.6f), 0.9f * k);
                Mat4.rotY(t2, 1.5707964f + osc);
                Mat4.multiply(t3, t1, t2);
                Mat4.rotX(t1, -0.33f);
                Mat4.multiply(t2, t3, t1);
                Mat4.scale(t1, 1.25f * sc, 1.25f * sc, 1.25f * sc);
                Mat4.multiply(t3, t2, t1);
                Mat4.translate(t1, 0f, -0.1f, -0.66f);
                Mat4.multiply(rodM, t3, t1);
                if (p + 2 <= FishFrame.PROPS) {
                    put(p++, m.mesh, rodM, 0.02f);
                    Mat4.rotX(t1, crank);
                    Mat4.multiply(t2, rodM, t1);
                    put(p++, m.crank, t2, 0f);
                }
            } else {
                Mat4.translate(t1, x, 0.05f * (float) Math.sin(clock * 1.6f), 0.9f * k);
                Mat4.rotY(t2, clock * 0.9f + i);
                Mat4.multiply(t3, t1, t2);
                Mat4.rotX(t1, 0.35f);
                Mat4.multiply(t2, t3, t1);
                float ls = LURE_SCALE[i] * sc;
                Mat4.scale(t1, ls, ls, ls);
                Mat4.multiply(t3, t2, t1);
                Mat4.translate(t1, 0f, 0f, 0.04f);
                Mat4.multiply(rodM, t3, t1);
                if (p < FishFrame.PROPS) put(p++, LURE_MESH[i], rodM, 0f);
            }
        }
        frame.pN = p;
        Mat4.perspective(proj, frame.fovY, Stage.W / Stage.H, 0.1f, 40f);
        Mat4.lookAt(view, eye, target0, up);
        Mat4.multiply(vp, proj, view);
        gl.submit(frame);
        fps = gl.stats().fps();
    }

    private final float[] target0 = {0f, 0f, 0f}, t1 = new float[16], t2 = new float[16], t3 = new float[16], rodM = new float[16];

    private void put(int i, String name, float[] m, float bend) {
        frame.pName[i] = name;
        System.arraycopy(m, 0, frame.pMat, i * 16, 16);
        frame.pBend[i] = bend;
    }

    @Override
    public void draw(Canvas c) {
        if (!attached) {
            Theme.drawCentered(c, error != null ? "World load failed: " + error : "Loading...", Stage.W / 2f, Stage.H / 2f, 56f, 0xFFFFFFFF);
            return;
        }
        float cx = 760f;   // (the soft yellow glow is now in the 3D scene, behind the rod)
        Theme.drawBanner(c, step == 0 ? "Choose your rod" : "Choose your lure", Stage.W / 2f, 100f, 70f, 0xE6F3EBDD, Theme.INK);
        menu.draw(c);
        // the name and what it does, dark on a light panel so it reads on the sky
        fill.setColor(0xE6F3EBDD);
        rect.set(cx - 560f, 800f, cx + 560f, 975f);
        c.drawRoundRect(rect, 40f, 40f, fill);
        if (step == 0) {
            Rod r = rod;
            Theme.drawCentered(c, r.label, cx, 855f, 58f, INK);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(32f);
            text.setColor(INK);
            c.drawText("Reach", cx - 330f, 905f, text);
            pips(c, cx - 250f, 895f, r.ordinal() + 1);
            c.drawText("Line", cx - 30f, 905f, text);
            pips(c, cx + 35f, 895f, r.ordinal() + 1);
            c.drawText("Wide zone", cx + 250f, 905f, text);
            pips(c, cx + 380f, 895f, ROD_ZONE[r.ordinal()]);
            Theme.drawCentered(c, ROD_TIP[r.ordinal()], cx, 953f, 34f, 0xFF3A5068);
        } else {
            Set<Lure> hint = TackleHints.hinted(spot, difficulty, book);
            Theme.drawCentered(c, lure.label, cx, 853f, 58f, INK);
            Theme.drawCentered(c, LURE_HOW[lure.ordinal()], cx, 906f, 40f, 0xFF3A5068);
            String good = TackleHints.goodForLine(lure, spot, difficulty, book);
            if (good != null) Theme.drawCentered(c, good, cx, 955f, 36f, 0xFF2E7D32);
            else if (hint.contains(lure)) Theme.drawCentered(c, "A good one for the fish here", cx, 955f, 36f, 0xFF2E7D32);
        }
        // the fish of the spot, at the bottom
        fill.setColor(0xE6F3EBDD);
        rect.set(40f, 985f, 1500f, 1060f);
        c.drawRoundRect(rect, 34f, 34f, fill);
        text.setTextAlign(Paint.Align.LEFT);
        text.setTextSize(38f);
        text.setColor(Theme.INK);
        c.drawText("Fish here:", 76f, 1036f, text);
        float x = 340f;
        for (Species s : spot) {
            android.graphics.Bitmap icon = FishIcons.get(s);
            if (icon != null) {
                rect.set(x, 988f, x + 130f, 988f + 68f);
                c.drawBitmap(icon, null, rect, null);
            }
            text.setTextSize(36f);
            c.drawText(s.label, x + 140f, 1036f, text);
            x += 140f + text.measureText(s.label) + 50f;
        }
        text.setTextAlign(Paint.Align.LEFT);
        text.setTextSize(26f);
        text.setColor(0x9916283A);
        c.drawText("fps " + Math.round(fps), 1560f, 1040f, text);
        text.setTextAlign(Paint.Align.CENTER);
        menu.drawCursors(c);
    }

    private void pips(Canvas c, float x0, float y, int n) {
        for (int i = 0; i < 3; i++) {
            fill.setColor(i < n ? INK : 0x3316283A);
            c.drawCircle(x0 + i * 30f, y, 11f, fill);
        }
    }
}
