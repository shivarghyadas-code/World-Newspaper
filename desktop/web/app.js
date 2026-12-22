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


  // ---------------------------------------------------------------- the macOS Genie: pop-ups pour out of the button and back in
  let lastPress = { x: innerWidth / 2, y: 40 };
  document.addEventListener('pointerdown', (e) => { lastPress = { x: e.clientX, y: e.clientY }; }, true);
  const clamp = (x) => (x < 0 ? 0 : x > 1 ? 1 : x);
  const smooth = (x) => x * x * (3 - 2 * x);
  function genie(card, tx, ty, opening, done) {
    const r = card.getBoundingClientRect();
    if (r.width < 4 || r.height < 4) { if (done) done(); return; }
    const ROWS = 60, W = r.width, H = r.height, sh = H / ROWS;
    const layer = el('div');
    layer.id = 'genie';
    const strips = [];
    const scrolls = [...card.querySelectorAll('*')].filter((x) => x.scrollTop > 0).map((x) => [x, x.scrollTop]);
    for (let j = 0; j < ROWS; j++) {
      const st = el('div', 'gstrip');
      Object.assign(st.style, { left: r.left + 'px', top: (r.top + j * sh) + 'px', width: W + 'px', height: (sh + 1) + 'px' });
      const c = card.cloneNode(true);
      c.removeAttribute('id');
      Object.assign(c.style, { top: (-j * sh) + 'px', width: W + 'px', height: H + 'px' });
      st.appendChild(c);
      layer.appendChild(st);
      strips.push(st);
      // keep scrolled lists where they were
      const cs = [...c.querySelectorAll('*')];
      const all = [...card.querySelectorAll('*')];
      for (const [x, top] of scrolls) { const i = all.indexOf(x); if (cs[i]) requestAnimationFrame(() => { cs[i].scrollTop = top; }); }
    }
    document.body.appendChild(layer);
    card.style.visibility = 'hidden';
    const cx = r.left + W / 2, up = ty < r.top + H / 2, d = Math.max(1, up ? r.top + H - ty : ty - r.top), tip = 16;
    const ys = new Float32Array(ROWS + 1), ws = new Float32Array(ROWS + 1), cs2 = new Float32Array(ROWS + 1);
    const frame = (p) => {
      const a = smooth(clamp(p / 0.4)), bb = clamp((p - 0.25) / 0.75), b = bb * bb;
      for (let j = 0; j <= ROWS; j++) {
        const yo = r.top + H * j / ROWS;
        const u0 = up ? yo - ty : ty - yo;
        const u = u0 >= 0 ? Math.max(u0 - b * d, 0) : u0 * (1 - b);
        ys[j] = up ? ty + u : ty - u;
        const sm = smooth(clamp(Math.max(u, 0) / d));
        const fw = tip + (W - tip) * sm, fx = tx + (cx - tx) * sm;
        ws[j] = W + (fw - W) * a;
        cs2[j] = cx + (fx - cx) * a;
      }
      for (let j = 0; j < ROWS; j++) {
        const y0 = up ? Math.min(ys[j], ys[j + 1]) : Math.min(ys[j], ys[j + 1]);
        const hh = Math.abs(ys[j + 1] - ys[j]);
        const w = (ws[j] + ws[j + 1]) / 2, c = (cs2[j] + cs2[j + 1]) / 2;
        // the strip leans so its sides follow the funnel (no steps): x moves from the top edge's centre to the bottom edge's
        const top = ys[j] <= ys[j + 1] ? j : j + 1, bot = top === j ? j + 1 : j;
        const lean = hh > 0.01 ? ((cs2[bot] - cs2[top])) / Math.max(0.001, hh) : 0;
        const sx = w / W, sy = Math.max(0.001, hh) / sh;
        const x0 = cs2[top] - w / 2 - r.left;
        strips[j].style.transform = 'matrix(' + sx.toFixed(4) + ',0,' + (lean * sy).toFixed(4) + ',' + sy.toFixed(4) + ',' + x0.toFixed(2) + ',' + (y0 - (r.top + j * sh)).toFixed(2) + ')';
      }
      layer.style.opacity = String(1 - clamp((p - 0.86) / 0.14));
    };
    const ms = opening ? 560 : 500, t0 = performance.now();
    const step = (now) => {
      const k = Math.min(1, (now - t0) / ms);
      frame(opening ? 1 - k : k);
      if (k < 1) requestAnimationFrame(step);
      else { layer.remove(); if (opening) card.style.visibility = ''; if (done) done(); }
    };
    frame(opening ? 1 : 0);
    requestAnimationFrame(step);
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

  // ---------------------------------------------------------------- 🔊 the sound of a page turning
  const SOUND = new Audio('page_turn.wav');
  SOUND.preload = 'auto';
  /** The rustle of a sheet of newsprint going over, a little different each time, as with real paper. */
  function rustle(volume) {
    if (S.settings && S.settings.sound === false) return;
    try {
      const a = SOUND.cloneNode();
      a.volume = volume;
      a.preservesPitch = false;
      a.playbackRate = 0.93 + Math.random() * 0.14;
      a.play().catch(() => {});
    } catch (e) { /* no sound */ }
  }

  // ---------------------------------------------------------------- ✂ double-click a story: highlight it and save it
  /** The saved stories of page i, drawn as highlights with a line round them. */
  function drawMarks(layer, list, flashId) {
    layer.textContent = '';
    for (const s of list) {
      if (!s.saved) continue;
      s.r.forEach(([x, y, w, h], k) => {
        const m = el('div', 'mark' + (k === 0 ? ' tag' : '') + (s.id === flashId ? ' flash' : ''));
        m.style.left = (x * 100) + '%';
        m.style.top = (y * 100) + '%';
        m.style.width = (w * 100) + '%';
        m.style.height = (h * 100) + '%';
        layer.appendChild(m);
      });
    }
  }
  async function loadMarks(i, layer, flashId) {
    const p = S.pages[i];
    if (!p) return;
    const seq = S.seq;
    const list = await EP.stories(S.paper, S.day, p, false);
    if (seq === S.seq) drawMarks(layer, list || [], flashId);
  }
  /** Where the page picture really is inside its box (it is fitted, with a margin when the shapes differ). */
  function pictureBox(img) {
    const r = img.getBoundingClientRect();
    const nw = img.naturalWidth, nh = img.naturalHeight;
    if (!nw || !nh) return r;
    const k = Math.min(r.width / nw, r.height / nh), w = nw * k, h = nh * k;
    return { left: r.left + (r.width - w) / 2, top: r.top + (r.height - h) / 2, width: w, height: h };
  }
  function storyAt(list, fx, fy) {
    let best = null, area = Infinity, near = null, dist = 0.015;      // a click in a narrow gap: the nearest story
    for (const s of list) for (const [x, y, w, h] of s.r) {
      if (fx >= x - 0.004 && fx <= x + w + 0.004 && fy >= y - 0.004 && fy <= y + h + 0.004 && w * h < area) { area = w * h; best = s; }
      const d = Math.hypot(Math.max(x - fx, 0, fx - x - w), Math.max(y - fy, 0, fy - y - h));
      if (d < dist) { dist = d; near = s; }
    }
    return best || near;
  }
  /** A double-click on page i: the story there is saved (highlighted) — or unsaved, when it was saved already. */
  async function storyTap(i, sheet, e) {
    if (S.turning) return;
    const img = sheet.querySelector('img');
    const p = S.pages[i];
    if (!img || !img.naturalWidth || !p) return;
    const b = pictureBox(img);
    const fx = (e.clientX - b.left) / b.width, fy = (e.clientY - b.top) / b.height;
    if (fx < 0 || fy < 0 || fx > 1 || fy > 1) return;
    const list = (await EP.stories(S.paper, S.day, p, true)) || [];
    const st = storyAt(list, fx, fy);
    if (!st) {
      toast(list.length ? 'Double-click on a story (its headline, text or picture) to save it.'
        : S.replica ? 'Stories can be saved from replicas made from now on. Make today\u2019s replica again (\u2699) to save from this one.'
          : 'Could not read where the stories are on this page. Check the internet and try again.');
      return;
    }
    const r = await EP.toggleStory(S.paper, S.day, i, { id: st.id, t: st.t, r: st.r });
    if (!r || !r.ok) { toast('The story could not be saved: ' + ((r && r.error) || 'unknown')); return; }
    // every page on the screen (a story can go on over the page): its saved stories highlighted again
    document.querySelectorAll('.marks[data-page]').forEach((layer) => loadMarks(Number(layer.dataset.page), layer, r.saved ? st.id : null));
    toast(r.saved ? '\u2702 Story saved \u2022 \u{1F4DA} My papers \u203A Saved stories' : 'Removed from saved stories');
  }

  // ---------------------------------------------------------------- ⤢ one page full screen
  let MV = null;
  async function openMax(i) {
    if (MV || !total()) return;
    const v = el('div', 'maxview');
    const stage = el('div', 'mvstage'), box = el('div', 'mvpage'), img = el('img'), layer = el('div', 'marks');
    img.draggable = false;
    box.append(img, layer);
    stage.appendChild(box);
    const min = el('button', 'mvbtn mvmin', '\u2921');
    min.title = 'Back to the newspaper (Esc)';
    const pill = el('div', 'mvpill'), prev = el('button', 'mvturn', '\u25C0'), next = el('button', 'mvturn', '\u25B6'), label = el('span', 'mvlabel');
    prev.title = 'Page before (\u2190)';
    next.title = 'Page after (\u2192)';
    pill.append(prev, label, next);
    const hint = el('div', 'mvhint', 'Scroll the mouse wheel to zoom, drag to move around \u2022 double-click a story to save it');
    v.append(stage, min, pill, hint);
    document.body.appendChild(v);
    MV = { i, zoom: 1, v, stage, box, img, layer, label };
    try { if (document.documentElement.requestFullscreen) await document.documentElement.requestFullscreen(); } catch (e) { /* stays in the window */ }
    min.onclick = closeMax;
    prev.onclick = () => maxGo(-1);
    next.onclick = () => maxGo(1);
    box.addEventListener('dblclick', (e) => storyTap(MV.i, box, e));
    stage.addEventListener('wheel', (e) => { e.preventDefault(); maxZoom(MV.zoom * (e.deltaY < 0 ? 1.18 : 1 / 1.18), e.clientX, e.clientY); }, { passive: false });
    let pan = null;
    stage.addEventListener('pointerdown', (e) => { if (e.button !== 0) return; pan = { x: e.clientX, y: e.clientY, l: stage.scrollLeft, t: stage.scrollTop }; stage.classList.add('dragging'); });
    window.addEventListener('pointermove', MV.move = (e) => { if (pan) { stage.scrollLeft = pan.l - (e.clientX - pan.x); stage.scrollTop = pan.t - (e.clientY - pan.y); } });
    window.addEventListener('pointerup', MV.up = () => { pan = null; stage.classList.remove('dragging'); });
    window.addEventListener('resize', MV.resize = () => maxLayout());
    requestAnimationFrame(() => v.classList.add('on'));
    maxShow();
  }
  async function maxShow() {
    const m = MV;
    if (!m) return;
    const n = total(), sec = sectionOf(m.i);
    m.label.textContent = 'Page ' + (m.i + 1) + ' of ' + n + (sec ? '  \u2022  ' + sec : '');
    m.layer.dataset.page = String(m.i);
    m.layer.textContent = '';
    m.zoom = 1;
    const d = await picture(m.i);
    if (MV !== m) return;
    if (d) { m.img.onload = () => maxLayout(); m.img.src = d; }
    loadMarks(m.i, m.layer);
  }
  function maxLayout() {
    const m = MV;
    if (!m || !m.img.naturalWidth) return;
    const W = m.stage.clientWidth, H = m.stage.clientHeight;
    const fit = Math.min(W / m.img.naturalWidth, H / m.img.naturalHeight) * 0.98;
    m.box.style.width = Math.round(m.img.naturalWidth * fit * m.zoom) + 'px';
    m.box.style.height = Math.round(m.img.naturalHeight * fit * m.zoom) + 'px';
  }
  function maxZoom(z, cx, cy) {
    const m = MV;
    if (!m || !m.img.naturalWidth) return;
    z = Math.max(1, Math.min(5, z));
    const r = m.box.getBoundingClientRect();
    const fx = (cx - r.left) / r.width, fy = (cy - r.top) / r.height;      // the point under the mouse stays put
    m.zoom = z;
    maxLayout();
    const r2 = m.box.getBoundingClientRect();
    m.stage.scrollLeft += (r2.left + fx * r2.width) - cx;
    m.stage.scrollTop += (r2.top + fy * r2.height) - cy;
  }
  function maxGo(dir) {
    if (!MV) return;
    const t = MV.i + dir;
    if (t < 0 || t >= total()) return;
    MV.i = t;
    rustle(0.45);
    maxShow();
  }
  function closeMax() {
    const m = MV;
    if (!m) return;
    MV = null;
    window.removeEventListener('pointermove', m.move);
    window.removeEventListener('pointerup', m.up);
    window.removeEventListener('resize', m.resize);
    try { if (document.fullscreenElement) document.exitFullscreen(); } catch (e) { /* not full screen */ }
    m.v.classList.remove('on');
    setTimeout(() => m.v.remove(), 220);
    // back in the book at the page that was open full screen (a story saved there shows highlighted)
    S.page = S.spread ? m.i - (m.i % 2) : m.i;
    show();
  }

  // ---------------------------------------------------------------- ✂ saved stories
  async function showStories() {
    const list = (await EP.storyList()) || [];
    const box = $('storiesList');
    box.textContent = '';
    $('storiesTitle').textContent = '\u2702 Saved stories' + (list.length ? ' (' + list.length + ')' : '');
    if (!list.length) box.appendChild(el('div', 'small', 'No stories saved yet. Double-click a story on any page of a paper: it is highlighted, and saved here with its pictures. Double-click it again to unsave it.'));
    for (const it of list) {
      const r = el('div', 'storyrow');
      const th = el('div', 'thumb');
      const words = el('div', 'words');
      words.append(el('div', 'n', it.title), el('div', 'm', it.paper + ' \u2022 ' + pretty(it.day) + (it.pages && it.pages.length ? ' \u2022 page ' + it.pages.join(', ') : '')));
      const del = el('button', 'del', '\u2715');
      del.title = 'Delete this saved story';
      del.onclick = async (e) => {
        e.stopPropagation();
        if (!confirm('Delete the saved story \u201C' + it.title + '\u201D?')) return;
        await EP.deleteStory(it.key);
        r.remove();
        toast('Deleted');
      };
      r.append(th, words, del);
      r.onclick = () => closePop('storiesPop', () => openClip(it));
      box.appendChild(r);
      EP.storyPart(it.key, 1, true).then((u) => { if (u) th.style.backgroundImage = 'url(' + u + ')'; });
    }
    if (list.length) box.appendChild(el('div', 'small', 'Click a story to read it. \u2715 deletes it.'));
    pop('storiesPop');
  }
  let CV = null;
  async function openClip(it) {
    const v = el('div', 'clipview');
    const col = el('div', 'clipcol');
    col.append(el('h1', null, it.title), el('div', 'src', it.paper + ' \u2022 ' + pretty(it.day) + (it.pages && it.pages.length ? ' \u2022 page ' + it.pages.join(', ') : '')));
    for (let n = 1; n <= (it.parts || 1); n++) {
      const img = el('img');
      img.title = 'Click to zoom in or out';
      img.onclick = () => img.classList.toggle('big');
      col.appendChild(img);
      EP.storyPart(it.key, n, false).then((u) => { if (u) img.src = u; });
    }
    const x = el('button', 'mvbtn mvmin', '\u2715');
    x.title = 'Close (Esc)';
    x.onclick = closeClip;
    v.append(col, x);
    document.body.appendChild(v);
    CV = v;
    requestAnimationFrame(() => v.classList.add('on'));
  }
  function closeClip() {
    const v = CV;
    if (!v) return;
    CV = null;
    v.classList.remove('on');
    setTimeout(() => v.remove(), 220);
  }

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
    const marks = el('div', 'marks');
    marks.dataset.page = String(i);
    const mx = el('button', 'maxbtn', '\u2922');
    mx.title = 'Show this page full screen';
    mx.addEventListener('pointerdown', (e) => e.stopPropagation());
    mx.onclick = (e) => { e.stopPropagation(); if (!S.turning) openMax(i); };
    sheet.append(wait, img, marks, mx);
    loadMarks(i, marks);
    const d = pics.get(i);
    if (d) { img.src = d; wait.remove(); } else {
      picture(i).then((x) => { if (x) { img.src = x; wait.remove(); } else wait.textContent = 'Page ' + (i + 1) + ' could not be brought in. Check the internet.'; });
    }
    sheet.addEventListener('dblclick', (e) => storyTap(i, sheet, e));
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
    b.classList.add('turning');
    rustle(0.7);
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
    b.classList.remove('turning');
    bar();
  }
  // the mouse (or a finger on a touch screen) on the edge of the page
  let drag = null;
  // A click on the edge of the page turns it, but a double-click there saves the story under it (stories in the outer
  // column sit on the edge): so the turn waits a moment to see whether a second click follows.
  let edgeClick = null;
  function down(e) {
    if (S.turning || anyZoomed() || !total()) return;
    const b = $('book'), r = b.getBoundingClientRect();
    const x = e.clientX - r.left, y = e.clientY - r.top;
    if (edgeClick && performance.now() - edgeClick.t < 450 && Math.hypot(x - edgeClick.x, y - edgeClick.y) < 24) {
      clearTimeout(edgeClick.timer);           // the second click of a double-click: no turn, no drag
      edgeClick = null;
      drag = null;
      return;
    }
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
    if (!d.started) {                                         // a click on the page edge turns it too (unless a second click follows)
      const dir = d.fwd ? 1 : -1;
      edgeClick = { t: performance.now(), x: d.sx, y: d.sy, timer: setTimeout(() => { edgeClick = null; turn(dir); }, 430) };
      return;
    }
    const c = d.c, x = c.px, y = c.py;
    const mid = (c.cx + c.done) / 2;
    const over = d.v < -600 || (d.v < 600 && x < mid);
    const tx = over ? c.done : c.cx, ty = c.cy;
    animate(320, (t) => pull(c, x + (tx - x) * t, y + (ty - y) * t), () => finish(c, c.forward === over));
  }

  // ---------------------------------------------------------------- sections, date, settings
  const popFrom = {};
  function pop(id) {
    const p = $(id);
    popFrom[id] = { ...lastPress };
    p.hidden = false;
    const card = p.querySelector('.popcard');
    if (card) genie(card, popFrom[id].x, popFrom[id].y, true);
  }
  function closePop(id, after) {
    const p = $(id);
    if (p.hidden) { if (after) after(); return; }
    const card = p.querySelector('.popcard');
    const to = popFrom[id] || lastPress;
    if (!card) { p.hidden = true; if (after) after(); return; }
    p.classList.add('closing');
    genie(card, to.x, to.y, false, () => { p.hidden = true; p.classList.remove('closing'); card.style.visibility = ''; if (after) after(); });
  }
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
    $('setSound').checked = S.settings.sound !== false;
    $('setDelete').textContent = '\u{1F9F9} Delete saved papers (' + (await EP.savedMb()) + ' MB)';
    pop('settingsPop');
  }

  // ---------------------------------------------------------------- ☰ the menu with every newspaper
  function openMenu() {
    const list = $('drawerList');
    list.textContent = '';
    let n = 0;
    const item = (label, color, on, fn) => {
      const b = el('button', 'ditem' + (on ? ' on' : ''));
      const dot = el('span', 'dot');
      dot.style.background = color;
      b.append(dot, el('span', null, label));
      if (on) b.style.background = color;
      b.style.animationDelay = Math.min(18, n++) * 22 + 120 + 'ms';
      b.onclick = () => closeMenu(fn);
      list.appendChild(b);
      return b;
    };
    const group = (t) => { const g = el('div', 'dgroup', t); list.appendChild(g); };
    item('\u{1F4DA}  My papers', '#0F766E', false, () => showLibrary());
    group('PRINTED E-PAPER');
    item('\u{1F1EE}\u{1F1F3}  The Telegraph', '#0F172A', isTelegraph() && total() > 0, () => choosePaper('telegraph_in'));
    let last = '';
    for (const p of S.papers) {
      if (p.id === 'telegraph_in') continue;
      if (p.cc !== last) { last = p.cc; group(flagOf(p.cc) + '  ' + p.country.toUpperCase() + '  \u2022  REPLICA'); }
      item(p.name, p.color || '#475569', p.id === S.paper && total() > 0, () => choosePaper(p.id));
    }
    const d = $('drawer');
    d.classList.remove('closing');
    d.hidden = false;
    const on = list.querySelector('.ditem.on');
    if (on) list.scrollTop = Math.max(0, on.offsetTop - list.clientHeight / 3);
  }
  function closeMenu(after) {
    const d = $('drawer');
    if (d.hidden) { if (after) after(); return; }
    d.classList.add('closing');
    setTimeout(() => { d.hidden = true; d.classList.remove('closing'); if (after) after(); }, 240);
  }
  async function choosePaper(id) {
    S.paper = id;
    S.settings = await EP.setSetting('paper', id);
    pics.clear();
    open(null);
  }

  // ---------------------------------------------------------------- 📚 my papers: every paper kept on this PC
  const covers = new Map();      // the front pages as short blob: addresses (so the Genie can copy them cheaply)
  async function coverUrl(ed, day) {
    const k = ed + '/' + day;
    if (covers.has(k)) return covers.get(k);
    const d = await EP.cover(ed, day);
    if (!d) return '';
    const comma = d.indexOf(','), bin = atob(d.slice(comma + 1)), bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
    const blob = new Blob([bytes], { type: d.slice(5, d.indexOf(';')) });
    const u = URL.createObjectURL(blob);
    covers.set(k, u);
    return u;
  }
  async function showLibrary() {
    const list = await EP.library();
    const box = $('libList');
    box.textContent = '';
    $('libTitle').textContent = '\u{1F4DA} My papers (' + list.length + ')';
    const nStories = ((await EP.storyList()) || []).length;
    const sr = el('div', 'row storiesrow');
    sr.append(el('span', null, '\u2702  Saved stories'), el('span', null, nStories ? nStories + (nStories === 1 ? ' story' : ' stories') : 'none yet'));
    sr.onclick = () => closePop('libraryPop', showStories);
    box.appendChild(sr);
    if (!list.length) box.appendChild(el('div', 'small', 'No papers are kept on this PC yet. Open a newspaper and it is kept here.'));
    let day = '', shelf = null;
    for (const it of list) {
      if (it.day !== day) { day = it.day; box.appendChild(el('div', 'shelfday', pretty(day))); shelf = el('div', 'shelf'); box.appendChild(shelf); }
      const c = el('div', 'cover');
      const img = el('div', 'img');
      const del = el('button', 'del', '\u2715');
      del.title = 'Delete from this PC';
      del.onclick = async (e) => {
        e.stopPropagation();
        if (!confirm('Delete ' + it.name + ' of ' + pretty(it.day) + ' from this PC?')) return;
        await EP.deleteIssue(it.ed, it.day);
        c.remove();
        toast('Deleted');
      };
      c.append(img, del, el('div', 'n', it.name), el('div', 'm', (it.replica ? 'Replica' : 'Printed e-paper') + ' \u2022 ' + it.pages + ' pages'));
      c.onclick = () => closePop('libraryPop', () => openSaved(it));
      shelf.appendChild(c);
      coverUrl(it.ed, it.day).then((u) => { if (u) img.style.backgroundImage = 'url(' + u + ')'; });
    }
    if (list.length) box.appendChild(el('div', 'small', 'Click a paper to read it. \u2715 deletes it from this PC.'));
    pop('libraryPop');
  }
  async function openSaved(it) {
    S.paper = it.paper;
    S.settings = await EP.setSetting('paper', it.paper);
    if (!it.replica) { S.settings = await EP.setSetting('edition', it.ed); S.ed = it.ed; }
    pics.clear();
    open(it.day);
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
    $('btnMenu').onclick = openMenu;
    $('btnLibrary').onclick = showLibrary;
    $('drawerX').onclick = () => closeMenu();
    $('drawer').addEventListener('click', (e) => { if (e.target === $('drawer')) closeMenu(); });
    $('setPdf').onclick = savePdf;
    $('setRemake').onclick = async () => { closePop('settingsPop'); pics.clear(); S.seq++; showMessage('\u{1F5DE}\uFE0F\n\nMaking today\u2019s ' + paperName() + ' again\u2026'); const seq = ++S.seq; S.making = seq; const m = await EP.remakeReplica(S.paper); S.making = 0; if (seq === S.seq) { if (m && m.ok) open(null); else showMessage((m && m.error) || 'The replica could not be made.', true); } };
    applyLook();
    matchMedia('(prefers-color-scheme: dark)').addEventListener('change', applyLook);
    const sel = $('setEdition');
    for (const e of S.editions) { const o = el('option', null, e.name); o.value = e.id; sel.appendChild(o); }
    $('about').textContent = 'The Telegraph, exactly as it was printed, from the paper\u2019s own e-paper (main paper only). '
      + 'Every other newspaper (\u{1F4F0}) is a replica: the app reads the paper\u2019s own website in a hidden window and sets it '
      + 'as printed pages, using only what the website shows for free. Drag the edge of a page '
      + '(or click \u25B6, or press \u2192) to turn it. Click \u2922 on a page to see it full screen (scroll to zoom, drag to move around). '
      + 'Double-click a story to save it: it is highlighted, and kept in \u{1F4DA} My papers \u203A Saved stories; double-click it again to unsave it. '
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
    $('setSound').onchange = async (e) => { S.settings = await EP.setSetting('sound', e.target.checked); if (e.target.checked) rustle(0.7); };
    $('setDelete').onclick = async () => {
      if (!confirm('Delete every saved paper from this PC? Today\u2019s paper is brought in again when you open it.')) return;
      await EP.deleteSaved(); pics.clear(); closePop('settingsPop'); toast('Saved papers deleted'); open(S.wantDay);
    };
    document.querySelectorAll('[data-close]').forEach((b) => { b.onclick = () => closePop(b.dataset.close); });
    document.querySelectorAll('.pop').forEach((p) => p.addEventListener('click', (e) => { if (e.target === p) closePop(p.id); }));
    const b = $('book');
    b.addEventListener('pointerdown', down);
    window.addEventListener('pointermove', move);
    window.addEventListener('pointerup', up);
    document.addEventListener('keydown', (e) => {
      if (CV) { if (e.key === 'Escape') closeClip(); return; }
      if (MV) {
        if (e.key === 'Escape') closeMax();
        else if (e.key === 'ArrowRight' || e.key === 'PageDown' || e.key === ' ') { e.preventDefault(); maxGo(1); }
        else if (e.key === 'ArrowLeft' || e.key === 'PageUp') { e.preventDefault(); maxGo(-1); }
        return;
      }
      if (!document.querySelector('.pop:not([hidden])')) {
        if (e.key === 'ArrowRight' || e.key === 'PageDown' || e.key === ' ') { e.preventDefault(); turn(1); }
        else if (e.key === 'ArrowLeft' || e.key === 'PageUp') { e.preventDefault(); turn(-1); }
        else if (e.key === 'Escape') document.querySelectorAll('.npage.zoom').forEach((z) => z.classList.remove('zoom'));
      } else if (e.key === 'Escape') document.querySelectorAll('.pop:not([hidden])').forEach((p) => closePop(p.id));
      if (e.key === 'Escape' && !$('drawer').hidden) closeMenu();
    });
    window.addEventListener('resize', () => {
      if (S.turning || !total()) return;
      const w = wide();
      fitBook();
      if (w !== S.spread) { S.spread = w; if (w) S.page -= S.page % 2; fitBook(); show(); }
    });
    // nothing is brought in or saved until a newspaper is chosen: the app opens on the menu of papers
    $('title').textContent = 'World Newspaper';
    $('sub').textContent = 'Choose a newspaper';
    showMessage('\u{1F5DE}\uFE0F\n\nChoose a newspaper from the \u2630 menu.\n\nNothing is downloaded or saved until you click a paper.\nPapers you have opened are kept in \u{1F4DA} My papers.');
    openMenu();
  }
  start();
})();
