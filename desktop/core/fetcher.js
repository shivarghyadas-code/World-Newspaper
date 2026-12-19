'use strict';
/**
 * The daily job (same steps as the phone app): read every feed, throw away politics and other unwanted news,
 * pick the best stories per topic, read each article, keep only its useful part, save it under its date.
 */
const T = require('./topics');
const H = require('./html');
const Rss = require('./rss');
const Net = require('./net');
const E = require('./extract');
const G = require('./gemini');
const V = require('./verify');
const Gr = require('./grammar');
const Md = require('./media');
const { Filter, strongPolitics, softPolitics, words, similar, sameStory, sig, similarSig } = require('./filter');
const { dayOf, today, daysAgo } = require('./store');

const HOUR = 3600000;
const STORY_MAX = 5200, MAIN_MAX = 3800;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const state = { running: false, cancel: false, status: '', progress: 0 };

function dueToday(store) {
  if (store.get('last_day') === today()) return false;
  const now = new Date();
  return now.getHours() * 60 + now.getMinutes() >= store.get('hour') * 60 + store.get('minute');
}

function key(title) {
  const k = title.toLowerCase().replace(/[^a-z0-9ऀ-෿]+/g, ' ').trim();
  return k.slice(0, 140);
}

function startOfToday() {
  const d = new Date();
  d.setHours(0, 0, 0, 0);
  return d.getTime();
}

/** Reads a saved story's article again and rebuilds its lines (for a story that lost them). */
async function reread(n, filter) {
  const c = { link: n.link, title: n.title, topic: n.topic, desc: '', content: '' };
  const paras = await readParas(c);
  return paras.length ? E.story(n.title, paras, filter, MAIN_MAX, null) : [];
}

/** Topics whose articles may print a law or formula (not incidents or sports). */
const mathTopic = (topic) => !T.isPaper(topic) && topic !== T.INCIDENT && topic !== T.SPORTS;

function addMedia(c, math, pics) {
  c.math = c.math || []; c.pics = c.pics || [];
  c.mathSeen = c.mathSeen || new Set(); c.picSeen = c.picSeen || new Set();
  if (mathTopic(c.topic)) {
    for (const m of math || []) {
      const k = m.f.replace(/\s+/g, '');
      if (c.math.length < 6 && !c.mathSeen.has(k)) { c.mathSeen.add(k); c.math.push(m); }
    }
  }
  for (const p of pics || []) {
    const k = Md.picKey(p.u);
    if (c.pics.length < 5 && !c.picSeen.has(k)) { c.picSeen.add(k); c.pics.push(p); }
  }
}

function collectMedia(c, html, base) {
  const f = Md.find(html, base);
  addMedia(c, f.math, f.pics);
}

/** For a story saved before formulas and pictures were looked for: read its page once. */
async function media(link, topic) {
  try {
    let real = link;
    if (Net.isGoogleNews(link)) {
      real = await Net.resolveGoogleNews(link);
      if (!real) return null;
    }
    const p = await Net.get(real, 3 << 20);
    const f = Md.find(p.text, p.url);
    return { math: mathTopic(topic) ? f.math : [], pics: f.pics };
  } catch (e) { return null; }
}

/** The paragraphs of one report (feed text, or the newspaper page). */
async function readParas(c) {
  let paras = c.content ? E.paragraphs(c.content) : [];
  if (c.content) collectMedia(c, c.content, c.link);
  if (Net.isGoogleNews(c.link)) {
    const real = await Net.resolveGoogleNews(c.link);
    if (real) c.link = real;
  }
  const joined = (ps) => ps.join(' ');
  const needText = joined(paras).length < 600;
  // the page is also read for its pictures (and formulas) when the feed gave none
  const needMedia = !(c.pics && c.pics.length) || (mathTopic(c.topic) && !(c.math && c.math.length) && !!c.content);
  if ((needText || needMedia) && !Net.isGoogleNews(c.link)) {
    try {
      const p = await Net.get(c.link, 3 << 20);
      collectMedia(c, p.text, p.url);
      if (needText) {
        const got = E.paragraphs(p.text);
        if (joined(got).length > joined(paras).length) paras = got;
      }
    } catch (e) { /* keep what we have */ }
  }
  if (!paras.length && c.desc.length > 80) paras.push(c.desc);
  return paras;
}

