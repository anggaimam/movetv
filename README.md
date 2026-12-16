# Wiggle Play

A family game app for Fire TV and Google TV where you play with your body, not a controller.
A USB webcam watches you, Google's MediaPipe Pose finds your hands and body, and the games
react: pop fruit, fly a plane, dance, jump, bowl, race a truck, go fishing, keep a treasure afloat.
Made for young children first: big targets, short rounds, no reading needed (every game has
animated "how to play" pictures), three levels per game (Easy, Medium, Hard) and stars at the end.

**Privacy:** the app has no internet permission, so Android blocks it from sending anything.
The camera picture is used live and never saved or uploaded. The body-tracking models are inside
the app, so everything works offline.

## The games
Menu pages hold four games each. Players = how many can play at once.

| Game | Players | You |
|---|---|---|
| Fruit Splash | 1-2 | Swipe your hands through flying fruit. Combo bonuses on Medium and Hard. |
| Sky Glider | 1-2 | Fly a little plane with your body and collect things on the way. Pick your plane first. |
| Animal Dance Party | 1-2 | Dance along with the animals. |
| Jungle Dash | 1-2 | Run through the jungle and jump over what is in the way. |
| Bowling | 1-4 | Swing your arm to roll the ball. Difficulty and lane choice in the menu. |
| Bubble Burst | 1-2 | Pop bubbles with your hands (your wrists are little fish). Colours match hands on Medium and Hard; spiky ones cost points. |
| Turbo Trucks | 1-2 | A 3D truck race. Steer with an imaginary wheel or by leaning, jump, brake, collect coins and earn nitro. Several themed tracks (desert, city, rockies, space, meadow), driven both ways. |
| Gone Fishing | 1 | A calm 3D adventure on a real-terrain lake: sail the boat, find fish spots from clues, choose tackle, cast, wiggle and reel. |
| Keep It Afloat | 1 | A boat tosses treasure into the sea. Touch it with your hands so it does not sink: points come from time afloat. Things that hit the sand cost points and a crab sweeps them away; whirlpools pull things in for a bonus. 1, 2 or 3 things at once by level. |

## Install on Fire TV or Google TV
Downloader link (built automatically on every change to `main`):

https://github.com/anggaimam/wiggleplay/releases/latest/download/wiggleplay.apk

- Open Wiggle Play and choose **Allow** for the camera, then stand back 2-3 m so your whole body is in view.
- Close other apps that use the camera (Zoom, for example).
- Tested on Fire TV Omni (2021) and a Google TV projector, both with a USB webcam.
- Updates install over the old version. Releases are named `build-N`; the `stable` branches are known good builds to roll back to.

## Remote control
Every menu works with the remote: arrows move, OK or Play/Pause selects, Back goes back, Menu opens settings.
Inside games the body does the playing; a few games also take the arrows (Turbo Trucks, Gone Fishing, Bowling).
Rewind and Fast-forward are never needed.

Hidden helpers for the grown-ups:
- **Settings** (gear button, or both hands up for 3 s): hold time, pointer mode, light boost, speed meter.
- **Speed meter:** hold Left in the menus (or turn it on in Settings) to see fps and memory.
- **Test mode** (hold Menu): a fake test body controlled by keyboard or remote, for trying games with nobody in front of the camera.
- **Debug view** (hold OK): the raw camera and tracking screen.

## For developers
- Native Android, Java 17, `minSdk 24`, ABIs `armeabi-v7a` and `arm64-v8a`, package `com.wiggleplay.app`.
- Everything is drawn in code (Canvas, plus OpenGL for the 3D games) and all sound is synthesised, so the APK stays small.
- `games/<name>/` holds one game each (`*Logic` plain Java with JUnit tests, `*Art`, `*Rules`, `*Scene`); `GameRegistry` lists them. Shared pieces: `core/` (scene loop, sprite cache), `pose/` (camera and tracking), `input/` (gesture detectors), `ui/` (menus, theme), `audio/`.
- Android cannot be built on the author's machines: GitHub Actions builds the APK, runs the unit tests and publishes release `build-N`.
- Screenshots of every screen are drawn off-screen on CI and published to the `screenshots` branch (see `docs/SCREENSHOTS.md`).
- Notes and measurements: `docs/`. Asset licences: `CREDITS.md` and `LICENSES/`.
- The app's signing key lives only in GitHub's private build cache, so updates install over each other; if that cache ever expires, uninstall the app once and reinstall.
