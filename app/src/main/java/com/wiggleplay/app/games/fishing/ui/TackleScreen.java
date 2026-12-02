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
    private static final float[] ROD_SCALE = {0.42f, 0.55f, 0.70f};
    private static final int[] ROD_COL = {0xFF5FA84A, 0xFF3E8FD8, 0xFFE8603C};
    private static final float TOP = 260f, ROW = 215f;
    /** Step 0 chooses the rod, step 1 the lure. */
    private int step;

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
        step = 0;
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
        if (step == 0) {
            for (int i = 0; i < 3; i++) {
                t.add(new TileMenu.Tile("rod" + i, " ", null, ROD_COL[i], null, 60f, TOP + i * ROW, 700f, 195f));
            }
            TileMenu.Tile next = new TileMenu.Tile("next", "Next", null, 0xFF3FA34D, null, 1500f, TOP, 360f, 220f);
            next.holdMs = 1200;
            t.add(next);
            menu.setTiles(t, "rod" + rod.ordinal());
        } else {
            for (int i = 0; i < 6; i++) {
                t.add(new TileMenu.Tile("lure" + i, " ", null, 0xFF5B7C99, null, 60f + (i % 2) * 415f, TOP + (i / 2) * ROW, 400f, 195f));
            }
            TileMenu.Tile go = new TileMenu.Tile("go", "GO!", null, 0xFF3FA34D, null, 1500f, TOP, 360f, 220f);
            go.holdMs = 1500;
            t.add(go);
            TileMenu.Tile rods = new TileMenu.Tile("rods", "Rods", null, 0xFF3E8FD8, null, 1500f, TOP + 260f, 360f, 160f);
            rods.holdMs = 1000;
            t.add(rods);
            menu.setTiles(t, "lure" + lure.ordinal());
        }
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
            if (sel.startsWith("rods")) {
                step = 0;
                buildTiles();
            } else if (sel.startsWith("rod")) rod = Rod.values()[sel.charAt(3) - '0'];
            else if ("next".equals(sel)) {
                step = 1;
                buildTiles();
            } else if (sel.startsWith("lure")) lure = Lure.values()[sel.charAt(4) - '0'];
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
        if (step == 0) {
            frame.propName = "rod";
            frame.propX = 0f;
            frame.propY = 0.03f * (float) Math.sin(clock * 1.6f);
            frame.propZ = 0f;
            frame.propYaw = 1.2f + 0.25f * (float) Math.sin(clock * 0.8f);
            frame.propPitch = 0.25f;
            frame.propScale = ROD_SCALE[rod.ordinal()];
        } else {
            int li = lure.ordinal();
            frame.propName = LURE_MESH[li];
            frame.propX = 0f;
            frame.propY = 0.02f * (float) Math.sin(clock * 1.6f);
            frame.propZ = 0f;
            frame.propYaw = clock * 0.9f;
            frame.propPitch = 0.35f;
            frame.propScale = LURE_SCALE[li];
        }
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
        // a soft panel behind the 3D model so it reads against the sky
        fill.setColor(0x55102A3A);
        float px0 = step == 0 ? 800f : 910f;
        rect.set(px0, TOP - 10f, 1460f, 900f);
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
        menu.draw(c);
        float cx = (px0 + 1460f) / 2f;
        if (step == 0) {
            Theme.drawCentered(c, "Choose your rod", cx, 340f, 60f, 0xFFFFFFFF);
            Rod[] rods = Rod.values();
            for (int i = 0; i < rods.length; i++) {
                float y = TOP + i * ROW;
                if (rods[i] == rod) selectedFrame(c, 54f, y - 6f, 712f, 207f, 0xFFFFD54F);
                c.save();
                c.translate(80f, y + 20f);
                LureArt.rod(c, rods[i].tipStiffness, 0xFFFFFFFF, 220, 150);
                c.restore();
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(58f);
                text.setColor(0xFFFFFFFF);
                c.drawText(rods[i].label, 330f, y + 80f, text);
                text.setTextSize(32f);
                c.drawText("Reach", 330f, y + 140f, text);
                pips(c, 450f, y + 130f, i + 1);
                c.drawText("Line", 520f, y + 140f, text);
                pips(c, 600f, y + 130f, i + 1);
            }
            Theme.drawCentered(c, ROD_TIP[rod.ordinal()], cx, 860f, 40f, 0xFFFFFFFF);
        } else {
            Set<Lure> hint = TackleHints.hinted(spot, difficulty, book);
            Lure[] lures = Lure.values();
            for (int i = 0; i < lures.length; i++) {
                float lx = 60f + (i % 2) * 415f, ly = TOP + (i / 2) * ROW;
                if (hint.contains(lures[i])) selectedFrame(c, lx - 8f, ly - 8f, 416f, 211f, 0xFF3FA34D);
                if (lures[i] == lure) selectedFrame(c, lx - 2f, ly - 2f, 404f, 199f, 0xFFFFD54F);
                c.save();
                c.translate(lx + 10f, ly + 20f);
                LureArt.lure(c, lures[i], 150, 150);
                c.restore();
                text.setTextAlign(Paint.Align.LEFT);
                String name = lures[i].label;
                float size = 44f;
                text.setTextSize(size);
                while (text.measureText(name) > 220f && size > 26f) {
                    size -= 2f;
                    text.setTextSize(size);
                }
                text.setColor(0xFFFFFFFF);
                c.drawText(name, lx + 170f, ly + 110f, text);
            }
            Theme.drawCentered(c, lure.label, cx, 340f, 60f, 0xFFFFFFFF);
            Theme.drawCentered(c, LURE_HOW[lure.ordinal()], cx, 830f, 44f, 0xFFFFFFFF);
            String good = TackleHints.goodForLine(lure, spot, difficulty, book);
            if (good != null) Theme.drawCentered(c, good, cx, 880f, 38f, 0xFF9BE69F);
        }
        text.setTextAlign(Paint.Align.LEFT);
        text.setTextSize(28f);
        text.setColor(0x99FFFFFF);
        c.drawText("fps " + Math.round(fps), 30f, Stage.H - 24f, text);
        text.setTextAlign(Paint.Align.CENTER);
        menu.drawCursors(c);
    }

    private void selectedFrame(Canvas c, float x, float y, float w, float h, int colour) {
        line.setColor(colour);
        line.setStrokeWidth(10f);
        rect.set(x, y, x + w, y + h);
        c.drawRoundRect(rect, 28f, 28f, line);
    }

    private void pips(Canvas c, float x0, float y, int n) {
        for (int i = 0; i < 3; i++) {
            fill.setColor(i < n ? 0xFFFFFFFF : 0x66FFFFFF);
            c.drawCircle(x0 + i * 30f, y, 11f, fill);
        }
    }
}