/** The whole story from this report, plus the new facts from up to two other newspapers' reports of it. */
async function readArticle(c, filter) {
  const joined = (ps) => ps.join(' ');
  const paras = await readParas(c);
  let checked = 0, bad = 0;
  outer: for (const p of paras) {
    for (const s of E.sentences(p)) {
      if (checked >= 20) break outer;
      checked++;
      if (strongPolitics(s) || softPolitics(s) >= 2) bad++;
    }
  }
  const limit = c.topic === T.INCIDENT ? 0.6 : 0.45;
  if (checked >= 5 && bad > checked * limit) { c.drop = true; return; }

  // warning signs in the opening lines (a fact-check, a viral claim, a rumour): not genuine news
  if (V.redFlag(joined(paras).slice(0, 700))) { c.drop = true; return; }
  let text = joined(paras);
  c.points = E.story(c.title, paras, filter, MAIN_MAX, null);
  for (const m of c.more) {
    if (state.cancel) break;
    const mp = await readParas(m);
    addMedia(c, m.math, m.pics);
    if (!mp.length) continue;
    const extra = E.story(m.title, mp, filter, STORY_MAX, c.points);
    c.points.push(...extra);
    if (extra.length && !c.source.includes(m.source)) c.source += ', ' + m.source;
    text += '\n\n[Another report, ' + m.source + ']\n' + joined(mp);
  }
  c.raw = c.points.slice();       // every line from every newspaper, before joining
  if (c.more.length && c.points.length > 2) c.points = E.tighten(c.title, c.points);
  c.text = text.slice(0, 14000);
  if (!c.points.length && c.desc.length > 60 && filter.sentenceOk(c.desc)) {
    c.points.push(c.desc.length > 400 ? c.desc.slice(0, 400) + '…' : c.desc);
  }
}

// ------------------------------------------------------------------ the news of a past date (📅 calendar)

let dayCands = [];
let dayFoundFor = '';

function nextDay(day) {
  const d = new Date(day + 'T12:00:00');
  d.setDate(d.getDate() + 1);
  return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
}

function filtersOf(store) {
  const filter = new Filter({
    blockSports: store.get('b_sports'), blockEntertainment: store.get('b_ent'),
    blockBusiness: store.get('b_biz'), blockCrime: store.get('b_crime'), extraWords: store.get('blocked_words'),
  });
  const sportsFilter = new Filter({
    blockSports: false, blockEntertainment: false,
    blockBusiness: store.get('b_biz'), blockCrime: store.get('b_crime'), extraWords: store.get('blocked_words'),
  });
  return { filter, sportsFilter };
}

/**
 * Finds the news of one past date: the daily collection's searches (your topics, the same filters and the same
 * "is it genuine" test), limited to that date. Only headlines: nothing is read or saved yet.
 */
async function findDay(store, day, say = () => {}) {
  const { filter, sportsFilter } = filtersOf(store);
  const range = '+after%3A' + day + '+before%3A' + nextDay(day);
  const topics = T.COLLECT.filter((t) => T.topicOn((k) => store.get(k), t) && !(t === T.MINE && !T.myQuery(store.get('my_words'))));
  const byTopic = new Map(topics.map((t) => [t, []]));
  let sources = 0, failed = 0;
  for (const topic of topics) {
    for (const src of T.sources(topic, store.get('bengal'), store.get('my_words'))) {
      if (!src.google) continue;        // newspapers' own feeds only have today's stories
      sources++;
      say('Searching ' + T.SHORT[topic] + ' news of ' + day + '\u2026');
      let entries;
      try {
        entries = Rss.parse((await Net.get(src.url.replace('+when%3A2d', range).replace('%20when%3A2d', range.replace(/\+/g, '%20')), 3 << 20)).text);
      } catch (e) { failed++; continue; }
      let idx = 0;
      for (const e of entries) {
        idx++;
        const c = { title: e.title, source: e.source || '', desc: '', content: '', link: e.link, points: [], gk: '', text: '', ai: false, drop: false, more: [] };
        const dash = c.title.lastIndexOf(' - ');
        if (dash > 20 && c.title.length - dash < 60) {
          if (!e.source) c.source = c.title.slice(dash + 3).trim();
          c.title = c.title.slice(0, dash).trim();
        }
        if (!c.source) c.source = 'Google News';
        c.time = e.time || new Date(day + 'T12:00:00').getTime();
        if (e.time && dayOf(e.time) !== day) continue;
        if (V.redFlag(c.title)) continue;
        if ((topic === T.SPORTS ? sportsFilter : filter).blockReason(c.title, '')) continue;
        if ((topic === T.INCIDENT || topic === T.KOLKATA) && !T.KW_INCIDENT.test(c.title)) continue;
        c.topic = topic === T.INCIDENT && byTopic.has(T.KOLKATA) && T.KW_BENGAL.test(c.title) ? T.KOLKATA
          : topic === T.KOLKATA && !T.KW_BENGAL.test(c.title) ? T.INCIDENT : topic;
        if (!byTopic.has(c.topic)) continue;
        c.ukey = key(c.title);
        if (store.has(c.ukey)) continue;
        c.rank = 10 - Math.min(idx, 16) * 0.5 + (T.INDIA.test(c.title) ? 3 : 0);
        byTopic.get(c.topic).push(c);
      }
    }
  }
  if (sources && failed === sources) throw new Error('Could not reach the news. Check the internet and try again.');
  const all = [];
  for (const [, list] of byTopic) { list.sort((a, b) => b.rank - a.rank); all.push(...list); }
  const stories = [];
  for (const c of all) {
    const w = sig(c.title);
    const same = stories.find(([hw]) => sameStory(w, hw));
    if (same) {
      const h = same[1];
      if (!h.sources.some((s) => s.toLowerCase() === c.source.toLowerCase())) {
        h.sources.push(c.source);
        if (h.more.length < 2 && V.trust(c.source) !== V.UNKNOWN) h.more.push(c);
      }
      continue;
    }
    c.sources = [c.source];
    stories.push([w, c]);
  }
  const maxPer = store.get('max_per_topic');
  const per = new Map();
  const chosen = [];
  for (const [, c] of stories) {
    const n = per.get(c.topic) || 0;
    if (n >= maxPer) continue;
    const checked = V.check(c.topic, c.sources);
    if (!checked) continue;        // not confirmed by trusted newspapers
    c.checked = checked;
    chosen.push(c);
    per.set(c.topic, n + 1);
  }
  dayCands = chosen;
  dayFoundFor = day;
  return chosen.map((c) => ({ topic: c.topic, title: c.title, source: c.source }));
}

