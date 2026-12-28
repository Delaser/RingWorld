# Aeronautics assembly and interaction on 1.21.1

[Issue #366](https://github.com/Delaser/RingWorld/issues/366) concerns NeoForge,
Create 6.0.10, Create Aeronautics 1.3.3 and Sable 2.0.7. Sable 2.0.6 is a
diagnostic comparison only. Back up the entire save, including its sublevel
data, before testing. This patch cannot reconstruct a ship already removed.

## Failure sequence

1. A ship's contents are stored on a private plot far from its displayed pose.
   The 1.6.0 NeoForge adapter registered plot ownership only with Sable 2.0.6.
   With 2.0.7, RingWorld could wrap an external chunk key onto the ring.
   The test recorded all seven blocks just after the transfer. Sable then
   logged an extreme Y range and removed the body. The source blocks were
   gone and the stopped save lacked a populated ship file.
2. With the older provider active, the client could still wrap the outgoing
   block and face hit. The server could also reject reach based on the raw
   plot address. Both client clicks predicted success while the authoritative
   lever and deck remained unchanged.
3. At the seam the observer can be at X 2047.5 and the ship at X 0.5. The
   inverse pose transform must receive X −0.5 for that observer. Apply this
   shift before rotating the eye. Never shift the storage block or the player.

## Boundaries of the repair

Only explicitly owned chunks outside the Overworld band qualify. The same
provider check protects ordinary position packets and the exact clicked face.
Server reach falls through to the plot owner. The optional NeoForge hook
changes the eye argument of Sable's block-distance calculation, preserving its
rotation, reach limit and rejection of distant hits. Normal terrain, the Nether
torus and saves retain their existing formats.

## Handling Sable updates

On 1.21.1 NeoForge the mod ID enables discovery. The version is logged only.
RingWorld resolves the static `SubLevelContainer.getContainer(Level)` and
the instance method `boolean inBounds(int, int)` once. The alternative
`boolean inBounds(ChunkPos)` takes the same signed chunk coordinates.
A level without a container owns no plots. If Sable is installed but neither
contract can be bound, startup stops before world load to avoid remapping
private chunks into terrain. Without Sable the adapter does nothing.

Pose conversion and flight corrections bind separately. Check the log for
warnings about lost seam reach, tracking or flight support before flying near
the seam. A change to an optional API leaves plot protection installed.
Method signatures cannot detect a change in meaning, or guarantee that a
new release retains its internal injection sites. Repeat the gameplay checks
after a major update.

## Reproduction on a disposable copy

Use a 2,048 by 128 ring with seed 297. Place a smooth stone support at Y 153.
At Z 10, Y 154 glue a row of five blocks together, with levitite at both ends
and three oak planks between them. Place the floor-mounted physics assembler
above the centre and glue a floor lever to the plank immediately west of it.
Run once centred at X 512 and once at X 0 so that two blocks cross the seam.

1. Trigger the assembler and check that all original deck blocks move to the
   ship. Verify both the client view and the server body after it settles.
2. Look at the lever and use an empty hand. Then place a gold block on the east
   plank using the actual client hit result. Check the lever property and block
   state on the server. Confirm a plot position 20 blocks away fails reach.
3. Save, exit completely, reopen a copy without assembling or editing again
   and check all eight blocks. Repeat with a remote player performing the clicks.
4. Keep a matching run without RingWorld as a control. Never perform the
   destructive baseline with the published 1.6.0 build on a player's world.

## Local validation

The native tests used Java 21, Create 6.0.10, the bundled Aeronautics 1.3.3
and Sable 2.0.7 with normal outside-building defaults. The fixture called the
assembler block entity's assembly method. The player actions used the actual
client ray hit and use-item path. The earlier 2.0.6 comparison isolated the
interaction problem and is not the target configuration.

- NeoForge 21.1.265 passed at X 512 and X 0 with the repair. The original
  build lost the ship at X 512. The no-RingWorld control retained it.
- On 21.1.268 the same ship disappeared with 1.6.0 and worked without
  RingWorld. All other mod files were identical across the three profiles.
- NeoForge 21.1.268 passed the X 0 test, a fresh process reopening the edited
  save and a second client connecting over loopback. The guest hit the lever
  with server X 2047.5 and placed gold from the other side. The host retained
  both edits. Both players could see the ship.
- Sable logged an early movement packet for an unknown sublevel on some
  integrated hosts at assembly and once on the guest in the updated adapter
  run. The body appeared and passed both interaction checks. Neither reopen
  showed that message.
- The two-client run used an integrated host. Dedicated server deployments,
  extended flights, other ship designs and custom build restrictions remain
  outside this test.

## Version-independent regression checks

The updated adapter passed the 21.1.268 seam assembly, fresh-process reopen
and two-player interaction checks with Sable 2.0.7. An isolated copy with
only the Sable version label changed to a fictitious value also passed the
assembly and edit checks. This tests version independence with unchanged
code. It does not predict the behaviour of an unreleased Sable build.

The loader reached GUI initialization without Sable. A disposable stub with
the Sable mod ID and no plot API stopped mod construction with the explicit
storage diagnostic before opening a world. Neither startup control opened a
save. Automated tests also cover both supported bounds signatures, signed
chunk coordinates, an absent level container and incompatible methods.
