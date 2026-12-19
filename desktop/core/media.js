'use strict';
/**
 * Finds two things in a news page:
 *  - the mathematical form of a law or formula that the article itself prints (MathML, LaTeX/MathJax,
 *    formula pictures with their text, or a plain "E = mc²" written in a sentence), made readable;
 *  - the article's own pictures (main photo and the photos inside the story) with their captions,
 *    leaving out logos, icons, authors' faces and adverts.
 */
const H = require('./html');

const MAX_MATH = 6;
const MAX_PICS = 5;

// ------------------------------------------------------------------ formulas

const SUP = { '0': '⁰', '1': '¹', '2': '²', '3': '³', '4': '⁴', '5': '⁵', '6': '⁶', '7': '⁷', '8': '⁸', '9': '⁹',
  '+': '⁺', '-': '⁻', '−': '⁻', '=': '⁼', '(': '⁽', ')': '⁾', n: 'ⁿ', i: 'ⁱ', a: 'ᵃ', b: 'ᵇ', c: 'ᶜ', d: 'ᵈ',
  e: 'ᵉ', f: 'ᶠ', g: 'ᵍ', h: 'ʰ', j: 'ʲ', k: 'ᵏ', l: 'ˡ', m: 'ᵐ', o: 'ᵒ', p: 'ᵖ', r: 'ʳ', s: 'ˢ', t: 'ᵗ',
  u: 'ᵘ', v: 'ᵛ', w: 'ʷ', x: 'ˣ', y: 'ʸ', z: 'ᶻ', ' ': '' };
const SUB = { '0': '₀', '1': '₁', '2': '₂', '3': '₃', '4': '₄', '5': '₅', '6': '₆', '7': '₇', '8': '₈', '9': '₉',
  '+': '₊', '-': '₋', '−': '₋', '=': '₌', '(': '₍', ')': '₎', a: 'ₐ', e: 'ₑ', o: 'ₒ', x: 'ₓ', h: 'ₕ', k: 'ₖ',
  l: 'ₗ', m: 'ₘ', n: 'ₙ', p: 'ₚ', s: 'ₛ', t: 'ₜ', i: 'ᵢ', j: 'ⱼ', r: 'ᵣ', u: 'ᵤ', v: 'ᵥ', ' ': '' };

const SYMBOLS = {
  alpha: 'α', beta: 'β', gamma: 'γ', delta: 'δ', epsilon: 'ε', varepsilon: 'ε', zeta: 'ζ', eta: 'η', theta: 'θ',
  vartheta: 'ϑ', iota: 'ι', kappa: 'κ', lambda: 'λ', mu: 'μ', nu: 'ν', xi: 'ξ', pi: 'π', rho: 'ρ', sigma: 'σ',
  tau: 'τ', upsilon: 'υ', phi: 'φ', varphi: 'φ', chi: 'χ', psi: 'ψ', omega: 'ω', Gamma: 'Γ', Delta: 'Δ',
  Theta: 'Θ', Lambda: 'Λ', Xi: 'Ξ', Pi: 'Π', Sigma: 'Σ', Phi: 'Φ', Psi: 'Ψ', Omega: 'Ω',
  cdot: '·', times: '×', div: '÷', pm: '±', mp: '∓', leq: '≤', le: '≤', geq: '≥', ge: '≥', neq: '≠', ne: '≠',
  approx: '≈', sim: '∼', simeq: '≃', equiv: '≡', propto: '∝', infty: '∞', partial: '∂', nabla: '∇', hbar: 'ħ',
  ell: 'ℓ', int: '∫', iint: '∬', oint: '∮', sum: 'Σ', prod: 'Π', to: '→', rightarrow: '→', Rightarrow: '⇒',
  leftarrow: '←', leftrightarrow: '↔', rightleftharpoons: '⇌', langle: '⟨', rangle: '⟩', degree: '°',
  circ: '°', prime: '′', ldots: '…', cdots: '⋯', dots: '…', in: '∈', forall: '∀', exists: '∃', sqrt: '√',
  log: 'log', ln: 'ln', sin: 'sin', cos: 'cos', tan: 'tan', exp: 'exp', lim: 'lim', max: 'max', min: 'min',
  det: 'det', odot: '⊙', oplus: '⊕', otimes: '⊗', dagger: '†', star: '⋆', ast: '∗', perp: '⊥', parallel: '∥',
  gg: '≫', ll: '≪', angle: '∠', mid: '|', vert: '|', Vert: '‖',
};