/** Reads and saves only the headlines you ticked (their places in findDay's list). @returns how many were saved */
async function saveDay(store, day, picked, say = () => {}) {
  if (day !== dayFoundFor) return 0;
  const { filter, sportsFilter } = filtersOf(store);
  const todo = picked.map((i) => dayCands[i]).filter(Boolean);
  let done = 0;
  const queue = todo.slice();
  await Promise.all([0, 1, 2, 3].map(async () => {
    while (queue.length) {
      const c = queue.shift();
      try { await readArticle(c, c.topic === T.SPORTS ? sportsFilter : filter); } catch (e) { c.drop = true; }
      say('Reading articles ' + (++done) + ' of ' + todo.length + '\u2026');
    }
  }));
  const gkey = (store.get('gemini_key') || '').trim();
  if (gkey) {
    const ok = todo.filter((c) => !c.drop && c.text);
    for (let i = 0; i < ok.length; i += 3) {
      const batch = ok.slice(i, i + 3);
      say('Gemini is writing stories ' + Math.min(ok.length, i + 3) + ' of ' + ok.length + '\u2026');
      try {
        const r = await G.review(gkey, store.get('model'), batch.map((c, k) => ({ id: k + 1, topic: c.topic, title: c.title, source: c.source, text: c.text })));
        if (r.model) store.data.settings.model = r.model;
        batch.forEach((c, k) => {
          const res = r.results.get(k + 1);
          if (res && res.points.length >= 2) { c.points = res.points; c.gk = res.gk; c.ai = true; }
        });
      } catch (e) { break; }
      if (i + 3 < ok.length) await sleep(4000);
    }
  }
  let saved = 0, fails = 0, n = 0;
  for (const c of todo) {
    n++;
    if (c.drop || c.points.length < 2) continue;
    if (fails < 3) {
      say('Checking grammar ' + n + ' of ' + todo.length + '\u2026');
      try { const g = await Gr.check(c.points); c.points = g.lines; c.grammar = g.note; fails = 0; } catch (e) { fails++; }
    }
    const ok = store.insert({
      ukey: c.ukey, day, time: c.time, saved: Date.now(), topic: c.topic, title: c.title,
      source: c.source, link: c.link, points: c.points, gk: c.gk, ai: c.ai, checked: c.checked || '', grammar: c.grammar || '',
      math: Md.join((c.math || []).map((m) => [m.f, m.c])),
      pics: Md.join(Md.keepPics((c.pics || []).map((p) => [p.u, p.c]), c.title, c.points.join(' ') + ' ' + (c.gk || ''))),
    });
    if (ok) saved++;
    if (fails < 3) await sleep(3200);      // the free grammar checker allows about 20 checks a minute
  }
  dayCands = [];
  dayFoundFor = '';
  return saved;
}

function forgetDay() { dayCands = []; dayFoundFor = ''; }

/**
 * Research: finds the best news reports on what you typed (no date limit), reads them, joins their facts into one
 * story with the articles' real photos and any formulas, and saves it under 🔎 My research (it syncs like any story).
 * @returns the saved story
 */
