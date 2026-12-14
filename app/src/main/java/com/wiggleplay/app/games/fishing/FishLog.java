package com.wiggleplay.app.games.fishing;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Locale;

/**
 * F-15: the play log of Gone Fishing (plain Java, no Android, so it is tested on the desk). While it is switched on in the settings it
 * keeps one line per event of a round (spot found, tackle, cast power and aim, bite window result, fight on-zone share, snaps, escapes,
 * catches) and a summary at the end, and appends the round to a text file the builder can send. Nothing is kept or written while it is off.
 */
public final class FishLog {
    private final StringBuilder round = new StringBuilder(2048);
    private boolean on, open;
    private float t, fightT, fightOn;
    private int catches, snaps, escapes, noPull, tooSoon, casts, spots;
    private String level = "";
    private float firstSpotT = -1f;

    /** @param enabled true to record (the settings switch) */
    public void setEnabled(boolean enabled) {
        on = enabled;
        if (!on) open = false;
    }

    /** @return true while recording */
    public boolean enabled() {
        return on;
    }

    /**
     * Starts a round's record.
     * @param level "Easy", "Medium" or "Hard"
     * @param startX start east, m
     * @param startZ start south, m
     */
    public void beginRound(String level, float startX, float startZ) {
        round.setLength(0);
        t = fightT = fightOn = 0f;
        catches = snaps = escapes = noPull = tooSoon = casts = spots = 0;
        firstSpotT = -1f;
        this.level = level;
        open = on;
        if (!open) return;
        line(String.format(Locale.US, "ROUND %s start %.0f,%.0f", level, startX, startZ));
    }

    /** @param dt seconds of round play passed (call while the round clock runs) */
    public void tick(float dt) {
        if (open) t += dt;
    }

    /**
     * One more moment of a fight.
     * @param dt seconds
     * @param onZone true while the aim is inside the green zone
     */
    public void fightTick(float dt, boolean onZone) {
        if (!open) return;
        fightT += dt;
        if (onZone) fightOn += dt;
    }

    /**
     * Writes an event line.
     * @param what the event name
     * @param detail extra text (may be empty)
     */
    public void event(String what, String detail) {
        if (!open) return;
        if ("spot".equals(what)) {
            spots++;
            if (firstSpotT < 0f) firstSpotT = t;
        } else if ("cast".equals(what)) casts++;
        else if ("catch".equals(what)) catches++;
        else if ("snap".equals(what)) snaps++;
        else if ("escape".equals(what)) escapes++;
        else if ("nopull".equals(what)) noPull++;
        else if ("toosoon".equals(what)) tooSoon++;
        line(detail == null || detail.isEmpty() ? what : what + " " + detail);
    }

    /** Closes the fight on-zone figure for the fight that just ended and writes it. */
    public void endFight(String how) { endFight(how, -1, -1); }

    /** As {@link #endFight(String)} with the cranks counted and needed (-1 = unknown). */
    public void endFight(String how, int cycles, int needed) {
        if (!open || fightT <= 0f) return;
        float pct = fightT > 0f ? 100f * fightOn / fightT : 0f;
        line(String.format(Locale.US, "fight end %s %.1fs on-zone %.0f%%", how, fightT, pct) + (cycles >= 0 ? " cranks " + cycles + "/" + needed : ""));
        fightT = fightOn = 0f;
    }

    /**
     * Ends the round and appends it to the file.
     * @param score the round score
     * @param stars the stars
     * @param dir the folder for fishing_log.txt (may be null: nothing is written)
     * @return the summary line (empty when off)
     */
    public String endRound(int score, int stars, File dir) {
        if (!open) return "";
        String sum = String.format(Locale.US, "SUMMARY %s catches %d snaps %d escapes %d nopull %d toosoon %d casts %d spots %d firstSpot %.0fs score %d stars %d time %.0fs",
                level, catches, snaps, escapes, noPull, tooSoon, casts, spots, firstSpotT, score, stars, t);
        line(sum);
        open = false;
        if (dir != null) {
            try (FileWriter w = new FileWriter(new File(dir, "fishing_log.txt"), true)) {
                w.write(round.toString());
                w.write("\n");
            } catch (IOException e) {
                // a log that cannot be written is not worth stopping the game for
            }
        }
        return sum;
    }

    /** @return the record of the current or last round */
    public String text() {
        return round.toString();
    }

    private void line(String s) {
        round.append(String.format(Locale.US, "%6.1f ", t)).append(s).append('\n');
    }
}
