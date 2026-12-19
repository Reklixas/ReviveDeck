// Akıllı Eşleştirme: a tablet's "may I pair?" question, the paired device cards and the new tablet wizard.

// ------------------------------------------------------------------ a tablet asks to pair

const askSeen = new Set();
async function drawAsks(st) {
  const ask = (st.asks || []).find((a) => !askSeen.has(a.id));
  if (!ask || $("uiDialog").open) return;
  askSeen.add(ask.id);
  location.hash = "#pair";
  const yes = await uiConfirm(`${ask.device} eşleşmek istiyor`,
    `Adres: ${ask.ip}. Tablette görünen parmak izi "${st.fpShort}" ise izin ver. Sen istemediysen reddet.`,
    { ok: "İzin Ver", cancel: "Reddet", icon: "devices" });
  try {
    await api(`/api/pair/answer?id=${encodeURIComponent(ask.id)}&allow=${yes}`, { method: "POST" });
    toast(yes ? `${ask.device} eşleşti` : "Reddedildi");
  } catch { toast("İstek zaman aşımına uğradı; tablette yeniden dokun"); }
}

// ------------------------------------------------------------------ paired device cards

let devKey = "", devEditing = null;

function wifiIcon(dbm) {
  if (dbm == null) return "";
  const bars = dbm >= -55 ? "network_wifi" : dbm >= -67 ? "network_wifi_3_bar" : dbm >= -78 ? "network_wifi_2_bar" : "network_wifi_1_bar";
  return `<span class="dchip" title="Wi-Fi ${dbm} dBm">${iconSvg(bars, 15)} ${dbm} dBm</span>`;
}

function drawDevices(st) {
  drawAsks(st);
  const list = $("devices");
  // only tablets connected now; paired ones stay remembered (they reconnect without pairing again) but are not listed
  const devs = st.devices.filter((d) => d.online);
  $("noDevices").hidden = devs.length > 0;
  $("noDevices").textContent = st.devices.length ? "Şu an bağlı cihaz yok. Eşleşmiş tabletler açılınca kendiliğinden bağlanır." : "Henüz eşleşmiş cihaz yok.";
  const key = JSON.stringify(devs.map((d) => [d.id, d.name, d.online, d.rtt, d.address, d.model, d.android, d.appVersion, d.battery, d.charging, d.wifi, d.own, d.online ? "" : ago(d.lastSeen)]));
  if (key === devKey || devEditing) return;
  devKey = key;
  list.innerHTML = "";
  for (const d of devs) {
    const li = document.createElement("li");
    li.className = "devcard";
    const about = [d.model, d.android ? "Android " + d.android : "", d.appVersion ? "v" + d.appVersion : ""].filter(Boolean).map(esc).join(" · ");
    const batt = d.battery != null ? `<span class="dchip">${iconSvg(d.charging ? "bolt" : "battery_5_bar", 15)} %${d.battery}${d.charging ? " şarjda" : ""}</span>` : "";
    li.innerHTML = `<span class="dot ${d.online ? "on" : ""}"></span>
      <div class="grow">
        <b class="dname">${esc(d.name)}</b>
        <div><small>${about || "Bilgi, tablet bu sürümle bağlanınca gelir"}</small></div>
        <div class="dchips"><span class="dchip">${d.online ? `bağlı · ${esc(d.address || "")}${d.rtt != null ? " · " + d.rtt + " ms" : ""}` : "son görülme: " + ago(d.lastSeen)}</span>${batt}${wifiIcon(d.wifi)}</div>
      </div>
      <div class="dbtns">
        <button class="btn ghost" data-a="name" title="Adını Değiştir">${iconSvg("edit", 16)}</button>
        <button class="btn ${d.own ? "accent" : ""}" data-a="own">${iconSvg(d.own ? "devices" : "link", 16)} ${d.own ? "Kendi Düzeni" : "Ortak Düzen"}</button>
        <button class="btn danger" data-a="del">Kaldır</button>
      </div>`;
    li.querySelector('[data-a="name"]').onclick = () => {
      devEditing = d.id;
      const b = li.querySelector(".dname");
      b.innerHTML = `<input class="dinput" maxlength="60">`;
      const inp = b.querySelector("input");
      inp.value = d.name;
      inp.focus();
      inp.select();
      const done = async (save) => {
        if (devEditing !== d.id) return;
        devEditing = null;
        devKey = "";
        if (save && inp.value.trim() && inp.value.trim() !== d.name) { await api(`/api/devices/${d.id}`, { method: "PUT", body: { name: inp.value.trim() } }); toast("Ad değişti"); }
        refresh();
      };
      inp.onkeydown = (e) => { if (e.key === "Enter") done(true); if (e.key === "Escape") done(false); };
      inp.onblur = () => done(true);
    };
    li.querySelector('[data-a="own"]').onclick = async () => {
      if (d.own && !(await uiConfirm("Ortak düzene dönülsün mü?", `${d.name} için özel sayfalar silinir, cihaz yeniden ortak düzeni gösterir.`, { ok: "Ortak Düzene Dön", danger: true }))) return;
      await api(`/api/pages/own?device=${encodeURIComponent(d.id)}&on=${!d.own}`, { method: "POST" });
      toast(d.own ? "Cihaz ortak düzene döndü" : "Bu cihaza özel düzen açıldı; Panel'de düzenleyebilirsin");
      devKey = "";
      refresh();
    };
    li.querySelector('[data-a="del"]').onclick = async () => {
      if (!(await uiConfirm(`${d.name} kaldırılsın mı?`, "Tekrar kullanmak için yeniden eşleştirmen gerekir.", { ok: "Kaldır", danger: true }))) return;
      await api(`/api/devices/${d.id}`, { method: "DELETE" });
      devKey = "";
      refresh();
    };
    list.appendChild(li);
  }
}

