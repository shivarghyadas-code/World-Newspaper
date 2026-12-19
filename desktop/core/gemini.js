'use strict';
/** Optional Gemini check and clean summary (free key from aistudio.google.com). */
const BASE = 'https://generativelanguage.googleapis.com/v1beta/models/';
const MODELS = ['gemini-flash-latest', 'gemini-flash-lite-latest', 'gemini-2.5-flash', 'gemini-2.5-flash-lite'];

const SYSTEM = 'You prepare a daily knowledge-news diary for a Class 12 science student in Kolkata, India. '
  + 'He wants news that extends knowledge: space (ISRO, NASA), science discoveries, technology and inventions, '
  + 'environment and nature, health research, and factual reports of incidents and disasters such as bridge or '
  + 'building collapses, train or plane accidents, earthquakes, floods, landslides, cyclones, fires and explosions.\n'
  + 'He does NOT want: politics of any kind (parties, elections, ministers\' statements, blame games, protests, '
  + 'government praise, diplomacy, wars), opinion pieces, entertainment, sports, share market or business, '
  + 'gadget sales, and crime stories. Sports news is wanted only for articles whose topic is sports: then keep '
  + 'results, scores, records, key performances and what comes next, and leave out gossip and controversies.\n'
  + 'Also test that it is genuine news: keep=false for rumours, viral or social-media claims, unproven claims, '
  + 'satire, fact-checks of fake news, predictions presented as facts, or reports that contradict each other.\n'
  + 'For every article decide keep=true only if it is genuine and its main subject is wanted. If an incident story is mostly about '
  + 'political reactions, keep it only if real facts of the incident remain.\n'
  + 'For kept articles write the COMPLETE story the student reads instead of the article. Cover every important '
  + 'fact so nothing about the incident or discovery is missing: what happened, where and when, how and why it '
  + 'happened, the sequence of events, people affected and the toll, rescue or response, technical or scientific '
  + 'details, background and history, and what happens next. The text may hold several newspapers\' reports of the '
  + 'same story: merge them into one story without repeating anything. Write 8 to 20 clear, factual English '
  + 'sentences in time order; each item of points is one sentence. Keep the article\'s important wording. Leave out every '
  + 'political statement, blame, compensation announcements, quotes from politicians, ads and unrelated parts. '
  + 'Use only facts present in the article text; never invent numbers or names. '
  + 'Also write gk: one line worth remembering for general knowledge or exams (empty string if nothing fits). '
  + 'topic must be one of: space, science, tech, nature, incident, sports, health, mine (keep the given topic unless clearly wrong).\n'
  + 'Reply with JSON only: {"items":[{"id":number,"keep":true,"topic":"space","points":["..."],"gk":"..."}]}';

class KeyProblem extends Error {}

async function call(key, model, body, ms = 120000) {
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), ms);
  try {
    const res = await fetch(BASE + model + ':generateContent', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-goog-api-key': key },
      body: JSON.stringify(body),
      signal: ctl.signal,
    });
    const txt = await res.text();
    if (!res.ok) {
      let msg = txt;
      try { msg = JSON.parse(txt).error.message || txt; } catch (e) { /* keep raw */ }
      const low = String(msg).toLowerCase();
      if (res.status === 401 || (res.status === 400 && (low.includes('api key') || low.includes('api_key')))) throw new KeyProblem('Gemini key is not valid');
      throw new Error('Gemini ' + res.status + ': ' + msg);
    }
    const o = JSON.parse(txt);
    const parts = (((o.candidates || [])[0] || {}).content || {}).parts || [];
    const out = parts.filter((p) => !p.thought).map((p) => p.text || '').join('');
    if (!out) throw new Error('Gemini gave an empty answer');
    return out;
  } finally {
    clearTimeout(timer);
  }
}

/** opts: {ms, models} — the most time for one try and how many models to try (a word's meaning must come quickly). */
async function generate(key, preferred, system, user, json, opts = {}) {
  const body = {
    systemInstruction: { parts: [{ text: system }] },
    contents: [{ role: 'user', parts: [{ text: user }] }],
    generationConfig: Object.assign({ temperature: 0.2 }, json ? { responseMimeType: 'application/json' } : {}),
  };
  const models = [];
  if (preferred) models.push(preferred);
  for (const m of MODELS) if (!models.includes(m)) models.push(m);
  let last = null;
  for (const m of models.slice(0, opts.models || models.length)) {
    try {
      return { text: await call(key, m, body, opts.ms || 120000), model: m };
    } catch (e) {
      if (e instanceof KeyProblem) throw e;
      last = e;
    }
  }
  throw last || new Error('No Gemini model answered');
}

function stripFence(s) {
  let t = s.trim();
  const a = t.indexOf('{'), b = t.lastIndexOf('}');
  return a >= 0 && b > a ? t.slice(a, b + 1) : t;
}

async function review(key, preferred, arts) {
  const list = arts.map((a) => ({ id: a.id, topic: a.topic, title: a.title, source: a.source, text: a.text.slice(0, 12000) }));
  const r = await generate(key, preferred, SYSTEM, 'Articles:\n' + JSON.stringify(list), true);
  const out = new Map();
  const o = JSON.parse(stripFence(r.text));
  for (const it of o.items || []) {
    if (!it || it.id == null) continue;
    out.set(Number(it.id), {
      keep: it.keep !== false,
      topic: String(it.topic || ''),
      points: (it.points || []).map((p) => String(p).trim()).filter(Boolean),
      gk: String(it.gk || '').trim(),
    });
  }
  return { results: out, model: r.model };
}

