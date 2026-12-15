// A small QR code encoder of our own for the pairing QR: byte mode, error correction level M, versions 1-6
// (up to 106 bytes), no library. qrSvg(text, px) returns an <svg> string.
const QR = (() => {
  // per version: error correction codewords per block, blocks, data codewords per block (level M)
  const EC = [null, [10, 1, 16], [16, 1, 28], [26, 1, 44], [18, 2, 32], [24, 2, 43], [16, 4, 27]];
  const ALIGN = [null, [], [6, 18], [6, 22], [6, 26], [6, 30], [6, 34]];
  const EXP = new Array(512), LOG = new Array(256);
  for (let i = 0, x = 1; i < 255; i++) { EXP[i] = x; LOG[x] = i; x <<= 1; if (x & 256) x ^= 0x11d; }
  for (let i = 255; i < 512; i++) EXP[i] = EXP[i - 255];
  const mul = (a, b) => (a && b ? EXP[LOG[a] + LOG[b]] : 0);

  /** Reed-Solomon remainder of data for n check codewords. */
  function rs(data, n) {
    let g = [1];
    for (let i = 0; i < n; i++) {
      const ng = new Array(g.length + 1).fill(0);
      for (let j = 0; j < g.length; j++) { ng[j] ^= g[j]; ng[j + 1] ^= mul(g[j], EXP[i]); }
      g = ng;
    }
    const r = new Array(n).fill(0);
    for (const d of data) {
      const f = d ^ r.shift();
      r.push(0);
      for (let j = 0; j < n; j++) r[j] ^= mul(g[j + 1], f);
    }
    return r;
  }

  function codewords(bytes) {
    let v = 1;
    while (v <= 6 && bytes.length + 2 > EC[v][1] * EC[v][2]) v++;
    if (v > 6) throw new Error("QR: text too long");
    const [ecn, blocks, per] = EC[v], cap = blocks * per;
    const bits = [];
    const put = (val, len) => { for (let i = len - 1; i >= 0; i--) bits.push((val >>> i) & 1); };
    put(4, 4); put(bytes.length, 8);
    for (const b of bytes) put(b, 8);
    for (let i = 0; i < 4 && bits.length < cap * 8; i++) bits.push(0);
    while (bits.length % 8) bits.push(0);
    const data = [];
    for (let i = 0; i < bits.length; i += 8) data.push(bits.slice(i, i + 8).reduce((a, b) => (a << 1) | b, 0));
    for (let pad = 0xec; data.length < cap; pad ^= 0xec ^ 0x11) data.push(pad);
    const dataBlocks = [], ecBlocks = [];
    for (let b = 0; b < blocks; b++) { const d = data.slice(b * per, (b + 1) * per); dataBlocks.push(d); ecBlocks.push(rs(d, ecn)); }
    const out = [];
    for (let i = 0; i < per; i++) for (const d of dataBlocks) out.push(d[i]);
    for (let i = 0; i < ecn; i++) for (const e of ecBlocks) out.push(e[i]);
    return { v, out };
  }

  const MASKS = [
    (x, y) => (x + y) % 2 === 0, (x, y) => y % 2 === 0, (x) => x % 3 === 0, (x, y) => (x + y) % 3 === 0,
    (x, y) => (Math.floor(y / 2) + Math.floor(x / 3)) % 2 === 0, (x, y) => ((x * y) % 2) + ((x * y) % 3) === 0,
    (x, y) => (((x * y) % 2) + ((x * y) % 3)) % 2 === 0, (x, y) => (((x + y) % 2) + ((x * y) % 3)) % 2 === 0,
  ];

  function formatBits(mask) {
    const data = (0 << 3) | mask; // level M = 00
    let rem = data;
    for (let i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
    return ((data << 10) | rem) ^ 0x5412;
  }

  function matrix(text) {
    const { v, out } = codewords([...new TextEncoder().encode(text)]);
    const size = 17 + 4 * v;
    const m = Array.from({ length: size }, () => new Array(size).fill(false));
    const fn = Array.from({ length: size }, () => new Array(size).fill(false));
    const set = (x, y, dark) => { m[y][x] = dark; fn[y][x] = true; };
    for (let i = 0; i < size; i++) { set(6, i, i % 2 === 0); set(i, 6, i % 2 === 0); }
    const finder = (cx, cy) => {
      for (let dy = -4; dy <= 4; dy++) for (let dx = -4; dx <= 4; dx++) {
        const x = cx + dx, y = cy + dy;
        if (x < 0 || y < 0 || x >= size || y >= size) continue;
        const d = Math.max(Math.abs(dx), Math.abs(dy));
        set(x, y, d !== 2 && d !== 4);
      }
    };
    finder(3, 3); finder(size - 4, 3); finder(3, size - 4);
    const al = ALIGN[v];
    for (const ay of al) for (const ax of al) {
      if ((ax === 6 && ay === 6) || (ax === 6 && ay === al[al.length - 1]) || (ay === 6 && ax === al[al.length - 1])) continue;
      for (let dy = -2; dy <= 2; dy++) for (let dx = -2; dx <= 2; dx++) set(ax + dx, ay + dy, Math.max(Math.abs(dx), Math.abs(dy)) !== 1);
    }
    const drawFormat = (mask) => {
      const f = formatBits(mask), bit = (i) => ((f >>> i) & 1) === 1;
      for (let i = 0; i <= 5; i++) set(8, i, bit(i));
      set(8, 7, bit(6)); set(8, 8, bit(7)); set(7, 8, bit(8));
      for (let i = 9; i < 15; i++) set(14 - i, 8, bit(i));
      for (let i = 0; i < 8; i++) set(size - 1 - i, 8, bit(i));
      for (let i = 8; i < 15; i++) set(8, size - 15 + i, bit(i));
      set(8, size - 8, true);
    };
    drawFormat(0); // reserves the format areas before the data goes in
    let i = 0;
    for (let right = size - 1; right >= 1; right -= 2) {
      if (right === 6) right = 5;
      const upward = ((right + 1) & 2) === 0;
      for (let vert = 0; vert < size; vert++) for (let j = 0; j < 2; j++) {
        const x = right - j, y = upward ? size - 1 - vert : vert;
        if (fn[y][x]) continue;
        if (i < out.length * 8) m[y][x] = ((out[i >>> 3] >>> (7 - (i & 7))) & 1) === 1;
        i++;
      }
    }
    let best = null, bestScore = Infinity;
    for (let k = 0; k < 8; k++) {
      const t = m.map((row, y) => row.map((d, x) => (fn[y][x] ? d : d !== MASKS[k](x, y))));
      const s = penalty(t);
      if (s < bestScore) { bestScore = s; best = k; }
    }
    for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) if (!fn[y][x] && MASKS[best](x, y)) m[y][x] = !m[y][x];
    drawFormat(best);
    return m;
  }

  // runs of five or more, 2x2 blocks and dark/light balance (the finder-look rule is left out)
  function penalty(t) {
    const n = t.length;
    let s = 0, dark = 0;
    for (let a = 0; a < n; a++) {
      let rr = 1, rc = 1;
      for (let b = 1; b < n; b++) {
        if (t[a][b] === t[a][b - 1]) { rr++; if (rr === 5) s += 3; else if (rr > 5) s++; } else rr = 1;
        if (t[b][a] === t[b - 1][a]) { rc++; if (rc === 5) s += 3; else if (rc > 5) s++; } else rc = 1;
      }
      for (let b = 0; b < n; b++) if (t[a][b]) dark++;
    }
    for (let y = 1; y < n; y++) for (let x = 1; x < n; x++) {
      const c = t[y][x];
      if (c === t[y - 1][x] && c === t[y][x - 1] && c === t[y - 1][x - 1]) s += 3;
    }
    s += Math.floor(Math.abs(dark * 20 - n * n * 10) / (n * n)) * 10;
    return s;
  }

  function svg(text, px = 200) {
    const m = matrix(text), n = m.length, q = 4;
    let d = "";
    for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) if (m[y][x]) d += `M${x + q} ${y + q}h1v1h-1z`;
    return `<svg xmlns="http://www.w3.org/2000/svg" width="${px}" height="${px}" viewBox="0 0 ${n + 2 * q} ${n + 2 * q}" shape-rendering="crispEdges"><rect width="100%" height="100%" fill="#fff"/><path d="${d}" fill="#000"/></svg>`;
  }

  return { svg, matrix, rs, formatBits };
})();
if (typeof module !== "undefined") module.exports = QR;
