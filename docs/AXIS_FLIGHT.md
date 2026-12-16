# Flying through the centre in multiplayer

On an Overworld with more than 32 blocks of clearance between the build
limit and the ring centre, fly upwards in Creative or Spectator, or gain
enough height with an Elytra. Keep looking at the same landmark. Your
body turns over at the centre, and the same view now looks down towards
the opposite shore. Hold jump to continue in that direction. Releasing
and pressing it again resumes normal ascent. At an oblique angle the
camera settles upright after the crossing.

The player must control their own camera. Passengers, vehicles carrying
passengers, ordinary jumps and other dimensions are excluded. The Nether
torus has no centre crossing.

## Movement and compatibility

The server advertises `ringworld:axis_flight_v1` for the current layout.
Use matching builds on the server and clients. Fabric leaves crossing
disabled for peers without the channel. NeoForge negotiates required
channels at login. A new connection starts with the feature disabled.
World storage, the layout fingerprint and Atlas files are unchanged.

The client transmits its ordinary final ascending step before changing
its presentation coordinate. The server independently checks the accepted
step, flight state, eye height, dimension and camera. Each side mirrors
the eye about the centre, shifts X by half a circumference, and reverses
X and Y motion. The server keeps canonical X and resets movement baselines.
The next movement is local to the destination. The server sends no special
teleport for this change. A second player sees the flyer when they enter
normal tracking range in the destination chart.

## Dedicated regression

Use a disposable 2,048 by 128 Overworld with the existing multiplayer
server and two RingTester clients. Enable `-Dringworld.axisPairTest=true`
on all three processes in addition to the normal multiplayer test flags.
The fixture waits for both starting areas and 100 consecutive server ticks
within the existing seam test timing limit. Each player flies straight
and angled Creative, Spectator and Elytra
legs while the other watches from the destination. The fixture supplies
the starting positions, Elytra and initial impulse. It checks the camera
orientation, direction of motion, held and repressed jump, loaded arrival
chunk, observer coordinates and server position. A position correction
during flight fails the run. Look for eight confirmed legs followed by
`[axis-pair] PASS` and normal world saving.
