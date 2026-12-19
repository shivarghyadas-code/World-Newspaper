'use strict';
/** All saved news and settings, kept in one file on this PC (AppData\Roaming\World Newspaper). */
const fs = require('fs');
const path = require('path');
const T = require('./topics');

const DEFAULTS = {
  bengal: true, b_sports: true, b_ent: true, b_biz: true, b_crime: true,
  my_words: 'Chandrayaan, Gaganyaan, black hole', blocked_words: '', theme: 'system', story_zoom: 1, word_zoom: 1,
  hour: 7, minute: 0, max_per_topic: 40, keep_days: 30, notify: true, start_with_windows: true,
  gemini_key: '', meaning_key: '', model: '', last_day: '', last_time: 0, last_count: 0, last_note: '',
  sync_repo: 'shivarghyadas-code/World-Newspaper-Data', sync_token: '', last_sync: 0, sync_note: '', meta_dirty: false,
};

const pad = (n) => String(n).padStart(2, '0');
const crypto = require('crypto');
const newsPath = (day) => 'news/' + day + '.json';
function wordsPath(saved) { const d = new Date(saved); return 'words/' + d.getFullYear() + '-' + pad(d.getMonth() + 1) + '.json'; }
function dayOf(t) {
  const d = new Date(t);
  return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
}
const today = () => dayOf(Date.now());
function daysAgo(n) {
  const d = new Date();
  d.setDate(d.getDate() - n);
  return dayOf(d.getTime());
}

function cleanLines(title, lines, topic) {
  if (topic && T.isPaper(topic)) {        // a newspaper article: every paragraph, as printed
    return lines.map((l) => require('./extract').clean(l)).filter((l) => l);
  }
  return require('./extract').cleanStory(title || '', lines);     // no links, footers or other news's headlines
}

class Store {
  constructor(dir) {
    this.file = path.join(dir, 'world-newspaper.json');
    this.data = { nextId: 1, news: [], settings: {}, words: [], nextWordId: 1 };
    try {
      const raw = JSON.parse(fs.readFileSync(this.file, 'utf8'));
      if (raw && Array.isArray(raw.news)) this.data = Object.assign(this.data, raw);
      if (!Array.isArray(this.data.words)) this.data.words = [];
      if (!this.data.nextWordId) this.data.nextWordId = 1;
    } catch (e) { /* first run */ }
    // for phone <-> PC sync: every story and word has a change time; words know their story's ukey
    if (!Array.isArray(this.data.dirty)) this.data.dirty = [];
    if (!this.data.shas) this.data.shas = {};
    for (const n of this.data.news) if (!n.mt) n.mt = n.saved || Date.now();
    for (const n of this.data.news) if (Array.isArray(n.points)) n.points = cleanLines(n.title, n.points, n.topic);   // no links or hashtags
    for (const w of this.data.words) {
      if (!w.uid) w.uid = crypto.randomBytes(16).toString('hex');
      if (!w.mt) w.mt = w.saved || Date.now();
      if (w.newsUid == null) { const n = this.data.news.find((x) => x.id === w.newsId); w.newsUid = n ? n.ukey : ''; }
    }
  }

  save() {
    const tmp = this.file + '.tmp';
    fs.mkdirSync(path.dirname(this.file), { recursive: true });
    fs.writeFileSync(tmp, JSON.stringify(this.data));
    fs.renameSync(tmp, this.file);
  }

  get(k) {
    if (k.startsWith('topic_')) {
      const v = this.data.settings[k];
      return v === undefined ? T.defaultOn(k.slice(6)) : v;
    }
    const v = this.data.settings[k];
    return v === undefined ? DEFAULTS[k] : v;
  }
  set(k, v) { this.data.settings[k] = v; this.save(); }
  settings() {
    const s = Object.assign({}, DEFAULTS, this.data.settings);
    for (const t of T.ALL) s['topic_' + t] = this.get('topic_' + t);
    return s;
  }

  has(ukey) { return this.data.news.some((n) => n.ukey === ukey); }
  titlesSince(day) { return this.data.news.filter((n) => n.day >= day).map((n) => n.title); }
  savedSince(topic, t) { return this.data.news.filter((n) => n.topic === topic && n.saved >= t).length; }
  count() { return this.data.news.filter((n) => !n.del).length; }

  insert(n) {
    if (this.has(n.ukey)) return false;
    n.id = this.data.nextId++;
    n.star = false;
    n.mt = n.saved;
    this.data.news.push(n);
    this.markDirty(newsPath(n.day));
    return true;
  }

  list(topic, search, starred) {
    let l = this.data.news.filter((n) => !n.del);
    if (topic) l = l.filter((n) => n.topic === topic);
    if (starred) l = l.filter((n) => n.star);
    if (search && search.trim()) {
      const ws = search.toLowerCase().trim().split(/\s+/);
      l = l.filter((n) => {
        const hay = (n.title + ' ' + n.points.join(' ') + ' ' + n.source + ' ' + n.gk).toLowerCase();
        return ws.every((w) => hay.includes(w));
      });
    }
    return l.slice().sort((a, b) => (a.day === b.day ? b.time - a.time : a.day < b.day ? 1 : -1));
  }

