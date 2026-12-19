# Changelog

All notable changes to Revive Deck. Versions follow [Semantic Versioning](https://semver.org/).

## [0.9.53] - 2026-12-19

### Changed
- **Screenshots**: during a screenshot run the tablet neither dims nor shows the night clock (new `shotmode` message),
  except on a page that asks for the night clock.

## [0.9.52] - 2026-12-19

### Added
- **Screenshots for the project page**: `POST /api/shots` (settings page only) sends a tablet a made-up layout that is
  never saved, opens each page, takes a JPEG of the screen (`%AppData%\ReviveDeck\shots`), then restores the real
  layout and look. The tablet answers the new `gopage` and `shot` messages.

## [0.9.51] - 2026-12-19

### Fixed
- **Delay (ms) on every settings-page edit**: each edit sent every tablet the whole layout, with all the shortcuts'
  icon pictures and every icon's path data; on an old tablet the ping waited behind it. Now the shortcut list goes
  only when it changed, and icons only the first time a tablet needs them, so moving or resizing a widget sends a
  few kilobytes. Tablet apps before 0.9.51 still get the full message.

## [0.9.50] - 2026-12-19

### Fixed
- **Delay while resizing widgets**: a resize sends one layout per grid step; the tablet now applies only the last
  one, 250 ms after they stop. The PC no longer refetches football and F1 data on every settings change, only when
  the followed teams or the F1 widget change.

### Added
- **Diagnostics in the PC log**: a tablet crash is saved and sent on the next connection, and any message that holds
  the tablet's screen for 150 ms or more is reported (`tablet <name> crash|slow: ...`).

## [0.9.49] - 2026-12-19

### Security
- **Şifreler view locked in the browser**: it opens only with the tablet pattern (same wrong-try limits as the
  tablet) or Windows Hello (PIN, fingerprint, face). Every `/api/vault` call needs the key from `/api/vault/open`;
  the key lives in the page's memory (a reload locks again) and ends after the auto-lock time without use. "Kilitle"
  locks at once. Replacing the pattern needs the old one, or Windows Hello for "Deseni Unuttum".

### Fixed
- **Football and F1 stayed on "Yükleniyor…" on tablets with their own layout**: the PC only looked for these widgets
  in the shared layout. Now every layout (device-own and upright ones too) counts.

### Added
- **Night clock**: "Rakam Boyutu" (40–100 %) and a "Gör" button that shows the night clock on the tablets for six
  seconds; a touch closes it.

### Changed
- **Flip clock**: the cards take the widget's full height, with or without seconds.
- **Nokta Matris, Renkli Rakamlar clocks and the Yaprak calendar**: no frame; the digits / leaf fill the widget, as
  tall as the widgets beside them.
- **Mail (Gmail)**: unread counts and the latest-unread list come from the Primary tab only (not Promotions,
  Social or Updates).

## [0.9.48] - 2026-12-19

### Changed
- **Şifreler page**: the list spans the whole page; the pattern pad left the page and opens in a popup from
  "Desen Oluştur". Texts show in full; what does not fit first gets a little smaller, then shortens with "…".

### Added
- **Deseni Değiştir**: draw the current pattern, then the new one twice; "Deseni Unuttum" sets a new one after a
  warning. New endpoint `/api/vault/pattern/check`.

### Fixed
- Long URLs no longer push the rows past the card's right edge; the "CSV İçe Aktar" button keeps its icon and text
  on one line.

## [0.9.47] - 2026-12-19

### Fixed
- **Delay (ms) jumps on every settings-page edit**: the tablet rebuilt every widget on the page for each change.
  Now only new or changed widgets are made; unchanged ones stay and only move if needed, and the shortcut icons are
  not decoded again unless the shortcut list changed. Analog style changes and world clock resizing are instant.
- **Touchpad speed setting had no effect**: a local variable hid it, and the cursor moved by the square of the
  finger's speed. Now the finger's distance times the chosen "Fare hızı" (×0,3–×4,0), with a light boost for flicks.

### Added
- **Clock**: "Nokta Matris" (5×7 dot-matrix digits, unlit dots faint, AM/PM above) and "Renkli Rakamlar"
  (the night clock's overlapping coloured digits, eight palettes).
- **Mail**: on a 3×3 or bigger card, the five newest unread mails (sender, subject, time) under the accounts; the PC
  reads only the From and Subject lines with PEEK, so they stay unread. Can be turned off per card.
- **Market**: assets are chosen from a grouped drop-down (gold, currencies, silver, crypto) and shown as removable
  chips, instead of a typed list.

### Changed
- **Flip clock**: with seconds on, the seconds are a third card as big as hours and minutes, and flip every second
  (about 30 frames a second while a card falls).
- **Calendar**: "Gün Şeridi Açık" and "Gün Şeridi Koyu" match the date-picker look: eight days around today on their
  own card, weekend in red, today in a purple (light) or navy (dark) tile, later days faded.
- **Corners**: every widget-sized card and face (analog dials except the round ones, flip, LCD, colour, calendar,
  glass cards) uses the same 8 dp corner as the forecast and media cards.
- **Çalışma Modu** label: the space after the text matches the space before the icon.
- **Market card**: more room between the portfolio total and the line under it.

## [0.9.46] - 2026-12-19

### Added
- **Şifreler** has its own section in the settings page's left menu (Panel, Kısayollar, Yapılacaklar, Şifreler, Ayarlar).
- **Clock**: two new designs, "Saniye Halkası" (60 ticks around the card, lit up to the current second) and "Renkli"
  (bold colour card with date and big time); both colours are adjustable.
- **Analog clock**: eight new dials (Parçalı, Bauhaus, İki Renk, Çiçek, Işınlar, Dalgalı and more); light mode uses
  light faces with dark hands.
- **Night clock**: a "Renkli Rakamlar" design (big overlapping coloured digits) with eight palettes.
- **Calendar**: "Hafta Şeridi" (this week in one row) and "Yaprak" (wall-calendar leaf) designs.
- **Tablet settings button** at the end of the page menu: a popup with the connected PC, the link state, the delay,
  the tablet's battery and version, About and Disconnect.
- **Water reminder**: a short water-drop sound on each tap (generated in code, played off the UI thread).
- **Countdown**: adjustable size for the "Ne için?" label.
- **Power widget**: airplane mode asks first, since it cuts Wi-Fi and the Revive Deck connection.

### Changed
- **World clock** redrawn as a list: city, "Bugün, 3 saat geride", sun or moon, and a large thin time.
- **Flip clock** redesigned: two rounded cards with a see-through middle gap instead of a split line.
- **Onyx** is pure black with cards a few tones lighter and the user's own accent colour (no forced green).
- **Shortcuts**: label and icon plate colours are contrast-checked against the card on every theme.
- **Games › other games**: icon cards use a blurred backdrop from the icon, no frame and a bigger icon.
- **Touchpad**: cursor speed is a slider (×0,3–×3,0) instead of four fixed steps.
- **Flat cards**: no border, only a 2 px gap; per-widget corner setting removed (default "az").
- **Widget look options**: background / text colour are faded and explained where a design draws its own colours.
- **Tablet header**: the PC name, delay and plug button moved into the settings popup; "Çalışma Modu" label added
  next to its icon. The plug-and-socket icon is replaced with the icon set's link / link_off.
- **Paired devices** and the **Tablet ekranı** device list show only connected tablets (pairings are kept).
- **Vault widget**: one "Göster" button, a scrollbar when the list is long.
- **Usage settings**: Günlük Hedefler and Haftalık Özet share the width equally.
- **Countdown**: "saat" instead of "sa".

### Fixed
- **Vault pattern** sometimes refused although drawn right: the tablet and the web now use the same hit radius,
  fill in skipped middle dots and follow fast strokes.
- **Misa Online** (and other launcher-only games) not found: games are also detected by publisher in the uninstall list.
- **Keyboard widget**: key labels are picked from each key's own lightness, so they read on every theme.
- **Market portfolio**: the asset list was empty until the first "Ekle"; "0.5" was read as 5; the total now updates
  at once after adding an asset (an immediate price fetch).
- **Mail**: Gmail / Yandex sign-in errors now say an app password is needed; spaces in app passwords are ignored.

### Removed
- Geçmiş Grafiği and Ekran Süresi widgets (existing cards are dropped from layouts).
- Clock styles StandBy, Üst Üste, Gösterge, Neon, Kapsül and the text size option; analog styles Klasik, Sade, Çakıl
  and the red day text of Çizgili.
- Liquid Glass dark and light styles.
- The "Üst Bilgi" settings section.

## [0.9.45] - 2026-12-18

### Added
- **Liquid Glass styles** (Ayarlar → Görünüm → Tema stili): "Liquid Glass Koyu" and "Liquid Glass Açık"
  (Glassmorphism 2.0). The dark one is frosted glass over a deep night with cyan and magenta light; the light one is
  milky glass over a pastel blue, lavender and pink wash. Each is its own dark or light theme, whatever the theme mode.
- **Tablet**: every widget card is drawn as liquid glass: a see-through fill, a soft sheen from the top left, an
  iridescent edge and a bright rim along the top. No live blur, and the shaders are made once per card size, so old
  tablets stay smooth. The background, side menu and open page tab follow the style in both themes.
- **Settings page**: matching sheets with real backdrop blur and saturation, gradient (masked) borders, a lit top
  edge, pill buttons and glass widget previews in the layout editor. The light sheet also turns the page's fixed
  dark shades light.

## [0.9.44] - 2026-12-18

### Fixed
- **Update check on a private repo**: GitHub answers 404 without a token, which was read as "no release" and shown as
  "up to date". The check now signs in with GH_TOKEN / GITHUB_TOKEN or the GitHub CLI's token and downloads release
  files through the API; without one it says the release could not be found instead of "up to date".
- **"Güncellemeleri Denetle"**: a second press waits for the running check instead of answering with old state;
  requests ask for a fresh answer (no cache); network errors are shown with their reason.
- **Tablet update popup**: it shows again on every new connection (a new PC app included) while the tablet is older;
  closing it hides it only until the next connection. The tablet's own check opens the popup when its app is behind,
  instead of saying "up to date". Popup text has more contrast in every style.

### Changed
- **Ekran Süresi card**: warm green, yellow, orange and red; an emoji above the word for each step (a cup of tea on a
  break); the text is sized to the card so it always fits. "Mola Veriyorum" now starts the break at once and the card
  waits for "Geri Döndüm"; the two-minute "Mola Bekleniyor" wait is gone.

## [0.9.43] - 2026-12-18

### Added
- **Şifre Yöneticisi** (under Yapılacaklar on the settings page): add, edit, search and delete passwords; "Göster"
  shows one for 10 seconds. Everything is stored in vault.dat, encrypted with the Windows account's key (DPAPI); it
  is never written to config.json or the settings export.
- **CSV import and export**: Chrome, Edge, Brave, Opera, Firefox, Safari and Bitwarden exports are read by their
  column names (name/title, url/login_uri/origin, username/login_username/email, password/login_password, notes);
  an entry with the same site and user name gets the new password. The export is a CSV browsers can import. Both
  warn that such files are plain text.
- **Şifreler card** (group Bilgi, 2×2 and up): opens with a pattern (3 × 3 dots, set on the settings page by drawing
  it twice). The PC checks it; after every 5 wrong tries it waits 30 seconds, doubling each round. Open, it lists
  titles and user names; "Kullanıcı Adı" and "Şifre" type them into the PC's window in front (the password never
  reaches the tablet), "Göster" shows it on the tablet for 10 seconds. It locks itself after the auto-lock time
  without a touch (30 s – 15 min, default 1 min), when the page changes and when the screen goes off.

## [0.9.42] - 2026-12-18

### Added
- More gold: Ata, Cumhuriyet, Reşat, Gremse and Beşli coins, and 22 and 14 carat grams (estimated from the ounce and
  the lira like the others).
- **Portfolio builder** (Piyasa: Portföy ve Alarmlar): pick an asset from a list grouped as Altın, Döviz, Gümüş and
  Kripto, type the amount and press "Ekle"; holdings are listed under their group and removed with ×. The same asset
  added again adds up. Older free-text portfolios are read as before.
- The tablet's list is grouped (gold, currencies, silver, crypto) with the group's name when there is room, and each
  row has a small icon: a gold coin, a banknote for currencies, a silver coin and a crypto coin, in colours that
  suit the theme.

### Changed
- A new Piyasa card shows the dollar, the euro, gram gold, Bitcoin, Ethereum, Solana, BNB and XRP.

### Fixed
- The alarm line no longer starts with a bell emoji that Android 4.x draws as a box; a drawn bell icon is used.

## [0.9.41] - 2026-12-18

### Changed
- **Ekran Süresi card redesigned**: no more face. The whole card turns pastel green, yellow, orange and red (mixed
  from the theme's card colour, readable in light and dark themes) with one word for the state: Zinde (under 30 min),
  Dikkat (30–60), Yorgun (60–90), Mola (90 and over), following common ergonomic advice. Every step up beeps on the
  tablet; orange beeps twice and red three times, and the card flashes. The beep can be turned off in the card's
  settings ("Uyarı sesi").
- **Mola Veriyorum / Geri Döndüm**: a pressed break sets the count to zero only after the PC has had no keyboard or
  mouse input for two minutes; pressing it while still working changes nothing. When the PC is used again after such
  a break, the count starts fresh and green by itself, even if "Geri Döndüm" was forgotten.

## [0.9.40] - 2026-12-18

### Added
- **Kaydırma Kilidi** (page menu hidden): holding an empty spot turns it on or off. While it is on, swiping no
  longer changes the page, so sliders, the music bar and the touchpad get every drag; taps and drags inside widgets
  work as before. A short note at the bottom says "Kaydırma Kilidi Açık" or "Kapalı" and fades after two seconds.
  The lock is kept across restarts.

### Changed
- With the page menu hidden, the menu now opens with two quick taps on an empty spot (holding is the swipe lock).

## [0.9.39] - 2026-12-18

### Changed
- Çalışma Modu: when the program is closed on the PC, its shortcut panel disappears at once on every tablet (it used
  to stay while the desktop or the taskbar was in front, and the tablet waited 2.5 s).
- Browsers no longer bring up shortcuts unless "Tarayıcılarda da kısayolları göster" is turned on in
  Ayarlar › Çalışma Modu (off by default, also for anyone who had turned the browser pack on before); a browser in
  front closes the previous program's panel. Firefox and Opera joined the browser pack.
- The shortcut panel has an opaque card a shade off its tiles in every theme, so the page under it never shows
  through and the tiles, icons and labels stay sharp.

## [0.9.38] - 2026-12-18

### Changed
- The ms in the tablet's top bar is coloured by the connection's speed: green under 30 ms, yellow under 80, orange
  under 150 and red above (darker shades in light mode, so it stays readable).

## [0.9.37] - 2026-12-18

### Fixed
- Android 4.1–4.2 tablets (e.g. Novo10 Hero): Google's icons, the album cover and the music card's background no
  longer come out blank. These Android versions draw icons and rounded shapes on the GPU through alpha textures that
  many cheap tablets' graphics drivers leave empty; the app now draws in software there. Android 4.3 and newer keep
  GPU drawing as before.

## [0.9.36] - 2026-12-18

### Fixed
- Notifications (WhatsApp especially) no longer show boxes on the tablet: emoji, their joiners and variation
  selectors, and WhatsApp's invisible direction marks are removed on the PC before they are sent, since Android 4.x
  has no font for them. A program whose name starts with an emoji no longer gets a box as its letter icon.

## [0.9.35] - 2026-12-18

### Added
- **Ajan Paneli card** (group Yapay Zeka, 2×2 and up): Claude's quota rings on top, the Claude Code sessions under
  them (project folder, Çalışıyor / İzin Bekliyor / Bitti / Hata, time since start, last tool) and, when Claude Code
  asks for permission, a big card with İzin Ver / Reddet and a bar showing the time left. Risky actions (deleting,
  git push, the registry, system folders…) need "Eminim" first. A finished session turns green and the tablet buzzes.
- **Ayarlar › Ajan Paneli**: "Claude Code'a Bağla" shows the exact hooks that will be added to
  ~/.claude/settings.json and writes them only after "Onayla ve Uygula" (a dated backup is kept; other hooks stay as
  they are). "Bağlantıyı Kaldır" takes them out the same way. Options: send permission requests to the tablet, show
  the command on the card, and how long to wait (30 s – 5 min) before Claude Code shows its own dialog.
- Claude Code's events are accepted only from this PC (127.0.0.1) with a random local key; only metadata reaches the
  tablet, never prompts or code. Revive Deck never allows anything by itself: with no answer the decision stays on
  Claude Code's screen.

### Fixed
- If the hooks' key was lost (an older version saved the settings without it), it is taken back from settings.json;
  a key that still does not match is shown on the settings page with a prompt to link again.
- The 1×1 Posta Kutusu card shows a faded mail icon when no account is set up instead of cut-off text.

## [0.9.34] - 2026-12-15

### Added
- **Posta Kutusu card** (group Bilgi): one row per mail account in its own colour with its unread count; 1×1 shows the
  total in a big badge. A tap opens the account's web mail on the PC. Errors (wrong password, server unreachable,
  secure connection failed) are shown in the row.
- **Important senders**: unread mail from a listed address makes the card glow softly for 30 seconds, buzz once and
  show a star on that account's row; the sender's name only when the card's "show the sender" option is on (off by
  default). No glow or buzz in the quiet hours (default 23:00–07:00); the counts still update.
