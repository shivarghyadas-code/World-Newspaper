'use strict';
/**
 * The Telegraph's own e-paper (epaper.telegraphindia.com): the printed newspaper, page by page, exactly as printed.
 * Each page of an edition has a page of its own on the e-paper site, and it lists every page of the day with its
 * picture. The app reads that list and brings the full-size page pictures from the paper's own server, kept on this
 * PC so a day's paper reads again without the internet. (Same as the tablet app's Epaper.java.)
 */
const fs = require('fs');
const path = require('path');

const SITE = 'https://epaper.telegraphindia.com';
const IMG = 'https://assets-abp.ttef.in/ttlive/';
const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';

const EDITIONS = [
  { id: 'calcutta', name: 'Calcutta', path: 'calcutta-edition/29' },
  { id: 'nbengal', name: 'North Bengal', path: 'nbengal/30' },
  { id: 'sbengal', name: 'South Bengal', path: 'sbengal-midnapurnadia/31' },
];
const edition = (id) => EDITIONS.find((e) => e.id === id) || EDITIONS[0];
/** The replica edition of a newspaper from papers.json (made from its website), not a printed e-paper. */
const replicaEdition = (paperId, name) => ({ id: 'r_' + paperId, name, path: null, replica: true });
const NOT_MADE = 'not made yet';
const unesc = (s) => s.replace(/&quot;/g, '"').replace(/&#0?39;/g, "'").replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&');
const esc = (s) => s.replace(/[.*+?^${}()|[\]\\/]/g, '\\$&');
const pad = (n) => String(n).padStart(2, '0');
const today = () => { const d = new Date(); return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()); };

async function get(url, binary) {
  let last;
  for (let attempt = 0; attempt < 3; attempt++) {
    try {
      const ctl = new AbortController();
      const timer = setTimeout(() => ctl.abort(), 30000);
      try {
        const r = await fetch(url, { headers: { 'User-Agent': UA, Referer: SITE + '/' }, signal: ctl.signal });
        if (!r.ok) { try { r.body && r.body.cancel().catch(() => {}); } catch (x) { /* ignore */ } }   // never left half-read
        if (r.status === 404) { const e = new Error('not found'); e.final = true; throw e; }
        if (!r.ok) throw new Error('the e-paper answered ' + r.status);
        return binary ? Buffer.from(await r.arrayBuffer()) : await r.text();
      } finally { clearTimeout(timer); }
    } catch (e) {
      last = e;
      if (e.final) throw e;
      await new Promise((res) => setTimeout(res, 800 * (attempt + 1)));
    }
  }
  throw last || new Error('no answer');
}

class Epaper {
  constructor(dir) { this.root = path.join(dir, 'paper'); }

  dayDir(e, day) { return path.join(this.root, e.id, day); }

  /** The newest day the e-paper has for this edition. */
  async latestDay(e) {
    if (e.replica) return today();
    const home = await get(SITE + '/');
    const re = new RegExp(esc(e.path) + '/(\\d{4}-\\d\\d-\\d\\d)/page-1\\.html', 'g');
    let best = '';
    for (const m of home.matchAll(re)) if (m[1] > best) best = m[1];
    return best || today();
  }

  newestSaved(e) {
    try { const d = fs.readdirSync(path.join(this.root, e.id)).sort(); return d.length ? d[d.length - 1] : null; } catch (x) { return null; }
  }

  /** Every page of one day's paper: [{num, id, section}] (saved, so it opens without the internet). */
  async issue(e, day) {
    const dir = this.dayDir(e, day), list = path.join(dir, 'pages.json');
    try { const p = JSON.parse(fs.readFileSync(list, 'utf8')); if (p.length) return mainOnly(e, p); } catch (x) { /* not saved yet */ }
    if (e.replica) throw new Error(NOT_MADE);
    const html = await get(SITE + '/' + e.path + '/' + day + '/page-1.html');
    const pre = esc(e.path + '/' + day + '/page-');
    const byNum = new Map();
    for (const m of html.matchAll(new RegExp('(?<!t2/)' + pre + '(\\d+)\\.html[\\s\\S]{0,400}?webepaper/photos/thumbs/(\\d+)\\.png', 'g'))) {
      const n = Number(m[1]);
      if (!byNum.has(n)) byNum.set(n, { num: n, id: m[2], section: '' });
    }
    for (const m of html.matchAll(new RegExp('(?<!t2/)' + pre + '(\\d+)\\.html"[^>]*>\\s*([A-Za-z][A-Za-z0-9 &\'\\-]{1,30}?)\\s*<', 'g'))) {
      const p = byNum.get(Number(m[1]));
      if (p && !p.section) p.section = m[2].trim();
    }
    if (!byNum.size) { const one = html.match(/webepaper\/photos\/(\d+)\.png/); if (one) byNum.set(1, { num: 1, id: one[1], section: '' }); }
    if (!byNum.size) throw new Error('The paper for ' + day + ' is not out yet.');
    const pages = [...byNum.values()].sort((a, b) => a.num - b.num);
    fs.mkdirSync(dir, { recursive: true });
    fs.writeFileSync(list, JSON.stringify(pages));
    return mainOnly(e, pages);
  }