  one(id) { return this.data.news.find((n) => n.id === id && !n.del) || null; }
  touch(n) { n.mt = Date.now(); this.markDirty(newsPath(n.day)); this.save(); }
  setStory(id, lines, grammar) { const n = this.one(id); if (n) { n.points = lines; n.grammar = grammar; this.touch(n); } }
  /** Formulas and pictures found in the article (looked up for a story saved before this was added). */
  setMedia(id, math, pics) { const n = this.anyOne(id); if (n) { n.math = math; n.pics = pics; this.touch(n); } }
  setStar(id, on) { const n = this.one(id); if (n) { n.star = !!on; this.touch(n); } }
  /** Deleted news stays as a small "deleted" mark, so the other device deletes it too. */
  remove(id) { const n = this.one(id); if (n) { n.del = true; this.touch(n); } }
  /** One news, also when it is in the bin. */
  anyOne(id) { return this.data.news.find((n) => n.id === id && !n.gone) || null; }
  /** The bin: news you deleted that can still be restored, most recently deleted first. */
  deleted() { return this.data.news.filter((n) => n.del && !n.gone).sort((a, b) => (b.mt || 0) - (a.mt || 0)); }
  restore(id) { const n = this.anyOne(id); if (n) { n.del = false; this.touch(n); } }
  /** Words saved from a story that was joined into another move to that story (on the other device too). */
  moveWords(fromId, to) {
    for (const w of this.data.words) {
      if (w.newsId !== fromId) continue;
      w.newsId = to.id; w.newsUid = to.ukey; w.mt = Date.now();
      this.markDirty(wordsPath(w.saved));
    }
    this.save();
  }
  deleteForever(id) { const n = this.anyOne(id); if (n) { n.del = true; n.gone = true; n.points = []; n.gk = ''; this.touch(n); } }

  days() {
    const m = new Map();
    for (const n of this.data.news) if (!n.del) m.set(n.day, (m.get(n.day) || 0) + 1);
    return [...m.entries()].sort((a, b) => (a[0] < b[0] ? 1 : -1));
  }

  cleanup(keepDays) {
    if (!keepDays || keepDays <= 0) return 0;
    const cut = daysAgo(keepDays);
    const before = this.data.news.length;
    const withWords = new Set(this.data.words.map((w) => w.newsId));
    this.data.news = this.data.news.filter((n) => n.star || n.topic === 'research' || n.day >= cut || withWords.has(n.id));
    return before - this.data.news.length;
  }

  // ---------------------------------------------------------------- word notebook

  addWord(w) {
    const n = this.one(w.newsId);
    const now = Date.now();
    const item = { id: this.data.nextWordId++, uid: crypto.randomBytes(16).toString('hex'), newsId: w.newsId || 0,
      newsUid: n ? n.ukey : '', word: w.word, meaning: w.meaning || '', sentence: w.sentence || '',
      title: n ? n.title : (w.title || ''), saved: now, mt: now, best: w.best == null ? -1 : w.best };
    this.data.words.push(item);
    this.markDirty(wordsPath(now));
    this.save();
    return item;
  }
  updateWord(id, word, meaning, best) {
    const w = this.data.words.find((x) => x.id === id);
    if (w) { w.word = word; w.meaning = meaning; w.best = best == null ? -1 : best; w.mt = Date.now(); this.markDirty(wordsPath(w.saved)); this.save(); }
  }
  deleteWord(id) {
    const w = this.data.words.find((x) => x.id === id);
    if (w) { w.del = true; w.mt = Date.now(); this.markDirty(wordsPath(w.saved)); this.save(); }
  }
  wordsFor(newsId) { return this.data.words.filter((w) => w.newsId === newsId && !w.del).sort((a, b) => a.saved - b.saved); }
  allWords(search) {
    let l = this.data.words.filter((w) => !w.del);
    if (search && search.trim()) {
      const q = search.trim().toLowerCase();
      l = l.filter((w) => (w.word + ' ' + w.meaning + ' ' + w.title).toLowerCase().includes(q));
    }
    return l.slice().sort((a, b) => b.saved - a.saved);
  }

  // ---------------------------------------------------------------- phone <-> PC sync files
  // news/2026-12-16.json holds that day's news; words/2026-12.json the words saved that month.

  markDirty(p) { if (!this.data.dirty.includes(p)) this.data.dirty.push(p); }
  markAllDirty() {
    for (const n of this.data.news) this.markDirty(newsPath(n.day));
    for (const w of this.data.words) this.markDirty(wordsPath(w.saved));
  }

