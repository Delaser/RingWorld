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
regions. Automatic marker creation and Nether portal travel still need
their own gameplay checks.

The opt-in train gameplay and timetable fixtures use
`ringworld.torusTrain=true`, `ringworld.torusZ` for the travel axis and
`ringworld.torusLane` set to 48 for the isolated seam or 0 for the
perpendicular crossing at (0, 148, 0). Use only disposable test saves.
Each route runs independently above the roof with four cars and a rider.
Each of the eight bogeys crossed twice in each direction per route.
Five arrivals and through waypoints completed. Region headers and
create_tracks.dat contained no out-of-range chunk owners or rail nodes.
Each world saved one train. Screenshots were inspected on both legs.
In tx16 a rectangular part of the distant roof is absent under the bridge in detached-camera frames 320, 400 and 480. The 64 saved chunks covering X [-64, 63] and Z [-32, 95] contain all 16,384 bedrock blocks at Y 127. Client rendering needs follow-up.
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
