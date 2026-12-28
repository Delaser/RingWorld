// A miniature of the seed 297 Large High Atlas. The hull faces the viewer.
'use strict';
const fs = require('node:fs');
const path = require('node:path');
const {createCanvas, Path2D} = require('@napi-rs/canvas');
const {PI, sin, sqrt, acos, floor, min, max, abs} = Math;
const data = fs.readFileSync(path.join(__dirname, 'ring-samples.bin'));
if (data.length !== 512 * 12 * 13) throw Error('Invalid ring sample table');

const phase = 224, rise = 32, angle = -.34, dy = 14, width = 10.3, overhang = 22.5;
const table = Array.from({length: 512}, (_, j) => Array.from({length: 12}, (_, k) => {
  const pos = (j * 12 + k) * 13;
  return {
    col: [0, 1, 2].map(c => data.readUInt16BE(pos + c * 2) / 160),
    level: data.readInt32BE(pos + 6) / 160,
    hull: [0, 1, 2].map(c => data[pos + 10 + c]),
  };
}));

function terrain(j, k) {
  const {level, col} = table[j][k];
  const lum = col[0] * .27 + col[1] * .6 + col[2] * .13;
  const delta = level - table[(j + 1) & 511][k].level + level - table[j][max(k - 1, 0)].level;
  const v = min(1.25, max(.8, 1 + delta * .022));
  return col.map((a, ch) => min(252, max(8,
    ((a - lum) * 1.48 + lum) * v * 1.25 + [11, 18, 19][ch])));
}

function armour(j, k) {
  const seam = j % 6 === 0 ? -14 : 0;
  return table[j][k].hull.map((a, ch) =>
    (a * .83 + [1, 12, 32][ch] + seam) * .81 - [2, 4, 11][ch]);
}

const land = table.map((row, j) => row.map((_, k) => terrain(j, k)));
const shell = table.map((row, j) => row.map((_, k) => armour(j, k)));
const ink = [5, 10, 17];

// Project a hollow cylinder. Each column spans an outer and inner ellipse.
// Only the receding inner radius can show terrain. The nearer shell and
// the wall cap hide it at both tangents.
function surface(front, c, o, top, d, scale) {
  const rx = o.w * .5 + overhang;
  const sc = scale * 1.5, span = 110, half = 78;
  const w = span * 2 * sc, height = half * 2 * sc;
  const layer = createCanvas(w, height), q = layer.getContext('2d');
  const buf = q.createImageData(w, height);
  const h = width * .5, ri = rx - 1.6, ro = rx + 1.6, stroke = 2.2;
  for (let col = 0; col < w; col++) {
    const x = (col + .5) / sc - span;
    if (abs(x) > ro + stroke) continue;
    const arc = r => rise / rx * sqrt(max(0, r * r - x * x));
    const outer = arc(ro), inner = arc(ri);
    const silhouette = arc(ro + stroke) + h + stroke, opening = arc(ri - stroke) - h - stroke;
    const phi = acos(max(-1, min(1, x / (front ? ro : ri))));
    const j = (floor((front ? phi : 2 * PI - phi) * 512 / (2 * PI)) + phase) & 511;
    const lit = .69 + .32 * sin(phi + .17);
    const split = abs(x) >= ri ? -Infinity : min(inner - h, max(0, opening));
    for (let row = 0; row < height; row++) {
      const y = (row + .5) / sc - half;
      if (abs(y) > silhouette || abs(y) < opening || (y >= split) !== front) continue;
      let color = ink;
      if (abs(x) < ro && abs(y) <= outer + h) {
        if (front) {
          if (y >= outer - h) {
            const u = (y - outer + h) / (2 * h);
            color = shell[j][min(11, max(0, floor(u * 12)))];
            if (y > outer + h - 1.1) color = [88, 105, 126];
            else if (y < outer - h + .8) color = [28, 37, 48];
          } else if (y >= inner - h || abs(x) >= ri) {
            color = y < inner - h + 1.3 || abs(x) >= ri ? [171, 195, 209] : [82, 97, 116];
          }
        } else if (y <= -inner + h) {
          if (y < -inner - h) color = [89, 109, 132];
          else if (y > -inner + h - 1.05) color = [36, 42, 55];
          else color = land[j][min(11, max(0, floor((y + inner + h) * 6 / h)))];
        }
      }
      const idx = (row * w + col) * 4;
      for (let ch = 0; ch < 3; ch++) buf.data[idx + ch] = color[ch] * lit;
      buf.data[idx + 3] = 255;
    }
  }
  q.putImageData(buf, 0, 0);
  c.save();
  c.translate(o.cx, top + d.h * .5 + dy);
  c.rotate(angle);
  c.drawImage(layer, -span, -half, span * 2, half * 2);
  c.restore();
}

function ring(scale, plain = false) {
  // Hide the rear arc behind the O's full extrusion, including its recess.
  // Both ends turn in front of the adjacent letter shadows.
  function draw(front, c, o, top, d) {
    if (plain) return;
    if (front) return surface(true, c, o, top, d, scale);
    const tile = createCanvas(256 * scale, 210 * scale), ctx = tile.getContext('2d');
    ctx.scale(scale, scale);
    ctx.translate(-o.cx + 128, 8);
    surface(false, ctx, o, top, d, scale);
    ctx.globalCompositeOperation = 'destination-out';
    ctx.lineWidth = d.edge * 2 + .9;
    ctx.strokeStyle = ctx.fillStyle = '#000';
    for (let i = 12; i >= 0; i--) {
      const outline = new Path2D();
      for (const [x, y] of o.polys[0]) {
        outline.lineTo(555 + (x - 555) * (1 - d.shrink * i / 12), y + d.depth * i / 12);
      }
      outline.closePath();
      ctx.fill(outline);
      ctx.stroke(outline);
    }
    c.drawImage(tile, o.cx - 128, -8, 256, 210);
  }
  draw.gap = 9;
  return draw;
}
module.exports = {ring, angle, rise, dy};