  buildFile(p) {
    if (p.startsWith('news/')) {
      const day = p.slice(5, -5);
      return JSON.stringify({ news: this.data.news.filter((n) => n.day === day).map((n) => ({
        ukey: n.ukey, day: n.day, time: n.time, saved: n.saved, topic: n.topic, title: n.title, source: n.source,
        link: n.link, points: n.points || [], gk: n.gk || '', star: !!n.star, ai: !!n.ai, checked: n.checked || '',
        grammar: n.grammar || '', math: n.math || '', pics: n.pics || '', mt: n.mt || 0, del: !!n.del, gone: !!n.gone })) });
    }
    return JSON.stringify({ words: this.data.words.filter((w) => wordsPath(w.saved) === p).map((w) => ({
      uid: w.uid, newsUid: w.newsUid || '', word: w.word, meaning: w.meaning, sentence: w.sentence || '', title: w.title || '',
      saved: w.saved, best: w.best == null ? -1 : w.best, mt: w.mt || 0, del: !!w.del })) });
  }

  /** Takes in a file from the other device: newer changes win. Returns how many things changed here. */
  mergeFile(p, file) {
    let changed = 0;
    for (const o of file.news || []) {
      if (!o || !o.ukey) continue;
      const local = this.data.news.find((n) => n.ukey === o.ukey);
      const fields = { ukey: o.ukey, day: o.day, time: o.time, saved: o.saved, topic: o.topic, title: o.title,
        source: o.source, link: o.link, points: o.points || [], gk: o.gk || '', star: !!o.star, ai: !!o.ai,
        checked: o.checked || '', grammar: o.grammar || '', math: o.math || '', pics: o.pics || '',
        mt: o.mt || 0, del: !!o.del || !!o.gone, gone: !!o.gone };
      fields.points = cleanLines(fields.title, fields.points, fields.topic);
      if (!local) {
        const n = Object.assign({ id: this.data.nextId++ }, fields);
        this.data.news.push(n);
        for (const w of this.data.words) if (w.newsUid === n.ukey && !w.newsId) w.newsId = n.id;
        changed++;
      } else if ((o.mt || 0) > (local.mt || 0)) {
        Object.assign(local, fields);
        changed++;
      }
    }
    for (const o of file.words || []) {
      if (!o || !o.uid) continue;
      const n = o.newsUid ? this.data.news.find((x) => x.ukey === o.newsUid) : null;
      const fields = { uid: o.uid, newsUid: o.newsUid || '', newsId: n ? n.id : 0, word: o.word, meaning: o.meaning || '',
        sentence: o.sentence || '', title: o.title || '', saved: o.saved, best: o.best == null ? -1 : o.best, mt: o.mt || 0, del: !!o.del };
      const local = this.data.words.find((w) => w.uid === o.uid);
      if (!local) { this.data.words.push(Object.assign({ id: this.data.nextWordId++ }, fields)); changed++; }
      else if ((o.mt || 0) > (local.mt || 0)) { Object.assign(local, fields); changed++; }
    }
    return changed;
  }

  exportText() {
    const lines = ['KNOWLEDGE NEWS - saved news, date by date', 'Exported ' + new Date().toLocaleString('en-IN')];
    let last = '';
    for (const n of this.list(null, '', false)) {
      if (n.day !== last) {
        last = n.day;
        lines.push('', '==============================', prettyDay(n.day), '==============================');
      }
      lines.push('', '[' + T.SHORT[n.topic] + '] ' + n.title);
      if (n.source) lines.push('Source: ' + n.source);
      if (n.checked) lines.push('Checked: ' + n.checked);
      lines.push('  ' + n.points.join(' '));
      if (n.gk) lines.push('  Remember: ' + n.gk);
      for (const w of this.wordsFor(n.id)) { lines.push('  Word: ' + w.word); for (const l of numbered(w.meaning).split('\n')) lines.push('      ' + l); }
    }
    const all = this.allWords('');
    if (all.length) {
      lines.push('', '==============================', 'MY WORDS (' + all.length + ')', '==============================');
      for (const w of all) { lines.push('', w.word + (w.title ? '   (from: ' + w.title + ')' : '')); for (const l of numbered(w.meaning).split('\n')) lines.push('   ' + l); }
    }
    return lines.join('\r\n');
  }
}

/** "a\nb" -> "1. a\n2. b" (one Bengali meaning per line, numbered when there are two or more). */
function numbered(meaning) {
  const ls = String(meaning || '').split('\n').map((l) => l.trim().replace(/^\d+[.)]\s*/, '')).filter(Boolean);
  return ls.length <= 1 ? (ls[0] || '') : ls.map((l, i) => (i + 1) + '. ' + l).join('\n');
}

function prettyDay(day) {
  const [y, m, d] = day.split('-').map(Number);
  return new Date(y, m - 1, d).toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
}

module.exports = { Store, dayOf, today, daysAgo, prettyDay, numbered };
