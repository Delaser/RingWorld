# Following a remote camera across the ring

A server can watch a remote location while the player's body stays still.
On a ring 128 chunks around, the three neighbours 63, 64 and 65 are a
continuous view. Projecting each separately around a body in chunk zero
produces 63, 64 and −63. Vanilla's client storage sees the last chunk as
127 chunks away from the centre and drops it.

## Client rule

1. Place an incoming watch centre near the active camera in the current level.
2. Place the stream of chunks, lights, biomes, block edits, unloads and entity
   updates around the installed storage centre. This also covers a delayed
   camera update. Map a block via its owner chunk, preserving its local offset.
3. Apply body corrections around the body. A correction can pre-empt the
   pending centre only if we are watching the body and it changes chunks.
4. Read the current storage on each operation. A disconnect, dimension change,
   view-distance change or coordinate rebase can invalidate a retained reference.

The shared helper is [RingPacketView](../src/client/java/dev/ringworld/client/chunk/RingPacketView.java).
The change leaves server permissions, chunk tickets, player position and save
coordinates alone. It assumes the camera occupies the primary watch stream.
A mod that creates an extra client chunk store needs its own ownership check.
The measurements below apply only to the tested integration.

## Two-player replay

Minecraft 26.4 Fabric Loader 0.20.1, Create 6.0.10-3 and SNR Fly Stable 1.6.
A dedicated server and two clients used seed 297, an eight-chunk view and
a 2,048 × 128 ring. The operator acquired the conductor with the real
`startViewing` method. The harness moved the conductor under server control.
An observer watched the five marker columns. This exercised possession and
packet delivery without requiring a manually driven train.

| Check | Original | Corrected |
| --- | ---: | ---: |
| Overworld out-of-range warnings on the operator | 344 | 0 |
| Overworld steady ticks with all five camera chunks present | — | 249 |
| Nether steady ticks with all five camera chunks present, 250 ms delay | — | 246 |
| Nether marker updates received by each client | — | 25 of 25 |

The Overworld route went through chunks 63, 64 and 65 and returned. The marked
Nether used a 2,048 × 1,024 torus and crossed both axes from (63,31) through
(64,32) to (65,33) and back. Each corrected run kept the camera view through
153 body-position packets. Both clients saw the edits. All five final lamps
were present on disk after each shutdown. The operator returned to the body,
the ordinary negative seam and the nonperiodic End.

The unmodified reference was `630662ed`. The specific corrected replay used
`eeb8a0ab`, Fabric SHA-256
`1cb39bf4a6a4d4f2d32ee1629b70e102a5fb52c49fcb8721adf5f228f6bb0fed`.
The camera implementation is shared across the 26.x targets. This fixture
does not establish equivalent runtime coverage on each loader or backport.

## Repeat the check

Use two disposable clients and a dedicated server. Set both client volumes
to zero before launch. Give both clients the same mod versions and keep the
server and client view distances at eight chunks. Validate chunk contents,
since a non-null empty fallback can pass a presence test.

1. Leave the operator at (3.5, 178, 16.5) and the observer at
   (1031.5, 184, 35.5). Place test platforms at Y177. Acquire a stationary
   conductor nearby at (40.5, 178, 33.5) before moving it remotely.
   Use iron blocks in the two flanking chunks 61 and 67.
2. Keep the operator's body still. Move the conductor to X 1016.5, 1032.5,
   1048.5, 1032.5 and 1016.5 at Y178, Z33.5. At each stop replace all five
   blocks at X 1000, 1016, 1032, 1048 and 1064, Y177, Z34, alternating
   sea lanterns and diamond blocks. Start and finish with sea lanterns.
3. Check all 25 edit packets on each client. The observer sees the same
   five markers throughout. The operator reads five chunks **centred on
   the camera**, so at the outer stops one flanking iron block replaces a
   marker in that sample. Require each expected row to settle for at least
   five consecutive ticks. Check the camera entity, storage centre and
   body coordinates. Count rejected chunks and verify return to body view.
