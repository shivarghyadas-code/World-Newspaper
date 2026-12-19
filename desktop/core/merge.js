'use strict';
/*
 * Joins stories of one day that are about the SAME incident but came in with different headlines
 * ("Fire at building housing Bengal poll body chief's office" and "Major fire at Shipping Corporation building in
 * Kolkata"). It compares the headlines, the names and places inside the story text, and the article photos
 * (the same photo, even resized or re-compressed by another site). Different incidents are never joined: the stories
 * must be in the same section, and the text or the photo must clearly point to the same event.
 * Same rules as Merge.java on the phone.
 */
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const F = require('./filter');
const E = require('./extract');
const Md = require('./media');
const T = require('./topics');

const COMMON = new Set(('india indian kolkata calcutta delhi mumbai bengal west east north south chennai bengaluru bangalore '
  + 'hyderabad pune china us usa america american uk britain world earth january february march april may june july '
  + 'august september october november december monday tuesday wednesday thursday friday saturday sunday pti ani ians '
  + 'reuters afp said according officials official minister chief government police the this that there they he she '
  + 'it his her while however also but and in on at after').split(' '));

const MAX_PHOTO_CHECKS = 16;
const MAX_STORY = 7000;

/** Names, places and organisations in the story text (capitalised words that don't start a sentence, and short
 *  capital-letter names like SCI or ISRO). */
