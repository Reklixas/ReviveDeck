"use strict";
// Revive Deck settings page. Talks only to this PC's agent (http://localhost:47800).

const $ = (id) => document.getElementById(id);
const ACCENTS = ["#3DFFA8", "#00D1FF", "#7C5CFF", "#FF4FD8", "#FF7A1A", "#FFD23F", "#FF3B5C", "#E8EDF3"];
const TILE_COLORS = ["#1E2633", "#16324A", "#1B3B2C", "#3A2A12", "#3A1630", "#2C1F4A", "#4A1A22", "#2B2F36", "#0F5132", "#7C2D12"];
const KIND_HINT = {
  app: "Listeden seç ya da programın yolunu yaz (ör. C:\\Program Files\\Discord\\Update.exe). Sadece adı da olur: notepad.exe",
  url: "Tam adres: https://… Steam oyunu için steam://rungameid/730 gibi adresler de çalışır.",
  keys: "Örnekler: ctrl+shift+m · win+d · alt+tab · f13 · playpause · Sırayla basmak için virgül: ctrl+c, ctrl+v",
  text: "Tıklayınca bu metin, bilgisayarda o an seçili olan yere yazılır.",
};
const TARGET_LABEL = { app: "Program", url: "Adres", keys: "Tuşlar", text: "Metin" };

let state = null;
let lastRunning = "";
let shortcuts = [];
let editing = null;
let apps = null;

// ------------------------------------------------------------------ dialogs in the page's own style
// (the browser's confirm() boxes say "localhost:47800 web sitesinin mesajı" and ignore the theme)

/** Ask yes or no: resolves true for the main button. */
function uiConfirm(title, text = "", { ok = "Tamam", cancel = "Vazgeç", danger = false, icon } = {}) {
  const dlg = $("uiDialog");
  $("uiTitle").textContent = title;
  $("uiText").textContent = text;
  $("uiText").hidden = !text;
  $("uiYes").textContent = ok;
  $("uiYes").className = "btn " + (danger ? "danger solid" : "accent");
  $("uiNo").textContent = cancel;
  $("uiNo").hidden = cancel === null;
  dlg.classList.toggle("danger", danger);
  $("uiIcon").innerHTML = typeof iconSvg === "function" ? iconSvg(icon || (danger ? "delete" : "help"), 28) : "";
  return new Promise((resolve) => {
    dlg.onclose = () => resolve(dlg.returnValue === "yes");
    dlg.returnValue = "";
    dlg.showModal();
    setTimeout(() => $("uiYes").focus(), 30);
  });
}

/** Tell something with a single OK button. */
function uiAlert(title, text = "") { return uiConfirm(title, text, { cancel: null, icon: "info" }); }

async function api(path, opts = {}) {
  const init = { method: opts.method || "GET", headers: {} };
  if (init.method !== "GET") init.headers["X-RD"] = "1";
  if (path.startsWith("/api/vault") && window.vaultKey) init.headers["X-Vault"] = window.vaultKey;
  if (opts.body !== undefined) { init.headers["Content-Type"] = "application/json"; init.body = JSON.stringify(opts.body); }
  const res = await fetch(path, init);
  if (!res.ok) throw new Error(`${res.status}`);
  const type = res.headers.get("content-type") || "";
  return type.includes("json") ? res.json() : null;
}

function toast(text) {
  const t = $("toast");
  t.textContent = text;
  t.hidden = false;
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => (t.hidden = true), 2600);
}

function setAccent(color) {
  document.documentElement.style.setProperty("--accent", color);
}

function fmtRate(b) {
  if (b > 1048576) return (b / 1048576).toFixed(1) + " MB/s";
  if (b > 1024) return Math.round(b / 1024) + " KB/s";
  return Math.round(b) + " B/s";
}

function ago(iso) {
  if (!iso) return "hiç bağlanmadı";
  const s = (Date.now() - new Date(iso).getTime()) / 1000;
  if (s < 90) return "az önce";
  if (s < 3600) return Math.round(s / 60) + " dk önce";
  if (s < 86400) return Math.round(s / 3600) + " saat önce";
  return Math.round(s / 86400) + " gün önce";
}

// ------------------------------------------------------------------ status (every second)

