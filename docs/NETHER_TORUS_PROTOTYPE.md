# Nether torus for RingWorld 1.6

All supported 26.x versions on Fabric and NeoForge use the same torus
topology. Install matching RingWorld builds on both sides of a connection.

## World ownership

**Nether torus** defaults to **On** for new RingWorld worlds. Change it in
the Terrain tab or the World generation screen before creating a world.
On a dedicated server, set `netherTorus=false` in `config/ringworld.properties`
before the first start for an ordinary Nether. A launch override of
`-Dringworld.netherTorus=true` or `false` locks the control without changing
the saved preference. Neither setting changes an existing world.

Creating new RingWorld settings with this option enabled writes a
world-local `ringworld-torus-v1` file containing `torus-v1` only if the
Nether region, entities and POI stores are empty. Existing saves without
that marker keep the ordinary Nether, even if nobody has visited it.
Saves marked by the original 26.4 prototype retain their topology. An
invalid marker or one without its RingWorld settings stops loading.
Restore a consistent backup before retrying. Always preserve the marker,
both dimensions and their portal links together when copying a save.

New tori with structure generation enabled also store a
`ringworld-fortress-v1` marker beside the torus marker. Preserve both.
An older save without this extra marker keeps its original structure
placement. Existing chunks and player changes are never repaired on load.

For the standard Nether, RingWorld reserves one of Minecraft's normal
Nether complex sites for a fortress with a blaze spawner. It prefers a
fortress that already has a spawner room. If the surveyed sites would all
produce bastions or lack a throne room, only one site changes. The room
generates with the rest of the fortress when its chunks are first explored.
This works independently of Increased Structures. Disabling structures or
using custom structure sets or biome restrictions can prevent the guarantee.

The Overworld's saved circumference C is also the Nether X period. The
Nether Z period W is eight times the Overworld width. Each axis uses
one canonical interval starting at zero. Client chunks and player positions
stay on the nearest continuous image. F3 displays the canonical coordinates.
The normal bedrock floor and roof remain in place.

## Portals

| Preset | Overworld | Nether | Overworld circuits per Nether Z lap |
| --- | --- | --- | --- |
| Small | 2,048 × 128 | 2,048 × 1,024 | 4 |
| Medium | 16,384 × 256 | 16,384 × 2,048 | 1 |
| Large | 32,768 × 512 | 32,768 × 4,096 | 1 |

A positive step along Overworld X maps to positive Nether Z. Each eight
Overworld blocks advance the destination by one Nether block on the
presets. Custom sizes use the nearest positive whole number of circuits.
Overworld Z maps in the negative Nether X direction around C/2. Off this
corridor the return mapping reflects into the Overworld band. Normal portal
placement adjusts candidate locations, including safe Overworld rim clearance.

Each dimension remembers the most recently used exit for each portal frame
in `ringworld:torus_portals`. The frame's minimum corner is its key.
Valid stored destinations take priority over coordinate search. Breaking a
destination allows a new lookup. Multiple portals sharing one exit can
change the reverse link.

## Rendering and limits

Only loaded terrain is rendered in the Nether. Local curvature approximates
the two principal curvatures of a torus, with a six-block flat area around
the camera. Ordinary Nether fog limits the visible distance. The roof has
the same policy. There is no Nether Atlas, distant mesh or centre crossing.
The Overworld keeps its Atlas and axis flight.

Terrain sampling blends periodic images near both boundaries, including
the four-way corner. New structure pieces keep their original coordinates
while the placement window follows them across the seam. References use
canonical chunk keys and the normal eight-chunk limit measured across both
periods. Existing generated chunks are left as saved, including any pieces
omitted by the prototype. Pathfinding goals and third-party features can
still depend on absolute coordinates. The historical checks below describe
the original 26.4 implementation and their specific test conditions.
Overworld centre flight also works in multiplayer when both peers support
the [axis-flight protocol](AXIS_FLIGHT.md).

## 1.6 regression checks

The 26.x unit suites cover both periodic axes, noise sampling, portal
routing, landing height, marker validation and storage guards. The menu
fixture starts without a `netherTorus` property, checks the default, clicks
the toggle in both creation interfaces and verifies draft, Apply and
Cancel behaviour. Its final disposable bootstrap configuration must retain
`netherTorus=false`.