async function research(store, query, say = () => {}) {
  query = String(query || '').trim().replace(/\s+/g, ' ');
  if (query.length < 3) throw new Error('Write a little more about what to research.');
  say('Searching the news for \u201C' + query + '\u201D\u2026');
  const entries = Rss.parse((await Net.get(T.gnewsAny(query), 3 << 20)).text);
  const found = [];
  const outlets = new Set();
  for (const e of entries) {
    const c = { title: e.title, source: e.source || '', desc: '', content: '', link: e.link, points: [], gk: '', text: '', ai: false, more: [], topic: T.RESEARCH };
    const dash = c.title.lastIndexOf(' - ');
    if (dash > 20 && c.title.length - dash < 60) {
      if (!c.source) c.source = c.title.slice(dash + 3).trim();
      c.title = c.title.slice(0, dash).trim();
    }
    if (!c.source) c.source = 'Google News';
    if (V.redFlag(c.title)) continue;
    if (outlets.has(c.source.toLowerCase())) continue;
    outlets.add(c.source.toLowerCase());
    c.time = e.time || Date.now();
    found.push(c);
    if (found.length >= 6) break;
  }
  if (!found.length) throw new Error('No news found for \u201C' + query + '\u201D. Try other words.');
  const loose = new Filter({ blockSports: false, blockEntertainment: false, blockBusiness: false, blockCrime: false });
  let main = null;
  let text = '';
  let tried = 0;
  for (const c of found) {
    tried++;
    say('Reading ' + c.source + ' (' + tried + ' of ' + found.length + ')\u2026');
    const paras = await readParas(c);
    if (!paras.length) continue;
    if (!main) {
      c.points = E.story(c.title, paras, loose, STORY_MAX, null);
      if (!c.points.length) continue;
      main = c;
      text = paras.join(' ');
      continue;
    }
    const extra = E.story(c.title, paras, loose, STORY_MAX, main.points);
    main.points.push(...extra);
    addMedia(main, c.math, c.pics);
    if (extra.length && !main.source.includes(c.source)) main.source += ', ' + c.source;
    text += '\n\n[Another report, ' + c.source + ']\n' + paras.join(' ');
    if (main.points.length >= 18 || text.length > 14000) break;
  }
  if (!main) throw new Error('The newspapers for this topic could not be read. Try again or use other words.');
  main.text = text.slice(0, 14000);
  const gkey = store.get('gemini_key');
  if (gkey) {
    say('Gemini is writing the story\u2026');
    try {
      const r = await G.review(gkey, store.get('model'), [{ id: 1, topic: T.SCIENCE, title: main.title, source: main.source, text: main.text }]);
      if (r.model) store.data.settings.model = r.model;
      const res = r.results.get(1);
      if (res && res.points.length >= 2) { main.points = res.points; main.gk = res.gk; main.ai = true; }
    } catch (e) { /* the app's own story is used */ }
  }
  if (main.points.length >= 2) {
    say('Checking grammar\u2026');
    try { const g = await Gr.check(main.points); main.points = g.lines; main.grammar = g.note; } catch (e) { /* unchecked */ }
  }
  say('Saving\u2026');
  const now = Date.now();
  const n = {
    ukey: key('research ' + now + ' ' + query), day: today(), time: now, saved: now, topic: T.RESEARCH,
    title: main.title, source: main.source, link: main.link, points: main.points, gk: main.gk || '', ai: !!main.ai,
    checked: '\u{1F50E} Research: ' + query, grammar: main.grammar || '',
    math: Md.join((main.math || []).map((m) => [m.f, m.c])),
    pics: Md.join(Md.keepPics((main.pics || []).map((p) => [p.u, p.c]), main.title + ' ' + query, main.points.join(' ') + ' ' + (main.gk || ''))),
  };
  if (!store.insert(n)) throw new Error('Could not save the research.');
  store.save && store.save();
  return n;
}

/** A story joined from several reports, made into one smooth story: each fact once, lines that are not about it
 *  left out. With a Gemini key Gemini writes it (checked: no new numbers, nearly all facts kept); otherwise, or if
 *  Gemini's version fails the check, the repeated lines are simply dropped. */
async function smooth(store, title, lines) {
  const tight = E.tighten(title, lines);
  const key = (store.get('gemini_key') || '').trim();
  if (!key || lines.length < 3) return tight;
  for (let attempt = 0; attempt < 2; attempt++) {
    const g = await smoothOnce(store, key, title, lines, tight);
    if (g) return g;
  }
  return tight;
}

/** Gemini's story from all the reports, or null if it added a number or left out facts. */
async function smoothOnce(store, key, title, lines, tight) {
  try {
    const out = (await G.story(key, store.get('model'), title, lines)).map(E.clean).filter(Boolean);
    if (out.length < 2) return null;
    const inF = new Set(), all = new Set(E.facts(title)), outF = new Set();
    for (const s of tight) for (const f of E.facts(s)) inF.add(f);         // the story's own facts
    for (const s of lines) for (const f of E.facts(s)) all.add(f);
    for (const s of out) for (const f of E.facts(s)) outF.add(f);
    for (const f of outF) if (/^\d/.test(f) && !all.has(f)) return null;     // a number that wasn't there
    let kept = 0;
    for (const f of inF) if (outF.has(f)) kept++;
    if (inF.size && kept < inF.size * 0.85) return null;      // information left out
    return out;
  } catch (e) { return null; }
}

/** Stories already written as one smooth story from several newspapers (today's only). */
function smoothed(store, ukey, set) {
  const day = today();
  let keys = store.get('smooth_day') === day ? (store.get('smooth_keys') || []) : [];
  if (!set) return keys.includes(ukey);
  if (!keys.includes(ukey)) keys = keys.concat(ukey);
  store.set('smooth_day', day);
  store.set('smooth_keys', keys);
  return true;
}

async function run(store, onStatus) {
  if (state.running) return -1;
  state.running = true;
  state.cancel = false;
  state.progress = 1;
  const say = (s, pct) => { state.status = s; if (pct !== undefined) state.progress = Math.max(state.progress, Math.min(100, Math.round(pct))); if (onStatus) onStatus(s, state.progress); };
  try {
    return await doRun(store, say);
  } catch (e) {
    store.set('last_note', 'Something went wrong: ' + e.message);
    store.set('last_time', Date.now());
    return 0;
  } finally {
    state.progress = 100;
    state.running = false;
    say('', 100);
  }
}

