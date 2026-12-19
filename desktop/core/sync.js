'use strict';
/**
 * Keeps the PC and the phone on ONE diary, through a private GitHub repository (same files and rules as the phone):
 * news/2026-12-16.json, words/2026-12.json and meta.json. Newer changes win; deletions travel as "deleted" marks.
 */
const API = process.env.KN_GITHUB_API || 'https://api.github.com/repos/';
const state = { running: false };

const configured = (store) => String(store.get('sync_repo') || '').includes('/') && !!String(store.get('sync_token') || '').trim();

class AuthProblem extends Error {}
class Conflict extends Error {}

async function call(method, url, token, body) {
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), 30000);
  try {
    const res = await fetch(url, {
      method,
      headers: {
        Authorization: 'Bearer ' + token, Accept: 'application/vnd.github+json', 'X-GitHub-Api-Version': '2022-11-28',
        'User-Agent': 'WorldNewspaper', ...(body ? { 'Content-Type': 'application/json; charset=utf-8' } : {}),
      },
      body: body || undefined,
      signal: ctl.signal,
    });
    return { code: res.status, text: await res.text() };
  } finally {
    clearTimeout(timer);
  }
}

function check(code) {
  if (code >= 200 && code < 300) return;
  if (code === 401) throw new AuthProblem('Sync: the GitHub token is not valid (or has expired).');
  if (code === 403 || code === 404) throw new AuthProblem('Sync: cannot reach the repository. Check its name, and that the token has “Contents: Read and write” for it.');
  throw new Error('GitHub answered ' + code);
}

async function tree(repo, token) {
  const r = await call('GET', API + repo + '/git/trees/HEAD?recursive=1', token);
  if (r.code === 409 || (r.code === 404 && r.text.includes('Git Repository is empty'))) return {};
  if (r.code === 404 || r.code === 403) {
    // a brand-new repository with no files also answers "not found" here: ask about the repository itself
    const rr = await call('GET', API + repo, token);
    if (rr.code === 200) return {};
    if (rr.code === 401) throw new AuthProblem('Sync: the GitHub token is not valid (or has expired).');
    throw new AuthProblem('Sync: repository \u201C' + repo + '\u201D not found for this token. Check the name (owner/name, same capital letters) and that the token\'s \u201COnly select repositories\u201D includes it.');
  }
  check(r.code);
  const out = {};
  for (const o of JSON.parse(r.text).tree || []) if (o.type === 'blob') out[o.path] = o.sha;
  return out;
}

async function blob(repo, token, sha) {
  const r = await call('GET', API + repo + '/git/blobs/' + sha, token);
  check(r.code);
  return Buffer.from(JSON.parse(r.text).content || '', 'base64').toString('utf8');
}

async function put(repo, token, path, content, sha) {
  const body = { message: 'World Newspaper sync: ' + path, content: Buffer.from(content, 'utf8').toString('base64') };
  if (sha) body.sha = sha;
  const r = await call('PUT', API + repo + '/contents/' + path, token, JSON.stringify(body));
  if (r.code === 409 || r.code === 422) throw new Conflict('conflict');
  if (r.code === 403 || r.code === 404) throw new AuthProblem('Sync: the token can read the repository but cannot save to it. In the token, set Repository permissions \u2192 Contents \u2192 \u201CRead and write\u201D.');
  check(r.code);
  return JSON.parse(r.text).content.sha;
}

/** @returns how many stories/words changed here (so the screen can refresh), or -1 on failure */
async function run(store) {
  if (!configured(store) || state.running) return 0;
  state.running = true;
  try {
    const n = await doRun(store);
    Object.assign(store.data.settings, { last_sync: Date.now(), sync_note: '' });
    store.save();
    return n;
  } catch (e) {
    store.data.settings.sync_note = e instanceof AuthProblem ? e.message : 'Sync failed: ' + e.message;
    store.save();
    return -1;
  } finally {
    state.running = false;
  }
}

async function doRun(store) {
  const repo = String(store.get('sync_repo')).trim().replace(/^https?:\/\/github\.com\//, '').replace(/\/+$/, '');
  const token = String(store.get('sync_token')).trim();
  const s = store.data;
  if (!s.syncedOnce) store.markAllDirty();      // first time: send everything this PC has

  const remote = await tree(repo, token);
  let changed = 0;
  for (const [p, sha] of Object.entries(remote)) {
    if (s.shas[p] === sha) continue;
    const text = await blob(repo, token, sha);
    if (p === 'meta.json') {
      const m = JSON.parse(text);
      if ((m.lastTime || 0) > (store.get('last_time') || 0)) {
        Object.assign(s.settings, { last_day: m.lastDay || '', last_time: m.lastTime || 0, last_count: m.lastCount || 0, last_note: m.lastNote || '' });
        changed++;
      }
    } else if (p.startsWith('news/') || p.startsWith('words/')) {
      changed += store.mergeFile(p, JSON.parse(text));
    }
    s.shas[p] = sha;
  }
  store.save();

  if (store.get('meta_dirty')) store.markDirty('meta.json');
  for (const p of [...s.dirty]) {
    const content = p === 'meta.json'
      ? JSON.stringify({ lastDay: store.get('last_day'), lastTime: store.get('last_time'), lastCount: store.get('last_count'), lastNote: store.get('last_note') })
      : store.buildFile(p);
    try {
      s.shas[p] = await put(repo, token, p, content, remote[p]);
      s.dirty = s.dirty.filter((x) => x !== p);
      if (p === 'meta.json') s.settings.meta_dirty = false;
      store.save();
    } catch (e) {
      if (!(e instanceof Conflict)) throw e;     // changed on the phone at the same moment: next sync takes it in
    }
  }
  s.syncedOnce = true;
  store.save();
  return changed;
}

module.exports = { run, configured, state };
