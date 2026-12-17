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

function computeFormatBits(eccLevelBits: number, mask: number): number {
  const data = (eccLevelBits << 3) | (mask & 7);
  let rem = data << 10;
  const gen = 0x537;
  for (let i = 14; i >= 10; i--) {
    if ((rem >> i) & 1) rem ^= gen << (i - 10);
  }
  return ((data << 10) | rem) ^ 0x5412;
}

// Version info bits for V7 and V8 (18-bit BCH)
const VERSION_BITS: Record<number, number> = {
  7: 0x07c94,
  8: 0x085bc,
};

function encodeUtf8Bytes(text: string): number[] {
  const bytes = Array.from(new TextEncoder().encode(text));
  return bytes.slice(0, 192);
}

function applyMask(mask: number, r: number, c: number): boolean {
  switch (mask) {
    case 0: return (r + c) % 2 === 0;
    case 1: return r % 2 === 0;
    case 2: return c % 3 === 0;
    case 3: return (r + c) % 3 === 0;
    case 4: return (Math.floor(r / 2) + Math.floor(c / 3)) % 2 === 0;
    case 5: return ((r * c) % 2) + ((r * c) % 3) === 0;
    case 6: return (((r * c) % 2) + ((r * c) % 3)) % 2 === 0;
    default: return (((r + c) % 2) + ((r * c) % 3)) % 2 === 0;
  }
}

function writeFormatInfo(
  size: number,
  fmt: number,
  setFunc: (r: number, c: number, dark: boolean) => void
) {
  for (let i = 0; i <= 5; i++) setFunc(8, i, ((fmt >> (14 - i)) & 1) === 1);
  setFunc(8, 7, ((fmt >> 8) & 1) === 1);
  setFunc(8, 8, ((fmt >> 7) & 1) === 1);
  setFunc(7, 8, ((fmt >> 6) & 1) === 1);
  for (let i = 0; i <= 5; i++) setFunc(5 - i, 8, ((fmt >> (5 - i)) & 1) === 1);
  // Copy 2: bottom-left vertical (bits 14..8 at row size-1 down to size-7) & top-right horizontal (bits 7..0)
  for (let i = 0; i < 7; i++) setFunc(size - 1 - i, 8, ((fmt >> (14 - i)) & 1) === 1);
  for (let i = 0; i < 8; i++) setFunc(8, size - 8 + i, ((fmt >> (7 - i)) & 1) === 1);
}

function scoreMatrix(grid: number[][]): number {
  const n = grid.length;
  let penalty = 0;
  // Rule 1: 5+ consecutive same-color modules in row or col
  for (let r = 0; r < n; r++) {
    let runLen = 1;
    let runColor = grid[r][0];
    for (let c = 1; c < n; c++) {
      if (grid[r][c] === runColor) {
        runLen++;
        if (runLen === 5) penalty += 3;
        else if (runLen > 5) penalty += 1;
      } else {
        runLen = 1;
        runColor = grid[r][c];
      }
    }
  }
  for (let c = 0; c < n; c++) {
    let runLen = 1;
    let runColor = grid[0][c];
    for (let r = 1; r < n; r++) {
      if (grid[r][c] === runColor) {
        runLen++;
        if (runLen === 5) penalty += 3;
        else if (runLen > 5) penalty += 1;
      } else {
        runLen = 1;
        runColor = grid[r][c];
      }
    }
  }
  // Rule 2: 2x2 blocks of same color
  for (let r = 0; r < n - 1; r++) {
    for (let c = 0; c < n - 1; c++) {
      const v = grid[r][c];
      if (v === grid[r][c + 1] && v === grid[r + 1][c] && v === grid[r + 1][c + 1]) {
        penalty += 3;
      }
    }
  }
  // Rule 4: proportion of dark modules
  let dark = 0;
  for (let r = 0; r < n; r++) {
    for (let c = 0; c < n; c++) {
      if (grid[r][c] === 1) dark++;
    }
  }
  const pct = (dark * 100) / (n * n);
  penalty += Math.floor(Math.abs(pct - 50) / 5) * 10;
  return penalty;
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
  const baseGrid: number[][] = Array.from({ length: size }, () => new Array(size).fill(-1));
  const isFunc: boolean[][] = Array.from({ length: size }, () => new Array(size).fill(false));

  const setFunc = (r: number, c: number, dark: boolean) => {
    if (r < 0 || r >= size || c < 0 || c >= size) return;
    baseGrid[r][c] = dark ? 1 : 0;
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

  const allBits: number[] = [];
  for (const cw of codewords) {
    for (let i = 7; i >= 0; i--) allBits.push((cw >> i) & 1);
  }

  // Evaluate masks 0..7 and select lowest penalty ISO 18004 matrix
  let bestGrid: number[][] | null = null;
  let bestScore = Infinity;

  for (let mask = 0; mask < 8; mask++) {
    const grid = baseGrid.map((row) => row.slice());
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
            grid[r][c] = applyMask(mask, r, c) ? bit ^ 1 : bit;
          }
        }
      }
      upward = !upward;
    }
    const fmt = computeFormatBits(0b01, mask); // ECC Level L = 01
    writeFormatInfo(size, fmt, (r, c, dark) => {
      if (r >= 0 && r < size && c >= 0 && c < size) grid[r][c] = dark ? 1 : 0;
    });
    const score = scoreMatrix(grid);
    if (score < bestScore) {
      bestScore = score;
      bestGrid = grid;
    }
  }

  return (bestGrid || baseGrid).map((row) => row.map((v) => v === 1));
}

