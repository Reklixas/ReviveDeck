<p align="center"><img src="docs/site/img/logo.svg" width="72" alt="Revive Deck logo"></p>

<h1 align="center">Revive Deck</h1>

<p align="center"><b>Give your old Android tablet a second life as a fast control deck for your Windows PC.</b></p>

<p align="center">
  <a href="https://github.com/Reklixas/ReviveDeck/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Reklixas/ReviveDeck?label=release&color=3dffa8"></a>
  <a href="https://github.com/Reklixas/ReviveDeck/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/Reklixas/ReviveDeck/total?color=3dffa8"></a>
  <a href="LICENSE"><img alt="MIT License" src="https://img.shields.io/badge/license-MIT-blue"></a>
  <img alt="Windows 10/11" src="https://img.shields.io/badge/Windows-10%20%7C%2011-0078D6">
  <img alt="Android 4.1+" src="https://img.shields.io/badge/Android-4.1%2B-3DDC84">
  <img alt=".NET 10" src="https://img.shields.io/badge/.NET-10-512BD4">
</p>

<p align="center">
  <a href="https://reklixas.github.io/ReviveDeck/"><b>Website and demo video</b></a> ·
  <a href="https://github.com/Reklixas/ReviveDeck/releases/latest"><b>Download</b></a> ·
  <a href="docs/INSTALL.tr.md">Türkçe kurulum rehberi</a>
</p>

<p align="center"><a href="https://reklixas.github.io/ReviveDeck/"><img src="docs/site/img/home.jpg" alt="Revive Deck home page on a 10-inch Android 4.4 tablet" width="860"></a></p>

Revive Deck turns a tablet or phone that is too old for today's apps (Android **4.1** and newer) into a desk- or
wall-mounted panel for your PC: live CPU / GPU / RAM, the music that is playing, shortcut tiles, a touchpad and
keyboard, clocks, weather, live scores and much more. It is free, open source, needs no account and no cloud, and is
built for one thing above all: **the shortest possible delay between your finger and the PC.**

## Screenshots

| | |
|---|---|
| ![PC page](docs/site/img/pc.jpg) | ![Clocks](docs/site/img/clocks.jpg) |
| **PC:** stats, disks, heaviest apps, app volumes, microphone | **Clocks:** analog dials, dot matrix, LCD, world clocks, timers |
| ![Sports and info](docs/site/img/sports.jpg) | ![Touchpad and keyboard](docs/site/img/control.jpg) |
| **Info:** live football, F1, forecast, markets, quotes | **Control:** touchpad, app volumes, keyboard |
| ![Light mode](docs/site/img/home-light.jpg) | ![Layout editor](docs/site/img/web-editor.jpg) |
| **Light mode** (80 themes, automatic by time or sunset) | **Drag-and-drop editor** on the PC |

Screenshots are from a 2013-era 10" tablet running Android 4.4. The music cover is a placeholder.

## Install

