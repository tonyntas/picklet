'use strict';
// Writes the launcher icon VectorDrawables (background, foreground and the themed monochrome layer) into
// app/src/main/res/drawable. The geometry is copied from picklet-icon-store.svg, drawn on a 1024 canvas and scaled
// into the 108 dp adaptive icon viewport by one group, because VectorDrawable has no viewBox and no SVG filters.
// Run with: node design/icon/generate-launcher-icon.cjs
const fs = require('node:fs');
const path = require('node:path');
const resources = path.join(__dirname, '..', '..', 'app', 'src', 'main', 'res', 'drawable');

const round = value => Number(value.toFixed(2));
const circle = (cx, cy, r) => `M${round(cx - r)},${cy}a${r},${r} 0,1 0,${2 * r},0a${r},${r} 0,1 0,${-2 * r},0z`;
const ellipse = (cx, cy, rx, ry) => `M${cx - rx},${cy}a${rx},${ry} 0,1 0,${2 * rx},0a${rx},${ry} 0,1 0,${-2 * rx},0z`;
const roundedRectangle = (x, y, w, h, r) =>
  `M${x + r},${y}H${x + w - r}A${r},${r} 0,0 1 ${x + w},${y + r}V${y + h - r}A${r},${r} 0,0 1 ${x + w - r},${y + h}` +
  `H${x + r}A${r},${r} 0,0 1 ${x},${y + h - r}V${y + r}A${r},${r} 0,0 1 ${x + r},${y}z`;

const scale = 108 / 1024;
const header = (extra = '') =>
  `<vector xmlns:android="http://schemas.android.com/apk/res/android"${extra}\n` +
  `    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n` +
  `    <group android:scaleX="${scale}" android:scaleY="${scale}">\n`;
const footer = `    </group>\n</vector>\n`;
const fill = (data, colour, extra = '') => `        <path android:fillColor="${colour}"${extra} android:pathData="${data}"/>\n`;
const gradientFill = (data, startY, endY, startColour, endColour) =>
  `        <path android:pathData="${data}">\n` +
  `            <aapt:attr name="android:fillColor">\n` +
  `                <gradient android:type="linear" android:startX="512" android:startY="${startY}" android:endX="512" android:endY="${endY}"\n` +
  `                    android:startColor="${startColour}" android:endColor="${endColour}"/>\n` +
  `            </aapt:attr>\n` +
  `        </path>\n`;

const apricot = '#F6A55B', blush = '#F4B4AD', navy = '#24386E', cream = '#FFF8E7', leaf = '#9FD38A', keyholeWhite = '#FFFDF7';
const grass = 'M0,840Q300,760 560,830T1024,810V1024H0z';
const hill = 'M362,706Q440,650 520,700T662,690V740H362z';
const smile = 'M484,494Q512,516 540,494';
const pictureWindow = roundedRectangle(362, 570, 300, 170, 34);
const frame = roundedRectangle(332, 540, 360, 250, 52);
const sparkleLarge = 'M190,210l10,26 26,10 -26,10 -10,26 -10,-26 -26,-10 26,-10z';
const sparkleSmall = 'M840,300l7,18 18,7 -18,7 -7,18 -7,-18 -18,-7 18,-7z';
const keyholeStem = 'M673,700h14l5,26h-24z';

const background =
  header(' xmlns:aapt="http://schemas.android.com/aapt"') +
  gradientFill('M0,0H1024V1024H0z', 0, 1024, '#FFA9DCF8', '#FF72B6EA') +
  fill(grass, leaf, ' android:fillAlpha="0.5"') +
  fill(sparkleLarge, cream, ' android:fillAlpha="0.85"') +
  fill(sparkleSmall, cream, ' android:fillAlpha="0.75"') +
  fill(circle(820, 820, 10), cream, ' android:fillAlpha="0.6"') +
  footer;

const foreground =
  header(' xmlns:aapt="http://schemas.android.com/aapt"') +
  fill(circle(384, 318, 58) + circle(640, 318, 58), apricot) +
  fill(circle(384, 318, 28) + circle(640, 318, 28), blush) +
  fill(circle(512, 450, 190), apricot) +
  fill(ellipse(452, 420, 22, 28) + ellipse(572, 420, 22, 28), navy) +
  fill(circle(459, 410, 8) + circle(579, 410, 8), '#FFFFFF') +
  fill(ellipse(512, 466, 18, 13), navy) +
  `        <path android:strokeColor="${navy}" android:strokeWidth="12" android:strokeLineCap="round" android:pathData="${smile}"/>\n` +
  fill(circle(408, 480, 24) + circle(616, 480, 24), blush) +
  fill(frame, cream) +
  gradientFill(pictureWindow, 570, 740, '#FFBFE4FB', '#FFE5F4FD') +
  `        <group>\n` +
  `            <clip-path android:pathData="${pictureWindow}"/>\n` +
  fill(circle(602, 610, 28), apricot).replace(/^ {8}/, '            ') +
  fill(hill, leaf).replace(/^ {8}/, '            ') +
  `        </group>\n` +
  fill(roundedRectangle(300, 590, 88, 110, 44) + roundedRectangle(636, 590, 88, 110, 44), apricot) +
  fill(circle(344, 690, 48) + circle(680, 690, 48), apricot) +
  fill(circle(322, 672, 9) + circle(344, 663, 9) + circle(366, 672, 9) + ellipse(344, 698, 21, 17), blush) +
  fill(circle(658, 672, 9) + circle(680, 663, 9) + circle(702, 672, 9), blush) +
  fill(circle(680, 696, 13) + keyholeStem, keyholeWhite) +
  footer;