async function refresh() {
  try {
    state = await api("/api/status");
  } catch {
    $("pcDot").className = "dot off";
    $("pcName").textContent = "Revive Deck çalışmıyor";
    return;
  }
  $("pcDot").className = "dot on";
  $("pcName").textContent = state.name;
  $("ver").textContent = "Revive Deck v" + state.ver;
  $("verTop").textContent = "v" + state.ver;
  setAccent(state.accent);
  drawUpdate(state.update, state.repo);
  const run = (state.running || []).join();
  if (run !== lastRunning) { lastRunning = run; if (typeof drawTiles === "function" && typeof shortcuts !== "undefined") drawTiles(); }

  // pairing
  const box = $("pairBox");
  if (state.pairing) {
    box.hidden = false;
    $("pairCode").textContent = state.pairing.code.replace(/(\d{3})(\d{3})/, "$1 $2");
    const left = state.pairing.secondsLeft;
    $("pairLeft").textContent = `${Math.floor(left / 60)}:${String(left % 60).padStart(2, "0")} geçerli`;
    $("pairAddr").textContent = state.addresses.join(", ") || "ağ bulunamadı";
    $("pairFp").textContent = state.fpShort;
    if ($("pairQr").dataset.link !== state.pairing.link) { $("pairQr").dataset.link = state.pairing.link; $("pairQr").innerHTML = QR.svg(state.pairing.link, 168); }
  } else if (!box.hidden) {
    box.hidden = true;
    if (state.lastPaired) toast(`${state.lastPaired} eşleşti`);
  }

  drawDevices(state);

  drawInfo();

  if (document.activeElement !== $("setName")) $("setName").value = state.customName || "";
  $("setName").placeholder = state.name;
  $("setAuto").checked = state.autostart;
  $("setPower").checked = state.allowPower;
  $("setKill").checked = state.allowKill;
  drawSwatches($("accentSwatches"), ACCENTS, state.accent, async (c) => {
    setAccent(c);
    await api("/api/settings", { method: "PUT", body: { accent: c } });
  });
}

function esc(s) {
  return String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
}

function drawSwatches(el, colors, selected, onPick) {
  const key = colors.join() + "|" + selected;
  if (el.dataset.key === key) return;
  el.dataset.key = key;
  el.innerHTML = "";
  for (const c of colors) {
    const b = document.createElement("button");
    b.type = "button";
    b.style.background = c;
    b.title = c;
    if (c.toUpperCase() === (selected || "").toUpperCase()) b.className = "sel";
    b.onclick = () => onPick(c);
    el.appendChild(b);
  }
}

// ------------------------------------------------------------------ information cards

const CLAUDE_ERR = {
  "no-signin": "Bu bilgisayarda Claude Code oturumu bulunamadı (Claude Code'u bir kez çalıştırıp giriş yap).",
  expired: "Oturum süresi dolmuş; Claude Code bir sonraki çalıştığında kendiliğinden yenilenir.",
  offline: "Anthropic'e ulaşılamadı, tekrar denenecek.",
  "unknown-reply": "Anthropic bu sürümün tanımadığı bir cevap verdi.",
};
const KIND_TR = { session: "5 saatlik oturum", weekly: "Haftalık" };

function pill(id, text, kind) {
  const el = $(id);
  el.textContent = text;
  el.className = "pill" + (kind ? " " + kind : "");
}