export function generateQrSvg(text: string, sizePx = 190): string {
  const matrix = generateQrMatrix(text);
  const quiet = 4;
  const dim = matrix.length + quiet * 2;
  const paths: string[] = [];
  for (let r = 0; r < matrix.length; r++) {
    for (let c = 0; c < matrix.length; c++) {
      if (matrix[r][c]) {
        paths.push(`M${c + quiet},${r + quiet}h1v1h-1z`);
      }
    }
  }
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${dim} ${dim}" width="${sizePx}" height="${sizePx}" shape-rendering="crispEdges"><rect width="${dim}" height="${dim}" fill="#ffffff"/><path fill="#000000" d="${paths.join('')}"/></svg>`;
}

// Genuine ISO/IEC 15417 Code 128B patterns (codes 0..106)
const CODE128_PATTERNS: string[] = [
  '212222','222122','222221','121223','121322','131222','122213','122312','132212','221213',
  '221312','231212','112232','122132','122231','113222','123122','123221','223211','221132',
  '221231','213212','223112','312131','311222','321122','321221','312212','322112','322211',
  '212123','212321','232121','111323','131123','131321','112313','132113','132311','211313',
  '231113','231311','112133','112331','132131','113123','113321','133121','313121','211331',
  '231131','213113','213311','213131','311123','311321','331121','312113','312311','332111',
  '314111','221411','431111','111224','111422','121124','121421','141122','141221','112214',
  '112412','122114','122411','142112','142211','241211','221114','413111','241112','134111',
  '111242','121142','121241','114212','124112','124211','411212','421112','421211','212141',
  '214121','412121','111143','111341','131141','114113','114311','411113','411311','113141',
  '114131','311141','411131','211412','211214','211232','2331112',
];

export function generateCode128Svg(text: string, widthPx = 210, heightPx = 28): string {
  const clean = (text || 'GVPL').replace(/[^\x20-\x7e]/g, '').slice(0, 32) || 'GVPL';
  const codes: number[] = [104]; // Start B
  let checksum = 104;
  for (let i = 0; i < clean.length; i++) {
    const val = clean.charCodeAt(i) - 32;
    codes.push(val);
    checksum += (i + 1) * val;
  }
  codes.push(checksum % 103);
  codes.push(106); // Stop

  const quiet = 10;
  let x = quiet;
  const rects: string[] = [];
  for (const code of codes) {
    const pat = CODE128_PATTERNS[code] || CODE128_PATTERNS[0];
    for (let i = 0; i < pat.length; i++) {
      const w = Number(pat[i]);
      if (i % 2 === 0) {
        rects.push(`<rect x="${x}" y="0" width="${w}" height="${heightPx}" fill="#000000"/>`);
      }
      x += w;
    }
  }
  const totalWidth = x + quiet;
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${totalWidth} ${heightPx}" width="${widthPx}" height="${heightPx}" preserveAspectRatio="none" shape-rendering="crispEdges"><rect width="${totalWidth}" height="${heightPx}" fill="#ffffff"/>${rects.join('')}</svg>`;
}
