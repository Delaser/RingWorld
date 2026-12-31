# Ultra Atlas

Select **Ultra** on the RingWorld Map's Display page or enter `/ringworld lod ultra`.
Use `/ringworld lod high` to compare from the same spot. Medium remains the
default, including after `/ringworld lod reset` and disconnect.

## What changes

Ultra keeps High's whole-ring view and replaces the terrain near the player
with block faces. On a Large ring the central 768 blocks use one-block samples.
On either side a further 384 blocks use two-block samples. The centre moves
in 128-block steps. Width and distance are measured on the curved surface.
The wall, snow, water, sky, lighting, texture and transition settings still
come from RingWorld. Flat rows merge without straightening the ring.

The extra sample distinguishes a crown, the air below it and the ground.
It also records thin plants, snow and water. The renderer checks the expected
height against the Atlas before using it. Existing deck data takes priority.
This represents one opening per column. Caves, structures with several
overlapping floors, individual leaves and exact block models remain simplified.

## Loading and updates

The ordinary Atlas remains authoritative. Ultra needs a complete one-block
Overworld Atlas, optional channel support on both ends and a compatible mesh.
Partial worlds and older servers keep the usual High path. The current window
supports circumferences divisible by 128 up to 65,536 blocks and widths up to
1,024 blocks. Alternate views and deferred shader passes keep their normal
renderer. The first cold multiplayer download of the ordinary Atlas can take
considerable time on a Large world. Ultra does not accelerate that transfer.

Only Ultra clients request the additional data. The server validates the world
and proximity, shares samples across overlapping windows and retires unused
subscriptions. It reads loaded chunks on the owning tick and previously saved
FULL chunks on workers. No extra generation tickets are requested. Unknown
or absent data falls back to the existing surface sample. The server holds
no second persistent Atlas. Client and server keep the existing RWAT format.

A block change can affect the opening without altering the highest block.
The server resamples affected columns in chunk batches, checks for actual
changes and sends only the changed coverage. The client rebuilds affected
strips, including their edge neighbours, on the Atlas worker. The local
mesh checks current heights at most five times a second and uses a shared
page snapshot. Its outer join follows the displayed mesh. The ordinary
texture and light map retain their 3–10 second batching for complete grids. The render
thread uploads in slices. It replaces the existing draw only after all
replacement buffers are ready. A large teleport can briefly show High.

The worker packs at most two groups of four strips at a time. It releases
each consumed group before packing a replacement. A world change also
queues cleanup of unfinished groups on that worker. The render thread
retains ownership of GPU buffers and the existing per-frame upload budget.

## Verification

* Run Fabric and NeoForge tests and builds on the supported renderer families.
* Use a disposable save and a second client. Keep both master volumes at zero.
  Cross X=0 between the observer and the edit. Confirm the top and gap in
  the published mesh on both clients after adding, lowering and removing a
  floor under persistent leaves, then after growing the crown.
* Repeat on a complete Large ring and compare High and Ultra at fixed poses.
  Keep resolution, render distance, heap, driver and camera paths fixed.
  Include a moving seam crossing. Report worker time, uploads, frame-time
  tails and memory separately from settled FPS.
* Check that changing selection or world retires the subscription, that
  older packets cannot replace a new session and that the source save is
  unchanged. Do not use any offline foliage export as a runtime dependency.
