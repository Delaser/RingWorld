# Floating builds in the terrain Atlas

## Detached storage above the terrain

A single surface height cannot describe a barrel floating far above water.
At Y288 above water ending at Y62, the old Atlas joined Y289 to Y63.
The temporary terrain shown during arrival exposed that 226-block side
even inside the normal live view. Changing sky colour did not cause it.

Dry vanilla barrels, chests (including trapped and ender chests) and
shulker boxes now follow the manufactured-layer rule. A layer needs a
real surface below it, at least eight air blocks and at most 64 blocks
of thickness. A continuous support beneath the column keeps the top.
Fluid states retain priority, and names in other namespaces do not opt in.
The sampler reads block states only. Real blocks and inventories are untouched.

This affects initial capture, chunk-load refresh and queued edits. Existing
Atlas files keep their format and refresh as their actual chunks are sampled.
An old distant sample can remain until then. No neighbour loads, global
regeneration or changes to water, terrain coverage or sky shaders are needed.
