'use strict';
/** Reads RSS 2.0 and Atom feeds with simple patterns (news feeds often have small XML mistakes). */
const H = require('./html');

function esc(s) { return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'); }

function tag(block, name) {
  const re = new RegExp('<' + esc(name) + '(\\s[^>]*)?>([\\s\\S]*?)</' + esc(name) + '>', 'i');
  const m = re.exec(block);
  return m ? m[2] : '';
}

function body(raw) {
  if (!raw) return '';
  const t = raw.trim();
  if (t.startsWith('<![CDATA[')) return H.uncdata(t);
  return H.decode(t);
}

function cleanTitle(raw) {
  return H.text(H.decode(H.uncdata(raw)));
}

function parseDate(s) {
  if (!s) return 0;
  s = s.replace(/\s+/g, ' ').trim();
  let t = Date.parse(s);
  if (isNaN(t)) t = Date.parse(s.replace(/ ([A-Z]{3,4})$/, ' GMT'));
  return isNaN(t) ? 0 : t;
}

function parse(xml) {
  const out = [];
  if (!xml) return out;
  let blocks = [...xml.matchAll(/<item\b[^>]*>([\s\S]*?)<\/item>/gi)];
  let atom = false;
  if (!blocks.length) {
    blocks = [...xml.matchAll(/<entry\b[^>]*>([\s\S]*?)<\/entry>/gi)];
    atom = true;
  }
  for (const m of blocks) {
    const b = m[1];
    const e = { title: cleanTitle(tag(b, 'title')), link: '', desc: '', content: '', source: '', time: 0 };
    if (atom) {
      for (const lm of b.matchAll(/<link\b([^>]*)\/?>/gi)) {
        const h = /href\s*=\s*["']([^"']+)["']/i.exec(lm[1]);
        if (!h) continue;
        const r = /rel\s*=\s*["']([^"']+)["']/i.exec(lm[1]);
        const rel = r ? r[1] : 'alternate';
        if (rel === 'alternate' || !e.link) e.link = H.decode(h[1]).trim();
      }
      e.desc = body(tag(b, 'summary'));
      e.content = body(tag(b, 'content'));
    } else {
      e.link = H.decode(H.uncdata(tag(b, 'link'))).trim();
      if (!e.link) {
        const g = H.decode(H.uncdata(tag(b, 'guid'))).trim();
        if (g.startsWith('http')) e.link = g;
      }
      e.desc = body(tag(b, 'description'));
      e.content = body(tag(b, 'content:encoded'));
    }
    e.source = H.text(H.uncdata(tag(b, 'source')));
    let d = tag(b, 'pubDate') || tag(b, 'published') || tag(b, 'updated') || tag(b, 'dc:date');
    e.time = parseDate(H.uncdata(d).trim());
    if (e.title && e.link.startsWith('http')) out.push(e);
  }
  return out;
}

module.exports = { parse, tag, parseDate };
