# Rendering

For 1.3, the terrain depth order, wall mip filtering, texture-derived wall
palette, water coverage/tint, live-water transition, continuous land haze and
wall texture reuse target all supported 26.x versions on both loaders. The
26.1/26.2 ports are implemented but await runtime parity checks. Historical
26.3-only checkpoints below describe where each technique was first tested,
not a release-scope exception.

## Atlas review on 14 December 2026

Visual profile 9 keeps the coverage endpoints and depth mapping. Live
terrain uses cubic coverage over the 90–102% interval, subject to the
existing minimum span and half-circumference clamp. This lowers the peak
slope of the coverage fraction from 1.875 to 1.5 per normalized interval.
Water still seals with the original quintic curve before the first live
pixels disappear. On Medium the floor and its canopy or deck share the
same outer fade over the last quarter of the layer band. At 12 chunks
with the default band this is about 72 blocks. The near ramp remains
capped at 24 blocks.

The proxy continues the environmental fog at the live edge. Where there
is room, lighter fog recedes over up to 2.5 effective live ranges beyond
the edge. Extra distance is bounded by the quarter arc and falls to zero
in dense fog. The original range is preserved where it already exceeds
the quarter arc. The distant ring can still look simpler than real
leaves and cliffs. No depth pass, per-frame texture upload or Nether
Atlas was added.

All three rendering adapters call `RingSurfacePixels` on the existing
worker. Surface light occupies the alpha byte as soon as the pixel is
written. An aligned one-block source can provide the final texel directly.
For a two-block Medium grid the height at each such centre is either an
anchor or the exact mean of two or four neighbours. The first Z row
clamps and the first X column wraps. Scaled, coarse and mixed footprints
retain the general sampler. Once the texture morph finishes, the fragment
shader only fetches the current Atlas. The flat placeholder mesh samples
colours at its two rims and stores only those rows for edge closure.

A local Java 25 comparison used the previous worker loop and the shared
builder on the same deterministic 16,384 by 256 source. After three
warm-up pairs, seven alternating pairs gave the following medians.

| Base pixels | Previous | Revised | Allocated before / after |
| --- | ---: | ---: | ---: |
| Half filled | 421 ms | 239 ms | 144 / 32 MiB |
| Medium | 755 ms | 271 ms | 240 / 32 MiB |
| High | 434 ms | 239 ms | 240 / 32 MiB |

All base pixels matched, including separate checks at Low, non-power-of-two
output and a native two-block source. Allocation is per worker invocation,
measured by the JVM. These figures exclude world generation, networking,
downsampling the height grid, mesh construction, mip generation, GPU upload
and frame time. Changing the shader curves deliberately changes the final
displayed image.

The projection harness now aims west using the projected difference
between the eye and the surface sampled west of the player. Previous
captures faced west while taking height from the east and using foot
level. Compare fixed tangent views when reviewing older captures.

The 26.4 packaged NeoForge mod and Fabric development client each
completed twelve 12-chunk views across noon, dusk, night and rain on
separate copies of a 16,384 by 256 world. On NeoForge at 16 chunks a
73.14-block flight across X zero averaged 10.10 ms over 815 intervals
with a 30.47 ms maximum under a 100 FPS cap. A separate north rim view
had one 57.33 ms frame.

The OpenGL forest probe found no uncovered pixels in its measured
region over 4,524 draws at 2–32 chunks. It loaded both 26.4 JARs directly.
The ten earlier combinations used updated classes and shader resources
over previous builds. These focused checks leave full gameplay, renderer
compatibility and release qualification open.

## Incremental Atlas work and uploads

The serial surface worker retains at most one prepared image for aligned
one-block sources up to 4,194,304 cells, also limited by the JVM heap.
Only detached copy-on-write pages need a cell comparison. Include changes
in presence, height, both packed materials, water coverage and block light.
Recompute a one-cell shading margin for High and partial images and a
three-cell margin around edits to a complete Medium source. Wrap X and
clamp Z. Switching previews, completeness, quality, layout or world falls
back to the full sampler, as do large changes and unsupported scales.

For a 16,384 by 256 source the retained pixels cost 16 MiB and the
coarse Medium grid about 12 MiB, plus shared pages retained until the
next build. The worker keeps no native images across jobs. A local
Java 25 replay measured a two-cell Medium seam edit at 3.55 ms against
334.73 ms for full preparation and a flight update at 56.91 ms against
334.56 ms. These are medians of seven warmed pairs for the display grid
and shaded pixels. Pixel arrays and display fingerprints matched.

A 26.4 NeoForge cold join on a disposable world streamed 16,384 tiles.
For 100 progressive builds between the initial image and completion, the
median preparation time went from 233.61 to 6.39 ms on the same host.
The median updated area was 46,116 of 4,194,304 texels. The stream still
took about 102 seconds. These timings exclude mip packing and GPU transfer.

GPU updates compare each mip against the actual reusable texture, even
when revisions skipped the displayed image. Merge changes from 64 by 8
texel blocks into bounded rectangles and fall back to rows on dense levels.
A flight replay transferred 317,504 texels instead of 5,592,384 for whole
dirty rows. The render thread schedules allocation, an optional device copy
and bounded patches separately. Both sides of an active fade stay intact.
Only publish complete resources. Unchanged packed mesh pages transfer
ownership at publication after matching shape and a 128-bit content hash.

The page compactor reads each 24-byte vertex as three native-order words
from a slice of the existing triangle buffer. Absolute reads and writes
preserve the caller's position, limit and byte order even at unaligned
offsets. The compact stream retains first-use order and 16-bit indices.
If a page exceeds the index limit or gains no space, expansion runs in
reverse order to restore the original triangles before upload.

The mesh builder samples the height and layer grid in one pass. A comparison
with the preceding builder matched 20,923,920 vertices over 240 cases.
Wall generation streams paired rim rows through the mip chain and shares
repeating panel calculations. In a separate local check all mip hashes
matched across 180 cases. A warmed wall build fell from about 1.74 s to
0.23 s and from 91 to 4 MiB of JVM allocations. GPU uploads of the wall
use a separate eight MiB budget per frame. None of these worker timings
measure frame rate.

## Large rings at Medium

For a 32,768 by 512 source drawn at 16,384 by 512 texels each pixel
covers two X columns. At the pair centre the display grid contributes
one quarter of the preceding height and three quarters of the current
height. Interpolate between rows as usual. Average the two tinted source
colours per channel, and round light halfway between its mean and peak.
Partial textures keep the placeholder's selected right sample for height
and material. Only present cells contribute water or light.

Allow incremental updates for this layout on heaps of at least four GiB.
The retained image is 32 MiB and the Medium grid is about 48 MiB plus
copy-on-write source pages. Smaller heaps still get the direct sampler.
Other scaled layouts keep the general path.

A synthetic Java 25 comparison used the full 16,777,216-cell preset.
All 8,388,608 pixels matched the general sampler for both a partial seed
preview and the complete surface. Five measured pairs after two warm-ups
gave 1,018 to 864 ms for partial base pixels and 1,856 to 743 ms for
complete base pixels. Refreshing a 16 by 16 edit across the seam took
8.42 ms for the partial input and 6.43 ms for the complete input. These
are CPU measurements without mip generation, GPU uploads or game frames.