1. Download `ReviveDeck-v<version>.exe` and `ReviveDeck-v<version>.apk` from the
   [latest release](https://github.com/Reklixas/ReviveDeck/releases/latest).
2. Run the exe on the PC. There is no installer: it lives in the tray and opens its settings page at
   `http://localhost:47800`.
3. Install the apk on the tablet (allow *unknown sources* first), open it, pick your PC from the list and enter the
   6-digit code shown on the settings page.

**Requirements:** Windows 10 or 11 (64-bit), Android 4.1 or newer, both on the same local network.
The app uses TCP 47801 (tablet connection), UDP 47802 (finding the PC) and 47800 (settings page, local only).

> **Unsigned builds.** The exe and apk are not code-signed by a certificate authority yet. Windows SmartScreen may say
> the file is unrecognised ("More info → Run anyway"), and Android asks you to allow unknown sources. Download only
> from this repository's [Releases](https://github.com/Reklixas/ReviveDeck/releases) page. The full source is here
> and you can build it yourself (see below).

## Features

- **Your own pages:** as many as you like, each a 12×12 grid of widgets you arrange by **drag and drop** on the PC
  (move, swap, resize from any edge). Changes appear on the tablet instantly. Each tablet can share the common layout
  or have its own, and there is an upright layout for portrait tablets.
- **Control the PC:** touchpad and Turkish Q keyboard, per-app volume, microphone mute and a "mute every mic" button,
  lock / screen off / sleep / restart / shut down (hold to confirm), end a heavy app.
- **Shortcut tiles:** open a program with its real icon, open a web or `steam://` link, press a key combo
  (`ctrl+shift+m`, `win+d`, `f13`, media keys…) or type text. Every Material Symbols icon is available.
- **Work Mode:** when Photoshop, Premiere, VS Code or another program comes to the front, its own shortcut panel
  appears on the tablet; keys go only to that program. Ready packs for popular programs, or make your own.
- **Live system:** CPU, GPU (any vendor; temperature and VRAM with NVIDIA), RAM, disks and network, once a second.
- **Music:** title, artist and cover of what plays on the PC (Spotify, YouTube Music, Apple Music, Deezer, Tidal…),
  controls, volume and synced lyrics.
- **Streamers and gamers:** OBS Studio control, an ON AIR light, Steam and other launchers' games, Discord mute.
- **AI coders:** Claude Code, Codex and GitHub Copilot usage limits, and a live panel of running agent sessions.
- **Away from the desk:** the tablet dims, then shows a big night clock; screen care prevents burn-in; a "while you
  were away" summary greets you back.
- **Look:** 80 themes, light / dark / automatic, 30 Google Fonts with full Turkish letters, wallpaper with blur,
  rounded / glass / flat cards, the page menu on any side or hidden.
- **No typing addresses:** the tablet finds the PC on the Wi-Fi by itself; you only enter a 6-digit code.
- **Self-updating:** the PC app updates from GitHub Releases in one click; tablets get the matching app from the PC.

## Widgets

| Group | Widget | What it shows or does |
|---|---|---|
| Computer | Performance | CPU, GPU, RAM, network tiles with a 90-second chart |
| | Memory and Disks | RAM, VRAM and every drive, uptime |
| | Notifications | Windows notifications with app icons; tap to open the app |
| | Connection Quality | Ping, jitter and packet loss to any target; tablet Wi-Fi signal |
| | Heaviest Apps | Top CPU / RAM users; end one with a hold |
| | Power Buttons | Lock, screen off, sleep, airplane mode, restart, shut down |
| | Touchpad | Mouse, tap to click, two-finger scroll and right-click, drag |
| | Keyboard (Turkish Q) | Full keyboard with Shift, Ctrl, Alt, Win and arrows |
| | App Volumes | Master and per-app volume and mute |
| | Microphone | Mute, level and "mute every microphone" |
| Shortcuts | Shortcuts / Single Shortcut | Your tiles in a grid, or one big tile |
| Media | Music Player | Cover, progress, controls, album colours, synced lyrics |
| Games | Games | Steam, Epic, GOG, Ubisoft Connect, EA app, Battle.net, Riot; one tap to launch |
| | Discord | Mute, deafen, who is talking |
| Time | Clock and Date | Plain, Flip, LCD, Duo, Seconds Ring, Colour, Dot Matrix, Coloured Digits |
| | Analog Clock | 12 dials (chronograph, Bauhaus, petal, rays…), any time zone |
| | World Clocks | Several cities side by side |
| | Countdown · Stopwatch · Pomodoro | Count down to a date, laps, focus / break cycles |
| | Calendar | Month, week strip or a wall-calendar leaf |
| Info | Weather · Forecast | Animated sky, 7-day forecast, any city or district |
| | Football · Basketball · Formula 1 | Live score, minute, scorers; next fixture; F1 results |
| | Markets | Gold, currencies, silver, crypto; optional hidden portfolio total |
| | Passwords | Encrypted on the PC, opened on the tablet with a pattern |
| | Mailbox | Unread counts (Gmail, Outlook, Yandex, any IMAP); mails stay unread |
| | App Usage | Time per app today and this week |
| | To-do · Photo Frame · Quote · Water Reminder | Synced list, slideshow from a PC folder, daily saying, water glass |
| AI | Claude · Codex · GitHub Copilot | Usage limits and reset times |
| | Agent Panel | Running Claude Code sessions; buzzes when one finishes |
| Streaming | OBS · OBS Replay · OBS Sources · OBS Mixer | Stream, record, scenes, replay buffer, sources, mixer |
| | On Air Light | Lit when the mic or camera is in use or OBS is live |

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

Details: [docs/PROTOCOL.md](docs/PROTOCOL.md).

## Privacy and security

- **No account, no cloud, no ads, no analytics, no telemetry.** The tablet talks only to your PC on your local network.
- Settings are stored in `%AppData%\ReviveDeck`. Saved passwords and mail passwords are encrypted with your Windows
  account's key (DPAPI).
- The tablet pins the PC's own certificate at pairing; the 6-digit code is never sent over the network (an HMAC proof
  is). Tablets can only send shortcut **ids**; what a shortcut does is decided on the PC.
