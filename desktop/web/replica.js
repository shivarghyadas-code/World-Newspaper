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
    const hl = opts.noHead ? [] : lines(opts.title || st.title, w).slice(0, opts.big ? 4 : 5);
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
    if (paper.todays) {
      try { if (await buildPrint(paper, day, host)) return; } catch (e) { /* the ordinary replica below */ }
    }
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


  // ================================================================ the print edition (papers that list today's paper page by page)
  // The Hindu publishes, free on its website, the list of every story in today's printed paper with the page it was
  // printed on ("Today's Paper"). The replica follows it: the same stories, on the same pages, in the same order.

  const DESK = { TH_National: 'National', TH_Regional: 'Regional', TH_Edit: 'Editorial', TH_Business: 'Business', TH_Foreign: 'World', Sports: 'Sport' };
  const deskName = (d) => DESK[d] || String(d || 'News').replace(/^TH_/, '');

  /** The list hidden in the Today's Paper page: { desk: [{href, articleheadline, articlephoto, pageno, teaser_text}] } */
  function groupedArticles(t) {
    const k = t.indexOf('grouped_articles = {"');
    if (k < 0) return null;
    const i = t.indexOf('{', k);
    let d = 0, inS = false, esc = false;
    for (let j = i; j < t.length; j++) {
      const c = t[j];
      if (inS) { if (esc) esc = false; else if (c === '\\') esc = true; else if (c === '"') inS = false; continue; }
      if (c === '"') inS = true;
      else if (c === '{') d++;
      else if (c === '}') { d--; if (d === 0) { try { return JSON.parse(t.slice(i, j + 1)); } catch (e) { return null; } } }
    }
    return null;
  }

  async function buildPrint(paper, day, host) {
    const say = (t, p) => { try { host.progress(t, Math.round(p)); } catch (e) { /* ignore */ } };
    const tp = paper.todays;
    const base = tp.base || ('https://www.' + paper.domain.replace(/^www\./, ''));
    say('Opening today\u2019s printed ' + paper.short + '\u2026', 3);
    const listPage = await host.get(base + '/todays-paper/' + day + '/' + tp.edition + '/');
    const g = listPage ? groupedArticles(listPage) : null;
    if (!g) return false;                                   // not available: the ordinary replica is made instead
    const stories = [];
    const seen = new Set();
    for (const [desk, list] of Object.entries(g)) {
      for (const a of list || []) {
        if (!a || !a.href || seen.has(a.href)) continue;
        seen.add(a.href);
        stories.push({ desk, page: parseInt(a.pageno, 10) || 99, title: clean(a.articleheadline), teaser: clean(a.teaser_text), photo: a.articlephoto || '',
          link: a.href.startsWith('http') ? a.href : base + a.href, order: stories.length });
      }
    }
    if (!stories.length) return false;
    stories.sort((x, y) => x.page - y.page || x.order - y.order);

    // every article's text and photo
    let done = 0;
    await pool(stories, 8, async (st) => {
      const page = await host.get(st.link);
      const a = page ? article(page, st.link) : { paras: [], img: '', caption: '' };
      st.paras = a.paras.length ? a.paras : (st.teaser ? [st.teaser] : []);
      st.caption = a.caption;
      const src = st.photo || a.img;
      st.pic = src ? await loadImg(await host.image(src)) : null;
      done++;
      say('Reading the articles ' + done + ' of ' + stories.length + '\u2026', 8 + 72 * done / stories.length);
    });

    cv = document.createElement('canvas');
    cv.width = W; cv.height = H;
    ctx = cv.getContext('2d');
    const color = paper.color || '#1E3A8A';
    const out = [];       // {num (real page), label, url}
    const pages = [...new Set(stories.map((s) => s.page))].sort((a, b) => a - b);

    // ------------------------------------------------ the front page, laid out the way this paper lays it out
    const p1 = stories.filter((s) => s.page === 1);
    const inner = stories.filter((s) => s.page !== 1);
    const front = new Page(1, 'Front Page');        // a clean page first; everything is drawn on it
    // masthead: date and edition on the left, the name across the middle, number of pages on the right
    const mast = paper.mast || paper.name.toUpperCase();
    ctx.fillStyle = INK;
    ctx.textAlign = 'center';
    let ms = 230 * K;
    ctx.font = font(ms, true);
    while (ctx.measureText(mast).width > W - 2 * M - 760 * K && ms > 80) { ms -= 6; ctx.font = font(ms, true); }
    const mastY = M + 40 * K + ms * 0.82;
    ctx.fillText(mast, W / 2, mastY);
    const mastW = ctx.measureText(mast).width;        // measured with the masthead's own type
    ctx.textAlign = 'right';
    const leftX = W / 2 - mastW / 2 - 40 * K;
    ctx.font = font(26 * K, true, SERIF);
    const dd = new Date(day + 'T12:00:00');
    ctx.fillText(dd.toLocaleDateString('en-GB', { weekday: 'long' }).toUpperCase(), leftX, M + 70 * K);
    ctx.font = font(26 * K, false, SERIF);
    ctx.fillText(dd.toLocaleDateString('en-US', { month: 'long', day: 'numeric', year: 'numeric' }), leftX, M + 104 * K);
    ctx.font = font(24 * K, true, SERIF);
    ctx.fillText((tp.editionName || 'EDITION').toUpperCase(), leftX, M + 160 * K);
    ctx.font = font(24 * K, false, SERIF);
    ctx.fillText(pages[pages.length - 1] + ' Pages', leftX, M + 194 * K);
    ctx.textAlign = 'left';
    ctx.font = font(22 * K, false, SERIF);
    ctx.fillStyle = SUB;
    ctx.fillText('Replica of the print edition', W - leftX, M + 70 * K);
    ctx.fillText('made from ' + paper.domain, W - leftX, M + 104 * K);
    let y = Math.max(mastY, M + 194 * K) + 40 * K;
    rule(M, y, W - 2 * M, 1);
    y += 24 * K;

    // the skybox: a row of boxes pointing to stories inside, each with its photo
    const sky = [];
    const used = new Set(p1);
    for (const s of inner) { if (sky.length >= 5) break; if (s.pic && !sky.some((x) => x.page === s.page && x.desk === s.desk)) { sky.push(s); used.add(s); } }
    if (sky.length >= 3) {
      const n = sky.length, gap = 26 * K, bw = (W - 2 * M - gap * (n - 1)) / n, bh = 440 * K;
      sky.forEach((s, i) => {
        const x = M + i * (bw + gap);
        ctx.fillStyle = i === Math.floor(n / 2) ? '#B91C1C' : '#FCEFDC';
        ctx.fillRect(x, y, bw, bh);
        const ph = Math.round(bh * 0.47);
        picture(s.pic, x, y, bw, ph);
        const light = i === Math.floor(n / 2);
        ctx.font = font(19 * K, true, SANS);
        ctx.fillStyle = light ? '#FFFFFF' : '#B91C1C';
        ctx.fillText(deskName(s.desk).toUpperCase(), x + 18 * K, y + ph + 36 * K);
        ctx.font = font(36 * K, false, SERIF);
        ctx.fillStyle = light ? '#FFFFFF' : INK;
        const hl = lines(s.title, bw - 36 * K).slice(0, 3);
        hl.forEach((l, k) => ctx.fillText(l.t, x + 18 * K, y + ph + 82 * K + k * 40 * K));
        ctx.font = font(19 * K, true, SANS);
        ctx.fillText('NEWS \u00BB PAGE ' + s.page, x + 18 * K, y + bh - 20 * K);
      });
      y += bh + 30 * K;
      rule(M, y, W - 2 * M, 1);
      y += 30 * K;
    }

    // left: INSIDE, stories on other pages; right: today's front-page stories
    front.cols = front.cols.map(() => y);
    ctx.font = font(44 * K, true, SERIF);
    ctx.fillStyle = '#B91C1C';
    ctx.fillText('INSIDE', M, y + 44 * K);
    let iy = y + 76 * K;
    const insideW = COLW;
    for (const s of inner) {
      if (used.has(s) || !s.pic) continue;
      const ph = Math.round(insideW * 0.7);
      ctx.font = font(36 * K, true, SERIF);
      const hl = lines(s.title, insideW).slice(0, 4);
      ctx.font = font(21 * K, false, SANS);
      const tl = lines(s.teaser || '', insideW).slice(0, 7);
      const need = ph + 20 * K + hl.length * 40 * K + 20 * K + tl.length * 28 * K + 70 * K;
      if (iy + need > front.bottom()) break;
      picture(s.pic, M, iy, insideW, ph);
      iy += ph + 20 * K;
      ctx.font = font(36 * K, true, SERIF);
      ctx.fillStyle = INK;
      for (const l of hl) { iy += 40 * K; ctx.fillText(l.t, M, iy); }
      iy += 16 * K;
      ctx.font = font(21 * K, false, SANS);
      for (const l of tl) { iy += 28 * K; ctx.fillText(l.t, M, iy); }
      ctx.font = font(21 * K, true, SANS);
      ctx.fillStyle = '#B91C1C';
      iy += 30 * K;
      ctx.fillText('\u00BB PAGE ' + s.page, M, iy);
      iy += 30 * K;
      ctx.fillStyle = '#B9B2A6';
      ctx.fillRect(M, iy, insideW, Math.max(1, 1.5 * K));
      iy += 26 * K;
      used.add(s);
    }
    ctx.fillStyle = '#B9B2A6';
    ctx.fillRect(M + COLW + GUT / 2, y, Math.max(1, 1.5 * K), front.bottom() - y);
    front.cols[0] = front.bottom() + 1;            // the INSIDE column is full
    if (p1.length) {
      const lead = p1[0];
      // the lead: a very large headline across the three columns, its teaser as the deck, then the text
      const lx = front.colX(1), lw = front.spanW(3);
      let ly = y;
      let hs = 110 * K;
      ctx.font = font(hs, true, SERIF);
      while (lines(lead.title, lw).length > 2 && hs > 60 * K) { hs -= 4 * K; ctx.font = font(hs, true, SERIF); }
      ctx.fillStyle = INK;
      for (const l of lines(lead.title, lw).slice(0, 2)) { ly += hs * 1.02; ctx.fillText(l.t, lx, ly); }
      ly += 26 * K;
      if (lead.teaser) {
        ctx.font = font(34 * K, false, SERIF);
        ctx.fillStyle = '#B91C1C';
        ctx.fillRect(lx, ly, 6 * K, 80 * K);
        ctx.fillStyle = INK;
        lines(lead.teaser, lw - 30 * K).slice(0, 2).forEach((l, k) => ctx.fillText(l.t, lx + 22 * K, ly + 34 * K + k * 40 * K));
        ly += 110 * K;
      }
      front.cols[1] = front.cols[2] = front.cols[3] = ly;
      setStory(front, lead, 3, { noHead: true, photo: false, maxLines: 18, jump: 'Continued on page ' + (pages.find((p) => p > 1) || 2) + '  \u25B6', color });
      for (const s of p1.slice(1)) {
        const o = { photo: !!s.pic, maxLines: 14, jump: '', color, kicker: '' };
        if (setStory(front, s, s.pic ? 2 : 1, o) !== null) continue;
        o.photo = false;
        if (setStory(front, s, 1, o) === null) break;
      }
    }
    folio(front, paper);
    out.push({ num: 1, label: 'Front Page', url: cv.toDataURL('image/jpeg', 0.9) });
    say('Setting the pages \u2022 front page', 84);

    // ------------------------------------------------ every other page, with the stories printed on it
    for (const pn of pages) {
      if (pn === 1) continue;
      const list = stories.filter((s) => s.page === pn);
      const desks = {};
      for (const s of list) desks[s.desk] = (desks[s.desk] || 0) + 1;
      const label = deskName(Object.keys(desks).sort((a, b) => desks[b] - desks[a])[0]);
      let part = 0;
      let pg = new Page(pn, label);
      runningHead(pg, paper, day);
      let first = true;
      for (const st of list) {
        let rest = st.paras.join('\n');
        let title = st.title;
        let span = first ? 3 : 2;
        let tries = 0;
        while (rest && tries < 8) {
          tries++;
          const r = setStory(pg, st, span, { title, text: rest, photo: title === st.title, kicker: title === st.title ? '' : 'Continued', color, jump: 'Continued  \u25B6' });
          if (r === null) {
            if (span > 1 && pg.slot(1) && pg.bottom() - pg.slot(1).y > LEAD * 10) { span = 1; continue; }
            folioPrint(pg, paper, pn, part);
            out.push({ num: pn, label: part === 0 ? label : '', url: cv.toDataURL('image/jpeg', 0.9) });
            part++;
            pg = new Page(pn, label);
            runningHead(pg, paper, day);
            span = 2;
            continue;
          }
          if (r) title = st.title + ' (continued)';
          rest = r;
        }
        first = false;
      }
      folioPrint(pg, paper, pn, part);
      out.push({ num: pn, label: part === 0 ? label : '', url: cv.toDataURL('image/jpeg', 0.9) });
      say('Setting the pages \u2022 page ' + pn, 84 + 14 * pages.indexOf(pn) / pages.length);
    }
    // hand the pages over, in order (the tablet numbers them 1, 2, 3 ...; the printed number is on each page)
    let k = 0;
    for (const p of out) { k++; await host.page(k, p.label, p.url); }
    say('The paper is ready', 100);
    host.done(true, '');
    return true;
  }

  /** The page number at the foot, as printed (a page that needed more room continues as "5 (contd.)"). */
  function folioPrint(pg, paper, num, part) {
    rule(M, H - M - 20 * K, W - 2 * M, 1);
    ctx.fillStyle = SUB;
    ctx.font = font(22 * K, false, SANS);
    ctx.textAlign = 'center';
    ctx.fillText('PAGE ' + num + (part ? ' (contd.)' : '') + '   \u2022   ' + paper.name + '   \u2022   replica of the print edition', W / 2, H - M + 10 * K);
    ctx.textAlign = 'left';
  }

  window.Replica = { build, items, article, groupedArticles };
})();
