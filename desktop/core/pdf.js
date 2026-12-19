'use strict';
/**
 * The PDF export (same layout as the phone): a cover with contents, then one section per topic, each on a new page
 * (news grouped by date, newest first, with the story, "Remember" and its words), then "My words" A-Z.
 */
const T = require('./topics');
const { prettyDay } = require('./store');
const { repair } = require('./extract');

const ORDER = [T.SPORTS, T.SCIENCE, T.SPACE, T.TECH, T.NATURE, T.INCIDENT, T.KOLKATA, T.HEALTH, T.FILMS, T.BUSINESS, T.CRIME, T.MINE, T.RESEARCH];
const esc = (s) => String(s == null ? '' : s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
const lines = (m) => String(m || '').split('\n').map((l) => l.trim().replace(/^\d+[.)]\s*/, '')).filter(Boolean);

function wordHtml(w) {
  const ls = lines(w.meaning);
  const m = !ls.length ? '(no meaning saved)' : ls.length === 1 ? esc(ls[0])
    : ls.map((l, i) => '<span class="' + (i === w.best ? 'best' : '') + '">' + (i + 1) + '. ' + esc(l) + '</span>').join(' &nbsp; ');
  return '<b>' + esc(w.word) + '</b> &nbsp;—&nbsp; ' + m;
}

/** The stories a PDF of these dates holds (From and To included; no dates = all). */
function storiesFor(store, mode, opts = {}) {
  if (mode === 'words') return [];
  return store.list(null, '', false).filter((n) => (!opts.from || n.day >= opts.from) && (!opts.to || n.day <= opts.to));
}

/**
 * mode: 'all' (news and words), 'news' (only the news), 'words' (only my words and meanings).
 * opts: {from, to} dates (YYYY-MM-DD) for the news; pics: Map news id -> picture data URLs to print with each story.
 */
