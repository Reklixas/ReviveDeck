# Revive Deck protocol (v1)

Revive Deck has two parts:

- **Agent** – a small Windows tray app on the PC. It reads the system, controls media and runs shortcuts.
- **Deck** – the Android app (Android 4.1+) on an old tablet or phone. It only draws and sends taps.

Everything is designed for the lowest possible tap-to-action delay on a home network.

## Ports

| Port  | Proto | Who                | What                                              |
|-------|-------|--------------------|---------------------------------------------------|
| 47800 | HTTP  | PC only (127.0.0.1)| Settings page and its API                         |
| 47801 | HTTPS | Tablets (LAN)      | `GET /api/hello`, `POST /api/pair`, `GET /ws`     |
| 47802 | UDP   | Tablets (LAN)      | Discovery: tablet broadcasts, agent answers       |

## Discovery

The tablet sends the ASCII datagram `RDECK?` to the broadcast address on UDP 47802.
Every agent answers to the sender with JSON:

```json
{ "rd": 1, "id": "<agent id>", "name": "GAMING-PC", "port": 47801, "fp": "<first 16 hex of the certificate fingerprint>" }
```

## Pairing (no QR code, no camera)

1. On the PC the user presses **Pair a tablet**. The agent shows a 6-digit code (valid 5 minutes).
2. The tablet opens TLS to `https://<pc>:47801/api/hello` and records the SHA-256 fingerprint of the
   certificate it sees (`fp`, upper-case hex of the DER bytes).
3. The tablet sends `POST /api/pair` over a connection pinned to that same certificate:

```json
{ "nonce": "<32 hex>", "device": "Vestel tablet", "proof": "<hex HMAC-SHA256(code, 'c|' + nonce + '|' + fp)>" }
```

4. The agent computes the same HMAC with its own certificate. A man in the middle shows a different
   certificate, so its `fp` differs and the proof fails. The code itself is never sent.
5. On success the agent answers:

```json
{ "token": "<secret>", "deviceId": "...", "agentId": "...", "name": "GAMING-PC",
  "proof": "<hex HMAC-SHA256(code, 's|' + nonce + '|' + fp)>" }
```

   The tablet checks `proof` (the agent knows the code too) and from then on only trusts `fp`.
   The agent stores only the SHA-256 of the token.

Limits: 10 wrong proofs cancel the code. A paired tablet can be removed on the settings page at once.

### Pairing by asking the PC (no code)

1. The tablet taps a PC found by discovery, records its certificate (`/api/hello`) and, pinned to it, sends
   `POST /api/pair/ask` `{ "device": "Vestel tablet" }`. The agent answers `{ "id": "<secret>" }` (429 when three
   questions already wait). The tablet shows the first 8 characters of the fingerprint (`AB12 CD34`).
2. The PC shows a tray balloon and, on the settings page, "<device> wants to pair" with the same short fingerprint.
   Nothing pairs until the user presses **İzin Ver** there.
3. The tablet polls `GET /api/pair/ask/<id>` (pinned) every 1.5 s: `{state:"wait"}`, `{state:"no"}`, `{state:"gone"}`
   (expired after 2 minutes) or, once, `{state:"ok", token, deviceId, agentId, name}`. Only the tablet knows the id.

### Pairing link (QR and USB)

`revivedeck://pair?h=<ip>[,<ip2>]&p=47801&c=<code>&f=<first 16 hex of the fingerprint>` runs the code pairing above
with no typing; the tablet also checks that the certificate starts with `f`. The settings page shows it as a QR (read
by a barcode scanner app on the tablet) and the new tablet wizard sends it over USB (`adb shell am start -d`).

### Device info

`devinfo` (tablet → agent, on connect and every 5 minutes): `model`, `android`, `ver`, `batt` (0-100 or -1), `chg`,
`wifi` (dBm, 0 when unknown).

## Live channel

`GET wss://<pc>:47801/ws` with `Authorization: Bearer <token>`. One connection carries everything,
so a tap never pays for a new TLS handshake. TCP_NODELAY is on at both ends. Messages are JSON text frames.

### Agent → tablet

