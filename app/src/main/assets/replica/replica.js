'use strict';
/*
 * Replica newspaper: the app reads a newspaper's own website in a hidden built-in browser (all its sections, every
 * article with its photo) and sets it as a printed newspaper: masthead, front page, a page per section, four columns,
 * headlines, photos and "continued on page N". The pages are drawn sharp (2400 × 3712, like a PDF page) so the print
 * stays clear when a page is enlarged.
 *
 * The same file runs on the Samsung Tab (in a hidden WebView) and on the Windows PC (in a hidden window). The host
 * gives it the internet and keeps the pages:
 *   host.get(url) -> text ("" when it fails)          host.image(url) -> data: address ("" when it fails)
 *   host.page(num, section, dataUrl)                   host.progress(text, percent)
 *   host.done(ok, message)
 * Only what the newspaper's website shows for free is used.
 */
(function () {
  const W = 2400, H = 3712;
  const K = W / 1625;                                 // sizes below are for a 1625-wide page
  const M = Math.round(70 * K);                       // page margin
  const COLS = 4, GUT = Math.round(30 * K);
  const COLW = Math.floor((W - 2 * M - (COLS - 1) * GUT) / COLS);
  const BODY = Math.round(26 * K), LEAD = Math.round(26 * K * 1.32);
  const SERIF = 'Georgia, "Times New Roman", "Noto Serif", serif';
  const SANS = '"Segoe UI", Roboto, "Noto Sans", Arial, sans-serif';
  const PAPER = '#FBF8F1', INK = '#161616', SUB = '#55504A', RULE = '#1E1E1E';

  // ---------------------------------------------------------------- reading the website
  const xml = (t) => new DOMParser().parseFromString(t, 'text/xml');
  const htmlDoc = (t) => new DOMParser().parseFromString(t, 'text/html');
  const clean = (s) => String(s || '').replace(/\s+/g, ' ').trim();
  const strip = (h) => clean(htmlDoc('<body>' + (h || '') + '</body>').body.textContent);
  const JUNK = /(also read|read also|read more|click here|subscribe|newsletter|sign up|sign in|log ?in|follow us|download the|our app|whatsapp|telegram channel|advertisement|sponsored|all rights reserved|cookies?|privacy policy|terms of (?:use|service)|first published|updated on|published on|last updated|image credit|photo credit|getty images|share this|recommended for you|you may also like|trending)/i;

  function items(text) {
    const d = xml(text);
    let nodes = [...d.getElementsByTagName('item')];
    if (!nodes.length) nodes = [...d.getElementsByTagName('entry')];
    return nodes.map((n) => {
      const g = (tag) => { const e = n.getElementsByTagName(tag)[0]; return e ? e.textContent : ''; };
      let link = g('link');
      if (!link) { const l = n.getElementsByTagName('link')[0]; if (l) link = l.getAttribute('href') || ''; }
      let img = '';
      for (const tag of ['media:content', 'media:thumbnail', 'enclosure']) {
        const e = n.getElementsByTagName(tag)[0];
        if (e && e.getAttribute('url') && !/\.(mp3|mp4)(\?|$)/i.test(e.getAttribute('url'))) { img = e.getAttribute('url'); break; }
      }
      const date = Date.parse(g('pubDate') || g('published') || g('updated') || g('dc:date')) || 0;
      const full = g('content:encoded') || g('content');
      return { title: strip(g('title')), link: clean(link), desc: strip(g('description') || g('summary')), img, time: date, full };
    }).filter((x) => x.title && x.link);
  }

  function article(text, base) {
    const d = htmlDoc(text);
    const meta = (p) => { const e = d.querySelector('meta[property="' + p + '"],meta[name="' + p + '"]'); return e ? e.getAttribute('content') || '' : ''; };
    let img = meta('og:image') || meta('twitter:image');
    if (img) { try { img = new URL(img, base).href; } catch (e) { img = ''; } }
    const caption = clean(meta('og:image:alt'));
    // A) the paper's own copy of the text (JSON-LD articleBody)
    let ld = '';
    for (const s of d.querySelectorAll('script[type="application/ld+json"]')) {
      const m = s.textContent.match(/"articleBody"\s*:\s*"((?:[^"\\]|\\.){200,})"/);
      if (m) { try { const b = JSON.parse('"' + m[1] + '"'); if (b.length > ld.length) ld = b; } catch (e) { /* ignore */ } }
    }
    // B) the paragraphs readers see, inside <article> when there is one
    d.querySelectorAll('script,style,noscript,aside,nav,footer,header,figure,form,iframe').forEach((e) => e.remove());
    const scope = d.querySelector('article') || d.querySelector('[itemprop="articleBody"]') || d.querySelector('main') || d.body;
    const vis = [];
    for (const p of scope.querySelectorAll('p')) {
      const t = clean(p.textContent);
      if (t.length < 50 || t.split(' ').length < 8) continue;
      if (t.length < 200 && JUNK.test(t)) continue;
      if (!vis.includes(t)) vis.push(t);
    }
    let paras = vis;
    const lv = vis.join(' ').length;
    if (ld.length > 400 && lv < ld.length * 0.6) paras = ld.split(/\n+|(?<=[.!?”"])\s{2,}/).map(clean).filter((x) => x.length > 30 && !(x.length < 200 && JUNK.test(x)));
    let total = 0;
    const out = [];
    for (const p of paras) { if (total > 9000) break; out.push(p); total += p.length; }
    return { paras: out, img, caption };
  }

  async function pool(list, n, fn) {
    let i = 0;
    const run = async () => { while (i < list.length) { const k = i++; await fn(list[k], k); } };
    await Promise.all(Array.from({ length: n }, run));
  }

  // ---------------------------------------------------------------- setting the type
  let cv, ctx;
  function newPage() {
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.fillStyle = PAPER;
    ctx.fillRect(0, 0, W, H);
    ctx.textBaseline = 'alphabetic';
  }
  const font = (px, bold, fam, italic) => (italic ? 'italic ' : '') + (bold ? '700 ' : '400 ') + Math.round(px) + 'px ' + (fam || SERIF);
  function rule(x, y, w, thick) { ctx.fillStyle = RULE; ctx.fillRect(x, y, w, Math.max(1, Math.round(thick * K))); }

  /** Breaks text into lines that fit the width (words are never cut). */
  function lines(text, width) {
    const out = [];
    for (const para of String(text).split('\n')) {
      const words = para.split(' ').filter(Boolean);
      let cur = '';
      for (const w of words) {
        const t = cur ? cur + ' ' + w : w;
        if (ctx.measureText(t).width <= width || !cur) cur = t;
        else { out.push({ t: cur, end: false }); cur = w; }
      }
      if (cur) out.push({ t: cur, end: true });          // last line of a paragraph: not stretched
    }
    return out;
  }
  /** Draws one line, spread to the full width like newspaper print (except a paragraph's last line). */
  function justify(l, x, y, width) {
    const words = l.t.split(' ');
    if (l.end || words.length < 2) { ctx.fillText(l.t, x, y); return; }
    const natural = words.reduce((s, w) => s + ctx.measureText(w).width, 0);
    const gap = (width - natural) / (words.length - 1);
    if (gap > ctx.measureText(' ').width * 3.2) { ctx.fillText(l.t, x, y); return; }
    let cx = x;
    for (const w of words) { ctx.fillText(w, cx, y); cx += ctx.measureText(w).width + gap; }
  }

  /** Draws a picture cropped to fill a box. */
  function picture(img, x, y, w, h) {
    const ar = img.width / img.height, br = w / h;
    let sw = img.width, sh = img.height, sx = 0, sy = 0;
    if (ar > br) { sw = img.height * br; sx = (img.width - sw) / 2; } else { sh = img.width / br; sy = (img.height - sh) / 2; }
    ctx.drawImage(img, sx, sy, sw, sh, x, y, w, h);
  }
  function loadImg(src) {
    return new Promise((res) => { if (!src) return res(null); const i = new Image(); i.onload = () => res(i.width > 80 ? i : null); i.onerror = () => res(null); i.src = src; });
  }

  // ---------------------------------------------------------------- one page: four columns, stories placed top to bottom
  class Page {
    constructor(num, section) {
      this.num = num;
      this.section = section;
      this.top = M;
      this.cols = Array(COLS).fill(M);
      newPage();
    }
    colX(c) { return M + c * (COLW + GUT); }
    spanW(s) { return s * COLW + (s - 1) * GUT; }
    /** The best place for a story s columns wide: the group of columns that is free highest up. */
    slot(s) {
      let best = null;
      for (let c = 0; c + s <= COLS; c++) {
        const y = Math.max(...this.cols.slice(c, c + s));
        if (!best || y < best.y - 2) best = { c, y };
      }
      return best;
    }
    bottom() { return H - M - Math.round(40 * K); }
  }

  function runningHead(pg, paper, day) {
    ctx.fillStyle = SUB;
    ctx.font = font(22 * K, true, SANS);
    ctx.textAlign = 'left';
    ctx.fillText(paper.name.toUpperCase(), M, M + 22 * K);
    ctx.textAlign = 'center';
    ctx.fillStyle = INK;
    ctx.font = font(30 * K, true, SANS);
    ctx.fillText(pg.section.toUpperCase(), W / 2, M + 24 * K);
    ctx.textAlign = 'right';
    ctx.fillStyle = SUB;
    ctx.font = font(22 * K, false, SANS);
    ctx.fillText(prettyDay(day).toUpperCase(), W - M, M + 22 * K);
    ctx.textAlign = 'left';
    rule(M, M + 40 * K, W - 2 * M, 3);
    pg.cols = pg.cols.map(() => M + 62 * K);
  }
  function folio(pg, paper) {
    rule(M, H - M - 20 * K, W - 2 * M, 1);
    ctx.fillStyle = SUB;
    ctx.font = font(22 * K, false, SANS);
    ctx.textAlign = 'center';
    ctx.fillText(String(pg.num) + '   \u2022   ' + paper.name + '   \u2022   replica edition', W / 2, H - M + 10 * K);
    ctx.textAlign = 'left';
  }
  function prettyDay(day) {
    return new Date(day + 'T12:00:00').toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  }

  /**
   * Sets a story into the page: headline across s columns, the photo, then the text flowed down the columns.
   * Returns the text that did not fit ("" when all of it fitted), or null when not even the start fitted.
   */
  function setStory(pg, st, s, opts) {
    const at = pg.slot(s);
    if (!at) return null;
    const x = pg.colX(at.c), w = pg.spanW(s);
    let y = at.y;
    const hsize = (opts.big ? 70 : s >= 3 ? 56 : s === 2 ? 44 : 34) * K;
    ctx.font = font(hsize, true);
    const hl = lines(opts.title || st.title, w).slice(0, opts.big ? 4 : 5);
    const photoH = st.pic && opts.photo ? Math.round(w * (s === 1 ? 0.72 : s >= 4 ? 0.44 : s === 3 ? 0.5 : 0.58)) : 0;
    const need = hl.length * hsize * 1.12 + 14 * K + photoH + (photoH ? 60 * K : 0) + LEAD * 6;
    if (y + need > pg.bottom()) return null;
    // kicker (the section) above the headline
    if (opts.kicker) {
      ctx.font = font(21 * K, true, SANS);
      ctx.fillStyle = opts.color;
      y += 22 * K;
      ctx.fillText(opts.kicker.toUpperCase(), x, y);
      y += 10 * K;
    }
    ctx.fillStyle = INK;
    ctx.font = font(hsize, true);
    for (const l of hl) { y += hsize * 1.08; ctx.fillText(l.t, x, y); }
    y += 18 * K;
    if (photoH) {
      picture(st.pic, x, y, w, photoH);
      y += photoH + 8 * K;
      if (st.caption) {
        ctx.font = font(19 * K, false, SERIF, true);
        ctx.fillStyle = SUB;
        const cl = lines(st.caption, w).slice(0, 2);
        for (const l of cl) { y += 23 * K; ctx.fillText(l.t, x, y); }
      }
      y += 16 * K;
    }
    // the text, flowed down the s columns, balanced
    ctx.font = font(BODY, false);
    ctx.fillStyle = INK;
    const text = opts.text != null ? opts.text : st.paras.join('\n');
    const all = lines(text, COLW);
    const room = Math.floor((pg.bottom() - y) / LEAD);
    let per = Math.ceil(all.length / s);
    if (opts.maxLines) per = Math.min(per, opts.maxLines);
    per = Math.min(per, room);
    let used = 0;
    for (let c = 0; c < s; c++) {
      const cx = pg.colX(at.c + c);
      let ly = y;
      for (let i = 0; i < per && used < all.length; i++) {
        ly += LEAD;
        justify(all[used], cx, ly - LEAD * 0.28, COLW);
        used++;
      }
    }
    let end = y + per * LEAD;
    let rest = '';
    if (used < all.length) rest = all.slice(used).map((l) => l.t + (l.end ? '\n' : ' ')).join('').trim();
    if (rest && opts.jump) {
      ctx.font = font(20 * K, true, SANS, true);
      ctx.fillStyle = opts.color;
      end += 30 * K;
      ctx.fillText(opts.jump, pg.colX(at.c + s - 1), end);
    }
    end += 34 * K;
    for (let c = at.c; c < at.c + s; c++) pg.cols[c] = end;
    // a thin rule under the story, so stories stand apart
    if (end < pg.bottom() - 40 * K) { ctx.fillStyle = '#B9B2A6'; ctx.fillRect(x, end - 18 * K, w, Math.max(1, 1.5 * K)); }
    return rest;
  }

  // ---------------------------------------------------------------- the whole paper
  async function build(paper, day, host) {
    cv = document.createElement('canvas');
    cv.width = W; cv.height = H;
    ctx = cv.getContext('2d');
    const say = (t, p) => { try { host.progress(t, Math.round(p)); } catch (e) { /* ignore */ } };
    const since = Date.now() - 36 * 3600 * 1000;

    // 1. every section of the paper
    const sections = [];
    const seen = new Set();
    // every section's feed at the same time (much faster than one after another)
    say('Opening ' + paper.short + '\u2026', 3);
    let opened = 0;
    const feeds = await Promise.all(paper.sections.map(async ([name, url]) => {
      const t = await host.get(url);
      opened++;
      say('Opening ' + paper.short + ' \u2022 ' + opened + ' of ' + paper.sections.length + ' sections', 3 + 15 * opened / Math.max(1, paper.sections.length));
      return { name, list: t ? items(t) : [] };
    }));
    for (const f of feeds) {
      const fresh = f.list.filter((x) => !x.time || x.time >= since).filter((x) => { const k = x.title.toLowerCase(); if (seen.has(k)) return false; seen.add(k); return true; });
      if (fresh.length) sections.push({ name: f.name, stories: fresh.slice(0, 5) });
    }
    if (!sections.length) {
      // a paper without feeds of its own: everything it published today
      say('Opening ' + paper.short + '\u2026', 15);
      const q = 'https://news.google.com/rss/search?q=' + encodeURIComponent('site:' + paper.domain + ' when:1d') + '&hl=en-IN&gl=IN&ceid=IN:en';
      const t = await host.get(q);
      const list = t ? items(t).map((x) => ({ ...x, title: x.title.replace(/\s+-\s+[^-]{2,60}$/, '') })) : [];
      if (list.length) sections.push({ name: 'News', stories: list.slice(0, 24) });
    }
    const all = sections.flatMap((s) => s.stories);
    if (!all.length) { host.done(false, 'Could not open ' + paper.name + ' just now. Check the internet and try again.'); return; }

    // 2. every article, with its photo
    let done = 0;
    if (all.length > 36) all.length = 36;
    await pool(all, 8, async (st) => {
      const real = st.link;
      // a feed that carries the whole article: no need to open its page
      let a = st.full && strip(st.full).length > 900 ? article('<article>' + st.full + '</article>', real) : null;
      if (!a || a.paras.join(' ').length < 600) {
        const page = await host.get(real);
        a = page ? article(page, real) : { paras: [], img: '', caption: '' };
      }
      st.paras = a.paras.length ? a.paras : (st.desc ? [st.desc] : []);
      st.free = a.paras.join(' ').length >= 500;
      st.caption = a.caption;
      const src = a.img || st.img;
      st.pic = src ? await loadImg(await host.image(src)) : null;
      done++;
      say('Reading the articles ' + done + ' of ' + all.length + '\u2026', 20 + 60 * done / all.length);
    });
    sections.forEach((s) => { s.stories = s.stories.filter((st) => st.paras && st.paras.length); });
    const live = sections.filter((s) => s.stories.length);
    if (!live.length) { host.done(false, 'Could not read the articles of ' + paper.name + '.'); return; }

    // 3. which page each section starts on (front page = page 1), worked out by setting the inner pages first
    const color = paper.color || '#1E3A8A';
    const pages = [];        // [{num, section, url}]
    const startOf = {};
    // the front page: lead story + the first story of the other sections, as teasers
    const lead = live[0].stories[0];
    const teasers = live.slice(1).map((s) => s.stories[0]).concat(live[0].stories.slice(1, 3)).slice(0, 6);

    // inner pages
    let num = 1;
    const inner = [];
    for (const sec of live) {
      num++;
      let pg = new Page(num, sec.name);
      runningHead(pg, paper, day);
      startOf[sec.name] = num;
      let first = true;
      for (const st of sec.stories) {
        let rest = st.paras.join('\n');
        let title = st.title;
        let span = first ? 3 : 2;
        let tries = 0;
        while (rest && tries < 8) {
          tries++;
          const r = setStory(pg, st, span, { title, text: rest, photo: title === st.title, kicker: title === st.title ? '' : 'Continued', color,
            jump: 'Continued  \u25B6' });
          if (r === null) {
            if (span > 1 && pg.slot(1) && pg.bottom() - pg.slot(1).y > LEAD * 10) { span = 1; continue; }
            folio(pg, paper);
            inner.push({ num: pg.num, section: pg === null ? '' : pg.section, url: cv.toDataURL('image/jpeg', 0.9) });
            num++;
            pg = new Page(num, sec.name);
            runningHead(pg, paper, day);
            span = 2;
            continue;
          }
          if (r) title = st.title + ' (continued)';
          rest = r;
        }
        first = false;
      }
      folio(pg, paper);
      inner.push({ num: pg.num, section: pg.section, url: cv.toDataURL('image/jpeg', 0.9) });
      say('Setting the pages \u2022 ' + sec.name, 82 + 14 * live.indexOf(sec) / live.length);
    }

    // the front page
    const front = new Page(1, 'Front Page');
    rule(M, M, W - 2 * M, 4);
    ctx.fillStyle = INK;
    ctx.textAlign = 'center';
    let mast = 150 * K;
    ctx.font = font(mast, true);
    while (ctx.measureText(paper.name).width > W - 2 * M && mast > 60) { mast -= 6; ctx.font = font(mast, true); }
    ctx.fillText(paper.name, W / 2, M + 24 * K + mast * 0.9);
    let y = M + 24 * K + mast * 0.9 + 34 * K;
    rule(M, y, W - 2 * M, 2);
    ctx.font = font(24 * K, true, SANS);
    ctx.fillStyle = SUB;
    ctx.textAlign = 'left';
    ctx.fillText(prettyDay(day).toUpperCase(), M, y + 36 * K);
    ctx.textAlign = 'right';
    ctx.fillText((paper.country || '').toUpperCase() + '   \u2022   REPLICA EDITION', W - M, y + 36 * K);
    ctx.textAlign = 'left';
    rule(M, y + 54 * K, W - 2 * M, 2);
    rule(M, y + 62 * K, W - 2 * M, 1);
    front.cols = front.cols.map(() => y + 86 * K);
    const leadPage = startOf[live[0].name];
    setStory(front, lead, 4, { big: true, photo: true, maxLines: 10, jump: 'Continued on page ' + leadPage + '  \u25B6', color });
    for (const st of teasers) {
      const sec = live.find((s) => s.stories.includes(st));
      const p = sec ? startOf[sec.name] : 2;
      const o = { photo: !!st.pic, maxLines: 9, kicker: sec ? sec.name : '', jump: 'Full story on page ' + p + '  \u25B6', color };
      if (setStory(front, st, 2, o) !== null) continue;
      o.photo = false;                          // no room for its photo: the story without it
      if (setStory(front, st, 2, o) !== null) continue;
      if (setStory(front, st, 1, o) === null) break;
    }
    // "Inside" box: where each section starts
    const box = front.slot(COLS);
    if (box && front.bottom() - box.y > 120 * K) {
      let by = box.y + 10 * K;
      rule(M, by, W - 2 * M, 3);
      ctx.font = font(26 * K, true, SANS);
      ctx.fillStyle = INK;
      by += 44 * K;
      ctx.fillText('INSIDE', M, by);
      ctx.font = font(24 * K, false, SANS);
      let bx = M + 150 * K;
      for (const sec of live) {
        const t = sec.name + '  ' + startOf[sec.name];
        const tw = ctx.measureText(t).width;
        if (bx + tw > W - M) break;
        ctx.fillText(t, bx, by);
        bx += tw + 50 * K;
      }
    }
    folio(front, paper);
    pages.push({ num: 1, section: 'Front Page', url: cv.toDataURL('image/jpeg', 0.9) });
    pages.push(...inner);

    // 4. hand the pages over
    for (const p of pages) await host.page(p.num, p.section === 'Front Page' || startOf[p.section] === p.num ? p.section : '', p.url);
    say('The paper is ready', 100);
    host.done(true, '');
  }

  window.Replica = { build, items, article };
})();
