'use strict';
/** World Newspaper for Windows: The Telegraph, exactly as it was printed, page after page, with pages that turn like paper. */
const { app, BrowserWindow, ipcMain, nativeTheme, shell } = require('electron');
const path = require('path');
const fs = require('fs');
const { Epaper, EDITIONS, edition } = require('./core/epaper');

if (!app.requestSingleInstanceLock()) app.quit();
let win, ep, settingsFile, settings = { edition: 'calcutta', theme: 'system', keep_days: 14, read: {} };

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

const api = {
  init: () => ({ settings, editions: EDITIONS.map((e) => ({ id: e.id, name: e.name })), version: app.getVersion() }),
  setSetting: (k, v) => {
    if (!['edition', 'theme', 'keep_days'].includes(k)) return settings;
    settings[k] = v; saveSettings();
    if (k === 'theme') nativeTheme.themeSource = v;
    if (k === 'keep_days') ep.cleanup(v);
    return settings;
  },
  remember: (key, page) => { settings.read[key] = page; saveSettings(); },
  /** The pages of a day (null = the newest paper; offline, the newest one saved on this PC). */
  issue: async (edId, day) => {
    const e = edition(edId);
    let d = day;
    try {
      if (!d) d = await ep.latestDay(e);
      return { ok: true, day: d, pages: await ep.issue(e, d), at: settings.read[e.id + '_' + d] || 0 };
    } catch (err) {
      if (!day) {
        const saved = ep.newestSaved(e);
        if (saved) try { return { ok: true, day: saved, pages: await ep.issue(e, saved), at: settings.read[e.id + '_' + saved] || 0, offline: true }; } catch (x) { /* none */ }
      }
      return { ok: false, error: err.message };
    }
  },
  /** One page's picture, as a data address the screen can show. */
  page: async (edId, day, p) => {
    try {
      const f = await ep.pageFile(edition(edId), day, p);
      const buf = fs.readFileSync(f);
      const type = buf[0] === 0x89 ? 'image/png' : 'image/jpeg';
      return 'data:' + type + ';base64,' + buf.toString('base64');
    } catch (e) { return null; }
  },
  bring: async (edId, day, p) => { try { await ep.pageFile(edition(edId), day, p); return true; } catch (e) { return false; } },
  have: (edId, day, p) => ep.have(edition(edId), day, p),
  savedMb: () => ep.savedMb(),
  deleteSaved: () => { ep.deleteAll(); return true; },
  cleanup: () => ep.cleanup(settings.keep_days),
};
ipcMain.handle('ep', async (e, name, args) => (api[name] ? api[name](...(args || [])) : null));
