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
    private static final int[] ROD_COL = {0xFF7FB069, 0xFF4F9DDE, 0xFFE8603C};
    private static final float TOP = 250f;

    private final TileMenu.Env env;
    private final FishGlView gl;
    private final Context ctx;
    private final TileMenu menu;
    private final FishFrame frame = new FishFrame();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float[] eye = {0f, 0.25f, -1.7f}, target = {0f, 0f, 0f}, up = {0f, 1f, 0f};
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

    private void buildTiles() {
        List<TileMenu.Tile> t = new ArrayList<>();
        Rod[] rods = Rod.values();
        for (int i = 0; i < rods.length; i++) {
            final int k = i;
            TileMenu.Tile tile = new TileMenu.Tile("rod" + i, rods[i].label, null, ROD_COL[i], new com.wiggleplay.app.core.SpriteCache.Painter() {
                @Override
                public void paint(Canvas c, int w, int h) {
                    LureArt.rod(c, Rod.values()[k].tipStiffness, 0xFFFFFFFF, w, h);
                }
            }, 40f, TOP + i * 200f, 440f, 185f);
            t.add(tile);
        }
        Lure[] lures = Lure.values();
        for (int i = 0; i < lures.length; i++) {
            final Lure l = lures[i];
            TileMenu.Tile tile = new TileMenu.Tile("lure" + i, l.label, null, 0xFF5B7C99, new com.wiggleplay.app.core.SpriteCache.Painter() {
                @Override
                public void paint(Canvas c, int w, int h) {
                    LureArt.lure(c, l, w, h);
                }
            }, 520f + i * 226f, 790f, 210f, 215f);
            t.add(tile);
        }
        TileMenu.Tile go = new TileMenu.Tile("go", "GO!", null, 0xFF3FA34D, null, 1500f, TOP + 120f, 380f, 220f);
        go.holdMs = 1500;
        t.add(go);
        menu.setTiles(t, "lure" + lure.ordinal());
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
        if (sel != null) {
            if (sel.startsWith("rod")) rod = Rod.values()[sel.charAt(3) - '0'];
            else if (sel.startsWith("lure")) lure = Lure.values()[sel.charAt(4) - '0'];
            else if ("go".equals(sel)) {
                if (env.profile != null) env.profile.setFishLastTackle(rod.ordinal(), lure.ordinal());
                if (listener != null) listener.onGo(rod, lure);
                else env.go("gameselect", SceneArgs.EMPTY);
                return;
            }
        }
        frame.terrain = false;
        frame.far = false;
        frame.water = false;
        frame.dress = false;
        frame.boat = false;
        frame.foamN = 0;
        frame.partN = 0;
        frame.birdN = 0;
        frame.fishN = 0;
        frame.time = clock;
        frame.eyeX = eye[0];
        frame.eyeY = eye[1];
        frame.eyeZ = eye[2];
        frame.targetX = target[0];
        frame.targetY = target[1];
        frame.targetZ = target[2];
        frame.fovY = 40f;
        int li = lure.ordinal();
        frame.propName = LURE_MESH[li];
        frame.propX = 0f;
        frame.propY = 0.02f * (float) Math.sin(clock * 1.6f);
        frame.propZ = 0f;
        frame.propYaw = clock * 0.9f;
        frame.propPitch = 0.35f;
        frame.propScale = LURE_SCALE[li];
        Mat4.perspective(proj, frame.fovY, Stage.W / Stage.H, 0.1f, 20f);
        Mat4.lookAt(view, eye, target, up);
        Mat4.multiply(vp, proj, view);
        gl.submit(frame);
        fps = gl.stats().fps();
    }

    @Override
    public void draw(Canvas c) {
        if (!attached) {
            Theme.drawCentered(c, error != null ? "World load failed: " + error : "Loading...", Stage.W / 2f, Stage.H / 2f, 56f, 0xFFFFFFFF);
            return;
        }
        // a soft panel behind the 3D lure so it reads against the sky
        fill.setColor(0x55102A3A);
        rect.set(520f, TOP - 10f, 1460f, 760f);
        c.drawRoundRect(rect, 40f, 40f, fill);
        // the fish of the spot
        fill.setColor(0xE6F3EBDD);
        rect.set(40f, 40f, Stage.W - 40f, 215f);
        c.drawRoundRect(rect, 36f, 36f, fill);
        text.setTextAlign(Paint.Align.LEFT);
        text.setTextSize(44f);
        text.setColor(Theme.INK);
        c.drawText("Fish here:", 80f, 140f, text);
        float x = 420f;
        for (Species s : spot) {
            android.graphics.Bitmap icon = FishIcons.get(s);
            if (icon != null) {
                rect.set(x, 60f, x + 220f, 60f + 110f);
                c.drawBitmap(icon, null, rect, null);
            }
            text.setTextSize(42f);
            c.drawText(s.label, x + 230f, 140f, text);
            x += 230f + text.measureText(s.label) + 40f;
        }
        text.setTextAlign(Paint.Align.CENTER);
        menu.draw(c);
        // pips on the rods: reach and strength out of three
        Rod[] rods = Rod.values();
        for (int i = 0; i < rods.length; i++) {
            float y = TOP + i * 200f;
            if (rods[i] == rod) selectedFrame(c, 40f, y, 440f, 185f, 0xFFFFD54F);
            pips(c, 250f, y + 140f, "Reach", i + 1);
            pips(c, 400f, y + 140f, "Line", i + 1);
        }
        // the lure tiles: selection frame and hint rings
        Set<Lure> hint = TackleHints.hinted(spot, difficulty, book);
        for (Lure l : Lure.values()) {
            float lx = 520f + l.ordinal() * 226f;
            if (hint.contains(l)) selectedFrame(c, lx - 6f, 784f, 222f, 227f, 0xFF3FA34D);
            if (l == lure) selectedFrame(c, lx - 2f, 788f, 214f, 219f, 0xFFFFD54F);
        }
        // the name and the move of the lure
        Theme.drawCentered(c, lure.label, 990f, 705f, 58f, 0xFFFFFFFF);
        text.setTextSize(40f);
        text.setColor(0xFFFFFFFF);
        c.drawText(LURE_HOW[lure.ordinal()], 990f, 748f, text);
        String good = TackleHints.goodForLine(lure, spot, difficulty, book);
        if (good != null) {
            text.setColor(0xFF9BE69F);
            text.setTextSize(40f);
            c.drawText(good, 990f, 1050f - 0f, text);
        }
        // the rod tip
        text.setColor(0xFFFFFFFF);
        text.setTextSize(34f);
        c.drawText(ROD_TIP[rod.ordinal()], 260f, TOP + 3 * 200f + 20f, text);
        menu.drawCursors(c);
    }

    private void selectedFrame(Canvas c, float x, float y, float w, float h, int colour) {
        line.setColor(colour);
        line.setStrokeWidth(10f);
        rect.set(x, y, x + w, y + h);
        c.drawRoundRect(rect, 28f, 28f, line);
    }

    private void pips(Canvas c, float cx, float y, String label, int n) {
        text.setTextSize(28f);
        text.setColor(0xFFFFFFFF);
        c.drawText(label, cx, y - 14f, text);
        for (int i = 0; i < 3; i++) {
            fill.setColor(i < n ? 0xFFFFFFFF : 0x66FFFFFF);
            c.drawCircle(cx - 36f + i * 36f, y + 12f, 11f, fill);
        }
    }
}