function html(store, mode = 'all', opts = {}) {
  const all = storiesFor(store, mode, opts);
  const by = new Map(T.ALL.concat(ORDER).map((t) => [t, []]));      // one section per newspaper first
  for (const n of all) { if (!by.has(n.topic)) by.set(n.topic, []); by.get(n.topic).push(n); }
  const ids = new Set(all.map((n) => n.id));
  const ranged = mode !== 'words' && (opts.from || opts.to);
  // with dates: the words of these stories (and the ones saved on these days)
  const words = (mode === 'news' ? [] : store.allWords('').filter((w) => {
    if (!ranged) return true;
    const d = new Date(w.saved), day = d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
    return ids.has(w.newsId) || ((!opts.from || day >= opts.from) && (!opts.to || day <= opts.to));
  })).slice().sort((a, b) => a.word.localeCompare(b.word, 'en', { sensitivity: 'base' }));
  const out = [];
  out.push(`<!DOCTYPE html><html><head><meta charset="utf-8"><style>
    body { font-family: "Segoe UI", "Nirmala UI", sans-serif; color: #1F2937; font-size: 11pt; }
    .cover { padding-top: 160px; } .cover h1 { color: #1E3A8A; font-size: 30pt; margin: 0 0 6px; }
    .cover .sub { color: #475569; font-size: 13pt; margin-bottom: 22px; } .small { color: #64748B; font-size: 10pt; }
    .toc h2 { color: #1E3A8A; font-size: 15pt; border-top: 1px solid #CBD5E1; padding-top: 14px; } .toc div { font-size: 12.5pt; margin: 6px 0 0 8px; }
    .section { page-break-before: always; } .sh { color: #fff; font-size: 20pt; font-weight: 700; padding: 8px 12px; border-radius: 10px; margin-bottom: 10px; }
    .day { font-weight: 700; color: #334155; font-size: 11.5pt; border-bottom: 1px solid #E2E8F0; margin: 14px 0 6px; padding-bottom: 3px; }
    .news { page-break-inside: avoid; margin-bottom: 14px; } .t { font-weight: 700; font-size: 14pt; color: #0F172A; margin: 6px 0 2px; }
    .meta { color: #64748B; font-size: 9pt; margin-bottom: 6px; } p { margin: 0 0 6px; line-height: 1.45; }
    .gk { color: #78350F; font-size: 10.5pt; margin-left: 8px; } .mh { color: #6D28D9; font-weight: 700; font-size: 10pt; margin: 4px 0 2px 8px; } .mf { font-family: 'Cambria Math', Cambria, 'Times New Roman', serif; font-weight: 700; font-size: 13pt; margin: 2px 0 0 24px; } .mc { color: #64748B; font-size: 9pt; font-style: italic; margin: 1px 0 4px 24px; } .wh { color: #0F766E; font-weight: 700; font-size: 10pt; margin: 4px 0 2px 8px; }
    .w { color: #134E4A; font-size: 10.5pt; margin: 2px 0 2px 16px; } .best { background: #FDE047; color: #1F2937; padding: 0 3px; border-radius: 3px; }
    .letter { color: #0F766E; font-weight: 700; font-size: 14pt; margin-top: 10px; } .from { color: #64748B; font-size: 9pt; margin-left: 24px; }
    .pic { margin: 4px 0 8px; page-break-inside: avoid; } .pic img { max-width: 100%; max-height: 300px; border-radius: 8px; display: block; } .pic div { color: #64748B; font-size: 8.5pt; font-style: italic; margin-top: 2px; }
  </style></head><body>`);
  const exported = new Date().toLocaleString('en-IN', { day: 'numeric', month: 'long', year: 'numeric', hour: 'numeric', minute: '2-digit' });
  out.push(mode === 'words'
    ? '<div class="cover"><h1>\u{1F4D6} My words</h1><div class="sub">Every word I saved, A to Z, with its Bengali meanings</div>'
    : '<div class="cover"><h1>\u{1F4F0} World Newspaper</h1><div class="sub">My newspaper diary — ' + (mode === 'news' ? 'only the news' : 'every story') + ', section by section</div>');
  out.push('<div class="small">Exported on ' + esc(exported) + '</div>');
  if (all.length) out.push('<div class="small">News from ' + esc(prettyDay(all[all.length - 1].day)) + ' → ' + esc(prettyDay(all[0].day)) + '</div>');
  out.push('<div class="toc"><h2>Contents</h2>');
  let no = 0;
  for (const [t, list] of by) if (list.length) out.push('<div>' + (++no) + '. ' + T.EMOJI[t] + ' ' + esc(T.NAME[t]) + ' — ' + list.length + (list.length === 1 ? ' story' : ' stories') + '</div>');
  if (words.length) out.push('<div>' + (++no) + '. \u{1F4D6} My words — ' + words.length + (words.length === 1 ? ' word' : ' words') + '</div>');
  if (mode !== 'words' && !all.length) out.push('<div>No news saved yet.</div>');
  if (mode === 'words' && !words.length) out.push('<div>No words saved yet.</div>');
  out.push('</div></div>');
  no = 0;
  for (const [t, list] of by) {
    if (!list.length) continue;
    out.push('<div class="section"><div class="sh" style="background:' + T.COLOR[t] + '">' + (++no) + '. ' + T.EMOJI[t] + ' ' + esc(T.NAME[t]) + '</div>');
    let day = '';
    for (const n of list) {
      if (n.day !== day) { day = n.day; out.push('<div class="day">' + esc(prettyDay(day)) + '</div>'); }
      const time = new Date(n.time).toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit' });
      out.push('<div class="news"><div class="t">' + esc(n.title) + '</div><div class="meta">' + esc(n.source) + ' • ' + esc(time)
        + (n.checked ? ' • ✅ ' + esc(n.checked) : '') + (n.grammar ? ' • ✍️ Grammar checked' : '') + '</div>');
      for (const pic of (opts.pics && opts.pics.get(n.id)) || []) {
        out.push('<div class="pic"><img src="' + pic.src + '">' + (pic.cap ? '<div>' + esc(pic.cap) + '</div>' : '') + '</div>');
      }
      const p = (n.points || []).map(repair);
      for (let i = 0; i < p.length; i += 3) out.push('<p>' + esc(p.slice(i, i + 3).join(' ')) + '</p>');
      const math = require('./media').split(n.math);
      if (math.length) {
        out.push('<div class="mh">\u{1F9EE} Mathematical form (as printed in the article)</div>');
        for (const [f, c] of math) out.push('<div class="mf">' + esc(f) + '</div>' + (c ? '<div class="mc">' + esc(c) + '</div>' : ''));
      }
      if (n.gk) out.push('<div class="gk">\u{1F4DD} Remember: ' + esc(n.gk) + '</div>');
      const ws = mode === 'news' ? [] : store.wordsFor(n.id);
      if (ws.length) { out.push('<div class="wh">\u{1F4D6} Words from this news</div>'); for (const w of ws) out.push('<div class="w">' + wordHtml(w) + '</div>'); }
      out.push('</div>');
    }
    out.push('</div>');
  }
  if (words.length) {
    out.push('<div class="section"><div class="sh" style="background:#0F766E">' + (++no) + '. \u{1F4D6} My words</div>');
    let letter = '';
    for (const w of words) {
      const f = (w.word[0] || '#').toUpperCase();
      if (f !== letter) { letter = f; out.push('<div class="letter">' + esc(f) + '</div>'); }
      out.push('<div class="w" style="margin-left:8px">' + wordHtml(w) + '</div>' + (w.title ? '<div class="from">from: ' + esc(w.title) + '</div>' : ''));
    }
    out.push('</div>');
  }
  out.push('</body></html>');
  return out.join('\n');
}

module.exports = { html, ORDER, storiesFor };
