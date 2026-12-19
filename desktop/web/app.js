'use strict';
/* World Newspaper: The Telegraph, exactly as it was printed. Drag the page edge (or click ▶ / press →) and the page
   curls over like paper; the back of the sheet shows the print faintly through. In a wide window two pages lie side by
   side like an open newspaper. Double-click a page to read the small print. */
(function () {
  const $ = (id) => document.getElementById(id);
  const el = (tag, cls, text) => { const e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; };
  const ASPECT = 1625 / 2513;          // width / height of a printed page
  const S = { settings: {}, editions: [], papers: [], paper: 'telegraph_in', edKey: '', replica: false, ed: 'calcutta', day: '', pages: [], page: 0, spread: false, turning: false, seq: 0, wantDay: null };
  const pics = new Map();              // page number -> picture (the pages around the one being read)

  function toast(msg) {
    const t = $('toast'); t.textContent = msg; t.hidden = false;
    clearTimeout(toast.t); toast.t = setTimeout(() => { t.hidden = true; }, 2600);
  }
  const pretty = (day) => new Date(day + 'T12:00:00').toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  const edName = () => (S.editions.find((e) => e.id === S.ed) || { name: 'Calcutta' }).name;
  const isTelegraph = () => S.paper === 'telegraph_in';
  const paperName = () => (isTelegraph() ? 'The Telegraph' : (S.papers.find((p) => p.id === S.paper) || { name: 'Newspaper' }).name);
  const flagOf = (cc) => (cc && cc.length === 2 ? String.fromCodePoint(0x1F1E6 + cc.charCodeAt(0) - 65, 0x1F1E6 + cc.charCodeAt(1) - 65) : '\u{1F4F0}');
  function applyLook() {
    const t = S.settings.theme || 'system';
    const dark = t === 'dark' || (t === 'system' && matchMedia('(prefers-color-scheme: dark)').matches);
    document.body.classList.toggle('dark', dark);
  }

  // ---------------------------------------------------------------- opening a day's paper
  async function open(day) {
    const seq = ++S.seq;
    S.wantDay = day;
    S.pages = [];
    pics.clear();
    $('book').textContent = '';
    $('book').style.width = $('book').style.height = '0';
    $('pageLabel').textContent = '';
    $('title').textContent = paperName();
    $('sub').textContent = isTelegraph() ? edName() + ' edition' : 'Replica edition';
    showMessage('\u{1F5DE}\uFE0F\n\nBringing in ' + paperName() + '\u2026');
    $('progress').textContent = 'Bringing in the newspaper\u2026';
    let r = await EP.issue(S.paper, day);
    if (seq !== S.seq) return;
    if (r && r.notMade) {
      // the paper's website is read in a hidden window and set as printed pages
      showMessage('\u{1F5DE}\uFE0F\n\nMaking today\u2019s ' + paperName() + ' from its website\u2026\n(the first time takes a minute or two)');
      S.making = seq;
      const m = await EP.makeReplica(S.paper);
      if (seq !== S.seq) return;
      S.making = 0;
      r = m && m.ok ? await EP.issue(S.paper, day) : m;
      if (seq !== S.seq) return;
    }
    if (!r || !r.ok) {
      showMessage('Could not bring in the newspaper.\n' + ((r && r.error) || '') + '\n\nCheck the internet and try again.', true);
      $('progress').textContent = '';
      return;
    }
    hideMessage();
    S.day = r.day;
    S.pages = r.pages;
    S.edKey = r.ed;
    S.replica = !!r.replica;
    $('sub').textContent = (r.replica ? 'Replica' : edName()) + ' \u2022 ' + pretty(r.day) + (r.offline ? '  (saved copy)' : '');
    S.spread = wide();
    const at = Math.max(0, Math.min(S.pages.length - 1, r.at || 0));
    S.page = S.spread ? at - (at % 2) : at;
    fitBook();
    show();
    bringAll(seq);
  }
  function showMessage(text, retry) {
    const m = $('message');
    m.textContent = '';
    m.appendChild(el('div', null, text));
    if (retry) { const b = el('button', null, 'Try again'); b.onclick = () => open(S.wantDay); m.appendChild(b); }
    m.hidden = false;
  }
  function hideMessage() { $('message').hidden = true; }

  /** Brings every page of the day onto this PC, so the paper turns without waiting. */
  async function bringAll(seq) {
    const total = S.pages.length;
    let done = 0;
    const todo = [];
    for (const p of S.pages) { if (await EP.have(S.paper, S.day, p)) done++; else todo.push(p); }
    const say = () => { $('progress').textContent = done >= total ? 'The whole paper is on this PC' : 'Bringing in the paper ' + done + ' of ' + total; };
    say();
    // the page being read first, then the rest in order
    todo.sort((a, b) => Math.abs(a.num - 1 - S.page) - Math.abs(b.num - 1 - S.page));
    let next = 0;
    const worker = async () => {
      while (next < todo.length && seq === S.seq) {
        const p = todo[next++];
        await EP.bring(S.paper, S.day, p);
        done++;
        if (seq === S.seq) say();
      }
    };
    await Promise.all([worker(), worker(), worker()]);
    if (seq === S.seq) setTimeout(() => { if (seq === S.seq) $('progress').textContent = ''; }, 3000);
    EP.cleanup();
  }

  /** The picture of page i (0 = front page). */
  async function picture(i) {
    if (pics.has(i)) return pics.get(i);
    const p = S.pages[i];
    if (!p) return null;
    const seq = S.seq;
    const d = await EP.page(S.paper, S.day, p);
    if (seq !== S.seq) return null;
    if (d) {
      pics.set(i, d);
      if (pics.size > 10) for (const k of [...pics.keys()]) { if (Math.abs(k - S.page) > 4) pics.delete(k); if (pics.size <= 10) break; }
    }
    return d;
  }
  function warm() { for (const k of [S.page - 1, S.page + 1, S.page + 2, S.page + 3]) if (k >= 0 && k < S.pages.length) picture(k); }

  // ---------------------------------------------------------------- the book
  function wide() { return window.innerWidth > window.innerHeight * 1.05 && window.innerWidth >= 1000; }
  function fitBook() {
    const t = $('table'), cs = getComputedStyle(t);
    const W = t.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
    const H = t.clientHeight - parseFloat(cs.paddingTop) - parseFloat(cs.paddingBottom);
    const ar = S.spread ? ASPECT * 2 : ASPECT;
    let w = W, h = W / ar;
    if (h > H) { h = H; w = H * ar; }
    $('book').style.width = Math.floor(w) + 'px';
    $('book').style.height = Math.floor(h) + 'px';
  }
  const total = () => S.pages.length;

  function npPage(i) {
    const sheet = el('div', 'npage');
    if (i >= total()) { sheet.classList.add('blank'); return sheet; }
    const wait = el('div', 'wait', 'Page ' + (i + 1) + ' \u2022 bringing it in\u2026');
    const img = el('img');
    img.alt = 'Page ' + (i + 1);
    img.draggable = false;
    sheet.append(wait, img);
    const d = pics.get(i);
    if (d) { img.src = d; wait.remove(); } else {
      picture(i).then((x) => { if (x) { img.src = x; wait.remove(); } else wait.textContent = 'Page ' + (i + 1) + ' could not be brought in. Check the internet.'; });
    }
    sheet.addEventListener('dblclick', (e) => toggleZoom(sheet, e));
    return sheet;
  }
  function npHolder(i) {
    const f = el('div', 'npholder' + (S.spread ? ' two' : ''));
    f.appendChild(npPage(i));
    if (S.spread) { f.appendChild(npPage(i + 1)); f.appendChild(el('div', 'npspine')); }
    return f;
  }
  function sectionOf(i) {
    let s = '';
    for (const p of S.pages) { if (p.num - 1 > i) break; if (p.section) s = p.section; }
    return s;
  }
  function bar() {
    const n = total();
    const label = S.spread && S.page + 1 < n ? 'Pages ' + (S.page + 1) + '\u2013' + (S.page + 2) + ' of ' + n : 'Page ' + (S.page + 1) + ' of ' + n;
    const sec = sectionOf(S.page);
    $('pageLabel').textContent = sec ? label + '  \u2022  ' + sec : label;
    $('prev').disabled = S.page === 0;
    $('next').disabled = S.page + (S.spread ? 2 : 1) >= n;
    EP.remember(S.edKey + '_' + S.day, S.page);
    warm();
  }
  function show() {
    const b = $('book');
    b.textContent = '';
    b.appendChild(npHolder(S.page));
    bar();
  }
  function anyZoomed() { return !!$('book').querySelector('.npage.zoom'); }
  function toggleZoom(sheet, e) {
    if (S.turning) return;
    if (sheet.classList.toggle('zoom')) {
      const r = sheet.getBoundingClientRect();
      const fx = (e.clientX - r.left) / r.width, fy = (e.clientY - r.top) / r.height;
      requestAnimationFrame(() => { sheet.scrollLeft = fx * sheet.scrollWidth - r.width / 2; sheet.scrollTop = fy * sheet.scrollHeight - r.height / 2; });
    }
  }
  // drag a zoomed page to move around it
  let pan = null;
  document.addEventListener('pointerdown', (e) => {
    const s = e.target.closest && e.target.closest('.npage.zoom');
    if (!s) return;
    pan = { s, x: e.clientX, y: e.clientY, l: s.scrollLeft, t: s.scrollTop };
    s.classList.add('dragging');
  });
  window.addEventListener('pointermove', (e) => { if (pan) { pan.s.scrollLeft = pan.l - (e.clientX - pan.x); pan.s.scrollTop = pan.t - (e.clientY - pan.y); } });
  window.addEventListener('pointerup', () => { if (pan) { pan.s.classList.remove('dragging'); pan = null; } });

  function turn(dir) {
    const step = S.spread ? 2 : 1;
    const target = S.page + dir * step;
    if (dir > 0 && target >= total()) return;
    if (dir < 0 && S.page === 0) return;
    turnTo(Math.max(0, target));
  }
  function turnTo(target) {
    if (S.turning || !total()) return;
    if (S.spread) target -= target % 2;
    if (target === S.page || target < 0 || target >= total()) return;
    const c = begin(target, false);
    play(c, target > S.page, () => finish(c, true));
  }

  // ---------------------------------------------------------------- the curl
  // The corner C is pulled to P; the fold is the line half-way between them, at right angles to CP. The part of the
  // page beyond the fold is lifted (the page underneath shows), and drawn again mirrored across the fold: the flap.
  function clipHalf(poly, keep) {
    const out = [];
    for (let i = 0; i < poly.length; i++) {
      const a = poly[i], b = poly[(i + 1) % poly.length];
      const ka = keep(a), kb = keep(b);
      if (ka >= 0) out.push(a);
      if ((ka >= 0) !== (kb >= 0)) { const t = ka / (ka - kb); out.push([a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t]); }
    }
    return out;
  }
  const polyCss = (p) => (p.length ? 'polygon(' + p.map((q) => q[0].toFixed(1) + 'px ' + q[1].toFixed(1) + 'px').join(',') + ')' : 'polygon(0 0)');

  function begin(target, top) {
    S.turning = true;
    const b = $('book');
    const W = b.clientWidth, H = b.clientHeight;
    const forward = target > S.page;
    const cur = b.firstChild;
    cur.querySelectorAll('.npage.zoom').forEach((z) => z.classList.remove('zoom'));
    const tgt = npHolder(target);
    const front = forward ? cur : tgt, under = forward ? tgt : cur;
    b.textContent = '';
    b.appendChild(under);
    const shadeBox = el('div', 'npclip'), shade = el('div', 'npshade');
    shadeBox.appendChild(shade);
    b.appendChild(shadeBox);
    b.appendChild(front);
    const flapWrap = el('div', 'npflapwrap'), flap = el('div', 'npflap');
    if (S.spread) {
      // the back of the turning sheet is the next left-hand page
      const lower = forward ? tgt : cur;
      const backPage = lower.firstChild.cloneNode(true);
      backPage.classList.add('npback');
      backPage.style.left = W / 2 + 'px';
      backPage.style.width = W / 2 + 'px';
      flap.appendChild(backPage);
      flap.appendChild(el('div', 'npdim'));
      copyPictures(lower.firstChild, backPage);
    } else {
      const seen = front.cloneNode(true);
      flap.appendChild(seen);
      flap.appendChild(el('div', 'npwash'));
      copyPictures(front, seen);
    }
    flapWrap.appendChild(flap);
    const glossBox = el('div', 'npclip'), gloss = el('div', 'npgloss');
    glossBox.appendChild(gloss);
    b.appendChild(flapWrap);
    b.appendChild(glossBox);
    const hinge = S.spread ? W / 2 : 0;
    const c = { forward, target, front, under, flap, flapWrap, shade, shadeBox, gloss, glossBox, W, H, hinge, cx: W, cy: top ? 0 : H, px: W, py: top ? 0 : H };
    c.done = 2 * hinge - W;
    pull(c, forward ? c.cx : c.done, c.cy);
    return c;
  }
  function copyPictures(from, to) {
    const a = from.querySelectorAll('img'), z = to.querySelectorAll('img');
    a.forEach((img, i) => { if (z[i] && img.src) z[i].src = img.src; });
  }
  function pull(c, x, y) {
    const { W, H, hinge } = c;
    const span = W - hinge;
    let dx = x - hinge, dy = y - c.cy, d = Math.hypot(dx, dy);
    if (d > span) { x = hinge + dx * span / d; y = c.cy + dy * span / d; }
    const oy = H - c.cy, diag = Math.hypot(span, H);
    dx = x - hinge; dy = y - oy; d = Math.hypot(dx, dy);
    if (d > diag) { x = hinge + dx * diag / d; y = oy + dy * diag / d; }
    c.px = x; c.py = y;
    const vx = x - c.cx, vy = y - c.cy, len = Math.hypot(vx, vy);
    if (len < 0.5) {
      c.front.style.clipPath = 'none';
      c.flapWrap.style.display = c.shadeBox.style.display = c.glossBox.style.display = 'none';
      return;
    }
    c.flapWrap.style.display = c.shadeBox.style.display = c.glossBox.style.display = '';
    const nx = vx / len, ny = vy / len, mx = (c.cx + x) / 2, my = (c.cy + y) / 2;
    const side = (p) => (p[0] - mx) * nx + (p[1] - my) * ny;          // > 0: the finger's side of the fold
    const flat = clipHalf([[0, 0], [W, 0], [W, H], [0, H]], side);   // the part still lying flat
    const sheet = clipHalf([[hinge, 0], [W, 0], [W, H], [hinge, H]], (p) => -side(p));   // the lifted part of the sheet
    c.front.style.clipPath = polyCss(flat);
    const k = 2 * (mx * nx + my * ny);
    const a = 1 - 2 * nx * nx, bb = -2 * nx * ny, dd = 1 - 2 * ny * ny;
    c.flap.style.clipPath = polyCss(sheet);
    c.flap.style.transform = 'matrix(' + [a, bb, bb, dd, k * nx, k * ny].map((v) => v.toFixed(5)).join(',') + ')';
    const mirror = (p) => [a * p[0] + bb * p[1] + k * nx, bb * p[0] + dd * p[1] + k * ny];
    c.shadeBox.style.clipPath = polyCss(sheet);
    const ang = Math.atan2(-ny, -nx) * 180 / Math.PI;
    Object.assign(c.shade.style, { left: mx + 'px', top: (my - 2 * (W + H)) + 'px', height: 4 * (W + H) + 'px', transform: 'rotate(' + ang + 'deg)' });
    c.glossBox.style.clipPath = polyCss(sheet.map(mirror));
    const ang2 = Math.atan2(ny, nx) * 180 / Math.PI;
    Object.assign(c.gloss.style, { left: mx + 'px', top: (my - 2 * (W + H)) + 'px', height: 4 * (W + H) + 'px', width: Math.min(len / 2, 70) + 'px', transform: 'rotate(' + ang2 + 'deg)' });
  }
  function animate(ms, f, end) {
    const start = performance.now();
    const step = (now) => {
      const t = Math.min(1, (now - start) / ms);
      f(0.5 - 0.5 * Math.cos(Math.PI * t));
      if (t < 1) requestAnimationFrame(step); else end();
    };
    f(0);
    requestAnimationFrame(step);
  }
  function play(c, forward, end) {
    const sx = c.cx, sy = c.cy, ex = c.done;
    animate(S.spread ? 900 : 760, (t) => {
      const kk = forward ? t : 1 - t;
      pull(c, sx + (ex - sx) * kk, sy - Math.sin(Math.PI * kk) * c.H * 0.22);
    }, end);
  }
  /** changed: the target page is the one shown now. */
  function finish(c, changed) {
    const b = $('book');
    S.page = changed ? c.target : S.page;
    b.textContent = '';
    const stay = (changed === c.forward) ? c.under : c.front;
    stay.style.clipPath = 'none';
    b.appendChild(stay);
    S.turning = false;
    bar();
  }
  // the mouse (or a finger on a touch screen) on the edge of the page
  let drag = null;
  function down(e) {
    if (S.turning || anyZoomed() || !total()) return;
    const b = $('book'), r = b.getBoundingClientRect();
    const x = e.clientX - r.left, y = e.clientY - r.top;
    const fwd = x > r.width - 90 && S.page + (S.spread ? 2 : 1) < total();
    const back = x < 70 && S.page > 0;
    if (!fwd && !back) return;
    drag = { sx: x, sy: y, fwd, started: false, c: null, lastX: x, lastT: performance.now(), v: 0 };
  }
  function move(e) {
    if (!drag) return;
    const r = $('book').getBoundingClientRect();
    const x = e.clientX - r.left, y = e.clientY - r.top;
    if (!drag.started) {
      if (Math.abs(x - drag.sx) < 8) return;
      drag.started = true;
      const step = S.spread ? 2 : 1;
      drag.c = begin(drag.fwd ? S.page + step : Math.max(0, S.page - step), drag.sy < r.height / 2);
    }
    const now = performance.now();
    drag.v = (x - drag.lastX) / Math.max(1, now - drag.lastT) * 1000;
    drag.lastX = x; drag.lastT = now;
    pull(drag.c, x, y);
    e.preventDefault();
  }
  function up() {
    if (!drag) return;
    const d = drag;
    drag = null;
    if (!d.started) { turn(d.fwd ? 1 : -1); return; }       // a click on the page edge turns it too
    const c = d.c, x = c.px, y = c.py;
    const mid = (c.cx + c.done) / 2;
    const over = d.v < -600 || (d.v < 600 && x < mid);
    const tx = over ? c.done : c.cx, ty = c.cy;
    animate(320, (t) => pull(c, x + (tx - x) * t, y + (ty - y) * t), () => finish(c, c.forward === over));
  }

  // ---------------------------------------------------------------- sections, date, settings
  function pop(id) { $(id).hidden = false; }
  function closePop(id) { $(id).hidden = true; }
  function showSections() {
    if (!total()) return;
    const box = $('sectionsList');
    box.textContent = '';
    const secs = S.pages.filter((p) => p.section);
    if (!secs.length || secs[0].num !== 1) secs.unshift({ num: 1, section: 'Front page' });
    for (const p of secs) {
      const r = el('div', 'row');
      r.append(el('span', null, p.section), el('span', null, 'page ' + p.num));
      r.onclick = () => { closePop('sectionsPop'); turnTo(p.num - 1); };
      box.appendChild(r);
    }
    pop('sectionsPop');
  }
  function showDate() {
    const pad = (n) => String(n).padStart(2, '0');
    const d = new Date();
    const max = d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
    $('dateIn').max = max;
    $('dateIn').value = S.day || max;
    pop('datePop');
  }
  async function showSettings() {
    $('setEdition').value = S.ed;
    $('edRow').hidden = !isTelegraph();
    $('setRemake').hidden = isTelegraph();
    $('setTheme').value = S.settings.theme || 'system';
    $('setKeep').value = String(S.settings.keep_days == null ? 14 : S.settings.keep_days);
    $('setDelete').textContent = '\u{1F9F9} Delete saved papers (' + (await EP.savedMb()) + ' MB)';
    pop('settingsPop');
  }

  function showPapers() {
    const box = $('papersList');
    box.textContent = '';
    const add = (id, label, note) => {
      const r = el('div', 'row' + (id === S.paper ? ' on' : ''));
      r.append(el('span', null, label), el('span', null, note));
      r.onclick = async () => { closePop('papersPop'); S.paper = id; S.settings = await EP.setSetting('paper', id); pics.clear(); open(null); };
      box.appendChild(r);
    };
    add('telegraph_in', '\u{1F1EE}\u{1F1F3}  The Telegraph', 'printed e-paper');
    for (const p of S.papers) if (p.id !== 'telegraph_in') add(p.id, flagOf(p.cc) + '  ' + p.name, p.country + ' \u2022 replica');
    pop('papersPop');
  }
  async function savePdf() {
    closePop('settingsPop');
    if (!total()) { toast('Open a paper first'); return; }
    toast('Making the PDF\u2026');
    const r = await EP.savePdf(S.paper, S.day);
    if (r && r.ok) toast('PDF saved: ' + r.pages + ' pages');
    else if (r && r.error) toast('Could not make the PDF: ' + r.error);
  }

  async function start() {
    const i = await EP.init();
    S.settings = i.settings;
    S.editions = i.editions;
    S.ed = i.settings.edition || 'calcutta';
    S.papers = i.papers || [];
    S.paper = i.settings.paper || 'telegraph_in';
    EP.onProgress((d) => {
      if (!S.making || S.making !== S.seq) return;
      $('progress').textContent = d.text;
      showMessage('\u{1F5DE}\uFE0F\n\nMaking today\u2019s ' + paperName() + '\n\n' + d.text + '\n' + d.pct + '%');
    });
    $('btnPapers').onclick = showPapers;
    $('setPdf').onclick = savePdf;
    $('setRemake').onclick = async () => { closePop('settingsPop'); pics.clear(); S.seq++; showMessage('\u{1F5DE}\uFE0F\n\nMaking today\u2019s ' + paperName() + ' again\u2026'); const seq = ++S.seq; S.making = seq; const m = await EP.remakeReplica(S.paper); S.making = 0; if (seq === S.seq) { if (m && m.ok) open(null); else showMessage((m && m.error) || 'The replica could not be made.', true); } };
    applyLook();
    matchMedia('(prefers-color-scheme: dark)').addEventListener('change', applyLook);
    const sel = $('setEdition');
    for (const e of S.editions) { const o = el('option', null, e.name); o.value = e.id; sel.appendChild(o); }
    $('about').textContent = 'The Telegraph, exactly as it was printed, from the paper\u2019s own e-paper (main paper only). '
      + 'Every other newspaper (\u{1F4F0}) is a replica: the app reads the paper\u2019s own website in a hidden window and sets it '
      + 'as printed pages, using only what the website shows for free. Drag the edge of a page '
      + '(or click \u25B6, or press \u2192) to turn it. Double-click a page to read the small print, and drag to move around it. '
      + 'Version ' + i.version + '.';
    $('prev').onclick = () => turn(-1);
    $('next').onclick = () => turn(1);
    $('btnSections').onclick = showSections;
    $('btnDate').onclick = showDate;
    $('btnSettings').onclick = showSettings;
    $('dateGo').onclick = () => { closePop('datePop'); if ($('dateIn').value) open($('dateIn').value); };
    $('dateToday').onclick = () => { closePop('datePop'); open(null); };
    $('setEdition').onchange = async (e) => { S.settings = await EP.setSetting('edition', e.target.value); S.ed = e.target.value; closePop('settingsPop'); pics.clear(); open(null); };
    $('setTheme').onchange = async (e) => { S.settings = await EP.setSetting('theme', e.target.value); applyLook(); };
    $('setKeep').onchange = async (e) => { S.settings = await EP.setSetting('keep_days', Number(e.target.value)); };
    $('setDelete').onclick = async () => {
      if (!confirm('Delete every saved paper from this PC? Today\u2019s paper is brought in again when you open it.')) return;
      await EP.deleteSaved(); pics.clear(); closePop('settingsPop'); toast('Saved papers deleted'); open(S.wantDay);
    };
    document.querySelectorAll('[data-close]').forEach((b) => { b.onclick = () => closePop(b.dataset.close); });
    document.querySelectorAll('.pop').forEach((p) => p.addEventListener('click', (e) => { if (e.target === p) p.hidden = true; }));
    const b = $('book');
    b.addEventListener('pointerdown', down);
    window.addEventListener('pointermove', move);
    window.addEventListener('pointerup', up);
    document.addEventListener('keydown', (e) => {
      if (!document.querySelector('.pop:not([hidden])')) {
        if (e.key === 'ArrowRight' || e.key === 'PageDown' || e.key === ' ') { e.preventDefault(); turn(1); }
        else if (e.key === 'ArrowLeft' || e.key === 'PageUp') { e.preventDefault(); turn(-1); }
        else if (e.key === 'Escape') document.querySelectorAll('.npage.zoom').forEach((z) => z.classList.remove('zoom'));
      } else if (e.key === 'Escape') document.querySelectorAll('.pop').forEach((p) => { p.hidden = true; });
    });
    window.addEventListener('resize', () => {
      if (S.turning || !total()) return;
      const w = wide();
      fitBook();
      if (w !== S.spread) { S.spread = w; if (w) S.page -= S.page % 2; fitBook(); show(); }
    });
    open(null);
  }
  start();
})();
