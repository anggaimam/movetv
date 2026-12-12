package com.wiggleplay.app.games.fishing.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.KeyEvent;

import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.fishing.fish.FishIcons;
import com.wiggleplay.app.games.fishing.logic.FishBook;
import com.wiggleplay.app.games.fishing.logic.Lure;
import com.wiggleplay.app.games.fishing.logic.Species;
import com.wiggleplay.app.ui.RoundButton;
import com.wiggleplay.app.ui.Theme;
import com.wiggleplay.app.ui.TileMenu;

import java.util.ArrayList;
import java.util.List;

/**
 * F-16: the Fish Book. Eight cards: a grey silhouette until the species is caught, then its colour picture, name, biggest weight,
 * favourite lure and where it lives. The title shows the progress ("3 of 8 fish"); when the last card fills in, a small star burst
 * plays once (saved in the profile). Back goes to the level screen with the remote or the hand pointer.
 */
public final class FishBookScreen implements Scene {
    private static final int COLS = 4;
    private static final float CW = 400f, CH = 330f, GAP = 40f, TOP = 215f;

    private final TileMenu.Env env;
    private final TileMenu menu;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint ghost = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final RectF dst = new RectF();
    private final Path star = new Path();
    private Bitmap camera;
    private float time, burst = -1f, confirmT;
    private FishBook book = new FishBook();
    private String back = "levelselect";
    private String gameId = "fishing";

    /**
     * Creates the screen.
     * @param env what the menu screens share
     */
    public FishBookScreen(TileMenu.Env env) {
        this.env = env;
        this.menu = new TileMenu(env);
        ColorMatrix cm = new ColorMatrix();
        cm.setScale(0f, 0f, 0f, 1f);
        cm.postConcat(new ColorMatrix(new float[] {1, 0, 0, 0, 120, 0, 1, 0, 0, 130, 0, 0, 1, 0, 140, 0, 0, 0, 1, 0}));
        ghost.setColorFilter(new ColorMatrixColorFilter(cm));
        ghost.setAlpha(210);
        text.setTypeface(Theme.FONT);
    }

    @Override
    public void enter(SceneArgs args) {
        env.menuMusic();
        gameId = args.getString("gameId", "fishing");
        back = args.getString("back", "levelselect");
        book = env.profile != null ? FishBook.parse(env.profile.fishBookData(), env.profile.fishBook()) : new FishBook();
        burst = -1f;
        if (book.complete() && env.profile != null && !env.profile.fishBookCelebrated()) {
            env.profile.setFishBookCelebrated();
            burst = 0f;
            env.sfx("star");
        }
        confirmT = 0f;
        setTiles(false, "back");
    }

    /** Back, and (top right, out of the way of the cards) the reset: the first press asks, a second press within 5 s empties the book. */
    private void setTiles(boolean confirm, String focus) {
        List<TileMenu.Tile> tiles = new ArrayList<>();
        tiles.add(RoundButton.back());
        tiles.add(new TileMenu.Tile("reset", confirm ? "Sure? Press again" : "Reset book", null, confirm ? Theme.PINK : Theme.MUSTARD, null,
                Stage.W - 480f, 40f, 400f, 120f));
        menu.setTiles(tiles, focus);
    }

    @Override
    public void exit() { }

    @Override
    public void update(float dt, Frame f) {
        time += dt;
        camera = f.camera;
        if (burst >= 0f) burst += dt;
        if (confirmT > 0f) {
            confirmT -= dt;
            if (confirmT <= 0f) setTiles(false, "reset");
        }
        String sel = menu.update(dt, f);
        if ("reset".equals(sel)) {
            if (confirmT > 0f) {   // second press: empty the book
                if (env.profile != null) env.profile.clearFishBook();
                book = new FishBook();
                burst = -1f;
                confirmT = 0f;
                env.sfx("back");
                setTiles(false, "back");
            } else {
                confirmT = 5f;
                env.sfx("select");
                setTiles(true, "reset");
            }
            return;
        }
        if (f.input.pressed(KeyEvent.KEYCODE_BACK) || "back".equals(sel)) {
            env.sfx("back");
            env.go(back, SceneArgs.of("gameId", gameId));
        }
    }

    @Override
    public void draw(Canvas c) {
        Theme.drawBackdrop(c, camera, time);
        Theme.drawBanner(c, "Fish Book: " + book.size() + " of " + Species.values().length + " fish", Stage.W / 2f, 120f, 72f, 0xE6F3EBDD, Theme.INK);
        float x0 = (Stage.W - COLS * CW - (COLS - 1) * GAP) / 2f;
        Species[] all = Species.values();
        for (int i = 0; i < all.length; i++) {
            float x = x0 + (i % COLS) * (CW + GAP), y = TOP + (i / COLS) * (CH + GAP);
            card(c, all[i], x, y);
        }
        if (burst >= 0f && burst < 3f) starBurst(c, burst);
        menu.draw(c);
        menu.drawCursors(c);
    }

