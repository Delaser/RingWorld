// Optional refresh of the tiny ring colour table from the original High export.
// The default build only needs the checked-in table.
'use strict';
const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');
const assert = require('node:assert/strict');

function sample(file) {
  return zlib.gunzipSync(fs.readFileSync(path.join(process.argv[2], file)));
}

const atlas = sample('large.rwgz');
const hull = sample('large.hullgz');
assert.equal(atlas.readInt32BE(0), 32768);
assert.equal(atlas.readInt32BE(4), 512);
assert.equal(hull.readBigInt64BE(8), 297n);

// 512 longitudes by 12 lanes, with the original 160-point box filter.
// Each record contains three channel sums, signed height sum, and hull RGB.
// Keep the sums integral to retain the exact shading of the approved sprite.
const table = Buffer.alloc(512 * 12 * 13);
for (let x = 0; x < 512; x++) {
  for (let lane = 0; lane < 12; lane++) {
    const rgb = [0, 0, 0];
    let level = 0;
    for (let i = 1; i < 64; i += 4) {
      for (let j = 1; j < 40; j += 4) {
        const pos = 8 + 6 * ((64 * x + i) * 512 + 16 + 40 * lane + j);
        level += atlas.readInt16BE(pos);
        for (let c = 0; c < 3; c++) rgb[c] += atlas[pos + 3 + c];
      }
    }
    const p = 13 * (12 * x + lane);
    rgb.forEach((v, c) => table.writeUInt16BE(v, p + 2 * c));
    table.writeInt32BE(level, p + 6);
    const start = 16 + 3 * (32 * x * 128 + 10 * lane);
    hull.copy(table, p + 10, start, start + 3);
  }
}
fs.writeFileSync(path.join(__dirname, 'ring-samples.bin'), table);
