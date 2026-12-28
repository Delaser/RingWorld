// The original Citadel 07 glyphs are drawn on a 16-unit grid.
'use strict';
const {Path2D} = require('@napi-rs/canvas');
const {abs, max, round} = Math;
const design = {
  depth: 29, shrink: .068, lean: .041, h: 102, w: 983, space: .84, edge: 5,
  face: ['#f3f5f8', '#c4c8ce', '#a0a9ba'], rock: '#283043', seed: 79,
};

const plate={
 R:['0,0 14,0 14,1 16,1 16,9 14,9 14,10 12,10 12,11 14,11 14,13 16,13 16,16 11,16 11,14 9,14 9,12 7,12 7,11 5,11 5,16 0,16','5,4 11,4 11,7 5,7'],
 I:['0,0 6,0 6,16 0,16'],
 N:['0,0 5,0 5,2 7,2 7,4 9,4 9,6 11,6 11,0 16,0 16,16 11,16 11,14 9,14 9,12 7,12 7,10 5,10 5,16 0,16'],
 G:['1,0 15,0 15,1 16,1 16,5 11,5 11,4 5,4 5,12 11,12 11,10 8,10 8,7 16,7 16,15 15,15 15,16 1,16 1,15 0,15 0,1 1,1'],
 W:['0,0 5,0 5,10 7,10 7,7 8,7 8,5 13,5 13,7 14,7 14,10 16,10 16,0 21,0 21,14 20,14 20,16 14,16 14,14 12,14 12,12 9,12 9,14 7,14 7,16 1,16 1,14 0,14'],
 O:['2,0 15,0 15,1 17,1 17,3 18,3 18,13 17,13 17,15 15,15 15,16 2,16 2,15 1,15 1,13 0,13 0,3 1,3 1,1 2,1','5,4 13,4 13,12 5,12'],
 L:['0,0 5,0 5,12 13,12 13,16 0,16'],
 D:['0,0 13,0 13,1 15,1 15,3 16,3 16,13 15,13 15,15 13,15 13,16 0,16','5,4 10,4 10,5 11,5 11,11 10,11 10,12 5,12']
};

function path(contours) {
  const shape = new Path2D();
  for (const [first, ...rest] of contours) {
    shape.moveTo(...first);
    for (const point of rest) shape.lineTo(...point);
    shape.closePath();
  }
  return shape;
}

function layout(d, top, gap) {
  const letters = Array.from('RINGWORLD', (letter, i) => {
    const shape = plate[letter].map(s => s.split(' ').map(pt => pt.split(',').map(Number)));
    const width = max(...shape[0].map(pt => pt[0]));
    const spacing = (i === 8 ? 0 : d.space) + (i === 4 || i === 5 ? 1.57 : 0);
    return {shape, width, spacing};
  });
  const sx = d.w / letters.reduce((a, t) => a + t.width + t.spacing, 0);
  let u = (1110 - d.w) / 2;
  return letters.map((t, i) => {
    const left = u + gap * Math.sign(i - 5);
    u += sx * (t.width + t.spacing);
    const polys = t.shape.map(contour => contour.map(([x, y]) => [
      555 + (left + sx * x - 555) * (1 + d.lean * (y / 16 - .5)),
      top + y * d.h / 16,
    ]));
    return {cx: left + t.width * sx * .5, w: t.width * sx, polys};
  });
}

function citadel(c, ring) {
  const d = design, top = (174 - d.h - d.depth) / 2 - 1;
  const letters = layout(d, top, ring.gap);
  const contours = letters.flatMap(t => t.polys);
  const face = path(contours);
  let seed = d.seed;
  const rand = () => (seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 4294967296;
  function paint(shape, fill, stroke, width) {
    if (stroke) {
      c.lineWidth = width;
      c.lineJoin = 'miter';
      c.miterLimit = 2.1;
      c.strokeStyle = stroke;
      c.stroke(shape);
    }
    c.fillStyle = fill;
    c.fill(shape, 'evenodd');
  }
  function shade(tint) {
    const channels = d.rock.slice(1).match(/../g).map(k => round(parseInt(k, 16) * tint));
    return 'rgb(' + channels.join(',') + ')';
  }
  function layer(z, ...args) {
    c.save();
    c.translate(555, z * d.depth);
    c.scale(1 - z * d.shrink, 1);
    c.translate(-555, 0);
    paint(face, ...args);
    c.restore();
  }

  // Draw the black silhouette, the stone sides and their thin blue inlay.
  const ink = '#080a10';
  for (let i = 12; i >= 0; i--) layer(i / 12, ink, ink, d.edge * 2 + .9);
  const back = ([x, y], z) => [555 + (x - 555) * (1 - z * d.shrink), y + z * d.depth];
  const levels = [0, .12, .27, .54, .615, .69, .79, .93, 1];
  for (let j = levels.length - 1; j > 0; j--) {
    const hi = levels[j], lo = levels[j - 1];
    layer(hi, shade(.7));
    for (const points of contours) {
      for (let i = 0; i < points.length; i++) {
        const a = points[i], b = points[(i + 1) % points.length];
        const side = abs(a[1] - b[1]) > 1;
        const tint = (side ? .61 : 1) * (.68 + .5 * (1 - hi)) + (hi > .9 ? .07 : 0);
        const color = hi > .54 && hi < .7 ? '#5595c5' : shade(tint);
        const edge = path([[back(a, hi), back(b, hi), back(b, lo), back(a, lo)]]);
        paint(edge, color, color, .38);
      }
    }
  }
  paint(face, d.face[1], ink, d.edge * 1.52);
  ring(false, c, letters[5], top, d);

  // The random sequence is shared by all letters, including the O.
  const gradient = c.createLinearGradient(0, top, 0, top + d.h);
  d.face.forEach((value, i) => gradient.addColorStop(i / 2, value));
  paint(face, gradient, '#070d17', d.edge * 1.1);
  c.save();
  c.clip(face, 'evenodd');
  const w = 6.2 * .88, h = d.h / 19;
  for (let i = 0; i < 19; i++) {
    for (let x = 0; x < 1110; x += w) {
      const a = rand(), r = rand();
      const n = a < .125 ? 23 + 28 * r : a < .25 ? 19 + 24 * r : r * 15;
      const tint = a < .125 || (a >= .25 && r > .5) ? '#161921' : '#ffffff';
      c.fillStyle = tint + round(n).toString(16).padStart(2, '0');
      c.fillRect(x, top + i * h, w + .125, h + .2);
    }
  }
  for (let i = 0; i < 120; i++) {
    const x = Math.floor(rand() * 144) * 7.7;
    const y = top + Math.floor(rand() * 19) * 5.25;
    const width = rand() * 6 + 2;
    c.fillStyle = '#ffffff68';
    c.fillRect(x, y + 1, width, 3.4);
    c.fillStyle = '#0e20324e';
    c.fillRect(x, y, width, 2.4);
  }
  const bevel = new Path2D();
  bevel.rect(-100, -100, 1400, 400);
  bevel.addPath(face);
  for (const [x, y, color] of [
    [-.74, 0, '#838da0'], [.54, 0, '#ffffff60'], [0, -1, '#6e768a'],
    [0, .8, '#fff'], [0, -.30, '#00071749'],
  ]) {
    c.save();
    c.translate(5.25 * x, 5.25 * y);
    paint(bevel, color);
    c.restore();
  }
  c.restore();
  ring(true, c, letters[5], top, d);
}
module.exports = citadel;