/** Several reports of ONE incident, joined: Gemini writes them as one smooth story, each fact once, nothing added. */
async function story(key, preferred, title, lines) {
  const sys = 'You join lines from several newspaper reports about ONE incident or discovery into one clear story '
    + 'for a Class 12 student. Rules: use ONLY facts that are in the lines, never add a fact, number, name or '
    + 'guess; keep every different fact (numbers, names, places, times, what officials said); say each fact '
    + 'only once, joining lines that repeat the same thing; leave out any line that is not about this story; '
    + 'put the facts in a sensible order (what happened, where and when, who was affected, the rescue or '
    + 'response, the cause, the latest status); write plain, correct English in short sentences. No headings, '
    + 'bullets, links, hashtags or quotes from you. Reply as JSON: {"lines": ["sentence", ...]}.';
  const user = 'Headline: ' + title + '\nLines:\n' + lines.map((l) => '- ' + l).join('\n');
  const r = await generate(key, preferred, sys, user, true);
  const j = JSON.parse(stripFence(r.text));
  return (j.lines || []).map((s) => String(s).trim()).filter(Boolean);
}

async function meaning(key, preferred, word, sentence) {
  const sys = 'You help a Bengali-speaking Class 12 student in Kolkata learn English words. Give the Bengali meaning '
    + 'of the word as it is used in the sentence: 1 to 4 Bengali words in Bengali script, then, if useful, a very '
    + 'short note in brackets. No English explanation. Reply with the meaning only.';
  return (await generate(key, preferred, sys, 'Word: ' + word + '\nSentence: ' + (sentence || ''), false)).text.trim();
}

/** Bengali meanings (real meanings, not the word in Bengali letters) and which one fits: {lines, best}. */
async function meanings(key, preferred, word, sentence) {
  const { soundsLike } = require('./translate');
  const sys = 'You help a Bengali-speaking Class 12 student in Kolkata learn English words. Give 2 to 4 common Bengali '
    + 'meanings of the English word, in Bengali script, one per line, most common first. Never write the English word in '
    + 'Bengali letters (for "drag" do not write "\u09A1\u09CD\u09B0\u09CD\u09AF\u09BE\u0997"); give real Bengali meanings only. '
    + 'The meaning that fits the sentence must be one of the lines. After the meanings write one last line: BEST: n '
    + '(n = the line number that fits the sentence). No numbering, no English, no explanations.';
  // at most 20 s per try and only 2 models (not 2 minutes each)
  const r = (await generate(key, preferred, sys, 'Word: ' + word + '\nSentence: ' + (sentence || ''), false, { ms: 20000, models: 2 })).text;
  const lines = [];
  let best = -1;
  for (let l of r.split('\n')) {
    l = l.trim().replace(/^[-*\u2022\d.)\s]+/, '').trim();
    if (!l) continue;
    if (/^best/i.test(l)) { const n = parseInt((l.match(/\d+/) || ['0'])[0], 10); best = n - 1; continue; }
    if (/[A-Za-z]/.test(l) || lines.includes(l) || soundsLike(l, word)) continue;
    lines.push(l);
  }
  return { lines, best: best >= 0 && best < lines.length ? best : -1 };
}

async function chooseMeaning(key, preferred, word, sentence, meanings) {
  const sys = 'You help a Bengali-speaking student. Pick the Bengali meaning that fits the English word as it is used in the sentence. Reply with the number only.';
  const user = 'Word: ' + word + '\nSentence: ' + sentence + '\nMeanings:\n' + meanings.map((m, i) => (i + 1) + '. ' + m).join('\n');
  const n = parseInt(((await generate(key, preferred, sys, user, false)).text.match(/\d+/) || ['0'])[0], 10);
  return n >= 1 && n <= meanings.length ? n - 1 : -1;
}

/**
 * Voice typing: writes down what was said in a short recording (16 kHz WAV). Bengali or Hindi speech is given in
 * English, so it can be used to search English news.
 */
async function transcribe(key, preferred, wavBase64) {
  const body = {
    systemInstruction: { parts: [{ text: 'You are a voice-typing tool. Write exactly what the speaker said, as plain text, '
      + 'with normal capital letters and punctuation. If they spoke Bengali, Hindi or another language, write it in natural '
      + 'English instead. Keep names and numbers exact. Reply with only the text, nothing else. If nothing was said, reply with an empty line.' }] },
    contents: [{ role: 'user', parts: [{ inlineData: { mimeType: 'audio/wav', data: wavBase64 } }, { text: 'Write what was said.' }] }],
    generationConfig: { temperature: 0 },
  };
  // voice typing: the quickest model first, a short wait each, at most 3 models — so 🎤 never hangs
  const models = ['gemini-flash-lite-latest'];
  if (preferred && !models.includes(preferred)) models.push(preferred);
  for (const m of MODELS) if (!models.includes(m)) models.push(m);
  let last = null;
  for (const m of models.slice(0, 3)) {
    try {
      return (await call(key, m, body, 20000)).trim().replace(/^["“]|["”]$/g, '');
    } catch (e) {
      if (e instanceof KeyProblem) throw e;
      last = e;
    }
  }
  throw last || new Error('No Gemini model answered');
}

async function test(key) {
  return (await generate(key, null, 'Reply with the single word OK.', 'Say OK', false)).model;
}

module.exports = { review, test, meaning, meanings, chooseMeaning, transcribe, KeyProblem, story };
