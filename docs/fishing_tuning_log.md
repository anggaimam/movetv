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
| | | | | | | | |

## Changes
Each change as `old -> new, reason, evidence`. Never lower a detector threshold below the F-02 gate values without sending the data to the architect.

| Constant | old -> new | Reason | Evidence |
|---|---|---|---|
| | | | |

## Build notes (2026-12-05)
- Since F-14: random start each round; all 24 spots always planned; distance finder (pin and arrow) only within 250 m on all levels, so first-spot time now depends on the random start. Measure it from `firstSpot` in the log before tuning clue distances.
- Pointer: the left wrist points (ring on the wrist, the triangle sits right above the ring); the right wrist cranks.
