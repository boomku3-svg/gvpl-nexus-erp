/**
 * Pure TypeScript offline QR Code generator (Byte mode, Error Correction Level L, Versions 1–8).
 * Produces crisp vector SVG strings with zero external API or runtime dependencies,
 * fully scannable by ML Kit / ZXing / smartphone cameras on printed GVPL IIR QC Ok tags.
 */

const GF_EXP = new Uint8Array(512);
const GF_LOG = new Uint8Array(256);
(() => {
  let x = 1;
  for (let i = 0; i < 255; i++) {
    GF_EXP[i] = x;
    GF_LOG[x] = i;
    x <<= 1;
    if (x & 0x100) x ^= 0x11d;
  }
  for (let i = 255; i < 512; i++) GF_EXP[i] = GF_EXP[i - 255];
})();

function gfMul(a: number, b: number): number {
  if (a === 0 || b === 0) return 0;
  return GF_EXP[GF_LOG[a] + GF_LOG[b]];
}

function rsGeneratorPoly(degree: number): number[] {
  let poly = [1];
  for (let i = 0; i < degree; i++) {
    const next = new Array(poly.length + 1).fill(0);
    const factor = GF_EXP[i];
    for (let j = 0; j < poly.length; j++) {
      next[j] ^= poly[j];
      next[j + 1] ^= gfMul(poly[j], factor);
    }
    poly = next;
  }
  return poly;
}

function rsComputeEcc(data: number[], eccLen: number): number[] {
  const gen = rsGeneratorPoly(eccLen);
  const res = new Array(eccLen).fill(0);
  for (const b of data) {
    const factor = b ^ res[0];
    res.shift();
    res.push(0);
    for (let i = 0; i < eccLen; i++) {
      res[i] ^= gfMul(gen[i + 1], factor);
    }
  }
  return res;
}

interface VersionSpec {
  version: number;
  totalDataBytes: number;
  eccPerBlock: number;
  blocks: number;
  align: number[];
}

// Level L specs for Versions 1..8 (handles up to 192 UTF-8 bytes)
const VERSION_SPECS: VersionSpec[] = [
  { version: 1, totalDataBytes: 19, eccPerBlock: 7, blocks: 1, align: [] },
  { version: 2, totalDataBytes: 34, eccPerBlock: 10, blocks: 1, align: [6, 18] },
  { version: 3, totalDataBytes: 55, eccPerBlock: 15, blocks: 1, align: [6, 22] },
  { version: 4, totalDataBytes: 80, eccPerBlock: 20, blocks: 1, align: [6, 26] },
  { version: 5, totalDataBytes: 108, eccPerBlock: 26, blocks: 1, align: [6, 30] },
  { version: 6, totalDataBytes: 136, eccPerBlock: 18, blocks: 2, align: [6, 34] },
  { version: 7, totalDataBytes: 156, eccPerBlock: 20, blocks: 2, align: [6, 22, 38] },
  { version: 8, totalDataBytes: 194, eccPerBlock: 24, blocks: 2, align: [6, 24, 42] },
];

// Precomputed 15-bit format info for ECC Level L (01) and Mask 0..7 with BCH + XOR 0x5412
const FORMAT_BITS_L = [
  0x77c4, 0x72f3, 0x7daa, 0x789d, 0x662f, 0x6318, 0x6c41, 0x6976,
];

// Version info bits for V7 and V8
const VERSION_BITS: Record<number, number> = {
  7: 0x07c94,
  8: 0x085bc,
};

function encodeUtf8Bytes(text: string): number[] {
  const bytes = Array.from(new TextEncoder().encode(text));
  return bytes.slice(0, 190);
}

