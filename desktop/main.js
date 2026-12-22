'use strict';
/**
 * World Newspaper for Windows: The Telegraph exactly as it was printed (its own e-paper), and every other newspaper as
 * a replica (its website read in a hidden window and set as printed pages), with pages that turn like paper.
 */
const { app, BrowserWindow, ipcMain, nativeTheme, dialog, net, nativeImage } = require('electron');
const path = require('path');
const fs = require('fs');
const { Epaper, EDITIONS, edition, replicaEdition, today } = require('./core/epaper');
const PAPERS = require('./core/papers.json');
const TELEGRAPH = 'telegraph_in';
const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';

// A network fault deep inside a download (a website closing the connection half-way) must never stop the app or show
// an error box: the download it belonged to simply counts as failed.
process.on('uncaughtException', (e) => { try { console.error('ignored:', e && e.stack || e); } catch (x) { /* ignore */ } });
process.on('unhandledRejection', (e) => { try { console.error('ignored:', e && e.stack || e); } catch (x) { /* ignore */ } });

if (!app.requestSingleInstanceLock()) app.quit();
let win, ep, settingsFile, settings = { paper: TELEGRAPH, edition: 'calcutta', theme: 'system', keep_days: 14, sound: true, read: {} };

function saveSettings() { try { fs.writeFileSync(settingsFile, JSON.stringify(settings)); } catch (e) { /* not saved */ } }

function createWindow() {
  win = new BrowserWindow({
    width: 1400, height: 940, minWidth: 700, minHeight: 600, title: 'World Newspaper', icon: path.join(__dirname, 'icon.png'),
    show: false, autoHideMenuBar: true, backgroundColor: '#57524A',
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, nodeIntegration: false, sandbox: true },
  });
  win.loadFile(path.join(__dirname, 'web', 'index.html'));
  win.once('ready-to-show', () => { win.maximize(); win.show(); });
  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  win.webContents.on('will-navigate', (e) => e.preventDefault());
}

app.on('second-instance', () => { if (win) { if (win.isMinimized()) win.restore(); win.focus(); } });
app.whenReady().then(() => {
  ep = new Epaper(app.getPath('userData'));
  settingsFile = path.join(app.getPath('userData'), 'settings.json');
  try { Object.assign(settings, JSON.parse(fs.readFileSync(settingsFile, 'utf8'))); } catch (e) { /* first start */ }
  nativeTheme.themeSource = settings.theme;
  createWindow();
});
app.on('window-all-closed', () => app.quit());

const paperOf = (id) => PAPERS.find((p) => p.id === id);
/** The Telegraph: its printed e-paper edition. Any other paper: its replica edition. */
function editionOf(paperId) {
  if (paperId === TELEGRAPH || !paperOf(paperId)) return edition(settings.edition);
  return replicaEdition(paperId, paperOf(paperId).name);
}