| `t`      | When                         | Fields |
|----------|------------------------------|--------|
| `hello`  | on connect                   | `name`, `ver`, `accent` |
| `layout` | on connect, after any change | `shortcuts: [{id, label, color, kind, icon, glyph}]` (`icon`: the program's own icon as base64 PNG, or null; `glyph`: a Material icon name, drawn when `icon` is null), `grid: {cols, rows}`, `pages: [{id, name, icon, widgets: [{id, type, x, y, w, h, opt}]}]` (`icon`: Material icon name or ""), `icons: {name: pathData}` (Material Symbols path data, viewBox `0 -960 960 960`, for every icon the layout names) |
| `sys`    | every second                 | `cpu`, `ram: {used, total}` (GB), `gpu: {name, load, temp, memUsed, memTotal} \| null`, `net: {down, up}` (bytes/s) |
| `media`  | on every change              | `has`, `title`, `artist`, `app`, `playing`, `artId`, `vol` (0–100), `muted` (music players only) |
| `art`    | when the cover changes       | `id`, `data` (base64 JPEG) |
| `quota`  | on change (≤ every 3 min)    | `on`, `plan`, `limits: [{kind: session\|weekly, model, percent, resetsAt}]`, `error` |
| `weather`| on change (every 15 min)     | `on`, `city`, `temp`, `code` (WMO), `isDay`, `wind`, `days: [{date, max, min, code}]` |
| `obs`    | on every OBS event           | `on`, `connected`, `streaming`, `recording`, `recordPaused`, `scene`, `scenes` |
| `mixer`  | when app volumes change      | `apps: [{id, name, vol, muted}]` |
| `mic`    | when the microphone changes  | `mic: {has, name, vol, muted, count, mutedCount}` |
| `procs`  | every 3 s                    | `list: [{name, cpu, ram (MB), count}]`, `canKill` |
| `onair`  | when mic/camera use changes  | `mic`, `cam`, `micApps`, `camApps` |
| `discord`| on every Discord event       | `on`, `connected`, `authorized`, `mute`, `deaf`, `channel`, `members: [{id, name, speaking, muted, deafened}]`, `error` |
| `look`   | on connect, when the look changes | `style` (classic/aurora), `cards` (rounded/glass/flat), `menu` (top/left/right/bottom/hidden), `theme` (dark/light/auto), `auto` (time/sun), `lightFrom`, `darkFrom`, `sunrise`, `sunset`, `bg`, `wallpaper` (id or null), `card` (%), `font`, `haptics`, `swipe`, `gap`, `tabs`, `header{name,latency,battery,version}`, `night{on,level,from,to}` |
| `wallpaper` | when a tablet lacks the current one | `id`, `data` (base64 JPEG, already blurred and darkened) |
| `font`   | when a tablet lacks the chosen font | `family`, `regular`, `bold` (base64 TrueType) |
| `games`  | on connect, when games change| `on`, `games: [{id, name}]` (Steam app ids, last played first), `others: [{id, name, store}]` (ids like `epic:…`, `gog:…`) |
| `cover`  | after `games`, one per game  | `id`, `data` (base64 JPEG, 200×300) |
| `ack`    | after each command           | `n`, `ok`, `err?` |
| `pong`   | answer to `ping`             | `n` |

### Tablet → agent

| `t`     | Fields                             |
|---------|------------------------------------|
| `run`   | `id` (shortcut id), `n`            |
| `media` | `a`: `toggle` \| `next` \| `prev`, `n` |
| `vol`   | `v` (0–100) or `mute: true/false`, `n` |
| `discord` | `a`: `mute` \| `deaf` \| `leave`, `n` |
| `game`  | `id` (Steam app id, or an `others` id), `n` |
| `mouse` | `dx`, `dy` (relative; no ack) |
| `click` | `b`: left \| right \| middle, `a`: click \| down \| up (no ack) |
| `scroll`| `dy`, `dx` (wheel units, 120 = one notch; no ack) |
| `appvol`| `id`, `v` and/or `mute`, `n` |
| `mic`   | `mute`, `v`, `all` (every microphone), `n` |
| `power` | `a`: lock \| monitors \| sleep \| restart \| shutdown, `n` (the tablet asks for a 1 s hold) |
| `kill`  | `name` (process name; system processes are refused), `n` |
| `obs`   | `a`: `stream` \| `record` \| `pause` \| `scene` (+`scene`) \| `replay` \| `save-replay` \| `vcam` \| `source` (+`id`) \| `input-mute` (+`name`) \| `input-vol` (+`name`, `v`), `n` |
| `ping`  | `n` (the tablet measures the round trip) |

A card whose `on` is false is hidden on the tablet (not set up on the PC).

`n` is a per-connection sequence number chosen by the tablet; the matching `ack`/`pong` carries it back.

Tablets act on **touch down**, not on release, and show feedback before the agent answers.

## Pages and widgets

The tablet shows one page at a time (tabs at the top). A page is a `cols × rows` grid (default 8 × 5); each widget
covers the cells `x … x+w-1`, `y … y+h-1`. Widget types: `clock`, `system`, `media`, `shortcuts` (all shortcuts),
`shortcut` (one, `opt.shortcut` = its id), `games`, `weather`, `calendar` (a month view drawn on the tablet), `quota`, `obs`, `discord`, and the
control and timer widgets of v0.5.
Widget options live in `opt`. Every card widget understands `bg` ("" default, "none", or `#RRGGBB`), `fg`
(`#RRGGBB` text colour) and `round` (corner radius in dp); the rest are per type (see `WOPTS` in `wwwroot/editor.js`).
Layouts are edited by drag and drop on the PC's settings page (`GET/PUT /api/pages` on the local port).
