# F-06 world speed test (Fire TV Omni) - final run

Photo: fishing_world_speedtest_final.jpg. Build 0cf0129 (lite water on all rings, wake/splash as decal quads).

| viewpoint | High min/avg | Low min/avg |
|---|---|---|
| 1 start | 44 / 51 | 56 / 59 |
| 2 along the shore | 34 / 51 | 59 / 60 |
| 3 over the townsite | 47 / 56 | 49 / 58 |
| 4 over the hotel | 58 / 59 | 58 / 59 |
| 5 high over the lake | 44 / 58 | 47 / 57 |
| 6 low over the water | 54 / 59 | 52 / 59 |
| 7 over the far ring | 58 / 59 | 59 / 59 |
| 8 back at the start | 56 / 59 | 59 / 59 |

World load 270 ms; first image 4084 ms (cold start; earlier runs 2.7-3.1 s); native heap 54 MB (Low run).

Gate result: Low passes (>= 45 everywhere). High does NOT meet the written gate: min below 45 at start (44), shore (34), high over the lake (44); avg below 55 at start and shore (51). First image is over 2.5 s.
Decision: The owner accepted this as passed ("Consider it passed. Let's move on.") - a waiver by the owner, not a gate pass.

## Run 2 (build 5a17ef0: baked ground texture 2048, cached; photo fishing_world_speedtest_run2.jpg)

| viewpoint | High min/avg | Low min/avg |
|---|---|---|
| 1 start | 55 / 59 | 55 / 59 |
| 2 along the shore | 56 / 59 | 56 / 59 |
| 3 over the townsite | 47 / 58 | 56 / 59 |
| 4 over the hotel | 55 / 59 | 56 / 59 |
| 5 high over the lake | 55 / 59 | 58 / 59 |
| 6 low over the water | 54 / 59 | 56 / 59 |
| 7 over the far ring | 59 / 60 | 55 / 59 |
| 8 back at the start | 53 / 59 | 56 / 59 |

Native heap 56 MB. The first run after install baked the texture (first image 13183 ms, High dipped to 29-39 min while baking); later runs load it from the cache. "First image 54 ms" is a warm in-process number, not a cold start: cold start with the cache is not measured yet.
Gate: Low passes; High avg >= 58 everywhere, min below 55 at viewpoints 3 (47), 6 (54), 8 (53).
