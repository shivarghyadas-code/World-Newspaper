'use strict';
/**
 * World Newspaper for Windows. Same news, same filters and same "only the useful part" as the phone app.
 * It lives in the tray (next to the clock) and starts with Windows, so the daily news is collected even if
 * you never open the window. Closing the window only hides it; use the tray icon's "Quit" to stop it fully.
 */
const { app, BrowserWindow, ipcMain, shell, dialog, Tray, Menu, Notification, nativeImage, powerMonitor, nativeTheme } = require('electron');
const fs = require('fs');
const path = require('path');
const { Store, today } = require('./core/store');
const fetcher = require('./core/fetcher');
const G = require('./core/gemini');
const T = require('./core/topics');
const Tr = require('./core/translate');
const Gr = require('./core/grammar');
const Sync = require('./core/sync');

const APP_ID = 'com.shivarghya.worldnewspaper.desktop';
if (!app.requestSingleInstanceLock()) app.quit();

let win = null, tray = null, store = null, quitting = false;
const ICON = path.join(__dirname, 'icon.png');
const hidden = process.argv.includes('--hidden');

function send(ch, data) {
  if (win && !win.isDestroyed()) win.webContents.send(ch, data);
}

/** Window frame and background follow the chosen look too. */
function applyWindowTheme() {
  const t = store.get('theme');
  nativeTheme.themeSource = t === 'dark' || t === 'light' ? t : 'system';
  if (win && !win.isDestroyed()) win.setBackgroundColor(nativeTheme.shouldUseDarkColors ? '#0B1120' : '#F1F5F9');
}

function createWindow(show) {
  win = new BrowserWindow({
    width: 1180, height: 780, minWidth: 760, minHeight: 520,
    title: 'World Newspaper', icon: ICON, show: false, autoHideMenuBar: true,
    backgroundColor: nativeTheme.shouldUseDarkColors ? '#0B1120' : '#F1F5F9',
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, nodeIntegration: false, sandbox: true },
  });
  win.setMenu(null);
  win.loadFile(path.join(__dirname, 'web', 'index.html'));
  win.once('ready-to-show', () => { if (show) win.show(); });
  win.on('close', (e) => {
    if (!quitting) { e.preventDefault(); win.hide(); }
  });
  // Links open in the normal browser, never inside the app.
  win.webContents.setWindowOpenHandler(({ url }) => { if (/^https?:/.test(url)) shell.openExternal(url); return { action: 'deny' }; });
  win.webContents.on('will-navigate', (e, url) => { if (!url.startsWith('file:')) { e.preventDefault(); shell.openExternal(url); } });
}

function showWindow() {
  if (!win || win.isDestroyed()) createWindow(true);
  else { win.show(); if (win.isMinimized()) win.restore(); win.focus(); }
}

function makeTray() {
  tray = new Tray(nativeImage.createFromPath(ICON).resize({ width: 16, height: 16 }));
  tray.setToolTip('World Newspaper');
  tray.setContextMenu(Menu.buildFromTemplate([
    { label: 'Open World Newspaper', click: showWindow },
    { label: 'Collect news now', click: () => collect(true) },
    { type: 'separator' },
    { label: 'Quit', click: () => { quitting = true; app.quit(); } },
  ]));
  tray.on('click', showWindow);
}

function applyStartup() {
  try {
    app.setLoginItemSettings({ openAtLogin: !!store.get('start_with_windows'), args: ['--hidden'] });
  } catch (e) { /* not available when run unpacked */ }
}

// ------------------------------------------------------------------ the daily fetch

/** Bengali meanings of a word (one per line) and which one fits its sentence: {meaning, best}. */
async function findMeaning(word, sentence) {
  // Gemini (when you have a key) reads the sentence: its meanings first, with the one that fits
  let gem = [], best = -1;
  // Google's dictionary is asked at the same time as Gemini, so a slow Gemini never holds the meanings back
  const gooP = Tr.bengali(word).then((t) => Tr.lines(t)).catch(() => []);
  const k = meaningKey();                // the word-meanings key (or the main key when it is empty)
  if (k) { try { const r = await G.meanings(k, store.get('model'), word, sentence); gem = r.lines; best = r.best; } catch (e) { gem = []; best = -1; } }
  // Google's dictionary meanings after them (no repeats, no "word in Bengali letters")
  const goo = await gooP;
  const all = [...gem];
  for (const g of goo) if (!all.includes(g) && all.length < 6) all.push(g);
  if (best < 0 && all.length >= 2 && sentence) { try { best = Tr.bestIndex(all, await Tr.sentence(sentence)); } catch (e) { best = -1; } }
  return { meaning: all.join('\n'), best: Math.max(0, best) };
}

