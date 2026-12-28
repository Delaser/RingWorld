# RingWorld title artwork

![Citadel 07 with the low ring around the O](RingWorld-4K.png)

[RingWorld-4K.png](RingWorld-4K.png) is a transparent 4096 × 642 logo. It matches the shape of the lettering on the menu. [RingWorld-UHD.png](RingWorld-UHD.png) places the same artwork on a transparent 3840 × 2160 canvas for a video timeline. Keep the aspect ratio locked when resizing either file.

The ring tilts 19.5° above the horizontal. It passes behind the full depth of the O and in front of the adjacent letter shadows. The dark hull faces the viewer. The visible inner slopes use terrain from the Large High Atlas, seed 297.

## Reproduce the PNGs

The renderer runs independently of Minecraft and Gradle. The reference build used Node 24.24.0 on Windows x64. From this directory, install the two local rendering dependencies and verify the checked-in files.

```sh
npm install --no-package-lock
node render.cjs --check
```

Run `node render.cjs` to rewrite both PNGs. The script first reproduces the approved Orbital Menu 0.8.16 texture and verifies its SHA-256. The menu draws that 2048 × 288 texture in a 1110 × 174 rectangle. For the exports the renderer draws the glyphs and ring again at 8880 × 1392, then filters each output directly from that drawing. It checks the edges for clipping, compares the opening of the O with a plain stone letter, and checks for visible inner terrain and a dark outer surface.

The checked-in `ring-samples.bin` contains 512 × 12 samples of the terrain and hull. No save, audio or client installation is needed. To reproduce this table from the original seed 297 source exports, run `node sample-atlas.cjs <directory>` with the directory containing `large.rwgz` and `large.hullgz`. This replaces the table. Recheck the PNGs afterwards.