    private void card(Canvas c, Species s, float x, float y) {
        boolean has = book.has(s);
        fill.setColor(has ? 0xF2F3EBDD : 0xB8D9DEE3);
        rect.set(x, y, x + CW, y + CH);
        c.drawRoundRect(rect, 36f, 36f, fill);
        Bitmap b = FishIcons.get(s);
        if (b != null) {
            float w = 300f, h = w * b.getHeight() / b.getWidth();
            dst.set(x + (CW - w) / 2f, y + 18f, x + (CW + w) / 2f, y + 18f + h);
            c.drawBitmap(b, null, dst, has ? icon : ghost);
        }
        if (!has) {
            Theme.drawCentered(c, "? ? ?", x + CW / 2f, y + 215f, 52f, 0xFF6C7886);
            Theme.drawCentered(c, "Not caught yet", x + CW / 2f, y + 275f, 34f, 0xFF6C7886);
            return;
        }
        Theme.drawCentered(c, s.label, x + CW / 2f, y + 188f, 44f, 0xFF16283A);
        float best = book.bestKg(s);
        Lure fav = book.favourite(s);
        String line = best > 0f ? "Biggest " + (Math.round(best * 10f) / 10f) + " kg" : "Caught!";
        if (fav != null) line += "  -  " + fav.label;
        Theme.drawCentered(c, line, x + CW / 2f, y + 232f, fitSize(line, CW - 30f, 30f), 0xFF3A5068);
        String where = FishBook.habitat(s);
        float size = 26f;
        text.setTextSize(size);
        int cut = where.length();
        if (text.measureText(where) > CW - 30f) {   // two lines at the nearest space
            cut = where.lastIndexOf(' ', where.length() / 2 + 6);
            if (cut < 1) cut = where.length();
        }
        Theme.drawCentered(c, where.substring(0, cut), x + CW / 2f, y + 272f, size, 0xFF3A5068);
        if (cut < where.length()) Theme.drawCentered(c, where.substring(cut + 1), x + CW / 2f, y + 306f, size, 0xFF3A5068);
    }

    /**
     * Paints a small fish for the menu tile.
     * @param c canvas on the tile icon bitmap
     * @param w width
     * @param h height
     */
    public static void paintIcon(Canvas c, int w, int h) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float cx = w * 0.46f, cy = h * 0.5f, rx = w * 0.34f, ry = h * 0.24f;
        p.setColor(0xFF2F7FB8);
        Path tail = new Path();
        tail.moveTo(cx + rx * 0.7f, cy);
        tail.lineTo(w * 0.95f, cy - ry * 1.1f);
        tail.lineTo(w * 0.95f, cy + ry * 1.1f);
        tail.close();
        c.drawPath(tail, p);
        c.drawOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), p);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(cx - rx * 0.55f, cy - ry * 0.2f, ry * 0.3f, p);
        p.setColor(0xFF16283A);
        c.drawCircle(cx - rx * 0.6f, cy - ry * 0.2f, ry * 0.14f, p);
    }

    private float fitSize(String s, float maxW, float size) {
        text.setTextSize(size);
        float w = text.measureText(s);
        return w > maxW ? size * maxW / w : size;
    }

    /** A burst of stars from the middle, for the one-time complete celebration. */
    private void starBurst(Canvas c, float t) {
        float fade = t > 2f ? 1f - (t - 2f) : 1f;
        fill.setColor(0xFFFFC93C);
        fill.setAlpha((int) (255 * Math.max(0f, fade)));
        for (int k = 0; k < 16; k++) {
            double a = k * Math.PI * 2 / 16 + 0.2;
            float d = 120f + 520f * (1f - (float) Math.exp(-2.2f * t)), r = 26f + 12f * (k % 3);
            float cx = Stage.W / 2f + (float) Math.cos(a) * d * 1.5f, cy = 560f + (float) Math.sin(a) * d * 0.9f;
            star.reset();
            for (int j = 0; j < 10; j++) {
                double ang = -Math.PI / 2 + j * Math.PI / 5 + t * 1.5;
                float rr = j % 2 == 0 ? r : r * 0.45f;
                float px = cx + (float) Math.cos(ang) * rr, py = cy + (float) Math.sin(ang) * rr;
                if (j == 0) star.moveTo(px, py); else star.lineTo(px, py);
            }
            star.close();
            c.drawPath(star, fill);
        }
        fill.setAlpha(255);
        Theme.drawCentered(c, "You found every fish!", Stage.W / 2f, 1010f, 60f, 0xFFFFFFFF);
    }
}