// Replica downloads go through Chromium's own network stack (net.fetch), the same one the browser uses: it copes
// with hundreds of downloads in a row, and a body that is not wanted is always cancelled, never left half-read.
const drop = (r) => { try { if (r && r.body) r.body.cancel().catch(() => {}); } catch (e) { /* ignore */ } };
async function download(url, accept) {
  const ctl = new AbortController();
  const t = setTimeout(() => ctl.abort(), 30000);
  try {
    // always the newest copy: a stored (cached) copy of a paper's list of stories could miss the latest news
    const r = await net.fetch(url, { headers: { 'User-Agent': UA, Accept: accept }, signal: ctl.signal, cache: 'no-store' });
    return r;
  } finally { clearTimeout(t); }
}
async function fetchText(url) {
  let r;
  try {
    r = await download(url, 'text/html,application/xhtml+xml,application/xml,application/rss+xml,text/xml;q=0.9,*/*;q=0.8');
    if (!r.ok) { drop(r); return ''; }
    return await r.text();
  } catch (e) { drop(r); return ''; }
}
async function fetchImage(url) {
  let r;
  try {
    r = await download(url, 'image/avif,image/webp,image/jpeg,image/png,image/*;q=0.8');
    if (!r.ok) { drop(r); return ''; }
    const type = (r.headers.get('content-type') || '').split(';')[0].trim();
    if (!/^image\//.test(type) || /svg/.test(type)) { drop(r); return ''; }
    const buf = Buffer.from(await r.arrayBuffer());
    return buf.length > 12 << 20 ? '' : 'data:' + type + ';base64,' + buf.toString('base64');
  } catch (e) { drop(r); return ''; }
}

// ---------------------------------------------------------------- making a replica in a hidden window
let job = null;
ipcMain.handle('rep', async (e, name, args) => {
  if (!job || e.sender !== job.win.webContents) return null;
  const a = args || [];
  switch (name) {
    case 'job': return { paper: job.paper, day: job.day };
    case 'get': return fetchText(String(a[0]));
    case 'image': return fetchImage(String(a[0]));
    case 'page': {
      const m = String(a[2]).match(/^data:image\/\w+;base64,(.*)$/);
      if (m) {
        fs.writeFileSync(path.join(job.dir, Number(a[0]) + '.img'), Buffer.from(m[1], 'base64'));
        // where each story sits on the page (double-click: highlight and save a story)
        if (typeof a[3] === 'string' && a[3].startsWith('[')) fs.writeFileSync(path.join(job.dir, Number(a[0]) + '.map'), a[3]);
        job.pages.push({ num: Number(a[0]), id: 'r' + a[0], section: String(a[1] || '') });
      }
      return true;
    }
    case 'progress': if (win) win.webContents.send('replica-progress', { text: String(a[0]), pct: Number(a[1]) }); return true;
    case 'done': {
      const j = job; job = null;
      try { j.win.destroy(); } catch (x) { /* closed */ }
      if (a[0] && j.pages.length) {
        j.pages.sort((x, y) => x.num - y.num);
        fs.writeFileSync(path.join(j.dir, 'pages.json'), JSON.stringify(j.pages));
        j.resolve({ ok: true });
      } else j.resolve({ ok: false, error: String(a[1] || 'The replica could not be made.') });
      return true;
    }
    default: return null;
  }
});
function makeReplica(paperId) {
  const p = paperOf(paperId);
  if (!p) return Promise.resolve({ ok: false, error: 'Unknown newspaper' });
  if (job) { try { job.win.destroy(); } catch (x) { /* closed */ } job.resolve({ ok: false, error: 'stopped' }); job = null; }
  const e = editionOf(paperId), day = today();
  const dir = ep.dayDir(e, day);
  fs.rmSync(dir, { recursive: true, force: true });
  fs.mkdirSync(dir, { recursive: true });
  return new Promise((resolve) => {
    const w = new BrowserWindow({ show: false, width: 800, height: 600, webPreferences: { preload: path.join(__dirname, 'replica-preload.js'), contextIsolation: true, sandbox: true, backgroundThrottling: false } });
    const paper = Object.assign({}, p, { country: new Intl.DisplayNames(['en'], { type: 'region' }).of(p.cc) });
    job = { win: w, paper, day, dir, pages: [], resolve };
    w.webContents.on('will-navigate', (x) => x.preventDefault());
    w.on('closed', () => { if (job && job.win === w) { job = null; resolve({ ok: false, error: 'stopped' }); } });
    w.loadFile(path.join(__dirname, 'web', 'replica.html'));
  });
}

// ---------------------------------------------------------------- 📄 the paper as a PDF
async function savePdf(paperId, day) {
  const e = editionOf(paperId);
  const pages = await ep.issue(e, day);
  const name = (paperId === TELEGRAPH ? 'The Telegraph' : paperOf(paperId).name).replace(/[^A-Za-z0-9 ]/g, '').trim().replace(/ /g, '-');
  const r = await dialog.showSaveDialog(win, { title: 'Save this paper as PDF', defaultPath: name + '-' + day + '.pdf', filters: [{ name: 'PDF', extensions: ['pdf'] }] });
  if (r.canceled || !r.filePath) return { ok: false };
  const files = [];
  for (const p of pages) files.push(await ep.pageFile(e, day, p));
  const html = '<!DOCTYPE html><html><head><meta charset="utf-8"><style>@page{size:330mm 510.3mm;margin:0}html,body{margin:0}'
    + 'img{display:block;width:330mm;height:510.3mm;object-fit:contain;page-break-after:always}</style></head><body>'
    + files.map((f) => '<img src="file:///' + f.replace(/\\/g, '/').replace(/ /g, '%20') + '">').join('') + '</body></html>';
  const tmp = path.join(app.getPath('temp'), 'world-newspaper-pdf.html');
  fs.writeFileSync(tmp, html);
  const w = new BrowserWindow({ show: false, webPreferences: { sandbox: true } });
  try {
    await w.loadFile(tmp);
    await w.webContents.executeJavaScript('Promise.all([...document.images].map(i=>i.complete?1:new Promise(r=>{i.onload=i.onerror=r})))');
    const pdf = await w.webContents.printToPDF({ preferCSSPageSize: true, printBackground: true });
    fs.writeFileSync(r.filePath, pdf);
    return { ok: true, pages: files.length, file: r.filePath };
  } finally { w.destroy(); }
}

// ---------------------------------------------------------------- ✂ saved stories
// A story is saved by cutting every part of it out of the printed page (pictures and all), kept apart from the
// papers so it stays when old papers are deleted.
const storiesDir = () => path.join(app.getPath('userData'), 'stories');
const hashOf = (s) => { let h = 0; for (const ch of String(s)) h = (Math.imul(31, h) + ch.charCodeAt(0)) | 0; return (h >>> 0).toString(16); };
const storyKey = (e, day, id) => (e.id + '_' + day + '_' + hashOf(id)).replace(/[^A-Za-z0-9_-]/g, '_');
const isSaved = (e, day, id) => fs.existsSync(path.join(storiesDir(), storyKey(e, day, id), 'info.json'));
const paperNameOf = (paperId, e) => (e.replica ? e.name : 'The Telegraph \u2022 ' + e.name + ' edition');

async function saveStory(paperId, day, index, story) {
  const e = editionOf(paperId);
  const pages = await ep.issue(e, day);
  const dir = path.join(storiesDir(), storyKey(e, day, story.id)), tmp = dir + '.part';
  fs.rmSync(tmp, { recursive: true, force: true });
  fs.mkdirSync(tmp, { recursive: true });
  let parts = 0, title = story.t || '';
  const onPages = [];
  for (let i = 0; i < pages.length; i++) {
    const p = pages[i];
    const list = i === index ? [story] : (e.replica ? (await ep.stories(e, day, p, false)).filter((s) => s.id === story.id) : []);
    if (!list.length || !ep.have(e, day, p)) continue;
    const img = nativeImage.createFromPath(path.join(ep.dayDir(e, day), p.num + '.img'));
    const { width: W, height: H } = img.getSize();
    if (!W) continue;
    for (const s of list) {
      if (!title) title = s.t || '';
      for (const [x, y, w, h] of s.r) {
        const pad = 0.004;
        const L = Math.max(0, Math.round((x - pad) * W)), T = Math.max(0, Math.round((y - pad) * H));
        const R = Math.min(W, Math.round((x + w + pad) * W)), B = Math.min(H, Math.round((y + h + pad) * H));
        if (R - L < 8 || B - T < 8) continue;
        parts++;
        fs.writeFileSync(path.join(tmp, 'part-' + parts + '.jpg'), img.crop({ x: L, y: T, width: R - L, height: B - T }).toJPEG(90));
        if (onPages[onPages.length - 1] !== p.num) onPages.push(p.num);
      }
    }
  }
  if (!parts) { fs.rmSync(tmp, { recursive: true, force: true }); return { ok: false, error: 'The page is not on this PC.' }; }
  if (!title) title = 'Story on page ' + pages[index].num;
  fs.writeFileSync(path.join(tmp, 'info.json'), JSON.stringify({ title, paper: paperNameOf(paperId, e), edition: e.id, day, pages: onPages, parts, time: Date.now(), story: story.id }));
  fs.rmSync(dir, { recursive: true, force: true });
  fs.renameSync(tmp, dir);
  return { ok: true, parts };
}
const cleanKey = (k) => String(k).replace(/[^A-Za-z0-9_-]/g, '');
const storyApi = {
  /** The stories on a page, each with saved: true/false. */
  stories: async (paperId, day, p, fetch) => {
    const e = editionOf(paperId);
    const list = await ep.stories(e, day, p, !!fetch);
    return list.map((s) => Object.assign({}, s, { saved: isSaved(e, day, s.id) }));
  },
  /** Double-click on a story: saved (or unsaved, when it was saved already). */
  toggleStory: async (paperId, day, index, story) => {
    const e = editionOf(paperId);
    if (isSaved(e, day, story.id)) { fs.rmSync(path.join(storiesDir(), storyKey(e, day, story.id)), { recursive: true, force: true }); return { ok: true, saved: false }; }
    try { const r = await saveStory(paperId, day, index, story); return Object.assign(r, { saved: r.ok }); } catch (err) { return { ok: false, error: err.message }; }
  },
  /** Every saved story, newest first. */
  storyList: () => {
    const out = [];
    for (const k of (() => { try { return fs.readdirSync(storiesDir()); } catch (x) { return []; } })()) {
      try { out.push(Object.assign({ key: k }, JSON.parse(fs.readFileSync(path.join(storiesDir(), k, 'info.json'), 'utf8')))); } catch (x) { /* not a story */ }
    }
    return out.sort((a, b) => b.time - a.time);
  },
  /** One part of a saved story, as a picture (thumb: small, for the list). */
  storyPart: (key, n, thumb) => {
    try {
      const f = path.join(storiesDir(), cleanKey(key), 'part-' + Number(n) + '.jpg');
      if (!thumb) return 'data:image/jpeg;base64,' + fs.readFileSync(f).toString('base64');
      const img = nativeImage.createFromPath(f);
      return img.resize({ width: 220, quality: 'good' }).toDataURL();
    } catch (x) { return null; }
  },
  deleteStory: (key) => { fs.rmSync(path.join(storiesDir(), cleanKey(key)), { recursive: true, force: true }); return true; },
};

const api = {
  init: () => ({ settings, editions: EDITIONS.map((e) => ({ id: e.id, name: e.name })), papers: PAPERS.map((p) => ({ id: p.id, name: p.name, cc: p.cc, color: p.color, country: new Intl.DisplayNames(['en'], { type: 'region' }).of(p.cc) })), version: app.getVersion() }),
  setSetting: (k, v) => {
    if (!['paper', 'edition', 'theme', 'keep_days', 'sound'].includes(k)) return settings;
    settings[k] = v; saveSettings();
    if (k === 'theme') nativeTheme.themeSource = v;
    if (k === 'keep_days') ep.cleanup(v);
    return settings;
  },
  remember: (key, page) => { settings.read[key] = page; saveSettings(); },
  /** The pages of a day (null = the newest paper; offline, the newest one saved on this PC). */
  issue: async (paperId, day) => {
    const e = editionOf(paperId);
    let d = day;
    try {
      if (!d) d = await ep.latestDay(e);
      return { ok: true, day: d, ed: e.id, replica: !!e.replica, pages: await ep.issue(e, d), at: settings.read[e.id + '_' + d] || 0 };
    } catch (err) {
      if (e.replica && err.message === 'not made yet') {
        if (d === today()) return { ok: false, notMade: true, day: d };
        return { ok: false, error: 'A replica is made on the day itself. That day was not opened then, so there is no replica of it.' };
      }
      if (!day) {
        const saved = ep.newestSaved(e);
        if (saved) try { return { ok: true, day: saved, ed: e.id, replica: !!e.replica, pages: await ep.issue(e, saved), at: settings.read[e.id + '_' + saved] || 0, offline: true }; } catch (x) { /* none */ }
      }
      return { ok: false, error: err.message };
    }
  },
  makeReplica: (paperId) => makeReplica(paperId),
  remakeReplica: (paperId) => makeReplica(paperId),
  /** One page's picture, as a data address the screen can show. */
  page: async (paperId, day, p) => {
    try {
      const buf = fs.readFileSync(await ep.pageFile(editionOf(paperId), day, p));
      const type = buf[0] === 0x89 ? 'image/png' : 'image/jpeg';
      return 'data:' + type + ';base64,' + buf.toString('base64');
    } catch (e) { return null; }
  },
  bring: async (paperId, day, p) => { try { await ep.pageFile(editionOf(paperId), day, p); return true; } catch (e) { return false; } },
  have: (paperId, day, p) => ep.have(editionOf(paperId), day, p),
  savedMb: () => ep.savedMb(),
  deleteSaved: () => { ep.deleteAll(); return true; },
  cleanup: () => ep.cleanup(settings.keep_days),
  /** 📚 Every paper kept on this PC: [{ed, day, pages, replica, paper, name}], newest first. */
  library: () => {
    const out = [];
    const root = path.join(app.getPath('userData'), 'paper');
    const ls = (d) => { try { return fs.readdirSync(d); } catch (e) { return []; } };
    for (const ed of ls(root)) for (const day of ls(path.join(root, ed))) {
      let pages = 0;
      try { pages = JSON.parse(fs.readFileSync(path.join(root, ed, day, 'pages.json'), 'utf8')).length; } catch (e) { continue; }
      const replica = ed.startsWith('r_');
      const paper = replica ? ed.slice(2) : TELEGRAPH;
      const name = replica ? ((paperOf(paper) || {}).name || paper) : 'The Telegraph \u2022 ' + edition(ed).name;
      out.push({ ed, day, pages, replica, paper, name });
    }
    return out.sort((a, b) => (a.day === b.day ? a.name.localeCompare(b.name) : a.day < b.day ? 1 : -1));
  },
  cover: (ed, day) => {
    try {
      const buf = fs.readFileSync(path.join(app.getPath('userData'), 'paper', String(ed).replace(/[\\/.]/g, ''), String(day).replace(/[^0-9-]/g, ''), '1.img'));
      return 'data:' + (buf[0] === 0x89 ? 'image/png' : 'image/jpeg') + ';base64,' + buf.toString('base64');
    } catch (e) { return null; }
  },
  deleteIssue: (ed, day) => {
    fs.rmSync(path.join(app.getPath('userData'), 'paper', String(ed).replace(/[\\/.]/g, ''), String(day).replace(/[^0-9-]/g, '')), { recursive: true, force: true });
    return true;
  },
  savePdf: async (paperId, day) => { try { return await savePdf(paperId, day); } catch (e) { return { ok: false, error: e.message }; } },
  ...storyApi,
};
ipcMain.handle('ep', async (e, name, args) => (api[name] ? api[name](...(args || [])) : null));
