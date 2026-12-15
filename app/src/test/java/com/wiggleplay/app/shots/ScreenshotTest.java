package com.wiggleplay.app.shots;

import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import com.wiggleplay.app.audio.Music;
import com.wiggleplay.app.core.DemoScene;
import com.wiggleplay.app.core.Input;
import com.wiggleplay.app.core.PerfOverlay;
import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.games.bowling.BowlingScene;
import com.wiggleplay.app.games.afloat.AfloatScene;
import com.wiggleplay.app.games.bubbles.BubbleScene;
import com.wiggleplay.app.games.fruit.FruitScene;
import com.wiggleplay.app.games.dance.DanceScene;
import com.wiggleplay.app.games.jungle.JungleScene;
import com.wiggleplay.app.games.race.RaceScene;
import com.wiggleplay.app.games.sky.SkyPlaneScene;
import com.wiggleplay.app.games.sky.SkyScene;
import com.wiggleplay.app.pose.TestPoseSource;
import com.wiggleplay.app.scenes.AttractScene;
import com.wiggleplay.app.scenes.GameSelectScene;
import com.wiggleplay.app.scenes.LevelSelectScene;
import com.wiggleplay.app.scenes.PlaceholderGameScene;
import com.wiggleplay.app.scenes.PlayersScene;
import com.wiggleplay.app.scenes.SettingsOverlay;
import com.wiggleplay.app.scenes.SetupScene;
import com.wiggleplay.app.ui.TileMenu;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;