/** "x+1" -> "(x+1)"; a single letter or number stays as it is. */
function wrap(s) {
  s = s.trim();
  if (/^[\p{L}\p{N}.′]+$/u.test(s) || /^\(.*\)$/.test(s)) return s;
  return '(' + s + ')';
}

function script(s, map, mark) {
  const t = s.trim();
  if ([...t].every((ch) => map[ch] !== undefined)) return [...t].map((ch) => map[ch]).join('');
  return mark + (t.length === 1 ? t : '(' + t + ')');
}

/** LaTeX -> readable text with real symbols: \frac{G m_1 m_2}{r^2} -> G m₁ m₂/r². */
function pretty(tex) {
  let s = ' ' + String(tex) + ' ';
  s = s.replace(/\\(displaystyle|textstyle|scriptstyle|limits|nolimits|left|right|big|Big|bigg|Bigg)\b/g, '');
  s = s.replace(/\\[,;:!> ]|\\q?quad\b|~/g, ' ');
  s = s.replace(/\\(?:vec|overrightarrow)\s*\{([^{}]*)\}/g, '$1⃗').replace(/\\hat\s*\{([^{}]*)\}/g, '$1̂')
    .replace(/\\(?:bar|overline)\s*\{([^{}]*)\}/g, '$1̄').replace(/\\dot\s*\{([^{}]*)\}/g, '$1̇');
  // symbols first (\rho -> ρ), keeping the commands that build structure
  s = s.replace(/\\([A-Za-z]+)/g, (m, w) => (SYMBOLS[w] !== undefined && w !== 'sqrt'
    ? SYMBOLS[w] + (/^[a-z]{2,}$/.test(SYMBOLS[w]) ? ' ' : '') : m));
  for (let k = 0; k < 30; k++) {
    const before = s;
    s = s.replace(/\\(?:mathrm|mathbf|mathit|mathsf|mathcal|boldsymbol|text|textrm|textit|textbf|operatorname|rm|mbox)\s*\{([^{}]*)\}/g, '$1');
    // powers and subscripts first, so a fraction sees "r²" and not "r^2"
    s = s.replace(/\^\s*\{([^{}]*)\}/g, (m, a) => script(a, SUP, '^'));
    s = s.replace(/_\s*\{([^{}]*)\}/g, (m, a) => script(a, SUB, '_'));
    s = s.replace(/\^\s*([^\s\\{}])/g, (m, a) => script(a, SUP, '^'));
    s = s.replace(/_\s*([^\s\\{}])/g, (m, a) => script(a, SUB, '_'));
    s = s.replace(/\\[dt]?frac\s*\{([^{}]*)\}\s*\{([^{}]*)\}/g, (m, a, b) => wrap(a) + '/' + wrap(b));
    s = s.replace(/\\[dt]?frac\s*(\w)\s*(\w)/g, '$1/$2');
    s = s.replace(/\\sqrt\s*\[([^\]]*)\]\s*\{([^{}]*)\}/g, (m, n, a) => script(n, SUP, '') + '√' + wrap(a));
    s = s.replace(/\\sqrt\s*\{([^{}]*)\}/g, (m, a) => '√' + wrap(a));
    if (s !== before) continue;
    s = s.replace(/\{([^{}]*)\}/g, '$1');     // plain grouping braces, only once nothing else can use them
    if (s === before) break;
  }
  s = s.replace(/\\([A-Za-z]+)/g, (m, w) => (SYMBOLS[w] !== undefined ? SYMBOLS[w] + (/^[a-z]{2,}$/.test(SYMBOLS[w]) ? ' ' : '') : w));
  s = s.replace(/\^\s*([^\s\\])/g, (m, a) => script(a, SUP, '^'));
  s = s.replace(/_\s*([^\s\\])/g, (m, a) => script(a, SUB, '_'));
  s = s.replace(/\\/g, '');
  s = s.replace(/\s*([=<>≤≥≈≠∝→⇒±+×÷])\s*/g, ' $1 ').replace(/\s*([·/])\s*/g, '$1');
  s = s.replace(/\(\s+/g, '(').replace(/\s+\)/g, ')').replace(/\s+([,.;])/g, '$1');
  s = s.replace(/^\s*[-+]\s/, (m) => m.trim()).replace(/\s+/g, ' ').trim();
  return s.replace(/[,.;:]+$/, '');
}