4. For the Nether control, start the operator at Z3.5 and observer at Z525.5.
   Move the remote camera diagonally by setting Z to X minus 512. Place each
   marker at Z equal to its X minus 518. Delay the first chunk with light
   following the centre packet for chunk 63 by 250 ms on the operator only.
   The delay happens once. It does not simulate sustained network latency.
5. Check the return to the body, view at (−6.5, −5.5) in the torus and
   ordinary End coordinates (2112.5, 1360.5). Stop the server cleanly and
   check the saved block states in the canonical chunks.

## Sending the first terrain around the camera

For a player watching a remote part of the ring, the server can have the
correct pending chunks and still send the most useful one last. Ranking
them around the player's body put the camera behind distant scenery.
At the seam, a plain distance comparison also ranked chunk 127 far behind
chunk 1 even though both touch chunk 0 on a 128-chunk ring.

On 26.x the sender uses the centre of the current authorised tracking
window. When that window straddles a seam, both full and quota-limited
batches use the closest periodic image on each wrapped axis. Vanilla
still determines which chunks can be sent and how many fit in a batch.
A normal non-ring view retains vanilla ordering.

In a throttled 26.4 Fabric server replay the first camera chunk moved from
157th in the queue at tick 124 to first at tick 1. In two separate returns
to the seam, chunk 127 went from 311th at tick 33 to third at tick 1.
Both adjacent chunks arrived in that first batch. These timings describe
server sends. A client still has to build and display the terrain.

In a live two-client run, an operator acquired an initially untracked
conductor four client ticks after the request. Both players received all
25 test edits and the operator returned to the original view. The distant
Atlas was visible before the close terrain finished drawing.

## Backport comparison

The older Steam ’n’ Rails builds have an additional chunk store. The
backport implementations keep the body window and camera window distinct.
A held camera, a live marker edit and the return to body view are separate
checks. A successful `hasChunkAt` call by itself can miss an empty fallback.

- On 1.21.1 NeoForge 21.1.268 with Create 6.0.10 and Steam ’n’ Rails
  1.8.1, the operator initially rejected 169 chunks and saw none of the
  marker changes. The repaired
  pair on `e1de75a6` saw all five sets of five markers during a round trip
  and dropped no chunks as out of range. The body stayed over stone in
  the primary window. The remote view cleared on dismount.
- On 1.20.1 Forge 47.4.32 with Create 6.0.8 and Steam ’n’ Rails
  1.7.4, both clients saw all four sets of five edits on `64980b00`. The driver retained the expected
  rendered X in 310 mounted samples. One commanded 32-block move produced
  a speed warning. Movement checks remain enabled.

These trials acquired a nearby conductor before moving it away. Direct
acquisition of an untracked distant conductor failed in a 1.21.1 control
without RingWorld too. Allow the initial chunks to arrive before judging
marker visibility. On NeoForge, chunk packets may be inside a bundle.

On the cold 1.21.1 run the last chunk (66, 2) arrived in a bundle at tick
335 on the operator and 309 on the observer. Each saw the complete marker
row one tick later. When the test waited for chunks before editing, the
first update showed all five markers. The camera matched the requested X
in all 320 samples on that run. Another run showed the previous X for
one frame at a scripted move. These checks cover discrete server moves.
They do not measure smoothness on a moving train.

## Acquiring an untracked conductor

A separate 26.4 Fabric run started the two players with the operator
near the seam and the conductor close to the opposite side. With
RingWorld, the entity arrived three ticks after the initial camera
packet. The first conductor frame followed at tick four. Both players
observed all 25 marker changes. The five final lights survived shutdown.

The first control without RingWorld failed when the spy effect requested
the missing `minecraft:core/screenquad` shader. Disabling that effect for
the control gave the same three-tick arrival and four-tick camera switch.
Each run supplied 364 valid camera samples for the operator.