- **Ayarlar › Posta**: add, edit and remove accounts (Gmail, Outlook / Hotmail, Yandex, custom IMAP server) with
  help for app passwords, "Bağlantıyı Dene", important senders, quiet hours and a 2–5 minute check interval.
- Mail content is never read: only the unread count (IMAP STATUS UNSEEN) is asked; important senders are found by the
  server (SEARCH UNSEEN FROM) in a read-only session, and the From line is fetched only for the name option. Our own
  small IMAP client, TLS only, no extra library (the exe stays the same size).
- Passwords are encrypted with the Windows account's key (DPAPI) in mail.dat; never in config.json or the export,
  never sent to a tablet.

### Fixed
- The 1×1 Bildirimler card shows a faded bell when the notification centre is off instead of cut-off text.

## [0.9.33] - 2026-12-15

### Added
- **Bildirim Merkezi** (off until turned on in Ayarlar › Bildirimler): notifications from the programs you choose go
  from the PC to the tablet, read through Windows' own notification listener (Windows asks for access once). Each
  program has a privacy choice: title and text, title only, or the program's name only. The list of programs to add
  fills from the ones that sent something lately.
- **Bildirimler card** (group Bilgisayar): newest first with the program's icon, title, a line of text and "x dk önce";
  unread ones bright, read ones faded. A tap brings the program up on the PC, a swipe to the left removes one,
  "Tümünü Temizle" clears the list, a new one makes the card glow. 1×1 shows only the unread count.