// The monochrome layer is tinted as a whole, so detail comes from holes and gaps. Clip-paths cut them through every
// layer beneath: each clip is the canvas drawn clockwise with non-overlapping holes drawn anticlockwise, and
// overlapping holes are split across nested groups so that their windings never add up.
const anticlockwiseRoundedRectangle = (x, y, w, h, r) =>
  `M${x + r},${y}A${r},${r} 0,0 0 ${x},${y + r}V${y + h - r}A${r},${r} 0,0 0 ${x + r},${y + h}` +
  `H${x + w - r}A${r},${r} 0,0 0 ${x + w},${y + h - r}V${y + r}A${r},${r} 0,0 0 ${x + w - r},${y}z`;
function armAndPaw(centreX, grow = 0) {
  const armRadius = 44 + grow, pawRadius = 48 + grow, centreDistance = 34;
  const sine = (armRadius ** 2 + centreDistance ** 2 - pawRadius ** 2) / (2 * armRadius * centreDistance);
  const offsetX = round(armRadius * Math.sqrt(1 - sine ** 2)), meetY = round(656 + armRadius * sine);
  const left = centreX - armRadius, right = centreX + armRadius;
  return `M${left},634V656A${armRadius},${armRadius} 0,0 0 ${round(centreX - offsetX)},${meetY}` +
    `A${pawRadius},${pawRadius} 0,1 0 ${round(centreX + offsetX)},${meetY}` +
    `A${armRadius},${armRadius} 0,0 0 ${right},656V634A${armRadius},${armRadius} 0,0 0 ${left},634z`;
}
const gap = 24;
const canvas = 'M0,0H1024V1024H0z';
const smileHole = 'M480.3,498.7Q512,523.6 543.7,498.7A6,6 0,0 0 536.3,489.3Q512,508.4 487.7,489.3A6,6 0,0 0 480.3,498.7z';
const keyholeHole = 'M668,726H692L688.17,706.11A13,13 0,1 0 671.83,706.11z';
const faceHoles = ellipse(452, 420, 22, 28) + ellipse(572, 420, 22, 28) + ellipse(512, 466, 18, 13) + smileHole;
const frameGap = anticlockwiseRoundedRectangle(332 - gap, 540 - gap, 360 + 2 * gap, 250 + 2 * gap, 52 + gap);
const armGaps = armAndPaw(344, gap) + armAndPaw(680, gap);
const pawHoles = circle(322, 672, 9) + circle(344, 663, 9) + circle(366, 672, 9) + ellipse(344, 698, 21, 17) +
  circle(658, 672, 9) + circle(680, 663, 9) + circle(702, 672, 9) + keyholeHole;
const silhouette = '#FF000000';
// Slightly larger than the window, so the picture overlaps the frame instead of leaving an anti-aliased seam.
const pictureOverlap = roundedRectangle(358, 566, 308, 178, 38);
const overlappingHill = 'M340,716L362,706Q440,650 520,700T662,690L684,686V760H340z';
const clipped = (clipData, content, depth = 2) => {
  const space = ' '.repeat(depth * 4);
  return `${space}<group>\n${space}    <clip-path android:pathData="${clipData}"/>\n` +
    content.replace(/^ {8}/gm, space + '    ') + `${space}</group>\n`;
};
const monochromeShape = (data, extra = '') => fill(data, silhouette, extra);
const monochrome =
  header() +
  monochromeShape(circle(384, 318, 58) + circle(384, 318, 28) + circle(640, 318, 58) + circle(640, 318, 28), ' android:fillType="evenOdd"') +
  clipped(canvas + faceHoles + frameGap, monochromeShape(circle(512, 450, 190))) +
  monochromeShape(circle(459, 410, 8) + circle(579, 410, 8)) +
  clipped(canvas + anticlockwiseRoundedRectangle(362, 570, 300, 170, 34),
    clipped(canvas + armGaps, monochromeShape(frame), 2)) +
  clipped(pictureOverlap, clipped(canvas + armGaps, monochromeShape(circle(602, 610, 28) + overlappingHill), 2)) +
  clipped(canvas + pawHoles, monochromeShape(armAndPaw(344) + armAndPaw(680))) +
  footer;

fs.writeFileSync(path.join(resources, 'ic_launcher_background.xml'), background);
fs.writeFileSync(path.join(resources, 'ic_launcher_foreground.xml'), foreground);
fs.writeFileSync(path.join(resources, 'ic_launcher_monochrome.xml'), monochrome);