// --- MathML -> LaTeX (a small tree reader: enough for news pages) ---
function parseXml(src) {
  const root = { name: '#root', kids: [] };
  const stack = [root];
  const re = /<(\/?)([A-Za-z][\w:.-]*)([^>]*?)(\/?)>|([^<]+)/g;
  let m;
  while ((m = re.exec(src))) {
    const top = stack[stack.length - 1];
    if (m[5] !== undefined) { top.kids.push({ name: '#text', text: H.decode(m[5]) }); continue; }
    const name = m[2].replace(/^\w+:/, '').toLowerCase();
    if (m[1]) {
      for (let i = stack.length - 1; i > 0; i--) if (stack[i].name === name) { stack.length = i; break; }
      continue;
    }
    const node = { name, attrs: m[3], kids: [] };
    top.kids.push(node);
    if (!m[4]) stack.push(node);
  }
  return root;
}

function mml(node) {
  if (!node) return '';
  if (node.name === '#text') return node.text.trim();
  const k = node.kids.filter((x) => x.name !== '#text' || x.text.trim());
  const all = () => k.map(mml).join(' ');
  const g = (x) => '{' + mml(x) + '}';
  switch (node.name) {
    case 'annotation': case 'annotation-xml': case 'none': case 'mprescripts': return '';
    case 'semantics': return mml(k[0]);
    case 'mi': case 'mn': case 'mtext': case 'ms': return k.map(mml).join('');
    case 'mo': return k.map(mml).join('');
    case 'mspace': return ' ';
    case 'msup': return g(k[0]) + '^' + g(k[1]);
    case 'msub': return g(k[0]) + '_' + g(k[1]);
    case 'msubsup': return g(k[0]) + '_' + g(k[1]) + '^' + g(k[2]);
    case 'mfrac': return '\\frac' + g(k[0]) + g(k[1]);
    case 'msqrt': return '\\sqrt{' + all() + '}';
    case 'mroot': return '\\sqrt[' + mml(k[1]) + ']' + g(k[0]);
    case 'mover': case 'munder': case 'munderover': return mml(k[0]) + (node.name !== 'munder' && /[→⃗]/.test(mml(k[1])) ? '⃗' : '');
    case 'mfenced': {
      const o = (/open="([^"]*)"/.exec(node.attrs || '') || [0, '('])[1];
      const c = (/close="([^"]*)"/.exec(node.attrs || '') || [0, ')'])[1];
      return o + k.map(mml).join(', ') + c;
    }
    case 'mtable': return k.map(mml).join('; ');
    case 'mtr': case 'mlabeledtr': return k.map(mml).join('  ');
    default: return all();
  }
}

