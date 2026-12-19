'use strict';
/** Downloads pages and feeds, and finds the newspaper's own link behind Google News links. */
const H = require('./html');

const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';

async function get(url, maxBytes = 3 << 20) {
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), 25000);
  try {
    const headers = {
      'User-Agent': UA,
      Accept: 'text/html,application/xhtml+xml,application/xml,application/rss+xml;q=0.9,*/*;q=0.8',
      'Accept-Language': 'en-IN,en;q=0.9',
    };
    if (url.includes('google.com')) headers.Cookie = 'CONSENT=YES+cb; SOCS=CAI';
    const res = await fetch(url, { headers, redirect: 'follow', signal: ctl.signal });
    if (!res.ok) throw new Error('HTTP ' + res.status);
    const buf = Buffer.from(await res.arrayBuffer()).subarray(0, maxBytes);
    return { url: res.url || url, text: decode(buf, res.headers.get('content-type')) };
  } finally {
    clearTimeout(timer);
  }
}

async function postForm(url, body) {
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), 20000);
  try {
    const res = await fetch(url, {
      method: 'POST',
      headers: { 'User-Agent': UA, 'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8', Cookie: 'CONSENT=YES+cb; SOCS=CAI' },
      body,
      signal: ctl.signal,
    });
    if (!res.ok) throw new Error('HTTP ' + res.status);
    return await res.text();
  } finally {
    clearTimeout(timer);
  }
}

function decode(buf, contentType) {
  let cs = null;
  const m = /charset=["']?([\w-]+)/i.exec(contentType || '');
  if (m) cs = m[1];
  if (!cs) {
    const head = buf.subarray(0, 3000).toString('latin1');
    const mm = /<meta[^>]+charset=["']?([\w-]+)|<\?xml[^>]+encoding=["']([\w-]+)/i.exec(head);
    if (mm) cs = mm[1] || mm[2];
  }
  try {
    return new TextDecoder(cs || 'utf-8').decode(buf);
  } catch (e) {
    return new TextDecoder('utf-8').decode(buf);
  }
}

const isGoogleNews = (link) => !!link && link.includes('news.google.com/') && link.includes('/articles/');

function parseBatch(resp) {
  if (!resp) return null;
  const m = /garturlres\\+",\\+"(.+?)\\+"/.exec(resp);
  if (!m) return null;
  const u = H.unescapeJson(m[1]);
  return u.startsWith('http') ? u : null;
}

async function resolveGoogleNews(link) {
  const im = /\/articles\/([A-Za-z0-9_-]+)/.exec(link);
  if (!im) return null;
  const id = im[1];
  try {
    const s = Buffer.from(id.replace(/-/g, '+').replace(/_/g, '/'), 'base64').toString('latin1');
    if (!s.includes('AU_yqL')) {
      const h = s.indexOf('http');
      if (h >= 0) {
        let e = h;
        while (e < s.length && s.charCodeAt(e) > 0x20 && s.charCodeAt(e) < 0x7f) e++;
        const u = s.slice(h, e);
        if (u.length > 12) return u;
      }
    }
  } catch (e) { /* new style */ }
  try {
    const p = await get('https://news.google.com/rss/articles/' + id + '?hl=en-IN&gl=IN&ceid=IN:en', 1 << 20);
    if (!p.url.includes('google.com')) return p.url;
    const sg = /data-n-a-sg="([^"]+)"/.exec(p.text);
    const ts = /data-n-a-ts="([^"]+)"/.exec(p.text);
    if (!sg || !ts) return null;
    const inner = JSON.stringify(['garturlreq', [['X', 'X', ['X', 'X'], null, null, 1, 1, 'IN:en', null, 1, null, null, null, null, null, 0, 1],
      'X', 'X', 1, [1, 1, 1], 1, 1, null, 0, 0, null, 0], id, Number(ts[1]), sg[1]]);
    const req = JSON.stringify([[['Fbv4je', inner, null, 'generic']]]);
    const resp = await postForm('https://news.google.com/_/DotsSplashUi/data/batchexecute', 'f.req=' + encodeURIComponent(req));
    return parseBatch(resp);
  } catch (e) {
    return null;
  }
}

module.exports = { get, postForm, isGoogleNews, resolveGoogleNews, parseBatch };
