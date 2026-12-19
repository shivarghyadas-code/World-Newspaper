'use strict';
/* World Newspaper screen: list by date on the left, the saved key points on the right. */
(function () {
  const $ = (id) => document.getElementById(id);
  // Every pop-up grows out of the button you pressed and shrinks back into it (like an iPhone app and its icon).
  const lastPress = { x: innerWidth / 2, y: innerHeight / 2 };
  document.addEventListener('pointerdown', (e) => { lastPress.x = e.clientX; lastPress.y = e.clientY; }, true);
  function setOrigin(p) {
    const card = p.querySelector('.popcard, .drawer, img') || p;
    const r = card.getBoundingClientRect();
    card.style.transformOrigin = (lastPress.x - r.left) + 'px ' + (lastPress.y - r.top) + 'px';
  }
  // ---- the macOS Genie effect: a pop-up pours out of the button you pressed and pours back into it.
  // A picture of the pop-up is drawn bent through a funnel, strip by strip (same shape as the phone's Genie.java).
  const OPEN_MS = 560, CLOSE_MS = 500;
  const genieCache = new Map();          // pop-up id -> its last picture
  const cardOf = (p) => p.querySelector('.popcard, .drawer');
  function targetFor(p) {
    if (p.id === 'drawer') { const b = $('btnMenu').getBoundingClientRect(); return { x: b.left + b.width / 2, y: b.top + b.height / 2 }; }
    return p._from || { x: lastPress.x, y: lastPress.y };
  }
  function loadImg(src) {
    return new Promise((res) => { const i = new Image(); i.onload = () => res(i); i.onerror = () => res(null); i.src = src; });
  }
  async function snap(p) {
    const c = cardOf(p);
    if (!c || p.hidden) return null;
    const r = c.getBoundingClientRect();
    const src = await KN.capture({ x: r.left, y: r.top, width: r.width, height: r.height });
    const img = src ? await loadImg(src) : null;
    if (img) genieCache.set(p.id, img);
    return img;
  }
  const clamp = (x) => (x < 0 ? 0 : x > 1 ? 1 : x);
  const smooth = (x) => x * x * (3 - 2 * x);
  function genieFrame(g, img, R, t, p) {
    const W = R.width, H = R.height, cx = R.left + W / 2, tip = 16;
    const up = t.y < R.top + H / 2;                          // the button is above the pop-up's middle
    const D = Math.max(1, up ? R.top + H - t.y : t.y - R.top);
    const a = smooth(clamp(p / 0.4));                        // 1st: the sides curve into a funnel
    const bb = clamp((p - 0.25) / 0.75), b = bb * bb;        // 2nd: it slides into the button, faster and faster
    const N = Math.min(240, Math.max(40, Math.round(H / 3)));
    const ys = [], ws = [], cs = [];
    for (let j = 0; j <= N; j++) {
      const yo = R.top + H * j / N;
      const u0 = up ? yo - t.y : t.y - yo;
      const u = u0 >= 0 ? Math.max(u0 - b * D, 0) : u0 * (1 - b);
      ys.push(up ? t.y + u : t.y - u);
      const s = smooth(clamp(Math.max(u, 0) / D));
      const fw = tip + (W - tip) * s, fx = t.x + (cx - t.x) * s;
      ws.push(W + (fw - W) * a);
      cs.push(cx + (fx - cx) * a);
    }
    g.globalAlpha = 1 - clamp((p - 0.86) / 0.14);
    const ih = img.naturalHeight, iw = img.naturalWidth;
    for (let j = 0; j < N; j++) {
      const h = ys[j + 1] - ys[j];
      if (h < 0.05) continue;
      const w = (ws[j] + ws[j + 1]) / 2, c = (cs[j] + cs[j + 1]) / 2;
      g.drawImage(img, 0, ih * j / N, iw, ih / N, c - w / 2, ys[j], w, h + 0.6);
    }
  }
  function genie(img, R, t, opening) {
    return new Promise((done) => {
      const cv = document.createElement('canvas'), dpr = devicePixelRatio || 1;
      cv.className = 'genie';
      cv.width = innerWidth * dpr; cv.height = innerHeight * dpr;
      document.body.appendChild(cv);
      const g = cv.getContext('2d');
      g.imageSmoothingQuality = 'high';
      const ms = opening ? OPEN_MS : CLOSE_MS, t0 = performance.now();
      const step = (now) => {
        const k = clamp((now - t0) / ms), p = opening ? 1 - k : k;
        g.setTransform(1, 0, 0, 1, 0, 0);
        g.clearRect(0, 0, cv.width, cv.height);
        g.setTransform(dpr, 0, 0, dpr, 0, 0);
        genieFrame(g, img, R, t, p);
        if (k < 1) requestAnimationFrame(step); else { cv.remove(); done(); }
      };
      requestAnimationFrame(step);
    });
  }
  new MutationObserver((ms) => {
    for (const m of ms) {
      const p = m.target;
      if (m.attributeName !== 'hidden' || !p.classList || !p.classList.contains('pop')) continue;
      if (p.hidden) { p.classList.remove('genie-in', 'genie-shown', 'genie-out'); continue; }
      if (p.id !== 'drawer') p._from = { x: lastPress.x, y: lastPress.y };
      const img = genieCache.get(p.id), card = cardOf(p);
      if (img && card) {
        p.classList.add('genie-in');                          // the real pop-up waits, hidden, while the picture pours out
        requestAnimationFrame(async () => {
          await genie(img, card.getBoundingClientRect(), targetFor(p), true);
          p.classList.replace('genie-in', 'genie-shown');
          setTimeout(() => snap(p), 120);                     // a fresh picture for next time
        });
      } else {
        if (p.id !== 'drawer') setOrigin(p);                  // first time: it grows from the button, then is pictured
        setTimeout(() => snap(p), 520);
      }
    }
  }).observe(document.body, { attributes: true, subtree: true, attributeFilter: ['hidden'] });

  /** Pop-ups pour back into the button they came from (the Genie effect). */
  async function closePop(p) {
    if (!p || p.hidden || p.classList.contains('closing') || p._closing) return;
    p._closing = true;
    const card = cardOf(p);
    const R = card ? card.getBoundingClientRect() : null;
    const img = card ? await snap(p) : null;
    const t = targetFor(p);
    if (img) {
      p.classList.add('genie-out');
      genie(img, R, t, false).then(() => { if (p.id === 'drawer') $('btnMenu').classList.remove('spin'); });   // then the lines turn back
    } else if (p.id === 'drawer') {
      const b = $('btnMenu').getBoundingClientRect();
      card.style.transformOrigin = (b.left + b.width / 2) + 'px ' + (b.top + b.height / 2) + 'px';
      setTimeout(() => $('btnMenu').classList.remove('spin'), 300);
    }
    p.classList.add('closing');
    setTimeout(() => { p.hidden = true; p.classList.remove('closing'); p._closing = false; }, img ? 200 : (p.id === 'drawer' ? 320 : 270));
  }
  let topics = [], settings = {}, filter = null, starred = false, wordsMode = false, binMode = false, selected = null, items = [], busy = false, version = '';
  const binSel = new Set();          // 🗑️ Deleted page: stories selected (hold one, then click more)
  let binSelecting = false, selPage = '', showSelBar = () => {};

  /** The bar at the top of a news page. Deleted page: "N deleted stories · Delete all forever" (always there).
   *  Every page: hold a story to select it, click more, then "N selected · ✕ · Delete" (Deleted page: "Delete forever"). */
  function selectBar(list, items, inBin) {
    for (const id of [...binSel]) if (!items.some((n) => n.id === id)) binSel.delete(id);
    if (!binSel.size) binSelecting = false;
    const bar = el('div', 'binbar' + (inBin ? '' : ' floating'));
    const count = el('span', '');
    const cancel = el('button', 'btn', '\u2715');
    cancel.title = 'Stop selecting';
    const all = el('button', 'btn danger', '');
    showSelBar = () => {
      bar.hidden = !inBin && !binSelecting;
      cancel.hidden = !binSelecting;
      if (binSelecting) {
        count.textContent = binSel.size + ' selected';
        all.textContent = inBin ? '\u{1F5D1}\uFE0F Delete forever' : '\u{1F5D1}\uFE0F Delete';
      } else {
        count.textContent = items.length + (items.length === 1 ? ' deleted story' : ' deleted stories') + ' \u2014 hold one to select';
        all.textContent = '\u{1F5D1}\uFE0F Delete all forever';
      }
    };
    cancel.onclick = () => { binSel.clear(); binSelecting = false; markPicked(); showSelBar(); };
    all.onclick = async () => {
      const keep = ' Your saved words and their meanings stay.';
      if (binSelecting) {
        const ids = [...binSel], n = ids.length;
        const many = n + (n === 1 ? ' selected story' : ' selected stories');
        const yes = inBin
          ? await glassAsk('\u{1F5D1}\uFE0F Delete forever?', many + ' will be removed for good, here and on your phone. They can\u2019t be restored after this.' + keep, 'Delete', 'Cancel')
          : await glassAsk('\u{1F5D1}\uFE0F Delete ' + n + (n === 1 ? ' story?' : ' stories?'), 'They move to \u{1F5D1}\uFE0F Deleted (in the \u2630 menu), where you can restore them or delete them forever.' + keep, 'Delete', 'Cancel');
        if (!yes) return;
        const k = inBin ? await KN.removeNews(ids) : await KN.trashNews(ids);
        binSel.clear(); binSelecting = false;
        toast(inBin ? 'Deleted ' + k + (k === 1 ? ' story' : ' stories') + ' forever' : 'Moved ' + k + (k === 1 ? ' story' : ' stories') + ' to Deleted');
        if (!inBin && selected && ids.includes(selected)) closeArticle();
        reload();
        return;
      }
      const n = items.length;
      const yes = await glassAsk('\u{1F5D1}\uFE0F Delete all forever?', 'All ' + n + (n === 1 ? ' deleted story' : ' deleted stories')
        + ' will be removed for good, here and on your phone. They can\u2019t be restored after this.' + keep, 'Delete all', 'Cancel');
      if (!yes) return;
      const k = await KN.emptyBin();
      toast('Deleted ' + k + (k === 1 ? ' story' : ' stories') + ' forever');
      reload();
    };
    bar.appendChild(count);
    const right = el('span', 'binbtns');
    right.appendChild(cancel);
    right.appendChild(all);
    bar.appendChild(right);
    showSelBar();
    list.appendChild(bar);
  }

  function markPicked() {
    for (const c of document.querySelectorAll('#list .card[data-id]')) c.classList.toggle('picked', binSelecting && binSel.has(Number(c.dataset.id)));
  }

  /** Hold a story for half a second to select it for deleting; while selecting, a click adds or takes out. */
  function selectable(c, n) {
    let hold = null, held = false;
    c.addEventListener('pointerdown', (e) => {
      if (e.button !== 0) return;
      held = false;
      hold = setTimeout(() => {
        hold = null; held = true;
        binSelecting = true; binSel.add(n.id);
        markPicked(); showSelBar();
      }, 500);
    });
    for (const ev of ['pointerup', 'pointerleave', 'pointercancel']) c.addEventListener(ev, () => { clearTimeout(hold); hold = null; });
    c.addEventListener('click', (e) => {
      if (held) { held = false; e.stopImmediatePropagation(); e.preventDefault(); return; }
      if (binSelecting) {
        e.stopImmediatePropagation(); e.preventDefault();
        if (!binSel.delete(n.id)) binSel.add(n.id);
        if (!binSel.size) binSelecting = false;
        markPicked(); showSelBar();
      }
    }, true);
    return c;
  }

  const numbered = (m) => {
    const ls = String(m || '').split('\n').map((l) => l.trim().replace(/^\d+[.)]\s*/, '')).filter(Boolean);
    return ls.length <= 1 ? (ls[0] || '') : ls.map((l, i) => (i + 1) + '. ' + l).join('\n');
  };

  /** Numbered meanings, one per line; the one that fits the story is yellow. */
  function meaningNode(w, emptyText) {
    const ls = String(w.meaning || '').split('\n').map((l) => l.trim().replace(/^\d+[.)]\s*/, '')).filter(Boolean);
    const d = el('div', 'm');
    if (!ls.length) {
      if (w.best === -2) { d.textContent = '\u23F3 Finding the Bengali meaning\u2026'; d.classList.add('pending'); return d; }
      d.textContent = emptyText;
      return d;
    }
    if (ls.length === 1) { d.textContent = ls[0]; return d; }
    ls.forEach((l, i) => d.appendChild(el('span', 'mline' + (i === w.best ? ' best' : ''), (i + 1) + '. ' + l + (i === w.best ? '  \u2714' : ''))));
    return d;
  }

  /** Mends stories saved before the text repair existed (same rules as the collector). */
  function fix(t) {
    let s = String(t || '').replace(/(?<=[a-z0-9%)\]"\u201D\u2019])([.!?])(?=[A-Z][a-z])/g, '$1 ').replace(/(?<=[a-z]),(?=[A-Za-z])/g, ', ')
      .replace(/(?<=\b[A-Za-z]{2,40}) s(?=\s+[a-z])/g, '\u2019s').replace(/\b(don|doesn|didn|isn|wasn|aren|weren|can|couldn|shouldn|wouldn|won|haven|hasn|hadn) t\b/gi, '$1\u2019t');
    const b = /^(?:By|BY|Written by)\s+(?:(?!(?:The|A|An|In|On|At|As|This|That|It|For|With|After|Amid|Scientists|Researchers)\b)[A-Z][A-Za-z.'\u2019-]*\s*){1,4}(?:[|,:\-\u2013\u2014]\s*)?/.exec(s);
    if (b && s.length - b[0].length > 40) s = s.slice(b[0].length);
    const d = /^(?:[A-Z][a-z]+(?:\s[A-Z][a-z]+)?)\s?(?:\([A-Za-z]{2,8}\))?\s?:\s+(?=[A-Z])/.exec(s);
    if (d && d[0].length < 40 && s.length - d[0].length > 40) s = s.slice(d[0].length);
    return s;
  }

  function el(tag, cls, text) {
    const e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text != null) e.textContent = text;
    return e;
  }
  const topic = (id) => topics.find((t) => t.id === id)
    || (id === 'research' ? { id, name: 'My research', short: 'Research', emoji: '\u{1F50E}', color: '#0D9488' }
      : { id, name: id, short: id, emoji: '\u{1F4F0}', color: '#475569' });
  const pad = (n) => String(n).padStart(2, '0');
  const dayOf = (t) => { const d = new Date(t); return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()); };
  const daysAgo = (n) => { const d = new Date(); d.setDate(d.getDate() - n); return dayOf(d.getTime()); };
  const clock = (t) => new Date(t).toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit', hour12: true });
  function dayLabel(day) {
    const [y, m, d] = day.split('-').map(Number);
    const pretty = new Date(y, m - 1, d).toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric' });
    if (day === daysAgo(0)) return 'Today • ' + pretty;
    if (day === daysAgo(1)) return 'Yesterday • ' + pretty;
    return pretty;
  }
  function when(t) {
    if (!t) return '';
    const d = dayOf(t);
    if (d === daysAgo(0)) return 'today ' + clock(t);
    if (d === daysAgo(1)) return 'yesterday ' + clock(t);
    return new Date(t).toLocaleDateString('en-GB', { day: 'numeric', month: 'short' }) + ', ' + clock(t);
  }
  const timeLabel = (h, m) => { const d = new Date(); d.setHours(h, m, 0, 0); return clock(d.getTime()); };

  /** "News deleted — Undo" for a few seconds after a delete. */
  function undo(id) {
    const t = $('toast');
    t.textContent = '\u{1F5D1}\uFE0F News deleted  ';
    const b = el('button', 'undo', 'UNDO');
    b.onclick = async () => { await KN.restore(id); t.hidden = true; reload(); toast('Restored'); };
    t.appendChild(b);
    t.hidden = false;
    clearTimeout(toast.timer);
    toast.timer = setTimeout(() => closePop(t), 7000);
  }

  function toast(msg) {
    const t = $('toast');
    t.textContent = msg;
    t.hidden = false;
    clearTimeout(toast.timer);
    toast.timer = setTimeout(() => closePop(t), 3500);
  }

  // ---------------------------------------------------------------- status line

  function syncText() {
    if (!String(settings.sync_repo || '').includes('/') || !String(settings.sync_token || '').trim()) return 'Not set up yet.';
    if (settings.sync_note) return settings.sync_note;
    return settings.last_sync ? 'Last synced ' + when(settings.last_sync) + '.' : 'Not synced yet.';
  }

  function summary() {
    const next = 'Next: ' + timeLabel(settings.hour, settings.minute) + ' daily';
    if (!settings.last_time) return 'Not collected yet • ' + next;
    const synced = settings.sync_token && settings.last_sync && !settings.sync_note ? ' \u2022 \u{1F504} synced' : '';
    const s = 'Updated ' + when(settings.last_time) + ' \u2022 ' + settings.last_count + ' new \u2022 ' + next + synced;
    return settings.last_note ? s + '\n' + settings.last_note : s;
  }
  /**
   * The main screen shows a status line only while news is being collected. The full status (last update, how many,
   * next time, sync, what was skipped) is at the top of Settings.
   */
  function showStatus(text) {
    $('status').textContent = '';
    $('status').hidden = true;          // everything shows inside the ↻ icon instead
    const s = $('setStatus');
    if (s) s.textContent = busy ? '⏳ ' + (text || 'Collecting today’s news…') : summary();
  }

  // ---------------------------------------------------------------- list

  /**
   * A soft "tick" when the mouse moves from one ☰ menu item to the next (Windows; made by the app, no sound file):
   * a tiny pitch-dropping click, like a watch crown.
   */
  let tickCtx = null, lastTick = 0, tickOn = null;
  function tick() {
    const now = performance.now();
    if (now - lastTick < 45) return;          // a fast sweep over many items doesn't buzz
    lastTick = now;
    try {
      tickCtx = tickCtx || new AudioContext();
      if (tickCtx.state === 'suspended') tickCtx.resume();
      const t = tickCtx.currentTime, o = tickCtx.createOscillator(), g = tickCtx.createGain(), f = tickCtx.createBiquadFilter();
      o.type = 'triangle';
      o.frequency.setValueAtTime(2300, t);
      o.frequency.exponentialRampToValueAtTime(1300, t + 0.035);
      f.type = 'highpass'; f.frequency.value = 700;
      g.gain.setValueAtTime(0.0001, t);
      g.gain.exponentialRampToValueAtTime(0.07, t + 0.003);
      g.gain.exponentialRampToValueAtTime(0.0001, t + 0.045);
      o.connect(f); f.connect(g); g.connect(tickCtx.destination);
      o.start(t); o.stop(t + 0.05);
    } catch (e) { /* no sound device: stay quiet */ }
  }
  document.addEventListener('pointerover', (e) => {
    if (e.pointerType !== 'mouse') return;
    const it = e.target.closest && e.target.closest('#drawer .ditem, #drawer #btnResearch');
    if (it === tickOn) return;
    tickOn = it;
    if (it) tick();
  });

  /**
   * The topic filters live in the ☰ menu (a glass panel that slides in from the left). Above the list only a small
   * tag shows what is being shown ("🚀 Space ✕"). My words has its own 📖 button in the top bar.
   */
  /** The Backup controls (PDF by dates with or without pictures, text file): in Settings and in the ☰ menu. */
  function buildBackup(s5) {
    s5.appendChild(el('div', 'small', 'Save as a PDF: everything (news by section, each with its words, and all your words at the '
      + 'end), only the news, or only your words with their Bengali meanings.'));
    // the news of the days you choose (From \u2192 To), with or without its pictures
    const range = el('div', 'pdfrange');
    const fromIn = document.createElement('input'), toIn = document.createElement('input');
    fromIn.type = toIn.type = 'date';
    fromIn.className = toIn.className = 'field datef';
    range.appendChild(el('span', 'small', 'News from'));
    range.appendChild(fromIn);
    range.appendChild(el('span', 'small', 'to'));
    range.appendChild(toIn);
    s5.appendChild(range);
    KN.days().then((ds) => {
      const t = todayStr();
      const first = ds && ds.length ? ds[ds.length - 1][0] : t, last = ds && ds.length ? ds[0][0] : t;
      fromIn.value = first; toIn.value = last > t ? last : t;
      fromIn.max = toIn.max = t;
    });
    const picsOn = el('label', 'pdfpics');
    const pc = document.createElement('input');
    pc.type = 'checkbox';
    pc.checked = true;
    picsOn.appendChild(pc);
    picsOn.appendChild(el('span', '', ' \u{1F5BC}\uFE0F Include the pictures'));
    s5.appendChild(picsOn);
    const pdfRow = el('div', 'pdfrow');
    for (const [mode, label] of [['all', '\u{1F4DA} Everything'], ['news', '\u{1F4F0} Only the news'], ['words', '\u{1F4D6} Only my words']]) {
      const b = el('button', mode === 'all' ? 'btn fill' : 'btn', label);
      b.title = mode === 'all' ? 'News of these dates, with their words' : mode === 'news' ? 'News of these dates, without the words'
        : 'All my words with their Bengali meanings';
      b.onclick = async () => {
        let from = fromIn.value, to = toIn.value;
        if (mode !== 'words' && from && to && from > to) { [from, to] = [to, from]; fromIn.value = from; toIn.value = to; }
        b.textContent = 'Making the PDF\u2026';
        const r = await KN.exportPdf(mode, mode === 'words' ? {} : { from, to, pics: pc.checked });
        b.textContent = label;
        if (!r) return;
        const text = typeof r === 'string' ? r : r.text;
        if (text) toast(text);
        if (r.ids && r.ids.length) {
          // the news is in the PDF now: remove it from the app to free the space? (asked every time)
          const yes = await glassAsk('\u{1F5D1}\uFE0F Remove the exported news?',
            r.count + (r.count === 1 ? ' story' : ' stories') + ' from ' + prettyDate(from) + ' to ' + prettyDate(to)
            + ' are in the PDF now. Remove them from the app to free space? They will be removed from your phone too. '
            + 'Your saved words and their meanings stay.', 'Remove', 'Keep');
          if (yes) { const n = await KN.removeNews(r.ids); toast('Removed ' + n + (n === 1 ? ' story' : ' stories') + ' \u2014 they are in your PDF'); reload(); }
        }
      };
      pdfRow.appendChild(b);
    }
    s5.appendChild(pdfRow);
    const exp = el('button', 'btn', 'Export as a text file');
    exp.style.marginLeft = '8px';
    exp.onclick = async () => { const m = await KN.exportAll(); if (m) toast(m); };
    s5.appendChild(exp);
  }

  const todayStr = () => { const d = new Date(); return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0'); };
  const prettyDate = (s) => (s ? new Date(s + 'T12:00:00').toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '');

  /** A glass question box (grows from the button, like every pop-up): resolves true for yes, false for no. */
  function glassAsk(title, text, yes, no) {
    return new Promise((done) => {
      const p = el('div', 'pop');
      p.id = 'askPop';
      p.hidden = true;
      const card = el('div', 'popcard askcard');
      card.appendChild(el('div', 'pophead', title));
      card.appendChild(el('div', 'asktext', text));
      const row = el('div', 'askrow');
      const bn = el('button', 'btn', no), by = el('button', 'btn fill', yes);
      row.appendChild(bn); row.appendChild(by);
      card.appendChild(row);
      p.appendChild(card);
      document.body.appendChild(p);
      const end = (v) => { closePop(p); setTimeout(() => p.remove(), 900); done(v); };
      by.onclick = () => end(true);
      bn.onclick = () => end(false);
      p.addEventListener('click', (e) => { if (e.target === p) end(false); });
      requestAnimationFrame(() => { p.hidden = false; });
    });
  }

  // the ☰ menu's Backup: the PDF window (dates, pictures) and the text file
  $('dPdf').onclick = () => {
    closePop($('drawer'));
    setTimeout(() => {
      const b = $('backupBody');
      b.textContent = '';
      buildBackup(b);
      $('backupPop').hidden = false;
    }, 380);
  };
  $('dTxt').onclick = async () => {
    closePop($('drawer'));
    const m = await KN.exportAll();
    if (m) toast(m);
  };

  /** Is a topic switched on? films, business, crime and Kolkata use the turned-round switches (on = saved). */
  function topicOn(id) {
    switch (id) {
      case 'films': return !settings.b_ent;
      case 'business': return !settings.b_biz;
      case 'crime': return !settings.b_crime;
      case 'kolkata': return !!settings.bengal;
      default: return !!settings['topic_' + id];
    }
  }

  function buildChips() {
    const box = $('drawerItems');
    box.textContent = '';
    let current = null;
    const add = (label, on, color, fn) => {
      const c = el('button', 'ditem' + (on ? ' on' : ''));
      c.appendChild(el('span', 'dtext', label));       // its own box, so it can glide to the right edge on hover
      if (on) { c.style.background = color; current = { label, color }; }
      c.onclick = () => {
        // the chosen item blooms, the menu slides away, then the list springs forward
        c.classList.add('bloom');
        setTimeout(() => {
          closePop($('drawer'));
          $('btnMenu').classList.remove('open');
          fn();
          const l = $('list');
          l.classList.remove('appear'); void l.offsetWidth; l.classList.add('appear');
        }, 170);
      };
      box.appendChild(c);
    };
    add('All', !filter && !starred && !wordsMode && !binMode, '#1E3A8A', () => { filter = null; starred = false; wordsMode = false; binMode = false; buildChips(); reload(); });
    for (const t of topics) {
      // the menu shows the topics switched on in Settings (also films, business, crime, Kolkata);
      // a switched-off topic keeps its stories, hidden until it is switched on again
      if (t.id === 'research' || (!topicOn(t.id) && filter !== t.id)) continue;
      add(t.emoji + ' ' + t.short, filter === t.id && !starred && !wordsMode && !binMode, t.color, () => { filter = t.id; starred = false; wordsMode = false; binMode = false; buildChips(); reload(); });
    }
    add('\u2605 Starred', starred && !wordsMode && !binMode, '#D97706', () => { starred = true; filter = null; wordsMode = false; binMode = false; buildChips(); reload(); });
    add('\u{1F50E} My research', filter === 'research' && !starred && !wordsMode && !binMode, '#0D9488', () => { filter = 'research'; starred = false; wordsMode = false; binMode = false; buildChips(); reload(); });
    add('\u{1F4D6} My words', wordsMode, '#0F766E', () => { wordsMode = true; binMode = false; starred = false; filter = null; buildChips(); reload(); });
    add('\u{1F5D1}\uFE0F Deleted', binMode, '#64748B', () => { binMode = true; wordsMode = false; starred = false; filter = null; buildChips(); reload(); });

    // the small tag above the list (nothing when showing all news)
    const tag = $('chips');
    tag.textContent = '';
    $('btnWords').classList.toggle('on', wordsMode);
    if (!wordsMode && !binMode) {
      const rp = el('button', 'chip', '\u{1F4F0} Read as newspaper');
      rp.title = 'Read the paper as pages that turn';
      rp.onclick = () => readAsNewspaper();
      tag.appendChild(rp);
    }
    if (current && current.label !== 'All') {
      const pill = el('button', 'chip on', current.label + '  \u2715');
      pill.style.background = current.color;
      pill.title = 'Show all news again';
      pill.onclick = () => { filter = null; starred = false; wordsMode = false; binMode = false; buildChips(); reload(); };
      tag.appendChild(pill);
    }
  }

  async function reload() {
    const page = [binMode, filter, starred, wordsMode].join('|');
    if (page !== selPage || wordsMode) { selPage = page; binSel.clear(); binSelecting = false; }   // another page: no selection
    const q = $('search').value;
    const list = $('list');
    $('search').placeholder = wordsMode ? '\u{1F50D}  Search your words\u2026' : '\u{1F50D}  Search saved news\u2026';
    if (wordsMode) {
      const ws = await KN.words(q);
      list.textContent = '';
      if (!ws.length) {
        list.appendChild(el('div', 'empty', q.trim() ? 'No saved word matches \u201C' + q.trim() + '\u201D.'
          : 'No words saved yet.\n\nOpen a news story, select a word you don\u2019t know and click \u201CSave word\u201D. '
          + 'Write its Bengali meaning and it is saved here, attached to that story.'));
        return;
      }
      const top = el('div', 'wztop', ws.length + (ws.length === 1 ? ' word' : ' words') + ' \u2022 meaning size');
      top.appendChild(wordZoomBar());
      list.appendChild(top);
      for (const w of ws) {
        const c = el('div', 'wcard');
        c.appendChild(el('div', 'w', w.word));
        c.appendChild(meaningNode(w, '(no meaning yet \u2014 click to add)'));
        if (w.title) c.appendChild(el('div', 'f', '\u{1F4F0} ' + w.title));
        c.onclick = async () => {
          const n = await KN.one(w.newsId);
          if (n) openArticle(n.id, n);
          else wordDialog(null, w, reload);
        };
        list.appendChild(c);
      }
      return;
    }
    if (binMode) {
      items = await KN.deleted();
      list.textContent = '';
      if (!items.length) { list.appendChild(el('div', 'empty', 'Nothing deleted.\n\nNews you delete comes here, so you can restore it if you deleted it by mistake.')); return; }
      selectBar(list, items, true);
      for (const n of items) list.appendChild(selectable(card(n), n));
      markPicked();
      return;
    }
    items = await KN.list(filter, q, starred);
    list.textContent = '';
    if (!items.length) {
      let msg;
      if (q.trim()) msg = 'Nothing found for “' + q.trim() + '”.';
      else if (starred) msg = 'No starred news yet.\nOpen a news item and click ☆ Star to keep it here.';
      else if (filter) msg = 'No ' + topic(filter).name + ' saved yet.\n\nSwitch it on in Settings, then click \u21BB.';
      else msg = 'No news saved yet.\n\nClick ↻ at the top to collect today’s newspapers.\nAfter that it happens by itself every day.';
      list.appendChild(el('div', 'empty', msg));
      return;
    }
    selectBar(list, items, false);
    let day = null, head = null, count = 0;
    const flush = () => { if (head) head.textContent = dayLabel(day) + '  •  ' + count + ' news'; };
    for (const n of items) {
      if (n.day !== day) {
        flush();
        day = n.day;
        count = 0;
        head = el('div', 'dayhead');
        head.dataset.day = day;
        list.appendChild(head);
      }
      count++;
      list.appendChild(selectable(card(n), n));
    }
    flush();
    markPicked();
    if (selected && !items.some((n) => n.id === selected)) closeArticle();
  }

  /** A newspaper article shows its section ("World", "Sport"...); other stories show their source. */
  const where = (n) => (isPaper(n.topic) && n.checked ? n.checked.split(' \u2022 ')[0] : n.source);
  const isPaper = (id) => !!(topics.find((t) => t.id === id) || {}).cc;

  function card(n) {
    const t = topic(n.topic);
    const c = el('div', 'card' + (n.id === selected ? ' sel' : ''));
    c.dataset.id = n.id;
    const top = el('div', 'top');
    const tag = el('span', 'tag', t.emoji + ' ' + t.short);
    tag.style.background = t.color;
    top.appendChild(tag);
    top.appendChild(el('span', 'meta', (n.star ? '★ ' : '') + where(n) + ' • ' + clock(n.time)));
    c.appendChild(top);
    c.appendChild(el('div', 't', n.title));
    if (n.points.length) c.appendChild(el('div', 'p', n.points[0]));
    c.onclick = () => openArticle(n.id);
    return c;
  }

  // ---------------------------------------------------------------- one item

  function closeArticle() {
    selected = null;
    $('article').hidden = true;
    $('placeholder').hidden = false;
  }

  // ---------------------------------------------------------------- glass drop-down lists
  // Replaces Windows' plain white lists: a glass list that grows out of the box you click and shrinks back into it.
  function glassSelect(options, current, onChange) {
    const btn = el('button', 'btn gsel');
    const label = () => { const o = options.find(([v]) => String(v) === String(current)); return (o ? o[1] : options[0][1]) + '  \u25BE'; };
    btn.textContent = label();
    btn.onclick = (e) => {
      e.stopPropagation();
      if (document.querySelector('.gmenu')) return;
      const r = btn.getBoundingClientRect();
      const m = el('div', 'gmenu');
      const below = r.bottom + 6 + options.length * 44 < innerHeight;
      m.style.left = Math.min(r.left, innerWidth - 230) + 'px';
      m.style.minWidth = Math.max(r.width, 180) + 'px';
      if (below) { m.style.top = (r.bottom + 6) + 'px'; m.style.transformOrigin = (r.width / 2) + 'px -6px'; }
      else { m.style.bottom = (innerHeight - r.top + 6) + 'px'; m.style.transformOrigin = (r.width / 2) + 'px calc(100% + 6px)'; }
      const close = (then) => {
        m.classList.add('closing');
        document.removeEventListener('pointerdown', outside, true);
        document.removeEventListener('keydown', esc, true);
        setTimeout(() => { m.remove(); if (then) then(); }, 230);
      };
      const outside = (ev) => { if (!m.contains(ev.target)) close(); };
      const esc = (ev) => { if (ev.key === 'Escape') { ev.stopPropagation(); close(); } };
      for (const [v, l] of options) {
        const it = el('button', 'gitem' + (String(v) === String(current) ? ' on' : ''), l);
        it.onclick = () => {
          current = v;
          btn.textContent = label();
          close(() => onChange(v));
        };
        m.appendChild(it);
      }
      document.body.appendChild(m);
      setTimeout(() => {
        document.addEventListener('pointerdown', outside, true);
        document.addEventListener('keydown', esc, true);
      }, 0);
    };
    return btn;
  }

  // ---------------------------------------------------------------- ↻ loading animation (inside the refresh icon)
  // A glowing pearl orbits → a shimmering swirl → tilted rainbow rings → one bright ring → a sparkle at 100%.
  let lastStatus = '';
  const loader = (() => {
    const cv = $('loaderCv'), g = cv.getContext('2d');
    const st = { on: false, target: 0, shown: 0, doneAt: 0, then: null, t0: performance.now(), raf: 0 };
    const cols = () => document.body.classList.contains('dark')
      ? ['#F9C9E6', '#C7B8FF', '#9FF3E3', '#FFE4B0'] : ['#E879B9', '#8B7CF6', '#2BB6A3', '#F0A94B'];
    const ink = () => (document.body.classList.contains('dark') ? '#F1F5F9' : '#1E293B');
    const clamp = (x) => Math.max(0, Math.min(1, x));
    const band = (x, a, b, c, d) => (x <= a || x >= d ? 0 : x < b ? (x - a) / (b - a) : x <= c ? 1 : (d - x) / (d - c));
    function ring(cx, cy, r, tilt, rot, sweep, width, alpha, spin) {
      const c = cols();
      g.save();
      g.translate(cx, cy); g.rotate(rot * Math.PI / 180); g.scale(1, tilt);
      const grad = g.createConicGradient(spin * Math.PI / 180, 0, 0);
      c.concat([c[0]]).forEach((col, i, arr) => grad.addColorStop(i / (arr.length - 1), col));
      g.strokeStyle = grad; g.lineCap = 'round';
      g.globalAlpha = alpha * 0.45; g.lineWidth = width * 2 / Math.max(0.35, tilt); g.shadowColor = c[1]; g.shadowBlur = width * 2.2;
      g.beginPath(); g.arc(0, 0, r, 0, sweep * Math.PI / 180); g.stroke();
      g.globalAlpha = alpha; g.lineWidth = width / Math.max(0.35, tilt); g.shadowBlur = 0;
      g.beginPath(); g.arc(0, 0, r, 0, sweep * Math.PI / 180); g.stroke();
      g.restore();
    }
    function star(cx, cy, r, a) {
      const i = r * 0.16;
      g.save(); g.globalAlpha = a; g.fillStyle = '#FFF3D6'; g.shadowColor = '#FFE4B0'; g.shadowBlur = r;
      g.beginPath(); g.moveTo(cx, cy - r); g.lineTo(cx + i, cy - i); g.lineTo(cx + r, cy); g.lineTo(cx + i, cy + i);
      g.lineTo(cx, cy + r); g.lineTo(cx - i, cy + i); g.lineTo(cx - r, cy); g.lineTo(cx - i, cy - i); g.closePath(); g.fill(); g.restore();
    }
    function frame(now) {
      if (!st.on) return;
      const W = cv.width, cx = W / 2, cy = W / 2, R = W * 0.44, time = (now - st.t0) / 1000, c = cols();
      st.shown += (st.target - st.shown) * 0.08;
      if (Math.abs(st.target - st.shown) < 0.3) st.shown = st.target;
      const pc = st.shown;
      g.clearRect(0, 0, W, W);
      const rings = 1 - clamp((pc - 40) / 15);
      if (rings > 0) {
        g.save(); g.strokeStyle = document.body.classList.contains('dark') ? 'rgba(255,255,255,.25)' : 'rgba(30,58,138,.25)';
        g.globalAlpha = rings; g.lineWidth = 1.4;
        for (const k of [0.42, 0.7, 0.98]) { g.beginPath(); g.arc(cx, cy, R * k, 0, Math.PI * 2); g.stroke(); }
        g.restore();
      }
      const a1 = band(pc, -1, 0, 22, 32);
      if (a1 > 0) {
        const ang = time * 4.2, orbit = R * 0.55;
        for (let i = 14; i >= 1; i--) {
          const aa = ang - i * 0.11;
          g.globalAlpha = a1 * 0.7 * (1 - i / 15); g.fillStyle = c[i % 4];
          g.beginPath(); g.arc(cx + Math.cos(aa) * orbit, cy + Math.sin(aa) * orbit, 2.4 - i * 0.1, 0, Math.PI * 2); g.fill();
        }
        const ox = cx + Math.cos(ang) * orbit, oy = cy + Math.sin(ang) * orbit, orb = R * 0.26;
        const rg = g.createRadialGradient(ox - orb * 0.3, oy - orb * 0.35, 0, ox, oy, orb * 1.3);
        rg.addColorStop(0, '#fff'); rg.addColorStop(0.55, c[1]); rg.addColorStop(1, c[0]);
        g.save(); g.globalAlpha = a1; g.fillStyle = rg; g.shadowColor = c[0]; g.shadowBlur = orb;
        g.beginPath(); g.arc(ox, oy, orb, 0, Math.PI * 2); g.fill(); g.restore();
        g.globalAlpha = 1;
      }
      const a2 = band(pc, 20, 30, 50, 62);
      if (a2 > 0) { const rot = (time * 200) % 360; ring(cx, cy, R * 0.72, 1, rot, 70 + clamp((pc - 25) / 35) * 230, R * 0.17, a2, rot); }
      const a3 = band(pc, 50, 60, 84, 94);
      if (a3 > 0) {
        const tilt = 0.32 + 0.6 * clamp((pc - 60) / 30);
        ring(cx, cy, R * 0.9, tilt, -25 + Math.sin(time) * 8, 360, R * 0.12, a3, time * 160);
        ring(cx, cy, R * 0.78, tilt * 0.9, -38 + Math.cos(time * 0.8) * 10, 360, R * 0.09, a3 * 0.8, -time * 120);
      }
      const a4 = band(pc, 84, 94, 101, 102);
      if (a4 > 0) ring(cx, cy, R * 0.78, 1, 0, 360, R * 0.16, a4, time * 140);
      if (st.doneAt) {
        const k = (now - st.doneAt) / 650;
        if (k >= 1) { const t = st.then; st.then = null; stop(t); return; }
        const s = Math.sin(Math.PI * k);
        star(cx, cy, R * (0.25 + 0.45 * s), s);
      } else {
        g.globalAlpha = 1; g.fillStyle = ink(); g.font = '700 ' + Math.round(W * 0.26) + 'px "Segoe UI", sans-serif';
        g.textAlign = 'center'; g.textBaseline = 'middle'; g.fillText(Math.round(pc) + '%', cx, cy + 1);
      }
      st.raf = requestAnimationFrame(frame);
    }
    function stop(then) {
      cv.classList.add('out');
      setTimeout(() => {
        st.on = false; cancelAnimationFrame(st.raf);
        cv.hidden = true; cv.classList.remove('out');
        const gl = $('refreshGlyph'); gl.hidden = false; gl.classList.remove('back'); void gl.offsetWidth; gl.classList.add('back');
        if (then) then();
      }, 220);
    }
    return {
      get on() { return st.on; },
      start() {
        if (st.on) return;
        Object.assign(st, { on: true, target: 1, shown: 0, doneAt: 0, then: null, t0: performance.now() });
        $('refreshGlyph').hidden = true; cv.hidden = false;
        cv.classList.remove('in'); void cv.offsetWidth; cv.classList.add('in');
        st.raf = requestAnimationFrame(frame);
      },
      set(p) { if (st.on) st.target = Math.max(st.target, Math.min(100, p || 0)); },
      finish(then) {
        if (!st.on) { if (then) then(); return; }
        st.target = 100; st.then = then;
        const wait = () => { if (st.shown >= 99.5 || !st.on) { if (!st.doneAt) st.doneAt = performance.now(); } else setTimeout(wait, 60); };
        wait();
      },
    };
  })();

  // ---------------------------------------------------------------- ⏰ glass time picker
  // Big serif time on glass, a glass dial (hours, then minutes), AM / PM pills. Grows from where you clicked.
  function glassTime(hour24, minute, done) {
    const st = { h: hour24 % 12 || 12, m: minute, pm: hour24 >= 12, minutes: false };
    const pop = $('timePop');
    const dial = $('tDial');
    const draw = () => {
      $('tH').textContent = st.h;
      $('tM').textContent = String(st.m).padStart(2, '0');
      $('tH').classList.toggle('on', !st.minutes);
      $('tM').classList.toggle('on', st.minutes);
      $('tAm').classList.toggle('on', !st.pm);
      $('tPm').classList.toggle('on', st.pm);
      dial.querySelectorAll('.num').forEach((n) => n.remove());
      for (let i = 0; i < 12; i++) {
        const v = st.minutes ? i * 5 : (i || 12);
        const a = (i * 30 - 90) * Math.PI / 180;
        const n = el('div', 'num' + ((st.minutes ? st.m : st.h % 12) === (st.minutes ? v : v % 12) ? ' on' : ''), st.minutes ? String(v).padStart(2, '0') : String(v));
        n.style.left = (50 + Math.cos(a) * 39) + '%';
        n.style.top = (50 + Math.sin(a) * 39) + '%';
        dial.appendChild(n);
      }
      const deg = st.minutes ? st.m * 6 : (st.h % 12) * 30;
      $('tHand').style.transform = 'rotate(' + deg + 'deg)';
      $('tKnob').textContent = st.minutes && st.m % 5 ? String(st.m).padStart(2, '0') : '';
      $('tKnob').style.transform = 'translate(-50%, -50%) rotate(' + (-deg) + 'deg)';
    };
    const pick = (e, finished) => {
      const r = dial.getBoundingClientRect();
      const deg = (Math.atan2(e.clientY - r.top - r.height / 2, e.clientX - r.left - r.width / 2) * 180 / Math.PI + 90 + 360) % 360;
      if (st.minutes) {
        let v = Math.round(deg / 6) % 60;
        if (finished && Math.abs(v - Math.round(v / 5) * 5) <= 1) v = (Math.round(v / 5) * 5) % 60;
        st.m = v;
      } else {
        st.h = Math.round(deg / 30) % 12 || 12;
        if (finished) setTimeout(() => { st.minutes = true; draw(); }, 260);    // hour chosen: on to the minutes
      }
      draw();
    };
    let dragging = false;
    dial.onpointerdown = (e) => { dragging = true; dial.setPointerCapture(e.pointerId); pick(e, false); };
    dial.onpointermove = (e) => { if (dragging) pick(e, false); };
    dial.onpointerup = (e) => { if (dragging) { dragging = false; pick(e, true); } };
    $('tH').onclick = () => { st.minutes = false; draw(); };
    $('tM').onclick = () => { st.minutes = true; draw(); };
    $('tAm').onclick = () => { st.pm = false; draw(); };
    $('tPm').onclick = () => { st.pm = true; draw(); };
    $('tCancel').onclick = () => closePop(pop);
    $('tOk').onclick = () => { closePop(pop); done((st.h % 12) + (st.pm ? 12 : 0), st.m); };
    draw();
    pop.hidden = false;
  }

  // ---------------------------------------------------------------- 🎤 the app's own voice typing
  // Records until you stop talking (or tap again), then Gemini (or Windows' own speech recognition) writes it down.
  let rec = null;
  async function voiceInto(box, btn) {
    if (rec) { rec.byHand = true; rec.stop(); return; }   // tapped again: stop now
    let stream;
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: { channelCount: 1, echoCancellation: true, noiseSuppression: true } });
    } catch (e) {
      toast('The microphone is blocked. Allow it in Windows Settings \u2192 Privacy \u2192 Microphone (\u201CLet desktop apps use your microphone\u201D).');
      return;
    }
    const label = btn.textContent;
    const ctx = new AudioContext();
    try { await ctx.resume(); } catch (e) { /* it records anyway */ }
    const src = ctx.createMediaStreamSource(stream);
    const an = ctx.createAnalyser();
    an.fftSize = 1024;
    src.connect(an);
    const chunks = [];
    const mr = new MediaRecorder(stream);
    mr.ondataavailable = (e) => { if (e.data.size) chunks.push(e.data); };
    const buf = new Float32Array(an.fftSize);
    const started = Date.now();
    let spoke = false, quietSince = Date.now();
    btn.classList.add('listening');
    btn.textContent = '\u{1F534} Listening\u2026 tap to write';
    const tick = setInterval(() => {
      an.getFloatTimeDomainData(buf);
      let sum = 0;
      for (const v of buf) sum += v * v;
      const loud = Math.sqrt(sum / buf.length) > 0.008;
      const now = Date.now();
      if (loud) { spoke = true; quietSince = now; }
      if (now - started > 180000) { mr.byHand = true; mr.stop(); }   // listens until the second tap (3 minutes at most)
    }, 100);
    rec = mr;
    mr.onstop = async () => {
      clearInterval(tick);
      rec = null;
      stream.getTracks().forEach((t) => t.stop());
      btn.classList.remove('listening');
      if (!spoke && Date.now() - started < 800) { ctx.close(); btn.textContent = label; toast('I didn\u2019t hear anything. Tap \u{1F3A4}, speak, then tap again.'); return; }
      btn.textContent = '\u23F3 Writing what you said\u2026';
      btn.disabled = true;
      try {
        const audio = await ctx.decodeAudioData(await new Blob(chunks).arrayBuffer());
        ctx.close();
        const wav = await toWav16k(audio);
        const r = await KN.transcribe(wav);
        if (!r || !r.ok) { toast((r && r.error) || 'Voice typing failed. Try again.'); return; }
        const t = (r.text || '').trim();
        if (!t) { toast('I couldn\u2019t make out the words. Try again, a little closer to the mic.'); return; }
        box.value = (box.value.trim() ? box.value.trim() + ' ' : '') + t;
        box.focus();
      } catch (e) {
        toast('Voice typing failed. Try again.');
      } finally {
        btn.disabled = false;
        btn.textContent = label;
      }
    };
    mr.start();
  }
  /** Any recording -> 16 kHz mono 16-bit WAV, as base64 (small, and what both recognizers read). */
  async function toWav16k(audio) {
    const len = Math.ceil(audio.duration * 16000);
    const off = new OfflineAudioContext(1, len, 16000);
    const s = off.createBufferSource();
    s.buffer = audio;
    s.connect(off.destination);
    s.start();
    const pcm = (await off.startRendering()).getChannelData(0);
    const out = new DataView(new ArrayBuffer(44 + pcm.length * 2));
    const w = (o, str) => { for (let i = 0; i < str.length; i++) out.setUint8(o + i, str.charCodeAt(i)); };
    w(0, 'RIFF'); out.setUint32(4, 36 + pcm.length * 2, true); w(8, 'WAVE'); w(12, 'fmt ');
    out.setUint32(16, 16, true); out.setUint16(20, 1, true); out.setUint16(22, 1, true);
    out.setUint32(24, 16000, true); out.setUint32(28, 32000, true); out.setUint16(32, 2, true); out.setUint16(34, 16, true);
    w(36, 'data'); out.setUint32(40, pcm.length * 2, true);
    for (let i = 0; i < pcm.length; i++) out.setInt16(44 + i * 2, Math.max(-1, Math.min(1, pcm[i])) * 0x7FFF, true);
    const bytes = new Uint8Array(out.buffer);
    let bin = '';
    for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
    return btoa(bin);
  }

  // ---------------------------------------------------------------- 🔎 research a topic
  let researching = false;
  async function openResearch() {
    $('rStatus').textContent = researching ? $('rStatus').textContent : '';
    const old = $('rOld');
    old.textContent = '';
    const list = (await KN.list('research', '', false)) || [];
    if (list.length) {
      old.appendChild(el('div', 'dlabel', 'Earlier research'));
      for (const n of list.slice(0, 8)) {
        const c = el('div', 'card');
        c.appendChild(el('div', 't', n.title));
        c.appendChild(el('div', 'meta', (n.checked || '').replace('\u{1F50E} Research: ', '\u201C') + '\u201D \u2022 ' + n.day));
        c.onclick = () => { closePop($('researchPop')); openArticle(n.id, n); };
        old.appendChild(c);
      }
    }
    $('researchPop').hidden = false;
    setTimeout(() => $('rQuery').focus(), 50);
  }
  async function runResearch() {
    const q = $('rQuery').value.trim();
    if (q.length < 3) { toast('Write what to research'); return; }
    if (researching) { toast('Already researching \u2014 please wait'); return; }
    researching = true;
    $('rGo').disabled = true;
    $('rStatus').textContent = '\u23F3 Starting\u2026';
    const r = await KN.research(q);
    researching = false;
    $('rGo').disabled = false;
    if (!r || !r.ok) { $('rStatus').textContent = '\u26A0\uFE0F ' + ((r && r.error) || 'Research failed. Try again.'); return; }
    $('rStatus').textContent = '';
    $('rQuery').value = '';
    closePop($('researchPop'));
    filter = 'research'; starred = false; wordsMode = false; binMode = false;
    buildChips();
    await reload();
    const n = await KN.anyOne(r.id);
    if (n) openArticle(n.id, n);
  }

  // ---------------------------------------------------------------- formulas and pictures from the article
  const mediaAsked = new Set();
  function splitMedia(s) {
    if (!s || s === '-') return [];
    return String(s).split('\n').filter((l) => l.trim()).map((l) => {
      const t = l.indexOf('\t');
      return t < 0 ? [l, ''] : [l.slice(0, t), l.slice(t + 1)];
    });
  }
  async function fillMedia(n, picTop, mathBox, picBox) {
    const pics = n.pics && n.pics !== '-' ? (await KN.cleanPics(n.pics, n.title, (n.points || []).join(' ') + ' ' + (n.gk || ''))) || [] : [];
    picTop.textContent = ''; mathBox.textContent = ''; picBox.textContent = '';
    const math = splitMedia(n.math);
    if (math.length) {
      const box = el('div', 'mathbox');
      box.appendChild(el('div', 'mhead', '\u{1F9EE}  Mathematical form'));
      box.appendChild(el('div', 'msub', 'As printed in the article'));
      for (const [f, c] of math) {
        box.appendChild(el('div', 'formula', f));
        if (c) box.appendChild(el('div', 'fctx', c));
      }
      mathBox.appendChild(box);
    }
    picPrints = [];
    picSeq = 0;
    if (pics.length) picTop.appendChild(picture(pics[0]));
    if (pics.length > 1) {
      picBox.appendChild(el('div', 'pichead', '\u{1F5BC}\uFE0F  Pictures from the article'));
      for (const p of pics.slice(1)) picBox.appendChild(picture(p));
    }
  }
  // the same photo from two newspapers (other address, other size) is shown once: the first one stays
  let picPrints = [], picSeq = 0;
  // a small grey copy of each picture: the same photo (resized, re-compressed or trimmed) is found inside the other

  const SCALES = [1, 0.92, 0.84, 0.76, 0.68, 0.6, 0.52, 0.45, 0.38], PP = 16;
  function sampleT(t, x0, y0, w, h) {
    const out = new Float32Array(PP * PP);
    for (let j = 0; j < PP; j++) {
      const y = Math.max(0, Math.min(t.h - 1, y0 + (j + 0.5) * h / PP - 0.5)), ya = Math.floor(y), yb = Math.min(ya + 1, t.h - 1), fy = y - ya;
      for (let i = 0; i < PP; i++) {
        const x = Math.max(0, Math.min(t.w - 1, x0 + (i + 0.5) * w / PP - 0.5)), xa = Math.floor(x), xb = Math.min(xa + 1, t.w - 1), fx = x - xa;
        out[j * PP + i] = t.g[ya * t.w + xa] * (1 - fy) * (1 - fx) + t.g[ya * t.w + xb] * (1 - fy) * fx + t.g[yb * t.w + xa] * fy * (1 - fx) + t.g[yb * t.w + xb] * fy * fx;
      }
    }
    return out;
  }
  /** Takes away a smooth tilt of light (like sky getting lighter towards the horizon): only real detail is compared. */
  function flatten(a) {
    let m = 0, sx = 0, sy = 0;
    const c = (PP - 1) / 2;
    for (let j = 0; j < PP; j++) for (let i = 0; i < PP; i++) { const v = a[j * PP + i]; m += v; sx += v * (i - c); sy += v * (j - c); }
    let q = 0;
    for (let i = 0; i < PP; i++) q += (i - c) * (i - c);
    q *= PP;
    m /= PP * PP; const bx = sx / q, by = sy / q;
    const out = new Float32Array(a.length);
    for (let j = 0; j < PP; j++) for (let i = 0; i < PP; i++) out[j * PP + i] = a[j * PP + i] - m - bx * (i - c) - by * (j - c);
    return out;
  }
  function nccT(a, b) {
    a = flatten(a); b = flatten(b);
    let ma = 0, mb = 0;
    for (let i = 0; i < a.length; i++) { ma += a[i]; mb += b[i]; }
    ma /= a.length; mb /= b.length;
    let sab = 0, saa = 0, sbb = 0;
    for (let i = 0; i < a.length; i++) { const x = a[i] - ma, y = b[i] - mb; sab += x * y; saa += x * x; sbb += y * y; }
    if (Math.sqrt(saa / a.length) < 6 || Math.sqrt(sbb / b.length) < 6) return 0;
    return sab / Math.sqrt(saa * sbb);
  }
  /** The middle of a picture (the edges, where logos and bands sit, left out). */
  function centreT(t) {
    const w = Math.max(2, Math.round(t.w * 0.64)), h = Math.max(2, Math.round(t.h * 0.64)), g = new Float32Array(w * h);
    for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) {
      const x = Math.min(t.w - 1, Math.floor(t.w * 0.18 + (i + 0.5) * t.w * 0.64 / w)), y = Math.min(t.h - 1, Math.floor(t.h * 0.18 + (j + 0.5) * t.h * 0.64 / h));
      g[j * w + i] = t.g[y * t.w + x];
    }
    return { w, h, g };
  }
  function insideT(big, small) {
    const r = small.w / small.h, whole = sampleT(small, 0, 0, small.w, small.h);
    let best = -1;
    for (const sc of SCALES) {
      let cw = big.w * sc, ch = cw / r;
      if (ch > big.h) { ch = big.h * sc; cw = ch * r; }
      if (cw > big.w + 0.5 || ch > big.h + 0.5) continue;
      for (let a = 0; a <= 6; a++) for (let c = 0; c <= 6; c++) {
        const v = nccT(sampleT(big, (big.w - cw) * a / 6, (big.h - ch) * c / 6, cw, ch), whole);
        if (v > best) best = v;
      }
    }
    return best;
  }
  /** True when two pictures are the same photo: resized, re-compressed, or one trimmed from the other. */
  function gridT(t, n) {
    const out = new Float32Array(n * n);
    for (let j = 0; j < n; j++) for (let i = 0; i < n; i++) out[j * n + i] = t.g[Math.min(t.h - 1, Math.floor((j + 0.5) * t.h / n)) * t.w + Math.min(t.w - 1, Math.floor((i + 0.5) * t.w / n))];
    return out;
  }
  function samePicture(a, b) {
    if (!a || !b || !a.g || !b.g) return false;
    if (Math.abs(a.w / a.h - b.w / b.h) < 0.04) {
      // the same shape: almost the same shades everywhere is the same photo (also a nearly plain one, like sky)
      const x = gridT(a, 32), y = gridT(b, 32);
      let d = 0, far = 0;
      for (let i = 0; i < x.length; i++) { const e = Math.abs(x[i] - y[i]); d += e; if (e > 12) far++; }   // a strongly different spot: another photo
      if (d / x.length < 4.5 && far <= 1) return true;
    }
    if (Math.max(insideT(a, b), insideT(b, a)) >= 0.85) return true;
    // a newspaper's "share" copy often has a logo or a coloured band at an edge: compare the middles too
    return Math.max(insideT(a, centreT(b)), insideT(b, centreT(a))) >= 0.85;
  }
  
  function printOf(img) {
    const W = img.naturalWidth, H = img.naturalHeight, s = 64 / Math.max(W, H);
    const w = Math.max(1, Math.round(W * s)), h = Math.max(1, Math.round(H * s));
    const c = document.createElement('canvas');
    c.width = w; c.height = h;
    const g = c.getContext('2d');
    g.drawImage(img, 0, 0, w, h);
    const d = g.getImageData(0, 0, w, h).data, gr = new Float32Array(w * h);
    for (let i = 0; i < w * h; i++) gr[i] = (d[i * 4] * 299 + d[i * 4 + 1] * 587 + d[i * 4 + 2] * 114) / 1000;
    return { w, h, g: gr };
  }
  function dropPicture(fig) {
    const box = fig.parentNode;
    fig.remove();
    const h = box && box.querySelector('.pichead'); if (h && !box.querySelector('figure')) h.remove();
  }
  function pictureShown(idx, fig, img) {
    if (!fig.isConnected) return;                              // a picture from an earlier build of this section
    picPrints = picPrints.filter((q) => q.fig.isConnected);
    let h;
    try { h = printOf(img); } catch (e) { return; }
    for (const p of picPrints.slice()) {
      if (!samePicture(h, p.h)) continue;
      if (p.idx < idx) { dropPicture(fig); return; }
      dropPicture(p.fig);
      picPrints = picPrints.filter((q) => q !== p);
    }
    picPrints.push({ idx, h, fig });
  }
  function picture([url, cap]) {
    const idx = picSeq++;
    const fig = el('figure', 'pic');
    const img = document.createElement('img');
    img.alt = cap || 'Picture from the article';
    fig.appendChild(img);
    if (cap) fig.appendChild(el('figcaption', null, cap));
    KN.picture(url).then((src) => {
      if (!src) { dropPicture(fig); return; }       // a picture that won't load is simply left out
      img.onload = () => {
        if (img.naturalWidth < 120 || img.naturalHeight < 80) dropPicture(fig);
        else { fig.classList.add('ok'); pictureShown(idx, fig, img); }
      };
      img.src = src;
    });
    img.onclick = () => viewPicture(img.src, cap);
    return fig;
  }
  function viewPicture(src, cap) {
    if (!src) return;
    const old = $('picView');
    if (old) old.remove();
    const v = el('div', null);
    v.id = 'picView';
    document.body.appendChild(v);
    v.hidden = false;
    const img = document.createElement('img');
    img.src = src;
    img.addEventListener('animationend', () => img.classList.add('ready'), { once: true });   // then the zoom can move it
    let z = 1;
    const fitZoom = () => { img.style.transform = 'scale(' + z + ')'; img.classList.toggle('big', z > 1); };
    img.onclick = (e) => { e.stopPropagation(); z = z > 1 ? 1 : 2.5; img.style.transformOrigin = e.offsetX + 'px ' + e.offsetY + 'px'; fitZoom(); };
    v.addEventListener('wheel', (e) => {
      e.preventDefault();
      e.stopPropagation();
      // zoom towards where the mouse points
      if (z <= 1.01 && e.target === img) img.style.transformOrigin = e.offsetX + 'px ' + e.offsetY + 'px';
      z = Math.max(1, Math.min(6, z * (e.deltaY < 0 ? 1.15 : 1 / 1.15)));
      fitZoom();
    }, { passive: false });
    const x = el('button', 'pvx', '\u2715');
    x.title = 'Close (Esc)';
    x.onclick = () => closePop(v);
    v.onclick = () => closePop(v);
    v.append(img, x);
    if (cap) v.appendChild(el('div', 'pvcap', cap));
  }

  // ---------------------------------------------------------------- zoom and full-screen reading
  let zoom = 1;
  function setZoom(z, save) {
    zoom = Math.max(0.7, Math.min(2.5, Math.round(z * 100) / 100));
    document.documentElement.style.setProperty('--z', zoom);
    document.querySelectorAll('.zlabel').forEach((e) => { e.textContent = Math.round(zoom * 100) + '%'; });
    if (save) KN.setSetting('story_zoom', zoom);
  }
  function zoomBar() {
    const b = el('div', 'zoombar');
    const out = el('button', null, 'A\u2212'); out.title = 'Smaller (Ctrl \u2212)'; out.onclick = () => setZoom(zoom - 0.1, true);
    const lab = el('span', 'zlabel', Math.round(zoom * 100) + '%'); lab.title = 'Normal size (Ctrl 0)'; lab.onclick = () => setZoom(1, true);
    const inn = el('button', null, 'A+'); inn.title = 'Bigger (Ctrl +)'; inn.onclick = () => setZoom(zoom + 0.1, true);
    const full = el('button', null, document.body.classList.contains('reading') ? '\u2715' : '\u26F6');
    full.title = document.body.classList.contains('reading') ? 'Leave full screen (Esc)' : 'Full screen';
    full.onclick = () => setReading(!document.body.classList.contains('reading'));
    b.append(out, lab, inn, full);
    return b;
  }
  // size of the word meanings (My words, words under a story, the Save word box)
  let wzoom = 1;
  function setWordZoom(z, save) {
    wzoom = Math.max(0.8, Math.min(2.5, Math.round(z * 100) / 100));
    document.documentElement.style.setProperty('--wz', wzoom);
    document.querySelectorAll('.wzlabel').forEach((e) => { e.textContent = Math.round(wzoom * 100) + '%'; });
    if (save) KN.setSetting('word_zoom', wzoom);
  }
  function wordZoomBar() {
    const b = el('div', 'wzbar');
    b.title = 'Size of the meanings';
    const out = el('button', null, 'A\u2212'); out.title = 'Smaller meanings';
    out.onclick = (e) => { e.stopPropagation(); setWordZoom(wzoom - 0.1, true); };
    const lab = el('span', 'wzlabel', Math.round(wzoom * 100) + '%'); lab.title = 'Normal size';
    lab.onclick = (e) => { e.stopPropagation(); setWordZoom(1, true); };
    const inn = el('button', null, 'A+'); inn.title = 'Bigger meanings';
    inn.onclick = (e) => { e.stopPropagation(); setWordZoom(wzoom + 0.1, true); };
    b.append(out, lab, inn);
    return b;
  }

  function setReading(on) {
    document.body.classList.toggle('reading', on);
    KN.fullscreen(on);
    if (selected) openArticle(selected, items.find((x) => x.id === selected));
  }
  // Ctrl + mouse wheel (or touchpad pinch) zooms the story, not the whole window
  document.addEventListener('wheel', (e) => {
    if ($('picView') && !$('picView').hidden) return;          // the photo viewer zooms the photo instead
    if (!e.ctrlKey) return;
    e.preventDefault();
    if (!$('article').hidden) setZoom(zoom * (e.deltaY < 0 ? 1.08 : 1 / 1.08), true);
  }, { passive: false });
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape' && $('picView') && !$('picView').hidden) { closePop($('picView')); return; }
    if (e.key === 'Escape' && binSelecting && !document.querySelector('.pop:not([hidden])')) {   // Esc ends the selection
      binSel.clear(); binSelecting = false; markPicked(); showSelBar(); return;
    }
    if (e.key === 'Escape' && document.body.classList.contains('reading') && !document.querySelector('.pop:not([hidden])')) setReading(false);
    if (!e.ctrlKey || $('article').hidden) return;
    if (e.key === '+' || e.key === '=') { e.preventDefault(); setZoom(zoom + 0.1, true); }
    if (e.key === '-' || e.key === '_') { e.preventDefault(); setZoom(zoom - 0.1, true); }
    if (e.key === '0') { e.preventDefault(); setZoom(1, true); }
  });

  async function openArticle(id, given) {
    const n = given || items.find((x) => x.id === id) || await KN.anyOne(id);
    if (!n) return;
    selected = id;
    document.querySelectorAll('.card').forEach((c) => c.classList.toggle('sel', Number(c.dataset.id) === id));
    const t = topic(n.topic);
    const a = $('article');
    a.textContent = '';
    a.dataset.id = n.id;
    const tag = el('span', 'tag', t.emoji + ' ' + t.name);
    tag.style.background = t.color;
    tag.style.fontSize = '12.5px';
    tag.style.padding = '3px 10px';
    const rb = el('div', 'readbar');
    rb.appendChild(zoomBar());
    a.appendChild(rb);
    a.appendChild(tag);
    if (!document.body.classList.contains('reading')) a.appendChild(zoomBar());
    a.appendChild(el('h1', null, n.title));
    const d = new Date(n.time);
    if (n.checked) setTimeout(() => {
      const meta = a.querySelector('.meta2');
      if (meta) meta.after(el('div', 'checked', (isPaper(n.topic) ? '\u{1F5DE}\uFE0F Section: ' : '\u2705 Checked: ') + n.checked));
    }, 0);
    a.appendChild(el('div', 'meta2', n.source + ' \u2022 ' + d.toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric' }) + ' • ' + clock(n.time)));
    const picTop = el('div', 'pictop');
    a.appendChild(picTop);

    // The story: only the important lines of the article, saved in the app.
    const box = el('div', 'box story');
    const noLines = !n.points.length && !n.del;
    const lines = n.points.length ? n.points
      : [noLines ? '\u23F3 Getting this article from the newspaper\u2026' : 'No lines were saved for this news.'];
    if (noLines) {
      // lost its lines (e.g. deleted with an older version, then restored): read the article again
      KN.rereadStory(n.id).then((upd) => {
        if (selected !== n.id) return;
        if (upd) { const i = items.findIndex((x) => x.id === n.id); if (i >= 0) items[i] = upd; openArticle(n.id, upd); }
        else { const p = document.querySelector('#article .story p'); if (p) p.textContent = 'Could not read this story again from the newspaper (it may be offline). Try again later, or delete it.'; }
      });
    }
    if (isPaper(n.topic)) for (const l of lines) box.appendChild(el('p', null, fix(l)));     // each paragraph as the paper printed it
    else for (let i = 0; i < lines.length; i += 3) box.appendChild(el('p', null, lines.slice(i, i + 3).map(fix).join(' ')));
    box.dataset.story = '1';
    if (n.ai) {
      const ai = el('div', 'ai', '✨ Important lines picked with Gemini');
      ai.style.marginTop = '10px';
      box.appendChild(ai);
    }
    a.appendChild(box);
    const gbox = el('div', 'grammar');
    a.appendChild(gbox);
    fillGrammar(gbox, n);
    if (n.gk) {
      const gk = el('div', 'gk');
      gk.appendChild(el('b', null, '\u{1F4DD}  Remember: '));
      gk.appendChild(document.createTextNode(n.gk));
      a.appendChild(gk);
    }
    const mathBox = el('div', 'mathholder');
    const picBox = el('div', 'picholder');
    a.append(mathBox, picBox);
    fillMedia(n, picTop, mathBox, picBox);
    if ((!n.math || !n.pics) && !n.del && n.link && !mediaAsked.has(n.id)) {
      // saved before formulas and pictures were looked for: read the page once
      mediaAsked.add(n.id);
      KN.findMedia(n.id).then((upd) => {
        if (!upd) { mediaAsked.delete(n.id); return; }
        const i = items.findIndex((x) => x.id === n.id);
        if (i >= 0) items[i] = upd;
        if (selected === n.id) fillMedia(upd, picTop, mathBox, picBox);
      });
    }

    // Words you saved from this story, with their Bengali meanings.
    const wbox = el('div', 'words');
    a.appendChild(wbox);
    await fillWords(wbox, n);

    const acts = el('div', 'actions');
    const star = el('button', 'btn', n.star ? '★ Starred' : '☆ Star');
    star.onclick = async () => {
      n.star = !n.star;
      await KN.star(n.id, n.star);
      star.textContent = n.star ? '★ Starred' : '☆ Star';
      const meta = document.querySelector('.card[data-id="' + n.id + '"] .meta');
      if (meta) meta.textContent = (n.star ? '★ ' : '') + where(n) + ' • ' + clock(n.time);
    };
    const copy = el('button', 'btn', 'Copy');
    copy.onclick = async () => {
      let s = n.title + '\n\n' + n.points.join(' ');
      if (n.gk) s += '\n\nRemember: ' + n.gk;
      const ws = await KN.wordsFor(n.id);
      if (ws.length) s += '\n\nWords:\n' + ws.map((w) => w.word + '\n' + numbered(w.meaning)).join('\n\n');
      s += '\n\n(' + n.source + ')';
      try { await navigator.clipboard.writeText(s); toast('Copied'); } catch (e) { toast('Could not copy'); }
    };
    const pagesBtn = isPaper(n.topic) ? el('button', 'btn', '\u{1F4F0} See it on the newspaper page') : null;
    if (pagesBtn) pagesBtn.onclick = () => openPaper(n.topic, n.day, n.id);
    const del = el('button', 'btn red', 'Delete');
    del.onclick = async () => {
      if (!confirm('Delete this news? It goes to \u{1F5D1}\uFE0F Deleted, where you can restore it.')) return;
      await KN.remove(n.id);
      closeArticle();
      reload();
      undo(n.id);
    };
    if (n.del) {
      // in the bin: restore it, or delete it for good
      const note = el('div', 'checked', '\u{1F5D1}\uFE0F You deleted this news. Restore it if it was a mistake.');
      note.style.color = 'var(--sub)';
      a.appendChild(note);
      const restore = el('button', 'btn fill', '\u267B\uFE0F Restore');
      restore.onclick = async () => { await KN.restore(n.id); toast('Restored'); n.del = false; reload(); openArticle(n.id, await KN.one(n.id)); };
      const forever = el('button', 'btn red', 'Delete forever');
      forever.onclick = async () => {
        if (!confirm('Delete this news for good? It cannot be restored after this.')) return;
        await KN.deleteForever(n.id); closeArticle(); reload();
      };
      acts.append(restore, forever);
    } else { acts.append(star, copy, del); if (pagesBtn) acts.append(pagesBtn); }
    a.appendChild(acts);
    a.appendChild(el('div', 'foot', 'Saved ' + new Date(n.saved).toLocaleString('en-IN', { day: 'numeric', month: 'short', year: 'numeric', hour: 'numeric', minute: '2-digit' }) + '  •  from ' + n.source));
    $('placeholder').hidden = true;
    a.hidden = false;
    // the story grows out of the card you clicked
    a.classList.remove('enter', 'grow'); void a.offsetWidth;
    { const r = a.getBoundingClientRect(); a.style.transformOrigin = (lastPress.x - r.left) + 'px ' + (lastPress.y - r.top) + 'px'; }
    a.classList.add('grow');
    $('reader').scrollTop = 0;
  }

  /** Marks your saved words in the story in light yellow. */
  function markStory(ws) {
    const box = document.querySelector('#article .story');
    if (!box || !(items.find((x) => x.id === selected) || {}).points?.length) return;
    const keys = ws.map((w) => w.word.trim()).filter((k) => k.length >= 2).map((k) => k.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'));
    box.querySelectorAll('p').forEach((p) => {
      const text = p.textContent;
      p.textContent = '';
      if (!keys.length) { p.textContent = text; return; }
      const re = new RegExp('\\b(' + keys.join('|') + ')(?:s|es|ed|ing)?\\b', 'gi');
      let last = 0, m;
      while ((m = re.exec(text))) {
        if (m.index > last) p.appendChild(document.createTextNode(text.slice(last, m.index)));
        p.appendChild(el('mark', 'saved', m[0]));
        last = m.index + m[0].length;
      }
      if (last < text.length) p.appendChild(document.createTextNode(text.slice(last)));
    });
  }

  /** Grammar is checked automatically; only a small sign is shown. Old stories are checked when opened. */
  function fillGrammar(gbox, n) {
    gbox.textContent = '';
    if (n.del || !n.points.length) return;
    if (isPaper(n.topic)) return;      // the newspaper's own words are shown exactly as printed
    if (n.grammar) { gbox.appendChild(el('div', 'ghead', '\u270D\uFE0F Grammar checked')); return; }
    KN.checkGrammar(n.id).then((upd) => {
      if (!upd) return;
      const i = items.findIndex((x) => x.id === n.id);
      if (i >= 0) items[i] = upd;
      if (selected === n.id) openArticle(n.id, upd);
    });
  }

  async function fillWords(wbox, n) {
    wbox.textContent = '';
    const ws = await KN.wordsFor(n.id);
    markStory(ws);
    const h3 = el('h3', null, '\u{1F4D6}  Words from this news' + (ws.length ? ' (' + ws.length + ')' : ''));
    if (ws.length) h3.appendChild(wordZoomBar());
    wbox.appendChild(h3);
    if (!ws.length) wbox.appendChild(el('div', 'hint', 'Don’t know a word? Select it in the story (double-click it), then click “Save word” and write its Bengali meaning.'));
    for (const w of ws) {
      const r = el('div', 'wrow');
      r.appendChild(el('b', null, w.word));
      r.appendChild(meaningNode(w, '(click to add the meaning)'));
      r.onclick = () => wordDialog(n, w, () => fillWords(wbox, n));
      wbox.appendChild(r);
    }
    const add = el('button', 'addw', '+ Add a word');
    add.onclick = () => wordDialog(n, { id: 0, word: '', meaning: '', sentence: '' }, () => fillWords(wbox, n));
    wbox.appendChild(add);
  }

  // ---------------------------------------------------------------- word notebook

  function sentenceAround(text, word) {
    const parts = text.split(/(?<=[.!?])\s+/);
    const low = word.toLowerCase();
    return parts.find((p) => p.toLowerCase().includes(low)) || '';
  }

  function wordDialog(n, w, after) {
    $('wordTitle').textContent = w.id ? '\u{1F4D6} Edit word' : '\u{1F4D6} Save word';
    $('wWord').value = w.word || '';
    $('wMeaning').value = w.meaning || '';
    $('wSentence').textContent = w.sentence ? '“' + w.sentence + '”' : '';
    $('wDelete').hidden = !w.id;
    let best = w.best == null ? -1 : w.best;
    const renderPick = () => {
      const ls = $('wMeaning').value.split('\n').map((l) => l.trim().replace(/^\d+[.)]\s*/, '')).filter(Boolean);
      const box = $('wPick');
      box.textContent = '';
      $('wPickHint').hidden = ls.length < 2;
      if (ls.length < 2) return;
      if (best < 0 || best >= ls.length) best = 0;
      ls.forEach((l, i) => {
        const d = el('div', 'pickline' + (i === best ? ' on' : ''), (i + 1) + '. ' + l + (i === best ? '   \u2714 fits this story' : ''));
        d.onclick = () => { best = i; renderPick(); };
        box.appendChild(d);
      });
    };
    $('wMeaning').oninput = renderPick;
    const googleBtn = $('wGoogle');
    // saved before the meanings came: this box's own answer goes straight into the saved word (no second request)
    let savedId = 0, fetching = false, saving = null;
    const fetchGoogle = async () => {
      const word = $('wWord').value.trim().replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, '');
      if (!word) { toast('Write the word first'); return; }
      googleBtn.textContent = '\u{1F310} Getting meanings\u2026';
      fetching = true;
      const r = await KN.googleMeaning(word, w.sentence || '');
      fetching = false;
      if (saving) await saving;                    // Save was pressed a moment ago: wait for the word to be stored
      if (savedId) { await KN.fillWord(savedId, r ? r.meaning : '', r ? r.best : 0); return; }
      googleBtn.textContent = '\u{1F310} Get meanings again';
      if (r && r.meaning) { $('wMeaning').value = r.meaning; best = r.best; renderPick(); }
      else toast('No Bengali meaning found. Type it yourself, or add a Gemini key in Settings.');
    };
    renderPick();
    googleBtn.onclick = fetchGoogle;
    if ((!w.id || w.best === -2) && w.word && !w.meaning) fetchGoogle();     // also a word still waiting for its meaning
    $('wSuggest').hidden = true;   // Gemini now adds its meanings automatically
    $('wSuggest').textContent = '✨ Suggest meaning (Gemini)';
    $('wSuggest').onclick = async () => {
      const word = $('wWord').value.trim();
      if (!word) { toast('Write the word first'); return; }
      $('wSuggest').textContent = 'Asking Gemini…';
      const m = await KN.suggestMeaning(word, w.sentence || '');
      $('wSuggest').textContent = '✨ Suggest meaning (Gemini)';
      if (m) $('wMeaning').value = m; else toast('Gemini could not answer now');
    };
    $('wSave').onclick = async () => {
      const word = $('wWord').value.trim().replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, '').slice(0, 60);
      const meaning = $('wMeaning').value.trim().replace(/\n\s*\n+/g, '\n');
      if (!word) { toast('No word to save'); return; }
      const count = meaning.split('\n').filter((l) => l.trim()).length;
      const bestLine = count >= 2 ? Math.max(0, Math.min(best, count - 1)) : count === 1 ? 0 : -1;
      if (w.id) {
        saving = KN.updateWord(w.id, word, meaning, bestLine, !meaning && fetching);
        if (!meaning) savedId = w.id;
        await saving;
      } else {
        saving = KN.addWord({ newsId: n ? n.id : 0, word, meaning, best: bestLine, sentence: w.sentence || '', title: n ? n.title : '', coming: !meaning && fetching });
        const saved = await saving;
        if (!meaning && saved) savedId = saved.id;
        // no need to wait for the meaning: it is found in the background and saved with the word
        toast(meaning ? 'Saved “' + word + '”' : 'Saved “' + word + '” \u2014 its meaning is being found');
      }
      closePop($('wordPop'));
      if (after) after();
    };
    $('wDelete').onclick = async () => {
      await KN.deleteWord(w.id);
      closePop($('wordPop'));
      if (after) after();
    };
    $('wordPop').hidden = false;
    setTimeout(() => (w.word ? $('wMeaning') : $('wWord')).focus(), 50);
  }

  // Select a word in the story: a small "Save word" button appears next to it.
  function watchSelection() {
    const btn = $('pickWord');
    let picked = null;
    document.addEventListener('mouseup', (e) => {
      if (e.target === btn) return;
      setTimeout(() => {
        const sel = window.getSelection();
        const text = sel ? sel.toString().trim() : '';
        const art = $('article');
        if (!text || text.length > 60 || art.hidden || !sel.rangeCount || !art.contains(sel.anchorNode)) { btn.hidden = true; return; }
        const r = sel.getRangeAt(0).getBoundingClientRect();
        const block = sel.anchorNode.parentElement ? sel.anchorNode.parentElement.textContent : '';
        picked = { word: text, sentence: sentenceAround(block, text) };
        btn.style.left = Math.max(8, r.left + r.width / 2 - 55) + 'px';
        btn.style.top = Math.max(8, r.top - 44) + 'px';
        btn.hidden = false;
      }, 10);
    });
    document.addEventListener('mousedown', (e) => { if (e.target !== btn) btn.hidden = true; });
    $('reader').addEventListener('scroll', () => { btn.hidden = true; });
    btn.onclick = async () => {
      btn.hidden = true;
      if (!picked) return;
      const id = Number($('article').dataset.id);
      const n = await KN.one(id);
      const wbox = document.querySelector('#article .words');
      wordDialog(n, { id: 0, word: picked.word, meaning: '', sentence: picked.sentence }, () => { if (n && wbox) fillWords(wbox, n); });
      window.getSelection().removeAllRanges();
    };
    $('wMeaning').addEventListener('keydown', (e) => { if (e.key === 'Enter' && e.ctrlKey) $('wSave').click(); });
  }

  // ---------------------------------------------------------------- dates

  // A real calendar: months with ‹ ›, click the month to pick a year; days with saved news have a dot.
  const cal = { y: 0, m: 0, years: false, saved: new Map() };
  const ymd = (y, m, d) => y + '-' + String(m + 1).padStart(2, '0') + '-' + String(d).padStart(2, '0');
  async function showDates() {
    const days = (await KN.days()) || [];
    cal.saved = new Map(days.map(([d, c]) => [d, c]));
    const now = new Date();
    cal.y = now.getFullYear(); cal.m = now.getMonth(); cal.years = false;
    drawCal();
    $('datesPop').hidden = false;
  }
  function drawCal() {
    const grid = $('calGrid');
    grid.textContent = '';
    const now = new Date();
    const todayS = ymd(now.getFullYear(), now.getMonth(), now.getDate());
    if (cal.years) {
      $('calTitle').textContent = 'Choose a year';
      const g = el('div', 'yeargrid');
      for (let k = 0; k < 24; k++) {
        const y = now.getFullYear() - k;
        const b = el('button', 'calcell' + (y === cal.y ? ' sel' : ''), String(y));
        b.onclick = () => { cal.y = y; if (y === now.getFullYear() && cal.m > now.getMonth()) cal.m = now.getMonth(); cal.years = false; drawCal(); };
        g.appendChild(b);
      }
      grid.appendChild(g);
      return;
    }
    $('calTitle').textContent = new Date(cal.y, cal.m, 1).toLocaleDateString('en-GB', { month: 'long', year: 'numeric' }) + '  \u25BE';
    const g = el('div', 'daygrid');
    for (const d of ['S', 'M', 'T', 'W', 'T', 'F', 'S']) g.appendChild(el('div', 'wk', d));
    const first = new Date(cal.y, cal.m, 1).getDay();
    const days = new Date(cal.y, cal.m + 1, 0).getDate();
    for (let k = 0; k < first; k++) g.appendChild(el('div', ''));
    for (let d = 1; d <= days; d++) {
      const day = ymd(cal.y, cal.m, d);
      const has = cal.saved.has(day);
      const future = day > todayS;
      const b = el('button', 'calcell' + (has ? ' has' : '') + (day === todayS ? ' today' : ''), String(d));
      if (has) b.title = cal.saved.get(day) + ' news saved';
      if (future) b.disabled = true;
      else b.onclick = () => { closePop($('datesPop')); setTimeout(() => openDay(day, has), 200); };
      g.appendChild(b);
    }
    grid.appendChild(g);
    $('calNext').disabled = cal.y === now.getFullYear() && cal.m >= now.getMonth();
  }
  async function openDay(day, has) {
    if (has) {
      filter = null; starred = false; wordsMode = false; binMode = false; $('search').value = '';
      buildChips();
      await reload();
      const h = document.querySelector('.dayhead[data-day="' + day + '"]');
      if (h) h.scrollIntoView({ block: 'start', behavior: 'smooth' });
      return;
    }
    toast('No newspaper is saved for this day. Each day\u2019s newspapers are brought in on that day.');
  }

  // The news of a past date: headlines with tick boxes; only the ticked ones are read and saved.
  let dayBusy = false;
  async function findDayNews(day) {
    const pretty = new Date(day + 'T12:00:00').toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'long', year: 'numeric' });
    $('dayTitle').textContent = '\u{1F4C5} ' + pretty;
    $('dayList').textContent = '';
    $('dayBtns').hidden = true;
    $('dayStatus').textContent = 'No news is saved for this day. Finding that day\u2019s news\u2026 You will see the headlines first and choose which to save \u2014 nothing is saved unless you say so.';
    $('dayPop').hidden = false;
    dayBusy = true;
    const r = await KN.findDay(day);
    dayBusy = false;
    if ($('dayPop').hidden) return;
    if (!r || !r.ok) { $('dayStatus').textContent = '\u26A0\uFE0F ' + ((r && r.error) || 'Could not search. Try again.'); return; }
    if (!r.items.length) { $('dayStatus').textContent = 'No confirmed news was found for this date in your topics.'; return; }
    $('dayStatus').textContent = r.items.length + ' news found. Untick what you don\u2019t want, then save. Nothing is saved until you click Save.';
    let topicNow = '';
    r.items.forEach((x, i) => {
      if (x.topic !== topicNow) {
        topicNow = x.topic;
        const tp = topic(x.topic);
        const h = el('div', 'daytopic', tp.emoji + '  ' + tp.name);
        h.style.color = tp.color;
        $('dayList').appendChild(h);
      }
      const lab = el('label', 'dayitem');
      const cb = document.createElement('input');
      cb.type = 'checkbox'; cb.checked = true; cb.dataset.i = i;
      const txt = el('div', null);
      txt.appendChild(el('div', 't', x.title));
      txt.appendChild(el('div', 'meta', x.source));
      lab.append(cb, txt);
      $('dayList').appendChild(lab);
    });
    $('dayBtns').hidden = false;
    $('dayYes').disabled = false; $('dayNo').disabled = false;
    $('dayNo').onclick = () => { KN.forgetDay(); closePop($('dayPop')); };
    $('dayYes').onclick = async () => {
      const picked = [...$('dayList').querySelectorAll('input:checked')].map((c) => +c.dataset.i);
      if (!picked.length) { toast('Tick at least one news, or click Don\u2019t save'); return; }
      $('dayYes').disabled = true; $('dayNo').disabled = true;
      dayBusy = true;
      $('dayStatus').textContent = '\u23F3 Saving\u2026';
      const n = await KN.saveDay(day, picked);
      dayBusy = false;
      closePop($('dayPop'));
      toast(n ? 'Saved ' + n + ' news for ' + pretty : 'Those articles could not be read, so nothing was saved');
      settings = await KN.settings();
      if (n) setTimeout(() => openDay(day, true), 250);
    };
  }


  // ---------------------------------------------------------------- settings

  async function set(k, v) {
    settings = await KN.setSetting(k, v);
    showStatus();
  }

  function toggleRow(label, key, opts = {}) {
    const row = el('div', 'row');
    const id = 'tg_' + key;
    const lab = el('label', null, label);
    lab.htmlFor = id;
    const t = el('input', 'toggle');
    t.type = 'checkbox';
    t.id = id;
    // opts.save: the switch means "save this news" for a setting that is stored as "block it" (so it is turned round)
    t.checked = opts.fixed !== undefined ? opts.fixed : (opts.save ? !settings[key] : !!settings[key]);
    t.disabled = opts.fixed !== undefined;
    t.onchange = async () => {
      await set(key, opts.save ? !t.checked : t.checked);
      // a topic switched on or off appears in or leaves the ☰ menu, and its stories show or hide
      if (key.startsWith('topic_') || ['b_ent', 'b_biz', 'b_crime', 'bengal'].includes(key)) { buildChips(); reload(); }
    };
    row.append(lab, t);
    return row;
  }

  function textField(key, placeholder, secret) {
    const f = el('input', 'field');
    f.type = secret ? 'password' : 'text';
    f.value = settings[key] || '';
    f.placeholder = placeholder;
    f.onchange = () => set(key, f.value.trim());
    return f;
  }

  function section(body, title) {
    body.appendChild(el('div', 'sec', title.toUpperCase()));
    const b = el('div', 'secbox');
    body.appendChild(b);
    return b;
  }

  function showSettings() {
    const body = $('settingsBody');
    body.textContent = '';

    const sc = section(body, 'Collection');
    const st = el('div', 'setstatus');
    st.id = 'setStatus';
    st.textContent = busy ? '\u23F3 Collecting today\u2019s news\u2026' : summary();
    sc.appendChild(st);

    const s0 = section(body, 'Appearance');
    const lr = el('div', 'row');
    lr.appendChild(el('label', null, '\u{1F317}  Look'));
    const look = glassSelect([['system', 'Same as Windows'], ['light', '\u2600\uFE0F Light'], ['dark', '\u{1F319} Dark']],
      settings.theme || 'system', async (v) => { await set('theme', v); applyLook(); });
    lr.appendChild(look);
    s0.appendChild(lr);

    // the newspapers: one switch each, grouped by country — on: that paper is brought in every day
    const s1 = section(body, 'Newspapers');
    s1.appendChild(el('div', 'small', 'Switch on the newspapers you want. Each day the app brings in every section of each one '
      + '(front page, national, world, business, sport, science, opinion\u2026) with the pictures, all inside the app. English newspapers only.'));
    let lastCc = '';
    for (const t of topics) {
      if (t.extra || !t.cc) continue;
      if (t.cc !== lastCc) {
        lastCc = t.cc;
        const ch = el('div', 'small', t.emoji + '  ' + t.country);
        ch.style.fontWeight = '700';
        ch.style.marginTop = '12px';
        s1.appendChild(ch);
      }
      s1.appendChild(toggleRow(t.name, 'topic_' + t.id));
    }

    const s3 = section(body, 'Every day');
    const tr = el('div', 'row');
    tr.appendChild(el('label', null, '⏰  Collect news at'));
    const time = el('button', 'btn timebtn', timeLabel(settings.hour, settings.minute));
    time.onclick = () => glassTime(settings.hour, settings.minute, async (h, m) => {
      await set('hour', h);
      await set('minute', m);
      time.textContent = timeLabel(h, m);
    });
    tr.appendChild(time);
    s3.appendChild(tr);

    const nr = el('div', 'row');
    nr.appendChild(el('label', null, '\u{1F4F0}  Articles per newspaper each day'));
    const num = el('div', 'num');
    const minus = el('button', null, '−'), val = el('span', null, String(settings.max_per_topic)), plus = el('button', null, '+');
    minus.onclick = async () => { const n = Math.max(5, settings.max_per_topic - 5); await set('max_per_topic', n); val.textContent = n; };
    plus.onclick = async () => { const n = Math.min(200, settings.max_per_topic + 5); await set('max_per_topic', n); val.textContent = n; };
    num.append(minus, val, plus);
    nr.appendChild(num);
    s3.appendChild(nr);

    const kr = el('div', 'row');
    kr.appendChild(el('label', null, '\u{1F5C2}️  Keep saved news'));
    const keep = glassSelect([[0, 'Forever'], [30, '30 days'], [90, '90 days'], [180, '180 days'], [365, '1 year']],
      Number(settings.keep_days), (v) => set('keep_days', Number(v)));
    kr.appendChild(keep);
    s3.appendChild(kr);
    s3.appendChild(el('div', 'small', 'Starred news is always kept.'));
    s3.appendChild(toggleRow('\u{1F514}  Notify me when news is saved', 'notify'));
    s3.appendChild(toggleRow('\u{1F5A5}️  Start with Windows (in the tray, so news is collected daily)', 'start_with_windows'));

    const s4 = section(body, 'Better summaries (optional)');
    s4.appendChild(el('div', 'small', 'Without a key, the app picks the important sentences itself. With a free Gemini key '
      + '(aistudio.google.com) Gemini also double-checks for politics, writes short clear points plus one line to remember, '
      + 'and joins reports of the same news into one story.'));
    const key = textField('gemini_key', 'Paste Gemini API key', true);
    s4.appendChild(key);
    const test = el('button', 'btn', 'Test key');
    test.onclick = async () => {
      test.textContent = 'Testing…';
      const msg = await KN.testKey(key.value);
      settings = await KN.settings();
      test.textContent = 'Test key';
      toast(msg);
    };
    s4.appendChild(test);
    // a second key only for word meanings, so looking up words never uses up the summary key's free limit
    const mh = el('div', 'small', '\u{1F4D6} Word meanings key (optional): a second free Gemini key used only to find the Bengali '
      + 'meanings of words you save. Leave it empty to use the key above.');
    mh.classList.add('gap');
    s4.appendChild(mh);
    const mkey = textField('meaning_key', 'Paste Gemini key for word meanings', true);
    s4.appendChild(mkey);
    const mtest = el('button', 'btn', 'Test meanings key');
    mtest.onclick = async () => {
      mtest.textContent = 'Testing\u2026';
      const msg = await KN.testMeaningKey(mkey.value);
      settings = await KN.settings();
      mtest.textContent = 'Test meanings key';
      toast(msg);
    };
    s4.appendChild(mtest);

    const sy = section(body, 'Sync phone \u2194 PC');
    sy.appendChild(el('div', 'small', 'Keeps the PC and the phone on ONE diary: stories, words, meanings, stars and deletes. '
      + 'Uses a private GitHub repository that only you can see. Put the same repository and token in the phone app.'));
    sy.appendChild(el('div', 'small', 'Repository (owner/name):'));
    sy.appendChild(textField('sync_repo', 'shivarghyadas-code/World-Newspaper-Data'));
    sy.appendChild(el('div', 'small', 'GitHub token:'));
    sy.appendChild(textField('sync_token', 'Paste the token (github_pat_\u2026)', true));
    const syncState = el('div', 'small', syncText());
    syncState.id = 'syncState';
    sy.appendChild(syncState);
    const sbtn = el('button', 'btn fill', '\u{1F504} Sync now');
    sbtn.onclick = async () => {
      syncState.textContent = 'Syncing\u2026';
      const r = await KN.syncNow();
      settings = await KN.settings();
      syncState.textContent = syncText();
      toast(r.n < 0 ? (r.note || 'Sync failed') : r.n === 0 ? 'Synced \u2014 already the same as the other device'
        : 'Synced \u2014 ' + r.n + (r.n === 1 ? ' change' : ' changes') + ' from the other device');
    };
    sy.appendChild(sbtn);

    // backup (PDF and text file) is in the ☰ menu

    body.appendChild(el('div', 'about', 'Private app: no account, no ads, no tracking. News comes from Google News, NASA, Space.com, '
      + 'ScienceDaily, Phys.org, TechXplore and The Hindu, and is saved only on this PC. Closing the window keeps it running in the '
      + 'tray (next to the clock); right-click the tray icon and choose Quit to stop it. Version ' + version));
    $('settingsPop').hidden = false;
  }

  // ---------------------------------------------------------------- start

  // Light or dark look: "system" follows Windows
  const darkQuery = window.matchMedia('(prefers-color-scheme: dark)');
  function applyLook() {
    const t = settings.theme || 'system';
    const dark = t === 'dark' || (t === 'system' && darkQuery.matches);
    document.body.classList.toggle('dark', dark);
  }
  darkQuery.addEventListener('change', applyLook);

  async function start() {
    const i = await KN.init();
    topics = i.topics;
    settings = i.settings;
    setupPaper();
    applyLook();
    setZoom(Number(settings.story_zoom) || 1, false);
    setWordZoom(Number(settings.word_zoom) || 1, false);
    const ph = document.querySelector('#wordPop .pophead');
    if (ph && !ph.querySelector('.wzbar')) ph.insertBefore(wordZoomBar(), ph.querySelector('.x'));
    busy = i.busy;
    version = i.version;
    $('today').textContent = new Date().toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long' });
    showStatus(i.status);
    buildChips();
    reload();

    $('search').addEventListener('input', () => reload());
    $('btnCollect').onclick = () => {
      if (busy) { toast(lastStatus || 'Collecting today\u2019s news\u2026'); return; }
      busy = true; showStatus('Starting…'); loader.start(); KN.collect();
    };
    $('btnDates').onclick = showDates;
    watchSelection();
    // ✕ inside the search boxes clears everything typed or spoken
    document.querySelectorAll('.clearx').forEach((x) => {
      const box = $(x.dataset.for);
      const sync = () => { x.hidden = !box.value; };
      box.addEventListener('input', sync);
      new MutationObserver(sync).observe(box, { attributes: true });
      setInterval(sync, 700);                     // also after voice typing fills the box
      const clear = (ev) => {
        if (ev) { ev.preventDefault(); ev.stopPropagation(); }
        box.value = '';
        box.dispatchEvent(new Event('input', { bubbles: true }));
        box.focus();
        sync();
      };
      // clear the moment it is pressed (mouse, touch or pen), and on a keyboard click too
      x.addEventListener('pointerdown', clear);
      x.addEventListener('click', (ev) => { if (box.value) clear(ev); });
    });
    $('calPrev').onclick = () => { if (cal.years) return; cal.m--; if (cal.m < 0) { cal.m = 11; cal.y--; } drawCal(); };
    $('calNext').onclick = () => { if (cal.years) return; cal.m++; if (cal.m > 11) { cal.m = 0; cal.y++; } drawCal(); };
    $('calTitle').onclick = () => { cal.years = !cal.years; drawCal(); };
    $('dayClose').onclick = () => { if (!dayBusy || confirm('Stop and leave without saving?')) { KN.forgetDay(); closePop($('dayPop')); } };
    KN.on('dayfind', (s) => { if (dayBusy && !$('dayPop').hidden) $('dayStatus').textContent = '\u23F3 ' + s; });
    $('btnResearch').onclick = () => { closePop($('drawer')); setTimeout(openResearch, 120); };
    $('rMic').onclick = () => voiceInto($('rQuery'), $('rMic'));
    $('rGo').onclick = runResearch;
    $('rQuery').addEventListener('keydown', (e) => { if (e.key === 'Enter' && (e.ctrlKey || !e.shiftKey)) { e.preventDefault(); runResearch(); } });
    KN.on('research', (s) => { if (researching) $('rStatus').textContent = '\u23F3 ' + s; });
    $('btnMenu').onclick = () => {
      if (!$('drawer').hidden) { closePop($('drawer')); return; }
      if ($('btnMenu').classList.contains('spin')) return;
      buildChips();
      // first the three lines turn, then the menu grows out of the ☰ itself
      $('btnMenu').classList.add('spin');
      setTimeout(() => {
        $('drawer').hidden = false;
        const b = $('btnMenu').getBoundingClientRect();
        $('drawer').querySelector('.drawer').style.transformOrigin = (b.left + b.width / 2) + 'px ' + (b.top + b.height / 2) + 'px';
      }, 260);
    };
    $('btnWords').onclick = async () => {
      if (wordsMode) { wordsMode = false; } else { wordsMode = true; binMode = false; starred = false; filter = null; }
      buildChips();
      await reload();
      // the list grows out of the 📖 button
      const l = $('list'), r = l.getBoundingClientRect(), b = $('btnWords').getBoundingClientRect();
      l.style.transformOrigin = (b.left + b.width / 2 - r.left) + 'px ' + (b.top + b.height / 2 - r.top) + 'px';
      l.classList.remove('grow'); void l.offsetWidth; l.classList.add('grow');
    };
    $('btnSettings').onclick = showSettings;
    document.querySelectorAll('[data-close]').forEach((b) => { b.onclick = () => closePop($(b.dataset.close)); });
    document.querySelectorAll('.pop').forEach((p) => p.addEventListener('click', (e) => {
      if (e.target === p) { closePop(p); if (p.id === 'settingsPop') { buildChips(); reload(); } }
    }));
    $('settingsPop').querySelector('.x').addEventListener('click', () => { buildChips(); reload(); });
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') document.querySelectorAll('.pop').forEach((p) => closePop(p));
      if (e.key === 'F5') { busy = true; showStatus('Starting…'); KN.collect(); }
    });

    KN.on('busy', (b) => {
      busy = b;
      showStatus();
      if (b) loader.start();
      else loader.finish(async () => { await reload(); const l = $('list'); l.classList.remove('appear'); void l.offsetWidth; l.classList.add('appear'); });
    });
    KN.on('status', (s) => { if (busy) { lastStatus = s; showStatus(s); } });
    KN.on('progress', (p) => { if (busy) loader.set(p); });
    KN.on('reload', async () => { settings = await KN.settings(); busy = false; showStatus(); if (!loader.on) reload(); });
    KN.on('toast', toast);
    KN.on('synced', async () => {
      settings = await KN.settings();
      if (!busy) showStatus();
      const st = document.getElementById('syncState');
      if (st) st.textContent = syncText();
    });
    setInterval(() => { if (!busy) showStatus(); }, 60000);
  }

  // ================================================================ 📰 read as newspaper (pages that curl like paper)
  // One day of one newspaper as real pages: the front page first, then a page per article. Drag the right edge (or
  // click ▶ / the turned-up corner / the → key) and the page curls over like paper; the back of the sheet shows the
  // printing faintly, the wrong way round. In a wide window two pages lie side by side like an open newspaper.
  const npPretty = (day) => new Date(day + 'T12:00:00').toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  const NP = { paper: null, day: '', items: [], page: 0, spread: false, turning: false };

  function npWide() { return window.innerWidth >= 1150; }

  async function openPaper(paperId, day, articleId) {
    const t = topic(paperId);
    if (!t || !t.cc) return;
    const all = await KN.list(paperId, '', false);
    const items = all.filter((n) => n.day === day);
    const order = (n) => { const s = (n.checked || '').split(' \u2022 ')[0].trim().toLowerCase(); const i = (t.sections || []).findIndex((x) => x.toLowerCase() === s); return i < 0 ? 999 : i; };
    items.sort((a, b) => (order(a) - order(b)) || (b.time - a.time));
    NP.paper = t; NP.day = day; NP.items = items; NP.spread = npWide();
    const at = articleId ? items.findIndex((n) => n.id === articleId) + 1 : 0;
    NP.page = NP.spread ? at - (at % 2) : at;
    $('npName').textContent = t.emoji + '  ' + t.name;
    $('paperPop').style.setProperty('--npc', t.color);
    $('paperPop').hidden = false;
    npShow();
  }
  function closePaper() { if (!NP.turning) $('paperPop').hidden = true; }
  const npTotal = () => NP.items.length + 1;
  const npSection = (n) => ((n.checked || '').split(' \u2022 ')[0].trim() || 'News');

  function npPage(i) {
    const sheet = el('div', 'npage');
    const col = el('div', 'npcol');
    sheet.appendChild(col);
    if (i === 0) npFront(col); else npArticle(col, NP.items[i - 1]);
    col.appendChild(el('div', 'npfoot', '\u2014 ' + (i + 1) + ' \u2014'));
    if (i + 1 < npTotal()) {
      const corner = el('button', 'npcorner', '\u25B6');
      corner.title = 'Turn the page';
      corner.onclick = (e) => { e.stopPropagation(); npTurn(1); };
      sheet.appendChild(corner);
    }
    return sheet;
  }
  function npPicture(col, n) {
    const pics = splitMedia(n.pics);
    if (!pics.length) return;
    const [url, cap] = pics[0];
    const fig = el('figure', 'nppic');
    const img = el('img');
    fig.appendChild(img);
    if (cap) fig.appendChild(el('figcaption', null, cap));
    col.appendChild(fig);
    KN.picture(url).then((d) => { if (d) img.src = d; else fig.remove(); });
  }
  function npFront(col) {
    const t = NP.paper;
    col.appendChild(el('div', 'nprule thick'));
    col.appendChild(el('div', 'npmast', t.name));
    col.appendChild(el('div', 'nprule'));
    const dr = el('div', 'npdate');
    dr.appendChild(el('span', null, npPretty(NP.day).toUpperCase()));
    dr.appendChild(el('span', null, t.emoji + ' ' + (t.country || '').toUpperCase()));
    col.appendChild(dr);
    col.appendChild(el('div', 'nprule thick'));
    if (!NP.items.length) { col.appendChild(el('p', 'npbody', 'No articles of this paper are saved for this day.')); return; }
    let lead = NP.items.slice(0, 8).findIndex((n) => splitMedia(n.pics).length);
    if (lead < 0) lead = 0;
    const n = NP.items[lead];
    col.appendChild(el('div', 'npkick', npSection(n).toUpperCase()));
    const h = el('h2', 'nphead big', n.title);
    h.onclick = () => npTurnTo(lead + 1);
    col.appendChild(h);
    npPicture(col, n);
    for (const p of (n.points || []).slice(0, 2)) col.appendChild(el('p', 'npbody', p));
    const cont = el('div', 'npcont', 'Continued on page ' + (lead + 2) + '  \u25B6');
    cont.onclick = () => npTurnTo(lead + 1);
    col.appendChild(cont);
    col.appendChild(el('div', 'nprule thick'));
    col.appendChild(el('div', 'npinside', 'INSIDE TODAY'));
    col.appendChild(el('div', 'nprule'));
    NP.items.forEach((m, k) => {
      if (k === lead) return;
      const row = el('div', 'nprow');
      const tx = el('div');
      tx.appendChild(el('div', 'npkick small', npSection(m).toUpperCase()));
      tx.appendChild(el('div', 'nprowt', m.title));
      row.appendChild(tx);
      row.appendChild(el('div', 'nppg', 'p. ' + (k + 2)));
      row.onclick = () => npTurnTo(k + 1);
      col.appendChild(row);
    });
  }
  function npArticle(col, n) {
    const head = el('div', 'nprun');
    head.appendChild(el('span', 'npserif', NP.paper.name));
    head.appendChild(el('span', null, npPretty(n.day)));
    col.appendChild(head);
    col.appendChild(el('div', 'nprule'));
    col.appendChild(el('div', 'npkick', npSection(n).toUpperCase()));
    col.appendChild(el('h2', 'nphead', n.title));
    const d = new Date(n.time);
    col.appendChild(el('div', 'npby', d.toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric' }) + ' \u2022 ' + clock(n.time)));
    npPicture(col, n);
    const text = el('div', 'nptext');
    if (!(n.points || []).length) text.appendChild(el('p', 'npbody', 'This article\u2019s text is not saved yet. Click \u201COpen article\u201D to bring it in.'));
    for (const p of n.points || []) text.appendChild(el('p', 'npbody', fix(p)));
    col.appendChild(text);
    if ((n.checked || '').includes('only this part')) col.appendChild(el('div', 'nppaid', 'The newspaper gives only this part for free.'));
    const open = el('div', 'npcont', 'Open article (words, star, copy)  \u2197');
    open.onclick = () => { closePaper(); openArticle(n.id, n); };
    col.appendChild(open);
  }
  function npHolder(i) {
    const f = el('div', 'npholder' + (NP.spread ? ' two' : ''));
    f.appendChild(npPage(i));
    if (NP.spread) {
      f.appendChild(i + 1 < npTotal() ? npPage(i + 1) : el('div', 'npage blank'));
      f.appendChild(el('div', 'npspine'));
    }
    return f;
  }
  function npBar() {
    const tot = npTotal();
    $('npPage').textContent = NP.spread && NP.page + 1 < tot ? 'Pages ' + (NP.page + 1) + '\u2013' + (NP.page + 2) + ' of ' + tot : 'Page ' + (NP.page + 1) + ' of ' + tot;
    $('npPrev').disabled = NP.page === 0;
    $('npNext').disabled = NP.page + (NP.spread ? 2 : 1) >= tot;
  }
  function npShow() {
    const b = $('npBook');
    b.textContent = '';
    b.appendChild(npHolder(NP.page));
    npBar();
  }
  function npTurn(dir) {
    const step = NP.spread ? 2 : 1;
    const target = NP.page + dir * step;
    if (dir > 0 && target >= npTotal()) return;
    if (dir < 0 && NP.page === 0) return;
    npTurnTo(Math.max(0, target));
  }
  function npTurnTo(target) {
    if (NP.turning) return;
    if (NP.spread) target -= target % 2;
    if (target === NP.page || target < 0 || target >= npTotal()) return;
    const c = npBegin(target, false);
    npPlay(c, target > NP.page, () => npFinish(c, true));
  }

  // --- the curl. The corner C is pulled to P; the fold is the line half-way between them, at right angles to CP.
  // The part of the page beyond the fold is lifted (the page underneath shows), and drawn again mirrored across the
  // fold: that is the flap.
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

  function npBegin(target, top) {
    NP.turning = true;
    const b = $('npBook');
    const W = b.clientWidth, H = b.clientHeight;
    const forward = target > NP.page;
    const cur = b.firstChild;
    const tgt = npHolder(target);
    // forward: the current pages curl away from over the target; back: the target pages come back over the current
    const front = forward ? cur : tgt, under = forward ? tgt : cur;
    b.textContent = '';
    b.appendChild(under);
    // under the lifted part: a shadow along the fold
    const shadeBox = el('div', 'npclip'), shade = el('div', 'npshade');
    shadeBox.appendChild(shade);
    b.appendChild(shadeBox);
    b.appendChild(front);
    // the flap (with a soft shadow of its own)
    const flapWrap = el('div', 'npflapwrap'), flap = el('div', 'npflap');
    if (NP.spread) {
      // the back of the turning sheet is the next left-hand page
      const lower = forward ? tgt : cur;
      const backPage = lower.firstChild.cloneNode(true);
      backPage.classList.add('npback');
      backPage.style.left = W / 2 + 'px';
      backPage.style.width = W / 2 + 'px';
      flap.appendChild(backPage);
      const dim = el('div', 'npdim');
      flap.appendChild(dim);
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
    const hinge = NP.spread ? W / 2 : 0;
    const c = { forward, target, front, under, flap, shade, shadeBox, gloss, glossBox, W, H, hinge, cx: W, cy: top ? 0 : H, px: W, py: top ? 0 : H };
    c.done = 2 * hinge - W;
    npPull(c, forward ? c.cx : c.done, c.cy);
    return c;
  }
  function copyPictures(from, to) {
    const a = from.querySelectorAll('img'), z = to.querySelectorAll('img');
    a.forEach((img, i) => { if (z[i] && img.src) z[i].src = img.src; });
    const sa = from.querySelectorAll('.npcol'), sz = to.querySelectorAll('.npcol');
    sa.forEach((s, i) => { if (sz[i]) sz[i].scrollTop = s.scrollTop; });
  }
  function npPull(c, x, y) {
    const { W, H, hinge } = c;
    const span = W - hinge;
    let dx = x - hinge, dy = y - c.cy, d = Math.hypot(dx, dy);
    if (d > span) { x = hinge + dx * span / d; y = c.cy + dy * span / d; }
    const oy = H - c.cy, diag = Math.hypot(span, H);
    dx = x - hinge; dy = y - oy; d = Math.hypot(dx, dy);
    if (d > diag) { x = hinge + dx * diag / d; y = oy + dy * diag / d; }
    c.px = x; c.py = y;
    const vx = x - c.cx, vy = y - c.cy, len = Math.hypot(vx, vy);
    const rect = [[0, 0], [W, 0], [W, H], [0, H]];
    if (len < 0.5) {
      c.front.style.clipPath = 'none';
      c.flap.style.display = 'none';
      c.shadeBox.style.display = c.glossBox.style.display = 'none';
      return;
    }
    c.flap.style.display = c.shadeBox.style.display = c.glossBox.style.display = '';
    const nx = vx / len, ny = vy / len, mx = (c.cx + x) / 2, my = (c.cy + y) / 2;
    const side = (p) => (p[0] - mx) * nx + (p[1] - my) * ny;          // > 0: the finger's side of the fold
    const flat = clipHalf(rect, side);                                   // the part still lying flat
    const sheet = clipHalf([[hinge, 0], [W, 0], [W, H], [hinge, H]], (p) => -side(p));   // the lifted part of the sheet
    c.front.style.clipPath = polyCss(flat);
    // the flap: drawing at X shows at its mirror across the fold
    const k = 2 * (mx * nx + my * ny);
    const a = 1 - 2 * nx * nx, bb = -2 * nx * ny, dd = 1 - 2 * ny * ny;
    c.flap.style.clipPath = polyCss(sheet);
    c.flap.style.transform = 'matrix(' + [a, bb, bb, dd, k * nx, k * ny].map((v) => v.toFixed(5)).join(',') + ')';
    const mirror = (p) => [a * p[0] + bb * p[1] + k * nx, bb * p[0] + dd * p[1] + k * ny];
    // shadow on the page underneath, along the fold
    c.shadeBox.style.clipPath = polyCss(sheet);
    const ang = Math.atan2(-ny, -nx) * 180 / Math.PI;
    Object.assign(c.shade.style, { left: mx + 'px', top: (my - 2 * (W + H)) + 'px', height: 4 * (W + H) + 'px', transform: 'rotate(' + ang + 'deg)' });
    // light and shade across the flap, so it looks bent
    c.glossBox.style.clipPath = polyCss(sheet.map(mirror));
    const ang2 = Math.atan2(ny, nx) * 180 / Math.PI;
    Object.assign(c.gloss.style, { left: mx + 'px', top: (my - 2 * (W + H)) + 'px', height: 4 * (W + H) + 'px', width: Math.min(len / 2, 70) + 'px', transform: 'rotate(' + ang2 + 'deg)' });
  }
  function npAnimate(ms, f, end) {
    const start = performance.now();
    const step = (now) => {
      const t = Math.min(1, (now - start) / ms);
      f(0.5 - 0.5 * Math.cos(Math.PI * t));
      if (t < 1) requestAnimationFrame(step); else end();
    };
    f(0);
    requestAnimationFrame(step);
  }
  function npPlay(c, forward, end) {
    const sx = c.cx, sy = c.cy, ex = c.done;
    npAnimate(NP.spread ? 900 : 760, (t) => {
      const kk = forward ? t : 1 - t;
      npPull(c, sx + (ex - sx) * kk, sy - Math.sin(Math.PI * kk) * c.H * 0.22);
    }, end);
  }
  /** changed: the target page is the one shown now. */
  function npFinish(c, changed) {
    const b = $('npBook');
    const keep = changed ? c.target : NP.page;
    NP.page = keep;
    b.textContent = '';
    const stay = (changed === c.forward) ? c.under : c.front;
    stay.style.clipPath = 'none';
    b.appendChild(stay);
    NP.turning = false;
    npBar();
  }
  // your mouse (or finger on a touch screen) on the edge of the page
  let npDrag = null;
  function npDown(e) {
    if (NP.turning || $('paperPop').hidden) return;
    const b = $('npBook'), r = b.getBoundingClientRect();
    const x = e.clientX - r.left, y = e.clientY - r.top;
    const fwd = x > r.width - 70 && NP.page + (NP.spread ? 2 : 1) < npTotal();
    const back = x < 50 && NP.page > 0;
    if (!fwd && !back) return;
    npDrag = { sx: x, sy: y, fwd, started: false, c: null, lastX: x, lastT: performance.now(), v: 0 };
  }
  function npMove(e) {
    if (!npDrag) return;
    const r = $('npBook').getBoundingClientRect();
    const x = e.clientX - r.left, y = e.clientY - r.top;
    if (!npDrag.started) {
      if (Math.abs(x - npDrag.sx) < 10) return;
      npDrag.started = true;
      const step = NP.spread ? 2 : 1;
      npDrag.c = npBegin(npDrag.fwd ? NP.page + step : Math.max(0, NP.page - step), npDrag.sy < r.height / 2);
    }
    const now = performance.now();
    npDrag.v = (x - npDrag.lastX) / Math.max(1, now - npDrag.lastT) * 1000;
    npDrag.lastX = x; npDrag.lastT = now;
    npPull(npDrag.c, x, y);
    e.preventDefault();
  }
  function npUp() {
    if (!npDrag) return;
    const d = npDrag;
    npDrag = null;
    if (!d.started) return;
    const c = d.c, x = c.px, y = c.py;
    const mid = (c.cx + c.done) / 2;
    const over = d.v < -600 || (d.v < 600 && x < mid);
    const tx = over ? c.done : c.cx, ty = c.cy;
    npAnimate(320, (t) => npPull(c, x + (tx - x) * t, y + (ty - y) * t), () => npFinish(c, c.forward === over));
  }
  function setupPaper() {
    $('npClose').onclick = closePaper;
    $('npPrev').onclick = () => npTurn(-1);
    $('npNext').onclick = () => npTurn(1);
    const b = $('npBook');
    b.addEventListener('pointerdown', npDown);
    window.addEventListener('pointermove', npMove);
    window.addEventListener('pointerup', npUp);
    document.addEventListener('keydown', (e) => {
      if ($('paperPop').hidden) return;
      if (e.key === 'ArrowRight' || e.key === 'PageDown') { e.preventDefault(); npTurn(1); }
      else if (e.key === 'ArrowLeft' || e.key === 'PageUp') { e.preventDefault(); npTurn(-1); }
      else if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); closePaper(); }
    }, true);
    window.addEventListener('resize', () => {
      if ($('paperPop').hidden || NP.turning) return;
      const w = npWide();
      if (w !== NP.spread) { NP.spread = w; if (w) NP.page -= NP.page % 2; npShow(); }
    });
  }
  /** The chip: the chosen paper's latest day, or a list of papers to choose from. */
  async function readAsNewspaper() {
    if (filter && topic(filter).cc) {
      const l = await KN.list(filter, '', false);
      if (!l.length) { toast('No articles of ' + topic(filter).name + ' saved yet.'); return; }
      openPaper(filter, l[0].day);
      return;
    }
    const box = $('npChoose');
    box.textContent = '';
    let any = false;
    for (const t of topics) {
      if (!t.cc) continue;
      const l = await KN.list(t.id, '', false);
      if (!l.length) continue;
      any = true;
      const row = el('div', 'dateRow', t.emoji + '  ' + t.name + '   \u2022 ' + npPretty(l[0].day));
      row.onclick = () => { $('npChoosePop').hidden = true; openPaper(t.id, l[0].day); };
      box.appendChild(row);
    }
    if (!any) { toast('No newspaper saved yet. Click \u21BB to bring in today\u2019s papers.'); return; }
    $('npChoosePop').hidden = false;
  }


  start();
})();
