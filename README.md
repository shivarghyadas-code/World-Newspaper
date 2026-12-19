# Knowledge News

A private Android app for the **Oppo F31 Pro**. Every day it collects news that **builds knowledge** (space and ISRO/NASA missions, science discoveries, technology, environment) and **factual reports of incidents** such as bridge collapses, train accidents, earthquakes and floods. It never saves **political news**. Each story is saved **under its date**, and only its **useful part** is kept.

## What it does every day
1. At your chosen time (7:00 AM by default), or as soon as the internet comes on after that time, it reads:
   - Google News searches (India, English, last 2 days) for each topic: ISRO, Chandrayaan, Gaganyaan, NASA; "scientists discover"; DRDO tests; new species and glaciers; bridge, building or tunnel collapses; derailments and crashes; earthquakes, floods and cyclones; fires and gas leaks; and Kolkata and West Bengal incidents. A separate **🏏 Sports** section searches for cricket, football, the Olympics, athletics, chess and other sports.
   - Direct feeds: NASA, Space.com, ScienceDaily, Phys.org, TechXplore and The Hindu (Science).
2. It throws away **politics** (always), plus sports, films, share market and gadget sales, crime and court cases, horoscopes, lottery results and live blogs. Each of these except politics can be switched on or off.
3. It removes repeated stories (the same bridge collapse from 10 papers is saved once).
4. It opens each article and keeps **only the useful sentences**: what happened, where, when, the numbers, and why or how it happened. Politicians' statements, blame, compensation announcements, "Also read" links and ads are cut out. An article that is mostly politics is dropped even when its headline looks harmless.
5. It saves the story on the phone under the **news date**, and shows a notification such as "12 new knowledge news saved".

## Only genuine news (tested before saving)
Before a story goes into Knowledge News, the app tests that it is genuine:
- **Who reported it:** official bodies (NASA, ISRO, PIB, IMD, DRDO...) and well-known newspapers, agencies, science and sports sites (The Hindu, Indian Express, Times of India, NDTV, PTI, Reuters, BBC, ScienceDaily, ESPNcricinfo...) are trusted. Unknown websites are not.
- **Confirmed by two outlets:** incidents, sports and "My topics" news must be reported by at least two different outlets, and at least one of them must be trusted. Reports of the same story are grouped by matching names and places, so two different bridge collapses are never mixed up.
- **Warning signs:** "viral", "fake", "rumour", "fact check", "hoax", "Baba Vanga" and similar words in the headline or the opening lines reject the story.
- **Gemini** (if you added a key) also drops rumours, unproven claims and satire.
- Each saved story shows how it was checked, e.g. **✅ Checked: Reported by The Hindu, NDTV, Indian Express**.

## Grammar cross-check
Before saving, every story's English is checked with **LanguageTool** (free, no key) and clear mistakes are corrected: verb forms, a/an, repeated words, confused words, capitals and punctuation. You see only the corrected story and a small **✍️ Grammar checked** sign. Spelling suggestions are not applied, so Indian names and words such as *lakh* and *crore* are left as they are. Stories saved before this feature are checked automatically when you open them.

## The whole story, inside the app
The app never sends you to the newspaper. For each article it keeps **every factual line**, in order: what happened, where and when, how and why, the sequence of events, the toll, the rescue, technical details, background and what comes next. It shows these lines as one story inside the app. Politics, blame, ads, "also read" links and repeated lines are removed.

When several newspapers cover the **same incident**, the app reads up to three of their reports and **merges** the facts that each one adds into one complete story. The story card lists every newspaper it used. With a Gemini key, Gemini writes the complete story (8–20 sentences) from all the reports. A story is not saved if fewer than 2 lines could be read.

