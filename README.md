# World Newspaper

A private app (Samsung Tab + Windows PC) that brings in **whole English newspapers from around the world** every day: every section of each paper (front page, national, world, business, sport, science, opinion…), each article **in full, with its pictures, inside the app**. It is built from the Knowledge News app, so the design, the pop-ups, the ☰ menu, the 📖 word notebook, dark/light look, the PDF export, the 🗑️ Deleted bin and the phone ↔ PC sync all work the same way.

The only difference: Knowledge News kept a short summary of chosen topics; World Newspaper keeps **the newspaper itself**, article by article, arranged **by publisher** (The Times of India, The Hindu, The New York Times, The Guardian, Dawn, The Straits Times…), not by topic.

## What it does every day
1. At the chosen time (7:00 AM by default), or as soon as the internet comes on after that time, it opens every newspaper switched on in Settings.
2. For each paper it reads **all of its sections** from the paper's own official feeds. A paper with no feeds of its own is read from the list of everything it published that day.
3. It opens each article and keeps **every paragraph, as the paper printed it**, with the article's photos and captions. Only links, "Also read" lines, ads and repeated paragraphs are taken out. Nothing is summarised.
4. It saves the articles under their date, grouped by newspaper, and shows "N new articles saved".

Papers that charge for their articles (for example the NYT, WSJ, FT, The Times) give only the free part; such an article shows *"the newspaper gives only this part for free"*. The app never gets around a paywall.

## Newspapers built in (English only)
50 papers, grouped by country in Settings: India (Times of India, The Hindu, Indian Express, The Telegraph, Hindustan Times, The Statesman, Economic Times, Mint, Deccan Herald, The Tribune, Business Standard), USA, UK, Ireland, Pakistan, Bangladesh, Nepal, Sri Lanka, Singapore, Hong Kong, Japan, China, Korea, Philippines, Malaysia, UAE, Israel, Egypt, Australia, New Zealand, Canada, South Africa, Nigeria, Kenya, Russia, Ukraine and Germany. Switched on at first: The Times of India, The Hindu, The Indian Express, The Telegraph (India), The New York Times and The Guardian.

The list lives in `papers.json`. After editing it, run `python3 tools/gen_papers.py` to update the phone (`Papers.java`) and PC (`desktop/core/papers.js`) copies.

## In the app
- ☰ menu: one entry per newspaper (with its country flag), ★ Starred, 🔎 My research, 📖 My words, 🗑️ Deleted.
- Each card shows the paper, the section and the time; the article screen shows the section, the photos and the full text, with A− / A+ zoom and the full-screen reader.
- Long-press (phone) or double-click (PC) a word to save it with its Bengali meanings.
- Settings: newspapers to bring in, the daily time, **articles per newspaper each day** (40 by default, up to 200), how long to keep articles (30 days by default; starred articles and articles with saved words are always kept), look, PDF export, sync.
- On a tablet the pages stay a comfortable reading width in the middle of the screen, in portrait and landscape.

## Downloads
- **Android (Samsung Tab):** https://github.com/shivarghyadas-code/World-Newspaper/raw/download/World-Newspaper.apk
- **Windows PC:** https://github.com/shivarghyadas-code/World-Newspaper/releases/download/windows/World-Newspaper-Setup.exe

## Sync tablet ↔ PC (one diary)
Create a **private** repository named `World-Newspaper-Data` and a fine-grained token with **Contents: Read and write** for that repository only. In both apps, open Settings → Sync phone ↔ PC, paste the repository and token, and tap Sync now. This diary is separate from Knowledge News.

## Build
GitHub Actions builds the APK on every push to `main` (`build.yml`) and the Windows installer whenever `desktop/` changes (`desktop.yml`). The repository secret `KEYSTORE_PASS` locks the signing key, so every update installs over the old app.
