'use strict';
// Rewrites an 8-bit RGB PNG as 8-bit RGBA with every pixel opaque, because Play asks for a 32-bit icon and headless
// Chrome screenshots are 24-bit.
// Run with: node design/icon/add-opaque-alpha.cjs <rgb input.png> <rgba output.png>
const fs = require('node:fs');
const zlib = require('node:zlib');
const [input, output] = process.argv.slice(2);
if (!input || !output) throw new Error('Usage: node add-opaque-alpha.cjs <rgb input.png> <rgba output.png>');
const file = fs.readFileSync(input);
let offset = 8, width, height, bitDepth, colourType, interlace;
const data = [];
while (offset < file.length) {
  const length = file.readUInt32BE(offset);
  const type = file.toString('latin1', offset + 4, offset + 8);
  const body = file.subarray(offset + 8, offset + 8 + length);
  if (type === 'IHDR') {
    width = body.readUInt32BE(0); height = body.readUInt32BE(4);
    bitDepth = body[8]; colourType = body[9]; interlace = body[12];
  }
  if (type === 'IDAT') data.push(body);
  offset += 12 + length;
}
if (bitDepth !== 8 || colourType !== 2 || interlace !== 0) throw new Error('Expected a non-interlaced 8-bit RGB PNG');
const raw = zlib.inflateSync(Buffer.concat(data));
const stride = width * 3;
const previous = Buffer.alloc(stride);
const rgba = Buffer.alloc(height * (width * 4 + 1));
for (let y = 0; y < height; y++) {
  const filter = raw[y * (stride + 1)];
  const line = Buffer.from(raw.subarray(y * (stride + 1) + 1, (y + 1) * (stride + 1)));
  for (let x = 0; x < stride; x++) {
    const left = x >= 3 ? line[x - 3] : 0, up = previous[x], upLeft = x >= 3 ? previous[x - 3] : 0;
    let predictor = 0;
    if (filter === 1) predictor = left;
    else if (filter === 2) predictor = up;
    else if (filter === 3) predictor = (left + up) >> 1;
    else if (filter === 4) {
      const estimate = left + up - upLeft;
      const distanceLeft = Math.abs(estimate - left), distanceUp = Math.abs(estimate - up), distanceUpLeft = Math.abs(estimate - upLeft);
      predictor = distanceLeft <= distanceUp && distanceLeft <= distanceUpLeft ? left : distanceUp <= distanceUpLeft ? up : upLeft;
    }
    line[x] = (line[x] + predictor) & 255;
  }
  line.copy(previous);
  const target = y * (width * 4 + 1);
  rgba[target] = 0;
  for (let x = 0; x < width; x++) {
    rgba[target + 1 + x * 4] = line[x * 3];
    rgba[target + 2 + x * 4] = line[x * 3 + 1];
    rgba[target + 3 + x * 4] = line[x * 3 + 2];
    rgba[target + 4 + x * 4] = 255;
  }
}
const crcTable = Array.from({ length: 256 }, (_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  return c >>> 0;
});
const crc = buffer => {
  let c = 0xffffffff;
  for (const byte of buffer) c = crcTable[(c ^ byte) & 255] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
};
const chunk = (type, body) => {
  const length = Buffer.alloc(4); length.writeUInt32BE(body.length);
  const typed = Buffer.concat([Buffer.from(type, 'latin1'), body]);
  const checksum = Buffer.alloc(4); checksum.writeUInt32BE(crc(typed));
  return Buffer.concat([length, typed, checksum]);
};
const header = Buffer.alloc(13);
header.writeUInt32BE(width, 0); header.writeUInt32BE(height, 4);
header[8] = 8; header[9] = 6; header[10] = 0; header[11] = 0; header[12] = 0;
fs.writeFileSync(output, Buffer.concat([
  Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
  chunk('IHDR', header),
  chunk('IDAT', zlib.deflateSync(rgba, { level: 9 })),
  chunk('IEND', Buffer.alloc(0)),
]));