- The settings page answers only on `127.0.0.1`; its Passwords section opens only with the pattern or Windows Hello.
- Some widgets fetch public data from the internet, only while they are on a page: Open-Meteo and OpenStreetMap
  Nominatim (weather, place search), ESPN's public scoreboard and TheSportsDB (scores, logos), CoinGecko and the
  Central Bank of the Republic of Türkiye (prices, exchange rates), LRCLIB (lyrics), the Steam store CDN (game
  covers), Google Fonts (tablet fonts), your own mail provider over IMAP, and Anthropic / OpenAI / GitHub for your own
  AI usage with your own sign-in. Update checks go to GitHub Releases. Each service's own terms and privacy policy
  apply to requests sent to it.

## Build from source

| Part | Needs | Command |
|------|-------|---------|
| Windows app | [.NET 10 SDK](https://dotnet.microsoft.com/download/dotnet/10.0) | `dotnet publish agent/ReviveDeck.Agent -c Release -r win-x64 --self-contained -p:PublishSingleFile=true` |
| Android app | JDK 17+ and the Android SDK ([Android Studio](https://developer.android.com/studio)) | `cd android && ./gradlew assembleRelease` |

The version number comes from the `VERSION` file. Release builds of the Android app are signed with
`android/signing/revivedeck.keystore` when it exists (Android installs an update only when it carries the same
signature), otherwise with the local debug key. Changes are listed in [CHANGELOG.md](CHANGELOG.md).
Roadmap: [docs/ROADMAP.md](docs/ROADMAP.md).

## License

Revive Deck is released under the [MIT License](LICENSE). You may use, copy, modify and distribute it, including
commercially, as long as the copyright and license notice are kept. Third-party components keep their own licenses
(MIT and Apache-2.0): see [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

## Disclaimer

The software is provided **"as is", without warranty of any kind**. The authors are not liable for any damage or data
loss arising from its use. Features such as shut down, restart, ending processes and key presses act on your PC: use
them with care. The password manager is a convenience feature; keep your own backups of important passwords.

Weather, scores, prices and exchange rates come from third-party public services and may be delayed, incomplete or
wrong. Market data is for information only and is **not financial advice**; gold prices are approximations. Sports
data is unofficial.

## Trademarks

Revive Deck is an independent project. It is not affiliated with, endorsed or sponsored by Microsoft, Google,
Anthropic, OpenAI, GitHub, Valve, Epic Games, Discord, the OBS Project, Spotify, ESPN, Formula 1, any football club or
any other company named here. All product names, logos and brands are the property of their respective owners and are
used only to describe compatibility. Club logos and game covers shown in the app are loaded from the services above
at run time and are not part of this repository.
