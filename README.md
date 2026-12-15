# Revive Deck

**Give your old Android tablet a second life as a fast control deck for your Windows PC.**

Revive Deck turns a tablet or phone that is too old for today's apps (Android **4.1** and newer) into a
wall- or desk-mounted panel: live CPU / GPU / RAM, now-playing media with controls, and big buttons that launch
programs, press key combos or open links on your PC. It is built for one thing above all: **the shortest possible
delay between your finger and the PC.**

> 🇹🇷 Türkçe kurulum rehberi: [docs/INSTALL.tr.md](docs/INSTALL.tr.md)

## Install

1. Download `ReviveDeck-v<version>.exe` and `ReviveDeck-v<version>.apk` from the
   [latest release](https://github.com/Reklixas/ReviveDeck/releases/latest).
2. Run the exe on the PC (no installer; it lives in the tray and opens its settings page).
3. Install the apk on the tablet (allow *unknown sources* first), open it, pick your PC and enter the 6-digit code shown
   on the settings page.

## Features

- **Your own pages**: as many pages as you like, each a grid of widgets you arrange by **drag and drop** on the PC
  (move, swap, resize from any edge, drop new widgets on the cell you want). Changes appear on the tablet instantly; tabs at the top switch pages.
- **Control the PC**: a **touchpad** (tap, two-finger scroll and right-click, tap-and-hold to drag), per-app volumes,
  microphone mute and a "mute every mic" panic button, lock / screen off / sleep / restart / shut down (hold to confirm),
  the heaviest apps (end one with a hold), memory and disks, live history charts.
- **Timers and clocks**: countdown, stopwatch, pomodoro, world clocks, analog clock, a month calendar and a water reminder.
- **Shortcut tiles**: open a program (with its real icon), open a web or `steam://` link, press a key combo
  (`ctrl+shift+m`, `win+d`, `f13`, media keys…) or type text.
- **Live system**: CPU, GPU (any vendor, the same counters as Task Manager; temperature and VRAM with NVIDIA),
  RAM and network, once a second.
- **Music**: title, artist and cover of the music playing on the PC (Spotify, YouTube Music, Apple Music, Deezer,
  Tidal…, in an app or a browser tab; videos on YouTube, Instagram or X are left out), play/pause/next/previous, volume and mute.
- **Claude usage**: your Claude Code 5-hour and weekly limits with reset times (read with Claude Code's own sign-in on the PC).
- **OBS Studio**: stream / record with running times, scenes, **save the replay buffer** ("clip that"), virtual camera,
  show/hide sources, the audio mixer (obs-websocket 5, built into OBS 28+). An **ON AIR** light shows when the mic or
  camera is in use or OBS is live.
- **Weather**: the card shows the sky itself (sun, rain, snow, night, storm, clouds) with the temperature, plus the next days on a wide card (Open-Meteo, no key).
- **For gamers**: a *Games* card with your installed Steam games (covers, last played first, one tap to launch; no
  Steam key needed) and, in their own section, games from Epic, GOG, Ubisoft Connect, EA app, Battle.net and Riot.
  A **Discord** card: mute / deafen buttons and who is talking in your voice channel.
- **Icons**: every Google icon (Material Symbols, the set on fonts.google.com/icons) for page tabs and shortcut tiles,
  searchable in English or Turkish. The PC keeps the set; tablets get only the icons they use, so the app stays small.
- **Make each widget yours**: colours, corner radius and options per widget (clock position and format, tile sizes,
  touchpad speed…). The music player grows its cover with the card and can take its colours from the album art.
- **Tablet niceties**: swipe between pages, the tablet's battery in the corner.
- **Settings page**: dark, light or automatic theme (by the clock or by sunrise and sunset), background colour,
  wallpaper with darkening and blur (done on the PC), accent colour from the wallpaper, 30 Google Fonts with full
  Turkish letters, night dimming, header and touch options, and settings backup (export / import).
- **Football live scores**: pick a league and a team; during its match the widget shows both clubs, the score, the minute and the scorers (from ESPN's public scoreboard), otherwise the next fixture.
- **Forty styles in one app**: Classic, Aurora, Nature, Fire, Onyx, Summer, Winter, Love, Purple, Ocean and 30 more (Sunset, Cyberpunk, Galaxy, Royal…), with glass cards and colourful stats; rounded, glass or flat cards;
  the page menu on the left, right, top, bottom, or hidden for full-screen swiping.
- **Clock faces**: flip, StandBy-style and stacked digital clocks; square, numbered, lined and minimal dials.
- **Weather anywhere**: search cities, districts and neighbourhoods (Open-Meteo and OpenStreetMap).
- **Pairing without typing addresses**: the tablet finds the PC on the Wi-Fi by itself; you only enter a 6-digit code.
- **Settings page on the PC** (`http://localhost:47800`): pair tablets, edit tiles, pick colours. Changes appear
  on the tablet instantly.
- Clock and date, keeps the screen on, can be set as the tablet's home screen.

## Why it is fast

- **One connection, kept open.** A secure WebSocket stays up; a tap never waits for a new TLS handshake.
- **Acts on touch-down**, not on release, and the tile reacts before the PC answers.
- **TCP_NODELAY at both ends**: small messages are not held back by Nagle's algorithm.
- **Events, not polling**: media and volume changes are pushed the moment Windows reports them.
- **Drawn in code** on the tablet (no WebView), so a 2013 tablet stays smooth.
- The round-trip time is shown in the corner of the tablet, so you can see it yourself.

## How it works

```
 Tablet (Android 4.1+)                        Windows PC
 ┌────────────────────┐   wss://pc:47801/ws   ┌───────────────────────────┐
 │ Revive Deck app    │ ◄───────────────────► │ ReviveDeck.exe (tray)     │
 │ draws, sends taps  │   one TLS WebSocket   │ counters, media, input    │
 └────────────────────┘                       │ settings: localhost:47800 │
         ▲   UDP 47802 "RDECK?" discovery     └───────────────────────────┘
```

Security: the tablet pins the PC's own certificate at pairing time; the 6-digit code is never sent over the network
(an HMAC proof is). Tablets can only send shortcut **ids** — what a shortcut does is decided on the PC. The settings
page only answers on `127.0.0.1`. Details: [docs/PROTOCOL.md](docs/PROTOCOL.md).

## Updates

Revive Deck updates itself from this repository's GitHub Releases. The PC app checks for a new release, offers it in
the tray and on the settings page, verifies the download and replaces itself in one click. Paired tablets then receive
the matching app from the PC over their existing pinned connection, so they need neither a cable nor internet access.

## Build from source

| Part | Needs | Command |
|------|-------|---------|
| Windows app | [.NET 10 SDK](https://dotnet.microsoft.com/download/dotnet/10.0) | `dotnet publish agent/ReviveDeck.Agent -c Release -r win-x64 --self-contained -p:PublishSingleFile=true` |
| Android app | JDK 17+ and the Android SDK ([Android Studio](https://developer.android.com/studio)) | `cd android && ./gradlew assembleRelease` |

The version number comes from the `VERSION` file. Release builds of the Android app are signed with
`android/signing/revivedeck.keystore` when it exists (Android installs an update only when it carries the same
signature), otherwise with the local debug key. Changes are listed in [CHANGELOG.md](CHANGELOG.md).

## Roadmap

See [docs/ROADMAP.md](docs/ROADMAP.md): Steam friends, in-game stats, themes.

## License

MIT — see [LICENSE](LICENSE) and [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