function drawInfo() {
  {
    const c = state.claude, w = state.weather, st = state.steam, d = state.discord, o = state.obs;
    if (!c.enabled) pill("cPill", "Kapalı");
    else if (c.state.limits.length) pill("cPill", c.state.limits.map((l) => Math.round(l.percent) + "%").join(" · "), c.state.error ? "bad" : "ok");
    else pill("cPill", c.state.error ? "Sorun var" : "Okunuyor", c.state.error ? "bad" : "");
    if (!w.city) pill("wPill", "Kapalı");
    else pill("wPill", w.state ? `${w.found || w.city} ${w.state.temp}°` : w.error ? "Şehir bulunamadı" : "Aranıyor", w.state ? "ok" : w.error ? "bad" : "");
    pill("sPill", !st.enabled ? "Kapalı" : `${st.games + (st.others || 0)} oyun`, st.enabled ? "ok" : "");
    pill("dPill", !d.enabled ? "Kapalı" : d.state.authorized ? "Bağlı" : "Bağlanmadı", !d.enabled ? "" : d.state.authorized ? "ok" : "bad");
    pill("oPill", !o.enabled ? "Kapalı" : o.state.connected ? "Bağlı" : "Bağlanamıyor", !o.enabled ? "" : o.state.connected ? "ok" : "bad");
  }

  const c = state.claude;
  $("cEnabled").checked = c.enabled;
  if (!c.enabled) $("cStatus").textContent = "Kapalı.";
  else if (c.state.limits.length) {
    $("cStatus").innerHTML = c.state.limits.map((l) =>
      `${esc(KIND_TR[l.kind] || l.kind)}${l.model ? " · " + esc(l.model) : ""}: <b class="${l.percent >= 90 ? "bad" : "ok"}">${Math.round(l.percent)}%</b>`).join(" &nbsp; ")
      + (c.state.error ? ` <span class="bad">(${esc(CLAUDE_ERR[c.state.error] || c.state.error)})</span>` : "");
  } else $("cStatus").textContent = c.state.error ? (CLAUDE_ERR[c.state.error] || c.state.error) : "Okunuyor…";

  const w = state.weather;
  if (document.activeElement !== $("wCity")) $("wCity").value = w.city || "";
  $("wStatus").innerHTML = !w.city ? "Boş bırakırsan hava durumu kartı gizlenir."
    : w.error === "city-not-found" ? `<span class="bad">Şehir bulunamadı.</span>`
    : w.state ? `<span class="ok">${esc(w.found || w.city)}: ${w.state.temp}°C</span>` : "Aranıyor…";

  const st = state.steam;
  $("sEnabled").checked = st.enabled;
  $("sStatus").innerHTML = !st.enabled ? "Kapalı."
    : `<span class="ok">Steam: ${st.found ? st.games + " oyun" : "bulunamadı"} · Diğer: ${st.others || 0} oyun</span><br>`
      + "Diğer oyunlar: Epic, GOG, Ubisoft, EA, Battle.net ve Riot'tan kendiliğinden bulunur. Tablette Oyunlar kartında iki bölüm olarak görünür.";

  const d = state.discord;
  $("dEnabled").checked = d.enabled;
  $("dFields").hidden = !d.enabled;
  if (document.activeElement !== $("dId") && !$("dId").dataset.dirty) $("dId").value = d.clientId || "";
  $("dSecret").placeholder = d.hasSecret ? "•••••••• (kayıtlı)" : "Client Secret";
  const DERR = {
    "not-running": "Discord masaüstü uygulaması açık değil.",
    "authorize-in-discord": "Discord'a bak: izin penceresinde “Yetkilendir”e bas.",
    "authorize-declined": "Discord'da izin verilmedi. Kaydet'e tekrar basıp yetkilendir.",
    "auth-failed": "Discord oturumu kabul etmedi, yeniden yetkilendirme istenecek.",
  };
  if (d.enabled)
    $("dStatus").innerHTML = !d.clientId || !d.hasSecret ? "Client ID ve Client Secret gerekli."
      : d.state.authorized ? `<span class="ok">Bağlı</span>${d.state.channel ? " · Kanal: " + esc(d.state.channel) + " (" + d.state.members.length + " kişi)" : " · Ses kanalında değilsin"}${d.state.mute ? " · 🎙️ kapalı" : ""}${d.state.deaf ? " · 🔇 sağır" : ""}`
      : `<span class="bad">${esc(DERR[d.state.error] || d.state.error || "Bağlanıyor…")}</span>`;
  else $("dStatus").textContent = "";

  const o = state.obs;
  if (state.market) {
    if (document.activeElement !== $("mPortfolio") && !$("mPortfolio").dataset.dirty) $("mPortfolio").value = state.market.portfolio || "";
    if (document.activeElement !== $("mAlarms") && !$("mAlarms").dataset.dirty) $("mAlarms").value = state.market.alarms || "";
  }
  $("oEnabled").checked = o.enabled;
  $("oFields").hidden = !o.enabled;
  for (const [id, v] of [["oHost", o.host], ["oPort", o.port]])
    if (document.activeElement !== $(id) && !$(id).dataset.dirty) $(id).value = v;
  $("oPass").placeholder = o.hasPassword ? "•••••••• (kayıtlı)" : "Parola (OBS'te açıksa)";
  if (o.enabled)
    $("oStatus").innerHTML = o.state.connected
      ? `<span class="ok">Bağlı</span> · ${o.state.streaming ? "🔴 Yayında" : "Yayın kapalı"} · ${o.state.recording ? "⏺ Kayıtta" : "Kayıt kapalı"} · Sahne: ${esc(o.state.scene || "-")}`
      : `<span class="bad">${o.state.error === "wrong-password" ? "Parola yanlış." : "OBS'e bağlanılamıyor. OBS açık mı, WebSocket sunucusu etkin mi?"}</span>`;
}