The first twelve sampled frames showed the distant Atlas with RingWorld
and sky in the control. Both showed the full platform by the next sample
at 35 eye ticks. A cold camera has to receive new terrain. A coordinate
reset on a train has a different requirement. The chunks are already in
memory and need to be drawn immediately at their new presentation
coordinates.

## Moving train and slower delivery

The same two-player setup also carried the conductor on a moving
two-carriage Create train. The camera crossed X 1024 three times
while the operator stayed at (3.5, 16.5) in X and Z. We recorded
753 remote eye positions, with at most 0.865 blocks between samples.
Both players observed all 25 marker changes. The control without
RingWorld traversed the same route with 747 samples and the scanline
effect disabled.

In a separate test the operator advertised a preference for 0.5
chunks per tick for 10.5 seconds after dismount. This is a delivery
preference, so the server can send more. On the second request the
operator received the target chunk at tick one, the conductor at
tick two and the camera view at tick three. The control without
RingWorld timed out after 100 ticks on the second request. That
run also disabled the scanline effect. These observations describe
loopback traffic without added network latency.

## Checking the completed view

A camera position logged at the end of a game tick can still belong to the
previous draw. On 26.4 Fabric, record the camera again at the return from
`GameRenderer.render()V` and capture the completed main target. The early
level pass can contain only sky while Iris is still composing the image.
Keep both images. Use the [moving conductor check](TERRAIN_FRAME_CHECKS.md#moving-conductor)
on frames 1, 2, 5, 12, 24 and 48 at takeover and on return.

For the delayed train replay, place the operator at (1027.5, 99, 16.5).
Load that chunk, place stone at Y98 and check both air blocks above
it **before** teleporting. Remove the setup ticket before departure.
Seat the conductor on a two-carriage train crossing X zero east, west and
east again. Use separate loopback relays with 50–105 ms one-way delay for
the operator and 20–65 ms for the observer. Confirm five pulses of five
marker edits per client, the three station arrivals and the five saved
lights at shutdown. These server-driven edits do not test remote reach.

At `a962efc6` the stock renderer at Medium still reported the player's
X −1020.5 at the end of tick 405. The first draw on that tick used the
conductor's X −19.3525. At tick 1158 the first return draw used the body
again. Stock, Sodium 0.9.4 at Ultra and Iris 1.12.3 with Complementary
Reimagined r5.10 at Medium each passed twelve completed views. All twelve
early Iris images lacked detail. The ordinary and Sodium profiles disabled
the SNR spy filter because of its independent shader error.

Two separate failures required checking more than distributed image detail.

- With Iris at Ultra, the operator received a 768-chunk window but never
  uploaded it during the 210-second readiness wait. Preparing the window
  before deferring the draw restored the lit voxel pass at `ca0233b2`.
- With the train far from the player, both the original Sodium run and the
  corrected Iris renderer could show the base Atlas for the whole remote
  session. The server still measured proximity to the stationary player.
  Check the [Ultra subscription](ULTRA_ATLAS.md#loading-and-updates) and
  GPU window on the train as well as at the player's body.

The combined Fabric 26.4 build `671af076` passed the same train replay
with Iris at Ultra and a Sodium observer. The operator's GPU window moved
from X1024 to X0 during possession and back to X1024 after release.
The live server subscription ended on dismount. Controlled calls to the
same server check rejected an untracked conductor, the revoked view, a
distant request and a live Nether entity at the conductor's coordinates.
Only the tracked conductor qualified for the distant view.

All twelve completed images showed detail. The first train image still
showed the base Atlas, and a wall was visible on return as the forest
loaded. The first sampled ready images were frame 24 on the train and
frame 48 back at the body. The operator predicted a 0.3-block Z shift
over three ticks on return, then settled. Across the five successful
replays predicted feet reached Y96.89 and brief Z shifts reached 0.4
blocks. The server kept the player at Y99. No movement checks changed.
This is one Vulkan setup with Flywheel off. It does not establish smooth
frame pacing or support for every pack.
