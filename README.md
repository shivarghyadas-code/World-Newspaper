# World Newspaper

A private app for a Samsung Tab and a Windows PC that shows **The Telegraph exactly as it was printed**, page after page, like a real newspaper. Nothing else: no article lists, no copied text.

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