async function saveSettings(body) {
  await api("/api/settings", { method: "PUT", body });
  setTimeout(refresh, 300);
}

// ------------------------------------------------------------------ shortcuts

iconsReady.then(() => { try { drawTiles(); } catch {} });

async function loadShortcuts() {
  shortcuts = await api("/api/shortcuts");
  drawTiles();
  if (typeof edDraw === "function" && typeof ed !== "undefined" && ed.pages.length) edDraw(); // shortcut names in the editor
}

const KIND_ICON = { keys: "keyboard", url: "language", text: "text_fields" };

function glyphFor(s) {
  const icon = s.icon || KIND_ICON[s.kind];
  return icon && ICONS[icon] ? iconSvg(icon, 30) : esc((s.label || "?").trim().charAt(0).toUpperCase());
}


function drawTiles() {
  const el = $("tiles");
  el.innerHTML = "";
  shortcuts.forEach((s, i) => {
    const tile = document.createElement("div");
    tile.className = "tile" + ((state && state.running || []).includes(s.id) ? " running" : "");
    if (s.color && s.color.toUpperCase() !== "#1E2633") tile.style.setProperty("--tint", s.color);
    const own = s.kind === "app" && s.target && !s.icon;
    const icon = own
      ? `<img alt="" src="/api/icon?path=${encodeURIComponent(s.target)}" onerror="this.parentNode.classList.remove('own');this.outerHTML='<div class=glyph>${esc((s.label || "?").charAt(0).toUpperCase())}</div>'">`
      : `<div class="glyph">${glyphFor(s)}</div>`;
    tile.innerHTML = `<div class="plate${own ? " own" : ""}">${icon}</div><span>${esc(s.label)}</span>
      <div class="move l"><button title="Sola">◀</button></div><div class="move r"><button title="Sağa">▶</button></div>`;
    tile.querySelector(".move.l button").onclick = (e) => { e.stopPropagation(); move(i, -1); };
    tile.querySelector(".move.r button").onclick = (e) => { e.stopPropagation(); move(i, 1); };
    tile.onclick = () => openEditor(s);
    el.appendChild(tile);
  });
}

async function saveShortcuts() {
  shortcuts = await api("/api/shortcuts", { method: "PUT", body: shortcuts });
  drawTiles();
  if (typeof edDraw === "function" && typeof ed !== "undefined" && ed.pages.length) edDraw();
}

async function move(i, d) {
  const j = i + d;
  if (j < 0 || j >= shortcuts.length) return;
  [shortcuts[i], shortcuts[j]] = [shortcuts[j], shortcuts[i]];
  await saveShortcuts();
}

function openEditor(s) {
  editing = s ? { ...s } : { id: "", label: "", kind: "app", target: "", args: "", color: TILE_COLORS[0], icon: "" };
  $("editTitle").textContent = s ? "Kısayolu düzenle" : "Yeni kısayol";
  $("eLabel").value = editing.label;
  $("eKind").value = editing.kind;
  $("eTarget").value = editing.target;
  $("eArgs").value = editing.args || "";
  $("eDelete").hidden = !s;
  $("eSearch").value = "";
  updateKind();
  drawColors();
  drawIconChoice();
  $("editor").showModal();
  if (editing.kind === "app") loadApps();
}

function drawIconChoice() {
  iconPicker($("eIcons"), editing.icon, (name) => { editing.icon = name; drawIconChoice(); });
}

function drawColors() {
  drawSwatches($("eColors"), TILE_COLORS, editing.color, (c) => { editing.color = c; drawColors(); });
}

function updateKind() {
  const k = $("eKind").value;
  $("eTargetLabel").textContent = TARGET_LABEL[k];
  $("eArgsRow").hidden = k !== "app";
  $("eAppPick").hidden = k !== "app";
  $("eHint").textContent = KIND_HINT[k];
  if (k === "app") loadApps();
}

async function loadApps() {
  if (!apps) {
    try { apps = await api("/api/apps"); } catch { apps = []; }
  }
  drawApps();
}

function drawApps() {
  const q = $("eSearch").value.trim().toLocaleLowerCase("tr");
  const ul = $("eApps");
  ul.innerHTML = "";
  (apps || []).filter((a) => !q || a.name.toLocaleLowerCase("tr").includes(q)).slice(0, 60).forEach((a) => {
    const li = document.createElement("li");
    li.innerHTML = `<img alt="" loading="lazy" src="/api/icon?path=${encodeURIComponent(a.path)}"><span>${esc(a.name)}</span>`;
    li.onclick = () => {
      $("eTarget").value = a.path;
      if (!$("eLabel").value.trim()) $("eLabel").value = a.name.slice(0, 30);
    };
    ul.appendChild(li);
  });
}