Dedicated Fabric checks on 26.1, 26.2, 26.3 and 26.4 used seed 297 with a
2,048 by 128 Overworld. They read the same test block through nine periodic
images, exercised Minecraft's portal destination routine with an armour
stand, saved, then reopened a copy with the creation preference inverted.
The source at (0, 125, 0) led to (1023, 96, 0) and returned to
(0.5, 125, 0.5). Both frame maps persisted. Stopped region, entity and
POI headers contained no out-of-range Nether chunks.

For a structure regression, use a fresh 2,048 by 128 ring with seed
`-2162056627494116761` and inspect Nether fortress start chunk (66, 2).
Compute the expected reference locations from the generated box. Its size
can vary with generation order. Check that the part below Z=0 places
Nether bricks at the far side of the torus and that both structure and
piece queries identify them. Force the inspected chunks to save, reopen
with the creation preference off and repeat the queries and disk check.

The 26.4 Fabric control without this fix kept 49 of 56 references and
placed no bricks in the wrapped pieces. The corrected run kept 156 of
156 references, including 48 across the seam. All 1,142 sampled bricks
passed both queries before and after restart. A separate copy of chunk
(66, 63) with two extra reference keys rejected (66, 66) as noncanonical
and (66, 8) at a wrapped distance of nine chunks. Both produced the
expected vanilla warnings and all valid keys survived the next save.

On 26.4 the older prototype created a frame at Y118. The 1.6 server
preserved that exact link on both upgrade checks. An unmarked 1.5 save
retained its ordinary Nether and a test block after the same upgrade.
An explicit opt-out on 26.1 also survived restarting with the option on.

A separate 26.4 Fabric server with two Survival clients completed eight
portal transfers including a server restart. All three linked pairs
survived. These focused checks cover the tested Fabric installations.
Full release qualification and native NeoForge checks are separate.

## Hand check

Enter the Nether through a portal. In Spectator mode run
`/tp @s 5.5 133 5.5 135 18` and fly straight forward. Both canonical
coordinates should roll from zero to the high end of their respective
ranges while the bedrock stays continuous. Return through the original
portal and repeat after saving and reopening.

## Local development check

The Windows NeoForge 26.4 run used Java 25 and a muted development client.
The small-world probe started from copied seed metadata without dimension
data, player files or a topology marker. It generated fresh chunks, invoked
the game's portal destination and transition routines, checked the Nether
had no Overworld rendering state, and flew a Spectator across both seams
at once. It verified the bedrock seal at Y 0 and 127 in a 17 by 17 area,
a shared gold block across both aliases, and block and fluid tick queue
ownership for (-1, 131, -1) at (2047, 131, 1023). A second launch verified
the stored portal pair and block before flying the reverse course. Both
returned to the original Overworld portal and saved normally.

These earlier flight probes did not cover the Survival portal delay or every block and mob
interaction. All three preset mappings have mathematical tests. The native
flights used Small. All 573 NeoForge unit cases and 20 version source checks
passed. The candidate JAR was checked against the compiled classes and
resources. The development client's test driver was supplied separately.

## Dedicated portal check, 13 December 2026

The server announces its active Nether topology in a separate
`nether_topology_v1` message after the immutable settings. The client
derives both periods from those settings and clears the result with the
session. This also handles a login directly into the Nether. Realm
selection stays separate from the Overworld Atlas. An exact loaded, lit
portal inside the border and safe Overworld band can skip the wider POI
search. Missing or invalid exits still use the normal search.

The local torus.2 NeoForge check used a dedicated loopback server and two
separate clients in Survival on Peaceful difficulty. The test supplied three
X-oriented Overworld frames on natural ground and staged players beside them.
Movement controls drove entry and exit. Minecraft chose and built all Nether
destinations without prepared terrain. Both players used one shared portal
and returned, entered two separate portals concurrently, logged out in the
Nether and returned to their own frames after a complete server restart.
Every crossing took 80 server ticks. Both clients saw each other on the
shared route. All three links survived. The server checked live portal
blocks, collision, lava, fire, egress, health and cooldown.

An earlier combined departure assertion failed once after both clients
reported arrival. That log did not isolate the condition. The revised
driver checks safety immediately, records ground and cooldown separately
and waits a bounded time for the server and both clients to settle. It
keeps the normal portal delay. The optimized JAR passed eight dedicated
crossings. A simultaneous cold return still caused a server lag warning.
The development test is limited to one Small seed, two local clients and
the NeoForge driver. It does not cover every terrain hazard or qualify
Fabric or public servers.

