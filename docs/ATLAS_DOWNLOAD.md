# First multiplayer download

A returning player with the right layout, sample spacing, revision and content fingerprint subscribes to changes. The small repair path for recent caches is unchanged. An integrated player can still use a local server snapshot.

When the entire grid is populated, the server can send an initial download in batches. The two optional channels are `terrain_atlas_batch_v1` and `terrain_atlas_batch_receipt_v1`. Partial grids, short streams, partial edge tiles and older clients use the existing tile protocol. This path is independent of the display quality.

* Start near the joining player and continue in the existing fixed order around the seam. Copy the authoritative tiles on their owner thread. Compress only detached data. Each batch contains up to 64 tiles. The compressor groups corresponding bytes of the original records before DEFLATE. No colour, light, water, layer or height bits are dropped.
* Keep up to 12 batches pending per receiver, with up to 4 sent per tick and soft limits of 128 KiB per tick and 192 KiB in flight. One indivisible packet can exceed a soft limit. Receipt traffic never selects terrain. Cap the server pool at two workers and 24 queued or running compression jobs. Capture stops between batches after a soft 1.5 ms budget per receiver.
* Preserve send order regardless of compression order. A captured tile leaves the initial queue immediately. Any later change to it enters the live queue behind the original bytes. Apply up to eight live changes alongside each tick of dense initial tiles. Drain ordinary pending changes before committing a revision.
* Validate the entire packet before touching the destination. Acknowledge only from the client owner thread after application. A rejected packet, failed worker, interrupted grid or ten seconds at 20 TPS without progress triggers a full replay using ordinary live tiles. A resumed connection still validates the cache against the server.
* The saved grid format and ordinary v4 tile format stay unchanged. Compare game-ready time separately from the transfer of the grid. A cold client still needs to build and upload its final mesh after receiving every cell.