- On another page a themed banner slides down from the top for 4 seconds (can be turned off, and stays away during
  the quiet hours).
- Nothing is written to disk: the last 50 notifications live in memory only. Icons are sent once and kept.
- Game mode: Windows offers no supported way for another program to hide its notification pop-ups, so the settings
  page opens Windows' own rule ("turn on do not disturb while playing a game"); with do not disturb on, notifications
  still reach the notification centre and so the tablet.

## [0.9.32] - 2026-12-15

### Added
- **Pairing without a code**: the tablet's pairing screen lists the PCs it finds on the network with the start of
  their certificate fingerprint; a tap asks the PC, which shows a tray balloon and, on the settings page, a themed
  "wants to pair" window with İzin Ver / Reddet. Nothing pairs until the user allows it there; both screens show the
  same short fingerprint (e.g. 9E85 4D7D). At most three questions wait at once and each expires after 2 minutes.
- **Pairing QR**: Ayarlar › Cihazlar › "+ Cihaz Eşleştir" shows a QR next to the 6-digit code (our own small QR
  encoder, about 6 KB, no library). It holds a revivedeck://pair link with the addresses, port, code and the start of
  the fingerprint; the tablet checks the certificate against it. "QR Okut" on the tablet appears when it has a camera
  and a barcode scanner app, which reads the code (no camera library in the app, so its size stays the same).
