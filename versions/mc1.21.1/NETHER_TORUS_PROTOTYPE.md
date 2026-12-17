# Experimental Nether torus for Minecraft 1.21.1

## Activation and ownership

This backport follows Main Build's 26.4 prototype in docs/NETHER_TORUS_PROTOTYPE.md
as reviewed on 14 December 2026. Use a disposable new world and matching
experimental JARs throughout. Add `-Dringworld.netherTorus=true` to the JVM
creating the world. The server writes `ringworld-torus-v1` when creating new
Overworld settings if there are no existing Nether regions. Subsequent
loads use that marker. Unmarked saves keep the ordinary Nether. Do not
add the marker to old worlds or remove it from test worlds. Keep portal
links and both dimensions together. Do not reopen with older builds.

The Nether owns one canonical X interval [0, C) and one canonical Z
interval [0, W). C is the saved Overworld circumference, W is eight
times its width. Presentation coordinates can go beyond either edge.
The Overworld retains its finite Z band. The End remains unwrapped.
A torus settings message carries a trailing opt-in flag. The Nether
uses local terrain curvature and no Atlas. Both bedrock layers remain.
Overworld +X maps to Nether +Z and Overworld +Z maps toward decreasing
Nether X. Frame links persist in dimension data.

## Controlled Windows evidence

The Fabric and NeoForge builds each passed the 30 focused geometry,
torus and structure cases. Only the loader named below ran this native
railway and structure check.

NeoForge 21.1.239 with Create 6.0.10. Native runtime SHA-256
`439842eced4e0672340214d1517714e39a593009acff19f90f654ef7ea075d43`.
Nether size 2048 × 3328.
Local runs txcorner16, tzcorner16, tx16, tz16, structures16 under `dist/qualification/train-dec12-<tag>/game`. These used muted integrated
clients and independent marked test copies without existing Nether
regions. The later checks below cover marker creation and portal travel.

The opt-in train gameplay and timetable fixtures use
`ringworld.torusTrain=true`, `ringworld.torusZ` for the travel axis and
`ringworld.torusLane` set to 48 for the isolated seam or 0 for the
perpendicular crossing at (0, 148, 0). Use only disposable test saves.
Each route runs independently above the roof with four cars and a rider.
Each of the eight bogeys crossed twice in each direction per route.
Five arrivals and through waypoints completed. Region headers and
create_tracks.dat contained no out-of-range chunk owners or rail nodes.
Each world saved one train. Screenshots were inspected on both legs.

This exercises straight travel through an orthogonal crossing. It does
not certify diagonal tracks, turns between axes, or multiplayer.

The opt-in `ringworld.torusStructures` fixture uses a disposable world
named `Disposable Torus Railway`. It generates native starts, bypassing
biome eligibility, centres pieces over the seam intersection at four
heights and places into the four adjacent chunks. Fortress (88 pieces),
bastion (164), ruined portal (1) and fossil (1) each acquired four
references and changed all four quadrants. The bastion overlaps the
fortress in the images. Saved palettes at Y 143 contain 460 Nether brick
blocks, with 32 adjacent brick pairs across X and 25 across Z. The
client and saved quadrants contain 1, 2, 3 and 9 fossil blocks.
Separately, a natural fortress crossed Z in txcorner16. Within the
eight-chunk reference radius, all eight fully generated opposite-side chunks
intersecting its pieces referenced its original start and
contained Nether brick blocks inside those piece bounds.
This is a corner placement sample. Natural frequency, full outlying
pieces, all variants and third-party structure generators are unverified.

## Correcting seam ticket withdrawal, 14 December 2026

Minecraft can recalculate a neighbour immediately on ticket removal, after
the distance manager update has returned. In the 1.20.1 trace all four
tracker types did so at periodic boundaries. The previous thread-local
context alone then gave flat neighbours. Each tracker now retains only
the immutable geometry of its owning dimension after first propagation.
Nested nonperiodic manager updates mask the enclosing geometry.
There are no forced loads, mod checks or changes to shader depth or fog.

The original 1.21.1 westbound view already showed a continuous roof. The
same graph issue was present in the shared code. Both loader builds passed 31 focused Java cases each.
The table reports actual displayed-frame intervals during the service
fixture including screenshots, capped at 60 FPS. The older 1.20.1 train
trace used tick samples and cannot establish a frame-time change.

| Run | JAR SHA-256 | Frames | P95 ms | P99 ms | Maximum ms | Over 50 ms |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| `tx23` | `1710a1dc214d07dac14816fd6090503f8b78f22f1ca7aa0ed8091539e180ff9a` | 3696 | 20.1242 | 25.2089 | 87.8258 | 1 |
| `tzcorner23` | `1710a1dc214d07dac14816fd6090503f8b78f22f1ca7aa0ed8091539e180ff9a` | 3694 | 21.0085 | 25.9811 | 52.1709 | 1 |
| `txwide23` | `1710a1dc214d07dac14816fd6090503f8b78f22f1ca7aa0ed8091539e180ff9a` | 3689 | 21.4576 | 27.0174 | 53.9084 | 1 |
| `tripfabric23` | `53b847e1d60132bde761c7b8baf553775ba5399414264d2ebd89d9e47e8e8b34` | — | — | — | — | — |

