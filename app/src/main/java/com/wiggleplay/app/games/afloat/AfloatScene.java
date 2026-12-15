package com.wiggleplay.app.games.afloat;

import android.graphics.Canvas;
import android.graphics.Paint;

import com.wiggleplay.app.core.GameView;
import com.wiggleplay.app.core.Pool;
import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.bubbles.BubbleArt;
import com.wiggleplay.app.games.bubbles.BubbleLogic;
import com.wiggleplay.app.games.common.Hud;
import com.wiggleplay.app.games.fruit.HandTrack;
import com.wiggleplay.app.pose.Kp;
import com.wiggleplay.app.pose.Keypoint;
import com.wiggleplay.app.pose.PlayerPose;
import com.wiggleplay.app.ui.Theme;
import com.wiggleplay.app.ui.TileMenu;

/**
 * Keepy Uppy ("Keep It Afloat"): the same flat underwater world as Bubble Burst, with the camera picture showing
 * through the water and each hand a little fish. One toy sinks slowly; a fish that touches it pushes it up and away,
 * like a balloon. Float it up to the light (splash, +10), through glowing rings (+5), and on Medium and Hard use the
 * left and right hand in turn for a combo. Nothing is ever lost: on the sea floor a friendly bubble lifts it again.
 * One player.
 */
public final class AfloatScene implements Scene {

    private static final String GAME_ID = "afloat";
    private static final float ROUND_SECONDS = 60f;
    private static final String[] POPUP = {"+0", "+1", "+2", "+3", "+4"};
    private static final String[] STREAK_TEXT = {"10 s! +5", "20 s! +10", "30 s! +20"};
    private static final String[] COMBO_TEXT = {"", "", "x2", "x3", "x4"};
    private static boolean rulesSeen;

    private static final class Bit {
        float x, y, vx, vy, life, size;
    }

    private static final class Popup {
        float x, y, life, size;
        int colour;
        String text;
    }

    private static final class Splash {
        float x, life;
    }

    private static final class Pop {
        float x, y, r, life;
    }

    private final TileMenu.Env env;
    private final Hud hud;
    private final Pool<Bit> bits = new Pool<>(120, Bit::new);
    private final Pool<Popup> popups = new Pool<>(8, Popup::new);
    private final Pool<Splash> splashes = new Pool<>(3, Splash::new);
    private final Pool<Pop> pops = new Pool<>(4, Pop::new);
    private final HandTrack[] hands = new HandTrack[2];
    private final boolean[] faceRight = new boolean[2];
    private BubbleArt.Scenery scenery = new BubbleArt.Scenery(1L);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private AfloatLogic logic;
    private AfloatRules rules;
    private android.graphics.Bitmap camera;
    private int level = 1;
    private float time;

    /**
     * Tells the game whether the rules screen has been shown already (tests use this).
     * @param seen true to skip the rules screen on the next entry
     */
    public static void setRulesSeen(boolean seen) {
        rulesSeen = seen;
    }

    /**
     * Creates the game.
     * @param env what the screens share
     */
    public AfloatScene(TileMenu.Env env) {
        this.env = env;
        this.hud = new Hud(env, ROUND_SECONDS, "sky");
        for (int h = 0; h < 2; h++) {
            hands[h] = new HandTrack(14f);
            faceRight[h] = h == 1;
        }
    }

    @Override
    public void enter(SceneArgs args) {
        env.leaveMenus();
        level = Math.max(1, Math.min(3, args.getInt("level", 1)));
        scenery = new BubbleArt.Scenery(System.nanoTime());   // a different sea every visit
        rules = new AfloatRules(level);
        hud.setRules(rules);
        beginRound(!rulesSeen);
        rulesSeen = true;
    }

