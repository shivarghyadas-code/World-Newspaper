'use strict';
/** Small HTML/XML text helpers. */

const NAMED = {
  amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ', rsquo: '’', lsquo: '‘', rdquo: '”',
  ldquo: '“', ndash: '–', mdash: '—', hellip: '…', deg: '°', bull: '•', middot: '·',
  times: '×', copy: '©', reg: '®', trade: '™', euro: '€', pound: '£', rupee: '₹',
  plusmn: '±', micro: 'µ', sup2: '²', sup3: '³', frac12: '½', frac14: '¼', eacute: 'é',
  aacute: 'á', uuml: 'ü', ouml: 'ö', auml: 'ä', shy: '', zwj: '', zwnj: '', thinsp: ' ', ensp: ' ',
  emsp: ' ', laquo: '«', raquo: '»', prime: '′', Prime: '″', alpha: 'α', beta: 'β',
  gamma: 'γ', mu: 'μ', pi: 'π', lambda: 'λ', Omega: 'Ω', minus: '−',
};

function decode(s) {
  if (!s) return '';
  if (s.indexOf('&') < 0) return s;
  return s.replace(/&(#[xX][0-9a-fA-F]{1,6}|#[0-9]{1,7}|[a-zA-Z][a-zA-Z0-9]{1,8});/g, (m, g) => {
    try {
      if (g[0] === '#') {
        const cp = g[1] === 'x' || g[1] === 'X' ? parseInt(g.slice(2), 16) : parseInt(g.slice(1), 10);
        return String.fromCodePoint(cp);
      }
      return Object.prototype.hasOwnProperty.call(NAMED, g) ? NAMED[g] : m;
    } catch (e) { return m; }
  });
}

function uncdata(s) {
  if (!s) return '';
  return s.indexOf('<![CDATA[') < 0 ? s : s.replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, '$1');
}

const SPACES = /[ \t\x0B\f\r    ]+/g;

function text(html) {
  if (!html) return '';
  let s = html.replace(/<\s*(br|\/p|\/div|\/li|\/h[1-6])\b[^>]*>/gi, ' ');
  s = s.replace(/<[^>]*>/g, ' ');
  s = decode(s).replace(/\n/g, ' ');
  return s.replace(SPACES, ' ').trim();
}

function clean(s) {
  return s ? s.replace(/\n/g, ' ').replace(SPACES, ' ').trim() : '';
}

function unescapeJson(s) {
  if (!s) return '';
  let r = s.replace(/\\+u([0-9a-fA-F]{4})/g, (m, h) => String.fromCharCode(parseInt(h, 16)));
  r = r.split('\\\\/').join('/').split('\\/').join('/');
  r = r.split('\\\\"').join('"').split('\\"').join('"');
  r = r.split('\\n').join(' ').split('\\r').join(' ').split('\\t').join(' ');
  r = r.split('\\\\').join('\\');
  return r;
}

module.exports = { decode, uncdata, text, clean, unescapeJson };