## Integrated Atlas cache

A local connection to a single-player server can satisfy the existing
Atlas cache check with an independent copy of the complete server Atlas.
The server thread takes a copy-on-write snapshot only on an exact match
for geometry, world hash, sample step, revision and content fingerprint.
A miss, incomplete world, failed request or one-second timeout falls back
to the existing asynchronous disk check and tile stream. A session change
invalidates a pending result. The ordinary subscription and its server-side
validation remain mandatory, including after a local hit. The wire protocol,
remote clients and eight-tile budget stay unchanged.

On the same disposable 16,384 by 256 world with an outdated local disk cache,
a 26.4 NeoForge flight reached a complete detailed mesh about two seconds
after the Atlas-ready log instead of 104 seconds. Later edits still arrived,
committed new revisions and refreshed four of the fifteen mesh pages. These
are single-run log intervals at one-second resolution. Rendering and actual
world generation still take time. For a diagnostic run with the original
cache lookup use `-Dringworld.disableLocalAtlasSnapshot=true`.

## Exposed roof shading

Visual profile 10 reuses the already filtered surface sample for local relief
on the upper shell in the Medium transition. A cap carries the unwrapped X
texture coordinate in its spare V component. Its material tag stays fixed
at U = 8. The vertex shader recovers Z from its original world position
and decodes the face type before interpolation. The last triangle ends
at U = 1 so the periodic join has no long texture derivative.

Upper faces whose colour is stored in the Atlas take bounded luminance
variation from it. The material hue comes from the existing vertex. A deck
above a stored floor keeps its own map colour. Undersides receive 72% of
the original brightness. The cap never imports block light from another
level. Floor heights, coverage, wall markers, culling and draw counts are
unchanged.

A matched 16-chunk NeoForge noon flight across X zero showed extra variation
in the distant treetops and no seam in the inspected views. A 48 by 31
canopy patch had a mean absolute horizontal brightness difference of 3.42
instead of 1.57 on an eight-bit scale. This is a local detail measurement.
Existing saved cells without canopy metadata still use the ordinary terrain
until their samples are refreshed. No cache invalidation is required.

## Atmospheric continuity on steep views

Visual profile 11 retains the horizontal material distance and cylindrical
coverage limit. The live terrain takes environmental fog from the longer
of two spherical distances, measured between the eye and the surface in
ordinary block coordinates and after projection. Use the same distances
on the Atlas through the live overlap, including the 1.02 terrain scale.
Previously a point 64 blocks away and 64 below the camera used 64 blocks
before scaling where the live mesh used at least 90.5.

Cap the distance at the existing edge and ease the extra angular component
out by twice that edge. The far haze, wall coverage, water matching and
depth mapping are unchanged. The new distance is computed per vertex and
interpolated as it is for live terrain. The 26.4 NeoForge control
save completed flights across X zero at four and 32 chunks. Neither
motion sample contained an interval over 50 ms.

## Close terrain and canopy floors

Visual profile 12 applies the same grass and plant texture brightness to
map-colour samples under foliage as the exposed surface sampler does.
Manufactured decks and fully sampled floors keep their authored colour.
This removes bright green triangles visible through the edges of trees
when the real terrain hands off at short render distances.

On land, the magnification filter keeps the middle of a visible block
sharper and blends its edges over roughly a screen pixel. Each side of
a texture crossfade uses its own dimensions. Mip selection uses the
original gradients and subpixel texels retain the original coordinate.
Water keeps its unfiltered coordinates to match the live sampler.
The four-chunk control crossed X zero on 26.4 NeoForge. Both packaged
26.4 shaders retained coverage through the measured forest patch at all
integer render distances from 2 to 32.

## Surface sampling cost

Compute the terrain and wall derivatives before the coverage discard.
Discard hidden fragments before fetching material textures. A visible
wall only fetches its own strips, including when a crossfade is active.
Use the haze captured for each uploaded image and blend it with the same
progress as the texture. A preview packet may arrive several frames before
its pixels are visible.

## Design goal

The renderer must show one closed ring while Minecraft loads only an ordinary
nearby chunk radius. Real chunks remain the source of truth near the player;
the rest of the ring is a lightweight visual LOD anchored to canonical world
coordinates.

The active rendering stack is:

```mermaid
flowchart TD
    A["Canonical real chunks"] --> B["Terrain vertex shader bends vertices"]
    B --> C["Curved section frustum keeps visible chunks"]
    D["Partial or complete terrain atlas"] --> E["Static cylindrical GPU mesh"]
    E --> F["Texture-backed far ring in celestial pass"]
    F --> G["Real chunks draw over near portions"]
    I["Vanilla world clock"] --> J["Small fixed sun tone and intensity"]
    K["Vanilla cloud cells"] --> L["Exact cylinder cloud shader"]
```

## Sharing geometry with shaders

