'use strict';
// The PC app's side of the replica: the internet comes through the app (RH), the pages go back to it.
RH.job().then(({ paper, day }) => {
  const host = { get: (u) => RH.get(u), image: (u) => RH.image(u), page: (n, s, d, m) => RH.page(n, s, d, m || '[]'), progress: (t, p) => RH.progress(t, p), done: (ok, m) => RH.done(ok, m || '') };
  Replica.build(paper, day, host).catch((e) => RH.done(false, 'The replica could not be made: ' + e.message));
});
