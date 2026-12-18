"use strict";
// Settings view: Genel (general), Görünüm (theme, colours, wallpaper, font), Tablet, Yedekleme (backup).

const look = { cfg: null, fonts: [], wallpaperId: null, timer: 0 };

// ------------------------------------------------------------------ views and tabs

const VIEWS = { panel: "viewPanel", shortcuts: "viewShortcuts", todo: "viewTodo", settings: "viewSettings" };
function showView(name) {
  if (!VIEWS[name]) name = "panel";
  for (const [k, id] of Object.entries(VIEWS)) $(id).hidden = k !== name;
  document.querySelectorAll(".vtab").forEach((b) => b.classList.toggle("on", b.dataset.view === name));
  try { localStorage.setItem("rd.view", name); } catch { }
}
document.querySelectorAll(".vtab").forEach((b) => (b.onclick = () => showView(b.dataset.view)));

function showPane(name) {
  document.querySelectorAll("#stabs button").forEach((b) => b.classList.toggle("on", b.dataset.s === name));
  document.querySelectorAll(".spane").forEach((p) => (p.hidden = p.dataset.pane !== name));
  try { localStorage.setItem("rd.pane", name); } catch { }
}
document.querySelectorAll("#stabs button").forEach((b) => (b.onclick = () => showPane(b.dataset.s)));

function drawViewIcons() {
  document.querySelectorAll(".vi[data-icon]").forEach((el) => (el.innerHTML = iconSvg(el.dataset.icon, 18)));
}
iconsReady.then(drawViewIcons);

try {
  if (localStorage.getItem("rd.view") === "settings") showView("settings");
  if (localStorage.getItem("rd.pane")) showPane(localStorage.getItem("rd.pane"));
} catch { }

// ------------------------------------------------------------------ helpers

function seg(el, choices, value, onPick) {
  el.innerHTML = choices.map(([v, t]) => `<button type="button" data-v="${esc(v)}" class="${v === value ? "on" : ""}">${esc(t)}</button>`).join("");
  el.querySelectorAll("button").forEach((b) => (b.onclick = () => onPick(b.dataset.v)));
}

function saveLook(now) {
  clearTimeout(look.timer);
  look.timer = setTimeout(async () => {
    try {
      const r = await api("/api/look", { method: "PUT", body: look.cfg });
      look.cfg = r.look;
      if (r.accent) setAccent(r.accent);
      if (look.styleShown !== r.look.style) { look.styleShown = r.look.style; applyStyle(r.look.style); }
      const w = await api("/api/look");
      if (w.wallpaperId !== look.wallpaperId) { look.wallpaperId = w.wallpaperId; drawWallpaper(); }
      toast("Kaydedildi, tablete gönderildi ✓");
    } catch {
      toast("Kaydedilemedi");
    }
  }, now ? 0 : 350);
}

function setLook(key, value, now) {
  look.cfg[key] = value;
  drawLook();
  saveLook(now);
}

// ------------------------------------------------------------------ Görünüm

