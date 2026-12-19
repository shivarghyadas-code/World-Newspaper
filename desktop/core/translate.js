'use strict';
/** Bengali meaning of an English word from Google Translate (no key needed): main meaning, then a few others. */
const Net = require('./net');

// ---------------------------------------------------------------- "same word in Bengali letters" test
const BN = 'কখগঘঙচছজঝঞটঠডঢণতথদধনপফবভমযরলশষসহড়ঢ়য়ৎ';
const LAT = ['k', 'k', 'g', 'g', 'n', 'c', 'c', 'j', 'j', 'n', 't', 't', 'd', 'd', 'n', 't', 't', 'd', 'd', 'n', 'p', 'f', 'b', 'b',
  'm', '', 'r', 'l', 's', 's', 's', 'h', 'r', 'r', '', 't'];
function bnSounds(bn) {
  let out = '';
  for (const ch of bn) {
    const k = BN.indexOf(ch);
    if (k < 0) { if (ch === ' ') out += ' '; continue; }
    const l = LAT[k];
    if (l && out[out.length - 1] !== l) out += l;
  }
  return out.trim();
}
function enSounds(en) {
  let w = String(en).toLowerCase().replace(/[^a-z ]/g, '');
  w = w.replace(/tch/g, '#').replace(/ch/g, '#').replace(/dge/g, 'j').replace(/dg/g, 'j').replace(/g(?=[eiy])/g, 'j')
    .replace(/ph/g, 'f').replace(/ck/g, 'k').replace(/sh/g, 's').replace(/th/g, 't').replace(/x/g, 'ks').replace(/q/g, 'k')
    .replace(/v/g, 'b').replace(/z/g, 'j').replace(/w/g, '').replace(/c(?=[eiy])/g, 's').replace(/c/g, 'k').replace(/#/g, 'c')
    .replace(/[aeiouy]/g, '');
  let out = '';
  for (const ch of w) if (out[out.length - 1] !== ch) out += ch;
  return out.trim();
}
function lev(a, b) {
  let prev = Array.from({ length: b.length + 1 }, (_, j) => j);
  for (let i = 1; i <= a.length; i++) {
    const cur = [i];
    for (let j = 1; j <= b.length; j++) cur[j] = Math.min(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
    prev = cur;
  }
  return prev[b.length];
}
/** True when the Bengali text is only the English word written in Bengali letters ("drag" -> "ড্র্যাগ"). */
function soundsLike(bn, en) {
  if (!en || !String(en).trim()) return false;
  const b = bnSounds(bn).replace(/ /g, ''), e = enSounds(en).replace(/ /g, '');
  if (b.length < 2 || e.length < 2) return false;
  if (b === e) return true;
  if (Math.abs(b.length - e.length) > 1 || Math.max(b.length, e.length) < 4) return false;
  return lev(b, e) <= 1;
}

/** Real meanings only: dictionary meanings first; the one-line translation only if it is not the word in Bengali letters. */
function parse(json, word = '') {
  const root = JSON.parse(json);
  const out = [];
  for (const entry of (root[1] || []).slice(0, 3)) {
    let took = 0;
    for (const t of ((entry && entry[1]) || [])) {
      if (took >= 3) break;
      const x = String(t).trim();
      if (!x || out.includes(x) || soundsLike(x, word)) continue;
      out.push(x);
      took++;
    }
    if (out.length >= 5) break;
  }
  const main = (root[0] || []).map((seg) => (seg && seg[0]) || '').join('').trim();
  if (main && !out.includes(main) && !soundsLike(main, word) && main.toLowerCase() !== String(word).toLowerCase()) out.unshift(main);
  return out.slice(0, 5).join('\n');
}

async function bengali(word) {
  let w = String(word || '').trim();
  if (w !== w.toUpperCase()) w = w.toLowerCase();
  const url = 'https://translate.googleapis.com/translate_a/single?client=gtx&sl=en&tl=bn&dt=t&dt=bd&q=' + encodeURIComponent(w);
  return parse((await Net.get(url, 1 << 20)).text, w);
}

async function sentence(text) {
  const url = 'https://translate.googleapis.com/translate_a/single?client=gtx&sl=en&tl=bn&dt=t&q=' + encodeURIComponent(text);
  const root = JSON.parse((await Net.get(url, 1 << 20)).text);
  return (root[0] || []).map((seg) => (seg && seg[0]) || '').join('');
}

/** Which meaning fits: the one found in Google's Bengali translation of the whole sentence. -1 if none. */
function bestIndex(meanings, sentenceBn) {
  if (!sentenceBn) return -1;
  let best = -1, bestLen = 0;
  meanings.forEach((m, i) => {
    m = m.trim();
    if (!m) return;
    let hit = sentenceBn.includes(m);
    if (!hit) { const first = m.split(/\s+/)[0]; hit = first.length >= 3 && sentenceBn.includes(first); }
    if (hit && m.length > bestLen) { best = i; bestLen = m.length; }
  });
  return best;
}

const lines = (m) => String(m || '').split('\n').map((l) => l.trim().replace(/^\d+[.)]\s*/, '')).filter(Boolean);

module.exports = { bengali, parse, sentence, bestIndex, lines, soundsLike };