/**
 * Takes one picture per scene. To add a scene, add a test method that calls {@link ShotRig#shoot}.
 * Run only with {@code gradle testReleaseUnitTest -Pshots} (CI does this in its own step).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class ScreenshotTest {

    private static void check(File f) {
        assertTrue(f + " should be a real picture", f.length() > 5000);
    }

    @Test
    public void demoOnePlayerHandRaised() throws Exception {
        DemoScene scene = new DemoScene(new PerfOverlay(true), null, new Music());
        File f = ShotRig.shoot("demo_1p_hand_up", scene, Scene.SceneArgs.EMPTY, 1, 90,
                (frame, now, body, input) -> {
                    if (frame == 0) body.pointerDown(1300, 380);
                    body.pointerMove(1300, 380);
                });
        check(f);
    }

    @Test
    public void demoTwoPlayers() throws Exception {
        DemoScene scene = new DemoScene(new PerfOverlay(true), null, new Music());
        File f = ShotRig.shoot("demo_2p", scene, Scene.SceneArgs.EMPTY, 2, 60, null);
        check(f);
    }

    @Test
    public void demoSoundTestSelection() throws Exception {
        DemoScene scene = new DemoScene(new PerfOverlay(true), new com.wiggleplay.app.audio.Sfx(
                org.robolectric.RuntimeEnvironment.getApplication()), new Music());
        File f = ShotRig.shoot("demo_sound_test", scene, Scene.SceneArgs.EMPTY, 1, 60,
                (frame, now, body, input) -> {
                    if (frame == 10 || frame == 12) input.keyDown(KeyEvent.KEYCODE_DPAD_DOWN);
                    if (frame == 11 || frame == 13) input.keyUp(KeyEvent.KEYCODE_DPAD_DOWN);
                });
        check(f);
    }

    // ---- T-06: the home flow (menus use the test body: the pointer is the cursor) ----

    private static TileMenu.Env env() {
        com.wiggleplay.app.ui.Theme.init(org.robolectric.RuntimeEnvironment.getApplication());
        return new TileMenu.Env(null, null, null, null, null, new PerfOverlay(false));
    }

    @Test
    public void menuAttract() throws Exception {
        File f = ShotRig.shoot("menu_attract", new AttractScene(env()), Scene.SceneArgs.EMPTY, 1, 40, null);
        check(f);
    }

    @Test
    public void menuSetup() throws Exception {
        File f = ShotRig.shoot("menu_setup", new SetupScene(env()), Scene.SceneArgs.of("back", 1), 1, 30, null);
        check(f);
    }

    @Test
    public void menuPlayersCursorFilling() throws Exception {
        File f = ShotRig.shoot("menu_players_cursor", new PlayersScene(env()), Scene.SceneArgs.of("gameId", "fruit"), 1, 45,
                (frame, now, body, input) -> {
                    if (frame == 0) input.touch(Input.TOUCH_DOWN, 640f, 520f);
                });
        check(f);
    }

    @Test
    public void menuGameSelectRemoteFocus() throws Exception {
        GameSelectScene.setPageForTests(0);
        File f = ShotRig.shoot("menu_gameselect_focus", new GameSelectScene(env()), Scene.SceneArgs.EMPTY, 1, 40,
                (frame, now, body, input) -> {
                    if (frame == 5 || frame == 9) input.keyDown(KeyEvent.KEYCODE_DPAD_RIGHT);
                    if (frame == 6 || frame == 10) input.keyUp(KeyEvent.KEYCODE_DPAD_RIGHT);
                });
        check(f);
    }

    /** Five games: the first four with an arrow on the right, and dots. */
    @Test
    public void menuGameSelectPageOne() throws Exception {
        GameSelectScene.setPageForTests(0);
        check(ShotRig.shoot("menu_gameselect_page1", new GameSelectScene(env()), Scene.SceneArgs.EMPTY, 1, 30, null));
    }

    /** Hold a hand on the right arrow: the second page shows (Bowling), with the left arrow. */
    @Test
    public void menuGameSelectPageTwo() throws Exception {
        GameSelectScene.setPageForTests(0);
        check(ShotRig.shoot("menu_gameselect_page2", new GameSelectScene(env()), Scene.SceneArgs.EMPTY, 1, 80,
                (frame, now, body, input) -> {
                    if (frame == 0) input.touch(Input.TOUCH_DOWN, 1800f, 600f);
                    if (frame == 70) input.touch(Input.TOUCH_UP, 1800f, 600f);
                }));
    }

    /** On page two the Bowling tile is highlighted and the rocket is part-way round the planet. */
    @Test
    public void menuGameSelectBowlingLap() throws Exception {
        GameSelectScene.setPageForTests(0);
        check(ShotRig.shoot("menu_gameselect_bowling_lap", new GameSelectScene(env()), Scene.SceneArgs.EMPTY, 1, 165,
                (frame, now, body, input) -> {
                    if (frame == 0) input.touch(Input.TOUCH_DOWN, 1800f, 600f);
                    if (frame == 62) input.touch(Input.TOUCH_UP, 1800f, 600f);
                    if (frame == 70) input.touch(Input.TOUCH_DOWN, 960f, 560f);
                    if (frame == 71) input.touch(Input.TOUCH_MOVE, 960f, 560f);
                }, true));
    }

    /** A hand near the right page arrow: the tall zone lights up and fills while it is held. */
    @Test
    public void menuGameSelectPageArrowHover() throws Exception {
        GameSelectScene.setPageForTests(0);
        check(ShotRig.shoot("menu_gameselect_arrow_hover", new GameSelectScene(env()), Scene.SceneArgs.EMPTY, 1, 60,
                (frame, now, body, input) -> {
                    if (frame == 15) input.touch(Input.TOUCH_DOWN, 1800f, 620f);
                    if (frame == 16) input.touch(Input.TOUCH_MOVE, 1800f, 620f);
                }, true));
    }

    /** Page one with a finger on the Animal Dance Party tile: the flamingo waves its wings. */
    @Test
    public void menuGameSelectDanceFlamingo() throws Exception {
        GameSelectScene.setPageForTests(0);
        check(ShotRig.shoot("menu_gameselect_dance_flamingo", new GameSelectScene(env()), Scene.SceneArgs.EMPTY, 1, 75,
                (frame, now, body, input) -> {
                    if (frame == 20) input.touch(Input.TOUCH_DOWN, 400f, 560f);
                    if (frame == 21) input.touch(Input.TOUCH_MOVE, 400f, 560f);
                }, true));
    }

    @Test
    public void menuLevelSelect() throws Exception {
        File f = ShotRig.shoot("menu_levelselect", new LevelSelectScene(env()), Scene.SceneArgs.of("gameId", "fruit"),
                1, 40, null);
        check(f);
    }

    @Test
    public void menuPlaceholderGame() throws Exception {
        File f = ShotRig.shoot("menu_placeholder", new PlaceholderGameScene(env()),
                Scene.SceneArgs.of("gameId", "jungle", "level", 2, "players", 2), 2, 30, null);
        check(f);
    }

    @Test
    public void menuSettingsOverlay() throws Exception {
        TileMenu.Env e = env();
        SettingsOverlay overlay = new SettingsOverlay(e);
        e.settings = overlay;
        File f = ShotRig.shoot("menu_settings", overlay.host(new PlayersScene(e)), Scene.SceneArgs.of("gameId", "fruit"), 1, 40,
                (frame, now, body, input) -> {
                    if (frame == 3) input.keyDown(KeyEvent.KEYCODE_MENU);
                    if (frame == 4) input.keyUp(KeyEvent.KEYCODE_MENU);
                });
        check(f);
    }

    @Test
    public void fruitRules() throws Exception {
        FruitScene.initArt(org.robolectric.RuntimeEnvironment.getApplication());
        FruitScene.setRulesSeen(false);
        File f = ShotRig.shoot("fruit_rules", new FruitScene(env()), Scene.SceneArgs.of("level", 3, "players", 1), 1, 75,
                null);
        check(f);
    }

    @Test
    public void fruitPlaying() throws Exception {
        FruitScene.initArt(org.robolectric.RuntimeEnvironment.getApplication());
        FruitScene.setRulesSeen(true);
        File f = ShotRig.shoot("fruit_play", new FruitScene(env()), Scene.SceneArgs.of("level", 2, "players", 1), 1, 700,
                (frame, now, body, input) -> {
                    if (frame == 0) body.pointerDown(300, 700);
                    float t = frame / 60f;
                    body.pointerMove(960 + (float) Math.sin(t * 5f) * 700f, 500 + (float) Math.cos(t * 7f) * 300f);
                });
        check(f);
    }

    private void bubbles(String name, int level, int players, int frames, boolean rules) throws Exception {
        BubbleScene.setRulesSeen(!rules);
        File f = ShotRig.shoot(name, new BubbleScene(env()), Scene.SceneArgs.of("level", level, "players", players), players,
                frames, (frame, now, body, input) -> {
                    if (frame == 0) body.pointerDown(300, 700);
                    float t = frame / 60f;
                    body.pointerMove(960 + (float) Math.sin(t * 2f) * 500f, 520 + (float) Math.cos(t * 2.6f) * 200f);
                });
        check(f);
    }

    @Test
    public void bubblesRulesEasy() throws Exception { bubbles("bubbles_rules_1", 1, 1, 75, true); }

    @Test
    public void bubblesRulesHard() throws Exception { bubbles("bubbles_rules_3", 3, 1, 75, true); }

    @Test
    public void bubblesPlayEasy() throws Exception { bubbles("bubbles_play_1", 1, 1, 330, false); }

    @Test
    public void bubblesPlayHard() throws Exception { bubbles("bubbles_play_3", 3, 1, 420, false); }

    @Test
    public void bubblesPlayTwoPlayers() throws Exception { bubbles("bubbles_play_2p", 2, 2, 420, false); }

    @Test
    public void bubblesEnd() throws Exception { bubbles("bubbles_end", 2, 1, 5000, false); }

    private void afloat(String name, int level, int frames, boolean rules) throws Exception {
        AfloatScene.setRulesSeen(!rules);
        File f = ShotRig.shoot(name, new AfloatScene(env()), Scene.SceneArgs.of("level", level, "players", 1), 1,
                frames, (frame, now, body, input) -> {
                    if (frame == 0) body.pointerDown(300, 700);
                    float t = frame / 60f;
                    body.pointerMove(960 + (float) Math.sin(t * 2f) * 500f, 700 + (float) Math.sin(t * 3.1f) * 250f);
                });
        check(f);
    }

    @Test
    public void afloatRulesEasy() throws Exception { afloat("afloat_rules_1", 1, 75, true); }

    @Test
    public void afloatRulesHard() throws Exception { afloat("afloat_rules_3", 3, 75, true); }

    @Test
    public void afloatToss() throws Exception { afloat("afloat_toss", 1, 262, false); afloat("afloat_toss_b", 1, 232, false); }

    @Test
    public void afloatPlayEasy() throws Exception { afloat("afloat_play_1", 1, 330, false); }

    @Test
    public void afloatPlayMedium() throws Exception { afloat("afloat_play_2", 2, 330, false); }

    @Test
    public void afloatPlayHard() throws Exception { afloat("afloat_play_3", 3, 420, false); }

    @Test
    public void afloatEnd() throws Exception { afloat("afloat_end", 2, 5000, false); }

    /** The game menu's third page, hand on the Keep It Afloat tile: the duck bobs up and the fish swims below. */
    @Test
    public void menuGameSelectAfloatTile() throws Exception {
        GameSelectScene.setPageForTests(0);
        check(ShotRig.shoot("menu_gameselect_afloat_tile", new GameSelectScene(env()), Scene.SceneArgs.EMPTY, 1, 230,
                (frame, now, body, input) -> {
                    if (frame == 0) input.touch(Input.TOUCH_DOWN, 1800f, 600f);
                    if (frame == 62) input.touch(Input.TOUCH_UP, 1800f, 600f);
                    if (frame == 70) input.touch(Input.TOUCH_DOWN, 1800f, 600f);
                    if (frame == 132) input.touch(Input.TOUCH_UP, 1800f, 600f);
                    if (frame == 150) input.touch(Input.TOUCH_DOWN, 400f, 560f);
                    if (frame == 151) input.touch(Input.TOUCH_MOVE, 400f, 560f);
                }, true));
    }

    private void fruitEnd(String name, int players) throws Exception {
        FruitScene.initArt(org.robolectric.RuntimeEnvironment.getApplication());
        FruitScene.setRulesSeen(true);
        File f = ShotRig.shoot(name, new FruitScene(env()), Scene.SceneArgs.of("level", 2, "players", players), players,
                5000, (frame, now, body, input) -> {
                    if (frame == 0) body.pointerDown(300, 700);
                    float t = frame / 60f;
                    body.pointerMove(960 + (float) Math.sin(t * 5f) * 700f, 500 + (float) Math.cos(t * 7f) * 300f);
                });
        check(f);
    }

    @Test
    public void fruitEndOnePlayer() throws Exception {
        fruitEnd("fruit_end_1p", 1);
    }

    @Test
    public void fruitEndTwoPlayers() throws Exception {
        fruitEnd("fruit_end_2p", 2);
    }

    // ---- T-08: Sky Glider ----

    @Test
    public void skyRules() throws Exception {
        SkyScene.setRulesSeen(false);
        File f = ShotRig.shoot("sky_rules", new SkyScene(env()), Scene.SceneArgs.of("level", 1, "players", 1), 1, 75, null);
        check(f);
    }

    @Test
    public void skyCountdownDemo() throws Exception {
        SkyScene.setRulesSeen(true);
        File f = ShotRig.shoot("sky_countdown", new SkyScene(env()), Scene.SceneArgs.of("level", 1, "players", 1), 1, 100,
                null);
        check(f);
    }

    private void skyPlay(String name, int level, int players, int frames) throws Exception {
        skyPlay(name, level, players, frames, 0);
    }

    private void skyPlay(String name, int level, int players, int frames, int plane) throws Exception {
        SkyScene.setRulesSeen(true);
        File f = ShotRig.shoot(name, new SkyScene(env()),
                Scene.SceneArgs.of("level", level, "players", players, "plane", plane, "plane2", plane + 1), players,
                frames, (frame, now, body, input) -> {
                    int phase = (frame / 70) % 4;
                    body.setHeld(TestPoseSource.CTRL_LEAN_LEFT, phase == 0);
                    body.setHeld(TestPoseSource.CTRL_LEAN_RIGHT, phase == 2);
                    if (frame == 0) body.pointerDown(1300, 250);
                    body.pointerMove(1300, phase < 2 ? 250 : 520);
                });
        check(f);
    }

    @Test
    public void skyPlayEasy() throws Exception {
        skyPlay("sky_play_easy", 1, 1, 900);
    }

    @Test
    public void skyPlayMedium() throws Exception {
        skyPlay("sky_play_medium", 2, 1, 900);
    }

    @Test
    public void skyPlayHard() throws Exception {
        skyPlay("sky_play_hard", 3, 1, 900);
    }

    @Test
    public void skyPlayTwoPlayers() throws Exception {
        skyPlay("sky_play_2p", 1, 2, 900);
    }

    @Test
    public void skyEndOnePlayer() throws Exception {
        skyPlay("sky_end_1p", 1, 1, 6000);
    }

    @Test
    public void skyPlaneMenu() throws Exception {
        File f = ShotRig.shoot("sky_plane_menu", new SkyPlaneScene(env()),
                Scene.SceneArgs.of("gameId", "sky", "level", 1, "players", 1), 1, 40, null);
        check(f);
    }

    @Test
    public void skyPlayAirliner() throws Exception {
        skyPlay("sky_play_airliner", 1, 1, 300, 1);
    }

    @Test
    public void skyPlayJet() throws Exception {
        skyPlay("sky_play_jet", 2, 1, 300, 2);
    }

    @Test
    public void skyPlaySpaceship() throws Exception {
        skyPlay("sky_play_spaceship", 3, 1, 300, 3);
    }

    @Test
    public void skyPlayTwoPlanes() throws Exception {
        skyPlay("sky_play_2p_planes", 1, 2, 300, 1);
    }

    // ---- T-09: Animal Dance Party ----

    @Test
    public void danceRules() throws Exception {
        DanceScene.initArt(org.robolectric.RuntimeEnvironment.getApplication());
        DanceScene.setRulesSeen(false);
        check(ShotRig.shoot("dance_rules", new DanceScene(env()), Scene.SceneArgs.of("level", 1, "players", 1), 1, 75, null));
    }

    @Test
    public void danceCountdown() throws Exception {
        DanceScene.initArt(org.robolectric.RuntimeEnvironment.getApplication());
        DanceScene.setRulesSeen(true);
        check(ShotRig.shoot("dance_countdown", new DanceScene(env()), Scene.SceneArgs.of("level", 1, "players", 1), 1, 100, null));
    }

    private void dancePlay(String name, int level, int players, int frames, int preset) throws Exception {
        DanceScene.initArt(org.robolectric.RuntimeEnvironment.getApplication());
        DanceScene.setRulesSeen(true);
        check(ShotRig.shoot(name, new DanceScene(env()), Scene.SceneArgs.of("level", level, "players", players), players,
                frames, (frame, now, body, input) -> {
                    int k = preset > 0 ? preset : 1 + (frame / 90) % 9;
                    for (int i = 1; i <= 9; i++) body.setPreset(i, i == k);
                }));
    }

    @Test
    public void dancePlayEasy() throws Exception {
        dancePlay("dance_play_easy", 1, 1, 460, 1);
    }

    @Test
    public void dancePlayResult() throws Exception {
        dancePlay("dance_result_easy", 1, 1, 590, 0);
    }

    @Test
    public void dancePlayHard() throws Exception {
        dancePlay("dance_play_hard", 3, 1, 1500, 4);
    }

    @Test
    public void dancePlayTwoPlayers() throws Exception {
        dancePlay("dance_play_2p", 2, 2, 500, 2);
    }

    @Test
    public void danceEnd() throws Exception {
        dancePlay("dance_end", 1, 1, 4000, 0);
    }

    private void danceAt(String name, int level, int players, int frames, boolean unlockAll) throws Exception {
        DanceScene.setUnlockAll(unlockAll);
        try {
            dancePlay(name, level, players, frames, 0);
        } finally {
            DanceScene.setUnlockAll(false);
        }
    }

    @Test
    public void danceFreeze() throws Exception {
        danceAt("dance_freeze", 1, 1, 1010, false);
    }

    @Test
    public void danceMove() throws Exception {
        danceAt("dance_move", 1, 1, 2240, false);
    }

    @Test
    public void danceMirrorRound() throws Exception {
        danceAt("dance_mirror", 3, 1, 495, false);
    }

    @Test
    public void danceMirrorFlip() throws Exception {
        danceAt("dance_mirror_flip", 3, 1, 530, false);
    }

    @Test
    public void danceMirrorFlipped() throws Exception {
        danceAt("dance_mirror_flipped", 3, 1, 580, false);
    }

    // ---- T-13 part 1: Bowling ----

    private BowlingScene newBowling() {
        BowlingScene.setRulesSeen(true);
        BowlingScene.setGoldenForTests(4);        // a known golden pin (back row, in the middle) for the pictures
        return new BowlingScene(env());
    }

    @Test
    public void bowlingRules() throws Exception {
        BowlingScene b = new BowlingScene(env());
        BowlingScene.setRulesSeen(false);
        check(ShotRig.shoot("bowling_rules", b, Scene.SceneArgs.of("level", 1, "players", 2), 1, 70,
                null));
        BowlingScene.setRulesSeen(true);
    }

    @Test
    public void bowlingPlayers() throws Exception {
        check(ShotRig.shoot("bowling_players", new PlayersScene(env()), Scene.SceneArgs.of("gameId", "bowling"), 1, 30,
                null));
    }

    @Test
    public void bowlingTurnFourPlayers() throws Exception {
        check(ShotRig.shoot("bowling_turn_4p", newBowling(), Scene.SceneArgs.of("level", 1, "players", 4), 1,
                40, null));
    }

    /** Four players, every roll by the 12 s auto-roll: ends on the end screen. */
    @Test
    public void bowlingEndFourPlayers() throws Exception {
        check(ShotRig.shoot("bowling_end_4p", newBowling(), Scene.SceneArgs.of("level", 2, "players", 4), 1,
                60 * 60 * 18, null));
    }

    /** Picks "1 player" with the remote, waits out the intro, holds OK from frame 150 to 190, then lets go. */
    private void bowlingAt(String name, int level, int frames) throws Exception {
        check(ShotRig.shoot(name, newBowling(), Scene.SceneArgs.of("level", level), 1, frames,
                (frame, now, body, input) -> {
                    int[] taps = {10, 25};
                    for (int t : taps) {
                        if (frame == t) input.keyDown(KeyEvent.KEYCODE_DPAD_CENTER);
                        if (frame == t + 1) input.keyUp(KeyEvent.KEYCODE_DPAD_CENTER);
                    }
                    if (frame == 150) input.keyDown(KeyEvent.KEYCODE_DPAD_CENTER);
                    if (frame == 190) input.keyUp(KeyEvent.KEYCODE_DPAD_CENTER);
                }));
    }

    /** Nobody rolls for 7 seconds: the swing demo grows and the hint shows. */
    @Test
    public void bowlingSwingHint() throws Exception {
        check(ShotRig.shoot("bowling_swing_hint", newBowling(), Scene.SceneArgs.of("level", 1), 1, 560,
                (frame, now, body, input) -> {
                    if (frame == 10) input.keyDown(KeyEvent.KEYCODE_DPAD_CENTER);
                    if (frame == 11) input.keyUp(KeyEvent.KEYCODE_DPAD_CENTER);
                }));
    }

    @Test
    public void bowlingAim() throws Exception {
        bowlingAt("bowling_aim", 1, 120);
    }

    @Test
    public void bowlingCharge() throws Exception {
        bowlingAt("bowling_charge", 1, 175);
    }

    @Test
    public void bowlingRolling() throws Exception {
        bowlingAt("bowling_rolling", 1, 255);
    }

    @Test
    public void bowlingResult() throws Exception {
        bowlingAt("bowling_result", 1, 420);
    }

    @Test
    public void bowlingHardResult() throws Exception {
        bowlingAt("bowling_result_hard", 3, 420);
    }

    /** Medium: the planet beside the lane and its pull arrows. */
    @Test
    public void bowlingMediumPlanet() throws Exception {
        bowlingAt("bowling_aim_medium", 2, 120);
    }

    /** Hard: the pin platform, a little way along its slide. */
    @Test
    public void bowlingHardPlatform() throws Exception {
        bowlingAt("bowling_aim_hard", 3, 200);
    }

    /** The golden pin falls: the banner says +5. */
    @Test
    public void bowlingGoldenResult() throws Exception {
        bowlingAt("bowling_result_gold", 1, 420);
    }

    @Test
    public void danceParty() throws Exception {
        danceAt("dance_party", 1, 1, 1800, true);
    }

    @Test
    public void danceParty2p() throws Exception {
        danceAt("dance_party_2p", 3, 2, 1500, true);
    }

    @Test
    public void jungleRules() throws Exception {
        JungleScene.initArt(org.robolectric.RuntimeEnvironment.getApplication());
        JungleScene.setRulesSeen(false);
        check(ShotRig.shoot("jungle_rules", new JungleScene(env()),
                Scene.SceneArgs.of("level", 1, "players", 1), 1, 40, null));
    }

    @Test
    public void jungleCountdown() throws Exception {
        JungleScene.initArt(org.robolectric.RuntimeEnvironment.getApplication());
        JungleScene.setRulesSeen(true);
        check(ShotRig.shoot("jungle_countdown", new JungleScene(env()),
                Scene.SceneArgs.of("level", 1, "players", 1), 1, 60, null));
    }

    private void junglePlay(String name, int level, int players, int frames) throws Exception {
        JungleScene.initArt(org.robolectric.RuntimeEnvironment.getApplication());
        JungleScene.setRulesSeen(true);
        check(ShotRig.shoot(name, new JungleScene(env()),
                Scene.SceneArgs.of("level", level, "players", players), players, frames,
                (frame, now, body, input) -> {
                    if (frame > 400 && frame % 90 == 0) body.jump(now);
                    body.setHeld(TestPoseSource.CTRL_DUCK, frame > 400 && (frame / 45) % 5 == 3);
                }));
    }

    @Test
    public void junglePlayEasy() throws Exception {
        junglePlay("jungle_play_easy", 1, 1, 900);
    }

    @Test
    public void junglePlayMedium() throws Exception {
        junglePlay("jungle_play_medium", 2, 1, 900);
    }

    @Test
    public void junglePlayHard() throws Exception {
        junglePlay("jungle_play_hard", 3, 1, 900);
    }

    @Test
    public void junglePlayTwoPlayers() throws Exception {
        junglePlay("jungle_play_2p", 2, 2, 900);
    }

    @Test
    public void jungleEnd() throws Exception {
        junglePlay("jungle_end_1p", 1, 1, 6000);
    }

    // ---- T-22: Turbo Trucks (no OpenGL in the screenshot rig: the 3D world is replaced by a flat picture) ----

    private void race(String name, int level, int frames, boolean rules, ShotRig.Script script) throws Exception {
        race(name, level, "wheel", frames, rules, script);
    }

    private void race(String name, int level, String steer, int frames, boolean rules, ShotRig.Script script)
            throws Exception {
        RaceScene.setRulesSeen(!rules);
        check(ShotRig.shoot(name, new RaceScene(env(), null),
                Scene.SceneArgs.of("level", level, "players", 1, "steer", steer), 1, frames, script));
    }

    // ---- T-23 Part B: the three steering modes ----

    /** The Turbo Trucks level screen: three levels plus the Wheel / Lean choice (Wheel ticked). */
    @Test
    public void raceLevelSelect() throws Exception {
        check(ShotRig.shoot("race_levelselect", new LevelSelectScene(env()),
                Scene.SceneArgs.of("gameId", "race"), 1, 60, null));
    }

    /** T-32 Part A: the track screen, each of the four cards focused in turn (remote right-arrow presses). */
    @Test
    public void raceTrackScreen() throws Exception {
        for (int card = 0; card < 4; card++) {
            final int presses = card + 1;   // the first press only shows the focus ring on the first card
            check(ShotRig.shoot("race_track_card_" + card, new com.wiggleplay.app.scenes.RaceTrackScene(env()), Scene.SceneArgs.EMPTY, 1, 14 + 6 * presses,
                    (frame, nowMs, body, input) -> {
                        for (int k = 0; k < presses; k++) {
                            if (frame == 4 + 6 * k) input.keyDown(KeyEvent.KEYCODE_DPAD_RIGHT);
                            if (frame == 5 + 6 * k) input.keyUp(KeyEvent.KEYCODE_DPAD_RIGHT);
                        }
                    }));
        }
    }

    /** T-24 Part A: two players, the race HUD in each half (no GL here, so the world is the flat stand-in). */
    @Test
    public void raceTwoPlayers() throws Exception {
        RaceScene.setRulesSeen(true);
        check(ShotRig.shoot("race_two_players", new RaceScene(env(), null),
                Scene.SceneArgs.of("level", 2, "players", 2, "steer", "wheel"), 2, 300,
                (frame, now, body, input) -> body.setHeld(TestPoseSource.CTRL_ARMS_OUT, true)));
    }

    /** T-24 Part B: two players, the shared end screen with the trophy and the medal (the safety limit runs out). */
    @Test
    public void raceTwoPlayersEnd() throws Exception {
        RaceScene.setRulesSeen(true);
        check(ShotRig.shoot("race_two_players_end", new RaceScene(env(), null),
                Scene.SceneArgs.of("level", 1, "players", 2, "steer", "wheel"), 2, 60 * 150,
                (frame, now, body, input) -> { }));
    }

    /** T-34: the Pick Your Truck screen, one player (flat stand-in for the 3D truck) and two players, plus the track screen. */
    @Test
    public void raceTruckScreen() throws Exception {
        check(ShotRig.shoot("race_truck_1p", new com.wiggleplay.app.scenes.RaceTruckScene(env(), null),
                Scene.SceneArgs.of("level", 2, "players", 1), 1, 40, null));
        check(ShotRig.shoot("race_truck_2p", new com.wiggleplay.app.scenes.RaceTruckScene(env(), null),
                Scene.SceneArgs.of("level", 2, "players", 2), 2, 40, null));
    }

    /** T-28 Part D: the race HUD with the minimap of a reversed track and the two-lap pill. */
    @Test
    public void raceReversedTrackHud() throws Exception {
        com.wiggleplay.app.games.race.TrackChoice.set(5);
        try {
            race("race_rockies_reversed_1", 1, 120, false, null);
        } finally {
            com.wiggleplay.app.games.race.TrackChoice.set(0);
        }
    }

    /** T-28 Part A: top views of the four spline track layouts (Desert, City, Rockies, Space). */
    @Test
    public void trackLayouts() throws Exception {
        for (File f : TrackLayoutShots.shootAll()) check(f);
    }

    /** T-29 Part A: the three Desert backdrop rings unrolled (angle against height). */
    @Test
    public void desertBackdrop() throws Exception {
        check(BackdropShots.shootDesert());
    }

    /** T-29 Part B: the Desert Dunes props on a top view of the track. */
    @Test
    public void desertPropsMap() throws Exception {
        check(PropShots.shootDesert());
    }

    /** T-30a: the City Lights props on a top view of the track, and every prop close up. */
    @Test
    public void cityPropsMapAndCloseups() throws Exception {
        check(PropShots.shootCity());
        check(CityShots.shootCloseups());
    }

    /** T-30a: the City Lights backdrop rings unrolled. */
    @Test
    public void cityBackdrop() throws Exception {
        check(BackdropShots.shoot(com.wiggleplay.app.games.race.Themes.CITY, "t30_city_backdrop"));
    }

    /** T-30b: the Rocky Lakes height map (lakes, road, props) and every prop close up. */
    @Test
    public void rockiesHeightmapAndCloseups() throws Exception {
        check(RockyShots.shootHeightmap());
        check(RockyShots.shootCloseups());
    }

    /** T-30b: the Rocky Lakes backdrop rings unrolled. */
    @Test
    public void rockiesBackdrop() throws Exception {
        check(BackdropShots.shoot(com.wiggleplay.app.games.race.Themes.ROCKIES, "t30_rockies_backdrop"));
    }

    /** T-30c: the Star Road height map with the craters, and the space props close up. */
    @Test
    public void spaceHeightmapAndCloseups() throws Exception {
        check(SpaceShots.shootHeightmap());
        check(SpaceShots.shootCloseups());
    }

    /** T-30c: the Star Road backdrop rings unrolled. */
    @Test
    public void spaceBackdrop() throws Exception {
        check(BackdropShots.shoot(com.wiggleplay.app.games.race.Themes.SPACE, "t30_space_backdrop"));
    }

    /** T-23 Part C: the new coin and the golden star close up, turned 0, 35 and 75 degrees (a software drawing of the mesh). */
    @Test
    public void raceCoinCloseUp() throws Exception {
        check(MeshPreview.shootTurns("race_coin_closeup", com.wiggleplay.app.gl.ProcMesh.coinReeded().parts[0],
                new float[] {0f, 35f, 75f}, 12f, 0.8f, 1280, 420));
        check(MeshPreview.shootTurns("race_star_closeup", com.wiggleplay.app.gl.ProcMesh.starBevelled(0.9f, 0.4f, 0.2f).parts[0],
                new float[] {0f, 35f, 75f}, 12f, 0.5f, 1280, 420));
        check(MeshPreview.shootTurns("race_nitro_closeup", com.wiggleplay.app.gl.ProcMesh.nitroCan().parts[0],
                new float[] {0f, 40f, 110f}, 10f, 0.55f, 1280, 420));
    }

    /** T-27: the shared how-to-play figure in the eight poses of the pose sheet, and blends between them. */
    @Test
    public void howToFigurePoses() throws Exception {
        check(FigureSheet.shoot("howto_poses"));
        check(FigureSheet.shootBlends("howto_blends"));
    }

    @Test
    public void raceRulesLean() throws Exception { race("race_rules_lean", 2, "lean", 75, true, null); }

    @Test
    public void raceRulesWheel() throws Exception { race("race_rules_wheel", 3, "wheel", 95, true, null); }

    /** Lean mode: the test body leans left (arms down), the leaning-kid icon tilts. */
    @Test
    public void raceIntroLean() throws Exception {
        race("race_intro_lean", 1, "lean", 60, false,
                (frame, now, body, input) -> body.setHeld(TestPoseSource.CTRL_LEAN_LEFT, frame > 20));
    }

    /** Wheel mode: the test body can't hold a wheel, so the wheel icon is grey and the hint shows. */
    @Test
    public void raceIntroWheel() throws Exception {
        race("race_intro_wheel", 1, "wheel", 60, false, null);
    }

    @Test
    public void racePlayLean() throws Exception {
        race("race_play_lean", 2, "lean", 420, false,
                (frame, now, body, input) -> body.setHeld(TestPoseSource.CTRL_LEAN_RIGHT, frame > 330));
    }

    @Test
    public void racePlayWheel() throws Exception {
        race("race_play_wheel", 2, "wheel", 520, false, null);
    }

    @Test
    public void raceRules() throws Exception { race("race_rules", 1, 75, true, null); }

    @Test
    public void raceIntro() throws Exception {
        race("race_intro", 1, 60, false, (frame, now, body, input) -> {
            body.setHeld(TestPoseSource.CTRL_ARMS_OUT, true);
            body.setHeld(TestPoseSource.CTRL_LEAN_LEFT, frame > 20);
        });
    }

    @Test
    public void raceCountdown() throws Exception {
        race("race_countdown", 2, 190, false, (frame, now, body, input) -> body.setHeld(TestPoseSource.CTRL_ARMS_OUT, true));
    }

    /** Racing with the arms out and tilted, the rocket full: the plane icon and gauge show. */
    @Test
    public void racePlay() throws Exception {
        race("race_play", 3, 520, false, (frame, now, body, input) -> {
            body.setHeld(TestPoseSource.CTRL_ARMS_OUT, true);
            body.setHeld(TestPoseSource.CTRL_LEAN_RIGHT, frame > 300 && frame < 520);
        });
    }

    /** A jump starts the boost: speed lines, the rocket drains. */
    @Test
    public void raceBoost() throws Exception {
        race("race_boost", 1, 410, false, (frame, now, body, input) -> {
            body.setHeld(TestPoseSource.CTRL_ARMS_OUT, true);
            if (frame == 390) body.jump(now);
        });
    }

    /** Crouching brakes: the brake icon shows. */
    @Test
    public void raceBrake() throws Exception {
        race("race_brake", 1, 420, false, (frame, now, body, input) -> {
            body.setHeld(TestPoseSource.CTRL_ARMS_OUT, frame < 300);
            body.setHeld(TestPoseSource.CTRL_DUCK, frame > 330);
        });
    }

    /** The game menu's second page, hand on the Turbo Trucks tile: the truck bounces, wheels turn, speed lines fly. */
    @Test
    public void menuGameSelectRaceTile() throws Exception {
        GameSelectScene.setPageForTests(0);
        check(ShotRig.shoot("menu_gameselect_race_tile", new GameSelectScene(env()), Scene.SceneArgs.EMPTY, 1, 190,
                (frame, now, body, input) -> {
                    if (frame == 0) input.touch(Input.TOUCH_DOWN, 1800f, 600f);
                    if (frame == 62) input.touch(Input.TOUCH_UP, 1800f, 600f);
                    if (frame == 70) input.touch(Input.TOUCH_DOWN, 1500f, 560f);
                    if (frame == 71) input.touch(Input.TOUCH_MOVE, 1500f, 560f);
                }, true));
    }
}