Runs are in `dist/qualification/train-dec12-<tag>/game`.
The experimental test saves were independent and muted. For the railway
fixture each listed route checks five arrivals, waypoints, 32 per-bogey
crossings, a single train and canonical saved chunk and rail ownership.
The `trip` controls used no Create. With the opt-in flag
`-Dringworld.torusTransferTest=true` in the disposable integrated world
named `Disposable Torus Railway`, they exercised actual Survival portal
contact in both directions and a Creative walk diagonally across both
axes and back. The two dimension files persisted inverse portal links.
The test writes platforms and portal frames. Never use a personal save.
The diagonal walk does not establish support for diagonal train tracks.
The previous world generation evidence retains its original hashes.

### Detached observers

The terrain graph now also refreshes when the player's view area moves under
a stationary camera in a periodic Nether. The only archive difference from
the ticket-only pair (NeoForge 219d1346 and Fabric b3b04b92) is
`DetachedCameraVisibilityMixin.class`. Previously, the far end of the
viaduct could stay absent through the full final leg. The old and corrected
camera controls are tx22 and tx23. At frame 3280 the track is continuous
on the new build and the exact background colour covers 0% of the bottom
40 rows, down from 20%. The player still defines streaming range. The
first two sampled frames after a jump to the distant terminal at eight
chunks cannot show the entire route while the train is at the other end.
The terminal is about 162 blocks from the rider at that point.

A separate ticket-only control trip22 on NeoForge completed portal contact
in 82 and 81 ticks. Its saved links were reciprocal. No Create-specific
runtime logic changed in this follow-up.

Fabric 0.16.14 with API 0.116.15 ran the tripfabric23
control on the revised JAR. Only level.dat was copied into a fresh
save directory, without a marker, RingWorld data, or any region files.
The opt-in JVM setting created the torus marker. The saved frame links
were inspected directly in both dimensions.

With view distance 12 (txwide23), the gap was absent in all 11 final-leg
captures using the same camera. No player view distance is overridden by
the fix. Each final 1.21.1 service run recorded one frame above 50 ms.
The widest run had no individual JVM safepoint over 35.49 ms throughout
the process. The frame maxima cannot be attributed to a specific cause
from those aggregate observations. The separate cold world setup included
a server catch-up warning, outside the moving service timings.

## Two-client diagonal rail crossings

On 14 December 2026 two muted Windows game processes connected over
loopback to an integrated server on NeoForge 21.1.239 with Create 6.0.10.
The disposable Nether was 2048 by 3328 blocks.
The mounted player's camera followed the train. A second player viewed
the intersection from the opposite side.

| Test | Diagonal | View distance | Test JAR SHA-256 |
| --- | --- | --- | --- |
| da08 | X = Z | 8 | `29c195fd4a3687985a0c6c6a71a3956181bda2bb1f34f60340aedd9d7490b6f6` |
| da07 | X = −Z | 10 | `7f3c1e859a50b346a5d8f086281a2755635efb3a8c289887ffdd806cec56913a` |

Each line uses a straight 45-degree track through the origin and real
Create Bezier connections at both ends. For the negative slope, block Z
is −X−1 so the block centers lie on X = −Z. Assemble the 647-block
locomotive, tender and two coaches on the west straight at Y=148.
Use the schedule East Terminal, West Terminal, Seam Exchange, East Terminal,
West Terminal. Verify three through movements at Seam Exchange as well.

Across eight passes, all 64 bogey events changed both coordinate signs
on the same server tick per bogey, with no split-axis transition. Both
clients retained the four carriage IDs at every crossing. With an eight-chunk
view, the trackside client briefly stopped tracking the locomotive at the
distant East Terminal during the da02 baseline. It regained it before returning. Check the first and last
bogeys and the approach curves in addition to the midpoint screenshots.
The saves each contained one train and 19 graph nodes, with no out-of-range
node or persisted Nether chunk coordinates.

The stock renderer displaced curved approach rails in the rider's view.
The individual pieces were using cylindrical coordinates and the visual's
parent applied a second bend. The per-instance path now projects the nearest
image of each anchor with the active nearby or toroidal mapping. Its parent
stays at identity through the general self-projected visual contract. The
owner still handles replacement and deletion. This does not change train
movement, the graph or the player's render distance.

The initial correction alone (da04) still left the far curve floating. The
first complete correction (da06) lost the observer view during the repeat
when the player looked down and fell off the pad. Both final runs used a
fixed trackside camera clear of the player model. The first fixed-camera
trial (da05) was obscured by the observer model. These earlier runs are excluded from the count.

The test archives used separate opt-in fixture code for connection,
placement and capture. The distributable archives exclude those changes.
The local diagonal-review folder retains the two client views, per-run
JSON records, test-only diffs and archive comparison. This exercise covers
local multiplayer on the listed loader. Internet latency, dedicated servers
and routing through a diagonal turnout remain outside this check.