/**
 * Words saved while reading, before their meaning came (best -2 = "meaning pending"): the meanings are found here in
 * the background and saved into the words, so reading never has to wait. A meaning you typed yourself is never
 * replaced. Words still without a meaning (no internet) are tried again later.
 */
const PENDING = -2;
let filling = false, fillAgain = false;
async function fillPending() {
  if (filling) { fillAgain = true; return; }
  filling = true;
  try {
    do {
      fillAgain = false;
      const todo = store.data.words.filter((w) => !w.del && w.best === PENDING && !String(w.meaning || '').trim());
      for (const w of todo) {
        let r = null;
        try { r = await findMeaning(w.word, w.sentence || ''); } catch (e) { r = null; }
        const now = store.data.words.find((x) => x.id === w.id);
        if (!now || now.del || now.best !== PENDING || String(now.meaning || '').trim()) continue;   // changed meanwhile
        if (r && r.meaning) {
          store.updateWord(w.id, now.word, r.meaning, r.best);
          changed();
          send('toast', 'Meaning found for \u201C' + now.word + '\u201D');
        }
        await new Promise((res) => setTimeout(res, 1500));      // gently, one word after another
      }
    } while (fillAgain);
  } finally { filling = false; }
}

/** The Gemini key for word meanings: its own key when one is set, otherwise the main (summaries) key. */
function meaningKey() {
  return (store.get('meaning_key') || '').trim() || (store.get('gemini_key') || '').trim();
}

// ------------------------------------------------------------------ phone <-> PC sync

let syncTimer = null;
async function syncNow() {
  if (!Sync.configured(store)) return 0;
  const n = await Sync.run(store);
  if (n > 0) send('reload', null);
  send('synced', { n, note: store.get('sync_note'), last: store.get('last_sync') });
  return n;
}
/** Something changed on this PC: send it to the phone in a few seconds. */
function changed() {
  clearTimeout(syncTimer);
  syncTimer = setTimeout(syncNow, 3000);
}

async function collect(manual) {
  if (fetcher.state.running) return;
  // automatic daily run: maybe the phone already collected today's news; then just take it
  if (!manual && Sync.configured(store)) {
    await syncNow();
    if (store.get('last_day') === today()) return;
  }
  send('busy', true);
  const r = await fetcher.run(store, (s, pct) => { send('status', s); send('progress', pct); });
  send('busy', false);
  send('reload', null);
  syncNow();      // share the new stories with the phone
  if (r && r.saved > 0 && store.get('notify') && Notification.isSupported()) {
    const n = new Notification({ title: r.saved + ' new articles saved', body: r.heads.join('\n'), icon: ICON });
    n.on('click', showWindow);
    n.show();
  } else if (manual && r && r.saved === 0) {
    send('toast', store.get('last_note') || 'No new news right now. Try again later.');
  }
}

function tick() {
  if (fetcher.state.running) return;
  if (fetcher.dueToday(store)) { collect(false); return; }
  // daytime refresh (up to 3 times between 9 am and 10 pm, 3+ hours apart) so developing stories get their new facts
  const now = new Date(), day = today();
  const done = store.get('refresh_day') === day ? (store.get('refresh_count') || 0) : 0;
  if (store.get('last_day') === day && now.getHours() >= 9 && now.getHours() < 22 && done < 3
      && Date.now() - (store.get('last_time') || 0) > 3 * 3600000) {
    store.set('refresh_day', day);
    store.set('refresh_count', done + 1);
    collect(false);
  }
}

// ------------------------------------------------------------------ what the screen can ask for