## Transfer and lava fixes, 13 December 2026

On a cold simultaneous return, two players arrived in the Overworld with
the cached supporting block from their Nether portal. Movement looked up
that old position in the destination dimension, synchronously requesting
distant chunks. The transfer hook clears only this cached block when
switching between the Overworld and the enabled torus. It preserves
movement, portal timers and the grounded flag. A driver observation of
the original build showed the stale support for both players. After the
fix, both players arrived with an empty support reference in both directions.

A longer wait at a generated Nether fortress exit exposed a pending lava
fall. Four saved lava updates were still queued, including one at
(1054, 74, 71). The player died after lava reached (1040, 57, 76).
The torus.4 placement filter checks loaded chunks for scheduled lava at
or above the candidate floor within 18 horizontal blocks of either portal
column. It handles wrapped positions and covers saved ticks before unpack
as well as running queues. It reads snapshots on the server thread and
discards them after placement. This is a conservative rejection heuristic.
It cannot predict all paths, later player changes or unloaded fluids.
Existing frames and vanilla fallback construction remain unchanged.

On an isolated copy without player files, the test removed the old exit
and restored the Nether brick floor. The filter rejected the previous
site with its four fluid updates still pending. Both clients walked through
their original Overworld frames and remained safe for 280 ticks before
walking back. The replacement opened at (1033, 85, 89). After shutdown
the original landing contained lava and the new landing was clear above
crimson nylium. These four crossings are separate from fresh creation.

A second test found a partial placement on a giant fungus at
(1009, 91, 1008). The first column had a wall on one side and no floor
under the other. The final placement check requires two clear blocks
above a full, non-magma step at each side of each portal column.
On a copy of the exact terrain the server rejected the former site and
created a frame at (1025, 56, 9) with four usable steps. This was a
direct server placement check. Existing portals are left intact.

## Final torus.4 check

On Windows with NeoForge 26.4 and Java 25, the same JAR passed 575 unit
cases and the source tree passed 20 version checks. Two automated Survival
clients on a local dedicated server repeated the fresh Small world test
above with all three portal pairs. They completed eight crossings including
their separate returns after logging back into the Nether. Both retained
full health. The server reported delays during setup (4.84 seconds) and
login and link verification (2.01 seconds), before the first portal entry
in each session. These checks do not measure performance on a public server.

The fortress replay added four dedicated crossings. A copy of the earlier
singleplayer save added four more crossings using existing frames.
All 16 took 80 server ticks each. The ledge placement test is separate.
The desktop test drivers were external to the packaged JAR.

## New portal height on the torus (#338)

An existing portal or remembered exit keeps its original height. For new
portals going into a standard torus Nether, the creation search aims at
the source Y up to Y96. A natural floor can be up to eight blocks higher
than that upper limit. The limit is relative to the logical ceiling,
independent of the horizontal rotation. Keeping the preference on the
creation origin also covers vanilla's emergency platform, which bypasses
normal floor checks. Overworld returns and ordinary Nether worlds keep
their existing rules. The precautions cannot prevent later lava flows.

On a fresh 26.4 Fabric server with loader 0.20.1, Fabric API 0.169.3+26.4,
Java 25 and seed 297, the Overworld was 2048 by 128 with 160-block walls.
The Nether was 2048 by 1024. The baseline at e6d70b4 exercised vanilla
creation with the torus-mapped target. The patched run used the game's
portal transition method with test entities in staged Overworld frames
and natural Nether terrain. Every target initially had no existing portal.

| Overworld frame X,Y,Z | Axis | Target X,Z | Previous feet Y | New exit X,Y,Z |
| --- | --- | --- | --- | --- |
| 96,190,16 | X | 1022,12 | 118 | 1021,96,12 |
| 416,65,-16 | Z | 1026,52 | 70 | 1026,70,51 |
| 736,112,16 | X | 1022,92 | 109 | 1021,96,92 |
| 1056,250,-16 | Z | 1026,132 | 118 | 1026,96,131 |
| 1376,86,16 | X | 1022,172 | 86 | 1021,86,172 |
| 1696,150,-16 | Z | 1026,212 | 118 | 1026,96,211 |

Each new exit had four clear supported steps, a discoverable portal
and a reverse transition to its exact source frame. This is a server
placement and routing check. It does not time player travel or identify
the original reporter's seed.