// ================================================================== World Newspaper: whole newspapers

const ARTICLE_MAX = 40000;
const PAPERS = require('./papers');

/**
 * The whole article, paragraph by paragraph, as the newspaper printed it (only links, "also read" lines, ads and
 * repeated paragraphs are taken out). Nothing is summarised.
 */
function fullArticle(title, paras) {
  const out = [], seen = new Set();
  const tk = String(title || '').toLowerCase().replace(/[^a-z0-9]+/g, '');
  let total = 0;
  for (const p of paras) {
    const c = E.clean(E.repair(String(p).trim()));
    if (!c) continue;
    const k = c.toLowerCase().replace(/[^a-z0-9]+/g, '');
    if (k.length < 12 || seen.has(k)) continue;
    seen.add(k);
    if (!out.length && k === tk) continue;
    if (total + c.length > ARTICLE_MAX) break;
    out.push(c);
    total += c.length;
  }
  return out;
}

/** Reads one newspaper article again (when it was saved without its text). */
async function rereadFull(n) {
  const c = { link: n.link, title: n.title, topic: n.topic, desc: '', content: '' };
  return fullArticle(n.title, await readParas(c));
}

/** The articles in one section of a newspaper (null when the feed could not be read). */
async function readFeed(store, p, section, url, google, maxAge, now, keys) {
  let entries;
  try { entries = Rss.parse((await Net.get(url, 4 << 20)).text); } catch (e) { return null; }
  if (!entries.length) return null;
  const out = [];
  let idx = 0;
  for (const e of entries) {
    idx++;
    let title = H.clean(e.title || '').trim();
    if (google) { const i = title.lastIndexOf(' - '); if (i > 15) title = title.slice(0, i).trim(); }
    if (title.length < 8 || !e.link) continue;
    let t = e.time || (now - idx * 60000);       // no date: keep the paper's order
    if (t > now + HOUR) t = now;
    if (now - t > maxAge) continue;
    const k = key(title);
    if (!k || keys.has(k)) continue;              // the same article in two sections
    keys.add(k);
    const ukey = 'p:' + p.id + ':' + k;
    if (store.has(ukey)) continue;
    out.push({ paper: p.id, section, c: { title, link: e.link, desc: H.text(e.desc || ''), content: e.content || '', time: t, topic: p.id, source: p.name, ukey, pics: [], math: [] } });
  }
  return out;
}

function inTurns(lists) {
  const out = [];
  for (let i = 0, more = true; more; i++) {
    more = false;
    for (const l of lists) if (i < l.length) { out.push(l[i]); more = true; }
  }
  return out;
}

async function doRun(store, say) {
  const now = Date.now();
  const first = store.data.news.filter((n) => !n.del).length === 0;
  const maxAge = (first ? 30 : 48) * HOUR;
  const dayStart = startOfToday();
  const maxPer = store.get('max_per_topic');
  const papers = PAPERS.PAPERS.filter((p) => T.topicOn((k) => store.get(k), p.id));
  if (!papers.length) {
    Object.assign(store.data.settings, { last_time: now, last_count: 0, last_note: 'No newspaper is switched on. Choose newspapers in Settings.' });
    store.save();
    return { saved: 0, heads: [] };
  }

  // ---------------------------------------------------------- 1. every section of every newspaper
  const allFeeds = papers.reduce((n, p) => n + Math.max(1, p.sections.length), 0);
  let feeds = 0, failed = 0, papersRead = 0;
  const perPaper = [];
  for (const p of papers) {
    if (state.cancel) break;
    const keys = new Set(), bySection = [];
    let ok = 0;
    for (const [name, url] of p.sections) {
      if (state.cancel) break;
      feeds++;
      say('Opening ' + p.short + ' \u2022 ' + name + '\u2026', 2 + 28 * feeds / allFeeds);
      const got = await readFeed(store, p, name, url, false, maxAge, now, keys);
      if (!got) { failed++; continue; }
      ok++;
      bySection.push(got);
    }
    if (!ok && !state.cancel) {
      // the paper has no feeds of its own, or they could not be read: everything it published today
      if (!p.sections.length) feeds++;
      say('Opening ' + p.short + '\u2026');
      const got = await readFeed(store, p, 'Latest', T.paperSearch(p), true, maxAge, now, keys);
      if (got) bySection.push(got); else failed++;
    }
    if (bySection.length) papersRead++;
    const mixed = inTurns(bySection);
    const room = Math.max(0, maxPer - store.savedSince(p.id, dayStart));
    perPaper.push(mixed.slice(0, room));
  }

  // ---------------------------------------------------------- 2. read every article, with its pictures
  const todo = inTurns(perPaper);
  let next = 0, done = 0, saved = 0;
  const heads = [];
  async function worker() {
    while (next < todo.length && !state.cancel) {
      const a = todo[next++];
      try {
        const c = a.c;
        const lines = fullArticle(c.title, await readParas(c));
        let note = a.section;
        if (!lines.length) { const d = E.clean(c.desc); if (d) lines.push(d); }
        if (lines.length) {
          if (lines.join('').length < 500) note = a.section + ' \u2022 the newspaper gives only this part for free';
          const ok = store.insert({
            ukey: c.ukey, day: dayOf(c.time), time: c.time, saved: Date.now(), topic: a.paper, title: c.title,
            source: c.source, link: c.link, points: lines, gk: '', ai: false, checked: note, grammar: '-', math: Md.NONE,
            pics: Md.join(Md.keepPics((c.pics || []).map((x) => [x.u, x.c]), c.title, lines.join(' '))),
          });
          if (ok) { saved++; if (heads.length < 3) heads.push(T.EMOJI[a.paper] + ' ' + c.title); }
        }
      } catch (e) { /* one article that can't be read never stops the rest */ }
      done++;
      say('Reading articles ' + done + ' of ' + todo.length + '\u2026', 30 + 68 * done / Math.max(1, todo.length));
    }
  }
  await Promise.all([worker(), worker(), worker(), worker()]);
  store.cleanup(store.get('keep_days'));

  let note = '';
  const worked = feeds > 0 && failed < feeds;
  if (!worked) note = 'Could not reach the newspapers. Check the internet; it will try again.';
  else if (failed > 0) note = papersRead + ' of ' + papers.length + ' newspapers opened (' + failed + ' sections did not answer).';
  if (state.cancel) note = 'Stopped before finishing; it will try again.';
  Object.assign(store.data.settings, {
    last_day: worked && !state.cancel ? today() : store.get('last_day'),
    last_time: Date.now(), last_count: saved, last_note: note, meta_dirty: true,
  });
  store.save();
  return { saved, heads };
}