## My words (word notebook)
Don't know a word in a story? On the phone, long-press it and tap **Save word**. On the PC, double-click it and click **Save word**. The **Bengali meanings come automatically from Google Translate's dictionary, plus Gemini when you have a key** (real meanings only; the English word written in Bengali letters, such as "ড্র্যাগ" for *drag*, is dropped): the main meaning and a few others, **one meaning per line** (1., 2., 3.). You can edit or add your own lines, and the word is saved attached to that story. When a word has several meanings, the one that **fits this story is highlighted in yellow** ✔. The app finds it by translating the whole sentence with Google and checking which meaning appears there (Gemini helps if you added a key), and you can tap another meaning to choose it yourself. Saved words are also marked in light yellow inside the story text. It appears under the story ("Words from this news") and in the **📖 My words** list, where you can search it and tap it to go back to its story. With a Gemini key, a button can suggest the Bengali meaning. News that has saved words is never auto-deleted, and Export includes all your words.

## In the app
- The home list is grouped by date (Today, Yesterday, then each date). The 📅 button jumps to any date.
- Filter by topic (🚀 Space, 🔬 Science, ⚙️ Tech, 🌿 Nature, ⚠️ Incidents, 🏏 Sports, ⭐ My topics) or ★ Starred, and search all saved news.
- Each story shows its important lines, a "Remember" line when Gemini is on, your saved words, and buttons for Star, Share and Delete.
- **Settings**:
  - Choose the topics to collect, add your own words to follow (for example "Gaganyaan, black hole"), and add extra words to block.
  - Set the daily time, the number of news per topic each day, and how long to keep news (forever by default; starred news is always kept).
  - Optional free **Gemini key**: Gemini double-checks for politics and writes clearer points. Without a key, the phone makes the summary itself.
  - **Allow background running**: this is needed on ColorOS so the daily fetch happens without opening the app.
  - **Export all news as a PDF:** a contents page; one section per topic, each starting on a new page (Sports, Science, Space, Technology, Environment, Incidents, Health, My topics); news grouped by date, each with its story, the "Remember" line and its words; then **My words** A–Z, with the fitting meaning in yellow. A text-file export is also available.
  - **🗑️ Deleted:** news you delete goes here and can be **restored** (Undo appears right after deleting). This covers only news you deleted, not stories the app rejected. Restores and deletes sync between the phone and the PC.
  - **Appearance**: Light, Dark, or the same as your phone or Windows.

## Downloads
- **Android:** https://github.com/shivarghyadas-code/Knowledge-News/raw/download/Knowledge-News.apk
- **Windows PC:** https://github.com/shivarghyadas-code/Knowledge-News/releases/download/windows/Knowledge-News-Setup.exe

## Sync phone ↔ PC (one diary)
The phone and the PC share **one diary** through a private GitHub repository: stories, words, Bengali meanings, highlighted meanings, stars and deletes. Refresh on one device and the other shows the same stories within about a minute. The device that collects first each day does it for both, so the stories are identical.
Setup: create a **private** repository named `Knowledge-News-Data`, and a fine-grained token with **Contents: Read and write** for that repository only. Then, in both apps, go to Settings → Sync phone ↔ PC, paste the repository and token, and tap Sync now. Files in the repository: `news/YYYY-MM-DD.json` (that day's stories), `words/YYYY-MM.json` (words saved that month) and `meta.json`. The newer change wins, and deletions travel as small "deleted" marks. Your Gemini key and other settings stay on each device.

## Windows PC version
The `desktop/` folder holds the same app for Windows, built with Electron and using the same feeds, filters and "only the useful part" rules. It shows the news list by date on the left and the key points on the right. It starts with Windows and stays in the tray next to the clock, so the news is collected every day. Closing the window keeps it running in the tray; to stop it fully, right-click the tray icon and choose **Quit**. The news is saved on the PC in `%APPDATA%\Knowledge News`. The PC and the phone each keep their own diary.

## Build
GitHub Actions builds the APK on every push to `main` (`build.yml`) and the Windows installer whenever `desktop/` changes (`desktop.yml`, published to the fixed **windows** release). The APK goes to the **download** branch and to Releases. Add the repository secret `KEYSTORE_PASS` (the same password as your other apps works). The first build makes a signing key locked with that password, so every later update installs over the old app.

Written in plain Android (Java) with no libraries. There is no account, no ads and no tracking, and everything is stored only on the phone.