// ------------------------------------------------------------------ the new tablet wizard

const WIZ = ["Tableti Bağla", "Uygulamayı Yükle", "Eşleştir", "Düzen"];
const wiz = { step: 0, adb: null, serial: "", known: new Set(), newDevice: null, timer: 0, busy: false };

function wizOpen() {
  wiz.step = 0;
  wiz.newDevice = null;
  wiz.known = new Set((state?.devices || []).map((d) => d.id));
  $("wizBox").showModal();
  wizDraw();
  clearInterval(wiz.timer);
  wiz.timer = setInterval(wizTick, 2000);
  wizTick();
}

async function wizTick() {
  if (!$("wizBox").open) { clearInterval(wiz.timer); return; }
  if (wiz.step <= 2 && !wiz.busy) {
    try { wiz.adb = await api("/api/adb"); } catch { wiz.adb = null; }
  }
  if (wiz.step === 2 && !wiz.newDevice) {
    const d = (state?.devices || []).find((x) => !wiz.known.has(x.id));
    if (d) { wiz.newDevice = d; wiz.step = 3; }
  }
  wizDraw();
}

function wizReady() { return (wiz.adb?.devices || []).find((d) => d.state === "device"); }

function wizDraw() {
  $("wizSteps").innerHTML = WIZ.map((n, i) => `<span class="${i === wiz.step ? "on" : i < wiz.step ? "done" : ""}"><b>${i + 1}</b> ${n}</span>`).join("");
  const body = $("wizBody");
  if (body.dataset.busy === "1") return;
  const a = wiz.adb, ready = wizReady();
  let html = "", next = "İleri";
  if (wiz.step === 0) {
    html = `<h3>${iconSvg("usb", 22)} Tableti USB ile Bağla</h3>
      <ol class="wizlist"><li>Tablette <b>Ayarlar › Tablet Hakkında</b>'ya gir, <b>Yapı Numarası</b>'na 7 kez dokun (geliştirici seçenekleri açılır).</li>
      <li><b>Ayarlar › Geliştirici Seçenekleri › USB Hata Ayıklama</b>'yı aç.</li>
      <li>Tableti kabloyla bu bilgisayara tak; tablette çıkan "USB hata ayıklamasına izin ver" sorusuna <b>Her zaman izin ver</b> + Tamam de.</li></ol>`;
    if (!a) html += `<p class="muted">Denetleniyor…</p>`;
    else if (!a.adb) html += `<div class="wizwarn">${iconSvg("info", 18)} <div><b>adb bulunamadı.</b> Google'ın ücretsiz "SDK Platform-Tools" paketini <code>developer.android.com/tools/releases/platform-tools</code> adresinden indir, zip'i aç ve içindeki <b>platform-tools</b> klasörünü Revive Deck exe'sinin yanına koy (ya da Android Studio kur). Sonra bu pencere kendiliğinden görür.</div></div>
      <p class="muted">USB istemiyorsan bu adımı atla: uygulamayı tablete kendin yükle ve 3. adımda kablosuz eşleştir.</p>`;
    else if (ready) html += `<p class="ok">${iconSvg("check_circle", 18)} Bağlı: <b>${esc(ready.model || ready.serial)}</b></p>`;
    else if ((a.devices || []).some((d) => d.state === "unauthorized")) html += `<p class="muted">Tablet bağlı ama izin vermedi: tablet ekranındaki soruya "İzin ver" de.</p>`;
    else html += `<p class="muted">Tablet bekleniyor… (kabloyu tak)</p>`;
    next = ready ? "İleri" : "Atla";
  } else if (wiz.step === 1) {
    html = `<h3>${iconSvg("download", 22)} Revive Deck'i Tablete Yükle</h3>`;
    if (!ready) html += `<p class="muted">USB'de hazır bir tablet yok. Uygulama zaten yüklüyse ya da kendin yükleyeceksen İleri'ye geç.</p>`;
    else if (!a.apk) html += `<p class="muted">Tablet uygulaması (APK) exe'nin yanında bulunamadı.</p>`;
    else html += `<p>Uygulama <b>${esc(ready.model || ready.serial)}</b> tabletine yüklenecek ve açılacak. Kablosuz güncellemeler için "bilinmeyen kaynaklar" da açılır.</p>
      <button class="btn accent" id="wizInstall">${iconSvg("download", 16)} Tablete Yükle</button><pre class="wizout" id="wizOut" hidden></pre>`;
  } else if (wiz.step === 2) {
    const p = state?.pairing;
    html = `<h3>${iconSvg("link", 22)} Eşleştir</h3>`;
    if (ready) html += `<p>Kablo takılı: tek tuşla eşleştir, tablette hiçbir şey yazmana gerek yok.</p><button class="btn accent" id="wizUsbPair">${iconSvg("usb", 16)} Kabloyla Eşleştir</button><pre class="wizout" id="wizOut" hidden></pre><p class="muted">Ya da kablosuz:</p>`;
    html += `<p>Tablette Revive Deck'te bu bilgisayara (<b>${esc(state?.name || "")}</b>) dokun ve burada çıkan soruya <b>İzin Ver</b> de. Kod ya da QR da kullanılabilir:</p>`;
    if (p) html += `<div class="pairrow"><div class="code">${p.code.replace(/(\d{3})(\d{3})/, "$1 $2")}</div><div class="pairqr">${QR.svg(p.link, 140)}</div></div>`;
    else html += `<button class="btn" id="wizCode">Kod ve QR Göster</button>`;
    html += `<p class="muted">Eşleşme olunca sonraki adıma kendiliğinden geçilir.</p>`;
    next = "Atla";
  } else {
    const d = wiz.newDevice;
    html = `<h3>${iconSvg("check_circle", 22)} ${d ? esc(d.name) + " Eşleşti" : "Düzen"}</h3>`;
    if (d) html += `<p>Bu tablet ne göstersin?</p><div class="wizchoice">
        <button class="btn" id="wizShared">${iconSvg("link", 18)}<b>Ortak Düzen</b><small>Diğer cihazlarla aynı sayfalar</small></button>
        <button class="btn" id="wizOwn">${iconSvg("devices", 18)}<b>Kendine Özel Düzen</b><small>Ortak düzenden kopyalanır, ayrı düzenlenir</small></button></div>`;
    else html += `<p class="muted">Yeni bir eşleşme görülmedi. Cihazları bu sayfadaki listeden yönetebilirsin.</p>`;
    next = "Bitir";
  }
  body.innerHTML = html;
  $("wizNext").textContent = next;
  const out = (t, ok) => { const o = $("wizOut"); if (o) { o.hidden = false; o.textContent = t; o.className = "wizout " + (ok ? "ok" : "bad"); } };
  const run = async (btn, path) => {
    body.dataset.busy = "1";
    wiz.busy = true;
    btn.disabled = true;
    btn.textContent = "Çalışıyor…";
    try { const r = await api(path, { method: "POST" }); out(r.ok ? "Tamam ✓" : r.text || "Olmadı", r.ok); return r.ok; }
    catch (e) { out("Olmadı: " + e.message, false); return false; }
    finally { body.dataset.busy = ""; wiz.busy = false; btn.disabled = false; btn.textContent = "Yeniden Dene"; }
  };
  if ($("wizInstall")) $("wizInstall").onclick = async (e) => { if (await run(e.currentTarget, `/api/adb/install?serial=${encodeURIComponent(ready.serial)}`)) { wiz.step = 2; setTimeout(wizDraw, 900); } };
  if ($("wizUsbPair")) $("wizUsbPair").onclick = (e) => run(e.currentTarget, `/api/adb/pair?serial=${encodeURIComponent(ready.serial)}`);
  if ($("wizCode")) $("wizCode").onclick = async () => { await api("/api/pair/start", { method: "POST" }); await refresh(); wizDraw(); };
  const own = async (on) => {
    if (on) await api(`/api/pages/own?device=${encodeURIComponent(wiz.newDevice.id)}&on=true`, { method: "POST" });
    toast(on ? "Kendine özel düzen açıldı; Panel'de cihazı seçip düzenle" : "Ortak düzeni gösteriyor");
    $("wizBox").close();
  };
  if ($("wizShared")) $("wizShared").onclick = () => own(false);
  if ($("wizOwn")) $("wizOwn").onclick = () => own(true);
}

$("wizBtn").onclick = wizOpen;
$("wizClose").onclick = () => $("wizBox").close();
$("wizNext").onclick = () => {
  if (wiz.step >= 3) { $("wizBox").close(); return; }
  wiz.step++;
  wizDraw();
};
$("wizBox").addEventListener("close", () => clearInterval(wiz.timer));
