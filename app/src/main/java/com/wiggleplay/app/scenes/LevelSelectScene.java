package com.wiggleplay.app.scenes;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.KeyEvent;

import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.GameInfo;
import com.wiggleplay.app.games.GameRegistry;
import com.wiggleplay.app.ui.RoundButton;
import com.wiggleplay.app.ui.Theme;
import com.wiggleplay.app.ui.TileMenu;

import java.util.ArrayList;
import java.util.List;

/**
 * Picks the level of the chosen game: Easy (sprout), Medium (tree) or Hard (mountain), each showing the stars
 * earned so far. Selecting one starts the game's scene with {@code {gameId, level 1|2|3, players 1|2}}.
 * Turbo Trucks also shows one steering button at the top, beside the settings gear (T-23 Part B2): each press switches
 * between a steering wheel and a body (lean), saves it in the profile, and the race starts with that {@code steer}.
 */
public final class LevelSelectScene implements Scene {

    private static final String[] IDS = {"level1", "level2", "level3"};
    private static final String[] NAMES = {"Easy", "Medium", "Hard"};

    private final TileMenu.Env env;
    private final TileMenu menu;
    private Bitmap camera;
    private float time;
    private String gameId = "";
    private GameInfo game;
    private String title = "";
    private int players = 1;
    private boolean racing;

    /**
     * Creates the screen.
     * @param env what the menu screens share
     */
    public LevelSelectScene(TileMenu.Env env) {
        this.env = env;
        this.menu = new TileMenu(env);
    }

    @Override
    public void enter(SceneArgs args) {
        env.menuMusic();
        gameId = args.getString("gameId", "");
        game = GameRegistry.get(gameId);
        int asked = args.getInt("players", -1);   // coming back from a game: the count last picked for it
        int max = game != null ? game.maxPlayers : 2;
        players = asked > 0 ? asked : env.profile != null ? env.profile.playersFor(gameId, max, env.players) : env.players;
        title = game != null ? game.title + ": pick a level" : "Pick a level";
        List<TileMenu.Tile> tiles = new ArrayList<>();
        tiles.add(RoundButton.back());
        tiles.add(RoundButton.settings());
        racing = "race".equals(gameId);
        boolean fishing = "fishing".equals(gameId);   // fishing: shorter level tiles, a Fish Book tile under them
        float w = 480f, h = fishing ? 330f : 560f, gap = 64f, x0 = (Stage.W - 3f * w - 2f * gap) / 2f, ty = fishing ? 230f : 340f;
        int[] colours = {Theme.MUSTARD, Theme.ORANGE, Theme.PINK};
        com.wiggleplay.app.core.SpriteCache.Painter[] icons = {Theme::paintSprout, Theme::paintTree, Theme::paintMountain};
        for (int i = 0; i < 3; i++) {
            TileMenu.Tile t = new TileMenu.Tile(IDS[i], NAMES[i], null, colours[i], icons[i],
                    x0 + i * (w + gap), ty, w, h);
            t.badge = Theme.starsBadge(env.profile != null ? env.profile.stars(gameId, i + 1) : 0);
            tiles.add(t);
        }
        if (fishing) {
            int have = env.profile != null ? Integer.bitCount(env.profile.fishBook()) : 0;
            TileMenu.Tile book = new TileMenu.Tile("fishbook", "Fish Book", have + " of 8 fish", Theme.PINK,
                    com.wiggleplay.app.games.fishing.ui.FishBookScreen::paintIcon, (Stage.W - 2f * w - gap) / 2f + w + gap, 600f, w, 250f);
            tiles.add(book);
            tiles.add(new TileMenu.Tile("explore", "Explore", "no clock, no score", Theme.SAGE,
                    Theme::paintSun, (Stage.W - 2f * w - gap) / 2f, 600f, w, 250f));
        }
        menu.setTiles(tiles, IDS[0]);
    }

    @Override
    public void exit() { }

    @Override
    public void update(float dt, Frame f) {
        time += dt;
        camera = f.camera;
        String sel = menu.update(dt, f);
        if (f.input.pressed(KeyEvent.KEYCODE_BACK) || "back".equals(sel)) {
            env.sfx("back");
            if ("fishing".equals(gameId) || "afloat".equals(gameId)) env.go("gameselect", SceneArgs.EMPTY);   // one player: there is no player screen
            else env.go("players", SceneArgs.of("gameId", gameId));
            return;
        }
        if ("settings".equals(sel)) {
            env.sfx("select");
            if (env.settings != null) env.settings.open();
            return;
        }
        if (sel == null) return;
        if ("explore".equals(sel)) {   // F-17C: free cruise at the medium level, no clock and no score
            env.sfx("select");
            env.go("fishing", SceneArgs.of("gameId", gameId, "level", 2, "players", players, "explore", 1));
            return;
        }
        if ("fishbook".equals(sel)) {
            env.sfx("select");
            env.go("fishbook", SceneArgs.of("gameId", gameId));
            return;
        }
        for (int i = 0; i < 3; i++) {
            if (IDS[i].equals(sel) && game != null) {
                if (racing) {   // T-34: Turbo Trucks goes on to the track screen, then the truck screen
                    env.go("racetrack", SceneArgs.of("gameId", gameId, "level", i + 1, "players", players));
                } else {
                    env.go(game.sceneName, SceneArgs.of("gameId", gameId, "level", i + 1, "players", players));
                }
                return;
            }
        }
    }

    @Override
    public void draw(Canvas c) {
        Theme.drawBackdrop(c, camera, time);
        Theme.drawBanner(c, title, Stage.W / 2f, 120f, 72f, 0xE6F3EBDD, Theme.INK);
        menu.draw(c);
    }
}