    private void beginRound(boolean showRules) {
        for (int i = bits.size() - 1; i >= 0; i--) bits.freeAt(i);
        for (int i = popups.size() - 1; i >= 0; i--) popups.freeAt(i);
        for (int i = splashes.size() - 1; i >= 0; i--) splashes.freeAt(i);
        for (int i = pops.size() - 1; i >= 0; i--) pops.freeAt(i);
        logic = new AfloatLogic(level, System.nanoTime(), new AfloatLogic.Listener() {
            @Override
            public void onHit(int hand, int combo, int points, float x, float y) {
                env.sfx("pop", 1.0f + 0.12f * combo);
                sparkle(x, y, 6);
                if (points > 0) popup(logic.x(), logic.y() - logic.r() - 20f, combo >= 2 ? COMBO_TEXT[combo] : POPUP[Math.min(4, points)],
                        combo >= 2 ? 0xFFFFE066 : 0xFFFFFFFF, 64f, 0.8f);
            }

            @Override
            public void onSurface(float x, int bonus) {
                env.sfx("star", 1.2f);
                Splash s = splashes.obtain();
                if (s != null) {
                    s.x = x;
                    s.life = 1.2f;
                }
                popup(x, AfloatLogic.SURFACE_Y + 120f, "+10", 0xFFFFE066, 96f, 1.2f);
            }

            @Override
            public void onRing(AfloatLogic.Ring ring, int bonus) {
                env.sfx("coin", 1.3f);
                sparkle(ring.x, ring.y, 12);
                popup(ring.x, ring.y - ring.r - 10f, "+5", 0xFFFFE066, 80f, 1.0f);
            }

            @Override
            public void onRingFade(AfloatLogic.Ring ring) { }

            @Override
            public void onStreak(int seconds, int bonus) {
                env.sfx("star", 0.9f);
                popup(Stage.W / 2f, 300f, STREAK_TEXT[seconds / 10 - 1], 0xFFFFFFFF, 72f, 1.3f);
            }

            @Override
            public void onFloor(float x) {
                env.sfx("boing", 0.7f);
            }

            @Override
            public void onFloorBubble(float x) {
                env.sfx("pop", 1.5f);
                Pop p = pops.obtain();
                if (p != null) {
                    p.x = logic.x();
                    p.y = logic.y();
                    p.r = logic.r() * 1.4f;
                    p.life = 0.45f;
                }
            }
        });
        hud.start(1, showRules);
    }

    private void sparkle(float x, float y, int count) {
        int n = GameView.quality == GameView.LOW ? count / 2 : count;
        for (int i = 0; i < n; i++) {
            Bit s = bits.obtain();
            if (s == null) break;
            float a = (float) (Math.random() * Math.PI * 2), sp = 100f + (float) Math.random() * 200f;
            s.x = x;
            s.y = y;
            s.vx = (float) Math.cos(a) * sp;
            s.vy = (float) Math.sin(a) * sp - 40f;
            s.life = 0.4f + (float) Math.random() * 0.3f;
            s.size = 5f + (float) Math.random() * 6f;
        }
    }

    private void popup(float x, float y, String text, int colour, float size, float life) {
        Popup pu = popups.obtain();
        if (pu == null) return;
        pu.x = x;
        pu.y = y;
        pu.life = life;
        pu.size = size;
        pu.text = text;
        pu.colour = colour;
    }

    @Override
    public void exit() {
        AfloatArt.unload();
        if (env.music != null) env.music.stop(300);
    }

    @Override
    public void update(float dt, Frame f) {
        time += dt;
        camera = f.camera;
        scenery.update(dt);
        String sel = hud.update(dt, f);
        if (sel != null) {
            if ("again".equals(sel) || "go".equals(sel)) {
                beginRound(false);
            } else if ("rules".equals(sel)) {
                hud.openRules();
            } else if ("home".equals(sel)) {
                env.go("gameselect", SceneArgs.EMPTY);
            } else {
                env.go("levelselect", SceneArgs.of("gameId", GAME_ID));
            }
            return;
        }
        if (hud.phase() == Hud.RULES) {
            rules.update(dt);
            return;
        }
        if (hud.phase() == Hud.END) {
            animateEffects(dt);
            return;
        }
        PlayerPose pp = f.pose.players[0];
        for (int h = 0; h < 2; h++) {
            Keypoint k = pp.kps[h == 0 ? Kp.L_WRIST : Kp.R_WRIST];
            hands[h].update(dt, pp.present && k.s >= 0.3f, k.x, k.y, f.nowMs);
            float dx = hands[h].dirX();
            if (hands[h].valid() && Math.abs(dx) > 0.5f) faceRight[h] = dx > 0f;
        }
        Keypoint ls = pp.kps[Kp.L_SHOULDER], rs = pp.kps[Kp.R_SHOULDER];
        if (pp.present && ls.s >= 0.3f && rs.s >= 0.3f) logic.setAnchor((ls.x + rs.x) / 2f);
        if (hud.running()) {
            logic.update(dt, f.nowMs, hands[0], hands[1], hud.spawning());
            animateEffects(dt);
            if (hud.readyToFinish(true)) {
                int stars = logic.stars();
                if (env.profile != null) env.profile.recordStars(GAME_ID, level, stars);
                hud.finish(stars, 0, logic.score(), 0);
            }
        }
    }