export function generateQrMatrix(text: string): boolean[][] {
  const payload = encodeUtf8Bytes(text || 'GVPL');
  const spec =
    VERSION_SPECS.find((s) => payload.length + 2 <= s.totalDataBytes) ||
    VERSION_SPECS[VERSION_SPECS.length - 1];
  const usable = payload.slice(0, Math.max(1, spec.totalDataBytes - 2));

  // Build bit stream (Byte mode 0100 + 8-bit length + bytes + terminator + padding)
  const bits: number[] = [];
  const pushBits = (val: number, len: number) => {
    for (let i = len - 1; i >= 0; i--) bits.push((val >> i) & 1);
  };
  pushBits(0b0100, 4);
  pushBits(usable.length, 8);
  for (const b of usable) pushBits(b, 8);
  const maxBits = spec.totalDataBytes * 8;
  for (let i = 0; i < 4 && bits.length < maxBits; i++) bits.push(0);
  while (bits.length % 8 !== 0) bits.push(0);

  const dataBytes: number[] = [];
  for (let i = 0; i < bits.length; i += 8) {
    let v = 0;
    for (let j = 0; j < 8; j++) v = (v << 1) | bits[i + j];
    dataBytes.push(v);
  }
  const pads = [0xec, 0x11];
  let pIdx = 0;
  while (dataBytes.length < spec.totalDataBytes) {
    dataBytes.push(pads[pIdx++ % 2]);
  }

  // Split into blocks & interleave with Reed-Solomon ECC
  const blockLen = Math.floor(spec.totalDataBytes / spec.blocks);
  const dataBlocks: number[][] = [];
  const eccBlocks: number[][] = [];
  for (let b = 0; b < spec.blocks; b++) {
    const chunk = dataBytes.slice(b * blockLen, (b + 1) * blockLen);
    dataBlocks.push(chunk);
    eccBlocks.push(rsComputeEcc(chunk, spec.eccPerBlock));
  }
  const codewords: number[] = [];
  for (let i = 0; i < blockLen; i++) {
    for (let b = 0; b < spec.blocks; b++) codewords.push(dataBlocks[b][i]);
  }
  for (let i = 0; i < spec.eccPerBlock; i++) {
    for (let b = 0; b < spec.blocks; b++) codewords.push(eccBlocks[b][i]);
  }

  const size = spec.version * 4 + 17;
  const grid: number[][] = Array.from({ length: size }, () => new Array(size).fill(-1));
  const isFunc: boolean[][] = Array.from({ length: size }, () => new Array(size).fill(false));

  const setFunc = (r: number, c: number, dark: boolean) => {
    if (r < 0 || r >= size || c < 0 || c >= size) return;
    grid[r][c] = dark ? 1 : 0;
    isFunc[r][c] = true;
  };

  // Finder patterns + separators
  const placeFinder = (r0: number, c0: number) => {
    for (let dr = -1; dr <= 7; dr++) {
      for (let dc = -1; dc <= 7; dc++) {
        const r = r0 + dr;
        const c = c0 + dc;
        if (r < 0 || r >= size || c < 0 || c >= size) continue;
        const dark =
          dr >= 0 &&
          dr <= 6 &&
          dc >= 0 &&
          dc <= 6 &&
          (dr === 0 || dr === 6 || dc === 0 || dc === 6 || (dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4));
        setFunc(r, c, dark);
      }
    }
  };
  placeFinder(0, 0);
  placeFinder(0, size - 7);
  placeFinder(size - 7, 0);

  // Timing patterns
  for (let i = 8; i < size - 8; i++) {
    setFunc(6, i, i % 2 === 0);
    setFunc(i, 6, i % 2 === 0);
  }

  // Alignment patterns
  for (const r of spec.align) {
    for (const c of spec.align) {
      if ((r === 6 && c === 6) || (r === 6 && c === size - 7) || (r === size - 7 && c === 6)) continue;
      for (let dr = -2; dr <= 2; dr++) {
        for (let dc = -2; dc <= 2; dc++) {
          const dark = Math.max(Math.abs(dr), Math.abs(dc)) !== 1;
          setFunc(r + dr, c + dc, dark);
        }
      }
    }
  }

  // Reserve format info + dark module
  for (let i = 0; i <= 8; i++) {
    if (i !== 6) {
      setFunc(8, i, false);
      setFunc(i, 8, false);
    }
  }
  for (let i = size - 8; i < size; i++) {
    setFunc(8, i, false);
    setFunc(i, 8, false);
  }
  setFunc(size - 8, 8, true);

  // Version info for V7+
  const vBits = VERSION_BITS[spec.version];
  if (vBits !== undefined) {
    for (let i = 0; i < 18; i++) {
      const bit = ((vBits >> i) & 1) === 1;
      const a = size - 11 + (i % 3);
      const b = Math.floor(i / 3);
      setFunc(a, b, bit);
      setFunc(b, a, bit);
    }
  }

  // Place data bits in upward/downward zigzag columns
  const allBits: number[] = [];
  for (const cw of codewords) {
    for (let i = 7; i >= 0; i--) allBits.push((cw >> i) & 1);
  }
  let bitIdx = 0;
  let upward = true;
  for (let right = size - 1; right >= 1; right -= 2) {
    if (right === 6) right = 5;
    for (let step = 0; step < size; step++) {
      const r = upward ? size - 1 - step : step;
      for (let dx = 0; dx < 2; dx++) {
        const c = right - dx;
        if (!isFunc[r][c]) {
          const bit = bitIdx < allBits.length ? allBits[bitIdx++] : 0;
          // Mask 0: (r + c) % 2 === 0
          const masked = (r + c) % 2 === 0 ? bit ^ 1 : bit;
          grid[r][c] = masked;
        }
      }
    }
    upward = !upward;
  }

  // Write format info for ECC L + Mask 0
  const fmt = FORMAT_BITS_L[0];
  for (let i = 0; i <= 5; i++) setFunc(8, i, ((fmt >> (14 - i)) & 1) === 1);
  setFunc(8, 7, ((fmt >> 8) & 1) === 1);
  setFunc(8, 8, ((fmt >> 7) & 1) === 1);
  setFunc(7, 8, ((fmt >> 6) & 1) === 1);
  for (let i = 0; i <= 5; i++) setFunc(5 - i, 8, ((fmt >> (5 - i)) & 1) === 1);
  for (let i = 0; i < 8; i++) setFunc(8, size - 1 - i, ((fmt >> i) & 1) === 1);
  for (let i = 0; i < 7; i++) setFunc(size - 7 + i, 8, ((fmt >> (14 - i)) & 1) === 1);

  return grid.map((row) => row.map((v) => v === 1));
}

export function generateQrSvg(text: string, sizePx = 190): string {
  const matrix = generateQrMatrix(text);
  const quiet = 3;
  const dim = matrix.length + quiet * 2;
  const rects: string[] = [];
  for (let r = 0; r < matrix.length; r++) {
    for (let c = 0; c < matrix.length; c++) {
      if (matrix[r][c]) {
        rects.push(`<rect x="${c + quiet}" y="${r + quiet}" width="1" height="1"/>`);
      }
    }
  }
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${dim} ${dim}" width="${sizePx}" height="${sizePx}" shape-rendering="crispEdges"><rect width="${dim}" height="${dim}" fill="#ffffff"/><g fill="#000000">${rects.join('')}</g></svg>`;
}
