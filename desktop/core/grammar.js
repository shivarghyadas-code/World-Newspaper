'use strict';
/**
 * Cross-checks a story's English with LanguageTool (free, no key) and corrects clear mistakes (same rules as the
 * phone app). Spelling suggestions are not applied, so Indian names and words stay as they are.
 */
const Net = require('./net');

const URL = 'https://api.languagetool.org/v2/check';
const CATEGORIES = new Set(['GRAMMAR', 'CONFUSED_WORDS', 'CASING', 'PUNCTUATION', 'TYPOGRAPHY', 'REDUNDANCY', 'MISC', 'SEMANTICS']);
const SKIP_RULES = ['QUOTE', 'DASH', 'UNIT_SPACE', 'MULTIPLICATION', 'PLUS_MINUS', 'ARROW', 'WHITESPACE_PARAGRAPH', 'OXFORD',
  'COMMA_PARENTHESIS', 'EN_A_VS_AN_NUMBER', 'SENTENCE_FRAGMENT', 'ELLIPSIS', 'APOS', 'PERCENT', 'DOUBLE_PUNCTUATION_QUOTE',
  'BRITISH', 'AMERICAN'];

function tidy(s) {
  let t = String(s).replace(/\s{2,}/g, ' ').replace(/\s+([,.;:!?])/g, '$1').trim();
  if (!t) return t;
  if (/\p{Ll}/u.test(t[0])) t = t[0].toUpperCase() + t.slice(1);
  if (/[\p{L}\p{N}]/u.test(t[t.length - 1])) t += '.';
  return t;
}

function context(text, off, len, middle) {
  let a = off, b = off + len, words = 0;
  while (a > 0 && text[a - 1] !== '\n') { if (text[a - 1] === ' ' && ++words > 1) break; a--; }
  words = 0;
  while (b < text.length && text[b] !== '\n') { if (text[b] === ' ' && ++words > 1) break; b++; }
  return (text.slice(a, off) + middle + text.slice(off + len, b)).trim();
}

/** Applies the checker's answer to the text. Exported for testing. */
function apply(text, resp) {
  const edits = [];
  for (const m of (resp && resp.matches) || []) {
    const rule = m.rule || {};
    const catId = (rule.category || {}).id || '';
    const ruleId = String(rule.id || '').toUpperCase();
    if (!CATEGORIES.has(catId)) continue;
    if (SKIP_RULES.some((s) => ruleId.includes(s))) continue;
    const reps = m.replacements || [];
    if (!reps.length) continue;
    const off = m.offset, len = m.length;
    if (off == null || off < 0 || off + len > text.length) continue;
    const wrong = text.slice(off, off + len);
    const rep = reps[0].value;
    if (rep == null || wrong.includes('\n') || rep.includes('\n') || rep === wrong) continue;
    const oneName = wrong && !wrong.includes(' ') && /^\p{Lu}/u.test(wrong) && rep.toLowerCase() !== wrong.toLowerCase();
    if (oneName && catId !== 'GRAMMAR' && catId !== 'CONFUSED_WORDS') continue;
    const reason = m.shortMessage || rule.description || m.message || '';
    edits.push([off, len, rep, reason]);
  }
  edits.sort((a, b) => b[0] - a[0]);
  let out = text, limit = Infinity;
  const fixes = [];
  for (const [off, len, rep, reason] of edits) {
    if (off + len > limit) continue;
    out = out.slice(0, off) + rep + out.slice(off + len);
    limit = off;
    fixes.unshift('“' + context(text, off, len, text.slice(off, off + len)) + '” → “'
      + context(text, off, len, rep) + '”' + (reason ? ' (' + reason + ')' : ''));
  }
  return { text: out, fixes };
}

async function check(original) {
  const lines = original.map(tidy);
  const text = lines.join('\n');
  if (!text.trim()) return { lines, note: 'OK' };
  const resp = JSON.parse(await Net.postForm(URL, 'language=en-GB&text=' + encodeURIComponent(text)));
  const r = apply(text, resp);
  const out = r.text.split('\n');
  if (out.length !== lines.length) return { lines, note: 'OK' };
  return { lines: out, note: r.fixes.length ? r.fixes.join('\n') : 'OK' };
}

module.exports = { check, apply, tidy };
