# Experimental Nether torus for 26.4

Use a disposable single-player world. Install the prototype as the only
RingWorld JAR. Keep the world with this branch. Other builds do not understand
the saved Nether topology.

## World ownership

Only the 26.4 prototype includes the activation resource. Creating new
RingWorld settings on an integrated server writes a world-local
`ringworld-torus-v1` marker if no existing Nether regions are present.
Existing worlds without that marker keep the ordinary Nether. Preserve the
marker, both dimensions and their portal links together when copying a save.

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
The Overworld keeps its Atlas and the axis-flight prototype.

Terrain sampling blends periodic images near both boundaries, including
the four-way corner. This experiment does not guarantee seamless placement
of every structure, pathfinding goal or third-party feature. Treat it as a
single-player development build. Multiplayer, renderer mods, other versions
and release qualification remain separate work.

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

The probes do not cover the Survival portal delay or every block and mob
interaction. All three preset mappings have mathematical tests. The native
flights used Small. All 573 NeoForge unit cases and 20 version source checks
passed. The candidate JAR was checked against the compiled classes and
resources. The development client's test driver was supplied separately.