function readEditor() {
  return {
    ...editing,
    label: $("eLabel").value.trim(),
    kind: $("eKind").value,
    target: $("eTarget").value.trim(),
    args: $("eArgs").value.trim(),
  };
}

// ------------------------------------------------------------------ wiring

$("pairBtn").onclick = async () => { await api("/api/pair/start", { method: "POST" }); refresh(); };
$("pairCancel").onclick = async () => { await api("/api/pair/cancel", { method: "POST" }); refresh(); };
$("addShortcut").onclick = () => openEditor(null);
$("eKind").onchange = updateKind;
$("eSearch").oninput = drawApps;
$("eCancel").onclick = () => $("editor").close();
$("eTest").onclick = async () => {
  const r = await api("/api/shortcuts/test", { method: "POST", body: readEditor() });
  toast(r.ok ? "Çalıştı ✓" : "Olmadı: " + r.err);
};
$("eDelete").onclick = async () => {
  shortcuts = shortcuts.filter((x) => x.id !== editing.id);
  $("editor").close();
  await saveShortcuts();
  toast("Silindi");
};
$("editForm").onsubmit = async (e) => {
  e.preventDefault();
  const s = readEditor();
  if (!s.label || !s.target) { toast("Ad ve hedef gerekli"); return; }
  const i = shortcuts.findIndex((x) => x.id && x.id === s.id);
  if (i >= 0) shortcuts[i] = s; else shortcuts.push(s);
  $("editor").close();
  await saveShortcuts();
  toast("Kaydedildi, tablete gönderildi");
};
$("setName").onchange = async () => { await api("/api/settings", { method: "PUT", body: { name: $("setName").value } }); refresh(); };
$("setPower").onchange = () => saveSettings({ allowPower: $("setPower").checked });
$("setKill").onchange = () => saveSettings({ allowKill: $("setKill").checked });
$("setAuto").onchange = async () => { await api("/api/settings", { method: "PUT", body: { autostart: $("setAuto").checked } }); };
$("fwBtn").onclick = async () => {
  toast("Windows onay isteyecek…");
  const r = await api("/api/firewall", { method: "POST" });
  toast(r.ok ? "Güvenlik duvarı izni verildi ✓" : "İzin verilemedi");
};