- **New Tablet Wizard** (Ayarlar › Cihazlar): connect over USB with steps for USB debugging, install the app from the
  page (adb, also turns on "unknown sources" for wireless updates), pair with one click over the cable or wirelessly,
  then choose the shared layout or the tablet's own. When adb is missing it says how to get Platform-Tools.
- **Device cards**: each paired tablet shows its model, Android version, app version, battery (and charging), Wi-Fi
  signal and last seen; the tablet sends these on connecting and every 5 minutes. Rename, own layout on/off and
  remove are on the card.

## [0.9.31] - 2026-12-15

### Added
- **Çalışma Modu** (off until turned on in Ayarlar › Çalışma Modu or from the tablet's top bar): while it is on, the
  program in front on the PC brings its shortcut panel up on the tablet, sliding over the page: the program's icon and
  name, a close button and its keys as shortcut tiles in an even grid.
- 23 built-in shortcut packs (shortcut-packs.json, inside the exe): Photoshop, Illustrator, Premiere Pro, After
  Effects, Lightroom Classic, Figma, Blender, GIMP, Affinity, Word, Excel, PowerPoint, Outlook, OneNote, Acrobat,
  Foxit, VS Code, Visual Studio, JetBrains IDEs, Windows Terminal, File Explorer, DaVinci Resolve and the browser (off
  by default, so the settings page and everyday browsing never change the panel).
- Keys go only to the program the panel belongs to: when another window is in front it is brought back first, and
  when that fails nothing is sent and the panel says "… önde değil". A program running as administrator is detected
  and reported, as keys cannot reach it.
- The close button hides the panel while that program stays in front; holding it offers "never for this program".
  When the program goes to the back the panel closes after 2.5 seconds, so quick window changes do not make it flicker.
- The front program is asked once a second by the same watcher the usage report uses; no second timer.
- Settings › Çalışma Modu: the mode and the top bar switch, every pack on or off, its keys (reorder, remove, add your
  own with a key recorder), a new pack for any program picked from the ones open now, and the "never" list. Your
  changes are kept in the config and win over a newer built-in pack.

## [0.9.30] - 2026-12-15

### Added
- **App usage report** (off until turned on in Ayarlar › Kullanım): once a second the PC notes which program is in
  front, only while the user is at the PC or playing full screen. Only the program's name is kept, never a window
  title; a small file per day in %AppData%\ReviveDeck\usage, at most 60 days, written once a minute.
- Categories: games (Steam library, store games) are "Oyun"; Discord, WhatsApp, Telegram "Sosyal"; browsers, Spotify,
  VLC "Eğlence"; VS Code, Visual Studio, Office, terminals "İş"; the rest "Diğer". Each program's category can be
  changed, and a program can be left out, on the settings page.
- Daily limits for a category or a program (e.g. Oyun 3 hours). Past one, the card warns and the Ekran Süresi face is sad.
- Focus score (0-100): every minute of an unbroken work block of 25 minutes or more earns points (4 hours make 100);
  every 10 program changes while working take one point off.
- **Uygulama Kullanımı** widget (Bilgi group): 2×2 the day's total in a ring by category; 3×2 and bigger also the
  five programs used most (their own icons, time, thin bars) and the limits. A tap switches today / last 7 days.
- Weekly summary: on the chosen day and hour (Sunday 20:00 by default) a card on the tablet with the week's total,
  the change from the week before, the game played most and the best focus day. It closes with a tap.
- Settings › Kullanım: the last 7 days as bars by category with the focus score, every program with its time,
  category and "leave out", the limits, the summary's time ("Şimdi Göster" to try it) and "clear the history".

### Fixed
- A market alarm rang again after the PC restarted; which alarms rang is now kept.

## [0.9.29] - 2026-12-15

### Added
- **Piyasa** widget (Bilgi group): currencies, gold and crypto in lira, in the card's own order ("USD, EUR, GRAM,
  CEYREK, BTC" or names like "gram altın", "dolar"). Each row: the price (51,25 ₺), the day's change (green ↑ /
  red ↓) and, after a tap, the last 24 hours as a small line. 1×1 and 2×1: one asset big, a tap shows the next.
  Gram, quarter, half and full gold are worked out from the ounce and the dollar (22-carat weights) and marked as
  approximate, not a jeweller's price. Sources need no key: CoinGecko's exchange rates (all currencies and the
  ounce in one call) and simple price (crypto, PAX Gold for gold's daily change), and the central bank's daily rates
  (TCMB) as the reference for a currency's daily change until a day of history is kept. Asked every 2 minutes,
  only while a connected tablet has the card. A price the source stops sending stays, marked "x dk önce".
  The last 24 hours are kept on the PC (%AppData%\ReviveDeck\market.json).
- Portfolio: holdings per line in the card's settings ("3 gram altın", "500 USD", "0,01 BTC"); the card shows the
  total and its daily change. Kept on the PC only: the tablet gets the total, never the holdings. "Tutarları gizle"
  hides the total until a tap (10 seconds).
- Price alarms: "USD > 52", "BTC < 2.500.000". When crossed the card glows gold for 30 seconds, the tablet buzzes
  once and a bell line names the alarm. It rings again only after the price comes back 0.5% across the line.

## [0.9.28] - 2026-12-15

### Added
- Music card: **synced lyrics**. A tap on the cover shows the words in its place, the line sung now big and bright,
  sliding up as the song goes; another tap brings the cover back (remembered per card). Lyrics come from LRCLIB
  (lrclib.net, free and open, no key): Spotify, YouTube Music and Windows' media session have no official way to
  read lyrics. Each song is asked for once and kept in %AppData%\ReviveDeck\lyrics; nothing is asked while no
  music card has lyrics on.
- Music card: touch or drag along the song to play from there (a bubble shows the time under the finger), and
  hold previous / next for 10 seconds back / ahead.
- Music card: a repeat button mirrored with shuffle (off, the list, this song with a "1"); both are dimmed when the
  player does not support them.
- Music card: a sleep timer (moon button next to the volume): 15, 30 or 60 minutes or the end of the song. When it
  runs out the volume fades over 5 seconds, the music pauses and the volume comes back. The time left is in the header.
- Music card: with several players open, small chips in the header choose the one to control (tap again: automatic).
- Editor: music card options for the repeat/shuffle buttons, the sleep timer and the lyrics.

## [0.9.27] - 2026-12-15

### Added
- **Bağlantı Kalitesi** widget (Bilgisayar group): the ping in big digits, green under 60 ms, yellow up to 120 ms,
  red above (both limits per card), loss over the last 50 pings, jitter, and the history (up to an hour) as a line.
  The target is 1.1.1.1 or any address of the card's. While a game is open (Steam library or a store game), the
  PC finds the server it keeps its TCP connections to and pings that too; the card then shows the game's name and
  its server ("Sunucu ping'e kapalı" when the server ignores ping; UDP-only games fall back to the internet ping).
  When a ping gets no answer the whole card blinks red. The tablet's own Wi-Fi signal (bars, dBm, link speed) is at
  the bottom. 1×1: the number only; one row: number, title, loss and jitter; taller: everything.
  Measured every 3 seconds in the background, only while a tablet is connected and some layout has the card.
- Performans widget: optional ping (1.1.1.1) after the upload speed on the network tile.

### Fixed
- The tablet could crash on reconnect with a Google font chosen: the PC sends the font again on every connect and
  the tablet wrote over the font file in use. The same file is now left alone; a new one replaces it safely.

## [0.9.26] - 2026-12-15

### Added
- **At the desk or away** (Ayarlar › Tablet › Masa Başı, on by default): the PC reports "present", "idle" (no
  keyboard or mouse for a minute) or "locked" (locked or asleep). After 2 minutes away the tablet dims (15 %),
  after 5 minutes, or at once when the PC is locked, it shows a night clock: black, a big dim clock, the date and
  the temperature, drawn once a second and moving a few pixels every two minutes. Back at the PC, or a touch on the
  tablet, brings the panel back at once. A full-screen app (film, game) does not count as away (can be turned off).
  With the night dimming, the darker of the two wins.
- **Sen Yokken card**: back after at least 2 minutes, the tablet shows for 8 seconds what happened meanwhile:
  Claude/Codex sessions that worked and then stopped, OBS recordings that ended, files that landed in Downloads.
  Nothing happened, no card. A tap closes it.

## [0.9.25] - 2026-12-15

### Added
- **Screen care** (Ayarlar › Tablet › Ekran Koruma), for a tablet that stays on day and night:
  - Pixel shift (on by default): every 1/3/5/10 minutes everything on the screen glides 1.5 dp over one second,
    along a 9-position loop around the centre, so nothing stays on the same pixels. Only the views' translation
    changes; nothing is redrawn. The wallpaper stays still.
  - Automatic brightness: Saate Göre (full by day, easing down to 30 % after sunset and back up after sunrise,
    using the weather place's sun times, 07:00/19:00 without them) or Işık Sensörü (the tablet's light sensor,
    smoothed). With the night dimming, the darker of the two wins.
  - Night refresh (off by default): at the chosen time (03:00), a 30-second slow colour cycle (black, red, green,
    blue, white, black) once a night. A touch ends it at once.
  - Night dark mode: the light theme turns dark during the night dimming hours.

## [0.9.24] - 2026-12-15

### Added
- **Connection button** beside the PC's name: a drawn plug and socket, plugged in while connected and apart when
  not. A tap asks "Bağlantı Kesilsin Mi?"; disconnecting pulls the plug out, stops reconnecting (also after a
  restart) and opens the connection screen. In the hidden-menu layout the same choice is in the long-press menu.
- The connection screen lists the PCs this tablet was paired with (Eşleşmiş Bilgisayarlar): one tap connects again,
  no new code needed. Pairings are kept when disconnecting.
- **Reconnect overlay**: when the connection drops by itself, the dashboard stays under a see-through card with the
  unplugged icon in a ring that fills until the tablet gives up (35 s), the seconds left, the attempt count and
  Şimdi Dene / Bağlantı Ekranına Dön buttons. Short blips (under 1.5 s) show nothing; when the PC answers again the
  plug goes back in and the card fades out. It draws at most 30 frames a second, only while shown.

## [0.9.23] - 2026-12-15

### Changed
- **Digital clock faces** fill their card: the digits take about 62 % of the height (70 % without a date line) and up
  to 88 % of the width, and the time and date block is centred by the digits' real ink, so the space above and
  below is equal. This covers Sade, StandBy, Üst Üste, Gösterge, Neon, İkili and Kapsül; Flip and LCD are unchanged.
- Sade is drawn like the other faces now (its alignment, size, seconds and date settings still apply); on a wide,
  short card the date sits beside the time.
- Üst Üste shows hours and minutes side by side on cards too short to stack them; İkili centres its date column and
  time together; Kapsül's capsule grows with the card.

### Fixed
- Kapsül's capsule turned a pale, washed-out colour in styles with see-through cards (for example Venice).

## [0.9.22] - 2026-12-15

### Fixed
- Shortcut buttons: on a light card (for example Venice in dark mode) the symbol and the line along the bottom
  edge are drawn a few tones deeper, so they no longer fade into the card. Programs' own icons are unchanged.

## [0.9.21] - 2026-12-15

### Added
- **Klavye (Türkçe Q)** widget, next to the touchpad under Bilgisayar: letters (ğ ü ş ı ö ç included) are typed as
  text, so they come out right whatever the PC's own keyboard layout is. Shift and Caps, Ctrl / Alt / Win for the
  next key (tap one twice to send it alone, e.g. Win for the Start menu), Esc, Tab, Enter, Sil, Del and the arrows.
  Keys act on touch and repeat while held.
- **Söz** widget: as many quotes as you like, each with its author. Enter in a quote opens the next row; with several
  quotes the next one comes every hour or on a tap.

### Changed
- **Shortcut buttons** are cards: the icon in the middle and the label under it, a line in the style's colour along
  the bottom edge, more room between them, and a status dot in the top right corner, green and breathing while the
  program or folder is open, a deep tone of the style's colour otherwise. Colours follow the chosen style; the
  corners (Keskin, Az, Yuvarlak, Çok) are set per widget. The settings page shows them the same way.

## [0.9.20] - 2026-12-15

### Changed
- When the PC stays unreachable for 35 seconds, the tablet opens the pairing screen, so another PC can be chosen
  without reinstalling the app. The old pairing is kept and still retried: as soon as that PC answers, the tablet
  goes back to its dashboard.

## [0.9.19] - 2026-12-13

### Changed
- App volumes fit a single grid column (for example 1 × 3): the bar and its mute button take the card's full width,
  with a thinner margin on narrow cards. The smallest size is now 1 × 2.

## [0.9.18] - 2026-12-13

### Added
- App volumes: a "Sadece Ana Ses" choice that shows one bar for the main volume only.

### Changed
- "Revive Deck" is written beside the logo where there is room: in a side menu with icons and names, and in a top or
  bottom bar with icons only. One tap on the logo opens About (was three).
- The line between the side menu and the page is softer: in the style's colour, faint, fading out at both ends.
- App volumes: the mute button under each bar is exactly as wide as the bar.
- The upright layout keeps every page as one page: widgets are packed more tightly and, if needed, at their smallest
  sizes. Only an overfull page still continues on a second page.

### Fixed
- The "turn upright use off" question showed an empty icon.

## [0.9.17] - 2026-12-13

### Added
- **Upright use**: a Yatay / Dikey switch over the tablet screen on the settings page. The upright layout (5 × 8 by
  default) is prepared from the sideways one and can be edited on its own. Once it is on, the tablet follows how it
  is held (and the rotation lock); a side menu moves to the top when the tablet is upright. Without it, the tablet
  stays sideways as before.

### Fixed
- The photo frame's "Seç" button did nothing: Windows' folder chooser opened behind the browser. The settings page
  now has its own folder browser (usual places and drives, folders one level at a time, photo previews).

## [0.9.16] - 2026-12-13

### Added
- **Photo frame** widget: the pictures of a folder on the PC (subfolders included) as a slide show, or a single
  photo. Folder and photo are chosen with Windows' own picker; the slide time is adjustable (at least 5 seconds), a
  tap shows the next picture. The PC shrinks every photo to the card's size first, so an old tablet stays fast.
- **Automatic page turning** (Görünüm › Otomatik Sayfa Geçişi): every 15 s, 30 s, 1 min or 5 min. A touch postpones
  it, and it never turns faster than every 15 seconds.
- **About** card: three taps on the logo show Revive Deck's version, a "Güncellemeleri Denetle" button and a link
  to the GitHub page.
- **Airplane mode** among the power buttons (switches the PC's Wi-Fi and Bluetooth off or back on), and a setting
  for each power button.
- A pause button on the heaviest-processes card, so the right app can be closed. It plays again 10 seconds after the
  last close.
- To-do items on the settings site can be dragged up and down to put the urgent ones first.

### Changed
- **Shortcut buttons** look like app icons on a phone: a rounded plate with a soft shadow, the label underneath, and
  a breathing green ring while the program runs. The settings site shows them the same way.
- **App volumes**: a tall rounded slider per app, like a phone's control centre, with the app's own icon at its
  foot and a mute button under it.
- **Power buttons**: bright coloured tiles with the icon at the top left and the name at the bottom left.
- The menu shows only the logo; the name and version moved to the About card.
- Page tabs switch to icons only by themselves when the names no longer fit on one row.
- Light mode: the performance cards and gauges use deeper colours, so their text is readable.
- Dark mode: card and menu edges are softer.
- The quote card has 125 sayings and shows every one once before any repeats.
- "Performans (CPU/GPU/RAM/Ağ)" is now just "Performans" in the widget list.

## [0.9.15] - 2026-12-13

### Added
- **40 new styles**: Metro, Tokyo, Manhattan, Bauhaus, Art Deco, Concrete, Venice, Alpine, VHS, Arcade, Polaroid,
  Cassette, Synthwave, Vintage, Pixel, Disco, Carbon, Copper, Chrome, Marble, Velvet, Ceramic, Amber, Pearl, Vinyl,
  Jazz, Blues, Opera, Electric, Rhythm, Samurai, Steampunk, Noir, Casino, Lunar, Safari, Royalty, Alchemy, Cobalt
  and Mirage, each with its own icon in the style picker.
- **Screen time** widget: a small monitor whose face gets more tired the longer the PC is used without a break
  (fresh, fine after 20 minutes, tired after an hour, worn out after two), with a reminder to look away every
  20 minutes. Five idle minutes count as a break. **AFK** blanks the screen and restarts the count.
- **To-do list**: its own page on the settings site and a tablet widget. Tapping an item on the tablet ticks it off
  (struck through and faded).
- **Per-device layouts**: a tablet can have its own pages instead of the shared layout, so a large tablet can hold
  more widgets than a phone.
- Four digital clock faces (Dash, Neon, Duo, Pill) and four analog dials (Chrono, Ring, Pure, Pebble).
- Games installed outside a store (a stand-alone Call of Duty, say) appear in the games list when Windows' Game Bar
  knows them.

### Changed
- **Shortcut buttons** are compact glass squircles tinted with the shortcut's colour. A faint border in the style's
  colour replaces the corner dot; while the app runs, the border breathes green (the button does not change size).
- The settings site's menu has **Panel**, **Kısayollar**, **Yapılacaklar** and **Ayarlar**. Paired tablets moved to
  Ayarlar › Cihazlar. The live performance and music boxes were removed from the panel.
- The info-card settings (weather city and the like) moved into each widget's own settings.
- Questions and messages on the settings site use the style's own dialogs instead of the browser's.
- Dialogs (Add Shortcut and others) are nearly opaque, so the page behind no longer shows through.

### Fixed
- The water reminder's glow on an empty glass was a rectangle; it now follows the glass.
- A command-line shortcut showed as running even when it was not.

## [0.9.14] - 2026-12-13

### Added
- **Weekly forecast** redesigned on the live sky: place, date and condition at the top left, the temperature with
  sunrise, sunset and wind at the top right, and a glass column for each of the next seven days.
- Holding the water glass takes the last glass back.

### Changed
- **Shortcut buttons** are soft, raised buttons in the style's tones with a pressed-in well and a gradient icon; the
  running-app dot is smaller and sits inside the corner.
- **Water reminder**: the water follows the glass's shape, and the glass grows with the card and stays centred with
  its texts on tall, narrow cards.
- The weather service asks for seven days instead of four.

### Fixed
- Gradients drawn at partial strength after the first redraw. This darkened the quote's paper on a tap and let the
  style's colour show through the sports pitch and court.
- Weather and sports cards ignoring the corner setting (square corners behind the rounded card).

## [0.9.13] - 2026-12-13

### Added
- **Weather** redesigned as a window onto the sky: a sunny blue with a glowing sun, rain streaks and drops on the
  glass, falling snow, a starry night, storm clouds with lightning, layered clouds or fog behind the place, the
  temperature and the condition. A wide card adds the next five days in a glass column.
- **Water reminder** widget: a drawn glass that fills through the day with a moving surface and bubbles. Tap after
  a drink, undo the last one, and get a gentle reminder (glow and a buzz) at the chosen interval during waking hours.
- **Running apps**: shortcut tiles of programs that are open on the PC show a small glowing green dot.
- Shortcut tiles can show their icon only, or icon and title.
- **Update prompt** on the tablet, in the style's colours, with a *Hemen Güncelle* button that turns into the
  download's progress. Closed with its X, it leaves a *Hemen Güncelle* button next to the PC's name until the update
  is installed.

### Changed
- **Calendar** redesigned: round arrow buttons around the month, weekday names over a hairline, the neighbouring
  months' days faded and today in an accent disc. It moved to the *Saat ve Zaman* group.
- **Stopwatch** rebuilt: hundredths, a ring that sweeps once a minute, round reset and start/stop buttons. It keeps
  exact time when the tablet's clock is corrected and across app restarts.
- **Heaviest apps**: a coloured initial, a CPU bar per app and a two-tap close button. The list holds still while it
  is touched or a close is waiting, so the right app is closed.
- Shortcut tiles have a soft glossy finish and, at the default colour, take a tint of the style.
- Music player: next and previous are much larger, just smaller than play.
- Light mode: the page is a shade darker than the cards and lines are stronger, so cards and the menu edge stand out;
  a hairline now separates the side menu from the page.
- Settings page: the theme picker spans the page with *Mod*, *Arka Plan Rengi* and *Yazı Tipi* side by side under it
  ("Tema stili" is now *Tema*, the old "Tema" is *Mod*). The backup buttons are the same size with centred labels
  (*Ayarları İndir*, *Ayarları Yükle*, *Görünümü Sıfırla*). Titles and widget names use title case throughout.

### Removed
- *Sun and moon* and *Timer* widgets.

## [0.9.12] - 2026-12-13

### Added
- **Month calendar** widget, drawn on the tablet with no account or link needed. Today is shown in a filled circle,
  past days are dimmed and weekends tinted, and Turkey's fixed public holidays are marked. Tap the right or left half
  to change month; after 30 seconds it returns to today.

### Removed
- iCalendar event feeds, the *Next event* widget and the calendar section of the settings page. Existing calendar
  widgets turn into the month calendar automatically.

### Changed
- Internal clean-up of the Windows agent: many classes and fields renamed. Behaviour is unchanged.

## [0.9.11] - 2026-12-12

### Fixed
- The USB install script reads the "unknown sources" setting from the right place on Android 4.2 and later.

## [0.9.10] - 2026-12-12

### Fixed
- A tablet asks about an available update again every time it reconnects, so "Later" or an interrupted install no
  longer needs an app restart.
- The USB install script turns on "unknown sources" over the cable, for tablets whose Security settings page crashes.

## [0.9.9] - 2026-12-12

### Fixed
- Tablet update download failing with `EACCES (Permission denied)` on tablets that do not allow writing to shared
  storage. The installer file is now kept in the app's own folder.

## [0.9.8] - 2026-12-12

### Added
- After an update the tablet shows "Revive Deck vX installed" once and removes the downloaded installer.

## [0.9.7] - 2026-12-12

### Added
- **Wireless updates.** The PC app checks GitHub Releases at start-up and every 6 hours, shows a notification and an
  *Update* bar with release notes, verifies the download with GitHub's SHA-256 digest and restarts itself into the
  new version. Paired tablets get the matching app from the PC over their pinned connection and open Android's
  installer; they need neither a cable nor internet access.
- 30 new styles, each with its own icon (40 in total): Sunset, Forest, Desert, Glacier, Volcano, Tropical, Thunder,
  Moonlight, Sakura, Autumn, Cyberpunk, Matrix, Hologram, Quantum, Circuit, Neon, Stealth, Digital, Galaxy, Nebula,
  Eclipse, Cosmos, Crystal, Mystic, Phoenix, Dragon, Titanium, Obsidian, Royal and Monochrome. Only the selected style
  is loaded, so there is no cost in speed or memory. The style picker scrolls.
- **Quote** widget: an old-paper card with large quotation marks, an italic serif quote and its author. Left empty, it
  shows a well-known saying that changes every hour or on a tap.
- Turkish Basketball Super League and EuroCup (TheSportsDB; the score arrives when the game ends).
- Icon-only side menu: with icon-only tabs the left or right menu becomes a slim bar with just the logo.

### Changed
- Sports cards draw their own backdrop (pitch, parquet, carbon) without mixing in the style's colour.
- Danger buttons look the same in every style; the weather place list is opaque and readable.
- Flip and LCD clocks ignore the corner option and preview with rounded corners.

### Removed
- EuroLeague (no free data source).

### Fixed
- Claude, Codex, Copilot, sports and weather services stopping for good after a single network timeout.
- Claude sign-in renewal mistaking the Claude desktop app for Claude Code.

## [0.9.6] - 2026-12-12

### Added
- Five styles: Summer, Winter, Love, Purple and Ocean.
- **Real audio visualiser**: the PC splits the sound going to the speakers into 24 bands (WASAPI loopback, nothing is
  recorded) and the music card moves to the beat.
- Redesigned football (floodlit pitch), basketball (parquet) and Formula 1 (carbon fibre) cards.

### Changed
- The accent colour applies to the Classic style only; other styles use their own colours.
- Flat cards remove rounded corners everywhere; glass cards are offered in Classic only.
- The tablet follows the PC's clock and time zone (old Android versions get Turkey's time zone wrong).

### Fixed
- YouTube Music installed from Chrome not recognised as music; the browser logo shown instead of the album cover.
- Claude limits disappearing when the sign-in expired while Claude Code was closed.

## [0.9.5] - 2026-12-12

### Added
- Flip clock with a falling top half, and a new seven-segment LCD clock.
- Logo, name and version at the start of the tablet menu.
- **AI** widgets: Claude, Codex (ChatGPT) and GitHub Copilot usage limits.
- Basketball live scores (NBA, WNBA, NCAA) and a Formula 1 widget (session times, live order, podium).

### Changed
- Widget settings open under the tablet preview in three columns.
- Music player redesigned: large cover, waveform progress bar, glowing play button, shuffle.

## [0.9.4] - 2026-12-12

### Added
- **Football live score** widget: league and team picker, score, minute and scorers during a match, the next fixture
  otherwise (ESPN public data, no key).

## [0.9.3] - 2026-12-12

### Changed
- Performance widget redesigned: a coloured card per gauge (CPU, GPU, RAM and network) with mini bars and a smooth
  90-second chart.
- No grey in styled themes: tracks, rings and borders take the style's colour.
- New progress bars, toggle switches and sliders on the tablet and the settings page; animated page badge.

## [0.9.2] - 2026-12-12

### Added
- Onyx style: true OLED black, thin borders, iOS-like system colours.

## [0.9.1] - 2026-12-12

### Added
- Nature and Fire styles, and an icon for every style.

### Changed
- The flip clock is shown without a card frame.

## [0.9.0] - 2026-12-12

### Added
- Styles in one app (Classic and Aurora), selectable from the settings page.
- Card styles: rounded, glass and flat.
- Tablet menu position: left, right, top, bottom or hidden (swipe between pages).
- Clock faces: flip, StandBy-style and stacked; analog faces: square, numbered, lined and minimal.

## [0.8.0] - 2026-12-12

### Added
- Settings view: general, appearance (dark/light/automatic theme, accent, background, wallpaper with blur and
  darkening, 30 Google Fonts), tablet options (haptics, swipe, spacing, header items, night dimming) and backup.
- Weather place search by city, district or neighbourhood (Open-Meteo and OpenStreetMap).

## [0.7.0] - 2026-12-12

### Added
- Tablet battery indicator and swiping between pages.
- The full Material Symbols icon set with search in English and Turkish; tablets receive only the icons they use.
- Per-widget options and appearance (background, text colour, corner radius).

### Changed
- Music player redesigned; the cover grows with the card and can colour the background.

## [0.6.1] - 2026-12-12

### Changed
- Layout editor: resize from any edge, live drag preview with fit and swap hints, drag new widgets onto a cell.

### Fixed
- Music from browser tabs and web apps (YouTube Music, Spotify web) now shows with cover and controls.

## [0.6.0] - 2026-12-12

### Added
- Icons on page tabs and shortcut tiles.
- Games from Epic, GOG, Ubisoft Connect, EA app, Battle.net and Riot next to Steam.

### Changed
- The music card shows music apps only.
- The firewall rule is port-based, so updates no longer ask again.

## [0.5.0] - 2026-12-12

### Added
- Touchpad, per-app volume, microphone mute and "mute every mic", power buttons, heaviest apps, memory and disks,
  history chart.
- Countdown, timer, stopwatch, pomodoro, world clocks, analog clock, sun and moon, forecast.
- OBS replay buffer, virtual camera, sources and mixer; ON AIR light.

## [0.4.0] - 2026-12-12

### Added
- Multiple pages with tabs and a drag-and-drop layout editor on the settings page.

### Fixed
- Connection dropping and reconnecting several times a second; a second connection opening on the tablet.

## [0.3.0] - 2026-12-11

### Added
- Installed Steam games with covers and one-tap launch; Discord mute, deafen and voice activity.

## [0.2.0] - 2026-12-11

### Added
- Claude usage limits, OBS stream and record controls, weather.

## [0.1.0] - 2026-12-11

### Added
- First release: Windows tray agent with a local settings page, certificate pinning and 6-digit pairing, Wi-Fi
  discovery, live CPU / GPU / RAM / network, media controls and shortcut tiles; Android 4.1+ app with a single
  persistent connection and touch-down actions.
