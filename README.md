# World Newspaper

A private app for a Samsung Tab and a Windows PC that shows newspapers as real printed pages, like a real newspaper:

- **The Telegraph**: exactly as it was printed, from the paper's own e-paper (main paper only; T2 and other supplements are left out).
- **Every other paper** (📰: Times of India, The Hindu, Indian Express, NYT, The Guardian, Dawn, The Straits Times and 40 more): a **replica edition**. The app reads the paper's own website in a hidden built-in browser and sets it as printed pages, with masthead, front page, a page per section, four columns, photos and "continued on page N". Pages are drawn sharp (2400 × 3712) so the print stays clear when enlarged. Only what the website shows for free is used.
- **📄 Save this paper as PDF** (Settings) saves the day's pages as one PDF.

- It opens on today's **front page** (Calcutta edition; North Bengal and South Bengal can be chosen in Settings).
- **Turning pages:** drag the edge of a page with a finger or the mouse (or tap ▶, or press →) and the page **curls over like paper**. The back of the sheet shows the print faintly through.
- **Two pages side by side:** on the Tab in landscape, or a wide PC window, the paper lies open with two pages side by side, and the right-hand page turns over onto the left.
- **Reading the small print:** pinch or double-tap a page on the Tab, or double-click on the PC. Drag to move around the page.
- **☰ Sections** jumps to Front Page, Foreign, Nation, State, Metro, Business, Opinion, Sports, T2 and so on.
- **📅** opens the paper of an earlier day.
- **Offline reading:** the whole day's paper is brought onto the device in the background, so pages turn without waiting and the paper reads offline. Papers are kept for 14 days by default (Settings).

The pages come from The Telegraph's own e-paper (epaper.telegraphindia.com), which the paper publishes free to read.

## Downloads
- **Android (Samsung Tab):** https://github.com/shivarghyadas-code/World-Newspaper/raw/download/World-Newspaper.apk
- **Windows PC:** https://github.com/shivarghyadas-code/World-Newspaper/releases/download/windows/World-Newspaper-Setup.exe

## Build
GitHub Actions builds the APK on every push to `main` (`build.yml`) and the Windows installer whenever `desktop/` changes (`desktop.yml`). The repository secret `KEYSTORE_PASS` locks the signing key, so every update installs over the old app.