async function oldDoRun(store, say) {
  const filter = new Filter({
    blockSports: store.get('b_sports'), blockEntertainment: store.get('b_ent'),
    blockBusiness: store.get('b_biz'), blockCrime: store.get('b_crime'), extraWords: store.get('blocked_words'),
  });
  // The Sports section's own stories are not blocked as "sports" (or for words like "fans")
  const sportsFilter = new Filter({
    blockSports: false, blockEntertainment: false,
    blockBusiness: store.get('b_biz'), blockCrime: store.get('b_crime'), extraWords: store.get('blocked_words'),
  });
  const now = Date.now();
  const first = store.count() === 0;
  const maxAge = (first ? 72 : 48) * HOUR;
  const maxPer = store.get('max_per_topic');

  const topics = T.COLLECT.filter((t) => T.topicOn((k) => store.get(k), t) && !(t === T.MINE && !T.myQuery(store.get('my_words'))));
  const byTopic = new Map(topics.map((t) => [t, []]));
  let sources = 0, failed = 0, politics = 0;

  // 1. read the feeds
  const allSources = Math.max(1, topics.reduce((n, t) => n + T.sources(t, store.get('bengal'), store.get('my_words')).length, 0));
  for (const topic of topics) {
    for (const src of T.sources(topic, store.get('bengal'), store.get('my_words'))) {
      if (state.cancel) break;
      sources++;
      say('Reading ' + src.name + ' • ' + T.SHORT[topic] + '…', 2 + 33 * sources / allSources);
      let entries;
      try {
        entries = Rss.parse((await Net.get(src.url, 3 << 20)).text);
      } catch (e) { failed++; continue; }
      let idx = 0;
      for (const e of entries) {
        idx++;
        const c = { title: e.title, source: e.source || src.name, desc: '', content: '', link: e.link, points: [], gk: '', text: '', ai: false, drop: false, more: [] };
        if (src.google) {
          const dash = c.title.lastIndexOf(' - ');
          if (dash > 20 && c.title.length - dash < 60) {
            if (!e.source) c.source = c.title.slice(dash + 3).trim();
            c.title = c.title.slice(0, dash).trim();
          }
        } else {
          c.desc = H.text(e.desc);
          c.content = e.content;
        }
        c.time = e.time ? Math.min(e.time, now) : now;
        if (now - c.time > maxAge) continue;
        if (V.redFlag(c.title)) continue;
        const why = (topic === T.SPORTS ? sportsFilter : filter).blockReason(c.title, c.desc);
        if (why) { if (why === 'politics') politics++; continue; }
        let t = topic;
        if (!src.google && topic !== T.MINE) {
          t = T.classify(c.title, c.desc, src.topic);
          if (!byTopic.has(t)) t = src.topic;
        }
        if ((t === T.INCIDENT || t === T.KOLKATA) && !T.KW_INCIDENT.test(c.title)) continue;
        // a Kolkata / West Bengal incident goes to the Kolkata topic (when it is switched on)
        const bengal = T.KW_BENGAL.test(c.title + ' ' + c.desc);
        if (t === T.INCIDENT && byTopic.has(T.KOLKATA) && bengal) t = T.KOLKATA;
        if (t === T.KOLKATA && !bengal) t = T.INCIDENT;
        c.topic = t;
        c.ukey = key(c.title);
        if (store.has(c.ukey)) continue;
        c.rank = src.google ? 10 - Math.min(idx, 16) * 0.5 : 7 - Math.min(idx, 25) * 0.2;
        if (T.INDIA.test(c.title)) c.rank += 3;
        if (c.content) c.rank += 0.5;
        if (byTopic.has(t)) byTopic.get(t).push(c);
      }
    }
  }

  // 2. group reports of the same story, test that it is genuine, pick the best
  const seen = store.titlesSince(daysAgo(4)).map(sig);
  const all = [];
  for (const [, list] of byTopic) { list.sort((a, b) => b.rank - a.rank); all.push(...list); }
  const stories = [];   // [words, cand]
  // Today's saved stories: a new report of the SAME incident (same names and places) brings its new facts into that
  // one story instead of being skipped — so a story that develops through the day stays complete.
  const todays = store.list(null, '', false).filter((n) => n.day === today() && n.topic !== T.RESEARCH);
  const todaySigs = todays.map((n) => sig(n.title));
  const updates = new Map();
  for (const c of all) {
    const w = sig(c.title);
    const hit = todaySigs.findIndex((t) => sameStory(w, t));
    if (hit >= 0) {
      const n = todays[hit];
      const ups = updates.get(n.id) || [];
      const known = n.source.toLowerCase().includes(c.source.toLowerCase()) || ups.some((u) => u.source.toLowerCase() === c.source.toLowerCase());
      if (!known && ups.length < 3 && V.trust(c.source) !== V.UNKNOWN) { ups.push(c); updates.set(n.id, ups); }
      continue;
    }
    const same = stories.find(([hw]) => sameStory(w, hw));
    if (same) {
      // another outlet reported the same story: it confirms it, and its extra facts complete it
      const h = same[1];
      if (!h.sources.some((s) => s.toLowerCase() === c.source.toLowerCase())) {
        h.sources.push(c.source);
        if (h.more.length < 2 && V.trust(c.source) !== V.UNKNOWN) h.more.push(c);
      }
      continue;
    }
    if (seen.some((s) => similarSig(w, s))) continue;
    c.sources = [c.source];
    stories.push([w, c]);
  }
  const dayStart = startOfToday();
  const chosen = [];
  let unconfirmed = 0;
  for (const topic of byTopic.keys()) {
    const room = maxPer - store.savedSince(topic, dayStart);
    let want = room + Math.min(3, room);
    for (const [, c] of stories) {
      if (want <= 0) break;
      if (c.topic !== topic) continue;
      const checked = V.check(topic, c.sources);
      if (!checked) { unconfirmed++; continue; }
      c.checked = checked;
      chosen.push(c);
      want--;
    }
  }

  // 3. read each article (4 at a time)
  let done = 0, next = 0;
  const worker = async () => {
    while (next < chosen.length && !state.cancel) {
      const c = chosen[next++];
      try { await readArticle(c, c.topic === T.SPORTS ? sportsFilter : filter); } catch (e) { /* skip */ }
      say('Reading articles ' + (++done) + ' of ' + chosen.length + '…', 35 + 40 * done / Math.max(1, chosen.length));
    }
  };
  await Promise.all([worker(), worker(), worker(), worker()]);

  // 3b. bring new facts into today's developing stories
  let updated = 0, ui = 0;
  for (const [id, ups] of updates) {
    if (state.cancel || updated >= 12) break;
    ui++; say('Reading articles\u2026');
    const n = store.anyOne(id);
    if (!n || n.del) continue;
    let lines = (n.points || []).slice();
    const added = [];
    let pics = Md.split(n.pics), math = Md.split(n.math);
    let source = n.source;
    for (const c of ups) {
      const paras = await readParas(c);
      if (!paras.length) continue;
      const extra = E.story(c.title, paras, n.topic === T.SPORTS ? sportsFilter : filter, STORY_MAX, lines);
      if (!extra.length) continue;
      lines.push(...extra);
      added.push(...extra);
      if (!source.toLowerCase().includes(c.source.toLowerCase())) source += ', ' + c.source;
      const pk = new Set(pics.map(([u]) => Md.picKey(u)));
      for (const x of c.pics || []) if (pics.length < 5 && !pk.has(Md.picKey(x.u))) { pk.add(Md.picKey(x.u)); pics.push([x.u, x.c]); }
      if (mathTopic(n.topic)) for (const x of c.math || []) if (math.length < 6) math.push([x.f, x.c]);
    }
    if (!added.length) continue;
    let grammar = n.grammar || '';
    try {
      const g = await Gr.check(added);
      lines = lines.slice(0, lines.length - added.length).concat(g.lines);
      if (!grammar) grammar = g.note;
    } catch (e) { /* saved unchecked */ }
    lines = await smooth(store, n.title, lines);
    const checked = ((n.checked || '').replace(/\s*\u2022?\s*\u{1F504} Updated [^\u2022]*$/u, '').trim());
    n.points = lines;
    n.source = source;
    n.checked = checked;
    n.grammar = grammar;
    n.pics = Md.join(Md.keepPics(pics, n.title, lines.join(' ') + ' ' + (n.gk || '')));
    n.math = math.length ? Md.join(math) : (n.math ? Md.NONE : '');
    store.touch(n);
    updated++;
    await sleep(1500);
  }

  // 4. optional Gemini
  let note = '';
  const gkey = (store.get('gemini_key') || '').trim();
  if (gkey && !state.cancel) {
    const todo = chosen.filter((c) => !c.drop && c.text);
    for (let i = 0; i < todo.length && !state.cancel; i += 3) {
      const batch = todo.slice(i, i + 3);
      say('Gemini is writing stories ' + Math.min(todo.length, i + 3) + ' of ' + todo.length + '…', 75 + 15 * Math.min(todo.length, i + 3) / Math.max(1, todo.length));
      try {
        const r = await G.review(gkey, store.get('model'), batch.map((c, k) => ({ id: k + 1, topic: c.topic, title: c.title, source: c.source, text: c.text })));
        if (r.model) store.data.settings.model = r.model;
        batch.forEach((c, k) => {
          const res = r.results.get(k + 1);
          if (!res) return;
          if (!res.keep) { c.drop = true; return; }
          if (res.points.length) { c.points = res.points; c.gk = res.gk; c.ai = true; }
          const nt = res.topic.toLowerCase();
          if (byTopic.has(nt) && c.topic !== T.MINE) c.topic = nt;
        });
      } catch (e) {
        if (e instanceof G.KeyProblem) { note = 'Gemini key is not valid, so the app\'s own summary was used.'; break; }
        note = 'Gemini was busy, so the app\'s own summary was used for some news.';
      }
      if (i + 3 < todo.length) await sleep(4000);
    }
  }

  // 4a. a story from several newspapers: one smooth story
  if (gkey && !state.cancel) {
    let done = 0;
    for (const c of chosen) {
      if (state.cancel || done >= 8) break;
      if (c.drop || !c.more.length || !c.raw || c.raw.length < 3) continue;
      c.points = await smooth(store, c.title, c.raw);
      c.ai = true;
      smoothed(store, c.ukey, true);
      done++;
      await sleep(3000);       // stay inside Gemini's free limit
    }
  }

  // 4b. cross-check the English of every story (the free checker allows about 20 checks a minute)
  {
    const todo = chosen.filter((c) => !c.drop && c.points.length >= 2);
    let fails = 0;
    for (let i = 0; i < todo.length && !state.cancel && fails < 3; i++) {
      const c = todo[i];
      say('Checking grammar ' + (i + 1) + ' of ' + todo.length + '\u2026', 90 + 8 * (i + 1) / Math.max(1, todo.length));
      try {
        const g = await Gr.check(c.points);
        c.points = g.lines;
        c.grammar = g.note;
        fails = 0;
      } catch (e) { fails++; }
      if (i + 1 < todo.length) await sleep(3200);
    }
  }

  // 5. save, date by date
  say('Saving\u2026', 99);
  let saved = 0;
  const per = new Map();
  const heads = [];
  for (const c of chosen) {
    if (c.drop) continue;
    // The app shows only the saved lines (no "open the article"), so a story needs real lines.
    if (c.points.length < 2) continue;
    const already = per.get(c.topic) || 0;
    if (already + store.savedSince(c.topic, dayStart) >= maxPer) continue;
    const ok = store.insert({
      ukey: c.ukey, day: dayOf(c.time), time: c.time, saved: Date.now(), topic: c.topic, title: c.title,
      source: c.source, link: c.link, points: c.points, gk: c.gk, ai: c.ai, checked: c.checked || '', grammar: c.grammar || '',
      math: Md.join((c.math || []).map((m) => [m.f, m.c])),
      pics: Md.join(Md.keepPics((c.pics || []).map((p) => [p.u, p.c]), c.title, c.points.join(' ') + ' ' + (c.gk || ''))),
    });
    if (ok) {
      saved++;
      per.set(c.topic, already + 1);
      if (heads.length < 3) heads.push(T.EMOJI[c.topic] + ' ' + c.title);
    }
  }
  store.cleanup(store.get('keep_days'));
  if (!state.cancel) {
    try { await require('./merge').sameDay(store, today()); }      // one story per incident: same-event reports are joined
    catch (e) { /* never let joining stop the collection */ }
  }

  const worked = sources > 0 && failed < sources;
  if (!worked) note = 'Could not reach the news sites. Check the internet; it will try again.';
  else if (!note && failed > 0) note = failed + ' of ' + sources + ' sources did not answer.';
  if (state.cancel) note = 'Stopped before finishing; it will try again.';
  if (politics > 0) note = (note ? note + ' ' : '') + politics + ' political stories skipped.';
  if (unconfirmed > 0) note = (note ? note + ' ' : '') + unconfirmed + ' unconfirmed stories not saved.';
  Object.assign(store.data.settings, {
    last_day: worked && !state.cancel ? today() : store.get('last_day'),
    last_time: Date.now(), last_count: saved, last_note: note, meta_dirty: true,
  });
  store.save();
  return { saved, heads };
}

module.exports = { run, dueToday, state, reread, rereadFull, fullArticle, media, research, findDay, saveDay, forgetDay, smooth, smoothed };