`RingFrameUniformsMixin` publishes a separate 192-byte `RingWorld` UBO from
GameRenderer. Minecraft's stock Globals layout and publisher remain unchanged.
The private block holds geometry, handoff/detail/atmosphere, Atlas lighting,
water sprite bounds and distortion parameters; see
[the shared compatibility contract](SODIUM_COMPATIBILITY_2026_10_13.md).
The sky pass captures its level, eye and immersion with the extracted sky state.
The Atlas supplies that eye in the translation column of its own dynamic texture
matrix. A second dry camera gets a separate RingWorld uniform buffer and shares
the resident mesh and textures. Each buffer is uploaded on its first use and whenever any packed byte changes. A submerged camera skips the draw. The client
session releases those assets on teardown. [Native view and shader-pack checks](COMPATIBILITY.md#active-sky-views-and-sodium-bindings).

Terrain/cloud entry points live in RingWorld's namespace and include the private
`render_uniforms.glsl`. Matching material pipelines bind both vanilla and private
uniforms. Optional renderer adapters consume the same shared contract.

The actual render camera controls submerged Atlas visibility. If its fluid is
WATER, `RingSurfaceTextureRenderer.render` returns before preparing/drawing the
distant surface. Existing GPU buffers remain available for resurfacing. Real
chunks retain Minecraft's normal underwater fog. A submerged reload may clear
Atlas buffers; they rebuild normally after resurfacing. This is loader-neutral,
requires no Sodium-specific hook and changes no above-water shader, coverage,
geometry or depth policy. The opt-in `ringworld.captureUnderwater` fixture checks
actual fluid state and above/submerged/near-surface/resurfaced/reload recovery in
a disposable world; normal rendering fixtures remain unchanged.

## Real terrain curvature

Atlas surface colour sampling is server-authored. Water, grass, and foliage
combine biome tint with representative vanilla texture luminance. Mycelium is
special-cased to the measured mean of the vanilla 26.1.2 top texture
(`#6F6365`) because its generic map colour is a much more saturated purple
than the block players see. Atlas format 7 deliberately invalidated older
pink mycelium caches; resource packs do not currently change this server-side
representative colour.

`assets/minecraft/shaders/core/terrain.vsh` reconstructs:

- canonical vertex position from section-local position and `ChunkPosition`;
- exact camera world position from integer `CameraBlockPos` minus
  `CameraOffset`;
- camera-local cylindrical position using the shared formula in
  `RingGeometry`.

The subtraction sign on `CameraOffset` is critical. Adding it doubles
sub-block camera movement and creates a snap at every block boundary.

Geometry uses the curved chord position, while fog distance is the greater of
curved distance and original intrinsic surface distance, multiplied by 1.02.
This keeps the last real chunks atmospheric without raising a dense fog wall.

The matching `terrain.fsh` retains vanilla texture sampling, alpha cutout, and
fog, then adds the visible half of the live/LOD cross-fade.
`RingRenderProfile` publishes the exact transition endpoints consumed by both
sides. The complete-ring
surface is rendered earlier, behind terrain, so proxy alpha alone cannot show
through opaque chunks. In the current profile, from 90% to 102% of effective
view distance, a fixed 8x8 ordered screen-space threshold progressively
discards live terrain fragments and reveals the aligned proxy underneath.
The ordered coverage removes the irregular hash speckle, but moving silhouettes
can still show screen-door shimmer. This preserves the opaque terrain
pipeline and depth behavior. The effect is
strictly guarded by the RingWorld activation marker; Nether, End, menus, and
ordinary worlds retain the vanilla fragment result.

Distant Horizons uses a different technique for its vanilla-to-LOD handoff:
its fade shader composites the rendered Minecraft colour and depth with a
separate LOD colour/depth image. That permits a continuous colour blend instead
of discarding individual terrain pixels. Reaching the same result here would
require an additional depth-aware composition pass after live terrain, with
careful treatment of transparent terrain; it is separate from the ordered
coverage change above. See the upstream
[vanilla fade shader](https://gitlab.com/distant-horizons-team/distant-horizons-core/-/raw/main/core/src/main/resources/assets/distanthorizons/shaders/fade/gl/vanilla_fade.frag)
and [renderer](https://gitlab.com/distant-horizons-team/distant-horizons/-/raw/main/common/src/main/java/com/seibel/distanthorizons/common/render/openGl/postProcessing/fade/GlVanillaFadeRenderer.java).

### 26.3 transition checkpoint (2026-09-26)

The active 26.3 shader uses one distance-atmosphere curve for both live terrain
and the Atlas. It removes the previous mix between vanilla render-distance
fog and Atlas colour: that mix could first wash land pale and then clear again
across the handoff. The 26.3 Globals adapter publishes a clear near reveal
(1.0) and visual profile 7; near haze ramps in with the detail transition
rather than appearing at full strength at the beginning of the Atlas. Far
reveal/haze targets, environmental fog, and the accepted proxy depth mapping
remain intact. Older adapters retain profile 6.

Real water becomes gradually opaque from the proxy-fade start (68% of view
distance) to the live-fade start (90%), before the existing coverage fade.
This removes underwater detail progressively instead of losing kelp and seabed
at the opaque Atlas-water boundary. The same blend eases water RGB toward
biome/light-tinted colour at 0.58 luminance, matching the server Atlas water
sampling and avoiding a bright textured stripe before the flat distant water. Both still and flowing water are identified
by their current block-atlas sprite bounds, published in two appended Globals
vectors and resolved again after resource reloads. Glass, ice, and nearby water
are not selected by colour heuristics. All OIT passes receive the same modified
water alpha. Atmospheric colour is applied before OIT accumulation so fog is
premultiplied with the surface instead of brightening transparent edges.

The owner accepted this 26.3 visual checkpoint on 2026-09-26. It is not a full
composition pass: the live coverage dither, material-colour differences, and simplified
Atlas silhouettes can still be visible. No extra render pass or terrain-texture
sample was added. Comparison evidence is in `logs/live-seam-capture`.

### Accepted Atlas ocean colour trial (2026-09-26)

The owner accepted the appearance of this reversible 26.3 shader trial. It lifts Atlas ocean RGB by 15% after a
12% blend toward its brightest channel. This gives the distant water a lighter,
less saturated colour while retaining the biome hue. Real-water shading,
opacity, geometry, and lightmap behaviour are unchanged by this trial.

The current Atlas has no water material flag. To avoid changing arbitrary blue
surfaces, this prototype restricts the correction to colours close to the five
vanilla ocean colours at the existing 0.58 sampling luminance, near Y=63, and
excludes walls and explicit steep faces. It is still a colour/height heuristic:
similarly coloured blocks at sea level may match, and custom water colours or
sea levels are not covered. Do not treat this as release-ready material
classification; a retained colour change needs an authored water mask. The
shader-only trial immediately affects cached Atlases without modifying them.

## Curved frustum

Vanilla CPU culling happens before the vertex shader and initially sees flat
chunk bounds. A flat parent octree box can be outside the camera even when its
curved children rise into an upward view.

`CurvedRingFrustum`:

- conservatively descends every octree branch;
- transforms each 16-block section AABB into an exact cylindrical envelope;
- performs ordinary frustum testing on that envelope.

This avoids upward-looking chunk pop without drawing every section. When
changing the terrain transform, update `RingGeometry.toCameraLocalBounds` and
the shader together.

### Section occlusion

Frustum culling is not the only CPU visibility decision. Vanilla also
propagates renderable sections through a six-direction graph and consults each
section's flat opaque-face visibility matrix. A mountain can stop that graph
even when the cylindrical transform later bends sections behind it into the
camera's view.

While a RingWorld Overworld is active,
`ChunkRenderingDataPreparerMixin` forces the graph onto vanilla's supported
non-occluding traversal path. The client still applies normal render distance,
the curved section frustum, mesh-layer culling, and GPU depth testing. Nether,
End, and non-RingWorld sessions retain vanilla smart occlusion.

## Finite-edge section meshing

Before a section reaches frustum testing, vanilla requires all eight
horizontal neighbour chunks to be full and lit. The outward neighbour of a
finite rim is deliberately nonexistent, which otherwise leaves genuine
cobblestone blocks collidable but permanently unmeshed.

`ChunkBuilderBuiltChunkMixin` treats a neighbour as ready only when its chunk Z
lies outside the configured finite band. Existing interior neighbours still
use vanilla's full-chunk and lighting test. The renderer region then receives
Minecraft's empty client chunk for the exterior side and emits the exposed rim
faces normally.

## Configurable rim appearance

Saved rim styles select thickness, palette, pattern, and top-edge decay. The
decay sampler varies deterministically across both ring longitude and the
wall's inward thickness. Broad, smoothly interpolated structural-failure zones
contain smaller fracture clusters and lightly chipped edges; the exposed faces
weather slightly faster than the protected core. This produces coherent rubble
instead of either repeated full-width cuts or independent per-block noise. Each
affected column remains top-connected, so decay never creates arbitrary internal
holes. The
material sampler is deterministic and periodic in canonical X, but it does not
repeat on the former fixed 16-block horizontal or 128-block vertical tiles.
Layered coordinate-hashed coarse, medium, and block-scale noise breaks up every
selectable pattern. Masonry, panels, gradient, and hybrid keep distinct
identities while their widths, offsets, wear, and material clusters vary by
region. Clustered and strata IDs remain readable only for existing worlds; new
worlds and the appearance editor do not offer them.

The Industrial palette samples sea lanterns with a separate per-mille accent
hash. Its one-in-one-thousand (0.1%) rate is deterministic and periodic at the
seam, while the ordinary 100-value palette roll remains available for the
dominant deepslate, basalt, tuff, and copper materials.

Decay uses separate non-interpolated fracture and depth samples. It removes
only columns connected to the top edge, producing irregular crenellation,
crumbling shoulders, and occasional deep notches without opening arbitrary
cavities through the wall face. The same loader-neutral sampler is used by
world generation on Fabric and NeoForge.

## Rigid objects and interaction overlays

Terrain vertices bend continuously in the chunk shader. Entity models, block
entities, block-breaking overlays, and selection outlines are separate rigid
render passes, so leaving their vanilla camera-relative translation unchanged
makes them rise out of the ground as the player approaches.

`RingObjectTransform` owns their shared loader-neutral pose:

1. recover the object's intrinsic anchor from camera position plus vanilla
   render delta;
2. map that position through `RingGeometry.toCameraLocal`;
3. rotate the model about local Z by its tangent-frame angle.

`EntityRenderManagerMixin` applies it at the common entity submission point.
`LevelRendererMixin` applies the same pose to block-entity submission,
block-destruction overlays, and hit outlines. The local player has zero tangent
delta, so controls and camera orientation remain vanilla. Nether, End, and
non-RingWorld sessions retain the untouched flat transforms.

## Complete-ring texture

`RingSurfaceTextureRenderer` is the active distant surface implementation.

### Source data

The server atlas contains the exposed top-face height and RGB of the actual
highest generated surface block every eight blocks. `ChunkAccess.getHeight`
already returns that block's Y coordinate; the sampled state uses that exact Y
and the mesh height is its top face at Y+1. Water, grass, and foliage start with
their biome tint, then apply an average block-texture luminance so the tint is
not mistaken for the finished lit pixel colour. Other blocks use their map
colour. Rendering begins as soon as current-world Atlas metadata arrives. A
zero-cell or partial Atlas uses an opaque, deterministic world-hash fallback.
Generated surface colours propagate into nearby unknown areas through a smooth
confidence falloff, so forest, ocean, desert, snow, and other real palettes
flavour the placeholder without adding a biome payload or generating chunks.
Atlas completion also controls a temporary haze: zero coverage replaces 88%
of proxy terrain colour with Minecraft's live fog colour, 50% coverage halves
that amount, and verified completion removes it exactly. The value interpolates
with each texture revision rather than changing in visible percentage steps.
Atlas format 4
records the original highest-block tint semantics. Atlas format 5 additionally
falls back to the sampled block's map colour when a dedicated server's
client-owned grass/foliage colormap lookup returns zero. This invalidates the
black format-4 dedicated-server caches automatically while retaining true
biome tint on integrated servers where the colour maps are loaded.
Atlas format 6 retains those colour/height semantics and adds a durable
surface revision. Changed tiles update the same texture/mesh; the revision is
committed only after the ordered tile batch arrives. Incomplete atlas updates
publish at most once per second. Changes to an already-complete atlas publish
after three quiet seconds, or after a ten-second maximum delay under continuous
churn, so a revision burst causes one GPU refresh rather than one per tile.
Atlas format 7 replaces pink mycelium map colour with its measured top-texture
colour. Atlas format 8 adds an independent 0–15 exposed block-light channel.
The GPU texture keeps terrain RGB as albedo and carries light intensity in
alpha; mip generation averages those channels independently so unlit cells do
not darken or disappear.

The terrain-height mesh terminates at the two playable inner rim faces. The
closed style-derived rim mesh remains active after Atlas completion instead of
being replaced by top-surface samples: a height-field Atlas cannot represent a
vertical wall, and connecting its wall-top sample to adjacent ground creates a
false grey ramp. A hidden half-block overlap beneath each inner face prevents a
projection/depth crack without sampling wall colours into the terrain. Real
chunks still replace this proxy near the player. A
wall-specific live-edit overlay is the planned path for reflecting distant rim
construction and damage without reintroducing height-field distortion.

### World lifecycle

The visual surface is world-owned even though `SkyRenderer` and its static GPU
resources can survive a return to the menus. On disconnect and again when a
new settings payload is accepted, `RingWorldClient` closes the buffered texture
and mesh before clearing/installing client state. `RingSurfaceTextureRenderer`
also refuses to draw unless the current session's Atlas identity exists.

A newly generated world therefore shows real chunks, atmospheric effects, and
only its own available atlas regions while generation runs. It must never
display the previous world's ring. Verified completion performs one transition
to the full-detail texture and terrain-height mesh. Later complete-atlas
revisions may refresh that texture; only a changed surface-height fingerprint
rebuilds the detailed mesh.

### GPU texture

Texture sampling, relief shading, mip construction, and `NativeImage` filling
run asynchronously from an independent atlas snapshot. The render thread only
accepts a result whose geometry, world hash, and visual revision still match,
then performs the GPU upload; stale or abandoned images are closed. A session
clear invalidates in-flight generations before destroying the previous GPU
resources.

While generation is incomplete, the client keeps each published GPU texture at
bounded source-atlas resolution. Missing
samples remain opaque fallback pixels, known colours influence only a bounded
distance, and the reference-height mesh carries temporary closed wall prisms at
both finite edges. Each prism includes its inner face, outer face, and top; it
therefore cannot expose the former open-backed curtain when viewed from above
or outside the band. Each publication retains the previous GPU texture and
cross-fades to the new revision over 750 ms; no CPU texture is uploaded per
frame. The old texture is released when the fade completes or the session
ends. Temporary wall vertices use V coordinates outside the terrain range.
The shader derives up to five map colours directly from the same block-state
palette used by real wall generation, then applies the saved pattern and world
seed. Every supported custom palette/pattern combination therefore updates the
Atlas wall automatically instead of falling back to a hard-coded green or
cobble surface. At completion all
fallback influence, generation haze, and temporary returns disappear as
the client bilinearly expands into the dimension-aware,
quality-bounded size:

```text
texture columns = min(circumference, 4096)
texture rows = min(width, 1024)
```

The 2048×416 development ring therefore gets a 2048×416 image from 256×52
source cells. Height gradients and local relief apply restrained terrain
shading before upload. The renderer also constructs an explicit box-filtered
mip chain with periodic X sampling and clamped Z sampling. The GPU sampler uses
repeat U, clamp V, linear magnification/minification, and mip filtering.

When either source dimension at a mip level is odd, the worker averages the
area each source texel occupies in the destination. For example, the 13 → 6
step of a 416-block-wide texture includes the last strip at the positive-Z
rim. The same rule preserves the last longitude column at the X wrap. Terrain
filters block light separately from RGB. Wall textures weight RGB by opacity.
Even levels retain the four-sample filter.

The 26.3 wall colour atlas now also uses distance-filtered mipmaps; its old
single-level nearest sampler made contrasting block colours shimmer under
camera movement. The worker builds alpha-weighted mips (decay holes do not
add black to the colour average), stopping at one row per wall face. Each of
the four strips has a power-of-two height. The shader clamps each sampled mip
to that strip before blending adjacent levels, preventing inner/outer faces
from bleeding into one another. Circumference coordinates stay unwrapped
until the repeat sampler, avoiding a derivative spike at the ring seam.
The existing decay alpha cutoff and continuous proxy depth mapping are retained.
The 26.1/26.2 source adapters now use the same four-strip mip policy; runtime
parity verification is pending before the 1.3 release.


### Mesh

The mesh targets one segment or band per eight intrinsic blocks and applies
fixed quality caps:

```text
segments = min(ceil(circumference / 8), 2048)
bands = min(ceil(width / 8), 128)
vertices = segments * bands * 6
```

During generation one reference-height mesh is reused while alpha reveals new
cells; tile arrival does not rebuild it. Completion performs one transition to
the detailed mesh. Later complete-atlas revisions reuse it when their
surface-height fingerprint is unchanged and rebuild it only when sampled
relief changes. Each final vertex uses the sampled terrain height to vary its
radius. `RingSurfaceMesh` first samples one shared `(segments + 1)` by
`(bands + 1)` lattice, then repeats those exact float values into the
unindexed triangle list. Interior neighbours therefore share identical
positions and UVs. The two periodic seam columns share an exact physical
X=0/C position but retain distinct U=0/1 coordinates for texture repeat.
Texture U is
canonical X/circumference; V is the finite width coordinate. The mesh exists
in one global ring-centred model. Visual profile 5 raised the circumference
cap from 512 to 2,048 so the default 16,384-block ring no longer stretches
eight-block atlas heights across 32-block triangles. That production mesh is
393,216 vertices (about 9 MiB at the declared 24-byte vertex stride).

Incomplete-atlas texture revisions continue to reuse the flat
reference-height mesh. Each asynchronous texture build carries its own
immutable `RingTerrainAtlas` snapshot back to the render thread; the matching
complete mesh is built from that exact snapshot, never from a live atlas that
may have advanced while pixels were prepared. Once complete, later committed
surface revisions update the texture while the snapshot's height fingerprint
decides whether relief also needs rebuilding. Colour-only changes therefore
reuse the existing mesh, while edited heights cannot leave stale relief under
current texture pixels.

Walking does not rebuild the mesh. Per frame, the renderer:

- translates the centre by camera radius and width offset;
- rotates the global ring by negative canonical camera angle;
- supplies actual view distance, circumference, camera X phase, and camera Z
  to the custom surface shader;
- binds Minecraft's current lightmap beside the canonical terrain texture;
- draws with culling disabled, translucent colour blending, and depth writes
  enabled. Depth testing uses LEQUAL in 26.1 and GEQUAL with reversed depth
  in 26.2/26.3.

It runs during celestial rendering. `RingRenderProfile` clamps every handoff
endpoint to the same physical half-circumference, including when a requested
view distance reaches the whole ring. The fragment shader derives shortest
periodic intrinsic surface distance from the global cylinder vertex angle.
Minecraft's normal level projection cannot contain the production cylinder:
at 28 chunks its far plane is about 1,792 blocks, while the 16,384-block
circumference has a roughly 5,215-block surface diameter and a centre-camera
distance of more than 5,200 blocks to the far width edge. This appears most
aggressively while looking tangentially along the ring; looking radially
straight up exercises a different projection extreme.

The complete-ring vertex shader therefore leaves clip-space X, Y, and W
untouched and clamps only positive-W Z values that would cross the far plane.
The apparent angular size and physical curvature remain exact, vertices behind
the eye retain normal frustum clipping, and the correction cannot cause more
real chunks to load. The proxy renders in the sky stage and fades its depth
from the backend far plane with opacity, so an almost-transparent proxy does
not occlude nearby authoritative chunks.

The 26.3 pipeline writes proxy depth during the live-terrain handoff. Its
fragment shader reconstructs depth from the projection and reciprocal clip W,
then joins the native depth curve continuously to an ordered infinite tail
at the actual vertex-clamp boundary. A fixed 1024-block correction left a
flat-depth band before that distance (roughly 672–1024 blocks with the current
OpenGL projection). Reconstructing each fragment also avoids interpolation
errors in triangles that straddle the clamp boundary.

The atlas begins revealing beneath the last 24% of loaded distance. More than
half of its terrain signal remains at the nominal chunk edge, then rises
smoothly toward full strength by 1.25 times the view distance. Its opacity
follows an independent cross-fade: the proxy is fully absent within 68% of
view distance and is effectively opaque by 98%. This ensures the live-terrain
dither reveals terrain rather than translucent fog over sky, while still
keeping the proxy absent from the player's local interaction area.
The proxy remains absent locally, preventing a duplicate visual surface over
nearby rim walls or exterior void. The live terrain fog-distance boost is only
1.02 so its haze remains close to the terrain rather than forming a raised
curtain. Far-distance haze remains restrained. Reveal strength, haze endpoints
and exponent, and the curved-cloud fade are named values in versioned
`RingRenderProfile` policy rather than shader literals. Real chunks remain
authoritative geometry.

Visual profile 5 retains profile 4's terrain reveal of 0.52 toward 0.98 and
distance haze of 0.04–0.16, keeps proxy opacity at 68%–98% of effective view
distance, and retains complete-cylinder far-depth handling. Its policy change
is the higher production circumference-mesh cap described above. Geometry-derived
matrix captures showed that the older
0.32 reveal/0.07–0.22 haze policy produced a conspicuous fog-colour belt, and
that the profile-2 72%–118% opacity span still composited too much sky through
the proxy at the nominal chunk edge.

The 2026-08-01 port review retained profile 4 after matched 6/12/28-chunk and
production-size captures. An unordered screen-pixel hash was tested as a
replacement for the deterministic interleaved-gradient terrain threshold, but
its salt-and-pepper grain was more visible than the existing fine dither and
was reverted. The accepted comparison and performance measurements are in
[`VISUAL_HANDOFF_REVIEW_2026-08-01.md`](VISUAL_HANDOFF_REVIEW_2026-08-01.md).
The later production 6/12/28 matrix and profile-5 mesh comparison are recorded
separately in
[`ATLAS_VISUAL_BASELINE_2026-08-01.md`](ATLAS_VISUAL_BASELINE_2026-08-01.md).

### Water and weather at the terrain handoff

[Western lake before and after at 12 chunks, with a 22-chunk reference](media/water-handoff/lake.jpg)

Live water seals over the 68–90% band using the same three-dimensional
distance as Atlas coverage. This matters when the camera is on the rim above a
lake. The shader blends the water's contribution to the final pixel as opacity
increases. The previous straight RGB blend brightened the partly transparent
water. The GPU and the Atlas texture worker use the same biome-relative tint.
Existing saved water samples work immediately with the new client.

From above a deep reef, the sightline through translucent water can reach the
end of the live seabed while the water surface is still well inside render
distance. The far Atlas wall used to show through that opening. For flat mesh
quads whose entire sampled footprint is water, the Atlas now draws the water
colour behind the live terrain. The backing sits at 98% of
the distance where live blocks begin fading, then moves up to the Atlas
surface through the handoff. Nearer coral and sand still draw in front.
Once the arrival fade finishes, the backing also covers nearby water where
a shallow sightline can run past the loaded bed. Live water keeps its native
transparency until the surface reaches the ordinary transition band.
The shader no longer estimates seabed distance from the world bottom. Mixed
shoreline cells retain the ordinary handoff, and a submerged camera still
skips the Atlas. This reuses the existing mesh, draw pass and saved water
coverage. No Atlas regeneration is needed.

[Large-ring reef before and after](../experiments/two-layer-atlas/large-review/reef-water.jpg).
The same camera on NeoForge 26.3, Medium LOD, 12 server chunks, was captured
twice per build, with ordinary colours and with only the Atlas rim marked
magenta. In the underwater crop, 42,457 of 174,258 pixels matched the wall
colour change before the fix and eight afterward, with water animation running.
The exposed rim control returned 17,226 marked pixels in each build.

At the reef, the live water surface adds its biome tint even when the
background already contains the finished Atlas water colour. This produced a
bright cyan arc. The renderer now shades the submerged background at 30% of
its surface albedo and restores the full colour over the final fifth of the
water-sealing interval. Teleport coverage restores the full fallback colour
as destination chunks load. The native water opacity, reef lighting and
wall-occlusion depth still use the same paths.

At the same 12-chunk Large-ring bay viewpoint, the peak brightness above the
surrounding water fell from 16.44 to 1.36 on a 0–255 scale. The measurement
uses the central 80 columns of an 800 × 450 frame and interpolates between the
water on either side of the band. At the earlier reef viewpoint, colouring the
Atlas wall magenta produced zero strong marker pixels in the underwater crop
and 17,226 on the exposed rim. Both checks used the packaged NeoForge 26.3
client with Medium detail.

[Bay before and after](../experiments/two-layer-atlas/large-review/water-band.jpg) · [Historical two-layer trial and measurements](../experiments/two-layer-atlas/README.md)

At the edge of live terrain, Minecraft also applies environmental fog. The Atlas
now carries that colour across the boundary for land, water and walls. Its fog
distance is capped at the live fade end, and its contribution tapers to zero at
twice that distance. Both surfaces apply the same rain haze curve. This reuses
the existing fog uniforms and one slot in the RingWorld uniform block. The pass
count, texture sampling, chunk generation and Atlas storage format stay the same.

For shallow water, the server now searches the same column up to seven blocks
below the surface. An opaque bed contributes reflected colour, strongest at one
block and fading with depth. Aquatic plants can sit between the water and its
bed. The result fits in the existing surface RGB. Existing worlds can update
visited chunks normally or run `/ringworld atlas recolour` for saved terrain.

On a camera jump of at least 16 blocks between frames, keep the Atlas visible
behind the destination. Check for resident chunks inside the ring and an empty
section-render queue at most ten times per second while waiting. Once ready,
fade the temporary cover over 350 ms. Only the colour coverage increases:
normal proxy depth still lets real blocks draw in front. Newly arrived native
sections use their material colour over the fallback instead of fading from
sky-coloured fog. This requires an available Atlas mesh.

On NeoForge 26.3 a cold 954-block teleport was captured on copies of the same
complete 2,048 × 128 ring (seed 255, noon, Medium LOD). At 12 chunks, the
central lake region was 93.7% sky on arrival and at 0.5 seconds before the fix,
and 0% in both samples afterward. The region was x=1110–1379, y=800–1359 in
the 2560 × 1440 captures, with each RGB channel within four of the sky sample
at (8,8). For the settled shoreline (x=1270–1509, y=420–509), mean absolute
channel error against the 22-chunk real-terrain reference fell from 11.96 to
5.87 on the 0–255 scale. These are measurements of this viewpoint.

[Shallow shoreline comparison](media/shallow-water-teleport/shallows.jpg) ·
[First destination frame](media/shallow-water-teleport/arrival.jpg)

### Shallow shelves and partial Atlas handoff

When live water seals, it samples the displayed Atlas at the same world position.
A complete texture from the current world supplies the bed-reflected colour,
lit by the live sky lightmap. Water keeps the biome fallback while the texture
is unavailable. Sampling mip level zero explicitly avoids unstable derivatives
where water and dry fragments share a quad. The opacity band remains 68–90%.

Low and Medium can reduce the terrain mesh while retaining finer texture
detail. Mixed shoreline cells take their texture colour from the source
footprint, tinting wet samples individually. The light channel also uses that
footprint. When several source samples map to one texel, half the peak plus
half the mean keeps small bright sources local. When a partial Atlas arrives
ahead of its seed preview, received cells supply colour and height immediately.
Only missing cells use the neutral placeholder.

Cliff material still comes from the sampled column. At a chunk boundary, an
existing adjacent Atlas height or a resident neighbour supplies the drop. The
X lookup wraps and the Z lookup stops at the rims. This requires no new chunk
tickets. The existing `/ringworld atlas recolour` pass can refresh side colours
from saved terrain. The texture and partial-preview changes work with existing
Atlas data.

The [paired in-game comparisons](media/atlas-shoreline-handoff/index.html)
include twenty positions across one shallow shelf, a real-terrain reference
at each position, separate shallow/deep measurements, and the four other
handoff cases.

### Medium sample alignment

Medium keeps the block at local (1, 1) in each two-by-two group. Its physical
centre is 1.5 blocks from the group origin along both X and Z. The terrain mesh interpolates around that position. Medium resolves each
GPU colour texel from the original block footprint, so a bank inherits the
material at its world position. Steep-face UVs,
dry-slope classification and the rim mesh cache key use the same sample origin.
The mesh still closes at the physical X seam and still clips to the two inner
wall faces. Existing Atlas files already store the required samples.

[Twenty matched shoreline positions](media/medium-atlas-alignment/shelf.webp) ·
[Fixed midpoint, before and after](media/medium-atlas-alignment/midpoint-flip.webp) ·
[Wrap and both rims](media/medium-atlas-alignment/rim-seam.jpg) ·
[Per-position measurements](media/medium-atlas-alignment/measurements.csv) ·
[Original water comparison](media/medium-atlas-alignment/fixed-frame-water.csv)

The seed-255 test used 20 identical positions at 12 chunks with a 22-chunk
real-terrain reference. All three clients fell back to vanilla animation when
Minecraft rejected the original frame-zero pack during reload. In that animated
comparison, mean absolute RGB channel error fell
from 3.12 to 2.87 for the shelf and rose from 3.76 to 3.85 for darker water
(0–255 scale). At the last eleven positions the shelf improved from 4.14 to
3.74. With normal animation the stone-edge error rose from 3.87 to 4.01.
Six additional native views covered the wrap and both rims.

### Submerged ledges at the terrain handoff

A real water surface shows the lakebed below it. The Atlas stores the colour
from that column on the water surface, so at a grazing angle the shelf can
appear displaced as the native water becomes opaque. With a complete colour
texture, the shared water shader keeps the native bed visible longer in the
overlap. It blends from the original opacity curve when looking straight down
to its cube at grazing angles. Water still becomes opaque before native chunk
coverage starts to drop. Distant Atlas-only water still has a single surface.

On seed 255, the 20-position west-facing shoreline run used NeoForge 26.3,
Medium LOD, and 12 chunks for both builds. The same 20 views at 22 chunks
supplied the real-terrain reference. Water, kelp and seagrass sprites repeated
their first vanilla frame across the original animation strips. Reload logs
and saved client options confirmed the test pack remained active in each run.

| Measurement | Before (#317) | After |
| --- | ---: | ---: |
| Darker water, mean absolute channel error (0–255) | 3.240 | 2.837 |
| Shallow shelf, same measure | 2.357 | 2.133 |
| Submerged ledge, mean vertical contour error (pixels) | 3.067 | 2.865 |
| Exposed stone edge, mean absolute channel error | 4.010 | 4.010 |
| Sky-coloured pixels in the water sampling window | 0 | 0 |

The contour check used 3,141 reference columns containing a shelf-to-dark-water
step, looked for its strongest vertical drop within ten pixels, and assigned
eleven pixels of error to unresolved columns. Across the farthest eleven views
the contour error went from 4.393 to 4.101 pixels. At the final six positions
both builds produced identical water scores. The recalibrated opacity helps
where live chunks still contribute.

[Before, after and real terrain at X 182.5](media/submerged-ledges/handoff.png) ·
[All 20 positions](media/submerged-ledges/all-positions.webp) ·
[Per-position measurements](media/submerged-ledges/measurements.csv)

### Lighting and colour matching

The atlas stores terrain albedo rather than a permanently lit screenshot. The
surface fragment shader samples Minecraft's live lightmap at the exact texel
for maximum sky light and zero block light, then multiplies the atlas colour by
that RGB value. The topmost heightmap surface represented by each atlas sample
is normally sky-exposed, making this the closest live-chunk lighting case
available without storing block geometry.

This keeps the proxy synchronized with the client's current day/night
exposure, visual sky tint, weather response, gamma, lightning flashes,
darkness, and night vision. It replaces the former grey scalar whose full-night
floor was 65%, which left the far ring bright and saturated while real terrain
became dark blue-green. Format 8 adds a separate server-authored exposed
block-light value. At night the surface shader reveals it as a restrained warm
additive glow; during daylight that layer fades to zero and does not recolour
terrain. Server surface invalidation expands to the vanilla 15-block light
radius, so placing or removing lamps republishes nearby Atlas cells. This is a
coarse surface illumination LOD, not per-block shadowing or transparent-light
geometry.

For development comparison, both loaders register the client-side command
`/ringworld ringlights`. Development clients start on the owner-approved
raised-peak Gamma
profile. `show` reports the active process-local profile, `reset` restores the
established midpoint curve, and
`/ringworld ringlights <falloff> <peak>` immediately
applies the tighter Gamma curve with those values. The startup defaults are
falloff `2.0` and peak `1.25`; explicit values are bounded to `0.5–6.0` and
`0.1–3.0`. These controls update the trailing
RingWorld Globals UBO every frame, so they require neither an Atlas rebuild nor
a server restart. They are deliberately not saved and do not change gameplay
light, server state, or other players' rendering.

### What the texture is not

It is not:

- a block mesh;
- a collision surface;
- a source of entities or structures;
- a transparent-layer capture;
- a replacement for live chunks.

Trees, foliage, water surfaces, buildings, and individual blocks reduce to
top-surface colour and height. Biome tint, live full-skylight exposure, relief
shading, periodic filtering, mipmaps, and the fog-colour reveal improve
recognition and motion stability, but the image cannot become geometrically
identical to live blocks from this two-field atlas alone.

## Clouds

The vanilla volumetric cloud cell data is retained, but
`rendertype_clouds.vsh`:

- reads the deck base from synchronized layout (`wallTopY + 8`);
- reconstructs canonical camera and cell phase;
- bends cell vertices using the same circumference, surface reference, and
  physical centre as terrain;
- consumes the shared profile's view- and circumference-bounded fade before
  the local cloud layer can wrap into a complete tube.

The paired `rendertype_clouds.fsh` reconstructs intrinsic world Z and discards
fragments outside the inner faces of both rim walls. `RingCloudBounds` derives
the exact face planes from geometry and rim thickness, so straddling cloud
cells are clipped rather than admitted by their centres.

The eight-block cloud clearance is a named fixed design value validated before
world creation. Saved wall height therefore moves the wall and cloud deck
together. `RingRenderProfile` computes the cloud fade from effective view
distance and caps it to 12% of circumference, so short rings cannot turn an
ordinary local deck into a visible barrel.

Far-field cloud systems are only implied by atmospheric rendering; the atlas
does not encode weather volumes.

## Selectable sky and light source

The default atmosphere retains the established central-star presentation:

- vanilla moving sun rendering is suppressed;
- moon rendering is suppressed;
- the star mesh is counter-rotated by canonical ring longitude, anchoring it
  in physical space instead of to the player's local frame;
- the sun direction is computed from the camera to the physical ring centre;
- moving across the finite Z width tilts that direction correctly;
- the sun is redrawn after the ring surface so it appears in front;
- both `30.0` half-width constants in vanilla `renderSun` are replaced with
  `3.0` only for the RingWorld redraw, shrinking the original Minecraft sun
  from roughly nine degrees across to about 0.9 degrees.

Completing a lap restores the same star orientation. Moving half a
circumference rotates every stellar direction by 180 degrees in the local
tangent frame, so a cluster below the player on one side is overhead from the
opposite side.

The saved, server-owned sky profile has two independent selectors. **Sky** is
Atmosphere, Night (dark with stars), or Void (near-black without stars).
**Sun** is Small, Large, or None. Operators can change either field live; the
server broadcasts the resulting profile without rebuilding the terrain Atlas
because sky presentation is not terrain identity.

The distant ring proxy normally blends toward Minecraft's live fog colour at
its handoff and width edges. In Night and Void that atmosphere-coloured target
appears as a pale outline. The ring shader therefore receives the saved
backdrop ID and blends proxy edges to the exact dark backdrop colour in those
two modes; Atmosphere retains ordinary fog matching.

Vanilla's flat sky discs can expose a horizon boundary even after suppressing
sunrise/sunset glow and the black bottom disc. RingWorld now skips the upper
sky disc and removes its added lower-disc draw. The framebuffer clears to fog
colour; atmospheric fog uses the live `SKY_COLOR` at **every height**, including
below the rim. This replaces the earlier blend limited to sixteen blocks below
the wall top. The background and distant surface fog share one colour without
flat disc geometry. Sun, stars, clouds and the Atlas still render. The sky
attribute follows time, biome and weather; fog distances and rain occlusion
are unchanged. Underwater, lava and powder-snow fog bypass this adjustment;
Atmosphere also preserves vanilla blindness/darkness fog colours. Nether and
End retain vanilla rendering because client ring geometry is inactive there.
See [issue #259 evidence](HORIZON_259.md).

The original Minecraft sun texture, celestial atlas, and pipeline remain in
use. `RingSkyCycle.sunVisual` maps the authoritative 24,000-tick world clock
to four smoothly interpolated keyframes:

| Time | Brightness | Tint |
| --- | ---: | --- |
| Dawn, 0 | 0.35 | warm orange |
| Noon, 6000 | 1.00 | nearly neutral |
| Dusk, 12000 | 0.35 | warm orange |
| Midnight, 18000 | 0.04 | cool blue |

The fragment colour passed to vanilla's sun draw receives that RGB tint and
alpha multiplier. A smoothstep curve connects each six-thousand-tick segment,
so there is no edge crossing or pop. Minecraft's existing sky colour,
lightmap, fog, weather brightness, stars, beds, spawning, crops, and daylight
sensors remain driven by the same world time for every combination; RingWorld does
not introduce a second gameplay clock. A dark visual backdrop therefore does
not silently change spawning or other gameplay light rules.

There is no active shadow-panel mesh or render pipeline. The removed
twenty-panel implementation and its revert checklist remain frozen in
[`SUN_RENDERING_SNAPSHOT_2026-07-26.md`](SUN_RENDERING_SNAPSHOT_2026-07-26.md).
Illumination is intentionally global rather than position-dependent.

## Render order

The intended conceptual order is:

1. background sky and stars;
2. complete ring texture, covering stars behind the structure;
3. selected fixed, time-toned light-source representation, if visible;
4. real terrain/chunks and entities as the final authoritative surface.

When diagnosing visual occlusion, inspect both call order and pipeline depth
settings. Moving the texture to a later pass can cause it to overwrite real
terrain.

## Removed predecessor code

The colour-only CPU Arch mesh and `RingVisibility` taper helpers have been
deleted. `SkyRenderingMixin` owns the selected fixed-light interception and the
active `RingSurfaceTextureRenderer` invocation. This avoids two competing
sources of transition constants.

## Visual regression checklist

Capture and compare:

- ordinary walking and sprinting for sub-block jitter;
- X=0/C crossing in both directions;
- upward views at 28 chunks;
- both apparent live/LOD bases and the zenith;
- centre and both Z edges of the band;
- wall top and void beyond the wall;
- noon, warm dusk, cool midnight, and warm dawn;
- clear weather and rain;
- opaque terrain and water/translucent surfaces at the handoff;
- movement at the handoff with no mip shimmer or canonical-UV seam;
- nearby and distant entities standing on curved terrain;
- reconnect and explicit teleport after the client chart changes.


### 1.3 material transition follow-up (26.3)

Atlas rim palettes now read representative north/south face colours from the
active block models and their CPU texture mip pixels. Alpha-weighted averaging
ignores transparent texels; tinted/missing faces fall back to map colours.
The small render-thread cache expires when the model set changes on resource
reload. Workers still receive immutable RGB palettes; GPU uploads and the
accepted wall mip/depth policy are unchanged. The older source adapters now
read the same model texture pixels; runtime resource-pack verification remains
before the 1.3 release.

Atlas format 10 stores exposed block light in the low nibble and water coverage
in the high nibble of the existing byte. Source capture and live recapture use
the surface fluid state. Display downsampling averages water coverage over its
footprint while retaining the existing height/colour anchors. Bilinear sampling
carries normalized coverage independently of light. All three rendering adapters use the shared pixel builder to
apply the accepted water tint before mip generation, and real-water fading
uses the same target. There is no blue-colour or sea-level classifier, extra GPU
texture, or per-frame material scan. Blue dry cells remain unchanged; shoreline
filtering naturally combines neighbouring water and dry samples.

Format/cache identity and metadata/tile IDs advance together (format 10, v4).
Old caches rebuild normally; world blocks and saved geometry are unchanged.
Storage remains twelve bytes per cell. Both loaders share capture, storage and
protocol. The appearance change is implemented in each source adapter, pending
older-version runtime verification.

## Ground below tree crowns and bridge decks

Medium and High draw tree crowns and decks separately from the ground
during the transition to the distant Atlas. Low uses a single surface.
At 12 chunks on a Large ring the default 2x band starts at about 131
blocks and ends at about 707 blocks. The last quarter fades back into
the distant surface. `/ringworld lod band` reports the current setting.
Setting a width from 0.5 to 2 moves the outer edge without rebuilding
the mesh.

The server checks one column per two-by-two footprint for leaves,
logs and other roofs that keep their top surface. Where the Atlas selects
the terrain under a detached build, the server checks each actual column.
This keeps one-block Ultra decks continuous without extending the roof into
empty columns. The layer still requires 2–31 blocks of air and stores one roof up to
16 blocks thick, the gap, the complementary map colour and which surface the
ordinary Atlas selected. Deeper gaps, multiple stacked decks and natural cave
ceilings retain the ordinary surface. The two spare bytes in the existing RGB
fields carry this information through saves, snapshots and multiplayer tiles.
Zero is the original single-surface representation.

On an older save, visiting chunks fills in this detail. To refresh unvisited
saved terrain, an operator can run `/ringworld atlas recolour`. New worlds
collect it during Atlas generation.

Medium samples the upper intervals at the terrain vertices. High uses
an independent grid, bounded to 8,192 columns by 128 rows, so neighbouring
ground vertices can share a recorded interval. Both layers close across
the ring. The [development review](ATLAS_REVIEW_2026-12-14.md) includes
the cost of this detail and the limits of older saves.

The client always draws one connected terrain lattice. A split vertex carries
its integer floor height alongside texture V in disjoint two-unit intervals
outside the wall markers. The vertex shader unpacks V and moves the vertex
toward the floor inside the band, easing back to the original surface at both
edges. This happens before projection, including on steep triangles with
constant upper-sample UVs. Cutting two differently elevated surfaces at one
fragment distance previously allowed both to reject the same viewing ray.

Only canopy and deck faces follow the terrain and walls in the buffer. Their
U marker (8) has a margin to tolerate interpolation error. These faces fade
at the band edges and draw near the camera, splitting at the X wrap when
necessary. Moving the camera or changing the band width does not invalidate
the mesh. Replacement
meshes upload in whole-triangle pages. Changed texture rows are staged in
batches of at most 524,288 RGBA texels, and the renderer publishes the mesh
and texture together when both are ready.

[Large-ring scene and frame-time comparison](../experiments/two-layer-atlas/default-comparison/README.md)