  have(e, day, p) { try { return fs.statSync(path.join(this.dayDir(e, day), p.num + '.img')).size > 1000; } catch (x) { return false; } }

  /** The picture of one page, on this PC (brought from the paper's server the first time). */
  async pageFile(e, day, p) {
    const f = path.join(this.dayDir(e, day), p.num + '.img');
    if (this.have(e, day, p)) return f;
    if (e.replica) throw new Error('This page of the replica is missing. Make the replica again.');
    let data;
    try {
      data = await get(IMG + day.replace(/-/g, '') + '/webepaper/photos/' + p.id + '.png', true);
    } catch (first) {
      const html = await get(SITE + '/' + e.path + '/' + day + '/page-' + p.num + '.html');
      const m = html.match(/(https?:\/\/[^"'\s]*?\/webepaper\/photos\/\d+\.(?:png|jpg))/);
      if (!m) throw first;
      data = await get(m[1], true);
    }
    fs.mkdirSync(path.dirname(f), { recursive: true });
    fs.writeFileSync(f + '.part', data);
    fs.renameSync(f + '.part', f);
    // where each story sits on the page (double-click: highlight and save a story), read once with the page
    if (!fs.existsSync(this.mapFile(e, day, p))) await this.fetchMap(e, day, p).catch(() => {});
    return f;
  }

  // ---------------------------------------------------------------- where the stories sit on a page
  // A replica writes it down itself (N.map). The Telegraph's e-paper marks each story of a printed page as a box on
  // its own web page of that page: <div class="article-layer art" data-article-id=".." style="top: 7.52%; left: ...">.
  mapFile(e, day, p) { return path.join(this.dayDir(e, day), p.num + '.map'); }
  async fetchMap(e, day, p) {
    const html = await get(SITE + '/' + e.path + '/' + day + '/page-' + p.num + '.html');
    const out = [];
    for (const m of html.matchAll(/<div[^>]*class="article-layer art"[^>]*>/g)) {
      const tag = m[0];
      const at = (n) => { const x = tag.match(new RegExp('\\s' + n + '="([^"]*)"')); return x ? unesc(x[1]).trim() : ''; };
      const style = at('style');
      const pc = (n) => { const x = style.match(new RegExp('(?:^|;|\\s)' + n + '\\s*:\\s*([0-9.]+)%')); return x ? Number(x[1]) / 100 : 0; };
      const id = at('data-article-id'), w = pc('width'), h = pc('height');
      if (id && w > 0 && h > 0) out.push({ id, t: at('title'), r: [[pc('left'), pc('top'), w, h]] });
    }
    fs.mkdirSync(this.dayDir(e, day), { recursive: true });
    fs.writeFileSync(this.mapFile(e, day, p), JSON.stringify(out));
  }
  /** The stories on a page: [{id, t, r: [[x, y, w, h], ...]}] in fractions of the page. */
  async stories(e, day, p, fetch) {
    const f = this.mapFile(e, day, p);
    if (!fs.existsSync(f) && fetch && !e.replica) await this.fetchMap(e, day, p).catch(() => {});
    try { return JSON.parse(fs.readFileSync(f, 'utf8')); } catch (x) { return []; }
  }

  cleanup(keepDays) {
    if (!keepDays) return;
    const d = new Date(); d.setDate(d.getDate() - keepDays);
    const oldest = d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
    for (const ed of safeList(this.root)) for (const day of safeList(path.join(this.root, ed))) {
      if (day < oldest) fs.rmSync(path.join(this.root, ed, day), { recursive: true, force: true });
    }
  }
  savedMb() { return Math.round(size(this.root) / 1048576); }
  deleteAll() { fs.rmSync(this.root, { recursive: true, force: true }); }
}
/** Supplements printed with the paper (T2 and the like) are left out: only the main newspaper is shown. */
const EXTRA = /^(t\s?2|t2\b.*|supplement.*|classifieds?|graphiti|telekids|know ?how|careers?|property|matrimonial.*|jobs.*)$/i;
function mainOnly(e, pages) {
  if (e.replica) return pages;
  const cut = pages.findIndex((p, i) => i > 0 && EXTRA.test((p.section || '').trim()));
  return cut > 0 ? pages.slice(0, cut) : pages;
}
function safeList(d) { try { return fs.readdirSync(d); } catch (x) { return []; } }
function size(p) { try { const s = fs.statSync(p); return s.isFile() ? s.size : safeList(p).reduce((n, k) => n + size(path.join(p, k)), 0); } catch (x) { return 0; } }

module.exports = { Epaper, EDITIONS, edition, replicaEdition, today, NOT_MADE };