// The styles' own small colour icons (drawn here, not Google icons)
const STYLES = [
  { id: "classic", name: "Klasik", desc: "Sade ve koyu",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gc" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#1a212c"/><stop offset="1" stop-color="#0b0e13"/></linearGradient></defs>
      <rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gc)" stroke="#2a3342"/>
      <polyline points="8,22 14,22 17,14 21,28 24,19 27,22 32,22" fill="none" stroke="#3dffa8" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/></svg>` },
  { id: "liquid", name: "Liquid Glass Koyu", desc: "Sıvı cam, gece ve neon ışık",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="glq" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#1a1440"/><stop offset="1" stop-color="#07060f"/></linearGradient><linearGradient id="glqe" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#fff"/><stop offset=".4" stop-color="#67e8f9"/><stop offset=".7" stop-color="#a78bfa"/><stop offset="1" stop-color="#f472b6"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#glq)"/><circle cx="11" cy="11" r="8" fill="#22d3ee" opacity=".55"/><circle cx="30" cy="30" r="9" fill="#d946ef" opacity=".5"/><rect x="9" y="11" width="22" height="18" rx="6" fill="#fff" fill-opacity=".16" stroke="url(#glqe)" stroke-width="1.4"/><path d="M13 13.5 H27" stroke="#fff" stroke-opacity=".7" stroke-width="1.2" stroke-linecap="round"/></svg>` },
  { id: "liquidlight", name: "Liquid Glass Açık", desc: "Süt cam, pastel mavi ve pembe",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="glql" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#cde3f7"/><stop offset=".5" stop-color="#e9ddf8"/><stop offset="1" stop-color="#f9dde6"/></linearGradient><linearGradient id="glqle" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#fff"/><stop offset=".4" stop-color="#c4b5fd"/><stop offset=".7" stop-color="#f9a8d4"/><stop offset="1" stop-color="#93c5fd"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#glql)"/><circle cx="30" cy="10" r="8" fill="#ffb4c8" opacity=".7"/><circle cx="10" cy="31" r="8" fill="#90c8ff" opacity=".6"/><rect x="9" y="11" width="22" height="18" rx="6" fill="#fff" fill-opacity=".75" stroke="url(#glqle)" stroke-width="1.4"/><path d="M13 16 H23 M13 20 H27 M13 24 H20" stroke="#8b7cf6" stroke-width="1.6" stroke-linecap="round"/></svg>` },
  { id: "aurora", name: "Aurora", desc: "Lacivert gece, kutup ışıkları",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="ga" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#1b2a66"/><stop offset="1" stop-color="#060b1f"/></linearGradient>
      <linearGradient id="gb" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#34d399"/><stop offset=".5" stop-color="#22d3ee"/><stop offset="1" stop-color="#a855f7"/></linearGradient></defs>
      <rect x="3" y="3" width="34" height="34" rx="9" fill="url(#ga)"/>
      <path d="M6 22 C12 12, 18 26, 24 16 S 32 14, 35 18" fill="none" stroke="url(#gb)" stroke-width="3.2" stroke-linecap="round"/>
      <path d="M6 27 C13 19, 19 31, 26 22 S 33 21, 35 24" fill="none" stroke="url(#gb)" stroke-width="2" stroke-linecap="round" opacity=".6"/>
      <circle cx="29" cy="9.5" r="1.4" fill="#fff"/><circle cx="11" cy="9" r=".9" fill="#c7d2fe"/>
      <path d="M3 33 L12 26 L18 30 L26 24 L37 32 L37 37 L3 37Z" fill="#0b1433"/></svg>` },
  { id: "nature", name: "Nature", desc: "Orman yeşili, güneş ışığı",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gn" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#1c4a2f"/><stop offset="1" stop-color="#06130c"/></linearGradient>
      <linearGradient id="gl" x1="0" y1="1" x2="1" y2="0"><stop offset="0" stop-color="#16a34a"/><stop offset="1" stop-color="#bef264"/></linearGradient></defs>
      <rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gn)"/>
      <circle cx="29" cy="11" r="4" fill="#facc15"/><circle cx="29" cy="11" r="6.5" fill="#facc15" opacity=".18"/>
      <path d="M10 31 C9 20, 16 12, 28 13 C29 25, 21 32, 10 31Z" fill="url(#gl)"/>
      <path d="M10 31 C15 25, 19 21, 25 16" fill="none" stroke="#14532d" stroke-width="1.6" stroke-linecap="round"/></svg>` },
  { id: "fire", name: "Fire", desc: "Kor, alev turuncusu",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gf" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3a1209"/><stop offset="1" stop-color="#120604"/></linearGradient>
      <linearGradient id="go" x1="0" y1="1" x2="0" y2="0"><stop offset="0" stop-color="#dc2626"/><stop offset=".55" stop-color="#f97316"/><stop offset="1" stop-color="#fbbf24"/></linearGradient></defs>
      <rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gf)"/>
      <ellipse cx="20" cy="33" rx="11" ry="3" fill="#f97316" opacity=".25"/>
      <path d="M20 7 C22 13, 29 15, 28 24 C27.5 30, 24 33, 20 33 C15 33, 12 29.5, 12.5 24.5 C13 20, 16 18.5, 16.5 14 C18.5 16, 19 18, 19 20 C21 17, 21 12, 20 7Z" fill="url(#go)"/>
      <path d="M20 21 C22 24, 24 25.5, 23.5 28.5 C23 31, 21.5 32, 20 32 C18 32, 16.5 30.5, 16.8 28.2 C17 26, 19 25, 20 21Z" fill="#fde68a"/></svg>` },
  { id: "onyx", name: "Onyx", desc: "OLED siyahı, siyah haplar",
    svg: `<svg viewBox="0 0 40 40"><rect x="3" y="3" width="34" height="34" rx="9" fill="#000" stroke="#2c2c2e"/>
      <rect x="8" y="10" width="24" height="8" rx="4" fill="#1c1c1e"/><circle cx="12" cy="14" r="2" fill="#30d158"/><rect x="16" y="13" width="9" height="2" rx="1" fill="#fff"/>
      <polyline points="8,30 13,26 17,28 22,22 26,25 32,20" fill="none" stroke="#30d158" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/>
      <circle cx="32" cy="20" r="1.8" fill="#fff"/></svg>` },
  { id: "summer", name: "Summer", desc: "Turkuaz deniz, yaz güneşi",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gsu" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffb347"/><stop offset=".55" stop-color="#ff7a59"/><stop offset=".56" stop-color="#14b8a6"/><stop offset="1" stop-color="#0b3236"/></linearGradient></defs>
      <rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gsu)"/>
      <circle cx="20" cy="21" r="7" fill="#fde047"/><rect x="3" y="21.5" width="34" height="15.5" fill="#0f766e" opacity=".9"/>
      <path d="M7 26 q3-2 6 0 t6 0 t6 0 t6 0" fill="none" stroke="#99f6e4" stroke-width="1.6" stroke-linecap="round"/>
      <path d="M10 31 q3-2 6 0 t6 0 t6 0" fill="none" stroke="#5eead4" stroke-width="1.4" stroke-linecap="round" opacity=".8"/></svg>` },
  { id: "winter", name: "Winter", desc: "Buz mavisi, kar",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gwi" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#1e3a5f"/><stop offset="1" stop-color="#0a1220"/></linearGradient></defs>
      <rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gwi)"/>
      <g stroke="#e0f2fe" stroke-width="2.2" stroke-linecap="round"><path d="M20 9v22M10.5 14.5l19 11M29.5 14.5l-19 11"/>
      <path d="M17 11l3 2.5 3-2.5M17 29l3-2.5 3 2.5" stroke="#7dd3fc" stroke-width="1.6" fill="none"/></g>
      <circle cx="20" cy="20" r="2.4" fill="#7dd3fc"/></svg>` },
  { id: "love", name: "Love", desc: "Gül pembesi, kırmızı",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="glo" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4a0f22"/><stop offset="1" stop-color="#1a0610"/></linearGradient>
      <linearGradient id="gh" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#fb7185"/><stop offset="1" stop-color="#e11d48"/></linearGradient></defs>
      <rect x="3" y="3" width="34" height="34" rx="9" fill="url(#glo)"/>
      <path d="M20 31 C 9 23, 9 14, 15 12.5 C 18 11.8, 20 14, 20 15.5 C 20 14, 22 11.8, 25 12.5 C 31 14, 31 23, 20 31Z" fill="url(#gh)"/>
      <path d="M14.5 16 q1-2 3-2" fill="none" stroke="#ffe4e6" stroke-width="1.5" stroke-linecap="round"/>
      <circle cx="30" cy="9" r="1.3" fill="#fda4af"/><circle cx="9.5" cy="27" r="1" fill="#f9a8d4"/></svg>` },
  { id: "purple", name: "Purple", desc: "Mor ve eflatun",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gpu" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#2e1065"/><stop offset="1" stop-color="#0e0820"/></linearGradient>
      <linearGradient id="gpg" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#c4b5fd"/><stop offset=".5" stop-color="#8b5cf6"/><stop offset="1" stop-color="#d946ef"/></linearGradient></defs>
      <rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gpu)"/>
      <path d="M20 8 L29 15 L26 29 L14 29 L11 15 Z" fill="url(#gpg)"/>
      <path d="M20 8 L20 29 M11 15 L29 15 M14 29 L20 15 L26 29" fill="none" stroke="#f5f3ff" stroke-width="1" opacity=".55"/></svg>` },
  { id: "ocean", name: "Ocean", desc: "Derin deniz, camgöbeği",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="goc" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#0369a1"/><stop offset="1" stop-color="#021420"/></linearGradient></defs>
      <rect x="3" y="3" width="34" height="34" rx="9" fill="url(#goc)"/>
      <path d="M5 17 q4-4 8 0 t8 0 t8 0 t8 0" fill="none" stroke="#67e8f9" stroke-width="2.4" stroke-linecap="round"/>
      <path d="M5 24 q4-4 8 0 t8 0 t8 0 t8 0" fill="none" stroke="#22d3ee" stroke-width="2.2" stroke-linecap="round" opacity=".8"/>
      <path d="M5 31 q4-4 8 0 t8 0 t8 0 t8 0" fill="none" stroke="#0ea5e9" stroke-width="2" stroke-linecap="round" opacity=".7"/>
      <circle cx="28" cy="9.5" r="1.2" fill="#cffafe"/><circle cx="31" cy="12" r=".8" fill="#a5f3fc"/></svg>` },
  { id: "sunset", name: "Sunset", desc: "Gün batımı, turuncu ve pembe",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gsunset" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#5e341f"/><stop offset="1" stop-color="#1a0b12"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gsunset)"/><circle cx="20" cy="23" r="8" fill="#fb923c"/><rect x="3" y="23" width="34" height="14" fill="#863f64"/><path d="M8 27h24M11 31h18" stroke="#f472b6" stroke-width="1.8" stroke-linecap="round"/></svg>` },
  { id: "forest", name: "Forest", desc: "Derin orman, yosun yeşili",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gforest" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#1a512f"/><stop offset="1" stop-color="#06140c"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gforest)"/><path d="M14 31 L14 27 M14 9 L7 22 H11 L6 27 H22 L17 22 H21Z" fill="#4ade80"/><path d="M27 12 L21 24 H24 L20 29 H34 L30 24 H33Z" fill="#a3e635"/><rect x="13" y="27" width="2.4" height="5" fill="#2dd4bf"/><rect x="26" y="29" width="2.4" height="4" fill="#2dd4bf"/></svg>` },
  { id: "desert", name: "Desert", desc: "Çöl, kum ve bakır",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gdesert" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#583d1c"/><stop offset="1" stop-color="#1a1208"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gdesert)"/><circle cx="27" cy="13" r="4" fill="#f2cc8f"/><path d="M3 28 C10 21, 17 21, 24 27 S 33 27, 37 24 V37 H3Z" fill="#e9a24a"/><path d="M3 32 C11 27, 20 28, 37 31 V37 H3Z" fill="#c2622d"/></svg>` },
  { id: "glacier", name: "Glacier", desc: "Buzullar, açık mavi ve beyaz",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gglacier" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#2a4f65"/><stop offset="1" stop-color="#071624"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gglacier)"/><path d="M5 31 L14 13 L19 21 L24 11 L35 31Z" fill="#7dd3fc"/><path d="M14 13 L17 19 L14 18 L11 20Z M24 11 L28 19 L24 17 L21 18Z" fill="#ffffff"/></svg>` },
  { id: "volcano", name: "Volcano", desc: "Lav kırmızısı ve siyah",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gvolcano" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#541818"/><stop offset="1" stop-color="#120505"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gvolcano)"/><path d="M5 33 L15 15 H25 L35 33Z" fill="#1c1917"/><path d="M15 15 L18 22 L20 18 L22 23 L25 15Z" fill="#ef4444"/><circle cx="17" cy="10" r="2.2" fill="#f97316"/><circle cx="23" cy="8" r="1.6" fill="#fbbf24"/></svg>` },
  { id: "tropical", name: "Tropical", desc: "Tropikal, palmiye yeşili",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gtropical" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#124f38"/><stop offset="1" stop-color="#04170f"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gtropical)"/><path d="M20 34 C20 26, 21 20, 23 15" stroke="#1f7f5c" stroke-width="2.2" fill="none" stroke-linecap="round"/><path d="M23 15 C17 9, 10 11, 8 16 C14 13, 19 14, 23 15Z M23 15 C28 8, 34 10, 35 15 C30 12, 26 13, 23 15Z M23 15 C22 9, 25 5, 29 5 C26 8, 24 11, 23 15Z" fill="#34d399"/><circle cx="29" cy="28" r="3" fill="#fde047"/></svg>` },
  { id: "thunder", name: "Thunder", desc: "Fırtına, elektrik mavisi",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gthunder" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#22395f"/><stop offset="1" stop-color="#070b1c"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gthunder)"/><path d="M22 6 L11 22 H19 L16 34 L29 16 H21Z" fill="#facc15"/><path d="M8 12 q4-3 8 0 M24 30 q4-3 8 0" stroke="#60a5fa" stroke-width="1.6" fill="none" stroke-linecap="round"/></svg>` },
  { id: "moonlight", name: "Moonlight", desc: "Ay ışığı, gümüş ve lacivert",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gmoonlight" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#424857"/><stop offset="1" stop-color="#080c1c"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gmoonlight)"/><path d="M24 9 A11 11 0 1 0 31 27 A9 9 0 1 1 24 9Z" fill="#cbd5e1"/><circle cx="12" cy="11" r="1.2" fill="#fff"/><circle cx="9" cy="20" r=".8" fill="#818cf8"/><circle cx="30" cy="10" r="1" fill="#fff"/></svg>` },
  { id: "sakura", name: "Sakura", desc: "Kiraz çiçeği, pastel pembe",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gsakura" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#5e3c4e"/><stop offset="1" stop-color="#1c0d15"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gsakura)"/><ellipse cx="20" cy="13" rx="4" ry="6" fill="#f9a8d4" transform="rotate(0 20 20)"/><ellipse cx="20" cy="13" rx="4" ry="6" fill="#f9a8d4" transform="rotate(72 20 20)"/><ellipse cx="20" cy="13" rx="4" ry="6" fill="#f9a8d4" transform="rotate(144 20 20)"/><ellipse cx="20" cy="13" rx="4" ry="6" fill="#f9a8d4" transform="rotate(216 20 20)"/><ellipse cx="20" cy="13" rx="4" ry="6" fill="#f9a8d4" transform="rotate(288 20 20)"/><circle cx="20" cy="20" r="3" fill="#c4b5fd"/></svg>` },
  { id: "autumn", name: "Autumn", desc: "Sonbahar, kehribar ve kahve",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gautumn" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#5a3807"/><stop offset="1" stop-color="#170c05"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gautumn)"/><path d="M20 7 L23 14 L30 12 L27 19 L33 22 L25 25 L26 32 L20 28 L14 32 L15 25 L7 22 L13 19 L10 12 L17 14Z" fill="#f59e0b"/><path d="M20 14 V34" stroke="#875706" stroke-width="1.6"/></svg>` },
  { id: "cyberpunk", name: "Cyberpunk", desc: "Neon pembe, elektrik mavisi",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gcyberpunk" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#561250"/><stop offset="1" stop-color="#0d0518"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gcyberpunk)"/><circle cx="20" cy="16" r="6" fill="#ff2fd1"/><rect x="3" y="21" width="34" height="16" fill="#0d0518"/><path d="M3 24H37M3 28H37M3 33H37M20 21V37M13 21L6 37M27 21L34 37" stroke="#22d3ee" stroke-width="1"/></svg>` },
  { id: "matrix", name: "Matrix", desc: "Dijital kod, fosforlu yeşil",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gmatrix" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#0c5423"/><stop offset="1" stop-color="#020a04"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gmatrix)"/><rect x="6" y="6" width="3" height="8" rx="1" fill="#22ff6a" opacity="0.55"/><rect x="12" y="11" width="3" height="15" rx="1" fill="#4ade80" opacity="0.7000000000000001"/><rect x="18" y="7" width="3" height="8" rx="1" fill="#22ff6a" opacity="0.8500000000000001"/><rect x="24" y="12" width="3" height="15" rx="1" fill="#4ade80" opacity="0.55"/><rect x="30" y="8" width="3" height="8" rx="1" fill="#22ff6a" opacity="0.7000000000000001"/></svg>` },
  { id: "hologram", name: "Hologram", desc: "İridesan mor ve camgöbeği",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="ghologram" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3a315f"/><stop offset="1" stop-color="#0b0a1c"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#ghologram)"/><defs><linearGradient id="hl" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#a78bfa"/><stop offset=".5" stop-color="#22d3ee"/><stop offset="1" stop-color="#f0abfc"/></linearGradient></defs><path d="M20 7 L33 30 H7Z" fill="url(#hl)"/><path d="M20 7 L20 30 M7 30 L26.5 19" stroke="#fff" stroke-width=".8" opacity=".6"/></svg>` },
  { id: "quantum", name: "Quantum", desc: "Kuantum, mor ve mavi",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gquantum" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#2d3061"/><stop offset="1" stop-color="#090820"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gquantum)"/><ellipse cx="20" cy="20" rx="13" ry="5" fill="none" stroke="#818cf8" stroke-width="1.8"/><ellipse cx="20" cy="20" rx="13" ry="5" fill="none" stroke="#a855f7" stroke-width="1.8" transform="rotate(60 20 20)"/><ellipse cx="20" cy="20" rx="13" ry="5" fill="none" stroke="#38bdf8" stroke-width="1.8" transform="rotate(120 20 20)"/><circle cx="20" cy="20" r="2.6" fill="#fff"/></svg>` },
  { id: "circuit", name: "Circuit", desc: "Devre kartı, yeşil ve siyah",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gcircuit" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#07412c"/><stop offset="1" stop-color="#030d07"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gcircuit)"/><path d="M8 12 H18 V20 H30 M8 28 H16 V24 H26 V30 H32" stroke="#10b981" stroke-width="2" fill="none" stroke-linecap="round"/><circle cx="8" cy="12" r="2" fill="#84cc16"/><circle cx="30" cy="20" r="2" fill="#84cc16"/><circle cx="8" cy="28" r="2" fill="#fbbf24"/><circle cx="32" cy="30" r="2" fill="#fbbf24"/></svg>` },
  { id: "neon", name: "Neon", desc: "Neon ışıklar, canlı renkler",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gneon" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#50172a"/><stop offset="1" stop-color="#0a0614"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gneon)"/><circle cx="20" cy="20" r="10" fill="none" stroke="#f43f5e" stroke-width="3"/><circle cx="20" cy="20" r="10" fill="none" stroke="#f43f5e" stroke-width="7" opacity=".25"/><path d="M15 20 H25" stroke="#22d3ee" stroke-width="2.6" stroke-linecap="round"/></svg>` },
  { id: "stealth", name: "Stealth", desc: "Mat siyah ve koyu gri",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gstealth" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#32373f"/><stop offset="1" stop-color="#08090b"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gstealth)"/><path d="M20 7 L32 12 V20 C32 27, 26 32, 20 34 C14 32, 8 27, 8 20 V12Z" fill="#1f2329" stroke="#94a3b8" stroke-width="1.4"/><path d="M14 19 L20 23 L26 19" stroke="#cbd5e1" stroke-width="1.8" fill="none" stroke-linecap="round"/></svg>` },
  { id: "digital", name: "Digital", desc: "Piksel dünyası, RGB",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gdigital" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4c191f"/><stop offset="1" stop-color="#06070f"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gdigital)"/><rect x="9" y="9" width="6" height="6" rx="1.2" fill="#ef4444"/><rect x="17" y="9" width="6" height="6" rx="1.2" fill="#22c55e"/><rect x="25" y="9" width="6" height="6" rx="1.2" fill="#3b82f6"/><rect x="9" y="17" width="6" height="6" rx="1.2" fill="#eab308"/><rect x="17" y="17" width="6" height="6" rx="1.2" fill="#ef4444"/><rect x="25" y="17" width="6" height="6" rx="1.2" fill="#3b82f6"/><rect x="9" y="25" width="6" height="6" rx="1.2" fill="#22c55e"/><rect x="17" y="25" width="6" height="6" rx="1.2" fill="#eab308"/><rect x="25" y="25" width="6" height="6" rx="1.2" fill="#ef4444"/></svg>` },
  { id: "galaxy", name: "Galaxy", desc: "Galaksi, mor ve yıldız mavisi",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="ggalaxy" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#312060"/><stop offset="1" stop-color="#0b0720"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#ggalaxy)"/><path d="M20 20 m-1 0 a1 1 0 1 1 2 0 a3 3 0 1 1 -6 0 a5.5 5.5 0 1 1 11 0 a8 8 0 1 1 -16 0 a10.5 10.5 0 1 1 21 0" fill="none" stroke="#8b5cf6" stroke-width="1.8" stroke-linecap="round"/><circle cx="20" cy="20" r="2" fill="#f0abfc"/><circle cx="31" cy="9" r="1" fill="#fff"/></svg>` },
  { id: "nebula", name: "Nebula", desc: "Bulutsu, pembe ve mor",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gnebula" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#571b44"/><stop offset="1" stop-color="#170820"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gnebula)"/><circle cx="15" cy="21" r="7" fill="#ec4899" opacity=".85"/><circle cx="24" cy="17" r="8" fill="#a855f7" opacity=".75"/><circle cx="25" cy="25" r="5" fill="#f9a8d4" opacity=".7"/><circle cx="10" cy="10" r="1" fill="#fff"/><circle cx="31" cy="30" r=".9" fill="#fff"/></svg>` },
  { id: "eclipse", name: "Eclipse", desc: "Tutulma, siyah ve altın",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="geclipse" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#503e0e"/><stop offset="1" stop-color="#070605"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#geclipse)"/><circle cx="20" cy="20" r="10" fill="#fbbf24" opacity=".35"/><circle cx="20" cy="20" r="8.5" fill="none" stroke="#fbbf24" stroke-width="2"/><circle cx="21.5" cy="19" r="8" fill="#070605"/></svg>` },
  { id: "cosmos", name: "Cosmos", desc: "Kozmos, gece mavisi",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gcosmos" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#152e5f"/><stop offset="1" stop-color="#050a1e"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gcosmos)"/><circle cx="16" cy="22" r="7" fill="#3b82f6"/><ellipse cx="16" cy="22" rx="11" ry="3" fill="none" stroke="#a5b4fc" stroke-width="1.4" transform="rotate(-18 16 22)"/><circle cx="29" cy="10" r="1.3" fill="#fff"/><circle cx="31" cy="27" r="1" fill="#22d3ee"/><circle cx="9" cy="9" r=".9" fill="#fff"/></svg>` },
  { id: "crystal", name: "Crystal", desc: "Buzlu cam ve turkuaz",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gcrystal" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#104f4c"/><stop offset="1" stop-color="#04161a"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gcrystal)"/><path d="M12 14 L20 7 L28 14 L20 34Z" fill="#2dd4bf"/><path d="M12 14 H28 M20 7 L17 14 L20 34 L23 14Z" stroke="#a5f3fc" stroke-width="1" fill="none"/><path d="M17 14 L20 34 L12 14Z" fill="#ffffff" opacity=".18"/></svg>` },
  { id: "mystic", name: "Mystic", desc: "Gizem, koyu mor ve altın",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gmystic" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3e1e5e"/><stop offset="1" stop-color="#10061c"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gmystic)"/><path d="M6 20 C11 12, 29 12, 34 20 C29 28, 11 28, 6 20Z" fill="none" stroke="#eab308" stroke-width="1.8"/><circle cx="20" cy="20" r="5" fill="#a855f7"/><path d="M20 16.5 L21 19 L23.5 20 L21 21 L20 23.5 L19 21 L16.5 20 L19 19Z" fill="#fde047"/></svg>` },
  { id: "phoenix", name: "Phoenix", desc: "Anka kuşu, ateş turuncusu",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gphoenix" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#5b3115"/><stop offset="1" stop-color="#160704"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gphoenix)"/><path d="M20 33 C14 27, 8 22, 6 12 C11 16, 14 18, 17 18 C15 13, 16 9, 20 6 C24 9, 25 13, 23 18 C26 18, 29 16, 34 12 C32 22, 26 27, 20 33Z" fill="#fb923c"/><path d="M20 30 C18 26, 18 22, 20 18 C22 22, 22 26, 20 30Z" fill="#fde047"/></svg>` },
  { id: "dragon", name: "Dragon", desc: "Ejderha, zümrüt ve kızıl",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gdragon" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#084630"/><stop offset="1" stop-color="#04140e"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gdragon)"/><path d="M6 20 C12 11, 28 11, 34 20 C28 29, 12 29, 6 20Z" fill="#10b981"/><ellipse cx="20" cy="20" rx="2.4" ry="7.5" fill="#dc2626"/><path d="M8 10 L12 14 M32 10 L28 14" stroke="#f59e0b" stroke-width="1.6" stroke-linecap="round"/></svg>` },
  { id: "titanium", name: "Titanium", desc: "Metalik gri ve gümüş",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gtitanium" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3b4046"/><stop offset="1" stop-color="#0c0e11"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gtitanium)"/><defs><linearGradient id="ti" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#f1f5f9"/><stop offset=".5" stop-color="#a8b3c1"/><stop offset="1" stop-color="#475569"/></linearGradient></defs><circle cx="20" cy="20" r="11" fill="url(#ti)"/><circle cx="20" cy="20" r="11" fill="none" stroke="#e2e8f0" stroke-width=".8"/><path d="M12 16 H28 M11 20 H29 M12 24 H28" stroke="#ffffff" stroke-width=".6" opacity=".5"/></svg>` },
  { id: "obsidian", name: "Obsidian", desc: "Volkanik cam, siyah ve antrasit",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gobsidian" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#2d2e36"/><stop offset="1" stop-color="#050507"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gobsidian)"/><path d="M14 8 L27 11 L31 24 L21 33 L10 26 L9 15Z" fill="#111114"/><path d="M14 8 L19 21 L31 24 M19 21 L10 26" stroke="#a5a9bf" stroke-width="1" fill="none"/><path d="M14 8 L27 11 L19 21Z" fill="#8b8fa3" opacity=".35"/></svg>` },
  { id: "royal", name: "Royal", desc: "Kraliyet, bordo ve altın",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="groyal" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4e341e"/><stop offset="1" stop-color="#14050a"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#groyal)"/><path d="M8 28 L9 14 L15 20 L20 10 L25 20 L31 14 L32 28Z" fill="#d4a24c"/><rect x="8" y="28" width="24" height="4" rx="1" fill="#9f7a39"/><circle cx="20" cy="22" r="2" fill="#be123c"/><circle cx="13" cy="24" r="1.4" fill="#be123c"/><circle cx="27" cy="24" r="1.4" fill="#be123c"/></svg>` },
  { id: "monochrome", name: "Monochrome", desc: "Siyah, beyaz ve gri",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gmonochrome" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4c4c4c"/><stop offset="1" stop-color="#0a0a0a"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gmonochrome)"/><circle cx="20" cy="20" r="11" fill="#f5f5f5"/><path d="M20 9 A11 11 0 0 1 20 31Z" fill="#171717"/><circle cx="20" cy="20" r="11" fill="none" stroke="#a3a3a3" stroke-width="1"/></svg>` },
  { id: "metro", name: "Metro", desc: "Metro hatları, sinyal renkleri",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gmetro" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#51400d"/><stop offset="1" stop-color="#0b0d12"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gmetro)"/><path d="M8 12 H32" stroke="#f5b700" stroke-width="3" stroke-linecap="round"/><path d="M8 20 H32" stroke="#e63946" stroke-width="3" stroke-linecap="round"/><path d="M8 28 H32" stroke="#2a9df4" stroke-width="3" stroke-linecap="round"/><circle cx="20" cy="20" r="3.4" fill="#fff" stroke="#e63946" stroke-width="1.6"/></svg>` },
  { id: "tokyo", name: "Tokyo", desc: "Gece Tokyo, neon kırmızı ve mor",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gtokyo" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#56172f"/><stop offset="1" stop-color="#0d0714"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gtokyo)"/><circle cx="20" cy="17" r="8" fill="#ff3d6e"/><path d="M8 33 V24 H12 V20 H16 V27 H20 V22 H25 V18 H29 V33Z" fill="#3f296f"/><path d="M14 26h1M22 25h1M26 22h1" stroke="#22d3ee" stroke-width="1.4"/></svg>` },
  { id: "manhattan", name: "Manhattan", desc: "Gökdelen ışıkları, altın ve lacivert",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gmanhattan" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4a3c26"/><stop offset="1" stop-color="#070b16"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gmanhattan)"/><path d="M7 33 V20 H11 V14 H14 V33Z M15 33 V10 L18 7 L21 10 V33Z M22 33 V17 H27 V33Z M28 33 V22 H33 V33Z" fill="#405c89"/><path d="M17 13h2M17 17h2M17 21h2M24 20h1M24 24h1M9 23h1" stroke="#e8b04b" stroke-width="1.2"/></svg>` },
  { id: "bauhaus", name: "Bauhaus", desc: "Ana renkler: kırmızı, sarı, mavi",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gbauhaus" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#501c1b"/><stop offset="1" stop-color="#101010"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gbauhaus)"/><rect x="7" y="7" width="12" height="12" fill="#1e63c8"/><circle cx="27" cy="13" r="6" fill="#e53935"/><path d="M7 33 L19 21 V33Z" fill="#fdd835"/><path d="M22 22 H33 V33 H22Z" fill="none" stroke="#f5f5f5" stroke-width="2"/></svg>` },
  { id: "artdeco", name: "Art Deco", desc: "Altın çizgiler ve zümrüt",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gartdeco" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#44411b"/><stop offset="1" stop-color="#06120f"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gartdeco)"/><path d="M20 6 L32 20 L20 34 L8 20Z" fill="none" stroke="#d4af37" stroke-width="1.6"/><path d="M20 11 L27 20 L20 29 L13 20Z" fill="#d4af37"/><path d="M20 6 V34 M8 20 H32" stroke="#f0d77a" stroke-width=".8"/><path d="M20 14 L24 20 L20 26 L16 20Z" fill="#14b8a6"/></svg>` },
  { id: "concrete", name: "Concrete", desc: "Brüt beton, gri ve turuncu",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gconcrete" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3b3e43"/><stop offset="1" stop-color="#121315"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gconcrete)"/><rect x="7" y="9" width="26" height="22" rx="1.5" fill="#9ca3af"/><circle cx="12" cy="14" r="1.2" fill="#565a60"/><circle cx="28" cy="14" r="1.2" fill="#565a60"/><circle cx="12" cy="26" r="1.2" fill="#565a60"/><circle cx="28" cy="26" r="1.2" fill="#565a60"/><rect x="7" y="18" width="26" height="4" fill="#f97316"/></svg>` },
  { id: "venice", name: "Venice", desc: "Venedik, kanal yeşili ve terrakota",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gvenice" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#124444"/><stop offset="1" stop-color="#07141a"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gvenice)"/><path d="M6 28 Q20 20 34 28" stroke="#2bb3a6" stroke-width="2" fill="none"/><path d="M10 26 V14 Q20 6 30 14 V26" fill="none" stroke="#d9774a" stroke-width="2.2"/><path d="M5 31 q3-2 6 0 t6 0 t6 0 t6 0 t6 0" stroke="#7cc4d8" stroke-width="1.4" fill="none"/></svg>` },
  { id: "alpine", name: "Alpine", desc: "Alp dağları, buz mavisi ve çam",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="galpine" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#2f4856"/><stop offset="1" stop-color="#061218"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#galpine)"/><path d="M4 32 L15 12 L21 22 L26 15 L36 32Z" fill="#8ec5e6"/><path d="M15 12 L18 18 L15 17 L12 19Z M26 15 L29 21 L26 20 L23 21Z" fill="#fff"/><path d="M8 32 L11 25 L14 32Z M29 32 L32 26 L35 32Z" fill="#2f8f63"/></svg>` },
  { id: "vhs", name: "VHS", desc: "Kaset bandı, magenta ve camgöbeği",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gvhs" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#551f3f"/><stop offset="1" stop-color="#0c0a14"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gvhs)"/><rect x="6" y="11" width="28" height="18" rx="2.5" fill="#1a1724"/><circle cx="14" cy="20" r="3.6" fill="none" stroke="#ff4fa3" stroke-width="2"/><circle cx="26" cy="20" r="3.6" fill="none" stroke="#28e0e8" stroke-width="2"/><path d="M6 31 H34" stroke="#ff4fa3" stroke-width="1.4"/><path d="M6 33.5 H34" stroke="#28e0e8" stroke-width="1.4"/></svg>` },
  { id: "arcade", name: "Arcade", desc: "Atari salonu, parlak sarı ve mavi",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="garcade" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#544716"/><stop offset="1" stop-color="#0a0b1f"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#garcade)"/><rect x="12" y="7" width="16" height="26" rx="3" fill="#3d5afe"/><rect x="14.5" y="10" width="11" height="8" rx="1" fill="#0a0b1f"/><circle cx="17" cy="25" r="2" fill="#ffd400"/><circle cx="23.5" cy="23.5" r="1.4" fill="#ff1744"/><circle cx="23.5" cy="27" r="1.4" fill="#00e676"/></svg>` },
  { id: "polaroid", name: "Polaroid", desc: "Anlık fotoğraf, krem ve gökkuşağı",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gpolaroid" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#583e25"/><stop offset="1" stop-color="#15130f"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gpolaroid)"/><rect x="9" y="7" width="22" height="26" rx="1.5" fill="#f7f1e3"/><rect x="11.5" y="9.5" width="17" height="15" fill="#497264"/><circle cx="24" cy="14" r="2.5" fill="#f4a259"/><path d="M11.5 24.5 L17 18 L21 22 L24 19.5 L28.5 24.5Z" fill="#5b8e7d"/></svg>` },
  { id: "cassette", name: "Cassette", desc: "Kaset, turuncu ve kahve",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gcassette" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#5a351b"/><stop offset="1" stop-color="#14100c"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gcassette)"/><rect x="6" y="11" width="28" height="18" rx="2.5" fill="#ff8a3d"/><rect x="10" y="14" width="20" height="8" rx="4" fill="#2a1f16"/><circle cx="15" cy="18" r="2.4" fill="#f6d7a7"/><circle cx="25" cy="18" r="2.4" fill="#f6d7a7"/><path d="M12 29 L14 25 H26 L28 29" fill="#b2612b"/></svg>` },
  { id: "synthwave", name: "Synthwave", desc: "Seksenler, pembe güneş ve mor ızgara",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gsynthwave" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#592057"/><stop offset="1" stop-color="#120724"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gsynthwave)"/><circle cx="20" cy="17" r="9" fill="#ff5ccd"/><path d="M11 15h18M11.5 18h17M12.5 21h15" stroke="#120724" stroke-width="1.2"/><rect x="3" y="24" width="34" height="13" fill="#120724"/><path d="M3 26H37M3 29H37M3 33H37M20 24V37M13 24L6 37M27 24L34 37" stroke="#7b5cff" stroke-width="1"/></svg>` },
  { id: "vintage", name: "Vintage", desc: "Eskitilmiş, sepya ve hardal",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gvintage" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4b3a23"/><stop offset="1" stop-color="#16110b"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gvintage)"/><circle cx="20" cy="20" r="11" fill="#c89b5a"/><circle cx="20" cy="20" r="8" fill="none" stroke="#785d36" stroke-width="1" stroke-dasharray="2 1.5"/><path d="M20 13 L21.8 18 H27 L22.8 21 L24.4 26 L20 23 L15.6 26 L17.2 21 L13 18 H18.2Z" fill="#6e5532"/></svg>` },
  { id: "pixel", name: "Pixel", desc: "8-bit oyun, yeşil ve mor",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gpixel" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#24502a"/><stop offset="1" stop-color="#0c0f14"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gpixel)"/><rect x="12" y="10" width="4" height="4" fill="#5ce65c"/><rect x="24" y="10" width="4" height="4" fill="#5ce65c"/><rect x="16" y="14" width="4" height="4" fill="#5ce65c"/><rect x="20" y="14" width="4" height="4" fill="#5ce65c"/><rect x="12" y="18" width="4" height="4" fill="#5ce65c"/><rect x="16" y="18" width="4" height="4" fill="#5ce65c"/><rect x="20" y="18" width="4" height="4" fill="#5ce65c"/><rect x="24" y="18" width="4" height="4" fill="#5ce65c"/><rect x="8" y="22" width="4" height="4" fill="#5ce65c"/><rect x="12" y="22" width="4" height="4" fill="#9d6bff"/><rect x="16" y="22" width="4" height="4" fill="#5ce65c"/><rect x="20" y="22" width="4" height="4" fill="#5ce65c"/><rect x="24" y="22" width="4" height="4" fill="#9d6bff"/><rect x="28" y="22" width="4" height="4" fill="#5ce65c"/><rect x="12" y="26" width="4" height="4" fill="#5ce65c"/><rect x="24" y="26" width="4" height="4" fill="#5ce65c"/></svg>` },
  { id: "disco", name: "Disco", desc: "Disko topu, gümüş ve pembe",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gdisco" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#553a5c"/><stop offset="1" stop-color="#120a18"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gdisco)"/><circle cx="20" cy="21" r="10" fill="#c0c7d4"/><path d="M10 16 H30" stroke="#7d818a" stroke-width=".7"/><path d="M10 20 H30" stroke="#7d818a" stroke-width=".7"/><path d="M10 24 H30" stroke="#7d818a" stroke-width=".7"/><path d="M14 12 V30" stroke="#7d818a" stroke-width=".7"/><path d="M18 12 V30" stroke="#7d818a" stroke-width=".7"/><path d="M22 12 V30" stroke="#7d818a" stroke-width=".7"/><path d="M26 12 V30" stroke="#7d818a" stroke-width=".7"/><rect x="14" y="16" width="4" height="4" fill="#f0abfc"/><rect x="22" y="20" width="4" height="4" fill="#67e8f9"/><path d="M20 5 V11" stroke="#c0c7d4" stroke-width="1.2"/></svg>` },
  { id: "carbon", name: "Carbon", desc: "Karbon fiber, siyah ve kırmızı",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gcarbon" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#541917"/><stop offset="1" stop-color="#0a0a0c"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gcarbon)"/><rect x="8" y="8" width="6" height="6" fill="#17181b"/><rect x="14" y="8" width="6" height="6" fill="#2a2c31"/><rect x="20" y="8" width="6" height="6" fill="#17181b"/><rect x="26" y="8" width="6" height="6" fill="#2a2c31"/><rect x="8" y="14" width="6" height="6" fill="#2a2c31"/><rect x="14" y="14" width="6" height="6" fill="#17181b"/><rect x="20" y="14" width="6" height="6" fill="#2a2c31"/><rect x="26" y="14" width="6" height="6" fill="#17181b"/><rect x="8" y="20" width="6" height="6" fill="#17181b"/><rect x="14" y="20" width="6" height="6" fill="#2a2c31"/><rect x="20" y="20" width="6" height="6" fill="#17181b"/><rect x="26" y="20" width="6" height="6" fill="#2a2c31"/><rect x="8" y="26" width="6" height="6" fill="#2a2c31"/><rect x="14" y="26" width="6" height="6" fill="#17181b"/><rect x="20" y="26" width="6" height="6" fill="#2a2c31"/><rect x="26" y="26" width="6" height="6" fill="#17181b"/><path d="M8 30 H32" stroke="#ff3b30" stroke-width="2.4"/></svg>` },
  { id: "copper", name: "Copper", desc: "Bakır, sıcak kızıl ve kahve",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gcopper" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4f2d1c"/><stop offset="1" stop-color="#140c08"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gcopper)"/><circle cx="20" cy="20" r="11" fill="#d97b4a"/><circle cx="20" cy="20" r="7" fill="none" stroke="#f2c6a0" stroke-width="1.4"/><circle cx="20" cy="20" r="3" fill="#8d5030"/><path d="M12 13 A11 11 0 0 1 24 9.6" stroke="#fff" stroke-width="1.2" fill="none" opacity=".5"/></svg>` },
  { id: "chrome", name: "Chrome", desc: "Krom, ayna gümüşü",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gchrome" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#494d53"/><stop offset="1" stop-color="#0d0f13"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gchrome)"/><defs><linearGradient id="chr" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffffff"/><stop offset=".48" stop-color="#d6dde7"/><stop offset=".52" stop-color="#5b6575"/><stop offset="1" stop-color="#eef2f7"/></linearGradient></defs><rect x="8" y="10" width="24" height="20" rx="10" fill="url(#chr)"/></svg>` },
  { id: "marble", name: "Marble", desc: "Mermer, beyaz ve altın damar",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gmarble" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#52514f"/><stop offset="1" stop-color="#121214"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gmarble)"/><rect x="8" y="8" width="24" height="24" rx="4" fill="#e9e4da"/><path d="M8 15 C14 13, 16 20, 22 17 S 30 22, 32 19 M12 32 C14 26, 20 27, 23 23 S 30 26, 32 24" stroke="#c5a46d" stroke-width="1.1" fill="none"/><path d="M8 25 C12 23, 15 26, 18 24" stroke="#b9b4ab" stroke-width=".7" fill="none"/></svg>` },
  { id: "velvet", name: "Velvet", desc: "Kadife, şarap kırmızısı",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gvelvet" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4a0b24"/><stop offset="1" stop-color="#16060c"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gvelvet)"/><path d="M7 8 C9 18, 9 26, 7 33 H17 C15 24, 15 16, 17 8Z M33 8 C31 18, 31 26, 33 33 H23 C25 24, 25 16, 23 8Z" fill="#c2185b"/><path d="M7 8 H33" stroke="#f48fb1" stroke-width="2.4"/></svg>` },
  { id: "ceramic", name: "Ceramic", desc: "Seramik, çini mavisi ve krem",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gceramic" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#183256"/><stop offset="1" stop-color="#0a1220"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gceramic)"/><path d="M14 9 H26 L25 13 C31 16, 31 30, 20 32 C9 30, 9 16, 15 13Z" fill="#e9dcc3"/><path d="M12 21 C16 18, 24 18, 28 21 M13 25 C17 23, 23 23, 27 25" stroke="#3a7bd5" stroke-width="1.6" fill="none"/><circle cx="20" cy="15.5" r="1.4" fill="#3a7bd5"/></svg>` },
  { id: "amber", name: "Amber", desc: "Kehribar, bal sarısı",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gamber" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#5a3f02"/><stop offset="1" stop-color="#140d03"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gamber)"/><path d="M20 7 L30 13 V27 L20 33 L10 27 V13Z" fill="#ffb300"/><path d="M20 7 L30 13 L20 19 L10 13Z" fill="#ffd54f" opacity=".8"/><circle cx="17" cy="24" r="1.4" fill="#805a00"/></svg>` },
  { id: "pearl", name: "Pearl", desc: "İnci, sedef ve pastel",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gpearl" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#525059"/><stop offset="1" stop-color="#111218"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gpearl)"/><circle cx="20" cy="20" r="10" fill="#e8e0f0"/><circle cx="17" cy="17" r="4" fill="#fff" opacity=".75"/><circle cx="23" cy="24" r="5" fill="#a7c7e7" opacity=".35"/><circle cx="25" cy="16" r="3" fill="#f6c6d8" opacity=".35"/></svg>` },
  { id: "vinyl", name: "Vinyl", desc: "Plak, siyah ve etiket kırmızısı",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gvinyl" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4c1918"/><stop offset="1" stop-color="#0b0b0c"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gvinyl)"/><circle cx="20" cy="20" r="12" fill="#111"/><circle cx="20" cy="20" r="9" fill="none" stroke="#2c2c2c" stroke-width=".8"/><circle cx="20" cy="20" r="6.5" fill="none" stroke="#2c2c2c" stroke-width=".8"/><circle cx="20" cy="20" r="4.4" fill="#e53935"/><circle cx="20" cy="20" r="1" fill="#111"/></svg>` },
  { id: "jazz", name: "Jazz", desc: "Caz kulübü, pirinç ve gece mavisi",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gjazz" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#483a26"/><stop offset="1" stop-color="#0a0d1a"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gjazz)"/><path d="M12 28 C9 28, 8 25, 10 23 L22 11 L26 9 L28 11 L26 15 L14 27 C13 28, 12.5 28, 12 28Z" fill="#d9a441"/><circle cx="11" cy="27" r="4" fill="#d9a441"/><path d="M27 22 V30 M27 22 L32 20 V28" stroke="#6f8fe0" stroke-width="1.6" fill="none"/><circle cx="25.5" cy="30" r="1.8" fill="#6f8fe0"/><circle cx="30.5" cy="28" r="1.8" fill="#6f8fe0"/></svg>` },
  { id: "blues", name: "Blues", desc: "Blues, derin mavi ve gece",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gblues" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#162e5f"/><stop offset="1" stop-color="#050b1a"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gblues)"/><path d="M5 20 q3.75-8 7.5 0 t7.5 0 t7.5 0 t7.5 0" stroke="#3d7eff" stroke-width="2.2" fill="none" stroke-linecap="round"/><path d="M5 27 q3.75-5 7.5 0 t7.5 0 t7.5 0 t7.5 0" stroke="#1d4ed8" stroke-width="1.6" fill="none" stroke-linecap="round"/><circle cx="29" cy="11" r="3" fill="#93c5fd"/></svg>` },
  { id: "opera", name: "Opera", desc: "Opera, kırmızı perde ve altın",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gopera" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#49080e"/><stop offset="1" stop-color="#160406"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gopera)"/><path d="M5 6 H35 V10 C30 12, 25 12, 20 10 C15 12, 10 12, 5 10Z" fill="#c1121f"/><path d="M5 10 C9 20, 9 28, 6 34 H14 C15 25, 13 16, 9 10Z M35 10 C31 20, 31 28, 34 34 H26 C25 25, 27 16, 31 10Z" fill="#c1121f"/><path d="M5 6 H35" stroke="#e0b45c" stroke-width="2"/><path d="M15 34 H25" stroke="#e0b45c" stroke-width="2"/></svg>` },
  { id: "electric", name: "Electric", desc: "Elektrik, şimşek sarısı ve mavi",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gelectric" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#054c5a"/><stop offset="1" stop-color="#070a14"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gelectric)"/><path d="M23 5 L11 22 H19 L16 35 L30 16 H21Z" fill="#ffea00"/><circle cx="20" cy="20" r="13" fill="none" stroke="#00e5ff" stroke-width="1.4" opacity=".7"/></svg>` },
  { id: "rhythm", name: "Rhythm", desc: "Ritim, ekolayzer renkleri",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="grhythm" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#2d1d59"/><stop offset="1" stop-color="#0b0912"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#grhythm)"/><rect x="8" y="22" width="3.4" height="10" rx="1.2" fill="#7c4dff"/><rect x="13" y="14" width="3.4" height="18" rx="1.2" fill="#00e676"/><rect x="18" y="8" width="3.4" height="24" rx="1.2" fill="#ff4081"/><rect x="23" y="18" width="3.4" height="14" rx="1.2" fill="#ffc400"/><rect x="28" y="12" width="3.4" height="20" rx="1.2" fill="#7c4dff"/></svg>` },
  { id: "samurai", name: "Samurai", desc: "Samuray, kızıl ve siyah lake",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gsamurai" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4a1011"/><stop offset="1" stop-color="#0e0607"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gsamurai)"/><circle cx="20" cy="20" r="11" fill="#d62828"/><path d="M8 30 L32 10" stroke="#f1e3c6" stroke-width="2" stroke-linecap="round"/><path d="M11 27.5 L14 30.5" stroke="#c9a86a" stroke-width="3" stroke-linecap="round"/></svg>` },
  { id: "steampunk", name: "Steampunk", desc: "Buhar, pirinç ve bakır dişliler",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gsteampunk" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#493517"/><stop offset="1" stop-color="#120d08"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gsteampunk)"/><circle cx="16" cy="22" r="8" fill="none" stroke="#c8913a" stroke-width="3" stroke-dasharray="3 2.2"/><circle cx="16" cy="22" r="4" fill="#c8913a"/><circle cx="27" cy="13" r="5" fill="none" stroke="#a0623a" stroke-width="2.4" stroke-dasharray="2.2 1.6"/><circle cx="27" cy="13" r="2" fill="#e3c07a"/></svg>` },
  { id: "noir", name: "Noir", desc: "Kara film, siyah beyaz ve kırmızı",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gnoir" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4b4b4c"/><stop offset="1" stop-color="#08080a"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gnoir)"/><path d="M8 22 H32 L29 18 H11Z" fill="#e6e6e6"/><path d="M13 18 C13 12, 27 12, 27 18Z" fill="#e6e6e6"/><path d="M13 17 H27" stroke="#b00020" stroke-width="1.8"/><path d="M6 30 H34" stroke="#9e9e9e" stroke-width="1" opacity=".6"/></svg>` },
  { id: "casino", name: "Casino", desc: "Kumarhane, çuha yeşili ve altın",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gcasino" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#0b4622"/><stop offset="1" stop-color="#03140c"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gcasino)"/><rect x="8" y="9" width="15" height="21" rx="2" fill="#fff" transform="rotate(-10 15 20)"/><rect x="17" y="10" width="15" height="21" rx="2" fill="#fff" transform="rotate(10 25 20)"/><path d="M25 15 C23 12, 20 15, 25 20 C30 15, 27 12, 25 15Z" fill="#e53935" transform="rotate(10 25 20)"/><circle cx="12" cy="29" r="4" fill="#f5c542" stroke="#ac8a2e" stroke-width="1" stroke-dasharray="1.6 1"/></svg>` },
  { id: "lunar", name: "Lunar", desc: "Ay yüzeyi, gri ve soğuk mavi",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="glunar" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#43474e"/><stop offset="1" stop-color="#0a0c11"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#glunar)"/><circle cx="20" cy="20" r="11" fill="#c9d1dc"/><circle cx="16" cy="16" r="2.6" fill="#979da5"/><circle cx="24" cy="23" r="3.4" fill="#979da5"/><circle cx="16" cy="25" r="1.4" fill="#979da5"/><circle cx="25" cy="14" r="1.2" fill="#979da5"/></svg>` },
  { id: "safari", name: "Safari", desc: "Savan, haki ve gün batımı",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gsafari" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4e3c18"/><stop offset="1" stop-color="#13110a"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gsafari)"/><circle cx="25" cy="16" r="6" fill="#c0582c"/><path d="M3 30 H37" stroke="#56721c" stroke-width="2"/><path d="M11 30 V22 M11 22 C6 22, 5 19, 8 18 C10 15, 15 15, 16 18 C18 19, 16 22, 11 22Z" fill="#6b8e23" stroke="#465c17" stroke-width="1.6"/></svg>` },
  { id: "royalty", name: "Royalty", desc: "Saray, mor kadife ve altın",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="groyalty" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#31185f"/><stop offset="1" stop-color="#100820"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#groyalty)"/><path d="M8 27 L9 14 L15 19 L20 9 L25 19 L31 14 L32 27Z" fill="#e2b34c"/><rect x="8" y="27" width="24" height="4" rx="1" fill="#aa8639"/><circle cx="20" cy="21" r="2.2" fill="#7e3ff2"/><circle cx="13" cy="23" r="1.4" fill="#b794f6"/><circle cx="27" cy="23" r="1.4" fill="#b794f6"/></svg>` },
  { id: "alchemy", name: "Alchemy", desc: "Simya, zümrüt iksir ve altın",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="galchemy" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#13473d"/><stop offset="1" stop-color="#071210"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#galchemy)"/><path d="M17 7 H23 M18 7 V16 L10 30 C9 32, 10 33, 12 33 H28 C30 33, 31 32, 30 30 L22 16 V7" fill="none" stroke="#d4a017" stroke-width="1.6"/><path d="M13.5 25 H26.5 L29 30 C29.5 31.2, 29 32, 28 32 H12 C11 32, 10.5 31.2, 11 30Z" fill="#2ec4a6"/><circle cx="18" cy="21" r="1.2" fill="#7ee0c8"/><circle cx="22" cy="18" r=".9" fill="#7ee0c8"/></svg>` },
  { id: "cobalt", name: "Cobalt", desc: "Kobalt mavisi, derin ve parlak",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gcobalt" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#0c2362"/><stop offset="1" stop-color="#040a1f"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gcobalt)"/><path d="M20 6 L32 13 V27 L20 34 L8 27 V13Z" fill="#1f5eff"/><path d="M20 6 L32 13 L20 20 L8 13Z" fill="#00b8ff" opacity=".7"/><path d="M20 20 V34" stroke="#7aa2ff" stroke-width="1"/></svg>` },
  { id: "mirage", name: "Mirage", desc: "Serap, kum pembesi ve turkuaz",
    svg: `<svg viewBox="0 0 40 40"><defs><linearGradient id="gmirage" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#573d3a"/><stop offset="1" stop-color="#16100f"/></linearGradient></defs><rect x="3" y="3" width="34" height="34" rx="9" fill="url(#gmirage)"/><circle cx="20" cy="15" r="6" fill="#f0a6a0"/><path d="M3 24 C10 20, 16 22, 22 24 S 32 25, 37 23 V37 H3Z" fill="#f6d49b"/><path d="M8 29 q3-1.6 6 0 t6 0 M22 32 q3-1.6 6 0 t6 0" stroke="#4fd1c5" stroke-width="1.4" fill="none"/></svg>` },
];

function drawStyles(current) {
  const box = $("lStyle");
  box.innerHTML = STYLES.map((t) => `<button type="button" class="stylecard ${t.id === current ? "on" : ""}" data-v="${t.id}">
    <span class="si">${t.svg}</span><b>${t.name}</b><small>${t.desc}</small></button>`).join("");
  box.querySelectorAll("button").forEach((b) => (b.onclick = () => setLook("style", b.dataset.v, true)));
}


/** The settings page in the chosen style, at once (its stylesheet comes from the PC). */
function applyStyle(style) {
  $("themeCss").href = "theme.css?s=" + encodeURIComponent(style) + "&t=" + Date.now();
}

const BG_COLORS = ["#0B0E13", "#000000", "#0A1230", "#101820", "#1A1026", "#0F1A14", "#1C1410", "#EEF1F6", "#F5F0E8"];

function loadFontPreview(family) {
  if (!family) { $("lFontPrev").style.fontFamily = ""; document.body.style.fontFamily = ""; return; }
  const id = "gf-" + family.replace(/\s+/g, "-");
  if (!document.getElementById(id)) {
    const link = document.createElement("link");
    link.id = id;
    link.rel = "stylesheet";
    link.href = `https://fonts.googleapis.com/css2?family=${encodeURIComponent(family).replace(/%20/g, "+")}:wght@400;700&display=swap&subset=latin-ext`;
    document.head.appendChild(link);
  }
  $("lFontPrev").style.fontFamily = `"${family}", system-ui, sans-serif`;
  document.body.style.fontFamily = `"${family}", system-ui, sans-serif`; // the settings page uses it too
}

function drawWallpaper() {
  const prev = $("lWallPrev");
  if (look.cfg.wallpaper && look.wallpaperId) {
    prev.innerHTML = `<img alt="" src="/api/wallpaper?v=${look.wallpaperId}">`;
    $("lWallDel").hidden = false;
  } else {
    prev.innerHTML = `<span class="muted">Duvar kağıdı yok</span>`;
    $("lWallDel").hidden = true;
  }
}

function drawLook() {
  const c = look.cfg;
  if (!c) return;
  drawStyles(c.style);
  // glass is the Classic style's own choice (the other styles are glass already); the accent too
  const classic = !c.style || c.style === "classic";
  seg($("lCards"), classic ? [["rounded", "Yuvarlak"], ["glass", "Cam"], ["flat", "Düz"]] : [["rounded", "Yuvarlak"], ["flat", "Düz"]],
    !classic && c.cards === "glass" ? "rounded" : c.cards, (v) => setLook("cards", v));
  $("accentBlock").hidden = !classic;
  $("accentNote").hidden = classic;
  seg($("lTheme"), [["dark", "Koyu"], ["light", "Açık"], ["auto", "Otomatik"]], c.theme, (v) => setLook("theme", v));
  $("lAutoBox").hidden = c.theme !== "auto";
  seg($("lAuto"), [["time", "Saate göre"], ["sun", "Gün doğumu / batımı"]], c.auto, (v) => setLook("auto", v));
  $("lTimes").hidden = c.auto !== "time";
  $("lSunNote").hidden = c.auto !== "sun";
  if (document.activeElement !== $("lLight")) $("lLight").value = c.lightFrom;
  if (document.activeElement !== $("lDark")) $("lDark").value = c.darkFrom;
  $("lWallAccent").checked = c.wallpaperAccent;
  $("lWallAccent").disabled = !c.wallpaper;

  const bg = $("lBg");
  const custom = c.background && !BG_COLORS.includes(c.background);
  bg.innerHTML = `<button type="button" class="cdot ${c.background ? "" : "on"}" data-val="" title="Temanın rengi"></button>`
    + BG_COLORS.map((x) => `<button type="button" class="cdot ${c.background === x ? "on" : ""}" data-val="${x}" title="${x}" style="background:${x}"></button>`).join("")
    + `<label class="cdot pick ${custom ? "on" : ""}" title="Başka bir renk" style="${custom ? `background:${c.background}` : ""}"><input type="color" value="${custom ? c.background : "#202836"}"></label>`;
  bg.querySelectorAll("button").forEach((b) => (b.onclick = () => setLook("background", b.dataset.val)));
  bg.querySelector("input").onchange = (e) => setLook("background", e.target.value.toUpperCase());

  const font = $("lFont");
  if (!font.options.length) {
    font.innerHTML = `<option value="">Tabletin kendi yazı tipi</option>` + look.fonts.map((f) => `<option>${esc(f)}</option>`).join("");
    font.onchange = () => setLook("font", font.value);
  }
  font.value = c.font;
  loadFontPreview(c.font);

  $("lDim").value = c.dim; $("lDimV").textContent = `%${c.dim}`;
  $("lBlur").value = c.blur; $("lBlurV").textContent = c.blur ? String(c.blur) : "yok";
  $("lCard").value = c.cardOpacity; $("lCardV").textContent = `%${c.cardOpacity}`;
  for (const id of ["lDim", "lBlur"]) $(id).disabled = !c.wallpaper;

  // Tablet
  $("tHaptics").checked = c.haptics;
  $("tSwipe").checked = c.swipe;
  seg($("tCycle"), [["0", "Kapalı"], ["15", "15 sn"], ["30", "30 sn"], ["60", "1 dk"], ["300", "5 dk"]], String(c.cycle || 0), (v) => setLook("cycle", Number(v)));
  seg($("tGap"), [["s", "Dar"], ["", "Normal"], ["l", "Geniş"]], c.gap, (v) => setLook("gap", v));
  seg($("tMenu"), [["left", "Solda"], ["right", "Sağda"], ["top", "Üstte"], ["bottom", "Altta"], ["hidden", "Gizli"]], c.menu, (v) => setLook("menu", v));
  seg($("tTabs"), [["both", "İkon ve ad"], ["icon", "Sadece ikon"]], c.tabs, (v) => setLook("tabs", v));
  $("tName").checked = c.showName;
  $("tLatency").checked = c.showLatency;
  $("tBattery").checked = c.showBattery;
  $("tNight").checked = c.nightDim;
  if (document.activeElement !== $("tNightFrom")) $("tNightFrom").value = c.nightFrom;
  if (document.activeElement !== $("tNightTo")) $("tNightTo").value = c.nightTo;
  $("tNightLevel").value = c.nightLevel; $("tNightV").textContent = `%${c.nightLevel}`;
  for (const id of ["tNightFrom", "tNightTo", "tNightLevel"]) $(id).disabled = !c.nightDim;
  $("tNightDark").checked = c.nightDark;
  // Masa Başı
  $("dOn").checked = c.deskOn;
  seg($("dDim"), [["1", "1 dk"], ["2", "2 dk"], ["5", "5 dk"], ["10", "10 dk"]], String(c.deskDim), (v) => setLook("deskDim", Number(v)));
  seg($("dClock"), [["3", "3 dk"], ["5", "5 dk"], ["10", "10 dk"], ["30", "30 dk"]], String(c.deskClock), (v) => setLook("deskClock", Number(v)));
  $("dLevel").value = c.deskLevel; $("dLevelV").textContent = `%${c.deskLevel}`;
  for (const id of ["dDim", "dClock"]) $(id).classList.toggle("off", !c.deskOn);
  for (const id of ["dLevel", "dFull", "dWelcome"]) $(id).disabled = !c.deskOn;
  $("dFull").checked = c.deskFullscreen;
  $("dWelcome").checked = c.deskWelcome;
  // Ekran Koruma
  $("tShift").checked = c.shift;
  seg($("tShiftMin"), [["1", "1 dk"], ["3", "3 dk"], ["5", "5 dk"], ["10", "10 dk"]], String(c.shiftMinutes || 3), (v) => setLook("shiftMinutes", Number(v)));
  $("tShiftMin").classList.toggle("off", !c.shift);
  seg($("tBright"), [["off", "Kapalı"], ["time", "Saate Göre"], ["sensor", "Işık Sensörü"]], c.autoBright || "off", (v) => setLook("autoBright", v));
  $("tRefresh").checked = c.refresh;
  if (document.activeElement !== $("tRefreshAt")) $("tRefreshAt").value = c.refreshAt;
  $("tRefreshAt").disabled = !c.refresh;
}

const bindCheck = (id, key) => ($(id).onchange = () => setLook(key, $(id).checked, true));
const bindTime = (id, key) => ($(id).onchange = () => { if ($(id).value) setLook(key, $(id).value, true); });
const bindRange = (id, key, label, fmt) => {
  $(id).oninput = () => { look.cfg[key] = Number($(id).value); $(label).textContent = fmt(look.cfg[key]); saveLook(); };
};
bindCheck("lWallAccent", "wallpaperAccent");
bindTime("lLight", "lightFrom");
bindTime("lDark", "darkFrom");
bindRange("lDim", "dim", "lDimV", (v) => `%${v}`);
bindRange("lBlur", "blur", "lBlurV", (v) => (v ? String(v) : "yok"));
bindRange("lCard", "cardOpacity", "lCardV", (v) => `%${v}`);
bindCheck("tHaptics", "haptics");
bindCheck("tSwipe", "swipe");
bindCheck("tName", "showName");
bindCheck("tLatency", "showLatency");
bindCheck("tBattery", "showBattery");
bindCheck("tNight", "nightDim");
bindTime("tNightFrom", "nightFrom");
bindTime("tNightTo", "nightTo");
bindRange("tNightLevel", "nightLevel", "tNightV", (v) => `%${v}`);
bindCheck("tNightDark", "nightDark");
bindCheck("tShift", "shift");
bindCheck("dOn", "deskOn");
bindCheck("dFull", "deskFullscreen");
bindCheck("dWelcome", "deskWelcome");
bindRange("dLevel", "deskLevel", "dLevelV", (v) => `%${v}`);
bindCheck("tRefresh", "refresh");
bindTime("tRefreshAt", "refreshAt");

$("lWallFile").onchange = async () => {
  const f = $("lWallFile").files[0];
  $("lWallFile").value = "";
  if (!f) return;
  if (f.size > 30e6) { toast("Resim çok büyük (en fazla 30 MB)"); return; }
  toast("Duvar kağıdı yükleniyor…");
  const res = await fetch("/api/wallpaper", { method: "POST", headers: { "X-RD": "1", "Content-Type": f.type || "application/octet-stream" }, body: f });
  const r = await res.json().catch(() => ({ ok: false }));
  if (!r.ok) { toast("Bu resim açılamadı"); return; }
  if (r.accent) setAccent(r.accent);
  await loadLook();
  toast("Duvar kağıdı tablete gönderildi ✓");
};
$("lWallDel").onclick = async () => {
  await api("/api/wallpaper", { method: "DELETE" });
  await loadLook();
};

// ------------------------------------------------------------------ Yedekleme

$("bImport").onchange = async () => {
  const f = $("bImport").files[0];
  $("bImport").value = "";
  if (!f) return;
  let data;
  try { data = JSON.parse(await f.text()); } catch { toast("Bu dosya okunamadı"); return; }
  if (!(await uiConfirm("Yedek yüklensin mi?", "Şu anki kısayollar, sayfalar ve görünüm dosyadakilerle değişecek.", { ok: "Yükle", icon: "upload" }))) return;
  const r = await api("/api/import", { method: "POST", body: data }).catch(() => ({ ok: false }));
  if (!r.ok) { toast("Bu dosya bir Revive Deck yedeği değil"); return; }
  toast("Ayarlar içe aktarıldı ✓");
  setTimeout(() => location.reload(), 600);
};
$("bResetLook").onclick = async () => {
  if (!(await uiConfirm("Görünüm sıfırlansın mı?", "Tema, renkler, duvar kağıdı ve yazı tipi ilk hâline döner.", { ok: "Sıfırla", danger: true, icon: "restart_alt" }))) return;
  look.cfg = { style: "classic", cards: "rounded", menu: "left", theme: "dark", auto: "time", lightFrom: "07:00", darkFrom: "19:00", background: "", wallpaper: look.cfg.wallpaper, dim: 35, blur: 4,
    wallpaperAccent: false, cardOpacity: 88, font: "", haptics: true, swipe: true, cycle: 0, gap: "", tabs: "both", showName: true, showLatency: true,
    showBattery: true, showVersion: true, nightDim: false, nightLevel: 20, nightFrom: "23:00", nightTo: "07:00",
    shift: true, shiftMinutes: 3, autoBright: "off", refresh: false, refreshAt: "03:00", nightDark: false,
    deskOn: true, deskDim: 2, deskClock: 5, deskLevel: 15, deskFullscreen: true, deskWelcome: true };
  drawLook();
  saveLook(true);
};


// ------------------------------------------------------------------ start

async function loadLook() {
  const r = await api("/api/look");
  look.cfg = r.look;
  look.fonts = r.fonts;
  look.wallpaperId = r.wallpaperId;
  look.styleShown = r.look.style;
  drawLook();
  drawWallpaper();
}
loadLook().catch(() => {});

// sliders: the filled part follows the knob
function paintRange(r) { const min = +r.min || 0, max = +r.max || 100; r.style.setProperty("--p", ((r.value - min) / (max - min)) * 100 + "%"); }
document.addEventListener("input", (e) => { if (e.target.matches && e.target.matches("input[type=range]")) paintRange(e.target); });
setInterval(() => document.querySelectorAll("input[type=range]").forEach(paintRange), 1000);

// ------------------------------------------------------------------ usage report

const UCOL = ["#4F8CFF", "#B36BFF", "#3DD6A3", "#FFB020", "#8A94A6"];
let usage = null;
const hm = (s) => (s >= 3600 ? `${Math.floor(s / 3600)} sa ${Math.floor((s % 3600) / 60)} dk` : `${Math.floor(s / 60)} dk`);

async function usageLoad() {
  try { usage = await api("/api/usage"); } catch { return; }
  usageDraw();
}

function usageSave() {
  const cats = Object.assign({}, usage.categories, usage.catsSet || {});
  const ex = usage.apps.filter((a) => a.excluded).map((a) => a.key);
  return api("/api/usage", { method: "PUT", body: {
    enabled: usage.enabled, categories: cats, exclude: ex, goals: usage.goals,
    summaryDay: +$("uSumDay").value, summaryHour: +$("uSumHour").value,
  } }).then((u) => { usage = u; usageDraw(); });
}

function usageDraw() {
  const u = usage;
  $("uOn").checked = $("uOnW").checked = u.enabled;
  const max = Math.max(3600, ...u.days.map((d) => d.cats.reduce((a, b) => a + b, 0)));
  $("uBars").innerHTML = u.days.map((d) => {
    const tot = d.cats.reduce((a, b) => a + b, 0);
    const day = new Date(d.date + "T12:00").toLocaleDateString("tr-TR", { weekday: "short" });
    const parts = d.cats.map((s, i) => s ? `<span style="height:${(s / max) * 100}%;background:${UCOL[i]}" title="${u.cats[i]}: ${hm(s)}"></span>` : "").join("");
    return `<div class="ubar"><div class="stack">${parts}</div><b>${tot ? hm(tot) : "–"}</b><span class="lbl">${day}${d.focus ? " · " + d.focus : ""}</span></div>`;
  }).join("");
  $("uLegend").innerHTML = u.cats.map((c, i) => `<span><i style="background:${UCOL[i]}"></i>${c}</span>`).join("") + `<span>· sayı: odak puanı</span>`;
  $("uNoApps").hidden = u.apps.length > 0;
  $("uApps").innerHTML = u.apps.map((a, i) => `<div class="uapp ${a.excluded ? "off" : ""}"><span class="uname">${esc(a.name)} <span class="muted">${esc(a.key)}</span></span>
    <span class="utime">${hm(a.s)}</span>
    <select data-i="${i}" class="ucat">${u.cats.map((c) => `<option ${c === a.cat ? "selected" : ""}>${c}</option>`).join("")}</select>
    <label class="check"><input type="checkbox" data-i="${i}" class="uex" ${a.excluded ? "checked" : ""}> Hariç</label></div>`).join("");
  document.querySelectorAll(".ucat").forEach((el) => (el.onchange = () => {
    const a = u.apps[+el.dataset.i];
    a.cat = el.value;
    (u.catsSet = u.catsSet || {})[a.key] = el.value;
    usageSave();
  }));
  document.querySelectorAll(".uex").forEach((el) => (el.onchange = () => { u.apps[+el.dataset.i].excluded = el.checked; usageSave(); }));
  const targets = u.cats.map((c) => [c, c]).concat(u.apps.filter((a) => !a.excluded).map((a) => [a.key, a.name]));
  $("uGoals").innerHTML = u.goals.map((g, i) => `<div class="ugoal">
    <select data-i="${i}" class="gt">${targets.map(([v, n]) => `<option value="${esc(v)}" ${v === g.target ? "selected" : ""}>${esc(n)}</option>`).join("")}</select>
    <select data-i="${i}" class="gm">${[...new Set([15, 30, 45, 60, 90, 120, 180, 240, 300, 360, 480, g.minutes])].sort((a, b) => a - b).map((m) => `<option value="${m}" ${m === g.minutes ? "selected" : ""}>${m < 60 ? m + " dk" : m % 60 ? Math.floor(m / 60) + " sa " + (m % 60) + " dk" : m / 60 + " sa"}</option>`).join("")}</select>
    <button class="btn ghost" data-i="${i}" title="Sil">✕</button></div>`).join("");
  document.querySelectorAll("#uGoals .gt").forEach((el) => (el.onchange = () => { u.goals[+el.dataset.i].target = el.value; usageSave(); }));
  document.querySelectorAll("#uGoals .gm").forEach((el) => (el.onchange = () => { u.goals[+el.dataset.i].minutes = +el.value; usageSave(); }));
  document.querySelectorAll("#uGoals button").forEach((el) => (el.onclick = () => { u.goals.splice(+el.dataset.i, 1); usageSave(); }));
  $("uSumDay").value = String(u.summaryDay);
  $("uSumHour").value = String(u.summaryHour);
}

$("uSumHour").innerHTML = Array.from({ length: 24 }, (_, h) => `<option value="${h}">${String(h).padStart(2, "0")}:00</option>`).join("");
$("uOn").onchange = () => { usage.enabled = $("uOn").checked; usageSave(); };
$("uOnW").onchange = async () => {
  if (!usage) usage = await api("/api/usage");
  usage.enabled = $("uOnW").checked;
  usageSave();
};
api("/api/usage").then((u) => { usage = usage || u; $("uOnW").checked = u.enabled; }).catch(() => {});
$("uAddGoal").onclick = () => { usage.goals.push({ target: "Oyun", minutes: 180 }); usageSave(); };
$("uSumDay").onchange = $("uSumHour").onchange = () => usageSave();
$("uSumNow").onclick = () => api("/api/usage/summary", { method: "POST" }).then(() => toast("Özet kartı tablete gönderildi"));
$("uClear").onclick = () => {
  if (!confirm("Tüm kullanım kayıtları silinsin mi? Bu geri alınamaz.")) return;
  api("/api/usage/clear", { method: "POST" }).then(usageLoad);
};
document.querySelector('#stabs button[data-s="usage"]').addEventListener("click", usageLoad);
if (document.querySelector('.spane[data-pane="usage"]') && !document.querySelector('.spane[data-pane="usage"]').hidden) usageLoad();
setInterval(() => { if (!document.querySelector('.spane[data-pane="usage"]').hidden && document.activeElement?.tagName !== "SELECT") usageLoad(); }, 60000);

// ------------------------------------------------------------------ work mode

let work = null, workOpen = null;
const KEYCODE = { Enter: "enter", Escape: "esc", Tab: "tab", Space: "space", Backspace: "backspace", Delete: "delete", Insert: "insert",
  Home: "home", End: "end", PageUp: "pgup", PageDown: "pgdn", ArrowUp: "up", ArrowDown: "down", ArrowLeft: "left", ArrowRight: "right",
  Minus: "-", Equal: "=", BracketLeft: "[", BracketRight: "]", Backslash: "\\", Semicolon: ";", Quote: "'", Comma: "comma",
  Period: ".", Slash: "/", Backquote: "`" };

/** A key press as the PC writes it: "ctrl+shift+z". */
function comboOf(e) {
  let k = KEYCODE[e.code];
  if (!k && /^Key[A-Z]$/.test(e.code)) k = e.code.slice(3).toLowerCase();
  if (!k && /^Digit\d$/.test(e.code)) k = e.code.slice(5);
  if (!k && /^F\d{1,2}$/.test(e.code)) k = e.code.toLowerCase();
  if (!k && /^Numpad\d$/.test(e.code)) k = "num" + e.code.slice(6);
  if (!k) return null;
  return [e.ctrlKey && "ctrl", e.shiftKey && "shift", e.altKey && "alt", e.metaKey && "win", k].filter(Boolean).join("+");
}

async function workLoad() {
  try { work = await api("/api/workmode"); } catch { return; }
  workDraw();
}

function workDraw() {
  $("wmOn").checked = work.enabled;
  $("wmBar").checked = work.bar;
  $("wmBrowsers").checked = work.browsers;
  $("wmNever").innerHTML = work.never.length ? `<span class="muted">Hiç gösterilmeyenler (dokununca geri gelir):</span>` + work.never.map((n) => `<span class="chip" data-n="${esc(n)}">${esc(n)} ✕</span>`).join("") : "";
  document.querySelectorAll("#wmNever .chip").forEach((c) => (c.onclick = () => api("/api/workmode", { method: "PUT", body: { never: work.never.filter((x) => x !== c.dataset.n) } }).then(workLoad)));
  let html = "", group = null;
  for (const p of work.packs) {
    const g = p.group || "Benim Paketlerim";
    if (g !== group) { html += `<div class="wmgroup">${esc(g)}</div>`; group = g; }
    const open = workOpen === p.id;
    html += `<div class="wmpack" data-id="${esc(p.id)}"><div class="wmhead">
      <label class="check"><input type="checkbox" class="wmon" ${p.on ? "checked" : ""}></label>
      <div class="grow"><b>${esc(p.name)}</b> <span class="muted">${esc(p.procs.join(", "))} · ${p.keys.length} kısayol${p.changed ? " · değiştirildi" : ""}</span></div>
      ${p.changed ? `<button class="btn ghost wmreset">Varsayılana Dön</button>` : ""}${!p.builtin ? `<button class="btn ghost wmdel">Sil</button>` : ""}
      <button class="btn ghost wmedit">${open ? "Kapat" : "Düzenle"}</button></div>`;
    if (open) {
      html += `<label>Programlar (süreç adları, virgülle)<input class="wmprocs" value="${esc(p.procs.join(", "))}"></label><div class="wmkeys">`
        + p.keys.map((k, i) => `<div class="wmkey" data-i="${i}"><input class="kn" value="${esc(k.name)}" maxlength="30">
          <input class="rec" value="${esc(k.combo)}" readonly title="Tıkla ve tuşlara bas"><input class="ki" value="${esc(k.icon)}" placeholder="ikon adı">
          <button class="btn ghost kup" title="Yukarı">↑</button><button class="btn ghost kdown" title="Aşağı">↓</button><button class="btn ghost kdel" title="Çıkar">✕</button></div>`).join("")
        + `</div><div class="row"><button class="btn ghost wmadd"><span class="vi" data-icon="add"></span>Kısayol Ekle</button><span class="grow"></span><button class="btn accent wmsave">Kaydet</button></div>
        <p class="muted">Tuş kutusuna tıkla ve kısayola bas. İkon adları Material Symbols'tan (ör. undo, brush, save).</p>`;
    }
    html += `</div>`;
  }
  $("wmPacks").innerHTML = html;
  document.querySelectorAll(".wmpack").forEach((el) => {
    const p = work.packs.find((x) => x.id === el.dataset.id);
    el.querySelector(".wmon").onchange = (e) => api("/api/workmode", { method: "PUT", body: { packOn: { id: p.id, on: e.target.checked } } }).then(workLoad);
    el.querySelector(".wmedit").onclick = () => { workOpen = workOpen === p.id ? null : p.id; workDraw(); };
    const reset = el.querySelector(".wmreset"); if (reset) reset.onclick = () => api("/api/workmode/pack?id=" + encodeURIComponent(p.id), { method: "DELETE" }).then(workLoad);
    const del = el.querySelector(".wmdel"); if (del) del.onclick = () => { if (confirm(p.name + " paketi silinsin mi?")) api("/api/workmode/pack?id=" + encodeURIComponent(p.id), { method: "DELETE" }).then(workLoad); };
    if (workOpen !== p.id) return;
    const read = () => {
      p.procs = el.querySelector(".wmprocs").value.split(",").map((x) => x.trim()).filter(Boolean);
      el.querySelectorAll(".wmkey").forEach((r) => { const k = p.keys[+r.dataset.i]; k.name = r.querySelector(".kn").value; k.icon = r.querySelector(".ki").value.trim(); });
    };
    el.querySelectorAll(".wmkey").forEach((r) => {
      const i = +r.dataset.i;
      r.querySelector(".rec").onkeydown = (e) => {
        e.preventDefault();
        const c = comboOf(e);
        if (c) { e.target.value = c; p.keys[i].combo = c; }
      };
      r.querySelector(".kup").onclick = () => { read(); if (i > 0) p.keys.splice(i - 1, 0, p.keys.splice(i, 1)[0]); workDraw(); };
      r.querySelector(".kdown").onclick = () => { read(); if (i < p.keys.length - 1) p.keys.splice(i + 1, 0, p.keys.splice(i, 1)[0]); workDraw(); };
      r.querySelector(".kdel").onclick = () => { read(); p.keys.splice(i, 1); workDraw(); };
    });
    el.querySelector(".wmadd").onclick = () => { read(); p.keys.push({ name: "Yeni", combo: "", icon: "keyboard" }); workDraw(); };
    el.querySelector(".wmsave").onclick = () => {
      read();
      api("/api/workmode/pack", { method: "PUT", body: { id: p.id, name: p.name, group: p.builtin ? p.group : "", procs: p.procs, keys: p.keys.filter((k) => k.combo), off: false } })
        .then(() => { toast("Paket kaydedildi"); workLoad(); }).catch(() => toast("Kaydedilemedi: ad ve program gerekli"));
    };
  });
}

$("wmOn").onchange = () => api("/api/workmode", { method: "PUT", body: { enabled: $("wmOn").checked } }).then(workLoad);
$("wmBrowsers").onchange = () => api("/api/workmode", { method: "PUT", body: { browsers: $("wmBrowsers").checked } }).then(workLoad);
$("wmBar").onchange = () => api("/api/workmode", { method: "PUT", body: { bar: $("wmBar").checked } }).then(workLoad);
$("wmNewProc").onfocus = async () => {
  if ($("wmNewProc").options.length > 1) return;
  const list = await api("/api/workmode/windows");
  $("wmNewProc").innerHTML = `<option value="">Açık programlardan seç…</option>` + list.map((w) => `<option value="${esc(w.key)}">${esc(w.name)} (${esc(w.key)})</option>`).join("");
};
$("wmNew").onclick = async () => {
  const name = $("wmNewName").value.trim(), proc = $("wmNewProc").value;
  if (!name || !proc) { toast("Paket adı ve program seç"); return; }
  const r = await api("/api/workmode/pack", { method: "PUT", body: { name, procs: [proc], keys: [] } });
  $("wmNewName").value = "";
  workOpen = r.id;
  workLoad();
};
document.querySelector('#stabs button[data-s="work"]').addEventListener("click", workLoad);
if (!document.querySelector('.spane[data-pane="work"]').hidden) workLoad();

// ------------------------------------------------------------------ notifications

let notif = null;
const ACCESS = { allowed: "Windows izni: verildi", denied: "Windows izni: reddedildi. Ayarlar › Gizlilik › Bildirimler'den Revive Deck'e izin ver.", unknown: "Windows izni: henüz sorulmadı (açınca Windows sorar)", error: "Windows bildirimleri okunamıyor" };

async function notifLoad() {
  try { notif = await api("/api/notify"); } catch { return; }
  notifDraw();
}

function notifSave() {
  return api("/api/notify", { method: "PUT", body: { enabled: notif.enabled, toast: notif.toast, quietFrom: notif.quietFrom, quietTo: notif.quietTo, apps: notif.apps } }).then(notifLoad);
}

function notifDraw() {
  $("nOn").checked = notif.enabled;
  $("nToast").checked = notif.toast;
  $("nQFrom").value = notif.quietFrom;
  $("nQTo").value = notif.quietTo;
  $("nAccess").textContent = ACCESS[notif.access] || "";
  $("nApps").innerHTML = notif.apps.length ? notif.apps.map((a, i) => `<div class="napp" data-i="${i}"><b>${esc(a.name)}</b>
    <select class="np"><option value="full">Başlık ve metin</option><option value="title">Sadece başlık</option><option value="app">Sadece uygulama adı</option></select>
    <button class="btn ghost nd">Çıkar</button></div>`).join("") : `<p class="muted">Henüz uygulama yok: hiçbir bildirim tablete gitmez.</p>`;
  document.querySelectorAll(".napp").forEach((r) => {
    const a = notif.apps[+r.dataset.i];
    r.querySelector(".np").value = a.privacy;
    r.querySelector(".np").onchange = (e) => { a.privacy = e.target.value; notifSave(); };
    r.querySelector(".nd").onclick = () => { notif.apps.splice(+r.dataset.i, 1); notifSave(); };
  });
  const have = new Set(notif.apps.map((a) => a.name.toLowerCase()));
  $("nRecent").innerHTML = `<option value="">Son bildirim gönderenlerden ekle…</option>` + notif.recent.filter((n) => !have.has(n.toLowerCase())).map((n) => `<option>${esc(n)}</option>`).join("");
}

$("nOn").onchange = () => { notif.enabled = $("nOn").checked; notifSave(); };
$("nToast").onchange = () => { notif.toast = $("nToast").checked; notifSave(); };
$("nQFrom").onchange = $("nQTo").onchange = () => { notif.quietFrom = $("nQFrom").value; notif.quietTo = $("nQTo").value; notifSave(); };
$("nAdd").onclick = () => { const n = $("nRecent").value; if (!n) return; notif.apps.push({ name: n, privacy: "full" }); notifSave(); };
$("nGame").onclick = () => api("/api/notify/windows", { method: "POST" }).catch(() => toast("Windows ayarı açılamadı: Ayarlar › Sistem › Bildirimler › Rahatsız Etmeyin'i otomatik aç"));
document.querySelector('#stabs button[data-s="notify"]').addEventListener("click", notifLoad);
if (!document.querySelector('.spane[data-pane="notify"]').hidden) notifLoad();

// ------------------------------------------------------------------ mail

let mail = null, mailEdit = null;
const MAILHELP = {
  gmail: 'Gmail normal şifreyle IMAP girişine izin vermez: Google Hesabı › Güvenlik › 2 Adımlı Doğrulama açıkken <a href="https://myaccount.google.com/apppasswords" target="_blank">myaccount.google.com/apppasswords</a> adresinden bir "uygulama şifresi" oluştur ve buraya yapıştır.',
  outlook: "Microsoft, Outlook.com / Hotmail hesaplarında şifreyle IMAP girişini kapatıyor; giriş reddedilirse bu hesap için kurumsal IMAP ayarını ya da başka bir yolu kullan. Kurumsal hesaplarda yöneticinin IMAP'i açmış olması gerekir.",
  yandex: 'Yandex Mail › Ayarlar › Posta programları bölümünde IMAP\'i aç ve <a href="https://id.yandex.com/security/app-passwords" target="_blank">uygulama şifresi</a> oluştur.',
  custom: "Sunucunun IMAP adresini ve TLS portunu (genelde 993) yaz. Bağlantı her zaman şifreli (TLS) kurulur.",
};

async function mailLoad() {
  try { mail = await api("/api/mail"); } catch { return; }
  mailDraw();
}

function mailDraw() {
  const st = {};
  for (const a of mail.status.accounts) st[a.id] = a;
  $("mlList").innerHTML = mail.accounts.length ? mail.accounts.map((a) => {
    const s = st[a.id] || {};
    const info = !a.hasPass ? "şifre yok" : s.err ? s.err : s.wait ? "kontrol bekleniyor" : `${s.unread} okunmamış${s.star ? ` · ${s.star} önemli` : ""}`;
    return `<div class="mlrow" data-id="${esc(a.id)}"><span class="dot" style="background:${esc(a.color)}"></span>
      <div><b>${esc(a.name)}</b> <span class="muted">${esc(a.user)} · ${esc(info)}</span></div>
      <button class="btn ghost mltest">Bağlantıyı Dene</button><button class="btn ghost mledit">Düzenle</button><button class="btn ghost mldel">Sil</button></div>`;
  }).join("") : `<p class="muted">Henüz hesap yok.</p>`;
  document.querySelectorAll(".mlrow").forEach((r) => {
    const a = mail.accounts.find((x) => x.id === r.dataset.id);
    r.querySelector(".mledit").onclick = () => mailForm(a);
    r.querySelector(".mldel").onclick = () => { if (confirm(a.name + " hesabı silinsin mi? Şifresi de silinir.")) api("/api/mail/account?id=" + encodeURIComponent(a.id), { method: "DELETE" }).then(mailLoad); };
    r.querySelector(".mltest").onclick = async (e) => {
      e.target.disabled = true; e.target.textContent = "Deneniyor…";
      try {
        const res = await api("/api/mail/test", { method: "POST", body: { id: a.id } });
        toast(res.ok ? `${a.name}: bağlantı tamam, ${res.unread} okunmamış` : `${a.name}: ${res.error}`);
      } catch { toast("Denenemedi"); }
      mailLoad();
    };
  });
  $("mlImp").value = mail.important.join("\n");
  $("mlQFrom").value = mail.quietFrom;
  $("mlQTo").value = mail.quietTo;
  $("mlMin").value = String(mail.minutes);
}

function mailForm(a) {
  mailEdit = a || null;
  $("mlForm").hidden = false;
  $("mlName").value = a ? a.name : "";
  $("mlKind").value = a ? a.kind : "gmail";
  $("mlColor").value = a ? a.color.toLowerCase() : ["#4f8cff", "#b36bff", "#3dd6a3", "#ffb020"][mail.accounts.length % 4];
  $("mlUser").value = a ? a.user : "";
  $("mlPass").value = "";
  $("mlPass").placeholder = a && a.hasPass ? "Şifre kayıtlı (değiştirmek için yaz)" : "Uygulama şifresi";
  $("mlHost").value = a ? a.host : "";
  $("mlPort").value = a ? a.port : 993;
  $("mlWeb").value = a ? a.web : "";
  mailKind();
}

function mailKind() {
  $("mlCustom").hidden = $("mlKind").value !== "custom";
  $("mlHelp").innerHTML = MAILHELP[$("mlKind").value];
}

$("mlKind").onchange = mailKind;
$("mlAdd").onclick = () => mailForm(null);
$("mlCancel").onclick = () => { $("mlForm").hidden = true; };
$("mlSave").onclick = async () => {
  const account = { id: mailEdit ? mailEdit.id : "", name: $("mlName").value, kind: $("mlKind").value, user: $("mlUser").value, host: $("mlHost").value, port: +$("mlPort").value || 993, color: $("mlColor").value, web: $("mlWeb").value };
  try {
    await api("/api/mail/account", { method: "PUT", body: { account, password: $("mlPass").value } });
    $("mlPass").value = "";
    $("mlForm").hidden = true;
    toast("Hesap kaydedildi, kontrol ediliyor…");
    setTimeout(mailLoad, 300);
    setTimeout(mailLoad, 6000);
  } catch { toast("Kaydedilemedi: ad ve e-posta gerekli"); }
};
$("mlSaveOpts").onclick = () => api("/api/mail", { method: "PUT", body: { important: $("mlImp").value.split(/[\n,;]/).map((x) => x.trim()).filter(Boolean), quietFrom: $("mlQFrom").value, quietTo: $("mlQTo").value, minutes: +$("mlMin").value } })
  .then(() => { toast("Kaydedildi"); mailLoad(); });
document.querySelector('#stabs button[data-s="mail"]').addEventListener("click", mailLoad);
if (!document.querySelector('.spane[data-pane="mail"]').hidden) mailLoad();

// ------------------------------------------------------------------ agent panel (Claude Code hooks)

let agent = null, agentLink = null;

async function agentLoad() {
  try { agent = await api("/api/agent"); } catch { return; }
  $("agState").textContent = agent.stale ? "Durum: bağlantı anahtarı eşleşmiyor; olaylar reddediliyor. \"Claude Code'a Bağla\" ile yenile."
    : agent.linked ? "Durum: Claude Code'a bağlı (" + agent.file + ")" : "Durum: bağlı değil";
  $("agLink").hidden = agent.linked && !agent.stale;
  $("agUnlink").hidden = !agent.linked;
  $("agOn").checked = agent.enabled;
  $("agCmd").checked = agent.showCommand;
  $("agTime").value = String(agent.timeout);
}

/** Shows exactly what would be written; nothing changes until "Onayla ve Uygula". */
async function agentPreview(link) {
  const p = await api("/api/agent/preview?link=" + link);
  if (p.error) { toast(p.error); return; }
  agentLink = link;
  $("agPrevTitle").textContent = link ? "Eklenecek hook'lar (settings.json › hooks):" : "Kaldırma sonrası settings.json:";
  $("agPrevFile").textContent = "Dosya: " + p.file;
  $("agPrevText").textContent = link ? p.hooks : p.after;
  $("agPreview").hidden = false;
}

$("agLink").onclick = () => agentPreview(true);
$("agUnlink").onclick = () => agentPreview(false);
$("agCancel").onclick = () => { $("agPreview").hidden = true; agentLink = null; };
$("agApply").onclick = async () => {
  if (agentLink === null) return;
  const r = await api("/api/agent/apply?link=" + agentLink, { method: "POST" });
  $("agPreview").hidden = true;
  agentLink = null;
  toast(r.error ? "Uygulanamadı: " + r.error : (r.linked ? "Bağlandı. Yeni Claude Code oturumları tablette görünür." : "Bağlantı kaldırıldı.") + (r.backup ? " Yedek: " + r.backup : ""));
  agentLoad();
};
const agentSave = () => api("/api/agent", { method: "PUT", body: { enabled: $("agOn").checked, showCommand: $("agCmd").checked, timeout: +$("agTime").value } }).then(agentLoad);
$("agOn").onchange = $("agCmd").onchange = $("agTime").onchange = agentSave;
document.querySelector('#stabs button[data-s="agent"]').addEventListener("click", agentLoad);
if (!document.querySelector('.spane[data-pane="agent"]').hidden) agentLoad();