function fromMathMl(block) {
  const tex = /<annotation[^>]*encoding=["'](?:application\/x-tex|TeX|text\/x-latex)["'][^>]*>([\s\S]*?)<\/annotation>/i.exec(block);
  if (tex) return H.decode(tex[1]);
  const alt = /<math\b[^>]*\balttext=["']([^"']+)["']/i.exec(block);
  if (alt) return H.decode(alt[1]);
  return mml(parseXml(block));
}

/** Text just before position i in the page (the sentence that introduces the formula). */
function contextBefore(html, i) {
  const t = H.text(html.substring(Math.max(0, i - 900), i)).replace(/\s+/g, ' ').trim();
  const parts = t.split(/(?<=[.!?])\s+/);
  let c = parts[parts.length - 1] || '';
  if (c.length < 25 && parts.length > 1) c = parts[parts.length - 2] + ' ' + c;
  if (c.length > 220) c = '…' + c.substring(c.length - 220);
  return c.replace(/[:\s]+$/, '');
}

/** A formula worth showing: short, has a relation (=, ∝, ≈ …) or a fraction/power, and is not just a number. */
function goodFormula(f) {
  if (!f || f.length < 3 || f.length > 160) return false;
  if (!/[=∝≈≤≥<>→⇌]|\/|[²³⁴ⁿ√∫Σ∂]/.test(f)) return false;
  if (!/\p{L}/u.test(f)) return false;
  if (/https?:|www\.|@/.test(f)) return false;
  // prose, not maths: three or more long ordinary words
  const words = f.match(/[A-Za-z]{5,}/g) || [];
  if (words.filter((w) => !/^(sin|cos|tan|log|exp|lim|max|min|det)$/i.test(w)).length >= 3) return false;
  return true;
}

// a formula written in an ordinary sentence: "E = mc²", "F = G m1 m2 / r^2", "PV = nRT"
const PLAIN = /(?:^|[\s(“"'])((?:[A-Za-zΑ-Ωα-ωΔ][A-Za-z0-9_′'ₐ-ₜ₀-₉²³]{0,3})(?:\([a-z,\s]{1,6}\))?\s?(?:=|≈|∝)\s?(?:[A-Za-zΑ-Ωα-ω0-9ΔΣ∂√π²³⁴ⁿ₀-₉^_·×*/+\-−()\s.]){2,60})/g;

const FUNCS = /^(sin|cos|tan|log|ln|exp|lim|max|min|det|sinh|cosh|tanh)$/;

function plainFormulas(text) {
  const out = [];
  for (const sentence of text.split(/(?<=[.!?])\s+(?=[A-Z“"])/)) {
    if (sentence.length > 600) continue;
    PLAIN.lastIndex = 0;
    let m;
    while ((m = PLAIN.exec(sentence))) {
      let f = m[1].trim().replace(/[\s.,;:]+$/, '');
      // stop at the first ordinary word: "E = mc² for rest energy" -> "E = mc²"
      const cut = f.split(/\s+/);
      let end = cut.length;
      for (let i = 1; i < cut.length; i++) {
        if (/^(?:[a-z]{3,}|at|in|of|is|as|to|by|on|or|an|if|so|we|it|be)$/.test(cut[i]) && !FUNCS.test(cut[i])) { end = i; break; }
      }
      f = cut.slice(0, end).join(' ').replace(/[\s.,;:(]+$/, '');
      const [lhs, rhs] = f.split(/\s?(?:=|≈|∝)\s?/);
      if (!rhs) continue;
      if (/^[a-z]{3,}$/.test(lhs)) continue;                 // "age = 5": an ordinary word
      if (!/[A-Za-zΑ-Ωα-ωπ]/.test(rhs)) continue;            // "x = 5": only a number
      const toks = rhs.trim().split(/\s+/);
      if (toks.some((t) => t.length > 6 && /^[A-Za-z]+$/.test(t))) continue;   // words, not symbols
      const mathy = /[+\-−*/×·^²³⁴√]/.test(rhs) || /[A-Za-z][0-9]|[a-z][A-Z]|[A-Z]{2}/.test(rhs) || toks.length >= 2;
      if (!mathy) continue;
      f = f.replace(/\*/g, '·').replace(/\^\(?([0-9n]+)\)?/g, (x, a) => script(a, SUP, '^'));
      out.push({ f: pretty(f), c: sentence.trim().slice(0, 240) });
    }
  }
  return out;
}

function findMath(html) {
  const out = [];
  const seen = new Set();
  const add = (raw, ctx, isTex) => {
    if (out.length >= MAX_MATH) return;
    const f = isTex ? pretty(raw) : raw.replace(/\s+/g, ' ').trim();
    const key = f.replace(/\s+/g, '');
    if (!goodFormula(f) || seen.has(key)) return;
    seen.add(key);
    out.push({ f, c: ctx || '' });
  };
  let m;
  // MathML
  const reM = /<(?:\w+:)?math\b[\s\S]*?<\/(?:\w+:)?math>/gi;
  while ((m = reM.exec(html))) add(fromMathMl(m[0]), contextBefore(html, m.index), true);
  // MathJax / KaTeX script blocks and KaTeX annotations
  const reS = /<script[^>]*type=["']math\/tex[^"']*["'][^>]*>([\s\S]*?)<\/script>/gi;
  while ((m = reS.exec(html))) add(H.decode(m[1]), contextBefore(html, m.index), true);
  // formula pictures that carry their text (Wikipedia, journals)
  const reI = /<img\b[^>]*>/gi;
  while ((m = reI.exec(html))) {
    const tag = m[0];
    const alt = /\balt=["']([^"']{3,300})["']/i.exec(tag);
    if (!alt) continue;
    const a = H.decode(alt[1]);
    if (/class=["'][^"']*(math|latex|tex|equation|formula)/i.test(tag) || /\\(frac|displaystyle|sqrt|alpha|lambda|cdot|times)|[\^_]\{/.test(a)) {
      add(a, contextBefore(html, m.index), true);
    }
  }
  // the visible text: \( … \), \[ … \], $$ … $$, $ … $, and plain "E = mc²"
  const body = html.replace(/<script[\s\S]*?<\/script>|<style[\s\S]*?<\/style>|<(?:\w+:)?math\b[\s\S]*?<\/(?:\w+:)?math>/gi, ' ');
  const paras = [];
  const reP = /<(p|li|figcaption|blockquote|h[2-4])\b[^>]*>([\s\S]*?)<\/\1>/gi;
  while ((m = reP.exec(body))) paras.push(H.text(m[2]).replace(/\s+/g, ' ').trim());
  const text = paras.length ? paras.join('\n') : H.text(body);
  const reT = /\\\(([\s\S]{2,200}?)\\\)|\\\[([\s\S]{2,300}?)\\\]|\$\$([\s\S]{2,300}?)\$\$|(?<![\w$])\$([^$\n]{2,150}?)\$(?![\w$])/g;
  while ((m = reT.exec(text))) {
    const t = m[1] || m[2] || m[3] || m[4];
    if (m[4] && !/[\\^_=]/.test(t)) continue;      // "$5 and $10" are prices
    const start = text.lastIndexOf('\n', m.index) + 1;
    add(t, text.substring(start, Math.min(text.length, m.index + m[0].length + 60)).replace(/\s+/g, ' ').slice(0, 240), true);
  }
  for (const p of plainFormulas(text)) add(p.f, p.c, false);
  return out;
}

// ------------------------------------------------------------------ pictures

const BAD_PIC = /logo|icon|favicon|sprite|avatar|author|byline|profile|placeholder|blank|spacer|pixel|tracking|badge|button|banner|advert|\/ads?\/|doubleclick|gravatar|emoji|loader|loading|default[-_]?image|no[-_]?image|1x1|share|social|whatsapp|facebook|twitter|subscribe|app[-_]?store|google[-_]?play|newsletter|promo|thumb[-_]?small/i;

function absUrl(u, base) {
  u = H.decode(String(u || '').trim());
  if (!u || /^data:/i.test(u)) return '';
  try { return new URL(u, base).toString(); } catch (e) { return ''; }
}

/** The biggest picture named in src / data-src / srcset. */
function imgSrc(tag) {
  const set = /\b(?:data-)?srcset=["']([^"']+)["']/i.exec(tag);
  if (set) {
    let best = '', bw = -1;
    for (const part of set[1].split(',')) {
      const [u, w] = part.trim().split(/\s+/);
      const n = parseFloat(w) || 1;
      if (u && n > bw && n <= 1600) { bw = n; best = u; }
    }
    if (best) return best;
  }
  for (const a of ['data-src', 'data-lazy-src', 'data-original', 'data-hi-res-src', 'src']) {
    const m = new RegExp('\\b' + a + '=["\']([^"\']+)["\']', 'i').exec(tag);
    if (m && !/^data:/i.test(m[1])) return m[1];
  }
  return '';
}

function tooSmall(tag) {
  const w = /\bwidth=["']?(\d+)/i.exec(tag);
  const h = /\bheight=["']?(\d+)/i.exec(tag);
  return (w && +w[1] < 200) || (h && +h[1] < 120);
}

function picKey(u) {
  return u.replace(/[?#].*$/, '').replace(/[-_](\d{2,4}x\d{2,4}|w\d{2,4}|\d{3,4})(?=\.\w+$)/i, '').toLowerCase()
    .replace(/^.*\//, '');
}

function findPics(html, base) {
  const out = [];
  const seen = new Set();
  const add = (u, cap) => {
    const url = absUrl(u, base);
    if (!url || !/^https?:/i.test(url) || BAD_PIC.test(url) || /\.(svg|gif)(\?|$)/i.test(url) || out.length >= MAX_PICS) return;
    const k = picKey(url);
    if (seen.has(k)) return;
    seen.add(k);
    out.push({ u: url, c: H.decode(cap || '').replace(/\s+/g, ' ').trim().slice(0, 300) });
  };
  const meta = (p) => {
    const m = new RegExp('<meta[^>]+(?:property|name)=["\']' + p + '["\'][^>]*>', 'i').exec(html);
    if (!m) return '';
    const c = /content=["']([^"']+)["']/i.exec(m[0]);
    return c ? c[1] : '';
  };
  // 1. the main picture the newspaper chose for this story
  const main = meta('og:image') || meta('twitter:image') || meta('twitter:image:src');
  const mainCap = meta('og:image:alt') || meta('twitter:image:alt');
  // 2. the photos inside the article, with their captions
  let body = (/<article\b[\s\S]*?<\/article>/i.exec(html) || [html])[0];
  // side boxes (related stories, trending, promotions) are not part of the story
  body = body.replace(/<(aside|nav|footer|header|form)\b[\s\S]*?<\/\1>/gi, ' ');
  const figs = [];
  let m;
  const reF = /<figure\b[\s\S]*?<\/figure>/gi;
  while ((m = reF.exec(body))) {
    const around = body.substring(Math.max(0, m.index - 500), m.index);
    if (/(class|id)=["'][^"']*(related|recommend|sidebar|promo|widget|trending|also-?read|more-?stories|newsletter|subscribe|magazine|advert|sponsor|\bads?\b|outbrain|taboola)/i.test(around)) continue;
    const img = /<img\b[^>]*>/i.exec(m[0]);
    if (!img || tooSmall(img[0])) continue;
    const cap = /<figcaption\b[^>]*>([\s\S]*?)<\/figcaption>/i.exec(m[0]);
    const alt = /\balt=["']([^"']*)["']/i.exec(img[0]);
    figs.push({ u: imgSrc(img[0]), c: cap ? H.text(cap[1]) : alt ? alt[1] : '' });
  }
  if (!figs.length) {
    // pages without <figure>: big pictures with a real description, inside the article
    const reI = /<img\b[^>]*>/gi;
    while ((m = reI.exec(body)) && figs.length < MAX_PICS) {
      const alt = /\balt=["']([^"']{12,})["']/i.exec(m[0]);
      if (!alt || tooSmall(m[0])) continue;
      figs.push({ u: imgSrc(m[0]), c: alt[1] });
    }
  }
  if (main) {
    const same = figs.find((f) => picKey(absUrl(f.u, base)) === picKey(absUrl(main, base)));
    add(main, (same && same.c) || mainCap);
  }
  for (const f of figs) add(f.u, f.c);
  return out;
}

// ------------------------------------------------------------------ only real photos of this story

/** Adverts, magazine covers, promotions: never shown. */
const NOT_NEWS = /magazine|cover\s*(story|page|image)?\b|front\s*page|subscribe|subscription|e-?paper|print edition|(this|latest|current) (week'?s )?issue|advertis|sponsored|promoted|partner content|also read|read more|related|recommended|trending|download (the |our )?app|newsletter|follow us|join (our|us)|whatsapp channel|logo|poster|banner|teaser|trailer|book cover|album/i;
/** Not a real photo: drawings, renders, AI-made pictures, stock "representational" images. */
const NOT_PHOTO = /\bai[- ]?(generated|created|made|image|art|illustration)|generated (by|with|using) ai|created (by|with|using) (ai|artificial)|artificial intelligence[- ]generated|midjourney|dall[- ·]?e|stable diffusion|firefly|imagen\b|gemini[- ]generated|chatgpt[- ]generated|illustrat|artist'?s (impression|concept|rendering|depiction)|artistic (impression|rendering)|\brender(ing|ed)?\b|\bcgi\b|computer[- ]generated|\bgraphic(s)?\b|infographic|animation|cartoon|caricature|representational|representative (image|picture|photo)|for representation|image for representation|stock (image|photo)|shutterstock|istock|canva|freepik|vecteezy|depositphotos|dreamstime|123rf|adobe stock|pixabay|unsplash|pexels/i;
const BAD_URL = /cover|magazine|promo|banner|poster|advert|sponsor|subscribe|illustrat|render|ai[-_]?gen|midjourney|dall-?e|shutterstock|istock|freepik|vecteezy|dreamstime|123rf|stock[-_]?(image|photo)/i;

const STOP = new Set(('this that with from have were their about after there which would could when where what into over under than then them they been more most also said says will year years first last ' +
  'photo photos image images picture file credit pti reuters agency press handout getty afp ' +
  'while during people other some such these those very just only being before between ').split(/\s+/));
const roots = (s) => new Set((String(s).toLowerCase().match(/[a-z]{4,}/g) || []).filter((w) => !STOP.has(w)).map((w) => w.slice(0, 5)));

/**
 * Keeps only real photos that belong to this story. The main picture the newspaper chose (the first) needs
 * only to pass the "not an advert / not a real photo" checks; every other picture also needs a caption that
 * shares a real word with the headline or the story.
 */
function keepPics(pics, title, story) {
  const about = roots(title + ' ' + story);
  const out = [];
  pics.forEach(([u, c], i) => {
    const cap = String(c || '');
    if (NOT_NEWS.test(cap) || NOT_PHOTO.test(cap) || BAD_URL.test(u.replace(/^https?:\/\/[^/]+/, ''))) return;
    if (i > 0) {
      if (!cap.trim()) return;
      let shared = 0;
      for (const w of roots(cap)) if (about.has(w)) shared++;
      if (!shared) return;
    }
    out.push([u, cap]);
  });
  return out;
}

/** AI-made pictures often say so inside the file (IPTC / C2PA "made by an AI" labels). */
function aiMade(buf) {
  const s = Buffer.from(buf).subarray(0, 512 * 1024).toString('latin1');
  return /trainedAlgorithmicMedia|compositeWithTrainedAlgorithmicMedia|algorithmicMedia|c2pa\.ai_generat|"ai_generated"|Generated by AI|DALL[-·]?E|Midjourney|Stable Diffusion|Adobe Firefly|OpenAI/i.test(s);
}

/** Stored the same way as on the phone: "a\tb" per line; "-" = looked, found nothing; "" = not looked yet. */
const NONE = '-';
function join(items) {
  if (!items.length) return NONE;
  const flat = (s) => String(s || '').replace(/[\t\n]/g, ' ').trim();
  return items.map(([a, b]) => flat(a) + '\t' + flat(b)).join('\n');
}
function split(s) {
  if (!s || s === NONE) return [];
  return String(s).split('\n').filter((l) => l.trim()).map((l) => {
    const t = l.indexOf('\t');
    return t < 0 ? [l, ''] : [l.slice(0, t), l.slice(t + 1)];
  });
}

/** Both at once from one page. */
function find(html, base) {
  if (!html) return { math: [], pics: [] };
  let math = [], pics = [];
  try { math = findMath(html); } catch (e) { math = []; }
  try { pics = findPics(html, base); } catch (e) { pics = []; }
  return { math, pics };
}

module.exports = { find, findMath, findPics, pretty, picKey, join, split, NONE, keepPics, aiMade };
