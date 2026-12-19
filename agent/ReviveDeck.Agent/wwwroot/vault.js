// Şifre Yöneticisi (Şifreler view): entries, CSV import/export and the tablet's unlock pattern.
(() => {
  let vault = { items: [], has: false }, editId = "", patFirst = "";

  // The view opens only with the pattern or Windows Hello; the key lives in memory, so a reload locks it again.
  function gate(open) {
    $("vGate").hidden = open; $("vault").hidden = !open;
    if (!open) { window.vaultKey = ""; closePad(); gatePad.reset(); gateHint(); }
  }
  async function gateHint() {
    let st = { has: false, hello: false };
    try { st = await api("/api/vault/lockstate"); } catch { }
    $("vGateHello").hidden = !st.hello && st.has;
    $("vGateHello").lastChild.textContent = st.hello ? "Windows Hello" : "Aç";
    $("vGatePad").hidden = !st.has;
    $("vGateHint").textContent = st.has
      ? (st.hello ? "Açmak için tablet desenini çiz ya da Windows Hello ile doğrula." : "Açmak için tablet desenini çiz.")
      : (st.hello ? "Henüz desen yok. Windows Hello ile doğrula." : "Henüz desen yok ve bu bilgisayarda Windows Hello kurulu değil. Açıp önce bir desen oluştur.");
  }
  async function gateOpen(body) {
    let r = {};
    try { r = await api("/api/vault/open", { method: "POST", body }); } catch { r = { error: "?" }; }
    if (r.key) { window.vaultKey = r.key; gate(true); vaultLoad(); return true; }
    $("vGateHint").textContent = r.error === "wait" ? `Çok fazla yanlış deneme. ${r.value} sn bekle.`
      : r.error === "wrong" ? `Desen yanlış. ${r.value} deneme hakkı kaldı.`
      : r.error === "cancel" ? "Windows Hello doğrulaması iptal edildi." : "Açılamadı.";
    return false;
  }
  $("vGateHello").onclick = () => { $("vGateHint").textContent = "Windows Hello penceresine bak…"; gateOpen({ how: "hello" }); };
  $("vLock").onclick = () => { api("/api/vault/lock", { method: "POST" }).catch(() => { }); gate(false); };

  async function vaultLoad() {
    if (!window.vaultKey) { gate(false); return; }
    try { vault = await api("/api/vault"); } catch { gate(false); return; }
    if (vault.error) { $("vPatState").textContent = "Kasa açılamadı: " + vault.error; return; }
    $("vAuto").value = String(vault.autolock);
    $("vCount").textContent = vault.items.length ? vault.items.length + " kayıt" : "";
    $("vPatState").textContent = vault.has ? "Tablet deseni belirlendi." : "Tablette açmak için önce bir desen oluştur.";
    $("vPatLabel").textContent = vault.has ? "Deseni Değiştir" : "Desen Oluştur";
    vaultRows();
  }

  function vaultRows() {
    const q = $("vSearch").value.trim().toLocaleLowerCase("tr");
    const list = vault.items.filter((e) => !q || (e.title + " " + e.url + " " + e.user).toLocaleLowerCase("tr").includes(q));
    $("vList").innerHTML = list.map((e) => `
      <div class="vrow" data-id="${esc(e.id)}">
        <div class="t"><b>${esc(e.title)}</b><span>${esc(e.url)}</span></div>
        <div class="u">${esc(e.user)}</div>
        <code class="pw">••••••••</code>
        <div class="acts">
          <button class="btn ghost" data-a="show" title="Göster (10 sn)"><span class="vi" data-icon="visibility"></span></button>
          <button class="btn ghost" data-a="edit" title="Düzenle"><span class="vi" data-icon="edit"></span></button>
          <button class="btn ghost" data-a="del" title="Sil"><span class="vi" data-icon="delete"></span></button>
        </div>
      </div>`).join("") || `<p class="muted">${vault.items.length ? "Aramaya uyan kayıt yok." : "Henüz kayıt yok. Yukarıdan ekle ya da tarayıcının CSV dosyasını içe aktar."}</p>`;
    $("vList").querySelectorAll(".vi[data-icon]").forEach((el) => (el.innerHTML = iconSvg(el.dataset.icon, 18)));
    // text that does not fit first gets a little smaller (down to 10 px), only then shortens with "…"
    $("vList").querySelectorAll(".t b, .t span, .u").forEach((el) => {
      let size = parseFloat(getComputedStyle(el).fontSize);
      while (el.scrollWidth > el.clientWidth + 1 && size > 10) { size -= 0.5; el.style.fontSize = size + "px"; }
    });
  }

  $("vSearch").oninput = vaultRows;

  $("vList").onclick = async (ev) => {
    const b = ev.target.closest("[data-a]");
    if (!b) return;
    const row = b.closest(".vrow"), id = row.dataset.id, e = vault.items.find((x) => x.id === id);
    if (b.dataset.a === "show") {
      const r = await api("/api/vault/reveal?id=" + encodeURIComponent(id), { method: "POST" });
      const code = row.querySelector(".pw");
      code.textContent = r.pw || "";
      setTimeout(() => (code.textContent = "••••••••"), 10000);
    } else if (b.dataset.a === "edit") {
      editId = id;
      $("vTitle").value = e.title; $("vUrl").value = e.url; $("vUser").value = e.user; $("vPass").value = "";
      $("vPass").placeholder = "Şifre (boş bırakılırsa aynı kalır)";
      $("vSave").lastChild.textContent = "Kaydet";
      $("vEditCancel").hidden = false;
      $("vTitle").focus();
    } else if (b.dataset.a === "del") {
      if (!confirm(`"${e.title}" silinsin mi? Geri alınamaz.`)) return;
      await api("/api/vault/item?id=" + encodeURIComponent(id), { method: "DELETE" });
      vaultLoad();
    }
  };

  function formReset() {
    editId = "";
    $("vForm").reset();
    $("vPass").placeholder = "Şifre";
    $("vSave").lastChild.textContent = "Ekle";
    $("vEditCancel").hidden = true;
  }
  $("vEditCancel").onclick = formReset;

  $("vForm").onsubmit = async (ev) => {
    ev.preventDefault();
    const body = { id: editId, title: $("vTitle").value, url: $("vUrl").value, user: $("vUser").value, pass: $("vPass").value, note: "" };
    if (!body.title.trim() && !body.url.trim()) { toast("Başlık ya da adres yaz"); return; }
    if (!editId && !body.pass) { toast("Şifre yaz"); return; }
    try { await api("/api/vault/item", { method: "PUT", body }); } catch { toast("Kaydedilemedi"); return; }
    toast(editId ? "Kaydedildi" : "Eklendi");
    formReset();
    vaultLoad();
  };

  $("vImport").onchange = async () => {
    const f = $("vImport").files[0];
    $("vImport").value = "";
    if (!f) return;
    const text = await f.text();
    const res = await fetch("/api/vault/import", { method: "POST", headers: { "X-RD": "1", "X-Vault": window.vaultKey || "", "Content-Type": "text/csv" }, body: text });
    const r = await res.json().catch(() => ({ error: "?" }));
    if (r.error) { toast("İçe aktarılamadı: dosyada şifre sütunu bulunamadı"); return; }
    toast(`${r.added} eklendi, ${r.updated} güncellendi${r.skipped ? ", " + r.skipped + " şifresiz satır atlandı" : ""}. CSV dosyasını silmeyi unutma.`);
    vaultLoad();
  };

  $("vExport").onclick = async () => {
    if (!confirm("Tüm şifreler düz metin bir CSV dosyasına yazılacak. Dosyayı açan herkes şifreleri görebilir. Devam edilsin mi?")) return;
    const res = await fetch("/api/vault/export", { method: "POST", headers: { "X-RD": "1", "X-Vault": window.vaultKey || "" } });
    const blob = new Blob([await res.text()], { type: "text/csv" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "ReviveDeck-sifreler-" + new Date().toISOString().slice(0, 10) + ".csv";
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 2000);
  };

  $("vAuto").onchange = () => api("/api/vault/options", { method: "PUT", body: { autolock: +$("vAuto").value } }).then(() => toast("Kaydedildi"));

  // ---- the unlock pattern: 3 × 3 dots. makePad draws one pad and calls done(seq) when a stroke ends.
  // Same rules as the tablet's pad (VaultWidget): the whole stroke is sampled so a fast move cannot skip a dot,
  // and a dot jumped over between two others is joined too, so the same drawing gives the same pattern on both.
  const dot = (i) => ({ x: 40 + (i % 3) * 80, y: 40 + Math.floor(i / 3) * 80 });
  function makePad(pad, done) {
    const ctx = pad.getContext("2d");
    let path = [], drawing = false, pointer = null;
    function draw(seq, at) {
      const css = getComputedStyle(document.body);
      const accent = css.getPropertyValue("--accent").trim() || "#3dffa8", line = css.getPropertyValue("--line").trim() || "#444";
      ctx.clearRect(0, 0, 240, 240);
      if (seq.length) {
        ctx.strokeStyle = accent; ctx.lineWidth = 6; ctx.lineCap = ctx.lineJoin = "round";
        ctx.beginPath();
        seq.forEach((i, k) => { const d = dot(i); k ? ctx.lineTo(d.x, d.y) : ctx.moveTo(d.x, d.y); });
        if (at) ctx.lineTo(at.x, at.y);
        ctx.stroke();
      }
      for (let i = 0; i < 9; i++) {
        const d = dot(i);
        ctx.fillStyle = seq.includes(i) ? accent : line;
        ctx.beginPath(); ctx.arc(d.x, d.y, seq.includes(i) ? 12 : 9, 0, Math.PI * 2); ctx.fill();
      }
    }
    function add(i) {
      if (path.includes(i)) return;
      const last = path[path.length - 1];
      if (last !== undefined) {
        const mid = (last + i) / 2, ar = Math.floor(last / 3), br = Math.floor(i / 3);
        if (Number.isInteger(mid) && (ar + br) % 2 === 0 && ((last % 3) + (i % 3)) % 2 === 0 && !path.includes(mid)) path.push(mid);
      }
      path.push(i);
    }
    function hit(ev) {
      const r = pad.getBoundingClientRect(), x = (ev.clientX - r.left) * 240 / r.width, y = (ev.clientY - r.top) * 240 / r.height;
      const from = pointer && drawing && path.length ? pointer : { x, y }, n = Math.max(1, Math.ceil(Math.hypot(x - from.x, y - from.y) / 6));
      for (let s = 1; s <= n; s++) {
        const px = from.x + (x - from.x) * s / n, py = from.y + (y - from.y) * s / n;
        for (let i = 0; i < 9; i++) { const d = dot(i); if (Math.hypot(d.x - px, d.y - py) < 24) add(i); }
      }
      pointer = { x, y };
    }
    pad.onpointerdown = (ev) => { drawing = true; path = []; pad.setPointerCapture(ev.pointerId); hit(ev); draw(path, pointer); };
    pad.onpointermove = (ev) => { if (!drawing) return; hit(ev); draw(path, pointer); };
    pad.onpointerup = () => {
      if (!drawing) return;
      drawing = false;
      draw(path);
      done(path.length >= 4 ? path.join(",") : "");
    };
    const reset = () => { drawing = false; path = []; draw([]); };
    return { reset, clearSoon: () => setTimeout(reset, 400) };
  }

  const gatePad = makePad($("vGatePad"), async (seq) => {
    if (!seq) { $("vGateHint").textContent = "En az 4 nokta birleştir."; gatePad.clearSoon(); return; }
    if (!(await gateOpen({ p: seq }))) gatePad.clearSoon();
  });

  // the popup: New = drawn twice. Change = the current one first, then the new one twice. "Deseni Unuttum" (change
  // only) asks Windows Hello instead of the old pattern; without Hello there is no way round the old pattern.
  let step = "", oldSeq = ""; // step: "old", "new", "again"; oldSeq: the current pattern, proven, sent with the new one
  function hint(t) { $("vModalHint").textContent = t; }
  function openPad(change) {
    step = change ? "old" : "new";
    patFirst = ""; oldSeq = "";
    $("vModalTitle").textContent = change ? "Deseni Değiştir" : "Desen Oluştur";
    $("vPatForgot").hidden = !change;
    hint(change ? "Önce şu anki deseni çiz." : "Yeni deseni çiz (en az 4 nokta).");
    $("vModal").hidden = false;
    pad.reset();
  }
  function closePad() { $("vModal").hidden = true; step = ""; patFirst = ""; oldSeq = ""; }
  const pad = makePad($("vPad"), async (seq) => {
    if (!step) return;
    if (!seq) { hint("En az 4 nokta birleştir. Tekrar çiz."); pad.clearSoon(); return; }
    if (step === "old") {
      let ok = false;
      try { ok = (await api("/api/vault/pattern/check", { method: "POST", body: { p: seq } })).ok; } catch { }
      if (!ok) { hint("Şu anki desen bu değil. Tekrar çiz."); pad.clearSoon(); return; }
      oldSeq = seq; step = "new"; hint("Doğru. Şimdi yeni deseni çiz (en az 4 nokta)."); pad.clearSoon(); return;
    }
    if (step === "new") { patFirst = seq; step = "again"; hint("Aynı deseni bir kez daha çiz."); pad.clearSoon(); return; }
    if (seq !== patFirst) { patFirst = ""; step = "new"; hint("Desenler aynı değil. Yeni deseni baştan çiz."); pad.clearSoon(); return; }
    let res = null;
    try { res = await api("/api/vault/pattern", { method: "POST", body: { p: seq, old: oldSeq } }); } catch { }
    if (!res || res.error) { hint(res && res.error === "old" ? "Eski desen doğrulanamadı. Pencereyi kapatıp yeniden dene." : "Desen kaydedilemedi."); return; }
    closePad();
    toast("Desen kaydedildi. Açık tabletler kilitlendi.");
    vaultLoad();
  });
  $("vPatNew").onclick = () => openPad(vault.has);
  $("vPatCancel").onclick = closePad;
  $("vPatForgot").onclick = async () => {
    hint("Windows Hello penceresine bak…");
    let r = {};
    try { r = await api("/api/vault/open", { method: "POST", body: { how: "hello" } }); } catch { }
    if (!r.key) { hint(r.error === "unavailable" ? "Bu bilgisayarda Windows Hello yok: eski desen gerekli." : "Doğrulanamadı. Önce şu anki deseni çiz."); return; }
    window.vaultKey = r.key;
    step = "new"; patFirst = ""; oldSeq = ""; $("vPatForgot").hidden = true; hint("Doğrulandı. Yeni deseni çiz (en az 4 nokta)."); pad.reset();
  };
  $("vModal").onclick = (e) => { if (e.target === $("vModal")) closePad(); };
  document.addEventListener("keydown", (e) => { if (e.key === "Escape" && !$("vModal").hidden) closePad(); });

  document.querySelector('.vtab[data-view="vault"]').addEventListener("click", vaultLoad);
  if (!$("viewVault").hidden) vaultLoad();
})();