$("cEnabled").onchange = () => saveSettings({ claudeUsage: $("cEnabled").checked });
// place search: type a city, district or neighbourhood ("Buca", "Buca, İzmir"), pick from the list
let placeTimer = 0, placeSeq = 0;
$("wCity").oninput = () => {
  clearTimeout(placeTimer);
  const q = $("wCity").value.trim();
  if (q.length < 2) { $("wPlaces").hidden = true; return; }
  placeTimer = setTimeout(async () => {
    const seq = ++placeSeq;
    $("wPlaces").innerHTML = `<div class="muted pl-note">Aranıyor…</div>`;
    $("wPlaces").hidden = false;
    let list = [];
    try { list = await api("/api/places?q=" + encodeURIComponent(q)); } catch { }
    if (seq !== placeSeq) return;
    $("wPlaces").innerHTML = list.length ? "" : `<div class="muted pl-note">Bulunamadı. "İlçe, il" şeklinde dene (ör. Buca, İzmir).</div>`;
    for (const p of list) {
      const b = document.createElement("button");
      b.type = "button";
      b.innerHTML = `<b>${esc(p.label)}</b><span>${esc(p.detail)}</span>`;
      b.onmousedown = (e) => e.preventDefault();
      b.onclick = async () => {
        $("wPlaces").hidden = true;
        const label = p.detail ? `${p.label}, ${p.detail.split(", ")[0]}` : p.label;
        $("wCity").value = label;
        await saveSettings({ place: { label, lat: p.lat, lon: p.lon } });
      };
      $("wPlaces").appendChild(b);
    }
  }, 350);
};
$("wCity").onblur = () => setTimeout(() => ($("wPlaces").hidden = true), 150);
$("wCity").onkeydown = (e) => {
  if (e.key === "Enter") { $("wPlaces").querySelector("button")?.click(); e.preventDefault(); }
  if (e.key === "Escape") $("wPlaces").hidden = true;
};
$("wCity").onchange = () => { if (!$("wCity").value.trim()) saveSettings({ city: "" }); };
$("sEnabled").onchange = () => saveSettings({ steamGames: $("sEnabled").checked });
$("dEnabled").onchange = () => saveSettings({ discord: { enabled: $("dEnabled").checked } });
$("dId").oninput = () => ($("dId").dataset.dirty = "1");
$("dSave").onclick = async () => {
  const discord = { enabled: true, clientId: $("dId").value.trim() };
  if ($("dSecret").value.trim()) discord.clientSecret = $("dSecret").value.trim();
  await saveSettings({ discord });
  $("dSecret").value = "";
  delete $("dId").dataset.dirty;
  toast("Kaydedildi. Discord'da izin penceresi açılacak.");
};
$("oEnabled").onchange = () => saveSettings({ obs: { enabled: $("oEnabled").checked } });
for (const id of ["oHost", "oPort"]) $(id).oninput = () => ($(id).dataset.dirty = "1");
$("mPortfolio").oninput = $("mAlarms").oninput = (e) => (e.target.dataset.dirty = "1");
// ---- portfolio: pick an asset, type the amount, "Ekle"; held assets listed under their group
const MCATS = [["gold", "Altın", "toll"], ["fx", "Döviz", "payments"], ["silver", "Gümüş", "toll"], ["crypto", "Kripto", "currency_bitcoin"]];
let mRows = [];
const mNum = (v) => v.toLocaleString("tr-TR", { maximumFractionDigits: 8, useGrouping: false });
async function marketLoad() {
  let d;
  try { d = await api("/api/market/catalog"); } catch { return; }
  mRows = d.rows || [];
  const sel = $("mAsset");
  if (!sel.options.length)
    sel.innerHTML = MCATS.map(([k, n]) => `<optgroup label="${n}">` + d.assets.filter((a) => a.cat === k).map((a) => `<option value="${esc(a.code)}">${esc(a.name)}</option>`).join("") + "</optgroup>").join("");
  marketRows();
}
function marketRows() {
  $("mRows").innerHTML = MCATS.map(([k, n, icon]) => {
    const rows = mRows.map((r, i) => ({ ...r, i })).filter((r) => r.cat === k);
    if (!rows.length) return "";
    return `<div class="mpcat"><span class="vi" data-icon="${icon}"></span>${n}</div>` + rows.map((r) =>
      `<div class="mprow"><span>${esc(r.name)}</span><b>${esc(mNum(r.amount))}</b><button class="btn ghost small" data-mdel="${r.i}" title="Kaldır"><span class="vi" data-icon="close"></span></button></div>`).join("");
  }).join("") || '<p class="muted">Henüz varlık yok. Aşağıdan seçip miktarını yaz, Ekle\'ye bas.</p>';
  $("mRows").querySelectorAll(".vi[data-icon]").forEach((el) => (el.innerHTML = iconSvg(el.dataset.icon, 16)));
}
async function marketWrite() {
  $("mPortfolio").value = mRows.map((r) => mNum(r.amount) + " " + r.code).join("\n");
  delete $("mPortfolio").dataset.dirty;
  await saveSettings({ market: { portfolio: $("mPortfolio").value } });
  $("mPill").textContent = "Kaydedildi";
  marketLoad();
}
$("mAdd").onclick = () => {
  // "1.250,5" (Turkish) or "0.5": a comma makes the dots thousands; without one a single dot is the decimal point
  let t = $("mAmount").value.trim().replace(/\s/g, "");
  t = t.includes(",") ? t.replace(/\./g, "").replace(",", ".") : (t.split(".").length > 2 ? t.replace(/\./g, "") : t);
  const amount = Number(t);
  if (!(amount > 0)) { toast("Geçerli bir miktar yaz (ör. 2 ya da 0,5)"); return; }
  const code = $("mAsset").value;
  const same = mRows.find((r) => r.code === code);
  if (same) same.amount += amount; else mRows.push({ code, amount, cat: "", name: code });
  $("mAmount").value = "";
  marketWrite();
};
$("mRows").onclick = (e) => {
  const b = e.target.closest("[data-mdel]");
  if (!b) return;
  mRows.splice(+b.dataset.mdel, 1);
  marketWrite();
};
document.querySelector('details[data-widgets="market"]').addEventListener("toggle", (e) => { if (e.target.open) marketLoad(); });
// the asset list is filled from the PC: load it now too, and again if it is still empty when clicked (the section
// may have been open before the toggle listener ran, which left the drop-down empty until the first "Ekle")
marketLoad();
$("mAsset").addEventListener("mousedown", () => { if (!$("mAsset").options.length) marketLoad(); });
$("mSave").onclick = async () => {
  delete $("mPortfolio").dataset.dirty; delete $("mAlarms").dataset.dirty;
  await saveSettings({ market: { portfolio: $("mPortfolio").value, alarms: $("mAlarms").value } });
  $("mPill").textContent = "Kaydedildi";
};
$("oSave").onclick = async () => {
  const obs = { enabled: true, host: $("oHost").value.trim(), port: Number($("oPort").value) || 4455 };
  if ($("oPass").value) obs.password = $("oPass").value;
  await saveSettings({ obs });
  $("oPass").value = "";
  delete $("oHost").dataset.dirty; delete $("oPort").dataset.dirty;
  toast("OBS ayarları kaydedildi");
};