function handlers() {
  const h = {
    init: () => ({
      // extra: films, business, crime, Kolkata — switched with the turned-round switches, not a topic_ switch
      settings: store.settings(), topics: T.COLLECT.map((id) => { const p = require('./core/papers').paper(id); return { id, name: T.NAME[id], short: T.SHORT[id], emoji: T.EMOJI[id], color: T.COLOR[id], extra: !T.ALL.includes(id), cc: p ? p.cc : '', sections: p ? p.sections.map((x) => x[0]) : [], country: p ? new Intl.DisplayNames(['en'], { type: 'region' }).of(p.cc) : '' }; }),
      busy: fetcher.state.running, status: fetcher.state.status, version: app.getVersion(), today: today(),
    }),
    // a topic switched off keeps its stories, hidden until it is switched on again (starred ones still show)
    list: (topic, search, starred) => store.list(topic || null, search || '', !!starred)
      .filter((n) => starred || T.topicOn((k) => store.get(k), n.topic) || !T.COLLECT.includes(n.topic)),
    days: () => store.days(),
    star: (id, on) => { store.setStar(id, on); changed(); },
    remove: (id) => { store.remove(id); changed(); },
    restore: (id) => { store.restore(id); changed(); },
    deleteForever: (id) => { store.deleteForever(id); changed(); },
    deleted: () => store.deleted(),
    anyOne: (id) => store.anyOne(id),
    fullscreen: (on) => { if (win && !win.isDestroyed()) win.setFullScreen(!!on); return true; },
    /** A picture of part of the window (for the Genie animation of pop-ups). */
    capture: async (r) => {
      if (!win || win.isDestroyed() || !r) return null;
      const rect = { x: Math.max(0, Math.round(r.x)), y: Math.max(0, Math.round(r.y)), width: Math.round(r.width), height: Math.round(r.height) };
      if (rect.width < 4 || rect.height < 4) return null;
      try { const img = await win.webContents.capturePage(rect); return img.isEmpty() ? null : img.toDataURL(); } catch (e) { return null; }
    },
    /** 🗑️ Deleted page: every deleted story removed for good (on the phone too, through sync). */
    emptyBin: () => {
      const bin = store.deleted();
      for (const n of bin) store.deleteForever(n.id);
      changed();
      setTimeout(syncNow, 1500);
      return bin.length;
    },
    /** Removes stories that are now kept in a PDF (on the phone too, through sync). Your words stay. */
    removeNews: (ids) => {
      let n = 0;
      for (const id of ids || []) if (store.anyOne(id)) { store.deleteForever(id); n++; }   // deleted ones too (Deleted page)
      changed();
      setTimeout(syncNow, 1500);
      return n;
    },
    /** Moves the selected stories to 🗑️ Deleted (they can be restored there). Your words stay. */
    trashNews: (ids) => {
      let n = 0;
      for (const id of ids || []) if (store.one(id)) { store.remove(id); n++; }
      changed();
      setTimeout(syncNow, 1500);
      return n;
    },
    /** opts: {from, to, pics} — the dates of the news and whether its pictures are printed. Returns {text, ids, count}. */
    exportPdf: async (mode, opts = {}) => {
      mode = ['all', 'news', 'words'].includes(mode) ? mode : 'all';
      opts = mode === 'words' ? {} : (opts || {});
      const name = mode === 'words' ? 'My-Words-' : mode === 'news' ? 'World-Newspaper-only-news-' : 'World-Newspaper-';
      const r = await dialog.showSaveDialog(win, {
        title: mode === 'words' ? 'Export my words as PDF' : 'Export as PDF', defaultPath: name + today() + '.pdf', filters: [{ name: 'PDF', extensions: ['pdf'] }],
      });
      if (r.canceled || !r.filePath) return '';
      const P = require('./core/pdf'), Md = require('./core/media');
      const stories = P.storiesFor(store, mode, opts);
      if (mode !== 'words' && !stories.length) return { text: 'No news saved between these dates', ids: [], count: 0 };
      if (opts.pics) {
        // up to 3 real article pictures per story (from the picture store, downloaded if needed), 4 at a time
        opts.pics = new Map();
        const jobs = [];
        for (const n of stories) for (const [u, c] of Md.split(n.pics).slice(0, 3)) jobs.push({ id: n.id, u, c });
        let next = 0;
        const work = async () => {
          while (next < jobs.length) {
            const j = jobs[next++];
            let src = null;
            try { src = await h.picture(j.u); } catch (e) { src = null; }
            if (!src) continue;
            if (!opts.pics.has(j.id)) opts.pics.set(j.id, []);
            opts.pics.get(j.id).push({ src, cap: j.c });
          }
        };
        await Promise.all([work(), work(), work(), work()]);
      } else delete opts.pics;
      const html = P.html(store, mode, opts);
      const tmp = path.join(app.getPath('temp'), 'world-newspaper-export.html');
      fs.writeFileSync(tmp, html, 'utf8');
      const pw = new BrowserWindow({ show: false, webPreferences: { sandbox: true, javascript: false } });
      try {
        await pw.loadFile(tmp);
        const pdf = await pw.webContents.printToPDF({
          pageSize: 'A4', printBackground: true, displayHeaderFooter: true,
          headerTemplate: '<span></span>',
          footerTemplate: '<div style="font-size:8px;color:#94a3b8;width:100%;text-align:center">World Newspaper \u2022 page <span class="pageNumber"></span> of <span class="totalPages"></span></div>',
          margins: { top: 0.5, bottom: 0.6, left: 0.55, right: 0.55 },
        });
        fs.writeFileSync(r.filePath, pdf);
        if (mode === 'words') { const w = store.allWords('').length; return { text: 'PDF saved with ' + w + (w === 1 ? ' word' : ' words'), ids: [], count: 0 }; }
        return { text: 'PDF saved with ' + stories.length + (stories.length === 1 ? ' story' : ' stories'), ids: stories.map((n) => n.id), count: stories.length };
      } finally {
        pw.destroy();
        try { fs.unlinkSync(tmp); } catch (e) { /* ignore */ }
      }
    },
    syncNow: async () => { const n = await syncNow(); return { n, note: store.get('sync_note'), last: store.get('last_sync') }; },
    collect: () => { collect(true); return true; },
    settings: () => store.settings(),
    setSetting: (k, v) => {
      store.set(k, v);
      if (k === 'start_with_windows') applyStartup();
      if (k === 'theme') applyWindowTheme();
      if (k === 'sync_token' || k === 'sync_repo') { store.data.syncedOnce = false; store.save(); }
      return store.settings();
    },
    words: (search) => store.allWords(search || ''),
    wordsFor: (newsId) => store.wordsFor(newsId),
    // a word saved before its meaning came is marked "meaning pending" (best -2) and finished in the background
    // w.coming: the word box is still getting this word's meanings and will hand them over (fillWord), so the
    // background job only steps in later as a safety net
    addWord: (w) => {
      const pending = !String(w.meaning || '').trim();
      const r = store.addWord(pending ? Object.assign({}, w, { best: PENDING }) : w);
      changed();
      if (pending) { if (w.coming) setTimeout(fillPending, 45000); else fillPending(); }
      return r;
    },
    updateWord: (id, word, meaning, best, coming) => {
      const pending = !String(meaning || '').trim();
      store.updateWord(id, word, meaning, pending ? PENDING : best);
      changed();
      if (pending) { if (coming) setTimeout(fillPending, 45000); else fillPending(); }
    },
    /** The meanings the word box got after the word was already saved: saved now, if it is still waiting. */
    fillWord: (id, meaning, best) => {
      const w = store.data.words.find((x) => x.id === id);
      if (!w || w.del || w.best !== PENDING || String(w.meaning || '').trim()) return false;
      if (!String(meaning || '').trim()) { fillPending(); return false; }
      store.updateWord(id, w.word, meaning, best);
      changed();
      send('toast', 'Meaning found for \u201C' + w.word + '\u201D');
      return true;
    },
    deleteWord: (id) => { store.deleteWord(id); changed(); },
    one: (id) => store.one(id),
    rereadStory: async (id) => {
      const n = store.one(id);
      if (!n) return null;
      const { Filter } = require('./core/filter');
      const sports = n.topic === T.SPORTS;
      const f = new Filter({ blockSports: sports ? false : store.get('b_sports'), blockEntertainment: sports ? false : store.get('b_ent'),
        blockBusiness: store.get('b_biz'), blockCrime: store.get('b_crime'), extraWords: store.get('blocked_words') });
      try {
        const paper = T.isPaper(n.topic);
        const lines = paper ? await fetcher.rereadFull(n) : await fetcher.reread(n, f);
        if (lines.length < (paper ? 1 : 2)) return null;
        store.setStory(id, lines, '');
        changed();
        return store.one(id);
      } catch (e) { return null; }
    },
    /** 🎤 The app's own voice typing: a short recording (16 kHz WAV, base64) -> text. */
    transcribe: async (wavBase64) => {
      try { return Object.assign({ ok: true }, await require('./core/voice').transcribe(store, String(wavBase64 || ''))); } catch (e) { return { ok: false, error: e.message }; }
    },
    /** 📅 The headlines of a past date (nothing saved). */
    findDay: async (day) => {
      try { return { ok: true, items: await fetcher.findDay(store, day, (s) => send('dayfind', s)) }; } catch (e) { return { ok: false, error: e.message }; }
    },
    /** Reads and saves only the ticked headlines of that date. */
    saveDay: async (day, picked) => {
      const n = await fetcher.saveDay(store, day, picked || [], (s) => send('dayfind', s));
      store.save();
      changed();
      return n;
    },
    forgetDay: async () => { fetcher.forgetDay(); return true; },
    /** 🔎 Research a topic: finds, reads and joins the newspapers' reports; returns the saved story. */
    research: async (query) => {
      try {
        const n = await fetcher.research(store, query, (s) => send('research', s));
        store.save();
        changed();
        return { ok: true, id: n.id };
      } catch (e) {
        return { ok: false, error: e.message || 'Research failed. Try again.' };
      }
    },
    /** Formulas and pictures for a story saved before they were looked for. */
    findMedia: async (id) => {
      const n = store.anyOne(id);
      if (!n || !n.link) return null;
      const r = await fetcher.media(n.link, n.topic);
      if (!r) return null;
      const Md = require('./core/media');
      const cur = store.anyOne(id);
      if (!cur) return null;
      store.setMedia(id, cur.math || Md.join(r.math.map((m) => [m.f, m.c])),
        cur.pics || Md.join(Md.keepPics(r.pics.map((p) => [p.u, p.c]), cur.title, (cur.points || []).join(' ') + ' ' + (cur.gk || ''))));
      changed();
      return store.anyOne(id);
    },
    /** Only real photos of this story (also cleans the pictures of stories saved before the check). */
    cleanPics: async (pics, title, story) => {
      const Md = require('./core/media');
      return Md.keepPics(Md.split(pics), title || '', story || '');
    },
    /** A picture of an article as a data: URL (kept in a cache folder so it also shows offline). */
    picture: async (url) => {
      if (!/^https?:\/\//i.test(String(url))) return null;
      const crypto = require('crypto');
      const dir = path.join(app.getPath('userData'), 'pics');
      const file = path.join(dir, crypto.createHash('sha1').update(url).digest('hex'));
      try {
        let buf, type;
        if (fs.existsSync(file + '.bin')) {
          buf = fs.readFileSync(file + '.bin');
          type = fs.existsSync(file + '.type') ? fs.readFileSync(file + '.type', 'utf8') : 'image/jpeg';
        } else {
          const ctl = new AbortController();
          const timer = setTimeout(() => ctl.abort(), 25000);
          try {
            const res = await fetch(url, { headers: { 'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36', Accept: 'image/avif,image/webp,image/jpeg,image/png,image/*;q=0.8' }, signal: ctl.signal });
            if (!res.ok) return null;
            type = (res.headers.get('content-type') || '').split(';')[0].trim();
            if (!/^image\//i.test(type) || /svg/i.test(type)) return null;
            buf = Buffer.from(await res.arrayBuffer());
            if (buf.length > 8 << 20) return null;
            if (require('./core/media').aiMade(buf)) return null;     // labelled inside the file as made by AI
          } finally { clearTimeout(timer); }
          fs.mkdirSync(dir, { recursive: true });
          fs.writeFileSync(file + '.bin', buf);
          fs.writeFileSync(file + '.type', type);
        }
        if (require('./core/media').aiMade(buf)) return null;
        return 'data:' + type + ';base64,' + buf.toString('base64');
      } catch (e) { return null; }
    },
    checkGrammar: async (id) => {
      const n = store.one(id);
      if (!n) return null;
      try {
        const g = await Gr.check(n.points);
        store.setStory(id, g.lines, g.note);
        changed();
        return store.one(id);
      } catch (e) { return null; }
    },
    /** Meanings from Google (one per line) and which one fits the sentence: {meaning, best}. */
    googleMeaning: (word, sentence) => findMeaning(word, sentence),
    suggestMeaning: async (word, sentence) => {
      const k = meaningKey();
      if (!k) return '';
      try { return await G.meaning(k, store.get('model'), word, sentence); } catch (e) { return ''; }
    },
    testMeaningKey: async (k) => {
      store.set('meaning_key', (k || '').trim());
      if (!k || !k.trim()) return (store.get('gemini_key') || '').trim() ? 'Empty: the summaries key is used for meanings' : 'No key: Google\'s meanings will be used';
      try { return 'Meanings key works (' + await G.test(k.trim()) + ')'; } catch (e) { return 'Key problem: ' + e.message; }
    },
    testKey: async (k) => {
      store.set('gemini_key', (k || '').trim());
      if (!k || !k.trim()) return 'No key: the app\'s own summary will be used';
      try {
        const model = await G.test(k.trim());
        store.set('model', model);
        return 'Key works (' + model + ')';
      } catch (e) {
        return 'Key problem: ' + e.message;
      }
    },
    exportAll: async () => {
      const r = await dialog.showSaveDialog(win, {
        title: 'Export all news', defaultPath: 'World-Newspaper-' + today() + '.txt', filters: [{ name: 'Text', extensions: ['txt'] }],
      });
      if (r.canceled || !r.filePath) return '';
      fs.writeFileSync(r.filePath, store.exportText(), 'utf8');
      return 'Exported ' + store.count() + ' news';
    },
  };
  ipcMain.handle('kn', async (e, name, args) => {
    const f = h[name];
    if (!f) throw new Error('unknown ' + name);
    return f(...(args || []));
  });
}

// ------------------------------------------------------------------ start

app.on('second-instance', showWindow);
app.on('before-quit', () => { quitting = true; });
app.on('window-all-closed', () => { /* keep running in the tray */ });

app.whenReady().then(() => {
  // the microphone is allowed only for the app's own window (voice typing), nothing else
  const { session } = require('electron');
  const isOurs = (wc) => !!(wc && wc.getURL && wc.getURL().startsWith('file://'));
  session.defaultSession.setPermissionRequestHandler((wc, permission, cb) => cb(permission === 'media' && isOurs(wc)));
  session.defaultSession.setPermissionCheckHandler((wc, permission) => permission === 'media' && isOurs(wc));
  app.setAppUserModelId(APP_ID);
  store = new Store(app.getPath('userData'));
  handlers();
  applyStartup();
  applyWindowTheme();
  makeTray();
  createWindow(!hidden);
  // First time, or the chosen time has passed today: collect now. Then check every 10 minutes.
  setTimeout(() => { if (store.count() === 0) collect(false); else tick(); }, 4000);
  setInterval(tick, 10 * 60 * 1000);
  // words saved before their meaning came (also on the phone, arriving by sync): finish them now and every 10 minutes
  setTimeout(fillPending, 8000);
  setInterval(fillPending, 10 * 60 * 1000);
  // pick up the phone's changes every minute
  setTimeout(syncNow, 2000);
  setInterval(() => { if (!fetcher.state.running) syncNow(); }, 60 * 1000);
  powerMonitor.on('resume', () => setTimeout(tick, 60 * 1000));
  powerMonitor.on('unlock-screen', () => setTimeout(tick, 30 * 1000));
});
