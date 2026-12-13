# Experimental Nether torus for Minecraft 1.20.1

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

The Fabric and Forge builds each passed the 30 focused geometry,
torus and structure cases. Only the loader named below ran this native
railway and structure check.

Forge 47.4.28 with Create 6.0.8. Native runtime SHA-256
`a2ebcc8f6dfdceacd3a0b0d1d5c7879b64807ce97853a2142492d80be53e716d`.
Nether size 2048 × 1024.
Local runs txcorner16, tzcorner16, tx16, tz15, structures17 under `.codex-tmp/create-long/<tag>`. These used muted integrated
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
In tx16 a rectangular part of the distant roof is absent under the bridge in detached-camera frames 320, 400 and 480. The 64 saved chunks covering X [-64, 63] and Z [-32, 95] contain all 16,384 bedrock blocks at Y 127. The follow-up below addresses the recorded gap.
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
eight-chunk reference radius, the one fully generated opposite-side chunk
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

This replaces the failed one-shot promotion retry. The initial instrumented
repair showed 45/45 sampled holders ticking. On the ticket-only Forge JAR (02e8446e before the renderer change) the
westbound 1280 × 720 frames 320, 400 and 480 had zero exact background
pixels in the 250 × 35 patch at (400, 669), down from 75.7% in each old
frame. Both loader builds passed 31 focused Java cases each.
The table reports actual displayed-frame intervals during the service
fixture including screenshots, capped at 60 FPS. The older 1.20.1 train
trace used tick samples and cannot establish a frame-time change.

| Run | JAR SHA-256 | Frames | P95 ms | P99 ms | Maximum ms | Over 50 ms |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| `tx23` | `99a5e51036e507f45d6d409f4d92cee8148a00e5d74ae264bd9b41dc5d496f60` | 3683 | 17.4864 | 18.4991 | 37.1189 | 0 |
| `tzcorner23` | `99a5e51036e507f45d6d409f4d92cee8148a00e5d74ae264bd9b41dc5d496f60` | 3697 | 17.4053 | 17.7301 | 34.0872 | 0 |
| `txcornerfabric23` | `78a729f2bdc1cd669196fdb3a593d0f6a47b805edda7eac12c7fe8d048bad563` | 3691 | 17.4226 | 17.8897 | 42.0846 | 0 |
| `tripfabric23` | `78a729f2bdc1cd669196fdb3a593d0f6a47b805edda7eac12c7fe8d048bad563` | — | — | — | — | — |

Runs are in `.codex-tmp/create-long/<tag>`.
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

### Alternate renderers

The vanilla detached-camera check already used the active terrain geometry.
The optional renderer used it for the shader, but still tested faces, flat
occlusion and the viewport against the Overworld only. These three existing
adapters now follow the same dimension rule as the shader. Atlas readiness
still belongs to the Overworld. Only SodiumFaceVisibilityMixin,
SodiumOcclusionMixin and SodiumViewportMixin changed in the JARs compared
with the first repaired pair (Forge 02e8446e and Fabric 39b4b41c).
No changes to Create runtime logic were required.

Ticket-only Forge tx22 completed 32 bogey crossings on 3,680 frames,
17.51 ms at P95, maximum 39.32 ms. Bare Forge trip22 completed portal
contact in 93 and 82 ticks and persisted reciprocal frame links. These
are previous-build controls. The table above covers the revised packages.

Fabric 0.17.2 with API 0.92.12 and Sodium 0.5.12-beta.2 ran the tripfabric23
control on the revised JAR. Only level.dat was copied into a fresh
save directory, without a marker, RingWorld data, or any region files.
The opt-in JVM setting created the torus marker. The saved frame links
were inspected directly in both dimensions.

The Z junction used NeoForge 47.1.106, Create 6.0.8 and Embeddium 0.3.31.
The X junction used Fabric 0.17.2 and Create 6.0.8.1 build 1744.

## Two-client diagonal rail crossings

On 14 December 2026 two muted Windows game processes connected over
loopback to an integrated server on Forge 47.4.28 with Create 6.0.8.
The disposable Nether was 2048 by 1024 blocks.
The mounted player's camera followed the train. A second player viewed
the intersection from the opposite side.

| Test | Diagonal | View distance | Test JAR SHA-256 |
| --- | --- | --- | --- |
| db01 | X = Z | 8 | `18680fb8a9b5991d3b33315678067a3a931600b8469df85ac990084bcb1de3a2` |
| db02 | X = −Z | 10 | `8dd8e33c24d74c36f0169e7e835830b4d4055183ac33ae988d28504984a41233` |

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
distant East Terminal during db01. It regained it before returning. Check the first and last
bogeys and the approach curves in addition to the midpoint screenshots.
The saves each contained one train and 19 graph nodes, with no out-of-range
node or persisted Nether chunk coordinates.

The native accelerated rail was already aligned on this client. No
runtime changes were needed. The first client pair saved the world and
finished its route. The test launcher closed the observer at the disconnect
screen after the host exited. The mirrored test includes a fixture-only
disconnect callback and both processes exited normally.

The test archives used separate opt-in fixture code for connection,
placement and capture. The distributable archives exclude those changes.
The local diagonal-review folder retains the two client views, per-run
JSON records, test-only diffs and archive comparison. This exercise covers
local multiplayer on the listed loader. Internet latency, dedicated servers
and routing through a diagonal turnout remain outside this check.