if (location.hash === "#pair") api("/api/pair/start", { method: "POST" }).then(refresh).catch(() => {});
// ------------------------------------------------------------------ updates (GitHub Releases)

function sessionGet(k) { try { return sessionStorage.getItem(k); } catch { return null; } }
let updDismissed = sessionGet("updDismissed");
function drawUpdate(u, repo) {
  if (!u) return;
  if (repo) $("repoLink").href = "https://github.com/" + repo;
  const busy = u.status === "downloading" || u.status === "restarting";
  const show = u.available && (busy || updDismissed !== u.latest || location.hash === "#update");
  $("updBar").hidden = !show;
  if (!show) return;
  $("updTitle").textContent = u.status === "restarting" ? `v${u.latest} başlatılıyor…`
    : u.status === "downloading" ? `v${u.latest} indiriliyor… %${u.progress}`
    : `Revive Deck v${u.latest} çıktı`;
  $("updText").textContent = u.error ? u.error
    : busy ? "Bitince uygulama kendiliğinden yeniden açılır; bu sayfa birkaç saniye bağlantısız kalabilir."
    : `Şu an v${u.current}. Tek tıkla güncellenir; tabletler de ardından kablosuz güncellenir.`;
  $("updProg").hidden = !busy;
  $("updBarFill").style.width = (u.status === "restarting" ? 100 : u.progress) + "%";
  $("updGo").disabled = busy;
  $("updNotes").hidden = !u.notes;
  $("updLater").hidden = busy;
}
$("updGo").onclick = async () => {
  $("updGo").disabled = true;
  try { const r = await api("/api/update/install", { method: "POST" }); if (!r.ok) toast("Güncelleme başlatılamadı"); }
  catch { toast("Güncelleme başlatılamadı"); }
  refresh();
};
$("updLater").onclick = () => {
  updDismissed = (state && state.update && state.update.latest) || "";
  try { sessionStorage.setItem("updDismissed", updDismissed); } catch {}
  if (location.hash === "#update") history.replaceState(null, "", location.pathname);
  $("updBar").hidden = true;
};
$("updNotes").onclick = () => {
  const u = state && state.update; if (!u) return;
  $("updNotesTitle").textContent = `v${u.latest} ile Gelenler`;
  $("updNotesText").textContent = u.notes || "";
  $("updNotesBox").showModal();
};
$("updCheck").onclick = async (e) => {
  e.preventDefault();
  if (!state || !state.repo) { toast("Güncelleme denetimi bu sürümde kapalı"); return; }
  toast("GitHub'a bakılıyor…");
  try {
    const u = await api("/api/update/check", { method: "POST" });
    if (u.available) { updDismissed = null; toast(`Yeni sürüm hazır: v${u.latest}`); }
    else toast(u.error || `Güncelsin (v${u.current})`);
  } catch { toast("GitHub'a ulaşılamadı"); }
  refresh();
};

// ------------------------------------------------------------------ Yapılacaklar (to-do list)

