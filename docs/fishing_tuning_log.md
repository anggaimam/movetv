# Gone Fishing tuning log (F-15)

## How to collect a play log
1. Settings (gear button, or both hands up for 3 s) -> **Fishing log** -> On.
2. Play a full round. The log is appended to `fishing_log.txt` in the app's files folder
   (`/sdcard/Android/data/com.wiggleplay.app/files/fishing_log.txt`; `adb pull` it, or send the file by any means).
3. Each round is one block: `ROUND <level> start x,z`, then one line per event with the seconds into the round
   (`spot`, `tackle`, `cast`, `bite`, `toosoon`, `nopull`, `hooked`, `fight end ... on-zone N%`, `snap`, `escape`, `catch`),
   then a `SUMMARY` line (catches, snaps, escapes, no-pulls, too-soon pulls, casts, spots, first spot time, score, stars).

## Targets (per 180 s round)
| Level | Player | Catches | Other |
|---|---|---|---|
| Easy | 5 year old | 4 to 6 | first spot found within 25 s |
| Medium | 7 to 8 year old | 3 to 5 | at most one snap for a child who tries |
| Hard | 9 to 10 year old, adults | 2 to 4 | |

Stars: 1 star for a 2-fish round, 2 stars in the target range, 3 stars for the top 15% of the logs.

## Sessions
| Date | Level | Player | Catches | Snaps | First spot (s) | Stars | Notes |
|---|---|---|---|---|---|---|---|
| 2026-12-13 | Easy | owner | 10 in 530 s (3.4 per 180 s) | 0 | 12 | 3 | 5 spots, 40 to 80 s of sailing between spots; fights 7 to 36 s, all on-zone 100% |
| 2026-12-13 | Medium | owner | 6 in 524 s (2.1 per 180 s) | 0 | 12 | 3 | 2 stall escapes (on-zone 88 to 91%); spots 10 and 11 held only perch and carp and the Plug / Spoon match nothing there, so no bites (not a bug: the lure rule) |
| 2026-12-13 | Hard | owner | 7 in 487 s (2.6 per 180 s) | 7 | 9 | 1 | all 7 snaps came 2.7 s after the hook with 0% on-zone (aim hand not up yet); 7 stall escapes with on-zone 82 to 99%; 4 no-pulls |

## Changes
Each change as `old -> new, reason, evidence`. Never lower a detector threshold below the F-02 gate values without sending the data to the architect.

| Constant | old -> new | Reason | Evidence |
|---|---|---|---|
| FightModel start grace | none -> 2.5 s | On Hard every one of 7 snaps was 2.7 s after the hook with 0% on-zone: the child had not raised the pointing hand yet, so the line snapped before the fight began. | Hard log 2026-12-13: 7 of 21 hooks. Medium 0 snaps. The grace ends the moment the aim first meets the fish. |
| Fish log | fight end line gets `cranks N/M` | Seven Hard stall escapes had on-zone 82 to 99%, so the aim was fine and the crank was the problem; the log could not say how many cranks were seen. | Next session will show whether the crank is missed or just slow. |

## Open from the 2026-12-13 log
- Easy and Medium are below the catch target per 180 s because of sailing time between spots (40 to 80 s on Easy). Not changed: waiting for a kid session before touching cruise speed or spot count.
- Hard stall escapes: wait for the `cranks N/M` figures before touching `cyclesNeeded` or the stall times.

## Build notes (2026-12-05)
- Since F-14: random start each round; all 24 spots always planned; distance finder (pin and arrow) only within 250 m on all levels, so first-spot time now depends on the random start. Measure it from `firstSpot` in the log before tuning clue distances.
- Pointer: the left wrist points (ring on the wrist, the triangle sits right above the ring); the right wrist cranks.
