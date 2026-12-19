'use strict';
/** Pulls the useful part out of a news page (same rules as the phone app). */
const H = require('./html');
const T = require('./topics');
const { words, similar } = require('./filter');

const JUNK = /(also read|read also|read more|read here|click here|tap here|subscribe|newsletter|sign up|sign in|log ?in|follow us|follow the|download the|our app|whatsapp|telegram|advertisement|sponsored|disclaimer|copyright|all rights reserved|cookies?|privacy policy|terms of (?:use|service)|with inputs from|this story has been|this article (?:was|has|is)|first published|updated on|published on|last updated|image credit|photo credit|credits?:|getty images|\(photo|file photo|pti photo|watch:|listen to|share this|comments?\b|t&c|catch all the|get the latest|breaking news,|for more news|top headlines|also watch|recommended for you|you may also like|trending|\bad\b|loading\.\.\.|javascript|browser|reprints?|e-?paper|(?:edited|written) by)/i;

function joinedLength(ps) { return ps.reduce((n, p) => n + p.length, 0); }

function good(p) {
  if (p.length < 60) return false;
  if (p.split(' ').length < 9) return false;
  if (p.length < 200 && JUNK.test(p)) return false;
  let letters = 0;
  for (const ch of p) if (/\p{L}/u.test(ch)) letters++;
  return letters > p.length * 0.6;
}

// ---------------------------------------------------------------- repairs of badly joined text
const NO_SPACE_AFTER_STOP = /(?<=[a-z0-9%)\]"\u201D\u2019])([.!?])(?=[A-Z][a-z])/g;
const NO_SPACE_AFTER_COMMA = /(?<=[a-z]),(?=[A-Za-z])/g;
const LOST_APOS_S = /(?<=\b[A-Za-z]{2,40}) s(?=\s+[a-z])/g;
const LOST_APOS_T = /\b(don|doesn|didn|isn|wasn|aren|weren|can|couldn|shouldn|wouldn|won|haven|hasn|hadn) t\b/gi;
const BYLINE = /^(?:By|BY|Written by)\s+(?:(?!(?:The|A|An|In|On|At|As|This|That|It|For|With|After|Amid|Scientists|Researchers)\b)[A-Z][A-Za-z.'\u2019-]*\s*){1,4}(?:[|,:\-\u2013\u2014]\s*)?/;
const CITY_DATELINE = /^(?:[A-Z][a-z]+(?:\s[A-Z][a-z]+)?)\s?(?:\([A-Za-z]{2,8}\))?\s?:\s+(?=[A-Z])/;

/** Fixes text a site stored badly: "(IMD).The" -> "(IMD). The", "India s" -> "India's", "By X KumariNew Delhi: The" -> "The". */
function repair(s) {
  if (!s) return '';
  let t = s.replace(NO_SPACE_AFTER_STOP, '$1 ').replace(NO_SPACE_AFTER_COMMA, ', ')
    .replace(LOST_APOS_S, '\u2019s').replace(LOST_APOS_T, '$1\u2019t');
  const b = BYLINE.exec(t);
  if (b && t.length - b[0].length > 40) t = t.slice(b[0].length);
  const d = CITY_DATELINE.exec(t);
  if (d && d[0].length < 40 && t.length - d[0].length > 40) t = t.slice(d[0].length);
  return t;
}

function paragraphs(html) {
  if (!html) return [];
  // A) the hidden copy some sites keep in their JSON-LD "articleBody"
  const ld = [];
  let best = '';
  for (const m of html.matchAll(/"articleBody"\s*:\s*"((?:[^"\\]|\\.){200,})"/g)) if (m[1].length > best.length) best = m[1];
  if (best.length > 400) {
    const body = H.text(H.decode(H.unescapeJson(best)));
    for (let p of body.split(/(?<=[.!?\u201D"])\s{2,}|\s*\u2022\s*/)) {
      p = repair(H.clean(p));
      if (good(p)) ld.push(p);
    }
  }
  // B) the visible paragraphs, preferring those inside <article>
  const vis = [];
  let h = html.replace(/<!--[\s\S]*?-->/g, ' ');
  h = h.replace(/<(script|style|noscript|svg|header|footer|nav|aside|form|figure|figcaption|button|select|iframe|template)\b[\s\S]*?<\/\1\s*>/gi, ' ');
  let scope = h;
  const am = /<article\b[\s\S]*<\/article>/i.exec(h);
  if (am && H.text(am[0]).length > 800) scope = am[0];
  for (const pm of scope.matchAll(/<p\b[^>]*>([\s\S]*?)<\/p\s*>/gi)) {
    const p = repair(H.text(pm[1]));
    if (good(p) && !vis.includes(p)) vis.push(p);
  }
  // the visible text is what readers see, so it wins unless it is clearly missing parts
  const lv = joinedLength(vis), ll = joinedLength(ld);
  if (lv > 300 && lv >= ll * 0.6) return vis;
  if (ll > 400) return ld;
  if (lv > 300) return vis;
  // C) meta description, only if it says more than the few paragraphs found
  const out = [];
  for (const mm of html.matchAll(/<meta\b[^>]*(?:property|name)\s*=\s*["'](?:og:description|description|twitter:description)["'][^>]*>/gi)) {
    const c = /content\s*=\s*"([^"]*)"|content\s*=\s*'([^']*)'/i.exec(mm[0]);
    if (c) {
      const d = repair(H.text(H.decode(c[1] != null ? c[1] : c[2])));
      if (d.length > 60) { out.push(d); break; }
    }
  }
  return joinedLength(out) > joinedLength(vis) ? out : vis;
}

const ABBR = new Set(['mr', 'mrs', 'ms', 'dr', 'prof', 'st', 'no', 'vs', 'lt', 'col', 'gen', 'sr', 'jr', 'inc', 'ltd', 'co', 'corp',
  'govt', 'dept', 'approx', 'est', 'fig', 'al', 'e.g', 'i.e', 'u.s', 'u.k', 'jan', 'feb', 'mar', 'apr', 'jun', 'jul', 'aug', 'sep',
  'sept', 'oct', 'nov', 'dec', 'km', 'sq', 'ft', 'rs', 'smt', 'sh', 'capt', 'maj', 'brig', 'mt', 'ph.d']);
const CLOSERS = '"”\'’)';

function sentences(text) {
  const out = [];
  if (!text) return out;
  let start = 0;
  const n = text.length;
  for (let i = 0; i < n; i++) {
    const c = text[i];
    if (c !== '.' && c !== '!' && c !== '?') continue;
    let j = i + 1;
    while (j < n && CLOSERS.includes(text[j])) j++;
    if (j < n && text[j] !== ' ') continue;
    let k = j;
    while (k < n && text[k] === ' ') k++;
    if (k < n) {
      const nx = text[k];
      if (!(/[A-Z0-9]/.test(nx) || /\p{Lu}/u.test(nx) || '"“(\'‘'.includes(nx))) continue;
    }
    if (c === '.') {
      let w = i - 1;
      while (w >= start && (/[A-Za-z]/.test(text[w]) || text[w] === '.')) w--;
      const word = text.slice(w + 1, i).toLowerCase();
      if (word.length === 1) continue;
      if (ABBR.has(word)) continue;
    }
    const s = text.slice(start, j).trim();
    if (s) out.push(s);
    start = k;
    i = k - 1;
  }
  if (start < n) {
    const s = text.slice(start).trim();
    if (s) out.push(s);
  }
  return out;
}

const DATELINE_CAPS = /^[A-Z][A-Z .]{2,25}(?:,\s*[A-Z][a-z]{2,8}\.?\s*\d{1,2})?\s*(?:\([A-Za-z]{2,8}\))?\s*[:\-–—]\s+/;
const DATELINE_AGENCY = /^[A-Z][a-z]+(?:\s[A-Z][a-z]+)?(?:,\s*[A-Z][a-z]{2,8}\.?\s*\d{1,2})?\s*\((?:PTI|IANS|ANI|Reuters|AP|AFP|UNI)\)\s*[:\-–—]?\s*/;
const CAUSE = /\b(due to|because|caused by|cause of|as a result|led to|leads to|resulted in|which means|this means|allows?|enables?|helps? (?:scientists|researchers)|first time|first-ever|for the first time|record|largest|smallest|oldest|deepest|fastest|discovered|found that|showed that|shows that|reveals?|revealed|made of|consists? of|works by|uses? a)\b/i;

const VIDEO_NOTE = /\(?\s*(?:the )?(?:full |watch (?:the )?(?:full )?)?video (?:is )?(?:available|here)\b[^)]*\)?/gi;
const URL_RE = /(?:\bhttps?:\/\/|\bwww\.|\bpic\.twitter\.com\/|\bt\.co\/|\bbit\.ly\/)\S*/gi;
const TAGS = /(?<![\w&])[#@][A-Za-z_]\w*/g;
const DESK = /(desk brings together|operating round the clock|experienced editors,? reporters|our (?:news )?desk|news desk\b|team of (?:journalists|editors|reporters)|for (?:the )?latest (?:news|updates)|stay updated|visit (?:our|the) website)/i;

/** The newspaper's own footer: who owns it, its trustees, sister papers, credits. Nothing after it is the story. */
const FOOTER = /(is (?:a )?free,? objective|sister publications?|all rights reserved|\(c\) ?\d{4}|©|^\(?press trust of india\)?\s+(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.? \d|^(?:related|more|top|latest|trending) (?:news|stories|articles|from)\b)/i;
/** Lines about the newspaper itself, not the news (dropped one by one; the article goes on after them). */
const PAPER = /(board of trustees|\bthe tribune trust\b|is (?:an? |the )?(?:leading|premier|independent) (?:news|media|daily|newspaper))/i;

/** The article's own paragraphs: stops at the footer, and leaves out lines that are just links to other news. */
function body(paras) {
  const out = [];
  for (const p of paras) {
    const t = String(p).trim();
    if (FOOTER.test(t)) break;
    if (t.length < 220 && !/[.!?"'”’)]$/.test(t)) continue;     // a headline / link
    out.push(p);
  }
  return out.length ? out : paras;
}

/** A line that is the headline of some other news ("X Firing: gang claims ...") and not about this story. */
function otherHeadline(line, storyWords) {
  const { plain, words: fw } = require('./filter');
  const c = line.indexOf(': ');
  if (c < 8 || c > 110) return false;
  const ws = line.slice(0, c).split(/\s+/).filter((w) => /^\p{L}/u.test(w));
  const caps = ws.filter((w) => /^\p{Lu}/u.test(w)).length;
  const titleCase = ws.length >= 2 && caps >= ws.length * 0.6;
  let shared = 0;
  for (const w of fw(line)) if (!plain(w) && storyWords.has(w)) shared++;
  return titleCase ? shared < 2 : shared === 0;
}

/** A saved story's lines, cleaned: no links, no footer, no other news's headlines. */
function cleanStory(title, lines) {
  const { words: fw } = require('./filter');
  const story = new Set(fw(title));
  lines.slice(0, 3).forEach((l) => { for (const w of fw(l)) story.add(w); });
  const out = [];
  for (const l of lines) {
    const c = clean(l);
    if (!c || otherHeadline(c, story)) continue;
    out.push(c);
  }
  return out;
}

/** Takes links, hashtags, @handles and "(Full video available on ...)" out of a line; '' when nothing real is left. */
function clean(s) {
  if (!s) return '';
  if (DESK.test(s) || FOOTER.test(String(s).trim()) || PAPER.test(s)) return '';
  if (String(s).split(';').length > 3) return '';          // a list of names (trustees, a board), not a fact
  let t = String(s).replace(VIDEO_NOTE, ' ').replace(URL_RE, ' ').replace(TAGS, ' ');
  t = t.replace(/\(\s*[-–—:|,]*\s*\)/g, ' ').replace(/\s+([.,;:!?])/g, '$1').replace(/\s{2,}/g, ' ')
    .replace(/[\s\-–—:|(]+$/, '').trim();
  if (t.length < 8 || t.split(' ').length < 3) return '';
  if (!/[.!?"'”’)]$/.test(t)) t += '.';
  return t;
}

const FACT = /\b\d[\d.,:]*\b|(?<=\S\s)[A-Z][A-Za-z]{2,}|\b[A-Z]{2,6}\b/g;

/** The hard facts of a line: its numbers and names. */
function facts(s) {
  const { plain } = require('./filter');
  const out = new Set();
  for (const m of String(s).matchAll(FACT)) {
    const f = m[0].toLowerCase().replace(/[.,:]+$/, '');
    if (f && !plain(f)) out.add(f);
  }
  return out;
}

/** A story joined from several reports: each fact once, and lines that are not about the story (a "related news"
 *  headline the page carried) left out. Same rules as Extract.tighten on the phone. */
function tighten(title, lines) {
  const { plain } = require('./filter');
  const ws = lines.map((l) => words(l));
  const tw = words(title);
  const out = [], keptWords = [], keptFacts = new Set(facts(title)), keptAll = new Set();
  for (let i = 0; i < lines.length; i++) {
    const w = ws[i];
    if (!w.size) continue;
    if (w.size >= 5) {
      let shares = [...w].some((x) => tw.has(x));
      for (let j = 0; j < lines.length && !shares; j++) if (j !== i && [...w].some((x) => !plain(x) && ws[j].has(x))) shares = true;
      if (!shares) continue;
    }
    const f = facts(lines[i]);
    const newFact = [...f].some((x) => !keptFacts.has(x));
    let repeat = false;
    if (!newFact) {
      repeat = keptWords.some((k) => [...w].filter((x) => k.has(x)).length >= w.size * 0.6);
      if (!repeat && w.size >= 4 && [...w].filter((x) => keptAll.has(x)).length >= w.size * 0.65) repeat = true;
    }
    if (repeat) continue;
    out.push(lines[i]);
    keptWords.push(w);
    for (const x of w) keptAll.add(x);
    for (const x of f) keptFacts.add(x);
  }
  return out.length ? out : lines;
}

function tidy(s) {
  let t = clean(s);
  for (const p of [DATELINE_AGENCY, DATELINE_CAPS]) {
    const m = p.exec(t);
    if (m && m[0].length < 60 && m[0].length < t.length - 30) t = t.slice(m[0].length).trim();
  }
  t = t.replace(/^[•\-–—*\s]+/, '');
  if (t && /\p{Ll}/u.test(t[0])) t = t[0].toUpperCase() + t.slice(1);
  return t;
}

function topicPattern(topic) {
  return { space: T.KW_SPACE, nature: T.KW_NATURE, tech: T.KW_TECH, health: T.KW_HEALTH, incident: T.KW_INCIDENT, science: T.KW_SCIENCE }[topic] || null;
}

function keyPoints(title, topic, paras, filter, max) {
  paras = body(paras);
  const tw = words(title);
  const all = [], paraOf = [];
  paras.forEach((p, pi) => {
    if (all.length > 160) return;
    for (const s of sentences(p)) { all.push(s); paraOf.push(pi); }
  });
  const kw = topicPattern(topic);
  const scored = [];
  let lead = -1;
  for (let i = 0; i < all.length; i++) {
    const s = tidy(all[i]);
    all[i] = s;
    if (s.length < 40 || s.length > 420) continue;
    if (JUNK.test(s)) continue;
    if (filter && !filter.sentenceOk(s)) continue;
    if (s.endsWith('?') || s.endsWith(':')) continue;
    const sw = words(s);
    if (sw.size < 5) continue;
    let overlap = 0;
    for (const w of tw) if (sw.has(w)) overlap++;
    if (sw.size <= tw.size + 2 && overlap >= Math.max(3, tw.size - 1)) continue;
    let score = overlap * 2;
    if (/\d/.test(s)) score += 1;
    if (CAUSE.test(s)) score += 1.2;
    if (kw) score += Math.min(3, T.hits(kw, s)) * 0.8;
    const pi = paraOf[i];
    score += pi === 0 ? 2 : pi <= 2 ? 1 : pi <= 5 ? 0.4 : 0;
    if (s.startsWith('"') || s.startsWith('“')) score -= 1;
    if (lead < 0 && overlap >= 1) lead = i;
    scored.push([i, score]);
  }
  const chosen = [];
  let chars = 0;
  if (lead >= 0) { chosen.push(lead); chars += all[lead].length; }
  scored.sort((a, b) => b[1] - a[1]);
  for (const [i, sc] of scored) {
    if (chosen.length >= max || chars > 1900) break;
    if (chosen.includes(i) || sc < 1) continue;
    const sw = words(all[i]);
    if (chosen.some((c) => similar(sw, words(all[c])))) continue;
    chosen.push(i);
    chars += all[i].length;
  }
  chosen.sort((a, b) => a - b);
  return chosen.map((i) => all[i]);
}

/**
 * The whole story: every factual sentence in the article's order. With `already` (a second newspaper's report of the
 * same story) it adds only the NEW facts.
 */
function story(title, paras, filter, maxChars, already) {
  paras = body(paras);
  const tw = words(title);
  const have = [];
  const covered = new Set();
  let chars = 0;
  for (const a of already || []) { const aw = words(a); have.push(aw); aw.forEach((w) => covered.add(w)); chars += a.length; }
  const merging = !!(already && already.length);
  const out = [];
  let seen = 0;
  for (const p of paras) {
    for (const raw of sentences(p)) {
      if (++seen > 220) return out;
      const s = tidy(raw);
      if (s.length < 30 || s.length > 600) continue;
      if (JUNK.test(s)) continue;
      if (filter && !filter.sentenceOk(s)) continue;
      if (s.endsWith('?') || s.endsWith(':')) continue;
      const sw = words(s);
      if (sw.size < 4) continue;
      let overlap = 0;
      for (const w of tw) if (sw.has(w)) overlap++;
      if (sw.size <= tw.size + 2 && overlap >= Math.max(3, tw.size - 1)) continue;
      if (have.some((h) => similar(sw, h))) continue;
      if (merging && sw.size >= 5) {
        let known = 0;
        for (const w of sw) if (covered.has(w)) known++;
        if (known >= sw.size * 0.75) continue;
      }
      if (chars + s.length > maxChars) return out;
      out.push(s);
      have.push(sw);
      if (merging) sw.forEach((w) => covered.add(w));
      chars += s.length;
    }
  }
  return out;
}

module.exports = { paragraphs, sentences, keyPoints, story, tidy, repair, JUNK, clean, tighten, facts, cleanStory, body };
