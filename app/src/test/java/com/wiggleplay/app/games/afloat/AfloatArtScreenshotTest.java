package com.wiggleplay.app.games.afloat;

import static org.junit.Assert.assertTrue;

import android.graphics.Canvas;

import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.games.bubbles.BubbleArt;
import com.wiggleplay.app.shots.ShotRig;
import com.wiggleplay.app.ui.Theme;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;

/**
 * A preview sheet of Keepy Uppy's pictures (the five toys, the glowing ring, the splash, the lifting bubble, the height
 * meter and the tile cover), so they can be looked at before the game is wired into the menu. Runs only with
 * {@code gradle testReleaseUnitTest -Pshots} (the name ends in ScreenshotTest).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class AfloatArtScreenshotTest {

    private static final String[] NAMES = {"Pearl", "Boat", "Starfish", "Duck", "Chest"};

    /** A scene that only draws the sheet. */
    private static final class Sheet implements Scene {
        private final BubbleArt.Scenery scenery = new BubbleArt.Scenery(3L);
        private float t;

        @Override public void enter(SceneArgs args) { }

        @Override public void exit() { }

        @Override
        public void update(float dt, Frame f) {
            t += dt;
            scenery.update(dt);
        }

        @Override
        public void draw(Canvas c) {
            BubbleArt.water(c, null);
            scenery.draw(c, false);
            AfloatArt.light(c, t);
            // the five toys at the Easy size, with their names
            for (int i = 0; i < 5; i++) {
                float x = 220f + i * 300f;
                AfloatArt.drawObject(c, i, x, 520f, 110f, i == 1 ? 0.15f : 0f, 1f);
                Theme.drawCentered(c, NAMES[i], x, 690f, 44f, 0xFFFFFFFF);
            }
            // smaller sizes: Medium and Hard
            AfloatArt.drawObject(c, AfloatLogic.DUCK, 330f, 810f, 85f, 0f, 1f);
            AfloatArt.drawObject(c, AfloatLogic.DUCK, 520f, 810f, 70f, 0f, 1f);
            // a duck popping in, and one resting on the floor inside the lifting bubble
            AfloatArt.drawObject(c, AfloatLogic.PEARL, 720f, 810f, 85f, 0f, 0.55f);
            AfloatArt.liftBubble(c, 940f, 875f, 100f, 0.8f, t);
            AfloatArt.drawObject(c, AfloatLogic.STARFISH, 940f, 875f, 100f, 0f, 1f);
            // the glowing ring, the splash and the meter
            AfloatArt.ring(c, 1500f, 400f, 95f, 1f, 9f, t);
            AfloatArt.splash(c, 1300f, 0.3f);
            AfloatArt.meter(c, 0.55f, AfloatLogic.BOAT, t);
            // the tile cover, still and at a small size
            c.save();
            c.translate(1380f, 640f);
            AfloatArt.cover(c, 330, 330);
            c.restore();
            c.save();
            c.translate(1720f, 700f);
            AfloatArt.cover(c, 150, 150);
            c.restore();
        }
    }

    @Test
    public void toysAndEffects() throws Exception {
        Theme.init(org.robolectric.RuntimeEnvironment.getApplication());
        File f = ShotRig.shoot("afloat_assets_sheet", new Sheet(), Scene.SceneArgs.EMPTY, 1, 30, null);
        assertTrue(f + " should be a real picture", f.length() > 5000);
    }
}