function names(n) {
  const out = new Set();
  for (const p of n.points || []) {
    for (const s of E.sentences(p)) {
      let first = true;
      for (let t of s.split(/[^A-Za-z0-9'’]+/)) {
        if (!t) continue;
        t = t.replace(/['’]s?$/, '');
        const acronym = t.length >= 2 && t.length <= 6 && t === t.toUpperCase() && /[A-Z]/.test(t);
        if (first) { first = false; if (!acronym) continue; }
        if (!acronym && (t.length < 3 || !/^[A-Z]/.test(t))) continue;
        const w = t.toLowerCase();
        if (COMMON.has(w) || F.plain(w)) continue;
        out.add(w);
      }
    }
  }
  return out;
}

function bitCount(x) { let c = 0; while (x) { c += Number(x & 1n); x >>= 1n; } return c; }
function flat(h) { const ones = bitCount(h); return ones >= 8 && ones <= 56; }

/** A 64-bit fingerprint of a picture (difference hash): the same photo gives almost the same number even when two
 *  sites resize, crop a little or re-compress it. null if the picture can't be had. */
async function fingerprint(url) {
  let electron;
  try { electron = require('electron'); } catch (e) { return null; }
  if (!electron || !electron.nativeImage || !electron.app || !/^https?:\/\//i.test(String(url))) return null;
  try {
    const dir = path.join(electron.app.getPath('userData'), 'pics');
    const file = path.join(dir, crypto.createHash('sha1').update(url).digest('hex'));
    let buf;
    if (fs.existsSync(file + '.bin')) buf = fs.readFileSync(file + '.bin');
    else {
      const ctl = new AbortController();
      const timer = setTimeout(() => ctl.abort(), 25000);
      try {
        const res = await fetch(url, { headers: { 'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36', Accept: 'image/jpeg,image/png,image/*;q=0.8' }, signal: ctl.signal });
        if (!res.ok) return null;
        const type = (res.headers.get('content-type') || '').split(';')[0].trim();
        if (!/^image\//i.test(type) || /svg/i.test(type)) return null;
        buf = Buffer.from(await res.arrayBuffer());
        if (buf.length > 8 << 20) return null;
        fs.mkdirSync(dir, { recursive: true });
        fs.writeFileSync(file + '.bin', buf);
        fs.writeFileSync(file + '.type', type);
      } finally { clearTimeout(timer); }
    }
    const img = electron.nativeImage.createFromBuffer(buf);
    if (img.isEmpty()) return null;
    const { width, height } = img.getSize();
    if (width < 120 || height < 80) return null;
    const s = 64 / Math.max(width, height), w = Math.max(1, Math.round(width * s)), h = Math.max(1, Math.round(height * s));
    return thumbOf(img.resize({ width: w, height: h, quality: 'good' }).toBitmap(), w, h);
  } catch (e) { return null; }
}

/** 9×8 BGRA pixels -> 64-bit difference hash. */
function hashBitmap(bmp) {
  const g = [];
  for (let i = 0; i < 72; i++) g.push((bmp[i * 4 + 2] * 299 + bmp[i * 4 + 1] * 587 + bmp[i * 4] * 114) / 1000);
  let h = 0n;
  for (let y = 0; y < 8; y++) for (let x = 0; x < 8; x++) h = (h << 1n) | (g[y * 9 + x] > g[y * 9 + x + 1] ? 1n : 0n);
  return h;
}

async function prints(pics, cache, budget, fp) {
  const out = [];
  for (const [u] of pics.slice(0, 5)) {
    if (cache.has(u)) { const v = cache.get(u); if (v != null) out.push(v); continue; }
    if (budget.left <= 0) continue;
    budget.left--;
    const v = await fp(u);
    cache.set(u, v);
    if (v != null) out.push(v);
  }
  return out;
}

async function samePhoto(a, b, cache, budget, fp) {
  const pa = Md.split(a.pics), pb = Md.split(b.pics);
  if (!pa.length || !pb.length) return false;
  const keys = new Set(pa.map(([u]) => Md.picKey(u)));
  if (pb.some(([u]) => keys.has(Md.picKey(u)))) return true;      // the very same picture file
  const fa = await prints(pa, cache, budget, fp), fb = await prints(pb, cache, budget, fp);
  for (const x of fa) for (const y of fb) if (samePicture(x, y)) return true;
  return false;
}


const SCALES = [1, 0.92, 0.84, 0.76, 0.68, 0.6, 0.52, 0.45, 0.38], PP = 16;
function sampleT(t, x0, y0, w, h) {
  const out = new Float32Array(PP * PP);
  for (let j = 0; j < PP; j++) {
    const y = Math.max(0, Math.min(t.h - 1, y0 + (j + 0.5) * h / PP - 0.5)), ya = Math.floor(y), yb = Math.min(ya + 1, t.h - 1), fy = y - ya;
    for (let i = 0; i < PP; i++) {
      const x = Math.max(0, Math.min(t.w - 1, x0 + (i + 0.5) * w / PP - 0.5)), xa = Math.floor(x), xb = Math.min(xa + 1, t.w - 1), fx = x - xa;
      out[j * PP + i] = t.g[ya * t.w + xa] * (1 - fy) * (1 - fx) + t.g[ya * t.w + xb] * (1 - fy) * fx + t.g[yb * t.w + xa] * fy * (1 - fx) + t.g[yb * t.w + xb] * fy * fx;
    }
  }
  return out;
}
/** Takes away a smooth tilt of light (like sky getting lighter towards the horizon): only real detail is compared. */
function flatten(a) {
  let m = 0, sx = 0, sy = 0;
  const c = (PP - 1) / 2;
  for (let j = 0; j < PP; j++) for (let i = 0; i < PP; i++) { const v = a[j * PP + i]; m += v; sx += v * (i - c); sy += v * (j - c); }
  let q = 0;
  for (let i = 0; i < PP; i++) q += (i - c) * (i - c);
  q *= PP;
  m /= PP * PP; const bx = sx / q, by = sy / q;
  const out = new Float32Array(a.length);
  for (let j = 0; j < PP; j++) for (let i = 0; i < PP; i++) out[j * PP + i] = a[j * PP + i] - m - bx * (i - c) - by * (j - c);
  return out;
}
function nccT(a, b) {
  a = flatten(a); b = flatten(b);
  let ma = 0, mb = 0;
  for (let i = 0; i < a.length; i++) { ma += a[i]; mb += b[i]; }
  ma /= a.length; mb /= b.length;
  let sab = 0, saa = 0, sbb = 0;
  for (let i = 0; i < a.length; i++) { const x = a[i] - ma, y = b[i] - mb; sab += x * y; saa += x * x; sbb += y * y; }
  if (Math.sqrt(saa / a.length) < 6 || Math.sqrt(sbb / b.length) < 6) return 0;
  return sab / Math.sqrt(saa * sbb);
}
/** The middle of a picture (the edges, where logos and bands sit, left out). */
function centreT(t) {
  const w = Math.max(2, Math.round(t.w * 0.64)), h = Math.max(2, Math.round(t.h * 0.64)), g = new Float32Array(w * h);
  for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) {
    const x = Math.min(t.w - 1, Math.floor(t.w * 0.18 + (i + 0.5) * t.w * 0.64 / w)), y = Math.min(t.h - 1, Math.floor(t.h * 0.18 + (j + 0.5) * t.h * 0.64 / h));
    g[j * w + i] = t.g[y * t.w + x];
  }
  return { w, h, g };
}
function insideT(big, small) {
  const r = small.w / small.h, whole = sampleT(small, 0, 0, small.w, small.h);
  let best = -1;
  for (const sc of SCALES) {
    let cw = big.w * sc, ch = cw / r;
    if (ch > big.h) { ch = big.h * sc; cw = ch * r; }
    if (cw > big.w + 0.5 || ch > big.h + 0.5) continue;
    for (let a = 0; a <= 6; a++) for (let c = 0; c <= 6; c++) {
      const v = nccT(sampleT(big, (big.w - cw) * a / 6, (big.h - ch) * c / 6, cw, ch), whole);
      if (v > best) best = v;
    }
  }
  return best;
}
/** True when two pictures are the same photo: resized, re-compressed, or one trimmed from the other. */
function gridT(t, n) {
  const out = new Float32Array(n * n);
  for (let j = 0; j < n; j++) for (let i = 0; i < n; i++) out[j * n + i] = t.g[Math.min(t.h - 1, Math.floor((j + 0.5) * t.h / n)) * t.w + Math.min(t.w - 1, Math.floor((i + 0.5) * t.w / n))];
  return out;
}
function samePicture(a, b) {
  if (!a || !b || !a.g || !b.g) return false;
  if (Math.abs(a.w / a.h - b.w / b.h) < 0.04) {
    // the same shape: almost the same shades everywhere is the same photo (also a nearly plain one, like sky)
    const x = gridT(a, 32), y = gridT(b, 32);
    let d = 0, far = 0;
    for (let i = 0; i < x.length; i++) { const e = Math.abs(x[i] - y[i]); d += e; if (e > 12) far++; }   // a strongly different spot: another photo
    if (d / x.length < 4.5 && far <= 1) return true;
  }
  if (Math.max(insideT(a, b), insideT(b, a)) >= 0.85) return true;
  // a newspaper's "share" copy often has a logo or a coloured band at an edge: compare the middles too
  return Math.max(insideT(a, centreT(b)), insideT(b, centreT(a))) >= 0.85;
}

/** BGRA pixels -> the small grey copy. */
function thumbOf(bgra, w, h) {
  const g = new Float32Array(w * h);
  for (let i = 0; i < w * h; i++) g[i] = (bgra[i * 4 + 2] * 299 + bgra[i * 4 + 1] * 587 + bgra[i * 4] * 114) / 1000;
  return { w, h, g };
}

/** Is it the same incident? */
async function same(a, b, cache, budget, fp) {
  if (F.sameStory(F.sig(a.title), F.sig(b.title))) return true;
  const ta = F.words(a.title), tb = F.words(b.title);
  let titleCommon = 0;
  for (const w of ta) if (tb.has(w)) titleCommon++;
  const na = names(a), nb = names(b);
  let common = 0;
  for (const w of na) if (nb.has(w)) common++;
  const min = Math.min(na.size, nb.size);
  if (!min) return false;
  const share = common / min;
  // the text alone is clear: the same people, places and organisations, and the headlines tell the same event
  if (titleCommon >= 1 && common >= 4 && share >= 0.3) return true;
  if (common >= 6 && share >= 0.45) return true;
  // the text is close but not clear: the same photo settles it
  if ((titleCommon >= 1 && common >= 2) || common >= 3) return samePhoto(a, b, cache, budget, fp);
  return false;
}

/** The story that stays: the fuller one (the same choice on both devices). */
function pick(a, b) {
  const la = (a.points || []).length, lb = (b.points || []).length;
  if (la !== lb) return la > lb ? a : b;
  return a.ukey <= b.ukey ? a : b;
}

async function join(store, keep, other, cache, fp) {
  let lines = (keep.points || []).slice();
  lines.push(...E.story(keep.title, other.points || [], null, MAX_STORY, lines));
  lines = await require('./fetcher').smooth(store, keep.title, lines);     // one smooth story: each fact once
  let source = keep.source || '';
  for (const s of String(other.source || '').split(/,\s*/)) {
    const t = s.trim();
    if (t && !source.toLowerCase().includes(t.toLowerCase())) source = source ? source + ', ' + t : t;
  }
  const pics = Md.split(keep.pics);
  const pk = new Set(pics.map(([u]) => Md.picKey(u)));
  const plenty = { left: 12 };
  const have = await prints(pics, cache, plenty, fp);
  for (const x of Md.split(other.pics)) {
    if (pics.length >= 5 || pk.has(Md.picKey(x[0]))) continue;
    pk.add(Md.picKey(x[0]));
    // the same photo from another newspaper (another address, another size) is kept once
    const fx = await prints([x], cache, plenty, fp);
    if (fx.some((f) => have.some((h) => samePicture(f, h)))) continue;
    pics.push(x);
    have.push(...fx);
  }
  const math = Md.split(keep.math);
  const mk = new Set(math.map(([f]) => f));
  for (const x of Md.split(other.math)) if (math.length < 6 && !mk.has(x[0])) { mk.add(x[0]); math.push(x); }
  keep.points = lines;
  keep.source = source;
  keep.pics = pics.length ? Md.join(pics) : (keep.pics || other.pics ? Md.NONE : '');
  keep.math = math.length ? Md.join(math) : (keep.math || other.math ? Md.NONE : '');
  if (other.star) keep.star = true;
  store.touch(keep);
  store.moveWords(other.id, keep);
  store.deleteForever(other.id);        // not to the bin: it lives on inside the joined story
}

/** Joins the same-incident stories of one day. Returns how many were joined into others. */
async function sameDay(store, day, fp = fingerprint) {
  const list = store.list(null, '', false).filter((n) => n.day === day && !n.del && n.topic !== T.RESEARCH);
  const cache = new Map();
  const budget = { left: MAX_PHOTO_CHECKS };
  const gone = new Set();
  let joined = 0;
  for (let i = 0; i < list.length; i++) {
    const a = list[i];
    if (gone.has(a.id)) continue;
    for (let j = i + 1; j < list.length; j++) {
      const b = list[j];
      if (gone.has(b.id) || a.topic !== b.topic) continue;
      if (!(await same(a, b, cache, budget, fp))) continue;
      const keep = pick(a, b), other = keep === a ? b : a;
      await join(store, keep, other, cache, fp);
      require('./fetcher').smoothed(store, keep.ukey, true);
      gone.add(other.id);
      joined++;
      if (other === a) break;           // a was joined into b
    }
  }
  // stories made from several newspapers before this check: written once as one smooth story
  const Fx = require('./fetcher');
  let redo = 0;
  for (const n of list) {
    if (redo >= 4 || gone.has(n.id) || n.del || !String(n.source || '').includes(',') || Fx.smoothed(store, n.ukey)) continue;
    const lines = n.points || [];
    const t = await Fx.smooth(store, n.title, lines);
    if (JSON.stringify(t) !== JSON.stringify(lines)) { n.points = t; store.touch(n); }
    Fx.smoothed(store, n.ukey, true);
    redo++;
    if ((store.get('gemini_key') || '').trim()) await new Promise((r) => setTimeout(r, 3000));     // Gemini's free limit
  }
  return joined;
}

module.exports = { sameDay, same, names, hashBitmap, samePicture, thumbOf };