let todos = [];
async function todoLoad() {
  try { todos = await api("/api/todos"); } catch { todos = []; }
  if (typeof iconsReady !== "undefined") await iconsReady;
  todoDraw();
}
let todoTimer = 0;
function todoSave() {
  clearTimeout(todoTimer);
  todoTimer = setTimeout(async () => {
    try { todos = await api("/api/todos", { method: "PUT", body: todos }); todoDraw(); } catch { toast("Liste kaydedilemedi"); }
  }, 250);
}
function todoDraw() {
  const list = $("todoList");
  const open = todos.filter((t) => !t.done), done = todos.filter((t) => t.done);
  $("todoCount").textContent = todos.length ? `${done.length} / ${todos.length} bitti` : "";
  $("todoClear").hidden = done.length === 0;
  list.innerHTML = "";
  if (!todos.length) { list.innerHTML = `<li class="todo-empty muted">Liste boş. Yukarıdan ilk işini ekle.</li>`; return; }
  for (const t of [...open, ...done.sort((a, b) => (b.doneAt || 0) - (a.doneAt || 0))]) {
    const li = document.createElement("li");
    li.className = "todo-item" + (t.done ? " done" : "");
    li._todo = t;
    li.innerHTML = `${t.done ? `<span class="todo-grip off"></span>` : `<span class="todo-grip" title="Sürükleyerek sırala">${iconSvg("drag_indicator", 18)}</span>`}
      <button class="todo-check" title="${t.done ? "Geri al" : "Bitti"}">${t.done ? iconSvg("check", 16) : ""}</button>
      <input class="todo-text" value="${esc(t.text)}" maxlength="200">
      <button class="todo-del" title="Sil">${iconSvg("close", 16)}</button>`;
    li.querySelector(".todo-check").onclick = () => { t.done = !t.done; t.doneAt = t.done ? Date.now() : 0; todoDraw(); todoSave(); };
    const inp = li.querySelector(".todo-text");
    inp.onchange = () => { t.text = inp.value.trim(); if (!t.text) todos = todos.filter((x) => x !== t); todoDraw(); todoSave(); };
    inp.onkeydown = (e) => { if (e.key === "Enter") inp.blur(); };
    li.querySelector(".todo-del").onclick = () => { todos = todos.filter((x) => x !== t); todoDraw(); todoSave(); };
    if (!t.done) li.querySelector(".todo-grip").onpointerdown = (e) => todoDragStart(e, li);
    list.appendChild(li);
  }
}
/** Hold the grip and slide an open item up or down: the most urgent work goes to the top (and to the tablet's top). */
let todoDragging = false;
function todoDragStart(e, li) {
  e.preventDefault();
  const list = $("todoList");
  todoDragging = true;
  li.classList.add("dragging");
  li.setPointerCapture(e.pointerId);
  const startY = e.clientY;
  let shift = 0; // how far the item's own place moved while it was dragged past others
  li.onpointermove = (ev) => {
    li.style.transform = `translateY(${ev.clientY - startY + shift}px)`;
    // swap with a neighbour once the item passes its middle (only among the open items)
    const prev = li.previousElementSibling, next = li.nextElementSibling;
    const r = li.getBoundingClientRect(), mid = r.top + r.height / 2;
    if (next && next.querySelector(".todo-grip:not(.off)")) {
      const n = next.getBoundingClientRect();
      if (mid > n.top + n.height / 2) { list.insertBefore(next, li); shift -= n.height + 8; }
    }
    if (prev) {
      const pr = prev.getBoundingClientRect();
      if (mid < pr.top + pr.height / 2) { list.insertBefore(li, prev); shift += pr.height + 8; }
    }
    li.style.transform = `translateY(${ev.clientY - startY + shift}px)`;
  };
  const end = () => {
    li.onpointermove = li.onpointerup = li.onpointercancel = null;
    li.classList.remove("dragging");
    li.style.transform = "";
    todoDragging = false;
    const order = [...list.querySelectorAll(".todo-item")].map((x) => x._todo).filter(Boolean);
    if (order.length === todos.length && order.some((t, i) => t !== todos[i])) { todos = order; todoSave(); }
    todoDraw();
  };
  li.onpointerup = li.onpointercancel = end;
}

$("todoForm").onsubmit = (e) => {
  e.preventDefault();
  const text = $("todoText").value.trim();
  if (!text) return;
  todos.unshift({ id: "", text, done: false, doneAt: 0 });
  $("todoText").value = "";
  todoDraw();
  todoSave();
};
$("todoClear").onclick = async () => {
  if (!(await uiConfirm("Biten işler silinsin mi?", "", { ok: "Temizle", danger: true, icon: "delete_sweep" }))) return;
  todos = todos.filter((t) => !t.done);
  todoDraw();
  todoSave();
};
todoLoad();
setInterval(() => { if (!$("viewTodo").hidden && !todoDragging && document.activeElement?.className !== "todo-text") todoLoad(); }, 5000);

refresh();
loadShortcuts().catch(() => toast("Kısayollar yüklenemedi"));
setInterval(refresh, 1000);
