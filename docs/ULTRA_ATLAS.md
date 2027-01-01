# Ultra Atlas

Select **Ultra** on the RingWorld Map's Display page or enter `/ringworld lod ultra`.
Use `/ringworld lod high` to compare from the same spot. Medium remains the
default, including after `/ringworld lod reset` and disconnect.

## What changes

Ultra keeps High's whole-ring view and replaces the terrain near the main
camera with block faces. On a Large ring the central 768 blocks use one-block samples.
On either side a further 384 blocks use two-block samples. The centre moves
in 128-block steps. Width and distance are measured on the curved surface.
The wall, snow, water, sky, lighting, texture and transition settings still
come from RingWorld. Flat rows merge without straightening the ring.

The extra sample distinguishes a crown, the air below it and the ground.
It also records thin plants, snow and water. The renderer checks the expected
height against the Atlas before using it. Existing deck data takes priority.
This represents one opening per column. Caves, structures with several
overlapping floors, individual leaves and exact block models remain simplified.

## Staging the detail window

The worker packs at most two groups of four strips at a time. The owner
uploads one while the next packs. It queues the old group's release before
submitting another group to the same worker. This limits temporary native
mesh memory, including during a cold join. The visible window and GPU page
ownership only change once the entire replacement is ready. A disconnect or
failed staging step releases both pending groups and partial GPU uploads
without submitting any more work.

## Loading and updates

A single-player join asks the integrated server for an immutable snapshot.
If spawn updates advance the revision before the server answers, the client can
use the owner's newer complete snapshot of that same world, geometry and grid.
The server rechecks the subscription against its revision and fingerprint. An
equal revision with a different fingerprint still misses. Disk caches and
remote peers continue to use the ordinary verification and repair paths.

After the copy, the integrated server watches dirty tiles for up to 100 ticks
while the owner subscribes. It sends nothing during this wait. The same player,
Atlas instance, snapshot revision and fingerprint must match. A newer complete
Atlas can then continue with the intervening edits. Pending changes still
block the revision commit. Expired or oversized histories use ordinary repair
or a fresh download. Disconnect and world unload discard the temporary state.

The ordinary Atlas remains authoritative. Ultra needs a complete one-block
Overworld Atlas, optional channel support on both ends and a compatible mesh.
Partial worlds and older servers keep the usual High path. The current window
supports circumferences divisible by 128 up to 65,536 blocks and widths up to
1,024 blocks. The initial multiplayer transfer of the ordinary Atlas is
shared by all detail levels. Ultra does not change the save format or force a
second download.

Only the primary camera advances the Ultra window. With an active Iris pack,
the renderer prepares the window for that camera and submits its draw later
in the pack's lit terrain pass. It leaves out culling that depends on the
ordinary projection. Alternate views still use the base surface.

The server accepts a centre up to 256 blocks around the player, measured
along the ring. A more distant request needs a live camera in the same level,
inside the player's current server tracking window. The same 256-block limit
applies around that camera. The server checks this grant each tick and retires
the remote subscription when possession ends. See the [moving train
check](REMOTE_CAMERA_98.md#checking-the-completed-view).

On NeoForge, query the negotiated play channel for this connection before
sending anything optional. Joining successfully establishes only baseline
support. A newer server must still send ordinary tiles to a guest without the
batch channel. A guest without Ultra support can use the normal Atlas.

When both peers support batch transfers, a complete dense Atlas can stream
as losslessly compressed groups of up to 64 tiles. The owner pins the selected
16-cell rows on copy-on-write pages. Compressor workers read only those pinned
rows. Each thread reuses private scratch buffers and copies exactly the used
compressed prefix to each outgoing packet. The receiver checks the full batch
before applying any cell and acknowledges only after application.

The server keeps at most 12 outstanding or prepared batches per player. The
in-flight budget is 192 KiB, with one oversized batch allowed on an empty
window. An idle transfer falls back to ordinary tiles after 200 server ticks.
If a batch was already acknowledged and another receipt is outstanding, the
server waits up to 400 ticks from the last acknowledgement. It then
keeps verified progress and requeues only the unconfirmed window (at most
12 × 64 positions, including any unfinished jobs) for live reads alongside
the remaining tiles and edits. Ordinary tiles continue at the normal rate.
Batches can resume on the same connection only after every outstanding
receipt arrives in order. If receipts never resume, ordinary delivery can
finish the grid on its own. Explicit rejection still triggers full replay.
Only a drained queue and settled edits can advance the committed revision.

### Resuming a remote Atlas

After a connection drops during a batch download, the client can save useful
progress in a separate `.rwat.gz.part` file. Normal disconnect and network
loss run the save hook. Killing the process or losing power before the write
finishes can still lose progress. A committed cache keeps its original path
and format. An exact cache hit wins. After a successful complete write the
client removes the partial file.

If no partial exists, a complete one-block cache can still help after a
server rollback, an independently edited copy at the same revision, or a
gap beyond the 32-revision repair history. This requires the optional
resume channel, chunk-aligned tiles and the existing repair memory budget.
The cache worker reads the matching world and layout once. It clears one
group and resets the revision on the private copy so even identical samples
with a different revision require live data and a final proof. Only groups
the server confirms can enter the visible grid. The committed file stays
intact. Exact hits and recent tile repairs keep their existing paths.

The client reads its partial file on the cache worker, validates the world,
dimensions, sampling step and file contents, and offers only groups of 32
complete tiles in canonical coordinate order. The offer is bounded to 18,432
bytes of group data. The server compares fingerprints against the current
live grid before omitting any tiles. It retains no per-player history between
connections. A changed group streams again.
For one-block samples aligned with chunks, the client can clear up to 256
changed groups by updating the counters once per tile. Other layouts allow
eight groups of individual cell updates. These limits bound render-thread
work. Exceeding the applicable limit, an invalid offer or no verified groups
triggers an ordinary full download. Any edits that arrive after the comparison still join the ordinary update queue.

A change of dimension pauses delivery while the player is away. Receipts for
already sent batches still count against that player's Overworld stream.
Joining in the Nether or End uses canonical tile order and the same resume
checks. Delivery continues when the player returns to the Overworld.

While the grid is incomplete, the surface worker yields between groups of
whole rows (about 131,072 texels on Large). This gives the JVM opportunities
to service pending safepoints during a long preview rebuild. It does not
publish partial images or change the sampling resolution.

The client displays retained groups only after the server selects them.
The first commit requires all samples, a revision at least as new as the
selection and the exact fingerprint of the final server grid. A mismatch
requests a fresh transfer. A second disconnect can save the newly received
groups. The two optional messages are `terrain_atlas_resume_v1` and
`terrain_atlas_resume_result_v1`. Peers without resume support keep their
existing subscription and transfer paths. Integrated server handoff, Atlas
world saves, Ultra detail requests and the default graphics settings are
unchanged.


### Ultra detail requests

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
replacement buffers are ready. On 26.x an edit can rebuild a strip without
re-uploading every GPU page. The current view keeps ownership of matching
pages until the whole replacement window is ready. Cancelling an upload
leaves the displayed scene intact. A large teleport can briefly show High.

## Verification

* Connect the last pre-batch client to a new host and reverse the roles.
  Confirm the grid and live edits arrive over ordinary tiles in both cases,
  with no unsupported payload or server shutdown. Then join two matching
  peers and verify the compressed path.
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
