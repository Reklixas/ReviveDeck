"use strict";
// Google Material Symbols (Apache 2.0, rounded): every icon on fonts.google.com/icons.
// "name" is the outlined icon, "name-fill" the filled one. Path data in a 960-unit box (viewBox 0 -960 960 960).

const ICONS = {};
const iconsReady = fetch("/icons.json")
  .then((r) => r.json())
  .then((d) => Object.assign(ICONS, d))
  .catch(() => {});

function iconSvg(name, size = 24) {
  const d = ICONS[name];
  return d ? `<svg class="mi" width="${size}" height="${size}" viewBox="0 -960 960 960" aria-hidden="true"><path fill="currentColor" d="${d}"/></svg>` : "";
}

// Turkish words → English icon words, so a search in Turkish finds icons too.
const ICON_TR = {
  ev: "home", ana: "home", oyun: "game sports_esports joystick", müzik: "music", muzik: "music", ses: "volume speaker audio",
  kulaklık: "headphones headset", mikrofon: "mic", kamera: "camera videocam", video: "video movie", film: "movie theaters",
  ayar: "settings tune", ayarlar: "settings tune", güç: "power", guc: "power", kapat: "power close", kilit: "lock",
  ekran: "monitor screen desktop tv", bilgisayar: "computer desktop laptop", klasör: "folder", klasor: "folder",
  dosya: "file description draft", internet: "language public wifi globe", site: "language public link", bağlantı: "link",
  saat: "schedule clock alarm timer", zaman: "schedule timer hourglass", takvim: "calendar event", hava: "cloud sunny weather rainy",
  güneş: "sunny light_mode", gunes: "sunny light_mode", gece: "dark_mode bedtime nights_stay", uyku: "bedtime hotel",
  yayın: "stream live podcasts cast", yayin: "stream live podcasts cast", kayıt: "radio_button fiber_manual_record videocam",
  sohbet: "chat forum", mesaj: "chat mail sms", posta: "mail", kod: "code terminal", yıldız: "star", yildiz: "star",
  kalp: "favorite heart", kahve: "coffee", fotoğraf: "photo image", fotograf: "photo image", resim: "image photo",
  arama: "search", ara: "search call", telefon: "call phone smartphone", tablet: "tablet", klavye: "keyboard",
  fare: "mouse", yazı: "text title edit", yazi: "text title edit", not: "note sticky edit", liste: "list checklist",
  alışveriş: "shopping cart", para: "payments money wallet", iş: "work business", is: "work business", okul: "school",
  kitap: "book menu_book", araba: "car directions_car", harita: "map", konum: "location place", yol: "route directions",
  kişi: "person", kisi: "person", grup: "group", insan: "person group", ışık: "lightbulb light", isik: "lightbulb light",
  roket: "rocket", yıldırım: "bolt", yildirim: "bolt", pil: "battery", şarj: "battery_charging bolt", sarj: "battery_charging bolt",
  indir: "download", yükle: "upload", yukle: "upload", paylaş: "share", paylas: "share", sil: "delete", ekle: "add",
  çal: "play", cal: "play", durdur: "pause stop", ileri: "skip_next forward", geri: "skip_previous replay undo",
  ekran_görüntüsü: "screenshot", görüntü: "screenshot image", masaüstü: "desktop", masaustu: "desktop",
  discord: "headset_mic forum", steam: "sports_esports", obs: "videocam radio_button", spotify: "music",
};

/** Icon names matching a search ("" = a short list of popular ones). */
function iconSearch(query, fill, limit = 240) {
  const names = Object.keys(ICONS).filter((n) => n.endsWith("-fill") === fill);
  const q = query.trim().toLowerCase();
  if (!q) {
    const popular = ["home", "info", "sports_esports", "music_note", "videocam", "mic", "headphones", "desktop_windows",
      "screenshot_monitor", "keyboard", "language", "terminal", "code", "folder", "settings", "tune", "power_settings_new",
      "lock", "bedtime", "restart_alt", "schedule", "calendar_month", "cloud", "bolt", "rocket_launch", "star", "favorite",
      "work", "chat", "forum", "mail", "photo_camera", "movie", "live_tv", "podcasts", "stream", "monitor", "laptop",
      "coffee", "lightbulb", "public", "search", "apps", "dashboard", "insights", "timer", "alarm", "headset_mic",
      "speaker", "volume_up", "radio", "mouse", "joystick", "trophy", "skull", "swords", "playing_cards", "casino"];
    return popular.map((n) => (fill ? n + "-fill" : n)).filter((n) => ICONS[n]);
  }
  const words = [q, ...(ICON_TR[q] || "").split(" ").filter(Boolean)];
  const score = (n) => {
    const base = n.replace(/-fill$/, "");
    let best = 99;
    for (const w of words) {
      if (base === w) best = Math.min(best, 0);
      else if (base.startsWith(w)) best = Math.min(best, 1);
      else if (base.split("_").includes(w)) best = Math.min(best, 2);
      else if (base.includes(w)) best = Math.min(best, 3);
    }
    return best;
  };
  return names.map((n) => [n, score(n)]).filter(([, s]) => s < 99)
    .sort((a, b) => a[1] - b[1] || a[0].length - b[0].length).slice(0, limit).map(([n]) => n);
}

/**
 * An icon picker in `box`: a search field, an outlined/filled switch and the matching icons.
 * `onPick(name)` gets "" for the first button (automatic / none).
 */
function iconPicker(box, current, onPick, autoLabel = "Oto") {
  const state = { q: box._q || "", fill: box._fill ?? (current || "").endsWith("-fill") };
  box.innerHTML = `<div class="ip-bar"><input class="ip-q" type="search" placeholder="İkon ara (ör. oyun, music, kamera)…">
    <label class="ip-fill"><input type="checkbox"> Dolu</label></div><div class="ip-grid"></div>
    <p class="muted ip-note">Google'ın bütün ikonları (${Object.keys(ICONS).length ? Math.round(Object.keys(ICONS).length / 2).toLocaleString("tr-TR") : "…"} ikon). İngilizce ya da Türkçe arayabilirsin.</p>`;
  const q = box.querySelector(".ip-q"), fill = box.querySelector(".ip-fill input"), grid = box.querySelector(".ip-grid");
  q.value = state.q;
  fill.checked = state.fill;
  const draw = () => {
    grid.innerHTML = "";
    const add = (name, html, title) => {
      const b = document.createElement("button");
      b.type = "button";
      b.innerHTML = html;
      b.title = title;
      if ((current || "") === name) b.className = "sel";
      b.onclick = () => onPick(name);
      grid.appendChild(b);
    };
    add("", autoLabel, autoLabel === "Oto" ? "Otomatik" : "İkon yok");
    if (current && ICONS[current]) add(current, iconSvg(current, 22), current);
    for (const name of iconSearch(q.value, fill.checked)) if (name !== current) add(name, iconSvg(name, 22), name.replace(/-fill$/, ""));
  };
  q.oninput = () => { box._q = q.value; draw(); };
  fill.onchange = () => { box._fill = fill.checked; draw(); };
  if (!Object.keys(ICONS).length) iconsReady.then(() => iconPicker(box, current, onPick, autoLabel));
  draw();
}