    private void animateEffects(float dt) {
        for (int i = bits.size() - 1; i >= 0; i--) {
            Bit s = bits.at(i);
            s.life -= dt;
            s.vx *= 0.96f;
            s.vy = s.vy * 0.96f - 60f * dt;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            if (s.life <= 0f) bits.freeAt(i);
        }
        for (int i = popups.size() - 1; i >= 0; i--) {
            Popup p = popups.at(i);
            p.life -= dt;
            p.y -= 60f * dt;
            if (p.life <= 0f) popups.freeAt(i);
        }
        for (int i = splashes.size() - 1; i >= 0; i--) {
            Splash s = splashes.at(i);
            s.life -= dt;
            if (s.life <= 0f) splashes.freeAt(i);
        }
        for (int i = pops.size() - 1; i >= 0; i--) {
            Pop p = pops.at(i);
            p.life -= dt;
            if (p.life <= 0f) pops.freeAt(i);
        }
    }

    @Override
    public void draw(Canvas c) {
        BubbleArt.water(c, camera);
        scenery.draw(c, GameView.quality == GameView.LOW);
        if (hud.phase() == Hud.RULES) {
            hud.draw(c, 0, 0);
            return;
        }
        AfloatArt.light(c, time);
        boolean ended = hud.phase() == Hud.END;
        if (!ended) {
            AfloatArt.meter(c, logic.height(), logic.kind(), time);
            AfloatLogic.Ring ring = logic.ring();
            if (ring != null) AfloatArt.ring(c, ring.x, ring.y, ring.r, ring.age, ring.life, time);
            drawObject(c);
        }
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < bits.size(); i++) {
            Bit s = bits.at(i);
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha((int) (200 * Math.min(1f, s.life * 2.5f)));
            c.drawCircle(s.x, s.y, s.size, paint);
        }
        paint.setAlpha(255);
        for (int i = 0; i < pops.size(); i++) {
            Pop p = pops.at(i);
            BubbleArt.drawPop(c, p.x, p.y, p.r, 1f - p.life / 0.45f, BubbleLogic.ANY);
        }
        for (int i = 0; i < splashes.size(); i++) {
            Splash s = splashes.at(i);
            AfloatArt.splash(c, s.x, 1f - s.life / 1.2f);
        }
        if (!ended) {
            for (int h = 0; h < 2; h++) drawFish(c, h);
            if (logic.combo() >= 2) {
                Theme.drawCentered(c, COMBO_TEXT[logic.combo()], 150f + 3f, 233f, 66f, 0x66000000);
                Theme.drawCentered(c, COMBO_TEXT[logic.combo()], 150f, 230f, 66f, 0xFFFFE066);
            }
        }
        for (int i = 0; i < popups.size(); i++) {
            Popup pu = popups.at(i);
            float a = Math.min(1f, pu.life * 2f);
            Theme.drawCentered(c, pu.text, pu.x + 3f, pu.y + 3f, pu.size, ((int) (0x66 * a) << 24));
            Theme.drawCentered(c, pu.text, pu.x, pu.y, pu.size, (pu.colour & 0x00FFFFFF) | ((int) (255 * a) << 24));
        }
        hud.draw(c, logic.score(), 0);
    }

    private void drawObject(Canvas c) {
        float x = logic.x(), y = logic.y(), r = logic.r();
        if (logic.onFloor() && logic.floorSeconds() > 0f) AfloatArt.liftBubble(c, x, y, r, logic.floorSeconds(), time);
        float age = logic.spawnAge();
        float pop = age < 0.4f ? 0.3f + 0.7f * (1f - (1f - age / 0.4f) * (1f - age / 0.4f)) : 1f;
        float tilt = Math.max(-0.5f, Math.min(0.5f, logic.vx() * 0.0012f)) + 0.06f * (float) Math.sin(time * 2.4f);
        AfloatArt.drawObject(c, logic.kind(), x, y, r, tilt, pop);
    }

    private void drawFish(Canvas c, int hand) {
        HandTrack t = hands[hand];
        if (!t.valid()) return;
        int fin = level == 1 ? BubbleArt.FIN_NEUTRAL : (hand == 0 ? BubbleArt.FIN_BLUE : BubbleArt.FIN_RED);
        BubbleArt.drawFish(c, t.x(), t.y(), faceRight[hand], Theme.playerColour(0), fin, time + hand, 1f);
    }
}
