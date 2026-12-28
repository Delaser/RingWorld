// Run with Node 24. See README.md for rendering dependencies.
'use strict';
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const {createHash} = require('node:crypto');
const {createCanvas} = require('@napi-rs/canvas');
const sharp = require('sharp');
const lettering = require('./lettering.cjs');
const {ring, angle, rise, dy} = require('./ring.cjs');

const check = process.argv.includes('--check');
const hash = data => createHash('sha256').update(data).digest('hex');
const approved = '27864346c2068abb0d86e1a4d7e001eca128c8a2f2dbab7735d7319decbe736d';
const png = {compressionLevel: 9};
sharp.concurrency(1);

function draw(scale, plain) {
  const canvas = createCanvas(1110 * scale, 174 * scale);
  const c = canvas.getContext('2d');
  c.scale(scale, scale);
  lettering(c, ring(scale, plain));
  return canvas.toBuffer('image/png');
}

function resize(master, w, h) {
  return sharp(master).resize(w, h, {fit: 'fill', kernel: 'lanczos3'}).png(png).toBuffer();
}

// Compare the full O recess with a second rendering without the band.
async function verify(image, control, w, h) {
  const raw = await sharp(image).ensureAlpha().raw().toBuffer();
  const bare = await sharp(control).ensureAlpha().raw().toBuffer();
  const [x0, x1] = [632, 689].map(x => Math.round(x * w / 1110));
  const [y0, y1] = [46, 97].map(y => Math.round(y * h / 174));
  let land = 0, dark = 0;
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const i = 4 * (y * w + x);
      if (!x || !y || x === w - 1 || y === h - 1) assert.equal(raw[i + 3], 0, 'clipped title');
      if (raw.readUInt32LE(i) === bare.readUInt32LE(i)) continue;
      assert.ok(x < x0 || x >= x1 || y < y0 || y >= y1, 'ring crosses the O recess');
      const u = x * 1110 / w - 660.30718;
      const v = -u * Math.sin(angle) + (y * 174 / h - 71.5 - dy) * Math.cos(angle);
      if (raw[i + 1] > raw[i] + 16 && raw[i + 1] > raw[i + 2] + 9) {
        assert.ok(v < 0, 'green terrain on the outside');
        land++;
      }
      if (v > rise - 2 && v < rise + 3 && Math.abs(u) < 15 &&
          raw[i + 3] === 255 && raw[i + 1] < 100) dark++;
    }
  }
  assert.ok(land > 20 && dark > 80, 'missing terrain or dark hull');
  console.log(w + 'x' + h, {clearRecess: (x1 - x0) * (y1 - y0), land, dark});
}

function output(name, image) {
  const target = path.join(__dirname, name);
  if (check) assert.ok(image.equals(fs.readFileSync(target)), name + ' differs');
  else fs.writeFileSync(target, image);
  console.log(hash(image), name);
}

async function run() {
  // The original texture is packed into a 2048x288 slot. Verify that
  // production path before exporting at the actual 1110:174 display ratio.
  const reference = await resize(draw(4, false), 2048, 288);
  assert.equal(hash(reference), approved, 'source differs from the approved Citadel 07');
  await verify(reference, await resize(draw(4, true), 2048, 288), 2048, 288);

  const full = draw(8, false), plain = draw(8, true);
  const wide = await resize(full, 4096, 642);
  await verify(wide, await resize(plain, 4096, 642), 4096, 642);
  // Three pixels per design unit leaves room for titles near the safe area.
  const card = await resize(full, 3330, 522);
  await verify(card, await resize(plain, 3330, 522), 3330, 522);
  const uhd = await sharp(card).extend({
    top: 819, bottom: 819, left: 255, right: 255, background: '#00000000',
  }).png(png).toBuffer();
  output('RingWorld-4K.png', wide);
  output('RingWorld-UHD.png', uhd);
}
run().catch(err => {console.error(err); process.exitCode = 1;});
